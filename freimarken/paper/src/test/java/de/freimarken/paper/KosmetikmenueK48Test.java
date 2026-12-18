package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Kosmetikhaus;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikstueck;
import de.freimarken.kern.Kosmetikwandel;
import de.freimarken.kern.Muenzhaus;
import de.freimarken.kern.Muenzwerte;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * "Meine Kosmetik" am Muenzhaus [13.12.2026, K48]: die Seite zeigt Besitz und Angelegtes,
 * ein Klick tippt DIESELBEN Befehle wie die Befehlszeile, und es blaettert.
 */
class KosmetikmenueK48Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final Instant JETZT = Instant.parse("2026-12-13T10:00:00Z");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static Kosmetikposten titel(String name) {
        return new Kosmetikposten(name, Kosmetikart.TITEL, 5L, Map.of(),
                new Kosmetikposten.Titel());
    }

    static Kosmetikhaus haus(Kosmetikattrappe ablage, List<Kosmetikposten> posten) {
        var werte = Muenzwerte.VORGABE.mitKosmetik(
                Muenzwerte.VORGABE.kosmetik().mitPosten(posten));
        var stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMuenzhaus(werte));
        Goldkasse gold = new Goldkasse(new MarkBefehlTest.Schaltkasse());
        Muenzhaus muenzhaus = new Muenzhaus(gold, stand, (wer, gebraucht) -> Map.of(),
                new Speicherzug());
        return new Kosmetikhaus(muenzhaus, ablage, Kosmetikwandel.NICHTS, () -> JETZT,
                () -> true);
    }

    private static void besitze(Kosmetikattrappe ablage, Kosmetikposten posten) {
        ablage.erwirb(new Kosmetikstueck(ANNA, posten.art(), posten.schluessel(), ANNA, 5L,
                JETZT));
    }

    private static Menuetafel seite(Kosmetikhaus haus, String name) {
        return new Kosmetikmenue(() -> haus, SPRACHE)
                .seite(ANNA, Optional.empty(), name).orElseThrow();
    }

    @Test
    @DisplayName("48k-1 - nur Eigenes steht da; Angelegtes legt ab, Besessenes legt an")
    void nurEigenesUndKlickAufDieselbenBefehle() {
        Kosmetikattrappe ablage = new Kosmetikattrappe();
        Kosmetikposten a = titel("titel-eins");
        Kosmetikposten b = titel("titel-zwei");
        Kosmetikposten c = titel("titel-drei");
        besitze(ablage, a);
        besitze(ablage, b);
        ablage.waehle(ANNA, Kosmetikart.TITEL, "titel-zwei");
        Menuetafel tafel = seite(haus(ablage, List.of(a, b, c)), "km:0");
        List<String> befehle = new ArrayList<>();
        tafel.eintraege().stream().filter(e -> e.fach() < Kosmetikmenue.FACH_VORHER)
                .forEach(e -> befehle.add(e.befehl()));
        assertEquals(List.of("mark muenzhaus tragen titel-eins",
                "mark muenzhaus ablegen titel-zwei"), befehle);
    }

    @Test
    @DisplayName("48k-2 - ohne Besitz steht ein Hinweis ohne Klick, und es geht zurueck")
    void leer() {
        Menuetafel tafel = seite(haus(new Kosmetikattrappe(), List.of(titel("titel-eins"))),
                "km:0");
        assertEquals(2, tafel.eintraege().size());
        assertEquals(KosmetikSatz.MENUE_LEER_NAME, tafel.eintraege().get(0).name());
        assertFalse(tafel.eintraege().get(0).tut());
        assertEquals(new Menuetafel.Ziel.Seite(Vorratmenue.START),
                tafel.eintraege().get(1).ziel());
    }

    @Test
    @DisplayName("48k-3 - viele Posten: blaettern, zu grosse Nummer = letzte Seite")
    void blaettern() {
        Kosmetikattrappe ablage = new Kosmetikattrappe();
        List<Kosmetikposten> alle = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            Kosmetikposten p = titel("titel-nr" + i);
            alle.add(p);
            besitze(ablage, p);
        }
        Kosmetikhaus haus = haus(ablage, alle);
        Menuetafel erste = seite(haus, "km:0");
        assertEquals(21 + 2, erste.eintraege().size(), "21 Posten, Zurueck und Weiter");
        assertTrue(erste.eintraege().stream().anyMatch(e -> e.ziel()
                .equals(new Menuetafel.Ziel.Seite("km:1"))));
        Menuetafel zweite = seite(haus, "km:1");
        assertEquals(9 + 2, zweite.eintraege().size(), "9 Posten, Vorher und Zurueck");
        assertTrue(zweite.eintraege().stream().anyMatch(e -> e.ziel()
                .equals(new Menuetafel.Ziel.Seite("km:0"))));
        assertEquals(zweite, seite(haus, "km:99"));
        assertEquals(erste, seite(haus, "km:kaputt"));
    }

    @Test
    @DisplayName("48k-4 - eine Stoerung (Haus fehlt) gibt leer, nicht eine halbe Seite")
    void stoerung() {
        assertTrue(new Kosmetikmenue(() -> null, SPRACHE)
                .seite(ANNA, Optional.empty(), "km:0").isEmpty());
    }

    @Test
    @DisplayName("48k-5 - jede Art hat ihr Bild, jeder Satz der Seite loest sich auf")
    void bilderUndSaetze() {
        for (Kosmetikart art : Kosmetikart.values()) {
            assertNotNull(Kosmetikmenue.gegenstand(art), art.name());
        }
        Kosmetikattrappe ablage = new Kosmetikattrappe();
        Kosmetikposten a = titel("titel-eins");
        besitze(ablage, a);
        ablage.waehle(ANNA, Kosmetikart.TITEL, "titel-eins");
        for (Menuetafel.Eintrag e : seite(haus(ablage, List.of(a)), "km:0").eintraege()) {
            String bild = Sprachprobe.bild(SPRACHE.bau(e.name(), 1L, e.einsatz()))
                    + Sprachprobe.bild(SPRACHE.bau(e.erklaerung(), 1L, e.einsatz()));
            assertFalse(bild.contains("kosmetik.menue") || bild.contains("vorrat.menue"),
                    bild);
        }
    }

    @Test
    @DisplayName("48k-6 - die Seitennamen: km:<n> gehoert zur Seite, anderes nicht")
    void seitennamen() {
        assertEquals(new Menuetafel.Ziel.Seite("km:0"),
                Kosmetikmenue.knopf(Vorratmenue.FACH_KOSMETIK).ziel());
        assertTrue(Kosmetikmenue.istSeite("km:3"));
        assertFalse(Kosmetikmenue.istSeite("vk:feuerwerkskiste"));
        assertFalse(Kosmetikmenue.istSeite(null));
    }

    /**
     * [R50 C50] Ein toter Knopf: ohne Kosmetikhaus steht "Meine Kosmetik" nicht auf der
     * Startseite des Vorrats; mit Haus steht er da. Ohne die Aenderung stuende er in beiden
     * Faellen.
     */
    @Test
    @DisplayName("50c-1 - ohne Kosmetikhaus kein Knopf, mit Haus der Knopf")
    void knopfNurWennErWirkt() {
        Kosmetikmenue ohne = new Kosmetikmenue(() -> null, SPRACHE);
        assertFalse(ohne.wirkt());
        Kosmetikmenue mit = new Kosmetikmenue(
                () -> haus(new Kosmetikattrappe(), List.of()), SPRACHE);
        assertTrue(mit.wirkt());
        assertFalse(new Kosmetikmenue(() -> {
            throw new IllegalStateException("boom");
        }, SPRACHE).wirkt());
    }
}
