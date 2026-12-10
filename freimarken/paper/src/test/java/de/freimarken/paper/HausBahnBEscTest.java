package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Esc im Gast-Dialog [10.12.2026, B24 Block 2]: Die Dialog-API hat keinen Rueckruf beim
 * Schliessen; der Gast-Dialog sperrt Esc darum, und nur [Abbrechen] fuehrt hinaus - zurueck
 * zur Gaeste-Seite. Ohne Server nicht zu zeigen, darum Quelltext und Signaturen.
 */
class HausBahnBEscTest {

    @Test
    @DisplayName("31tm - Dialogeingabe: die alte frage erlaubt Esc wie bisher, die Ueberladung"
            + " traegt escErlaubt bis ins Fenster und ins Nachfragen; genau zwei frage")
    void weiche() throws Exception {
        List<String> formen = new ArrayList<>();
        for (Method m : Dialogeingabe.class.getDeclaredMethods()) {
            if (m.getName().equals("frage")) {
                formen.add(m.getParameterCount() + ":" + m.getParameterTypes()[
                        m.getParameterCount() - 1].getSimpleName());
            }
        }
        formen.sort(null);
        assertEquals(List.of("5:Consumer", "6:boolean"), formen);
        String d = quelle("Dialogeingabe.java");
        assertEquals(1, Quellen.zaehle(d, "frage(wer, eingabe, hinweis, weiter, zurueck, true);"),
                "die alte Fassung: Esc wie bisher");
        assertEquals(1, Quellen.zaehle(d, ".canCloseWithEscape(escErlaubt).build())"));
        assertEquals(0, Quellen.zaehle(d, ".canCloseWithEscape(true)"));
        assertEquals(1, Quellen.zaehle(d, "antwort.getText(FELD), weiter, zurueck,"
                + " escErlaubt)), einmal));"), "Antwort -> beantworte");
        assertEquals(1, Quellen.zaehle(d, "weiter, zurueck, escErlaubt);"), "falsche Zeichen");
        assertEquals(1, Quellen.zaehle(d, "weiter, zurueck,\n                    escErlaubt);"),
                "zu lang");
        assertEquals(0, Quellen.zaehle(d, "Schliessen mit Esc ist Abbrechen ohne Rueckweg"),
                "Klassen-Javadoc nachgezogen");
    }

    @Test
    @DisplayName("31tn - Hausseiten: NUR der Gast-Dialog sperrt Esc; [Abbrechen] fuehrt zur"
            + " Gaeste-Seite; Namensschild und alle anderen Aufrufer bleiben bei der alten frage")
    void gastDialog() {
        String s = quelle("Hausseiten.java");
        int a = s.indexOf("private Menuetafel einladen(");
        String einladen = s.substring(a, s.indexOf("void nachGastFenster(", a));
        assertTrue(einladen.contains("p -> oeffner.oeffne(p, figur, GAESTE + h.schluessel()),"
                + " false);"), einladen);
        assertEquals(1, Quellen.zaehle(s, "h.schluessel()), false);"));
        assertEquals(1, Quellen.zaehle(s, "p -> oeffner.oeffne(p, figur, HAUS + h.schluessel()));"),
                "Namensschild unveraendert");
        // Kein anderer Ort reicht escErlaubt herein: ausserhalb von Dialogeingabe und dem
        // Gast-Dialog endet kein frage-Aufruf mit einem Wahrheitswert. Aufrufe mit einem
        // Lambda-Block bleiben aussen vor (ihr erstes Semikolon steht IM Block - ein Satz
        // dort waere ein Zufallstreffer); fuer sie haelt die Signatur-Tafel 31tm.
        int gefunden = 0;
        for (Path datei : Quellen.alleDateien()) {
            String name = datei.getFileName().toString();
            if (name.equals("Dialogeingabe.java") || !name.endsWith(".java")) {
                continue;
            }
            String t = Quellen.text(datei);
            int i = t.indexOf(".frage(wer, ");
            while (i >= 0) {
                int ende = t.indexOf(";\n", i);
                String aufruf = t.substring(i, ende);
                if (!aufruf.contains("{")
                        && (aufruf.endsWith(", false)") || aufruf.endsWith(", true)"))) {
                    gefunden++;
                    assertEquals("Hausseiten.java", name, aufruf);
                }
                i = t.indexOf(".frage(wer, ", ende);
            }
        }
        assertEquals(1, gefunden);
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new IllegalStateException(name);
    }
}
