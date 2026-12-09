package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Berufswerte;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemorySection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reste [09.12.2026, Bahn F11]: Waechter fuer die Bauseite. Ein Schluessel der Bauseite
 * ({@code data/altfurt/config-altfurt.yml}, je Abschnitt die zweite Ebene) braucht einen
 * Leser im Plugin - sonst setzt der Installer einen Ort, den nie jemand abfragt. GEMESSEN,
 * nicht gesucht: Die Jar-config samt Bauseite liegt in einer Konfiguration, die jeden
 * Zugriff mitschreibt (auch relative Abfragen auf einem geholten Abschnitt), und alle
 * statischen Leser des paper-Moduls laufen darauf.
 *
 * <p>Die Bauseite liegt nur in data/ (gitignored, das Repo ist oeffentlich) - ohne sie wird
 * die Probe sichtbar uebersprungen, wie JagdlisteTest 8.
 */
@DisplayName("Bahn F11: jeder Bauseite-Schluessel hat einen Leser oder einen Grund ohne")
class BahnF11Test {

    private static final String NUR_WELT = "nur Welt/Installer: seit den Figuren oeffnet der"
            + " Dorfbewohner das Menue; den Ort setzt der Installer in die Welt";

    /**
     * Die Bauseite-Schluessel, die KEIN Leser abfragt - je Eintrag der Grund. Wie BahnF9Test
     * in BEIDE Richtungen: ein neuer Schluessel ohne Leser ist rot, und ein Eintrag, den doch
     * ein Leser liest oder den die Bauseite nicht mehr hat, muss hier heraus.
     */
    private static final Map<String, String> OHNE_LESER = Map.ofEntries(
            Map.entry("bankfach.welt", NUR_WELT),
            Map.entry("bankfach.schalter", NUR_WELT),
            Map.entry("bankfach.tafel", NUR_WELT),
            Map.entry("wappen.welt", NUR_WELT),
            Map.entry("wappen.rolle", NUR_WELT),
            Map.entry("wappen.tafel", NUR_WELT),
            Map.entry("stall.welt", NUR_WELT),
            Map.entry("stall.theke", NUR_WELT),
            Map.entry("stall.tafel", NUR_WELT),
            Map.entry("stall.boxen", NUR_WELT),
            Map.entry("stall.auslauf", NUR_WELT),
            Map.entry("auftraege.welt", NUR_WELT),
            Map.entry("auftraege.brett", NUR_WELT),
            Map.entry("auftraege.tafel", NUR_WELT),
            Map.entry("mitgliedschaft.stiftertafel", "Auftrag an A (Stiftertafel, A8-Plan)"),
            // Merge 11: D11 liest gedenken.tafeln (Gedenkliste, nur beim Start) - die Zeile ist
            // heraus. D12: gedenken.welt liest Gedenkliste.tafelorte (die Tafel am Ort) - heraus.
            // Merge 14: D14 liest gedenken.sockel (Gedenkliste.PFAD_SOCKEL, beim Start) - heraus.
            Map.entry("gedenken.vorlagen", "Leser kommt mit D15 (Statuenbau); die Bauseite traegt"
                    + " die Vorlagen schon seit Merge 14"));

    /** Weniger Schluessel heisst: die Bauseite ist nicht die erwartete Datei. */
    private static final int MINDEST_SCHLUESSEL = 40;

    /** Die Wurzel: schreibt jeden Zugriff mit, Pfad ab der Wurzel. */
    private static final class Wurzel extends YamlConfiguration {
        private final Set<String> gelesen = new TreeSet<>();

        @Override
        public Object get(String pfad, Object vorgabe) {
            merke(this, pfad);
            return super.get(pfad, vorgabe);
        }

        @Override
        public Set<String> getKeys(boolean tief) {
            merke(this, "");
            return super.getKeys(tief);
        }

        @Override
        public Map<String, Object> getValues(boolean tief) {
            merke(this, "");
            return super.getValues(tief);
        }
    }

    /** Ein Abschnitt unter der Wurzel - schreibt in deren Liste mit. */
    private static final class Ast extends MemorySection {
        Ast(ConfigurationSection eltern, String name) {
            super(eltern, name);
        }

        @Override
        public Object get(String pfad, Object vorgabe) {
            merke(this, pfad);
            return super.get(pfad, vorgabe);
        }

        @Override
        public Set<String> getKeys(boolean tief) {
            merke(this, "");
            return super.getKeys(tief);
        }

        @Override
        public Map<String, Object> getValues(boolean tief) {
            merke(this, "");
            return super.getValues(tief);
        }
    }

    private static void merke(ConfigurationSection wo, String pfad) {
        String hier = wo.getCurrentPath();
        String voll = hier == null || hier.isEmpty() ? pfad
                : pfad.isEmpty() ? hier : hier + "." + pfad;
        if (wo.getRoot() instanceof Wurzel w && !voll.isEmpty()) {
            w.gelesen.add(voll);
        }
    }

    /** Baut den Baum aus Ast-Abschnitten nach; je Ebene nur ungepunktete Schluessel. */
    private static void kopiere(ConfigurationSection von, ConfigurationSection nach) {
        for (String k : von.getKeys(false)) {
            Object w = von.get(k);
            if (w instanceof ConfigurationSection block) {
                Ast ast = new Ast(nach, k);
                nach.set(k, ast);
                kopiere(block, ast);
            } else if (w instanceof List<?> liste) {
                nach.set(k, new ArrayList<>(liste));
            } else {
                nach.set(k, w);
            }
        }
    }

    /** Die Bauseite, oder null, wo sie nicht liegt. */
    private static Path bauseite() {
        String umwelt = System.getenv("FREIMARKEN_ALTFURT_CONFIG");
        if (umwelt != null && !umwelt.isBlank()) {
            return Path.of(umwelt);
        }
        Path wurzel = Quellen.ordner();
        for (int schritt = 0; schritt < 7 && wurzel != null; schritt++) {
            wurzel = wurzel.getParent();
        }
        return wurzel == null || wurzel.getParent() == null ? null
                : wurzel.getParent().resolve("data/altfurt/config-altfurt.yml");
    }

    /** Alle statischen Leser: jedes ausKonfiguration und jede Start-Lesefunktion mit Wurzel. */
    private static List<Method> leser() throws Exception {
        List<Method> alle = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("src/main/java/de/freimarken/paper"))) {
            for (Path p : s.sorted().toList()) {
                Class<?> k;
                try {
                    k = Class.forName("de.freimarken.paper."
                            + p.getFileName().toString().replace(".java", ""), false,
                            BahnF11Test.class.getClassLoader());
                } catch (ClassNotFoundException | LinkageError e) {
                    continue;
                }
                if (k == Vorgabeabgleich.class) {
                    continue; // der Abgleich fragt JEDEN Pfad ab - er ist kein Leser
                }
                List<Class<?>> klassen = new ArrayList<>(List.of(k.getDeclaredClasses()));
                klassen.add(0, k);
                for (Class<?> kl : klassen) {
                    for (Method m : kl.getDeclaredMethods()) {
                        if (!Modifier.isStatic(m.getModifiers())
                                || m.getParameterCount() == 0) {
                            continue;
                        }
                        Class<?> erster = m.getParameterTypes()[0];
                        boolean ausKonfiguration = m.getName().equals("ausKonfiguration");
                        boolean startleser = !Modifier.isPrivate(m.getModifiers())
                                && erster != Object.class
                                && erster.isAssignableFrom(YamlConfiguration.class);
                        if (ausKonfiguration || startleser) {
                            m.setAccessible(true);
                            alle.add(m);
                        }
                    }
                }
            }
        }
        return alle;
    }

    private record Messung(Set<String> schluessel, Set<String> gelesen, int leser,
                           Map<String, String> fehler) {
    }

    private static Messung miss(YamlConfiguration bau) throws Exception {
        YamlConfiguration vorgabe = new YamlConfiguration();
        try (var strom = BahnF11Test.class.getResourceAsStream("/config.yml")) {
            vorgabe.loadFromString(new String(strom.readAllBytes(), StandardCharsets.UTF_8));
        }
        YamlConfiguration gemischt = new YamlConfiguration();
        gemischt.loadFromString(vorgabe.saveToString());
        Set<String> schluessel = new TreeSet<>();
        for (String abschnitt : bau.getKeys(false)) {
            ConfigurationSection a = bau.getConfigurationSection(abschnitt);
            if (a == null) {
                continue;
            }
            for (String k : a.getKeys(false)) {
                schluessel.add(abschnitt + "." + k);
                gemischt.set(abschnitt + "." + k, a.get(k));
            }
        }
        Wurzel wurzel = new Wurzel();
        kopiere(gemischt, wurzel);
        wurzel.setDefaults(vorgabe);
        wurzel.gelesen.clear();

        List<Method> leser = leser();
        Map<String, String> fehler = new TreeMap<>();
        for (Method m : leser) {
            Class<?>[] typen = m.getParameterTypes();
            Object[] args = new Object[typen.length];
            args[0] = wurzel;
            for (int i = 1; i < typen.length; i++) {
                args[i] = typen[i] == Berufsverzeichnis.class
                        ? Berufsliste.listeAus(gemischt.getConfigurationSection(
                                Berufswerte.PFAD_LISTE)).verzeichnis()
                        : BahnF10Test.beispiel(typen[i]);
            }
            try {
                m.invoke(null, args);
            } catch (ReflectiveOperationException | RuntimeException e) {
                if (m.getName().equals("ausKonfiguration")) {
                    Throwable u = e.getCause() == null ? e : e.getCause();
                    fehler.put(m.getDeclaringClass().getSimpleName(), u.toString());
                }
            }
        }
        Set<String> gelesen = new TreeSet<>();
        for (String s : schluessel) {
            for (String p : wurzel.gelesen) {
                if (p.equals(s) || p.startsWith(s + ".")) {
                    gelesen.add(s);
                    break;
                }
            }
        }
        return new Messung(schluessel, gelesen, leser.size(), fehler);
    }

    @Test
    @DisplayName("A - die Mitschrift faengt auch relative Abfragen auf einem geholten Abschnitt")
    void mitschriftFaengtRelativeAbfragen() throws Exception {
        YamlConfiguration bau = new YamlConfiguration();
        bau.loadFromString("berufsstufen:\n  welt: altfurt\n  meisterbuch: [1, 2, 3]\n"
                + "wappen:\n  welt: altfurt\n");
        Messung m = miss(bau);
        // Meisterbuchpult holt den Abschnitt und fragt "meisterbuch" relativ darin ab.
        assertTrue(m.gelesen().contains("berufsstufen.meisterbuch"), m.gelesen().toString());
        assertTrue(!m.gelesen().contains("wappen.welt"), "wappen.welt liest kein Leser");
    }

    @Test
    @DisplayName("B - jeder Schluessel der ECHTEN Bauseite hat einen Leser oder steht in"
            + " OHNE_LESER, und kein Eintrag dort ist gelesen oder veraltet"
            + " (nur, wo data/altfurt/config-altfurt.yml liegt)")
    void jederSchluesselHatLeser() throws Exception {
        Path datei = bauseite();
        Assumptions.assumeTrue(datei != null && Files.isRegularFile(datei),
                "keine Bauseite hier");
        Messung m = miss(YamlConfiguration.loadConfiguration(datei.toFile()));
        assertTrue(m.leser() >= BahnF10Test.MINDEST_LESER, "nur " + m.leser() + " Leser");
        assertTrue(m.schluessel().size() >= MINDEST_SCHLUESSEL,
                "nur " + m.schluessel().size() + " Bauseite-Schluessel");
        assertEquals(Map.of(), m.fehler(), "Kein ausKonfiguration wirft mit der Bauseite");
        List<String> falsch = new ArrayList<>();
        for (String s : m.schluessel()) {
            if (!m.gelesen().contains(s) && !OHNE_LESER.containsKey(s)) {
                falsch.add(s + ": kein Leser fragt ihn ab - Leser bauen oder mit Grund in"
                        + " OHNE_LESER");
            }
        }
        for (String s : new TreeSet<>(OHNE_LESER.keySet())) {
            if (m.gelesen().contains(s)) {
                falsch.add(s + ": steht in OHNE_LESER, wird aber gelesen - heraus damit");
            } else if (!m.schluessel().contains(s)) {
                falsch.add(s + ": steht in OHNE_LESER, die Bauseite hat ihn nicht mehr");
            }
        }
        assertEquals(List.of(), falsch, "gelesen: " + m.gelesen());
    }

    /** Ein Aufruf des Abgleichs mit EINEM Namen als Argument; jede andere Gestalt zaehlt mit. */
    private static final Pattern ABGLEICH = Pattern.compile(
            "Vorgabeabgleich\\.(?:zeile|fehlende)\\(\\s*(\\w+)\\s*\\)");

    @Test
    @DisplayName("C - der Vorgabe-Abgleich bekommt im Plugin nur eine frisch geladene Datei")
    void abgleichNurAufFrischerDatei() throws Exception {
        // Gemessen [F11, F10 Offen 3]: Die Leser legen beim Lesen Abschnitte an
        // (getConfigurationSection mit Vorgabe). Auf einer Datei ohne alles ausser spur
        // zaehlte der Abgleich vorher 19 Zeilen, nach den ausKonfiguration-Lesern 100.
        // Also nie die laufende Konfiguration abgleichen, sondern die Datei frisch laden.
        int aufrufe = 0;
        List<String> falsch = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("src/main/java/de/freimarken/paper"))) {
            for (Path p : s.sorted().toList()) {
                if (p.getFileName().toString().equals("Vorgabeabgleich.java")) {
                    continue;
                }
                String text = Files.readString(p, StandardCharsets.UTF_8);
                int alle = text.split("Vorgabeabgleich\\.(?:zeile|fehlende)\\(", -1).length - 1;
                int geprueft = 0;
                Matcher m = ABGLEICH.matcher(text);
                while (m.find()) {
                    geprueft++;
                    String name = m.group(1);
                    String davor = text.substring(Math.max(0, m.start() - 600), m.start());
                    if (!Pattern.compile("\\b" + name + "\\s*=\\s*[\\w.]*YamlConfiguration"
                            + "\\.loadConfiguration\\(").matcher(davor).find()) {
                        falsch.add(p.getFileName() + ": " + m.group() + " - " + name
                                + " ist nicht kurz davor frisch geladen");
                    }
                }
                if (geprueft != alle) {
                    falsch.add(p.getFileName() + ": " + (alle - geprueft) + " Aufruf(e) in"
                            + " anderer Gestalt - Argument muss ein frisch geladener Name sein");
                }
                aufrufe += alle;
            }
        }
        assertTrue(aufrufe >= 1, "kein Aufruf des Abgleichs gefunden");
        assertEquals(List.of(), falsch);
    }
}
