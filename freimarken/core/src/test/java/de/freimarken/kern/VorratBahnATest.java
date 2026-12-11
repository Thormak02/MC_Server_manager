package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** Verbrauchsware Kern [10.12.2026, A28]: SpeicherVorrat haelt den Vertrag, das Buch ist duenn. */
@DisplayName("Vorrat an Verbrauchsware - Speicher und Buch (Bahn A, A28)")
class VorratBahnATest {

    @Nested
    @DisplayName("SpeicherVorrat haelt den Vorratsvertrag ein")
    class Vertrag extends VorratVertrag {
        @Override
        protected Vorratsablage ablage() {
            return new SpeicherVorrat();
        }
    }

    @Test
    @DisplayName("Das Buch reicht weiter, gibt die Uhr mit und laesst einen Wurf der Ablage"
            + " hinaus")
    void buch() {
        List<Instant> zeiten = new ArrayList<>();
        SpeicherVorrat speicher = new SpeicherVorrat();
        Vorratsablage mitschrift = new Vorratsablage() {
            @Override
            public int gib(UUID traeger, Vorratsart art) {
                return speicher.gib(traeger, art);
            }

            @Override
            public int fuegeHinzu(UUID traeger, Vorratsart art, int ladungen, Instant jetzt) {
                zeiten.add(jetzt);
                return speicher.fuegeHinzu(traeger, art, ladungen, jetzt);
            }

            @Override
            public java.util.OptionalInt fuegeHinzuHoechstens(UUID traeger, Vorratsart art,
                                                              int ladungen, int hoechst,
                                                              Instant jetzt) {
                zeiten.add(jetzt);
                return speicher.fuegeHinzuHoechstens(traeger, art, ladungen, hoechst, jetzt);
            }

            @Override
            public boolean verbrauche(UUID traeger, Vorratsart art, Instant jetzt) {
                zeiten.add(jetzt);
                return speicher.verbrauche(traeger, art, jetzt);
            }

            @Override
            public boolean schalterAn(UUID traeger, Vorratsart art) {
                return speicher.schalterAn(traeger, art);
            }

            @Override
            public void schalte(UUID traeger, Vorratsart art, boolean an) {
                speicher.schalte(traeger, art, an);
            }
        };
        Vorratsbuch buch = new Vorratsbuch(mitschrift, () -> VorratVertrag.JETZT);
        UUID anna = UUID.randomUUID();
        assertEquals(0, buch.ladungen(anna, Vorratsart.AUSRUF));
        assertEquals(2, buch.fuegeHinzu(anna, Vorratsart.AUSRUF, 2));
        assertTrue(buch.verbrauche(anna, Vorratsart.AUSRUF));
        assertEquals(1, buch.ladungen(anna, Vorratsart.AUSRUF));
        assertEquals(List.of(VorratVertrag.JETZT, VorratVertrag.JETZT), zeiten);
        assertThrows(IllegalArgumentException.class,
                () -> buch.fuegeHinzu(anna, Vorratsart.AUSRUF, 0));
        assertEquals(1, buch.ladungen(anna, Vorratsart.AUSRUF));
        buch.schalte(anna, Vorratsart.KONFETTI, false);
        assertFalse(buch.schalterAn(anna, Vorratsart.KONFETTI), "das Buch reicht weiter");
        assertFalse(speicher.schalterAn(anna, Vorratsart.KONFETTI));
        assertTrue(buch.schalterAn(anna, Vorratsart.AUSRUF));

        Vorratsbuch wirft = new Vorratsbuch(new Vorratsablage() {
            @Override
            public int gib(UUID traeger, Vorratsart art) {
                throw new IllegalStateException("weg");
            }

            @Override
            public int fuegeHinzu(UUID traeger, Vorratsart art, int ladungen, Instant jetzt) {
                throw new IllegalStateException("weg");
            }

            @Override
            public java.util.OptionalInt fuegeHinzuHoechstens(UUID traeger, Vorratsart art,
                                                              int ladungen, int hoechst,
                                                              Instant jetzt) {
                throw new IllegalStateException("weg");
            }

            @Override
            public boolean verbrauche(UUID traeger, Vorratsart art, Instant jetzt) {
                throw new IllegalStateException("weg");
            }

            @Override
            public boolean schalterAn(UUID traeger, Vorratsart art) {
                throw new IllegalStateException("weg");
            }

            @Override
            public void schalte(UUID traeger, Vorratsart art, boolean an) {
                throw new IllegalStateException("weg");
            }
        }, () -> VorratVertrag.JETZT);
        assertThrows(IllegalStateException.class, () -> wirft.ladungen(anna,
                Vorratsart.KONFETTI));
        assertThrows(IllegalStateException.class, () -> wirft.verbrauche(anna,
                Vorratsart.KONFETTI));
        assertThrows(IllegalStateException.class, () -> wirft.fuegeHinzu(anna,
                Vorratsart.KONFETTI, 1));
        assertThrows(IllegalStateException.class, () -> wirft.schalterAn(anna,
                Vorratsart.KONFETTI));
        assertThrows(IllegalStateException.class, () -> wirft.schalte(anna,
                Vorratsart.KONFETTI, false));
    }

    @Test
    @DisplayName("Zwei SpeicherVorraete teilen nichts")
    void getrennt() {
        UUID anna = UUID.randomUUID();
        new SpeicherVorrat().fuegeHinzu(anna, Vorratsart.KONFETTI, 3, VorratVertrag.JETZT);
        assertFalse(new SpeicherVorrat().verbrauche(anna, Vorratsart.KONFETTI,
                VorratVertrag.JETZT));
    }
}
