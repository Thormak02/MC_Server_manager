package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.SpeicherVerknuepfungen;
import de.freimarken.kern.Verknuepfablage;
import de.freimarken.kern.Verknuepfcode;
import de.freimarken.kern.Verknuepfeintrag;
import de.freimarken.kern.Verknuepfung;
import de.freimarken.kern.Verknuepfwerte;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das taegliche Raeumen der abgelaufenen Verknuepfungscodes (Schritt 17).
 *
 * <p>Dass der Lauf im Takt HAENGT, haelt Tafel 31aj in {@code GrenzeTest} (jeder
 * Mitfahrer mit {@code imTakt} wird in {@code schlag()} gerufen). Hier steht, dass er
 * das Richtige tut: einmal am Tag, nur das Abgelaufene, und nach einer Stoerung beim
 * naechsten Schlag noch einmal.
 */
@DisplayName("Das Raeumen der Verknuepfungscodes")
class VerknuepfraeumungTest {

    /** 12:00 UTC am 28.11. - in Berlin 13:00, derselbe Tag. */
    private static final Instant MITTAGS = Instant.parse("2026-11-28T12:00:00Z");

    private final List<LogRecord> protokollzeilen = new ArrayList<>();
    private Logger protokoll;

    @BeforeEach
    void frisch() {
        protokollzeilen.clear();
        protokoll = Logger.getLogger("VerknuepfraeumungProbe-" + UUID.randomUUID());
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokollzeilen.add(satz);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    private static Wirtschaftsstand wirtschaft() {
        return new Wirtschaftsstand(Wirtschaftswerte.VORGABE);
    }

    private static Clock uhr(Instant wann) {
        return Clock.fixed(wann, ZoneId.of("UTC"));
    }

    private static Verknuepfung regel(Verknuepfablage ablage) {
        return new Verknuepfung(ablage, () -> Verknuepfwerte.VORGABE, grenze -> 0);
    }

    @Test
    @DisplayName("1 - der erste Schlag raeumt das Abgelaufene - und nur das")
    void ersterSchlagRaeumt() {
        var ablage = new SpeicherVerknuepfungen();
        UUID alt = UUID.randomUUID();
        UUID frisch = UUID.randomUUID();
        ablage.ersetze(new Verknuepfeintrag(Verknuepfcode.hash("ABCD2345"), alt,
                MITTAGS.minusSeconds(3600L), MITTAGS.minusSeconds(3000L)));
        ablage.ersetze(new Verknuepfeintrag(Verknuepfcode.hash("WXYZ6789"), frisch,
                MITTAGS.minusSeconds(60L), MITTAGS.plusSeconds(540L)));

        var ergebnis = new Verknuepfraeumung(regel(ablage), wirtschaft(), uhr(MITTAGS),
                protokoll).imTakt();

        assertEquals(1, ergebnis.geloescht());
        assertFalse(ergebnis.gestoert());
        assertEquals(Optional.empty(), ablage.vonSpieler(alt));
        assertTrue(ablage.vonSpieler(frisch).isPresent(), "ein gueltiger Code bleibt");
        assertEquals(1, protokollzeilen.size(), "eine Zeile ueber das Raeumen");
        assertFalse(protokollzeilen.get(0).getMessage().contains("ABCD"),
                "und kein Code darin");
    }

    @Test
    @DisplayName("2 - am selben Tag ein zweites Mal: nichts, nicht einmal eine Abfrage")
    void zweiterSchlagAmSelbenTag() {
        int[] abfragen = {0};
        Verknuepfablage zaehlend = zaehlendeAblage(abfragen, null);
        var raeumung = new Verknuepfraeumung(regel(zaehlend), wirtschaft(), uhr(MITTAGS),
                protokoll);

        raeumung.imTakt();
        raeumung.imTakt();

        assertEquals(1, abfragen[0], "am selben Tag genau EIN Raeumen - der Takt schlaegt"
                + " jede Minute, und jedes DELETE ginge uebers Netz");
    }

    @Test
    @DisplayName("3 - am naechsten Tag wird wieder geraeumt")
    void naechsterTag() {
        int[] abfragen = {0};
        Verknuepfablage zaehlend = zaehlendeAblage(abfragen, null);
        Instant[] jetzt = {MITTAGS};
        Clock wandernd = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.of("UTC");
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return jetzt[0];
            }
        };
        var raeumung = new Verknuepfraeumung(regel(zaehlend), wirtschaft(), wandernd,
                protokoll);

        raeumung.imTakt();
        jetzt[0] = MITTAGS.plusSeconds(86_400L);
        raeumung.imTakt();

        assertEquals(2, abfragen[0]);
    }

    @Test
    @DisplayName("4 - nach einer Stoerung versucht es der NAECHSTE Schlag erneut, und die Zeile nennt den Typ")
    void stoerungWirdWiederholt() {
        int[] abfragen = {0};
        Verknuepfablage kaputt = zaehlendeAblage(abfragen,
                new IllegalStateException("Datenbankfehler beim Raeumen"));
        var raeumung = new Verknuepfraeumung(regel(kaputt), wirtschaft(), uhr(MITTAGS),
                protokoll);

        var erstes = raeumung.imTakt();
        raeumung.imTakt();

        assertTrue(erstes.gestoert());
        assertEquals(2, abfragen[0], "kein Tagesmerker nach einer Stoerung - sonst kaeme"
                + " der naechste Versuch erst morgen");
        assertTrue(protokollzeilen.get(0).getMessage().contains("IllegalStateException"),
                protokollzeilen.get(0).getMessage());
    }

    @Test
    @DisplayName("5 - ohne Bauteile gibt es keine Raeumung")
    void pflichten() {
        var regel = regel(new SpeicherVerknuepfungen());
        assertThrows(IllegalArgumentException.class,
                () -> new Verknuepfraeumung(null, wirtschaft(), uhr(MITTAGS), protokoll));
        assertThrows(IllegalArgumentException.class,
                () -> new Verknuepfraeumung(regel, null, uhr(MITTAGS), protokoll));
        assertThrows(IllegalArgumentException.class,
                () -> new Verknuepfraeumung(regel, wirtschaft(), null, protokoll));
        assertThrows(IllegalArgumentException.class,
                () -> new Verknuepfraeumung(regel, wirtschaft(), uhr(MITTAGS), null));
    }

    /**
     * Eine Ablage, die ihre Raeumaufrufe zaehlt - und auf Wunsch dabei wirft.
     *
     * <p>Zaehlt VOR dem Wurf: Eine Mitschrift, die erst danach schreibt, saehe einen
     * werfenden Aufruf nie.
     */
    private static Verknuepfablage zaehlendeAblage(int[] abfragen, RuntimeException wurf) {
        return new Verknuepfablage() {
            @Override
            public void ersetze(Verknuepfeintrag eintrag) {
            }

            @Override
            public Optional<Verknuepfeintrag> vonSpieler(UUID spieler) {
                return Optional.empty();
            }

            @Override
            public Optional<Verknuepfeintrag> zuHash(String codeHash) {
                return Optional.empty();
            }

            @Override
            public int raeumeAb(Instant jetzt) {
                abfragen[0]++;
                if (wurf != null) {
                    throw wurf;
                }
                return 0;
            }
        };
    }
}
