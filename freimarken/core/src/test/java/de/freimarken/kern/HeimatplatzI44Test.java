package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Weitere Heimatpunkte aus dem Muenzhaus [12.12.2026, I44]: die Kosmetikart heimatplatz
 * wirkt durch BESITZ und hebt die Heimatplaetze UEBER die Grenze der Rangstufe.
 */
class HeimatplatzI44Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000044a1");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-0000000044b2");
    private static final Instant T0 = Instant.parse("2026-12-12T10:00:00Z");

    // --- Heimatbuch: die Zusatzplaetze -----------------------------------------------------

    private final Heimatwerte werte = new Heimatwerte(1, 100L, 2, 700L, 1);
    private final SpeicherHeimat heimablage = new SpeicherHeimat();
    private final Heimatbuch buch = new Heimatbuch(heimablage, () -> werte,
            new SpeicherKasse(1_000L), new Speicherzug(),
            Warpverzeichnis.ausWelten(List.of("altfurt")));

    @Test
    @DisplayName("44i-1 Zusatzplaetze zaehlen UEBER der Grenze, nur beim Heimatpunkt")
    void zusatzUeberDerGrenze() {
        assertEquals(1, buch.plaetze(ANNA, Heimatwerte.Art.HEIM, 2), "ab Werk keine");
        buch.gibZusatzplaetze(wer -> wer.equals(ANNA) ? 2 : 0);
        assertEquals(3, buch.plaetze(ANNA, Heimatwerte.Art.HEIM, 2));
        assertEquals(3, buch.plaetze(ANNA, Heimatwerte.Art.HEIM, 1), "Grenze kuerzt sie nicht");
        assertEquals(1, buch.plaetze(BERT, Heimatwerte.Art.HEIM, 2), "nur der Besitzer");
        assertEquals(0, buch.plaetze(ANNA, Heimatwerte.Art.WARP, 1), "kein Warpplatz");
        // Kein Kauf noetig: der dritte Punkt ist aktiv, der vierte hat keinen Platz.
        for (int i = 0; i < 3; i++) {
            assertEquals(Heimatbuch.Setzbescheid.GESETZT, buch.setze(ANNA,
                    Heimatwerte.Art.HEIM, "p" + i, "altfurt", 1, 2, 3, 0f, 0f,
                    T0.plusSeconds(i), 1));
        }
        assertEquals(Heimatbuch.Setzbescheid.KEIN_PLATZ, buch.setze(ANNA,
                Heimatwerte.Art.HEIM, "p3", "altfurt", 1, 2, 3, 0f, 0f,
                T0.plusSeconds(9), 1));
        // Faellt der Besitz weg, ruhen die zuletzt gesetzten - geloescht wird nichts.
        buch.gibZusatzplaetze(wer -> 0);
        assertTrue(buch.aktiv(ANNA, Heimatwerte.Art.HEIM, 0, 1));
        assertFalse(buch.aktiv(ANNA, Heimatwerte.Art.HEIM, 1, 1));
        assertEquals(3, buch.punkte(ANNA, Heimatwerte.Art.HEIM).size());
    }

    @Test
    @DisplayName("44i-2 Eine negative Zahl der Quelle nimmt keinen Platz weg")
    void negativNimmtNichts() {
        buch.gibZusatzplaetze(wer -> -5);
        assertEquals(1, buch.plaetze(ANNA, Heimatwerte.Art.HEIM, 2));
    }

    // --- Kosmetikhaus: der Besitz zaehlt ---------------------------------------------------

    private static final List<Kosmetikposten> POSTEN = List.of(
            new Kosmetikposten("heimatplatz-eins", Kosmetikart.HEIMATPLATZ, 5L, Map.of(),
                    new Kosmetikposten.Heimatplatz()),
            new Kosmetikposten("heimatplatz-zwei", Kosmetikart.HEIMATPLATZ, 8L, Map.of(),
                    new Kosmetikposten.Heimatplatz()),
            new Kosmetikposten("titel-wanderer", Kosmetikart.TITEL, 2L, Map.of(),
                    new Kosmetikposten.Titel()));

    private static Kosmetikhaus haus(Kosmetikablage ablage, List<Kosmetikposten> posten) {
        Muenzwerte muenz = new Muenzwerte(true, Muenzwerte.VORGABE_KATALOG,
                Kosmetikwerte.VORGABE.mitPosten(posten));
        Muenzhaus muenzhaus = new Muenzhaus(new Goldkasse(new SpeicherKasse(0L)),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMuenzhaus(muenz)),
                (wer, gebraucht) -> Map.of(), new Speicherzug());
        return new Kosmetikhaus(muenzhaus, ablage, (traeger, art) -> { }, () -> T0,
                () -> true);
    }

    private static void besitzt(Kosmetikablage ablage, UUID wer, Kosmetikart art,
                                String posten) {
        assertTrue(ablage.erwirb(new Kosmetikstueck(wer, art, posten, wer, 1L, T0)),
                "die Vorbereitung");
    }

    @Test
    @DisplayName("44i-3 Gezaehlt wird BESITZ der Art heimatplatz - ohne Anlegen, nur eigene")
    void besitzZaehlt() {
        SpeicherKosmetik ablage = new SpeicherKosmetik();
        Kosmetikhaus haus = haus(ablage, POSTEN);
        assertEquals(0, haus.heimatplaetze(ANNA));
        besitzt(ablage, ANNA, Kosmetikart.HEIMATPLATZ, "heimatplatz-eins");
        besitzt(ablage, ANNA, Kosmetikart.TITEL, "titel-wanderer");
        assertEquals(1, haus.heimatplaetze(ANNA), "ohne Anlegen, der Titel zaehlt nicht");
        besitzt(ablage, ANNA, Kosmetikart.HEIMATPLATZ, "heimatplatz-zwei");
        assertEquals(2, haus.heimatplaetze(ANNA));
        assertEquals(0, haus.heimatplaetze(BERT));
        assertEquals(0, haus.heimatplaetze(null));
    }

    @Test
    @DisplayName("44i-4 Ein gestrichener oder umgewidmeter Posten ruht")
    void gestrichenRuht() {
        SpeicherKosmetik ablage = new SpeicherKosmetik();
        besitzt(ablage, ANNA, Kosmetikart.HEIMATPLATZ, "heimatplatz-eins");
        besitzt(ablage, ANNA, Kosmetikart.HEIMATPLATZ, "heimatplatz-zwei");
        // heimatplatz-zwei fehlt in der Datei, heimatplatz-eins ist jetzt ein Titel.
        Kosmetikhaus haus = haus(ablage, List.of(
                new Kosmetikposten("heimatplatz-eins", Kosmetikart.TITEL, 5L, Map.of(),
                        new Kosmetikposten.Titel())));
        assertEquals(0, haus.heimatplaetze(ANNA));
        assertEquals(2, haus(ablage, POSTEN).heimatplaetze(ANNA), "Gegenprobe");
    }

    @Test
    @DisplayName("44i-5 Eine stoerende Ablage zaehlt null - der Heimweg wirft nicht")
    void stoerungZaehltNull() {
        Kosmetikattrappe ablage = new Kosmetikattrappe();
        besitzt(ablage.echte(), ANNA, Kosmetikart.HEIMATPLATZ, "heimatplatz-eins");
        Kosmetikhaus haus = haus(ablage, POSTEN);
        assertEquals(1, haus.heimatplaetze(ANNA), "Gegenprobe ohne Stoerung");
        ablage.wirft(Kosmetikattrappe.Methode.BESITZ, new IllegalStateException("44i"));
        assertEquals(0, haus.heimatplaetze(ANNA));
    }

    @Test
    @DisplayName("44i-7 Ein nur-mitglied-Posten zaehlt nur mit Stufe - ohne ruht sein Platz")
    void nurMitgliedRuhtOhneStufe() {
        SpeicherKosmetik ablage = new SpeicherKosmetik();
        besitzt(ablage, ANNA, Kosmetikart.HEIMATPLATZ, "heimatplatz-eins");
        besitzt(ablage, ANNA, Kosmetikart.HEIMATPLATZ, "heimatplatz-mitglied");
        Kosmetikhaus haus = haus(ablage, List.of(POSTEN.get(0),
                new Kosmetikposten("heimatplatz-mitglied", Kosmetikart.HEIMATPLATZ, 0L,
                        Map.of(), new Kosmetikposten.Heimatplatz(), false, Set.of(),
                        true)));
        haus.gibMitgliedschaft(wer -> wer.equals(ANNA));
        assertEquals(2, haus.heimatplaetze(ANNA), "mit Stufe zaehlen beide");
        haus.gibMitgliedschaft(wer -> false);
        assertEquals(1, haus.heimatplaetze(ANNA), "ohne Stufe ruht nur der Mitgliedsposten");
        haus.gibMitgliedschaft(wer -> {
            throw new IllegalStateException("44i-7");
        });
        assertEquals(1, haus.heimatplaetze(ANNA), "stoerende Frage = keine Stufe, kein Wurf");
    }

    @Test
    @DisplayName("44i-6 Die Art heimatplatz wirkt durch Besitz, keine andere")
    void nurHeimatplatzWirktDurchBesitz() {
        for (Kosmetikart art : Kosmetikart.values()) {
            assertEquals(art == Kosmetikart.HEIMATPLATZ, art.wirktDurchBesitz(), art.name());
        }
        assertEquals(Optional.of(Kosmetikart.HEIMATPLATZ),
                Kosmetikart.ausSchluessel("heimatplatz"));
    }

    // --- Die Werksposten [I44-Nacharbeit] --------------------------------------------------

    @Test
    @DisplayName("44i-n1 Ab Werk zwei kaeufliche Heimatplaetze; gekauft zaehlen sie")
    void werkspostenZaehlenNachKauf() {
        // Die Namen stehen hier ausgeschrieben, nicht aus der Vorgabe geholt.
        for (String name : List.of("heimatplatz-eins", "heimatplatz-zwei")) {
            Kosmetikposten posten = Kosmetikwerte.VORGABE.posten(name).orElseThrow();
            assertEquals(Kosmetikart.HEIMATPLATZ, posten.art(), name);
            assertFalse(posten.nurBelohnung(), name + " ist kaeuflich");
            assertFalse(posten.nurMitglied(), name + " gilt fuer alle");
            assertTrue(posten.preis() > 0, name + " ist nie gratis");
            assertTrue(Kosmetikwerte.VORGABE.kaeuflicheSchluessel().contains(name), name);
        }
        assertEquals(5L, Kosmetikwerte.VORGABE.posten("heimatplatz-eins").orElseThrow().preis());
        assertEquals(8L, Kosmetikwerte.VORGABE.posten("heimatplatz-zwei").orElseThrow().preis());

        // Gekauft ueber den echten Weg (Goldkasse, Vorgabe des Muenzhauses).
        SpeicherKasse gold = new SpeicherKasse(0L);
        gold.eroeffne(ANNA);
        gold.gutschreiben(ANNA, 20L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        Muenzhaus muenzhaus = new Muenzhaus(new Goldkasse(gold),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMuenzhaus(Muenzwerte.VORGABE)),
                (wer, gebraucht) -> Map.of(), new Speicherzug());
        SpeicherKosmetik ablage = new SpeicherKosmetik();
        Kosmetikhaus haus = new Kosmetikhaus(muenzhaus, ablage, (traeger, art) -> { },
                () -> T0, () -> true);
        assertEquals(0, haus.heimatplaetze(ANNA), "vor dem Kauf");
        Set<Kosmetikhaus.Bescheid> gekauft = Set.of(Kosmetikhaus.Bescheid.GEKAUFT,
                Kosmetikhaus.Bescheid.GEKAUFT_NICHT_ANGELEGT);
        assertTrue(gekauft.contains(haus.kaufe(ANNA, "heimatplatz-eins", Optional.empty())
                .bescheid()));
        assertEquals(1, haus.heimatplaetze(ANNA));
        assertEquals(15L, gold.guthaben(ANNA), "genau einmal 5 Goldmark");
        assertTrue(gekauft.contains(haus.kaufe(ANNA, "heimatplatz-zwei", Optional.empty())
                .bescheid()));
        assertEquals(2, haus.heimatplaetze(ANNA));
        assertEquals(7L, gold.guthaben(ANNA), "genau einmal 8 Goldmark");
        assertEquals(0, haus.heimatplaetze(BERT), "nur der Kaeufer");
    }
}
