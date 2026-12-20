package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.SpeicherKiFragen;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Fang in {@code KiFrageBefehle.stelle} [Bahn K57]: wirft die Auskunft, schriebe Paper
 * "Command exception: /frage &lt;Text&gt;" mit dem Fragetext ins Protokoll. Darum faengt der
 * Befehl RuntimeException und LinkageError, schreibt nur den Typ und sagt dem Spieler den
 * Satz der Stoerung.
 */
@DisplayName("Fang im Befehl /frage (Bahn K57)")
class KiFrageFangBahnK57Test {

    private static final UUID ANNA = Spielerprobe.kennungAus(5701);
    private static final String GEHEIM = "Mein Geheimtext Zebrastreifen";
    private static final Logger FREIMARKEN = Logger.getLogger("Freimarken");

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    /** Eine Auskunft, deren Werte-Geber wirft: stelle() ruft ihn als Erstes. */
    private static Kiauskunft werfende(Supplier<Kiwerte> werte) {
        return new Kiauskunft(new SpeicherKiFragen(), werte, () -> "https://beispiel.invalid/wiki",
                Sprachprobe.spracheAusDemJar(), wer -> null, Mitgliedsfrage::istMitglied,
                new Kiauskunft.Faeden() {
                    @Override
                    public void hintergrund(Runnable arbeit) {
                        arbeit.run();
                    }

                    @Override
                    public void haupt(Runnable arbeit) {
                        arbeit.run();
                    }
                }, Instant::now, System::nanoTime, () -> ZoneId.of("Europe/Berlin"),
                Logger.getAnonymousLogger());
    }

    private static String text(List<Component> zeilen) {
        List<String> klar = new ArrayList<>();
        for (Component zeile : zeilen) {
            klar.add(PlainTextComponentSerializer.plainText().serialize(zeile));
        }
        return String.join(" | ", klar);
    }

    /** Fuehrt /frage aus; liefert, was der Spieler las, und fuellt die Protokollzeilen. */
    private static String frage(Supplier<Kiwerte> werte, List<String> zeilen) {
        List<Component> las = new ArrayList<>();
        Spielerprobe anna = new Spielerprobe("Anna", ANNA, KiFrageBefehle.RECHT).schreibtNach(las);
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Kiauskunft auskunft = werfende(werte);
        List<LogRecord> aufnahme = Collections.synchronizedList(new ArrayList<>());
        Handler griff = new Handler() {
            @Override
            public void publish(LogRecord eintrag) {
                aufnahme.add(eintrag);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        FREIMARKEN.addHandler(griff);
        try {
            Befehlsprobe baum = new Befehlsprobe(List.of(
                    new KiFrageBefehle(() -> auskunft, sprache).frage()));
            assertDoesNotThrow(() -> baum.tippe("frage " + GEHEIM, anna));
        } finally {
            FREIMARKEN.removeHandler(griff);
        }
        synchronized (aufnahme) {
            for (LogRecord r : aufnahme) {
                zeilen.add(r.getLevel() + " " + r.getMessage()
                        + (r.getThrown() == null ? "" : " " + r.getThrown())
                        + (r.getParameters() == null ? "" : " "
                                + java.util.Arrays.toString(r.getParameters())));
            }
        }
        return text(las);
    }

    private static String stoerungssatz() {
        return text(Sprachprobe.spracheAusDemJar()
                .bau(KiSatz.FEST_STOERUNG, 1L, Einsatz.keine()));
    }

    @Test
    @DisplayName("57k-p1 wirft die Auskunft: der Befehl wirft nicht, der Spieler liest genau"
            + " den Stoerungssatz")
    void spielerBekommtDenStoerungssatz() {
        List<String> zeilen = new ArrayList<>();
        String las = frage(() -> {
            throw new IllegalStateException("kaputt " + GEHEIM);
        }, zeilen);
        assertFalse(stoerungssatz().isEmpty(), "der Satz ist nicht leer");
        assertEquals(stoerungssatz(), las);
    }

    @Test
    @DisplayName("57k-p2 ins Protokoll geht nur der Typ, nie der Fragetext oder die Meldung")
    void nurDerTypImProtokoll() {
        List<String> zeilen = new ArrayList<>();
        frage(() -> {
            throw new IllegalStateException("kaputt " + GEHEIM);
        }, zeilen);
        assertEquals(1, zeilen.size(), zeilen.toString());
        assertEquals("WARNING Auskunft: /frage gescheitert (IllegalStateException).",
                zeilen.get(0));
        for (String zeile : zeilen) {
            assertFalse(zeile.contains("Zebrastreifen") || zeile.contains("Geheimtext"), zeile);
            assertFalse(zeile.contains("kaputt"), zeile);
        }
    }

    @Test
    @DisplayName("57k-p3 ein LinkageError (NoClassDefFoundError) wird ebenso gefangen")
    void linkageErrorGleich() {
        List<String> zeilen = new ArrayList<>();
        String las = frage(() -> {
            throw new NoClassDefFoundError("de/freimarken/Fehlt " + GEHEIM);
        }, zeilen);
        assertEquals(stoerungssatz(), las);
        assertEquals(List.of("WARNING Auskunft: /frage gescheitert (NoClassDefFoundError)."),
                zeilen);
        assertTrue(zeilen.stream().noneMatch(z -> z.contains("Zebrastreifen")), zeilen.toString());
    }
}
