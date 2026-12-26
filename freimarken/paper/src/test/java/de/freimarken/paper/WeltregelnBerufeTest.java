package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Blockort;
import de.freimarken.kern.SpeicherBlockmarken;
import de.freimarken.kern.Verdienstwerte;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Weltregeln der Berufe und Seehandel [J44, Entscheid 12.12.2026]: Der Kolben nimmt die
 * Marke mit, der Generator formt markiert, und eine Seehandelsfahrt zahlt nur zwischen zwei
 * Haefen mit Ladung.
 */
class WeltregelnBerufeTest {

    private static final String HOCHWALD = "freimarken:hochwald";
    private static final String FREMD = "freimarken:anderswo";

    private SpeicherBlockmarken marken;
    private Setzwache wache;

    @BeforeEach
    void vorher() {
        marken = new SpeicherBlockmarken();
        wache = new Setzwache(marken, Set.of(HOCHWALD), (wer, art, neu) -> { },
                art -> false);
    }

    private static Blockort ort(int x, int y, int z) {
        return new Blockort(HOCHWALD, x, y, z);
    }

    @Test
    @DisplayName("44j-5 Ein geschobener MARKIERTER Block nimmt seine Marke mit")
    void kolbenNimmtMarkeMit() {
        marken.markiere(ort(0, 64, 0));

        assertEquals(1, wache.verschoben(List.of(ort(0, 64, 0)), BlockFace.EAST));

        assertTrue(marken.istMarkiert(ort(1, 64, 0)), "der Zielort ist jetzt gesetzt");
        assertTrue(marken.istMarkiert(ort(0, 64, 0)), "die alte Marke bleibt");
    }

    @Test
    @DisplayName("44j-6 Ein geschobener GEWACHSENER Block bleibt unmarkiert")
    void kolbenLaesstGewachsenes() {
        assertEquals(0, wache.verschoben(List.of(ort(0, 64, 0)), BlockFace.EAST));

        assertFalse(marken.istMarkiert(ort(1, 64, 0)));
    }

    @Test
    @DisplayName("44j-7 Reihe: erst alle Herkunftsmarken lesen, dann markieren")
    void kolbenReiheInJederReihenfolge() {
        // A (gesetzt) bei x=0 schiebt B (gewachsen) bei x=1: A landet auf 1, B auf 2.
        marken.markiere(ort(0, 64, 0));
        wache.verschoben(List.of(ort(0, 64, 0), ort(1, 64, 0)), BlockFace.EAST);
        assertTrue(marken.istMarkiert(ort(1, 64, 0)));
        assertFalse(marken.istMarkiert(ort(2, 64, 0)), "B war gewachsen und bleibt es");

        // Dieselbe Reihe in umgekehrter Liste - das Ergebnis haengt nicht daran.
        SpeicherBlockmarken andere = new SpeicherBlockmarken();
        Setzwache zweite = new Setzwache(andere, Set.of(HOCHWALD), (wer, art, neu) -> { },
                art -> false);
        andere.markiere(ort(0, 64, 0));
        zweite.verschoben(List.of(ort(1, 64, 0), ort(0, 64, 0)), BlockFace.EAST);
        assertFalse(andere.istMarkiert(ort(2, 64, 0)));
    }

    @Test
    @DisplayName("44j-8 Ziehen: der Block wandert ZUM Kolben (Gegenrichtung)")
    void kolbenZiehen() {
        // Der Klebekolben steht bei x=0 und zeigt nach Osten; der gezogene Block liegt bei
        // x=2 und wandert auf x=1 - die Wache bekommt die GEGENRICHTUNG herein.
        marken.markiere(ort(2, 64, 0));

        wache.verschoben(List.of(ort(2, 64, 0)), BlockFace.EAST.getOppositeFace());

        assertTrue(marken.istMarkiert(ort(1, 64, 0)));
        assertFalse(marken.istMarkiert(ort(3, 64, 0)));
    }

    @Test
    @DisplayName("44j-9 Fremde Welt: der Kolben markiert nichts")
    void kolbenFremdeWelt() {
        Blockort fremd = new Blockort(FREMD, 0, 64, 0);
        marken.markiere(fremd);

        assertEquals(0, wache.verschoben(List.of(fremd), BlockFace.UP));
        assertFalse(marken.istMarkiert(new Blockort(FREMD, 0, 65, 0)));
    }

    @Test
    @DisplayName("44j-10 Der Generator formt markiert - nur was in der Liste steht")
    void generatorFormtMarkiert() {
        Verdienstwerte werte = Verdienstwerte.VORGABE;
        wache.gibGeneratorfrage(art -> werte.istGeneratorblock(art.name().toLowerCase(java.util.Locale.ROOT)));

        assertTrue(wache.geformt(ort(5, 10, 5), Material.COBBLESTONE));
        assertTrue(marken.istMarkiert(ort(5, 10, 5)));
        assertFalse(wache.geformt(ort(5, 10, 5), Material.COBBLESTONE),
                "die Marke stand schon - der naechste Brocken zahlt auch nicht");
        assertFalse(wache.geformt(ort(6, 10, 5), Material.SNOW), "Schnee ist kein Generator");
        assertFalse(marken.istMarkiert(ort(6, 10, 5)));
        assertFalse(wache.geformt(new Blockort(FREMD, 5, 10, 5), Material.STONE));
    }

    @Test
    @DisplayName("44j-11 Leere Generatorliste: die Regel ist aus")
    void generatorLeereListe() {
        Verdienstwerte werte = Verdienstwerte.VORGABE.mitGenerator(Set.of());
        wache.gibGeneratorfrage(art -> werte.istGeneratorblock(art.name().toLowerCase(java.util.Locale.ROOT)));

        assertFalse(wache.geformt(ort(5, 10, 5), Material.COBBLESTONE));
        assertFalse(marken.istMarkiert(ort(5, 10, 5)));
        assertTrue(Verdienstwerte.VORGABE.generator().containsAll(
                Set.of("cobblestone", "stone", "basalt", "obsidian")));
    }

    @Test
    @DisplayName("44j-12 Die drei neuen Haken laufen auf MONITOR und lassen Abgebrochenes aus")
    void monitor() throws ReflectiveOperationException {
        for (var haken : List.of(
                Setzwache.class.getMethod("beimKolbenSchieben", BlockPistonExtendEvent.class),
                Setzwache.class.getMethod("beimKolbenZiehen", BlockPistonRetractEvent.class),
                Setzwache.class.getMethod("beimFormen", BlockFormEvent.class))) {
            EventHandler a = haken.getAnnotation(EventHandler.class);
            assertNotNull(a, haken.getName());
            assertEquals(EventPriority.MONITOR, a.priority(), haken.getName());
            assertTrue(a.ignoreCancelled(), haken.getName());
        }
    }

    // ---- Seehandel ----

    private static final UUID ANNA = new UUID(0L, 44L);
    private static final Instant T0 = Instant.parse("2026-12-12T20:00:00Z");

    private static Seehandel.Werte werte(boolean an, int abstand) {
        return new Seehandel.Werte(an, 64, abstand, 10, List.of(
                new Seehandel.Hafen("nord", "hafenwerder", 0, 0, 16),
                new Seehandel.Hafen("sued", "hafenwerder", 0, 1_000, 16),
                new Seehandel.Hafen("nah", "hafenwerder", 0, 100, 16)));
    }

    private static Seehandel handel(Seehandel.Werte w) {
        return new Seehandel(() -> w, name -> "freimarken:" + name);
    }

    @Test
    @DisplayName("44j-13 Beladen von Hafen zu Hafen: eine Fahrt zahlt")
    void seehandelFahrt() {
        Seehandel h = handel(werte(true, 300));
        String welt = "freimarken:hafenwerder";

        assertNull(h.beobachte(ANNA, welt, 3, 2, 64, T0), "ablegen zahlt nicht");
        assertTrue(h.faehrt(ANNA));
        assertNull(h.beobachte(ANNA, welt, 0, 500, 64, T0), "auf See zahlt nichts");
        Seehandel.Hafen ziel = h.beobachte(ANNA, welt, 1, 998, 70, T0.plusSeconds(90));
        assertNotNull(ziel);
        assertEquals("sued", ziel.name());
    }

    @Test
    @DisplayName("44j-14 Ohne Ladung, zu nah, zu frueh, ausgestiegen oder aus: kein Lohn")
    void seehandelRiegel() {
        String welt = "freimarken:hafenwerder";
        Seehandel h = handel(werte(true, 300));
        h.beobachte(ANNA, welt, 0, 0, 64, T0);
        assertNull(h.beobachte(ANNA, welt, 0, 1_000, 63, T0), "zu wenig Ladung beim Anlegen");

        Seehandel nah = handel(werte(true, 300));
        nah.beobachte(ANNA, welt, 0, 0, 64, T0);
        assertNull(nah.beobachte(ANNA, welt, 0, 100, 64, T0), "100 Bloecke sind zu nah");

        Seehandel pendel = handel(werte(true, 300));
        pendel.beobachte(ANNA, welt, 0, 0, 64, T0);
        assertNotNull(pendel.beobachte(ANNA, welt, 0, 1_000, 64, T0));
        assertNull(pendel.beobachte(ANNA, welt, 0, 0, 64, T0.plus(Duration.ofMinutes(9))),
                "Abklingzeit");
        assertNotNull(pendel.beobachte(ANNA, welt, 0, 1_000, 64,
                T0.plus(Duration.ofMinutes(20))), "nach der Abklingzeit wieder");

        Seehandel aus = handel(werte(false, 300));
        aus.beobachte(ANNA, welt, 0, 0, 64, T0);
        assertNull(aus.beobachte(ANNA, welt, 0, 1_000, 64, T0));

        Seehandel ausgestiegen = handel(werte(true, 300));
        ausgestiegen.beobachte(ANNA, welt, 0, 0, 64, T0);
        ausgestiegen.vergiss(ANNA);
        assertNull(ausgestiegen.beobachte(ANNA, welt, 0, 1_000, 64, T0));

        Seehandel andereWelt = handel(werte(true, 300));
        andereWelt.beobachte(ANNA, welt, 0, 0, 64, T0);
        assertNull(andereWelt.beobachte(ANNA, "freimarken:hochwald", 0, 1_000, 64, T0));
    }

    @Test
    @DisplayName("44j-15 Der Leser nimmt Haefen und beklagt kaputte Zeilen")
    void seehandelLeser() {
        YamlConfiguration datei = new YamlConfiguration();
        datei.set("seehandel.an", true);
        datei.set("seehandel.mindest-ladung", 32);
        datei.set("seehandel.mindest-abstand", 400);
        datei.set("seehandel.abklingzeit-minuten", 5);
        datei.set("seehandel.haefen.nordkai.welt", "hafenwerder");
        datei.set("seehandel.haefen.nordkai.x", 10);
        datei.set("seehandel.haefen.nordkai.z", -20);
        datei.set("seehandel.haefen.kaputt.welt", "hafenwerder");

        Seehandel.Ergebnis e = Seehandel.ausKonfiguration(datei);

        assertEquals(new Seehandel.Werte(true, 32, 400, 5, List.of(
                new Seehandel.Hafen("nordkai", "hafenwerder", 10, -20, 16))), e.werte());
        assertEquals(1, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).contains("seehandel.haefen.kaputt"));
        assertEquals(List.of(), Seehandel.neuladezeilen(e.werte(), e.werte()));
        assertEquals(List.of("seehandel.an: false -> true",
                        "seehandel.mindest-ladung: 64 -> 32",
                        "seehandel.mindest-abstand: 300 -> 400",
                        "seehandel.abklingzeit-minuten: 10 -> 5",
                        "seehandel.haefen: 0 -> 1 Haefen (geaendert)"),
                Seehandel.neuladezeilen(Seehandel.Werte.VORGABE, e.werte()));
    }

    @Test
    @DisplayName("44j-16 Die ausgelieferte config.yml traegt Seehandel und Generator")
    void ausgelieferteDatei() throws Exception {
        YamlConfiguration datei = new YamlConfiguration();
        try (var rein = WeltregelnBerufeTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(rein);
            datei.loadFromString(new String(rein.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
        }
        Seehandel.Ergebnis e = Seehandel.ausKonfiguration(datei);
        assertEquals(List.of(), e.klagen());
        assertEquals(Seehandel.Werte.VORGABE, e.werte());
        assertEquals(List.of("cobblestone", "stone", "basalt", "obsidian"),
                datei.getStringList("verdienst.generator"));
        assertEquals(15_000, datei.getInt("verdienst.loehne.reeder.ereignis.seehandel"));
        assertEquals(8_000, datei.getInt("verdienst.loehne.reeder.ereignis.bootsrennen"));
        assertEquals(5_000, datei.getInt("verdienst.loehne.architekt.ereignis.auftragsbau"));
        assertTrue(datei.getInt("verdienst.loehne.architekt.ereignis.auftragsbau")
                < datei.getInt("auftraege.gebuehr-mindestens") * 100,
                "Auftragsbau-Lohn unter der Mindestgebuehr - sonst lohnt die Zweitkonto-Schleife");
    }

    @Test
    @DisplayName("44j-23 Vorratshaltung ausgeliefert und verdrahtet: Lohn des Muellers unter"
            + " der Mindestgebuehr, Vorratsliste gueltig, Erfuellungshaken im Plugin")
    void vorratshaltung() throws Exception {
        YamlConfiguration datei = new YamlConfiguration();
        try (var rein = WeltregelnBerufeTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(rein);
            datei.loadFromString(new String(rein.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
        }
        assertTrue(de.freimarken.kern.Verdienstwerte.EREIGNISSE.contains("vorratshaltung"));
        int lohn = datei.getInt("verdienst.loehne.mueller.ereignis.vorratshaltung");
        assertEquals(4_000, lohn);
        assertTrue(lohn < datei.getInt("auftraege.gebuehr-mindestens") * 100,
                "Vorrats-Lohn unter der Mindestgebuehr - sonst lohnt die Zweitkonto-Schleife");
        List<String> vorrat = datei.getStringList("verdienst.vorrat");
        assertEquals(new java.util.TreeSet<>(de.freimarken.kern.Verdienstwerte.VORGABE_VORRAT),
                new java.util.TreeSet<>(vorrat), "Datei und Programmvorgabe gleich");
        for (String ware : vorrat) {
            assertEquals(null, Verdienstliste.warumKeinMaterial(ware), ware);
        }
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        for (String aufruf : List.of("auftragsbuch.gibErfuellungshaken(",
                "istVorratsauftrag(a.muster())", "\"vorratshaltung\"",
                ".istVorratsware(")) {
            assertTrue(plugin.contains(aufruf), "fehlt im Plugin: " + aufruf);
        }
    }

    @Test
    @DisplayName("44j-20 Die Haken sind verdrahtet - Plugin und Regatta-Abrechnung")
    void verdrahtet() {
        // Alle Haken haben einen stummen Rueckfall; ohne Anschluss waere jede Regel
        // gruen geprueft und wirkungslos (Lehre regel-ohne-anschluss).
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        for (String aufruf : List.of("setzwache.gibGeneratorfrage(",
                "rennleitung.gibRennlohn(", "auftragsbuch.gibAbnahmehaken(",
                "richteSeehandelEin();", "uebernimmSeehandel(getConfig())",
                "\"bootsrennen\"", "\"auftragsbau\"", "\"seehandel\"")) {
            assertTrue(plugin.contains(aufruf), "fehlt im Plugin: " + aufruf);
        }
        String renn = Quellen.text(Quellen.ordner().resolve("Rennleitung.java"));
        int ab = renn.indexOf("case ABGERECHNET ->");
        int bis = renn.indexOf("case ERSTATTET ->", ab);
        assertTrue(ab > 0 && bis > ab, "Abrechnungszweig nicht gefunden");
        assertTrue(renn.substring(ab, bis).contains("rennlohn.accept("),
                "der Rennlohn haengt im Zweig ABGERECHNET");
        assertFalse(renn.substring(bis).contains("rennlohn.accept("),
                "kein Rennlohn bei Erstattung");
    }
}
