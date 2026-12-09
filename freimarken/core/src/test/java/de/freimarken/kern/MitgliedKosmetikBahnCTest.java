package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
 * Mitglieds-Kosmetik im Kern [09.12.2026, C11]: zwei Quellen am Namen (Besitz und Leihe der
 * Stufe; Besitz geht vor), Ablauf -> Leihe ruht, nur-mitglied nur mit Stufe.
 */
@DisplayName("Mitglieds-Kosmetik (Bahn C)")
class MitgliedKosmetikBahnCTest {

    private static final UUID ANNA = UUID.nameUUIDFromBytes(
            "anna".getBytes(StandardCharsets.UTF_8));
    private static final Optional<Parzelle> KEINE = Optional.empty();

    /** Ein Posten nur fuer Mitglieder - Namensfarbe, damit er mit Besitz und Leihe ringt. */
    private static final Kosmetikposten NUR_MITGLIED = new Kosmetikposten(
            "namensfarbe-mitglied", Kosmetikart.NAMENSFARBE, 3L, Map.of(),
            new Kosmetikposten.Namensfarbe("light_purple"), false, java.util.Set.of(), true);

    private static final Kosmetikwerte WERTE = Kosmetikwerte.VORGABE.mitPosten(
            mit(Kosmetikwerte.VORGABE.posten(), NUR_MITGLIED));

    private static final Optional<Mitgliedswerte.Stufe> FOERDERER = Optional.of(
            new Mitgliedswerte.Stufe("foerderer", List.of("namensfarbe-gruen", "laufspur-glut"),
                    ""));

    private static List<Kosmetikposten> mit(List<Kosmetikposten> alle, Kosmetikposten neu) {
        List<Kosmetikposten> liste = new java.util.ArrayList<>(alle);
        liste.add(neu);
        return liste;
    }

    @Test
    @DisplayName("31qr-01 Leihe gilt: ohne Besitz zeigt die Stufe Farbe und Spur")
    void leiheGilt() {
        Namensbild bild = Namensbild.aus(Map.of(), WERTE, FOERDERER);
        assertEquals(Optional.of("green"), bild.farbeDesNamens());
        assertEquals("dust", bild.merkmalDerSpur().orElseThrow().partikel());
        assertTrue(bild.titel().isEmpty(), "eine Leihe ohne Titel zeigt keinen");
    }

    @Test
    @DisplayName("31qr-02 Besitz geht vor: die eigene Farbe schlaegt die geliehene,"
            + " die Spur kommt weiter aus der Leihe")
    void besitzGehtVor() {
        Namensbild bild = Namensbild.aus(Map.of(Kosmetikart.NAMENSFARBE, "namensfarbe-gold"),
                WERTE, FOERDERER);
        assertEquals(Optional.of("gold"), bild.farbeDesNamens());
        assertEquals("dust", bild.merkmalDerSpur().orElseThrow().partikel());
    }

    @Test
    @DisplayName("31qr-03 Ablauf: ohne Stufe ruht die Leihe, der Besitz bleibt")
    void ablaufLeiheRuht() {
        Namensbild ohne = Namensbild.aus(Map.of(Kosmetikart.NAMENSFARBE, "namensfarbe-gold"),
                WERTE, Optional.empty());
        assertEquals(Optional.of("gold"), ohne.farbeDesNamens());
        assertTrue(ohne.merkmalDerSpur().isEmpty(), "die geliehene Spur ruht");
        assertEquals(Namensbild.NICHTS, Namensbild.aus(Map.of(), WERTE, Optional.empty()));
        // Die alte Form ohne Stufe ist dieselbe wie "keine Stufe".
        assertEquals(ohne, Namensbild.aus(Map.of(Kosmetikart.NAMENSFARBE, "namensfarbe-gold"),
                WERTE));
    }

    @Test
    @DisplayName("31qr-04 nur-mitglied: gekauft und gewaehlt, ohne Stufe nicht gezeigt,"
            + " mit Stufe gezeigt (und vor der Leihe)")
    void nurMitgliedGezeigtNurMitStufe() {
        Map<Kosmetikart, String> auswahl = Map.of(Kosmetikart.NAMENSFARBE,
                "namensfarbe-mitglied");
        assertTrue(Namensbild.aus(auswahl, WERTE, Optional.empty()).namensfarbe().isEmpty());
        assertEquals(Optional.of("light_purple"),
                Namensbild.aus(auswahl, WERTE, FOERDERER).farbeDesNamens());
    }

    @Test
    @DisplayName("31qr-05 Leihe nennt einen Posten unter fremder Art oder unbekannt:"
            + " nicht gezeigt")
    void leiheNurUnterSeinerArt() {
        Optional<Mitgliedswerte.Stufe> schief = Optional.of(new Mitgliedswerte.Stufe("x",
                List.of("gibt-es-nicht", "laufspur-glut"), ""));
        Namensbild bild = Namensbild.aus(Map.of(), WERTE, schief);
        assertTrue(bild.namensfarbe().isEmpty());
        assertEquals("dust", bild.merkmalDerSpur().orElseThrow().partikel());
    }

    @Test
    @DisplayName("31qr-06 nur-mitglied UND nur-belohnung: der Posten wird abgewiesen")
    void widerspruchAbgewiesen() {
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("titel-x",
                Kosmetikart.TITEL, 0L, Map.of(), new Kosmetikposten.Titel(), true,
                java.util.Set.of(), true));
        assertFalse(new Kosmetikposten("titel-y", Kosmetikart.TITEL, 1L, Map.of(),
                new Kosmetikposten.Titel()).nurMitglied(), "ab Werk fuer jeden");
    }

    @Test
    @DisplayName("31qr-07 Anlegen: nur-mitglied ohne Stufe NUR_MITGLIED und nichts gewaehlt;"
            + " mit Stufe angelegt; ohne Quelle niemand")
    void anlegenNurMitStufe() {
        Kosmetikattrappe ablage = new Kosmetikattrappe();
        Goldkasse gold = new Goldkasse(new Kassenattrappe(0L));
        Muenzwerte muenz = new Muenzwerte(true, Muenzwerte.VORGABE_KATALOG, WERTE);
        Muenzhaus muenzhaus = new Muenzhaus(gold,
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMuenzhaus(muenz)),
                (wer, gebraucht) -> Map.of(), new Speicherzug());
        Kosmetikhaus haus = new Kosmetikhaus(muenzhaus, ablage, Kosmetikwandel.NICHTS,
                () -> Instant.parse("2026-12-09T12:00:00Z"), () -> true);
        assertTrue(ablage.echte().erwirb(new Kosmetikstueck(ANNA, Kosmetikart.NAMENSFARBE,
                "namensfarbe-mitglied", ANNA, 3L, Instant.parse("2026-12-01T12:00:00Z"))));
        int vorher = ablage.schreibzugriffe().size();
        // Ohne Quelle (geschlossen): niemand ist Mitglied.
        assertEquals(Kosmetikhaus.Bescheid.NUR_MITGLIED,
                haus.trage(ANNA, "namensfarbe-mitglied", KEINE).bescheid());
        boolean[] mitglied = {false};
        haus.gibMitgliedschaft(wer -> mitglied[0]);
        assertEquals(Kosmetikhaus.Bescheid.NUR_MITGLIED,
                haus.trage(ANNA, "namensfarbe-mitglied", KEINE).bescheid());
        assertEquals(vorher, ablage.schreibzugriffe().size(), "nichts gewaehlt");
        mitglied[0] = true;
        assertEquals(Kosmetikhaus.Bescheid.ANGELEGT,
                haus.trage(ANNA, "namensfarbe-mitglied", KEINE).bescheid());
        // Ein Posten fuer jeden fragt die Stufe nie.
        mitglied[0] = false;
        assertTrue(ablage.echte().erwirb(new Kosmetikstueck(ANNA, Kosmetikart.TITEL,
                "titel-wanderer", ANNA, 2L, Instant.parse("2026-12-01T12:00:00Z"))));
        assertEquals(Kosmetikhaus.Bescheid.ANGELEGT,
                haus.trage(ANNA, "titel-wanderer", KEINE).bescheid());
    }
}
