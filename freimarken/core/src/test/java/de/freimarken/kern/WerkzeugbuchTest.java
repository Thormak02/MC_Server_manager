package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Spezialwerkzeuge [08.12.2026, E3, J5a]: Kauf, Ersatz, Reparatur, Bindung, Marke. */
class WerkzeugbuchTest {

    private static final Instant T0 = Instant.parse("2026-12-08T10:00:00Z");
    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID BERT = UUID.randomUUID();
    /** Eigene Zahlen - die Probe haengt nicht an der Vorgabe. */
    private static final Werkzeugwerte WERTE = new Werkzeugwerte(true, 30, Map.of(
            Werkzeugart.WUENSCHELRUTE, new Werkzeugwerte.Art("stick", 1_001L, 50, 1, 7L),
            Werkzeugart.LATERNE, new Werkzeugwerte.Art("lantern", 400L, 90, 2, 3L)));

    private final SpeicherWerkzeuge ablage = new SpeicherWerkzeuge();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);

    private Werkzeugbuch buch(Zug zug) {
        return new Werkzeugbuch(ablage, kasse, zug, () -> WERTE, () -> T0);
    }

    private Werkzeugbuch buch() {
        return buch(new Speicherzug());
    }

    private long anzahl(UUID wer, Buchungsgrund grund) {
        return kasse.verlauf(wer, 100).stream().filter(b -> b.grund() == grund).count();
    }

    private Werkzeugbuch.Angebot kaufe(Werkzeugbuch b, UUID wer, Werkzeugart art) {
        Werkzeugbuch.Angebot a = b.biete(Werkzeugbuch.Tat.KAUF, wer, art);
        return b.bezahle(wer, Werkzeugbuch.Tat.KAUF, art, a);
    }

    @Test
    @DisplayName("Kauf genau einmal je Art: Doppel-Bestaetigen bucht einmal, zweiter Kauf abgewiesen")
    void kaufGenauEinmal() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch b = buch();
        Werkzeugbuch.Angebot a = b.biete(Werkzeugbuch.Tat.KAUF, ANNA, Werkzeugart.WUENSCHELRUTE);
        assertEquals(Werkzeugbuch.Bescheid.GUT, a.bescheid());
        assertEquals(1_001L, a.preis());
        Werkzeugbuch.Angebot gut = b.bezahle(ANNA, Werkzeugbuch.Tat.KAUF,
                Werkzeugart.WUENSCHELRUTE, a);
        assertEquals(Werkzeugbuch.Bescheid.GUT, gut.bescheid());
        assertEquals(1, gut.generation());
        // Dasselbe Angebot noch einmal - wie ein Doppelklick auf Ja.
        assertEquals(Werkzeugbuch.Bescheid.SCHON_GEKAUFT, b.bezahle(ANNA,
                Werkzeugbuch.Tat.KAUF, Werkzeugart.WUENSCHELRUTE, a).bescheid());
        assertEquals(1L, anzahl(ANNA, Buchungsgrund.WERKZEUG_KAUF));
        assertEquals(3_999L, kasse.guthaben(ANNA));
        assertEquals(1, ablage.von(ANNA).size());
        // Eine andere Art geht; eine, die die Datei nicht fuehrt, nicht.
        assertEquals(Werkzeugbuch.Bescheid.GUT, kaufe(b, ANNA, Werkzeugart.LATERNE).bescheid());
        assertEquals(Werkzeugbuch.Bescheid.UNBEKANNTE_ART, b.biete(Werkzeugbuch.Tat.KAUF, ANNA,
                Werkzeugart.SAMMELBEUTEL).bescheid());
    }

    @Test
    @DisplayName("Ohne gemerktes Angebot oder bei anderem Preis: nichts gebucht")
    void ohneAngebotNichts() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch b = buch();
        assertEquals(Werkzeugbuch.Bescheid.NEUES_ANGEBOT, b.bezahle(ANNA, Werkzeugbuch.Tat.KAUF,
                Werkzeugart.LATERNE, null).bescheid());
        Werkzeugbuch.Angebot billig = new Werkzeugbuch.Angebot(Werkzeugbuch.Bescheid.GUT,
                Werkzeugbuch.Tat.KAUF, Werkzeugart.LATERNE, 0L, 0, 0, 1L);
        assertEquals(Werkzeugbuch.Bescheid.NEUES_ANGEBOT, b.bezahle(ANNA, Werkzeugbuch.Tat.KAUF,
                Werkzeugart.LATERNE, billig).bescheid());
        assertEquals(0L, anzahl(ANNA, Buchungsgrund.WERKZEUG_KAUF));
        assertEquals(5_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Steuerschuld sperrt den Werkzeugkauf - kein Stueck, nichts gebucht [E3]")
    void steuerschuldSperrt() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch b = buch();
        b.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Werkzeugbuch.Bescheid.STEUERSCHULD, kaufe(b, ANNA, Werkzeugart.LATERNE)
                .bescheid());
        assertEquals(0, ablage.von(ANNA).size());
        assertEquals(5_000L, kasse.guthaben(ANNA));
        b.gibSteuersperre(Steuersperre.NIE);
        assertEquals(Werkzeugbuch.Bescheid.GUT, kaufe(b, ANNA, Werkzeugart.LATERNE).bescheid());
    }

    @Test
    @DisplayName("Zu wenig Geld: kein Stueck; genau der Preis reicht")
    void zuWenig() {
        kasse.gutschreiben(ANNA, 399L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch b = buch();
        assertEquals(Werkzeugbuch.Bescheid.ZU_WENIG_GELD, kaufe(b, ANNA, Werkzeugart.LATERNE)
                .bescheid());
        assertEquals(0, ablage.von(ANNA).size());
        kasse.gutschreiben(ANNA, 1L, Buchungsgrund.TAGESBONUS);
        assertEquals(Werkzeugbuch.Bescheid.GUT, kaufe(b, ANNA, Werkzeugart.LATERNE).bescheid());
    }

    @Test
    @DisplayName("Ersatz: 30 % aufgerundet, Generation hoch, altes Stueck erloschen, Abnutzung bleibt")
    void ersatz() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch b = buch();
        assertEquals(Werkzeugbuch.Bescheid.NICHT_GEKAUFT, b.biete(Werkzeugbuch.Tat.ERSATZ, ANNA,
                Werkzeugart.WUENSCHELRUTE).bescheid());
        Werkzeugbuch.Angebot erst = kaufe(b, ANNA, Werkzeugart.WUENSCHELRUTE);
        Werkzeugbuch.Marke alt = erst.marke();
        ablage.nutze(alt.nummer(), ANNA, 1, 5, 50, T0);
        assertEquals(Werkzeugbuch.Gueltigkeit.GUELTIG, b.pruefe(ANNA, alt));
        Werkzeugbuch.Angebot a = b.biete(Werkzeugbuch.Tat.ERSATZ, ANNA,
                Werkzeugart.WUENSCHELRUTE);
        assertEquals(301L, a.preis(), "1001 x 30 % = 300,3 - aufgerundet");
        Werkzeugbuch.Angebot neu = b.bezahle(ANNA, Werkzeugbuch.Tat.ERSATZ,
                Werkzeugart.WUENSCHELRUTE, a);
        assertEquals(Werkzeugbuch.Bescheid.GUT, neu.bescheid());
        assertEquals(2, neu.generation());
        assertEquals(alt.nummer(), neu.nummer());
        assertEquals(Werkzeugbuch.Gueltigkeit.ERLOSCHEN, b.pruefe(ANNA, alt));
        assertEquals(Werkzeugbuch.Gueltigkeit.ERLOSCHEN, b.pruefe(BERT, alt),
                "erloschen fuer jeden, der es haelt");
        assertEquals(Werkzeugbuch.Gueltigkeit.GUELTIG, b.pruefe(ANNA, neu.marke()));
        assertEquals(5, ablage.nummer(alt.nummer()).orElseThrow().abnutzung());
        // Doppel-Bestaetigen des Ersatzes: die Generation ist jetzt eine andere.
        assertEquals(Werkzeugbuch.Bescheid.NEUES_ANGEBOT, b.bezahle(ANNA,
                Werkzeugbuch.Tat.ERSATZ, Werkzeugart.WUENSCHELRUTE, a).bescheid());
        assertEquals(1L, anzahl(ANNA, Buchungsgrund.WERKZEUG_ERSATZ));
    }

    @Test
    @DisplayName("Reparatur: Abnutzung x Preis je Punkt, bucht schmied_reparatur einmal, dann unbeschaedigt")
    void reparatur() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch b = buch();
        Werkzeugbuch.Angebot erst = kaufe(b, ANNA, Werkzeugart.WUENSCHELRUTE);
        assertEquals(Werkzeugbuch.Bescheid.UNBESCHAEDIGT, b.biete(Werkzeugbuch.Tat.REPARATUR,
                ANNA, Werkzeugart.WUENSCHELRUTE).bescheid());
        ablage.nutze(erst.nummer(), ANNA, 1, 9, 50, T0);
        Werkzeugbuch.Angebot a = b.biete(Werkzeugbuch.Tat.REPARATUR, ANNA,
                Werkzeugart.WUENSCHELRUTE);
        assertEquals(63L, a.preis());
        assertEquals(Werkzeugbuch.Bescheid.GUT, b.bezahle(ANNA, Werkzeugbuch.Tat.REPARATUR,
                Werkzeugart.WUENSCHELRUTE, a).bescheid());
        assertEquals(0, ablage.nummer(erst.nummer()).orElseThrow().abnutzung());
        assertEquals(Werkzeugbuch.Bescheid.UNBESCHAEDIGT, b.bezahle(ANNA,
                Werkzeugbuch.Tat.REPARATUR, Werkzeugart.WUENSCHELRUTE, a).bescheid());
        assertEquals(1L, anzahl(ANNA, Buchungsgrund.SCHMIED_REPARATUR));
        assertEquals(5_000L - 1_001L - 63L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Bindung an den Kaeufer: fremd gilt nicht, Bert repariert Annas Stueck nicht")
    void bindung() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        kasse.gutschreiben(BERT, 5_000L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch b = buch();
        Werkzeugbuch.Angebot annas = kaufe(b, ANNA, Werkzeugart.LATERNE);
        ablage.nutze(annas.nummer(), ANNA, 1, 4, 90, T0);
        assertEquals(Werkzeugbuch.Gueltigkeit.FREMD, b.pruefe(BERT, annas.marke()));
        assertEquals(Werkzeugbuch.Bescheid.NICHT_GEKAUFT, b.biete(Werkzeugbuch.Tat.REPARATUR,
                BERT, Werkzeugart.LATERNE).bescheid(), "Bert hat keine Laterne");
        assertEquals(false, ablage.repariere(annas.nummer(), BERT, 4, T0),
                "die Ablage nennt den Besitzer in der Bedingung");
        assertEquals(4, ablage.nummer(annas.nummer()).orElseThrow().abnutzung());
    }

    @Test
    @DisplayName("Unbekannt entfernt nie: keine Zeile, falsche Art, zu hohe Generation")
    void unbekannt() {
        Werkzeugablage.Stueck zeile = new Werkzeugablage.Stueck(7L, ANNA,
                Werkzeugart.LATERNE, 2, 0);
        assertEquals(Werkzeugbuch.Gueltigkeit.UNBEKANNT, Werkzeugbuch.gueltigkeit(null, ANNA,
                new Werkzeugbuch.Marke(Werkzeugart.LATERNE, 7L, 1)));
        assertEquals(Werkzeugbuch.Gueltigkeit.UNBEKANNT, Werkzeugbuch.gueltigkeit(zeile, ANNA,
                new Werkzeugbuch.Marke(Werkzeugart.WUENSCHELRUTE, 7L, 1)));
        assertEquals(Werkzeugbuch.Gueltigkeit.UNBEKANNT, Werkzeugbuch.gueltigkeit(zeile, ANNA,
                new Werkzeugbuch.Marke(Werkzeugart.LATERNE, 7L, 3)));
        assertEquals(Werkzeugbuch.Gueltigkeit.ERLOSCHEN, Werkzeugbuch.gueltigkeit(zeile, ANNA,
                new Werkzeugbuch.Marke(Werkzeugart.LATERNE, 7L, 1)));
        assertEquals(Werkzeugbuch.Gueltigkeit.GUELTIG, Werkzeugbuch.gueltigkeit(zeile, ANNA,
                new Werkzeugbuch.Marke(Werkzeugart.LATERNE, 7L, 2)));
        assertEquals(Werkzeugbuch.Gueltigkeit.UNBEKANNT, buch().pruefe(ANNA,
                new Werkzeugbuch.Marke(Werkzeugart.LATERNE, 99L, 1)), "Betrieb ohne Zeile");
    }

    @Test
    @DisplayName("Ungewiss ohne Buchung: Ablage unveraendert -> VERALTET, nichts abgebucht")
    void ungewiss() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        Zug reisst = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                throw new Zug.Ungewiss(new IllegalStateException("Probe"));
            }
        };
        Werkzeugbuch b = buch(reisst);
        Werkzeugbuch.Angebot a = b.biete(Werkzeugbuch.Tat.KAUF, ANNA, Werkzeugart.LATERNE);
        assertEquals(Werkzeugbuch.Bescheid.VERALTET, b.bezahle(ANNA, Werkzeugbuch.Tat.KAUF,
                Werkzeugart.LATERNE, a).bescheid());
        assertEquals(5_000L, kasse.guthaben(ANNA));
        assertEquals(0, ablage.von(ANNA).size());
    }

    /** Ein Zug, der festschreibt und DANACH ungewiss meldet - die Antwort ging verloren. */
    private static final Zug ANGEKOMMEN = new Zug() {
        @Override
        public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
            tat.get();
            throw new Zug.Ungewiss(new IllegalStateException("Antwort verloren"));
        }
    };

    @Test
    @DisplayName("Ungewiss, aber angekommen: Kauf liefert Generation 1 genau einmal, einmal abgebucht")
    void ungewissAngekommenKauf() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch b = buch(ANGEKOMMEN);
        Werkzeugbuch.Angebot a = b.biete(Werkzeugbuch.Tat.KAUF, ANNA, Werkzeugart.LATERNE);
        Werkzeugbuch.Angebot e = b.bezahle(ANNA, Werkzeugbuch.Tat.KAUF, Werkzeugart.LATERNE, a);
        assertEquals(Werkzeugbuch.Bescheid.GUT, e.bescheid());
        assertEquals(1, e.generation());
        assertEquals(ablage.von(ANNA).get(0).nummer(), e.nummer());
        // Dasselbe Angebot noch einmal: kein zweites Stueck, keine zweite Buchung.
        assertEquals(Werkzeugbuch.Bescheid.SCHON_GEKAUFT, b.bezahle(ANNA,
                Werkzeugbuch.Tat.KAUF, Werkzeugart.LATERNE, a).bescheid());
        assertEquals(1L, anzahl(ANNA, Buchungsgrund.WERKZEUG_KAUF));
        assertEquals(4_600L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Ungewiss, aber angekommen: Ersatz liefert die NEUE Generation genau einmal")
    void ungewissAngekommenErsatz() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch.Angebot erst = kaufe(buch(), ANNA, Werkzeugart.LATERNE);
        Werkzeugbuch b = buch(ANGEKOMMEN);
        Werkzeugbuch.Angebot a = b.biete(Werkzeugbuch.Tat.ERSATZ, ANNA, Werkzeugart.LATERNE);
        Werkzeugbuch.Angebot e = b.bezahle(ANNA, Werkzeugbuch.Tat.ERSATZ, Werkzeugart.LATERNE,
                a);
        assertEquals(Werkzeugbuch.Bescheid.GUT, e.bescheid());
        assertEquals(2, e.generation());
        assertEquals(erst.nummer(), e.nummer());
        assertEquals(Werkzeugbuch.Bescheid.NEUES_ANGEBOT, b.bezahle(ANNA,
                Werkzeugbuch.Tat.ERSATZ, Werkzeugart.LATERNE, a).bescheid());
        assertEquals(1L, anzahl(ANNA, Buchungsgrund.WERKZEUG_ERSATZ));
    }

    @Test
    @DisplayName("Ungewiss und die Ablage antwortet auch nicht: UNGEWISS (Sperre beim Schmied)")
    void ungewissNachlesenScheitert() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        boolean[] kaputt = {false};
        Werkzeugablage wackelt = new Werkzeugablage() {
            @Override
            public java.util.List<Stueck> von(UUID besitzer) {
                if (kaputt[0]) {
                    throw new IllegalStateException("Netz");
                }
                return ablage.von(besitzer);
            }

            @Override
            public java.util.Optional<Stueck> nummer(long nummer) {
                return ablage.nummer(nummer);
            }

            @Override
            public long lege(UUID besitzer, Werkzeugart art, Instant am) {
                kaputt[0] = true;
                return ablage.lege(besitzer, art, am);
            }

            @Override
            public boolean ersetze(long nummer, UUID besitzer, int bisher, Instant am) {
                return ablage.ersetze(nummer, besitzer, bisher, am);
            }

            @Override
            public boolean repariere(long nummer, UUID besitzer, int bisher, Instant am) {
                return ablage.repariere(nummer, besitzer, bisher, am);
            }

            @Override
            public boolean nutze(long nummer, UUID besitzer, int generation, int punkte,
                                 int hoechst, Instant am) {
                return ablage.nutze(nummer, besitzer, generation, punkte, hoechst, am);
            }
        };
        Werkzeugbuch b = new Werkzeugbuch(wackelt, kasse, ANGEKOMMEN, () -> WERTE, () -> T0);
        Werkzeugbuch.Angebot a = b.biete(Werkzeugbuch.Tat.KAUF, ANNA, Werkzeugart.LATERNE);
        assertEquals(Werkzeugbuch.Bescheid.UNGEWISS, b.bezahle(ANNA, Werkzeugbuch.Tat.KAUF,
                Werkzeugart.LATERNE, a).bescheid());
    }

    @Test
    @DisplayName("Nutzen: nur gueltig und eigen; Abnutzung je Nutzung x mal; stumpf tut nichts")
    void nutzen() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch b = buch();
        Werkzeugbuch.Marke m = kaufe(b, ANNA, Werkzeugart.LATERNE).marke();
        assertEquals(Werkzeugbuch.Nutzung.UNGUELTIG, b.nutze(BERT, m, 1), "fremd");
        assertEquals(0, ablage.nummer(m.nummer()).orElseThrow().abnutzung());
        assertEquals(Werkzeugbuch.Nutzung.GENUTZT, b.nutze(ANNA, m, 1));
        assertEquals(2, ablage.nummer(m.nummer()).orElseThrow().abnutzung(), "2 je Nutzung");
        assertEquals(Werkzeugbuch.Nutzung.GENUTZT, b.nutze(ANNA, m, 5));
        assertEquals(12, ablage.nummer(m.nummer()).orElseThrow().abnutzung(), "5 x 2");
        // Bis zur Grenze 90: die letzte Nutzung wirkt noch, danach stumpf.
        ablage.nutze(m.nummer(), ANNA, 1, 77, 90, T0);
        assertEquals(Werkzeugbuch.Nutzung.GENUTZT, b.nutze(ANNA, m, 1));
        assertEquals(90, ablage.nummer(m.nummer()).orElseThrow().abnutzung());
        assertEquals(Werkzeugbuch.Nutzung.STUMPF, b.nutze(ANNA, m, 1));
        // Ersetzt: das alte Stueck tut nichts mehr, auch nicht fuer den Besitzer.
        Werkzeugbuch.Angebot e = b.biete(Werkzeugbuch.Tat.ERSATZ, ANNA, Werkzeugart.LATERNE);
        b.bezahle(ANNA, Werkzeugbuch.Tat.ERSATZ, Werkzeugart.LATERNE, e);
        assertEquals(Werkzeugbuch.Nutzung.UNGUELTIG, b.nutze(ANNA, m, 1), "erloschen");
    }

    @Test
    @DisplayName("Marke: lesen und schreiben; Vorzeichen, Fremdzeichen und 0 sind keine")
    void marke() {
        Werkzeugbuch.Marke m = new Werkzeugbuch.Marke(Werkzeugart.SAMMELBEUTEL, 12L, 3);
        assertEquals("sammelbeutel:12:3", m.text());
        assertEquals(m, Werkzeugbuch.Marke.lies("sammelbeutel:12:3"));
        assertNull(Werkzeugbuch.Marke.lies("sammelbeutel:-12:3"));
        assertNull(Werkzeugbuch.Marke.lies("sammelbeutel:+12:3"));
        assertNull(Werkzeugbuch.Marke.lies("sammelbeutel:12:0"));
        assertNull(Werkzeugbuch.Marke.lies("sammelbeutel:0:1"));
        assertNull(Werkzeugbuch.Marke.lies("schwert:12:3"));
        assertNull(Werkzeugbuch.Marke.lies("sammelbeutel:12"));
        assertNull(Werkzeugbuch.Marke.lies("sammelbeutel:12:3:4"));
        assertNull(Werkzeugbuch.Marke.lies(null));
    }

    // --- Team-Weg [08.12.2026, F5] --------------------------------------------------------

    @Test
    @DisplayName("Team gibt ohne Geld: Generation 1, keine Buchung; zweites Geben abgewiesen")
    void teamGeben() {
        Werkzeugbuch b = buch();
        Werkzeugbuch.Angebot a = b.teamGib(ANNA, Werkzeugbuch.Tat.KAUF, Werkzeugart.LATERNE);
        assertEquals(Werkzeugbuch.Bescheid.GUT, a.bescheid());
        assertEquals(1, a.generation());
        assertEquals(0L, a.preis());
        assertEquals(0, kasse.verlauf(ANNA, 100).size(), "nichts gebucht");
        assertEquals(Werkzeugbuch.Gueltigkeit.GUELTIG, b.pruefe(ANNA, a.marke()));
        assertEquals(Werkzeugbuch.Bescheid.SCHON_GEKAUFT, b.teamGib(ANNA, Werkzeugbuch.Tat.KAUF,
                Werkzeugart.LATERNE).bescheid());
        assertEquals(1, ablage.von(ANNA).size());
        assertEquals(Werkzeugbuch.Bescheid.NICHT_GEKAUFT, b.teamGib(BERT,
                Werkzeugbuch.Tat.ERSATZ, Werkzeugart.LATERNE).bescheid());
        assertEquals(Werkzeugbuch.Bescheid.UNBEKANNTE_ART, b.teamGib(ANNA,
                Werkzeugbuch.Tat.KAUF, Werkzeugart.SAMMELBEUTEL).bescheid());
    }

    @Test
    @DisplayName("Team ersetzt: Generation +1, das gelesene alte Stueck ist SOFORT erloschen (Speicher geleert)")
    void teamErsetzen() {
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        Werkzeugbuch b = buch();
        Werkzeugbuch.Marke alt = kaufe(b, ANNA, Werkzeugart.LATERNE).marke();
        // Gelesen und im Zwischenspeicher (30 s) - erst leeren() macht den Ersatz sichtbar.
        assertEquals(Werkzeugbuch.Gueltigkeit.GUELTIG, b.pruefe(ANNA, alt));
        Werkzeugbuch.Angebot neu = b.teamGib(ANNA, Werkzeugbuch.Tat.ERSATZ, Werkzeugart.LATERNE);
        assertEquals(Werkzeugbuch.Bescheid.GUT, neu.bescheid());
        assertEquals(2, neu.generation());
        assertEquals(alt.nummer(), neu.nummer());
        assertEquals(Werkzeugbuch.Gueltigkeit.ERLOSCHEN, b.pruefe(ANNA, alt));
        assertEquals(Werkzeugbuch.Gueltigkeit.GUELTIG, b.pruefe(ANNA, neu.marke()));
        assertEquals(0L, anzahl(ANNA, Buchungsgrund.WERKZEUG_ERSATZ), "ohne Geld");
        assertEquals(4_600L, kasse.guthaben(ANNA), "nur der Kauf");
    }

    @Test
    @DisplayName("Team-Weg: ausgeschaltet -> AUS, Reparatur gibt es dort nicht")
    void teamGrenzen() {
        Werkzeugbuch aus = new Werkzeugbuch(ablage, kasse, new Speicherzug(),
                () -> new Werkzeugwerte(false, 30, WERTE.arten()), () -> T0);
        assertEquals(Werkzeugbuch.Bescheid.AUS, aus.teamGib(ANNA, Werkzeugbuch.Tat.KAUF,
                Werkzeugart.LATERNE).bescheid());
        assertEquals(0, ablage.von(ANNA).size());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> buch().teamGib(ANNA, Werkzeugbuch.Tat.REPARATUR, Werkzeugart.LATERNE));
    }
}
