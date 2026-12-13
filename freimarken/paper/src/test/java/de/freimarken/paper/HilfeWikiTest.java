package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Mini-Wiki von {@code /hilfe}, {@code /wiki} und die Umlenkung von {@code /help}
 * [10.12.2026, F32].
 */
@DisplayName("Hilfe und Wiki (F32)")
class HilfeWikiTest {

    private static final UUID EDDA = Spielerprobe.kennungAus(3201);

    /** Eine Adresse, die NICHT die Vorgabe ist - sonst prueft die Probe die Vorgabe. */
    private static final String ADRESSE = "https://probe.example/wissen";

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static Hilfewerte werte(boolean umlenken) {
        Map<String, List<String>> themen = new LinkedHashMap<>();
        themen.put("geld", List.of("mark", "steuer"));
        themen.put("erste-schritte", List.of("parzelle"));
        return new Hilfewerte(ADRESSE, umlenken, themen);
    }

    private static HilfeBefehle befehle(Hilfewerte w) {
        return new HilfeBefehle(Sprachprobe.spracheAusDemJar(), () -> w);
    }

    private static ClickEvent<?> klick(Component zeile) {
        return zeile.clickEvent();
    }

    private static List<String> bilder(List<Component> zeilen) {
        return zeilen.stream().map(Sprachprobe::bild).toList();
    }

    private static void keineKlammer(List<Component> zeilen) {
        for (String bild : bilder(zeilen)) {
            assertFalse(bild.contains("{") || bild.contains("}"), bild);
        }
    }

    // --- Block 1: /wiki ------------------------------------------------------------------

    @Test
    @DisplayName("1 - /wiki: eine Zeile, die GENAU die Adresse aus der Datei oeffnet")
    void wikiOeffnetDieAdresse() {
        List<Component> zeilen = befehle(werte(true)).wikiLink();

        assertEquals(List.of("&#c6a15bDas Wiki des Freimarkenbundes: &#edf1f3" + ADRESSE),
                bilder(zeilen));
        assertEquals(ClickEvent.Action.OPEN_URL, klick(zeilen.get(0)).action());
        assertEquals(ADRESSE, ((ClickEvent.Payload.Text) klick(zeilen.get(0)).payload())
                .value());
        assertNotNull(zeilen.get(0).hoverEvent());
    }

    @Test
    @DisplayName("2 - /wiki geld verlinkt <adresse>/geld, mit dem Namen aus der Sprachdatei")
    void wikiThemaVerlinktDieSeite() {
        List<Component> zeilen = befehle(werte(true)).wikiSeite("geld");

        assertEquals(List.of("&#c6a15bGeld - Mark und Goldmark im Wiki: &#edf1f3" + ADRESSE
                + "/geld"), bilder(zeilen));
        assertEquals(ADRESSE + "/geld",
                ((ClickEvent.Payload.Text) klick(zeilen.get(0)).payload()).value());
    }

    @Test
    @DisplayName("3 - ein unbekanntes Thema: Absage mit Themenliste, KEIN Link, keine Eingabe")
    void unbekanntesThemaOhneLink() {
        for (String boese : List.of("../x", "x?y=1", "geld#a", "GELD", "befehle", "fremd")) {
            List<Component> zeilen = befehle(werte(true)).wikiSeite(boese);

            assertEquals(List.of("&#d9564dDieses Thema gibt es nicht.&#a5b4bf Themen: geld,"
                    + " erste-schritte"), bilder(zeilen), boese);
            assertNull(klick(zeilen.get(0)), boese);
            assertFalse(Sprachprobe.bild(zeilen).contains(boese), boese);
        }
    }

    @Test
    @DisplayName("4 - eine Adresse mit Schraegstrich am Ende ergibt kein doppeltes //")
    void schraegstrichAmEnde() {
        var w = new Hilfewerte(ADRESSE + "/", true, Map.of("geld", List.of()));

        assertEquals(ADRESSE, w.wikiAdresse());
        assertEquals(ADRESSE + "/geld", w.seite("geld"));
        assertThrows(IllegalArgumentException.class, () -> w.seite("../geld"));
    }

    @Test
    @DisplayName("5 - /wiki getippt, mit Thema und Vervollstaendigung; Konsole auch")
    void wikiGetippt() throws CommandSyntaxException {
        var edda = new Spielerprobe("Edda", EDDA, HilfeBefehle.RECHT_WIKI);
        var baum = new Befehlsprobe(List.of(befehle(werte(true)).wiki()));

        assertEquals(1, baum.tippe("wiki geld", edda));
        assertEquals(List.of("&#c6a15bGeld - Mark und Goldmark im Wiki: &#edf1f3" + ADRESSE
                + "/geld"), edda.chatBild());
        assertEquals(List.of("erste-schritte"), baum.vorschlaege("wiki er", edda));

        assertEquals(1, baum.tippeAufDerKonsole("wiki"));
        assertEquals(List.of("&#c6a15bDas Wiki des Freimarkenbundes: &#edf1f3" + ADRESSE),
                baum.konsoleBild());

        var ohne = new Spielerprobe("Ohne", Spielerprobe.kennungAus(3202));
        assertThrows(CommandSyntaxException.class, () -> baum.tippe("wiki", ohne));
    }

    @Test
    @DisplayName("6 - hilfe.wiki-adresse: nur http(s), sonst Klage und Vorgabe")
    void adresseAusDerDatei() throws Exception {
        var gut = Hilfeliste.ausKonfiguration(datei("hilfe:\n  wiki-adresse: \"" + ADRESSE
                + "\"\n  themen:\n    geld: [mark]\n"));
        assertEquals(ADRESSE, gut.werte().wikiAdresse());
        assertEquals(List.of(), gut.klagen());

        for (String falsch : List.of("javascript:alert(1)", "ftp://x/y", "https://a b",
                "\"\"")) {
            var e = Hilfeliste.ausKonfiguration(datei("hilfe:\n  wiki-adresse: " + falsch
                    + "\n"));
            assertEquals(Hilfewerte.VORGABE_ADRESSE, e.werte().wikiAdresse(), falsch);
            assertEquals(1, e.klagen().size(), falsch);
            assertTrue(e.klagen().get(0).startsWith("hilfe.wiki-adresse ist "), falsch);
        }
    }

    // --- Block 2: /hilfe als Mini-Wiki ---------------------------------------------------

    @Test
    @DisplayName("7 - /hilfe: Themen zum Anklicken, Link ins Wiki, Weg zur Befehlsliste")
    void uebersicht() {
        List<Component> zeilen = befehle(werte(true)).uebersicht();

        assertEquals(List.of(
                "&#c6a15bHilfe - klick ein Thema an",
                "&#6e7a82 - &#e3c57eGeld - Mark und Goldmark",
                "&#6e7a82 - &#e3c57eErste Schritte",
                "&#a5b4bfAlles ausfuehrlich: &#edf1f3" + ADRESSE,
                "&#6e7a82Alle Befehle auf einen Blick: &#e3c57e/hilfe befehle"),
                bilder(zeilen));
        assertNull(klick(zeilen.get(0)));
        assertEquals(ClickEvent.runCommand("/hilfe geld"), klick(zeilen.get(1)));
        assertEquals(ClickEvent.runCommand("/hilfe erste-schritte"), klick(zeilen.get(2)));
        assertEquals(ClickEvent.openUrl(ADRESSE), klick(zeilen.get(3)));
        assertEquals(ClickEvent.runCommand("/hilfe befehle"), klick(zeilen.get(4)));
        keineKlammer(zeilen);
    }

    @Test
    @DisplayName("8 - /hilfe geld: Kopf, Text, Befehle nach Recht gefiltert, Link auf die Seite")
    void thema() {
        List<Component> mit = befehle(werte(true)).thema("geld",
                recht -> recht.equals(SteuerBefehle.RECHT));
        List<Component> ohne = befehle(werte(true)).thema("geld", recht -> false);

        List<String> bild = bilder(mit);
        assertEquals("&#c6a15bGeld - Mark und Goldmark", bild.get(0));
        assertTrue(bild.get(1).startsWith("&#a5b4bfMark verdienst du"), bild.get(1));
        assertEquals("&#e3c57e/mark&#6e7a82 - &#a5b4bfDein Guthaben in Mark", bild.get(3));
        assertTrue(bild.get(4).startsWith("&#e3c57e/steuer&#6e7a82 - "), bild.get(4));
        assertEquals("&#a5b4bfMehr im Wiki: &#edf1f3" + ADRESSE + "/geld", bild.get(5));
        assertEquals(6, bild.size());
        assertEquals(ClickEvent.suggestCommand("/mark "), klick(mit.get(3)));
        assertEquals(ClickEvent.suggestCommand("/steuer "), klick(mit.get(4)));
        assertEquals(ClickEvent.openUrl(ADRESSE + "/geld"), klick(mit.get(5)));
        // Gegenprobe: ohne das Recht fehlt GENAU die /steuer-Zeile.
        assertEquals(5, ohne.size());
        assertFalse(Sprachprobe.bild(ohne).contains("/steuer"));
        keineKlammer(mit);
    }

    @Test
    @DisplayName("9 - /hilfe getippt: Uebersicht, befehle und Thema; Konsole; Absage")
    void hilfeGetippt() throws CommandSyntaxException {
        var w = werte(true);
        var baum = new Befehlsprobe(List.of(befehle(w).hilfe()));
        var edda = new Spielerprobe("Edda", EDDA, HilfeBefehle.RECHT);

        assertEquals(1, baum.tippe("hilfe", edda));
        assertEquals(bilder(befehle(w).uebersicht()), edda.chatBild());

        var zwei = new Spielerprobe("Zwei", Spielerprobe.kennungAus(3203), HilfeBefehle.RECHT);
        assertEquals(1, baum.tippe("hilfe befehle", zwei));
        assertEquals(bilder(befehle(w).zeilen(zwei.spieler()::hasPermission)),
                zwei.chatBild());

        var drei = new Spielerprobe("Drei", Spielerprobe.kennungAus(3204), HilfeBefehle.RECHT);
        assertEquals(1, baum.tippe("hilfe fremd", drei));
        assertEquals(List.of("&#d9564dDieses Thema gibt es nicht.&#a5b4bf Themen: geld,"
                + " erste-schritte"), drei.chatBild());

        assertEquals(1, baum.tippeAufDerKonsole("hilfe erste-schritte"));
        assertEquals("&#c6a15bErste Schritte", baum.konsoleBild().get(0));
        assertEquals(List.of("erste-schritte"), baum.vorschlaege("hilfe er", edda));
    }

    @Test
    @DisplayName("10 - /help wird /hilfe, Schalter aus laesst es; fremde Namen bleiben")
    void umlenkung() {
        assertEquals("/hilfe", Hilfeumlenkung.umgelenkt("/help"));
        assertEquals("/hilfe geld", Hilfeumlenkung.umgelenkt("/HELP geld"));
        assertEquals("/hilfe 2", Hilfeumlenkung.umgelenkt("/Help 2"));
        for (String bleibt : List.of("/helpop", "/helper x", "/bukkit:help",
                "/minecraft:help", "/hilfe", "help", "/ help")) {
            assertNull(Hilfeumlenkung.umgelenkt(bleibt), bleibt);
        }

        var cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(3205));
        var an = new PlayerCommandPreprocessEvent(cara.spieler(), "/HELP geld",
                new HashSet<>());
        new Hilfeumlenkung(() -> werte(true)).beimBefehl(an);
        assertEquals("/hilfe geld", an.getMessage());

        var aus = new PlayerCommandPreprocessEvent(cara.spieler(), "/help geld",
                new HashSet<>());
        new Hilfeumlenkung(() -> werte(false)).beimBefehl(aus);
        assertEquals("/help geld", aus.getMessage());
    }

    @Test
    @DisplayName("11 - hilfe.themen: Reihenfolge der Datei, unbekannte Befehle und Namen fallen weg")
    void themenAusDerDatei() throws Exception {
        var e = Hilfeliste.ausKonfiguration(datei("hilfe:\n  help-umlenken: false\n"
                + "  themen:\n    zz: [mark, gibtsnicht]\n    aa: []\n    befehle: [mark]\n"
                + "    Gross: [mark]\n"));

        assertEquals(List.of("zz", "aa"), e.werte().themenliste());
        assertEquals(List.of("mark"), e.werte().themen().get("zz"));
        assertFalse(e.werte().helpUmlenken());
        assertEquals(3, e.klagen().size(), e.klagen().toString());
    }

    @Test
    @DisplayName("12 - die ausgelieferte Datei: jedes Thema hat Name und Text in der Vorlage")
    void ausgelieferteThemenHabenSaetze() throws Exception {
        String text;
        try (var strom = HilfeWikiTest.class.getResourceAsStream("/config.yml")) {
            text = new String(strom.readAllBytes(), StandardCharsets.UTF_8);
        }
        var e = Hilfeliste.ausKonfiguration(datei(text));
        assertEquals(List.of(), e.klagen());
        // [Q45 G3] +1: gegner (Minibosse und besondere Wesen).
        assertEquals(11, e.werte().themen().size());
        assertTrue(e.werte().helpUmlenken());
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        List<String> fehlen = new ArrayList<>();
        for (String thema : e.werte().themenliste()) {
            for (Hilfethema.Teil teil : Hilfethema.Teil.values()) {
                if (!sprache.hat(new Hilfethema(thema, teil))) {
                    fehlen.add(thema + "." + teil);
                }
            }
            keineKlammer(befehle(e.werte()).thema(thema, recht -> true));
        }
        assertEquals(List.of(), fehlen);
        assertTrue(Hilfethema.passt("hilfe.thema.geld.text"));
        assertFalse(Hilfethema.passt("hilfe.thema.befehle.text"));
        assertFalse(Hilfethema.passt("hilfe.thema.geld.farbe"));
    }

    private static YamlConfiguration datei(String text) throws Exception {
        YamlConfiguration d = new YamlConfiguration();
        d.loadFromString(text);
        return d;
    }
}
