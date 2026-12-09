package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Weissliste des Konsolenzweigs [08.12.2026, Teil 8 M1]. */
class MitgliedsweisslisteTest {

    private final Mitgliedsweissliste liste = new Mitgliedsweissliste(Set.of("vogtei"),
            List.of("foerderer", "stifter"), "freimarken.welt.",
            "freimarken.mitgliedsstufe.");

    @Test
    @DisplayName("Zuschlagsknoten: Zone aus der Liste, Zahl 1 bis 1000 ohne Vorzeichen")
    void zuschlaege() {
        assertTrue(liste.erlaubt("freimarken.extra.parzellen.2"));
        assertTrue(liste.erlaubt("freimarken.extra.parzellen.1"));
        assertTrue(liste.erlaubt("freimarken.extra.parzellen.1000"));
        for (String zone : Mitgliedsweissliste.ZONEN) {
            assertTrue(liste.erlaubt("freimarken.extra." + zone + ".5"), zone);
        }
        for (String nein : List.of("freimarken.extra.parzellen.0",
                "freimarken.extra.parzellen.1001", "freimarken.extra.parzellen.x",
                "freimarken.extra.parzellen.02", "freimarken.extra.parzellen.+2",
                "freimarken.extra.parzellen.-2", "freimarken.extra.parzellen.",
                "freimarken.extra.parzellen", "freimarken.extra.unbekannt.1",
                "freimarken.extra.Parzellen.2", "freimarken.extra.parzellen.2.3")) {
            assertFalse(liste.erlaubt(nein), nein);
        }
    }

    @Test
    @DisplayName("Weltrecht nur fuer Premiumwelten, Stufe nur aus der Liste")
    void weltenUndStufen() {
        assertTrue(liste.erlaubt("freimarken.welt.vogtei"));
        assertFalse(liste.erlaubt("freimarken.welt.altfurt"));
        assertFalse(liste.erlaubt("freimarken.welt.Vogtei"));
        assertFalse(liste.erlaubt("freimarken.welt."));
        assertTrue(liste.erlaubt("freimarken.mitgliedsstufe.stifter"));
        assertTrue(liste.erlaubt("freimarken.mitgliedsstufe.foerderer"));
        assertFalse(liste.erlaubt("freimarken.mitgliedsstufe.kaiser"));
        assertFalse(liste.erlaubt("freimarken.mitgliedsstufe.Stifter"));
        assertFalse(liste.erlaubt("freimarken.mitgliedsstufe."));
    }

    @Test
    @DisplayName("Alles andere ist eine Absage")
    void restNein() {
        for (String nein : List.of("freimarken.mitglied", "*", "freimarken.*",
                "luckperms.x", "freimarken.verwalten", "FREIMARKEN.EXTRA.PARZELLEN.2",
                "", "freimarken.mitgliedsstufe.stifter ")) {
            assertFalse(liste.erlaubt(nein), nein);
        }
        assertFalse(liste.erlaubt(null));
    }
}
