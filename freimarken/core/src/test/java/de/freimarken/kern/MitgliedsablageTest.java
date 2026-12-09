package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Vertrag der Mitgliedsablage an der Speicherfassung [08.12.2026, Teil 8 M1]. */
@DisplayName("Mitgliedsrechte im Arbeitsspeicher")
class MitgliedsablageTest extends MitgliedsVertrag {

    private final SpeicherMitglieder ablage = new SpeicherMitglieder();

    @Override
    protected Mitgliedsablage ablage() {
        return ablage;
    }

    @Test
    @DisplayName("C2: derselbe Beleg zweimal GLEICHZEITIG -> einmal NEU, einmal GLEICH")
    void doppeltGleichzeitig() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService faeden = Executors.newFixedThreadPool(2);
        try {
            List<Future<Mitgliedsablage.Ergebnis>> laeufe = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                laeufe.add(faeden.submit(() -> {
                    start.await();
                    return ablage.setze(beleg("FM-DOPPEL1", ANNA, IN_30_TAGEN));
                }));
            }
            start.countDown();
            List<Mitgliedsablage.Ergebnis> ergebnisse = new ArrayList<>();
            for (Future<Mitgliedsablage.Ergebnis> lauf : laeufe) {
                ergebnisse.add(lauf.get(10, TimeUnit.SECONDS));
            }
            Collections.sort(ergebnisse);
            assertEquals(List.of(Mitgliedsablage.Ergebnis.NEU,
                    Mitgliedsablage.Ergebnis.GLEICH), ergebnisse);
            assertEquals(1, ablage.alle(ANNA).size());
        } finally {
            faeden.shutdownNow();
        }
    }
}
