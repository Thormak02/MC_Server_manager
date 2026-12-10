package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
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
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Gast einladen per Eingabefenster am Hausmenue, Ausladen je Haus [09.12.2026, B19 Block 1].
 * Das Fenster selbst (Dialog-API) ist ohne Server unerreichbar - geprueft wird die Antwort
 * ueber {@link Hausseiten#gastAusFenster} und per Quelltext, dass das Fenster sie ruft.
 */
class HausBahnBGastTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID CARL = UUID.fromString("00000000-0000-0000-0000-00000000000c");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBGastTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private Hauswerte werte = werte(8);
    private Instant jetzt = LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE).toInstant();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            haus("anker", "Zum Anker", 0), haus("kate", "Die Kate", 100)),
            List.of("patrizier"), List.of()).verzeichnis();
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
            () -> verzeichnis, () -> jetzt, () -> ZONE);
    private final List<String> gesendet = new ArrayList<>();
    private final List<String> taten = new ArrayList<>();
    private final Player anna = spieler(ANNA, "Anna");
    private final Player bert = spieler(BERT, "Bert");
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> switch (name) {
                case "Anna" -> ANNA;
                case "Bert" -> BERT;
                case "Carl" -> CARL;
                default -> null;
            }, id -> BERT.equals(id) ? "Bert" : ANNA.equals(id) ? "Anna"
                    : CARL.equals(id) ? "Carl" : null, id -> null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());
    private final Spaeter spaeter = (ticks, was) -> {
        taten.add("spaeter " + ticks);
        return () -> { };
    };

    private static Haus haus(String schluessel, String name, int x) {
        return new Haus(schluessel, "patrizier", name, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), new Haus.Punkt(x + 1, 0, 1), null, 0);
    }

    private static Hauswerte werte(int gaeste) {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(true, 3, 1, 2, gaeste, stufen, 12);
    }

    private Player spieler(UUID kennung, String name) {
        return (Player) Proxy.newProxyInstance(HausBahnBGastTest.class.getClassLoader(),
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

    private void mieten(String haus) {
        kasse.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(ANNA, haus, 2_000L).bescheid(), haus);
    }

    private Instant beginn(String haus) {
        return ablage.vonHaus(haus).orElseThrow().gemietetAm();
    }

    private static String bild(HausBefehle.Antwort antwort) {
        return bild(antwort.zeilen());
    }

    private static String bild(List<Component> zeilen) {
        StringBuilder b = new StringBuilder();
        for (Component c : zeilen) {
            b.append(Sprachprobe.bild(c)).append('\n');
        }
        return b.toString();
    }

    private static Menuetafel.Eintrag fach(Menuetafel t, int fach) {
        assertNotNull(t, "eine Tafel erwartet");
        for (Menuetafel.Eintrag e : t.eintraege()) {
            if (e.fach() == fach) {
                return e;
            }
        }
        throw new AssertionError("kein Fach " + fach);
    }

    @Test
    @DisplayName("31so - Zwei eigene Haeuser: das Fenster der Kate laedt in die Kate ein,"
            + " nicht ins erste Haus; der Befehl sagt weiter MEHRERE")
    void zweiHaeuserEinladen() {
        mieten("anker");
        mieten("kate");
        String erstes = buch.vertraege(ANNA).get(0).haus();
        assertEquals("anker", erstes, "die Probe zielt auf das NICHT erste Haus");
        Haus kate = verzeichnis.mitSchluessel("kate");
        String zeilen = bild(seiten(true).gastAusFenster(anna, kate, "Bert", beginn("kate")));
        assertTrue(zeilen.contains("Bert ist jetzt Gast in Haus Die Kate"), zeilen);
        assertEquals(List.of(BERT), buch.gaeste("kate"));
        assertEquals(List.of(), buch.gaeste("anker"));
        assertTrue(bild(befehle.gast(anna, "Carl", true)).contains("mehrere Haeuser"));
        assertEquals(List.of(BERT), buch.gaeste("kate"));
        assertEquals(List.of(), buch.gaeste("anker"));
    }

    @Test
    @DisplayName("31sp - Ausladen am Kopf trifft nur SEIN Haus (zwei eigene Haeuser);"
            + " der Befehl ohne Haus sagt MEHRERE und laedt niemanden aus")
    void zweiHaeuserAusladen() {
        mieten("anker");
        mieten("kate");
        assertEquals(Hausbuch.Bescheid.GUT, buch.ladeEin(ANNA, "anker", BERT).bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, buch.ladeEin(ANNA, "kate", BERT).bescheid());
        assertTrue(bild(befehle.gast(anna, "Bert", false)).contains("mehrere Haeuser"));
        assertEquals(List.of(BERT), buch.gaeste("kate"));
        Menuetafel t = seiten(true).seite(anna, meinhard, Hausseiten.GAST_WEG + "kate:Bert");
        assertNotNull(t, "zurueck auf die Gaeste-Seite");
        assertEquals(List.of(), buch.gaeste("kate"));
        assertEquals(List.of(BERT), buch.gaeste("anker"), "das andere Haus bleibt");
        assertEquals(1, gesendet.size(), String.valueOf(gesendet));
        assertTrue(gesendet.get(0).contains("Bert ist kein Gast mehr in Haus Die Kate"),
                gesendet.get(0));
    }

    @Test
    @DisplayName("31sq - Fenster und Befehl sagen dasselbe: unbekannt, man selbst, schon Gast,"
            + " Hoechstzahl - und schreiben nichts")
    void dieselbenSaetze() {
        mieten("anker");
        Haus anker = verzeichnis.mitSchluessel("anker");
        Hausseiten s = seiten(true);
        Instant gefragt = beginn("anker");
        for (String name : List.of("Niemand", "Anna")) {
            String fenster = bild(s.gastAusFenster(anna, anker, name, gefragt));
            assertEquals(bild(befehle.gast(anna, name, true)), fenster, name);
            assertEquals(List.of(), buch.gaeste("anker"), name);
        }
        assertTrue(bild(s.gastAusFenster(anna, anker, "Niemand", gefragt))
                .contains("kennt der Server nicht"));
        assertTrue(bild(s.gastAusFenster(anna, anker, "Anna", gefragt))
                .contains("wohnst schon hier"));
        assertTrue(bild(s.gastAusFenster(anna, anker, "Bert", gefragt)).contains("jetzt Gast"));
        String schon = bild(s.gastAusFenster(anna, anker, "Bert", gefragt));
        assertTrue(schon.contains("schon dein Gast"), schon);
        assertEquals(bild(befehle.gast(anna, "Bert", true)), schon);
        werte = werte(1);
        String deckel = bild(s.gastAusFenster(anna, anker, "Carl", gefragt));
        assertTrue(deckel.contains("hoechstens 1 je Haus"), deckel);
        assertEquals(bild(befehle.gast(anna, "Carl", true)), deckel);
        assertEquals(List.of(BERT), buch.gaeste("anker"));
    }

    @Test
    @DisplayName("31sr - Antwort kommt nach dem Auszug: ohne Vertrag und bei neuem Vertrag"
            + " (anderer Mietbeginn) wird nichts geschrieben")
    void auszugZurAntwortzeit() {
        mieten("anker");
        Haus anker = verzeichnis.mitSchluessel("anker");
        Hausseiten s = seiten(true);
        Instant gefragt = beginn("anker");
        assertEquals(Hausbuch.Bescheid.GUT, buch.raeume("anker", "Probe").bescheid());
        String zeilen = bild(s.gastAusFenster(anna, anker, "Bert", gefragt));
        assertTrue(zeilen.contains("hat sich geaendert, seit du das Fenster"), zeilen);
        assertEquals(List.of(), buch.gaeste("anker"));
        // Ausgezogen und neu gemietet: das alte Fenster schreibt nie auf den neuen Vertrag.
        jetzt = jetzt.plusSeconds(3_600L);
        mieten("anker");
        assertTrue(!gefragt.equals(beginn("anker")), "neuer Mietbeginn");
        zeilen = bild(s.gastAusFenster(anna, anker, "Bert", gefragt));
        assertTrue(zeilen.contains("hat sich geaendert, seit du das Fenster"), zeilen);
        assertEquals(List.of(), buch.gaeste("anker"), "nichts geschrieben");
        // Ein Fremder mit dem Seitennamen bekommt nie eine Einladung durch.
        zeilen = bild(s.gastAusFenster(bert, anker, "Carl", beginn("anker")));
        assertTrue(zeilen.contains("hat sich geaendert, seit du das Fenster"), zeilen);
        assertEquals(List.of(), buch.gaeste("anker"));
        // Mit dem Mietbeginn von JETZT geht es.
        assertTrue(bild(s.gastAusFenster(anna, anker, "Bert", beginn("anker")))
                .contains("jetzt Gast"));
        assertEquals(List.of(BERT), buch.gaeste("anker"));
    }

    @Test
    @DisplayName("31sv - Veraltetes Fenster [B20]: genau haus.gast.veraltet mit dem Anzeigenamen,"
            + " ohne Befehl, nichts geschrieben; der Befehlsweg behaelt seine Saetze")
    void veraltetEigenerSatz() {
        mieten("anker");
        Haus anker = verzeichnis.mitSchluessel("anker");
        Hausseiten s = seiten(true);
        Instant gefragt = beginn("anker");
        assertEquals(Hausbuch.Bescheid.GUT, buch.raeume("anker", "Probe").bescheid());
        jetzt = jetzt.plusSeconds(3_600L);
        mieten("anker");
        String zeilen = bild(s.gastAusFenster(anna, anker, "Bert", gefragt));
        assertEquals(bild(SPRACHE.bau(HausSatz.GAST_VERALTET, 1L,
                Einsatz.von("haus", "Zum Anker"))), zeilen);
        assertTrue(zeilen.contains("Nicht eingetragen: dein Mietvertrag fuer Zum Anker hat sich"
                + " geaendert"), zeilen);
        assertTrue(!zeilen.contains("/haus") && !zeilen.contains("anker"), zeilen);
        assertEquals(List.of(), buch.gaeste("anker"), "nichts geschrieben");
        // Der Befehlsweg bleibt, wie er war: ohne eigenes Haus KEIN_HAUS, bei zwei Haeusern
        // MEHRERE, ein unerwarteter Bescheid der Gast-Tat der allgemeine haus.veraltet.
        assertEquals(bild(SPRACHE.bau(HausSatz.KEIN_HAUS, 1L, Einsatz.keine())),
                bild(befehle.gast(bert, "Carl", true)));
        mieten("kate");
        assertTrue(bild(befehle.gast(anna, "Bert", true)).contains("Du mietest mehrere Haeuser"));
        String allgemein = bild(HausBefehle.gastZeilen(SPRACHE, new Hausbuch.Ergebnis(
                Hausbuch.Bescheid.VERALTET, 0L, 0L, 0L, null), "Zum Anker", "Bert", true));
        assertEquals(bild(SPRACHE.bau(HausSatz.VERALTET, 1L, Einsatz.keine())), allgemein);
        assertTrue(allgemein.contains("/haus"), allgemein);
        assertEquals(List.of(), buch.gaeste("anker"));
        assertEquals(List.of(), buch.gaeste("kate"));
    }

    @Test
    @DisplayName("31ss - Knopf: mit Fenster eine Seite (zu, naechster Tick), ohne Fenster der"
            + " Befehlsvorschlag; ein Fremder bekommt kein Fenster")
    void knopf() {
        mieten("anker");
        Haus anker = verzeichnis.mitSchluessel("anker");
        Menuetafel.Eintrag mit = fach(seiten(true).gaeste(anna, meinhard, anker), 38);
        assertEquals(new Menuetafel.Ziel.Seite(Hausseiten.EINLADEN + "anker"), mit.ziel());
        Menuetafel.Eintrag ohne = fach(seiten(false).gaeste(anna, meinhard, anker), 38);
        assertEquals(new Menuetafel.Ziel.Vorschlag(HausBefehle.ARGUMENT + " "
                + HausBefehle.GAST), ohne.ziel());
        assertNotNull(seiten(true).seite(bert, meinhard, Hausseiten.EINLADEN + "anker"));
        assertNotNull(seiten(false).seite(anna, meinhard, Hausseiten.EINLADEN + "anker"));
        assertEquals(List.of(), taten);
        assertNull(seiten(true).seite(anna, meinhard, Hausseiten.EINLADEN + "anker"));
        assertEquals(List.of("zu Anna", "spaeter 1"), taten);
    }

    @Test
    @DisplayName("31st - Befehl mit einem Haus unveraendert; das Fenster nimmt die Namensregel"
            + " der Gaeste-Koepfe (16 Zeichen, A-Z a-z 0-9 _)")
    void befehlUndFeld() {
        mieten("anker");
        assertTrue(bild(befehle.gast(anna, "Bert", true))
                .contains("Bert ist jetzt Gast in Haus Zum Anker"));
        assertTrue(bild(befehle.gast(anna, "Bert", false))
                .contains("Bert ist kein Gast mehr in Haus Zum Anker"));
        Texteingabe e = Hausseiten.gastEingabe(verzeichnis.mitSchluessel("anker"));
        assertEquals(16, e.hoechstlaenge());
        assertEquals("", e.vorbelegung());
        assertEquals(Texteingabe.Bescheid.GUT, e.pruefe(" Bert_2 ").bescheid());
        assertEquals("Bert_2", e.pruefe(" Bert_2 ").text());
        assertEquals(Texteingabe.Bescheid.LEER, e.pruefe("  ").bescheid());
        assertEquals(Texteingabe.Bescheid.ZU_LANG, e.pruefe("A234567890123456X").bescheid());
        assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN, e.pruefe("Be rt").bescheid());
        assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN, e.pruefe("<rot>").bescheid());
    }

    @Test
    @DisplayName("31su - Tafel: das Fenster ruft gastAusFenster, Knopf und Kopf rufen DIE"
            + " Gast-Tat mit ihrem Haus, der Befehl reicht sein einziges Haus hinein")
    void tafel() {
        String seiten = quelle("Hausseiten.java");
        int a = seiten.indexOf("private Menuetafel einladen(");
        String knopf = seiten.substring(a, seiten.indexOf("HausBefehle.Antwort gastAusFenster(", a));
        assertEquals(1, Quellen.zaehle(knopf, "antworte(wer, gastAusFenster(wer, h, name,"
                + " gefragt));"));
        assertEquals(1, Quellen.zaehle(knopf, "java.time.Instant gefragt = v.gemietetAm();"));
        assertEquals(2, Quellen.zaehle(knopf, "oeffner.oeffne("));
        assertEquals(1, Quellen.zaehle(seiten, "gastAusFenster(wer, h, name, gefragt)"));
        assertEquals(1, Quellen.zaehle(seiten,
                "return befehle.gastTat(wer, h.schluessel(), name, true, true);"));
        assertEquals(1, Quellen.zaehle(seiten,
                "antworte(wer, befehle.gastTat(wer, h.schluessel(), t[1], false));"));
        assertEquals(2, Quellen.zaehle(seiten, "befehle.gastTat("), "nur Fenster und Kopf");
        assertEquals(0, Quellen.zaehle(seiten, "befehle.gast("), "nur mit Bescheid");
        assertEquals(2, Quellen.zaehle(seiten, ".matches(SPIELERNAME)"));
        String haus = quelle("HausBefehle.java");
        assertEquals(1, Quellen.zaehle(haus, "buch.ladeEin("));
        assertEquals(1, Quellen.zaehle(haus, "buch.entferneGast("));
        assertEquals(1, Quellen.zaehle(haus,
                "return gast(spieler, eigene.get(0).haus(), name, dazu);"));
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
