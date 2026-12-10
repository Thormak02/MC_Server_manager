package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import de.freimarken.kern.Zug;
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
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Klaenge der Hausseiten [09.12.2026, B21]: nach einer Tat genau EIN Klang - erfolg,
 * wenn sie gelang, sonst absage (auch UNGEWISS). Seitenbau klingt hier nie (das tut
 * Ortsmenues beim Zeigen), der Befehlsweg nie. Die Attrappe schreibt playSound mit.
 */
class HausBahnBKlangTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Figurenliste.Klaenge KLAENGE = new Figurenliste.Klaenge(
            "probe:oeffnen", "probe:blaettern", "probe:bestaetigen", "probe:absage",
            "probe:erfolg");

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBKlangTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Hauswerte werte = werte();
    private final Instant jetzt = LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE)
            .toInstant();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            haus("anker", "Zum Anker", 0), haus("kate", "Die Kate", 100)),
            List.of("patrizier"), List.of()).verzeichnis();
    /** Ungewiss: die Tat laeuft, das Festschreiben meldet sich nicht zurueck. */
    private boolean ungewiss;
    private final Speicherzug speicherzug = new Speicherzug();
    private final Zug zug = new Zug() {
        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            T t = speicherzug.fuehreAus(tat);
            if (ungewiss) {
                throw new Zug.Ungewiss(new IllegalStateException("Probe"));
            }
            return t;
        }
    };
    private final Hausbuch buch = new Hausbuch(ablage, kasse, zug, () -> werte,
            () -> verzeichnis, () -> jetzt, () -> ZONE);
    private final List<String> gesendet = new ArrayList<>();
    private final List<String> klaenge = new ArrayList<>();
    private final Player anna = spieler(ANNA, "Anna", 1);
    private final Player bert = spieler(BERT, "Bert", 1);
    private final Player annaFern = spieler(ANNA, "Anna", 500);
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> switch (name) {
                case "Anna" -> ANNA;
                case "Bert" -> BERT;
                default -> null;
            }, id -> BERT.equals(id) ? "Bert" : ANNA.equals(id) ? "Anna" : null, id -> null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());

    private static Haus haus(String schluessel, String name, int x) {
        return new Haus(schluessel, "patrizier", name, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), new Haus.Punkt(x + 1, 0, 1), null, 0);
    }

    private static Hauswerte werte() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(true, 3, 1, 2, 8, stufen, 12);
    }

    private Player spieler(UUID kennung, String name, int x) {
        return (Player) Proxy.newProxyInstance(HausBahnBKlangTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> kennung;
                    case "getName" -> name;
                    case "getLocation" -> new Location(altfurt, x, 0, x);
                    case "playSound" -> {
                        // Vor allem anderen mitschreiben - auch ein werfender Aufruf zaehlt.
                        if (a != null && a.length == 1 && a[0] instanceof Sound s) {
                            klaenge.add(s.name().asString());
                        } else {
                            klaenge.add("andere Form");
                        }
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

    private Hausseiten seiten(Supplier<Figurenliste.Klaenge> k) {
        Hausseiten s = new Hausseiten(befehle, SPRACHE,
                name -> "altfurt".equals(name) ? altfurt : null);
        if (k != null) {
            s.gibKlaenge(k);
        }
        return s;
    }

    private Hausseiten seiten() {
        return seiten(() -> KLAENGE);
    }

    /** Mietet ueber das Menue: Ja-Seite (kein Klang), dann die Tat. */
    private Menuetafel mieteUeberMenue(Hausseiten s, Player wer, String haus) {
        assertNotNull(s.seite(wer, meinhard, Hausseiten.JA_MIETEN + haus), "Ja-Seite");
        return s.seite(wer, meinhard, Hausseiten.TU_MIETEN + haus);
    }

    private void geld(UUID wer, long betrag) {
        kasse.gutschreiben(wer, betrag, Buchungsgrund.TAGESBONUS);
    }

    @Test
    @DisplayName("31sw - Gelungen: Miete, Kuendigung, Gast ausladen - je GENAU ein erfolg;"
            + " Fenster-Antworten (Gast, Schild) tragen gelungen")
    void gelungen() {
        Hausseiten s = seiten();
        geld(ANNA, 2_000L);
        assertNull(mieteUeberMenue(s, anna, "anker"));
        assertEquals(List.of("probe:erfolg"), klaenge, String.valueOf(gesendet));
        assertTrue(buch.vertrag("anker") != null, "gemietet");
        klaenge.clear();
        assertEquals(Hausbuch.Bescheid.GUT, buch.ladeEin(ANNA, "anker", BERT).bescheid());
        assertNotNull(s.seite(anna, meinhard, Hausseiten.GAST_WEG + "anker:Bert"),
                "die Gaeste-Seite bleibt");
        assertEquals(List.of("probe:erfolg"), klaenge);
        assertEquals(List.of(), buch.gaeste("anker"));
        klaenge.clear();
        Haus anker = verzeichnis.mitSchluessel("anker");
        Instant beginn = buch.vertrag("anker").gemietetAm();
        assertTrue(s.gastAusFenster(anna, anker, "Bert", beginn).gelungen());
        assertTrue(befehle.beschrifteTat(anna, "anker", "Zum Anker", beginn).gelungen());
        assertEquals(List.of(), klaenge, "die Antwort selbst klingt erst im Fenster-Rueckruf");
        assertNotNull(s.seite(anna, meinhard, Hausseiten.JA_KUENDIGEN + "anker"));
        assertEquals(List.of(), klaenge, "Ja-Seite: kein Klang aus Hausseiten");
        assertNull(s.seite(anna, meinhard, Hausseiten.TU_KUENDIGEN + "anker"));
        assertEquals(List.of("probe:erfolg"), klaenge, String.valueOf(gesendet));
        assertTrue(buch.vertrag("anker").gekuendigt());
    }

    @Test
    @DisplayName("31sx - Abgelehnt: kein Geld, fremdes Haus, fern, veraltet, UNGEWISS - je"
            + " GENAU ein absage, nichts gebucht")
    void abgelehnt() {
        Hausseiten s = seiten();
        // Kein Geld: Angebot steht, dann ist das Guthaben weg.
        geld(ANNA, 2_000L);
        assertNotNull(s.seite(anna, meinhard, Hausseiten.JA_MIETEN + "anker"));
        assertTrue(kasse.abbuchen(ANNA, 2_000L, Buchungsgrund.HAUS_MIETE));
        assertNull(s.seite(anna, meinhard, Hausseiten.TU_MIETEN + "anker"));
        assertEquals(List.of("probe:absage"), klaenge, String.valueOf(gesendet));
        assertNull(buch.vertrag("anker"));
        // Fern: Absage vor jeder Buchung.
        klaenge.clear();
        geld(ANNA, 2_000L);
        assertNull(s.seite(annaFern, meinhard, Hausseiten.TU_MIETEN + "anker"));
        assertEquals(List.of("probe:absage"), klaenge);
        assertNull(buch.vertrag("anker"));
        // Fremdes Haus: Bert kuendigt Annas Haus / mietet es.
        assertNull(mieteUeberMenue(s, anna, "anker"));
        klaenge.clear();
        assertNull(s.seite(bert, meinhard, Hausseiten.TU_KUENDIGEN + "anker"));
        assertEquals(List.of("probe:absage"), klaenge, String.valueOf(gesendet));
        klaenge.clear();
        assertNull(s.seite(bert, meinhard, Hausseiten.JA_MIETEN + "anker"));
        assertEquals(List.of("probe:absage"), klaenge, "belegt: kein Angebot");
        assertFalse(buch.vertrag("anker").gekuendigt());
        // Veraltet: das Fenster wurde vor einem anderen Vertrag geoeffnet.
        Haus anker = verzeichnis.mitSchluessel("anker");
        assertFalse(s.gastAusFenster(anna, anker, "Bert", Instant.EPOCH).gelungen());
        assertFalse(befehle.beschrifteTat(anna, "anker", "a<b",
                buch.vertrag("anker").gemietetAm()).gelungen());
        assertFalse(befehle.zahlenTat(anna).gelungen(), "nichts offen");
        // UNGEWISS: vielleicht gebucht - absage, nie erfolg.
        klaenge.clear();
        geld(ANNA, 2_000L);
        ungewiss = true;
        assertNull(mieteUeberMenue(s, anna, "kate"));
        assertEquals(List.of("probe:absage"), klaenge, String.valueOf(gesendet));
        String satz = Sprachprobe.bild(SPRACHE.bau(HausSatz.UNGEWISS, 1L,
                Einsatz.keine()).get(0));
        assertEquals(satz, gesendet.get(gesendet.size() - 1));
    }

    @Test
    @DisplayName("31sy - Seitenwechsel ueber Hausseiten: KEIN Klang (Start, Haus, Ja-Seiten,"
            + " Gaeste, Kaemmerer-Knopf) - die Seitenklaenge spielt Ortsmenues")
    void seitenwechselStill() {
        Hausseiten s = seiten();
        geld(ANNA, 2_000L);
        List<String> seitenNamen = List.of(Figurmenue.START, Hausseiten.HAUS + "anker",
                Hausseiten.JA_MIETEN + "anker", Hausseiten.HAUS + "kate");
        for (String seite : seitenNamen) {
            assertNotNull(s.seite(anna, meinhard, seite), seite);
        }
        assertEquals(List.of(), klaenge, "vor der Miete");
        assertNull(s.seite(anna, meinhard, Hausseiten.TU_MIETEN + "anker"));
        klaenge.clear();
        for (String seite : List.of(Figurmenue.START, Hausseiten.HAUS + "anker",
                Hausseiten.GAESTE + "anker", Hausseiten.JA_KUENDIGEN + "anker",
                Hausseiten.JA_ZAHLEN, "unbekannt")) {
            assertNotNull(s.seite(anna, meinhard, seite), seite);
        }
        assertNull(s.kaemmererKnopf(anna, 10), "ohne Schuld kein Knopf");
        assertNotNull(s.kaemmererSeite(anna, meinhard, Hausseiten.KF_JA_ZAHLEN,
                () -> s.start(anna, meinhard)));
        assertEquals(List.of(), klaenge, "nach der Miete");
    }

    @Test
    @DisplayName("31sz - Still: ohne Lieferant, Lieferant liefert null, leerer Schluessel;"
            + " der Befehlsweg /haus klingt nie und sagt dasselbe")
    void still() {
        geld(ANNA, 6_000L);
        assertNull(mieteUeberMenue(seiten(null), anna, "anker"));
        assertNotNull(seiten(() -> null).seite(anna, meinhard,
                Hausseiten.JA_KUENDIGEN + "anker"));
        assertNull(seiten(() -> null).seite(anna, meinhard, Hausseiten.TU_KUENDIGEN + "anker"));
        Hausseiten leer = seiten(() -> new Figurenliste.Klaenge("", "", "", " ", ""));
        assertNull(mieteUeberMenue(leer, anna, "kate"));
        assertNull(leer.seite(annaFern, meinhard, Hausseiten.TU_MIETEN + "kate"));
        assertEquals(List.of(), klaenge, String.valueOf(gesendet));
        assertTrue(buch.vertrag("anker").gekuendigt() && buch.vertrag("kate") != null);
        // Der Befehlsweg: dieselben Zeilen wie die Tat, ohne Klang.
        gesendet.clear();
        assertTrue(bild(befehle.gast(anna, "Bert", true)).contains("mehrere Haeuser"));
        String befehl = bild(befehle.kuendigen(bert, "kate", true));
        assertEquals(befehl, bild(befehle.kuendigenTat(bert, "kate", true).zeilen()));
        assertEquals(List.of(), klaenge);
    }

    @Test
    @DisplayName("31ta - Quelltext: EINE Klangstelle in Hausseiten, Taten nur mit Bescheid,"
            + " HausBefehle klingt nie, beide Instanzen in richteHausmenueEin verdrahtet")
    void tafel() {
        String seiten = quelle("Hausseiten.java");
        assertEquals(1, Quellen.zaehle(seiten, "Ortsmenues.klinge("));
        assertEquals(0, Quellen.zaehle(seiten, "playSound"));
        assertEquals(1, Quellen.zaehle(seiten, "antwort.gelungen() ? satz.erfolg() :"
                + " satz.absage()"));
        for (String tat : List.of("befehle.heimTat(", "befehle.mietenTat(",
                "befehle.kuendigenTat(", "befehle.zahlenTat(", "befehle.beschrifteTat(")) {
            assertEquals(1, Quellen.zaehle(seiten, tat), tat);
        }
        assertEquals(2, Quellen.zaehle(seiten, "befehle.gastTat("));
        for (String alt : List.of("befehle.heim(", "befehle.mieten(", "befehle.kuendigen(wer,"
                + " h.schluessel(), true)", "befehle.zahlen(", "befehle.beschrifte(",
                "befehle.gast(", "senden(wer, befehle.", "senden(wer, gastAusFenster")) {
            assertEquals(0, Quellen.zaehle(seiten, alt), alt);
        }
        // Die Rueckrufe der Fenster und der Kopf gehen ueber antworte, nicht ueber senden
        // (Kopf, fertig, Gast- und Namensschild-Fenster [B23]).
        // [B24] dazu der Rueckruf nach dem Heim-Sprung (nachHeim).
        // [B25] dazu "das Haus ist weg" (weg).
        assertEquals(6, Quellen.zaehle(seiten, "antworte(wer, "));
        String haus = quelle("HausBefehle.java");
        assertEquals(0, Quellen.zaehle(haus, "klinge("));
        assertEquals(0, Quellen.zaehle(haus, "playSound"));
        for (String einzeiler : List.of("return mietenTat(wer, haus, bestaetigt).zeilen();",
                "return zahlenTat(wer).zeilen();",
                "return kuendigenTat(wer, haus, bestaetigt).zeilen();",
                "return gastTat(wer, haus, name, dazu).zeilen();",
                "return beschrifteTat(wer, haus, text, gefragt).zeilen();",
                "return heimTat(wer, haus).zeilen();")) {
            assertEquals(1, Quellen.zaehle(haus, einzeiler), einzeiler);
        }
        assertEquals(1, Quellen.zaehle(haus,
                "vollzogen && e.bescheid() == Hausbuch.Bescheid.GUT);"));
        String plugin = quelle("FreimarkenPlugin.java");
        int a = plugin.indexOf("private void richteHausmenueEin(");
        String haken = plugin.substring(a, plugin.indexOf("hausschildwache.setzeAlle();", a));
        assertTrue(haken.contains("hausseiten.gibKlaenge(() -> figurenklaenge);"), haken);
        assertTrue(haken.contains("kaemmererseiten.gibKlaenge(() -> figurenklaenge);"), haken);
        assertEquals(2, Quellen.zaehle(plugin, ".gibKlaenge("));
    }

    private static String bild(List<Component> zeilen) {
        StringBuilder b = new StringBuilder();
        for (Component c : zeilen) {
            b.append(Sprachprobe.bild(c)).append('\n');
        }
        return b.toString();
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
