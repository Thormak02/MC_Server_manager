package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Namen des Farmschutzes [13.12.2026, R49 N49] - lesen und klagen. */
class FarmregelTest {

    @Test
    @DisplayName("N49 a - ein bekannter Name wird gefunden, ohne Klage")
    void bekannterName() {
        List<String> klagen = new ArrayList<>();
        assertSame(Farmregel.PIGLIN_HAND, Farmregel.vonName("piglin-hand", "x", klagen));
        assertSame(Farmregel.RABATT, Farmregel.vonName("  Rabatt ", "x", klagen));
        assertSame(Farmregel.HANDELS_XP, Farmregel.vonName("handels-xp", "x", klagen));
        assertEquals(List.of(), klagen);
    }

    @Test
    @DisplayName("N49 b - ein unbekannter Name klagt mit Pfad und erlaubten Namen")
    void unbekannterNameKlagt() {
        List<String> klagen = new ArrayList<>();
        assertNull(Farmregel.vonName("zuchtt", "farmschutz.welten.nether", klagen));
        assertEquals(1, klagen.size());
        String klage = klagen.get(0);
        assertTrue(klage.contains("farmschutz.welten.nether"), klage);
        assertTrue(klage.contains("\"zuchtt\""), klage);
        assertTrue(klage.contains("zucht, rabatt, nachschub"), klage);
        // Leer und null klagen ebenso - ein leerer Listeneintrag ist ein Tippfehler.
        assertNull(Farmregel.vonName("", "farmschutz.regeln", klagen));
        assertNull(Farmregel.vonName(null, "farmschutz.regeln", klagen));
        assertEquals(3, klagen.size());
        // Ohne Liste: still, aber ebenso null.
        assertNull(Farmregel.vonName("gibtsnicht", "farmschutz.regeln", null));
    }

    @Test
    @DisplayName("N49 c - 29 Regeln, jeder Name einmal, jeder findet sich selbst")
    void namenEindeutig() {
        List<String> namen = Farmregel.erlaubteNamen();
        assertEquals(29, namen.size());
        assertEquals(namen.size(), new HashSet<>(namen).size());
        for (Farmregel regel : Farmregel.values()) {
            assertSame(regel, Farmregel.vonName(regel.schluessel(), "x", null));
        }
    }

    @Test
    @DisplayName("N49 d - ab Werk nach den Nutzerentscheiden vom 13.12.2026")
    void abWerkNachDenEntscheiden() {
        // Dorf: NUR rabatt. Spawner: Vorrat, nicht spawner-ertrag. Fangbremse: dichte.
        List<String> dorf = new ArrayList<>();
        for (Farmregel regel : Farmregel.values()) {
            if (regel.bereich() == Farmregel.Bereich.DORF && regel.abWerk()) {
                dorf.add(regel.schluessel());
            }
        }
        assertEquals(List.of("rabatt"), dorf);
        List<String> aus = new ArrayList<>();
        for (Farmregel regel : Farmregel.values()) {
            if (!regel.abWerk()) {
                aus.add(regel.schluessel());
            }
        }
        assertEquals(List.of("herkunft", "spawner-ertrag", "zucht", "nachschub", "neuwurf",
                "handel", "heilen", "handels-xp", "wanderhaendler"), aus);
        assertEquals(20, Farmregel.namenAbWerk().size());
    }
}
