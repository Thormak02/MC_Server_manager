package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F24 [10.12.2026], erweitert in Bahn F26 [10.12.2026]: Unicode-Folgen fuer ein
 * druckbares ASCII-Zeichen.
 *
 * <p>Der Uebersetzer loest jede Unicode-Folge auf, bevor er ein Wort sieht. Steht ein
 * Buchstabe oder eine Ziffer als Folge da, baut er dasselbe Wort, die Textsuchen auf
 * {@link Quellen} lesen aber die Folge und finden es nicht: das Geldwort in
 * {@link BahnF21Test}, die Namens-Tafeln, jede Suche nach einem Bezeichner. Keine Grenze
 * verschiebt sich dabei (das haelt {@link BahnF23Test}); das Wort verschwindet nur fuer die
 * Tafeln.
 *
 * <p>Bahn F26 (Pruefer 23): Dasselbe gilt fuer die ASCII-Satzzeichen. Ein Doppelpunkt, ein
 * Punkt oder eine Klammer als Folge entgeht den Quelltext-Tafeln genauso, etwa der Suche
 * nach Sendepaaren in {@code GrenzeTest}. Gezaehlt wird darum der ganze druckbare
 * ASCII-Bereich, 0020 bis 007e, gross oder klein geschrieben, mit beliebig vielen u, hinter
 * einer geraden Zahl von Rueckstrichen. Umlaute und alles ausserhalb von ASCII bleiben
 * erlaubt, ebenso 007f (das Loeschzeichen ist nicht druckbar). Gelesen wird mit
 * Kommentaren: Ein Zeichen im Kommentar ist harmlos, aber gerade hinschreiben laesst es
 * sich fast immer.
 *
 * <p>Die eine Stelle, an der das nicht gilt, steht als benannte Ausnahme in
 * {@link #ERLAUBT} und nicht als Luecke im Bereich: die spitzen Klammern im Javadoc von
 * {@code Blocktext} (die Bestaetigungszeile). Die Datei gehoert nicht Bahn F; ausgenommen
 * sind dort nur genau diese zwei Folgen, nur im Kommentar und nur in ihrer heutigen Zahl.
 * Gemessen am 10.12.2026: im neuen Bereich nur diese vier Folgen in einer Zeile, in dieser
 * Kopie, in den Bahnkopien A bis E vor Runde 25 und im Hauptstand.
 */
@DisplayName("Bahn F24: kein druckbares ASCII-Zeichen als Unicode-Folge")
class BahnF24Test {

    /**
     * Die Folge fuer ein druckbares ASCII-Zeichen (0020 bis 007e), mit beliebig vielen u.
     * Sie zaehlt nur hinter einer geraden Zahl von Rueckstrichen - sonst ist sie selbst
     * maskiert.
     */
    private static final Pattern WORTFOLGE = Pattern.compile(
            "(?<!\\\\)(?:\\\\\\\\)*(\\\\u+00([2-6][0-9a-fA-F]|7[0-9a-eA-E]))");

    /** Ein Rueckstrich, zusammengesetzt - die Folgen woertlich loeste der Uebersetzer auf. */
    private static final String RUECK = "\\";

    /** Vor der Folge in jeder Meldung - aus ihr liest {@link #gemeldet} die Folge zurueck. */
    private static final String VOR_FOLGE = " als Unicode-Folge: ";

    /**
     * Benannte Ausnahmen: Dateiname, dann die Folge woertlich (Gross- und Kleinschreibung wie
     * dort) und wie oft sie dort steht. Ausgenommen nur im Kommentar und nur bei genau dieser
     * Zahl - eine weitere oder fehlende Folge macht die Ausnahme hinfaellig und meldet sie.
     *
     * <p>Blocktext: Javadoc der Bestaetigungszeile, die spitzen Klammern um x und z. Ein
     * Kommentar, in dem keine Tafel nach einem Wort sucht; die Datei ist nicht F-Code und
     * wird hier nicht geaendert (Pruefer 23).
     */
    static final Map<String, Map<String, Integer>> ERLAUBT = Map.of("Blocktext.java",
            Map.of(RUECK + "u003C", 2, RUECK + "u003E", 2));

    /** Jede Folge eines Textes als "Datei:Zeile Zeichen als Unicode-Folge: Folge". */
    static List<String> funde(String datei, String text) {
        List<String> gefunden = new ArrayList<>();
        Matcher folge = WORTFOLGE.matcher(text);
        while (folge.find()) {
            int zeile = 1 + Quellen.zaehle(text.substring(0, folge.start()), "\n");
            char zeichen = (char) Integer.parseInt(folge.group(2), 16);
            gefunden.add(datei + ":" + zeile + " '" + zeichen + "'" + VOR_FOLGE
                    + folge.group(1));
        }
        return gefunden;
    }

    /**
     * Die Funde ohne die benannten Ausnahmen aus {@link #ERLAUBT}. Eine Ausnahme greift nur,
     * wenn ihre Folge in der Datei genau so oft steht wie benannt und keinmal ausserhalb
     * eines Kommentars; sonst wird jeder ihrer Funde gemeldet, bei falscher Zahl dazu eine
     * Zeile, die die Ausnahme selbst nennt.
     */
    static List<String> gemeldet(String datei, String text) {
        List<String> alle = funde(datei, text);
        Map<String, Integer> erlaubt = ERLAUBT.getOrDefault(datei, Map.of());
        Map<String, Integer> gezaehlt = zaehleFolgen(alle);
        Map<String, Integer> imCode = zaehleFolgen(funde(datei, Quellen.ohneKommentare(text)));
        List<String> gemeldet = new ArrayList<>();
        for (String fund : alle) {
            String folge = fund.substring(fund.lastIndexOf(VOR_FOLGE) + VOR_FOLGE.length());
            Integer soll = erlaubt.get(folge);
            boolean ausgenommen = soll != null && soll.equals(gezaehlt.get(folge))
                    && !imCode.containsKey(folge);
            if (!ausgenommen) {
                gemeldet.add(fund);
            }
        }
        for (Map.Entry<String, Integer> ausnahme : erlaubt.entrySet()) {
            int ist = gezaehlt.getOrDefault(ausnahme.getKey(), 0);
            if (ist != ausnahme.getValue()) {
                gemeldet.add(datei + ": Ausnahme " + ausnahme.getKey() + " steht " + ist
                        + " statt " + ausnahme.getValue() + " mal da");
            }
        }
        return gemeldet;
    }

    private static Map<String, Integer> zaehleFolgen(List<String> funde) {
        Map<String, Integer> gezaehlt = new HashMap<>();
        for (String fund : funde) {
            gezaehlt.merge(fund.substring(fund.lastIndexOf(VOR_FOLGE) + VOR_FOLGE.length()),
                    1, Integer::sum);
        }
        return gezaehlt;
    }

    @Test
    @DisplayName("F24-1 kein druckbares ASCII-Zeichen als Unicode-Folge in den drei Modulen,"
            + " ausser der benannten Ausnahme")
    void keineWortfolge() {
        assertEquals(3, Quellen.alleModule().size(), "core, daten und paper werden gelesen");
        List<Path> dateien = Quellen.alleDateien();
        assertTrue(dateien.size() > 100, "zu wenige Dateien gefunden: " + dateien.size());
        List<String> gefunden = new ArrayList<>();
        Set<String> namen = new HashSet<>();
        for (Path datei : dateien) {
            String name = datei.getFileName().toString();
            namen.add(name);
            gefunden.addAll(gemeldet(name, Quellen.mitKommentaren(datei)));
        }
        for (String ausgenommen : ERLAUBT.keySet()) {
            assertTrue(namen.contains(ausgenommen),
                    "Die Ausnahme nennt eine Datei, die es nicht mehr gibt: " + ausgenommen);
        }
        assertEquals(List.of(), gefunden,
                "Diese Folge baut der Uebersetzer zum Zeichen, die Textsuchen auf Quellen sehen"
                        + " es nicht. Das Zeichen gerade hinschreiben.");
    }

    @Test
    @DisplayName("F24-2 Gestalten: druckbares ASCII zaehlt, Nachbarn und Maskierte nicht")
    void gestalten() {
        // Die Raender jedes Teilbereichs und die Satzzeichen, mit einem und mehreren u.
        for (String code : List.of("0020", "0021", "002e", "002f", "0030", "0035", "0039",
                "003a", "003c", "003e", "0040", "0041", "004a", "004f", "0050", "005a",
                "005b", "005f", "0060", "0061", "006b", "006f", "0070", "007a", "007b",
                "007d", "007e")) {
            assertEquals(1, funde("T", "x " + RUECK + "u" + code + " y").size(), code);
            assertEquals(1, funde("T", RUECK + "u" + code.toUpperCase()).size(), code);
            assertEquals(1, funde("T", RUECK + "uuu" + code).size(), code);
            // Drei Rueckstriche: ein maskiertes Paar, dann die Folge - sie zaehlt.
            assertEquals(1, funde("T", RUECK.repeat(3) + "u" + code).size(), code);
            // Zwei und vier Rueckstriche: das u steht hinter einem maskierten Rueckstrich.
            assertEquals(List.of(), funde("T", RUECK.repeat(2) + "u" + code), code);
            assertEquals(List.of(), funde("T", RUECK.repeat(4) + "u" + code), code);
            // Ohne Rueckstrich ist es Text.
            assertEquals(List.of(), funde("T", "u" + code), code);
        }
        // Die Nachbarn des Bereichs und Nicht-ASCII zaehlen nicht.
        for (String code : List.of("0000", "0002", "000a", "001f", "001F", "007f", "007F",
                "0080", "00a0", "00e4", "00a7", "00b7", "0120", "0130", "0441", "1041",
                "2020")) {
            assertEquals(List.of(), funde("T", RUECK + "u" + code), code);
        }

        // Datei, Zeile, Zeichen und die Folge selbst stehen in der Meldung.
        assertEquals(List.of("A.java:2 'a' als Unicode-Folge: " + RUECK + "u0061",
                        "A.java:3 'Z' als Unicode-Folge: " + RUECK + "uu005A",
                        "A.java:3 '7' als Unicode-Folge: " + RUECK + "u0037"),
                funde("A.java", "eins\nString s = \"Goldm" + RUECK + "u0061rk\";\n// "
                        + RUECK + "uu005A " + RUECK.repeat(3) + "u0037\n"));

        // Der Zustand, gegen den die Probe steht: Der Uebersetzer baut "3 Goldmark", die
        // Textsuche auf den Literalen findet das Wort nicht.
        String literal = "String s = \"3 Goldm" + RUECK + "u0061rk\";\n";
        List<String> texte = new ArrayList<>();
        for (var eintrag : Quellen.literale(Quellen.ohneKommentare(literal))) {
            texte.add(eintrag.getValue());
        }
        assertEquals(1, texte.size(), texte.toString());
        assertFalse(texte.get(0).contains("Goldmark"), texte.toString());
        assertEquals(1, funde("T", literal).size());
    }
}
