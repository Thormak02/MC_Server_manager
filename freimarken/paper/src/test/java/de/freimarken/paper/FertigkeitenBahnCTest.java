package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsablage;
import de.freimarken.kern.Berufsstand;
import de.freimarken.kern.Berufswerte;
import de.freimarken.kern.Blockort;
import de.freimarken.kern.Fertigkeitsart;
import de.freimarken.kern.Fertigkeitsbuch;
import de.freimarken.kern.Fertigkeitswerte;
import de.freimarken.kern.Lohntafel;
import de.freimarken.kern.SpeicherBerufe;
import de.freimarken.kern.SpeicherBlockmarken;
import de.freimarken.kern.SpeicherFertigkeiten;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Taetigkeit;
import de.freimarken.kern.Verdienstwerte;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.block.BlockBreakEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Fertigkeiten im Plugin [11.12.2026, C39]: Leser und Zaehlstelle. */
@DisplayName("Fertigkeiten im Plugin (Bahn C, C39)")
class FertigkeitenBahnCTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000003921");

    private static YamlConfiguration jar() throws Exception {
        try (var strom = FertigkeitenBahnCTest.class.getResourceAsStream("/config.yml")) {
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("39c-p1 Die ausgelieferte config.yml ergibt genau die Vorgabe, ohne Klage")
    void jarIstVorgabe() throws Exception {
        Fertigkeitsliste.Ergebnis e = Fertigkeitsliste.ausKonfiguration(jar());
        assertEquals(List.of(), e.klagen());
        assertEquals(Fertigkeitswerte.VORGABE, e.werte());
    }

    @Test
    @DisplayName("39c-p2 Ein falscher Eintrag faellt mit Klage weg, die anderen gelten; ein"
            + " fehlender Abschnitt gibt die Vorgabe")
    void falscherEintrag() throws Exception {
        YamlConfiguration d = jar();
        List<Object> liste = new ArrayList<>(d.getList("fertigkeiten.berufe.holzfaeller"));
        liste.add(java.util.Map.of("art", "zauberei", "ab-stufe", 2));
        d.set("fertigkeiten.berufe.holzfaeller", liste);
        d.set("fertigkeiten.kurve.basis", 0);
        Fertigkeitsliste.Ergebnis e = Fertigkeitsliste.ausKonfiguration(d);
        assertEquals(2, e.klagen().size(), e.klagen().toString());
        assertEquals(Fertigkeitswerte.VORGABE.faehigkeiten("holzfaeller"),
                e.werte().faehigkeiten("holzfaeller"));
        assertEquals(Fertigkeitswerte.VORGABE.basis(), e.werte().basis());
        d.set("fertigkeiten", null);
        assertEquals(Fertigkeitswerte.VORGABE, Fertigkeitsliste.ausKonfiguration(d).werte());
        assertTrue(Fertigkeitsliste.neuladezeilen(Fertigkeitswerte.VORGABE,
                Fertigkeitswerte.VORGABE).isEmpty());
    }

    @Test
    @DisplayName("39c-p3 Erfahrung nur an der Zaehlstelle: je gezaehlter Tat genau ein Aufruf,"
            + " ohne Lohnsatz und ueber der Stundenmenge keiner")
    void zaehlstelle() {
        var uhr = new SpielzeitbuchTest.StellUhr(Instant.parse("2026-12-11T12:00:00Z"));
        Verdienstwerte v = VerdienstbuchTest.werte(Verdienstwerte.VORGABE_TAGESDECKEL)
                .mitStundenmenge(Taetigkeit.ABBAUEN, 2);
        var buch = new Verdienstbuch(new SpeicherKasse(0L, uhr), VerdienstbuchTest.stand(v),
                uhr, Logger.getLogger("FertigkeitenBahnCTest"));
        List<String> gerufen = new ArrayList<>();
        buch.setzeErfahrung((wer, berufe, t, m) -> gerufen.add(t.schluessel() + "/" + m));
        Set<String> bergmann = Set.of("bergmann");
        buch.verdiene(ANNA, bergmann, Taetigkeit.ABBAUEN, VerdienstbuchTest.ERZ, false);
        buch.verdiene(ANNA, bergmann, Taetigkeit.ABBAUEN, "dirt", false);
        buch.verdiene(ANNA, bergmann, Taetigkeit.ABBAUEN, VerdienstbuchTest.STEIN, false);
        buch.verdiene(ANNA, bergmann, Taetigkeit.ABBAUEN, VerdienstbuchTest.STEIN, false);
        assertEquals(List.of("abbauen/" + VerdienstbuchTest.ERZ,
                "abbauen/" + VerdienstbuchTest.STEIN), gerufen);
    }

    @Test
    @DisplayName("39c-p4 Prozent der Chance: eine Nachkommastelle mit Komma, ganze ohne")
    void prozent() {
        assertEquals("2,5", Fertigkeitswache.prozent(25));
        assertEquals("50", Fertigkeitswache.prozent(500));
        assertEquals("0", Fertigkeitswache.prozent(0));
    }

    // --- Behebung C39: Kettenriegel, Dupe-Riegel, Meisterbuch, Lohnsatz, Schluessel ------

    private static final String WELT = "freimarken:marktstadt";

    /** Eine Welt aus Stein - die Probe bricht nur. */
    private static final class Steinwelt implements Weltgriff {
        @Override
        public int unten() {
            return -64;
        }

        @Override
        public int oben(int x, int z) {
            return 64;
        }

        @Override
        public Material bei(int x, int y, int z) {
            return Material.STONE;
        }

        @Override
        public void setze(int x, int y, int z, Material block) {
            throw new UnsupportedOperationException("setzt nichts");
        }
    }

    /** Doppelter Ertrag fuer Stein, sicher: ab Stufe 0, Chance voll. */
    private static Fertigkeitswerte sicherDoppelt() {
        return new Fertigkeitswerte(true, Map.of(Taetigkeit.ABBAUEN, 1), 100, 50, 100,
                Map.of("bergmann", List.of(new Fertigkeitswerte.Faehigkeit(
                        Fertigkeitsart.DOPPELTER_ERTRAG, true, 0, 1000, 0, 1000,
                        List.of(VerdienstbuchTest.STEIN)))));
    }

    private static Fertigkeitswache fertigkeitswache(Fertigkeitswerte w,
                                                     SpeicherFertigkeiten ablage) {
        Verdienstwerte v = VerdienstbuchTest.werte(Verdienstwerte.VORGABE_TAGESDECKEL);
        Lohntafel loehne = v.loehne();
        return new Fertigkeitswache(new Fertigkeitsbuch(ablage, () -> w, () -> 0L), () -> w,
                () -> loehne, beruf -> beruf, n -> 0, () -> 7L, p -> false,
                id -> Audience.empty(), Sprachprobe.spracheAusDemJar(),
                Logger.getLogger("FertigkeitenBahnCTest"));
    }

    /**
     * Bricht einen Stein und sagt, ob die Fertigkeitswache ihn vormerkt - mit Kettenanteil
     * 100 (wie ketten-lohn-prozent in der Vorgabe) und dem gegebenen Zusatzblock-Zustand.
     */
    private static boolean vorgemerktNachAbbau(boolean zusatzblock) {
        Serverprobe.einmalSetzen();
        Serverprobe.keineWeltenMehr();
        World welt = Serverprobe.welt(WELT, new Steinwelt());
        var uhr = new SpielzeitbuchTest.StellUhr(Instant.parse("2026-12-11T12:00:00Z"));
        Verdienstwerte v = VerdienstbuchTest.werte(Verdienstwerte.VORGABE_TAGESDECKEL);
        Logger log = Logger.getLogger("FertigkeitenBahnCTest");
        var buch = new Verdienstbuch(new SpeicherKasse(0L, uhr), VerdienstbuchTest.stand(v),
                uhr, log);
        Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(39))
                .inWelt(welt);
        SpeicherBerufe berufe = new SpeicherBerufe();
        berufe.waehle(new Berufsablage.Antrag(anna.kennung(), "bergmann", uhr.instant()),
                Berufsstand.leer(anna.kennung()));
        var wache = new Verdienstwache((was, abstand) -> () -> { }, buch,
                new SpeicherBlockmarken(), berufe, VerdienstbuchTest.stand(v), Set.of(WELT),
                "", Sprachprobe.spracheAusDemJar(), log);
        Fertigkeitswache f = fertigkeitswache(sicherDoppelt(), new SpeicherFertigkeiten());
        wache.setzeFertigkeiten(f);
        wache.setzeKettenanteil(wer -> 100);
        wache.setzeZusatzblock(wer -> zusatzblock);
        wache.beimAbbauen(new BlockBreakEvent(welt.getBlockAt(7, 71, 13), anna.spieler()));
        assertEquals(40L, buch.rest(anna.kennung()), "der Stein zahlt - die Zaehlstelle lief");
        return f.vorgemerkt(new Blockort(WELT, 7, 71, 13));
    }

    @Test
    @DisplayName("39c-p5 Zusatzblock einer Kette mit ketten-lohn-prozent 100 wird NICHT"
            + " vorgemerkt; der Hand-Block (Gegenprobe) wird es")
    void zusatzblockNieVorgemerkt() throws Exception {
        assertFalse(vorgemerktNachAbbau(true), "Kette und Doppel stapelten sich");
        assertTrue(vorgemerktNachAbbau(false), "Gegenprobe: ohne Kette gilt der Wurf");
        // Anschluss (Regel ohne Anschluss): der Zustand kommt aus dem Kettenabbau.
        String plugin = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertTrue(plugin.contains(
                "verdienstwache.setzeZusatzblock(kettenabbau::imEigenenAbbau);"),
                "Verdienstwache fragt den Kettenabbau nicht");
    }

    @Test
    @DisplayName("42j-n4 Fertigkeitskurve: das Plugin schreibt sie an EINER Stelle, beim Start"
            + " UND beim Neuladen, in der Reihenfolge basis/zuwachs/hoechststufe")
    void kurveAngeschlossen() throws Exception {
        // Alle drei Werte verschieden: ein Vertauschen in kurve() faellt auf.
        assertEquals(new de.freimarken.kern.Fertigkeitsablage.Kurve(7, 3, 9),
                new Fertigkeitswerte(true, Map.of(), 7, 3, 9, Map.of()).kurve());
        String plugin = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int lesen = plugin.indexOf("Fertigkeitsliste.ausKonfiguration(datei, berufe);");
        int schreiben = plugin.indexOf("schreibeFertigkeitskurve(liste.werte());");
        assertTrue(lesen > 0 && schreiben > lesen, "uebernimmFertigkeiten schreibt die Kurve nicht");
        // Genau zwei Treffer: die Methode selbst und EIN Aufruf.
        assertEquals(3, plugin.split("schreibeFertigkeitskurve\\(", -1).length,
                "nur EINE Schreibstelle");
        // Die Ablage steht, BEVOR der Start die Kurve liest - sonst schriebe er nie.
        int ablage = plugin.indexOf("fertigkeitsablage = ablage;");
        int start = plugin.indexOf("uebernimmFertigkeiten(getConfig(), true);");
        assertTrue(ablage > 0 && start > ablage, "Ablage erst nach dem Start-Lesen");
        assertTrue(plugin.contains("antwort.addAll(uebernimmFertigkeiten(datei, false));"),
                "Neuladen liest die Fertigkeiten nicht");
    }

    @Test
    @DisplayName("39c-p6 Dupe-Riegel: je eine Bedingung gekippt, die anderen halten")
    void dupeRiegel() {
        UUID bert = UUID.fromString("00000000-0000-0000-0000-000000003922");
        assertTrue(Fertigkeitswache.verdoppeln(ANNA, 5L, ANNA, 5L, false), "Grundfall");
        assertFalse(Fertigkeitswache.verdoppeln(ANNA, 5L, bert, 5L, false), "anderer Spieler");
        assertFalse(Fertigkeitswache.verdoppeln(ANNA, 5L, ANNA, 6L, false), "anderer Tick");
        assertFalse(Fertigkeitswache.verdoppeln(ANNA, 5L, ANNA, 5L, true), "Behutsamkeit");
        assertFalse(Fertigkeitswache.verdoppeln(ANNA, 5L, null, 5L, false), "Trichter");
        assertFalse(Fertigkeitswache.verdoppeln(null, 5L, ANNA, 5L, false), "keine Vormerkung");
        // Die Wache fragt GENAU diese Stelle.
        Fertigkeitswache f = fertigkeitswache(sicherDoppelt(), new SpeicherFertigkeiten());
        f.merkeBlock(new Blockort(WELT, 1, 2, 3), ANNA);
        assertTrue(f.vorgemerkt(new Blockort(WELT, 1, 2, 3)));
        assertFalse(f.vorgemerkt(new Blockort(WELT, 1, 2, 4)));
    }

    @Test
    @DisplayName("39c-p7 Meisterbuch: die Berufseite zeigt den Fertigkeitsstand aus derselben"
            + " Rechnung wie /beruf fertigkeiten; ohne Stand kein Eintrag")
    void meisterbuchZeigtFertigkeit() throws Exception {
        Fertigkeitswerte w = new Fertigkeitswerte(true, Map.of(Taetigkeit.ABBAUEN, 1), 100, 50,
                100, Map.of("bergmann", List.of(new Fertigkeitswerte.Faehigkeit(
                        Fertigkeitsart.DOPPELTER_ERTRAG, true, 1, 250, 0, 1000,
                        List.of(VerdienstbuchTest.STEIN))), "holzfaeller", List.of()));
        SpeicherFertigkeiten ablage = new SpeicherFertigkeiten();
        ablage.addiere(ANNA, "bergmann", 150L);
        Map<String, Figurmenue.Meisterfertigkeit> je = fertigkeitswache(w, ablage)
                .fuerMenue(ANNA, List.of("bergmann", "holzfaeller"));
        assertEquals(new Figurmenue.Meisterfertigkeit(1, 150L, 250L, false,
                "Doppelter Ertrag 25 %"), je.get("bergmann"));
        assertEquals(new Figurmenue.Meisterfertigkeit(0, 0L, 100L, false,
                "noch keine Faehigkeit"), je.get("holzfaeller"));

        var beruf = new Figurmenue.Meisterberuf("bergmann", "Bergmann", 0, "-", 0, List.of());
        Menuetafel mit = Figurmenue.berufseite(new Figurmenue.Meisterlage("zunftmeister",
                List.of(beruf), je), "bergmann");
        Menuetafel.Eintrag e = mit.eintraege().stream().filter(x -> x.fach() == 20)
                .findFirst().orElse(null);
        assertNotNull(e, mit.toString());
        assertEquals(MenueSatz.MB_FERTIG_ERKLAERUNG, e.erklaerung());
        assertEquals("250", e.einsatz().werte().get("bis"));
        assertEquals("Doppelter Ertrag 25 %", e.einsatz().werte().get("faehigkeiten"));
        Menuetafel ohne = Figurmenue.berufseite(new Figurmenue.Meisterlage("zunftmeister",
                List.of(beruf)), "bergmann");
        assertTrue(ohne.eintraege().stream().noneMatch(x -> x.fach() == 20), ohne.toString());
        // Anschluss: meisterlage fuellt den Stand aus der Fertigkeitswache.
        String befehle = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/BerufeBefehle.java"));
        assertTrue(befehle.contains("fertig = f.fuerMenue(wer,")
                && befehle.contains(
                        "new Figurmenue.Meisterlage(figur, List.copyOf(berufe), fertig)"),
                "Meisterlage ohne Fertigkeiten");
    }

    @Test
    @DisplayName("39c-p8 Jede Faehigkeit der Vorgabe hat fuer ihr Material einen Lohnsatz ihres"
            + " Berufs - sonst faellt nie ein Wurf")
    void jedesMaterialHatLohn() throws Exception {
        YamlConfiguration d = jar();
        var verzeichnis = Berufsliste.listeAus(d.getConfigurationSection(
                Berufswerte.PFAD_LISTE)).verzeichnis();
        Lohntafel loehne = Wirtschaftsliste.ausKonfiguration(d, verzeichnis).werte()
                .verdienst().loehne();
        List<String> ohne = new ArrayList<>();
        Fertigkeitswerte.VORGABE.berufe().forEach((beruf, liste) -> {
            for (Fertigkeitswerte.Faehigkeit f : liste) {
                for (String m : f.materialien()) {
                    boolean satz = false;
                    for (Taetigkeit t : Taetigkeit.values()) {
                        satz |= beruf.equals(de.freimarken.kern.Fertigkeitsregel
                                .erfahrungsberuf(loehne, Set.of(beruf), t, m, b -> b));
                    }
                    if (!satz) {
                        ohne.add(beruf + "/" + m);
                    }
                }
            }
        });
        assertEquals(List.of(), ohne);
        // Und die Grundberufe der Datei sind genau die der Vorgabe: kein Abschnitt klagt.
        assertEquals(List.of(), Fertigkeitsliste.ausKonfiguration(d, verzeichnis).klagen());
    }

    @Test
    @DisplayName("39c-p9 Unbekannter Schluessel unter fertigkeiten.berufe klagt und faellt weg;"
            + " ein fehlender Grundberuf steht im Bericht")
    void unbekannterBeruf() throws Exception {
        YamlConfiguration d = jar();
        d.set("fertigkeiten.berufe.holzfaellr", d.getList("fertigkeiten.berufe.holzfaeller"));
        d.set("fertigkeiten.berufe.bergmann", null);
        Fertigkeitsliste.Ergebnis e = Fertigkeitsliste.ausKonfiguration(d, Berufsliste.listeAus(
                d.getConfigurationSection(Berufswerte.PFAD_LISTE)).verzeichnis());
        assertEquals(1, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).startsWith("fertigkeiten.berufe.holzfaellr ist kein"
                + " Grundberuf"), e.klagen().get(0));
        assertFalse(e.werte().berufe().containsKey("holzfaellr"));
        assertTrue(e.bericht().stream().anyMatch(z -> z.startsWith(
                "fertigkeiten.berufe.bergmann steht nicht in deiner config.yml")),
                e.bericht().toString());
    }
}
