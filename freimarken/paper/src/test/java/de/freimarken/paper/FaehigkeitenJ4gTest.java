package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsstufenwerte;
import de.freimarken.kern.Blockort;
import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitsregel;
import de.freimarken.kern.Faehigkeitswerte;
import de.freimarken.kern.Geruestliste;
import de.freimarken.kern.Geruestregister;
import de.freimarken.kern.SpeicherBlockmarken;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** J4g: das Geruest des Baumeisters und der Grubenlicht-Takt nach der Uhr [08.12.2026]. */
class FaehigkeitenJ4gTest {

    private static final Instant T0 = Instant.parse("2026-12-08T12:00:00Z");
    private static final UUID WELT = new UUID(7L, 7L);
    private static final UUID BAUER = new UUID(1L, 2L);

    /** Eine Uhr, die die Probe weiterdreht. */
    private static final class Uhr extends Clock {
        Instant jetzt = T0;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }

    /** Eine Hand, die mitschreibt; Lage einstellbar. */
    private static final class Hand implements Faehigkeiten.Hand {
        final List<String> taten = new ArrayList<>();
        Faehigkeitsregel.Lage lage = new Faehigkeitsregel.Lage(true, false, true, "marktstadt");
        BerufSatz nein;

        @Override
        public Instant bereitAb(Player wer, Faehigkeitsart art) {
            return null;
        }

        @Override
        public void merkeBereitAb(Player wer, Faehigkeitsart art, Instant ab) {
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
    }

    private final Hand hand = new Hand();
    private final Uhr uhr = new Uhr();
    private final Spielerprobe cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(4));

    private Faehigkeiten baue(String beruf, int stufe) {
        return new Faehigkeiten(() -> Berufsstufenwerte.VORGABE, wer -> Set.of(beruf),
                wer -> Map.of(beruf, stufe), (UUID wer, Instant j) -> false, uhr,
                Sprachprobe.spracheAusDemJar(), hand);
    }

    private static String quelle(String name) {
        for (java.nio.file.Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }

    @Test
    @DisplayName("1 - Grubenlicht: der Takt endet, sobald die Art nach der UHR nicht mehr wirkt")
    void grubenlichtNachDerUhr() {
        Faehigkeiten f = baue("bergmann", 3);
        UUID id = cara.spieler().getUniqueId();
        assertFalse(Faehigkeitswirkung.taktLaeuft(true, f, id), "vor der Aktivierung");
        assertTrue(f.aktiviere(cara.spieler(), Faehigkeitsart.GRUBENLICHT).gut());
        assertTrue(Faehigkeitswirkung.taktLaeuft(true, f, id), "waehrend der Dauer");
        assertFalse(Faehigkeitswirkung.taktLaeuft(false, f, id), "abgemeldet");
        assertFalse(Faehigkeitswirkung.taktLaeuft(true, null, id), "ohne Faehigkeiten");
        // Die Dauer ist um - auch wenn der Ablauf nach Ticks (laufAus) noch nicht kam.
        uhr.jetzt = T0.plusSeconds(Faehigkeitsart.GRUBENLICHT.vorgabeDauer());
        assertFalse(Faehigkeitswirkung.taktLaeuft(true, f, id), "nach der Dauer");
        // Und der Takt fragt genau das.
        String q = quelle("Faehigkeitswirkung.java");
        assertTrue(q.contains("if (!taktLaeuft(wer.isOnline(), faehigkeiten, id)) {"));
    }

    @Test
    @DisplayName("2 - Register: Ort und Eintrag kommen aus dem Chunkfeld zurueck, auch negativ")
    void registerPacken() {
        for (int[] o : new int[][] {{0, 0, 0}, {-1, -64, -1}, {29_999_999, 319, -29_999_999},
            {-30_000_000, -2048, 15}, {17, 2047, -33}}) {
            long ort = Geruestliste.ort(o[0], o[1], o[2]);
            assertEquals(o[0], Geruestliste.x(ort));
            assertEquals(o[1], Geruestliste.y(ort));
            assertEquals(o[2], Geruestliste.z(ort));
        }
        Geruestliste.Eintrag a = new Geruestliste.Eintrag(Geruestliste.ort(-5, 70, 9), 1000L,
                601_000L, BAUER);
        Geruestliste.Eintrag b = new Geruestliste.Eintrag(Geruestliste.ort(3, -61, -40), 5L, 6L,
                new UUID(-3L, 9L));
        long[] feld = Geruestliste.packe(List.of(a, b));
        assertEquals(2 * Geruestliste.BREITE, feld.length);
        assertEquals(List.of(a, b), Geruestliste.entpacke(feld));
        // Ein abgerissener Rest faellt weg, ein fehlendes Feld ist leer.
        long[] kurz = java.util.Arrays.copyOf(feld, feld.length - 1);
        assertEquals(List.of(a), Geruestliste.entpacke(kurz));
        assertEquals(List.of(), Geruestliste.entpacke(null));
    }

    @Test
    @DisplayName("3 - Register: Eintragen, Neustart (aus dem Feld laden), Entladen, Streichen")
    void registerLaden() {
        Geruestregister r = new Geruestregister();
        long[] feld = r.registriere(WELT, 17, 64, -3, 0L, 600_000L, BAUER);
        assertTrue(r.ist(WELT, 17, 64, -3));
        assertFalse(r.ist(WELT, 17, 65, -3), "nur der eine Block");
        assertFalse(r.ist(new UUID(8L, 8L), 17, 64, -3), "nur in seiner Welt");
        // Neustart: ein neues Abbild, gefuellt aus dem Chunkfeld.
        Geruestregister neu = new Geruestregister();
        Geruestregister.Chunk c = Geruestregister.Chunk.von(WELT, 17, -3);
        assertEquals(new Geruestregister.Chunk(WELT, 1, -1), c);
        neu.lade(c, feld);
        assertEquals(BAUER, neu.eintrag(WELT, 17, 64, -3).besitzer());
        neu.entlade(c);
        assertFalse(neu.ist(WELT, 17, 64, -3), "entladen = vergessen (das Feld bleibt im Chunk)");
        neu.lade(c, feld);
        assertNull(neu.vergiss(WELT, 17, 64, -3, 100), "leer: der Schluessel geht");
        assertEquals(0, neu.anzahl());
    }

    @Test
    @DisplayName("4 - Ablauf: JEDER Block einzeln nach seiner Zeit, oben zuerst; nach Neustart beim Laden")
    void ablauf() {
        Geruestregister r = new Geruestregister();
        r.registriere(WELT, 0, 64, 0, 0L, 1000L, BAUER);
        r.registriere(WELT, 0, 65, 0, 10L, 1010L, BAUER);
        long[] feld = r.registriere(WELT, 0, 66, 0, 500L, 1500L, BAUER);
        assertEquals(List.of(), r.faellig(999L));
        assertEquals(List.of(64), r.faellig(1000L).stream().map(x -> x.eintrag().y()).toList());
        assertEquals(List.of(65, 64), r.faellig(1010L).stream().map(x -> x.eintrag().y())
                .toList(), "oben zuerst");
        assertEquals(3, r.faellig(2000L).size());
        // Neustart nach langer Pause: beim Laden des Chunks ist alles faellig.
        Geruestregister neu = new Geruestregister();
        Geruestregister.Chunk c = Geruestregister.Chunk.von(WELT, 0, 0);
        neu.lade(c, feld);
        assertEquals(List.of(66, 65, 64), neu.faellig(c, 99_000L).stream()
                .map(x -> x.eintrag().y()).toList());
        // Der Takt fragt die Uhr, die Lebenszeit kommt aus den Werten.
        String q = quelle("Geruestwache.java");
        assertTrue(q.contains("nun + werte().zahl(\"lebenszeit\") * 1000L"));
        assertTrue(q.contains("raeume(register.faellig(jetzt.getAsLong()));"));
        assertTrue(q.contains("raeume(register.faellig(k, jetzt.getAsLong()))"));
    }

    @Test
    @DisplayName("5 - Rueckgabe: nur Rueckgabe an, Faehigkeit wirkt, Block DIESES Einsatzes")
    void rueckgabe() {
        Geruestliste.Eintrag e = new Geruestliste.Eintrag(1L, 5_000L, 9_000L, BAUER);
        assertTrue(Geruestliste.zurueck(e, true, true, 5_000L), "Gegenbeispiel kommt an");
        assertFalse(Geruestliste.zurueck(e, false, true, 5_000L), "Rueckgabe aus");
        assertFalse(Geruestliste.zurueck(e, true, false, 5_000L), "Faehigkeit vorbei");
        assertFalse(Geruestliste.zurueck(e, true, true, null), "kein Einsatz");
        assertFalse(Geruestliste.zurueck(e, true, true, 5_001L), "Block eines frueheren Einsatzes");
    }

    @Test
    @DisplayName("6 - Kein Drop: Rueckhalt am Ort und darunter, fuer diesen und den letzten Tick")
    void keinDrop() {
        Geruestregister r = new Geruestregister();
        r.registriere(WELT, 4, 70, 4, 0L, 1L, BAUER);
        assertTrue(r.haeltZurueck(WELT, 4, 70, 4, 50), "steht noch");
        // Ein echtes Stueck UNTER einem stehenden Leih-Block faellt normal (Gutachten).
        assertFalse(r.haeltZurueck(WELT, 4, 69, 4, 50), "darunter haelt nur eben");
        assertFalse(r.haeltZurueck(WELT, 4, 68, 4, 50));
        assertFalse(r.haeltZurueck(WELT, 5, 70, 4, 50), "Nachbar");
        r.vergiss(WELT, 4, 70, 4, 50);
        assertTrue(r.haeltZurueck(WELT, 4, 70, 4, 50), "eben gestrichen");
        assertTrue(r.haeltZurueck(WELT, 4, 70, 4, 51), "und im naechsten Tick");
        assertTrue(r.haeltZurueck(WELT, 4, 69, 4, 51), "darunter mit Tickgrenze");
        assertFalse(r.haeltZurueck(WELT, 4, 69, 4, 52), "darunter danach frei");
        // Der Rueckhalt am Erscheinen: nur ein Stapel der Menge 1 (Truhe, Tod: mehr).
        assertTrue(r.haeltZurueck(WELT, 4, 70, 4, 51, 1), "ein Stueck gehalten");
        assertFalse(r.haeltZurueck(WELT, 4, 70, 4, 51, 64), "Truheninhalt faellt");
        assertFalse(r.haeltZurueck(WELT, 4, 70, 4, 52), "danach wieder frei");
        r.raeumeEben(52);
        assertFalse(r.haeltZurueck(WELT, 4, 70, 4, 50), "geraeumt");
        // Die Ereignisse, die einen Drop tragen, nehmen ihn heraus.
        String q = quelle("Geruestwache.java");
        assertTrue(q.contains("ereignis.setDropItems(false);"));
        assertTrue(q.contains("ereignis.setWillDrop(false);"));
        assertTrue(q.contains("fall.setDropItem(false);"));
        assertTrue(q.contains("getThrower() != null"), "ein geworfenes eigenes Geruest bleibt");
    }

    @Test
    @DisplayName("6b - Sanfter Fall: Umkreis 2 und die Saeule darueber, nur bei Verschwinden und Zerfall")
    void sanfterFall() {
        // Block auf 10/70/10.
        assertTrue(Geruestregister.betroffen(10, 70, 10, 10.5, 140.0, 10.5, 2), "hoch darueber");
        assertTrue(Geruestregister.betroffen(10, 70, 10, 12.9, 71.0, 8.1, 2), "Rand des Umkreises");
        assertTrue(Geruestregister.betroffen(10, 70, 10, 10.5, 68.0, 10.5, 2), "zwei darunter");
        assertFalse(Geruestregister.betroffen(10, 70, 10, 10.5, 67.9, 10.5, 2), "tiefer");
        assertFalse(Geruestregister.betroffen(10, 70, 10, 13.0, 71.0, 10.5, 2), "drei daneben");
        assertFalse(Geruestregister.betroffen(10, 70, 10, 10.5, 71.0, 7.9, 2), "drei daneben, z");
        assertEquals(6, Faehigkeitswerte.Einstellung.vorgabe(Faehigkeitsart.GERUEST)
                .zahl("sanfter-fall"));
        String q = quelle("Geruestwache.java");
        assertEquals(3, q.split("sanfterFall[(]", -1).length - 1,
                "Deklaration, entferne und beimZerfall");
        String entferne = q.substring(q.indexOf("private void entferne(Block b)"),
                q.indexOf("static final int UMKREIS"));
        assertTrue(entferne.contains("sanfterFall(b);"));
        String zerfall = q.substring(q.indexOf("public void beimZerfall("),
                q.indexOf("public void beimWandel("));
        assertTrue(zerfall.contains("sanfterFall(ereignis.getBlock());"));
        String abbau = q.substring(q.indexOf("public void beimAbbau("),
                q.indexOf("public void beimFallenlassen("));
        assertFalse(abbau.contains("sanfterFall"), "Abbau von Hand gibt keinen");
        assertTrue(q.contains("ding.getItemStack().getAmount())"), "Menge am Rueckhalt");
    }

    @Test
    @DisplayName("7 - Jede Tat der Tabelle 3 hat ihren Hoerer an der Geruestwache, und sie ist angemeldet")
    void hoerer() {
        Set<String> da = new TreeSet<>();
        for (Method m : Geruestwache.class.getDeclaredMethods()) {
            if (m.isAnnotationPresent(EventHandler.class)) {
                da.add(m.getParameterTypes()[0].getSimpleName());
            }
        }
        assertEquals(new TreeSet<>(List.of("BlockPlaceEvent", "BlockBreakEvent",
                "BlockDropItemEvent", "BlockDestroyEvent", "EntityChangeBlockEvent",
                "EntitySpawnEvent", "BlockPistonExtendEvent", "BlockPistonRetractEvent",
                "EntityExplodeEvent", "BlockExplodeEvent", "BlockBurnEvent", "ItemSpawnEvent",
                "ChunkLoadEvent", "ChunkUnloadEvent")), da);
        String p = quelle("FreimarkenPlugin.java");
        assertTrue(p.contains("registerEvents(geruestwache, this);"));
        assertTrue(p.contains("hand.setzeGeruest(geruestwache);"));
        assertTrue(p.contains("geruestwache.starte();"));
        String h = quelle("Faehigkeitshand.java");
        assertTrue(h.contains("g.gib(wer, e);") && h.contains("g.beende(wer);")
                && h.contains("g.vorab(wer)"), "Start, Ende-Haken und Vorab am Geruest");
    }

    @Test
    @DisplayName("8 - Kein Setzlohn fuer eine Leihgabe: markiert ja, gezahlt nein")
    void keinSetzlohn() {
        List<String> gezahlt = new ArrayList<>();
        SpeicherBlockmarken marken = new SpeicherBlockmarken();
        Setzwache w = new Setzwache(marken, Set.of("freimarken:marktstadt"),
                (wer, art, neue) -> gezahlt.add(art + " x" + neue), art -> false);
        Blockort ort = new Blockort("freimarken:marktstadt", 1, 70, 1);
        w.gesetzt(null, () -> Material.SCAFFOLDING, List.of(ort), true);
        assertTrue(marken.istMarkiert(ort), "markiert - Abbauen zahlt darum nichts");
        assertEquals(List.of(), gezahlt, "geliehen: kein Setzlohn");
        // Gegenbeispiel: derselbe Weg OHNE Leihgabe zahlt.
        Blockort zwei = new Blockort("freimarken:marktstadt", 2, 70, 1);
        w.gesetzt(null, () -> Material.SCAFFOLDING, List.of(zwei), false);
        assertEquals(List.of("SCAFFOLDING x1"), gezahlt);
        assertTrue(quelle("Setzwache.java").contains(
                "Leihgaben.istLeihgabe(ereignis.getItemInHand()));"));
    }

    @Test
    @DisplayName("9 - Riegel: gebaut, Welt eng (nie Farmwelt/Wolken), leere Liste = Vorgabe, Platz vorab")
    void riegel() {
        assertTrue(Faehigkeitsart.GERUEST.gebaut());
        Faehigkeitswerte.Einstellung v = Faehigkeitswerte.Einstellung.vorgabe(
                Faehigkeitsart.GERUEST);
        assertTrue(v.wirktIn("marktstadt"));
        for (String nie : List.of("kornmark", "hochwald", "stollenberg", "nether", "end",
                "vogtei", "wolkenwerder", "altfurt")) {
            assertFalse(v.wirktIn(nie), nie);
        }
        // Der EINE Riegel: in einer Farmwelt sagt aktiviere WELT und startet nichts.
        Faehigkeiten f = baue("baumeister", 1);
        hand.lage = new Faehigkeitsregel.Lage(true, false, true, "kornmark");
        assertEquals(Faehigkeitsregel.Grund.WELT,
                f.aktiviere(cara.spieler(), Faehigkeitsart.GERUEST).grund());
        assertFalse(hand.taten.contains("starte geruest"));
        // Kein Platz in der Leiste: Absage ohne Abklingzeit.
        hand.lage = new Faehigkeitsregel.Lage(true, false, true, "marktstadt");
        hand.nein = BerufSatz.FAEHIGKEIT_GERUEST_PLATZ;
        assertNull(f.aktiviere(cara.spieler(), Faehigkeitsart.GERUEST));
        assertEquals(List.of("vorab geruest"), hand.taten);
        hand.nein = null;
        assertTrue(f.aktiviere(cara.spieler(), Faehigkeitsart.GERUEST).gut());
        assertTrue(hand.taten.contains("starte geruest"));
        // Der Leser: leere Liste und fehlende Liste geben die enge Vorgabe, nie "ueberall".
        List<String> klagen = new ArrayList<>();
        Faehigkeitswerte w = Faehigkeitsliste.lies(YamlConfiguration.loadConfiguration(
                new StringReader("""
                        berufsstufen:
                          werte:
                            geruest: { stapel: 32, lebenszeit: 120, welten: [] }
                            messband: { welten: [] }
                        """)), FaehigkeitslisteTest.BERUFE, klagen, new ArrayList<>());
        Faehigkeitswerte.Einstellung g = w.einstellung(Faehigkeitsart.GERUEST);
        assertEquals(Faehigkeitsart.GERUEST.vorgabeWelten(), g.welten());
        assertEquals(32, g.zahl("stapel"));
        assertEquals(120, g.zahl("lebenszeit"));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.getFirst().contains("geruest.welten ist leer"));
        assertEquals(Set.of(), w.einstellung(Faehigkeitsart.MESSBAND).welten(),
                "andere Arten: leer = die Rahmenmenge wie bisher");
        // Leihstapel nur in die Schnellleiste.
        String[] voll = {"a", "b", "c", "d", "e", "f", "g", "h", "i", "", ""};
        assertEquals(-1, Leihgaben.freierPlatzInLeiste(voll, String::isEmpty));
        voll[4] = "";
        assertEquals(4, Leihgaben.freierPlatzInLeiste(voll, String::isEmpty));
        assertEquals(0, Leihgaben.freierPlatzInLeiste(new String[] {null, "x"},
                String::isEmpty));
    }

    @Test
    @DisplayName("10 - Lohnliste: scaffolding wird beklagt; das Material ist das der Leihgabe")
    void lohnKlage() {
        assertEquals(Material.SCAFFOLDING.name().toLowerCase(java.util.Locale.ROOT),
                Verdienstliste.GERUEST);
        assertEquals(Material.SCAFFOLDING, Leihgaben.material(Leihgaben.Stueck.GERUEST));
        String q = quelle("Verdienstliste.java");
        assertTrue(q.contains("if (GERUEST.equals(material.trim().toLowerCase(Locale.ROOT))) {"));
        assertArrayEquals(new long[0], Geruestliste.packe(List.of()));
    }
}
