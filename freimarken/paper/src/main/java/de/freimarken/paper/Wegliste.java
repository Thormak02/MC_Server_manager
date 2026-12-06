package de.freimarken.paper;

import de.freimarken.kern.Quader;
import de.freimarken.kern.Rundgangsweg;
import de.freimarken.kern.Wegbaum;
import de.freimarken.kern.Wegziel;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Liest {@code wegweiser.yml} - die Ziele von {@code /weg} [06.12.2026].
 *
 * <p>Eine EIGENE Datei im Plugin-Ordner und nicht die {@code config.yml}: Sie wird von der
 * Welt-Seite erzeugt (Wegnetz der Stadt), nicht von Hand gepflegt, und ein Baum mit
 * tausend Punkten gehoerte in keine Einstellungsdatei. Nur beim Start gelesen.
 *
 * <p><b>Ein kaputter Eintrag kostet nur sich selbst:</b> Er wird beklagt und uebersprungen,
 * die uebrigen Ziele gelten. Eine fehlende Datei ist keine Klage - ein Server ohne Altfurt
 * ist nicht kaputt -, {@code /weg} sagt dann freundlich, dass es keine Wege gibt.
 *
 * <p>Format:
 * <pre>
 * welt: altfurt
 * ziele:
 *   kornmark:
 *     name: "Kornmark"
 *     art: portal            # portal | ort
 *     farbe: "#ffd84a"       # optional
 *     von: [x, y, z]
 *     bis: [x, y, z]
 *     punkte: [[x, y, z], ...]
 *     nach: [1, 2, -1, ...]
 * </pre>
 */
final class Wegliste {

    /** Der Dateiname im Plugin-Ordner. */
    static final String DATEI = "wegweiser.yml";

    /** So viele Ziele liest die Datei hoechstens - mehr ist ein Versehen. */
    static final int HOECHSTE_ZIELE = 64;

    /**
     * @param welt     der Schluessel der Welt aus {@code welt:}, leer ohne Datei
     * @param ziele    die Ziele in der Reihenfolge der Datei
     * @param dateiDa  ob es die Datei gab
     * @param klagen   was beklagt wurde - je Eintrag eine Zeile
     * @param bericht  der Startbericht
     */
    record Ergebnis(String welt, Map<String, Wegziel> ziele, boolean dateiDa,
                    List<String> klagen, List<String> bericht) {

        static final Ergebnis OHNE = new Ergebnis("", Map.of(), false, List.of(),
                List.of());

        Ergebnis {
            ziele = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(ziele));
            klagen = List.copyOf(klagen);
            bericht = List.copyOf(bericht);
        }
    }

    private Wegliste() {
    }

    /** Liest die Datei aus dem Plugin-Ordner - fehlt sie, gibt es keine Wege. */
    static Ergebnis ausDatei(File datei) {
        if (datei == null || !datei.isFile()) {
            return new Ergebnis("", Map.of(), false, List.of(), List.of("Wegweiser: keine "
                    + DATEI + " im Plugin-Ordner - /weg meldet, dass es keine Wege gibt."));
        }
        try {
            return ausQuelle(Files.readString(datei.toPath(), StandardCharsets.UTF_8));
        } catch (IOException fehler) {
            return new Ergebnis("", Map.of(), true, List.of(DATEI + " nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ") - /weg hat keine Ziele."), List.of());
        }
    }

    /** Liest den Inhalt - fuer die Probe und fuer {@link #ausDatei}. */
    static Ergebnis ausQuelle(String quelle) {
        List<String> klagen = new ArrayList<>();
        YamlConfiguration wurzel = new YamlConfiguration();
        try {
            wurzel.loadFromString(quelle);
        } catch (InvalidConfigurationException fehler) {
            return new Ergebnis("", Map.of(), true, List.of(DATEI + " ist kein gueltiges"
                    + " YAML (" + erste(fehler.getMessage()) + ") - /weg hat keine Ziele."),
                    List.of());
        }
        Object weltRoh = wurzel.get("welt");
        String welt = weltRoh instanceof String text ? text.trim() : "";
        if (welt.isEmpty()) {
            klagen.add(DATEI + ": welt fehlt oder ist kein Text - /weg weiss nicht, wo es"
                    + " gilt, und hat keine Ziele.");
            return new Ergebnis("", Map.of(), true, klagen, List.of());
        }
        ConfigurationSection abschnitt = wurzel.getConfigurationSection("ziele");
        if (abschnitt == null) {
            klagen.add(DATEI + ": ziele fehlt oder ist kein Block - /weg hat keine Ziele.");
            return new Ergebnis(welt, Map.of(), true, klagen, List.of());
        }
        Map<String, Wegziel> ziele = new LinkedHashMap<>();
        int punkte = 0;
        for (String schluessel : abschnitt.getKeys(false)) {
            if (ziele.size() >= HOECHSTE_ZIELE) {
                klagen.add(DATEI + ": mehr als " + HOECHSTE_ZIELE + " Ziele - der Rest wird"
                        + " nicht gelesen.");
                break;
            }
            Wegziel ziel = ziel(abschnitt, schluessel, klagen);
            if (ziel != null) {
                ziele.put(schluessel, ziel);
                punkte += ziel.baum().punkte().size();
            }
        }
        List<String> bericht = List.of("Wegweiser: " + ziele.size() + " Ziele mit "
                + punkte + " Punkten in der Welt " + welt + ".");
        return new Ergebnis(welt, ziele, true, klagen, bericht);
    }

    private static String erste(String text) {
        if (text == null) {
            return "?";
        }
        int ende = text.indexOf('\n');
        return ende < 0 ? text : text.substring(0, ende);
    }

    /** Ein Ziel - {@code null} und eine Klage, wenn irgendetwas daran nicht stimmt. */
    private static Wegziel ziel(ConfigurationSection abschnitt, String schluessel,
                                List<String> klagen) {
        String pfad = "ziele." + schluessel;
        ConfigurationSection z = abschnitt.getConfigurationSection(schluessel);
        if (z == null) {
            klagen.add(pfad + " ist kein Block ("
                    + Wirtschaftsliste.wieGetippt(abschnitt.get(schluessel))
                    + ") - das Ziel wird uebersprungen.");
            return null;
        }
        String fehler = null;
        Wegziel.Art art = null;
        Object artRoh = z.get("art");
        if ("portal".equals(artRoh)) {
            art = Wegziel.Art.PORTAL;
        } else if ("ort".equals(artRoh)) {
            art = Wegziel.Art.ORT;
        } else {
            fehler = "art ist weder portal noch ort ("
                    + Wirtschaftsliste.wieGetippt(artRoh) + ")";
        }
        String name = z.get("name") instanceof String text ? text.trim() : "";
        if (fehler == null && name.isEmpty()) {
            fehler = "name fehlt oder ist kein Text";
        }
        Optional<String> farbe = Optional.empty();
        Object farbeRoh = z.get("farbe");
        if (fehler == null && farbeRoh != null) {
            if (farbeRoh instanceof String text && text.trim().matches("#[0-9a-fA-F]{6}")) {
                farbe = Optional.of(text.trim().toLowerCase(java.util.Locale.ROOT));
            } else {
                fehler = "farbe ist nicht von der Form #rrggbb ("
                        + Wirtschaftsliste.wieGetippt(farbeRoh) + ")";
            }
        }
        int[] von = fehler == null ? Rundgangsliste.dreiGanze(z.get("von")) : null;
        int[] bis = fehler == null ? Rundgangsliste.dreiGanze(z.get("bis")) : null;
        if (fehler == null && (von == null || bis == null)) {
            fehler = (von == null ? "von" : "bis") + " ist keine Liste aus drei ganzen Zahlen";
        }
        List<Rundgangsweg.Punkt> punkte = new ArrayList<>();
        List<Integer> nach = new ArrayList<>();
        if (fehler == null) {
            fehler = punkte(z.getList("punkte"), punkte);
        }
        if (fehler == null) {
            fehler = nach(z.getList("nach"), nach);
        }
        if (fehler == null) {
            try {
                return new Wegziel(schluessel, name, art, farbe,
                        new Quader(von[0], von[1], von[2], bis[0], bis[1], bis[2]),
                        new Wegbaum(punkte, nach));
            } catch (IllegalArgumentException ungueltig) {
                fehler = ungueltig.getMessage();
            }
        }
        klagen.add(pfad + ": " + fehler + " - das Ziel wird uebersprungen.");
        return null;
    }

    /** Fuellt die Punkte - {@code null}, wenn alles stimmt, sonst die Beschwerde. */
    private static String punkte(List<?> roh, List<Rundgangsweg.Punkt> punkte) {
        if (roh == null || roh.isEmpty()) {
            return "punkte fehlt oder ist keine Liste";
        }
        if (roh.size() > Wegbaum.HOECHSTE_PUNKTE) {
            return "punkte hat " + roh.size() + " Eintraege, erlaubt sind hoechstens "
                    + Wegbaum.HOECHSTE_PUNKTE;
        }
        for (int stelle = 0; stelle < roh.size(); stelle++) {
            int[] zahlen = Rundgangsliste.dreiGanze(roh.get(stelle));
            if (zahlen == null) {
                return "Punkt " + (stelle + 1) + " ist keine Liste aus drei ganzen Zahlen ("
                        + Wirtschaftsliste.wieGetippt(roh.get(stelle)) + ")";
            }
            punkte.add(new Rundgangsweg.Punkt(zahlen[0], zahlen[1], zahlen[2]));
        }
        return null;
    }

    /** Fuellt {@code nach} - {@code null}, wenn alles stimmt, sonst die Beschwerde. */
    private static String nach(List<?> roh, List<Integer> nach) {
        if (roh == null) {
            return "nach fehlt oder ist keine Liste";
        }
        for (int stelle = 0; stelle < roh.size(); stelle++) {
            Object wert = roh.get(stelle);
            // Am TYP geprueft: YAML macht aus 1.0 eine Kommazahl, und die ist kein Index.
            if (!(wert instanceof Integer index)) {
                return "nach an Stelle " + (stelle + 1) + " ist keine ganze Zahl ("
                        + Wirtschaftsliste.wieGetippt(wert) + ")";
            }
            nach.add(index);
        }
        return null;
    }
}
