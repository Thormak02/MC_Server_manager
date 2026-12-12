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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reste [09.12.2026, Bahn F7]: der Vorgabe-Abgleich (fehlende Schluessel der config.yml)
 * und die Haus-Mietfrage der Steuerwache als Verhaltensprobe.
 */
@DisplayName("Bahn F7: Vorgabe-Abgleich und Haus-Mietfrage")
class BahnF7Test {

    // === Vorgabe-Abgleich =====================================================

    /** Eine kleine Vorgabe mit jeder Gestalt, die der Abgleich unterscheidet. */
    private static final String VORGABE = String.join("\n",
            "raenge:",
            "  leiter:",
            "    siedler:",
            "      zahlen:",
            "        heimatpunkte: 2",
            "        warps: 1",
            "    buerger:",
            "      zahlen:",
            "        heimatpunkte: 3",
            "        warps: 2",
            "spur:",
            "  an: true",
            "  dauer: 5",
            "muenzhaus:",
            "  kosmetik:",
            "    posten:",
            "      titel-a:",
            "        preis: 10",
            "stall:",
            "  an: true",
            "  kaufpreis: 500",
            "schmied:",
            "  theke:",
            "    x: 1",
            "  tafel: a",
            "  preis: 3",
            "");

    /** Die Datei, wie sie der Betreiber haette - mit der Vorgabe dahinter wie im Plugin. */
    private static YamlConfiguration datei(String text, String vorgabe)
            throws InvalidConfigurationException {
        YamlConfiguration v = new YamlConfiguration();
        v.loadFromString(vorgabe);
        YamlConfiguration d = new YamlConfiguration();
        d.loadFromString(text);
        d.setDefaults(v);
        return d;
    }

    @Test
    @DisplayName("fehlendes Blatt in einem vorhandenen Rang: genau diese Zeile")
    void fehlendesBlatt() throws InvalidConfigurationException {
        String ohneWarps = VORGABE.replace("        warps: 1\n", "");
        assertEquals(Optional.of("Die Vorgabe kennt 1 Schluessel, der in deiner config.yml"
                        + " fehlt (in einem vorhandenen Eintrag gilt die Vorgabe NICHT sicher - bitte"
                        + " nachtragen): raenge.leiter.siedler.zahlen.warps"),
                Vorgabeabgleich.zeile(datei(ohneWarps, VORGABE)));
    }

    @Test
    @DisplayName("ausgelieferte config.yml gegen sich selbst: keine Zeile")
    void ausgeliefertVollstaendig() throws Exception {
        String jar;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            jar = new String(strom.readAllBytes(), StandardCharsets.UTF_8);
        }
        YamlConfiguration d = datei(jar, jar);
        assertTrue(d.getDefaults().getKeys(true).size() > 1000, "Vorgabe gelesen");
        assertEquals(Optional.empty(), Vorgabeabgleich.zeile(d));
    }

    @Test
    @DisplayName("Kosmetikposten, Stall und Bauseite: nicht doppelt, nicht gezaehlt")
    void eigenerHinweisUndBauseite() throws InvalidConfigurationException {
        String ohne = VORGABE.replace("        preis: 10\n", "")
                .replace("  kaufpreis: 500\n", "")
                .replace("    x: 1\n", "").replace("  tafel: a\n", "");
        assertEquals(Optional.empty(), Vorgabeabgleich.zeile(datei(ohne, VORGABE)));
    }

    @Test
    @DisplayName("ein ganzer Rang gestrichen: zaehlt nicht; ein Blatt daneben schon")
    void ganzerRangGestrichen() throws InvalidConfigurationException {
        String ohneBuerger = VORGABE.replace(String.join("\n",
                "    buerger:",
                "      zahlen:",
                "        heimatpunkte: 3",
                "        warps: 2", ""), "");
        assertEquals(Optional.empty(), Vorgabeabgleich.zeile(datei(ohneBuerger, VORGABE)));
        String auchOhneDauer = ohneBuerger.replace("  dauer: 5\n", "");
        assertEquals(Optional.of("Die Vorgabe kennt 1 Schluessel, der in deiner config.yml"
                        + " fehlt (es gilt die Vorgabe): spur.dauer"),
                Vorgabeabgleich.zeile(datei(auchOhneDauer, VORGABE)));
    }

    @Test
    @DisplayName("mehr als 10: zehn Namen, dann (+K weitere)")
    void mehrAlsZehn() throws InvalidConfigurationException {
        StringBuilder vorgabe = new StringBuilder("viel:\n");
        for (int i = 1; i <= 13; i++) {
            vorgabe.append("  a").append(i).append(": ").append(i).append('\n');
        }
        assertEquals(Optional.of("Die Vorgabe kennt 13 Schluessel, die in deiner config.yml"
                        + " fehlen (es gilt die Vorgabe): viel.a1, viel.a2, viel.a3, viel.a4,"
                        + " viel.a5, viel.a6, viel.a7, viel.a8, viel.a9, viel.a10 (+3 weitere)"),
                Vorgabeabgleich.zeile(datei("viel: {}\n", vorgabe.toString())));
    }

    @Test
    @DisplayName("der Abgleich legt in der Datei keinen Abschnitt an")
    void legtNichtsAn() throws InvalidConfigurationException {
        YamlConfiguration d = datei("spur:\n  an: true\n", VORGABE);
        Vorgabeabgleich.zeile(d);
        assertFalse(d.isSet("raenge"), "raenge angelegt");
        assertFalse(d.isSet("schmied"), "schmied angelegt");
    }

    // === Haus-Mietfrage =======================================================

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Instant JETZT = LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZONE)
            .toInstant();

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final Hausbuch buch = hausbuch(ablage);
    private final List<LogRecord> protokoll = new ArrayList<>();

    private static Hausbuch hausbuch(SpeicherHausmiete ablage) {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        Hauswerte werte = new Hauswerte(true, 3, 1, 1, 8, stufen);
        Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(new Haus("anker",
                        "patrizier", "anker", "altfurt", List.of(),
                        List.of(new Quader(0, 0, 0, 5, 5, 5)), null, null, 0)),
                List.of("patrizier"), List.of()).verzeichnis();
        return new Hausbuch(ablage, new SpeicherKasse(0L), new Speicherzug(), () -> werte,
                () -> verzeichnis, () -> JETZT, () -> ZONE);
    }

    private Hausvertrag mietet() {
        Hausvertrag v = new Hausvertrag("anker", ANNA, 1_000L, 0L, LocalDate.of(2026, 12, 13),
                0, false, "", JETZT, 0L);
        assertTrue(ablage.lege(v));
        return v;
    }

    @Test
    @DisplayName("laufender Hausvertrag: Mietfrage ja")
    void hausLaeuft() {
        mietet();
        assertTrue(FreimarkenPlugin.mietetLaufend(ANNA, null, null, buch));
    }

    @Test
    @DisplayName("gekuendigt, aber bis bezahltBis laufend: Mietfrage ja")
    void hausGekuendigt() {
        Hausvertrag v = mietet();
        assertEquals(Hausbuch.Bescheid.GUT, buch.kuendige(ANNA, "anker", v.gemietetAm())
                .bescheid());
        assertTrue(buch.vertraege(ANNA).get(0).gekuendigt(), "gekuendigt");
        assertTrue(FreimarkenPlugin.mietetLaufend(ANNA, null, null, buch));
    }

    @Test
    @DisplayName("kein Vertrag, kein Bankfach, kein Laden: nein; Hausbuch null: nein, kein Wurf")
    void nichts() {
        assertFalse(FreimarkenPlugin.mietetLaufend(ANNA, null, null, buch));
        assertFalse(FreimarkenPlugin.mietetLaufend(ANNA, null, null, null));
    }

    @Test
    @DisplayName("Beitritt mit Steuerschuld und Hausvertrag: die Sperre genau einmal")
    void beitrittMitHaus() {
        mietet();
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord eintrag) {
                protokoll.add(eintrag);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Steuerwache w = new Steuerwache(wer -> 700L, sprache, logger);
        w.gibMietfrage(wer -> FreimarkenPlugin.mietetLaufend(wer, null, null, buch));
        String sperre = text(Steuerwache.mieteZeilen(sprache));
        String alles = text(w.zeilenBeimBeitritt(ANNA));
        assertEquals(text(Steuerwache.beitrittZeilen(sprache, 700L)) + sperre, alles);
        assertEquals(alles.indexOf(sperre), alles.lastIndexOf(sperre), "genau einmal");
        assertEquals(List.of(), protokoll);
    }

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(Sprachprobe.nurText(z)).append('|'));
        return s.toString();
    }
}
