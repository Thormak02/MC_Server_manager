package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Heimatwerte;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reste [09.12.2026, Bahn F6]: die Heimatpunkte-Startzeile (Startlauf Befund 5). Der
 * Team-Gabe-Satz hat seine Proben bei den Team-Proben in SchmiedBefehlTest.
 */
@DisplayName("Bahn F6: Heimatpunkte-Startzeile")
class BahnF6Test {

    /** Eigene Zahlen, nicht die Vorgabe: Platz ab 700, Warp ab 900. */
    private static Heimatwerte mit(int plaetze, int warps) {
        return new Heimatwerte(1, 700L, plaetze, 900L, warps);
    }

    @Test
    @DisplayName("Grenze 0: drei Preise, unbegrenzt - ohne Rang-Hinweis")
    void unbegrenzt() {
        assertEquals("700/1400/2800 Mark (unbegrenzt viele Kaeufe)",
                Reisekostenliste.staffel(mit(0, 0), Heimatwerte.Art.HEIM));
    }

    @Test
    @DisplayName("Grenze 1: ein Preis, '1 Kauf' in der Einzahl, weitere nur mit Rang - kein '-'")
    void einKauf() {
        assertEquals("900 Mark (mehr nur mit Rang; hoechstens 1 Kauf ohne Rang)",
                Reisekostenliste.staffel(mit(1, 1), Heimatwerte.Art.WARP));
    }

    @Test
    @DisplayName("Grenze 2: zwei Preise, Mehrzahl, Rang-Hinweis")
    void zweiKaeufe() {
        assertEquals("700/1400 Mark (mehr nur mit Rang; hoechstens 2 Kaeufe ohne Rang)",
                Reisekostenliste.staffel(mit(2, 2), Heimatwerte.Art.HEIM));
    }

    @Test
    @DisplayName("Grenze 3: drei Preise, '3 Kaeufe', ohne Rang-Hinweis")
    void dreiKaeufe() {
        assertEquals("900/1800/3600 Mark (hoechstens 3 Kaeufe ohne Rang)",
                Reisekostenliste.staffel(mit(3, 3), Heimatwerte.Art.WARP));
    }

    @Test
    @DisplayName("die Startzeile nennt Plaetze und Warps nach derselben Regel")
    void startzeile() {
        // Innerhalb Faktor 2 der Vorgabe (5000/25000), sonst greift der Sprungschutz.
        org.bukkit.configuration.file.YamlConfiguration c =
                new org.bukkit.configuration.file.YamlConfiguration();
        c.set(Heimatwerte.PFAD_HEIM_FREI, 1);
        c.set(Heimatwerte.PFAD_HEIM_GRUNDPREIS, 4000);
        c.set(Heimatwerte.PFAD_HEIM_HOECHSTENS, 1);
        c.set(Heimatwerte.PFAD_WARP_GRUNDPREIS, 20000);
        c.set(Heimatwerte.PFAD_WARP_HOECHSTENS, 3);
        String zeile = Reisekostenliste.ausKonfiguration(c).bericht().stream()
                .filter(z -> z.startsWith("Heimatpunkte:")).findFirst().orElse("");
        assertEquals("Heimatpunkte: 1 frei, weitere Plaetze 4000 Mark (mehr nur mit Rang;"
                + " hoechstens 1 Kauf ohne Rang); eigene Warps 20000/40000/80000 Mark"
                + " (hoechstens 3 Kaeufe ohne Rang).", zeile);
    }
}
