package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Schildwappen im Buch [09.12.2026, A18]. */
@DisplayName("Wappenrolle - Schildwappen beim Ruestungsschmied, Buch (Bahn A, A18)")
class WappenSchildBahnATest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Instant JETZT = Instant.parse("2026-12-09T20:00:00Z");

    private static Wappenwerte werte(long schild) {
        return new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L, schild);
    }

    private static final class Lage {
        final Goldkasse gold;
        final SpeicherWappen ablage = new SpeicherWappen();
        final AtomicReference<Wappenwerte> werte = new AtomicReference<>(werte(3L));
        final Wappenbuch buch;

        Lage() {
            this(new SpeicherKasse(0L));
        }

        Lage(Kasse kasse) {
            gold = new Goldkasse(kasse);
            buch = new Wappenbuch(ablage, gold, werte::get, () -> JETZT);
        }

        Lage gib(UUID wer, long goldmark) {
            gold.gutschreiben(wer, goldmark, Buchungsgrund.WECHSEL_GOLDMARK_HER);
            return this;
        }

        long gebucht(UUID wer) {
            return gold.verlauf(wer, 50).stream()
                    .filter(b -> b.grund() == Buchungsgrund.WAPPEN).count();
        }

        Lage mitWappen(UUID wer, Wappen w) {
            ablage.lege(wer, Wappenablage.ART_SPIELER, w, ablage.lies(wer), JETZT);
            return this;
        }
    }

    /** Ein Prunkwappen (3 Zeichen bei gewoehnlich-bis 2) - Prunk ist erlaubt. */
    private static Wappen prunk() {
        return Wappen.nurGrund("red").mitZeichen(Bannerform.KREUZ, "yellow")
                .mitZeichen(Bannerform.RAND, "black").mitZeichen(Bannerform.KREIS, "white");
    }

    @Test
    @DisplayName("31kc-35 - Schildwappen: ohne Wappen KEIN_WAPPEN; mit Prunkwappen ein Preis,"
            + " einmal gebucht (WAPPEN, Goldmark), danach kein Angebot mehr")
    void kauf() {
        Lage l = new Lage().gib(ANNA, 10L);
        assertEquals(Wappenbuch.Bescheid.KEIN_WAPPEN, l.buch.bieteSchild(ANNA).bescheid());
        assertEquals(Wappenbuch.Bescheid.KEIN_ANGEBOT, l.buch.schild(ANNA, 3L, true).bescheid());
        l.mitWappen(ANNA, prunk());
        Wappenbuch.Entscheid a = l.buch.bieteSchild(ANNA);
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, a.bescheid());
        assertEquals(3L, a.preis(), "ein Preis - kein Prunkaufschlag");
        assertEquals(prunk(), a.wappen().orElseThrow());
        assertEquals(3L, l.buch.schildAngebot(ANNA).getAsLong());
        Wappenbuch.Entscheid b = l.buch.schild(ANNA, 3L, true);
        assertEquals(Wappenbuch.Bescheid.SCHILD_BEZAHLT, b.bescheid());
        assertEquals(prunk(), b.wappen().orElseThrow());
        assertEquals(7L, l.gold.guthaben(ANNA));
        assertEquals(1L, l.gebucht(ANNA));
        assertEquals(Buchungsgrund.Buch.GOLDMARK, Buchungsgrund.WAPPEN.buch());
        assertEquals(Wappenbuch.Bescheid.KEIN_ANGEBOT, l.buch.schild(ANNA, 3L, true).bescheid(),
                "zweimal bestaetigt bucht nie zweimal");
        assertEquals(1L, l.gebucht(ANNA));
        assertTrue(l.buch.schildAngebot(ANNA).isEmpty());
    }

    @Test
    @DisplayName("31kc-36 - Absagen ohne Buchung: Schild getauscht, Steuerschuld, zu wenig"
            + " Goldmark; Preis oder Wappen anders -> NEUES_ANGEBOT")
    void riegel() {
        Lage l = new Lage().gib(ANNA, 2L).mitWappen(ANNA, prunk());
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, l.buch.bieteSchild(ANNA).bescheid());
        // Getauscht: VOR dem Geld abgesagt, das Angebot bleibt.
        assertEquals(Wappenbuch.Bescheid.SCHILD_GETAUSCHT,
                l.buch.schild(ANNA, 3L, false).bescheid());
        assertEquals(0L, l.gebucht(ANNA));
        assertEquals(2L, l.gold.guthaben(ANNA));
        // Zu wenig: nichts gebucht, das Angebot steht.
        assertEquals(Wappenbuch.Bescheid.ZU_WENIG_GOLDMARK,
                l.buch.schild(ANNA, 3L, true).bescheid());
        assertEquals(0L, l.gebucht(ANNA));
        assertEquals(3L, l.buch.schildAngebot(ANNA).getAsLong());
        l.gib(ANNA, 10L);
        // Steuerschuld: nichts gebucht.
        l.buch.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Wappenbuch.Bescheid.STEUERSCHULD, l.buch.schild(ANNA, 3L, true).bescheid());
        assertEquals(Wappenbuch.Bescheid.STEUERSCHULD, l.buch.bieteSchild(ANNA).bescheid());
        assertEquals(0L, l.gebucht(ANNA));
        l.buch.gibSteuersperre(Steuersperre.NIE);
        // Der gezeigte Preis ist nicht der gemerkte.
        assertEquals(Wappenbuch.Bescheid.NEUES_ANGEBOT, l.buch.schild(ANNA, 4L, true).bescheid());
        // Der Preis aendert sich zwischen Ja-Seite und Klick.
        l.werte.set(werte(4L));
        Wappenbuch.Entscheid neu = l.buch.schild(ANNA, 3L, true);
        assertEquals(Wappenbuch.Bescheid.NEUES_ANGEBOT, neu.bescheid());
        assertEquals(4L, neu.preis());
        assertEquals(4L, l.buch.schildAngebot(ANNA).getAsLong());
        // Das Wappen aendert sich zwischen Ja-Seite und Klick.
        l.mitWappen(ANNA, Wappen.nurGrund("blue"));
        assertEquals(Wappenbuch.Bescheid.NEUES_ANGEBOT, l.buch.schild(ANNA, 4L, true).bescheid());
        assertEquals(0L, l.gebucht(ANNA));
        Wappenbuch.Entscheid gut = l.buch.schild(ANNA, 4L, true);
        assertEquals(Wappenbuch.Bescheid.SCHILD_BEZAHLT, gut.bescheid());
        assertEquals(Wappen.nurGrund("blue"), gut.wappen().orElseThrow());
        assertEquals(1L, l.gebucht(ANNA));
        // Aus: keine Angebote.
        l.werte.set(new Wappenwerte(false, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L, 4L));
        assertEquals(Wappenbuch.Bescheid.AUS, l.buch.bieteSchild(ANNA).bescheid());
    }

    @Test
    @DisplayName("31kc-37 - Kasse wirft: ZAHLUNG_UNGEWISS mit Stoerung, das Angebot ist weg -"
            + " nichts wird wiederholt")
    void ungewiss() {
        Kasse leer = new SpeicherKasse(0L);
        Lage l = new Lage(new Kasse() {
            @Override public long guthaben(UUID s) { return leer.guthaben(s); }
            @Override public boolean eroeffne(UUID s) { return leer.eroeffne(s); }
            @Override public boolean abbuchen(UUID s, long b, Buchungsgrund g) {
                throw new IllegalStateException("Leitung weg"); }
            @Override public void gutschreiben(UUID s, long b, Buchungsgrund g) {
                leer.gutschreiben(s, b, g); }
            @Override public List<Buchung> verlauf(UUID s, int h) { return leer.verlauf(s, h); }
            @Override public long summeSeit(UUID s, Instant a, Buchungsgrund g) {
                return leer.summeSeit(s, a, g); }
        }).mitWappen(ANNA, prunk());
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, l.buch.bieteSchild(ANNA).bescheid());
        Wappenbuch.Entscheid a = l.buch.schild(ANNA, 3L, true);
        assertEquals(Wappenbuch.Bescheid.ZAHLUNG_UNGEWISS, a.bescheid());
        assertTrue(a.stoerung().isPresent());
        assertEquals(Wappenbuch.Bescheid.KEIN_ANGEBOT, l.buch.schild(ANNA, 3L, true).bescheid());
    }

    @Test
    @DisplayName("31kc-38 - Wappenwerte: die alte Form gibt das Schildwappen der Vorgabe (1),"
            + " der Preis liegt zwischen 0 und PREIS_BIS")
    void werteForm() {
        assertEquals(1L, Wappenwerte.VORGABE.schildwappen());
        assertEquals(Wappenwerte.SCHILDWAPPEN_VORGABE,
                new Wappenwerte(true, 25L, 10L, 6, 12, 5L, 1L, 50L, 25L).schildwappen());
        assertEquals(7L, werte(7L).schildwappen());
        assertThrows(IllegalArgumentException.class, () -> werte(-1L));
        assertThrows(IllegalArgumentException.class, () -> werte(Wappenwerte.PREIS_BIS + 1L));
    }
}
