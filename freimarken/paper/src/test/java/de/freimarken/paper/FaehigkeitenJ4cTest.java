package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsstufenwerte;
import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitsregel;
import de.freimarken.kern.Faehigkeitswerte;
import de.freimarken.kern.Lockregel;
import de.freimarken.kern.Wachstumsregel;
import java.io.StringReader;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** J4b-2: Lockruf, Feldwerkbank und die drei Befunde des Gutachtens J4a [08.12.2026]. */
class FaehigkeitenJ4cTest {

    private static final Instant T0 = Instant.parse("2026-12-08T12:00:00Z");

    /** Eine Hand, die mitschreibt; Lage und Vorab-Antwort einstellbar. */
    private static final class Hand implements Faehigkeiten.Hand {
        final Map<Faehigkeitsart, Instant> bereit = new EnumMap<>(Faehigkeitsart.class);
        final List<String> taten = new ArrayList<>();
        Faehigkeitsregel.Lage lage = new Faehigkeitsregel.Lage(true, false, true);
        BerufSatz nein;

        @Override
        public Instant bereitAb(Player wer, Faehigkeitsart art) {
            return bereit.get(art);
        }

        @Override
        public void merkeBereitAb(Player wer, Faehigkeitsart art, Instant ab) {
            bereit.put(art, ab);
            taten.add("merke " + art.schluessel());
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
        }

        @Override
        public BerufSatz vorab(Player wer, Faehigkeitsart art, Faehigkeitswerte.Einstellung e) {
            taten.add("vorab " + art.schluessel());
            return nein;
        }

        @Override
        public void waehle(Player wer, Faehigkeitsart art, String wahl) {
            taten.add("waehle " + art.schluessel() + " " + wahl);
        }
    }

    private final Hand hand = new Hand();
    private final Spielerprobe cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(3));

    private Faehigkeiten baue(String beruf) {
        return new Faehigkeiten(() -> Berufsstufenwerte.VORGABE, wer -> Set.of(beruf),
                wer -> Map.of(beruf, 3), (UUID wer, Instant j) -> false,
                Clock.fixed(T0, ZoneOffset.UTC), Sprachprobe.spracheAusDemJar(), hand);
    }

    private static Lockregel.Tier<String> tier(String name, String art, boolean haustier,
                                               boolean fahrzeug, boolean leihgabe,
                                               boolean figur, double abstand) {
        return new Lockregel.Tier<>(name, art, haustier, fahrzeug, leihgabe, figur, abstand);
    }

    @Test
    @DisplayName("1 - Lockruf-Auswahl: jedes Merkmal faellt einzeln heraus, das Gegenbeispiel kommt an")
    void lockAuswahl() {
        List<String> kuehe = List.of("cow", "sheep");
        // Das Gegenbeispiel: ein freies Rind am erlaubten Ort - es kommt.
        Lockregel.Tier<String> frei = tier("frei", "cow", false, false, false, false, 4.0);
        assertEquals(List.of("frei"), Lockregel.auswahl(List.of(frei), "cow", kuehe, 12,
                t -> true));
        // Je ein Merkmal - sonst gleich, und NUR dieses haelt es fern.
        for (Lockregel.Tier<String> t : List.of(
                tier("haustier", "cow", true, false, false, false, 1.0),
                tier("fahrzeug", "cow", false, true, false, false, 1.0),
                tier("leihgabe", "cow", false, false, true, false, 1.0),
                tier("figur", "cow", false, false, false, true, 1.0),
                tier("schaf", "sheep", false, false, false, false, 1.0))) {
            assertEquals(List.of("frei"), Lockregel.auswahl(List.of(t, frei), "cow", kuehe, 12,
                    x -> true), t.wesen());
        }
        // Fremder Grund (darf = false) am Ort des Tiers.
        assertEquals(List.of("frei"), Lockregel.auswahl(List.of(
                tier("fremd", "cow", false, false, false, false, 1.0), frei), "cow", kuehe, 12,
                x -> !x.wesen().equals("fremd")));
        // Eine Art ausserhalb der Liste ruft nichts, auch wenn die Tiere frei sind.
        assertEquals(List.of(), Lockregel.auswahl(List.of(
                tier("zombie", "zombie", false, false, false, false, 1.0)), "zombie", kuehe, 12,
                x -> true));
    }

    @Test
    @DisplayName("2 - Lockruf: hoechstens nimmt die naechsten; darf wird nur bis zur vollen Zahl gefragt")
    void lockHoechstens() {
        List<Lockregel.Tier<String>> tiere = List.of(
                tier("weit", "cow", false, false, false, false, 100.0),
                tier("nah", "cow", false, false, false, false, 1.0),
                tier("mitte", "cow", false, false, false, false, 25.0));
        List<String> gefragt = new ArrayList<>();
        assertEquals(List.of("nah", "mitte"), Lockregel.auswahl(tiere, "cow", List.of("cow"), 2,
                t -> gefragt.add(t.wesen())));
        assertEquals(List.of("nah", "mitte"), gefragt);
        assertEquals(1.25, Lockregel.tempo(125), 1e-9);
    }

    @Test
    @DisplayName("3 - Lockruf-Absage vor dem Start: keine Abklingzeit, kein Start, ein Satz")
    void lockVorab() {
        Faehigkeiten f = baue("jaeger");
        hand.nein = BerufSatz.FAEHIGKEIT_LOCKRUF_ORT;
        assertNull(f.aktiviere(cara.spieler(), Faehigkeitsart.LOCKRUF));
        assertEquals(List.of("vorab lockruf"), hand.taten);
        assertFalse(f.wirkt(cara.kennung(), Faehigkeitsart.LOCKRUF));
        assertEquals(1, cara.chatBild().size(), cara.chatBild().toString());
        // Das Gegenbeispiel: ohne Absage startet er und merkt die Abklingzeit.
        hand.nein = null;
        hand.taten.clear();
        assertEquals(Faehigkeitsregel.Grund.GUT, f.aktiviere(cara.spieler(),
                Faehigkeitsart.LOCKRUF).grund());
        assertEquals(List.of("vorab lockruf", "merke lockruf", "starte lockruf"), hand.taten);
        f.beendeAlle(cara.spieler(), Faehigkeiten.Endgrund.WELTWECHSEL);
        assertTrue(hand.taten.contains("beende lockruf WELTWECHSEL"), hand.taten.toString());
    }

    @Test
    @DisplayName("4 - Feldwerkbank: waehrend der Dauer oeffnet die Geste erneut ohne neue Abklingzeit")
    void feldwerkbankErneut() {
        Faehigkeiten f = baue("baumeister");
        assertTrue(f.aktiviere(cara.spieler(), Faehigkeitsart.FELDWERKBANK).gut());
        Instant ab = hand.bereit.get(Faehigkeitsart.FELDWERKBANK);
        hand.taten.clear();
        assertTrue(f.aktiviere(cara.spieler(), Faehigkeitsart.FELDWERKBANK, true).gut());
        assertEquals(List.of("starte feldwerkbank"), hand.taten, "nur neu oeffnen");
        assertEquals(ab, hand.bereit.get(Faehigkeitsart.FELDWERKBANK));
        // Gegenprobe: eine andere Art sagt "wirkt schon".
        Faehigkeiten g = baue("jaeger");
        assertEquals(Faehigkeitsregel.Grund.GUT, g.aktiviere(cara.spieler(),
                Faehigkeitsart.LOCKRUF).grund());
        assertEquals(Faehigkeitsregel.Grund.LAEUFT, g.aktiviere(cara.spieler(),
                Faehigkeitsart.LOCKRUF).grund());
    }

    @Test
    @DisplayName("5 - Feldwerkbank-Wahl: nur Arten der Liste; ohne Wirkung durch denselben Riegel (Altfurt sperrt)")
    void feldwerkbankWahl() {
        Faehigkeiten f = baue("baumeister");
        hand.lage = new Faehigkeitsregel.Lage(true, true, true);
        assertEquals(Faehigkeitsregel.Grund.FRIEDEN, f.waehle(cara.spieler(),
                Faehigkeitsart.FELDWERKBANK, "werkbank").grund());
        assertFalse(hand.taten.stream().anyMatch(x -> x.startsWith("waehle")), hand.taten
                .toString());
        hand.lage = new Faehigkeitsregel.Lage(true, false, true);
        assertNull(f.waehle(cara.spieler(), Faehigkeitsart.FELDWERKBANK, "amboss"));
        assertNull(f.waehle(cara.spieler(), Faehigkeitsart.LOCKRUF, "werkbank"));
        assertFalse(hand.taten.stream().anyMatch(x -> x.startsWith("waehle")));
        assertTrue(f.waehle(cara.spieler(), Faehigkeitsart.FELDWERKBANK, "webstuhl").gut());
        assertEquals("waehle feldwerkbank webstuhl", hand.taten.get(hand.taten.size() - 1));
        hand.taten.clear();
        assertTrue(f.waehle(cara.spieler(), Faehigkeitsart.FELDWERKBANK, "steinsaege").gut());
        assertEquals(List.of("waehle feldwerkbank steinsaege"), hand.taten,
                "wirkt schon: keine zweite Abklingzeit, nur die Wahl");
        f.beendeAlle(cara.spieler(), Faehigkeiten.Endgrund.WELTWECHSEL);
        assertTrue(hand.taten.contains("beende feldwerkbank WELTWECHSEL"));
    }

    @Test
    @DisplayName("6 - Wahlmenue: feste Faecher, tippt den Befehl mit der Wahl; nur Arten der Liste")
    void wahltafel() {
        Menuetafel t = Faehigkeitswirkung.wahltafel(Faehigkeitsart.WERKBANKARTEN);
        assertEquals(3, t.eintraege().size());
        assertEquals("beruf faehigkeit feldwerkbank werkbank", t.imFach(2).get().befehl());
        assertEquals("beruf faehigkeit feldwerkbank steinsaege", t.imFach(4).get().befehl());
        assertEquals("beruf faehigkeit feldwerkbank webstuhl", t.imFach(6).get().befehl());
        assertEquals("stonecutter", t.imFach(4).get().gegenstand());
        Menuetafel nur = Faehigkeitswirkung.wahltafel(List.of("webstuhl"));
        assertEquals(1, nur.eintraege().size());
        assertEquals("loom", nur.imFach(6).get().gegenstand());
    }

    @Test
    @DisplayName("7 - Leser: tiere und arten nur aus ihrer Obermenge; Netherwarze erlaubt, aber nicht in der Vorgabe")
    void leser() {
        List<String> klagen = new ArrayList<>();
        Faehigkeitswerte w = Faehigkeitsliste.lies(YamlConfiguration.loadConfiguration(
                new StringReader("""
                        berufsstufen:
                          werte:
                            lockruf: { tiere: [cow, villager, zombie, horse, goat] }
                            feldwerkbank: { arten: [werkbank, amboss] }
                            erntesegen: { pflanzen: [wheat, nether_wart, melon_stem] }
                        """)), FaehigkeitslisteTest.BERUFE, klagen, new ArrayList<>());
        assertEquals(List.of("cow", "goat"), w.einstellung(Faehigkeitsart.LOCKRUF).liste());
        assertEquals(List.of("werkbank"), w.einstellung(Faehigkeitsart.FELDWERKBANK).liste());
        assertEquals(List.of("wheat", "nether_wart"), w.einstellung(Faehigkeitsart.ERNTESEGEN)
                .liste());
        for (String weg : List.of("villager", "zombie", "horse", "amboss", "melon_stem")) {
            assertTrue(klagen.stream().anyMatch(k -> k.contains("\"" + weg + "\"")), weg);
        }
        assertEquals(5, klagen.size(), klagen.toString());
        assertFalse(Faehigkeitsart.GIESSKANNE.vorgabeListe().contains("nether_wart"));
        assertFalse(Faehigkeitsart.ERNTESEGEN.vorgabeListe().contains("nether_wart"));
        assertTrue(Wachstumsregel.FELDFRUECHTE.contains("nether_wart"));
        for (String tier : Faehigkeitsart.LOCKTIERE) {
            assertFalse(List.of("villager", "iron_golem", "horse", "donkey", "llama", "zombie")
                    .contains(tier), tier);
        }
    }

    @Test
    @DisplayName("8 - Tafel: Pfadsuche statt Versetzen, Bauwache an Tier und Rufer, Haustier-Frage, Naht, Ende-Haken, Befunde verdrahtet")
    void tafel() {
        String wirkung = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Faehigkeitswirkung.java")));
        assertFalse(wirkung.contains("teleport"), "nie versetzen");
        for (String muss : List.of("getPathfinder().moveTo(wer, tempo)",
                "darf.test(wer, wer.getLocation())", "darf.test(wer, t.wesen().getLocation())",
                "Verdienstwache.istHaustier(m), m.isInsideVehicle()",
                "Leihgaben.istLeihgabe(m), Ortsfiguren.istFigur(m)",
                "b.checkReachable(false)", "MenuType.CRAFTING.builder()",
                "MenuType.STONECUTTER.builder()", "MenuType.LOOM.builder()")) {
            assertTrue(wirkung.contains(muss), muss);
        }
        // MenuType steht NUR in der Naht (ueberBukkit) - sonst wirft eine Probe ohne Server.
        assertEquals(3, wirkung.split("MenuType\\.", -1).length - 1);
        int beende = wirkung.indexOf("void beende(Player wer, Faehigkeitsart art)");
        int naechste = wirkung.indexOf("BerufSatz vorab(", beende);
        String haken = wirkung.substring(beende, naechste);
        assertTrue(haken.contains("stoppeRuf(id)") && haken.contains("wer.closeInventory()")
                && haken.contains("offen.remove(id)"), haken);
        // Die Werkbank-Reparatursperre fragt keinen Ort - gilt also in der Feldwerkbank.
        String werkstatt = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Werkstattwache.java")));
        int basteln = werkstatt.indexOf("public void beimBasteln(PrepareItemCraftEvent");
        String rumpf = werkstatt.substring(basteln, werkstatt.indexOf("public void",
                basteln + 10));
        assertTrue(rumpf.contains("Weg.WERKBANK_REPARATUR") && rumpf.contains("isRepair()"));
        assertFalse(rumpf.contains("getLocation") || rumpf.contains("getWorld"), rumpf);
        // Befunde J4a: Beute an der Stundenmenge, Aufraeumen beim Start und beim Abschalten.
        String hand = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Faehigkeitshand.java")));
        // [P44] Die Riegel stehen jetzt in der Zweigwahl fuer Saubere und Reiche Beute.
        assertTrue(hand.contains("beutezweig(stundeVoll.test(wer.getUniqueId()),"));
        String plugin = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("FreimarkenPlugin.java")));
        assertTrue(plugin.contains("hand.setzeStundeVoll(wer -> verdienstbuch.stundeVoll(wer,"));
        int aus = plugin.indexOf("public void onDisable() {");
        int ende = plugin.indexOf("faehigkeiten.beendeAlle(p, Faehigkeiten.Endgrund.ABMELDEN)",
                aus);
        int bank = plugin.indexOf("bankfachfenster.schliesseAlle()", aus);
        assertTrue(aus > 0 && ende > aus && ende < bank, "Faehigkeiten VOR allem Abbau");
        int ein = plugin.indexOf("private void richteFaehigkeitenEin(");
        int start = plugin.indexOf("faehigkeiten.beendeAlle(p, Faehigkeiten.Endgrund.BEITRITT)",
                ein);
        assertTrue(ein > 0 && start > ein && start < plugin.indexOf("private String weltnameZu("),
                "Reste beim Start raeumen");
        assertTrue(plugin.contains("hand.wirkung().setzeMenue(new Menuehand(sprache,"));
    }
}
