package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Berufsstufen [08.12.2026, E2, J1]: Kauf in einem Zug und der Lohnzuschlag. */
class BerufsstufenbuchTest {

    private static final Instant T0 = Instant.parse("2026-12-08T10:00:00Z");
    private static final UUID ANNA = UUID.randomUUID();
    /** Eigene Zahlen - die Probe haengt nicht an der Vorgabe. */
    private static final Berufsstufenwerte WERTE = new Berufsstufenwerte(true, List.of(
            new Berufsstufenwerte.Stufe(1, "geselle", 100L, 5),
            new Berufsstufenwerte.Stufe(2, "meister", 300L, 10),
            new Berufsstufenwerte.Stufe(3, "altmeister", 700L, 15)));
    private static final Berufsverzeichnis VERZEICHNIS = Berufsverzeichnis.ausAngaben(List.of(
            new Berufsangabe("bergmann", null), new Berufsangabe("steinmetz", "bergmann"),
            new Berufsangabe("fischer", null)));
    private static final Set<String> BERGMANN = Set.of("bergmann");

    private final SpeicherBerufsstufen ablage = new SpeicherBerufsstufen();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);

    private Berufsstufenbuch buch(Zug zug) {
        return new Berufsstufenbuch(ablage, kasse, zug, () -> WERTE, () -> T0);
    }

    private Berufsstufenbuch buch() {
        return buch(new Speicherzug());
    }

    private long ausgaben() {
        return kasse.verlauf(ANNA, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.BERUFSSTUFE)
                .mapToLong(Buchung::betragsgroesse).sum();
    }

    private long anzahl() {
        return kasse.verlauf(ANNA, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.BERUFSSTUFE).count();
    }

    @Test
    @DisplayName("Kauf genau einmal: Doppel-Bestaetigen mit demselben Angebot bucht nur einmal")
    void kaufGenauEinmal() {
        kasse.gutschreiben(ANNA, 1_000L, Buchungsgrund.TAGESBONUS);
        Berufsstufenbuch b = buch();
        Berufsstufenbuch.Angebot a = b.biete(ANNA, "bergmann", BERGMANN, VERZEICHNIS);
        assertEquals(Berufsstufenbuch.Bescheid.GUT, a.bescheid());
        assertEquals(100L, a.preis());
        assertEquals(Berufsstufenbuch.Bescheid.GUT,
                b.kaufe(ANNA, "bergmann", BERGMANN, VERZEICHNIS, a).bescheid());
        // Dasselbe (alte) Angebot noch einmal: Stufe ist jetzt 1, das Angebot nannte 0.
        assertEquals(Berufsstufenbuch.Bescheid.NEUES_ANGEBOT,
                b.kaufe(ANNA, "bergmann", BERGMANN, VERZEICHNIS, a).bescheid());
        // Ohne gemerktes Angebot (verbraucht): ebenfalls kein Kauf.
        assertEquals(Berufsstufenbuch.Bescheid.NEUES_ANGEBOT,
                b.kaufe(ANNA, "bergmann", BERGMANN, VERZEICHNIS, null).bescheid());
        assertEquals(Map.of("bergmann", 1), ablage.stufen(ANNA));
        assertEquals(1L, anzahl());
        assertEquals(900L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Der Riegel in der Ablage: eine veraltete Stufe hebt nicht und bucht nicht")
    void riegelInDerAblage() {
        kasse.gutschreiben(ANNA, 1_000L, Buchungsgrund.TAGESBONUS);
        Berufsstufenbuch b = buch();
        Berufsstufenbuch.Angebot a = b.biete(ANNA, "bergmann", BERGMANN, VERZEICHNIS);
        // Ein zweiter Weg hebt die Stufe zwischen Angebot und Kauf - wie ein zweiter Klick.
        Berufsstufenablage schneller = new Berufsstufenablage() {
            private boolean erst = true;

            @Override
            public Map<String, Integer> stufen(UUID spieler) {
                return ablage.stufen(spieler);
            }

            @Override
            public boolean hebe(UUID spieler, String beruf, int bisher, Instant am) {
                if (erst) {
                    erst = false;
                    ablage.hebe(spieler, beruf, bisher, am);
                }
                return ablage.hebe(spieler, beruf, bisher, am);
            }
        };
        Berufsstufenbuch zwei = new Berufsstufenbuch(schneller, kasse, new Speicherzug(),
                () -> WERTE, () -> T0);
        assertEquals(Berufsstufenbuch.Bescheid.VERALTET,
                zwei.kaufe(ANNA, "bergmann", BERGMANN, VERZEICHNIS, a).bescheid());
        assertEquals(0L, anzahl(), "keine Buchung, wenn die Ablage nicht hob");
    }

    @Test
    @DisplayName("Nur der Reihe nach: Geselle, Meister, Altmeister, dann ist Schluss")
    void reihenfolge() {
        kasse.gutschreiben(ANNA, 10_000L, Buchungsgrund.TAGESBONUS);
        Berufsstufenbuch b = buch();
        long[] preise = {100L, 300L, 700L};
        for (int i = 0; i < 3; i++) {
            Berufsstufenbuch.Angebot a = b.biete(ANNA, "bergmann", BERGMANN, VERZEICHNIS);
            assertEquals(i, a.bisher());
            assertEquals(i + 1, a.naechste().nummer());
            assertEquals(preise[i], a.preis());
            assertEquals(Berufsstufenbuch.Bescheid.GUT,
                    b.kaufe(ANNA, "bergmann", BERGMANN, VERZEICHNIS, a).bescheid());
        }
        assertEquals(Berufsstufenbuch.Bescheid.HOECHSTE_STUFE,
                b.biete(ANNA, "bergmann", BERGMANN, VERZEICHNIS).bescheid());
        assertEquals(1_100L, ausgaben());
        assertEquals(8_900L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Steuerschuld sperrt die Berufsstufe - Angebot und Kauf, nichts gebucht [E3]")
    void steuerschuldSperrt() {
        kasse.gutschreiben(ANNA, 10_000L, Buchungsgrund.TAGESBONUS);
        Berufsstufenbuch b = buch();
        Berufsstufenbuch.Angebot gut = b.biete(ANNA, "bergmann", BERGMANN, VERZEICHNIS);
        assertEquals(Berufsstufenbuch.Bescheid.GUT, gut.bescheid());
        b.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Berufsstufenbuch.Bescheid.STEUERSCHULD,
                b.biete(ANNA, "bergmann", BERGMANN, VERZEICHNIS).bescheid());
        assertEquals(Berufsstufenbuch.Bescheid.STEUERSCHULD,
                b.kaufe(ANNA, "bergmann", BERGMANN, VERZEICHNIS, gut).bescheid());
        assertEquals(10_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Zu wenig Geld, nicht gehalten, Spezialisierung, aus: kein Kauf")
    void absagen() {
        kasse.gutschreiben(ANNA, 99L, Buchungsgrund.TAGESBONUS);
        Berufsstufenbuch b = buch();
        Berufsstufenbuch.Angebot a = b.biete(ANNA, "bergmann", BERGMANN, VERZEICHNIS);
        assertEquals(Berufsstufenbuch.Bescheid.ZU_WENIG_GELD, a.bescheid());
        assertEquals(Berufsstufenbuch.Bescheid.ZU_WENIG_GELD,
                b.kaufe(ANNA, "bergmann", BERGMANN, VERZEICHNIS, a).bescheid());
        kasse.gutschreiben(ANNA, 1L, Buchungsgrund.TAGESBONUS);
        assertEquals(Berufsstufenbuch.Bescheid.GUT,
                b.biete(ANNA, "bergmann", BERGMANN, VERZEICHNIS).bescheid(),
                "genau der Preis reicht - die Grenze ist getroffen");
        assertEquals(Berufsstufenbuch.Bescheid.NICHT_GEHALTEN,
                b.biete(ANNA, "fischer", BERGMANN, VERZEICHNIS).bescheid());
        assertEquals(Berufsstufenbuch.Bescheid.KEIN_GRUNDBERUF,
                b.biete(ANNA, "steinmetz", Set.of("bergmann", "steinmetz"), VERZEICHNIS)
                        .bescheid());
        Berufsstufenbuch aus = new Berufsstufenbuch(ablage, kasse, new Speicherzug(),
                () -> new Berufsstufenwerte(false, WERTE.stufen()), () -> T0);
        assertEquals(Berufsstufenbuch.Bescheid.AUS,
                aus.biete(ANNA, "bergmann", BERGMANN, VERZEICHNIS).bescheid());
        assertEquals(0L, anzahl());
    }

    @Test
    @DisplayName("Ungewiss: der Zug wirft beim Festschreiben - Bescheid UNGEWISS, kein Wurf")
    void ungewiss() {
        kasse.gutschreiben(ANNA, 1_000L, Buchungsgrund.TAGESBONUS);
        Zug wackelig = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new IllegalStateException("Netz weg"));
            }
        };
        Berufsstufenbuch b = buch(wackelig);
        Berufsstufenbuch.Angebot a = b.biete(ANNA, "bergmann", BERGMANN, VERZEICHNIS);
        assertEquals(Berufsstufenbuch.Bescheid.UNGEWISS,
                b.kaufe(ANNA, "bergmann", BERGMANN, VERZEICHNIS, a).bescheid());
    }

    @Test
    @DisplayName("Berufswechsel: die Stufe ruht beim Ablegen und gilt bei der Wiederwahl")
    void stufeRuht() {
        ablage.hebe(ANNA, "bergmann", 0, T0);
        ablage.hebe(ANNA, "bergmann", 1, T0);
        Map<String, Integer> stufen = ablage.stufen(ANNA);
        assertEquals(Map.of(), Berufsstufenbuch.zuschlaege(WERTE, stufen, VERZEICHNIS,
                Set.of("fischer")), "abgelegt: kein Zuschlag fuer einen anderen Beruf");
        assertEquals(Map.of("bergmann", 10), Berufsstufenbuch.zuschlaege(WERTE, stufen,
                VERZEICHNIS, BERGMANN), "wiedergewaehlt: die Stufe gilt wieder");
        assertEquals(Map.of("bergmann", 10, "steinmetz", 10), Berufsstufenbuch.zuschlaege(
                WERTE, stufen, VERZEICHNIS, Set.of("bergmann", "steinmetz")),
                "die Spezialisierung erbt die Stufe des Grundberufs");
    }

    @Test
    @DisplayName("Werte: lueckenlos ab 1, Zuschlag steigend; gekuerzte Liste gibt die hoechste")
    void werte() {
        assertThrows(IllegalArgumentException.class, () -> new Berufsstufenwerte(true, List.of(
                new Berufsstufenwerte.Stufe(1, "a", 1L, 5),
                new Berufsstufenwerte.Stufe(3, "c", 1L, 15))));
        assertThrows(IllegalArgumentException.class, () -> new Berufsstufenwerte(true, List.of(
                new Berufsstufenwerte.Stufe(1, "a", 1L, 10),
                new Berufsstufenwerte.Stufe(2, "b", 1L, 5))));
        assertEquals(0, WERTE.lohnProzent(0));
        assertEquals(15, WERTE.lohnProzent(3));
        assertEquals(10, new Berufsstufenwerte(true, WERTE.stufen().subList(0, 2))
                .lohnProzent(3));
    }

    // --- Der Lohnzuschlag an der EINEN Stelle -------------------------------------------

    private static final Verdienstwerte LOEHNE = Verdienstwerte.VORGABE.mitLoehnen(
            Lohntafel.ausLoehnen(List.of(
                    new Lohntafel.Lohn("bergmann", Taetigkeit.ABBAUEN, "diamond_ore", 2_200L),
                    new Lohntafel.Lohn("bergmann", Taetigkeit.ABBAUEN, "stone", 15L))));

    private static long lohn(Verdienstwerte w, String material, int prozent, boolean insel,
                             int schon) {
        return Verdienstregel.pfennige(w, BERGMANN, Taetigkeit.ABBAUEN, material, schon,
                insel, prozent == 0 ? Map.of() : Map.of("bergmann", prozent));
    }

    @Test
    @DisplayName("Lohn +5/10/15 % genau, abgerundet auf ganze Pfennige")
    void lohnGenau() {
        assertEquals(2_200L, lohn(LOEHNE, "diamond_ore", 0, false, 0));
        assertEquals(2_310L, lohn(LOEHNE, "diamond_ore", 5, false, 0));
        assertEquals(2_420L, lohn(LOEHNE, "diamond_ore", 10, false, 0));
        assertEquals(2_530L, lohn(LOEHNE, "diamond_ore", 15, false, 0));
        // 15 * 5 / 100 = 0,75 -> 0; 15 * 15 / 100 = 2,25 -> 2.
        assertEquals(15L, lohn(LOEHNE, "stone", 5, false, 0));
        assertEquals(17L, lohn(LOEHNE, "stone", 15, false, 0));
    }

    @Test
    @DisplayName("Insel und Stufe addieren sich; die Minderung kommt danach")
    void inselUndMinderung() {
        Verdienstwerte insel = LOEHNE.mitInselbonus(Map.of("bergmann", 50));
        assertEquals(3_630L, lohn(insel, "diamond_ore", 15, true, 0),
                "2200 * (100 + 50 + 15) / 100");
        assertEquals(2_530L, lohn(insel, "diamond_ore", 15, false, 0),
                "auf dem Festland nur die Stufe");
        long voll = lohn(LOEHNE, "diamond_ore", 10, false, 0);
        int spaet = 10_000;
        long gemindert = lohn(LOEHNE, "diamond_ore", 10, false, spaet);
        assertEquals(voll * Verdienstregel.anteilProzent(LOEHNE, spaet) / 100L, gemindert);
    }

    @Test
    @DisplayName("Ohne Stufen-Map gilt die alte Rechnung; null wird abgewiesen")
    void ohneStufen() {
        assertEquals(Verdienstregel.pfennige(LOEHNE, BERGMANN, Taetigkeit.ABBAUEN,
                        "diamond_ore", 0, false),
                lohn(LOEHNE, "diamond_ore", 0, false, 0));
        assertThrows(IllegalArgumentException.class, () -> Verdienstregel.pfennige(LOEHNE,
                BERGMANN, Taetigkeit.ABBAUEN, "stone", 0, false, null));
    }
}
