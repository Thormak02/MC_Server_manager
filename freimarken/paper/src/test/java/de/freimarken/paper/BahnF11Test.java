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
            Map.entry("stall.auslauf", NUR_WELT));
            // F16: auftraege.welt und auftraege.brett liest meldeStreit ueber getConfig() -
            // seit der Quelltext-Ernte (INSTANZLESER) zaehlt das als Leser, beide heraus.
            // Merge 11: D11 liest gedenken.tafeln (Gedenkliste, nur beim Start) - die Zeile ist
            // heraus. D12: gedenken.welt liest Gedenkliste.tafelorte (die Tafel am Ort) - heraus.
            // Merge 14: D14 liest gedenken.sockel (Gedenkliste.PFAD_SOCKEL, beim Start) - heraus.
            // D15: gedenken.vorlagen liest Gedenkliste.vorlagen (beim Start) - heraus.
            // Merge 24: A23 liest mitgliedschaft.stiftertafel (Jagdliste.aushang mit
            // Stiftertafel.PFAD_ORT, seit F25 vom Helfer-Fang gesehen) - heraus.
            // Merge 27: A27 liest auftraege.tafel (Jagdliste.aushang mit
            // Auftragstafel.PFAD_ORT, vom Helfer-Fang gesehen) - heraus.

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
                           Map<String, String> fehler, Set<String> nurErnte) {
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
        // F16: dazu die Instanzleser im Plugin (getConfig().getX("pfad") - der Lauf oben
        // erreicht sie nicht). Dieselbe Regel: ein Abschnitt zaehlt nicht fuer seine Kinder.
        Set<String> ernte = instanzleser().keySet();
        Set<String> gelesen = new TreeSet<>();
        Set<String> nurErnte = new TreeSet<>();
        for (String s : schluessel) {
            boolean lauf = trifft(wurzel.gelesen, s);
            if (lauf || trifft(ernte, s)) {
                gelesen.add(s);
            }
            if (!lauf && trifft(ernte, s)) {
                nurErnte.add(s);
            }
        }
        return new Messung(schluessel, gelesen, leser.size(), fehler, nurErnte);
    }

    /** Ob eine Abfrage den Schluessel selbst oder etwas darunter fragt. */
    private static boolean trifft(Set<String> abgefragt, String schluessel) {
        for (String p : abgefragt) {
            if (p.equals(schluessel) || p.startsWith(schluessel + ".")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Ein Instanzleser [F16]: {@code getConfig().getX(} mit einem Pfad als Zeichenkette oder
     * als Konstante {@code Klasse.KONSTANTE} - auch ueber einen Zeilenumbruch hinweg.
     */
    private static final Pattern INSTANZLESER = Pattern.compile(
            "getConfig\\(\\)\\s*\\.\\s*get\\w+\\(\\s*(?:\"([^\"]*)\"|([A-Z]\\w*)\\.([A-Z][A-Z0-9_]*)\\b)");

    /** JEDE Abfrage mit Argument; getDefaults() und andere ohne Argument zaehlen nicht. */
    private static final Pattern INSTANZAUFRUF = Pattern.compile(
            "getConfig\\(\\)\\s*\\.\\s*get\\w+\\(\\s*+(?!\\))");

    /**
     * Die Pfade aller Instanzleser im paper-Modul (Pfad nach Datei:Zeile), aus dem Quelltext
     * ohne Kommentare. Eine Abfrage in anderer Gestalt (Variable, Verkettung) oder eine
     * unaufloesbare Konstante wirft - sonst saehe die Tafel sie stumm nicht.
     */
    static Map<String, String> instanzleser() throws Exception {
        Map<String, String> pfade = new TreeMap<>();
        List<String> falsch = new ArrayList<>();
        Set<String> helfer = lesehelfer();
        try (Stream<Path> s = Files.list(Quellen.ordner())) {
            for (Path p : s.sorted().toList()) {
                String text = Quellen.text(p);
                String datei = p.getFileName().toString();
                // F25: dazu die Lese-Helfer, die getConfig() mit einem Pfad bekommen.
                helferleser(datei, text, helfer, falsch).forEach(pfade::putIfAbsent);
                int alle = 0;
                Matcher a = INSTANZAUFRUF.matcher(text);
                while (a.find()) {
                    alle++;
                }
                int erkannt = 0;
                Matcher m = INSTANZLESER.matcher(text);
                while (m.find()) {
                    erkannt++;
                    String pfad = m.group(1) != null ? m.group(1)
                            : konstante(m.group(2), m.group(3));
                    String wo = datei + ":" + (text.substring(0, m.start()).split("\n", -1)
                            .length);
                    if (pfad == null || pfad.isBlank()) {
                        falsch.add(wo + ": " + m.group() + " - Pfad nicht aufloesbar");
                    } else {
                        pfade.putIfAbsent(pfad, wo);
                    }
                }
                if (erkannt != alle) {
                    falsch.add(datei + ": " + (alle - erkannt) + " getConfig()-Abfrage(n) in"
                            + " anderer Gestalt - Zeichenkette oder Klasse.KONSTANTE noetig");
                }
            }
        }
        if (!falsch.isEmpty()) {
            throw new AssertionError("Instanzleser: " + falsch);
        }
        return pfade;
    }

    /**
     * Der Kopf eines Lese-Helfers [F25]: eine nicht-private statische Methode, deren erste
     * Parameter {@code ConfigurationSection} und {@code String pfad} sind (Jagdliste.aushang,
     * ganz, janein, welt und ihre Geschwister). Die Liste kommt aus dem Quelltext, nicht aus
     * einer Tafel - ein neuer Helfer zaehlt von selbst.
     */
    private static final Pattern HELFERKOPF = Pattern.compile(
            "(?m)^[ \\t]*+(?:public[ \\t]++|protected[ \\t]++)?static[ \\t][^=;(\\n]*?\\b(\\w+)\\("
            + "\\s*(?:final\\s+)?ConfigurationSection\\s+\\w+\\s*,"
            + "\\s*(?:final\\s+)?String\\s+pfad\\b");

    /**
     * Ein Aufruf {@code Klasse.methode(getConfig(), } - ob es ein Lese-Helfer ist, sagt
     * die Liste.
     */
    private static final Pattern HELFERAUFRUF = Pattern.compile(
            "\\b([A-Z]\\w*)\\s*\\.\\s*(\\w+)\\(\\s*(?:\\w+\\s*\\.\\s*)?getConfig\\(\\)\\s*,\\s*");

    /**
     * Der Pfad hinter getConfig(): Zeichenkette, {@code Klasse.KONSTANTE} oder eine Konstante
     * der eigenen Klasse - und danach muss das Argument zu Ende sein (keine Verkettung).
     */
    private static final Pattern HELFERPFAD = Pattern.compile(
            "(?:\"([^\"]*)\"|([A-Z]\\w*)\\.([A-Z][A-Z0-9_]*)|([A-Z][A-Z0-9_]*))\\s*[,)]");

    /** Die Lese-Helfer des paper-Moduls als "Klasse.methode", ohne Kommentare gelesen. */
    static Set<String> lesehelfer() throws Exception {
        Set<String> helfer = new TreeSet<>();
        try (Stream<Path> s = Files.list(Quellen.ordner())) {
            for (Path p : s.sorted().toList()) {
                String klasse = p.getFileName().toString().replace(".java", "");
                Matcher m = HELFERKOPF.matcher(Quellen.text(p));
                while (m.find()) {
                    helfer.add(klasse + "." + m.group(1));
                }
            }
        }
        return helfer;
    }

    /**
     * Die Pfade, die ein Lese-Helfer mit {@code getConfig()} als Wurzel liest [F25] (Pfad nach
     * Datei:Zeile). Ein unbekannter Helfer zaehlt nicht; ein bekannter mit einem Pfad in anderer
     * Gestalt (Variable, Verkettung) oder mit unaufloesbarer Konstante kommt nach {@code falsch}.
     *
     * @param datei der Dateiname; eine Konstante ohne Klasse gehoert zu dieser Klasse
     */
    static Map<String, String> helferleser(String datei, String text, Set<String> helfer,
                                           List<String> falsch) {
        Map<String, String> pfade = new TreeMap<>();
        String eigene = datei.replace(".java", "");
        Matcher m = HELFERAUFRUF.matcher(text);
        while (m.find()) {
            String name = m.group(1) + "." + m.group(2);
            if (!helfer.contains(name)) {
                continue;
            }
            String wo = datei + ":" + text.substring(0, m.start()).split("\n", -1).length;
            Matcher a = HELFERPFAD.matcher(text).region(m.end(), text.length());
            if (!a.lookingAt()) {
                falsch.add(wo + ": " + name + "(getConfig(), ...) - Pfad in anderer Gestalt,"
                        + " Zeichenkette oder Konstante noetig");
                continue;
            }
            String pfad = a.group(1) != null ? a.group(1)
                    : a.group(2) != null ? konstante(a.group(2), a.group(3))
                    : konstante(eigene, a.group(4));
            if (pfad == null || pfad.isBlank()) {
                falsch.add(wo + ": " + name + "(getConfig(), ...) - Pfad nicht aufloesbar");
            } else {
                pfade.putIfAbsent(pfad, wo);
            }
        }
        return pfade;
    }

    /** Der Wert einer statischen String-Konstante aus paper oder kern, sonst null. */
    private static String konstante(String klasse, String feld) {
        for (String paket : List.of("de.freimarken.paper.", "de.freimarken.kern.")) {
            try {
                var f = Class.forName(paket + klasse, false, BahnF11Test.class.getClassLoader())
                        .getDeclaredField(feld);
                f.setAccessible(true);
                return Modifier.isStatic(f.getModifiers()) && f.get(null) instanceof String w
                        ? w : null;
            } catch (ReflectiveOperationException | LinkageError e) {
                // naechstes Paket
            }
        }
        return null;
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
        // F16: welche Schluessel die Tafel NUR ueber die Quelltext-Ernte sieht (fuer den Bericht).
        System.out.println("BahnF11 B nur ueber getConfig()-Ernte gelesen: " + m.nurErnte());
        assertEquals(List.of(), falsch, "gelesen: " + m.gelesen());
    }

    /** Ein Aufruf des Abgleichs mit EINEM Namen als Argument; jede andere Gestalt zaehlt mit. */
    private static final Pattern ABGLEICH = Pattern.compile(
            "Vorgabeabgleich\\.(?:zeile|fehlendeRollenrechte|fehlende)\\(\\s*(\\w+)\\s*\\)");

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
                int alle = text.split("Vorgabeabgleich\\.(?:zeile|fehlendeRollenrechte|fehlende)\\(",
                        -1).length - 1;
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

    @Test
    @DisplayName("F16-4 - die Tafel kennt die Instanzleser: getConfig().getX mit Zeichenkette,"
            + " ueber einen Zeilenumbruch und mit Klasse.KONSTANTE; auftraege.welt und"
            + " auftraege.brett liest meldeStreit")
    void instanzleserGeerntet() throws Exception {
        Map<String, String> ernte = instanzleser();
        // Je Gestalt ein Text, keine Zahl: meldeStreit (welt als getString, brett als
        // getIntegerList), der Umbruch vor .getString, und die Konstante Hausliste.PFAD_WELT.
        for (String pfad : List.of("auftraege.welt", "auftraege.brett",
                "reisen.ankunftswelt", Hausliste.PFAD_WELT)) {
            assertTrue(ernte.containsKey(pfad), pfad + " fehlt in " + ernte);
            assertTrue(ernte.get(pfad).startsWith("FreimarkenPlugin.java:"), ernte.get(pfad));
        }
        // Ein Abschnitt bleibt ein Abschnitt: getConfigurationSection("welten") steht als
        // "welten" da und macht keinen Schluessel darunter gelesen.
        assertTrue(ernte.containsKey("welten"), ernte.toString());
        assertTrue(!trifft(ernte.keySet(), "welten.altfurt"), ernte.toString());
        // auftraege.tafel liest seit A27 die Auftragstafel ueber Jagdliste.aushang - der
        // Helfer-Fang [F25] sieht diese Gestalt, darum steht er nicht mehr in OHNE_LESER
        // [Merge 27].
        assertTrue(trifft(ernte.keySet(), "auftraege.tafel"), ernte.toString());
        assertTrue(!OHNE_LESER.containsKey("auftraege.tafel"));
    }
}
