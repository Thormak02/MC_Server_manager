package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ReisekasseTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);

    @Test
    @DisplayName("Erstatten laeuft in EINEM Zug: beide Gutschriften darin, sonst keine")
    void erstattenImZug() {
        SpeicherKasse kasse = new SpeicherKasse(1_000L);
        // Ein Zug, der mitschreibt, ob er laeuft - nur darin darf gutgeschrieben werden.
        boolean[] imZug = {false};
        int[] zuege = {0};
        Zug zaehlend = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                zuege[0]++;
                imZug[0] = true;
                try {
                    return tat.get();
                } finally {
                    imZug[0] = false;
                }
            }
        };
        Kasse wache = new Kasse() {
            @Override
            public long guthaben(UUID spieler) {
                return kasse.guthaben(spieler);
            }

            @Override
            public boolean eroeffne(UUID spieler) {
                return kasse.eroeffne(spieler);
            }

            @Override
            public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
                return kasse.abbuchen(spieler, betrag, grund);
            }

            @Override
            public List<Buchung> verlauf(UUID spieler, int hoechstens) {
                return kasse.verlauf(spieler, hoechstens);
            }

            @Override
            public long summeSeit(UUID spieler, java.time.Instant ab, Buchungsgrund grund) {
                return kasse.summeSeit(spieler, ab, grund);
            }

            @Override
            public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
                assertTrue(imZug[0], "Gutschrift ausserhalb des Zuges");
                kasse.gutschreiben(spieler, betrag, grund);
            }
        };
        Reisekasse reise = new Reisekasse(wache, zaehlend);

        reise.erstatte(List.of(new Reisekasse.Posten(ANNA, 200L),
                new Reisekasse.Posten(BERT, 100L)));

        assertEquals(1, zuege[0], "genau ein Zug fuer beide");
        assertEquals(1_200L, kasse.guthaben(ANNA));
        assertEquals(1_100L, kasse.guthaben(BERT));
    }

    @Test
    @DisplayName("Ein Zahler mit Geld: abgebucht als REISEKOSTEN, eine Zeile")
    void einZahler() {
        SpeicherKasse kasse = new SpeicherKasse(1_000L);
        Reisekasse reise = new Reisekasse(kasse, new Speicherzug());

        assertTrue(reise.bezahle(List.of(new Reisekasse.Posten(ANNA, 250L))));

        assertEquals(750L, kasse.guthaben(ANNA));
        List<Buchung> buch = kasse.verlauf(ANNA, 10);
        assertEquals(Buchungsgrund.REISEKOSTEN, buch.get(0).grund(), buch.toString());
    }

    @Test
    @DisplayName("Zu wenig Geld: fehlt nennt den Knappen, bezahle bucht NICHTS")
    void zuWenig() {
        SpeicherKasse kasse = new SpeicherKasse(100L);
        Reisekasse reise = new Reisekasse(kasse, new Speicherzug());
        List<Reisekasse.Posten> posten = List.of(new Reisekasse.Posten(ANNA, 250L));

        assertEquals(Optional.of(posten.get(0)), reise.fehlt(posten));
        assertFalse(reise.bezahle(posten));
        assertEquals(100L, kasse.guthaben(ANNA));
        assertEquals(0, kasse.verlauf(ANNA, 10).stream()
                .filter(b -> b.grund() == Buchungsgrund.REISEKOSTEN).count());
    }

    @Test
    @DisplayName("/tpahere: kann der ZWEITE nicht zahlen, zahlt auch der erste nicht")
    void beideOderKeiner() {
        SpeicherKasse kasse = new SpeicherKasse(1_000L);
        kasse.abbuchen(BERT, 900L, Buchungsgrund.BETREIBER_ABZUG);
        Reisekasse reise = new Reisekasse(kasse, new Speicherzug());
        // Anna steht VORN: Ohne die Vorpruefung in bezahle waere ihr Geld schon weg,
        // wenn Bert scheitert - Speicherzug rollt nichts zurueck.
        List<Reisekasse.Posten> beide = List.of(new Reisekasse.Posten(ANNA, 200L),
                new Reisekasse.Posten(BERT, 200L));

        assertEquals(BERT, reise.fehlt(beide).orElseThrow().wer());
        assertFalse(reise.bezahle(beide));
        assertEquals(1_000L, kasse.guthaben(ANNA), "Anna zahlt nicht allein");
        assertEquals(100L, kasse.guthaben(BERT));

        kasse.gutschreiben(BERT, 500L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertTrue(reise.bezahle(beide));
        assertEquals(800L, kasse.guthaben(ANNA));
        assertEquals(400L, kasse.guthaben(BERT));
    }

    @Test
    @DisplayName("Erstattung: jeder bekommt seinen Anteil zurueck, als REISEKOSTEN_ERSTATTET")
    void erstattung() {
        SpeicherKasse kasse = new SpeicherKasse(1_000L);
        Reisekasse reise = new Reisekasse(kasse, new Speicherzug());
        List<Reisekasse.Posten> beide = List.of(new Reisekasse.Posten(ANNA, 200L),
                new Reisekasse.Posten(BERT, 300L));
        assertTrue(reise.bezahle(beide));

        reise.erstatte(beide);

        assertEquals(1_000L, kasse.guthaben(ANNA));
        assertEquals(1_000L, kasse.guthaben(BERT));
        assertEquals(Buchungsgrund.REISEKOSTEN_ERSTATTET,
                kasse.verlauf(BERT, 10).get(0).grund());
    }

    @Test
    @DisplayName("Ein Posten von 0 Mark laesst keine Zeile im Buch")
    void nullPostenOhneZeile() {
        SpeicherKasse kasse = new SpeicherKasse(0L);
        Reisekasse reise = new Reisekasse(kasse, new Speicherzug());
        int vorher = kasse.verlauf(ANNA, 10).size();

        assertTrue(reise.bezahle(List.of(new Reisekasse.Posten(ANNA, 0L))));
        reise.erstatte(List.of(new Reisekasse.Posten(ANNA, 0L)));

        assertEquals(vorher, kasse.verlauf(ANNA, 10).size());
    }
}
