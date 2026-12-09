package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsstufenwerte;
import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitsregel;
import de.freimarken.kern.Faehigkeitswerte;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der EINE Weg zur Wirkung [08.12.2026, E2, J2]: aktiviere, Geste, Menue. */
class FaehigkeitenTest {

    private static final Instant T0 = Instant.parse("2026-12-08T10:00:00Z");

    /** Eine Hand, die mitschreibt - VOR dem Wirken (Lehre mitschrift-sieht-keinen-wurf). */
    private static final class Hand implements Faehigkeiten.Hand {
        final Map<Faehigkeitsart, Instant> bereit = new EnumMap<>(Faehigkeitsart.class);
        final List<String> taten = new ArrayList<>();
        Faehigkeitsregel.Lage lage = new Faehigkeitsregel.Lage(true, false, true);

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
            return lage;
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
    private Set<String> berufe = Set.of("bergmann", "fischer");
    private Map<String, Integer> stufen = Map.of("bergmann", 1, "fischer", 2);
    private boolean wettbewerb;

    private Faehigkeiten baue() {
        return baue(Berufsstufenwerte.VORGABE);
    }

    private Faehigkeiten baue(Berufsstufenwerte werte) {
        return new Faehigkeiten(() -> werte, wer -> berufe,
                wer -> stufen, (UUID wer, Instant j) -> wettbewerb,
                Clock.fixed(T0, ZoneOffset.UTC), Sprachprobe.spracheAusDemJar(), hand);
    }

    @Test
    @DisplayName("1 - Gut: Abklingzeit gemerkt, Wirkung gestartet, Ende geplant; zweimal = Abklingen")
    void aktiviereUndAbklingen() {
        Faehigkeiten f = baue();
        assertEquals(Faehigkeitsregel.Grund.GUT,
                f.aktiviere(cara.spieler(), Faehigkeitsart.ERZSPUERSINN).grund());
        assertEquals(T0.plusSeconds(600), hand.bereit.get(Faehigkeitsart.ERZSPUERSINN));
        assertEquals(List.of("starte erzspuersinn", "spaeter 200"), hand.taten);
        assertTrue(f.wirkt(cara.kennung(), Faehigkeitsart.ERZSPUERSINN));
        assertEquals(Faehigkeitsregel.Grund.LAEUFT,
                f.aktiviere(cara.spieler(), Faehigkeitsart.ERZSPUERSINN).grund());
        f.beendeAlle(cara.spieler(), Faehigkeiten.Endgrund.TOD);
        assertFalse(f.wirkt(cara.kennung(), Faehigkeitsart.ERZSPUERSINN));
        assertEquals(Faehigkeitsregel.Grund.ABKLINGEN,
                f.aktiviere(cara.spieler(), Faehigkeitsart.ERZSPUERSINN).grund());
    }

    @Test
    @DisplayName("2 - Riegel mit hergestelltem Zustand: Beruf, Stufe, Frieden, Wettbewerb - nichts gestartet")
    void riegel() {
        berufe = Set.of("fischer");
        assertEquals(Faehigkeitsregel.Grund.KEIN_BERUF,
                baue().aktiviere(cara.spieler(), Faehigkeitsart.ERZSPUERSINN).grund());
        stufen = Map.of("fischer", 1);
        assertEquals(Faehigkeitsregel.Grund.STUFE_FEHLT,
                baue().aktiviere(cara.spieler(), Faehigkeitsart.SCHNELLBISS).grund());
        wettbewerb = true;
        assertEquals(Faehigkeitsregel.Grund.WETTBEWERB,
                baue().aktiviere(cara.spieler(), Faehigkeitsart.GLUECKSKOEDER).grund());
        wettbewerb = false;
        hand.lage = new Faehigkeitsregel.Lage(true, true, true);
        assertEquals(Faehigkeitsregel.Grund.FRIEDEN,
                baue().aktiviere(cara.spieler(), Faehigkeitsart.GLUECKSKOEDER).grund());
        assertEquals(List.of(), hand.taten);
        assertTrue(hand.bereit.isEmpty());
    }

    @Test
    @DisplayName("3 - Geste: Fischer Links wartet, Doppeltipp loest Schnellbiss aus - nicht Glueck")
    void gesteFischer() {
        Faehigkeiten f = baue();
        List<Runnable> geplant = new ArrayList<>();
        Faehigkeitswache wache = new Faehigkeitswache(f, wer -> berufe,
                Clock.fixed(T0, ZoneOffset.UTC), (was, ticks) -> geplant.add(was));
        assertFalse(wache.klick(cara.spieler(), true, "fishing_rod"));
        assertTrue(wache.klick(cara.spieler(), false, "fishing_rod"));
        assertEquals(1, geplant.size());
        assertTrue(hand.taten.isEmpty());
        assertTrue(wache.klick(cara.spieler(), false, "fishing_rod"));
        assertEquals(List.of("starte schnellbiss", "spaeter 3600"), hand.taten);
        geplant.get(0).run();
        assertEquals(2, hand.taten.size(), "der erste Tipp ist verbraucht");
        assertFalse(wache.klick(cara.spieler(), true, "stick"));
    }

    @Test
    @DisplayName("4 - Geste: Bergmann Rechts mit Spitzhacke = Erzspuersinn; fremder Beruf = nichts")
    void gesteBergmann() {
        Faehigkeiten f = baue();
        Faehigkeitswache wache = new Faehigkeitswache(f, wer -> berufe,
                Clock.fixed(T0, ZoneOffset.UTC), (was, ticks) -> { });
        assertTrue(wache.klick(cara.spieler(), true, "iron_pickaxe"));
        assertEquals("starte erzspuersinn", hand.taten.get(0));
        assertFalse(wache.klick(cara.spieler(), true, "iron_hoe"));
    }

    @Test
    @DisplayName("5 - Meisterbuch: gebaute Faehigkeit ohne (kommt bald), ungebaute mit")
    void meisterbuch() {
        Menuetafel t = Figurmenue.berufseite(new Figurmenue.Meisterlage("zunftmeister",
                List.of(new Figurmenue.Meisterberuf("bergmann", "Bergmann", 0, "-", 0,
                        List.of(new Figurmenue.Meisterstufe(1, "Geselle", "100", 5,
                                        "Erzspuersinn", true),
                                new Figurmenue.Meisterstufe(2, "Meister", "300", 10,
                                        "Aderabbau", false))))), "bergmann");
        String bild = String.valueOf(t);
        assertTrue(bild.contains(MenueSatz.MB_STUFE_GEBAUT.toString()), bild);
        assertTrue(bild.contains(MenueSatz.MB_STUFE_ERKLAERUNG.toString()), bild);
    }
    @Test
    @DisplayName("6 - Chatflut: Geste schweigt bei Stufe fehlt und nicht gebaut; Befehl und Abklingzeit reden")
    void gesteSchweigt() {
        berufe = Set.of("bergmann", "jaeger");
        stufen = Map.of("bergmann", 0, "jaeger", 3);
        Faehigkeiten f = baue();
        Faehigkeitswache wache = new Faehigkeitswache(f, wer -> berufe,
                Clock.fixed(T0, ZoneOffset.UTC), (was, ticks) -> { });
        wache.klick(cara.spieler(), true, "iron_pickaxe");
        assertEquals(List.of(), cara.chatBild(), "Stufe fehlt: stumm");
        // Seit J4g ist jede Art gebaut - "nicht gebaut" bleibt als Regel der Geste stumm.
        assertTrue(Faehigkeiten.stummBeiGeste(Faehigkeitsregel.Grund.NICHT_GEBAUT));
        berufe = Set.of("bergmann", "jaeger");
        stufen = Map.of("bergmann", 0, "jaeger", 3);
        assertEquals(Faehigkeitsregel.Grund.STUFE_FEHLT,
                f.aktiviere(cara.spieler(), Faehigkeitsart.ERZSPUERSINN).grund());
        assertEquals(1, cara.chatBild().size(), "der Befehl sagt es");
        cara.vergessen();
        stufen = Map.of("bergmann", 1);
        hand.bereit.put(Faehigkeitsart.ERZSPUERSINN, T0.plusSeconds(60));
        wache.klick(cara.spieler(), true, "iron_pickaxe");
        assertEquals(1, cara.chatBild().size(), "Abklingzeit bleibt hoerbar");
        assertTrue(hand.taten.isEmpty());
    }

    /** Eine Zuordnung mit einer GEBAUTEN Art auf Stufe 3 - sonst ist der Gut-Fall unerreichbar. */
    private static Berufsstufenwerte mitStufeDrei() {
        Faehigkeitswerte v = Faehigkeitswerte.VORGABE;
        return new Berufsstufenwerte(true, Berufsstufenwerte.VORGABE.stufen(),
                new Faehigkeitswerte(Map.of("bergmann", Map.of(3, Faehigkeitsart.ERZSPUERSINN)),
                        v.werkzeug(), v.nurLinks(), v.einstellungen()));
    }

    @Test
    @DisplayName("7 - Schleichen+F: Stufe 2 und Abklingzeit lassen tauschen, Stufe 3 frei bricht ab und wirkt")
    void tauschGeste() {
        berufe = Set.of("bergmann");
        stufen = Map.of("bergmann", 2);
        Faehigkeitswache wache = new Faehigkeitswache(baue(mitStufeDrei()), wer -> berufe,
                Clock.fixed(T0, ZoneOffset.UTC), (was, ticks) -> { });
        assertFalse(wache.tausch(cara.spieler(), "iron_pickaxe"), "Stufe 2: F tauscht");
        assertEquals(List.of(), cara.chatBild());
        stufen = Map.of("bergmann", 3);
        hand.bereit.put(Faehigkeitsart.ERZSPUERSINN, T0.plusSeconds(60));
        assertFalse(wache.tausch(cara.spieler(), "iron_pickaxe"), "Abklingzeit: F tauscht");
        assertTrue(hand.taten.isEmpty());
        hand.bereit.clear();
        assertFalse(wache.tausch(cara.spieler(), "stick"), "kein Werkzeug: F tauscht");
        assertTrue(wache.tausch(cara.spieler(), "iron_pickaxe"), "Stufe 3 frei: abgebrochen");
        assertEquals("starte erzspuersinn", hand.taten.get(0));
    }

    @Test
    @DisplayName("8 - Ende-Haken traegt den Grund: Ablauf, Tod, Abbruch")
    void endgrund() {
        Faehigkeiten f = baue();
        f.aktiviere(cara.spieler(), Faehigkeitsart.ERZSPUERSINN);
        f.beende(cara.spieler(), Faehigkeitsart.ERZSPUERSINN, Faehigkeiten.Endgrund.ABBRUCH);
        assertTrue(hand.taten.contains("beende erzspuersinn ABBRUCH"), hand.taten.toString());
        f.beendeAlle(cara.spieler(), Faehigkeiten.Endgrund.WELTWECHSEL);
        assertTrue(hand.taten.contains("beende glueckskoeder WELTWECHSEL"), hand.taten.toString());
    }

    @Test
    @DisplayName("9 - Kettenmerker: Anteil gilt genau waehrend der Tat, auch bei einem Wurf")
    void kettenmerker() {
        org.bukkit.plugin.Plugin stumm = (org.bukkit.plugin.Plugin) java.lang.reflect.Proxy
                .newProxyInstance(org.bukkit.plugin.Plugin.class.getClassLoader(),
                        new Class<?>[] {org.bukkit.plugin.Plugin.class}, (o, m, x) -> null);
        Kettenabbau k = new Kettenabbau(stumm, baue(), b -> false);
        UUID id = cara.kennung();
        assertEquals(100, k.anteil(id));
        assertTrue(k.brich(id, 40, () -> k.anteil(id) == 40 && k.imEigenenAbbau(id)));
        assertEquals(100, k.anteil(id));
        assertFalse(k.imEigenenAbbau(id));
        try {
            k.brich(id, 0, () -> {
                throw new IllegalStateException("Probe");
            });
        } catch (IllegalStateException erwartet) {
            // gewollt
        }
        assertEquals(100, k.anteil(id));
    }
    @Test
    @DisplayName("10 - Mitfahrer mit Aufruf: das Plugin setzt Kettenanteil, Ende-Haken und Kaufort")
    void mitfahrerGesetzt() {
        String plugin = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("FreimarkenPlugin.java")));
        for (String aufruf : List.of("verdienstwache.setzeKettenanteil(kettenabbau::anteil)",
                "hand.setzeKette(kettenabbau)", "registerEvents(kettenabbau, this)",
                "berufsbefehle.setzeKaufort(kaufort)")) {
            assertTrue(plugin.contains(aufruf), aufruf);
        }
        String kette = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Kettenabbau.java")));
        assertTrue(kette.contains("wer.breakBlock(b)"), "breakBlock ist der EINE Weg");
        assertFalse(kette.contains("breakNaturally") || kette.contains(".setType("),
                "nie am Ereignis vorbei");
    }
}
