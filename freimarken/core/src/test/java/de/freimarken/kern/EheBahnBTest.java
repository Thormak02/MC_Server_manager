package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** Die Heirat im Kern [11.12.2026, B39]: Antrag, Verlobung, Trauung, Scheidung, Heim. */
@DisplayName("Heirat - Ehebuch (Bahn B, B39)")
class EheBahnBTest {

    @Nested
    @DisplayName("SpeicherEhe haelt den Ehevertrag ein")
    class Vertrag extends EheVertrag {
        @Override
        protected Eheablage ablage() {
            return new SpeicherEhe();
        }
    }

    private static final UUID A = EheVertrag.A;
    private static final UUID B = EheVertrag.B;
    private static final UUID C = EheVertrag.C;
    private static final Instant T = EheVertrag.JETZT;

    /** Gebuehr 1001 (ungerade), Antrag 5 Min, Verlobung 60 Min, Scheidung 300, 24 Std. */
    private static Ehewerte werte(Ehewerte.Zahler zahler) {
        return new Ehewerte(true, 5, 60, 1_001L, zahler, 16, 300L, 24, true);
    }

    private final SpeicherEhe ablage = new SpeicherEhe();
    private final Kassenattrappe kasse = new Kassenattrappe(10_000L);
    private Ehewerte w = werte(Ehewerte.Zahler.TEILEN);
    private final Ehebuch buch = new Ehebuch(ablage, () -> w, kasse, new Speicherzug());

    private void verlobe() {
        verlobe(buch);
    }

    private static void verlobe(Ehebuch b) {
        assertEquals(Ehebuch.Antragbescheid.GESTELLT, b.antrag(A, B, T).bescheid());
        assertEquals(Ehebuch.Annahmebescheid.VERLOBT, b.annehmen(B, T).bescheid());
    }

    /** Beide sagen zu (Teilen): der erste Klick wartet, der zweite traut. */
    private static void traueBeide(Ehebuch b) {
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, b.traue(A, true, -1L, T).bescheid());
        assertEquals(Ehebuch.Trauungsbescheid.GETRAUT, b.traue(B, true, -1L, T).bescheid());
    }

    /** Ein Zug, der die Tat AUSFUEHRT und danach Ungewiss wirft: Es kam doch an. */
    private static final Zug ANGEKOMMEN = new Zug() {
        @Override
        public <X> X fuehreAus(Supplier<X> tat) {
            tat.get();
            throw new Zug.Ungewiss(new IllegalStateException("Leitung nach dem Schreiben weg"));
        }
    };

    /** Ein Zug, der Ungewiss wirft, OHNE die Tat auszufuehren: Es kam nicht an. */
    private static final Zug NICHT_ANGEKOMMEN = new Zug() {
        @Override
        public <X> X fuehreAus(Supplier<X> tat) {
            throw new Zug.Ungewiss(new IllegalStateException("Leitung vor dem Schreiben weg"));
        }
    };

    @Test
    @DisplayName("39b-6 Antrag an sich selbst, an Verheiratete und als Verheirateter: abgelehnt")
    void antragKanten() {
        assertEquals(Ehebuch.Antragbescheid.SELBST, buch.antrag(A, A, T).bescheid());
        assertTrue(ablage.schliesse(B, C, T));
        assertEquals(Ehebuch.Antragbescheid.PARTNER_VERHEIRATET,
                buch.antrag(A, B, T).bescheid());
        assertEquals(Ehebuch.Antragbescheid.SCHON_VERHEIRATET,
                buch.antrag(C, A, T).bescheid());
        assertEquals(Optional.empty(), buch.antragAn(A, T));
    }

    @Test
    @DisplayName("39b-7 Antrag laeuft nach antrag-minuten ab; annehmen danach findet nichts")
    void antragLaeuftAb() {
        buch.antrag(A, B, T);
        assertTrue(buch.antragAn(B, T.plusSeconds(299)).isPresent());
        assertEquals(Ehebuch.Annahmebescheid.KEIN_ANTRAG,
                buch.annehmen(B, T.plusSeconds(300)).bescheid());
        assertEquals(Optional.empty(), buch.verlobung(A, T.plusSeconds(300)));
    }

    @Test
    @DisplayName("39b-8 Wettlauf: zwei gleichzeitige Antraege - der zweite wird zum Hinweis,"
            + " einer an einen schon Gefragten wartet")
    void wettlauf() {
        assertEquals(Ehebuch.Antragbescheid.GESTELLT, buch.antrag(A, B, T).bescheid());
        Ehebuch.Antwort gegen = buch.antrag(B, A, T);
        assertEquals(Ehebuch.Antragbescheid.GEGENANTRAG, gegen.bescheid());
        assertEquals(A, gegen.antrag().orElseThrow().von());
        // Kein zweiter Antrag in die Gegenrichtung entstanden.
        assertEquals(Optional.empty(), buch.antragAn(A, T));
        assertEquals(Ehebuch.Antragbescheid.PARTNER_HAT_ANTRAG,
                buch.antrag(C, B, T).bescheid());
        assertEquals(A, buch.antragAn(B, T).orElseThrow().von());
    }

    @Test
    @DisplayName("39b-9 Annehmen macht verlobt und raeumt alle Antraege beider; ablehnen raeumt"
            + " nur den einen")
    void annehmenUndAblehnen() {
        buch.antrag(C, A, T);
        buch.antrag(A, B, T);
        // A hat jetzt einen Antrag an B gestellt UND einen von C bekommen.
        assertEquals(Ehebuch.Annahmebescheid.VERLOBT, buch.annehmen(B, T).bescheid());
        assertEquals(Optional.empty(), buch.antragAn(A, T));
        assertEquals(B, buch.verlobung(A, T).orElseThrow().anderer(A));
        assertEquals(Ehebuch.Antragbescheid.SCHON_VERLOBT, buch.antrag(A, C, T).bescheid());
        assertEquals(Ehebuch.Antragbescheid.PARTNER_VERLOBT, buch.antrag(C, B, T).bescheid());
        assertEquals(Optional.empty(), buch.ablehnen(C, T));
    }

    @Test
    @DisplayName("39b-10 Trauung teilt die Gebuehr; die ungerade Mark traegt der"
            + " Antragsteller; Buchungsgrund TRAUUNG")
    void trauungTeilt() {
        assertArrayEquals(new long[] {501L, 500L}, w.anteile());
        verlobe();
        Ehebuch.Trauung erst = buch.traue(A, true, 501L, T.plusSeconds(10));
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, erst.bescheid());
        assertEquals(B, erst.betroffen());
        assertEquals(500L, erst.betrag());
        Ehebuch.Trauung t = buch.traue(B, true, 500L, T.plusSeconds(10));
        assertEquals(Ehebuch.Trauungsbescheid.GETRAUT, t.bescheid());
        assertEquals(A, t.partner());
        assertEquals(10_000L - 501L, kasse.guthaben(A));
        assertEquals(10_000L - 500L, kasse.guthaben(B));
        assertEquals(Buchungsgrund.TRAUUNG, kasse.verlauf(A, 1).get(0).grund());
        assertEquals(B, ablage.ehe(A).orElseThrow().partner());
        assertEquals(T.plusSeconds(10), ablage.ehe(B).orElseThrow().seit());
        assertEquals(Optional.empty(), buch.verlobung(A, T.plusSeconds(10)));
    }

    @Test
    @DisplayName("39b-11 Trauung: wer zahlt ist einstellbar - Antragsteller oder Annehmender"
            + " alles")
    void trauungZahler() {
        w = werte(Ehewerte.Zahler.ANNEHMENDER);
        verlobe();
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, buch.traue(A, true, -1L, T).bescheid());
        assertEquals(Ehebuch.Trauungsbescheid.GETRAUT, buch.traue(B, true, -1L, T).bescheid());
        assertEquals(10_000L, kasse.guthaben(A));
        assertEquals(10_000L - 1_001L, kasse.guthaben(B));
        assertArrayEquals(new long[] {1_001L, 0L},
                werte(Ehewerte.Zahler.ANTRAGSTELLER).anteile());
    }

    @Test
    @DisplayName("39b-12 Trauung ohne Partner vor Ort, ohne Verlobung, bei geaendertem Preis:"
            + " nichts gebucht, nichts geschlossen")
    void trauungAbsagen() {
        assertEquals(Ehebuch.Trauungsbescheid.NICHT_VERLOBT,
                buch.traue(A, true, -1L, T).bescheid());
        verlobe();
        assertEquals(Ehebuch.Trauungsbescheid.PARTNER_FEHLT,
                buch.traue(A, false, -1L, T).bescheid());
        assertEquals(Ehebuch.Trauungsbescheid.PREIS_GEAENDERT,
                buch.traue(A, true, 999L, T).bescheid());
        assertEquals(Optional.empty(), ablage.ehe(A));
        assertEquals(10_000L, kasse.guthaben(A));
        assertEquals(10_000L, kasse.guthaben(B));
        // Die Verlobung bleibt fuer den naechsten Versuch.
        assertTrue(buch.verlobung(A, T).isPresent());
    }

    @Test
    @DisplayName("39b-13 Trauung: Steuerschuld oder zu wenig Geld EINES Zahlers - nichts"
            + " gebucht, der Betroffene genannt")
    void trauungGeld() {
        verlobe();
        List<UUID> gesperrt = new ArrayList<>(List.of(B));
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return gesperrt.contains(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        Ehebuch.Trauung t = buch.traue(A, true, -1L, T);
        assertEquals(Ehebuch.Trauungsbescheid.STEUERSCHULD, t.bescheid());
        assertEquals(B, t.betroffen());
        gesperrt.clear();
        kasse.abbuchen(A, 9_600L, Buchungsgrund.BETREIBER_ABZUG);
        t = buch.traue(B, true, -1L, T);
        assertEquals(Ehebuch.Trauungsbescheid.ZU_WENIG_GELD, t.bescheid());
        assertEquals(A, t.betroffen());
        assertEquals(501L, t.betrag());
        assertEquals(Optional.empty(), ablage.ehe(A));
        assertEquals(10_000L, kasse.guthaben(B));
    }

    @Test
    @DisplayName("39b-14 Trauung im Wettlauf: ist einer inzwischen verheiratet, schliesst die"
            + " Ablage nicht und es wird nichts gebucht")
    void trauungWettlauf() {
        verlobe();
        assertTrue(ablage.schliesse(B, C, T));
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, buch.traue(A, true, -1L, T).bescheid());
        assertEquals(Ehebuch.Trauungsbescheid.SCHON_VERHEIRATET,
                buch.traue(B, true, -1L, T).bescheid());
        assertEquals(10_000L, kasse.guthaben(A));
        assertEquals(10_000L, kasse.guthaben(B));
        assertEquals(C, ablage.ehe(B).orElseThrow().partner());
    }

    @Test
    @DisplayName("39b-15 Scheidung: einseitig einreichen, Bedenkzeit, dann vollziehen mit"
            + " Gebuehr - auch ohne den Partner")
    void scheidung() {
        verlobe();
        traueBeide(buch);
        long vorher = kasse.guthaben(A);
        Ehebuch.Scheidung s = buch.reicheEin(A, T);
        assertEquals(Ehebuch.Scheidungsbescheid.EINGEREICHT, s.bescheid());
        assertEquals(T.plusSeconds(24 * 3600), s.ab());
        assertEquals(Ehebuch.Scheidungsbescheid.SCHON_EINGEREICHT,
                buch.reicheEin(B, T).bescheid());
        assertEquals(Ehebuch.Scheidungsbescheid.ZU_FRUEH,
                buch.vollziehe(A, 300L, T.plusSeconds(24 * 3600 - 1)).bescheid());
        assertEquals(Ehebuch.Scheidungsbescheid.GESCHIEDEN,
                buch.vollziehe(A, 300L, T.plusSeconds(24 * 3600)).bescheid());
        assertEquals(vorher - 300L, kasse.guthaben(A));
        assertEquals(Buchungsgrund.SCHEIDUNG, kasse.verlauf(A, 1).get(0).grund());
        assertEquals(Optional.empty(), ablage.ehe(B));
        assertEquals(Ehebuch.Scheidungsbescheid.NICHT_VERHEIRATET,
                buch.vollziehe(B, -1L, T.plusSeconds(90_000)).bescheid());
    }

    @Test
    @DisplayName("39b-16 Scheidung: zuruecknehmen nur, wer eingereicht hat; Bedenkzeit 0 heisst"
            + " sofort; zu wenig Geld laesst die Ehe stehen")
    void scheidungKanten() {
        verlobe();
        traueBeide(buch);
        assertEquals(Ehebuch.Scheidungsbescheid.KEIN_ANTRAG, buch.nimmZurueck(A).bescheid());
        buch.reicheEin(A, T);
        assertEquals(Ehebuch.Scheidungsbescheid.NICHT_DEIN_ANTRAG,
                buch.nimmZurueck(B).bescheid());
        assertEquals(Ehebuch.Scheidungsbescheid.ZURUECKGENOMMEN,
                buch.nimmZurueck(A).bescheid());
        assertEquals(null, ablage.ehe(B).orElseThrow().scheidungAb());
        w = new Ehewerte(true, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 16, 300L, 0, true);
        assertEquals(T, buch.reicheEin(B, T).ab());
        kasse.abbuchen(B, kasse.guthaben(B) - 10L, Buchungsgrund.BETREIBER_ABZUG);
        assertEquals(Ehebuch.Scheidungsbescheid.ZU_WENIG_GELD,
                buch.vollziehe(B, -1L, T).bescheid());
        assertTrue(ablage.ehe(A).isPresent());
        // Der andere darf nach der Bedenkzeit auch vollziehen - und zahlt dann selbst.
        assertEquals(Ehebuch.Scheidungsbescheid.GESCHIEDEN,
                buch.vollziehe(A, -1L, T).bescheid());
    }

    @Test
    @DisplayName("39b-17 Heirat aus: kein Antrag, keine Annahme, keine Trauung - die"
            + " Scheidung geht weiter")
    void aus() {
        verlobe();
        w = new Ehewerte(false, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 16, 300L, 0, true);
        assertEquals(Ehebuch.Antragbescheid.AUS, buch.antrag(C, A, T).bescheid());
        assertEquals(Ehebuch.Trauungsbescheid.AUS, buch.traue(A, true, -1L, T).bescheid());
        assertTrue(ablage.schliesse(A, C, T));
        assertEquals(Ehebuch.Scheidungsbescheid.EINGEREICHT, buch.reicheEin(C, T).bescheid());
    }

    @Test
    @DisplayName("39b-18 Gemeinsamer Heimatpunkt: setzen kann jeder Partner, ohne Ehe nichts,"
            + " nach der Scheidung weg")
    void heim() {
        assertEquals(Ehebuch.Heimbescheid.NICHT_VERHEIRATET,
                buch.setzeHeim(A, "minecraft:altfurt", 1, 2, 3, 0f, 0f, T));
        verlobe();
        traueBeide(buch);
        assertEquals(Ehebuch.Heimbescheid.GESETZT,
                buch.setzeHeim(B, "minecraft:altfurt", 1, 2, 3, 0f, 0f, T));
        assertEquals(B, buch.heim(A).orElseThrow().setzer());
        assertEquals(Ehebuch.Heimbescheid.ERSETZT,
                buch.setzeHeim(A, "minecraft:altfurt", 4, 5, 6, 0f, 0f, T));
        assertEquals(4.0, buch.heim(B).orElseThrow().x());
        w = new Ehewerte(true, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 16, 300L, 0, true);
        buch.reicheEin(A, T);
        buch.vollziehe(A, -1L, T);
        assertEquals(Optional.empty(), buch.heim(A));
        assertEquals(Optional.empty(), buch.heim(B));
    }

    @Test
    @DisplayName("39b-25 Trauung: der erste Klick bucht beim Partner NICHTS - jeder Zahler"
            + " bestaetigt seinen eigenen Anteil")
    void trauungBrauchtBeideZusagen() {
        verlobe();
        Ehebuch.Trauung t = buch.traue(A, true, 501L, T);
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, t.bescheid());
        assertEquals(B, t.betroffen());
        assertEquals(500L, t.betrag());
        // Noch einmal A: wartet weiter, bucht nichts.
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, buch.traue(A, true, 501L, T).bescheid());
        assertEquals(10_000L, kasse.guthaben(A));
        assertEquals(10_000L, kasse.guthaben(B));
        assertEquals(Optional.empty(), ablage.ehe(A));
        assertEquals(Ehebuch.Trauungsbescheid.GETRAUT, buch.traue(B, true, 500L, T).bescheid());
        assertEquals(10_000L - 501L, kasse.guthaben(A));
        assertEquals(10_000L - 500L, kasse.guthaben(B));
    }

    @Test
    @DisplayName("39b-25b Trauung, annehmender zahlt alles: der Klick des Antragstellers"
            + " bucht beim Annehmenden nichts; zahlt der Antragsteller alles, reicht SEIN Klick")
    void trauungAnnehmenderZahlt() {
        w = werte(Ehewerte.Zahler.ANNEHMENDER);
        verlobe();
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, buch.traue(A, true, 0L, T).bescheid());
        assertEquals(10_000L, kasse.guthaben(B));
        assertEquals(Optional.empty(), ablage.ehe(B));
        Ehebuch b2 = new Ehebuch(new SpeicherEhe(), () -> werte(Ehewerte.Zahler.ANTRAGSTELLER),
                kasse, new Speicherzug());
        verlobe(b2);
        assertEquals(Ehebuch.Trauungsbescheid.GETRAUT,
                b2.traue(A, true, 1_001L, T).bescheid());
        assertEquals(10_000L - 1_001L, kasse.guthaben(A));
        assertEquals(10_000L, kasse.guthaben(B));
    }

    @Test
    @DisplayName("39b-26 Trauung: eine Zusage gilt nur fuer den Anteil, der damals galt -"
            + " Neuladen dazwischen verlangt eine neue")
    void zusageNachNeuladen() {
        w = werte(Ehewerte.Zahler.ANNEHMENDER);
        verlobe();
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, buch.traue(A, true, 0L, T).bescheid());
        w = werte(Ehewerte.Zahler.TEILEN);
        // A sagte zu 0 Mark zu, heute zahlt A 501 - B allein bucht nichts.
        Ehebuch.Trauung t = buch.traue(B, true, 500L, T);
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, t.bescheid());
        assertEquals(A, t.betroffen());
        assertEquals(501L, t.betrag());
        assertEquals(10_000L, kasse.guthaben(A));
        assertEquals(10_000L, kasse.guthaben(B));
        // Der eigene, veraltete Anteil geht nicht durch, auch wenn die Gebuehr gleich blieb.
        w = werte(Ehewerte.Zahler.ANNEHMENDER);
        Ehebuch.Trauung alt = buch.traue(B, true, 500L, T);
        assertEquals(Ehebuch.Trauungsbescheid.PREIS_GEAENDERT, alt.bescheid());
        assertEquals(1_001L, alt.betrag());
        assertEquals(Optional.empty(), ablage.ehe(A));
        w = werte(Ehewerte.Zahler.TEILEN);
        assertEquals(Ehebuch.Trauungsbescheid.GETRAUT, buch.traue(A, true, 501L, T).bescheid());
    }

    @Test
    @DisplayName("39b-27 Trauung Ungewiss: frisch nachlesen - kam sie an, ist es GETRAUT samt"
            + " Aufraeumen; kam sie nicht an, bleibt es UNGEWISS und die Verlobung steht")
    void trauungUngewiss() {
        SpeicherEhe ab = new SpeicherEhe();
        Kassenattrappe k = new Kassenattrappe(10_000L);
        Ehebuch an = new Ehebuch(ab, () -> w, k, ANGEKOMMEN);
        verlobe(an);
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, an.traue(A, true, -1L, T).bescheid());
        Ehebuch.Trauung t = an.traue(B, true, -1L, T);
        assertEquals(Ehebuch.Trauungsbescheid.GETRAUT, t.bescheid());
        assertEquals(A, t.partner());
        assertEquals(B, ab.ehe(A).orElseThrow().partner());
        assertEquals(Optional.empty(), an.verlobung(A, T));
        assertEquals(10_000L - 500L, k.guthaben(B));

        SpeicherEhe ab2 = new SpeicherEhe();
        Ehebuch weg = new Ehebuch(ab2, () -> w, new Kassenattrappe(10_000L), NICHT_ANGEKOMMEN);
        verlobe(weg);
        weg.traue(A, true, -1L, T);
        assertEquals(Ehebuch.Trauungsbescheid.UNGEWISS, weg.traue(B, true, -1L, T).bescheid());
        assertEquals(Optional.empty(), ab2.ehe(A));
        assertTrue(weg.verlobung(A, T).isPresent());
    }

    /** Ablage, deren Lesen von {@code ehe} gestoert ist, solange {@code gestoert} gilt. */
    private static final class StoerLeser implements Eheablage {
        private final SpeicherEhe innen = new SpeicherEhe();
        private boolean gestoert;

        @Override
        public Optional<Ehe> ehe(UUID spieler) {
            if (gestoert) {
                throw new IllegalStateException("Leitung beim Nachlesen weg");
            }
            return innen.ehe(spieler);
        }

        @Override
        public boolean schliesse(UUID a, UUID b, Instant seit) {
            return innen.schliesse(a, b, seit);
        }

        @Override
        public boolean setzeScheidung(UUID spieler, UUID von, Instant ab) {
            return innen.setzeScheidung(spieler, von, ab);
        }

        @Override
        public boolean loese(UUID spieler, Instant am) {
            return innen.loese(spieler, am);
        }

        @Override
        public Optional<Vermerk> vermerk(UUID spieler) {
            return innen.vermerk(spieler);
        }

        @Override
        public boolean quittiere(UUID spieler) {
            return innen.quittiere(spieler);
        }

        @Override
        public Optional<Heim> heim(UUID spieler) {
            return innen.heim(spieler);
        }

        @Override
        public boolean setzeHeim(UUID spieler, Heim heim) {
            return innen.setzeHeim(spieler, heim);
        }
    }

    @Test
    @DisplayName("40f-1 Trauung Ungewiss, auch das Nachlesen gestoert: die Wiederholung erkennt"
            + " die gebuchte Ehe und meldet GETRAUT - nicht SCHON_VERHEIRATET, kein zweites Geld")
    void trauungWiederholungNachUngewiss() {
        StoerLeser ab = new StoerLeser();
        Kassenattrappe k = new Kassenattrappe(10_000L);
        Ehebuch an = new Ehebuch(ab, () -> w, k, ANGEKOMMEN);
        verlobe(an);
        assertEquals(Ehebuch.Trauungsbescheid.WARTET, an.traue(A, true, -1L, T).bescheid());
        ab.gestoert = true;
        assertEquals(Ehebuch.Trauungsbescheid.UNGEWISS, an.traue(B, true, -1L, T).bescheid());
        ab.gestoert = false;
        assertEquals(B, ab.ehe(A).orElseThrow().partner());
        assertEquals(10_000L - 501L, k.guthaben(A));
        assertEquals(10_000L - 500L, k.guthaben(B));
        assertTrue(an.verlobung(A, T).isPresent());

        Ehebuch.Trauung nochmal = an.traue(A, true, -1L, T);
        assertEquals(Ehebuch.Trauungsbescheid.GETRAUT, nochmal.bescheid());
        assertEquals(B, nochmal.partner());
        assertEquals(1_001L, nochmal.betrag());
        assertEquals(10_000L - 501L, k.guthaben(A));
        assertEquals(10_000L - 500L, k.guthaben(B));
        assertEquals(Optional.empty(), an.verlobung(A, T));
        assertEquals(Optional.empty(), an.verlobung(B, T));
        assertEquals(Ehebuch.Trauungsbescheid.NICHT_VERLOBT,
                an.traue(B, true, -1L, T).bescheid());
    }

    @Test
    @DisplayName("40f-2 Trauung Ungewiss, ein Zahler: sein zweiter Klick meldet GETRAUT statt"
            + " SCHON_VERHEIRATET, und die Gebuehr ist genau einmal gebucht")
    void trauungWiederholungEinZahler() {
        StoerLeser ab = new StoerLeser();
        Kassenattrappe k = new Kassenattrappe(10_000L);
        Ehebuch an = new Ehebuch(ab, () -> werte(Ehewerte.Zahler.ANTRAGSTELLER), k,
                ANGEKOMMEN);
        verlobe(an);
        ab.gestoert = true;
        assertEquals(Ehebuch.Trauungsbescheid.UNGEWISS, an.traue(A, true, -1L, T).bescheid());
        ab.gestoert = false;
        assertEquals(10_000L - 1_001L, k.guthaben(A));
        assertEquals(Ehebuch.Trauungsbescheid.GETRAUT, an.traue(A, true, -1L, T).bescheid());
        assertEquals(10_000L - 1_001L, k.guthaben(A));
        assertEquals(10_000L, k.guthaben(B));
        assertEquals(B, ab.ehe(A).orElseThrow().partner());
        assertEquals(Optional.empty(), an.verlobung(A, T));
    }

    @Test
    @DisplayName("39b-28 Scheidung Ungewiss: frisch nachlesen - ist die Ehe weg, ist es"
            + " GESCHIEDEN samt Vermerk; steht sie noch, bleibt es UNGEWISS")
    void scheidungUngewiss() {
        w = new Ehewerte(true, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 16, 300L, 0, true);
        SpeicherEhe ab = new SpeicherEhe();
        Kassenattrappe k = new Kassenattrappe(10_000L);
        Ehebuch an = new Ehebuch(ab, () -> w, k, ANGEKOMMEN);
        assertTrue(ab.schliesse(A, B, T));
        an.reicheEin(A, T);
        Ehebuch.Scheidung s = an.vollziehe(A, -1L, T);
        assertEquals(Ehebuch.Scheidungsbescheid.GESCHIEDEN, s.bescheid());
        assertEquals(B, s.partner());
        assertEquals(A, an.vermerk(B).orElseThrow().von());
        assertEquals(10_000L - 300L, k.guthaben(A));

        SpeicherEhe ab2 = new SpeicherEhe();
        Ehebuch weg = new Ehebuch(ab2, () -> w, new Kassenattrappe(10_000L), NICHT_ANGEKOMMEN);
        assertTrue(ab2.schliesse(A, B, T));
        weg.reicheEin(A, T);
        assertEquals(Ehebuch.Scheidungsbescheid.UNGEWISS, weg.vollziehe(A, -1L, T).bescheid());
        assertTrue(ab2.ehe(B).isPresent());
        assertEquals(Optional.empty(), weg.vermerk(B));
    }

    @Test
    @DisplayName("39b-28b Scheidung: der Partner bekommt den Vermerk, wer vollzog nicht;"
            + " quittieren nimmt ihn weg")
    void scheidungVermerk() {
        w = new Ehewerte(true, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 16, 300L, 0, true);
        verlobe();
        traueBeide(buch);
        buch.reicheEin(B, T);
        assertEquals(Ehebuch.Scheidungsbescheid.GESCHIEDEN,
                buch.vollziehe(A, -1L, T.plusSeconds(5)).bescheid());
        assertEquals(new Eheablage.Vermerk(B, A, T.plusSeconds(5)), buch.vermerk(B).orElseThrow());
        assertEquals(Optional.empty(), buch.vermerk(A));
        assertTrue(buch.quittiere(B));
        assertEquals(Optional.empty(), buch.vermerk(B));
    }

    /** Wie viele Buchungen mit diesem Grund er hat. */
    private long buchungen(UUID wer, Buchungsgrund grund) {
        return kasse.verlauf(wer, 50).stream().filter(b -> b.grund() == grund).count();
    }

    @Test
    @DisplayName("41f-1 Scheidung: Einreichen bucht NICHTS; zu wenig Geld beim Vollzug bucht"
            + " nichts und der Antrag bleibt; danach genau EINE Buchung")
    void scheidungsgebuehrBeimVollzug() {
        verlobe();
        traueBeide(buch);
        long vorher = kasse.guthaben(A);
        assertEquals(Ehebuch.Scheidungsbescheid.EINGEREICHT, buch.reicheEin(A, T).bescheid());
        assertEquals(vorher, kasse.guthaben(A));
        assertEquals(0L, buchungen(A, Buchungsgrund.SCHEIDUNG));
        Instant spaeter = T.plusSeconds(24 * 3600);
        kasse.abbuchen(A, vorher - 299L, Buchungsgrund.BETREIBER_ABZUG);
        assertEquals(Ehebuch.Scheidungsbescheid.ZU_WENIG_GELD,
                buch.vollziehe(A, 300L, spaeter).bescheid());
        assertEquals(299L, kasse.guthaben(A));
        assertEquals(A, ablage.ehe(A).orElseThrow().scheidungVon());
        assertEquals(spaeter, ablage.ehe(B).orElseThrow().scheidungAb());
        kasse.gutschreiben(A, 1L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertEquals(Ehebuch.Scheidungsbescheid.GESCHIEDEN,
                buch.vollziehe(A, 300L, spaeter).bescheid());
        assertEquals(0L, kasse.guthaben(A));
        assertEquals(1L, buchungen(A, Buchungsgrund.SCHEIDUNG));
        assertEquals(0L, buchungen(B, Buchungsgrund.SCHEIDUNG));
    }

    @Test
    @DisplayName("41f-2 Scheidung: Steuerschuld des Vollziehenden sperrt den Vollzug - nichts"
            + " gebucht, Antrag bleibt; der Partner ohne Schuld darf; bei Gebuehr 0 sperrt nichts")
    void scheidungSteuersperre() {
        verlobe();
        traueBeide(buch);
        List<UUID> gesperrt = new ArrayList<>(List.of(A));
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return gesperrt.contains(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        // Einreichen sperrt sie nicht.
        assertEquals(Ehebuch.Scheidungsbescheid.EINGEREICHT, buch.reicheEin(A, T).bescheid());
        Instant spaeter = T.plusSeconds(24 * 3600);
        long vorher = kasse.guthaben(A);
        assertEquals(Ehebuch.Scheidungsbescheid.STEUERSCHULD,
                buch.vollziehe(A, 300L, spaeter).bescheid());
        assertEquals(vorher, kasse.guthaben(A));
        assertEquals(0L, buchungen(A, Buchungsgrund.SCHEIDUNG));
        assertTrue(ablage.ehe(A).isPresent());
        assertEquals(spaeter, ablage.ehe(A).orElseThrow().scheidungAb());
        // Gebuehr 0: keine Zahlung, also keine Sperre.
        w = new Ehewerte(true, 5, 60, 1_001L, Ehewerte.Zahler.TEILEN, 16, 0L, 24, true);
        assertEquals(Ehebuch.Scheidungsbescheid.GESCHIEDEN,
                buch.vollziehe(A, 0L, spaeter).bescheid());
        assertEquals(vorher, kasse.guthaben(A));
    }

    @Test
    @DisplayName("41f-2b Scheidung mit Steuerschuld des Einreichenden: der Partner ohne Schuld"
            + " vollzieht und zahlt genau einmal")
    void scheidungPartnerOhneSchuld() {
        verlobe();
        traueBeide(buch);
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return spieler.equals(A);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        buch.reicheEin(A, T);
        Instant spaeter = T.plusSeconds(24 * 3600);
        long vorherB = kasse.guthaben(B);
        assertEquals(Ehebuch.Scheidungsbescheid.GESCHIEDEN,
                buch.vollziehe(B, 300L, spaeter).bescheid());
        assertEquals(vorherB - 300L, kasse.guthaben(B));
        assertEquals(1L, buchungen(B, Buchungsgrund.SCHEIDUNG));
        assertEquals(0L, buchungen(A, Buchungsgrund.SCHEIDUNG));
    }

    @Test
    @DisplayName("41f-3 Ehewerte: Ansage ab Werk an, Pfarrer-Reichweite 8; 0 bis 64, sonst"
            + " wirft der Wert")
    void neueWerte() {
        assertTrue(Ehewerte.VORGABE.ansage());
        assertEquals(8, Ehewerte.VORGABE.pfarrerBloecke());
        assertEquals(0, new Ehewerte(true, 5, 60, 0L, Ehewerte.Zahler.TEILEN, 16, 0L, 24, true,
                false, 0).pfarrerBloecke());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new Ehewerte(true, 5, 60, 0L, Ehewerte.Zahler.TEILEN, 16, 0L, 24, true,
                        true, 65));
    }
}
