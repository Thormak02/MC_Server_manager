package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Abrechnungsschlange [12.12.2026, H44b]: Gescheiterte blockieren die spaeteren nicht. */
class AuktionshausBahnH44nTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000440a1");
    private static final Instant T0 = Instant.parse("2026-12-12T12:00:00Z");

    /** Eine Ablage, deren entferne fuer die "kaputten" Kennungen wirft. */
    private static final class Bruchablage implements Auktionsablage {
        final SpeicherAuktionen echt = new SpeicherAuktionen();
        final Set<UUID> kaputt = new HashSet<>();

        @Override
        public boolean lege(Auktion a) {
            return echt.lege(a);
        }

        @Override
        public Optional<Auktion> lies(UUID k) {
            return echt.lies(k);
        }

        @Override
        public List<Auktion> alle() {
            return echt.alle();
        }

        @Override
        public List<Auktion> vonEinsteller(UUID e) {
            return echt.vonEinsteller(e);
        }

        @Override
        public List<Auktion> mitGebotVon(UUID b) {
            return echt.mitGebotVon(b);
        }

        @Override
        public List<Auktion> faellig(Instant jetzt, int hoechstens) {
            return echt.faellig(jetzt, hoechstens);
        }

        @Override
        public boolean setzeGebot(UUID k, UUID ab, long ag, UUID nb, long ng) {
            return echt.setzeGebot(k, ab, ag, nb, ng);
        }

        @Override
        public boolean entferne(UUID k, UUID b, long g) {
            if (kaputt.contains(k)) {
                throw new IllegalStateException("44h-n-7 kaputt");
            }
            return echt.entferne(k, b, g);
        }
    }

    @Test
    @DisplayName("44h-n-7 Abrechnung: JE_LAUF dauerhaft gescheiterte blockieren die spaeteren"
            + " nicht; erneut versucht wird, bis die erste wieder scheitert")
    void schlangeBlockiertNicht() {
        Bruchablage ablage = new Bruchablage();
        SpeicherAbholfach fach = new SpeicherAbholfach();
        Auktionshaus h = new Auktionshaus(ablage, new SpeicherKasse(0L),
                new Treuhand(new SpeicherKasse(0L)), fach, new Speicherzug());
        for (int i = 0; i < Auktionshaus.JE_LAUF + 1; i++) {
            UUID k = UUID.fromString(String.format("00000000-0000-0000-0000-%012d", i + 1));
            ablage.lege(new Auktion(k, ANNA, new Abholgut("Stein " + i, "{\"stone\":1}"),
                    "stone", 1L, 0L, T0, T0.plusSeconds(60L + i), null, 0L));
            if (i < Auktionshaus.JE_LAUF) {
                ablage.kaputt.add(k);
            }
        }
        Instant spaeter = T0.plusSeconds(3600L);
        List<Auktionshaus.Abschluss> erster = h.rechneAb(spaeter);
        assertEquals(Auktionshaus.JE_LAUF, erster.size());
        assertTrue(erster.stream().allMatch(a -> a.ende() == Auktionshaus.Ende.GESTOERT));
        List<Auktionshaus.Abschluss> zweiter = h.rechneAb(spaeter);
        // Die erste gescheiterte noch einmal (wieder GESTOERT), dahinter die neue: ZURUECK.
        assertEquals(List.of(Auktionshaus.Ende.GESTOERT, Auktionshaus.Ende.ZURUECK),
                zweiter.stream().map(Auktionshaus.Abschluss::ende).toList());
        assertEquals(1, fach.fuerSpieler(ANNA).size());
        // Repariert: die gescheiterten gehen im naechsten Lauf alle durch.
        ablage.kaputt.clear();
        List<Auktionshaus.Abschluss> dritter = h.rechneAb(spaeter);
        assertEquals(Auktionshaus.JE_LAUF, dritter.size());
        assertTrue(dritter.stream().allMatch(a -> a.ende() == Auktionshaus.Ende.ZURUECK));
        assertEquals(List.of(), ablage.alle());
    }
}
