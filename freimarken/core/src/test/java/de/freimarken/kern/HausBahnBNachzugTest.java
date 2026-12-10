package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Nachzug des Weltschilds [09.12.2026, B6 Block 1]: Jedes Anlegen und Loeschen eines
 * Vertrags ruft ihn - NACH dem Zug, mit dem neuen Stand in der Ablage. Ein Fehlversuch und
 * eine Sperre rufen ihn nicht; ein werfender Nachzug laesst die Buchung stehen.
 */
class HausBahnBNachzugTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final LocalDate TAG0 = LocalDate.of(2026, 12, 7);

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "hof", "Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 0, 0, 5, 5, 5)), null, null, 0)),
            List.of("hof"), List.of()).verzeichnis();
    /** Je Nachzug: Haus und ob es in DIESEM Augenblick vermietet war. */
    private final List<String> gerufen = new ArrayList<>();

    private Hausbuch buch(int raeumung) {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("hof", 1_000L);
        Hauswerte werte = new Hauswerte(true, raeumung, 1, 1, 8, stufen);
        Hausbuch b = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
                () -> verzeichnis, () -> TAG0.atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
        b.gibNachzug(haus -> gerufen.add(haus + ":"
                + (ablage.vonHaus(haus).isPresent() ? "vermietet" : "frei")));
        return b;
    }

    private void geld(long betrag) {
        kasse.gutschreiben(ANNA, betrag, Buchungsgrund.TAGESBONUS);
    }

    @Test
    @DisplayName("31lv - Mieten ruft den Nachzug einmal, mit dem Vertrag schon in der Ablage; zu wenig Geld ruft nichts")
    void mieten() {
        Hausbuch b = buch(3);
        geld(1_999L);
        assertEquals(Hausbuch.Bescheid.ZU_WENIG_GELD, b.miete(ANNA, "anker", 2_000L).bescheid());
        assertEquals(List.of(), gerufen, "Fehlversuch: kein Nachzug");
        geld(1L);
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(ANNA, "anker", 2_000L).bescheid());
        assertEquals(List.of("anker:vermietet"), gerufen);
    }

    @Test
    @DisplayName("31lw - Team-Raeumung, Kuendigungsende und Raeumung im Lauf rufen den Nachzug mit freiem Haus; die Sperre mit gesperrtem [B17: Hauswappen]")
    void loeschwege() {
        Hausbuch b = buch(1);
        geld(2_000L);
        b.miete(ANNA, "anker", 2_000L);
        gerufen.clear();
        assertEquals(Hausbuch.Ausgang.GESPERRT, b.laufe(TAG0.plusDays(7)).get(0).ausgang());
        // [B17] Die Sperre zieht nach (das Hauswappen kommt ab); das Schild zeigt wie vermietet.
        assertEquals(List.of("anker:vermietet"), gerufen, "gesperrt: ein Nachzug");
        assertEquals(Hausbuch.Ausgang.GERAEUMT, b.laufe(TAG0.plusDays(14)).get(0).ausgang());
        assertEquals(List.of("anker:vermietet", "anker:frei"), gerufen);

        // Team-Raeumung
        gerufen.clear();
        Hausbuch c = buch(3);
        ablage.tilgeHausschuld(ANNA, ablage.hausschuld(ANNA));
        geld(2_000L);
        assertEquals(Hausbuch.Bescheid.GUT, c.miete(ANNA, "anker", 2_000L).bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, c.raeume("anker", "Probe").bescheid());
        assertEquals(List.of("anker:vermietet", "anker:frei"), gerufen);

        // Kuendigungsende
        gerufen.clear();
        ablage.tilgeHausschuld(ANNA, ablage.hausschuld(ANNA));
        geld(2_000L);
        Hausvertrag v = c.miete(ANNA, "anker", 2_000L).vertrag();
        assertNotNull(v);
        assertEquals(Hausbuch.Bescheid.GUT, c.kuendige(ANNA, "anker", v.gemietetAm()).bescheid());
        assertEquals(List.of("anker:vermietet"), gerufen, "die Kuendigung allein aendert nichts");
        assertEquals(Hausbuch.Ausgang.BEENDET, c.laufe(TAG0.plusDays(7)).get(0).ausgang());
        assertEquals(List.of("anker:vermietet", "anker:frei"), gerufen);
    }

    @Test
    @DisplayName("31lx - ein werfender Nachzug laesst die Miete GUT und gebucht")
    void werfenderNachzug() {
        Hausbuch b = buch(3);
        b.gibNachzug(haus -> {
            throw new IllegalStateException("Schild kaputt");
        });
        geld(2_000L);
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(ANNA, "anker", 2_000L).bescheid());
        assertEquals(0L, kasse.guthaben(ANNA));
        assertNotNull(b.vertrag("anker"));
        b.gibNachzug(null);
        assertEquals(Hausbuch.Bescheid.GUT, b.raeume("anker", "Probe").bescheid());
        assertNull(b.vertrag("anker"));
    }
}
