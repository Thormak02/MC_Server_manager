package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hofstall;
import de.freimarken.kern.Quader;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.nio.file.Files;
import java.nio.file.Path;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Hof-Stall [13.12.2026, O44n, Nutzerentscheid "Haus-Ausbau bauen" 12.12.]: der
 * Stallplatz je Hof ({@code hausmiete.haeuser.<hof>.stall}), DIE Regel
 * {@link Hofstall#amStall} und der Abstand {@code stall.hof-abstand}. Der Ruf selbst steht in
 * PferdBahnCRufTest (44o-n5, 44o-n6).
 */
class HofstallBahnO44nTest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID BERT = UUID.randomUUID();

    /** Je Hof der Stallplatz woertlich, wie er in der Abschrift steht - x, y, z. */
    private static final List<String> ERWARTET = List.of(
            "krummwisch-hof -304 -51 30",
            "nienhof 0 -53 -226",
            "osterfeld-hof 228 -54 -49",
            "fischerkate -347 -46 400");

    private static List<Haus> abschrift() throws Exception {
        String pfad = "/de/freimarken/paper/hausmiete-altfurt.yml";
        try (var strom = HofstallBahnO44nTest.class.getResourceAsStream(pfad)) {
            assertNotNull(strom, pfad + " liegt nicht im Klassenpfad");
            Hausliste.Orte orte = Hausliste.orte(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8)));
            assertEquals(List.of(), orte.klagen());
            return orte.haeuser();
        }
    }

    private static YamlConfiguration yaml(String text) {
        return YamlConfiguration.loadConfiguration(new StringReader(text));
    }

    @Test
    @DisplayName("44o-n1 - die vier Hoefe tragen ihren Stallplatz, frei von Bauraum, Tuer, Schild und Wappen")
    void stallplaetzeDerAbschrift() throws Exception {
        List<Haus> haeuser = abschrift();
        List<String> gelesen = new ArrayList<>();
        Set<String> plaetze = new HashSet<>();
        for (Haus h : haeuser) {
            Haus.Punkt s = h.stall();
            if (s == null) {
                assertTrue(!"hof".equals(h.stufe()), h.schluessel() + ": ein Hof ohne Stall");
                continue;
            }
            assertEquals("hof", h.stufe(), h.schluessel() + ": Stall nur am Hof");
            gelesen.add(h.schluessel() + " " + s.x() + " " + s.y() + " " + s.z());
            assertTrue(plaetze.add(s.x() + "," + s.z()), "Stallplatz doppelt: " + s);
            for (Haus jedes : haeuser) {
                // Standplatz und Kopfhoehe: in keinem Haus, auf keinem Schild und keinem Wappen.
                for (int dy = 0; dy <= 1; dy++) {
                    assertTrue(!jedes.hausblock(s.x(), s.y() + dy, s.z()), h.schluessel()
                            + ": Stallplatz ist Hausblock von " + jedes.schluessel());
                    Haus.Punkt schild = jedes.schild();
                    assertTrue(schild == null || !(schild.x() == s.x()
                            && schild.y() == s.y() + dy && schild.z() == s.z()),
                            h.schluessel() + ": Stallplatz auf einem Tuerschild");
                }
            }
        }
        assertEquals(ERWARTET, gelesen);
    }

    @Test
    @DisplayName("44o-n2 - stall in falscher Form klagt, das Haus bleibt ohne Stall; ohne stall keine Klage")
    void falscheForm() {
        for (String falsch : List.of("[1, 2]", "[1, 2, x]", "[1, 2, 3, 4]", "frei")) {
            Hausliste.Orte o = Hausliste.orte(yaml("""
                    hausmiete:
                      welt: altfurt
                      haeuser:
                        hof-a:
                          stufe: hof
                          bauraum: [[0, 0, 0, 4, 4, 4]]
                          stall: %s
                    """.formatted(falsch)));
            assertEquals(1, o.haeuser().size(), falsch);
            assertNull(o.haeuser().get(0).stall(), falsch);
            assertEquals(List.of("hausmiete.haeuser.hof-a.stall: erwartet [x, y, z] aus drei"
                    + " ganzen Zahlen - das Haus bleibt ohne Stall."), o.klagen(), falsch);
        }
        Hausliste.Orte ohne = Hausliste.orte(yaml("""
                hausmiete:
                  welt: altfurt
                  haeuser:
                    hof-a:
                      stufe: hof
                      bauraum: [[0, 0, 0, 4, 4, 4]]
                """));
        assertEquals(List.of(), ohne.klagen());
        assertNull(ohne.haeuser().get(0).stall());
    }

    private static Haus hof(String schluessel, Haus.Punkt stall) {
        return new Haus(schluessel, "hof", schluessel, "altfurt", List.of(),
                List.of(new Quader(0, 0, 0, 4, 4, 4)), null, null, 0, null, stall);
    }

    private static Hausvertrag vertrag(String haus, UUID mieter, int ausfaelle,
                                       boolean gekuendigt) {
        return new Hausvertrag(haus, mieter, 35000L, 35000L, LocalDate.of(2026, 12, 20),
                ausfaelle, gekuendigt, null, Instant.parse("2026-12-01T00:00:00Z"), 0L);
    }

    @Test
    @DisplayName("44o-n3 - DIE Regel: nur der Mieter, ohne Sperre, im Abstand; Mietende, Gast, Ferne, 0 = nie")
    void regel() {
        Haus a = hof("hof-a", new Haus.Punkt(100, -50, 100));
        Haus ohneStall = hof("hof-b", null);
        List<Haus> haeuser = List.of(ohneStall, a);
        Map<String, Hausvertrag> vertraege = new HashMap<>();
        vertraege.put("hof-a", vertrag("hof-a", ANNA, 0, false));
        vertraege.put("hof-b", vertrag("hof-b", ANNA, 0, false));
        // Der Mieter am Stall, auch genau auf der Grenze (16 Bloecke) und in der Kuendigungsfrist.
        assertEquals(Optional.of(a), Hofstall.amStall(ANNA, haeuser, vertraege::get,
                100, -50, 100, 16));
        assertEquals(Optional.of(a), Hofstall.amStall(ANNA, haeuser, vertraege::get,
                116, -50, 100, 16));
        vertraege.put("hof-a", vertrag("hof-a", ANNA, 0, true));
        assertEquals(Optional.of(a), Hofstall.amStall(ANNA, haeuser, vertraege::get,
                100, -50, 100, 16));
        // Einen Block zu weit, auch schraeg (Kugel, nicht Wuerfel).
        assertEquals(Optional.empty(), Hofstall.amStall(ANNA, haeuser, vertraege::get,
                117, -50, 100, 16));
        assertEquals(Optional.empty(), Hofstall.amStall(ANNA, haeuser, vertraege::get,
                112, -50, 112, 16));
        // Ein anderer Spieler (Gast, Nachbar) am selben Ort: kein Stall.
        assertEquals(Optional.empty(), Hofstall.amStall(BERT, haeuser, vertraege::get,
                100, -50, 100, 16));
        // Sperre (offene Miete): kein Stall.
        vertraege.put("hof-a", vertrag("hof-a", ANNA, 1, false));
        assertEquals(Optional.empty(), Hofstall.amStall(ANNA, haeuser, vertraege::get,
                100, -50, 100, 16));
        // Mietende oder Raeumung: der Vertrag ist fort - kein Stall, nichts zurueckzusetzen.
        vertraege.remove("hof-a");
        assertEquals(Optional.empty(), Hofstall.amStall(ANNA, haeuser, vertraege::get,
                100, -50, 100, 16));
        // Ein neuer Mieter hat ihn sofort.
        vertraege.put("hof-a", vertrag("hof-a", BERT, 0, false));
        assertEquals(Optional.of(a), Hofstall.amStall(BERT, haeuser, vertraege::get,
                100, -50, 100, 16));
        // stall.hof-abstand 0 = Hof-Stall aus.
        assertEquals(Optional.empty(), Hofstall.amStall(BERT, haeuser, vertraege::get,
                100, -50, 100, 0));
    }

    @Test
    @DisplayName("44o-n4 - stall.hof-abstand: ab Werk 16, 0 gilt, -1 und 65 klagen, Neuladen nennt den Pfad")
    void hofAbstand() {
        var datei = HofstallBahnO44nTest.class.getResourceAsStream("/config.yml");
        Stallliste.Ergebnis jar = Stallliste.ausKonfiguration(YamlConfiguration
                .loadConfiguration(new InputStreamReader(datei, StandardCharsets.UTF_8)));
        assertEquals(List.of(), jar.klagen());
        assertEquals(16, jar.ruf().hofAbstand());
        assertEquals(Begleiterwache.Rufwerte.VORGABE_HOF_ABSTAND, jar.ruf().hofAbstand());
        Stallliste.Ergebnis aus = Stallliste.ausKonfiguration(yaml("""
                stall:
                  hof-abstand: 0
                """));
        assertEquals(0, aus.ruf().hofAbstand());
        assertTrue(!String.join("\n", aus.klagen()).contains("hof-abstand"),
                aus.klagen().toString());
        for (String falsch : List.of("-1", "65", "x")) {
            Stallliste.Ergebnis e = Stallliste.ausKonfiguration(yaml("""
                    stall:
                      hof-abstand: %s
                    """.formatted(falsch)));
            assertEquals(16, e.ruf().hofAbstand(), falsch);
            assertTrue(String.join("\n", e.klagen()).contains(Stallliste.PFAD_HOF_ABSTAND),
                    falsch + ": " + e.klagen());
        }
        assertEquals(List.of(), Stallliste.aenderungen(jar.ruf(), jar.ruf()));
        assertTrue(String.join("\n", Stallliste.aenderungen(jar.ruf(), aus.ruf()))
                .contains("stall.hof-abstand"), Stallliste.aenderungen(jar.ruf(), aus.ruf())
                .toString());
    }

    @Test
    @DisplayName("44o-n7 - Die ECHTE Bauseite traegt dieselben 4 Stallplaetze wie die Abschrift"
            + " (nur, wo data/altfurt/config-altfurt.yml liegt)")
    void echteBauseiteTraegtDieStaelle() throws Exception {
        // Merge-Waechter wie 44o-c: data/ ist gitignored, die 4 Zeilen kommen als Fremdzeile
        // (beim Merge von einem Hilfsskript in die Bauseite eingesetzt, nicht aus dem Repo).
        // Fehlen sie, verspricht das Spieler-Wiki einen
        // Hof-Stall, den es nicht gibt.
        Path bauseite = HausWappenortBahnO44Test.echteBauseite();
        Assumptions.assumeTrue(bauseite != null && Files.isRegularFile(bauseite),
                "keine Bauseite hier");
        var echt = YamlConfiguration.loadConfiguration(bauseite.toFile());
        List<String> fehler = new ArrayList<>();
        int mitStall = 0;
        for (Haus h : abschrift()) {
            List<Integer> ist = echt.getIntegerList("hausmiete.haeuser." + h.schluessel()
                    + ".stall");
            Haus.Punkt s = h.stall();
            List<Integer> soll = s == null ? List.of() : List.of(s.x(), s.y(), s.z());
            mitStall += s == null ? 0 : 1;
            if (!soll.equals(ist)) {
                fehler.add(h.schluessel() + ": " + ist + " statt " + soll);
            }
        }
        assertEquals(4, mitStall);
        assertEquals(List.of(), fehler, "Stallplaetze fehlen auf der Bauseite " + bauseite);
    }
}
