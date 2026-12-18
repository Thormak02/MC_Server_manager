package de.freimarken.paper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Stand des Abschnitts {@code blockbuch:} beim Start [R50 G50] - damit ein Neuladen
 * ehrlich sagt, dass es diesen Abschnitt NICHT uebernimmt.
 *
 * <p>Das Blockbuch ist mit Absicht nur beim Start gelesen ({@link Blockwache}): Ein
 * Umschalten mitten im Lauf hinterliesse ein Buch, dessen Luecken niemand erklaeren kann.
 * Bis hierher stand das nur als Kommentar in der config.yml - wer dort einen Wert
 * aenderte und {@code /freimarken neuladen} rief, sah "Gelesen - nichts geaendert" und
 * glaubte, es gelte. Jetzt nennt das Neuladen die Aenderung und sagt, was gilt.
 *
 * <p>Verglichen wird die ROHE Datei (jeder Schluessel unter {@code blockbuch}, tief) und
 * nicht die gelesenen Werte: So faellt auch ein Wert auf, den der Leser verwirft oder
 * zurechtstutzt, und die Frage braucht keine Kenntnis jedes einzelnen Schluessels - ein
 * neuer Schluessel im Abschnitt ist ohne weiteres Zutun mit abgedeckt.
 */
final class Blockbuchstand {

    /** Der Abschnitt. */
    static final String PFAD = "blockbuch";

    private Blockbuchstand() {
    }

    /** Der Abschnitt wie er jetzt steht, tief kopiert; leer, wenn er fehlt. */
    static Map<String, Object> abbild(ConfigurationSection wurzel) {
        if (wurzel == null) {
            return Map.of();
        }
        ConfigurationSection abschnitt = wurzel.getConfigurationSection(PFAD);
        if (abschnitt == null) {
            return Map.of();
        }
        // Tief gelesen enthaelt die Karte auch die Unterabschnitte SELBST - Objekte ohne
        // Gleichheit, die bei jedem Lesen anders waeren. Verglichen werden nur die Blaetter.
        Map<String, Object> blaetter = new LinkedHashMap<>();
        abschnitt.getValues(true).forEach((pfad, wert) -> {
            if (!(wert instanceof ConfigurationSection)) {
                blaetter.put(pfad, wert);
            }
        });
        return blaetter;
    }

    /**
     * Die Zeile fuer das Neuladen: leer, wenn der Abschnitt dem Start gleicht, sonst eine
     * Zeile mit der Zahl der geaenderten Schluessel und dem Satz, was gilt.
     *
     * @param beimStart der Stand aus {@link #abbild} beim Start
     * @param jetzt     die frisch gelesene Datei
     */
    static List<String> hinweis(Map<String, Object> beimStart, ConfigurationSection jetzt) {
        Map<String, Object> neu = abbild(jetzt);
        if (neu.equals(beimStart)) {
            return List.of();
        }
        int geaendert = 0;
        for (Map.Entry<String, Object> eintrag : neu.entrySet()) {
            if (!java.util.Objects.equals(beimStart.get(eintrag.getKey()), eintrag.getValue())) {
                geaendert++;
            }
        }
        for (String schluessel : beimStart.keySet()) {
            if (!neu.containsKey(schluessel)) {
                geaendert++;
            }
        }
        return List.of("nicht neuladbar: blockbuch - " + geaendert + " Schluessel weichen vom"
                + " Start ab; es gilt weiter der Stand vom Start, erst ein Neustart"
                + " uebernimmt die Aenderung.");
    }
}
