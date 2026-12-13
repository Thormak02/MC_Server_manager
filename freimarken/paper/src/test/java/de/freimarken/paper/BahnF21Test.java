package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F21 [09.12.2026]: Die Schwester von {@code VorlageTest} 10e fuer die zweite Waehrung.
 *
 * <p>10e sucht nur das Wort der ersten Waehrung und ist fuer die zweite blind: Ein Satz, der
 * einem Spieler "12 Gold..." mit fest eingebautem Wort schickt, statt es aus
 * {@code waehrung.goldmark} der Sprachdatei zu holen, fiel bisher keiner Tafel auf. Diese Tafel
 * haelt den getroffenen TEXT je Datei fest, nicht eine Zahl, und haelt beide Richtungen: ein
 * neuer Treffer ist rot, ein verschwundener auch (dann ist die erlaubte Zeile zu streichen).
 *
 * <p>Gelesen werden seit Bahn F22 alle drei Module ({@link Quellen#alleDateien}: core, daten,
 * paper, nur der Programmbaum) ohne Kommentare ({@link Quellen#text}). Anders als 10e geht
 * die Suche Literal fuer Literal ({@link Quellen#literale}, derselbe Abtaster, der die
 * Kommentare trennt, mit Fluchtfolgen, Textbloecken und Zeichenliteralen): Ein Muster, das
 * an irgendeinem Anfuehrungszeichen beginnen darf, koennte sonst den CODE zwischen zwei
 * Literalen fuer ein Literal halten. Dass der Abtaster nirgends verrutscht, haelt
 * {@code BahnF22Test}. Zeichenliterale zaehlen nicht, in ihnen steht kein Wort. Der
 * Dateiname allein ist eindeutig: Kein Name steht in zwei Modulen.
 */
@DisplayName("Bahn F21: das Wort der zweiten Waehrung steht nur, wo kein Spieler es liest")
class BahnF21Test {

    /**
     * Das Wort selbst, mit Wortgrenzen: {@code markJeGold...} oder ein zusammengesetztes
     * Wort wie der Stand eines Kontos trifft es nicht, die Einzahl im Satz schon.
     */
    private static final Pattern WORT = Pattern.compile("\\bGoldmark\\b");

    /**
     * Die erlaubten Stellen, woertlich (der Vergleich ist sortiert, die Reihenfolge frei;
     * paper alphabetisch, core als eigener Block): Datei, Pfeil, getroffenes Literal.
     * Jede geht an den Betreiber oder in die Konsole (Protokoll, Klage eines Lesers,
     * Rechenprobe) - was ein SPIELER liest, kommt aus der Sprachdatei. Zeilen mit dem
     * Vermerk SPIELER sind Funde, die ihre Besitzer-Bahn umbaut; danach fallen sie hier
     * weg, und die Richtung "verschwunden" verlangt das Streichen.
     */
    private static final List<String> ERLAUBT = List.of(
            // FreimarkenPlugin: der Helfer der Betreiber-Buchung von Hand (Antwort an den
            // Betreiber und Protokoll), die Startzeile der Goldkasse, die Warnung "Wappenrolle
            // ohne Datenbank".
            // Drachenliste [E40, Merge 40]: Einheit der Klage und Startbericht - an den Betreiber.
            "Drachenliste.java -> \" Goldmark, \"",
            "Drachenliste.java -> \"Goldmark\"",
            "FreimarkenPlugin.java -> \" Goldmark\"",
            "FreimarkenPlugin.java -> \" Speicher - nach einem Neustart sind sie weg, die"
                    + " bezahlten Goldmark\"",
            "FreimarkenPlugin.java -> \"Goldmark: eigene Kasse, Startguthaben 0 - \"",
            // Klage des Lotterielesers ueber eine gestrichene Goldmark-Zeile (Konsole).
            "Lotterieliste.java -> \" gibt es nicht mehr [entschieden 11.12.2026: Goldmark kommt aus\"",
            "Lotterieliste.java -> \" ist goldmark - Goldmark-Gewinne\"",
            // Muenzhaus: Rechenprobe, Preis in beiden Waehrungen (nur Rechenproben von Muenzhaus
            // und Kosmetik), Klagen des Lesers - alles Konsole.
            "Muenzliste.java -> \" Achtung, nicht in Mark: Die Goldmark ist die grobe Einheit,"
                    + " der\"",
            "Muenzliste.java -> \" Goldmark (\"",
            "Muenzliste.java -> \" Goldmark bleiben zu sehen.\"",
            "Muenzliste.java -> \" Mark je Goldmark.\"",
            "Muenzliste.java -> \" Mark je Goldmark.\"",
            "Muenzliste.java -> \" Posten ohne Gegenstaende waere Goldmark fuer nichts. Dieser\"",
            "Muenzliste.java -> \" ist leer - ein Posten ohne Gegenstaende waere Goldmark\"",
            "Muenzliste.java -> \". Kontostand und Verlauf der Goldmark bleiben zu sehen.\"",
            // Protokollzeile einer gestoerten oder ungewissen Kosmetik-Zahlung.
            "ParzellenBefehle.java -> \" Goldmark\"",
            // Protokollzeile eines ungewissen Schildwappens (der Spieler liest den UNGEWISS-Satz).
            "SchmiedBefehle.java -> \" Goldmark\"",
            // Rechenprobe des Schmieds (Konsole).
            "Schmiedeliste.java -> \", in Goldmark \"",
            // Meldung eines Verdrahtungsfehlers beim Start und Protokollzeile eines ungewissen
            // Stadtwappens.
            "Stadtmenue.java -> \" Goldmark\"",
            "Stadtmenue.java -> \" Goldmark, WAPPEN) - das\"",
            // Rechenprobe der Wappenrolle (Konsole).
            "Wappenliste.java -> \" Goldmark, Aendern \"",
            "Wappenliste.java -> \" Goldmark.\"",
            // Wechselstube: Rechenprobe und Klagen des Lesers (Konsole).
            "Wechselliste.java -> \" Goldmark am Tag (\"",
            "Wechselliste.java -> \" Mark je Goldmark, beliebig oft wiederholbar. Der Rueckweg"
                    + " darf\"",
            "Wechselliste.java -> \" Mark je Goldmark; eine 0 waere ein\"",
            "Wechselliste.java -> \"). Goldmark laesst sich kaufen und nicht zurueckwechseln.\"",
            "Wechselliste.java -> \": der RUECKWEG IST ZU. Goldmark laesst sich kaufen und"
                    + " nicht mehr\"",
            // core (Bahn F22): alles Wuerfe der Riegel in Konstruktoren und Lesern - die
            // Meldung geht in die Konsole, kein Spieler liest sie (je Stelle verfolgt).
            // Freischaltbeleg: Betrag einer Freischaltung, nur Konsole/Manager, ab 1 im
            // Befehlsbaum.
            "Freischaltbeleg.java -> \" Goldmark ist keine\"",
            // [Q45] Klagen des Gegnerlesers - Konsole beim Start und Neuladen.
            "Gegnerleser.java -> \": Goldmark gibt es bei Gegnern nie - der\"",
            "Gegnerleser.java -> \": Goldmark gibt es bei Gegnern nie -\"",
            // Goldkasse: Startpruefung der Kasse beim Hochfahren (Startmeldung).
            "Goldkasse.java -> \" Goldmark bei ihm ankommt - und zwar lautlos.\"",
            "Goldkasse.java -> \" Goldmark. Sonst\"",
            // Kosmetikposten, Muenzwerte, Wappenwerte, Wechselwerte: Werte aus der config;
            // die Leser (Kosmetik-, Muenz-, Wappen-, Wechselliste) schreiben die Klage in
            // die Konsole.
            "Kosmetikposten.java -> \" Goldmark.\"",
            "Muenzwerte.java -> \" Goldmark.\"",
            "Muenzwerte.java -> \"\\\" liefert nichts - das waere Goldmark fuer nichts.\"",
            "Wappenwerte.java -> \" Goldmark liegen, nicht \"",
            "Wechselwerte.java -> \" Mark je Goldmark und liegt nicht zwischen 1 und \"",
            "Wechselwerte.java -> \" Mark je Goldmark und liegt nicht zwischen 1 und \"",
            "Wechselwerte.java -> \" Mark je Goldmark, beliebig oft wiederholbar. Der Rueckweg"
                    + " darf\"",
            "Wechselwerte.java -> \". Eine 0 hiesse: Goldmark fuer nichts.\"",
            // Wechselwerte: Anzahl eines Tauschs; /mark tauschen begrenzt sie im Befehlsbaum
            // auf 1 bis HOECHSTE_ANZAHL, der Wurf ist ein Programmfehler und kein Satz.
            "Wechselwerte.java -> \" Goldmark ist keiner - erlaubt ist 1 bis \"",
            // BAHN-F: neue Eintraege direkt UEBER dieser Zeile
            "Wechselliste.java -> \"Wechselstube: 1 Goldmark kostet \"");

    /** Alle Treffer im Programm, je Literal eine Zeile "Datei -> Literal". */
    private static List<String> treffer() {
        List<String> gefunden = new ArrayList<>();
        for (Path datei : Quellen.alleDateien()) {
            for (Map.Entry<Integer, String> literal : Quellen.literale(Quellen.text(datei))) {
                String inhalt = literal.getValue();
                if (inhalt.charAt(0) != '\'' && WORT.matcher(inhalt).find()) {
                    gefunden.add(datei.getFileName() + " -> " + inhalt);
                }
            }
        }
        return gefunden;
    }

    /**
     * Der Unterschied zwischen Erlaubnis und Fund, in beiden Richtungen und mit
     * Vielfachheit: "neu: ..." fuer einen Treffer ohne Erlaubnis, "verschwunden: ..." fuer
     * eine Erlaubnis ohne Treffer. Leer heisst gleich.
     */
    static List<String> abweichung(List<String> erlaubt, List<String> gefunden) {
        List<String> offen = new ArrayList<>(erlaubt);
        List<String> aus = new ArrayList<>();
        for (String g : gefunden) {
            if (!offen.remove(g)) {
                aus.add("neu: " + g);
            }
        }
        for (String rest : offen) {
            aus.add("verschwunden: " + rest);
        }
        return aus;
    }

    /** Ein Fund als Java-Zeile fuer die Liste, damit niemand ihn abschreiben muss. */
    private static String alsZeile(String fund) {
        return "            \"" + fund.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n") + "\",";
    }

    @Test
    @DisplayName("F21-1 Tafel: jeder Treffer woertlich erlaubt, keiner zu viel, keiner fehlt")
    void tafelGoldwort() {
        List<String> gefunden = treffer();
        List<String> unterschied = abweichung(ERLAUBT, gefunden);
        StringBuilder alle = new StringBuilder();
        gefunden.stream().sorted().forEach(f -> alle.append('\n').append(alsZeile(f)));
        assertEquals(List.of(), unterschied,
                "Das Wort der zweiten Waehrung steht in der Sprachdatei, und ueberall dort, wo"
                        + " ein SPIELER es liest, kommt es von da. Ein neuer Treffer heisst: ein"
                        + " Satz sagt sein Geldwort wieder selbst. Erst lesen, wer ihn liest -"
                        + " nur Betreiber/Konsole darf in die Liste. Heute gefunden:" + alle);
        // Unabhaengig vom Helfer: dieselbe Zusage als Vergleich zweier sortierter Listen.
        assertEquals(ERLAUBT.stream().sorted().toList(), gefunden.stream().sorted().toList());
    }

    @Test
    @DisplayName("F21-2 Richtung verschwunden: fehlt ein Treffer, ist die Tafel rot")
    void verschwundenIstRot() {
        List<String> gefunden = treffer();
        assertFalse(gefunden.isEmpty(), "ohne Treffer prueft diese Probe nichts");
        // Ein Treffer faellt weg (die Stelle wurde umgebaut), die Erlaubnis steht noch.
        List<String> weniger = new ArrayList<>(gefunden);
        String weg = weniger.remove(0);
        assertEquals(List.of("verschwunden: " + weg), abweichung(gefunden, weniger));
        // Und die Gegenrichtung mit derselben Zeile: doppelt gefunden, einmal erlaubt.
        List<String> mehr = new ArrayList<>(gefunden);
        mehr.add(weg);
        assertEquals(List.of("neu: " + weg), abweichung(gefunden, mehr));
        // Das Muster trifft das Wort im Literal, nicht ein zusammengesetztes Wort und
        // nicht den Code zwischen zwei Literalen.
        assertTrue(WORT.matcher("\" 3 Goldmark.\"").find());
        assertFalse(WORT.matcher("\"Goldmarkstand\"").find());
        List<Map.Entry<Integer, String>> zwischen = Quellen.literale("\"a\" + Goldmark.x + \"b\"");
        assertEquals(List.of(Map.entry(1, "\"a\""), Map.entry(1, "\"b\"")), zwischen);
    }
}
