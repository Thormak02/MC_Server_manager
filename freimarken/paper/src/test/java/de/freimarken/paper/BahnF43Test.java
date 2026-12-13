package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Bahn F43: Plugin-Hygiene. */
@DisplayName("Bahn F43: Plugin-Hygiene")
class BahnF43Test {

    private static <T extends Entity> T wesen(Class<T> art) {
        PersistentDataContainer leer = (PersistentDataContainer) Proxy.newProxyInstance(
                BahnF43Test.class.getClassLoader(),
                new Class<?>[] {PersistentDataContainer.class},
                (selbst, m, a) -> m.getName().equals("getKeys") ? Set.of() : null);
        return art.cast(Proxy.newProxyInstance(BahnF43Test.class.getClassLoader(),
                new Class<?>[] {art}, (selbst, m, a) -> switch (m.getName()) {
                    case "getScoreboardTags" -> Set.of();
                    case "getPersistentDataContainer" -> leer;
                    case "equals" -> selbst == a[0];
                    case "hashCode" -> System.identityHashCode(selbst);
                    default -> m.getReturnType() == boolean.class ? false : null;
                }));
    }

    @Test
    @DisplayName("43f-2 - ein Ruestungsstaender zaehlt nicht gegen die Wesengrenze, ein Zombie schon")
    void staenderZaehlenNicht() {
        Entity neu = wesen(Zombie.class);
        assertFalse(Chunkgrenzwache.zaehltAlsWesen(wesen(ArmorStand.class), neu),
                "Deko-Staender sind keine Wesen im Sinn der Zuchtgrenze");
        assertTrue(Chunkgrenzwache.zaehltAlsWesen(wesen(Zombie.class), neu),
                "ein anderes lebendes Wesen zaehlt weiter");
        assertFalse(Chunkgrenzwache.zaehltAlsWesen(neu, neu), "das neue Wesen zaehlt nie");
        assertFalse(Chunkgrenzwache.zaehltAlsWesen(wesen(Player.class), neu),
                "ein Spieler zaehlt nie");
    }

    @Test
    @DisplayName("43f-3 - Sprache.sendeGezaehlt hatte keinen Aufrufer und ist gestrichen")
    void keineToteSendung() throws Exception {
        String text = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Sprache.java"), StandardCharsets.UTF_8);
        assertFalse(text.contains("sendeGezaehlt"), "Methode ohne Aufrufer ist wieder da");
    }

    private static YamlConfiguration ausgeliefert() throws Exception {
        try (InputStream roh = BahnF43Test.class.getResourceAsStream("/config.yml")) {
            assertNotNull(roh, "config.yml liegt nicht im Klassenpfad");
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(roh, StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("43f-n6 - gerechnete Altfurt gestrichen: die Anker fuer die Einspielung"
            + " (bauten.stadt.bauen, bauten.torhaeuser) stehen still in der config.yml,"
            + " die gerechneten Abschnitte nicht mehr")
    void ankerBleibenAbschnitteWeg() throws Exception {
        YamlConfiguration datei = ausgeliefert();
        // altfurt_einspielen.py setzt diese drei Pfade mit setze() und bricht ab, wenn
        // einer fehlt (Lieferung data/altfurt, nicht im Repo).
        assertTrue(datei.contains(Bautenliste.ANKER_STADT_BAUEN), "Anker bauen fehlt");
        assertFalse(datei.getBoolean(Bautenliste.ANKER_STADT_BAUEN, true),
                "der Anker steht auf false");
        assertTrue(datei.contains(Bautenliste.ANKER_TORHAEUSER), "Anker torhaeuser fehlt");
        assertTrue(datei.contains(Bautenliste.PFAD_HAEUSER), "die Bauhand liest weiter");
        for (String pfad : Bautenliste.GESTRICHEN) {
            assertFalse(datei.contains(pfad), pfad + " steht wieder in der config.yml");
        }
        assertEquals(List.of(), Bautenliste.gestrichen(datei),
                "die ausgelieferte Datei klagt nicht ueber sich selbst");
        String ausgemustert = Files.readString(Path.of("../../app/assets/ausgemustert.yml"),
                StandardCharsets.UTF_8);
        for (String pfad : Bautenliste.GESTRICHEN) {
            assertTrue(ausgemustert.contains("  - pfad: " + pfad + "\n"),
                    pfad + " fehlt in app/assets/ausgemustert.yml");
        }
        assertFalse(ausgemustert.contains("  - pfad: bauten.stadt\n")
                        || ausgemustert.contains("  - pfad: " + Bautenliste.ANKER_STADT_BAUEN)
                        || ausgemustert.contains("  - pfad: " + Bautenliste.ANKER_TORHAEUSER),
                "die Anker darf der Manager nicht entfernen - die Einspielung braucht sie");
    }

    @Test
    @DisplayName("43f-n7 - was von der gerechneten Stadt noch wirken will, klagt je Zeile:"
            + " bauen true, ein Torhaus, jeder gestrichene Abschnitt")
    void gestrichenesKlagt() {
        YamlConfiguration datei = new YamlConfiguration();
        datei.set("bauten.stadt.bauen", true);
        datei.set("bauten.torhaeuser.nord.links", "hochwald");
        datei.set("bauten.pflaster.markt", List.of("stone"));
        datei.set("bauten.stadt.quartiere", 2);
        List<String> klagen = Bautenliste.gestrichen(datei);
        assertEquals(4, klagen.size(), String.join(" | ", klagen));
        assertTrue(klagen.get(0).startsWith("bauten.stadt.bauen: true wirkt nicht mehr"),
                klagen.get(0));
        assertTrue(klagen.get(1).startsWith("bauten.torhaeuser wirkt nicht mehr"),
                klagen.get(1));
        assertTrue(klagen.get(2).startsWith("bauten.stadt.quartiere wirkt nicht mehr"),
                klagen.get(2));
        assertTrue(klagen.get(3).startsWith("bauten.pflaster wirkt nicht mehr"),
                klagen.get(3));
        // UND DER LESER REICHT SIE DURCH - sonst waere die Klage gebaut und stumm.
        assertTrue(Bautenliste.ausKonfiguration(datei, java.util.Map.of(), List.of())
                .klagen().containsAll(klagen), "Bautenliste.ausKonfiguration verliert sie");
    }

    @Test
    @DisplayName("43f-n8 - die Bauhand bleibt verdrahtet, der gerechnete Weg nicht")
    void bauhandOhneRechenweg() throws Exception {
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"),
                StandardCharsets.UTF_8);
        assertTrue(plugin.contains("altfurtaufbau.baue(bau, strukturen)"),
                "die Bauhand setzt nicht mehr");
        assertTrue(plugin.contains("altfurtaufbau.sichere("), "/freimarken altfurt sichern fehlt");
        for (String weg : List.of("baueStadt(", "baueTorhaeuser(", "Stadtplan.",
                "Pflasterstoffe.", "Platzgruen.", "Torhausliste.", "Torhausplan.")) {
            assertFalse(plugin.contains(weg), weg + " ist wieder im Plugin");
        }
    }

    @Test
    @DisplayName("43f-n9 - /mitglied: die Wurzel haengt im echten Befehlsbaum, und Wurzel,"
            + " abzeichen und tafel laufen ihre Zweige")
    void mitgliedDispatcht() throws Exception {
        MitgliedBefehle befehle = new MitgliedBefehle(wer -> java.util.Optional.empty(),
                wer -> java.util.Optional.empty(), () -> null, wer -> { },
                Sprachprobe.spracheAusDemJar(), java.util.logging.Logger.getLogger("43f"));
        Befehlsprobe baum = new Befehlsprobe(List.of(befehle.mitglied()));
        Spielerprobe wer = new Spielerprobe("Anna", Spielerprobe.kennungAus(4301),
                MitgliedBefehle.RECHT);
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, wer),
                "mitglied", "mitglied",
                "mitglied abzeichen", "mitglied abzeichen",
                "mitglied tafel", "mitglied tafel");
    }
}
