package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reste [08.12.2026, Bahn F5]: der Team-Zweig {@code /freimarken werkzeug}, der Mietsatz
 * beim Beitritt mit Steuerschuld.
 */
@DisplayName("Bahn F5: Team-Zweig Werkzeug, Mietsatz beim Beitritt")
class BahnF5Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000f5");

    private final List<String> gerufen = new ArrayList<>();
    private final List<LogRecord> protokoll = Collections.synchronizedList(new ArrayList<>());

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    // === Der Baum ===========================================================

    private Befehlsprobe baum() {
        return new Befehlsprobe(List.of(new BundBefehle(Sprachprobe.spracheAusDemJar(),
                new BundBefehle.Stand("0.1.0", "25", "1.21.4", false),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                Commands.literal("spielzeit"), Commands.literal("blockbuch"),
                Commands.literal("chronik"), null, null, null, null, null, null, null,
                null, null, -3, 2, null).werkzeugEinhaengen(new BundBefehle.Werkzeugzweig() {
                    @Override
                    public void tue(Audience empfaenger, String wer, boolean ersetzen,
                                    String spieler, String art) {
                        gerufen.add((ersetzen ? "ersetzen:" : "geben:") + wer + ":" + spieler
                                + ":" + art);
                    }

                    @Override
                    public void hilfe(Audience empfaenger) {
                        gerufen.add("hilfe");
                    }
                }).freimarken()));
    }

    @Test
    @DisplayName("geben und ersetzen kommen mit Absender, Spieler und Art im Zweig an")
    void volleForm() throws CommandSyntaxException {
        Befehlsprobe baum = baum();
        Spielerprobe team = new Spielerprobe("Tilo", Spielerprobe.kennungAus(501),
                BundBefehle.RECHT_WERKZEUG);
        baum.tippe("freimarken werkzeug geben Anna laterne", team);
        baum.tippeAufDerKonsole("freimarken werkzeug ersetzen Anna sammelbeutel");
        assertEquals(List.of("geben:Tilo:Anna:laterne", "ersetzen:CONSOLE:Anna:sammelbeutel"),
                gerufen);
    }

    @Test
    @DisplayName("jede unvollstaendige Form zeigt die Benutzung; ohne Recht kein Knoten")
    void unvollstaendigUndOhneRecht() throws CommandSyntaxException {
        Befehlsprobe baum = baum();
        for (String form : List.of("freimarken werkzeug", "freimarken werkzeug geben",
                "freimarken werkzeug geben Anna", "freimarken werkzeug ersetzen",
                "freimarken werkzeug ersetzen Anna")) {
            baum.tippeAufDerKonsole(form);
        }
        assertEquals(Collections.nCopies(5, "hilfe"), gerufen);
        Spielerprobe ohneRecht = new Spielerprobe("Dora", Spielerprobe.kennungAus(502),
                BundBefehle.RECHT_VERWALTEN);
        assertThrows(CommandSyntaxException.class, () -> baum.tippe(
                "freimarken werkzeug geben Anna laterne", ohneRecht));
        assertEquals(5, gerufen.size());
    }

    // === Der Mietsatz beim Beitritt =========================================

    private Steuerwache wache(long schuld) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord eintrag) {
                protokoll.add(eintrag);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return new Steuerwache(wer -> schuld, Sprachprobe.spracheAusDemJar(), logger);
    }

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(Sprachprobe.nurText(z)).append('|'));
        return s.toString();
    }

    @Test
    @DisplayName("Schuld UND laufende Miete: Schuldsatz, dann der Mietsatz")
    void schuldUndMiete() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Steuerwache w = wache(700L);
        w.gibMietfrage(ANNA::equals);
        assertEquals(text(Steuerwache.beitrittZeilen(sprache, 700L))
                + text(Steuerwache.mieteZeilen(sprache)), text(w.zeilenBeimBeitritt(ANNA)));
    }

    @Test
    @DisplayName("Schuld ohne Miete: nur der Schuldsatz; Miete ohne Schuld: nichts")
    void nurEinesVonBeiden() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Steuerwache ohneMiete = wache(700L);
        ohneMiete.gibMietfrage(wer -> false);
        assertEquals(text(Steuerwache.beitrittZeilen(sprache, 700L)),
                text(ohneMiete.zeilenBeimBeitritt(ANNA)));
        Steuerwache ohneSchuld = wache(0L);
        ohneSchuld.gibMietfrage(wer -> true);
        assertEquals(List.of(), ohneSchuld.zeilenBeimBeitritt(ANNA));
    }

    @Test
    @DisplayName("Lesefehler der Mietfrage: WARNING, kein Wurf, der Schuldsatz kommt")
    void mietfrageGestoert() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Steuerwache w = wache(700L);
        w.gibMietfrage(wer -> {
            throw new IllegalStateException("Netz");
        });
        assertEquals(text(Steuerwache.beitrittZeilen(sprache, 700L)),
                text(w.zeilenBeimBeitritt(ANNA)));
        assertEquals(1, protokoll.size());
        assertEquals(Level.WARNING, protokoll.get(0).getLevel());
        assertTrue(protokoll.get(0).getMessage().contains("IllegalStateException"),
                protokoll.get(0).getMessage());
    }

    // === Stumpf-Satz bei Dauernutzung =======================================

    @Test
    @DisplayName("Lichttakt/Beutel: Stumpf-Satz EINMAL je Zustand; Reparatur nimmt den Merker, Stoerung sagt nichts")
    void stumpfEinmal() {
        java.util.Set<UUID> gesagt = new java.util.HashSet<>();
        assertEquals(false, Werkzeughand.stumpfEinmal(gesagt, ANNA,
                de.freimarken.kern.Werkzeugbuch.Nutzung.UNGUELTIG), "Stoerung/fremd: still");
        assertEquals(true, Werkzeughand.stumpfEinmal(gesagt, ANNA,
                de.freimarken.kern.Werkzeugbuch.Nutzung.STUMPF));
        assertEquals(false, Werkzeughand.stumpfEinmal(gesagt, ANNA,
                de.freimarken.kern.Werkzeugbuch.Nutzung.STUMPF), "nur einmal");
        assertEquals(false, Werkzeughand.stumpfEinmal(gesagt, ANNA,
                de.freimarken.kern.Werkzeugbuch.Nutzung.UNGUELTIG));
        assertEquals(false, Werkzeughand.stumpfEinmal(gesagt, ANNA,
                de.freimarken.kern.Werkzeugbuch.Nutzung.STUMPF), "Stoerung hebt den Merker nicht");
        assertEquals(false, Werkzeughand.stumpfEinmal(gesagt, ANNA,
                de.freimarken.kern.Werkzeugbuch.Nutzung.GENUTZT));
        assertEquals(true, Werkzeughand.stumpfEinmal(gesagt, ANNA,
                de.freimarken.kern.Werkzeugbuch.Nutzung.STUMPF), "nach Reparatur wieder");
    }

    @Test
    @DisplayName("Laterne und Sammelbeutel senden den Stumpf-Satz ueber die EINE Stelle in Werkzeughand")
    void stumpfVerdrahtet() {
        for (String datei : List.of("Laterne.java", "Sammelbeutel.java")) {
            String s = null;
            for (java.nio.file.Path p : Quellen.alle()) {
                if (p.getFileName().toString().equals(datei)) {
                    s = Quellen.text(p);
                }
            }
            assertTrue(s != null && s.contains("Werkzeughand.stumpfEinmal(stumpfGesagt,")
                    && s.contains("Werkzeughand.sagStumpf(p, sprache);"), datei);
        }
        // Stumpf leuchtet nicht: der Merker sperrt VOR dem Lichtpaket.
        String lat = null;
        for (java.nio.file.Path p : Quellen.alle()) {
            if (p.getFileName().toString().equals("Laterne.java")) {
                lat = Quellen.text(p);
            }
        }
        int riegel = lat.indexOf("if (stumpfGesagt.contains(id)) {");
        assertTrue(riegel > 0 && lat.indexOf("p.sendBlockChange(kopf, licht())", riegel) > riegel,
                "Stumpf-Riegel vor dem Licht");
    }

    // === Werkzeugwerte in der config ========================================

    @Test
    @DisplayName("laterne/vermesserstab/sammelbeutel: gelesen; falscher Wert -> Klage und Vorgabe; fehlt -> Vorgabe")
    void werkzeugwerteGelesen() {
        org.bukkit.configuration.file.YamlConfiguration c =
                new org.bukkit.configuration.file.YamlConfiguration();
        c.set("spezialwerkzeuge.an", true);
        c.set("spezialwerkzeuge.laterne.takt-ticks", 10);
        c.set("spezialwerkzeuge.laterne.wegweisung-abnutzung", 7);
        c.set("spezialwerkzeuge.laterne.weg-sekunden", 45);
        c.set("spezialwerkzeuge.laterne.lichtstufe", 99);
        c.set("spezialwerkzeuge.vermesserstab.rahmen-sekunden", 12);
        c.set("spezialwerkzeuge.vermesserstab.rahmen-punkte-je-seite", 3);
        c.set("spezialwerkzeuge.vermesserstab.pause", 5);
        c.set("spezialwerkzeuge.sammelbeutel.gegenstaende-je-nutzung", 64);
        Werkzeugliste.Ergebnis e = Werkzeugliste.ausKonfiguration(c);
        de.freimarken.kern.Werkzeugwerte w = e.werte();
        assertEquals(new de.freimarken.kern.Werkzeugwerte.Licht(10, 7, 45, 15), w.licht());
        assertEquals(120, w.licht().takteJeMinute());
        assertEquals(new de.freimarken.kern.Werkzeugwerte.Rahmen(12, 48, 5), w.rahmen());
        assertEquals(64, w.beutel().jeNutzung());
        String klagen = String.join("|", e.klagen());
        assertTrue(klagen.contains("spezialwerkzeuge.laterne.lichtstufe ist 99"), klagen);
        assertTrue(klagen.contains("spezialwerkzeuge.vermesserstab.rahmen-punkte-je-seite ist 3"),
                klagen);
        assertEquals(2, e.klagen().size(), klagen);
        assertTrue(String.join("|", e.bericht()).contains("Laterne (spezialwerkzeuge.laterne):"
                + " Takt 10 Ticks"), e.bericht().toString());

        org.bukkit.configuration.file.YamlConfiguration ohne =
                new org.bukkit.configuration.file.YamlConfiguration();
        ohne.set("spezialwerkzeuge.an", true);
        de.freimarken.kern.Werkzeugwerte v = Werkzeugliste.ausKonfiguration(ohne).werte();
        assertEquals(de.freimarken.kern.Werkzeugwerte.Licht.VORGABE, v.licht());
        assertEquals(de.freimarken.kern.Werkzeugwerte.Rahmen.VORGABE, v.rahmen());
        assertEquals(de.freimarken.kern.Werkzeugwerte.Beutel.VORGABE, v.beutel());
    }

    @Test
    @DisplayName("die ausgelieferte config.yml traegt genau die Vorgaben")
    void vorgabeInDerDatei() {
        org.bukkit.configuration.file.YamlConfiguration c = FaehigkeitslisteTest.datei();
        Werkzeugliste.Ergebnis e = Werkzeugliste.ausKonfiguration(c);
        assertEquals(List.of(), e.klagen());
        assertEquals(de.freimarken.kern.Werkzeugwerte.Licht.VORGABE, e.werte().licht());
        assertEquals(de.freimarken.kern.Werkzeugwerte.Rahmen.VORGABE, e.werte().rahmen());
        assertEquals(de.freimarken.kern.Werkzeugwerte.Beutel.VORGABE, e.werte().beutel());
    }

    @Test
    @DisplayName("die Verbraucher lesen die Werte, keine Konstanten mehr")
    void verbraucherLesen() {
        java.util.Map<String, List<String>> soll = java.util.Map.of(
                "Laterne.java", List.of("w.takteJeMinute()", "w.wegweisungAbnutzung()",
                        "w.wegSekunden()", "lichtwerte().lichtstufe()", "w.taktTicks()"),
                "Werkzeughand.java", List.of("r.sekunden()", "r.punkteJeSeite()",
                        "rahmenwerte().pauseSekunden()"),
                "Sammelbeutel.java", List.of("b.werte().beutel().jeNutzung()"));
        for (var eintrag : soll.entrySet()) {
            String s = null;
            for (java.nio.file.Path p : Quellen.alle()) {
                if (p.getFileName().toString().equals(eintrag.getKey())) {
                    s = Quellen.text(p);
                }
            }
            for (String stelle : eintrag.getValue()) {
                assertTrue(s != null && s.contains(stelle), eintrag.getKey() + ": " + stelle);
            }
        }
    }

    @Test
    @DisplayName("das Plugin verdrahtet Team-Zweig, Mietfrage (Bankfach, Laden UND Haus) und Stumpf-Sprache")
    void verdrahtet() {
        String s = null;
        for (java.nio.file.Path p : Quellen.alle()) {
            if (p.getFileName().toString().equals("FreimarkenPlugin.java")) {
                s = Quellen.text(p);
            }
        }
        for (String stelle : List.of(".werkzeugEinhaengen(werkzeugzweig());",
                "steuerwache.gibMietfrage(wer -> mietetLaufend(wer, bankfachBefehle, mietbuch,"
                        + " hausbuch));",
                "return (bankfach != null && !bankfach.buch().faecher(wer).isEmpty())",
                "|| (laeden != null && laeden.vertragVon(wer) != null)",
                "|| (haeuser != null && !haeuser.vertraege(wer).isEmpty());",
                "registerEvents(steuerwache, this);", "laterne.setzeSprache(() -> sprache);",
                "new Sammelbeutel(() -> werkzeugbuch,")) {
            assertTrue(s != null && s.contains(stelle), stelle);
        }
    }
}
