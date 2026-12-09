package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Die Gravur beim Schmied")
class GravurbuchTest {

    /** Eigene Zahlen, nicht die Vorgabe. */
    private static final Gravurwerte WERTE = new Gravurwerte(1_000L, 200L, 10,
            Map.of("white", 0L, "gold", 300L));
    private static final UUID ANNA = new UUID(0L, 7L);

    private final List<String> abbuchungen = new ArrayList<>();
    private final SpeicherKasse innen = new SpeicherKasse(10_000L);
    private final Kasse kasse = new Kasse() {
        @Override
        public long guthaben(UUID spieler) {
            return innen.guthaben(spieler);
        }

        @Override
        public boolean eroeffne(UUID spieler) {
            return innen.eroeffne(spieler);
        }

        @Override
        public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
            abbuchungen.add(betrag + " " + grund);
            return innen.abbuchen(spieler, betrag, grund);
        }

        @Override
        public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
            innen.gutschreiben(spieler, betrag, grund);
        }

        @Override
        public List<Buchung> verlauf(UUID spieler, int hoechstens) {
            return innen.verlauf(spieler, hoechstens);
        }

        @Override
        public long summeSeit(UUID spieler, java.time.Instant ab, Buchungsgrund grund) {
            return innen.summeSeit(spieler, ab, grund);
        }
    };
    private final Gravurbuch buch = new Gravurbuch(kasse, () -> WERTE);

    private static Gravurbuch.Stueck schwert(boolean graviert, boolean lore) {
        return new Gravurbuch.Stueck("iron_sword", 250, false, false, lore, graviert, 0);
    }

    @Test
    @DisplayName("Text: aufgezaehlte Zeichen, Laenge, spitze Klammer und Farbtag abgewiesen")
    void text() {
        assertEquals(Gravurbuch.Bescheid.GUT, Gravurbuch.pruefeText("M\u00fcller's!", 10));
        assertEquals(Gravurbuch.Bescheid.ZU_LANG, Gravurbuch.pruefeText("abcdefghijk", 10));
        assertEquals(Gravurbuch.Bescheid.GUT, Gravurbuch.pruefeText("abcdefghij", 10));
        assertEquals(Gravurbuch.Bescheid.OHNE_TEXT, Gravurbuch.pruefeText("", 10));
        assertEquals(Gravurbuch.Bescheid.FALSCHE_ZEICHEN, Gravurbuch.pruefeText("<red>x", 10));
        assertEquals(Gravurbuch.Bescheid.FALSCHE_ZEICHEN, Gravurbuch.pruefeText("a&cb", 10));
        assertEquals(Gravurbuch.Bescheid.FALSCHE_ZEICHEN,
                Gravurbuch.pruefeText("a\u00a7cb", 10));
        assertEquals("a b", Gravurbuch.genormt("  a   b "));
    }

    @Test
    @DisplayName("Gravieren: Preis plus Farbaufpreis, SCHMIED_GRAVUR - unbekannte Farbe und"
            + " fremde Beschreibung ohne Buchung")
    void gravieren() {
        var e = buch.bieteGravieren(schwert(false, false), "gold", "Klinge");
        assertEquals(new Gravurbuch.Ergebnis(Gravurbuch.Bescheid.GUT, 1_300L), e);
        var angebot = new Gravurbuch.Angebot(Gravurbuch.Tat.GRAVIEREN, schwert(false, false),
                "gold", "Klinge", 1_300L);
        assertEquals(Gravurbuch.Bescheid.GUT,
                buch.bezahle(ANNA, angebot, schwert(false, false)).bescheid());
        assertEquals(List.of("1300 SCHMIED_GRAVUR"), abbuchungen);

        assertEquals(Gravurbuch.Bescheid.UNBEKANNTE_FARBE,
                buch.bieteGravieren(schwert(false, false), "red", "Klinge").bescheid());
        assertEquals(Gravurbuch.Bescheid.FREMDE_BESCHREIBUNG,
                buch.bieteGravieren(schwert(false, true), "white", "Klinge").bescheid());
        // Die eigene Gravur ist keine fremde Beschreibung - neu gravieren geht.
        assertEquals(Gravurbuch.Bescheid.GUT,
                buch.bieteGravieren(schwert(true, true), "white", "Klinge").bescheid());
        assertEquals(Gravurbuch.Bescheid.NICHT_GRAVIERBAR, buch.bieteGravieren(
                new Gravurbuch.Stueck("stone", 0, false, false, false, false, 0), "white",
                "x").bescheid());
        assertEquals(Gravurbuch.Bescheid.LEIHGABE, buch.bieteGravieren(
                new Gravurbuch.Stueck("bow", 384, true, false, true, false, 0), "white",
                "x").bescheid());
        assertEquals(List.of("1300 SCHMIED_GRAVUR"), abbuchungen);
    }

    @Test
    @DisplayName("Bestaetigen: anderes Stueck oder anderer Preis -> neues Angebot, nichts gebucht")
    void gebunden() {
        var angebot = new Gravurbuch.Angebot(Gravurbuch.Tat.GRAVIEREN, schwert(false, false),
                "gold", "Klinge", 1_300L);
        assertEquals(Gravurbuch.Bescheid.NEUES_ANGEBOT, buch.bezahle(ANNA, angebot,
                new Gravurbuch.Stueck("iron_sword", 250, false, false, false, false, 3))
                .bescheid());
        var billig = new Gravurbuch.Angebot(Gravurbuch.Tat.GRAVIEREN, schwert(false, false),
                "gold", "Klinge", 1_000L);
        assertEquals(Gravurbuch.Bescheid.NEUES_ANGEBOT,
                buch.bezahle(ANNA, billig, schwert(false, false)).bescheid());
        assertEquals(List.of(), abbuchungen);
    }

    @Test
    @DisplayName("Steuerschuld sperrt die Gravur - nichts gebucht [E3]")
    void steuerschuldSperrt() {
        buch.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        var angebot = new Gravurbuch.Angebot(Gravurbuch.Tat.ENTFERNEN, schwert(true, true),
                null, null, 200L);
        assertEquals(Gravurbuch.Bescheid.STEUERSCHULD,
                buch.bezahle(ANNA, angebot, schwert(true, true)).bescheid());
        assertEquals(List.of(), abbuchungen);
    }

    @Test
    @DisplayName("Entfernen: nur graviert, Gebuehr SCHMIED_GRAVUR; zu wenig Geld bucht nichts")
    void entfernen() {
        assertEquals(Gravurbuch.Bescheid.UNGRAVIERT,
                buch.bieteEntfernen(schwert(false, false)).bescheid());
        var e = buch.bieteEntfernen(schwert(true, true));
        assertEquals(new Gravurbuch.Ergebnis(Gravurbuch.Bescheid.GUT, 200L), e);
        var angebot = new Gravurbuch.Angebot(Gravurbuch.Tat.ENTFERNEN, schwert(true, true),
                null, null, 200L);
        assertEquals(Gravurbuch.Bescheid.GUT,
                buch.bezahle(ANNA, angebot, schwert(true, true)).bescheid());
        assertEquals(List.of("200 SCHMIED_GRAVUR"), abbuchungen);

        Gravurbuch arm = new Gravurbuch(new SpeicherKasse(50L), () -> WERTE);
        assertEquals(Gravurbuch.Bescheid.ZU_WENIG_GELD,
                arm.bezahle(ANNA, angebot, schwert(true, true)).bescheid());
    }
}
