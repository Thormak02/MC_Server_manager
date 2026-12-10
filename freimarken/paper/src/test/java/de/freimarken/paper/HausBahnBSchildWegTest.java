package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
 * Das Namensschild-Fenster nach dem Wegfall des Hauses [10.12.2026, B26]: Faellt das Haus
 * aus dem Verzeichnis, waehrend das Fenster offen ist, bleibt die Tat aus - EIN Satz, EIN
 * absage, dann die Startseite still (die Stelle {@code weg} aus B25). Der Befehlsweg
 * (HausBefehle.beschrifteTat) sagt den Satz fuer ein unbekanntes Haus und beschriftet nichts.
 * Die Ablage schreibt jeden Aufruf VOR dem Weiterreichen mit - so ist sichtbar, dass
 * Hausbuch.beschrifte gar nicht erst gefragt wird.
 */
class HausBahnBSchildWegTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Figurenliste.Klaenge KLAENGE = new Figurenliste.Klaenge(
            "probe:oeffnen", "probe:blaettern", "probe:bestaetigen", "probe:absage",
            "probe:erfolg");

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBSchildWegTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete echt = new SpeicherHausmiete();
    /** Jeder Aufruf der Ablage, beim Namen - mitgeschrieben VOR dem Weiterreichen. */
    private final List<String> ablagerufe = new ArrayList<>();
    private final Hausablage ablage = (Hausablage) Proxy.newProxyInstance(
            HausBahnBSchildWegTest.class.getClassLoader(), new Class<?>[] {Hausablage.class},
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
        return (Player) Proxy.newProxyInstance(HausBahnBSchildWegTest.class.getClassLoader(),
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

    /**
     * Der Satz fuer "anker gibt es nicht mehr" [B27] - woertlich, durch die Sprache aus dem Jar
     * gerendert, ohne offene Klammer.
     */
    private static String wegSatz() {
        List<Component> zeilen = SPRACHE.bau(HausSatz.HAUS_WEG, 1L,
                Einsatz.von("haus", "anker"));
        assertEquals(1, zeilen.size());
        String satz = Sprachprobe.bild(zeilen.get(0));
        assertEquals("&#d9564dDas Haus anker gibt es nicht mehr - nichts geaendert.", satz);
        assertFalse(satz.contains("{"), satz);
        return satz;
    }

    private void leeren() {
        klaenge.clear();
        gesendet.clear();
        geoeffnet.clear();
        ablagerufe.clear();
        nachzuege.clear();
        zugemacht = 0;
    }

    private String schild() {
        return echt.vonHaus("anker").orElseThrow().schildtext();
    }

    @Test
    @DisplayName("31tu - Namensschild-Fenster nach dem Wegfall: keine Tat (Ablage nie gefragt),"
            + " EIN Satz woertlich, EIN absage, Startseite still; ohne Oeffner einmal zu")
    void fenster() {
        Haus anker = verzeichnis.mitSchluessel("anker");
        Instant beginn = annaMietet();
        verzeichnis = verzeichnis(false);
        leeren();
        s.nachSchildFenster(anna, meinhard, anker, "Neu", beginn);
        assertEquals(List.of(wegSatz()), gesendet);
        assertEquals(List.of("probe:absage"), klaenge);
        assertEquals(List.of(Hausseiten.START_NACH_TAT), geoeffnet);
        // Die Startseite selbst liest die Ablage (eigene Haeuser, Schuld) - hier zaehlt nur,
        // dass nichts geschrieben wird; dass gar nicht gefragt wird, zeigt der Fall ohne Oeffner.
        assertFalse(ablagerufe.contains("setzeSchildtext"), String.valueOf(ablagerufe));
        assertEquals(List.of(), nachzuege, "kein Nachzug des Weltschilds");
        assertEquals(0, zugemacht, "die Startseite steht offen");
        assertEquals("", schild(), "Schild unveraendert");
        // Ohne Oeffner (Kaemmerer-Instanz): derselbe Satz, derselbe Klang, das Menue ist zu -
        // und die Ablage wird gar nicht gefragt.
        Hausseiten ohne = seiten(false);
        leeren();
        ohne.nachSchildFenster(anna, meinhard, anker, "Neu", beginn);
        assertEquals(List.of(wegSatz()), gesendet);
        assertEquals(List.of("probe:absage"), klaenge);
        assertEquals(1, zugemacht);
        assertEquals(List.of(), ablagerufe, "Hausbuch.beschrifte nicht gefragt");
        assertEquals("", schild());
        // Gegenbeispiel: Dasselbe Fenster mit dem Haus im Verzeichnis schreibt - der Zustand
        // (Vertrag, Mieterin, Mietbeginn) ist also der, in dem nur der Riegel haelt.
        verzeichnis = verzeichnis(true);
        leeren();
        s.nachSchildFenster(anna, meinhard, anker, "Neu", beginn);
        assertEquals(List.of("probe:erfolg"), klaenge, String.valueOf(gesendet));
        assertEquals("Neu", schild());
        assertEquals(List.of("anker"), nachzuege);
        assertEquals(List.of(), geoeffnet, "das Namensschild oeffnet keine Seite");
    }

    @Test
    @DisplayName("31tv - Befehlsweg ohne Haus im Verzeichnis: der HAUS_WEG-Satz woertlich,"
            + " nichts beschriftet, die Ablage nie gefragt; mit Haus gelingt dieselbe Tat")
    void befehlsweg() {
        Instant beginn = annaMietet();
        verzeichnis = verzeichnis(false);
        for (boolean ausFenster : List.of(false, true)) {
            leeren();
            HausBefehle.Antwort a = befehle.beschrifteTat(anna, "anker", "Neu", beginn,
                    ausFenster);
            assertFalse(a.gelungen());
            assertEquals(List.of(wegSatz()), a.zeilen().stream().map(Sprachprobe::bild)
                    .toList(), "ausFenster=" + ausFenster);
            assertEquals(List.of(), ablagerufe, "ausFenster=" + ausFenster);
        }
        leeren();
        assertEquals(List.of(wegSatz()), befehle.beschrifte(anna, "anker", "Neu", beginn)
                .stream().map(Sprachprobe::bild).toList());
        assertEquals(List.of(), ablagerufe);
        assertEquals(List.of(), nachzuege);
        assertEquals("", schild(), "nichts beschriftet");
        // Gegenbeispiel: mit dem Haus im Verzeichnis gelingt derselbe Aufruf.
        verzeichnis = verzeichnis(true);
        assertTrue(befehle.beschrifteTat(anna, "anker", "Neu", beginn).gelungen());
        assertEquals("Neu", schild());
    }

    @Test
    @DisplayName("31tw - Quelltext: das Schild-Fenster fragt das Haus frisch und geht ueber weg;"
            + " beschrifteTat fragt das Verzeichnis VOR dem Hausbuch")
    void tafel() {
        String seiten = quelle("Hausseiten.java");
        assertEquals(1, Quellen.zaehle(seiten,
                "text -> nachSchildFenster(wer, figur, h, text, gefragt),"));
        int a = seiten.indexOf("void nachSchildFenster(");
        String rumpf = seiten.substring(a, seiten.indexOf("HausBefehle.Antwort schildAusFenster(",
                a));
        assertEquals(1, Quellen.zaehle(rumpf, "if (haus(h.schluessel()) == null) {"), rumpf);
        int weg = rumpf.indexOf("weg(wer, figur, h.schluessel(), false);");
        assertTrue(weg > 0 && weg < rumpf.indexOf("antworte(wer, schildAusFenster("), rumpf);
        String haus = quelle("HausBefehle.java");
        int b = haus.indexOf("Antwort beschrifteTat(Player wer, String haus, String text,"
                + " Instant gefragt,");
        String tat = haus.substring(b, haus.indexOf("Antwort heimTat(", b));
        int frage = tat.indexOf("buch.verzeichnis().mitSchluessel(");
        assertTrue(frage > 0 && frage < tat.indexOf("buch.beschrifte("), tat);
        assertEquals(0, Quellen.zaehle(tat, "HausSatz.UNBEKANNT"), tat);
        assertEquals(1, Quellen.zaehle(tat, "return Antwort.nein(hausWeg(sprache, haus));"), tat);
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
