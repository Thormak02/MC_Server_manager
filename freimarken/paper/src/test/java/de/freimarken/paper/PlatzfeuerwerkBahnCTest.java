package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikwerte;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Platzfeuerwerk [10.12.2026, C25]: Wellen und Musik am Festplatz waehrend eines
 * Stadtfests - ohne Server ueber die Naht (Buehne) und den Lieferanten der Feste.
 */
@DisplayName("C25: Feuerwerkswellen und Musik am Festplatz")
class PlatzfeuerwerkBahnCTest {

    private static final Instant BEGINN = Instant.parse("2026-12-10T18:00:00Z");
    private static final Instant ENDE = BEGINN.plusSeconds(3600);
    private static final String WELT = "freimarken:freistaedte";
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000002501");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000002502");

    private static Festablage.Fest fest(long id, Instant beginn, Instant ende) {
        return new Festablage.Fest(id, UUID.fromString("00000000-0000-0000-0000-00000000aaaa"),
                "Lindenau", "gross", 5000, WELT, 100, -60, 200, beginn, ende,
                Festablage.GEPLANT);
    }

    /** Die Buehne als Mitschrift - schreibt VOR dem Werfen mit. */
    private static final class Buehne implements Platzfeuerwerk.Buehne {
        final List<String> mitschrift = new ArrayList<>();
        /** Wo und wie laut jeder Klang spielte [C26] - neben der Mitschrift, die gleich bleibt. */
        final List<String> orte = new ArrayList<>();
        final Map<UUID, double[]> spieler = new HashMap<>();
        boolean geladen = true;
        boolean wirft;

        @Override
        public boolean geladen(String welt, int x, int z) {
            return geladen;
        }

        @Override
        public List<Platzfeuerwerk.Anwesend> spielerIn(String welt) {
            List<Platzfeuerwerk.Anwesend> da = new ArrayList<>();
            spieler.forEach((k, p) -> da.add(new Platzfeuerwerk.Anwesend(k, p[0], p[1], p[2])));
            return da;
        }

        @Override
        public void welle(String welt, int x, int y, int z, int raketen, List<String> farben) {
            mitschrift.add("welle " + welt + " " + x + " " + y + " " + z + " " + raketen + " "
                    + farben);
            if (wirft) {
                throw new IllegalStateException("Welt ist weg");
            }
        }

        @Override
        public void klang(UUID wer, String welt, double x, double y, double z, String klang,
                          float lautstaerke) {
            mitschrift.add("klang " + wer + " " + klang);
            orte.add(wer + " " + welt + " " + x + " " + y + " " + z + " laut " + lautstaerke);
        }

        @Override
        public void stille(UUID wer, String klang) {
            mitschrift.add("stille " + wer + " " + klang);
        }

        long zaehle(String anfang) {
            return mitschrift.stream().filter(z -> z.startsWith(anfang)).count();
        }
    }

    /** Fuehrt Sekunde fuer Sekunde und merkt, in welchen Sekunden eine Welle stieg. */
    private static final class Lauf {
        final Buehne buehne = new Buehne();
        final List<String> protokoll = new ArrayList<>();
        Instant jetzt;
        List<Festablage.Fest> feste;
        RuntimeException wurf;
        int gelesen;
        /**
         * Der Stadtschmuck je Kasse [C26] - je Kasse der Posten ihrer kartenfarbe (C27: die
         * Farbnaht liefert die Auswahl, die Farbe rechnet das Platzfeuerwerk) -, mit eigenem
         * Zaehler und eigenem Wurf.
         */
        Map<UUID, String> farben = Map.of();
        RuntimeException farbwurf;
        int farbenGelesen;
        Platzfeuerwerk.Werte werte = new Platzfeuerwerk.Werte(true, 30, 20, 5,
                List.of("#ff0000", "#00ff00"), 64, "", 185, true);
        final Platzfeuerwerk pf;
        /** [C27] Die Auftraege und Rueckwege der Attrappe - leer beim sofortigen Ausfuehrer. */
        final List<Runnable> auftraege = new ArrayList<>();
        final List<Runnable> rueckwege = new ArrayList<>();
        /** [C28] Wirft der Rueckweg (Plugin schon aus), wird er nicht vorgemerkt. */
        RuntimeException rueckwurf;
        /** [C28] Was eine Protokollzeile als Wurf mitbrachte - ein Stacktrace im Server. */
        final List<Throwable> anhaenge = new ArrayList<>();

        Lauf(Instant start, List<Festablage.Fest> feste) {
            this(start, feste, false);
        }

        /**
         * @param attrappe {@code false}: Auftrag und Rueckweg laufen sofort (wie vor C27);
         *                 {@code true}: sie warten in {@link #auftraege} und {@link #rueckwege}
         */
        Lauf(Instant start, List<Festablage.Fest> feste, boolean attrappe) {
            this.jetzt = start;
            this.feste = feste;
            Logger log = Logger.getAnonymousLogger();
            log.setUseParentHandlers(false);
            log.addHandler(new Handler() {
                @Override
                public void publish(LogRecord r) {
                    protokoll.add(r.getMessage());
                    if (r.getThrown() != null) {
                        anhaenge.add(r.getThrown());
                    }
                }

                @Override
                public void flush() {
                }

                @Override
                public void close() {
                }
            });
            Supplier<List<Festablage.Fest>> quelle = () -> {
                gelesen++;
                if (wurf != null) {
                    throw wurf;
                }
                return this.feste;
            };
            Supplier<Map<UUID, Map<Kosmetikart, String>>> auswahl = () -> {
                farbenGelesen++;
                if (farbwurf != null) {
                    throw farbwurf;
                }
                Map<UUID, Map<Kosmetikart, String>> je = new HashMap<>();
                farben.forEach((kasse, posten) ->
                        je.put(kasse, Map.of(Kosmetikart.KARTENFARBE, posten)));
                return je;
            };
            Platzfeuerwerk.Ausfuehrer ausfuehrer = new Platzfeuerwerk.Ausfuehrer() {
                @Override
                public void nebenher(Runnable auftrag) {
                    if (attrappe) {
                        auftraege.add(auftrag);
                    } else {
                        auftrag.run();
                    }
                }

                @Override
                public void zurueck(Runnable rueckweg) {
                    if (rueckwurf != null) {
                        throw rueckwurf;
                    }
                    if (attrappe) {
                        rueckwege.add(rueckweg);
                    } else {
                        rueckweg.run();
                    }
                }
            };
            pf = new Platzfeuerwerk(quelle,
                    new Platzfeuerwerk.Farbquelle(auswahl, () -> Kosmetikwerte.VORGABE),
                    () -> werte, () -> jetzt, buehne, ausfuehrer, log);
            buehne.spieler.put(ANNA, new double[] {110.5, -60, 200.5});
        }

        /** {@code sekunden} Schritte; gibt die Sekunden (ab Start) mit einer Welle. */
        List<Integer> laufe(int sekunden) {
            List<Integer> mit = new ArrayList<>();
            for (int s = 0; s < sekunden; s++) {
                long vorher = buehne.zaehle("welle");
                pf.schritt();
                if (buehne.zaehle("welle") > vorher) {
                    mit.add(s);
                }
                jetzt = jetzt.plusSeconds(1);
            }
            return mit;
        }
    }

    @Test
    @DisplayName("31qv-01 - vor Beginn keine Welle, im Fest genau alle welle-sekunden eine")
    void takt() {
        Lauf l = new Lauf(BEGINN.minusSeconds(10), List.of(fest(1, BEGINN, ENDE)));
        assertEquals(List.of(10, 30, 50, 70), l.laufe(80));
        assertEquals("welle freimarken:freistaedte 100 -60 200 5 [#ff0000, #00ff00]",
                l.buehne.mitschrift.get(0));
        assertEquals(List.of(), l.protokoll);
    }

    @Test
    @DisplayName("31qv-02 - nach dem Ende keine Welle, auch wenn der Speicher das Fest noch kennt")
    void ende() {
        Lauf l = new Lauf(ENDE.minusSeconds(15), List.of(fest(1, BEGINN, ENDE)));
        // Abgetastet in Sekunde 0, die zweite Welle waere in Sekunde 20 (nach dem Ende) faellig;
        // das naechste Abtasten erst in Sekunde 30.
        assertEquals(List.of(0), l.laufe(29));
        assertEquals(1, l.gelesen);
        assertEquals(1, l.buehne.zaehle("welle"));
    }

    @Test
    @DisplayName("31qv-03 - nach einer Absage (naechstes Abtasten) keine Welle mehr")
    void absage() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        assertEquals(List.of(0, 20), l.laufe(30));
        l.feste = List.of();
        assertEquals(List.of(), l.laufe(60));
    }

    @Test
    @DisplayName("31qv-04 - niemand im Umkreis oder Chunk nicht geladen: keine Welle")
    void umkreisUndChunk() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        // 64 Bloecke ist noch im Umkreis, 65 nicht.
        l.buehne.spieler.put(ANNA, new double[] {100.5 + 65, -60, 200.5});
        assertEquals(List.of(), l.laufe(45));
        l.buehne.spieler.put(ANNA, new double[] {100.5 + 64, -60, 200.5});
        assertEquals(List.of(15), l.laufe(20));
        l.buehne.geladen = false;
        assertEquals(List.of(), l.laufe(60));
        l.buehne.spieler.clear();
        l.buehne.geladen = true;
        assertEquals(List.of(), l.laufe(60));
    }

    @Test
    @DisplayName("31qv-05 - die Feste hoechstens einmal je abtasten-sekunden gelesen")
    void abtasten() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        l.laufe(90);
        assertEquals(3, l.gelesen);
        l.laufe(1);
        assertEquals(4, l.gelesen);
    }

    @Test
    @DisplayName("31qv-06 - ohne Festbuch (null) nichts, kein Wurf, keine Zeile")
    void ohneFestbuch() {
        Lauf l = new Lauf(BEGINN, null);
        assertEquals(List.of(), l.laufe(70));
        assertEquals(List.of(), l.buehne.mitschrift);
        assertEquals(List.of(), l.protokoll);
    }

    @Test
    @DisplayName("31qv-07 - werfende Welle: genau EINE Zeile je Fest, mit Fehlertyp")
    void wurfBeimZuenden() {
        Lauf l = new Lauf(BEGINN, List.of(fest(7, BEGINN, ENDE)));
        l.buehne.wirft = true;
        assertEquals(List.of(0, 20, 40, 60, 80), l.laufe(100));
        assertEquals(List.of("Platzfeuerwerk am Festplatz von Lindenau (Fest 7) gestoert -"
                + " IllegalStateException: Welt ist weg. Weitere Stoerungen dieses Fests stehen"
                + " nicht mehr im Protokoll."), l.protokoll);
    }

    @Test
    @DisplayName("31qv-08 - werfendes Abtasten: eine Zeile, der alte Speicher bleibt")
    void wurfBeimAbtasten() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        assertEquals(List.of(0, 20), l.laufe(30));
        l.wurf = new IllegalStateException("Datenbankfehler beim Lesen");
        assertEquals(List.of(10), l.laufe(30));
        assertEquals(List.of("Platzfeuerwerk: die Feste sind nicht lesbar"
                + " (IllegalStateException: Datenbankfehler beim Lesen) - es gilt der letzte"
                + " Stand bis zum naechsten Abtasten."), l.protokoll);
    }

    @Test
    @DisplayName("31qv-09 - aus: keine Welle und kein Lesen")
    void aus() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        l.werte = new Platzfeuerwerk.Werte(false, 30, 20, 5, List.of("#ff0000"), 64, "", 185,
                true);
        assertEquals(List.of(), l.laufe(60));
        assertEquals(0, l.gelesen);
    }

    // --- Block 2: Musik ---------------------------------------------------------------------

    private static Lauf mitMusik(Instant start) {
        Lauf l = new Lauf(start, List.of(fest(1, BEGINN, ENDE)));
        l.werte = new Platzfeuerwerk.Werte(true, 30, 20, 5, List.of("#ff0000"), 64,
                "minecraft:music_disc.cat", 50, true);
        l.buehne.spieler.put(BERT, new double[] {100.5, -60, 200.5 + 65});
        return l;
    }

    @Test
    @DisplayName("31qv-10 - Musik beim ersten Sehen und nach wiederholen-sekunden, nur im Umkreis")
    void musik() {
        Lauf l = mitMusik(BEGINN.minusSeconds(5));
        l.laufe(5);
        assertEquals(0, l.buehne.zaehle("klang"));
        l.laufe(1);
        assertEquals(List.of("klang " + ANNA + " minecraft:music_disc.cat"),
                l.buehne.mitschrift.stream().filter(z -> z.startsWith("klang")).toList());
        l.laufe(49);
        assertEquals(1, l.buehne.zaehle("klang"));
        l.laufe(1);
        assertEquals(2, l.buehne.zaehle("klang " + ANNA));
        assertEquals(0, l.buehne.zaehle("klang " + BERT));
    }

    @Test
    @DisplayName("31qv-11 - Ende: stopSound genau einmal fuer die, die den Klang bekamen")
    void stilleAmEnde() {
        Lauf l = mitMusik(ENDE.minusSeconds(10));
        l.laufe(10);
        assertEquals(List.of(), l.buehne.mitschrift.stream()
                .filter(z -> z.startsWith("stille")).toList());
        l.laufe(60);
        assertEquals(List.of("stille " + ANNA + " minecraft:music_disc.cat"),
                l.buehne.mitschrift.stream().filter(z -> z.startsWith("stille")).toList());
    }

    @Test
    @DisplayName("31qv-12 - Absage: stopSound genau einmal; beende stillt den Rest")
    void stilleBeiAbsage() {
        Lauf l = mitMusik(BEGINN);
        l.laufe(30);
        l.feste = List.of();
        l.laufe(60);
        assertEquals(1, l.buehne.zaehle("stille " + ANNA));
        assertEquals(0, l.buehne.zaehle("stille " + BERT));
        Lauf m = mitMusik(BEGINN);
        m.laufe(3);
        m.pf.beende();
        m.pf.beende();
        assertEquals(1, m.buehne.zaehle("stille " + ANNA));
    }

    // --- C26: Musik am Festplatz --------------------------------------------------------------

    @Test
    @DisplayName("31qv-17 - Musik spielt am Festplatz, nicht an der Spielerstelle - auch die Wiederholung")
    void musikAmFestplatz() {
        Lauf l = mitMusik(BEGINN);
        // Anna steht bei 110.5/-60/200.5, der Festplatz ist 100/-60/200 (Mitte 100.5, 200.5).
        l.laufe(1);
        String amPlatz = ANNA + " " + WELT + " 100.5 -60.0 200.5 laut 4.0";
        assertEquals(List.of(amPlatz), l.buehne.orte);
        l.buehne.spieler.put(ANNA, new double[] {130.5, -60, 230.5});
        l.laufe(50);
        assertEquals(List.of(amPlatz, amPlatz), l.buehne.orte);
    }

    @Test
    @DisplayName("31qv-18 - Lautstaerke = umkreis / 16, mindestens 1, an einer Stelle gerechnet")
    void lautstaerke() {
        assertEquals(4.0f, Platzfeuerwerk.lautstaerke(64));
        assertEquals(1.0f, Platzfeuerwerk.lautstaerke(10));
        assertEquals(2.5f, Platzfeuerwerk.lautstaerke(40));
        assertEquals(1.0f, Platzfeuerwerk.lautstaerke(16));
        assertEquals(1.0f, Platzfeuerwerk.lautstaerke(1));
        assertEquals(16.0f, Platzfeuerwerk.lautstaerke(256));
        Lauf l = mitMusik(BEGINN);
        l.werte = new Platzfeuerwerk.Werte(true, 30, 20, 5, List.of("#ff0000"), 10,
                "minecraft:music_disc.cat", 50, true);
        l.buehne.spieler.put(ANNA, new double[] {105.5, -60, 200.5});
        l.laufe(1);
        assertEquals(List.of(ANNA + " " + WELT + " 100.5 -60.0 200.5 laut 1.0"), l.buehne.orte);
    }

    @Test
    @DisplayName("31qv-19 - ueber Bukkit: playSound an der Festplatz-Stelle, RECORDS, Lautstaerke")
    void klangUeberBukkit() {
        Serverprobe.einmalSetzen();
        Serverprobe.niemandMehrDa();
        try {
            World welt = Serverprobe.welt(WELT);
            List<Object[]> gespielt = new ArrayList<>();
            // Ein EIGENER Name: Serverprobe merkt Namen ueber niemandMehrDa hinaus, und ein
            // zweites "Anna" machte die Namenssuche einer fremden Probe (WolkeBefehlTest) falsch.
            Spielerprobe anna = new Spielerprobe("Festgast_C26", ANNA).inWelt(welt)
                    .anOrt(new Location(welt, 150.5, -60, 200.5))
                    .mitAntworten(Map.of("playSound", w -> {
                        gespielt.add(w);
                        return null;
                    }));
            Serverprobe.anmelden(anna, "Festgast_C26");
            Platzfeuerwerk.Buehne b = Platzfeuerwerk.ueberBukkit(Bukkit.getServer(),
                    new NamespacedKey("freimarken", "platzfeuerwerk_probe"));
            b.klang(ANNA, WELT, 100.5, -60, 200.5, "minecraft:music_disc.cat", 4.0f);
            assertEquals(1, gespielt.size());
            Object[] w = gespielt.get(0);
            Location ort = (Location) w[0];
            assertTrue(ort.getWorld() == welt, "Welt des Festplatzes");
            assertEquals(List.of(100.5, -60.0, 200.5), List.of(ort.getX(), ort.getY(),
                    ort.getZ()));
            assertEquals(List.of("minecraft:music_disc.cat", SoundCategory.RECORDS, 4.0f, 1f),
                    List.of(w[1], w[2], w[3], w[4]));
            // Eine unbekannte Welt spielt nichts - kein Wurf.
            b.klang(ANNA, "freimarken:gibtsnicht", 1, 2, 3, "minecraft:music_disc.cat", 1f);
            assertEquals(1, gespielt.size());
        } finally {
            Serverprobe.niemandMehrDa();
            Serverprobe.keineWeltenMehr();
        }
    }

    // --- C26: Stadtfarben --------------------------------------------------------------------

    private static final UUID KASSE = UUID.fromString("00000000-0000-0000-0000-00000000aaaa");
    private static final String KONFIG = "[#ff0000, #00ff00]";
    /** Der Posten der kartenfarbe #395948 in der Vorgabe der Kosmetik. */
    private static final String FORST = "kartenfarbe-forst";

    @Test
    @DisplayName("31qv-20 - Welle in der Farbe der feiernden Stadt, ohne Stadtfarbe in den config-Farben")
    void stadtfarbe() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        l.farben = Map.of(KASSE, FORST);
        l.laufe(1);
        assertEquals(List.of("welle " + WELT + " 100 -60 200 5 [#395948]"), l.buehne.mitschrift);
        Lauf ohne = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        ohne.farben = Map.of(UUID.fromString("00000000-0000-0000-0000-00000000bbbb"),
                FORST);
        ohne.laufe(1);
        assertEquals(List.of("welle " + WELT + " 100 -60 200 5 " + KONFIG),
                ohne.buehne.mitschrift);
        assertEquals(List.of(), l.protokoll);
    }

    @Test
    @DisplayName("31qv-21 - Schalter stadtfarben false: config-Farben, die Naht wird nicht gefragt")
    void stadtfarbenAus() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        l.farben = Map.of(KASSE, FORST);
        l.werte = new Platzfeuerwerk.Werte(true, 30, 20, 5, List.of("#ff0000", "#00ff00"), 64,
                "", 185, false);
        l.laufe(1);
        assertEquals(List.of("welle " + WELT + " 100 -60 200 5 " + KONFIG), l.buehne.mitschrift);
        assertEquals(0, l.farbenGelesen);
    }

    @Test
    @DisplayName("31qv-22 - werfende Farbnaht: eine Zeile je Abtasten mit Fehlertyp, config-Farben")
    void farbwurf() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        l.farben = Map.of(KASSE, FORST);
        l.laufe(1);
        l.farbwurf = new IllegalStateException("Datenbankfehler beim Lesen");
        l.laufe(60);
        String zeile = "Platzfeuerwerk: die Stadtfarben sind nicht lesbar (IllegalStateException:"
                + " Datenbankfehler beim Lesen) - bis zum naechsten Abtasten gelten die Farben aus"
                + " platzfeuerwerk.farben.";
        assertEquals(List.of(zeile, zeile), l.protokoll);
        assertEquals(List.of("welle " + WELT + " 100 -60 200 5 [#395948]",
                "welle " + WELT + " 100 -60 200 5 [#395948]",
                "welle " + WELT + " 100 -60 200 5 " + KONFIG,
                "welle " + WELT + " 100 -60 200 5 " + KONFIG), l.buehne.mitschrift);
    }

    @Test
    @DisplayName("31qv-23 - Stadtfarben hoechstens einmal je abtasten-sekunden gelesen")
    void farbenAbtasten() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        l.farben = Map.of(KASSE, FORST);
        l.laufe(90);
        assertEquals(3, l.farbenGelesen);
        assertEquals(3, l.gelesen);
        l.laufe(1);
        assertEquals(4, l.farbenGelesen);
    }

    @Test
    @DisplayName("31qv-24 - Stadtfarbe: kartenfarbe vor stadtbanner-Grund, unbekannter Posten zaehlt nicht")
    void stadtfarbeAusDerKosmetik() {
        de.freimarken.kern.Kosmetikwerte werte = de.freimarken.kern.Kosmetikwerte.VORGABE;
        UUID beides = UUID.fromString("00000000-0000-0000-0000-000000000c01");
        UUID banner = UUID.fromString("00000000-0000-0000-0000-000000000c02");
        UUID verwaist = UUID.fromString("00000000-0000-0000-0000-000000000c03");
        UUID falscheArt = UUID.fromString("00000000-0000-0000-0000-000000000c04");
        Map<UUID, Map<de.freimarken.kern.Kosmetikart, String>> auswahl = Map.of(
                beides, Map.of(de.freimarken.kern.Kosmetikart.KARTENFARBE, "kartenfarbe-meer",
                        de.freimarken.kern.Kosmetikart.STADTBANNER, "stadtbanner-kreuz"),
                banner, Map.of(de.freimarken.kern.Kosmetikart.STADTBANNER, "stadtbanner-kreuz"),
                verwaist, Map.of(de.freimarken.kern.Kosmetikart.KARTENFARBE, "kartenfarbe-weg"),
                falscheArt, Map.of(de.freimarken.kern.Kosmetikart.KARTENFARBE,
                        "stadtbanner-kreuz"));
        assertEquals(Map.of(beides, "#2f5d7c", banner, "#8c3431"),
                Platzfeuerwerk.stadtfarben(auswahl, werte));
        assertEquals(Map.of(), Platzfeuerwerk.stadtfarben(null, werte));
    }

    // --- Die Datei --------------------------------------------------------------------------

    @Test
    @DisplayName("31qv-13 - config.yml liest ohne Klage und gibt die Vorgabe")
    void dateiOhneKlage() throws Exception {
        YamlConfiguration jar = YamlConfiguration.loadConfiguration(
                Path.of("src/main/resources/config.yml").toFile());
        Platzfeuerwerk.Ergebnis e = Platzfeuerwerk.ausKonfiguration(jar);
        assertEquals(List.of(), e.klagen());
        assertEquals(Platzfeuerwerk.Werte.VORGABE, e.werte());
        assertEquals(List.of("Platzfeuerwerk: an, je Fest alle 20 s 5 Raketen in 4 Farben,"
                + " Umkreis 64, Feste gelesen alle 30 s, Musik minecraft:music_disc.cat alle 185"
                + " s, Stadtfarben an."), e.bericht());
    }

    @Test
    @DisplayName("31qv-14 - Klagen woertlich: Farbe falsch, Zahl unter 1, Abtasten unter 30, Klang")
    void klagen() throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString("platzfeuerwerk:\n  an: true\n  abtasten-sekunden: 5\n"
                + "  welle-sekunden: 0\n  raketen-je-welle: 0\n  farben: [rot, \"#00ff00\"]\n"
                + "  umkreis: 0\n  musik:\n    klang: \"Musik Platte\"\n"
                + "    wiederholen-sekunden: 0\n");
        Platzfeuerwerk.Ergebnis e = Platzfeuerwerk.ausKonfiguration(y);
        assertEquals(List.of(
                "platzfeuerwerk.abtasten-sekunden ist 5 - erwartet wird eine ganze Zahl von 30"
                        + " bis 3600. Es gilt 30.",
                "platzfeuerwerk.welle-sekunden ist 0 - erwartet wird eine ganze Zahl von 1 bis"
                        + " 3600. Es gilt 20.",
                "platzfeuerwerk.raketen-je-welle ist 0 - erwartet wird eine ganze Zahl von 1 bis"
                        + " 20. Es gilt 5.",
                "platzfeuerwerk.farben: \"rot\" ist keine Farbe wie \"#ff7a1a\" - sie faellt weg.",
                "platzfeuerwerk.umkreis ist 0 - erwartet wird eine ganze Zahl von 1 bis 256. Es"
                        + " gilt 64.",
                "platzfeuerwerk.musik.klang ist \"Musik Platte\" - erwartet wird ein"
                        + " Klangschluessel wie \"minecraft:music_disc.cat\" oder \"\" (keine"
                        + " Musik). Es gilt minecraft:music_disc.cat.",
                "platzfeuerwerk.musik.wiederholen-sekunden ist 0 - erwartet wird eine ganze Zahl"
                        + " von 1 bis 3600. Es gilt 185."), e.klagen());
        assertEquals(List.of("#00ff00"), e.werte().farben());
        YamlConfiguration leer = new YamlConfiguration();
        leer.loadFromString("platzfeuerwerk:\n  farben: [blau]\n");
        assertEquals(List.of("platzfeuerwerk.farben: \"blau\" ist keine Farbe wie \"#ff7a1a\" -"
                        + " sie faellt weg.",
                "platzfeuerwerk.farben hat keine gueltige Farbe - es gilt die Vorgabe."),
                Platzfeuerwerk.ausKonfiguration(leer).klagen());
    }

    @Test
    @DisplayName("31qv-16 - Neuladen: je geaenderter Wert eine Zeile, gleiche Werte keine")
    void neuladen() {
        Platzfeuerwerk.Werte v = Platzfeuerwerk.Werte.VORGABE;
        assertEquals(List.of(), Platzfeuerwerk.neuladezeilen(v, v));
        Platzfeuerwerk.Werte n = new Platzfeuerwerk.Werte(v.an(), v.abtastenSekunden(), 10,
                v.raketenJeWelle(), v.farben(), v.umkreis(), "", v.wiederholenSekunden(),
                false);
        assertEquals(List.of("Neu geladen: platzfeuerwerk.welle-sekunden 20 -> 10.",
                "Neu geladen: platzfeuerwerk.musik.klang \"minecraft:music_disc.cat\" -> \"\".",
                "Neu geladen: platzfeuerwerk.stadtfarben true -> false."),
                Platzfeuerwerk.neuladezeilen(v, n));
    }

    // --- Quelltext-Tafel --------------------------------------------------------------------

    @Test
    @DisplayName("31qv-15 - Festbuch nur gelesen, Marke, Naht, erste Zeile, Abbau")
    void quelltext() throws Exception {
        String pf = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Platzfeuerwerk.java"));
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int ein = plugin.indexOf("    private void richtePlatzfeuerwerkEin() {");
        int aus = plugin.indexOf("    // BAHN-C-METHODEN: neue Methoden");
        assertTrue(ein > 0 && aus > ein);
        String takt = plugin.substring(ein, aus);
        String verboten = "." + "takt(";
        assertFalse(pf.contains(verboten), "Platzfeuerwerk schaltet das Festbuch");
        assertFalse(takt.contains(verboten), "der C-Takt schaltet das Festbuch");
        assertTrue(pf.contains("neu.getPersistentDataContainer().set(marke,"
                + " PersistentDataType.BYTE,"), pf);
        assertTrue(takt.contains("new NamespacedKey(this, Feuerwerkwache.MARKE)"), takt);
        assertTrue(takt.contains("runTaskTimer(this, lauf::schritt,"), takt);
        // Die Naht lebt: der Lauf bekommt sie, und sie fragt das Festbuch in EINEM Lesen
        // (Merge 25: offene() aus E24 statt naechstes je Stadt).
        assertTrue(takt.contains("new Platzfeuerwerk(this::festeFuerPlatzfeuerwerk,"), takt);
        assertTrue(takt.contains("de.freimarken.kern.Festbuch buch = festbuch;"), takt);
        assertTrue(takt.contains("return buch == null ? null : buch.offene();"), takt);
        assertFalse(takt.contains("buch.naechstes(stadt)"), takt);
        // [C26] Die Farbnaht lebt: der Lauf bekommt sie, und sie fragt EINMAL fuer alle Kassen.
        // [C27] Geteilt: die Auswahl im Nebenfaden, die Werte im Hauptfaden.
        assertTrue(takt.contains("new Platzfeuerwerk.Farbquelle("
                + "this::stadtauswahlFuerPlatzfeuerwerk,\n"
                + "                        this::kosmetikwerteFuerPlatzfeuerwerk),"), takt);
        assertTrue(takt.contains("return ablage.auswahlAller(Platzfeuerwerk.STADTARTEN);"),
                takt);
        int naht = takt.indexOf("stadtauswahlFuerPlatzfeuerwerk() {");
        String auswahlRumpf = takt.substring(naht, takt.indexOf("\n    }\n", naht));
        assertFalse(auswahlRumpf.contains("werte()"), "Werte im Nebenfaden: " + auswahlRumpf);
        // [C27] Der Nebenfaden: der Lauf bekommt den Ausfuehrer ueber den Scheduler.
        assertTrue(takt.contains("Platzfeuerwerk.nebenfaden(this), getLogger());"), takt);
        assertTrue(pf.contains("getScheduler().runTaskAsynchronously(plugin, auftrag);"), pf);
        assertTrue(pf.contains("getScheduler().runTask(plugin, rueckweg);"), pf);
        assertTrue(plugin.contains("    private void richteBahnCEin() {\n"
                + "        richtePlatzfeuerwerkEin();\n"), "erste Zeile von richteBahnCEin");
        int b = plugin.indexOf("    private void beendeBahnC() {");
        String beende = plugin.substring(b, plugin.indexOf("\n    }\n", b));
        assertTrue(beende.contains("platzfeuerwerkLauf.cancel();"), beende);
        assertTrue(beende.contains("platzfeuerwerk.beende();"), beende);
        int u = plugin.indexOf("    private List<String> uebernimmBahnC(");
        assertTrue(plugin.substring(u, plugin.indexOf("\n    }\n", u))
                .contains("uebernimmPlatzfeuerwerk(datei, false)"));
    }

    // --- C27: Klangwechsel beim Neuladen, Stadtfarben nur mit Fest ------------------------

    private static final String MALL = "minecraft:music_disc.mall";

    /** Die Musik mit einem anderen Klang - sonst dieselben Werte wie {@link #mitMusik}. */
    private static Platzfeuerwerk.Werte mitKlang(String klang, int umkreis) {
        return new Platzfeuerwerk.Werte(true, 30, 20, 5, List.of("#ff0000"), umkreis, klang,
                50, true);
    }

    private static List<String> klaenge(Lauf l) {
        return l.buehne.mitschrift.stream()
                .filter(z -> z.startsWith("klang") || z.startsWith("stille")).toList();
    }

    @Test
    @DisplayName("31qv-25 - Neuladen auf eine andere Scheibe: der alte Klang endet genau einmal, der neue spielt")
    void klangwechsel() {
        Lauf l = mitMusik(BEGINN);
        l.laufe(3);
        assertEquals(List.of("klang " + ANNA + " minecraft:music_disc.cat"), klaenge(l));
        l.werte = mitKlang(MALL, 64);
        l.laufe(1);
        assertEquals(List.of("klang " + ANNA + " minecraft:music_disc.cat",
                "stille " + ANNA + " minecraft:music_disc.cat",
                "klang " + ANNA + " " + MALL), klaenge(l));
        // Bis zur Wiederholung (50 s) kein weiterer Klang, und der alte endet nie ein zweites Mal.
        l.laufe(49);
        assertEquals(3, klaenge(l).size());
        l.laufe(1);
        assertEquals(2, l.buehne.zaehle("klang " + ANNA + " " + MALL));
        assertEquals(1, l.buehne.zaehle("stille " + ANNA + " minecraft:music_disc.cat"));
        assertEquals(0, l.buehne.zaehle("stille " + BERT));
        // Am Ende verstummt der NEUE Klang.
        l.pf.beende();
        assertEquals(1, l.buehne.zaehle("stille " + ANNA + " " + MALL));
        assertEquals(List.of(), l.protokoll);
    }

    @Test
    @DisplayName("31qv-26 - Neuladen auf \"\" mitten im Fest: der Klang endet, danach bleibt es still")
    void klangAus() {
        Lauf l = mitMusik(BEGINN);
        l.laufe(3);
        l.werte = mitKlang("", 64);
        l.laufe(120);
        assertEquals(List.of("klang " + ANNA + " minecraft:music_disc.cat",
                "stille " + ANNA + " minecraft:music_disc.cat"), klaenge(l));
        l.pf.beende();
        assertEquals(2, klaenge(l).size());
    }

    @Test
    @DisplayName("31qv-27 - Neuladen mit demselben Klang (anderer Umkreis): kein stille, die Wiederholung bleibt")
    void gleicherKlang() {
        Lauf l = mitMusik(BEGINN);
        l.laufe(3);
        l.werte = mitKlang("minecraft:music_disc.cat", 32);
        l.laufe(47);
        assertEquals(0, l.buehne.zaehle("stille"));
        assertEquals(1, l.buehne.zaehle("klang " + ANNA));
        l.laufe(1);
        assertEquals(0, l.buehne.zaehle("stille"));
        assertEquals(2, l.buehne.zaehle("klang " + ANNA));
    }

    @Test
    @DisplayName("31qv-28 - Stadtfarben nur mit Fest: ohne Fest 0 Lesungen ueber 3 Abtastungen, mit Fest 1 je Abtasten")
    void farbenNurMitFest() {
        Lauf ohne = new Lauf(BEGINN, List.of());
        ohne.farben = Map.of(KASSE, FORST);
        ohne.laufe(90);
        assertEquals(3, ohne.gelesen);
        assertEquals(0, ohne.farbenGelesen);
        Lauf keinBuch = new Lauf(BEGINN, null);
        keinBuch.laufe(90);
        assertEquals(3, keinBuch.gelesen);
        assertEquals(0, keinBuch.farbenGelesen);
        Lauf mit = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)));
        mit.farben = Map.of(KASSE, FORST);
        mit.laufe(90);
        assertEquals(3, mit.gelesen);
        assertEquals(3, mit.farbenGelesen);
        // Faellt das Fest weg (Absage), endet auch das Lesen der Farben.
        mit.feste = List.of();
        mit.laufe(90);
        assertEquals(6, mit.gelesen);
        assertEquals(3, mit.farbenGelesen);
    }

    // --- C27 Block 2: Abtasten im Nebenfaden ---------------------------------------------

    private static final String STADTWELLE = "welle " + WELT + " 100 -60 200 5 [#395948]";

    @Test
    @DisplayName("31qv-29 - Nebenfaden: im Schritt kein Naht-Aufruf, erst beim Ausfuehren; das Ergebnis wirkt erst nach dem Rueckweg")
    void nebenfaden() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)), true);
        l.farben = Map.of(KASSE, FORST);
        l.laufe(1);
        assertEquals(0, l.gelesen);
        assertEquals(0, l.farbenGelesen);
        assertEquals(1, l.auftraege.size());
        assertEquals(0, l.rueckwege.size());
        l.auftraege.remove(0).run();
        assertEquals(1, l.gelesen);
        assertEquals(1, l.farbenGelesen);
        assertEquals(1, l.rueckwege.size());
        // Gelesen, aber noch nicht zurueck: keine Welle.
        l.laufe(1);
        assertEquals(List.of(), l.buehne.mitschrift);
        l.rueckwege.remove(0).run();
        assertEquals(List.of(), l.buehne.mitschrift);
        l.laufe(1);
        assertEquals(List.of(STADTWELLE), l.buehne.mitschrift);
        assertEquals(List.of(), l.protokoll);
    }

    @Test
    @DisplayName("31qv-30 - Nebenfaden: bei offenem Auftrag kein zweiter; das Abtasten faellt aus")
    void einAuftrag() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)), true);
        l.laufe(61);
        assertEquals(1, l.auftraege.size());
        l.auftraege.remove(0).run();
        l.rueckwege.remove(0).run();
        assertEquals(1, l.gelesen);
        // Das Abtasten in Sekunde 60 fiel aus; das naechste ist in Sekunde 90.
        l.laufe(29);
        assertEquals(0, l.auftraege.size());
        l.laufe(1);
        assertEquals(1, l.auftraege.size());
    }

    @Test
    @DisplayName("31qv-31 - Nebenfaden: nach beende oder bei an: false verfaellt ein spaetes Ergebnis, keine Welle")
    void spaetesErgebnis() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)), true);
        l.farben = Map.of(KASSE, FORST);
        l.laufe(1);
        l.auftraege.remove(0).run();
        l.pf.beende();
        // Ein neuer Auftrag geht ab; danach kommt das alte Ergebnis an.
        l.laufe(1);
        assertEquals(1, l.auftraege.size());
        l.rueckwege.remove(0).run();
        l.laufe(1);
        assertEquals(List.of(), l.buehne.mitschrift);
        // Das alte Ergebnis loeschte den neuen Auftrag nicht: in Sekunde 31 kein zweiter.
        l.laufe(30);
        assertEquals(1, l.auftraege.size());
        assertEquals(List.of(), l.buehne.mitschrift);
        // an: false, waehrend der Auftrag unterwegs ist: auch dieses Ergebnis verfaellt.
        l.auftraege.remove(0).run();
        l.werte = new Platzfeuerwerk.Werte(false, 30, 20, 5, List.of("#ff0000", "#00ff00"), 64,
                "", 185, true);
        l.rueckwege.remove(0).run();
        l.werte = new Platzfeuerwerk.Werte(true, 30, 20, 5, List.of("#ff0000", "#00ff00"), 64,
                "", 185, true);
        l.laufe(1);
        assertEquals(List.of(), l.buehne.mitschrift);
        assertEquals(List.of(), l.protokoll);
    }

    @Test
    @DisplayName("31qv-32 - Nebenfaden: werfende Naht - die eine Zeile je Abtasten mit Fehlertyp, erst im Rueckweg")
    void nebenfadenWurf() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)), true);
        l.wurf = new IllegalStateException("Datenbankfehler beim Lesen");
        l.laufe(1);
        l.auftraege.remove(0).run();
        assertEquals(List.of(), l.protokoll);
        l.rueckwege.remove(0).run();
        assertEquals(List.of("Platzfeuerwerk: die Feste sind nicht lesbar (IllegalStateException:"
                + " Datenbankfehler beim Lesen) - es gilt der letzte Stand bis zum naechsten"
                + " Abtasten."), l.protokoll);
        // Ohne Fest im Speicher fragt der Auftrag die Farbnaht nicht.
        assertEquals(0, l.farbenGelesen);
        // Der Auftrag ist zurueck: das naechste Abtasten geht wieder ab.
        l.laufe(30);
        assertEquals(1, l.auftraege.size());
    }

    @Test
    @DisplayName("31qv-33 - Abschalten mit Auftrag unterwegs: der Rueckweg wirft - genau eine Zeile mit Typname, kein Stacktrace, nichts gesetzt")
    void abschaltenMitAuftrag() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)), true);
        l.laufe(1);
        assertEquals(1, l.auftraege.size());
        // /stop: beendeBahnC laeuft, danach ist das Plugin aus und runTask wirft. Die Ablage
        // ist dann auch schon zu - auch das bleibt bei der einen Zeile.
        l.pf.beende();
        l.rueckwurf = new org.bukkit.plugin.IllegalPluginAccessException(
                "Plugin attempted to register task while disabled");
        l.wurf = new IllegalStateException("Datenbankfehler beim Lesen");
        // Ohne Fang floege der Wurf aus dem Auftrag - im Server ein Stacktrace.
        l.auftraege.remove(0).run();
        assertEquals(List.of("Platzfeuerwerk: das Ergebnis des Abtastens kam nicht zurueck"
                + " (IllegalPluginAccessException: Plugin attempted to register task while"
                + " disabled)."), l.protokoll);
        assertEquals(List.of(), l.anhaenge);
        assertEquals(0, l.rueckwege.size());
        l.laufe(1);
        assertEquals(List.of(), l.buehne.mitschrift);
        // Kein Auftrag haengt: nach dem Neustart geht das Abtasten sofort ab und wirkt.
        assertEquals(1, l.auftraege.size());
        l.rueckwurf = null;
        l.wurf = null;
        l.auftraege.remove(0).run();
        l.rueckwege.remove(0).run();
        l.laufe(1);
        assertEquals(List.of("welle " + WELT + " 100 -60 200 5 [#ff0000, #00ff00]"),
                l.buehne.mitschrift);
        assertEquals(1, l.protokoll.size());
    }

    @Test
    @DisplayName("31ua-149 - [E31] der Rueckweg wirft OHNE beende: das Abtasten bleibt nicht"
            + " stehen - das naechste geht nach abtasten-sekunden ab und wirkt")
    void rueckwegWirftOhneBeende() {
        Lauf l = new Lauf(BEGINN, List.of(fest(1, BEGINN, ENDE)), true);
        l.laufe(1);
        assertEquals(1, l.auftraege.size(), "das erste Abtasten");
        l.rueckwurf = new IllegalStateException("Rueckweg kaputt");
        l.auftraege.remove(0).run();
        assertEquals(List.of("Platzfeuerwerk: das Ergebnis des Abtastens kam nicht zurueck"
                + " (IllegalStateException: Rueckweg kaputt)."), l.protokoll);
        assertEquals(0, l.rueckwege.size());
        l.rueckwurf = null;
        l.laufe(29);
        assertEquals(0, l.auftraege.size(), "vor abtasten-sekunden kein zweites");
        l.laufe(1);
        assertEquals(1, l.auftraege.size(), "das Abtasten haengt nicht");
        l.auftraege.remove(0).run();
        l.rueckwege.remove(0).run();
        l.laufe(1);
        assertEquals(List.of("welle " + WELT + " 100 -60 200 5 [#ff0000, #00ff00]"),
                l.buehne.mitschrift);
        assertEquals(1, l.protokoll.size(), "keine weitere Zeile: " + l.protokoll);
    }
}
