package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import de.freimarken.kern.Rennwerte;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Rennen mit eigenem Pferd und Stall-Neuladen [C10]. */
class RennenBahnCTest {

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration datei = new YamlConfiguration();
        try {
            datei.loadFromString(text);
        } catch (Exception fehler) {
            throw new AssertionError(fehler);
        }
        return datei;
    }

    private static Rennliste.Ergebnis rennen(String text) {
        return Rennliste.ausKonfiguration(yaml(text), Map.of("altfurt", 800),
                Kosmetikwerte.VORGABE);
    }

    @Test
    @DisplayName("31ql - rennen.pferd: Bonus ausserhalb der Grenzen -> Klage und Vorgabe;"
            + " fehlt er, gilt die Vorgabe ohne Klage; 0 schaltet ab; das Jar liefert die"
            + " Vorgabe 0.225 mit +0.025")
    void rennlisteBonus() {
        Rennliste.Ergebnis falsch = rennen("""
                rennen:
                  pferd: { tempo: 0.225, sprung: 0.45, leben: 20, eigen-bonus-je-stufe: 0.2,\
                 eigen-bonus-hoechstens: -1 }
                """);
        String klagen = String.join("\n", falsch.klagen());
        assertTrue(klagen.contains("rennen.pferd.eigen-bonus-je-stufe ist 0.2"), klagen);
        assertTrue(klagen.contains("rennen.pferd.eigen-bonus-hoechstens ist -1"), klagen);
        assertEquals(Rennwerte.Pferd.VORGABE, falsch.werte().pferd());

        Rennliste.Ergebnis alt = rennen("""
                rennen:
                  pferd: { tempo: 0.3, sprung: 0.45, leben: 20 }
                """);
        assertTrue(alt.klagen().stream().noneMatch(k -> k.contains("eigen-bonus")),
                alt.klagen().toString());
        assertEquals(0.025, alt.werte().pferd().eigenBonusHoechstens(), 1e-9);

        Rennliste.Ergebnis aus = rennen("""
                rennen:
                  pferd: { tempo: 0.225, sprung: 0.45, leben: 20, eigen-bonus-je-stufe: 0,\
                 eigen-bonus-hoechstens: 0 }
                """);
        assertEquals(new Rennwerte.Pferd(0.225, 0.45, 20.0, 0.0, 0.0), aus.werte().pferd());

        var datei = Sprachprobe.class.getResourceAsStream("/config.yml");
        YamlConfiguration jar = YamlConfiguration.loadConfiguration(
                new java.io.InputStreamReader(datei, java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(Rennwerte.Pferd.VORGABE, Rennliste.ausKonfiguration(jar,
                Map.of("altfurt", 800), Kosmetikwerte.VORGABE).werte().pferd());
    }

    @Test
    @DisplayName("31qm - stall.tierarzt: Sprung ueber Faktor 2 ohne Bestaetigung -> Klage und"
            + " Vorgabe; mit stall-tierarzt bzw. stall-tierarzt-je-stufe gilt er")
    void tierarztSprung() {
        Stallliste.Ergebnis ohne = Stallliste.ausKonfiguration(yaml("""
                stall:
                  tierarzt: { grund: 5000, je-stufe: 2000 }
                """));
        String klagen = String.join("\n", ohne.klagen());
        assertTrue(klagen.contains("stall.tierarzt.grund ist 5000, ausgeliefert sind 1000"),
                klagen);
        assertTrue(klagen.contains("wirtschaft.sprung-bestaetigt.stall-tierarzt: "), klagen);
        assertTrue(klagen.contains("stall.tierarzt.je-stufe ist 2000, ausgeliefert sind 400"),
                klagen);
        assertEquals(1000L, ohne.werte().tierarztGrund());
        assertEquals(400L, ohne.werte().tierarztJeStufe());

        Stallliste.Ergebnis mit = Stallliste.ausKonfiguration(yaml("""
                stall:
                  tierarzt: { grund: 5000, je-stufe: 2000 }
                wirtschaft:
                  sprung-bestaetigt:
                    stall-tierarzt: "1000 -> 5000"
                    stall-tierarzt-je-stufe: "400 -> 2000"
                """));
        assertTrue(mit.klagen().stream().noneMatch(k -> k.contains("tierarzt")),
                mit.klagen().toString());
        assertEquals(5000L, mit.werte().tierarztGrund());
        assertEquals(2000L, mit.werte().tierarztJeStufe());
    }

    @Test
    @DisplayName("31qn - Neuladen: Stallliste.neuladezeilen nennt Stufenpreis je Eigenschaft"
            + " und Tierarzt, und das Plugin gibt sie in die Antwort")
    void neuladezeilenInDieAntwort() {
        Pferdewerte v = Pferdewerte.VORGABE;
        Map<Pferdestand.Eigenschaft, Long> stufen = new EnumMap<>(v.stufenpreis());
        stufen.put(Pferdestand.Eigenschaft.TEMPO, 5000L);
        Pferdewerte neu = new Pferdewerte(v.an(), v.kaufpreis(), v.stufenHoechstens(),
                v.stufe0(), v.stufe5(), stufen, v.ruestung(), v.felle(), v.abzeichen(), 1500L,
                v.tierarztJeStufe(), v.umbenennen(), v.reichweite());
        Begleiterwache.Rufwerte r = Begleiterwache.Rufwerte.VORGABE;
        assertEquals(List.of("Neu geladen: stall.stufenpreis.tempo 4000 -> 5000.",
                "Neu geladen: stall.tierarzt 1000 + 400 -> 1500 + 400."),
                Stallliste.neuladezeilen(v, neu, r, r));
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertTrue(plugin.contains("geaendert.addAll(uebernimmBahnC(getConfig()));"),
                "die Stallzeilen erreichen die Neulade-Antwort nicht");
        assertTrue(plugin.contains("antwort.addAll(uebernimmStall(datei, false));"),
                "uebernimmBahnC gibt die Stallzeilen nicht weiter");
        assertTrue(plugin.contains("antwort.addAll(Stallliste.antwort(pferdewerte, rufwerte,"
                + " liste));"), "uebernimmStall gibt die Antwort nicht zurueck");

        // Die Antwort: das Jar zur Vorgabe sagt NICHTS (die Startberichtzeilen gehoeren
        // nicht hinein), eine Klage steht darin.
        var datei = Sprachprobe.class.getResourceAsStream("/config.yml");
        YamlConfiguration jar = YamlConfiguration.loadConfiguration(
                new java.io.InputStreamReader(datei, java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(List.of(), Stallliste.antwort(v, r, Stallliste.ausKonfiguration(jar)));
        jar.set("stall.tierarzt.grund", 5000);
        List<String> mitKlage = Stallliste.antwort(v, r, Stallliste.ausKonfiguration(jar));
        assertEquals(1, mitKlage.size(), mitKlage.toString());
        assertTrue(mitKlage.get(0).startsWith("stall.tierarzt.grund ist 5000"), mitKlage.get(0));
    }

    @Test
    @DisplayName("31qp - angeschlossen: richteBahnCEin gibt der Rennleitung den Stall, und das"
            + " Rennpferd und seine Stufe gehen an Werft und Buch")
    void angeschlossen() {
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int ein = plugin.indexOf("private void richteBahnCEin()");
        int aus = plugin.indexOf("private List<String> uebernimmBahnC(");
        assertTrue(ein > 0 && aus > ein);
        assertTrue(plugin.substring(ein, aus).contains("rennleitung.gibStall(stall::stand,"),
                "der Stall erreicht die Rennleitung nicht");
        String leitung = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Rennleitung.java"));
        int boot = leitung.indexOf("private boolean setzeInsBoot(");
        String rumpf = leitung.substring(boot, leitung.indexOf("\n    }\n", boot));
        assertTrue(rumpf.contains("begleiterHeim.accept(wer.getUniqueId());"), rumpf);
        assertTrue(rumpf.contains("fahrt.pferdStufe = rennpferd.stufe();"), rumpf);
        assertTrue(rumpf.contains("rennpferd.werte(), rennpferd.fell(), rennpferd.abzeichen());"),
                rumpf);
        assertTrue(leitung.contains("buch.ziel(fahrt.spieler, fahrt.strecke, zeit,"
                + "\n                fahrt.pferdStufe);"), "die Stufe erreicht das Buch nicht");
    }

    @Test
    @DisplayName("31qo - Pferderennstart: der Stand des eigenen Pferdes wird gefragt, und der"
            + " eigene Begleiter geht heim")
    void rennstartSchicktBegleiterHeim() {
        LeihrennenTest.Aufbau a = new LeihrennenTest().new Aufbau();
        List<UUID> gefragt = new ArrayList<>();
        List<UUID> heim = new ArrayList<>();
        a.leitung.gibStall(wer -> {
            gefragt.add(wer);
            return Optional.of(Pferdestand.neu(wer, "black", "none",
                    Instant.parse("2026-12-09T12:00:00Z")));
        }, heim::add);
        LeihrennenTest.Flieger reiter = a.flieger(1, 203.5, -59, 3.5);
        a.leitung.starte(reiter.spieler(), "koppel");
        assertTrue(a.leitung.faehrt(reiter.kennung()));
        assertEquals(List.of(reiter.kennung()), heim);
        assertEquals(List.of(reiter.kennung()), gefragt);
    }
}
