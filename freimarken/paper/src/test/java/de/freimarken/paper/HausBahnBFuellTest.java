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
 * Fuellbuchstaben im Namensschild [10.12.2026, B28]: 0x115F, 0x1160, 0x3164 und 0xFFA0 sind
 * fuer Java Buchstaben (Kategorie Lo), stehen auf dem Schild aber leer. Gemessen vor B28: ein
 * Schild nur aus ihnen ging durch. Jetzt zaehlen sie nie als der eine Buchstabe - im Fenster
 * UND im Buch (das Weltschild zieht nur nach einer gelungenen Beschriftung nach, bleibt also
 * alt). Aufbau wie HausBahnBWegSatzTest.
 */
class HausBahnBFuellTest {

    /** Die Absage, woertlich - derselbe Satz wie fuer jedes andere falsche Zeichen. */
    private static final String ABSAGE = "&#d9564dDas geht nicht aufs Schild: bis 12 Zeichen,"
            + " nur Buchstaben, Ziffern, Leerzeichen und . , ' ! ? - Nichts gespeichert.";
    private static final int[] FUELL = {0x115F, 0x1160, 0x3164, 0xFFA0};
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Figurenliste.Klaenge KLAENGE = new Figurenliste.Klaenge(
            "probe:oeffnen", "probe:blaettern", "probe:bestaetigen", "probe:absage",
            "probe:erfolg");

    private final World altfurt = (World) Proxy.newProxyInstance(
            HausBahnBFuellTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete echt = new SpeicherHausmiete();
    /** Jeder Aufruf der Ablage, beim Namen - mitgeschrieben VOR dem Weiterreichen. */
    private final List<String> ablagerufe = new ArrayList<>();
    private final Hausablage ablage = (Hausablage) Proxy.newProxyInstance(
            HausBahnBFuellTest.class.getClassLoader(), new Class<?>[] {Hausablage.class},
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
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(
            List.of(new Haus("anker", "patrizier", "Zum Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 0, 0, 5, 5, 5)), new Haus.Punkt(1, 0, 1), null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
            () -> verzeichnis, () -> jetzt, () -> ZONE);
    /** Die Nachzuege des Weltschilds - im Spiel Hausschildwache.setzeSchildtext. */
    private final List<String> nachzuege = new ArrayList<>();
    private final List<String> gesendet = new ArrayList<>();
    private final List<String> klaenge = new ArrayList<>();
    private final Player anna = spieler();
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> "Anna".equals(name) ? ANNA : null,
            id -> ANNA.equals(id) ? "Anna" : null, id -> null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());
    private final Spaeter spaeter = (ticks, was) -> () -> { };
    private final Hausseiten s = seiten();

    private static Hauswerte werte() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(true, 3, 1, 2, 8, stufen, 12);
    }

    private Player spieler() {
        return (Player) Proxy.newProxyInstance(HausBahnBFuellTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> ANNA;
                    case "getName" -> "Anna";
                    case "getLocation" -> new Location(altfurt, 1, 0, 1);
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

    private Hausseiten seiten() {
        Hausseiten h = new Hausseiten(befehle, SPRACHE,
                name -> "altfurt".equals(name) ? altfurt : null);
        h.gibKlaenge(() -> KLAENGE);
        h.gibEingabe(new Dialogeingabe(SPRACHE, spaeter, Logger.getAnonymousLogger()),
                spaeter, (wer, figur, seite) -> s.seite(wer, figur, seite) != null);
        return h;
    }

    /** Anna mietet Zum Anker und setzt "Alt" - zurueck kommt der Mietbeginn. */
    private Instant annaMietetMitSchild() {
        buch.gibNachzug(nachzuege::add);
        kasse.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(ANNA, "anker", 2_000L).bescheid());
        Instant beginn = buch.vertrag("anker").gemietetAm();
        assertEquals(Hausbuch.Bescheid.GUT, buch.beschrifte(ANNA, "anker", "Alt", beginn)
                .bescheid());
        return beginn;
    }

    private void leeren() {
        klaenge.clear();
        gesendet.clear();
        ablagerufe.clear();
        nachzuege.clear();
    }

    /** Je Fuellbuchstabe: allein, doppelt, mit Leerzeichen dazwischen, dreifach. */
    private static List<String> nurFuell() {
        List<String> faelle = new ArrayList<>();
        for (int z : FUELL) {
            String f = String.valueOf((char) z);
            faelle.add(f);
            faelle.add(f + f);
            faelle.add(f + " " + f);
            faelle.add(f + f + f);
        }
        // Gemischt: alle vier hintereinander.
        StringBuilder alle = new StringBuilder();
        for (int z : FUELL) {
            alle.append((char) z);
        }
        faelle.add(alle.toString());
        return faelle;
    }

    @Test
    @DisplayName("31ub - die Regel: ein Schild nur aus Fuellbuchstaben (allein, doppelt, mit"
            + " Leerzeichen, dreifach, gemischt) ist unbrauchbar; Anker, Zum Anker, ein Umlaut"
            + " und ein Fuellbuchstabe NEBEN echten Buchstaben bleiben brauchbar")
    void regel() {
        List<String> faelle = nurFuell();
        assertEquals(17, faelle.size(), "alle Faelle gebaut");
        for (String fall : faelle) {
            assertFalse(Hausbuch.schildtextBrauchbar(fall, 12), Integer.toHexString(
                    fall.codePointAt(0)) + " x" + fall.length());
            // Das Muster allein laesst sie durch - der Riegel ist die Buchstabenfrage.
            assertTrue(fall.codePoints().allMatch(z -> z == ' ' || Character.isLetter(z)),
                    "Lo, also Buchstabe");
        }
        assertTrue(Hausbuch.schildtextBrauchbar("Anker", 12));
        assertTrue(Hausbuch.schildtextBrauchbar("Zum Anker", 12));
        assertTrue(Hausbuch.schildtextBrauchbar("" + (char) 0x00FC, 12), "ue");
        assertTrue(Hausbuch.schildtextBrauchbar("M" + (char) 0x00FC + "hle 7", 12));
        // Entschieden [B28]: ein Fuellbuchstabe zwischen echten Buchstaben laesst das Schild
        // nicht leer - er bleibt erlaubt.
        for (int z : FUELL) {
            assertTrue(Hausbuch.schildtextBrauchbar("Zum" + (char) z + "Anker", 12),
                    Integer.toHexString(z));
            assertTrue(Hausbuch.schildtextBrauchbar((char) z + "Anker", 12),
                    Integer.toHexString(z));
        }
        // Ein Fuellbuchstabe plus EINE Ziffer ist ein Schild.
        assertTrue(Hausbuch.schildtextBrauchbar((char) 0x3164 + "7", 12));
    }

    @Test
    @DisplayName("31uc - Fenster: das Eingabefenster des Namensschilds sagt FALSCHE_ZEICHEN zu"
            + " jedem Fall nur aus Fuellbuchstaben; Zum Anker ist GUT")
    void fenster() {
        Haus anker = verzeichnis.mitSchluessel("anker");
        Texteingabe eingabe = Hausseiten.schildEingabe(anker, "", 12);
        for (String fall : nurFuell()) {
            // Die Normung nimmt sie nicht weg (nur Leerzeichen) - die Regel muss sie sehen.
            assertEquals(fall, Texteingabe.genormt(fall), Integer.toHexString(fall.codePointAt(0)));
            assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN, eingabe.pruefe(fall).bescheid(),
                    Integer.toHexString(fall.codePointAt(0)) + " x" + fall.length());
        }
        assertEquals(Texteingabe.Bescheid.GUT, eingabe.pruefe("Zum Anker").bescheid());
    }

    @Test
    @DisplayName("31ud - Buch und Weltschild: kommt ein Fall nur aus Fuellbuchstaben doch an"
            + " (Fenster-Rueckruf), sagt es die Absage woertlich, EIN absage, der alte"
            + " Schildtext bleibt, kein Nachzug des Weltschilds; Gegenbeispiel Neu zieht nach")
    void buchUndWeltschild() {
        Haus anker = verzeichnis.mitSchluessel("anker");
        Instant beginn = annaMietetMitSchild();
        for (String fall : nurFuell()) {
            leeren();
            s.nachSchildFenster(anna, meinhard, anker, fall, beginn);
            String wo = Integer.toHexString(fall.codePointAt(0)) + " x" + fall.length();
            assertEquals(List.of(ABSAGE), gesendet, wo);
            assertFalse(gesendet.get(0).contains("{"), wo);
            assertEquals(List.of("probe:absage"), klaenge, wo);
            assertEquals("Alt", echt.vonHaus("anker").orElseThrow().schildtext(), wo);
            assertEquals(List.of(), nachzuege, wo);
            assertFalse(ablagerufe.contains("setzeSchildtext"), wo);
        }
        // Gegenbeispiel: derselbe Weg mit einem echten Text schreibt und zieht EINMAL nach.
        leeren();
        s.nachSchildFenster(anna, meinhard, anker, "Neu", beginn);
        assertEquals("Neu", echt.vonHaus("anker").orElseThrow().schildtext());
        assertEquals(List.of("anker"), nachzuege);
        assertTrue(ablagerufe.contains("setzeSchildtext"));
    }

    @Test
    @DisplayName("31ue - Quelltext: keine eigene Fuellmenge mehr (Klartext, Pruefer 28);"
            + " die Schildregel gerufen genau von Hausbuch.beschrifte und Hausseiten.schildEingabe")
    void eineStelle() {
        Map<String, Integer> menge = new TreeMap<>();
        Map<String, Integer> regel = new TreeMap<>();
        for (Path datei : Quellen.alleDateien()) {
            String text = Quellen.text(datei);
            String name = datei.getFileName().toString();
            int m = Quellen.zaehle(text, "FUELLBUCHSTABEN");
            int r = Quellen.zaehle(text, "schildtextBrauchbar(");
            if (m > 0) {
                menge.put(name, m);
            }
            if (r > 0) {
                regel.put(name, r);
            }
        }
        assertEquals(Map.of(), menge);
        // Hausbuch: die Regel selbst und der Riegel in beschrifte; Hausseiten: das Fenster.
        assertEquals(Map.of("Hausbuch.java", 2, "Hausseiten.java", 1), regel);
        String buchtext = quelle("Hausbuch.java");
        int bau = buchtext.indexOf("public static boolean schildtextBrauchbar(String text,");
        int zeigt = buchtext.indexOf("&& schildtextZeigt(text);", bau);
        assertTrue(bau > 0 && zeigt > bau && zeigt < buchtext.indexOf("}", bau),
                "im Rumpf der Regel fragt sie schildtextZeigt [B31]");
        int frage = buchtext.indexOf("public static boolean schildtextZeigt(String text) {");
        int gebrauch = buchtext.indexOf("Klartext.sichtbaresZeichen(z)");
        assertTrue(frage > 0 && gebrauch > frage && gebrauch < buchtext.indexOf("}", frage),
                "im Rumpf von schildtextZeigt");
        int tat = buchtext.indexOf("public Ergebnis beschrifte(");
        int ruf = buchtext.indexOf("if (!schildtextBrauchbar(text, werte.get()"
                + ".namensschildLaenge())) {");
        assertTrue(ruf > tat && ruf < buchtext.indexOf("ablage.setzeSchildtext(", tat),
                "in beschrifte, vor dem Schreiben");
        String seiten = quelle("Hausseiten.java");
        int fenster = seiten.indexOf("static Texteingabe schildEingabe(");
        int r = seiten.indexOf("Hausbuch.schildtextBrauchbar(text, laenge)");
        assertTrue(r > fenster && r < seiten.indexOf("}", fenster), "in schildEingabe");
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
