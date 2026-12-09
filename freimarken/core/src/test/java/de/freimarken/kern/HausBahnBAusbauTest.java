package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Innenausbau im Kern [09.12.2026, B9]: 31pa bis 31pc. */
class HausBahnBAusbauTest {

    private static final UUID MIRA = new UUID(0L, 31L);
    private static final UUID OTTO = new UUID(0L, 32L);
    private static final Instant AM = Instant.parse("2026-12-09T10:00:00Z");

    @Test
    @DisplayName("31pa - Journal: Mieter je Haus, beim Laden mit, weg mit dem letzten Ort")
    void mieterJeHaus() {
        Haus.Punkt a = new Haus.Punkt(1, 60, 1);
        Haus.Punkt b = new Haus.Punkt(2, 60, 1);
        Rueckbaujournal j = Rueckbaujournal.aus(List.of(
                new Rueckbaueintrag("anker", a, "minecraft:air", AM, MIRA),
                new Rueckbaueintrag("anker", b, "minecraft:stone", AM, MIRA),
                new Rueckbaueintrag("eiche", a, "minecraft:air", AM)));
        assertEquals(Optional.of(MIRA), j.mieter("anker"));
        assertEquals(Optional.empty(), j.mieter("eiche"), "Zeile ohne Mieter (vor Schritt 95)");
        assertEquals(List.of("anker", "eiche"), j.haeuser());
        // Der erste bekannte Mieter bleibt.
        assertTrue(j.merke("anker", OTTO, new Haus.Punkt(3, 60, 1), "minecraft:air"));
        assertEquals(Optional.of(MIRA), j.mieter("anker"));
        assertTrue(j.vergiss("anker", a));
        assertTrue(j.vergiss("anker", b));
        assertTrue(j.hatOrte("anker"));
        assertTrue(j.vergiss("anker", new Haus.Punkt(3, 60, 1)));
        assertFalse(j.hatOrte("anker"));
        assertEquals(Optional.empty(), j.mieter("anker"), "mit dem letzten Ort weg");
        assertEquals(List.of("eiche"), j.haeuser());
    }

    @Test
    @DisplayName("31pb - Neuvermietung waehrend des Rueckbaus abgewiesen (WIRD_GERAEUMT)")
    void neuvermietungGesperrt() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        Hauswerte werte = new Hauswerte(true, 3, 1, 1, 8, stufen);
        Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
                new Haus("anker", "patrizier", "Anker", "altfurt", List.of(),
                        List.of(new Quader(0, 60, 0, 5, 65, 5)), null, null, 0)),
                List.of("patrizier"), List.of()).verzeichnis();
        Hausbuch buch = new Hausbuch(new SpeicherHausmiete(), new SpeicherKasse(10_000L),
                new Speicherzug(), () -> werte, () -> verzeichnis,
                () -> LocalDate.of(2026, 12, 9).atTime(12, 0).atZone(ZoneId.of("UTC"))
                        .toInstant(), () -> ZoneId.of("UTC"));
        AtomicBoolean imRueckbau = new AtomicBoolean(true);
        buch.gibRueckbau(haus -> "anker".equals(haus) && imRueckbau.get());
        assertEquals(Hausbuch.Bescheid.WIRD_GERAEUMT, buch.bieteMieten(OTTO, "anker").bescheid());
        assertEquals(Hausbuch.Bescheid.WIRD_GERAEUMT,
                buch.miete(OTTO, "anker", 2_000L).bescheid(), "miete erbt die Sperre");
        imRueckbau.set(false);
        assertEquals(Hausbuch.Bescheid.GUT, buch.bieteMieten(OTTO, "anker").bescheid(),
                "Journal leer - das Haus ist frei");
    }

    @Test
    @DisplayName("31pc - Hausrat ist Kaemmerer-Ware wie das Bankfach")
    void hausratBeimKaemmerer() {
        Abholstueck hausrat = new Abholstueck(1L, MIRA, Bankfachbuch.herkunftHausrat("anker"),
                AM, new Abholgut("Eichenbretter", "x"));
        Abholstueck laden = new Abholstueck(2L, MIRA, "Laden halle-1", AM,
                new Abholgut("Eichenbretter", "x"));
        assertEquals("Hausrat anker", hausrat.herkunft());
        assertTrue(Bankfachbuch.ausBankfach(hausrat));
        assertFalse(Bankfachbuch.ausBankfach(laden));
    }
}
