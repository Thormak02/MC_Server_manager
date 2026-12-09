package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsstufenwerte;
import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitsregel;
import de.freimarken.kern.Faehigkeitswerte;
import de.freimarken.kern.Kettensuche;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerFishEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** J4: Massenabbau-Befunde, Messband und drei dritte Faehigkeiten [08.12.2026]. */
class FaehigkeitenJ4bTest {

    private static final Instant T0 = Instant.parse("2026-12-08T12:00:00Z");
    private static final Faehigkeitswerte W = Faehigkeitswerte.VORGABE;

    /** Eine Hand, die mitschreibt. */
    private static final class Hand implements Faehigkeiten.Hand {
        final Map<Faehigkeitsart, Instant> bereit = new EnumMap<>(Faehigkeitsart.class);
        final List<String> taten = new ArrayList<>();

        @Override
        public Instant bereitAb(Player wer, Faehigkeitsart art) {
            return bereit.get(art);
        }

        @Override
        public void merkeBereitAb(Player wer, Faehigkeitsart art, Instant ab) {
            bereit.put(art, ab);
        }

        @Override
        public Faehigkeitsregel.Lage lage(Player wer) {
            return new Faehigkeitsregel.Lage(true, false, true);
        }

        @Override
        public void starte(Player wer, Faehigkeitsart art, Faehigkeitswerte.Einstellung e) {
            taten.add("starte " + art.schluessel());
        }

        @Override
        public void beende(Player wer, Faehigkeitsart art, Faehigkeiten.Endgrund grund) {
            taten.add("beende " + art.schluessel() + " " + grund);
        }

        @Override
        public void spaeter(Runnable was, long ticks) {
            taten.add("spaeter " + ticks);
        }
    }

    private final Hand hand = new Hand();
    private final Spielerprobe cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(1));

    private Faehigkeiten baue(Set<String> berufe, Map<String, Integer> stufen) {
        return new Faehigkeiten(() -> Berufsstufenwerte.VORGABE, wer -> berufe,
                wer -> stufen, (UUID wer, Instant j) -> false,
                Clock.fixed(T0, ZoneOffset.UTC), Sprachprobe.spracheAusDemJar(), hand);
    }

    @Test
    @DisplayName("1 - Gebaut: die vier neuen wirken, seit J4g ist keine Art mehr offen")
    void gebaut() {
        Set<Faehigkeitsart> offen = EnumSet.noneOf(Faehigkeitsart.class);
        for (Faehigkeitsart a : Faehigkeitsart.values()) {
            if (!a.gebaut()) {
                offen.add(a);
            }
        }
        assertEquals(EnumSet.noneOf(Faehigkeitsart.class), offen);
        for (Map.Entry<Faehigkeitsart, String> x : Map.of(Faehigkeitsart.GRUBENLICHT,
                "bergmann", Faehigkeitsart.KRAFTSCHLAG, "holzfaeller",
                Faehigkeitsart.TIEFSEEFANG, "fischer", Faehigkeitsart.MESSBAND,
                "baumeister").entrySet()) {
            hand.taten.clear();
            Faehigkeiten f = baue(Set.of(x.getValue()), Map.of(x.getValue(), 3));
            assertEquals(Faehigkeitsregel.Grund.GUT, f.aktiviere(cara.spieler(), x.getKey())
                    .grund(), x.getKey().toString());
            assertTrue(f.wirkt(cara.kennung(), x.getKey()));
            // Der Ende-Haken: Tod beendet die Wirkung ueber die Hand.
            f.beendeAlle(cara.spieler(), Faehigkeiten.Endgrund.TOD);
            assertTrue(hand.taten.contains("beende " + x.getKey().schluessel() + " TOD"),
                    hand.taten.toString());
            assertFalse(f.wirkt(cara.kennung(), x.getKey()));
        }
    }

    @Test
    @DisplayName("1b - Tiefseefang ruht im Wettbewerb: die Anmeldung beendet die laufende Wirkung")
    void tiefseefangWettbewerb() {
        Faehigkeiten f = baue(Set.of("fischer"), Map.of("fischer", 3));
        assertEquals(Faehigkeitsregel.Grund.GUT, f.aktiviere(cara.spieler(),
                Faehigkeitsart.TIEFSEEFANG).grund());
        hand.taten.clear();
        assertTrue(f.beimAnmelden(cara.spieler()));
        assertTrue(hand.taten.contains("beende tiefseefang ABBRUCH"), hand.taten.toString());
        assertFalse(f.wirkt(cara.kennung(), Faehigkeitsart.TIEFSEEFANG));
    }

    @Test
    @DisplayName("2 - Grubenlicht: kurze Dauern ohne Luecke, Nachtsicht immer ueber 10 s Rest; 0 = aus")
    void grubenlicht() {
        List<Faehigkeitswirkung.Effekt> plan = Faehigkeitswirkung.grubenlichtPlan(1, 2);
        assertEquals(List.of(new Faehigkeitswirkung.Effekt("night_vision", 0, 300),
                new Faehigkeitswirkung.Effekt("haste", 1, 160)), plan);
        for (Faehigkeitswirkung.Effekt e : plan) {
            assertTrue(e.ticks() <= 300, "hoechstens 15 s Rest nach dem Ende: " + e);
            assertTrue(e.ticks() > Faehigkeitswirkung.TAKT, "keine Luecke im Takt: " + e);
        }
        assertTrue(Faehigkeitswirkung.NACHTSICHT_TICKS - Faehigkeitswirkung.TAKT >= 220,
                "Nachtsicht deutlich ueber 10 s Rest - an der Grenze flackert sie");
        assertEquals(List.of(), Faehigkeitswirkung.grubenlichtPlan(0, 0));
        assertEquals(List.of(new Faehigkeitswirkung.Effekt("haste", 2, 160)),
                Faehigkeitswirkung.grubenlichtPlan(0, 3));
    }

    @Test
    @DisplayName("3 - Kraftschlag: nur Holz der Muster UND Axt in der Hand; jedes Gegenbeispiel kommt an")
    void kraftschlag() {
        List<String> holz = W.einstellung(Faehigkeitsart.KRAFTSCHLAG).liste();
        for (String b : List.of("oak_log", "stripped_birch_log", "crimson_stem",
                "warped_hyphae", "oak_wood", "bamboo_block")) {
            assertTrue(Faehigkeitswirkung.kraftschlagTrifft(W, "holzfaeller", "iron_axe", holz,
                    b), b);
        }
        assertFalse(Faehigkeitswirkung.kraftschlagTrifft(W, "holzfaeller", "iron_axe", holz,
                "stone"));
        assertFalse(Faehigkeitswirkung.kraftschlagTrifft(W, "holzfaeller", "iron_axe", holz,
                "oak_planks"));
        assertFalse(Faehigkeitswirkung.kraftschlagTrifft(W, "holzfaeller", "iron_pickaxe",
                holz, "oak_log"), "ohne Axt");
        assertFalse(Faehigkeitswirkung.kraftschlagTrifft(W, null, "iron_axe", holz,
                "oak_log"), "nicht zugeordnet");
        assertEquals(3, W.einstellung(Faehigkeitsart.KRAFTSCHLAG).zahl("eile"));
    }

    @Test
    @DisplayName("4 - Tiefseefang: Chance 0 tauscht nie, 100 immer; Tabelle ohne Verzauberbares; EINE Rechnung")
    void tiefseefang() throws Exception {
        Faehigkeitswerte.Einstellung v = W.einstellung(Faehigkeitsart.TIEFSEEFANG);
        assertEquals(20, v.zahl("chance-prozent"));
        assertTrue(Faehigkeitswirkung.schatz(v, 19, 0L).isPresent());
        assertFalse(Faehigkeitswirkung.schatz(v, 20, 0L).isPresent());
        Faehigkeitswerte.Einstellung null0 = new Faehigkeitswerte.Einstellung(300, 1800,
                Map.of("chance-prozent", 0), List.of(), false, Set.of(), v.tabelle());
        Faehigkeitswerte.Einstellung voll = new Faehigkeitswerte.Einstellung(300, 1800,
                Map.of("chance-prozent", 100), List.of(), false, Set.of(), v.tabelle());
        assertFalse(Faehigkeitswirkung.schatz(null0, 0, 0L).isPresent());
        assertEquals("heart_of_the_sea", Faehigkeitswirkung.schatz(voll, 99, 0L).orElseThrow(),
                "sortiert: das Herz zuerst, Gewicht 1");
        assertEquals(96L, Faehigkeitswirkung.schatztafel(v).gewichtsumme());
        for (String s : v.tabelle().keySet()) {
            assertFalse(Faehigkeitsart.verzauberbar(s), s);
        }
        for (String s : List.of("enchanted_book", "bow", "fishing_rod", "diamond_sword",
                "netherite_chestplate", "turtle_helmet", "trident", "zombie_head")) {
            assertTrue(Faehigkeitsart.verzauberbar(s), s);
        }
        String quelle = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Faehigkeitswirkung.java")));
        assertTrue(quelle.contains("Fangregel.fang(tafel,"), "dieselbe Rechnung wie Hafenwerder");
        assertTrue(quelle.contains("new ItemStack(m, 1)"), "ein nacktes Stueck");
    }

    @Test
    @DisplayName("5 - Reihenfolge am Angeln: Tiefseefang NORMAL vor Angelwache HIGH, Werkstatt HIGHEST, Lohn MONITOR")
    void reihenfolge() throws Exception {
        EventPriority tief = prioritaet(Faehigkeitswirkung.class, "beimFang");
        assertEquals(EventPriority.NORMAL, tief);
        assertTrue(tief.getSlot() < prioritaet(Angelwache.class, "beimFischen").getSlot());
        assertTrue(prioritaet(Angelwache.class, "beimFischen").getSlot()
                < prioritaet(Werkstattwache.class, "beimAngeln").getSlot());
        assertTrue(prioritaet(Werkstattwache.class, "beimAngeln").getSlot()
                < prioritaet(Verdienstwache.class, "beimFischen").getSlot());
        assertTrue(Faehigkeitswirkung.class.getMethod("beimFang", PlayerFishEvent.class)
                .getAnnotation(EventHandler.class).ignoreCancelled());
        assertEquals(EventPriority.MONITOR, Faehigkeitswirkung.class.getMethod(
                "beimAnschlagen", org.bukkit.event.block.BlockDamageEvent.class)
                .getAnnotation(EventHandler.class).priority());
    }

    private static EventPriority prioritaet(Class<?> k, String methode) throws Exception {
        return k.getMethod(methode, PlayerFishEvent.class).getAnnotation(EventHandler.class)
                .priority();
    }

    @Test
    @DisplayName("6 - Messband: Masse mit beiden Ecken; Kasten hoechstens 400 Punkte, kleine Kaesten mit allen Ecken")
    void messband() {
        long[] m = Faehigkeitswirkung.masse(new Kettensuche.Ort(0, 0, 0),
                new Kettensuche.Ort(16, 4, -8));
        assertEquals(List.of(17L, 5L, 9L, 765L), List.of(m[0], m[1], m[2], m[3]));
        long[] eins = Faehigkeitswirkung.masse(new Kettensuche.Ort(-5, -60, 3),
                new Kettensuche.Ort(-5, -60, 3));
        assertEquals(1L, eins[3]);
        List<double[]> gross = Faehigkeitswirkung.kastenpunkte(new Kettensuche.Ort(0, -64, 0),
                new Kettensuche.Ort(5000, 300, 5000), Faehigkeitswirkung.KASTEN_PUNKTE);
        assertTrue(gross.size() <= Faehigkeitswirkung.KASTEN_PUNKTE, "" + gross.size());
        List<double[]> klein = Faehigkeitswirkung.kastenpunkte(new Kettensuche.Ort(2, 0, 2),
                new Kettensuche.Ort(0, 1, 0), Faehigkeitswirkung.KASTEN_PUNKTE);
        for (double[] ecke : List.of(new double[] {0, 0, 0}, new double[] {3, 2, 3},
                new double[] {3, 0, 0}, new double[] {0, 2, 3})) {
            assertTrue(klein.stream().anyMatch(p -> p[0] == ecke[0] && p[1] == ecke[1]
                    && p[2] == ecke[2]), java.util.Arrays.toString(ecke));
        }
        Faehigkeiten f = baue(Set.of("baumeister"), Map.of("baumeister", 2));
        f.sage(cara.spieler(), BerufSatz.FAEHIGKEIT_MESSBAND_MASS, Einsatz.von("breite", 17)
                .mit("hoehe", 5).mit("tiefe", 9).mit("bloecke", 765));
        assertTrue(cara.chatBild().get(0).contains("17 x 5 x 9"), cara.chatBild().toString());
    }

    @Test
    @DisplayName("7 - Tafel: Sichel fragt die Reife und die Weltgrenze VOR dem Brechen; kein Trank wird genommen; verdrahtet")
    void tafel() {
        String kette = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Kettenabbau.java")));
        int schritt = kette.indexOf("private void schritt(");
        int brich = kette.indexOf("brich(id, prozent,", schritt);
        int reif = kette.indexOf("Verdienstwache.istReif(b)", schritt);
        int grenze = kette.indexOf("getWorldBorder().isInside(b.getLocation())", schritt);
        assertTrue(schritt > 0 && reif > schritt && reif < brich, "Reife vor dem Bruch");
        assertTrue(grenze > schritt && grenze < brich, "Weltgrenze vor dem Bruch");
        String wirkung = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Faehigkeitswirkung.java")));
        for (String nie : List.of("removePotionEffect", "clearActivePotionEffects",
                "verdiene(", "buche(")) {
            assertFalse(wirkung.contains(nie), nie);
        }
        assertTrue(wirkung.contains("darf.test(wer, b.getLocation())"), "Kraftschlag: Bauwache");
        assertTrue(wirkung.contains("darf.test(wer, haken.getLocation())"), "Tiefsee: Bauwache");
        assertTrue(wirkung.contains("f.ruhtImWettbewerb(id, Faehigkeitsart.TIEFSEEFANG)"));
        assertTrue(Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("FreimarkenPlugin.java"))).contains("registerEvents(faehigkeitswirkung, this)"));
        String h = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Faehigkeitshand.java")));
        assertTrue(h.contains("case GRUBENLICHT, MESSBAND, LOCKRUF, FELDWERKBANK ->"
                + " wirkung.starte(wer, art, e);"));
        assertTrue(h.contains("case GRUBENLICHT, MESSBAND, LOCKRUF, FELDWERKBANK ->"
                + " wirkung.beende(wer, art);"));
        assertTrue(Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Faehigkeitswache.java"))).contains("Faehigkeitsart.SCHNELLBISS,"
                        + " Faehigkeitsart.TIEFSEEFANG}"), "Auswerfen im Wettbewerb");
    }
}
