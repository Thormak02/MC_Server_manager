package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Proben zum Gesamtgutachten, Blick Last und Robustheit, und zum Probeserver-Startlauf
 * [08.12.2026] - je Befund eine. Wo der Weg nur mit einem Server laeuft, haelt eine
 * Quelltextzusage die Stelle fest.
 */
@DisplayName("Last und Robustheit [Gutachten 08.12.2026]")
class LastUndRobustheitTest {

    private static String quelle(String name) {
        Path datei = Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals(name))
                .findFirst().orElseThrow(() -> new AssertionError(name + " nicht gefunden"));
        return Quellen.text(datei);
    }

    /** Der Rumpf einer Methode - vom Kopf bis zur ersten Zeile mit vier Leerzeichen und }. */
    private static String rumpf(String code, String kopf) {
        int anfang = code.indexOf(kopf);
        assertTrue(anfang >= 0, kopf + " nicht gefunden");
        int ende = code.indexOf("\n    }\n", anfang);
        assertTrue(ende > anfang, "Ende von " + kopf + " nicht gefunden");
        return code.substring(anfang, ende);
    }

    private static String vorlage() throws Exception {
        try (InputStream strom = LastUndRobustheitTest.class.getClassLoader()
                .getResourceAsStream("config.yml")) {
            assertTrue(strom != null, "config.yml nicht im Klassenpfad");
            return new String(strom.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // --- hoch: das Bankfachfenster -------------------------------------------------------

    @Test
    @DisplayName("Kaemmerer: die Welt der Figur kommt ueber den Schluessel, nie ueber getWorld")
    void kaemmererFindetSeineWelt() {
        String orts = quelle("Ortsmenues.java");
        assertFalse(orts.contains("getWorld("), "Ortsmenues sucht eine Welt am Namen vorbei"
                + " am Schluessel - die Welten tragen den Namensraum, der Kaemmerer oeffnet nie");
        assertTrue(orts.contains("weltVon.apply(figur.welt())"), "Fachfenster ohne Aufloeser");
        String start = rumpf(quelle("FreimarkenPlugin.java"),
                "ortsmenues = new Ortsmenues(");
        int ende = start.indexOf("ortsfiguren = new Ortsfiguren(");
        assertTrue(ende > 0, "Start der Ortsmenues nicht gefunden");
        assertTrue(start.substring(0, ende).contains("this::eigeneWelt);"),
                "der Start gibt den Ortsmenues nicht DENSELBEN Aufloeser wie den Figuren");
    }

    // --- mittel: Speicherbetrieb ---------------------------------------------------------

    @Test
    @DisplayName("Ohne Datenbank warnt der Start fuer jede neue Ablage")
    void speicherbetriebWarntFuerJedeNeueAblage() {
        String code = quelle("FreimarkenPlugin.java");
        int anfang = code.indexOf("Keine Datenbank eingetragen");
        int ende = code.indexOf("Zum Festhalten datenbank.url");
        assertTrue(anfang > 0 && ende > anfang, "Warnblock nicht gefunden");
        String block = code.substring(anfang, ende);
        for (String wort : List.of("\"Und die BANKFAECHER:", "\"Und die BERUFSSTUFEN:",
                "\"Und die SPEZIALWERKZEUGE:", "\"Und die VERZIERUNGEN:",
                "\"Und die WERBUNG:", "\"Und der AUSBAU", "\"Und die NAMENSMERKER")) {
            assertTrue(block.contains(wort), "keine Warnzeile " + wort);
        }
        assertTrue(block.contains("Gegenstaende im Fach sind nach einem Neustart weg"),
                "die Bankfach-Zeile sagt nicht, dass GEGENSTAENDE verloren gehen");
    }

    // --- mittel: Schreiblast des Fensters ------------------------------------------------

    /** Ein Zeitplaner, der festhaelt und erst auf Zuruf ausfuehrt. */
    private static final class Plan implements Spaeter {
        final List<Long> ticks = new ArrayList<>();
        final List<Runnable> taten = new ArrayList<>();

        @Override
        public Runnable in(long t, Runnable was) {
            ticks.add(t);
            taten.add(was);
            return () -> { };
        }

        void fuehreAus(int nr) {
            taten.get(nr).run();
        }
    }

    @Test
    @DisplayName("Bankfachfenster: eine Klickflut schreibt hoechstens alle TAKT Ticks")
    void fensterDrosselt() {
        assertTrue(Bankfachfenster.TAKT > 1, "ohne Ruhe ist die Drossel keine");
        Plan plan = new Plan();
        int[] zuege = {0};
        Bankfachfenster.Drossel d = new Bankfachfenster.Drossel();
        java.util.function.BooleanSupplier zug = () -> {
            zuege[0]++;
            return true;
        };
        d.plane(plan, zug);
        d.plane(plan, zug);
        assertEquals(List.of(1L), plan.ticks, "die erste Aenderung: EIN Zug nach einem Tick");
        plan.fuehreAus(0);
        assertEquals(1, zuege[0]);
        assertEquals(List.of(1L, Bankfachfenster.TAKT), plan.ticks, "danach die Ruhe");
        for (int i = 0; i < 20; i++) {
            d.plane(plan, zug);
        }
        assertEquals(2, plan.ticks.size(), "in der Ruhe wird nichts zusaetzlich geplant");
        plan.fuehreAus(1);
        assertEquals(2, zuege[0], "was in der Ruhe kam, schreibt EIN Zug an ihrem Ende");
        assertEquals(3, plan.ticks.size());
        plan.fuehreAus(2);
        assertEquals(2, zuege[0], "ohne neue Aenderung kein Zug");
        d.plane(plan, zug);
        assertEquals(1L, plan.ticks.get(plan.ticks.size() - 1),
                "nach der Ruhe schreibt die naechste Aenderung wieder nach einem Tick");
    }

    @Test
    @DisplayName("Bankfachfenster: ein gescheiterter oder geschlossener Zug beendet die Kette")
    void fensterKetteEndet() {
        Plan plan = new Plan();
        Bankfachfenster.Drossel d = new Bankfachfenster.Drossel();
        d.plane(plan, () -> false);
        plan.fuehreAus(0);
        assertEquals(1, plan.ticks.size(), "nach einem Zug ohne Schreiben keine Ruhe");
        String code = quelle("Bankfachfenster.java");
        assertTrue(code.contains("s.drossel.plane(spaeter, () -> offen.get(s.halter.fach()) == s"
                + " && schreibe(s));"), "Klick und Ziehen planen nicht ueber die Drossel");
    }

    // --- mittel: Spezialwerkzeuge --------------------------------------------------------

    @Test
    @DisplayName("Werkzeugfunktion: erst nutze (Gueltigkeit und Abnutzung), dann die Wirkung")
    void werkzeugWirktNurNachNutze() {
        String hand = quelle("Werkzeughand.java");
        // BEIDE Funktionen [F4, Pruefer]: indexOf fand nur die erste - der Vermesserstab
        // haette ohne nutze wirken koennen, und die Probe waere gruen geblieben.
        String tor = "if (!genutzt(wer, b.nutze(wer.getUniqueId(), m, 1))) {";
        assertEquals(2, Quellen.zaehle(hand, "b.nutze("), "genau zwei Abnutzungen");
        assertEquals(2, Quellen.zaehle(hand, tor), "beide durch das Tor mit Stumpf-Satz");
        int rute = hand.indexOf(tor);
        int vermesser = hand.indexOf(tor, rute + 1);
        int rutenWirkung = hand.indexOf("wer.spawnParticle(art,");
        int stabWirkung = hand.indexOf("wer.sendActionBar(auskunft(s, grenze));");
        int rahmen = hand.indexOf("zeigeRahmen(wer, grenze, ort.getBlockY() + 1);");
        assertTrue(rute > 0 && rutenWirkung > rute && rutenWirkung < vermesser,
                "die Rute wirkt vor oder ohne nutze");
        assertTrue(stabWirkung > vermesser && rahmen > vermesser,
                "der Vermesserstab wirkt vor oder ohne nutze");
        // Die Vanilla-Schadenssperre ist nur darum gefahrlos: Der Grundstoff hat keine
        // Haltbarkeit, die Abnutzung steht allein in der Ablage.
        assertEquals("PAPER", Werkzeugschutz.WERKZEUGSTOFF.name());
        assertFalse(quelle("SchmiedBefehle.java").contains("setMaxDamage"),
                "ein Werkzeug mit Vanilla-Haltbarkeit braeuchte eine eigene Entscheidung");
    }

    // --- niedrig: Trichter ---------------------------------------------------------------

    @Test
    @DisplayName("Werkzeugschutz: Vorfilter nach der Art, ehe eine Meta-Kopie entsteht")
    void werkzeugschutzVorfilter() {
        assertTrue(Werkzeugschutz.kannWerkzeugSein("PAPER"));
        assertFalse(Werkzeugschutz.kannWerkzeugSein("STONE"));
        assertFalse(Werkzeugschutz.kannWerkzeugSein("SHULKER_BOX"));
        for (String art : List.of("SHULKER_BOX", "RED_SHULKER_BOX", "BUNDLE", "LIME_BUNDLE")) {
            assertTrue(Werkzeugschutz.kannEnthalten(art), art);
        }
        for (String art : List.of("CHEST", "HOPPER", "PAPER", "STONE")) {
            assertFalse(Werkzeugschutz.kannEnthalten(art), art);
        }
        // Der Schmied baut aus DEMSELBEN Grundstoff - sonst wuerde der Filter stumm blind.
        assertTrue(quelle("SchmiedBefehle.java")
                .contains("new ItemStack(Werkzeugschutz.WERKZEUGSTOFF)"));
        String schutz = quelle("Werkzeugschutz.java");
        assertTrue(rumpf(schutz, "static boolean istSelbst(").contains("kannWerkzeugSein("));
        assertTrue(rumpf(schutz, "private static List<ItemStack> inhalt(")
                .contains("kannEnthalten("));
    }

    // --- niedrig: Geruestwache -----------------------------------------------------------

    @Test
    @DisplayName("Geruestwache: nur ein Chunk mit Geruest plant beim Laden eine Aufgabe")
    void geruestwacheNurMitGeruest() {
        String laden = rumpf(quelle("Geruestwache.java"),
                "public void beimLaden(ChunkLoadEvent ereignis)");
        int riegel = laden.indexOf("if (!lade(c)) {");
        int aufgabe = laden.indexOf("runTask(");
        assertTrue(riegel > 0 && aufgabe > riegel, laden);
    }

    // --- niedrig: onDisable --------------------------------------------------------------

    @Test
    @DisplayName("onDisable: jeder Abbauschritt steht im eigenen Fang")
    void abschaltenImFang() {
        String code = quelle("FreimarkenPlugin.java");
        String rumpf = rumpf(code, "public void onDisable() {");
        String[] zeilen = rumpf.split("\n");
        int geprueft = 0;
        for (int i = 0; i < zeilen.length; i++) {
            String z = zeilen[i].trim();
            if (z.matches("[a-zA-Z]+\\.(beende|allesAus|raeumeAlle|brichAllesAb|close)\\(.*")) {
                String davor = zeilen[i - 1].trim();
                assertTrue(davor.equals("try {") || davor.startsWith("abschalten(\"")
                                && davor.endsWith("() -> {"),
                        "ungeschuetzter Abbauschritt in onDisable: " + z);
            }
            if (z.startsWith("abschalten(\"")) {
                geprueft++;
            }
        }
        assertTrue(geprueft >= 17, "zu wenige Schritte im Fang: " + geprueft);
        assertTrue(rumpf(code, "private void abschalten(String was, Runnable schritt)")
                .contains("catch (RuntimeException | LinkageError fehler)"));
    }

    // --- niedrig: Figuren neu ------------------------------------------------------------

    @Test
    @DisplayName("figuren neu meldet die GESTELLTE Zahl, nicht die gelesene")
    void figurenNeuMeldetGestellte() {
        String rumpf = rumpf(quelle("FreimarkenPlugin.java"),
                "private void stelleFigurenNeu(");
        assertTrue(rumpf.contains("Einsatz.von(\"anzahl\",\n                lauf.gestellt())"),
                rumpf);
        assertFalse(rumpf.contains("figuren().size()"), "wieder die gelesene Zahl");
    }

    // --- mittel: Tagesdeckel und der Rueckfallsatz ---------------------------------------

    private static final String EIN_WERT = "w: %d\n";

    @Test
    @DisplayName("Tagesdeckel: von oder zu 0 kein Sprung - ein Preis auf 0 bleibt einer")
    void deckelNullIstKeinSprung() {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        var datei = YamlConfiguration.loadConfiguration(
                new StringReader(String.format(EIN_WERT, 20_000)));
        assertEquals(20_000L, Wirtschaftsliste.deckelbetrag(datei, "w", "w", 0L, 1_000_000L,
                "Mark", klagen, bericht), klagen.toString());
        assertEquals(List.of(), klagen);
        var null0 = YamlConfiguration.loadConfiguration(
                new StringReader(String.format(EIN_WERT, 0)));
        assertEquals(0L, Wirtschaftsliste.deckelbetrag(null0, "w", "w", 20_000L, 1_000_000L,
                "Mark", klagen, bericht));
        assertEquals(List.of(), klagen, "Deckel ab: kein Sprung");
        // Gegenprobe am selben Wert: ein PREIS auf 0 ist weiter ein Sprung.
        assertEquals(20_000L, Wirtschaftsliste.betrag(null0, "w", "w", 20_000L, 1_000_000L,
                "Mark", klagen, bericht));
        assertEquals(1, klagen.size(), klagen.toString());
        assertFalse(klagen.get(0).contains("bisher galt"), "der alte, falsche Rueckfallsatz");
        assertTrue(klagen.get(0).contains("nimmt der Leser die Vorgabe (ausgeliefert: 20000)"),
                klagen.get(0));
        // Zwischen zwei echten Deckeln wirkt die Regel weiter.
        klagen.clear();
        var gross = YamlConfiguration.loadConfiguration(
                new StringReader(String.format(EIN_WERT, 200_000)));
        assertEquals(5_000L, Wirtschaftsliste.deckelbetrag(gross, "w", "w", 5_000L,
                1_000_000L, "Mark", klagen, bericht));
        assertEquals(1, klagen.size(), klagen.toString());
    }

    @Test
    @DisplayName("Verdienst und Bundesmarkt lesen ihren Deckel als Deckel")
    void beideDeckelLesenAlsDeckel() {
        assertTrue(quelle("Verdienstliste.java").contains(
                "Wirtschaftsliste.deckelbetrag(wurzel, Verdienstwerte.PFAD_TAGESDECKEL,"));
        assertTrue(quelle("Marktliste.java").contains(
                "Wirtschaftsliste.deckelbetrag(wurzel, Marktwerte.PFAD_TAGESDECKEL,"));
    }

    // --- niedrig: Kommentare der config.yml (der Manager liest sie) ----------------------

    @Test
    @DisplayName("config.yml: Grundsteuer ohne HALB GEBAUT, Figuren und Ortsmenue NUR BEIM START")
    void konfigKommentare() throws Exception {
        String datei = vorlage();
        assertFalse(datei.contains("HALB GEBAUT: Das Plugin liest diesen Abschnitt und erhebt"),
                "die Grundsteuer sperrt laengst - der Kopf sagt das Gegenteil");
        for (String abschnitt : List.of("figuren:", "ortsmenue:")) {
            int stelle = datei.indexOf("\n" + abschnitt);
            assertTrue(stelle > 0, abschnitt);
            int kopf = datei.lastIndexOf("\n\n", stelle);
            assertTrue(datei.substring(kopf, stelle).contains("NUR BEIM START"),
                    abschnitt + " traegt die Marke nicht, die der Manager sucht");
        }
    }
}
