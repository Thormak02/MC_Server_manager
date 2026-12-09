package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Zwei Kernregeln aus dem Gutachten vom 08.12.2026: der Deckelsprung (Probeserver) und der
 * Bankfach-Tageslauf nach VERALTET (Blick Last).
 */
@DisplayName("Deckelsprung und Bankfach-Tageslauf [08.12.2026]")
class DeckelUndTaktTest {

    @Test
    @DisplayName("Deckel: ein Wechsel von oder zu 0 ist kein Sprung, zwischen Deckeln schon")
    void deckelsprung() {
        assertFalse(Sprungregel.grosserDeckelsprung(0L, 20_000L), "Deckel an");
        assertFalse(Sprungregel.grosserDeckelsprung(20_000L, 0L), "Deckel aus");
        assertFalse(Sprungregel.grosserDeckelsprung(5_000L, 10_000L), "genau Faktor 2");
        assertTrue(Sprungregel.grosserDeckelsprung(5_000L, 10_001L));
        assertTrue(Sprungregel.grosserDeckelsprung(20_000L, 9_999L));
        // Die allgemeine Regel bleibt: Ein Preis auf 0 ist ein Sprung.
        assertTrue(Sprungregel.grosserSprung(20_000L, 0L));
        assertTrue(Sprungregel.grosserSprung(0L, 20_000L));
    }

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final LocalDate TAG0 = LocalDate.of(2026, 12, 7);

    @Test
    @DisplayName("Bankfach: VERALTET haelt den Tagesmerker offen - der naechste Takt bucht")
    void veraltetBleibtOffen() {
        SpeicherBankfaecher ablage = new SpeicherBankfaecher();
        SpeicherKasse kasse = new SpeicherKasse(0L);
        kasse.gutschreiben(ANNA, 10_000L, Buchungsgrund.TAGESBONUS);
        Bankfachwerte werte = new Bankfachwerte(true, Map.of(
                "klein", new Bankfachwerte.Groesse(3, 1_500L)), 0, 3);
        Instant[] jetzt = {TAG0.atTime(12, 0).atZone(ZONE).toInstant()};
        Speicherzug echt = new Speicherzug();
        AtomicBoolean dazwischen = new AtomicBoolean(false);
        // Ein Zug, der beim ERSTEN Mal genau zwischen Lesen und Buchen die Mietzeile
        // aendert - so, wie ein zweiter Weg mitten im Mietlauf an derselben Zeile schreibt.
        Zug zug = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                if (dazwischen.compareAndSet(true, false)) {
                    Bankfach f = ablage.vonSpieler(ANNA).get(0);
                    ablage.setzeMiete(f, f.bezahltBis(), f.ausfaelle() + 1);
                }
                return echt.fuehreAus(tat);
            }
        };
        Bankfachbuch b = new Bankfachbuch(ablage, new SpeicherAbholfach(), kasse, zug,
                () -> werte, () -> jetzt[0], () -> ZONE);
        assertEquals(Bankfachbuch.Bescheid.GUT, b.miete(ANNA, "klein", 1_500L).bescheid());
        jetzt[0] = TAG0.plusDays(7).atTime(12, 0).atZone(ZONE).toInstant();
        dazwischen.set(true);
        assertEquals(Bankfachbuch.Ausgang.VERALTET, b.imTakt().get(0).ausgang());
        var danach = b.imTakt();
        assertFalse(danach.isEmpty(), "nach VERALTET wartet der Lauf nicht bis morgen");
        assertEquals(Bankfachbuch.Ausgang.BEZAHLT, danach.get(0).ausgang());
        assertTrue(b.imTakt().isEmpty(), "danach einmal je Tag");
        // Genau EINE Buchung im Lauf - der VERALTETE Versuch buchte nichts.
        assertEquals(10_000L - 1_500L - danach.get(0).betrag(), kasse.guthaben(ANNA));
    }
}
