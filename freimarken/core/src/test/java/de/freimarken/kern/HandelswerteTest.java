package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Die Einstellungen des direkten Handels")
class HandelswerteTest {

    private static Handelswerte werte(int gebuehr, long reichweite, long sperre, long anfrage,
                                      List<Long> tasten) {
        return new Handelswerte(true, gebuehr, reichweite, sperre, anfrage, tasten);
    }

    private static Handelswerte werte(int gebuehr, long reichweite, long sperre, Long... tasten) {
        return werte(gebuehr, reichweite, sperre, 60L, List.of(tasten));
    }

    @Test
    @DisplayName("Die Grenzen gelten noch, ein Schritt darueber nicht mehr")
    void grenzen() {
        Long[] acht = {1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L};
        Long[] neun = {1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L};
        werte(0, 0L, 1L);
        werte(50, Long.MAX_VALUE, 30L, acht);
        werte(0, 0L, 1L, 10L, List.of());
        werte(0, 0L, 1L, 600L, List.of());

        for (Runnable kaputt : List.<Runnable>of(() -> werte(51, 0L, 1L),
                () -> werte(-1, 0L, 1L), () -> werte(0, -1L, 1L), () -> werte(0, 0L, 0L),
                () -> werte(0, 0L, 31L), () -> werte(0, 0L, 1L, 0L),
                () -> werte(0, 0L, 1L, 9L, List.of()), () -> werte(0, 0L, 1L, 601L, List.of()),
                () -> werte(0, 0L, 1L, neun))) {
            assertThrows(IllegalArgumentException.class, kaputt::run);
        }
    }

    @Test
    @DisplayName("Ein Neuladen nennt jede geaenderte Zeile - und Unveraendertes schweigt")
    void neuladen() {
        Wirtschaftswerte vorher = Wirtschaftswerte.VORGABE.mitSpielerhandel(
                werte(1, 2L, 3L, 4L));
        Wirtschaftsstand stand = new Wirtschaftsstand(vorher);

        assertEquals(List.of(), stand.uebernimm(vorher).geaendert());
        assertEquals(List.of("spielerhandel.an: true -> false",
                        "spielerhandel.marktgebuehr-prozent: 1 -> 5",
                        "spielerhandel.reichweite-bloecke: 2 -> 6",
                        "spielerhandel.sperre-nach-aenderung-sekunden: 3 -> 7",
                        "spielerhandel.anfrage-gueltig-sekunden: 60 -> 90",
                        "spielerhandel.mark-tasten: \"[4]\" -> \"[8, 9]\""),
                stand.uebernimm(Wirtschaftswerte.VORGABE.mitSpielerhandel(new Handelswerte(
                        false, 5, 6L, 7L, 90L, List.of(8L, 9L)))).geaendert());
    }
}
