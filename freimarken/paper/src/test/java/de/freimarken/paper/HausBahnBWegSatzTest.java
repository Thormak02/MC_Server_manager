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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der eigene Satz "Haus gibt es nicht mehr" [10.12.2026, B27]: Faellt ein Haus aus dem
 * Verzeichnis, waehrend der Spieler im Hausmenue oder in einem Eingabefenster ist, sagt
 * JEDER Wegfall-Weg {@code haus.weg} - gewaehlt an EINER Stelle (HausBefehle.hausWeg). Der
 * Satz fuer ein unbekanntes Haus (mit dem Verweis auf /haus) bleibt dem Tippfehler im Befehl.
 * Aufbau der Probe wie HausBahnBSchildWegTest (Ablage schreibt VOR dem Weiterreichen mit).
 */
class HausBahnBWegSatzTest {

    /** Der neue Satz, woertlich - so liest ihn der Spieler. */
    private static final String WORT =
            "&#d9564dDas Haus anker gibt es nicht mehr - nichts geaendert.";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Figurenliste.Klaenge KLAENGE = new Figurenliste.Klaenge(
            "probe:oeffnen", "probe:blaettern", "probe:bestaetigen", "probe:absage",
            "probe:erfolg");

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBWegSatzTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete echt = new SpeicherHausmiete();
    /** Jeder Aufruf der Ablage, beim Namen - mitgeschrieben VOR dem Weiterreichen. */
    private final List<String> ablagerufe = new ArrayList<>();
    private final Hausablage ablage = (Hausablage) Proxy.newProxyInstance(
            HausBahnBWegSatzTest.class.getClassLoader(), new Class<?>[] {Hausablage.class},
            (selbst, m, a) -> {
                ablagerufe.add(m.getName());
                try {
                    return m.invoke(echt, a);
                } catch (InvocationTargetException fehler) {
                    throw fehler.getCause();
                }
            });
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Hauswerte werte = werte();
    private final Instant jetzt = LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE)
            .toInstant();
    /** Das Verzeichnis - die Probe tauscht es aus wie ein Neuladen der config.yml. */
    private Hausverzeichnis verzeichnis = verzeichnis(true);
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
            () -> verzeichnis, () -> jetzt, () -> ZONE);
    private final List<String> nachzuege = new ArrayList<>();
    private final List<String> gesendet = new ArrayList<>();
    private final List<String> klaenge = new ArrayList<>();
    private int zugemacht;
    private final Player anna = spieler();
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> "Anna".equals(name) ? ANNA : null,
            id -> ANNA.equals(id) ? "Anna" : null, id -> null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());
    /** Die geoeffneten Seiten des Oeffners (wie hausmenues::oeffneSeite). */
    private final List<String> geoeffnet = new ArrayList<>();
    private final Spaeter spaeter = (ticks, was) -> () -> { };
    private final Hausseiten s = seiten(true);

    private static Haus haus(String schluessel, String name, int x) {
        return new Haus(schluessel, "patrizier", name, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), new Haus.Punkt(x + 1, 0, 1), null, 0);
    }

    private static Hausverzeichnis verzeichnis(boolean mitAnker) {
        List<Haus> haeuser = new ArrayList<>();
        if (mitAnker) {
            haeuser.add(haus("anker", "Zum Anker", 0));
        }
        haeuser.add(haus("kate", "Die Kate", 100));
        return Hausverzeichnis.pruefe(haeuser, List.of("patrizier"), List.of()).verzeichnis();
    }

    private static Hauswerte werte() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(true, 3, 1, 2, 8, stufen, 12);
    }

    private Player spieler() {
        return (Player) Proxy.newProxyInstance(HausBahnBWegSatzTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> ANNA;
                    case "getName" -> "Anna";
                    case "getLocation" -> new Location(altfurt, 1, 0, 1);
                    case "closeInventory" -> {
                        zugemacht++;
                        yield null;
                    }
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

    private Hausseiten seiten(boolean mitOeffner) {
        Hausseiten h = new Hausseiten(befehle, SPRACHE,
                name -> "altfurt".equals(name) ? altfurt : null);
        h.gibKlaenge(() -> KLAENGE);
        if (mitOeffner) {
            h.gibEingabe(new Dialogeingabe(SPRACHE, spaeter, Logger.getAnonymousLogger()),
                    spaeter, (wer, figur, seite) -> {
                        geoeffnet.add(seite);
                        return s.seite(wer, figur, seite) != null;
                    });
        }
        return h;
    }

    /** Anna mietet Zum Anker - ohne Menue, ohne Klang; zurueck kommt der Mietbeginn. */
    private Instant annaMietet() {
        buch.gibNachzug(nachzuege::add);
        kasse.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(ANNA, "anker", 2_000L).bescheid());
        return buch.vertrag("anker").gemietetAm();
    }

    private void leeren() {
        klaenge.clear();
        gesendet.clear();
        geoeffnet.clear();
        ablagerufe.clear();
        nachzuege.clear();
        zugemacht = 0;
    }

    /** Das Bild jeder Zeile, wie der Spieler sie liest. */
    private static List<String> bilder(List<Component> zeilen) {
        return zeilen.stream().map(Sprachprobe::bild).toList();
    }

    @Test
    @DisplayName("31tx - jeder Wegfall-Weg der Hausseiten (8 Zweige, Gast- und Schild-Fenster):"
            + " der Satz HAUS_WEG woertlich, EIN absage (nach dem Gast-Fenster keiner), nichts"
            + " gebucht, Ablage nie gefragt, das Menue einmal zu")
    void jederWegfallWeg() {
        Haus anker = verzeichnis.mitSchluessel("anker");
        Instant beginn = annaMietet();
        long vorher = kasse.guthaben(ANNA);
        verzeichnis = verzeichnis(false);
        Hausseiten ohne = seiten(false);
        List<String> seitennamen = List.of(Hausseiten.HEIM + "anker",
                Hausseiten.SCHILD + "anker", Hausseiten.EINLADEN + "anker",
                Hausseiten.HAUS + "anker", Hausseiten.JA_MIETEN + "anker",
                Hausseiten.TU_MIETEN + "anker", Hausseiten.JA_KUENDIGEN + "anker",
                Hausseiten.TU_KUENDIGEN + "anker", Hausseiten.GAESTE + "anker",
                Hausseiten.GAST_WEG + "anker:Bert", Hausseiten.GAESTE_NACH_TAT + "anker");
        for (String seite : seitennamen) {
            leeren();
            assertNull(ohne.seite(anna, meinhard, seite), seite);
            assertEquals(List.of(WORT), gesendet, seite);
            assertFalse(gesendet.get(0).contains("{"), seite);
            assertEquals(seite.startsWith(Hausseiten.GAESTE_NACH_TAT) ? List.of()
                    : List.of("probe:absage"), klaenge, seite);
            assertEquals(List.of(), ablagerufe, seite);
            assertEquals(List.of(), nachzuege, seite);
            assertEquals(1, zugemacht, seite);
        }
        leeren();
        ohne.nachGastFenster(anna, meinhard, anker, "Bert", beginn);
        assertEquals(List.of(WORT), gesendet);
        assertEquals(List.of("probe:absage"), klaenge);
        assertEquals(List.of(), ablagerufe, "keine Einladung");
        leeren();
        ohne.nachSchildFenster(anna, meinhard, anker, "Neu", beginn);
        assertEquals(List.of(WORT), gesendet);
        assertEquals(List.of("probe:absage"), klaenge);
        assertEquals(List.of(), ablagerufe, "nichts beschriftet");
        assertEquals("", echt.vonHaus("anker").orElseThrow().schildtext());
        assertEquals(vorher, kasse.guthaben(ANNA), "keine Buchung seit der Miete");
        // Gegenbeispiel: dieselbe Seite mit dem Haus im Verzeichnis zeigt das Haus.
        verzeichnis = verzeichnis(true);
        leeren();
        assertNotNull(ohne.seite(anna, meinhard, Hausseiten.HAUS + "anker"));
        assertEquals(List.of(), gesendet);
    }

    @Test
    @DisplayName("31ty - Befehlsweg: das Namensschild ohne Haus sagt HAUS_WEG; ein Tippfehler bei"
            + " /haus mieten bleibt der UNBEKANNT-Satz mit dem Verweis auf /haus")
    void tippfehlerBleibtUnbekannt() {
        Instant beginn = annaMietet();
        verzeichnis = verzeichnis(false);
        leeren();
        HausBefehle.Antwort a = befehle.beschrifteTat(anna, "anker", "Neu", beginn, false);
        assertFalse(a.gelungen());
        assertEquals(List.of(WORT), bilder(a.zeilen()));
        assertEquals(List.of(), ablagerufe);
        verzeichnis = verzeichnis(true);
        for (boolean bestaetigt : List.of(false, true)) {
            List<String> zeilen = bilder(befehle.mieten(anna, "zzz", bestaetigt));
            assertEquals(List.of("&#d9564dEin Haus zzz gibt es nicht - /haus zeigt die freien."),
                    zeilen, "bestaetigt=" + bestaetigt);
            assertFalse(zeilen.get(0).contains("gibt es nicht mehr"));
        }
    }

    @Test
    @DisplayName("31tz - Quelltext: HAUS_WEG an genau EINER Stelle gewaehlt (HausBefehle.hausWeg);"
            + " Aufrufer genau Hausseiten.weg und HausBefehle.beschrifteTat; UNBEKANNT nur in"
            + " den Mietzeilen")
    void eineStelle() {
        Map<String, Integer> satz = new TreeMap<>();
        Map<String, Integer> rufe = new TreeMap<>();
        for (Path datei : Quellen.alleDateien()) {
            String text = Quellen.text(datei);
            String name = datei.getFileName().toString();
            int s = Quellen.zaehle(text, "HausSatz.HAUS_WEG");
            int r = Quellen.zaehle(text, "hausWeg(");
            if (s > 0) {
                satz.put(name, s);
            }
            if (r > 0) {
                rufe.put(name, r);
            }
        }
        assertEquals(Map.of("HausBefehle.java", 1), satz);
        // HausBefehle: die Bauweise selbst und der Riegel in beschrifteTat; Hausseiten: weg.
        assertEquals(Map.of("HausBefehle.java", 2, "Hausseiten.java", 1), rufe);
        String haus = quelle("HausBefehle.java");
        int bau = haus.indexOf("static List<Component> hausWeg(Sprache sprache, String haus) {");
        assertTrue(bau > 0, "die Bauweise");
        assertTrue(haus.indexOf("HausSatz.HAUS_WEG") > bau
                && haus.indexOf("HausSatz.HAUS_WEG") < haus.indexOf("}", bau), "im Rumpf");
        int tat = haus.indexOf("Antwort beschrifteTat(Player wer, String haus, String text,"
                + " Instant gefragt,");
        int ruf = haus.indexOf("return Antwort.nein(hausWeg(sprache, haus));");
        assertTrue(ruf > tat && ruf < haus.indexOf("Antwort heimTat(", tat), "in beschrifteTat");
        assertEquals(1, Quellen.zaehle(haus, "HausSatz.UNBEKANNT"), "nur mietZeilen");
        int miet = haus.indexOf("static List<Component> mietZeilen(");
        assertTrue(haus.indexOf("HausSatz.UNBEKANNT") > miet, "in mietZeilen");
        String seiten = quelle("Hausseiten.java");
        int weg = seiten.indexOf("private Menuetafel weg(");
        int r = seiten.indexOf("HausBefehle.hausWeg(sprache, ");
        assertTrue(r > weg && r < seiten.indexOf("private Menuetafel fern(", weg), "in weg");
    }

    @Test
    @DisplayName("31ua - Messung NBSP (fuer F28): Schildtext und Gastname aus lauter (char) 0x00A0"
            + " werden abgewiesen, auch ein Schildtext mit NBSP zwischen Woertern")
    void nbspMessung() {
        char nbsp = (char) 0x00A0;
        String lauter = "" + nbsp + nbsp + nbsp;
        assertFalse(Hausbuch.schildtextBrauchbar(lauter, 15), "lauter NBSP");
        assertFalse(Hausbuch.schildtextBrauchbar("Zum" + nbsp + "Anker", 15), "NBSP innen");
        assertTrue(Hausbuch.schildtextBrauchbar("Zum Anker", 15), "Gegenbeispiel");
        assertFalse(lauter.matches(Hausseiten.SPIELERNAME), "Gastname");
        assertTrue("Bert".matches(Hausseiten.SPIELERNAME), "Gegenbeispiel");
        // strip() nimmt NBSP NICHT weg (kein Character.isWhitespace) - abgewiesen wird er nur,
        // weil die Zeichenliste ihn nicht kennt.
        assertEquals(lauter, lauter.strip());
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
