package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausablage;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Namensschild am Hausmenue [09.12.2026, B7 Block 1]: Knopf, Fenster, config. */
class HausBahnBNamensschildTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBNamensschildTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Hauswerte werte = werte();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Zum Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 0, 0, 5, 5, 5)), new Haus.Punkt(1, 0, 1), null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
            () -> verzeichnis, () -> LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE)
            .toInstant(), () -> ZONE);
    private final List<String> gesendet = new ArrayList<>();
    private final List<String> taten = new ArrayList<>();
    private final Player anna = spieler(ANNA, "Anna");
    private final Player bert = spieler(BERT, "Bert");
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> null,
            id -> BERT.equals(id) ? "Bert" : ANNA.equals(id) ? "Anna" : null, id -> null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());
    private final Spaeter spaeter = (ticks, was) -> {
        taten.add("spaeter " + ticks);
        return () -> { };
    };

    private static Hauswerte werte() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(true, 3, 1, 2, 8, stufen, 12);
    }

    private Player spieler(UUID kennung, String name) {
        return (Player) Proxy.newProxyInstance(HausBahnBNamensschildTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> kennung;
                    case "getName" -> name;
                    case "getLocation" -> new Location(altfurt, 1, 0, 1);
                    case "closeInventory" -> {
                        taten.add("zu " + name);
                        yield null;
                    }
                    case "sendMessage" -> {
                        if (a != null && a.length == 1 && a[0] instanceof Component c) {
                            gesendet.add(Sprachprobe.bild(c));
                        }
                        yield null;
                    }
                    case "equals" -> selbst == a[0];
                    case "hashCode" -> System.identityHashCode(selbst);
                    default -> m.getReturnType() == boolean.class ? false : null;
                });
    }

    private Hausseiten seiten(boolean mitFenster) {
        Hausseiten s = new Hausseiten(befehle, SPRACHE,
                name -> "altfurt".equals(name) ? altfurt : null);
        if (mitFenster) {
            s.gibEingabe(new Dialogeingabe(SPRACHE, spaeter, Logger.getAnonymousLogger()),
                    spaeter, (wer, figur, seite) -> taten.add("oeffne " + seite));
        }
        return s;
    }

    private void mieten() {
        kasse.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(ANNA, "anker", 2_000L).bescheid());
    }

    private static List<String> ziele(Menuetafel t) {
        assertNotNull(t, "eine Tafel erwartet");
        List<String> l = new ArrayList<>();
        for (Menuetafel.Eintrag e : t.eintraege()) {
            if (e.ziel() instanceof Menuetafel.Ziel.Seite s) {
                l.add(s.name());
            }
        }
        return l;
    }

    @Test
    @DisplayName("31nh - Knopf nur fuer den Mieter mit Fenster; Klick schliesst und fragt im naechsten Tick; Gast bekommt das Haus")
    void knopf() {
        mieten();
        Haus h = verzeichnis.mitSchluessel("anker");
        String knopf = Hausseiten.SCHILD + "anker";
        assertTrue(ziele(seiten(true).haus(anna, meinhard, h)).contains(knopf));
        assertTrue(!ziele(seiten(false).haus(anna, meinhard, h)).contains(knopf),
                "ohne Fenster (Kaemmerer-Instanz) kein Knopf");
        assertTrue(!ziele(seiten(true).haus(bert, meinhard, h)).contains(knopf),
                "Gast/Fremder sieht keinen Knopf");
        // Ein Fremder, der den Seitennamen kennt, bekommt nur die Hausseite - kein Fenster.
        assertNotNull(seiten(true).seite(bert, meinhard, knopf));
        assertEquals(List.of(), taten);
        assertNull(seiten(true).seite(anna, meinhard, knopf));
        assertEquals(List.of("zu Anna", "spaeter 1"), taten);
    }

    @Test
    @DisplayName("31ni - Fenster: leer/zu lang/falsche Zeichen abgesagt, Laenge aus der config, vorbelegt; Speichern meldet und schreibt")
    void fenster() {
        Haus h = verzeichnis.mitSchluessel("anker");
        Texteingabe e = Hausseiten.schildEingabe(h, "Alt", 12);
        assertEquals(12, e.hoechstlaenge());
        assertEquals("Alt", e.vorbelegung());
        assertEquals(Texteingabe.Bescheid.LEER, e.pruefe("  ").bescheid());
        assertEquals(Texteingabe.Bescheid.ZU_LANG, e.pruefe("Dreizehn Zeic").bescheid());
        assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN, e.pruefe("<rot>A").bescheid());
        assertEquals(Texteingabe.Bescheid.GUT, e.pruefe(" Zum  Anker ").bescheid());
        assertEquals("Zum Anker", e.pruefe(" Zum  Anker ").text());
        mieten();
        java.time.Instant gefragt = ablage.vonHaus("anker").orElseThrow().gemietetAm();
        List<Component> zeilen = befehle.beschrifte(anna, "anker", "Zum Anker", gefragt);
        assertEquals("Zum Anker", ablage.vonHaus("anker").orElseThrow().schildtext());
        assertEquals(1, zeilen.size());
        assertTrue(Sprachprobe.bild(zeilen.get(0)).contains("Zum Anker"));
        zeilen = befehle.beschrifte(anna, "anker", "a<b", gefragt);
        assertTrue(Sprachprobe.bild(zeilen.get(0)).contains("12"), "Absage nennt die Laenge");
        assertEquals("Zum Anker", ablage.vonHaus("anker").orElseThrow().schildtext());
    }

    @Test
    @DisplayName("31nj - config hausmiete.namensschild-laenge: 1..32, sonst Klage und 15; Neuladezeile a -> b; verdrahtet")
    void config() throws Exception {
        for (String falsch : List.of("0", "33", "x", "2.5")) {
            YamlConfiguration c = new YamlConfiguration();
            c.loadFromString("hausmiete:\n  namensschild-laenge: " + falsch + "\n");
            Hausliste.Ergebnis e = Hausliste.ausKonfiguration(c);
            assertEquals(15, e.werte().namensschildLaenge(), falsch);
            assertTrue(e.klagen().stream().anyMatch(k -> k.startsWith(
                    "hausmiete.namensschild-laenge ist")), falsch + ": " + e.klagen());
        }
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString("hausmiete:\n  namensschild-laenge: 32\n");
        Hauswerte neu = Hausliste.ausKonfiguration(c).werte();
        assertEquals(32, neu.namensschildLaenge());
        assertEquals(List.of("hausmiete.namensschild-laenge: 15 -> 32"),
                Hausliste.neuladezeilen(Hauswerte.VORGABE, neu));
        assertEquals(List.of(), Hausliste.neuladezeilen(neu, neu));
        String plugin = quelle("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(plugin, "geaendert.addAll(uebernimmBahnB(getConfig()));"));
        int a = plugin.indexOf("private void richteHausmenueEin(");
        String haken = plugin.substring(a, plugin.indexOf("hausschildwache.setzeAlle();", a));
        assertTrue(haken.contains("hausseiten.gibEingabe(new Dialogeingabe(sprache,"));
        assertTrue(haken.contains("ortsmenues.melde(\"haus\", hausseiten, HausBefehle.RECHT);"));
        String seiten = quelle("Hausseiten.java");
        assertEquals(1, Quellen.zaehle(seiten, "befehle.beschrifteTat("));
    }

    private static final String FENSTER_VERALTET = "&#d9564dNichts gespeichert: dein"
            + " Mietvertrag fuer"
            + " Zum Anker hat sich geaendert, seit du das Fenster geoeffnet hast.";

    @Test
    @DisplayName("31tb - Fenster nach Neumiete: eigener Satz ohne Befehl, nichts gespeichert,"
            + " gelungen=false; der alte Weg behaelt seinen Satz")
    void fensterNachNeumiete() {
        mieten();
        Haus h = verzeichnis.mitSchluessel("anker");
        java.time.Instant jetzt = ablage.vonHaus("anker").orElseThrow().gemietetAm();
        java.time.Instant alt = jetzt.minusSeconds(3_600L);
        HausBefehle.Antwort a = seiten(true).schildAusFenster(anna, h, "Neu", alt);
        assertEquals(List.of(FENSTER_VERALTET), a.zeilen().stream()
                .map(Sprachprobe::bild).toList());
        assertFalse(a.gelungen());
        assertEquals("", ablage.vonHaus("anker").orElseThrow().schildtext());
        // Derselbe Zustand ohne Fenster-Weiche: der alte Satz mit dem Befehl.
        HausBefehle.Antwort b = befehle.beschrifteTat(anna, "anker", "Neu", alt);
        assertFalse(b.gelungen());
        String befehl = Sprachprobe.bild(b.zeilen().get(0));
        assertTrue(befehl.contains("/haus"), befehl);
        assertEquals(List.of(befehl), befehle.beschrifte(anna, "anker", "Neu", alt).stream()
                .map(Sprachprobe::bild).toList());
        assertEquals("", ablage.vonHaus("anker").orElseThrow().schildtext());
        // Frischer Stand: das Fenster speichert wie bisher.
        HausBefehle.Antwort gut = seiten(true).schildAusFenster(anna, h, "Neu", jetzt);
        assertTrue(gut.gelungen());
        assertEquals("Neu", ablage.vonHaus("anker").orElseThrow().schildtext());
    }

    @Test
    @DisplayName("31tc - setzeSchildtext liefert false: derselbe Fenstersatz, der alte Weg den"
            + " alten Satz; Quelltext: Weiche genau einmal")
    void ablageSagtNein() {
        SpeicherHausmiete echt = new SpeicherHausmiete();
        Hausablage nein = (Hausablage) Proxy.newProxyInstance(
                HausBahnBNamensschildTest.class.getClassLoader(),
                new Class<?>[] {Hausablage.class}, (selbst, m, a) -> {
                    if (m.getName().equals("setzeSchildtext")) {
                        return false;
                    }
                    try {
                        return m.invoke(echt, a);
                    } catch (InvocationTargetException fehler) {
                        throw fehler.getCause();
                    }
                });
        SpeicherKasse k = new SpeicherKasse(0L);
        Hausbuch b = new Hausbuch(nein, k, new Speicherzug(), () -> werte, () -> verzeichnis,
                () -> LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
        k.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(ANNA, "anker", 2_000L).bescheid());
        java.time.Instant jetzt = echt.vonHaus("anker").orElseThrow().gemietetAm();
        HausBefehle bef = new HausBefehle(b, SPRACHE, Logger.getAnonymousLogger(),
                name -> null, id -> null, id -> null);
        Hausseiten s = new Hausseiten(bef, SPRACHE, name -> null);
        HausBefehle.Antwort a = s.schildAusFenster(anna, verzeichnis.mitSchluessel("anker"),
                "Neu", jetzt);
        assertEquals(List.of(FENSTER_VERALTET), a.zeilen().stream()
                .map(Sprachprobe::bild).toList());
        assertFalse(a.gelungen());
        assertEquals("", echt.vonHaus("anker").orElseThrow().schildtext());
        String befehl = Sprachprobe.bild(bef.beschrifteTat(anna, "anker", "Neu", jetzt)
                .zeilen().get(0));
        assertTrue(befehl.contains("/haus"), befehl);
        // Quelltext: der Fenstersatz steht genau einmal, die Weiche nur am Fenster.
        String haus = quelle("HausBefehle.java");
        assertEquals(1, Quellen.zaehle(haus, "HausSatz.SCHILD_VERALTET"));
        assertEquals(1, Quellen.zaehle(haus, "return beschrifteTat(wer, haus, text, gefragt,"
                + " false);"));
        assertEquals(1, Quellen.zaehle(haus,
                "default -> sprache.bau(HausSatz.VERALTET, 1L, Einsatz.keine());\n        };\n"
                + "    }\n\n    static List<Component> raeumZeilen("));
        String seiten = quelle("Hausseiten.java");
        assertEquals(1, Quellen.zaehle(seiten, "befehle.beschrifteTat(wer, h.schluessel(),"
                + " text, gefragt, true)"));
        assertEquals(1, Quellen.zaehle(seiten, "schildAusFenster(wer, h, text, gefragt)"));
        assertEquals(0, Quellen.zaehle(seiten, "SCHILD_VERALTET"));
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new IllegalStateException(name);
    }
}
