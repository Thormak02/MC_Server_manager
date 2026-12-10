package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Tat;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * EINE Namensregel fuers Haus [09.12.2026, B17 Block 1]: der Anzeigename kommt aus
 * {@link Haus#anzeigename()}; Hausseiten, Hausschutz, Hausschildwache und HausBefehle
 * holen ihn nicht selbst.
 */
class HausBahnBRegelTest {

    private static final String ALTFURT = "freimarken:altfurt";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 9);
    private static final UUID MIETER = Spielerprobe.kennungAus(171);
    private static final UUID FREMD = Spielerprobe.kennungAus(172);
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    /** Name und Schluessel fallen auseinander - sonst prueft keine Probe die Regel. */
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Am Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 60, 0, 5, 65, 5)), null, null, 0),
            new Haus("kate", "patrizier", "Alte Kate", "altfurt", List.of(),
                    List.of(new Quader(20, 60, 20, 25, 65, 25)), null, null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private Hausbuch buch;
    private HausBefehle befehle;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
        Serverprobe.nenne(MIETER, "Mira");
        Serverprobe.nenne(FREMD, "Fritz");
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        buch = new Hausbuch(ablage, new SpeicherKasse(0L), new Speicherzug(),
                () -> new Hauswerte(true, 3, 1, 1, 8, stufen, 15, false),
                () -> verzeichnis, () -> TAG.atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
        befehle = new HausBefehle(buch, SPRACHE, Logger.getAnonymousLogger(), name -> null,
                id -> MIETER.equals(id) ? "Mira" : "Fritz", id -> null);
        assertTrue(ablage.lege(new Hausvertrag("anker", MIETER, 1_000L, 1_000L,
                TAG.plusDays(6), 0, false, "", Instant.parse("2026-12-09T09:00:00Z"), 0L)));
        buch.frischeAuf("anker");
    }

    // --- Tafel ----------------------------------------------------------------------------

    /** Eine Deklaration vom Typ Haus: Parameter, lokale Variable, Schleifenvariable, Feld. */
    private static final Pattern HAUS_VARIABLE =
            Pattern.compile("(?<![\\w.])Haus\\s+(\\w+)\\s*(?=[=;,):])");

    @Test
    @DisplayName("31sb - Tafel EINE Namensregel: in paper/main ruft niemand .name() eines"
            + " Hauses (Variable, Haus::name, .haus().name(), mitSchluessel(..).name()); die"
            + " Regel steht einmal in Haus; jede Holstelle fragt sie")
    void eineHolstelle() {
        List<String> treffer = new ArrayList<>();
        TreeSet<String> gesehen = new TreeSet<>();
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString();
            String text = Quellen.text(datei);
            Matcher m = HAUS_VARIABLE.matcher(text);
            TreeSet<String> variablen = new TreeSet<>();
            while (m.find()) {
                variablen.add(m.group(1));
            }
            for (String v : variablen) {
                gesehen.add(name + ":" + v);
                Matcher ruf = Pattern.compile("(?<![\\w.])" + v + "\\.name\\(\\)").matcher(text);
                while (ruf.find()) {
                    treffer.add(name + ":" + v + ".name()");
                }
            }
            for (String gestalt : List.of("Haus::name", ".haus().name()")) {
                if (text.contains(gestalt)) {
                    treffer.add(name + ":" + gestalt);
                }
            }
            Matcher nachSchluessel = Pattern.compile("mitSchluessel\\([^()]*\\)\\.name\\(\\)")
                    .matcher(text);
            while (nachSchluessel.find()) {
                treffer.add(name + ":" + nachSchluessel.group());
            }
        }
        assertEquals(List.of(), treffer, "jede Holstelle nimmt Haus.anzeigename()");
        // Der Waechter sieht die Holstellen ueberhaupt (sonst ist die leere Liste wertlos).
        for (String muss : List.of("HausBefehle.java:h", "Hausschildwache.java:h",
                "Hausschutz.java:haus", "Hausseiten.java:h")) {
            assertTrue(gesehen.contains(muss), muss + " nicht gesehen: " + gesehen);
        }
        // Jede Holstelle fragt die Regel - mit dem Treffer-Text, nicht nur einer Zahl.
        assertEquals(List.of(
                        "HausBefehle.java=2", "Hausschildwache.java=1", "Hausschutz.java=4",
                        "Hausseiten.java=9"),
                List.of("HausBefehle.java=" + zaehle("HausBefehle.java", "h.anzeigename()"),
                        "Hausschildwache.java=" + zaehle("Hausschildwache.java",
                                "? h.anzeigename() : v.schildtext()"),
                        "Hausschutz.java=" + zaehle("Hausschutz.java",
                                "Einsatz.von(\"haus\", haus.anzeigename())"),
                        "Hausseiten.java=" + zaehle("Hausseiten.java",
                                "Einsatz.von(\"haus\", h.anzeigename())")));
        String haus = kernQuelle("Haus.java");
        assertEquals(1, Quellen.zaehle(haus, "public String anzeigename() {"));
        assertEquals(1, Quellen.zaehle(haus, "name = name == null || name.isBlank() ? schluessel"
                + " : name;"), "der Record normalisiert - die Regel gibt den Namen zurueck");
    }

    // --- Saetze ---------------------------------------------------------------------------

    @Test
    @DisplayName("31sc - Menue-, Schutz- und Schildsatz nennen den Anzeigenamen (Name ungleich"
            + " Schluessel), nie den Schluessel")
    void saetzeNennenDenAnzeigenamen() {
        Haus anker = verzeichnis.mitSchluessel("anker");
        Haus kate = verzeichnis.mitSchluessel("kate");
        assertEquals("Am Anker", anker.anzeigename());
        assertEquals("kahl", new Haus("kahl", "patrizier", " ", "altfurt", List.of(),
                List.of(new Quader(0, 0, 0, 1, 1, 1)), null, null, 0).anzeigename(),
                "ohne Namen der Schluessel");
        // Menue: Hausknopf frei, bewohnt (fremd) und eigen.
        Figurenliste.Figur figur = new Figurenliste.Figur("hausverwalter", "altfurt", 0, 0, 0,
                0F, "librarian", "plains", "Hausverwalter Meinhard", "haus", List.of());
        Hausseiten seiten = new Hausseiten(befehle, SPRACHE, name -> null);
        Player mira = new Spielerprobe("Mira", MIETER).spieler();
        Player fritz = new Spielerprobe("Fritz", FREMD).spieler();
        String frei = knopf(seiten.haus(fritz, figur, kate));
        String bewohnt = knopf(seiten.haus(fritz, figur, anker));
        String eigen = knopf(seiten.haus(mira, figur, anker));
        assertTrue(frei.contains("Alte Kate") && !frei.contains("kate"), frei);
        assertTrue(bewohnt.contains("Am Anker") && !bewohnt.contains("anker"), bewohnt);
        assertTrue(eigen.contains("Am Anker") && !eigen.contains("anker"), eigen);
        // Schutz: fremd im bewohnten, im freien Haus.
        Hausschutz schutz = new Hausschutz(buch, ALTFURT, SPRACHE, Logger.getAnonymousLogger());
        String fremd = Sprachprobe.nurText(schutz.grund(fritz, Tat.BAUEN, ort(2, 61, 2)));
        assertTrue(fremd.contains("Am Anker") && !fremd.contains("anker"), fremd);
        String leer = Sprachprobe.nurText(schutz.grund(fritz, Tat.BAUEN, ort(22, 61, 22)));
        assertTrue(leer.contains("Alte Kate") && !leer.contains("kate"), leer);
        // Schild: ohne Namensschild der Anzeigename.
        List<String> schild = new ArrayList<>();
        Hausschildwache.schildzeilen(SPRACHE, anker, buch.vertrag("anker"), "Mira")
                .forEach(z -> schild.add(Sprachprobe.nurText(z)));
        assertEquals("Am Anker", schild.get(0), schild.toString());
        assertFalse(schild.contains("anker"), schild.toString());
    }

    private static String knopf(Menuetafel tafel) {
        Menuetafel.Eintrag e = tafel.eintraege().get(0);
        return Sprachprobe.nurText(SPRACHE.eineZeile(e.name(), e.einsatz())) + " | "
                + Sprachprobe.nurText(SPRACHE.eineZeile(e.erklaerung(), e.einsatz()));
    }

    private static Location ort(int x, int y, int z) {
        return new Location(Serverprobe.welt(ALTFURT), x, y, z);
    }

    private static int zaehle(String datei, String stueck) {
        for (Path p : Quellen.alle()) {
            if (p.getFileName().toString().equals(datei)) {
                return Quellen.zaehle(Quellen.text(p), stueck);
            }
        }
        throw new AssertionError(datei + " nicht gefunden");
    }

    private static String kernQuelle(String datei) {
        for (Path p : Quellen.alleDateien()) {
            if (p.getFileName().toString().equals(datei)
                    && p.toString().replace('\\', '/').contains("/kern/")) {
                return Quellen.text(p);
            }
        }
        throw new AssertionError(datei + " nicht gefunden");
    }
}
