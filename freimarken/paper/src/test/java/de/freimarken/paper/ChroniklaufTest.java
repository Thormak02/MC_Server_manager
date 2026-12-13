package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Art;
import de.freimarken.kern.Chronikablage;
import de.freimarken.kern.Chronikart;
import de.freimarken.kern.Chronikzeile;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Punktebuch;
import de.freimarken.kern.SpeicherChronik;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.SpeicherTermine;
import de.freimarken.kern.SpeicherWettbewerb;
import de.freimarken.kern.Terminablage;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zugattrappe;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Der Chroniklauf")
class ChroniklaufTest {

    private static final String WELT = "freimarken:freistaedte";
    private static final UUID ANNA = new UUID(0L, 1L);

    /** In Berlin 12:00 Uhr am 3.12. */
    private static final Instant MITTAG = Instant.parse("2026-12-03T11:00:00Z");

    private final SpeicherChronik chronik = new SpeicherChronik();
    private final SpeicherLager lager = new SpeicherLager();
    private final SpeicherTermine termine = new SpeicherTermine();
    private final SpeicherWettbewerb wettbewerb = new SpeicherWettbewerb();
    private final Zugattrappe stoerung = new Zugattrappe(new Speicherzug());
    private final List<Punktebuch.Platz> inseln = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    private Instant jetzt = MITTAG;

    private final Chroniklauf lauf = new Chroniklauf(
            stoerung.um(Chronikablage.class, "chronik", chronik), lager, WELT,
            stoerung.um(Terminablage.class, "termine", termine), wettbewerb, () -> inseln,
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE), () -> jetzt, protokoll());

    private Logger protokoll() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokoll.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return logger;
    }

    private void insel(long id) {
        inseln.clear();
        inseln.add(new Punktebuch.Platz(1, new Parzelle(id, "freimarken:wolken", 0, 0, ANNA,
                java.util.Set.of(), 0L, MITTAG, Art.WOLKE, Parzelle.KEIN_ELTERNTEIL,
                de.freimarken.kern.Zustand.AKTIV, Parzelle.KEIN_NAME, Parzelle.KEINE_RECHTE,
                Parzelle.KEINE_KASSE, Parzelle.KEINE_REGELN, Parzelle.NIE_BESUCHT), 70L, 1,
                MITTAG));
    }

    private List<String> arten() {
        return chronik.alle().stream().map(zeile -> zeile.art().schluessel()).toList();
    }

    private void nach(int minuten) {
        jetzt = MITTAG.plusSeconds(minuten * 60L);
        lauf.imTakt();
    }

    /** Eine Stadt, ein Termin, ein Lauf mit Punkten und eine Insel. */
    private void ereignisse() {
        lager.freistadtAnlegen(WELT, 1, 1, ANNA, 5L, "lindau");
        termine.lege("Adventsbauen", "", MITTAG, MITTAG, null, MITTAG);
        LocalDate gestern = LocalDate.of(2026, 12, 2);
        wettbewerb.meldeAn(ANNA, gestern, 0L);
        wettbewerb.zaehlePunkte(ANNA, gestern, 5);
        wettbewerb.merkeAbgeschlossen(gestern, MITTAG);
        insel(7L);
    }

    @Test
    @DisplayName("Schon der erste Takt traegt alles ein, die Stadt mit ihrem Weltschluessel")
    void ersterTakt() {
        ereignisse();

        nach(0);

        assertEquals(List.of("stadt_gegruendet", "termin", "angelsieger", "inselspitze"), arten());
        Chronikzeile stadt = chronik.alle().getFirst();
        assertEquals(List.of("lindau", WELT), List.of(stadt.name(), stadt.welt()));
        assertEquals(List.of("Chronik: 1 neu (Staedte).", "Chronik: 1 neu (Termine).",
                "Chronik: 1 neu (Angelwettbewerb).", "Chronik: 1 neu (Inseln)."), protokoll);
    }

    @Test
    @DisplayName("Hoechstens einmal je Stunde - und die Inseln nur einmal am Tag")
    void jeStunde() {
        nach(0);
        ereignisse();
        nach(59);
        assertEquals(List.of(), arten());

        nach(60);
        assertEquals(List.of("stadt_gegruendet", "termin", "angelsieger"), arten());

        nach(12 * 60);
        assertEquals(Chronikart.INSELSPITZE, chronik.alle().getLast().art(), "nach Mitternacht");
    }

    @Test
    @DisplayName("Eine gestoerte Quelle haelt die anderen nicht auf, und die naechste Stunde holt sie nach")
    void gestoerteQuelle() {
        ereignisse();
        // chronik.merke fuer die Stadt, dann termine.beendete
        stoerung.neu();
        stoerung.wirftNach(2, new IllegalStateException("keine Verbindung"));

        nach(0);
        assertEquals(List.of("stadt_gegruendet", "angelsieger", "inselspitze"), arten());
        assertEquals("Die Chronik (Termine) ging nicht: IllegalStateException", protokoll.get(1));

        nach(60);
        assertEquals("termin", arten().getLast());
    }

    @Test
    @DisplayName("Ist die Chronik selbst nicht zu lesen, geht der Takt weiter")
    void gestoerteChronik() {
        Chroniklauf kaputt = new Chroniklauf(new Chronikablage() {
            @Override
            public boolean merke(Chronikzeile neue) {
                throw new AssertionError("ohne den Bestand darf nichts hinein");
            }

            @Override
            public List<Chronikzeile> alle() {
                throw new IllegalStateException("keine Verbindung");
            }

            @Override
            public boolean verbirg(Chronikart art, String bezug) {
                return false;
            }
        }, lager, WELT, termine, wettbewerb, () -> inseln,
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), () -> jetzt, protokoll());

        kaputt.imTakt();

        assertEquals(List.of("Die Chronik ging nicht: IllegalStateException"), protokoll);
    }

    @Test
    @DisplayName("47y Ein Sieg ueber einen Gegner wird eine Zeile mit Bezwinger; vor gibGegner keine Quelle")
    void gegnerSieg() {
        de.freimarken.kern.SpeicherGegner gegner = new de.freimarken.kern.SpeicherGegner();
        UUID kampf = UUID.randomUUID();
        UUID alt = UUID.randomUUID();
        gegner.beginne(new de.freimarken.kern.Gegnerablage.Kampf(kampf, "hochwald",
                "hirschkoenig", de.freimarken.kern.Gegnerablage.Weg.WILD, null, 0L,
                MITTAG.minusSeconds(600L), de.freimarken.kern.Gegnerablage.Stand.OFFEN));
        // Vor dem Fenster (sieben Tage, heute eingeschlossen): kommt nicht mehr.
        gegner.beginne(new de.freimarken.kern.Gegnerablage.Kampf(alt, "hochwald",
                "hirschkoenig", de.freimarken.kern.Gegnerablage.Weg.WILD, null, 0L,
                MITTAG.minusSeconds(8L * 86_400L), de.freimarken.kern.Gegnerablage.Stand.OFFEN));
        for (UUID k : List.of(kampf, alt)) {
            gegner.legeAnteil(k, new de.freimarken.kern.Gegnertopf.Anteil(ANNA, 5L, 1000, 900L));
            gegner.schliesse(k, de.freimarken.kern.Gegnerablage.Stand.SIEG);
        }
        nach(0);
        assertEquals(List.of(), arten(), "ohne gibGegner keine Quelle");

        lauf.gibGegner(() -> gegner, () -> de.freimarken.kern.Gegnerwerte.AUS,
                welt -> "Hochwald");
        nach(60);
        assertEquals(List.of("gegner_sieg"), arten());
        Chronikzeile zeile = chronik.alle().getFirst();
        assertEquals(List.of(kampf.toString(), "hirschkoenig (Hochwald)", "hochwald"),
                List.of(zeile.bezug(), zeile.name(), zeile.welt()));
        assertEquals(ANNA, zeile.spieler());
        assertEquals("Chronik: 1 neu (Gegner).", protokoll.getLast());
        nach(120);
        assertEquals(1, chronik.alle().size(), "zweimal nie");
    }
}
