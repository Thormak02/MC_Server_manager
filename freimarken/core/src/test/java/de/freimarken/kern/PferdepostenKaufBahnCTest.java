package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Kauf der Pferde- und Haustierposten [09.12.2026, C15 Nachtrag]: ueber den generischen
 * Muenzhausweg - Goldmark als MUENZHAUS_KAUF, Steuerschuld sperrt, nur-mitglied ohne Stufe
 * sperrt. Kein eigener Kaufweg.
 */
@DisplayName("Pferdeposten kaufen (Bahn C)")
class PferdepostenKaufBahnCTest {

    private static final UUID ANNA = UUID.nameUUIDFromBytes(
            "anna".getBytes(StandardCharsets.UTF_8));
    private static final Optional<Parzelle> KEINE = Optional.empty();

    /** Eine Decke nur fuer Mitglieder - dieselbe Art wie die Vorgabe. */
    private static final Kosmetikposten DECKE_MITGLIED = new Kosmetikposten(
            "pferdedecke-mitglied", Kosmetikart.PFERDEDECKE, 3L, Map.of(),
            new Kosmetikposten.Pferdefarbe(Kosmetikart.PFERDEDECKE, "#224466"), false,
            java.util.Set.of(), true);

    private static final class Aufbau {
        private final Kassenattrappe kasse = new Kassenattrappe(0L);
        private final Goldkasse gold = new Goldkasse(kasse);
        private final Kosmetikattrappe ablage = new Kosmetikattrappe();
        private final Kosmetikhaus haus;

        Aufbau() {
            List<Kosmetikposten> posten = new ArrayList<>(Kosmetikwerte.VORGABE.posten());
            posten.add(DECKE_MITGLIED);
            Muenzwerte muenz = new Muenzwerte(true, Muenzwerte.VORGABE_KATALOG,
                    Kosmetikwerte.VORGABE.mitPosten(posten));
            Muenzhaus muenzhaus = new Muenzhaus(gold,
                    new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMuenzhaus(muenz)),
                    (wer, gebraucht) -> Map.of(), new Speicherzug());
            haus = new Kosmetikhaus(muenzhaus, ablage, Kosmetikwandel.NICHTS,
                    () -> Instant.parse("2026-12-09T12:00:00Z"), () -> true);
            gold.eroeffne(ANNA);
            gold.gutschreiben(ANNA, 20L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        }

        List<Buchung> kaeufe() {
            return gold.verlauf(ANNA, 100).stream()
                    .filter(z -> z.grund() == Buchungsgrund.MUENZHAUS_KAUF).toList();
        }
    }

    @Test
    @DisplayName("31qu-20 Pferdeposten kaufen: Decke und Namensfarbe buchen MUENZHAUS_KAUF in"
            + " Goldmark (Preis der Vorgabe) und sind angelegt")
    void kaufBuchtGoldmark() {
        Aufbau a = new Aufbau();
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                a.haus.kaufe(ANNA, "pferdedecke-weinrot", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                a.haus.kaufe(ANNA, "pferdename-gold", KEINE).bescheid());
        List<Buchung> kaeufe = a.kaeufe();
        assertEquals(2, kaeufe.size(), "genau zwei Kaufzeilen");
        assertEquals(20L - 5L - 4L, a.gold.guthaben(ANNA), "5 + 4 Goldmark");
        assertEquals(Map.of(Kosmetikart.PFERDEDECKE, "pferdedecke-weinrot",
                Kosmetikart.PFERDENAMENSFARBE, "pferdename-gold"),
                a.ablage.echte().auswahl(ANNA));
    }

    @Test
    @DisplayName("31qu-21 Pferdeposten: Steuerschuld sperrt - nichts erworben, nichts gebucht")
    void steuerschuldSperrt() {
        Aufbau a = new Aufbau();
        a.haus.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Kosmetikhaus.Bescheid.STEUERSCHULD,
                a.haus.kaufe(ANNA, "pferdedecke-weinrot", KEINE).bescheid());
        assertEquals(0, a.kaeufe().size(), "keine Kaufzeile");
        assertEquals(20L, a.gold.guthaben(ANNA));
        assertTrue(a.ablage.echte().auswahl(ANNA).isEmpty(), "nichts angelegt");
    }

    @Test
    @DisplayName("31qu-22 Pferdeposten nur-mitglied: ohne Stufe NUR_MITGLIED, nichts gebucht;"
            + " mit Stufe gekauft")
    void nurMitgliedOhneStufe() {
        Aufbau a = new Aufbau();
        boolean[] mitglied = {false};
        a.haus.gibMitgliedschaft(wer -> mitglied[0]);
        assertEquals(Kosmetikhaus.Bescheid.NUR_MITGLIED,
                a.haus.kaufe(ANNA, "pferdedecke-mitglied", KEINE).bescheid());
        assertEquals(0, a.kaeufe().size(), "keine Kaufzeile");
        assertEquals(20L, a.gold.guthaben(ANNA));
        mitglied[0] = true;
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                a.haus.kaufe(ANNA, "pferdedecke-mitglied", KEINE).bescheid());
        assertEquals(1, a.kaeufe().size());
    }
}
