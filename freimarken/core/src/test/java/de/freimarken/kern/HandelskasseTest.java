package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Handelskasse.Ausgang;
import de.freimarken.kern.Handelskasse.Ergebnis;
import de.freimarken.kern.Handelskasse.Fall;
import de.freimarken.kern.Handelskasse.Weg;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Die Uebergabe im direkten Handel")
class HandelskasseTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BEN = new UUID(0L, 2L);
    private static final int PROZENT = 10;

    /** Antwortet so oft nicht, wie {@code stumm} sagt. */
    private static final class Aussetzer extends Kassenattrappe {
        private int stumm;
        /** Die Uhr wurde zurueckgestellt: Die Zeilen mit diesen Nummern stehen zuoberst. */
        private long vonVorn;
        private long bisVorn;

        private Aussetzer() {
            super(1_000L);
        }

        @Override
        public List<Buchung> verlauf(UUID spieler, int hoechstens) {
            if (stumm > 0) {
                stumm--;
                throw new IllegalStateException("keine Verbindung");
            }
            List<Buchung> alle = super.verlauf(spieler, Integer.MAX_VALUE);
            return Stream.concat(alle.stream().filter(this::vorn),
                    alle.stream().filter(zeile -> !vorn(zeile))).limit(hoechstens).toList();
        }

        private boolean vorn(Buchung zeile) {
            return zeile.id() >= vonVorn && zeile.id() < bisVorn;
        }
    }

    /** Was sonst in der Datei steht. Beides kann klemmen. */
    private static final class Zettel implements Handelskasse.Merker {
        private Optional<Fall> fall = Optional.empty();
        private boolean schreibtNicht;
        private boolean loeschtNicht;

        @Override
        public boolean merke(Fall neuer) {
            if (!schreibtNicht) {
                fall = Optional.of(neuer);
            }
            return !schreibtNicht;
        }

        @Override
        public boolean vergiss() {
            if (!loeschtNicht) {
                fall = Optional.empty();
            }
            return !loeschtNicht;
        }
    }

    private enum Festschreiben { GEHT, KOMMT_AN_UND_WIRFT, KOMMT_NICHT_AN }

    private final Aussetzer kasse = new Aussetzer();
    private Festschreiben festschreiben = Festschreiben.GEHT;
    private int stummNachZug;
    private int zuege;
    private int uebergaben;

    private final Zettel zettel = new Zettel();
    private final Zug zug = new Zug() {
        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            zuege++;
            Festschreiben jetzt = festschreiben;
            festschreiben = Festschreiben.GEHT;
            T ergebnis = jetzt == Festschreiben.KOMMT_NICHT_AN ? null : tat.get();
            if (jetzt != Festschreiben.GEHT) {
                kasse.stumm = stummNachZug;
                throw new Ungewiss(new IllegalStateException("Verbindung weg"));
            }
            return ergebnis;
        }
    };
    private Handelskasse handelskasse = new Handelskasse(kasse, zug, zettel, Optional.empty());

    @BeforeEach
    void konten() {
        kasse.eroeffne(ANNA);
        kasse.eroeffne(BEN);
    }

    private Ausgang handle(long vonAnna, long vonBen) {
        return handelskasse.handle(ANNA, vonAnna, BEN, vonBen, PROZENT, () -> uebergaben++);
    }

    private void neustart() {
        handelskasse = new Handelskasse(kasse, zug, zettel, zettel.fall);
    }

    /** Anna zahlt Ben 500, und niemand weiss, ob es ankam. */
    private void ungewisserHandel(Festschreiben art) {
        festschreiben = art;
        stummNachZug = 2;
        assertEquals(Ergebnis.UNGEWISS, handle(500L, 0L).ergebnis());
    }

    private void stand(long anna, long ben) {
        assertEquals(List.of(anna, ben), List.of(kasse.guthaben(ANNA), kasse.guthaben(BEN)));
    }

    @Test
    @DisplayName("Beide zahlen, und jeder zahlt die Gebuehr auf das, was er bekommt")
    void beideZahlen() {
        assertEquals(Ergebnis.VOLLZOGEN, handle(500L, 100L).ergebnis());

        stand(1_000L - 500L + 100L - 10L, 1_000L - 100L + 500L - 50L);
        assertEquals(1, uebergaben);
        assertEquals(1, zuege);
        assertEquals(List.of(Buchungsgrund.HANDEL_GEBUEHR, Buchungsgrund.HANDEL_ERHALTEN,
                        Buchungsgrund.HANDEL_GEZAHLT),
                kasse.verlauf(BEN, 3).stream().map(Buchung::grund).toList());
    }

    @Test
    @DisplayName("Reiner Warentausch fragt keine Datenbank, auch nicht bei einem offenen Fall")
    void nurWare() {
        stummNachZug = 2;
        festschreiben = Festschreiben.KOMMT_AN_UND_WIRFT;
        assertEquals(Ergebnis.UNGEWISS, handle(500L, 0L).ergebnis());
        kasse.stumm = Integer.MAX_VALUE;

        assertEquals(Ergebnis.VOLLZOGEN, handle(0L, 0L).ergebnis());
        assertEquals(1, zuege);
        assertEquals(1, uebergaben);
    }

    @Test
    @DisplayName("Kleine Gebuehr wird aufgerundet: 9 Mark kosten 1 Mark, eine eigene Zeile [E2]")
    void kleineGebuehr() {
        handle(9L, 0L);

        stand(991L, 1_008L);
        assertEquals(1L, kasse.verlauf(BEN, 5).stream()
                .filter(z -> z.grund() == Buchungsgrund.HANDEL_GEBUEHR && z.betrag() == -1L)
                .count());
    }

    @Test
    @DisplayName("Reicht das Guthaben nicht, ist nichts gebucht - das Geld des anderen zaehlt nicht mit")
    void nichtGedeckt() {
        Ausgang ausgang = handle(1_000L, 1_001L);

        assertEquals(Ergebnis.NICHT_GEDECKT, ausgang.ergebnis());
        assertEquals(Optional.of(BEN), ausgang.ohneDeckung());
        stand(1_000L, 1_000L);
        assertEquals(0, uebergaben);
    }

    @Test
    @DisplayName("Wechselt die Ware nicht, kommt die Mark samt Gebuehr zurueck")
    void wareBleibt() {
        Ausgang ausgang = handelskasse.handle(ANNA, 500L, BEN, 100L, PROZENT, () -> {
            throw new IllegalStateException("Rucksack");
        });

        assertEquals(Ergebnis.GESTOERT, ausgang.ergebnis());
        assertEquals("Rucksack", ausgang.fehler().orElseThrow().getMessage());
        stand(1_000L, 1_000L);
        assertTrue(handelskasse.klaere());
        stand(1_000L, 1_000L);
    }

    @Test
    @DisplayName("Wechselt die Ware ohne Mark nicht, ist auch nichts zurueckzuzahlen")
    void wareBleibtOhneMark() {
        assertEquals(Ergebnis.GESTOERT, handelskasse.handle(ANNA, 0L, BEN, 0L, PROZENT, () -> {
            throw new IllegalStateException("Rucksack");
        }).ergebnis());
        assertEquals(0, zuege);
    }

    @Test
    @DisplayName("Ist das Festschreiben ungewiss, wird nachgesehen - und niemand hat etwas verloren")
    void ungewiss() {
        for (Festschreiben art : List.of(Festschreiben.KOMMT_AN_UND_WIRFT,
                Festschreiben.KOMMT_NICHT_AN)) {
            for (int aussetzer = 0; aussetzer <= 1; aussetzer++) {
                festschreiben = art;
                stummNachZug = aussetzer;
                assertEquals(Ergebnis.GESTOERT, handle(500L, 100L).ergebnis(),
                        art + " mit " + aussetzer);
                stand(1_000L, 1_000L);
            }
        }
        assertEquals(0, uebergaben);

        assertEquals(Ergebnis.VOLLZOGEN, handle(500L, 0L).ergebnis(), "danach geht es weiter");
        assertTrue(handelskasse.klaere());
        stand(500L, 1_450L);
    }

    @Test
    @DisplayName("Schweigt die Datenbank, bleibt der Fall offen und die Kasse zu, bis sie antwortet")
    void offenerFall() {
        festschreiben = Festschreiben.KOMMT_AN_UND_WIRFT;
        stummNachZug = 3;
        assertEquals(Ergebnis.UNGEWISS, handle(500L, 0L).ergebnis());
        stand(500L, 1_450L);
        assertEquals(List.of(new Weg(ANNA, BEN, 500L, 50L)),
                handelskasse.offen().orElseThrow().wege());

        assertEquals(Ergebnis.GESTOERT, handle(1L, 0L).ergebnis(), "noch nicht geklaert");
        stand(500L, 1_450L);

        assertTrue(handelskasse.klaere());
        stand(1_000L, 1_000L);
        assertEquals(Optional.empty(), handelskasse.offen());
        assertTrue(handelskasse.klaere(), "und nur einmal");
        stand(1_000L, 1_000L);
        assertEquals(0, uebergaben);
    }

    @Test
    @DisplayName("Der naechste Handel klaert zuerst den offenen Fall")
    void klaertZuerst() {
        festschreiben = Festschreiben.KOMMT_AN_UND_WIRFT;
        stummNachZug = 2;
        assertEquals(Ergebnis.UNGEWISS, handle(500L, 0L).ergebnis());

        assertEquals(Ergebnis.VOLLZOGEN, handle(100L, 0L).ergebnis());
        stand(900L, 1_090L);
        assertTrue(handelskasse.klaere());
        stand(900L, 1_090L);
    }

    @Test
    @DisplayName("Ist auch die Rueckzahlung ungewiss, wird sie kein zweites Mal gezahlt")
    void rueckzahlungUngewiss() {
        festschreiben = Festschreiben.KOMMT_AN_UND_WIRFT;
        stummNachZug = 2;
        assertEquals(Ergebnis.UNGEWISS, handle(500L, 0L).ergebnis());

        festschreiben = Festschreiben.KOMMT_AN_UND_WIRFT;
        stummNachZug = 0;
        assertFalse(handelskasse.klaere());
        stand(1_000L, 1_000L);

        assertTrue(handelskasse.klaere());
        stand(1_000L, 1_000L);
    }

    @Test
    @DisplayName("Hat der Empfaenger die Mark schon ausgegeben, bekommt der Zahler sie trotzdem"
            + " - und der Fehlbetrag wird EINMAL genannt")
    void ausgegeben() {
        ungewisserHandel(Festschreiben.KOMMT_AN_UND_WIRFT);
        kasse.abbuchen(BEN, 1_400L, Buchungsgrund.SHOP_GEKAUFT);

        assertTrue(handelskasse.klaere());
        stand(1_000L, 0L);
        assertEquals(Map.of(BEN, 400L), handelskasse.nimmFehlbetraege());
        assertEquals(Map.of(), handelskasse.nimmFehlbetraege());

        festschreiben = Festschreiben.KOMMT_NICHT_AN;
        stummNachZug = 0;
        assertEquals(Ergebnis.GESTOERT, handle(500L, 0L).ergebnis());
        assertEquals(Map.of(), handelskasse.nimmFehlbetraege(), "der naechste Fall ist ein neuer");
    }

    @Test
    @DisplayName("Ist die Rueckzahlung ungewiss, steht der Fehlbetrag erst fest, wenn der Fall zu ist")
    void ausgegebenUndUngewiss() {
        for (Festschreiben art : List.of(Festschreiben.KOMMT_AN_UND_WIRFT,
                Festschreiben.KOMMT_NICHT_AN)) {
            ungewisserHandel(Festschreiben.KOMMT_AN_UND_WIRFT);
            long rest = kasse.guthaben(BEN);
            kasse.abbuchen(BEN, rest, Buchungsgrund.SHOP_GEKAUFT);
            festschreiben = art;
            stummNachZug = 0;

            assertFalse(handelskasse.klaere());
            assertEquals(Map.of(), handelskasse.nimmFehlbetraege(), "noch offen");
            assertTrue(handelskasse.klaere());
            stand(1_000L, 0L);
            assertEquals(Map.of(BEN, 450L), handelskasse.nimmFehlbetraege(), art.name());
        }
    }

    @Test
    @DisplayName("Auch hinter Hunderten spaeterer Buchungen findet sie die Zahlung")
    void vieleBuchungen() {
        ungewisserHandel(Festschreiben.KOMMT_AN_UND_WIRFT);
        for (int i = 0; i < 450; i++) {
            kasse.abbuchen(ANNA, 1L, Buchungsgrund.SHOP_GEKAUFT);
        }

        assertTrue(handelskasse.klaere());
        stand(550L, 1_000L);
    }

    @Test
    @DisplayName("Auch nach einer zurueckgestellten Uhr, wenn aeltere Zeilen vor neueren stehen")
    void uhrZurueckgestellt() {
        for (int i = 0; i < 400; i++) {
            kasse.abbuchen(ANNA, 1L, Buchungsgrund.SHOP_GEKAUFT);
        }
        long neueste = kasse.verlauf(ANNA, 1).getFirst().id();
        kasse.vonVorn = neueste - 149L;
        kasse.bisVorn = neueste + 1L;
        ungewisserHandel(Festschreiben.KOMMT_AN_UND_WIRFT);
        stand(100L, 1_450L);
        for (int i = 0; i < 60; i++) {
            kasse.abbuchen(ANNA, 1L, Buchungsgrund.SHOP_GEKAUFT);
        }

        assertTrue(handelskasse.klaere());
        stand(540L, 1_000L);
    }

    @Test
    @DisplayName("Ein offener Fall uebersteht den Neustart - und danach ist er vergessen")
    void neustartKlaert() {
        ungewisserHandel(Festschreiben.KOMMT_AN_UND_WIRFT);
        assertTrue(handelskasse.gemerkt());
        Fall fall = handelskasse.offen().orElseThrow();

        neustart();
        assertEquals(Optional.of(fall), handelskasse.offen());
        assertTrue(handelskasse.gemerkt());
        stand(500L, 1_450L);

        assertTrue(handelskasse.klaere());
        stand(1_000L, 1_000L);
        assertEquals(Optional.empty(), zettel.fall);

        ungewisserHandel(Festschreiben.KOMMT_AN_UND_WIRFT);
        assertEquals(handelskasse.offen(), zettel.fall, "auch der naechste wird gemerkt");
    }

    @Test
    @DisplayName("Laesst er sich nicht merken, sagt sie es - und versucht es wieder")
    void merkenKlemmt() {
        zettel.schreibtNicht = true;
        ungewisserHandel(Festschreiben.KOMMT_AN_UND_WIRFT);
        assertFalse(handelskasse.gemerkt());

        zettel.schreibtNicht = false;
        kasse.stumm = 1;
        assertFalse(handelskasse.klaere());
        assertTrue(handelskasse.gemerkt());
        assertEquals(handelskasse.offen(), zettel.fall);
    }

    @Test
    @DisplayName("Solange er sich nicht vergessen laesst, wechselt keine Mark: Der Neustart zahlte sonst den falschen Handel zurueck")
    void vergessenKlemmt() {
        zettel.loeschtNicht = true;
        ungewisserHandel(Festschreiben.KOMMT_NICHT_AN);
        assertFalse(handelskasse.klaere());
        assertEquals(Ergebnis.GESTOERT, handle(100L, 0L).ergebnis());

        neustart();
        assertFalse(handelskasse.klaere());
        stand(1_000L, 1_000L);

        zettel.loeschtNicht = false;
        assertEquals(Ergebnis.VOLLZOGEN, handle(100L, 0L).ergebnis());
        neustart();
        assertTrue(handelskasse.klaere());
        stand(900L, 1_090L);
    }

    @Test
    @DisplayName("Stirbt der Server zwischen Rueckzahlung und Vergessen, zahlt er kein zweites Mal - auch nicht nach einem neuen Handel")
    void zurueckgezahltUndNichtVergessen() {
        ungewisserHandel(Festschreiben.KOMMT_AN_UND_WIRFT);
        zettel.loeschtNicht = true;
        assertFalse(handelskasse.klaere());
        stand(1_000L, 1_000L);

        // Den neuen Handel gibt es nur von Hand: Die Kasse selbst nimmt jetzt keinen an.
        new Handelskasse(kasse, zug, Handelskasse.Merker.keiner(), Optional.empty())
                .handle(ANNA, 100L, BEN, 0L, PROZENT, () -> { });
        zettel.loeschtNicht = false;
        neustart();
        assertTrue(handelskasse.klaere());
        stand(900L, 1_090L);
    }

    @Test
    @DisplayName("Eine fruehere Zahlung desselben Spielers gilt nicht fuer den offenen Fall")
    void fruehereZahlung() {
        handle(100L, 0L);
        festschreiben = Festschreiben.KOMMT_NICHT_AN;

        assertEquals(Ergebnis.GESTOERT, handle(500L, 0L).ergebnis());
        stand(900L, 1_090L);
    }

    @Test
    @DisplayName("Antwortet die Kasse vor der Zahlung nicht, ist nichts geschehen")
    void kasseStumm() {
        kasse.stumm = 1;

        assertEquals(Ergebnis.GESTOERT, handle(500L, 0L).ergebnis());
        assertEquals(0, zuege);
        assertEquals(0, uebergaben);
        stand(1_000L, 1_000L);
    }
}
