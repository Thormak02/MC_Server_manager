package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class HeimatbuchTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final Instant T0 = Instant.parse("2026-12-06T10:00:00Z");

    // Eigene Zahlen statt der Vorgabe: Die Probe haengt nicht an den Werkspreisen.
    private Heimatwerte werte = new Heimatwerte(1, 100L, 3, 700L, 0);
    private final SpeicherHeimat ablage = new SpeicherHeimat();
    private final SpeicherKasse kasse = new SpeicherKasse(1_000L);
    private final Heimatbuch buch = new Heimatbuch(ablage, () -> werte, kasse,
            new Speicherzug(), Warpverzeichnis.ausWelten(List.of("altfurt", "kornmark")));

    private Heimatbuch.Setzbescheid setze(Heimatwerte.Art art, String name, int sekunde) {
        return buch.setze(ANNA, art, name, "altfurt", 1, 2, 3, 0f, 0f,
                T0.plusSeconds(sekunde));
    }

    @Test
    @DisplayName("Der erste Heimatpunkt ist frei, der zweite braucht einen gekauften Platz")
    void ersterFrei() {
        assertEquals(Heimatbuch.Setzbescheid.GESETZT, setze(Heimatwerte.Art.HEIM, "haus", 0));
        assertEquals(Heimatbuch.Setzbescheid.KEIN_PLATZ, setze(Heimatwerte.Art.HEIM, "hof", 1));
        assertEquals(Heimatbuch.Setzbescheid.ERSETZT, setze(Heimatwerte.Art.HEIM, "Haus", 2));
        assertEquals(1000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Gekaufte Plaetze ueber der Grenze RUHEN - die zuletzt gesetzten, nicht geloescht")
    void ruhenUeberDerGrenze() {
        kasse.gutschreiben(ANNA, 10_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        for (int i = 0; i < 3; i++) {
            assertEquals(Heimatbuch.Kaufbescheid.GEKAUFT,
                    buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 3, -1L).bescheid());
        }
        setze(Heimatwerte.Art.HEIM, "a", 0);
        setze(Heimatwerte.Art.HEIM, "b", 1);
        setze(Heimatwerte.Art.HEIM, "c", 2);
        setze(Heimatwerte.Art.HEIM, "d", 3);
        // Der Rang faellt: Grenze 1 statt 3 - frei 1 + min(3, 1) = 2 Plaetze.
        assertEquals(2, buch.plaetze(ANNA, Heimatwerte.Art.HEIM, 1));
        assertTrue(buch.aktiv(ANNA, Heimatwerte.Art.HEIM, 1, 1));
        assertFalse(buch.aktiv(ANNA, Heimatwerte.Art.HEIM, 2, 1), "c ruht");
        assertEquals(Heimatbuch.Zielbescheid.DA,
                buch.ziel(ANNA, Heimatwerte.Art.HEIM, "b", 1).bescheid());
        assertEquals(Heimatbuch.Zielbescheid.INAKTIV,
                buch.ziel(ANNA, Heimatwerte.Art.HEIM, "d", 1).bescheid());
        assertEquals(Heimatbuch.Setzbescheid.INAKTIV, buch.setze(ANNA, Heimatwerte.Art.HEIM,
                "c", "altfurt", 1, 2, 3, 0f, 0f, T0.plusSeconds(9), 1));
        assertEquals(4, buch.punkte(ANNA, Heimatwerte.Art.HEIM).size(), "nichts geloescht");
        // Grenze 0 heisst unbegrenzt, und reicht die Grenze wieder, wacht alles auf.
        assertEquals(Heimatbuch.Zielbescheid.DA,
                buch.ziel(ANNA, Heimatwerte.Art.HEIM, "d", 0).bescheid());
        assertEquals(Heimatbuch.Zielbescheid.DA,
                buch.ziel(ANNA, Heimatwerte.Art.HEIM, "d", 3).bescheid());
    }

    @Test
    @DisplayName("Die Staffel haengt am Kaufzaehler: 100, 200, 400, dann Obergrenze")
    void staffel() {
        kasse.gutschreiben(ANNA, 10_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertEquals(100L, buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 3, -1L).preis());
        assertEquals(200L, buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 3, -1L).preis());
        Heimatbuch.Kauf dritter = buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 3, -1L);
        assertEquals(Heimatbuch.Kaufbescheid.GEKAUFT, dritter.bescheid());
        assertEquals(400L, dritter.preis());
        // Gekaufte Plaetze plus der freie - ein Rang schenkt keinen [07.12.2026].
        assertEquals(1 + 3, dritter.plaetze());
        assertEquals(Heimatbuch.Kaufbescheid.OBERGRENZE,
                buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 3, -1L).bescheid());
        assertEquals(11_000L - 700L, kasse.guthaben(ANNA));
        long zeilen = kasse.verlauf(ANNA, 50).stream()
                .filter(b -> b.grund() == Buchungsgrund.HEIMATPLATZ).count();
        assertEquals(3L, zeilen);
    }

    @Test
    @DisplayName("Die Grenze des Spielers gilt, nicht die der Datei - auch im Zug")
    void grenzeDesSpielers() {
        kasse.gutschreiben(ANNA, 10_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertEquals(Heimatbuch.Kaufbescheid.GEKAUFT,
                buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 1, -1L).bescheid());
        // Datei sagt 3, der Spieler hat 1: kein zweiter Kauf.
        assertEquals(Heimatbuch.Kaufbescheid.OBERGRENZE,
                buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 1, -1L).bescheid());
        assertEquals(-1L, buch.naechsterPreis(ANNA, Heimatwerte.Art.HEIM, 1));
        // Ein hoeherer Rang hebt das Maximum ueber die Datei hinaus: 5 statt 3.
        for (int i = 0; i < 3; i++) {
            assertEquals(Heimatbuch.Kaufbescheid.GEKAUFT,
                    buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 5, -1L).bescheid());
        }
        assertEquals(4, ablage.gekauft(ANNA, Heimatwerte.Art.HEIM));
        assertEquals(1 + 4, buch.plaetze(ANNA, Heimatwerte.Art.HEIM));
    }

    @Test
    @DisplayName("Bestaetigter Preis weicht ab: nichts gekauft, nichts gebucht")
    void preisGeaendert() {
        kasse.gutschreiben(ANNA, 10_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertEquals(Heimatbuch.Kaufbescheid.GEKAUFT,
                buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 3, 100L).bescheid());
        // Zweimal bestaetigt mit dem alten Preis: der zweite Platz kostet 200.
        Heimatbuch.Kauf zweiter = buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 3, 100L);
        assertEquals(Heimatbuch.Kaufbescheid.PREIS_GEAENDERT, zweiter.bescheid());
        assertEquals(200L, zweiter.preis());
        assertEquals(1, ablage.gekauft(ANNA, Heimatwerte.Art.HEIM));
        assertEquals(11_000L - 100L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Steuerschuld sperrt den Platzkauf; ein ungewisser Zug heisst UNGEWISS [E3]")
    void steuerschuldUndUngewiss() {
        buch.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Heimatbuch.Kaufbescheid.STEUERSCHULD,
                buch.kaufe(ANNA, Heimatwerte.Art.HEIM, 3, -1L).bescheid());
        assertEquals(0, ablage.gekauft(ANNA, Heimatwerte.Art.HEIM));
        assertEquals(1_000L, kasse.guthaben(ANNA));
        Zug ungewiss = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(null);
            }
        };
        Heimatbuch wackelig = new Heimatbuch(ablage, () -> werte, kasse, ungewiss,
                Warpverzeichnis.ausWelten(List.of("altfurt")));
        assertEquals(Heimatbuch.Kaufbescheid.UNGEWISS,
                wackelig.kaufe(ANNA, Heimatwerte.Art.HEIM, 3, -1L).bescheid());
    }

    @Test
    @DisplayName("Zu wenig Geld: nichts gebucht, kein Platz")
    void zuWenig() {
        Heimatbuch.Kauf k = buch.kaufe(ANNA, Heimatwerte.Art.WARP, 0, -1L);
        assertEquals(Heimatbuch.Kaufbescheid.GEKAUFT, k.bescheid());
        assertEquals(700L, k.preis());
        Heimatbuch.Kauf zweiter = buch.kaufe(ANNA, Heimatwerte.Art.WARP, 0, -1L);
        assertEquals(Heimatbuch.Kaufbescheid.ZU_WENIG_GELD, zweiter.bescheid());
        assertEquals(1400L, zweiter.preis());
        assertEquals(300L, kasse.guthaben(ANNA));
        assertEquals(1, ablage.gekauft(ANNA, Heimatwerte.Art.WARP));
        assertEquals(Buchungsgrund.WARPPLATZ, kasse.verlauf(ANNA, 5).get(0).grund());
    }

    @Test
    @DisplayName("Warps: kein freier Platz, reservierte Weltnamen abgewiesen")
    void warps() {
        assertEquals(Heimatbuch.Setzbescheid.KEIN_PLATZ, setze(Heimatwerte.Art.WARP, "laden", 0));
        assertEquals(Heimatbuch.Setzbescheid.NAME_RESERVIERT,
                setze(Heimatwerte.Art.WARP, "kornmark", 0));
        buch.kaufe(ANNA, Heimatwerte.Art.WARP, 0, -1L);
        assertEquals(Heimatbuch.Setzbescheid.GESETZT, setze(Heimatwerte.Art.WARP, "laden", 0));
        assertEquals(Heimatbuch.Setzbescheid.NAME_UNGUELTIG,
                setze(Heimatwerte.Art.WARP, "a b", 0));
    }

    @Test
    @DisplayName("Ein Heimatpunkt heisst nie wie ein Unterbefehl von /zuhause")
    void befehlswoerter() {
        for (String wort : List.of("setzen", "entfernen", "liste", "kaufen")) {
            assertEquals(Heimatbuch.Setzbescheid.NAME_RESERVIERT,
                    setze(Heimatwerte.Art.HEIM, wort, 0), wort);
        }
        assertEquals(Heimatbuch.Setzbescheid.GESETZT, setze(Heimatwerte.Art.HEIM, "listen", 0));
    }

    @Test
    @DisplayName("Freie Plaetze gesenkt: die aeltesten bleiben aktiv, der Rest ruht und bleibt")
    void freiGesenkt() {
        werte = new Heimatwerte(3, 100L, 3, 700L, 0);
        setze(Heimatwerte.Art.HEIM, "c", 0);
        setze(Heimatwerte.Art.HEIM, "b", 1);
        setze(Heimatwerte.Art.HEIM, "a", 2);
        werte = new Heimatwerte(1, 100L, 3, 700L, 0);
        // Alphabetisch zuerst ist a, zeitlich zuerst c - aktiv bleibt der AELTESTE.
        assertEquals(Heimatbuch.Zielbescheid.DA,
                buch.ziel(ANNA, Heimatwerte.Art.HEIM, "c").bescheid());
        assertEquals(Heimatbuch.Zielbescheid.INAKTIV,
                buch.ziel(ANNA, Heimatwerte.Art.HEIM, "a").bescheid());
        assertEquals(Heimatbuch.Setzbescheid.INAKTIV, setze(Heimatwerte.Art.HEIM, "a", 9));
        assertEquals(Heimatbuch.Zielbescheid.UNBEKANNT,
                buch.ziel(ANNA, Heimatwerte.Art.HEIM, "x").bescheid());
        assertEquals(3, buch.punkte(ANNA, Heimatwerte.Art.HEIM).size());
        assertTrue(buch.entferne(ANNA, Heimatwerte.Art.HEIM, "a"));
    }

    @Test
    @DisplayName("Unbegrenzte Staffel laeuft nicht ueber: hinter der Hausgrenze -1")
    void ueberlauf() {
        werte = new Heimatwerte(1, Reisekostenwerte.HOECHSTER_BETRAG / 2L, 0, 1L, 0);
        assertEquals(Reisekostenwerte.HOECHSTER_BETRAG / 2L,
                werte.naechsterPreis(Heimatwerte.Art.HEIM, 0));
        assertEquals(-1L, werte.naechsterPreis(Heimatwerte.Art.HEIM, 2));
        assertEquals(-1L, werte.naechsterPreis(Heimatwerte.Art.HEIM, 999));
        assertEquals(1L << 40, werte.naechsterPreis(Heimatwerte.Art.WARP, 40));
        assertEquals(1L << 40, werte.naechsterPreis(Heimatwerte.Art.WARP, 500));
    }

    @Test
    @DisplayName("Reise zu Heimatpunkt und Spielerwarp kostet auch in der Ankunftswelt")
    void reisepreis() {
        Reisekostenwerte r = Reisekostenwerte.VORGABE;
        assertEquals(150L, r.preis(Reisekostenwerte.Weg.HEIM, "altfurt", "altfurt"));
        assertEquals(200L, r.preis(Reisekostenwerte.Weg.SPIELERWARP, "altfurt", "altfurt"));
        assertEquals(0L, r.preis(Reisekostenwerte.Weg.WARP_WELT, "altfurt", "altfurt"));
    }
}
