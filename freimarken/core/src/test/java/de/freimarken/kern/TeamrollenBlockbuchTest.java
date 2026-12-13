package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Blockbuch gestuft [K44, Nutzer 12.12.2026]: Moderator sucht, nur der Verwalter rollt zurueck. */
class TeamrollenBlockbuchTest {

    @Test
    @DisplayName("44k-6 - Moderator liest das Blockbuch, rollt aber nicht zurueck")
    void moderatorNurLesen() {
        Teamwerte.Rolle moderator = Teamwerte.VORGABE.rolle("moderator").orElseThrow();
        assertTrue(moderator.rechte().contains("blockbuch"));
        assertFalse(moderator.rechte().contains("blockbuch.zurueck"));
    }

    @Test
    @DisplayName("44k-7 - Verwalter liest UND rollt zurueck; Helfer hat keins von beiden")
    void verwalterRolltZurueck() {
        Teamwerte.Rolle verwalter = Teamwerte.VORGABE.rolle("verwalter").orElseThrow();
        assertTrue(verwalter.rechte().contains("blockbuch"));
        assertTrue(verwalter.rechte().contains("blockbuch.zurueck"));
        Teamwerte.Rolle helfer = Teamwerte.VORGABE.rolle("helfer").orElseThrow();
        assertFalse(helfer.rechte().contains("blockbuch"));
        assertFalse(helfer.rechte().contains("blockbuch.zurueck"));
    }
}
