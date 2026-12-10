package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Berufswerte;
import de.freimarken.kern.Ladenverzeichnis;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reste [09.12.2026, Bahn F10]: der Vorgabe-Abgleich nennt keinen Schluessel, den ein Leser
 * schon selbst meldet. Gemessen wird mit den ECHTEN Lesern: jede statische
 * {@code ausKonfiguration} des paper-Moduls laeuft auf der Jar-config, aus der je ein Blatt
 * oder ein ganzer Abschnitt entfernt ist. Der Abgleich zaehlt VOR den Lesern (sie legen beim
 * Lesen Abschnitte an; das Plugin gibt ihm darum eine frisch geladene Datei).
 */
@DisplayName("Bahn F10: Vorgabe-Abgleich ohne Doppelhinweis neben den Blattlesern")
class BahnF10Test {

    /** "x steht nicht in deiner config.yml" - Wirtschaftsliste.fehltText und Verwandte. */
    private static final Pattern EINZELN = Pattern.compile(
            "^(\\S+) steht nicht in deiner config\\.yml");

    /** Die Sammelzeilen: "N von M Zeilen ... fehlen/stehen nicht in deiner config.yml: a, b." */
    private static final Pattern SAMMEL = Pattern.compile(
            "(?:fehlen|stehen nicht) in deiner config\\.yml: (.+?)\\.(?: |$)");

    /** "Es gibt keinen Abschnitt x in der config.yml" - Berufsliste.listeAus [F11]. */
    private static final Pattern KEIN_ABSCHNITT = Pattern.compile(
            "^Es gibt keinen Abschnitt (\\S+) in der config\\.yml");

    /**
     * Leser, die nicht ausKonfiguration heissen [F11, aus F10 Offen 6]: je Leser die Zeilen,
     * die er zur Datei meldet (Bericht und Klagen). Zwei bekommen nur ihren Abschnitt.
     */
    private static final Map<String, Function<YamlConfiguration, List<?>>> TEILLESER = Map.of(
            "Truhenliste.stellen", d -> {
                var s = Truhenliste.stellen(d, "freimarken:altfurt",
                        Ladenverzeichnis.ohneEinheiten());
                List<Object> z = new ArrayList<>(s.bericht());
                z.addAll(s.klagen());
                return z;
            },
            "Werkstattwache.werteAus", d -> {
                List<String> klagen = new ArrayList<>();
                Werkstattwache.werteAus(d.getConfigurationSection("werkstatt"), klagen);
                return klagen;
            },
            "Berufsliste.listeAus", d -> Berufsliste.listeAus(
                    d.getConfigurationSection(Berufswerte.PFAD_LISTE)).klagen());

    /** Weniger Leser heisst: der Sammler hat welche verloren, und die Probe saehe zu wenig. */
    static final int MINDEST_LESER = 55;

    private static String jarText;
    private static YamlConfiguration vorgabe;
    private static List<Method> leser;

    /** Je entferntem Pfad (Blatt oder Abschnitt): gemeldet von Lesern, gezaehlt vom Abgleich. */
    private static Map<String, Messung> messungen;

    private record Messung(Set<String> gemeldet, List<String> abgleich) {
    }

    private static synchronized void laden() throws Exception {
        if (messungen != null) {
            return;
        }
        try (var strom = BahnF10Test.class.getResourceAsStream("/config.yml")) {
            jarText = new String(strom.readAllBytes(), StandardCharsets.UTF_8);
        }
        vorgabe = new YamlConfiguration();
        vorgabe.loadFromString(jarText);
        leser = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("src/main/java/de/freimarken/paper"))) {
            for (Path p : s.sorted().toList()) {
                Class<?> k;
                try {
                    k = Class.forName("de.freimarken.paper."
                            + p.getFileName().toString().replace(".java", ""), false,
                            BahnF10Test.class.getClassLoader());
                } catch (ClassNotFoundException | LinkageError e) {
                    continue;
                }
                for (Method m : k.getDeclaredMethods()) {
                    if (m.getName().equals("ausKonfiguration")
                            && Modifier.isStatic(m.getModifiers())) {
                        m.setAccessible(true);
                        leser.add(m);
                    }
                }
            }
        }
        // Je Pfad eine eigene Kopie; die Vorgabe wird nur gelesen - darum parallel.
        Map<String, Messung> alle = new java.util.concurrent.ConcurrentHashMap<>();
        vorgabe.getKeys(true).parallelStream().forEach(pfad -> {
            YamlConfiguration d = new YamlConfiguration();
            kopiere(vorgabe, d);
            d.setDefaults(vorgabe);
            d.set(pfad, null);
            // Erst der Abgleich (er liest nur), dann die Leser - die legen Abschnitte an.
            List<String> abgleich = Vorgabeabgleich.fehlende(d);
            alle.put(pfad, new Messung(gemeldet(d, new TreeMap<>()), abgleich));
        });
        messungen = new TreeMap<>(alle);
    }

    /** Tiefe Kopie ohne YAML-Umweg (je Pfad neu parsen dauerte ueber eine Minute). */
    private static void kopiere(ConfigurationSection von, ConfigurationSection nach) {
        for (String k : von.getKeys(false)) {
            Object w = von.get(k);
            if (w instanceof ConfigurationSection block) {
                kopiere(block, nach.createSection(k));
            } else if (w instanceof List<?> liste) {
                nach.set(k, new ArrayList<>(liste));
            } else {
                nach.set(k, w);
            }
        }
    }

    private static YamlConfiguration lade(String text) throws Exception {
        YamlConfiguration d = new YamlConfiguration();
        d.loadFromString(text);
        d.setDefaults(vorgabe);
        return d;
    }

    /** Alle Pfade, deren Fehlen ein Leser selbst meldet; {@code fehler} sammelt Wuerfe. */
    private static Set<String> gemeldet(YamlConfiguration datei, Map<String, String> fehler) {
        Set<String> gemeldet = new TreeSet<>();
        for (Method m : leser) {
            Class<?>[] typen = m.getParameterTypes();
            Object[] args = new Object[typen.length];
            List<List<?>> listen = new ArrayList<>();
            args[0] = datei;
            for (int i = 1; i < typen.length; i++) {
                args[i] = typen[i] == Berufsverzeichnis.class
                        ? Berufsliste.listeAus(datei.getConfigurationSection(
                                Berufswerte.PFAD_LISTE)).verzeichnis()
                        : beispiel(typen[i]);
                if (args[i] instanceof List<?> l) {
                    listen.add(l);
                }
            }
            List<Object> zeilen = new ArrayList<>();
            try {
                Object r = m.invoke(null, args);
                for (String name : List.of("bericht", "klagen")) {
                    if (r == null) {
                        break;
                    }
                    try {
                        Method a = r.getClass().getDeclaredMethod(name);
                        a.setAccessible(true);
                        if (a.invoke(r) instanceof List<?> l) {
                            zeilen.addAll(l);
                        }
                    } catch (NoSuchMethodException e) {
                        // dieser Leser hat keine solche Liste
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                Throwable u = e.getCause() == null ? e : e.getCause();
                fehler.put(m.getDeclaringClass().getSimpleName(), u.toString());
            }
            listen.forEach(zeilen::addAll);
            sammle(zeilen, gemeldet);
        }
        TEILLESER.forEach((name, t) -> {
            try {
                sammle(t.apply(datei), gemeldet);
            } catch (RuntimeException e) {
                fehler.put(name, e.toString());
            }
        });
        return gemeldet;
    }

    /** Traegt die Pfade ein, die die Zeilen als fehlend nennen. */
    private static void sammle(List<?> zeilen, Set<String> gemeldet) {
        for (Object z : zeilen) {
            Matcher x = EINZELN.matcher(String.valueOf(z));
            if (x.find()) {
                gemeldet.add(x.group(1));
            }
            Matcher y = SAMMEL.matcher(String.valueOf(z));
            if (y.find()) {
                gemeldet.addAll(List.of(y.group(1).split(", ")));
            }
            Matcher a = KEIN_ABSCHNITT.matcher(String.valueOf(z));
            if (a.find()) {
                gemeldet.add(a.group(1));
            }
        }
    }

    /** Ein Wert fuer einen Nebenparameter: Vorgabe-Konstante, Fabrik ohne Angaben, leer. */
    static Object beispiel(Class<?> typ) {
        if (typ == String.class) {
            return "welt";
        }
        if (typ == Integer.class || typ == int.class) {
            return 1000;
        }
        if (List.class.isAssignableFrom(typ)) {
            return new ArrayList<>();
        }
        if (Set.class.isAssignableFrom(typ)) {
            return new LinkedHashSet<>();
        }
        if (Map.class.isAssignableFrom(typ)) {
            return new LinkedHashMap<>();
        }
        if (typ == java.time.LocalDate.class) {
            return java.time.LocalDate.of(2026, 12, 9);
        }
        // Merge 15: ein Ordner (Gedenkliste.vorlagen, D15) - ein Proxy gaebe bei
        // toAbsolutePath null, und der Leser fiele vor dem ersten Abfragen um.
        if (typ == java.nio.file.Path.class) {
            return java.nio.file.Path.of("statuen");
        }
        for (Field f : typ.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == typ) {
                try {
                    f.setAccessible(true);
                    return f.get(null);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    // naechster Weg
                }
            }
        }
        for (Method m : typ.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == typ) {
                try {
                    m.setAccessible(true);
                    if (m.getParameterCount() == 0) {
                        return m.invoke(null);
                    }
                    if (m.getParameterCount() == 1
                            && List.class.isAssignableFrom(m.getParameterTypes()[0])) {
                        return m.invoke(null, List.of());
                    }
                } catch (ReflectiveOperationException | RuntimeException e) {
                    // naechster Weg
                }
            }
        }
        if (typ.isInterface()) {
            return Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[] {typ},
                    (p, m, a) -> null);
        }
        return null;
    }

    /** Ob der Abgleich-Eintrag {@code a} den gemeldeten Pfad {@code g} ein zweites Mal nennt. */
    private static boolean nenntMit(String a, String g) {
        if (a.endsWith(".*")) {
            String ab = a.substring(0, a.length() - 2);
            return g.equals(ab) || g.startsWith(ab + ".") || ab.startsWith(g + ".");
        }
        return a.equals(g) || a.startsWith(g + ".");
    }

    @Test
    @DisplayName("A - Blattleser meldet bankfach.an selbst, der Abgleich schweigt dazu")
    void blattleserMeldetAbgleichSchweigt() throws Exception {
        laden();
        YamlConfiguration d = lade(jarText);
        d.set("bankfach.an", null);
        d.set("wirtschaft.sprung-bestaetigt.stall-kauf", null);
        List<String> bericht = Bankfachliste.ausKonfiguration(d).bericht();
        assertTrue(bericht.stream().anyMatch(z -> z.startsWith(
                "bankfach.an steht nicht in deiner config.yml")), bericht.toString());
        // Gegenstueck im selben Lauf: ein Blatt, das kein Leser meldet, zaehlt weiter.
        assertEquals(List.of("wirtschaft.sprung-bestaetigt.stall-kauf"),
                Vorgabeabgleich.fehlende(lade(d.saveToString())));
    }

    @Test
    @DisplayName("B - mitgliedschaft fehlt ganz: genau eine Zeile (die des Lesers)")
    void mitgliedschaftGenauEineZeile() throws Exception {
        laden();
        YamlConfiguration d = lade(jarText);
        d.set(Mitgliedschaftsliste.PFAD, null);
        List<String> nennungen = new ArrayList<>();
        for (String z : Mitgliedschaftsliste.ausKonfiguration(d).bericht()) {
            if (z.contains("steht nicht in deiner config.yml")) {
                nennungen.add(z.substring(0, z.indexOf(' ')));
            }
        }
        for (String a : Vorgabeabgleich.fehlende(lade(d.saveToString()))) {
            if (a.startsWith(Mitgliedschaftsliste.PFAD)) {
                nennungen.add(a);
            }
        }
        assertEquals(List.of(Mitgliedschaftsliste.PFAD_STUFEN), nennungen);
    }

    @Test
    @DisplayName("C - Waechter: kein Blatt und kein Abschnitt der Jar-config steht doppelt")
    void keinDoppelUebrig() throws Exception {
        laden();
        Map<String, String> fehler = new TreeMap<>();
        assertEquals(Set.of(), gemeldet(lade(jarText), fehler),
                "Mit der vollen Jar-config meldet kein Leser etwas als fehlend");
        assertEquals(Map.of(), fehler, "Kein Leser wirft mit der vollen Jar-config");
        assertTrue(leser.size() >= MINDEST_LESER, "nur " + leser.size() + " Leser gefunden");
        assertTrue(messungen.size() > 1000, "nur " + messungen.size() + " Pfade gemessen");
        List<String> doppel = new ArrayList<>();
        messungen.forEach((pfad, m) -> {
            for (String a : m.abgleich()) {
                for (String g : m.gemeldet()) {
                    if (nenntMit(a, g)) {
                        doppel.add("ohne " + pfad + ": Abgleich " + a + " / Leser " + g);
                    }
                }
            }
        });
        assertEquals(List.of(), doppel, "Neuer Blattleser? Pfad in Vorgabeabgleich."
                + "BLATT_GEMELDET (Blatt) bzw. EIGENER_HINWEIS (ganzer Abschnitt) eintragen");
    }

    @Test
    @DisplayName("D - jeder Eintrag in BLATT_GEMELDET trifft Blaetter, die ein Leser meldet")
    void listeVeraltetNicht() throws Exception {
        laden();
        List<String> falsch = new ArrayList<>();
        int getroffen = 0;
        for (String muster : Vorgabeabgleich.BLATT_GEMELDET) {
            int hier = 0;
            for (var e : messungen.entrySet()) {
                String pfad = e.getKey();
                if (vorgabe.isConfigurationSection(pfad)
                        || !Vorgabeabgleich.passt(muster, pfad)) {
                    continue;
                }
                hier++;
                if (!e.getValue().gemeldet().contains(pfad)) {
                    falsch.add(muster + ": " + pfad + " meldet kein Leser");
                }
            }
            if (hier == 0) {
                falsch.add(muster + ": trifft kein Blatt der Jar-config");
            }
            getroffen += hier;
        }
        assertEquals(List.of(), falsch);
        assertFalse(Vorgabeabgleich.BLATT_GEMELDET.isEmpty());
        assertTrue(getroffen >= 271, "nur " + getroffen + " Blaetter getroffen");
    }
}
