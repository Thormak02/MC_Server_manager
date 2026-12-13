package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.SpeicherSpielzeit;
import de.freimarken.kern.Spielzeitablage;
import de.freimarken.kern.Spielzeitstand;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zeitwerte;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Bahn L44: Absturzsicherung des Spielzeit-Stapels hinter der Sperre. */
@DisplayName("Bahn L44: Spielzeit-Stapel ueberlebt einen Absturz")
class SpielzeitstapelBahnL44Test {

    private static final UUID ANNA = UUID.fromString("0000a11a-0000-0000-0000-000000004401");
    private static final UUID BERT = UUID.fromString("0000be27-0000-0000-0000-000000004402");
    private static final Instant START = Instant.parse("2026-11-03T12:00:00Z");
    private static final LocalDate TAG = LocalDate.of(2026, 11, 3);

    /** Eine Ablage, die auf Wunsch wirft und beim Schreiben festhaelt, was gesichert ist. */
    private static final class Ablage implements Spielzeitablage {
        final SpeicherSpielzeit echt = new SpeicherSpielzeit();
        boolean wirft;
        int zuege;
        Merker merker;
        final List<Integer> gesichertBeimZug = new ArrayList<>();

        @Override
        public void schreibeFort(List<Zuschlag> zuschlaege) {
            zuege++;
            if (merker != null) {
                gesichertBeimZug.add(merker.inhalt.size());
            }
            if (wirft) {
                throw new IllegalStateException("44l: Datenbank weg");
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

    /** Eine Sicherung im Speicher, die einen Absturz ueberlebt, weil die Probe sie haelt. */
    private static final class Merker implements Spielzeitbuch.Stapelsicherung {
        List<Spielzeitablage.Zuschlag> inhalt = List.of();
        int geschrieben;

        @Override
        public List<Spielzeitablage.Zuschlag> nimm() {
            List<Spielzeitablage.Zuschlag> da = inhalt;
            inhalt = List.of();
            return da;
        }

        @Override
        public boolean sichere(List<Spielzeitablage.Zuschlag> stapel) {
            geschrieben++;
            inhalt = List.copyOf(stapel);
            return true;
        }
    }

    private SpielzeitbuchTest.StellUhr uhr;
    private Ablage ablage;
    private Merker merker;

    @BeforeEach
    void vorher() {
        uhr = new SpielzeitbuchTest.StellUhr(START);
        ablage = new Ablage();
        merker = new Merker();
        ablage.merker = merker;
    }

    private Spielzeitbuch buch() {
        Logger stumm = Logger.getLogger("44l-" + UUID.randomUUID());
        stumm.setUseParentHandlers(false);
        return new Spielzeitbuch(new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitZeit(
                Zeitwerte.VORGABE)), ablage, new SpielzeitbuchTest.Messprobe(), uhr, stumm,
                merker);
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
    @DisplayName("44l-1 Absturz hinter der Sperre: der naechste Start schreibt die Sekunden"
            + " genau einmal")
    void absturzHinterDerSperre() {
        Spielzeitbuch erstes = buch();
        erstes.beginne(ANNA);
        erstes.beginne(BERT);
        ablage.wirft = true;
        uhr.weiter(Duration.ofSeconds(60));
        erstes.schreibeFort(aktiv(ANNA, BERT));
        assertTrue(erstes.gesperrt());
        // Zwei ausgesetzte Schlaege - sie liegen nur auf dem Stapel und in der Sicherung.
        uhr.weiter(Duration.ofSeconds(60));
        erstes.schreibeFort(aktiv(ANNA, BERT));
        uhr.weiter(Duration.ofSeconds(60));
        erstes.schreibeFort(aktiv(ANNA, BERT));
        assertEquals(240L, summe(merker.inhalt), "2 Schlaege x 2 Spieler x 60 s gesichert");

        // Absturz: kein schliesseAlles. Die Datenbank ist beim naechsten Start wieder da.
        ablage.wirft = false;
        int zuegeVorher = ablage.zuege;
        Spielzeitbuch zweites = buch();
        assertEquals(240L, summe(merker.inhalt),
                "nach dem Holen sofort wieder gesichert - bis zum ersten Schreibzug");
        zweites.beginne(ANNA);
        uhr.weiter(Duration.ofSeconds(60));
        zweites.schreibeFort(aktiv(ANNA));

        assertEquals(zuegeVorher + 1, ablage.zuege, "ein Schreibzug");
        assertEquals(120L + 60L, gesamt(ANNA), "ANNA: zwei gerettete Schlaege + der neue");
        assertEquals(120L, gesamt(BERT), "BERT ist nicht mehr da, seine Zeit kommt doch an");
        assertTrue(merker.inhalt.isEmpty(), "nach dem Schreibzug ist die Sicherung leer");

        // Und ein dritter Start findet nichts mehr - nichts zaehlt doppelt.
        buch();
        assertEquals(180L, gesamt(ANNA));
        assertTrue(merker.inhalt.isEmpty());
    }

    @Test
    @DisplayName("44l-2 die Sicherung ist VOR jedem Schreibzug leer - auch vor dem, der"
            + " scheitert")
    void leerVorDemZug() {
        Spielzeitbuch buch = buch();
        buch.beginne(ANNA);
        ablage.wirft = true;
        uhr.weiter(Duration.ofSeconds(60));
        buch.schreibeFort(aktiv(ANNA));
        while (buch.gesperrt()) {
            uhr.weiter(Duration.ofSeconds(60));
            buch.schreibeFort(aktiv(ANNA));
        }
        assertFalse(merker.inhalt.isEmpty(), "die Sperre hat gesichert");
        uhr.weiter(Duration.ofSeconds(60));
        buch.schreibeFort(aktiv(ANNA));

        assertEquals(List.of(0, 0), ablage.gesichertBeimZug,
                "jeder Zug sah eine leere Sicherung - was an die Ablage ging, findet kein"
                        + " naechster Start mehr");
    }

    @Test
    @DisplayName("44l-3 Normalbetrieb ohne Sperre beruehrt die Sicherung nie")
    void normalbetriebOhnePlattengang() {
        Spielzeitbuch buch = buch();
        buch.beginne(ANNA);
        for (int i = 0; i < 5; i++) {
            uhr.weiter(Duration.ofSeconds(60));
            buch.schreibeFort(aktiv(ANNA));
        }
        buch.schliesse(ANNA, Duration.ZERO);
        assertEquals(0, merker.geschrieben, "kein einziger Plattengang");
        assertEquals(300L, gesamt(ANNA));
    }

    @Test
    @DisplayName("44l-4 Abgang hinter der Sperre landet in der Sicherung")
    void abgangHinterDerSperre() {
        Spielzeitbuch buch = buch();
        buch.beginne(ANNA);
        buch.beginne(BERT);
        ablage.wirft = true;
        uhr.weiter(Duration.ofSeconds(60));
        buch.schreibeFort(aktiv(ANNA, BERT));
        uhr.weiter(Duration.ofSeconds(30));
        buch.schliesse(ANNA, Duration.ZERO);
        assertEquals(30L, summe(merker.inhalt), "ANNAs letzte halbe Minute ist gesichert");
    }

    @Test
    @DisplayName("44l-5 die Datei: hin und zurueck, Holen loescht, leer loescht, Unsinn wird"
            + " uebergangen")
    void dieDatei(@TempDir Path ordner) throws Exception {
        Logger stumm = Logger.getLogger("44l-datei-" + UUID.randomUUID());
        stumm.setUseParentHandlers(false);
        Spielzeitstapeldatei datei = new Spielzeitstapeldatei(ordner, stumm);
        Path pfad = ordner.resolve(Spielzeitstapeldatei.DATEI);
        List<Spielzeitablage.Zuschlag> stapel = List.of(
                new Spielzeitablage.Zuschlag(ANNA, TAG, 60L, 45L),
                new Spielzeitablage.Zuschlag(BERT, TAG.plusDays(1), 30L, 0L));

        assertTrue(datei.sichere(stapel));
        assertTrue(Files.isRegularFile(pfad));
        assertEquals(stapel, datei.nimm());
        assertFalse(Files.exists(pfad), "Holen loescht");
        assertEquals(List.of(), datei.nimm(), "ein zweites Holen findet nichts");

        assertTrue(datei.sichere(stapel));
        assertTrue(datei.sichere(List.of()));
        assertFalse(Files.exists(pfad), "ein leerer Stapel loescht die Datei");

        Files.write(pfad, List.of("# Kopf", Spielzeitstapeldatei.alsZeile(stapel.get(0)),
                "kaputt;2026-11-03;5;1", ANNA + ";2026-11-03;-5;0"), StandardCharsets.UTF_8);
        assertEquals(List.of(stapel.get(0)), datei.nimm());
        assertNull(Spielzeitstapeldatei.ausZeile(ANNA + ";2026-11-03;10;11"),
                "taetig ueber gemessen ist unlesbar, nicht ein Wurf");
    }

    @Test
    @DisplayName("44l-6 Quelltext: das Plugin baut das Spielzeitbuch MIT der Datei")
    void verdrahtet() throws Exception {
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int bau = plugin.indexOf("Spielzeitbuch buch = new Spielzeitbuch(");
        assertTrue(bau >= 0, "der Bau steht im Plugin");
        int ende = plugin.indexOf(';', bau);
        assertTrue(plugin.substring(bau, ende).contains("new Spielzeitstapeldatei("),
                "ohne Datei waere die Sicherung gebaut und doch wirkungslos");
    }
}
