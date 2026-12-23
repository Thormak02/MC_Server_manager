package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Pferdewerte;
import io.papermc.paper.registry.TypedKey;
import io.papermc.paper.registry.keys.BannerPatternKeys;
import io.papermc.paper.registry.keys.ItemTypeKeys;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reste [09.12.2026, Bahn F8]: der Vorgabe-Abgleich ohne Doppelhinweise, Waechter fuer
 * seine festen Listen SAMMLUNGEN und BAUSEITE, Registry-Namen ohne Server.
 */
@DisplayName("Bahn F8: Vorgabe-Abgleich ohne Doppelhinweis, Waechter der festen Listen")
class BahnF8Test {

    /** jagd meldet sein Fehlen selbst (Jagdliste), spur nicht. */
    private static final String VORGABE = String.join("\n",
            "jagd:",
            "  an: true",
            "  preis: 3",
            "spur:",
            "  an: true",
            "  dauer: 5",
            "  farbe:",
            "    rot: 1",
            "");

    private static YamlConfiguration datei(String text, String vorgabe)
            throws InvalidConfigurationException {
        YamlConfiguration v = new YamlConfiguration();
        v.loadFromString(vorgabe);
        YamlConfiguration d = new YamlConfiguration();
        d.loadFromString(text);
        d.setDefaults(v);
        return d;
    }

    private static String jarConfig() throws Exception {
        try (var strom = BahnF8Test.class.getResourceAsStream("/config.yml")) {
            return new String(strom.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // === Block 1: keine Doppelhinweise ========================================

    @Test
    @DisplayName("ganzer Abschnitt mit eigenem Hinweis (jagd) fehlt: keine Zeile")
    void eigenerHinweisGanzFehlend() throws InvalidConfigurationException {
        String ohneJagd = "spur:\n  an: true\n  dauer: 5\n  farbe:\n    rot: 1\n";
        assertEquals(Optional.empty(), Vorgabeabgleich.zeile(datei(ohneJagd, VORGABE)));
    }

    @Test
    @DisplayName("jagd vorhanden, nur ein Blatt fehlt: dieses Blatt zaehlt")
    void eigenerHinweisNurBlatt() throws InvalidConfigurationException {
        String ohnePreis = VORGABE.replace("  preis: 3\n", "");
        assertEquals(Optional.of("Die Vorgabe kennt 1 Schluessel, der in deiner config.yml"
                        + " fehlt (es gilt die Vorgabe): jagd.preis"),
                Vorgabeabgleich.zeile(datei(ohnePreis, VORGABE)));
    }

    @Test
    @DisplayName("ganzer Abschnitt ohne eigenen Hinweis (spur) fehlt: EINE Zeile spur.*")
    void ohneEigenenHinweisGanzFehlend() throws InvalidConfigurationException {
        String ohneSpur = "jagd:\n  an: true\n  preis: 3\n";
        assertEquals(Optional.of("Die Vorgabe kennt 1 Schluessel, der in deiner config.yml"
                        + " fehlt (es gilt die Vorgabe): spur.*"),
                Vorgabeabgleich.zeile(datei(ohneSpur, VORGABE)));
    }

    @Test
    @DisplayName("Unterabschnitt fehlt ganz: abschnitt.* neben einem fehlenden Blatt")
    void unterabschnittGanzFehlend() throws InvalidConfigurationException {
        String ohneFarbe = VORGABE.replace("  dauer: 5\n  farbe:\n    rot: 1\n", "");
        assertEquals(Optional.of("Die Vorgabe kennt 2 Schluessel, die in deiner config.yml"
                        + " fehlen (es gilt die Vorgabe): spur.dauer, spur.farbe.*"),
                Vorgabeabgleich.zeile(datei(ohneFarbe, VORGABE)));
    }

    @Test
    @DisplayName("jeder EIGENER_HINWEIS-Pfad steht in der Jar-config")
    void eigenerHinweisSindAbschnitte() throws Exception {
        YamlConfiguration jar = new YamlConfiguration();
        jar.loadFromString(jarConfig());
        List<String> keine = new ArrayList<>();
        for (String pfad : Vorgabeabgleich.EIGENER_HINWEIS) {
            // Ein * [F10] steht fuer genau einen Namen: mindestens ein Schluessel muss passen.
            int teile = pfad.split("\\.").length;
            if (jar.getKeys(true).stream().noneMatch(k -> Vorgabeabgleich.passt(pfad, k)
                    && k.split("\\.").length == teile)) {
                keine.add(pfad);
            }
        }
        assertEquals(List.of(), keine);
        assertEquals(Vorgabeabgleich.EIGENER_HINWEIS.size(),
                new TreeSet<>(Vorgabeabgleich.EIGENER_HINWEIS).size(), "doppelt");
    }

    // === Block 2: Waechter der festen Listen ==================================

    /**
     * Abschnitte, deren Kinder alle Abschnitte sind, die aber keine Sammlung benannter
     * Eintraege sind: feste Schluessel, die der Abgleich blattweise zaehlen soll.
     */
    private static final Set<String> KEINE_SAMMLUNG = Set.of(
            "wirtschaft", "moderation", "team", "ortsmenue",   // feste Oberabschnitte
            "freistaedte.ausbau",                              // nur ausbau.stufen darunter
            // [R49 A] muenzhaus.kosmetik traegt jetzt das Blatt hoechstens-posten - kein
            // Abschnitt nur aus Abschnitten mehr.
            "vorrat",                                          // feste Waren (Vorratsart) [A31]
            "hochwald",                                        // nur sicherung darunter [V45]
            "shop", "shop.bund-einlesen",                      // nur orte darunter [R59]
            "jagd.belohnung",                                  // geschafft, wochenbester
            "rennen.belohnung", "rennen.belohnung.boot", "rennen.belohnung.flug",
            "rennen.belohnung.lauf", "rennen.belohnung.pferd",
            "rennen.belohnung.schiessen");                     // feste Rennarten

    @Test
    @DisplayName("Probe A: jeder Abschnitt nur aus Abschnitten steht in SAMMLUNGEN")
    // leere Abschnitte (rennen.strecken ...) tragen kein Blatt und zaehlen nie; die Bauseite
    // und JE_BLATT zaehlt der Abgleich gar nicht
    void sammlungenVollstaendig() throws Exception {
        YamlConfiguration jar = new YamlConfiguration();
        jar.loadFromString(jarConfig());
        Set<String> gefunden = new TreeSet<>();
        for (String pfad : jar.getKeys(true)) {
            ConfigurationSection s = jar.getConfigurationSection(pfad);
            if (s == null || s.getKeys(false).isEmpty()
                    || unter(pfad, Vorgabeabgleich.SAMMLUNGEN)
                    || unter(pfad, Vorgabeabgleich.JE_BLATT)
                    || Vorgabeabgleich.JE_BLATT.contains(pfad)
                    || unter(pfad, Vorgabeabgleich.BAUSEITE)
                    || Vorgabeabgleich.BAUSEITE.contains(pfad)) {
                continue;
            }
            boolean alleAbschnitte = true;
            for (String kind : s.getKeys(false)) {
                alleAbschnitte &= s.isConfigurationSection(kind);
            }
            if (alleAbschnitte) {
                gefunden.add(pfad);
            }
        }
        Set<String> fremd = new TreeSet<>(gefunden);
        fremd.removeAll(Vorgabeabgleich.SAMMLUNGEN);
        fremd.removeAll(KEINE_SAMMLUNG);
        assertEquals(Set.of(), fremd, "neue Sammlung? in SAMMLUNGEN oder KEINE_SAMMLUNG");
        Set<String> veraltet = new TreeSet<>(KEINE_SAMMLUNG);
        veraltet.removeAll(gefunden);
        assertEquals(Set.of(), veraltet, "KEINE_SAMMLUNG veraltet");
        List<String> keinAbschnitt = new ArrayList<>();
        for (String sammlung : Vorgabeabgleich.SAMMLUNGEN) {
            if (!jar.isConfigurationSection(sammlung)) {
                keinAbschnitt.add(sammlung);
            }
        }
        assertEquals(List.of(), keinAbschnitt, "SAMMLUNGEN-Eintrag ohne Abschnitt");
    }

    private static boolean unter(String pfad, List<String> anfaenge) {
        for (String anfang : anfaenge) {
            if (pfad.startsWith(anfang + ".")) {
                return true;
            }
        }
        return false;
    }

    @Test
    @DisplayName("Probe B: BAUSEITE gleich bauseite und *bauort der freimarken_felder.yml")
    void bauseiteWieImKatalog() throws Exception {
        Path felder = Path.of("..", "..", "app", "assets", "freimarken_felder.yml");
        Assumptions.assumeTrue(Files.isRegularFile(felder),
                "freimarken_felder.yml fehlt: " + felder.toAbsolutePath());
        String text = Files.readString(felder, StandardCharsets.UTF_8);
        YamlConfiguration katalog = new YamlConfiguration();
        katalog.options().pathSeparator('/');
        katalog.loadFromString(text);
        Matcher anker = Pattern.compile("(?m)^\\s+(\\S+): &bauort\\b").matcher(text);
        assertTrue(anker.find(), "Anker &bauort");
        String bauortText = katalog.getString("gesperrt/" + anker.group(1));
        Set<String> gefunden = new TreeSet<>(katalog.getStringList("bauseite"));
        assertTrue(gefunden.size() > 5, "bauseite gelesen: " + gefunden);
        ConfigurationSection gesperrt = katalog.getConfigurationSection("gesperrt");
        int bauorte = 0;
        for (String schluessel : gesperrt.getKeys(false)) {
            if (bauortText.equals(gesperrt.getString(schluessel))) {
                gefunden.add(schluessel);
                bauorte++;
            }
        }
        Matcher zeilen = Pattern.compile("(?m)^\\s+\\S+: [&*]bauort\\b").matcher(text);
        int zeilenZahl = 0;
        while (zeilen.find()) {
            zeilenZahl++;
        }
        assertEquals(zeilenZahl, bauorte, "jede bauort-Zeile gelesen");
        assertEquals(gefunden, new TreeSet<>(Vorgabeabgleich.BAUSEITE));
        assertEquals(Vorgabeabgleich.BAUSEITE.size(), gefunden.size(), "doppelt in BAUSEITE");
    }

    // === Block 3: Registry-Namen ohne Server ==================================

    /** Die Namen aller TypedKey-Konstanten einer paper-api-Schluesselklasse. */
    private static Set<String> namen(Class<?> schluessel) throws IllegalAccessException {
        Set<String> namen = new TreeSet<>();
        for (Field f : schluessel.getFields()) {
            if (Modifier.isStatic(f.getModifiers())
                    && TypedKey.class.isAssignableFrom(f.getType())) {
                namen.add(((TypedKey<?>) f.get(null)).key().value());
            }
        }
        return namen;
    }

    @Test
    @DisplayName("jede Bannerform.muster() ist ein Name aus BannerPatternKeys")
    void bannerMusterBekannt() throws Exception {
        Set<String> bekannt = namen(BannerPatternKeys.class);
        assertTrue(bekannt.size() > 30, "BannerPatternKeys gelesen: " + bekannt.size());
        assertTrue(bekannt.contains("stripe_top"), "Stichprobe stripe_top");
        List<String> unbekannt = new ArrayList<>();
        for (Bannerform form : Bannerform.values()) {
            if (!bekannt.contains(form.muster())) {
                unbekannt.add(form + "=" + form.muster());
            }
        }
        assertEquals(19, Bannerform.values().length, "Formen gezaehlt");
        assertEquals(List.of(), unbekannt);
    }

    @Test
    @DisplayName("jede Pferderuestung (Stall-Vorgabe, Jar-config) ist ein ItemTypeKeys-Name")
    void pferderuestungBekannt() throws Exception {
        Set<String> bekannt = namen(ItemTypeKeys.class);
        assertTrue(bekannt.contains("diamond_horse_armor"), "Stichprobe: " + bekannt.size());
        Set<String> geprueft = new TreeSet<>(Pferdewerte.VORGABE.ruestung().keySet());
        YamlConfiguration jar = new YamlConfiguration();
        jar.loadFromString(jarConfig());
        geprueft.addAll(jar.getConfigurationSection(Stallliste.PFAD_RUESTUNG).getKeys(false));
        assertEquals(4, geprueft.size(), "Ruestungen gezaehlt: " + geprueft);
        Set<String> unbekannt = new TreeSet<>(geprueft);
        unbekannt.removeAll(bekannt);
        assertEquals(Set.of(), unbekannt);
    }
}
