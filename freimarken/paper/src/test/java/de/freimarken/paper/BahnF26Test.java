package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F26 [10.12.2026]: Der Riegel von {@link BahnF24Test} sieht auch ASCII-Satzzeichen als
 * Unicode-Folge, mit einer benannten Ausnahme statt einer Luecke im Bereich.
 *
 * <p>Gemessener Anlass (Pruefer 23): Der Bereich hielt nur Ziffern und Buchstaben. Ein Punkt
 * oder Doppelpunkt als Folge in einem Sendeschluessel lief an den Quelltext-Tafeln vorbei.
 * Die Proben geben die Gestalten als Text herein; die Folgen sind aus einem einzelnen
 * Rueckstrich zusammengesetzt, damit der Uebersetzer sie hier nicht selbst aufloest.
 */
@DisplayName("Bahn F26: auch ASCII-Satzzeichen nicht als Unicode-Folge")
class BahnF26Test {

    /** Ein Rueckstrich, zusammengesetzt. */
    private static final String R = "\\";

    /** Die Javadoc-Gestalt aus Blocktext: eine Befehlszeile mit vier spitzen Klammern. */
    private static final String JAVADOC = "    /**\n     * bei {@code /freimarken parzelle"
            + " aufgeben bestaetigen " + R + "u003Cx" + R + "u003E " + R + "u003Cz" + R
            + "u003E}.\n     */\n    String zeile() {\n        return \"\";\n    }\n";

    @Test
    @DisplayName("F26-1 Satzzeichen-Folge gemeldet, Blocktext-Javadoc nicht, Umlaut nicht,"
            + " echter Lauf gruen")
    void satzzeichenFolge() {
        // Eingespritzt: Punkt im Sendeschluessel, Doppelpunkt und Klammer in einem Literal.
        String eingespritzt = "class X {\n    void s() {\n        senden(\"bank" + R
                + "u002Eklage\", 1);\n        String t = \"a" + R + "u003Ab" + R
                + "u0028c\";\n    }\n}\n";
        assertEquals(List.of("X.java:3 '.' als Unicode-Folge: " + R + "u002E",
                        "X.java:4 ':' als Unicode-Folge: " + R + "u003A",
                        "X.java:4 '(' als Unicode-Folge: " + R + "u0028"),
                BahnF24Test.gemeldet("X.java", eingespritzt));

        // Die Javadoc-Gestalt in Blocktext ist die benannte Ausnahme.
        assertEquals(List.of(), BahnF24Test.gemeldet("Blocktext.java", JAVADOC));
        // Dieselbe Gestalt in jeder anderen Datei: keine Luecke im Bereich.
        assertEquals(List.of("Andere.java:2 '<' als Unicode-Folge: " + R + "u003C",
                        "Andere.java:2 '>' als Unicode-Folge: " + R + "u003E",
                        "Andere.java:2 '<' als Unicode-Folge: " + R + "u003C",
                        "Andere.java:2 '>' als Unicode-Folge: " + R + "u003E"),
                BahnF24Test.gemeldet("Andere.java", JAVADOC));
        // In Blocktext gilt die Ausnahme nur fuer die zwei benannten Folgen.
        assertEquals(List.of("Blocktext.java:7 ':' als Unicode-Folge: " + R + "u003A"),
                BahnF24Test.gemeldet("Blocktext.java", JAVADOC + "// a" + R + "u003Ab\n"));
        // Eine dritte spitze Klammer: Die Zahl stimmt nicht mehr, alle drei und die
        // Ausnahme selbst werden gemeldet.
        List<String> dritte = BahnF24Test.gemeldet("Blocktext.java",
                JAVADOC + "// " + R + "u003C\n");
        assertEquals(4, dritte.size(), dritte.toString());
        assertTrue(dritte.contains("Blocktext.java: Ausnahme " + R + "u003C steht 3 statt 2"
                + " mal da"), dritte.toString());
        // Klein geschrieben ist es eine andere Folge, nicht die benannte.
        List<String> klein = BahnF24Test.gemeldet("Blocktext.java",
                JAVADOC.replace("u003C", "u003c"));
        assertEquals(3, klein.size(), klein.toString());
        assertTrue(klein.contains("Blocktext.java: Ausnahme " + R + "u003C steht 0 statt 2"
                + " mal da"), klein.toString());
        // Dieselben vier Folgen im Code statt im Kommentar: keine Ausnahme.
        List<String> imCode = BahnF24Test.gemeldet("Blocktext.java", "class B {\n"
                + "    String s = \"" + R + "u003Cx" + R + "u003E " + R + "u003Cz" + R
                + "u003E\";\n}\n");
        assertEquals(4, imCode.size(), imCode.toString());

        // Umlaute und Nicht-ASCII bleiben erlaubt.
        assertEquals(List.of(), BahnF24Test.gemeldet("X.java", "String s = \"Gr" + R
                + "u00fcn " + R + "u00e4 " + R + "u00a7 " + R + "u00b7 " + R + "u007f\";\n"));

        // Echter Lauf ueber die Kopie: nur die vier benannten Folgen, nichts gemeldet.
        int ausgenommen = 0;
        List<String> gemeldet = new ArrayList<>();
        for (Path datei : Quellen.alleDateien()) {
            String name = datei.getFileName().toString();
            String text = Quellen.mitKommentaren(datei);
            if (BahnF24Test.ERLAUBT.containsKey(name)) {
                ausgenommen += BahnF24Test.funde(name, text).size();
            }
            gemeldet.addAll(BahnF24Test.gemeldet(name, text));
        }
        assertEquals(List.of(), gemeldet);
        assertEquals(4, ausgenommen, "Blocktext traegt heute vier ausgenommene Folgen");
    }
}
