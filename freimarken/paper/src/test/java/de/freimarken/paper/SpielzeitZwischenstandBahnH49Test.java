package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.SpeicherSpielzeit;
import de.freimarken.kern.Spielzeitablage;
import de.freimarken.kern.Spielzeitstand;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zeitwerte;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn H49: der Spielzeit-Zwischenstand alle {@code zeit.zwischenstand-minuten} - ein
 * Absturz kostet hoechstens diesen Abstand je Spieler, auch bei Takt 600 und in der Sperre.
 *
 * <p>Die Buchproben fahren den Zug VON HAND ({@link Zug}): Wann er ankommt oder scheitert,
 * bestimmt die Probe, nicht ein Faden. Die Proben des echten {@link Spielzeitnebenzug}
 * laufen mit seinem Faden und warten mit Riegeln, nie mit Schlaf.
 */
@DisplayName("Bahn H49: Spielzeit-Zwischenstand")
class SpielzeitZwischenstandBahnH49Test {

    private static final UUID ANNA = UUID.fromString("0000a11a-0000-0000-0000-000000004901");
    private static final UUID BERT = UUID.fromString("0000be27-0000-0000-0000-000000004902");
    private static final Instant START = Instant.parse("2026-12-13T12:00:00Z");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 13);

    /** Takt 600 s, Untaetigkeit 10 min - der Fall "Takt ueber dem Abstand". */
    private static final Zeitwerte LANGER_TAKT = new Zeitwerte(Zeitwerte.VORGABE_ZONE,
            Duration.ofSeconds(600), Duration.ofMinutes(10));

    /** Eine Ablage, die auf Wunsch wirft. */
    private static final class Ablage implements Spielzeitablage {
        final SpeicherSpielzeit echt = new SpeicherSpielzeit();
        boolean wirft;
        /** [H49-Behebung] Wirft wie eine Ablage, die gar keine Verbindung bekommt. */
        volatile boolean ohneVerbindung;
        int zuege;
        /** Haelt den Zug an, bis die Probe ihn loslaesst (nur fuer den echten Faden). */
        CountDownLatch halt;
        final CountDownLatch drin = new CountDownLatch(1);

        @Override
        public void schreibeFort(List<Zuschlag> zuschlaege) {
            zuege++;
            drin.countDown();
            if (halt != null) {
                // Taub fuer Unterbrechungen, wie ein haengender JDBC-Aufruf: shutdownNow
                // soll den Zug NICHT vorzeitig beenden, sonst waere die Probe ein Rennen.
                boolean unterbrochen = false;
                while (true) {
                    try {
                        halt.await(5, TimeUnit.SECONDS);
                        break;
                    } catch (InterruptedException e) {
                        unterbrochen = true;
                    }
                }
                if (unterbrochen) {
                    Thread.currentThread().interrupt();
                }
            }
            if (ohneVerbindung) {
                throw new Spielzeitablage.OhneVerbindung("H49: keine Verbindung", null);
            }
            if (wirft) {
                throw new IllegalStateException("H49: Datenbank weg");
            }
            echt.schreibeFort(zuschlaege);
        }

        @Override
        public Spielzeitstand lies(UUID spieler, LocalDate heute) {
            return echt.lies(spieler, heute);
        }

        @Override
        public List<Spielzeitstand> alleStaende(LocalDate heute) {
            return echt.alleStaende(heute);
        }
    }

    /** Die Sicherung im Speicher - ueberlebt einen "Absturz", weil die Probe sie haelt. */
    private static final class Merker implements Spielzeitbuch.Stapelsicherung {
        List<Spielzeitablage.Zuschlag> inhalt = List.of();

        @Override
        public List<Spielzeitablage.Zuschlag> nimm() {
            List<Spielzeitablage.Zuschlag> da = inhalt;
            inhalt = List.of();
            return da;
        }

        @Override
        public boolean sichere(List<Spielzeitablage.Zuschlag> stapel) {
            inhalt = List.copyOf(stapel);
            return true;
        }
    }

    /** Ein Zug von Hand: nimmt an, haelt fest, kommt an oder scheitert auf Zuruf. */
    private final class Zug implements Spielzeitbuch.Nebenzug {
        List<Spielzeitablage.Zuschlag> fracht;
        final List<List<Spielzeitablage.Zuschlag>> abgeschickt = new ArrayList<>();
        /** Was die Sicherung hielt, als der Zug abging - muss leer sein. */
        final List<Integer> gesichertBeimAbgang = new ArrayList<>();
        long verloren;
        boolean beendet;
        /** [H49-Behebung] Was der Zug ohne Verbindung zurueckgab - wartet aufs Abholen. */
        final List<Spielzeitablage.Zuschlag> rueckgabe = new ArrayList<>();
        boolean rueckgabeZu;

        @Override
        public boolean unterwegs() {
            return fracht != null;
        }

        @Override
        public boolean bereit() {
            return fracht == null && !beendet;
        }

        @Override
        public boolean schicke(List<Spielzeitablage.Zuschlag> stapel) {
            if (!bereit()) {
                return false;
            }
            gesichertBeimAbgang.add(merker.inhalt.size());
            fracht = List.copyOf(stapel);
            abgeschickt.add(fracht);
            return true;
        }

        void kommtAn() {
            ablage.echt.schreibeFort(fracht);
            fracht = null;
        }

        void scheitert() {
            verloren += summe(fracht);
            fracht = null;
        }

        /** [H49-Behebung] Keine Verbindung: nichts geschrieben, die Fracht geht zurueck. */
        void scheitertOhneVerbindung() {
            if (rueckgabeZu) {
                scheitert();
                return;
            }
            rueckgabe.addAll(fracht);
            fracht = null;
        }

        @Override
        public List<Spielzeitablage.Zuschlag> zurueck(boolean zuletzt) {
            List<Spielzeitablage.Zuschlag> da = List.copyOf(rueckgabe);
            rueckgabe.clear();
            rueckgabeZu |= zuletzt;
            return da;
        }
    }

    private SpielzeitbuchTest.StellUhr uhr;
    private Ablage ablage;
    private Merker merker;
    private Zug zug;

    @BeforeEach
    void vorher() {
        uhr = new SpielzeitbuchTest.StellUhr(START);
        ablage = new Ablage();
        merker = new Merker();
        zug = new Zug();
    }

    private static Logger stumm() {
        Logger protokoll = Logger.getLogger("h49-" + UUID.randomUUID());
        protokoll.setUseParentHandlers(false);
        return protokoll;
    }

    private Spielzeitbuch buch(Zeitwerte zeit, Spielzeitbuch.Taetigkeitsquelle quelle) {
        return new Spielzeitbuch(new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitZeit(zeit)),
                ablage, quelle, uhr, stumm(), merker);
    }

    /** Takt 600, Abstand 5 min: Teilung 2, ein Zug je ausgesetztem Schlag. */
    private Spielzeitbuch langesBuch() {
        Spielzeitbuch buch = buch(LANGER_TAKT, new SpielzeitbuchTest.Messprobe());
        buch.gibNebenzug(zug, Zwischenstand.schlaegeJeZug(600, 5));
        return buch;
    }

    private static Map<UUID, Duration> aktiv(UUID... wer) {
        Map<UUID, Duration> karte = new LinkedHashMap<>();
        for (UUID einer : wer) {
            karte.put(einer, Duration.ZERO);
        }
        return karte;
    }

    private long gesamt(UUID wer) {
        return ablage.echt.lies(wer, TAG).sekundenGesamt();
    }

    private static long summe(List<Spielzeitablage.Zuschlag> stapel) {
        return stapel.stream().mapToLong(Spielzeitablage.Zuschlag::sekunden).sum();
    }

    @Test
    @DisplayName("H49-1 Takt 600: der Zwischenschlag nach 300 s schickt 300 s je Spieler,"
            + " der Taktschlag den Rest - zusammen genau 600, nichts doppelt")
    void zwischenschlagBeiLangemTakt() {
        Spielzeitbuch buch = langesBuch();
        buch.beginne(ANNA);
        buch.beginne(BERT);
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA, BERT));
        assertEquals(1, zug.abgeschickt.size());
        assertEquals(600L, summe(zug.abgeschickt.get(0)), "je 300 s fuer zwei Spieler");
        assertEquals(List.of(0), zug.gesichertBeimAbgang, "die Sicherung ist VOR dem Abgang leer");
        assertEquals(0, ablage.zuege, "der Hauptfaden schreibt im Zwischenschlag nicht");
        // Ab hier kostet ein Absturz hoechstens die offene Spanne seit diesem Schlag.
        zug.kommtAn();
        assertEquals(300L, gesamt(ANNA));
        uhr.weiter(Duration.ofSeconds(300));
        buch.schreibeFort(aktiv(ANNA, BERT));
        assertEquals(1, ablage.zuege, "der Taktschlag schreibt wie bisher im Hauptfaden");
        assertEquals(600L, gesamt(ANNA));
        assertEquals(600L, gesamt(BERT));
        assertFalse(buch.gesperrt());
    }

    @Test
    @DisplayName("H49-2 Abgang waehrend des Zugs: kein zweiter Schreibzug daneben, der Abgang"
            + " wartet in der Sicherung und geht mit dem naechsten Takt mit")
    void abgangWaehrendDesZugs() {
        Spielzeitbuch buch = langesBuch();
        buch.beginne(ANNA);
        buch.beginne(BERT);
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA, BERT));
        assertTrue(zug.unterwegs());
        uhr.weiter(Duration.ofSeconds(100));
        buch.schliesse(BERT, Duration.ZERO);
        assertEquals(0, ablage.zuege, "nicht neben dem Zug geschrieben");
        assertEquals(100L, summe(merker.inhalt), "der Abgang steht in der Sicherung");
        assertEquals(100L, summe(buch.wartende(BERT)));
        // Auch der Taktschlag schreibt nicht neben dem Zug.
        uhr.weiter(Duration.ofSeconds(200));
        buch.schreibeFort(aktiv(ANNA));
        assertEquals(0, ablage.zuege, "der Taktschlag wartet ebenfalls");
        assertEquals(400L, summe(merker.inhalt), "Abgang 100 + Anna 300 in der Sicherung");
        zug.kommtAn();
        uhr.weiter(Duration.ofSeconds(100));
        buch.schreibeFort(aktiv(ANNA));
        assertEquals(1, ablage.zuege);
        assertEquals(700L, gesamt(ANNA), "300 vom Zug, 300 gewartet, 100 dazu");
        assertEquals(400L, gesamt(BERT), "300 vom Zug, 100 vom Abgang - genau einmal");
        assertEquals(List.of(), merker.inhalt);
    }

    @Test
    @DisplayName("H49-3 Fehlschlag des Zugs: seine Sekunden sind verloren und kommen nie"
            + " wieder - gemessen = geschrieben + verloren")
    void fehlschlagDesZugs() {
        Spielzeitbuch buch = langesBuch();
        buch.beginne(ANNA);
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA));
        zug.scheitert();
        uhr.weiter(Duration.ofSeconds(300));
        buch.schreibeFort(aktiv(ANNA));
        assertEquals(300L, gesamt(ANNA), "nur der Takt danach");
        assertEquals(300L, zug.verloren);
        assertEquals(600L, gesamt(ANNA) + zug.verloren, "die Summenprobe: nichts doppelt");
        assertEquals(1, zug.abgeschickt.size(), "nicht erneut geschickt");
    }

    @Test
    @DisplayName("H49-4 Sperre bei Takt 60: nach 5 ausgesetzten Schlaegen geht der Stapel an"
            + " den Zug - der Schreibversuch am Ende traegt nur noch einen Takt")
    void sperreSchicktZwischendurch() {
        Spielzeitbuch buch = buch(Zeitwerte.VORGABE, new SpielzeitbuchTest.Messprobe());
        buch.gibNebenzug(zug, Zwischenstand.schlaegeJeZug(60, 5));
        buch.beginne(ANNA);
        ablage.wirft = true;
        uhr.weiter(Duration.ofSeconds(60));
        buch.schreibeFort(aktiv(ANNA));
        assertTrue(buch.gesperrt());
        ablage.wirft = false;
        for (int schlag = 1; schlag <= 4; schlag++) {
            uhr.weiter(Duration.ofSeconds(60));
            buch.schreibeFort(aktiv(ANNA));
            assertEquals(List.of(), zug.abgeschickt, "Schlag " + schlag + " wartet");
            assertEquals(60L * schlag, summe(merker.inhalt), "und steht in der Sicherung");
        }
        uhr.weiter(Duration.ofSeconds(60));
        buch.schreibeFort(aktiv(ANNA));
        assertEquals(1, zug.abgeschickt.size(), "der fuenfte Schlag schickt");
        assertEquals(300L, summe(zug.abgeschickt.get(0)), "hoechstens 5 Minuten im Zug");
        assertEquals(List.of(), merker.inhalt);
        zug.kommtAn();
        uhr.weiter(Duration.ofSeconds(60));
        buch.schreibeFort(aktiv(ANNA));
        assertFalse(buch.gesperrt(), "die Ablage antwortet wieder");
        assertEquals(360L, gesamt(ANNA), "300 vom Zug, 60 vom Schreibversuch");
        assertEquals(2, ablage.zuege, "der Fehlschlag und EIN Schreibversuch danach");
    }

    @Test
    @DisplayName("H49-5 Abschalten mit einem Zug unterwegs: nicht daneben schreiben, der Stapel"
            + " bleibt in der Sicherung - ohne Zug schreibt das Abschalten alles")
    void abschalten() {
        Spielzeitbuch buch = langesBuch();
        buch.beginne(ANNA);
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA));
        uhr.weiter(Duration.ofSeconds(120));
        assertEquals(0, buch.schliesseAlles(aktiv(ANNA)));
        assertEquals(0, ablage.zuege);
        assertEquals(120L, summe(merker.inhalt));
        assertEquals(0, buch.offeneMarken());

        // Gegenprobe: ohne Zug unterwegs schreibt das Abschalten wie bisher.
        Merker zweiter = new Merker();
        Spielzeitbuch anderes = new Spielzeitbuch(new Wirtschaftsstand(
                Wirtschaftswerte.VORGABE.mitZeit(LANGER_TAKT)), ablage,
                new SpielzeitbuchTest.Messprobe(), uhr, stumm(), zweiter);
        anderes.gibNebenzug(new Zug(), 1);
        anderes.beginne(BERT);
        uhr.weiter(Duration.ofSeconds(50));
        assertEquals(1, anderes.schliesseAlles(aktiv(BERT)));
        assertEquals(50L, gesamt(BERT));
    }

    @Test
    @DisplayName("H49-6 Neustart mit Datei: was das Abschalten in der Sicherung liess, schreibt"
            + " der naechste Start genau einmal - der spaet angekommene Zug zaehlt fuer sich")
    void neustartMitDatei() {
        Spielzeitbuch buch = langesBuch();
        buch.beginne(ANNA);
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA));
        uhr.weiter(Duration.ofSeconds(120));
        buch.schliesseAlles(aktiv(ANNA));
        zug.kommtAn();
        Zug neuerZug = new Zug();
        Spielzeitbuch neu = buch(LANGER_TAKT, new SpielzeitbuchTest.Messprobe());
        neu.gibNebenzug(neuerZug, 1);
        assertEquals(120L, summe(neu.wartende(ANNA)), "aus der Sicherung geholt");
        neu.beginne(ANNA);
        uhr.weiter(Duration.ofSeconds(600));
        neu.schreibeFort(aktiv(ANNA));
        assertEquals(300L + 120L + 600L, gesamt(ANNA), "jede Sekunde genau einmal");
        assertEquals(List.of(), merker.inhalt);
    }

    @Test
    @DisplayName("H49-7 Weltwechsel zwischen Zwischen- und Taktschlag: die Marke bleibt, die"
            + " Zeit zaehlt genau einmal, taetig nie ueber gemessen")
    void weltwechsel() {
        String[] welt = {"freimarken"};
        Messstelle messstelle = new Messstelle(new Wirtschaftsstand(
                Wirtschaftswerte.VORGABE.mitZeit(LANGER_TAKT)),
                wer -> new Messstelle.Ort(welt[0], 0, 64, 0));
        Spielzeitbuch buch = buch(LANGER_TAKT, messstelle);
        buch.gibNebenzug(zug, 1);
        buch.beginne(ANNA);
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA));
        zug.kommtAn();
        welt[0] = "farmwelt";
        uhr.weiter(Duration.ofSeconds(300));
        buch.schreibeFort(aktiv(ANNA));
        assertEquals(1, buch.offeneMarken());
        Spielzeitstand stand = ablage.echt.lies(ANNA, TAG);
        assertEquals(600L, stand.sekundenGesamt());
        assertTrue(stand.taetigGesamt().toSeconds() <= stand.sekundenGesamt());
    }

    @Test
    @DisplayName("H49-8 Rechnung: Teilung und Abstand in Schlaegen")
    void rechnung() {
        assertEquals(2, Zwischenstand.teileJeTakt(600, 5));
        assertEquals(2, Zwischenstand.teileJeTakt(310, 5));
        assertEquals(1, Zwischenstand.teileJeTakt(300, 5));
        assertEquals(1, Zwischenstand.teileJeTakt(60, 5));
        assertEquals(10, Zwischenstand.teileJeTakt(600, 1));
        assertEquals(1, Zwischenstand.teileJeTakt(600, 0));
        assertEquals(5, Zwischenstand.schlaegeJeZug(60, 5));
        assertEquals(2, Zwischenstand.schlaegeJeZug(120, 5));
        assertEquals(1, Zwischenstand.schlaegeJeZug(600, 5));
        assertEquals(0, Zwischenstand.schlaegeJeZug(60, 0));
    }

    @Test
    @DisplayName("H49-9 Leser: Vorgabe 5 ohne Klage, 0 heisst aus, Unbrauchbares klagt; die"
            + " ausgelieferte config.yml traegt 5")
    void leser() throws Exception {
        assertEquals(5L, Zwischenstand.ausKonfiguration(new YamlConfiguration()).minuten());
        assertEquals(List.of(), Zwischenstand.ausKonfiguration(new YamlConfiguration()).klagen());
        for (Object falsch : List.of("fuenf", -1, 61, 2.5)) {
            YamlConfiguration datei = new YamlConfiguration();
            datei.set(Zwischenstand.PFAD, falsch);
            Zwischenstand.Ergebnis gelesen = Zwischenstand.ausKonfiguration(datei);
            assertEquals(5L, gelesen.minuten(), String.valueOf(falsch));
            assertEquals(1, gelesen.klagen().size(), String.valueOf(falsch));
        }
        YamlConfiguration aus = new YamlConfiguration();
        aus.set(Zwischenstand.PFAD, 0);
        assertEquals(0L, Zwischenstand.ausKonfiguration(aus).minuten());
        // Mit den Vorgaben des Jars (wie getConfig()): Fehlen wird trotzdem erkannt.
        YamlConfiguration ohne = new YamlConfiguration();
        ohne.setDefaults(aus);
        assertTrue(Zwischenstand.ausKonfiguration(ohne).fehlt());
        assertTrue(Zwischenstand.ausKonfiguration(new YamlConfiguration()).bericht().get(0)
                .startsWith(Zwischenstand.PFAD + " steht nicht in deiner config.yml"),
                "fehlt wird genannt, im Wortlaut der Wirtschaftsliste");
        assertFalse(Zwischenstand.ausKonfiguration(aus).fehlt());
        try (InputStreamReader leser = new InputStreamReader(
                getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration werk = YamlConfiguration.loadConfiguration(leser);
            assertEquals(5, werk.get(Zwischenstand.PFAD));
        }
    }

    @Test
    @DisplayName("H49-10 Der echte Faden: hoechstens ein Zug, der Fehlschlag steht im Protokoll"
            + " und wird nicht wiederholt, das Abschalten wartet begrenzt")
    void echterFaden() throws Exception {
        List<String> zeilen = Collections.synchronizedList(new ArrayList<>());
        Logger protokoll = stumm();
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                zeilen.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        ablage.halt = new CountDownLatch(1);
        ablage.wirft = true;
        Spielzeitnebenzug faden = new Spielzeitnebenzug(ablage, protokoll);
        List<Spielzeitablage.Zuschlag> fracht = List.of(
                Spielzeitablage.Zuschlag.nurAnwesend(ANNA, TAG, 300L));
        assertTrue(faden.schicke(fracht));
        assertTrue(ablage.drin.await(5, TimeUnit.SECONDS));
        assertTrue(faden.unterwegs());
        assertFalse(faden.bereit());
        assertFalse(faden.schicke(fracht), "kein zweiter Zug, auch keine Warteschlange");
        assertFalse(faden.beende(Duration.ofMillis(50)), "die Frist laeuft ab, der Zug haengt");
        ablage.halt.countDown();
        assertTrue(faden.beende(Duration.ofSeconds(5)), "der Faden ist durch");
        assertFalse(faden.unterwegs());
        assertEquals(1, ablage.zuege, "nie wiederholt");
        assertFalse(faden.schicke(fracht), "nach dem Abschalten nimmt er nichts mehr an");
        assertTrue(zeilen.stream().anyMatch(z -> z.startsWith(
                "Spielzeit-Zwischenstand nicht geschrieben: 300 Sekunden von 1 Spieler(n)")),
                String.valueOf(zeilen));
        assertFalse(Spielzeitbuch.Nebenzug.KEINER.schicke(fracht));
    }

    @Test
    @DisplayName("H49-11 Verdrahtung: Anmeldung vor starte(), Beenden in beendeRunde49, der"
            + " Zeitgeber ruft den Teilschlag")
    void verdrahtung() throws Exception {
        String plugin = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        String wache = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/Spielzeitwache.java"));
        int anmeldung = plugin.indexOf("richteZwischenstandEin(buch);");
        int start = plugin.indexOf("spielzeitwache.starte();");
        assertTrue(anmeldung > 0 && anmeldung < start, "vor dem Stellen des Zeitgebers");
        int runde = plugin.indexOf("private void beendeRunde49() {");
        int ende = plugin.indexOf("beendeZwischenstand();", runde);
        assertTrue(runde > 0 && ende > runde
                && ende < plugin.indexOf("\n    }\n", runde), "im Beenden der Runde 49");
        assertTrue(plugin.indexOf("this::beendeRunde49") < plugin.indexOf(
                "abschalten(\"Spielzeittakt\""), "vor dem Spielzeittakt");
        assertTrue(wache.contains(".runTaskTimer(plugin, this::teilschlag, abstand, abstand)"));
        assertTrue(wache.contains("buch.zwischenstand(untaetigkeiten())"));
    }

    // --- H49-Behebung: ein Zug OHNE Verbindung gibt seine Fracht zurueck --------------

    @Test
    @DisplayName("H49-12 Takt 60, Ausfall endet zwischen 5. und 6. Sperrschlag: der Zug ohne"
            + " Verbindung gibt zurueck, der Schreibversuch danach nimmt alles mit")
    void zugOhneVerbindungGibtZurueck() {
        Spielzeitbuch buch = buch(Zeitwerte.VORGABE, new SpielzeitbuchTest.Messprobe());
        buch.gibNebenzug(zug, Zwischenstand.schlaegeJeZug(60, 5));
        buch.beginne(ANNA);
        ablage.wirft = true;
        uhr.weiter(Duration.ofSeconds(60));
        buch.schreibeFort(aktiv(ANNA));
        assertTrue(buch.gesperrt(), "der erste Takt scheitert wie bisher (60 s verloren)");
        for (int schlag = 1; schlag <= 5; schlag++) {
            uhr.weiter(Duration.ofSeconds(60));
            buch.schreibeFort(aktiv(ANNA));
        }
        assertEquals(1, zug.abgeschickt.size(), "der fuenfte Sperrschlag schickt");
        assertEquals(300L, summe(zug.abgeschickt.get(0)));
        zug.scheitertOhneVerbindung();
        // Die Datenbank ist zwischen dem 5. und 6. Sperrschlag zurueck.
        ablage.wirft = false;
        uhr.weiter(Duration.ofSeconds(60));
        buch.schreibeFort(aktiv(ANNA));
        assertFalse(buch.gesperrt());
        assertEquals(360L, gesamt(ANNA), "300 zurueckgegeben + 60 dieses Schlags");
        assertEquals(0L, zug.verloren);
        assertEquals(List.of(), merker.inhalt);
        assertEquals(List.of(), zug.rueckgabe, "genau einmal abgeholt");
    }

    @Test
    @DisplayName("H49-13 Takt 600, Datenbank ueber 20 min weg: jeder Zug ohne Verbindung"
            + " gibt zurueck, der erste Zug nach der Rueckkehr traegt alles - gemessen ="
            + " geschrieben + verloren")
    void langerAusfallOhneAbsturz() {
        Spielzeitbuch buch = langesBuch();
        buch.beginne(ANNA);
        ablage.wirft = true;
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA));
        zug.scheitert();
        uhr.weiter(Duration.ofSeconds(300));
        buch.schreibeFort(aktiv(ANNA));
        assertTrue(buch.gesperrt(), "Zug und erster Takt scheitern wie bisher: 600 s weg");
        long verlorenVorher = zug.verloren + 300L;
        // 20 Minuten tot: vier Sperrschlaege, jeder schickt, jeder Zug bekommt keine
        // Verbindung und gibt zurueck.
        for (int schlag = 1; schlag <= 4; schlag++) {
            uhr.weiter(Duration.ofSeconds(300));
            if (schlag % 2 == 1) {
                buch.zwischenstand(aktiv(ANNA));
            } else {
                buch.schreibeFort(aktiv(ANNA));
            }
            assertEquals(300L * schlag, summe(zug.abgeschickt.get(zug.abgeschickt.size() - 1)),
                    "Schlag " + schlag + ": der Zug traegt alles bisher Gemessene");
            zug.scheitertOhneVerbindung();
        }
        assertEquals(1200L, summe(zug.rueckgabe));
        // Abgeholt wird beim naechsten Schlag - und sofort gesichert.
        uhr.weiter(Duration.ofSeconds(300));
        ablage.wirft = false;
        buch.zwischenstand(aktiv(ANNA));
        assertEquals(1500L, summe(zug.abgeschickt.get(zug.abgeschickt.size() - 1)));
        zug.kommtAn();
        assertEquals(1500L, gesamt(ANNA), "20 min zurueckgegeben + 5 min dieses Schlags");
        assertEquals(2100L, gesamt(ANNA) + verlorenVorher, "35 min gemessen, nichts doppelt");
    }

    @Test
    @DisplayName("H49-14 Zurueckgegebenes wartet in der Sperre in der Sicherung (ein Abgang"
            + " schreibt nicht); das Abschalten holt zum letzten Mal ab und schreibt es")
    void rueckgabeInDerSicherungUndBeimAbschalten() {
        Spielzeitbuch buch = langesBuch();
        buch.beginne(ANNA);
        buch.beginne(BERT);
        ablage.wirft = true;
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA, BERT));
        zug.kommtAn();
        uhr.weiter(Duration.ofSeconds(300));
        buch.schreibeFort(aktiv(ANNA, BERT));
        assertTrue(buch.gesperrt(), "der Takt scheitert: je 300 s verloren");
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA, BERT));
        zug.scheitertOhneVerbindung();
        uhr.weiter(Duration.ofSeconds(60));
        buch.schliesse(BERT, Duration.ZERO);
        assertEquals(660L, summe(merker.inhalt), "600 zurueckgelegt + Berts letzte Minute,"
                + " gesichert");
        assertEquals(300L, summe(buch.wartende(ANNA)), "fuer die Anzeige sichtbar");
        assertEquals(0L, zug.verloren);
        ablage.wirft = false;
        uhr.weiter(Duration.ofSeconds(40));
        assertEquals(1, buch.schliesseAlles(aktiv(ANNA)));
        assertEquals(300L + 300L + 100L, gesamt(ANNA), "Zug + zurueckgegeben + offen");
        assertEquals(300L + 300L + 60L, gesamt(BERT), "Zug + zurueckgegeben + Abgang");
        assertEquals(List.of(), merker.inhalt);
        assertTrue(zug.rueckgabeZu, "das Abschalten holt zum letzten Mal ab");
    }

    @Test
    @DisplayName("H49-15 Der echte Faden: ohne Verbindung keine Verlustzeile, die Fracht kommt"
            + " beim naechsten Schlag zurueck und wird genau einmal geschrieben")
    void echterFadenOhneVerbindung() throws Exception {
        List<String> zeilen = mitschrift();
        ExecutorService ein = Executors.newSingleThreadExecutor();
        Spielzeitnebenzug faden = new Spielzeitnebenzug(ablage, protokollMit(zeilen), ein);
        Spielzeitbuch buch = buch(LANGER_TAKT, new SpielzeitbuchTest.Messprobe());
        buch.gibNebenzug(faden, Zwischenstand.schlaegeJeZug(600, 5));
        buch.beginne(ANNA);
        ablage.ohneVerbindung = true;
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA));
        // Derselbe eine Faden: Ist diese Leeraufgabe durch, ist der Zug es auch.
        ein.submit(() -> { }).get(5, TimeUnit.SECONDS);
        assertFalse(faden.unterwegs());
        assertTrue(zeilen.stream().anyMatch(z -> z.startsWith(
                "Spielzeit-Zwischenstand ohne Verbindung zur Datenbank: 300 Sekunden von 1")),
                String.valueOf(zeilen));
        assertFalse(zeilen.stream().anyMatch(z -> z.contains("verloren")),
                String.valueOf(zeilen));
        ablage.ohneVerbindung = false;
        uhr.weiter(Duration.ofSeconds(300));
        buch.schreibeFort(aktiv(ANNA));
        assertEquals(600L, gesamt(ANNA), "300 zurueckgegeben + 300 dieses Takts");
        assertEquals(2, ablage.zuege, "der Zug ohne Verbindung und EIN Schreibzug");
        assertEquals(List.of(), faden.zurueck(false), "nichts mehr in der Rueckgabe");
        assertTrue(faden.beende(Duration.ofSeconds(5)));
    }

    @Test
    @DisplayName("H49-16 Der echte Faden haengt ueber das Abschalten hinaus: was er danach"
            + " ohne Verbindung zurueckgaebe, liest niemand mehr - er meldet es als Verlust")
    void echterFadenNachDemLetztenAbholen() throws Exception {
        List<String> zeilen = mitschrift();
        ablage.halt = new CountDownLatch(1);
        ablage.ohneVerbindung = true;
        Spielzeitnebenzug faden = new Spielzeitnebenzug(ablage, protokollMit(zeilen));
        Spielzeitbuch buch = buch(LANGER_TAKT, new SpielzeitbuchTest.Messprobe());
        buch.gibNebenzug(faden, 1);
        buch.beginne(ANNA);
        uhr.weiter(Duration.ofSeconds(300));
        buch.zwischenstand(aktiv(ANNA));
        assertTrue(ablage.drin.await(5, TimeUnit.SECONDS));
        assertFalse(faden.beende(Duration.ofMillis(50)), "der Zug haengt");
        uhr.weiter(Duration.ofSeconds(60));
        assertEquals(0, buch.schliesseAlles(aktiv(ANNA)), "nicht neben dem Zug geschrieben");
        assertEquals(60L, summe(merker.inhalt), "nur die offene Minute in der Sicherung");
        ablage.halt.countDown();
        assertTrue(faden.beende(Duration.ofSeconds(5)));
        assertEquals(List.of(), faden.zurueck(false), "die Rueckgabe ist zu");
        assertTrue(zeilen.stream().anyMatch(z -> z.startsWith(
                "Spielzeit-Zwischenstand nicht geschrieben: 300 Sekunden von 1 Spieler(n)")),
                String.valueOf(zeilen));
    }

    private static List<String> mitschrift() {
        return Collections.synchronizedList(new ArrayList<>());
    }

    private static Logger protokollMit(List<String> zeilen) {
        Logger protokoll = stumm();
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                zeilen.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return protokoll;
    }
}
