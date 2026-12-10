package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Ablehnungsgrund im Arbeitsspeicher und im Gedenkbuch [09.12.2026, D16]. */
class GedenkBahnDGrundTest extends GedenkBahnDGrundVertrag {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);

    @Override
    protected Gedenkablage ablage() {
        return new SpeicherGedenken();
    }

    @Test
    @DisplayName("31na-63 - Gedenkbuch: Grund gestutzt und gedeckelt, leer heisst keiner; Entfernen auch")
    void imBuch() {
        SpeicherKasse kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        SpeicherGedenken ablage = new SpeicherGedenken();
        Gedenkwerte w = new Gedenkwerte(true, 10L, true, false,
                List.of("t1", "t2", "t3", "t4"));
        Gedenkbuch buch = new Gedenkbuch(ablage, () -> w, kasse, new Speicherzug());
        long[] nr = new long[4];
        for (int i = 0; i < nr.length; i++) {
            kasse.gutschreiben(ANNA, 10L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
            nr[i] = buch.stifte(ANNA, "T" + i, 10L, T0).eintrag().orElseThrow().id();
        }
        assertEquals("zu frueh", buch.ablehnen(nr[0], TEAM, T0, "  zu frueh ").eintrag()
                .orElseThrow().grund());
        assertNull(buch.ablehnen(nr[1], TEAM, T0, "   ").eintrag().orElseThrow().grund());
        assertEquals("y".repeat(Gedenkablage.GRUND_ZEICHEN), buch.ablehnen(nr[2], TEAM, T0,
                "y".repeat(300)).eintrag().orElseThrow().grund());
        buch.freigeben(nr[3], TEAM, T0);
        assertEquals("Stadtumbau", buch.entfernen(nr[3], TEAM, T0, "Stadtumbau").eintrag()
                .orElseThrow().grund());
    }
}
