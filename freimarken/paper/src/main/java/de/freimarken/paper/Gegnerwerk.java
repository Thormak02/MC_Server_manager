package de.freimarken.paper;

import de.freimarken.kern.Gegnerablage;
import de.freimarken.kern.Gegnerankauf;
import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerleser;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Zug;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.plugin.Plugin;

/**
 * DIE GEGNER AM PLUGIN [12.12.2026, Q45]: liest {@code gegner.yml} (eigene Datei, Vorgabe im
 * Jar), baut Gegnerbuch und Gegnerwache, erstattet beim Start die Lockmittel offener Kaempfe
 * und nennt beim Neuladen, was sich geaendert hat. Das Plugin ruft drei Einzeiler.
 *
 * <p><b>Warum eine eigene Datei</b> (Entscheidung im Entwurf): Die config.yml hat ueber 7.000
 * Zeilen, und Gegner, Bausteine und Beute sind Listen - eine eigene Manager-Seite liest sie.
 * Fehlt die Datei, legt das Plugin sie aus dem Jar an; fehlen ihr Schluessel der Vorgabe,
 * nennt das der Startbericht (der Manager traegt neue Schluessel vor dem Start nach).
 */
final class Gegnerwerk {

    static final String DATEI = "gegner.yml";

    private final Plugin plugin;
    private final Logger log;
    private final Gegnerleser.Weltlage lage;
    private volatile Gegnerwerte werte = Gegnerwerte.AUS;
    /** Das Buch - fuer /lockmittel [Q45 G3]; null bis baue lief. */
    private volatile Gegnerbuch buch;
    /** Die Ankaufschilder des Bundes [Y47] - Material -> bester Preis; leer ohne Shops. */
    private volatile Supplier<Map<String, Gegnerankauf.Preis>> ankauf = Map::of;
    /** Welt -> Name wie in gegner.yml [Y47] - aus baue, fuer die Warnzeile beim Neuladen. */
    private volatile Function<World, String> weltname;

    Gegnerbuch buch() {
        return buch;
    }

    Gegnerwerk(Plugin plugin, Gegnerleser.Weltlage lage) {
        this.plugin = plugin;
        this.log = plugin.getLogger();
        this.lage = lage;
    }

    /**
     * Liest die Datei, erstattet offene Lockmittel-Kaempfe und baut die Gegnerwache -
     * einmal beim Start. Anmelden und Starten macht das Plugin (Tafeln 31ef/31ag).
     */
    Gegnerwache baue(Gegnerablage ablage, Kasse kasse, Zug zug, Supplier<Sprache> sprache,
                Function<World, String> weltname, Gegnerwache.Ortsfrage ort,
                LongSupplier millis, Supplier<Instant> jetzt) {
        Gegnerleser.Ergebnis e = lies();
        e.klagen().forEach(log::severe);
        e.bericht().forEach(log::info);
        werte = e.werte();
        this.weltname = weltname;
        // [Y47] Welten ohne geladene Welt und Beute im Bundesmarkt-Ankauf - nach dem Laden
        // der Welten und der Shops (richteGegnerEin kommt nach beiden).
        umfeld().forEach(log::warning);
        Gegnerbuch buch = new Gegnerbuch(ablage, kasse, zug);
        this.buch = buch;
        try {
            for (Gegnerablage.Kampf k : buch.erstatteNachNeustart()) {
                log.info("Gegner: Lockmittel erstattet (Kampf endete mit dem Server): " + k.art()
                        + " in " + k.welt() + ", " + k.preis() + " Mark an " + k.beschwoerer());
            }
        } catch (RuntimeException fehler) {
            log.warning("Gegner: Neustart-Erstattung gestoert (" + fehler.getClass()
                    .getSimpleName() + ") - der naechste Start versucht es erneut.");
        }
        leereNeueWelten(buch, weltname);
        return new Gegnerwache(plugin, () -> werte, buch, sprache, weltname, ort, millis,
                jetzt, log);
    }

    /** Der Merker der Weltkennungen [Q45 G4] - im Pluginordner, eine Zeile je Welt. */
    static final String WELTMERKER = "gegner-welten.txt";

    /**
     * WELTRESET [Q45 G4]: Eine Welt aus gegner.yml, deren Kennung (uid.dat) sich seit dem
     * letzten Start geaendert hat, ist NEU angelegt (Kornmark, Vogtei je Version) - ihre
     * Abklingzeiten fallen weg. Das Plugin setzt nichts selbst zurueck; es erkennt es nur.
     */
    private void leereNeueWelten(Gegnerbuch buch, Function<World, String> weltname) {
        File merker = new File(plugin.getDataFolder(), WELTMERKER);
        Map<String, String> gemerkt = new LinkedHashMap<>();
        try {
            if (merker.isFile()) {
                for (String zeile : java.nio.file.Files.readAllLines(merker.toPath(),
                        StandardCharsets.UTF_8)) {
                    int i = zeile.indexOf('=');
                    if (i > 0) {
                        gemerkt.put(zeile.substring(0, i).trim(), zeile.substring(i + 1).trim());
                    }
                }
            }
            Map<String, String> jetzt = new LinkedHashMap<>();
            for (World w : plugin.getServer().getWorlds()) {
                String name = weltname.apply(w);
                if (name != null && werte.welten().containsKey(name)) {
                    jetzt.put(name, w.getUID().toString());
                }
            }
            for (String welt : Gegnerbuch.neueWelten(gemerkt, jetzt)) {
                int n = buch.leereWelt(welt);
                log.info("Gegner: " + welt + " ist neu angelegt - " + n
                        + " Abklingzeiten geleert.");
            }
            gemerkt.putAll(jetzt);
            StringBuilder text = new StringBuilder();
            gemerkt.forEach((welt, kennung) -> text.append(welt).append('=').append(kennung)
                    .append('\n'));
            java.nio.file.Files.writeString(merker.toPath(), text.toString(),
                    StandardCharsets.UTF_8);
        } catch (java.io.IOException | RuntimeException fehler) {
            log.warning("Gegner: Weltkennungen nicht geprueft (" + fehler.getClass()
                    .getSimpleName() + ") - Abklingzeiten neu angelegter Welten bleiben.");
        }
    }

    /** Die Ankaufschilder des Bundes [Y47] - vom Plugin, gefragt bei Start und Neuladen. */
    void gibAnkauf(Supplier<Map<String, Gegnerankauf.Preis>> quelle) {
        this.ankauf = quelle;
    }

    /**
     * Die Warnzeilen ueber das Umfeld [Y47]: Welten aus gegner.yml, die nicht geladen sind,
     * und Beute auf einem Ankaufschild des Bundes (mit Tagesbeute und Empfehlung). Leer,
     * wenn alles passt. Fuer Start (Protokoll) und Neuladen (Bericht).
     */
    List<String> umfeld() {
        List<String> zeilen = new ArrayList<>();
        Function<World, String> namen = weltname;
        if (namen != null) {
            Set<String> geladen = new LinkedHashSet<>();
            for (World w : plugin.getServer().getWorlds()) {
                String name = namen.apply(w);
                if (name != null) {
                    geladen.add(name);
                }
            }
            zeilen.addAll(Gegnerleser.nichtGeladen(werte, geladen));
        }
        Map<String, Gegnerankauf.Preis> preise;
        try {
            preise = ankauf.get();
        } catch (RuntimeException stoerung) {
            zeilen.add("Gegner: der Bundesmarkt-Ankauf ist nicht lesbar ("
                    + stoerung.getClass().getSimpleName() + ") - Beute nicht verglichen.");
            return zeilen;
        }
        zeilen.addAll(Gegnerankauf.pruefe(werte, preise).zeilen());
        return zeilen;
    }

    /** Neu lesen - je geaenderter Ebene eine Zeile, dazu die Klagen. */
    List<String> neuladen() {
        Gegnerleser.Ergebnis e = lies();
        e.klagen().forEach(log::severe);
        List<String> zeilen = new ArrayList<>(neuladezeilen(werte, e.werte()));
        zeilen.addAll(e.klagen());
        werte = e.werte();
        return zeilen;
    }

    Gegnerwerte werte() {
        return werte;
    }

    /** Was sich beim Neuladen geaendert hat. */
    static List<String> neuladezeilen(Gegnerwerte alt, Gegnerwerte neu) {
        List<String> z = new ArrayList<>();
        if (alt.an() != neu.an()) {
            z.add("gegner.yml an: " + alt.an() + " -> " + neu.an());
        }
        if (!alt.arten().equals(neu.arten())) {
            z.add("gegner.yml arten: " + alt.arten().size() + " -> " + neu.arten().size()
                    + " Arten (geaendert)");
        }
        if (!alt.welten().equals(neu.welten())) {
            z.add("gegner.yml welten: " + alt.welten().size() + " -> " + neu.welten().size()
                    + " Welten (geaendert)");
        }
        if (!alt.beute().equals(neu.beute())) {
            z.add("gegner.yml beute: " + alt.beute().size() + " -> " + neu.beute().size()
                    + " Tabellen (geaendert)");
        }
        Gegnerwerte ohneListenAlt = ohneListen(alt);
        if (!ohneListenAlt.equals(ohneListen(neu))) {
            z.add("gegner.yml Grundwerte (Takt, Leine, Topfteilung, Rettungsnetz, Chronik)"
                    + " geaendert; takt-ticks wirkt erst nach einem Neustart.");
        }
        if (Gegnerleser.obergrenzeJeTag(alt) != Gegnerleser.obergrenzeJeTag(neu)) {
            z.add("gegner.yml Obergrenze neuen Geldes je Tag: "
                    + Gegnerleser.obergrenzeJeTag(alt) + " -> "
                    + Gegnerleser.obergrenzeJeTag(neu) + " Mark");
        }
        return z;
    }

    private static Gegnerwerte ohneListen(Gegnerwerte w) {
        return new Gegnerwerte(w.an(), w.taktTicks(), w.hoechstensGleichzeitig(),
                w.ankuendigungRadius(), w.leine(), w.rueckzugSekunden(),
                w.gruppenzuschlagProzent(), w.gruppenzuschlagBis(), w.netzHoechstens(),
                w.netzSchaden(), w.netzWelten(), w.vorlaufSekunden(), w.anteil(), Map.of(),
                Map.of(), Map.of(), w.titel(), w.chronik());
    }

    /** Liest die Datei - legt sie aus dem Jar an, wenn sie fehlt; nennt fehlende Schluessel. */
    Gegnerleser.Ergebnis lies() {
        File datei = new File(plugin.getDataFolder(), DATEI);
        if (!datei.exists() && plugin.getResource(DATEI) != null) {
            plugin.saveResource(DATEI, false);
        }
        YamlConfiguration live = new YamlConfiguration();
        try {
            live.load(datei);
        } catch (java.io.IOException | org.bukkit.configuration.InvalidConfigurationException
                 fehler) {
            // Kaputtes YAML ist KEINE leere Datei: die bisherigen Werte bleiben.
            return new Gegnerleser.Ergebnis(werte, List.of("gegner.yml ist nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ") - es gelten die bisherigen"
                    + " Werte."), Gegnerleser.bericht(werte));
        }
        Gegnerleser.Ergebnis e = lies(lage, live);
        List<String> fehlend = fehlendeSchluessel(vorgabe().getKeys(true), live);
        if (fehlend.isEmpty()) {
            return e;
        }
        List<String> bericht = new ArrayList<>(e.bericht());
        bericht.add("gegner.yml: " + fehlend.size() + " Schluessel der Vorgabe fehlen in der"
                + " Datei (es gilt die eingebaute Vorgabe bzw. der Eintrag fehlt): "
                + String.join(", ", fehlend.subList(0, Math.min(10, fehlend.size())))
                + (fehlend.size() > 10 ? " ..." : ""));
        return new Gegnerleser.Ergebnis(e.werte(), e.klagen(), bericht);
    }

    private YamlConfiguration vorgabe() {
        try (InputStream rein = plugin.getResource(DATEI)) {
            if (rein == null) {
                return new YamlConfiguration();
            }
            return YamlConfiguration.loadConfiguration(new InputStreamReader(rein,
                    StandardCharsets.UTF_8));
        } catch (java.io.IOException fehler) {
            return new YamlConfiguration();
        }
    }

    /**
     * Die Schluessel der Vorgabe (ohne die Eintraege unter arten/welten/beute), die fehlen.
     * Die Vorgabe kommt als Pfadmenge herein: Ein Leser mit einem Abschnitt als ERSTEM
     * Argument gilt den Proben (BahnF11) als Leser der config.yml.
     */
    static List<String> fehlendeSchluessel(Set<String> vorgabe, ConfigurationSection live) {
        List<String> aus = new ArrayList<>();
        for (String pfad : vorgabe) {
            String kopf = pfad.contains(".") ? pfad.substring(0, pfad.indexOf('.')) : pfad;
            if (Set.of("arten", "welten", "beute").contains(kopf) && pfad.contains(".")) {
                continue;
            }
            if (!live.contains(pfad, true)) {
                aus.add(pfad);
            }
        }
        return aus;
    }

    /**
     * Liest eine geladene gegner.yml - fuer Start, Neuladen und Proben. Die Weltlage steht
     * VORN: Dies ist kein Leser der config.yml (BahnF11 haelt jede statische Methode mit
     * einem Abschnitt als erstem Argument fuer einen).
     */
    static Gegnerleser.Ergebnis lies(Gegnerleser.Weltlage lage, ConfigurationSection datei) {
        return Gegnerleser.lies(alsMap(datei), lage, Bausteintafel.TAFEL.keySet(),
                Gegnerwerk::wesenBekannt, Gegnerwerk::gegenstandBekannt,
                name -> Bausteintafel.partikel(name) != null);
    }

    /** Ein lebendes Vanilla-Wesen? ({@code fromName} geht ohne Server.) */
    @SuppressWarnings("deprecation")
    static boolean wesenBekannt(String name) {
        EntityType t = EntityType.fromName(name);
        return t != null && t.isAlive();
    }

    /** Ein Vanilla-Material? ({@code isItem} wirft ohne Server - die Naht fragt es.) */
    static boolean gegenstandBekannt(String name) {
        return Material.matchMaterial(name) != null;
    }

    /** Ein Abschnitt als einfache Maps und Listen. */
    private static Map<String, Object> alsMap(ConfigurationSection s) {
        Map<String, Object> aus = new LinkedHashMap<>();
        for (String k : s.getKeys(false)) {
            Object v = s.get(k);
            aus.put(k, v instanceof ConfigurationSection c ? alsMap(c) : v);
        }
        return aus;
    }

    /** Die Weltlage aus der config.yml: Name -> Art (klein), dazu frieden.welten. */
    static Gegnerleser.Weltlage weltlage(ConfigurationSection config) {
        Map<String, String> arten = new LinkedHashMap<>();
        ConfigurationSection welten = config.getConfigurationSection("welten");
        if (welten != null) {
            for (String name : welten.getKeys(false)) {
                String art = welten.getString(name + ".art", "gewoehnlich");
                arten.put(name, art.trim().toLowerCase(Locale.ROOT));
            }
        }
        Set<String> frieden = new LinkedHashSet<>();
        for (String w : config.getStringList("frieden.welten")) {
            frieden.add(w.trim());
        }
        return new Gegnerleser.Weltlage(arten, frieden);
    }
}
