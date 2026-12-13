package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Wappenplaetze der zwoelf Miethaeuser [12.12.2026, O44]: Der Installer traegt
 * {@code hausmiete.haeuser.<haus>.wappen} aus config-altfurt.yml ein (die Probe liest die
 * Abschrift hausmiete-altfurt.yml). Gerechnet aus der Altfurt-Welt: Luft vor fester Wand,
 * Luft darunter (das Banner haengt einen Block tief), bevorzugt gespiegelt zum Tuerschild
 * auf der anderen Seite der Tuer, die Vorderseite blickt wie das Tuerschild nach draussen.
 */
class HausWappenortBahnO44Test {

    /** Je Haus der Platz woertlich, wie er in der Datei steht - x, y, z, blick. */
    private static final List<String> ERWARTET = List.of(
            "goldener-anker 34 -53 33 90",
            "ratsherrenhaus 8 -51 -98 180",
            "kraemerhaus 53 -53 65 270",
            "weberhaus -22 -51 -106 0",
            "schmales-haus 70 -53 -10 0",
            "haus-am-osttor 102 -53 7 180",
            "lindenhaus 6 -53 74 90",
            "apothekerhaus 79 -53 55 180",
            "krummwisch-hof -302 -50 29 0",
            "nienhof 1 -50 -226 90",
            "osterfeld-hof 227 -53 -50 0",
            "fischerkate -348 -45 402 270");

    private static List<Haus> haeuser() throws Exception {
        String pfad = "/de/freimarken/paper/hausmiete-altfurt.yml";
        try (var strom = HausWappenortBahnO44Test.class.getResourceAsStream(pfad)) {
            assertNotNull(strom, pfad + " liegt nicht im Klassenpfad");
            Hausliste.Orte orte = Hausliste.orte(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8)));
            assertEquals(List.of(), orte.klagen());
            Hausverzeichnis.Ergebnis v = Hausverzeichnis.pruefe(orte.haeuser(),
                    Hauswerte.VORGABE.stufen().keySet(), List.of());
            assertEquals(List.of(), v.klagen());
            return orte.haeuser();
        }
    }

    @Test
    @DisplayName("44o-a - Jedes der 12 Haeuser hat seinen Wappenplatz, ohne Klage gelesen")
    void jedesHausHatEinenPlatz() throws Exception {
        List<String> gelesen = new ArrayList<>();
        for (Haus h : haeuser()) {
            Haus.Wappenort w = h.wappen();
            assertNotNull(w, h.schluessel() + " ohne Wappenplatz");
            gelesen.add(h.schluessel() + " " + w.x() + " " + w.y() + " " + w.z() + " "
                    + w.blick());
        }
        assertEquals(ERWARTET, gelesen);
    }

    @Test
    @DisplayName("44o-b - Platz draussen vor der Wand: nicht im Bauraum, keine Tuer, kein Schild,"
            + " Stuetze hinter der Vorderseite")
    void platzLiegtDraussen() throws Exception {
        List<Haus> alle = haeuser();
        Set<String> plaetze = new HashSet<>();
        for (Haus h : alle) {
            Haus.Wappenort w = h.wappen();
            Haus.Punkt s = w.stuetze();
            // Die Stuetze liegt eine Stufe hinter dem Platz, gegen die Blickrichtung.
            assertEquals(1, Math.abs(s.x() - w.x()) + Math.abs(s.z() - w.z()), h.schluessel());
            assertEquals(w.y(), s.y(), h.schluessel());
            assertTrue(plaetze.add(w.x() + "/" + w.y() + "/" + w.z()),
                    "zwei Haeuser teilen einen Wappenplatz: " + h.schluessel());
            for (Haus anderes : alle) {
                assertFalse(anderes.enthaelt(w.x(), w.y(), w.z()),
                        h.schluessel() + ": Wappenplatz im Bauraum von " + anderes.schluessel());
                // Das Banner haengt einen Block tief - auch der Block darunter ist kein Bauraum.
                assertFalse(anderes.enthaelt(w.x(), w.y() - 1, w.z()),
                        h.schluessel() + ": unter dem Wappen liegt Bauraum von "
                                + anderes.schluessel());
                for (Haus.Punkt t : anderes.tueren()) {
                    boolean tuer = t.x() == w.x() && t.z() == w.z()
                            && (t.y() == w.y() || t.y() + 1 == w.y());
                    assertFalse(tuer, h.schluessel() + ": Wappenplatz auf einer Tuer");
                }
                Haus.Punkt schild = anderes.schild();
                if (schild != null) {
                    assertFalse(schild.x() == w.x() && schild.y() == w.y() && schild.z() == w.z(),
                            h.schluessel() + ": Wappenplatz auf dem Tuerschild");
                    assertFalse(schild.x() == s.x() && schild.y() == s.y() && schild.z() == s.z(),
                            h.schluessel() + ": Stuetze auf dem Tuerschild");
                }
                if (anderes != h) {
                    assertFalse(anderes.hausblock(w.x(), w.y(), w.z()),
                            h.schluessel() + ": Wappenplatz ist Hausblock von "
                                    + anderes.schluessel());
                    assertFalse(anderes.hausblock(s.x(), s.y(), s.z()),
                            h.schluessel() + ": Stuetze ist Hausblock von "
                                    + anderes.schluessel());
                }
            }
            // Fuer das eigene Haus sind Platz und Stuetze Hausbloecke (Hausschutz, Ausbauwache).
            assertTrue(h.hausblock(w.x(), w.y(), w.z()), h.schluessel());
            assertTrue(h.hausblock(s.x(), s.y(), s.z()), h.schluessel());
        }
    }

    /** Die echte Bauseite: FREIMARKEN_ALTFURT_CONFIG, sonst data/altfurt/ neben freimarken/. */
    static Path echteBauseite() {
        String umwelt = System.getenv("FREIMARKEN_ALTFURT_CONFIG");
        if (umwelt != null && !umwelt.isBlank()) {
            return Path.of(umwelt);
        }
        Path wurzel = Quellen.ordner();
        for (int schritt = 0; schritt < 7 && wurzel != null; schritt++) {
            wurzel = wurzel.getParent();
        }
        return wurzel == null || wurzel.getParent() == null ? null
                : wurzel.getParent().resolve("data/altfurt/config-altfurt.yml");
    }

    @Test
    @DisplayName("44o-c - Die ECHTE Bauseite traegt dieselben 12 Wappenplaetze wie die Abschrift"
            + " (nur, wo data/altfurt/config-altfurt.yml liegt)")
    void echteBauseiteTraegtDiePlaetze() throws Exception {
        // Merge-Waechter [12.12.2026, O44-Behebung]: data/ ist gitignored, die 12 Zeilen kommen
        // als Fremdzeile. Fehlen sie (Merge ohne data/, Bauseite aus der Werkzeugkette neu
        // erzeugt), verspricht das Spieler-Wiki ein Hauswappen, das nie haengt. Abhilfe: je Haus
        // die wappen-Zeile aus hausmiete-altfurt.yml direkt nach heim: einsetzen.
        Path bauseite = echteBauseite();
        Assumptions.assumeTrue(bauseite != null && Files.isRegularFile(bauseite),
                "keine Bauseite hier");
        var echt = YamlConfiguration.loadConfiguration(bauseite.toFile());
        String pfad = "/de/freimarken/paper/hausmiete-altfurt.yml";
        YamlConfiguration abschrift;
        try (var strom = HausWappenortBahnO44Test.class.getResourceAsStream(pfad)) {
            assertNotNull(strom, pfad + " liegt nicht im Klassenpfad");
            abschrift = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
        var haeuser = abschrift.getConfigurationSection("hausmiete.haeuser");
        assertNotNull(haeuser);
        assertEquals(12, haeuser.getKeys(false).size());
        List<String> fehler = new ArrayList<>();
        for (String haus : haeuser.getKeys(false)) {
            List<Integer> soll = haeuser.getIntegerList(haus + ".wappen");
            assertEquals(4, soll.size(), haus);
            List<Integer> ist = echt.getIntegerList("hausmiete.haeuser." + haus + ".wappen");
            if (!soll.equals(ist)) {
                fehler.add(haus + ": " + ist + " statt " + soll);
            }
        }
        assertEquals(List.of(), fehler, "Wappenplaetze fehlen auf der Bauseite " + bauseite);
    }
}
