package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * nur-mitglied beim KAUF [09.12.2026, C12]: ohne Stufe abgewiesen (NUR_MITGLIED), nichts
 * gegriffen, nichts gebucht - dieselbe Frage wie beim Anlegen; die Tafel zeigt den Posten
 * ohne Stufe nicht anlegbar.
 */
@DisplayName("nur-mitglied beim Kauf (Bahn C)")
class MitgliedKaufBahnCTest {

    private static final UUID ANNA = UUID.nameUUIDFromBytes(
            "anna".getBytes(StandardCharsets.UTF_8));
    private static final Optional<Parzelle> KEINE = Optional.empty();
    private static final String NUR = "namensfarbe-mitglied";

    private static final Kosmetikposten NUR_MITGLIED = new Kosmetikposten(
            NUR, Kosmetikart.NAMENSFARBE, 3L, Map.of(),
            new Kosmetikposten.Namensfarbe("light_purple"), false, java.util.Set.of(), true);

    private static Kosmetikwerte werte() {
        List<Kosmetikposten> liste = new java.util.ArrayList<>(
                Kosmetikwerte.VORGABE.posten());
        liste.add(NUR_MITGLIED);
        return Kosmetikwerte.VORGABE.mitPosten(liste);
    }

    /** Eine Kasse, in der Anna 1000 Goldmark hat (gutgeschrieben, kein Startguthaben). */
    private static Kassenattrappe kasse() {
        Kassenattrappe kasse = new Kassenattrappe(0L);
        kasse.gutschreiben(ANNA, 1_000L, Buchungsgrund.TAGESBONUS);
        return kasse;
    }

    @Test
    @DisplayName("31qu-06 Abzeichen: nur mit Stufe, Text und an - aus, ohne Stufe oder leer"
            + " keins")
    void abzeichenNurMitStufeUndAn() {
        Optional<Mitgliedswerte.Stufe> stifter = Optional.of(new Mitgliedswerte.Stufe(
                "stifter", List.of(), "<gold>Stifter</gold>"));
        assertEquals(Optional.of("<gold>Stifter</gold>"), Namensbild.abzeichen(stifter, true));
        assertTrue(Namensbild.abzeichen(stifter, false).isEmpty(), "aus");
        assertTrue(Namensbild.abzeichen(Optional.empty(), true).isEmpty(), "abgelaufen");
        assertTrue(Namensbild.abzeichen(Optional.of(new Mitgliedswerte.Stufe("foerderer",
                List.of(), "")), true).isEmpty(), "Stufe ohne Abzeichen");
    }

    /** Ein Haus mit reichlich Goldmark - kein Geld, kein Besitz, keine Sperre im Weg. */
    private static Kosmetikhaus haus(Kosmetikattrappe ablage, Kassenattrappe kasse) {
        Goldkasse gold = new Goldkasse(kasse);
        Muenzwerte muenz = new Muenzwerte(true, Muenzwerte.VORGABE_KATALOG, werte());
        Muenzhaus muenzhaus = new Muenzhaus(gold,
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMuenzhaus(muenz)),
                (wer, gebraucht) -> Map.of(), new Speicherzug());
        return new Kosmetikhaus(muenzhaus, ablage, Kosmetikwandel.NICHTS,
                () -> Instant.parse("2026-12-09T12:00:00Z"), () -> true);
    }

    @Test
    @DisplayName("31qu-01 Kauf ohne Stufe: Rueckfrage und Kauf NUR_MITGLIED, nichts gegriffen,"
            + " nichts gebucht; mit Stufe gekauft")
    void kaufOhneStufeAbgewiesen() {
        Kosmetikattrappe ablage = new Kosmetikattrappe();
        Kassenattrappe kasse = kasse();
        Kosmetikhaus haus = haus(ablage, kasse);
        boolean[] mitglied = {false};
        haus.gibMitgliedschaft(wer -> mitglied[0]);
        int vorher = ablage.schreibzugriffe().size();
        assertEquals(Kosmetikhaus.Bescheid.NUR_MITGLIED,
                haus.pruefe(ANNA, NUR, KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.NUR_MITGLIED,
                haus.kaufe(ANNA, NUR, KEINE).bescheid());
        assertEquals(vorher, ablage.schreibzugriffe().size(), "nichts gegriffen");
        assertEquals(1_000L, kasse.guthaben(ANNA), "nichts gebucht");
        assertTrue(ablage.echte().besitz(ANNA).isEmpty(), "kein Besitz");
        // Ein Posten fuer jeden fragt die Stufe nie.
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                haus.kaufe(ANNA, "titel-wanderer", KEINE).bescheid());
        mitglied[0] = true;
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT, haus.kaufe(ANNA, NUR, KEINE).bescheid());
        assertEquals(1_000L - 3L - werte().posten("titel-wanderer").orElseThrow().preis(),
                kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31qu-02 Tafel: ein gekaufter nur-mitglied-Posten ist ohne Stufe nicht"
            + " anlegbar (grau), mit Stufe anlegbar")
    void tafelGrauOhneStufe() {
        Kosmetikattrappe ablage = new Kosmetikattrappe();
        Kosmetikhaus haus = haus(ablage, kasse());
        boolean[] mitglied = {false};
        haus.gibMitgliedschaft(wer -> mitglied[0]);
        assertTrue(ablage.echte().erwirb(new Kosmetikstueck(ANNA, Kosmetikart.NAMENSFARBE,
                NUR, ANNA, 3L, Instant.parse("2026-12-01T12:00:00Z"))));
        Kosmetikhaus.Zeile ohne = zeile(haus);
        assertTrue(ohne.besessen());
        assertFalse(ohne.anlegbar(), "ohne Stufe grau");
        mitglied[0] = true;
        assertTrue(zeile(haus).anlegbar(), "mit Stufe anlegbar");
    }

    private static Kosmetikhaus.Zeile zeile(Kosmetikhaus haus) {
        return haus.tafel(ANNA, KEINE).orElseThrow().zeilen().stream()
                .filter(z -> z.posten().schluessel().equals(NUR)).findFirst().orElseThrow();
    }
}
