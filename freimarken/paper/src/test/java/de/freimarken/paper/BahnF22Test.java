package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
 * Bahn F22 [09.12.2026]: Der Riegel gegen stilles Verrutschen der Literal-Suche aus F21.
 *
 * <p>F21 las Literale mit einem Muster von Anfuehrungszeichen zu Anfuehrungszeichen, eine
 * Zeile lang. Zwei Gestalten bringen ein solches Muster aus dem Takt, ohne dass eine Probe
 * rot wird: der Textblock (drei Anfuehrungszeichen, ueber mehrere Zeilen) und das
 * Zeichenliteral, das selbst ein Anfuehrungszeichen ist. Ab dort paart das Muster falsch -
 * Code gilt als Literal, ein Literal als Code. Im paper-Modul stand keine der beiden; ueber
 * alle drei Module gemessen stehen 103 Textbloecke (das Schema in daten) und ein solches
 * Zeichenliteral (core). Darum liest F21 jetzt ueber {@link Quellen#literale}, den Abtaster,
 * der auch die Kommentare trennt, und diese Probe haelt, dass er nirgends verrutscht.
 */
@DisplayName("Bahn F22: die Literal-Suche verrutscht in keiner Datei der drei Module")
class BahnF22Test {

    /** Drei Anfuehrungszeichen, zusammengesetzt - woertlich stuenden sie hier selbst. */
    private static final String DREI = "\"\"\"";

    /** Die Suche aus F21 vor dieser Bahn, nur noch als Gegenbeispiel. */
    private static final Pattern ALTE_SUCHE = Pattern.compile("\"(?:[^\"\\\\\\n]|\\\\.)*\"");

    /** Ein Zeichenliteral: ein Zeichen, eine Fluchtfolge, oktal oder als Unicode-Folge. */
    private static final Pattern ZEICHEN = Pattern.compile(
            "'(?:[^'\\\\\\n]|\\\\u+[0-9a-fA-F]{4}|\\\\[0-7]{1,3}|\\\\.)'");

    private static final Pattern WORT = Pattern.compile("\\bGoldmark\\b");

    /**
     * Ein Anfuehrungszeichen als Unicode-Folge (Rueckstrich, u, 0022 oder 0027): Der
     * Uebersetzer macht daraus einen Literalrand, bevor er liest, der Abtaster sieht ihn
     * nicht. Eine Folge zaehlt nur hinter einer geraden Zahl von Rueckstrichen - sonst ist
     * sie selbst maskiert und bleibt Text.
     */
    private static final Pattern UNICODE_RAND = Pattern.compile(
            "(?<!\\\\)(?:\\\\\\\\)*\\\\u+00(?:22|27)");

    /**
     * Warum ein Literal verrutscht aussieht, oder {@code null}, wenn es stimmt: Jedes
     * schliesst mit seinem eigenen Rand, eine Zeichenkette bleibt in ihrer Zeile (Java
     * erlaubt dort keinen Umbruch), ein Zeichenliteral traegt genau ein Zeichen.
     */
    static String verrutscht(String literal) {
        if (literal.startsWith(DREI)) {
            boolean zu = literal.length() >= 2 * DREI.length() && literal.endsWith(DREI)
                    && literal.indexOf('\n') > 0;
            return zu ? null : "Textblock schliesst nicht";
        }
        char rand = literal.charAt(0);
        if (literal.length() < 2 || literal.charAt(literal.length() - 1) != rand) {
            return "Literal schliesst nicht";
        }
        if (literal.indexOf('\n') >= 0) {
            return "Zeichenkette ueber das Zeilenende";
        }
        if (rand == '\'' && !ZEICHEN.matcher(literal).matches()) {
            return "Zeichenliteral mit mehr als einem Zeichen";
        }
        return null;
    }

    @Test
    @DisplayName("F22-1 kein Literal verrutscht: jedes schliesst, keine Zeichenkette ueber Zeilen")
    void keinLiteralVerrutscht() {
        assertEquals(3, Quellen.alleModule().size(), "core, daten und paper werden gelesen");
        List<String> verrutscht = new ArrayList<>();
        int gelesen = 0;
        for (Path datei : Quellen.alleDateien()) {
            String text = Quellen.text(datei);
            for (Map.Entry<Integer, String> literal : Quellen.literale(text)) {
                gelesen++;
                String grund = verrutscht(literal.getValue());
                if (grund != null) {
                    verrutscht.add(datei.getFileName() + ":" + literal.getKey() + " " + grund);
                }
            }
            Matcher folge = UNICODE_RAND.matcher(text);
            while (folge.find()) {
                int zeile = 1 + Quellen.zaehle(text.substring(0, folge.start()), "\n");
                verrutscht.add(datei.getFileName() + ":" + zeile
                        + " Anfuehrungszeichen als Unicode-Folge");
            }
        }
        assertTrue(gelesen > 0, "ohne Literale prueft diese Probe nichts");
        assertEquals(List.of(), verrutscht,
                "Literal-Suche erweitern: Hier liest der Abtaster eine Gestalt nicht, die die"
                        + " Tafel des Geldworts (BahnF21Test) braucht - ab dieser Stelle paart"
                        + " er still falsch.");
    }

    @Test
    @DisplayName("F22-2 Textblock und Zeichenliteral: der Abtaster liest sie, die alte Suche nicht")
    void gestalten() {
        // Ein Textblock mit dem Wort: der Abtaster liest ihn als EIN Literal, das alte Muster
        // findet das Wort in keinem seiner Stuecke.
        String block = "String s = " + DREI + "\n    3 Goldmark\n    " + DREI + ";\n";
        List<Map.Entry<Integer, String>> gelesen = Quellen.literale(block);
        assertEquals(1, gelesen.size(), gelesen.toString());
        assertTrue(WORT.matcher(gelesen.get(0).getValue()).find());
        assertNull(verrutscht(gelesen.get(0).getValue()));
        assertFalse(alteSucheFindet(block), "sonst haelt diese Probe nichts fest");

        // Ein Zeichenliteral, das ein Anfuehrungszeichen ist, vor einer Zeichenkette mit dem
        // Wort in derselben Zeile: zwei Literale, beide in Zeile 2. Das alte Muster paart das
        // Zeichen mit dem Anfang der Zeichenkette und verliert sie.
        String zeichen = "\nchar c = '\"'; String s = \"x Goldmark\";\n";
        assertEquals(List.of(Map.entry(2, "'\"'"), Map.entry(2, "\"x Goldmark\"")),
                Quellen.literale(zeichen));
        assertFalse(alteSucheFindet(zeichen), "sonst haelt diese Probe nichts fest");

        // Die Gruende einzeln: offen, ueber das Zeilenende, zu langes Zeichen; und gute
        // Zeichenliterale bleiben gut.
        assertNotNull(verrutscht("\"offen"));
        assertNotNull(verrutscht(DREI + "\nnie zu"));
        assertNotNull(verrutscht("\"a\nb\""));
        assertNotNull(verrutscht("'ab'"));
        assertNull(verrutscht("'\"'"));
        assertNull(verrutscht("'\\''"));
        assertNull(verrutscht("'\\u00e4'"));

        // Die Unicode-Folge fuer ein Anfuehrungszeichen: ungerade maskiert ist sie ein Rand,
        // hinter einem maskierten Rueckstrich bleibt sie Text.
        String rueck = "\\";
        assertTrue(UNICODE_RAND.matcher("s = " + rueck + "u0022a" + rueck + "u0022;").find());
        assertTrue(UNICODE_RAND.matcher("c = '" + rueck + "uu0027';").find());
        assertFalse(UNICODE_RAND.matcher("\"" + rueck + rueck + "u0022\"").find());
        assertFalse(UNICODE_RAND.matcher("\"" + rueck + "u00e4\"").find());
    }

    private static boolean alteSucheFindet(String quelle) {
        Matcher literal = ALTE_SUCHE.matcher(quelle);
        while (literal.find()) {
            if (WORT.matcher(literal.group()).find()) {
                return true;
            }
        }
        return false;
    }
}
