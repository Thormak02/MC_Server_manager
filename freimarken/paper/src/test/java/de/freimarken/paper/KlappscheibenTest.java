package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Rennablage;
import de.freimarken.kern.Rennstrecke;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Klappscheiben am Schiessstand und die Bestenlisten-Tafeln [06.12.2026]. */
class KlappscheibenTest {

    /** Die Scheiben des Probestands aus {@link LeihrennenTest#schiessstand()}. */
    private static final int[][] SCHEIBEN = {{320, -58, 2}, {330, -57, 0}};

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static String text(Component zeile) {
        return PlainTextComponentSerializer.plainText().serialize(zeile);
    }

    @Test
    @DisplayName("Klapp: nur die leuchtende Scheibe zaehlt, dunkel und daneben kosten Zeit")
    void nurDieLeuchtende() {
        LeihrennenTest.Aufbau a = new LeihrennenTest().new Aufbau();
        a.leitung.stelleSchiessregel(new Schiessregel(true, 3_000L, 2_000L));
        LeihrennenTest.Flieger schuetze = a.flieger(1, 302.5, -59, 2.5);
        UUID wer = schuetze.kennung();
        a.leitung.starte(schuetze.spieler(), "schiessstand");
        a.millis.set(4_000L);
        a.leitung.schlag();
        int licht = a.leitung.licht(wer);
        assertTrue(licht == 0 || licht == 1, "nach dem LOS leuchtet eine Scheibe");

        int[] dunkel = SCHEIBEN[1 - licht];
        a.leitung.treffer(wer, dunkel[0], dunkel[1], dunkel[2]);
        assertTrue(text(a.leitung.handbalken(wer, 4_000L)).contains("Scheibe 0 von 2"),
                "die dunkle Scheibe zaehlt nicht");
        a.leitung.treffer(wer, 0, -60, 0);
        a.leitung.fehlschuss(wer);
        assertTrue(text(a.leitung.handbalken(wer, 4_000L)).contains("Strafe 6 s"),
                "dunkel, daneben und ein Wesen: dreimal 2 Sekunden");
        assertTrue(text(a.leitung.handbalken(wer, 4_000L)).startsWith("0:06"),
                "die Strafe steckt in der Zeit");

        int[] hell = SCHEIBEN[licht];
        a.leitung.treffer(wer, hell[0], hell[1], hell[2]);
        assertEquals(1 - licht, a.leitung.licht(wer), "danach leuchtet die letzte offene");
        a.millis.set(8_000L);
        a.leitung.schlag();
        assertEquals(1 - licht, a.leitung.licht(wer), "nach dem Fenster wieder die letzte");
        int[] letzte = SCHEIBEN[1 - licht];
        a.leitung.treffer(wer, letzte[0], letzte[1], letzte[2]);
        assertFalse(a.leitung.faehrt(wer), "alle getroffen: im Ziel");
    }

    @Test
    @DisplayName("Fest: wie bisher - jede Scheibe zaehlt, keine Strafe")
    void festWieBisher() {
        LeihrennenTest.Aufbau a = new LeihrennenTest().new Aufbau();
        LeihrennenTest.Flieger schuetze = a.flieger(1, 302.5, -59, 2.5);
        UUID wer = schuetze.kennung();
        a.leitung.starte(schuetze.spieler(), "schiessstand");
        a.millis.set(4_000L);
        a.leitung.schlag();
        assertEquals(-1, a.leitung.licht(wer));
        a.leitung.treffer(wer, 0, -60, 0);
        a.leitung.treffer(wer, SCHIESSSTAND_ZWEITE[0], SCHIESSSTAND_ZWEITE[1],
                SCHIESSSTAND_ZWEITE[2]);
        assertTrue(text(a.leitung.handbalken(wer, 4_000L)).contains("Scheibe 1 von 2"));
        assertTrue(text(a.leitung.handbalken(wer, 4_000L)).startsWith("0:00"));
    }

    private static final int[] SCHIESSSTAND_ZWEITE = SCHEIBEN[1];

    @Test
    @DisplayName("Einstellung: Vorgabe klapp, Tafelorte nur mit [x, y, z, blick]")
    void einstellung() {
        YamlConfiguration datei = new YamlConfiguration();
        datei.set("rennen.schiessen.modus", "fest");
        datei.set("rennen.schiessen.fenster-sekunden", 5);
        datei.set("rennen.tafeln.plaetze", 4);
        datei.set("rennen.strecken.koppel.tafel", List.of(1, -60, 2, 90));
        datei.set("rennen.strecken.turm.tafel", List.of(1, 2));
        List<String> klagen = new ArrayList<>();
        Rennaushang.Einstellung e = Rennaushang.ausKonfiguration(datei, klagen);
        assertFalse(e.schiessen().klapp());
        assertEquals(5_000L, e.schiessen().fensterMs());
        assertEquals(2_000L, e.schiessen().strafeMs());
        assertEquals(4, e.plaetze());
        assertEquals(new Rennstrecke.Punkt(1, -60, 2, 90f), e.orte().get("koppel"));
        assertFalse(e.orte().containsKey("turm"));
        assertEquals(1, klagen.size(), "die kaputte Tafel ist eine Klage: " + klagen);

        List<String> leer = new ArrayList<>();
        Rennaushang.Einstellung vorgabe = Rennaushang.ausKonfiguration(
                new YamlConfiguration(), leer);
        assertTrue(vorgabe.schiessen().klapp(), "ab Werk Klappscheiben");
        assertEquals(List.of(), leer);
    }

    @Test
    @DisplayName("Tafel: Titel, Wochenbeste mit Zeit, Rekord - nur Name und Zeit")
    void tafelzeilen() {
        Rennstrecke strecke = LeihrennenTest.schiessstand();
        UUID a = new UUID(0L, 1L);
        UUID b = new UUID(0L, 2L);
        java.time.Instant am = java.time.Instant.parse("2026-12-06T12:00:00Z");
        List<Component> zeilen = Rennaushang.zeilen(Sprachprobe.spracheAusDemJar(), strecke,
                List.of(new Rennablage.Zeitzeile(a, "schiessstand", 12_340L, am),
                        new Rennablage.Zeitzeile(b, "schiessstand", 15_000L, am)),
                Optional.of(new Rennablage.Zeitzeile(b, "schiessstand", 9_000L, am)),
                wer -> wer.equals(a) ? "Anna" : "Bert");
        List<String> klar = zeilen.stream().map(KlappscheibenTest::text).toList();
        assertEquals("Schiessstand", klar.get(0));
        assertTrue(klar.get(2).startsWith("1. Anna - "), klar.toString());
        assertTrue(klar.get(3).startsWith("2. Bert - "), klar.toString());
        assertTrue(klar.get(4).startsWith("Rekord: Bert - "), klar.toString());
        assertNotEquals(klar.get(2), klar.get(3));

        List<String> ohne = Rennaushang.zeilen(Sprachprobe.spracheAusDemJar(), strecke,
                List.of(), Optional.empty(), wer -> "x").stream()
                .map(KlappscheibenTest::text).toList();
        assertEquals(4, ohne.size(), ohne.toString());
    }
}
