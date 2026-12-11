package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Proxy;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Namensschild, das nichts zeigt [11.12.2026, B37]: Altdaten (Fueller von vor B28, Umkehr-,
 * Format- oder Abschnittszeichen an der Eingabe vorbei) zeigen am Weltschild den Hausnamen wie
 * ein Vertrag ohne Schild, und der Mieter liest es - beim Beitritt (jedes Mal, aus dem Zustand
 * gerechnet) und am Knopf Namensschild seines Hausmenues. Ein nie gesetztes Schild sagt nichts.
 *
 * <p>Die Altdaten gehen AN {@code Hausbuch.beschrifte} vorbei direkt in die Ablage - so, wie
 * sie frueher hineinkamen.
 */
class SchildHinweisBahnBTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Figurenliste.Klaenge KLAENGE = new Figurenliste.Klaenge(
            "probe:oeffnen", "probe:blaettern", "probe:bestaetigen", "probe:absage",
            "probe:erfolg");
    /** Das Erkennungsstueck des Hinweises, aus dem Satz haus.hinweis.schild. */
    private static final String HINWEIS = "zeigt nichts Lesbares";

    private final World altfurt = (World) Proxy.newProxyInstance(
            SchildHinweisBahnBTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                default -> null;
            });
    private final SpeicherHausmiete echt = new SpeicherHausmiete();
    private final Instant jetzt = LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE)
            .toInstant();
    private final Hauswerte werte = werte();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            haus("anker", "Zum Anker", 0), haus("kate", "Die Kate", 100),
            new Haus("hof", "patrizier", "Der Hof", "altfurt", List.of(),
                    List.of(new Quader(200, 0, 0, 205, 5, 5)), null, null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private final Hausbuch buch = new Hausbuch(echt, new SpeicherKasse(0L), new Speicherzug(),
            () -> werte, () -> verzeichnis, () -> jetzt, () -> ZONE);
    private final List<String> gesendet = new ArrayList<>();
    private final Player anna = spieler();
    private final HausBefehle befehle = new HausBefehle(buch, SPRACHE,
            Logger.getAnonymousLogger(), name -> "Anna".equals(name) ? ANNA : null,
            id -> ANNA.equals(id) ? "Anna" : null, id -> null);
    private final Figurenliste.Figur meinhard = new Figurenliste.Figur("hausverwalter",
            "altfurt", 0, 0, 0, 0F, "librarian", "plains", "Hausverwalter Meinhard", "haus",
            List.of());
    private final Spaeter spaeter = (ticks, was) -> () -> { };
    private Hausseiten s;

    private static Haus haus(String schluessel, String name, int x) {
        return new Haus(schluessel, "patrizier", name, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), new Haus.Punkt(x + 1, 0, 1), null, 0);
    }

    private static Hauswerte werte() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(true, 3, 1, 2, 8, stufen, 12);
    }

    /** Altdaten, die nichts zeigen - je Gestalt einer. */
    private static List<String> unlesbar() {
        String hf = String.valueOf((char) 0x3164);
        return List.of(hf + hf, "Zum" + (char) 0x202E + "Anker", (char) 0x200F + "Stube",
                "Kein" + (char) 0x2066 + " Zutritt", (char) 0x00A7 + "cRot", "Zum\tAnker",
                "Anker" + (char) 0x007F, "   ");
    }

    /** Schilder, die etwas zeigen - auch mit Fueller daneben und laenger als heute erlaubt. */
    private static List<String> lesbar() {
        return List.of("Ankerstube", "Zum" + (char) 0x3164 + "Anker", "Die lange alte Stube",
                "M" + (char) 0x00FC + "hle");
    }

    private Player spieler() {
        return (Player) Proxy.newProxyInstance(SchildHinweisBahnBTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> ANNA;
                    case "getName" -> "Anna";
                    case "getLocation" -> new Location(altfurt, 1, 0, 1);
                    case "sendMessage" -> {
                        if (a != null && a.length == 1 && a[0] instanceof Component c) {
                            gesendet.add(Sprachprobe.nurText(c));
                        }
                        yield null;
                    }
                    case "equals" -> selbst == a[0];
                    case "hashCode" -> System.identityHashCode(selbst);
                    default -> m.getReturnType() == boolean.class ? false : null;
                });
    }

    private Hausvertrag vertrag(String haus, String schild) {
        return new Hausvertrag(haus, ANNA, 1_000L, 1_000L, LocalDate.of(2026, 12, 14), 0,
                false, schild, jetzt, 1L);
    }

    private static String bild(List<Component> zeilen) {
        StringBuilder b = new StringBuilder();
        zeilen.forEach(z -> b.append(Sprachprobe.nurText(z)).append('\n'));
        return b.toString();
    }

    /** Der Knopf Namensschild auf der Hausseite des Mieters. */
    private Menuetafel.Eintrag schildknopf() {
        return schildknopf("anker");
    }

    /** Der Knopf Namensschild auf der Seite eines Hauses des Mieters. */
    private Menuetafel.Eintrag schildknopf(String haus) {
        Menuetafel t = s.seite(anna, meinhard, Hausseiten.HAUS + haus);
        assertNotNull(t, "die Hausseite");
        return t.eintraege().stream().filter(e -> e.fach() == 30).findFirst().orElse(null);
    }

    @BeforeEach
    void aufbau() {
        s = new Hausseiten(befehle, SPRACHE, name -> "altfurt".equals(name) ? altfurt : null);
        s.gibKlaenge(() -> KLAENGE);
        s.gibEingabe(new Dialogeingabe(SPRACHE, spaeter, Logger.getAnonymousLogger()),
                spaeter, (wer, figur, seite) -> s.seite(wer, figur, seite) != null);
    }

    @Test
    @DisplayName("37b-1 - die Regel: ein gespeicherter Text aus Fuellern, mit Umkehr-, Format-,"
            + " Steuer- oder Abschnittszeichen zeigt nichts und soll neu gesetzt werden; ein"
            + " lesbarer und ein leerer nicht")
    void regel() {
        for (String alt : unlesbar()) {
            assertFalse(Hausbuch.schildtextZeigt(alt), alt);
            assertTrue(Hausbuch.schildNeuSetzen(alt), alt);
            assertFalse(Hausbuch.schildtextBrauchbar(alt, 100), "auch die Eingabe nimmt " + alt
                    + " nicht");
        }
        for (String gut : lesbar()) {
            assertTrue(Hausbuch.schildtextZeigt(gut), gut);
            assertFalse(Hausbuch.schildNeuSetzen(gut), gut);
        }
        assertFalse(Hausbuch.schildtextZeigt(""));
        assertFalse(Hausbuch.schildNeuSetzen(""), "nie gesetzt ist kein Fehler");
        assertFalse(Hausbuch.schildNeuSetzen(null));
    }

    @Test
    @DisplayName("37b-2 - Weltschild und Fenster: jedes unlesbare Altschild zeigt den Hausnamen"
            + " und belegt nicht vor - genau wie ein Vertrag ohne Schild")
    void weltschildWieOhne() {
        Haus anker = verzeichnis.mitSchluessel("anker");
        String ohne = bild(Hausschildwache.schildzeilen(SPRACHE, anker, vertrag("anker", ""),
                "Anna"));
        assertTrue(ohne.startsWith("Zum Anker\n"), ohne);
        for (String alt : unlesbar()) {
            assertEquals(ohne, bild(Hausschildwache.schildzeilen(SPRACHE, anker,
                    vertrag("anker", alt), "Anna")), alt);
            assertEquals("", Hausseiten.schildEingabe(anker, alt, 24).vorbelegung(), alt);
        }
        for (String gut : lesbar()) {
            String mit = bild(Hausschildwache.schildzeilen(SPRACHE, anker,
                    vertrag("anker", gut), "Anna"));
            assertTrue(mit.startsWith(gut + "\n"), mit);
        }
    }

    @Test
    @DisplayName("37b-3 - beim Beitritt liest der Mieter je unlesbarem Schild EINEN Hinweis mit"
            + " dem Hausnamen, bei jedem Beitritt wieder; nach dem Neusetzen keinen mehr, und"
            + " ein leeres oder lesbares Schild sagt nie etwas")
    void beitritt() {
        assertTrue(echt.lege(vertrag("anker", "")));
        befehle.liefereHinweise(anna);
        assertEquals(List.of(), gesendet, "leeres Schild");

        String hf = String.valueOf((char) 0x3164);
        assertTrue(echt.setzeSchildtext(buch.vertrag("anker"), hf + hf));
        assertTrue(echt.lege(vertrag("kate", "Zum" + (char) 0x202E + "Anker")));
        befehle.liefereHinweise(anna);
        assertEquals(2, gesendet.size(), gesendet.toString());
        assertTrue(gesendet.stream().anyMatch(z -> z.contains("Zum Anker")
                && z.contains(HINWEIS)), gesendet.toString());
        assertTrue(gesendet.stream().anyMatch(z -> z.contains("Die Kate")
                && z.contains(HINWEIS)), gesendet.toString());
        for (String z : gesendet) {
            assertFalse(z.contains("{"), z);
            assertTrue(z.contains("Namensschild"), "der Weg zum Neusetzen: " + z);
        }

        gesendet.clear();
        befehle.liefereHinweise(anna);
        assertEquals(2, gesendet.size(), "kein Vermerk - beim naechsten Beitritt wieder");

        Hausvertrag k = buch.vertrag("kate");
        assertEquals(Hausbuch.Bescheid.GUT, buch.beschrifte(ANNA, "kate", "Katenstube",
                k.gemietetAm()).bescheid());
        gesendet.clear();
        befehle.liefereHinweise(anna);
        assertEquals(1, gesendet.size(), gesendet.toString());
        assertTrue(gesendet.get(0).contains("Zum Anker"), gesendet.toString());

        Hausvertrag a = buch.vertrag("anker");
        assertEquals(Hausbuch.Bescheid.GUT, buch.beschrifte(ANNA, "anker", "Ankerstube",
                a.gemietetAm()).bescheid());
        gesendet.clear();
        befehle.liefereHinweise(anna);
        assertEquals(List.of(), gesendet, "beide neu gesetzt");
    }

    @Test
    @DisplayName("37b-4 - der Knopf Namensschild im Hausmenue: bei unlesbarem Schild der"
            + " Hinweis statt der Erklaerung, sonst die Erklaerung; kein offener Platzhalter")
    void knopf() {
        assertTrue(echt.lege(vertrag("anker", "")));
        Menuetafel.Eintrag leer = schildknopf();
        assertNotNull(leer, "Mieter mit Fenster hat den Knopf");
        assertEquals(HausSatz.MENUE_SCHILD_ERKLAERUNG, leer.erklaerung());

        for (String alt : unlesbar()) {
            assertTrue(echt.setzeSchildtext(buch.vertrag("anker"), alt));
            Menuetafel.Eintrag k = schildknopf();
            assertEquals(HausSatz.MENUE_SCHILD_NEU, k.erklaerung(), alt);
            String text = bild(SPRACHE.bau(k.erklaerung(), 1L, k.einsatz()));
            assertTrue(text.contains("nichts Lesbares") && !text.contains("{"), text);
        }
        assertTrue(echt.setzeSchildtext(buch.vertrag("anker"), "Ankerstube"));
        assertEquals(HausSatz.MENUE_SCHILD_ERKLAERUNG, schildknopf().erklaerung());
    }

    @Test
    @DisplayName("37b-5 - kein Schildhinweis ohne Weltschild: ein Haus, das nicht mehr im"
            + " Verzeichnis steht, und eines ohne Schildpunkt melden nie etwas, auch nicht am"
            + " Knopf; das Haus mit Schild daneben meldet weiter")
    void ohneWeltschild() {
        String hf = String.valueOf((char) 0x3164);
        assertTrue(echt.lege(vertrag("weg", hf)));
        assertTrue(echt.lege(vertrag("hof", hf)));
        assertTrue(echt.lege(vertrag("anker", hf)));
        befehle.liefereHinweise(anna);
        assertEquals(1, gesendet.size(), gesendet.toString());
        assertTrue(gesendet.get(0).contains("Zum Anker"), gesendet.toString());
        for (String z : gesendet) {
            assertFalse(z.contains("weg") || z.contains("Der Hof"), z);
        }

        Menuetafel.Eintrag hof = schildknopf("hof");
        assertNotNull(hof, "der Knopf bleibt - das Schild laesst sich weiter setzen");
        assertEquals(HausSatz.MENUE_SCHILD_ERKLAERUNG, hof.erklaerung());
        assertEquals(HausSatz.MENUE_SCHILD_NEU, schildknopf().erklaerung());
    }
}
