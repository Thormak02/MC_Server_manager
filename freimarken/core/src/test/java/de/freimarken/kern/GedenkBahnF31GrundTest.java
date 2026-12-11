package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Grund im Gedenkbuch fragt die zentrale Regel {@link Klartext#eingabeBrauchbar}
 * [10.12.2026, F31, Pruefer 29]: ein Abschnittszeichen oder Umkehrzeichen im Grund kommt
 * nicht beim Stifter an.
 */
class GedenkBahnF31GrundTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final java.time.Instant T0 = java.time.Instant.parse("2026-12-10T10:00:00Z");

    @Test
    @DisplayName("F31-3 - Grund mit Abschnitts- oder Umkehrzeichen wird zu keinem Grund,"
            + " Ablehnen und Entfernen; langer Text und Emoji bleiben")
    void zentraleRegel() {
        SpeicherKasse kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        SpeicherGedenken ablage = new SpeicherGedenken();
        Gedenkwerte w = new Gedenkwerte(true, 10L, true, false,
                List.of("t1", "t2", "t3", "t4", "t5", "t6"));
        Gedenkbuch buch = new Gedenkbuch(ablage, () -> w, kasse, new Speicherzug());
        long[] nr = new long[6];
        for (int i = 0; i < nr.length; i++) {
            kasse.gutschreiben(ANNA, 10L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
            nr[i] = buch.stifte(ANNA, "T" + i, 10L, T0).eintrag().orElseThrow().id();
        }
        assertNull(buch.ablehnen(nr[0], TEAM, T0, "zu \u00a7cfrueh").eintrag().orElseThrow()
                .grund());
        assertNull(buch.ablehnen(nr[1], TEAM, T0, "zu \u202efrueh").eintrag().orElseThrow()
                .grund());
        assertEquals("zu frueh", buch.ablehnen(nr[2], TEAM, T0, " zu frueh ").eintrag()
                .orElseThrow().grund());
        // Gedeckelt bleibt gedeckelt (D16), auch mit Zeichen jenseits der BMP.
        String emoji = "\ud83d\ude00".repeat(Gedenkablage.GRUND_ZEICHEN + 20);
        assertEquals("\ud83d\ude00".repeat(Gedenkablage.GRUND_ZEICHEN),
                buch.ablehnen(nr[3], TEAM, T0, emoji).eintrag().orElseThrow().grund());
        buch.freigeben(nr[4], TEAM, T0);
        assertNull(buch.entfernen(nr[4], TEAM, T0, "Umbau \u00a7a").eintrag().orElseThrow()
                .grund());
        buch.freigeben(nr[5], TEAM, T0);
        assertEquals("Umbau", buch.entfernen(nr[5], TEAM, T0, "Umbau").eintrag().orElseThrow()
                .grund());
    }
}
