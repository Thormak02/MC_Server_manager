package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Schmied: Preis, Absagen und Bezahlen zum genannten Preis")
class SchmiedebuchTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000a001");

    /** Eigene Zahlen, nicht die Vorgabe - eine Preisaenderung bricht diese Probe nicht. */
    private static final Schmiedewerte WERTE = new Schmiedewerte(true, 6, 2L, 10L,
            List.of(new Schmiedewerte.Aufschlag("netherite_*", 150),
                    new Schmiedewerte.Aufschlag("netherite_hoe", 300),
                    new Schmiedewerte.Aufschlag("elytra", 200)), 5_000L);

    private static Schmiedebuch.Stueck stueck(String art, int hoechst, int schaden) {
        return new Schmiedebuch.Stueck(art, hoechst, schaden, false, false, false, 0, 0);
    }

    @Test
    @DisplayName("Preis: 1561 -> 3122, Netherit 2031 -> 6093, erste Zeile gilt, Mindestpreis,"
            + " aufgerundet")
    void preis() {
        assertEquals(3_122L, WERTE.reparaturpreis("diamond_pickaxe", 1_561));
        assertEquals(6_093L, WERTE.reparaturpreis("netherite_pickaxe", 2_031));
        assertEquals(150, WERTE.prozent("netherite_hoe"), "die erste passende Zeile gilt");
        assertEquals(864L, WERTE.reparaturpreis("elytra", 216));
        assertEquals(10L, WERTE.reparaturpreis("iron_sword", 1), "Mindestpreis");
        // 3 x 2 x 150 / 100 = 9 -> Mindestpreis 10; 7 x 2 x 150 / 100 = 21; 1 x 3 x 150 = 4,5.
        assertEquals(21L, WERTE.reparaturpreis("netherite_sword", 7));
        Schmiedewerte ohneMindest = new Schmiedewerte(true, 6, 3L, 0L, WERTE.aufschlaege(),
                0L);
        assertEquals(5L, ohneMindest.reparaturpreis("netherite_sword", 1), "4,5 aufgerundet");
        assertEquals(0L, WERTE.reparaturpreis("iron_sword", 0));
        assertEquals(Schmiedewerte.VORGABE.reparaturpreis("diamond_pickaxe", 1_561), 3_122L);
        assertEquals(Schmiedewerte.VORGABE.reparaturpreis("netherite_pickaxe", 2_031), 6_093L);
    }

    @Test
    @DisplayName("Absagen ohne Buchung: unbeschaedigt, unzerbrechlich, ohne Haltbarkeit,"
            + " Leihgabe, Spezialwerkzeug, leere Hand, ohne Zaehler, aus")
    void absagen() {
        SpeicherKasse kasse = new SpeicherKasse(1_000_000L);
        Schmiedebuch buch = new Schmiedebuch(kasse, () -> WERTE);
        var R = Schmiedebuch.Tat.REPARATUR;
        assertEquals(Schmiedebuch.Bescheid.UNBESCHAEDIGT,
                buch.biete(R, stueck("iron_sword", 250, 0)).bescheid());
        assertEquals(Schmiedebuch.Bescheid.UNZERBRECHLICH, buch.biete(R,
                new Schmiedebuch.Stueck("iron_sword", 250, 40, true, false, false, 0, 0))
                .bescheid());
        assertEquals(Schmiedebuch.Bescheid.OHNE_HALTBARKEIT,
                buch.biete(R, stueck("stone", 0, 0)).bescheid());
        assertEquals(Schmiedebuch.Bescheid.LEIHGABE, buch.biete(R,
                new Schmiedebuch.Stueck("bow", 384, 40, false, true, false, 0, 0)).bescheid());
        assertEquals(Schmiedebuch.Bescheid.SPEZIALWERKZEUG, buch.biete(R,
                new Schmiedebuch.Stueck("iron_pickaxe", 250, 40, false, false, true, 0, 0))
                .bescheid());
        assertEquals(Schmiedebuch.Bescheid.KEIN_GEGENSTAND,
                buch.biete(R, Schmiedebuch.Stueck.leer(0)).bescheid());
        assertEquals(Schmiedebuch.Bescheid.OHNE_ZAEHLER,
                buch.biete(Schmiedebuch.Tat.ZAEHLER, stueck("iron_sword", 250, 40)).bescheid());
        Schmiedebuch aus = new Schmiedebuch(kasse, () -> new Schmiedewerte(false, 6, 2L, 10L,
                List.of(), 5_000L));
        assertEquals(Schmiedebuch.Bescheid.AUS,
                aus.biete(R, stueck("iron_sword", 250, 40)).bescheid());
        // Ein Angebot fuer ein heiles Stueck wird auch beim Bezahlen nicht gebucht.
        Schmiedebuch.Angebot alt = new Schmiedebuch.Angebot(R, stueck("iron_sword", 250, 0),
                10L);
        assertEquals(Schmiedebuch.Bescheid.UNBESCHAEDIGT,
                buch.bezahle(ANNA, alt, stueck("iron_sword", 250, 0)).bescheid());
        assertTrue(kasse.verlauf(ANNA, 10).isEmpty(), "keine Zeile im Buch");
    }

    @Test
    @DisplayName("Bezahlen: genannter Preis, Grund je Tat; gewechselt oder zu wenig Geld ->"
            + " keine Buchung")
    void bezahlen() {
        SpeicherKasse kasse = new SpeicherKasse(8_000L);
        Schmiedebuch buch = new Schmiedebuch(kasse, () -> WERTE);
        var hacke = stueck("diamond_pickaxe", 1_561, 1_561);
        var angebot = buch.biete(Schmiedebuch.Tat.REPARATUR, hacke);
        assertEquals(3_122L, angebot.preis());
        var gemerkt = new Schmiedebuch.Angebot(Schmiedebuch.Tat.REPARATUR, hacke, 3_122L);

        // Gegenstand nach dem Angebot gewechselt (anderer Platz) -> neues Angebot.
        var anderer = new Schmiedebuch.Stueck("diamond_pickaxe", 1_561, 1_561, false, false,
                false, 0, 3);
        assertEquals(Schmiedebuch.Bescheid.NEUES_ANGEBOT,
                buch.bezahle(ANNA, gemerkt, anderer).bescheid());
        // Weniger Schaden -> anderer Preis -> neues Angebot.
        assertEquals(Schmiedebuch.Bescheid.NEUES_ANGEBOT, buch.bezahle(ANNA, gemerkt,
                stueck("diamond_pickaxe", 1_561, 100)).bescheid());
        assertTrue(kasse.verlauf(ANNA, 10).isEmpty());

        var ergebnis = buch.bezahle(ANNA, gemerkt, hacke);
        assertEquals(Schmiedebuch.Bescheid.GUT, ergebnis.bescheid());
        assertEquals(8_000L - 3_122L, kasse.guthaben(ANNA));
        assertEquals(Buchungsgrund.SCHMIED_REPARATUR, kasse.verlauf(ANNA, 10).get(0).grund());

        var zaehlerStueck = new Schmiedebuch.Stueck("diamond_pickaxe", 1_561, 0, false, false,
                false, 39, 0);
        var zaehler = new Schmiedebuch.Angebot(Schmiedebuch.Tat.ZAEHLER, zaehlerStueck,
                5_000L);
        int zeilen = kasse.verlauf(ANNA, 10).size();
        assertEquals(Schmiedebuch.Bescheid.ZU_WENIG_GELD,
                buch.bezahle(ANNA, zaehler, zaehlerStueck).bescheid());
        assertEquals(zeilen, kasse.verlauf(ANNA, 10).size(), "zu wenig Geld: keine Zeile");
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertEquals(Schmiedebuch.Bescheid.GUT,
                buch.bezahle(ANNA, zaehler, zaehlerStueck).bescheid());
        assertEquals(Buchungsgrund.SCHMIED_ZAEHLER, kasse.verlauf(ANNA, 10).get(0).grund());
    }

    @Test
    @DisplayName("Steuerschuld sperrt Reparatur und Zaehler - auch Dienstleistung, nichts gebucht [E3]")
    void steuerschuldSperrt() {
        SpeicherKasse kasse = new SpeicherKasse(1_000_000L);
        Schmiedebuch buch = new Schmiedebuch(kasse, () -> WERTE);
        buch.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        kasse.gutschreiben(ANNA, 10_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        int zeilen = kasse.verlauf(ANNA, 10).size();
        var zaehlerStueck = new Schmiedebuch.Stueck("diamond_pickaxe", 1_561, 0, false, false,
                false, 39, 0);
        var zaehler = new Schmiedebuch.Angebot(Schmiedebuch.Tat.ZAEHLER, zaehlerStueck,
                5_000L);
        assertEquals(Schmiedebuch.Bescheid.STEUERSCHULD,
                buch.bezahle(ANNA, zaehler, zaehlerStueck).bescheid());
        assertEquals(zeilen, kasse.verlauf(ANNA, 10).size());
    }

    @Test
    @DisplayName("Beide Schmiedgruende sind Ausgaben im Markbuch, Gruppe Handel")
    void gruende() {
        for (Buchungsgrund g : List.of(Buchungsgrund.SCHMIED_REPARATUR,
                Buchungsgrund.SCHMIED_ZAEHLER)) {
            assertEquals(Buchungsgrund.Richtung.AUSGABE, g.richtung());
            assertEquals(Buchungsgrund.Buch.MARK, g.buch());
            assertEquals(Wirtschaftsgruppe.HANDEL, g.gruppe());
        }
    }
}
