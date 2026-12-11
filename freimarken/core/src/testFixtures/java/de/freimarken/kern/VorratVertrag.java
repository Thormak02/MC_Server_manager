package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was JEDE {@link Vorratsablage} halten muss [10.12.2026, A28] - SpeicherVorrat und
 * MariaVorrat erben diese Proben.
 */
public abstract class VorratVertrag {

    /** Ein fester Zeitpunkt fuer {@code zuletzt}. */
    public static final Instant JETZT = Instant.parse("2026-12-10T10:00:00Z");

    /** Eine frische, leere Ablage. */
    protected abstract Vorratsablage ablage();

    @Test
    @DisplayName("Vorrat: ein unbekannter Traeger hat 0 Ladungen, jede Art")
    void unbekannt() {
        Vorratsablage a = ablage();
        UUID wer = UUID.randomUUID();
        for (Vorratsart art : Vorratsart.values()) {
            assertEquals(0, a.gib(wer, art), art.posten());
        }
    }

    @Test
    @DisplayName("Vorrat: fuegeHinzu addiert (3 + 2 = 5), je Art und je Traeger getrennt")
    void addiert() {
        Vorratsablage a = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        assertEquals(3, a.fuegeHinzu(anna, Vorratsart.FEUERWERKSKISTE, 3, JETZT));
        assertEquals(5, a.fuegeHinzu(anna, Vorratsart.FEUERWERKSKISTE, 2, JETZT));
        assertEquals(5, a.gib(anna, Vorratsart.FEUERWERKSKISTE));
        assertEquals(0, a.gib(anna, Vorratsart.AUSRUF));
        assertEquals(0, a.gib(bert, Vorratsart.FEUERWERKSKISTE));
        assertEquals(1, a.fuegeHinzu(bert, Vorratsart.KONFETTI, 1, JETZT));
        assertEquals(5, a.gib(anna, Vorratsart.FEUERWERKSKISTE));
    }

    @Test
    @DisplayName("Vorrat: Hinzufuegen mit 0 oder weniger wirft und aendert nichts")
    void nurMehrAlsNull() {
        Vorratsablage a = ablage();
        UUID anna = UUID.randomUUID();
        a.fuegeHinzu(anna, Vorratsart.AUSRUF, 2, JETZT);
        assertThrows(IllegalArgumentException.class,
                () -> a.fuegeHinzu(anna, Vorratsart.AUSRUF, 0, JETZT));
        assertThrows(IllegalArgumentException.class,
                () -> a.fuegeHinzu(anna, Vorratsart.AUSRUF, -5, JETZT));
        assertEquals(2, a.gib(anna, Vorratsart.AUSRUF));
    }

    @Test
    @DisplayName("Vorrat: ohne Ladung gibt verbrauche false und nichts wird negativ; mit"
            + " Ladung genau eine weniger")
    void verbrauchtNieUnterNull() {
        Vorratsablage a = ablage();
        UUID anna = UUID.randomUUID();
        assertFalse(a.verbrauche(anna, Vorratsart.KONFETTI, JETZT), "unbekannt");
        assertEquals(0, a.gib(anna, Vorratsart.KONFETTI));
        a.fuegeHinzu(anna, Vorratsart.KONFETTI, 2, JETZT);
        assertTrue(a.verbrauche(anna, Vorratsart.KONFETTI, JETZT));
        assertEquals(1, a.gib(anna, Vorratsart.KONFETTI));
        assertTrue(a.verbrauche(anna, Vorratsart.KONFETTI, JETZT));
        assertEquals(0, a.gib(anna, Vorratsart.KONFETTI));
        assertFalse(a.verbrauche(anna, Vorratsart.KONFETTI, JETZT), "Ladung 0");
        assertFalse(a.verbrauche(anna, Vorratsart.KONFETTI, JETZT), "noch einmal");
        assertEquals(0, a.gib(anna, Vorratsart.KONFETTI));
        assertEquals(1, a.fuegeHinzu(anna, Vorratsart.KONFETTI, 1, JETZT),
                "danach zaehlt es wieder ab 0");
    }

    @Test
    @DisplayName("Vorrat: zwei gleichzeitige Verbraeuche der letzten Ladung - genau einer"
            + " gewinnt, danach 0")
    void gleichzeitig() throws Exception {
        Vorratsablage a = ablage();
        for (int runde = 0; runde < 20; runde++) {
            UUID anna = UUID.randomUUID();
            a.fuegeHinzu(anna, Vorratsart.FEUERWERKSKISTE, 1, JETZT);
            CountDownLatch los = new CountDownLatch(1);
            ExecutorService faeden = Executors.newFixedThreadPool(2);
            try {
                List<Future<Boolean>> ergebnisse = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    ergebnisse.add(faeden.submit(() -> {
                        los.await();
                        return a.verbrauche(anna, Vorratsart.FEUERWERKSKISTE, JETZT);
                    }));
                }
                los.countDown();
                int gewonnen = 0;
                for (Future<Boolean> f : ergebnisse) {
                    if (f.get(30, TimeUnit.SECONDS)) {
                        gewonnen++;
                    }
                }
                assertEquals(1, gewonnen, "Runde " + runde);
                assertEquals(0, a.gib(anna, Vorratsart.FEUERWERKSKISTE), "Runde " + runde);
            } finally {
                faeden.shutdownNow();
            }
        }
    }

    @Test
    @DisplayName("35j-2a Vorrat: fuegeHinzuHoechstens legt bis genau an den Deckel, darueber"
            + " nichts; 0 = kein Deckel; je Art getrennt")
    void deckel() {
        Vorratsablage a = ablage();
        UUID anna = UUID.randomUUID();
        // Neue Zeile ueber dem Deckel: nichts, auch keine leere Zeile.
        assertEquals(OptionalInt.empty(),
                a.fuegeHinzuHoechstens(anna, Vorratsart.KONFETTI, 6, 5, JETZT));
        assertEquals(0, a.gib(anna, Vorratsart.KONFETTI));
        assertEquals(OptionalInt.of(3),
                a.fuegeHinzuHoechstens(anna, Vorratsart.KONFETTI, 3, 5, JETZT));
        assertEquals(OptionalInt.of(5),
                a.fuegeHinzuHoechstens(anna, Vorratsart.KONFETTI, 2, 5, JETZT), "genau 5");
        assertEquals(OptionalInt.empty(),
                a.fuegeHinzuHoechstens(anna, Vorratsart.KONFETTI, 1, 5, JETZT), "6 > 5");
        assertEquals(5, a.gib(anna, Vorratsart.KONFETTI));
        assertEquals(OptionalInt.of(6),
                a.fuegeHinzuHoechstens(anna, Vorratsart.KONFETTI, 1, 0, JETZT), "kein Deckel");
        assertThrows(IllegalArgumentException.class,
                () -> a.fuegeHinzuHoechstens(anna, Vorratsart.KONFETTI, 0, 9, JETZT));
        assertThrows(IllegalArgumentException.class,
                () -> a.fuegeHinzuHoechstens(anna, Vorratsart.KONFETTI, 1, -1, JETZT));
        assertEquals(6, a.gib(anna, Vorratsart.KONFETTI));
        assertEquals(OptionalInt.of(2),
                a.fuegeHinzuHoechstens(anna, Vorratsart.AUSRUF, 2, 2, JETZT), "andere Art");
    }

    @Test
    @DisplayName("35j-2c Vorrat: zwei gleichzeitige Zugaben, von denen nur eine unter den Deckel"
            + " passt - genau eine gewinnt, mit und ohne vorhandene Zeile")
    void deckelGleichzeitig() throws Exception {
        Vorratsablage a = ablage();
        for (int runde = 0; runde < 20; runde++) {
            UUID mitZeile = UUID.randomUUID();
            UUID ohneZeile = UUID.randomUUID();
            a.fuegeHinzu(mitZeile, Vorratsart.FEUERWERKSKISTE, 3, JETZT);
            // mitZeile: 3 + 2 + 2 = 7 > 5. ohneZeile: 2 + 2 = 4 > 3.
            for (UUID wer : List.of(mitZeile, ohneZeile)) {
                int deckel = wer == mitZeile ? 5 : 3;
                CountDownLatch los = new CountDownLatch(1);
                ExecutorService faeden = Executors.newFixedThreadPool(2);
                try {
                    List<Future<OptionalInt>> ergebnisse = new ArrayList<>();
                    for (int i = 0; i < 2; i++) {
                        ergebnisse.add(faeden.submit(() -> {
                            los.await();
                            return a.fuegeHinzuHoechstens(wer, Vorratsart.FEUERWERKSKISTE, 2,
                                    deckel, JETZT);
                        }));
                    }
                    los.countDown();
                    int gewonnen = 0;
                    for (Future<OptionalInt> f : ergebnisse) {
                        if (f.get(30, TimeUnit.SECONDS).isPresent()) {
                            gewonnen++;
                        }
                    }
                    assertEquals(1, gewonnen, "Runde " + runde + " Deckel " + deckel);
                    assertEquals(deckel == 5 ? 5 : 2,
                            a.gib(wer, Vorratsart.FEUERWERKSKISTE), "Runde " + runde);
                } finally {
                    faeden.shutdownNow();
                }
            }
        }
    }

    @Test
    @DisplayName("Vorrat: der gespeicherte Posten jeder Art ist eindeutig und findet zurueck")
    void posten() {
        List<String> gesehen = new ArrayList<>();
        for (Vorratsart art : Vorratsart.values()) {
            assertFalse(gesehen.contains(art.posten()), art.posten());
            gesehen.add(art.posten());
            assertTrue(art.posten().length() <= 32, art.posten());
            assertEquals(art, Vorratsart.von(art.posten()).orElseThrow());
        }
        assertEquals(List.of("feuerwerkskiste", "ausruf", "konfetti"), gesehen);
        assertTrue(Vorratsart.von("mark").isEmpty());
    }

    @Test
    @DisplayName("31kd-31 Vorrat: der Schalter ist an, solange nie geschaltet; aus und wieder an"
            + " je Traeger und Art getrennt; Schalten aendert keine Ladung und umgekehrt")
    void schalter() {
        Vorratsablage a = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        for (Vorratsart art : Vorratsart.values()) {
            assertTrue(a.schalterAn(anna, art), "unbekannt: " + art.posten());
        }
        // Schalten ohne eine einzige Ladung geht und legt keine an.
        a.schalte(anna, Vorratsart.KONFETTI, false);
        assertFalse(a.schalterAn(anna, Vorratsart.KONFETTI));
        assertEquals(0, a.gib(anna, Vorratsart.KONFETTI));
        assertFalse(a.verbrauche(anna, Vorratsart.KONFETTI, JETZT));
        assertTrue(a.schalterAn(anna, Vorratsart.AUSRUF), "andere Art bleibt an");
        assertTrue(a.schalterAn(bert, Vorratsart.KONFETTI), "anderer Traeger bleibt an");
        // Ladungen dazu und weg lassen den Schalter stehen.
        assertEquals(3, a.fuegeHinzu(anna, Vorratsart.KONFETTI, 3, JETZT));
        assertTrue(a.verbrauche(anna, Vorratsart.KONFETTI, JETZT));
        assertFalse(a.schalterAn(anna, Vorratsart.KONFETTI));
        // Zweimal aus bleibt aus, an ist wieder an - die Ladungen bleiben.
        a.schalte(anna, Vorratsart.KONFETTI, false);
        assertFalse(a.schalterAn(anna, Vorratsart.KONFETTI));
        a.schalte(anna, Vorratsart.KONFETTI, true);
        assertTrue(a.schalterAn(anna, Vorratsart.KONFETTI));
        assertEquals(2, a.gib(anna, Vorratsart.KONFETTI));
        a.schalte(anna, Vorratsart.KONFETTI, true);
        assertTrue(a.schalterAn(anna, Vorratsart.KONFETTI));
    }
}
