package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Art;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Steuerbuch;
import de.freimarken.kern.Steuerwerte;
import de.freimarken.kern.Zustand;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** {@code /steuer} - die Zeilen von Stand und Zahlung, ohne Server. */
class SteuerBefehlTest {

    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Steuerwerte WERTE = new Steuerwerte(1_000L, 1_500L, 0L, 50L, 4);
    private static final LocalDate MONTAG = LocalDate.parse("2026-12-14");

    private static Parzelle stadt() {
        return new Parzelle(7L, "s", 0, 0, UUID.randomUUID(), Set.of(), 0L,
                Instant.parse("2026-01-01T00:00:00Z"), Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL,
                Zustand.AKTIV, "Neustadt", Parzelle.KEINE_RECHTE, UUID.randomUUID(),
                Parzelle.KEINE_REGELN, Parzelle.NIE_BESUCHT);
    }

    private static List<String> text(List<Component> zeilen) {
        return zeilen.stream().map(Sprachprobe::nurText).toList();
    }

    @Test
    @DisplayName("Stand: je Art eine Zeile, Summe mit Datum, Schuld, eigene Stadt mit Schuld")
    void standJeArt() {
        var stand = new Steuerbuch.Stand(3, 1, 0, WERTE, 1_500L, MONTAG,
                List.of(new Steuerbuch.Stadtstand(stadt(), 10, 500L, 300L)));
        List<String> zeilen = text(SteuerBefehle.standZeilen(SPRACHE, stand));
        assertEquals(List.of(
                "Deine Grundsteuer",
                "Parzellen und Felder: 3, das erste frei - je 1.000 Mark, zusammen 2.000 Mark",
                "Meerinseln: 1 - je 1.500 Mark, zusammen 1.500 Mark",
                "Je Woche: 3.500 Mark - naechste Erhebung am 14.12.2026.",
                "Offene Schuld: 1.500 Mark - bis sie bezahlt ist, kaufst du nichts Neues."
                        + " Begleichen: /steuer zahlen",
                "Freistadt Neustadt: 10 belegte Zellen - je Woche 500 Mark.",
                "Offene Schuld der Stadt: 300 Mark - kein Abheben, kein Stadtrecht."
                        + " Begleichen: /steuer zahlen"), zeilen);
    }

    @Test
    @DisplayName("Stand: Nullfaelle haben eigene Saetze - nichts besessen, abgeschaltet, nur frei")
    void standNullfaelle() {
        var leer = new Steuerbuch.Stand(0, 0, 0, WERTE, 0L, MONTAG, List.of());
        assertEquals(List.of("Deine Grundsteuer", "Du besitzt nichts, was Grundsteuer kostet.",
                "Keine offene Schuld."), text(SteuerBefehle.standZeilen(SPRACHE, leer)));
        var aus = new Steuerbuch.Stand(4, 0, 0, new Steuerwerte(0L, 0L, 0L, 0L, 4), 0L,
                MONTAG, List.of());
        assertTrue(text(SteuerBefehle.standZeilen(SPRACHE, aus)).get(1)
                .startsWith("Die Grundsteuer ist abgeschaltet"));
        var frei = new Steuerbuch.Stand(1, 0, 0, WERTE, 0L, MONTAG, List.of());
        assertEquals("Je Woche zahlst du fuer deinen Besitz nichts.",
                text(SteuerBefehle.standZeilen(SPRACHE, frei)).get(2));
    }

    @Test
    @DisplayName("Zahlen: bezahlt, Rest, leer, je Stadt bezahlt, Rest und leer - und nichts offen")
    void zahlen() {
        Parzelle stadt = stadt();
        var alles = new Steuerbuch.Begleichung(new Steuerbuch.Zahlung(600L, 900L), List.of(
                new Steuerbuch.Stadtzahlung(stadt, 500L, 0L),
                new Steuerbuch.Stadtzahlung(stadt, 200L, 300L),
                new Steuerbuch.Stadtzahlung(stadt, 0L, 500L)));
        assertEquals(List.of(
                "Bezahlt: 600 Mark. Offen bleiben 900 Mark - dein Guthaben reicht nicht, bis"
                        + " dahin kaufst du nichts Neues.",
                "Freistadt Neustadt: 500 Mark aus der Stadtkasse bezahlt - Abheben und"
                        + " Stadtrecht gehen wieder.",
                "Freistadt Neustadt: 200 Mark aus der Stadtkasse bezahlt. Offen bleiben"
                        + " 300 Mark - zahle in die Stadtkasse ein und versuche es noch einmal.",
                "Freistadt Neustadt: Die Stadtkasse ist leer - offen bleiben 500 Mark. Zahle"
                        + " ein und versuche es noch einmal."),
                text(SteuerBefehle.zahlungZeilen(SPRACHE, alles)));
        assertEquals(List.of("Grundsteuerschuld bezahlt: 1.500 Mark. Du kannst wieder kaufen."),
                text(SteuerBefehle.zahlungZeilen(SPRACHE, new Steuerbuch.Begleichung(
                        new Steuerbuch.Zahlung(1_500L, 0L), List.of()))));
        assertEquals(List.of("Dein Guthaben ist leer - offen bleiben 900 Mark, bis dahin"
                        + " kaufst du nichts Neues."),
                text(SteuerBefehle.zahlungZeilen(SPRACHE, new Steuerbuch.Begleichung(
                        new Steuerbuch.Zahlung(0L, 900L), List.of()))));
        assertEquals(List.of("Weder du noch deine Staedte haben Grundsteuerschuld."),
                text(SteuerBefehle.zahlungZeilen(SPRACHE, new Steuerbuch.Begleichung(
                        new Steuerbuch.Zahlung(0L, 0L), List.of()))));
    }
}
