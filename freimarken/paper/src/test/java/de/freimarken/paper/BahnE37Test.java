package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import io.papermc.paper.command.brigadier.Commands;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn E37 [11.12.2026]: die ausgedienten Baustoffzeilen, {@code /freimarken farben} und
 * die Anmeldung jeder Befehlsklasse.
 */
@DisplayName("Bahn E37: Baustoffe, Farbpalette, Befehlsanmeldung")
class BahnE37Test {

    // === Ausgediente Baustoffzeilen ==========================================

    private static YamlConfiguration datei(String text) throws Exception {
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString(text);
        return datei;
    }

    @Test
    @DisplayName("37e-1 boden, wand und dach unter bauten.baustoffe werden je Zeile beklagt"
            + " - tuer und schild wirken weiter")
    void ausgedienteZeilenKlagen() throws Exception {
        List<String> klagen = new ArrayList<>();
        Baustoffe stoffe = Baustoffe.ausKonfiguration(datei("""
                bauten:
                  baustoffe:
                    boden: smooth_stone
                    wand: stone_bricks
                    dach: polished_andesite
                    tuer: spruce_door
                    schild: spruce_wall_sign
                """), klagen);

        assertEquals(List.of(
                "bauten.baustoffe.boden wirkt nicht mehr - die Bloecke der Haeuser stehen je"
                        + " Stil im Programm, einstellbar sind nur tuer und schild. Zeile"
                        + " loeschen.",
                "bauten.baustoffe.wand wirkt nicht mehr - die Bloecke der Haeuser stehen je"
                        + " Stil im Programm, einstellbar sind nur tuer und schild. Zeile"
                        + " loeschen.",
                "bauten.baustoffe.dach wirkt nicht mehr - die Bloecke der Haeuser stehen je"
                        + " Stil im Programm, einstellbar sind nur tuer und schild. Zeile"
                        + " loeschen."), klagen);
        assertEquals(Material.SPRUCE_DOOR, stoffe.tuer());
        assertEquals(Material.SPRUCE_WALL_SIGN, stoffe.schild());
        // Die Klage ist eine Klage und kein Lesen: Die Paletten bleiben die ab Werk.
        assertEquals(Baustoffe.abWerk().paletten(), stoffe.paletten());
    }

    @Test
    @DisplayName("37e-2 ohne die drei Zeilen keine Klage - und die ausgelieferte config.yml"
            + " hat sie nicht mehr")
    void ohneZeilenStill() throws Exception {
        List<String> klagen = new ArrayList<>();
        Baustoffe stoffe = Baustoffe.ausKonfiguration(datei("""
                bauten:
                  baustoffe:
                    tuer: spruce_door
                """), klagen);
        assertEquals(List.of(), klagen);
        assertEquals(Material.SPRUCE_DOOR, stoffe.tuer());

        YamlConfiguration ausgeliefert;
        try (InputStream roh = BahnE37Test.class.getResourceAsStream("/config.yml")) {
            assertNotNull(roh, "config.yml liegt nicht im Klassenpfad");
            ausgeliefert = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(roh, StandardCharsets.UTF_8));
        }
        assertTrue(ausgeliefert.isConfigurationSection(Baustoffe.PFAD),
                "der Abschnitt selbst bleibt - tuer und schild stehen darin");
        for (String alt : Baustoffe.AUSGEDIENT) {
            assertTrue(!ausgeliefert.contains(Baustoffe.PFAD + "." + alt),
                    Baustoffe.PFAD + "." + alt + " steht wieder in der ausgelieferten Datei");
        }
        List<String> werkKlagen = new ArrayList<>();
        Baustoffe.ausKonfiguration(ausgeliefert, werkKlagen);
        assertEquals(List.of(), werkKlagen, "die Datei ab Werk beklagt sich selbst");
    }

    // === /freimarken farben ==================================================

    private static Befehlsprobe baum(Sprache sprache) {
        BundBefehle bund = new BundBefehle(sprache,
                new BundBefehle.Stand("0.1.0", "25", "1.21.4", false),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                Commands.literal("spielzeit"), Commands.literal("blockbuch"),
                Commands.literal("chronik"), null, null, null, null, null, null, null,
                null, null, -3, 2, null);
        return new Befehlsprobe(List.of(bund.freimarken()));
    }

    private static Sprache mitFarben(Farbtafel farben) {
        Sprachbuch buch = Sprachprobe.ausDemJar();
        return new Sprache(new Sprachstand(new Sprachbuch(buch.saetze(),
                buch.ausDerDatei(), buch.muster(), farben)));
    }

    @Test
    @DisplayName("37e-3 /freimarken farben zeigt jede Rolle mit Wert und Probe in ihrer Farbe"
            + " - nur mit verwalten, auch auf der Konsole")
    void farbenZweig() throws CommandSyntaxException {
        Befehlsprobe baum = baum(Sprachprobe.spracheAusDemJar());
        Spielerprobe ohneRecht = new Spielerprobe("Dora", Spielerprobe.kennungAus(3701));
        assertThrows(CommandSyntaxException.class,
                () -> baum.tippe("freimarken farben", ohneRecht));
        assertEquals(List.of(), ohneRecht.chatBild());

        Spielerprobe team = new Spielerprobe("Tilo", Spielerprobe.kennungAus(3702),
                BundBefehle.RECHT_VERWALTEN);
        assertEquals(1, baum.tippe("freimarken farben", team));
        assertEquals(List.of(
                "&#a5b4bfFarbpalette der Sprachdatei (farben: in sprache.yml) - je Rolle"
                        + " ihr Wert und eine Probe:",
                "&#a5b4bf fliesstext #a5b4bf &#a5b4bfSo sieht fliesstext aus.",
                "&#a5b4bf betont #edf1f3 &#edf1f3So sieht betont aus.",
                "&#a5b4bf kopf #c6a15b &#c6a15bSo sieht kopf aus.",
                "&#a5b4bf geld #c6a15b &#c6a15bSo sieht geld aus.",
                "&#a5b4bf warnung #d9564d &#d9564dSo sieht warnung aus.",
                "&#a5b4bf bestaetigung #73bf96 &#73bf96So sieht bestaetigung aus.",
                "&#a5b4bf hinweis #e3c57e &#e3c57eSo sieht hinweis aus.",
                "&#a5b4bf gedaempft #6e7a82 &#6e7a82So sieht gedaempft aus.",
                "&#a5b4bfAendern in sprache.yml unter farben:, uebernehmen mit /freimarken"
                        + " neuladen."), team.chatBild());

        assertEquals(1, baum.tippeAufDerKonsole("freimarken farben"));
        assertEquals(10, baum.konsoleBild().size());
    }

    @Test
    @DisplayName("37e-4 /freimarken farben zeigt die GELTENDE Tafel, nicht die ab Werk")
    void farbenGeltend() throws CommandSyntaxException {
        Map<String, Integer> werte = new LinkedHashMap<>(Farbtafel.VORGABE.rollen());
        werte.put(Farbtafel.WARNUNG, 0x123456);
        Befehlsprobe baum = baum(mitFarben(new Farbtafel(werte)));
        Spielerprobe team = new Spielerprobe("Tilo", Spielerprobe.kennungAus(3703),
                BundBefehle.RECHT_VERWALTEN);
        baum.tippe("freimarken farben", team);
        assertEquals("&#a5b4bf warnung #123456 &#123456So sieht warnung aus.",
                team.chatBild().get(5));
        // Nur die geaenderte Rolle ist anders - die Nachbarzeile bleibt die ab Werk.
        assertEquals("&#a5b4bf geld #c6a15b &#c6a15bSo sieht geld aus.",
                team.chatBild().get(4));
    }

    // === Die Anmeldung jeder Befehlsklasse ===================================

    /**
     * Jede Wurzel, die eine Befehlsklasse baut - als {@code Datei.methode}.
     *
     * <p>Aufgeschrieben und nicht gezaehlt: Eine Zahl liesse ein Vertauschen durch. Eine
     * neue Wurzel macht diese Probe rot, bis sie hier UND in {@code registriereBefehle}
     * steht.
     */
    private static final List<String> WURZELN = List.of(
            "AnfragenBefehle.tpa", "AnfragenBefehle.tpaccept", "AnfragenBefehle.tpahere",
            "AnfragenBefehle.tpdeny", "AuftragBefehle.auftrag", "BankfachBefehle.bankfach",
            "BuendnisBefehle.buendnis",
            "BerufeBefehle.beruf", "BerufeBefehle.fertigkeiten",
            "BundBefehle.freimarken", "EinsichtBefehle.einsehen",
            "FreistadtBefehle.freistadt", "FundBefehle.funde", "GutscheinBefehle.gutschein",
            "HandelBefehle.handel", "HausBefehle.haus", "HeimatBefehle.zuhause", "HeiratBefehle.heirat",
            "HilfeBefehle.hilfe", "HilfeBefehle.wiki",
            // [V45] /hochwald.
            "HochwaldBefehle.hochwald", "JagdBefehle.jagd",
            "LadenBefehle.laden", "LotterieBefehle.lotterie", "MarktBefehle.markt",
            "MeldeBefehle.melden", "MeldungBefehle.meldung", "MenueBefehle.menu",
            "MitgliedBefehle.mitglied", "ParzellenBefehle.mark", "ParzellenBefehle.parzelle",
            "PferdBefehle.pferd", "PortalBefehle.portal", "RangBefehle.rang",
            "RegelnBefehle.regeln", "RennBefehle.rennen", "RueckwegBefehle.zurueck",
            "RundgangBefehle.rundgang", "SchmiedBefehle.schmied", "ShopBefehle.shop",
            "SpendenBefehle.bundesprojekt", "SpendenBefehle.spenden", "SteuerBefehle.steuer",
            "StrafBefehle.bannliste", "StrafBefehle.strafe", "TeamBefehle.team",
            "TerminBefehle.termine", "VerknuepfBefehle.verknuepfen", "VorratBefehle.vorrat",
            "AuktionBefehle.auktion",
            "LockmittelBefehle.lockmittel",
            "UeberfallBefehle.ueberfall", // [R49b G49b]
            "WarpBefehle.warp", "WegBefehle.weg", "WerbungBefehle.werbung",
            "WerderBefehle.werder", "WettbewerbBefehle.wettbewerb", "WolkeBefehle.wolke",
            // [D40] /zweitkonten - nur das Team.
            "ZweitkontenBefehle.zweitkonten");

    /**
     * NUR DIE ANMELDUNG IM QUELLTEXT, kein Dispatch: Ob jeder Zweig einer Klasse richtig
     * verdrahtet ist (Literal verdeckt sein Argument, executes fehlt am Blatt), prueft
     * diese Probe NICHT - das braucht je Klasse eine Testfabrik und ist ein eigener
     * Auftrag. Echt getippt wird hier nur {@code /freimarken farben} (37e-3).
     */
    @Test
    @DisplayName("37e-5 Anmeldung im Quelltext (kein Dispatch): jede Wurzel steht mit IHRER"
            + " Klasse in registriereBefehle - und nichts sonst")
    void jedeWurzelAngemeldet() {
        Pattern wurzel = Pattern.compile(
                "(private\\s+)?LiteralCommandNode<CommandSourceStack>\\s+(\\w+)\\s*\\(");
        TreeSet<String> gefunden = new TreeSet<>();
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString().replace(".java", "");
            Matcher treffer = wurzel.matcher(Quellen.text(datei));
            while (treffer.find()) {
                // Eine PRIVATE Fabrik (AnfragenBefehle.frageBefehl) baut die Wurzeln
                // der Klasse und ist selbst keine.
                if (treffer.group(1) == null) {
                    gefunden.add(name + "." + treffer.group(2));
                }
            }
        }
        assertEquals(new TreeSet<>(WURZELN), gefunden,
                "Die Wurzeln der Befehlsklassen haben sich geaendert. Eine neue gehoert"
                        + " in WURZELN UND in registriereBefehle - sonst ist sie gebaut,"
                        + " geprueft und im Spiel nicht da.");

        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        // EINE sortierte LISTE und kein Satz: Eine Wurzel, die zweimal angemeldet wird,
        // steht darin zweimal, und ein Knoten von woanders macht sie laenger. Die Klasse
        // kommt vom EMPFAENGER - ein ".haus()" auf dem falschen Feld ist keine Anmeldung
        // von HausBefehle.haus (37e-6).
        assertEquals(WURZELN.stream().sorted().toList(),
                anmeldungen(plugin, rumpf(plugin)).stream().sorted().toList(),
                "In registriereBefehle wird ein anderer Satz Klasse.methode angemeldet als"
                        + " gebaut. Ein \"?\" heisst: Der Empfaenger ist weder new Klasse(..),"
                        + " Klasse.fabrik(..), zugriff() noch eine eindeutige Variable.");
    }

    /** Der Rumpf von {@code registriereBefehle}, bis zu seiner Klammer. */
    private static String rumpf(String plugin) {
        int anfang = plugin.indexOf("private void registriereBefehle()");
        assertTrue(anfang >= 0, "registriereBefehle nicht gefunden");
        int ende = plugin.indexOf("\n    }\n", anfang);
        assertTrue(ende >= 0, "registriereBefehle hat keine schliessende Klammer");
        return plugin.substring(anfang, ende);
    }

    /**
     * Je {@code verzeichnis.register(...)} im Rumpf die angemeldete Wurzel als
     * {@code Klasse.methode}. Die Klasse kommt vom Empfaenger des Aufrufs, nicht vom
     * Methodennamen.
     *
     * <p>Vier Gestalten: {@code new Klasse(..).m()}, {@code Klasse.fabrik(..).m()},
     * {@code zugriff().m()} (Methode des Plugins) und {@code name.m()} (Variable im
     * Rumpf, sonst Feld der Klasse). Was keine davon ist oder nicht eindeutig aufgeht,
     * heisst {@code ?.m} und macht 37e-5 rot.
     */
    static List<String> anmeldungen(String plugin, String rumpf) {
        Pattern schwanz = Pattern.compile("^(.*)\\.(\\w+)\\(\\)$", Pattern.DOTALL);
        List<String> liste = new ArrayList<>();
        String marke = "verzeichnis.register(";
        int stelle = rumpf.indexOf(marke);
        while (stelle >= 0) {
            String roh = GrenzeTest.argumenttext(rumpf, stelle + marke.length(), true);
            Matcher teile = schwanz.matcher(roh);
            liste.add(teile.matches()
                    ? klasseVon(plugin, rumpf, teile.group(1)) + "." + teile.group(2)
                    : "?" + roh);
            stelle = rumpf.indexOf(marke, stelle + marke.length());
        }
        return liste;
    }

    /** Die Klasse eines Empfaengers, oder {@code "?"}. */
    private static String klasseVon(String plugin, String rumpf, String empfaenger) {
        Matcher neu = Pattern.compile("^new ([A-Z]\\w*)\\(.*\\)$", Pattern.DOTALL)
                .matcher(empfaenger);
        if (neu.matches()) {
            return neu.group(1);
        }
        Matcher fabrik = Pattern.compile("^([A-Z]\\w*)\\.\\w+\\(.*\\)$", Pattern.DOTALL)
                .matcher(empfaenger);
        if (fabrik.matches()) {
            return fabrik.group(1);
        }
        Matcher zugriff = Pattern.compile("^([a-z]\\w*)\\(\\)$").matcher(empfaenger);
        if (zugriff.matches()) {
            return eindeutig(Pattern.compile("(?m)^    (?:\\w+ )*?([A-Z]\\w*) "
                    + zugriff.group(1) + "\\(\\)\\s*\\{").matcher(plugin));
        }
        Matcher name = Pattern.compile("^([a-z]\\w*)$").matcher(empfaenger);
        if (!name.matches()) {
            return "?";
        }
        // ERST DER RUMPF: Eine Variable dort verdeckt ein gleichnamiges Feld. Lokale
        // Variablen ANDERER Methoden (befehle als HausBefehle) zaehlen nicht - darum
        // fuer das Feld nur Zeilen mit genau vier Leerzeichen Einzug.
        Matcher lokal = Pattern.compile("\\b([A-Z]\\w*)\\s+" + name.group(1) + "\\s*=")
                .matcher(rumpf);
        if (lokal.find()) {
            return eindeutig(lokal.reset());
        }
        return eindeutig(Pattern.compile("(?m)^    (?:private |protected |public )?"
                + "(?:static )?(?:final )?(?:volatile )?([A-Z]\\w*) " + name.group(1)
                + "\\s*[;=]").matcher(plugin));
    }

    /** Die eine Klasse aller Treffer, oder {@code "?"} bei keinem oder mehreren. */
    private static String eindeutig(Matcher treffer) {
        TreeSet<String> klassen = new TreeSet<>();
        while (treffer.find()) {
            klassen.add(treffer.group(1));
        }
        return klassen.size() == 1 ? klassen.first() : "?";
    }

    @Test
    @DisplayName("37e-6 die Anmeldetafel liest die Klasse am Empfaenger - ein gleichnamiger"
            + " Aufruf an fremder Stelle oder auf fremder Klasse zaehlt nicht")
    void anmeldungAmEmpfaenger() {
        String plugin = """
                class P {
                    private ParzellenBefehle befehle;
                    private volatile HausBefehle hausBefehle;
                    FundBefehle fundBefehle() {
                        return null;
                    }
                    void andere() {
                        HausBefehle befehle = null;
                    }
                }
                """;
        // 1. DER FALSCHE EMPFAENGER: haus() auf dem Parzellenfeld. Die alte Suche nach
        //    ".haus()" im Rumpf hielt das fuer die Anmeldung von HausBefehle.haus.
        String falsch = "verzeichnis.register(befehle.haus(), w);";
        assertTrue(Pattern.compile("\\.haus\\(\\)").matcher(falsch).find(),
                "Vorbedingung: die alte Suche traf hier");
        assertEquals(List.of("ParzellenBefehle.haus"), anmeldungen(plugin, falsch));

        // 2. DER STREUNER: .haus() ausserhalb jedes register ist keine Anmeldung.
        assertEquals(List.of("ParzellenBefehle.parzelle"), anmeldungen(plugin,
                "hausBefehle.haus();\nverzeichnis.register(befehle.parzelle(), w);"));

        // 3. ALLE GESTALTEN; eine Variable im Rumpf verdeckt das gleichnamige Feld, und
        //    ein Empfaenger ohne Deklaration heisst "?".
        String alle = """
                verzeichnis.register(new LadenBefehle(a, (b) -> c,
                        d).laden(), w, List.of("x"));
                verzeichnis.register(ShopBefehle.ueberBukkit(a, b).shop(), w);
                verzeichnis.register(fundBefehle().funde(), w);
                verzeichnis.register(hausBefehle.haus(), w);
                HilfeBefehle hilfe = new HilfeBefehle(a);
                verzeichnis.register(hilfe.wiki(), w);
                RangBefehle befehle = rang();
                verzeichnis.register(befehle.rang(), w);
                verzeichnis.register(unbekannt.weg(), w);
                """;
        assertEquals(List.of("LadenBefehle.laden", "ShopBefehle.shop", "FundBefehle.funde",
                "HausBefehle.haus", "HilfeBefehle.wiki", "RangBefehle.rang", "?.weg"),
                anmeldungen(plugin, alle));
    }

    // === Der alte Rahmen in der config.yml ===================================

    @Test
    @DisplayName("37e-7 die config.yml nennt den alten Rahmen (72 / 13, Torwand, Tore am"
            + " Bundesmarkt) nur noch als Umzugshinweis")
    void alterRahmenNurAlsHinweis() throws Exception {
        String text;
        try (InputStream roh = BahnE37Test.class.getResourceAsStream("/config.yml")) {
            assertNotNull(roh, "config.yml liegt nicht im Klassenpfad");
            text = new String(roh.readAllBytes(), StandardCharsets.UTF_8);
        }
        Pattern alt = Pattern.compile("72 ?/ ?13|72 von x|Torwand|Tore unten"
                + "|Tore am Bundesmarkt|x 48\\.\\.58|x 86\\.\\.96");
        List<String> treffer = new ArrayList<>();
        for (String zeile : text.split("\n")) {
            if (alt.matcher(zeile).find()) {
                treffer.add(zeile.strip());
            }
        }
        // Aufgeschrieben und nicht gezaehlt: Nur die Umzugshinweise (bauten-Kopf,
        // Ladeneinheiten) nennen den alten Rahmen noch, und jeder sagt, dass er
        // gewandert ist. Der Hinweis im Stadt-Abschnitt ging mit der gerechneten Stadt
        // [F43, Nutzerentscheid 12.12.2026].
        assertEquals(List.of(
                "#   Die Koordinaten sind am 24.11.2026 mit der Stadtmitte von 72/13 auf 0/0"
                        + " gewandert;",
                "#   wer aeltere Notizen liest, zieht dort 72 von x und 13 von z ab.",
                "# mit der Stadtmitte von 72/13 auf 0/0 gewandert."), treffer,
                "Die config.yml beschreibt wieder den Rahmen vor dem 24.11.2026 - wer nach"
                        + " diesen Zahlen baut, setzt seine Quader 72/13 daneben.");
    }
}
