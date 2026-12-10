package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F23 [10.12.2026]: Unicode-Folgen, die eine Kommentar- oder Literalgrenze verschieben.
 *
 * <p>Der Uebersetzer loest jede Unicode-Folge (Rueckstrich, ein oder mehr u, vier
 * Hexziffern) auf, BEVOR er Kommentare, Literale und Code trennt - auch in Kommentaren.
 * {@link Quellen} liest den Text, wie er dasteht. Fuer fuenf Zeichen ist das nicht
 * dasselbe: Ein Zeilenende (000a, 000d) beendet einen Zeilenkommentar; ein Stern oder
 * Schraegstrich (002a, 002f) beendet oder eroeffnet einen Kommentar; ein Rueckstrich (005c)
 * maskiert das Anfuehrungszeichen oder den Rueckstrich dahinter. In jedem Fall liest der
 * Abtaster Code als Kommentar oder umgekehrt, und jede Tafel auf ihm (das Geldwort in
 * {@link BahnF21Test}, die Sendestellen, die Schluessel) sieht still etwas anderes, als
 * der Uebersetzer baut.
 *
 * <p>Gelesen wird der Text MIT Kommentaren, denn dort liegt die Gefahr. Gezaehlt wird jede
 * Folge fuer diese fuenf Zeichen, gleich was dahinter steht: Wo sie keine Grenze
 * verschiebt, ist sie nur die umstaendliche Schreibweise eines Zeichens, das sich gerade
 * hinschreiben laesst. Das Anfuehrungszeichen als Folge (0022, 0027) haelt
 * {@link BahnF22Test} F22-1. Gemessen am 10.12.2026: 14 Unicode-Folgen in den drei Modulen
 * (Umlaute, Paragraph, Mittelpunkt, Loeschzeichen, spitze Klammern), keine davon fuer
 * eines der fuenf Zeichen.
 */
@DisplayName("Bahn F23: keine Unicode-Folge verschiebt eine Kommentar- oder Literalgrenze")
class BahnF23Test {

    /**
     * Die Folge fuer eines der fuenf Zeichen, gross oder klein geschrieben, mit beliebig
     * vielen u. Sie zaehlt nur hinter einer geraden Zahl von Rueckstrichen - sonst ist sie
     * selbst maskiert und fuer den Uebersetzer gewoehnlicher Text.
     */
    private static final Pattern GRENZFOLGE = Pattern.compile(
            "(?<!\\\\)(?:\\\\\\\\)*(\\\\u+00(0[aAdD]|2[aAfF]|5[cC]))");

    /** Was jede der fuenf Folgen dem Uebersetzer bedeutet, nach den zwei letzten Ziffern. */
    private static final Map<String, String> ZEICHEN = Map.of(
            "0a", "Zeilenende", "0d", "Zeilenende", "2a", "Stern", "2f", "Schraegstrich",
            "5c", "Rueckstrich");

    /** Ein Rueckstrich, zusammengesetzt - die Folgen woertlich loeste der Uebersetzer auf. */
    private static final String RUECK = "\\";

    /** Jede Grenzfolge eines Textes als "Datei:Zeile Zeichen als Unicode-Folge: Folge". */
    static List<String> funde(String datei, String text) {
        List<String> gefunden = new ArrayList<>();
        Matcher folge = GRENZFOLGE.matcher(text);
        while (folge.find()) {
            int zeile = 1 + Quellen.zaehle(text.substring(0, folge.start()), "\n");
            String zeichen = ZEICHEN.get(folge.group(2).toLowerCase());
            gefunden.add(datei + ":" + zeile + " " + zeichen + " als Unicode-Folge: "
                    + folge.group(1));
        }
        return gefunden;
    }

    @Test
    @DisplayName("F23-1 keine Unicode-Folge fuer Zeilenende, Stern, Schraegstrich oder Rueckstrich")
    void keineGrenzfolge() {
        assertEquals(3, Quellen.alleModule().size(), "core, daten und paper werden gelesen");
        List<Path> dateien = Quellen.alleDateien();
        assertTrue(dateien.size() > 100, "zu wenige Dateien gefunden: " + dateien.size());
        List<String> gefunden = new ArrayList<>();
        for (Path datei : dateien) {
            gefunden.addAll(funde(datei.getFileName().toString(),
                    Quellen.mitKommentaren(datei)));
        }
        assertEquals(List.of(), gefunden,
                "Diese Folge loest der Uebersetzer auf, bevor er Kommentare und Literale"
                        + " trennt; der Abtaster in Quellen sieht sie nicht, und jede Tafel"
                        + " auf ihm liest ab hier still falsch. Das Zeichen gerade"
                        + " hinschreiben (ein Rueckstrich als Fluchtfolge mit zwei).");
    }

    @Test
    @DisplayName("F23-2 Gestalten: jede der fuenf Folgen zaehlt, maskiert oder benachbart nicht")
    void gestalten() {
        // Jedes der fuenf Zeichen, klein und gross, mit einem und mit mehreren u.
        for (String code : List.of("000a", "000d", "002a", "002f", "005c")) {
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
        // Die Nachbarn und die harmlosen Folgen von heute zaehlen nicht.
        for (String code : List.of("000b", "000c", "002b", "002e", "005b", "005d", "0022",
                "00e4", "00a7", "00b7", "007f", "003C", "010a", "200a")) {
            assertEquals(List.of(), funde("T", RUECK + "u" + code), code);
        }

        // Datei, Zeile, Zeichen und die Folge selbst stehen in der Meldung.
        assertEquals(List.of("A.java:2 Zeilenende als Unicode-Folge: " + RUECK + "u000A",
                        "A.java:3 Stern als Unicode-Folge: " + RUECK + "uu002a",
                        "A.java:3 Rueckstrich als Unicode-Folge: " + RUECK + "u005c"),
                funde("A.java", "eins\n// a " + RUECK + "u000A b\n/* "
                        + RUECK + "uu002a/ " + RUECK.repeat(3) + "u005c\"\n"));

        // Der Zustand, gegen den die Probe steht: Der Uebersetzer liest hinter dem
        // Zeilenende als Folge eine Zeichenkette, der Abtaster einen Kommentar und kein
        // Literal. Ebenso beim Kommentarende als Folge.
        String zeilenende = "// a" + RUECK + "u000a String s = \"3 Goldmark\";\n";
        assertEquals(List.of(), Quellen.literale(Quellen.ohneKommentare(zeilenende)));
        assertEquals(1, funde("T", zeilenende).size());
        String kommentarende = "/* a " + RUECK + "u002a/ String s = \"3 Goldmark\"; */\n";
        assertEquals(List.of(), Quellen.literale(Quellen.ohneKommentare(kommentarende)));
        assertEquals(1, funde("T", kommentarende).size());
    }
}
