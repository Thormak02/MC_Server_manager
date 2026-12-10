package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Stadtwappen nach ZAHLUNG_UNGEWISS [09.12.2026, E21 Block 2]: KEINE Wartesperre noetig.
 *
 * <p>Grund (Vorab E21): {@code Wappenbuch.trageEinFuerStadt} legt das Bild VOR dem Abbuchen
 * bei der Stadt ab. Wirft das Abbuchen, bleibt es dort - ein zweiter Klick liest es als
 * {@code vorher} und antwortet UNVERAENDERT, ehe er die Kasse fragt. Diese Probe haelt das
 * fest: Faellt der Vergleich je weg, bucht der zweite Klick erneut, und sie wird rot.
 */
@DisplayName("Stadtwappen - nach Ungewiss bucht ein zweiter Klick nicht (Bahn E21)")
class StadtwappenUngewissBahnETest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
    private static final UUID KASSE = UUID.fromString("00000000-0000-0000-0000-0000000000e2");
    private static final Instant JETZT = Instant.parse("2026-12-09T20:00:00Z");

    @Test
    @DisplayName("31ua-77 - Abbuchen kommt an, die Antwort nicht: ZAHLUNG_UNGEWISS; der zweite"
            + " Klick mit demselben Preis ist UNVERAENDERT - genau EINE Buchung WAPPEN")
    void zweiterKlickBuchtNicht() {
        SpeicherKasse echt = new SpeicherKasse(0L);
        // Die Leitung reisst NACH dem Festschreiben: gebucht, aber ein Wurf kommt zurueck.
        Kasse halb = new Kasse() {
            @Override public long guthaben(UUID s) { return echt.guthaben(s); }
            @Override public boolean eroeffne(UUID s) { return echt.eroeffne(s); }
            @Override public boolean abbuchen(UUID s, long b, Buchungsgrund g) {
                echt.abbuchen(s, b, g);
                throw new IllegalStateException("Leitung weg nach dem Festschreiben"); }
            @Override public void gutschreiben(UUID s, long b, Buchungsgrund g) {
                echt.gutschreiben(s, b, g); }
            @Override public List<Buchung> verlauf(UUID s, int h) { return echt.verlauf(s, h); }
            @Override public long summeSeit(UUID s, Instant a, Buchungsgrund g) {
                return echt.summeSeit(s, a, g); }
        };
        Goldkasse gold = new Goldkasse(halb);
        gold.gutschreiben(ANNA, 1_000L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        SpeicherWappen ablage = new SpeicherWappen();
        // Eigene Zahlen statt der Vorgabe.
        Wappenwerte werte = new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L, 3L);
        Wappenbuch buch = new Wappenbuch(ablage, gold, () -> werte, () -> JETZT);
        assertEquals(Wappenbuch.Bescheid.ENTWURF, buch.grund(ANNA, "red"));

        Wappenbuch.Entscheid angebot = buch.trageEinFuerStadt(ANNA, KASSE, -1L);
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, angebot.bescheid());
        long preis = angebot.preis();
        assertTrue(preis > 0L, "die Probe braucht einen Preis");

        Wappenbuch.Entscheid erster = buch.trageEinFuerStadt(ANNA, KASSE, preis);
        assertEquals(Wappenbuch.Bescheid.ZAHLUNG_UNGEWISS, erster.bescheid());
        assertTrue(ablage.lies(KASSE).isPresent(), "das Bild liegt bei der Stadt");

        Wappenbuch.Entscheid zweiter = buch.trageEinFuerStadt(ANNA, KASSE, preis);
        if (zweiter.bescheid() == Wappenbuch.Bescheid.NEUES_ANGEBOT) {
            // Wie im Menue: auf ein neues Angebot folgt das Ja mit dessen Preis.
            zweiter = buch.trageEinFuerStadt(ANNA, KASSE, zweiter.preis());
        }
        assertEquals(1L, gold.verlauf(ANNA, 50).stream()
                .filter(b -> b.grund() == Buchungsgrund.WAPPEN).count(), "genau eine Buchung");
        assertEquals(Wappenbuch.Bescheid.UNVERAENDERT, zweiter.bescheid());
        assertEquals(1_000L - preis, gold.guthaben(ANNA));
    }
}
