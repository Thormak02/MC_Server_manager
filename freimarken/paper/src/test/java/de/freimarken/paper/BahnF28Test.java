package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import io.papermc.paper.command.brigadier.Commands;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Bahn F28 [10.12.2026]: "Vorgabe geaendert" BLEIBT, bis der Betreiber bestaetigt (Nutzer).
 * Die bestaetigten Vorgaben stehen in vorgabe-stand.yml; nur das Saeen (Ablage fehlt) und
 * {@code /freimarken vorgaben ok} schreiben sie. F27 meldete nur im ersten Lauf nach dem
 * Update - hier kommt die Zeile bei jedem Start wieder.
 */
@DisplayName("Bahn F28: Vorgabe geaendert bleibt bis /freimarken vorgaben ok")
class BahnF28Test {

    private static final String CONFIG_1 = String.join("\n",
            "a:",
            "  wert: 1",
            "  anderes: 1",
            "schmied:",
            "  theke: \"welt,1,2,3\"",
            "gedenken:",
            "  sockel:",
            "    x:",
            "      y: 1",
            "");

    /** Update 1: a.wert, die Theke und der Sockel geaendert. */
    private static final String CONFIG_2 = CONFIG_1.replace("wert: 1", "wert: 2")
            .replace("welt,1,2,3", "welt,4,5,6").replace("      y: 1", "      y: 2");

    /** Update 2: nur a.anderes geaendert. */
    private static final String CONFIG_3 = CONFIG_2.replace("anderes: 1", "anderes: 5");

    private static final String SPRACHE_1 = String.join("\n",
            "s:",
            "  satz: \"alter Satz\"",
            "");

    private static final String SPRACHE_2 = SPRACHE_1.replace("alter Satz", "neuer Satz");

    /** Die config.yml des Betreibers: traegt alle geaenderten Blaetter mit dem ALTEN Wert. */
    private static final String CONFIG_BETREIBER = CONFIG_1;

    private static final String SPRACHE_BETREIBER = String.join("\n",
            "s:",
            "  satz: \"mein Satz\"",
            "");

    private static final String ZEILE_WERT =
            "Vorgabe geaendert: a.wert 1 -> 2 (deine config.yml hat noch 1)";
    private static final String ZEILE_SATZ = "Vorgabe geaendert: sprache s.satz: \"alter"
            + " Satz\" -> \"neuer Satz\" (deine sprache.yml ueberdeckt ihn)";
    private static final String ZEILE_ANDERES =
            "Vorgabe geaendert: a.anderes 1 -> 5 (deine config.yml hat noch 1)";

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String md5(Path datei) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("MD5").digest(Files.readAllBytes(datei)));
    }

    private static Path ordner(Path wurzel, String name) throws Exception {
        Path o = Files.createDirectories(wurzel.resolve(name));
        Files.writeString(o.resolve("config.yml"), CONFIG_BETREIBER);
        Files.writeString(o.resolve(Sprachliste.DATEI), SPRACHE_BETREIBER);
        return o;
    }

    /** Ein Start: merken, dann schreibt das Plugin die Sprachvorlage neu (Sprachliste). */
    private static void start(Path o, String config, String sprache) throws Exception {
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(config),
                bytes(sprache)));
        Files.writeString(o.resolve(Sprachliste.VORLAGE), sprache);
    }

    private static List<String> mitHinweis(String... zeilen) {
        List<String> liste = new ArrayList<>(List.of(zeilen));
        liste.add(Vorgabeabgleich.HINWEIS);
        return liste;
    }

    private static YamlConfiguration ablage(Path o) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(Files.readString(o.resolve(Vorgabeabgleich.DATEI_STAND),
                StandardCharsets.UTF_8));
        return y;
    }

    @Test
    @DisplayName("F28-1 die Zeile bleibt ueber Starts, ok macht sie still, das naechste"
            + " Update meldet nur das Neue; Saeen, Bauseite, Wurf, Betreiberdateien")
    void bleibtBisOk(@TempDir Path wurzel) throws Exception {
        // Erster F28-Start nach F27: alte Vorlagen liegen da, die Ablage fehlt -> gesaet
        // aus den ALTEN Vorlagen, die Aenderung kommt schon jetzt.
        Path o = ordner(wurzel, "update");
        Files.writeString(o.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE), CONFIG_1);
        Files.writeString(o.resolve(Sprachliste.VORLAGE), SPRACHE_1);
        String configVorher = md5(o.resolve("config.yml"));
        String spracheVorher = md5(o.resolve(Sprachliste.DATEI));
        start(o, CONFIG_2, SPRACHE_2);
        // Theke (schmied.theke) und Sockel (gedenken.sockel.x.y) sind BAUSEITE: still.
        assertEquals(mitHinweis(ZEILE_WERT, ZEILE_SATZ), Vorgabeabgleich.geaenderteVorgaben(o));
        assertEquals(CONFIG_1, ablage(o).getString("config"));
        assertEquals(SPRACHE_1, ablage(o).getString("sprache"));
        String ablageNachSaeen = md5(o.resolve(Vorgabeabgleich.DATEI_STAND));

        // Zweiter und dritter Start ohne ok: die Zeilen bleiben (F27 war hier still), und
        // die Ablage bleibt Byte fuer Byte.
        for (int lauf = 2; lauf <= 3; lauf++) {
            start(o, CONFIG_2, SPRACHE_2);
            assertEquals(mitHinweis(ZEILE_WERT, ZEILE_SATZ),
                    Vorgabeabgleich.geaenderteVorgaben(o), "Start " + lauf);
            assertEquals(ablageNachSaeen, md5(o.resolve(Vorgabeabgleich.DATEI_STAND)));
        }
        assertEquals(configVorher, md5(o.resolve("config.yml")));
        assertEquals(spracheVorher, md5(o.resolve(Sprachliste.DATEI)));

        // Nachgezogen ohne ok: still - frisch gegen die Platte.
        Files.writeString(o.resolve(Sprachliste.DATEI), "s: {}\n");
        assertEquals(mitHinweis(ZEILE_WERT), Vorgabeabgleich.geaenderteVorgaben(o));
        start(o, CONFIG_2, SPRACHE_2);
        assertEquals(mitHinweis(ZEILE_WERT), Vorgabeabgleich.geaenderteVorgaben(o));

        // ok: alles bestaetigt, gezaehlt wird, was offen stand; sofort still (selber Lauf),
        // die Ablage traegt die Jar; die Betreiberdateien bleiben.
        configVorher = md5(o.resolve("config.yml"));
        spracheVorher = md5(o.resolve(Sprachliste.DATEI));
        // [F29] getrennt: die eine gezeigte Zeile und die drei stillen Unterschiede (Theke
        // und Sockel sind Bauseite, s.satz ist nachgezogen).
        assertEquals(List.of("Vorgaben bestaetigt: 1 Zeile(n) \"Vorgabe geaendert\" erledigt,"
                        + " 3 stille(r) Unterschied(e) mitbestaetigt - vorgabe-stand.yml"
                        + " traegt jetzt die Vorgaben dieser Jar."),
                Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_2)));
        assertEquals(List.of(), Vorgabeabgleich.geaenderteVorgaben(o));
        assertArrayEquals(bytes(CONFIG_2), bytes(ablage(o).getString("config")));
        assertArrayEquals(bytes(SPRACHE_2), bytes(ablage(o).getString("sprache")));
        assertEquals(configVorher, md5(o.resolve("config.yml")));
        assertEquals(spracheVorher, md5(o.resolve(Sprachliste.DATEI)));
        start(o, CONFIG_2, SPRACHE_2);
        assertEquals(List.of(), Vorgabeabgleich.geaenderteVorgaben(o));

        // Das naechste Update: nur die NEUE Aenderung, a.wert ist bestaetigt.
        start(o, CONFIG_3, SPRACHE_2);
        assertEquals(mitHinweis(ZEILE_ANDERES), Vorgabeabgleich.geaenderteVorgaben(o));
        start(o, CONFIG_3, SPRACHE_2);
        assertEquals(mitHinweis(ZEILE_ANDERES), Vorgabeabgleich.geaenderteVorgaben(o));

        // Wurf beim ok: EINE Zeile mit Typname, Ablage md5 gleich, die Zeilen bleiben. [F29]
        // Plattformneutral: ein NICHT leerer Ordner liegt, wo die Zwischendatei hin soll.
        Path stand = o.resolve(Vorgabeabgleich.DATEI_STAND);
        String standVorher = md5(stand);
        Path sperre = o.resolve(Vorgabeabgleich.DATEI_STAND_NEU);
        Files.writeString(Files.createDirectories(sperre).resolve("drin.txt"), "x");
        List<String> wurf = Vorgabeabgleich.bestaetige(o, bytes(CONFIG_3), bytes(SPRACHE_2));
        assertEquals(1, wurf.size(), wurf.toString());
        assertTrue(wurf.get(0).startsWith("Vorgabe geaendert: vorgabe-stand.yml liess"
                + " sich nicht schreiben - "), wurf.get(0));
        assertTrue(wurf.get(0).endsWith(" Nichts bestaetigt - die Zeilen bleiben."),
                wurf.get(0));
        Files.delete(sperre.resolve("drin.txt"));
        Files.delete(sperre);
        assertEquals(standVorher, md5(stand));
        assertEquals(mitHinweis(ZEILE_ANDERES), Vorgabeabgleich.geaenderteVorgaben(o));
        // Wurf VOR dem Schreiben (keine Jar): ebenso.
        List<String> ohneJar = Vorgabeabgleich.bestaetige(o, null, bytes(SPRACHE_2));
        assertEquals(1, ohneJar.size(), ohneJar.toString());
        assertTrue(ohneJar.get(0).startsWith("Vorgaben nicht bestaetigt -"
                + " NullPointerException"), ohneJar.get(0));
        assertEquals(standVorher, md5(stand));
        assertEquals(mitHinweis(ZEILE_ANDERES), Vorgabeabgleich.geaenderteVorgaben(o));

        // Ganz neu: keine Vorlage, keine Ablage - gesaet aus der Jar, still.
        Path neu = ordner(wurzel, "neu");
        start(neu, CONFIG_2, SPRACHE_2);
        assertEquals(List.of(), Vorgabeabgleich.geaenderteVorgaben(neu));
        assertEquals(CONFIG_2, ablage(neu).getString("config"));
        assertEquals(SPRACHE_2, ablage(neu).getString("sprache"));
    }

    @Test
    @DisplayName("F28-2 die ECHTEN Vorgaben der Jar: durch die Ablage und zurueck bytegleich,"
            + " keine Zeile")
    void echteVorgaben(@TempDir Path wurzel) throws Exception {
        byte[] config;
        byte[] sprache;
        try (InputStream c = BahnF28Test.class.getResourceAsStream("/config.yml");
                InputStream s = BahnF28Test.class.getResourceAsStream(
                        "/" + Sprachliste.VORLAGE)) {
            assertNotNull(c);
            assertNotNull(s);
            config = c.readAllBytes();
            sprache = s.readAllBytes();
        }
        assertTrue(config.length > 100_000 && sprache.length > 100_000,
                config.length + "/" + sprache.length);
        Path o = Files.createDirectories(wurzel.resolve("echt"));
        Files.write(o.resolve("config.yml"), config);
        Files.write(o.resolve(Sprachliste.DATEI), sprache);
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, config, sprache));
        assertArrayEquals(config, bytes(ablage(o).getString("config")));
        assertArrayEquals(sprache, bytes(ablage(o).getString("sprache")));
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, config, sprache));
        assertEquals(List.of(), Vorgabeabgleich.geaenderteVorgaben(o));
        assertEquals(1, Vorgabeabgleich.bestaetige(o, config, sprache).size());
        assertArrayEquals(config, bytes(ablage(o).getString("config")));
        assertArrayEquals(sprache, bytes(ablage(o).getString("sprache")));
    }

    // === Der Zweig ===========================================================

    private final List<String> gerufen = new ArrayList<>();

    private Befehlsprobe baum(boolean eingehaengt) {
        BundBefehle bund = new BundBefehle(Sprachprobe.spracheAusDemJar(),
                new BundBefehle.Stand("0.1.0", "25", "1.21.4", false),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                Commands.literal("spielzeit"), Commands.literal("blockbuch"),
                Commands.literal("chronik"), null, null, null, null, null, null, null,
                null, null, -3, 2, null);
        if (eingehaengt) {
            bund.vorgabenEinhaengen((an, wer) -> gerufen.add("zeigen:" + wer),
                    (an, wer) -> gerufen.add("ok:" + wer));
        }
        return new Befehlsprobe(List.of(bund.freimarken()));
    }

    @Test
    @DisplayName("F28-3 vorgaben zeigt, vorgaben ok bestaetigt - nur mit verwalten; nicht"
            + " eingehaengt: nicht bereit")
    void zweig() throws CommandSyntaxException {
        Befehlsprobe baum = baum(true);
        Spielerprobe ohneRecht = new Spielerprobe("Dora", Spielerprobe.kennungAus(281));
        for (String form : List.of("freimarken vorgaben", "freimarken vorgaben ok")) {
            assertThrows(CommandSyntaxException.class, () -> baum.tippe(form, ohneRecht),
                    form);
        }
        assertEquals(List.of(), gerufen);
        Spielerprobe team = new Spielerprobe("Tilo", Spielerprobe.kennungAus(282),
                BundBefehle.RECHT_VERWALTEN);
        baum.tippe("freimarken vorgaben", team);
        baum.tippe("freimarken vorgaben ok", team);
        baum.tippeAufDerKonsole("freimarken vorgaben ok");
        assertEquals(List.of("zeigen:Tilo", "ok:Tilo", "ok:CONSOLE"), gerufen);

        Befehlsprobe roh = baum(false);
        roh.tippeAufDerKonsole("freimarken vorgaben ok");
        assertEquals(List.of("/freimarken vorgaben ist nicht bereit - es ist nichts"
                + " bestaetigt."), roh.konsoleBild());
        assertEquals(3, gerufen.size());
    }

    @Test
    @DisplayName("F28-4 Quelltext: je Datei EIN Schreiber; die Ablage schreiben nur Saeen und"
            + " ok; der Zweig steht direkt hinter neuladen; EIN Setter-Aufruf im Plugin")
    void quelltextTafel() {
        Path quellen = Quellen.ordner();
        assertNotNull(quellen, "Quellordner nicht gefunden");
        String abgleich = Quellen.text(quellen.resolve("Vorgabeabgleich.java"));
        assertEquals(2, Quellen.zaehle(abgleich, "Files.write("));
        assertEquals(1, Quellen.zaehle(abgleich,
                "Files.write(ordner.resolve(DATEI_CONFIG_VORLAGE), jarConfig);"));
        assertEquals(1, Quellen.zaehle(abgleich, "Files.write(neu, inhalt,"));
        // Die config-vorlage.yml schreibt nur der Start, die Ablage nur schreibeStand.
        assertEquals(1, Quellen.zaehle(rumpf(abgleich,
                "static List<String> merkeAlteVorgaben(Path ordner"),
                "Files.write(ordner.resolve(DATEI_CONFIG_VORLAGE)"));
        assertEquals(1, Quellen.zaehle(rumpf(abgleich, "private static Optional<String>"
                + " schreibeStand("), "Files.write(neu, inhalt,"));
        // schreibeStand: die Deklaration und genau zwei Aufrufer - Saeen und ok.
        assertEquals(3, Quellen.zaehle(abgleich, "schreibeStand("));
        assertEquals(1, Quellen.zaehle(rumpf(abgleich, "private static Stand stand("),
                "schreibeStand("));
        assertEquals(1, Quellen.zaehle(rumpf(abgleich, "static List<String> bestaetige("),
                "schreibeStand("));
        assertEquals(0, Quellen.zaehle(rumpf(abgleich,
                "static List<String> merkeAlteVorgaben(Path ordner"), "schreibeStand("));
        // Saeen nur, wenn die Ablage (oder ein Teil) fehlt: der Rueckweg steht davor.
        String saeen = rumpf(abgleich, "private static Stand stand(");
        assertTrue(saeen.indexOf("return new Stand(config, sprache);")
                < saeen.indexOf("schreibeStand("), saeen);

        // Der Zweig direkt hinter neuladen, mit dem Recht verwalten.
        String bund = Quellen.text(quellen.resolve("BundBefehle.java"));
        int neuladen = bund.indexOf(".then(Commands.literal(\"neuladen\")");
        int naechster = bund.indexOf(".then(Commands.literal(", neuladen + 1);
        assertTrue(neuladen >= 0);
        assertEquals(naechster, bund.indexOf(".then(Commands.literal(\"vorgaben\")"));
        String zweig = bund.substring(naechster, bund.indexOf(
                ".then(Commands.literal(", bund.indexOf("literal(\"ok\")") + 1));
        assertEquals(1, Quellen.zaehle(zweig, ".requires(darfVerwalten())"), zweig);
        assertEquals(1, Quellen.zaehle(zweig, "rufe(z, vorgabenOk)"), zweig);
        assertEquals(1, Quellen.zaehle(bund, "rufe(z, vorgabenOk)"));

        String plugin = Quellen.text(quellen.resolve("FreimarkenPlugin.java"));
        assertEquals(1, Quellen.zaehle(plugin, ".vorgabenEinhaengen("));
        int bau = plugin.indexOf("return new BundBefehle(");
        int setter = plugin.indexOf(".vorgabenEinhaengen(");
        assertTrue(bau >= 0 && setter > bau
                && setter < plugin.indexOf(".werkzeugEinhaengen(", bau), "Setter am Bau");
        assertFalse(plugin.contains("Vorgabeabgleich.bestaetige("));
    }

    /** Der Rumpf einer Methode ab ihrer Deklaration bis zur schliessenden Klammer. */
    private static String rumpf(String text, String deklaration) {
        int anfang = text.indexOf(deklaration);
        assertTrue(anfang >= 0, deklaration);
        return text.substring(anfang, text.indexOf("\n    }\n", anfang));
    }
}
