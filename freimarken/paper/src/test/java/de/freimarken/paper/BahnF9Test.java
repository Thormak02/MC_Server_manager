package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reste [09.12.2026, Bahn F9]: Waechter fuer die Einstellpfade der paper-Leser - auch die
 * paketprivaten, die Tafel 31cw (nur public, nur Wirtschaftsstand) nicht sieht.
 */
@DisplayName("Bahn F9: jeder Einstellpfad der paper-Leser hat eine Neuladezeile")
class BahnF9Test {

    /**
     * Die Pfade der paper-Leser, die in KEINER Neuladezeile stehen - mit dem Grund je Gruppe.
     * Eine Neuladezeile ist eine Zeile der Antwort auf das Neuladen: heute nur die Methoden
     * {@code neuladezeilen} der Leser, deren Zeilen das Plugin in die Antwort nimmt. Ein
     * Protokolleintrag allein zaehlt NICHT - die Antwort sagt dann "nichts geaendert".
     *
     * <p>Wie 31cw in BEIDE Richtungen: Ein neuer Pfad ohne Zeile ist rot, und ein Pfad, der
     * seine Zeile bekommen hat, muss hier heraus.
     */
    private static final Set<String> OHNE_NEULADEZEILE = Set.of(
            // Auftrag an B erledigt: Hausliste.neuladezeilen nennt jeden Spielwert der
            // Hausmiete (an, Ausfaelle, Kaution, hoechstens je Spieler ...). Geblieben sind
            // die Haeuser und ihre Welt - ORTE, nur beim Start gelesen (Hausliste.orte).
            "Hausliste.PFAD_WELT", "Hausliste.PFAD_HAEUSER",
            // [A43n] Der ganze Abschnitt blockbuch: ist NUR BEIM START gelesen (config.yml
            // sagt es; Blockwache und Behaelterwache werden einmal angemeldet).
            "Blockbuchliste.PFAD_TRICHTER",
            // [R59] Die Orte der Bundschilder liest NUR der Startlauf (Bundeinlesung.beimStart,
            // einmal je Lieferung); ein Neuladen liest nichts ein.
            "Bundeinlesung.PFAD_ORTE",
            // Auftrag an C [C10] erledigt: Stallliste.neuladezeilen nennt jeden Pfad, und
            // uebernimmBahnC gibt die Zeilen in die Antwort; geblieben ist nur
            // der Abschnitt stall.stufenpreis - seine drei Unterpfade haben je eine Zeile.
            "Stallliste.PFAD_STUFENPREIS",
            // Auftrag an C [C11] erledigt: Mitgliedschaftsliste.neuladezeilen nennt
            // stufen und erinnerung-tage, uebernimmBahnC gibt sie in die Antwort.
            // Neu gelesen nur von /freimarken figuren neu (stelleFigurenNeu), nicht vom
            // Neuladen; dessen Antwort nennt die gestellten Figuren.
            "Figurenliste.PFAD_KLANG", "Schmiedarten.PFAD_ARTEN",
            // Weltnamen - nicht neuladbar, Tafel 31cz haelt sie gegen
            // Wirtschaftsliste.NUR_BEIM_START_WELTEN.
            "Freistadtliste.PFAD_WELT", "Inselliste.PFAD_WELT", "Wolkenliste.PFAD_WELT",
            "Ladenliste.PFAD_WELT", "Bautenliste.PFAD_WELT", "Rundgangsliste.PFAD_WELT",
            // NUR BEIM START gelesen (Aufrufer in den richte*Ein-Methoden); der Bericht des
            // Lesers sagt es. Orte, Verzeichnisse und Spielwerte der Orte.
            "Ladenliste.PFAD_EINHEITEN", "Bautenliste.PFAD_HAEUSER",
            // Bahn D [D11]: die Plaetze der Gedenktafeln - nur beim Start (uebernimmGedenken).
            "Gedenkliste.PFAD_TAFELN",
            // D12: die Welt der Gedenktafeln - nur beim Start (richteBahnDEin).
            "Gedenkliste.PFAD_WELT",
            // D14: die Sockel der Statuen - Bauseite, nur beim Start (mitBauseite).
            "Gedenkliste.PFAD_SOCKEL",
            // D15: die Statuen-Vorlagen - Bauseite, nur beim Start (Gedenkliste.vorlagen).
            "Gedenkliste.PFAD_VORLAGEN",
            "Rundgangsliste.PFAD_STATIONEN", "Rundgangsliste.PFAD_WEGE",
            "Rundgangsliste.PFAD_FUEHRUNG",
            "Werbeliste.PFAD_AUSHANG_WELT", "Werbeliste.PFAD_AUSHANG_ORT",
            "Meisterbuchpult.PFAD_KAUF_RADIUS",
            "Rennaushang.PFAD_TAFELN", "Rennaushang.PFAD_SCHIESSEN",
            "Bankfachliste.PFAD_AN", "Bankfachliste.PFAD_GROESSEN",
            "Bankfachliste.PFAD_HOECHSTENS", "Bankfachliste.PFAD_RAEUMUNG",
            "Bankfachliste.PFAD_MINDEST",
            "Bundesprojektliste.PFAD_AN", "Bundesprojektliste.PFAD_MINDEST",
            "Bundesprojektliste.PFAD_BESTAETIGEN", "Bundesprojektliste.PFAD_ZIEL_VON",
            "Bundesprojektliste.PFAD_ZIEL_BIS", "Bundesprojektliste.PFAD_HOECHSTENS",
            "Bundesprojektliste.PFAD_MEILENSTEINE", "Bundesprojektliste.PFAD_TITEL",
            "Bundesprojektliste.PFAD_TAFELBREITE", "Bundesprojektliste.PFAD_TAFELSPENDER",
            "Bundesprojektliste.PFAD_WELT", "Bundesprojektliste.PFAD_AUSHANG",
            // A23: der Ort der Stiftertafel kommt vom Installer, gelesen nur beim Start.
            "Stiftertafel.PFAD_ORT",
            // A27: der Ort der Auftragstafel kommt vom Installer, gelesen nur beim Start.
            "Auftragstafel.PFAD_ORT",
            "Bundesprojektliste.PFAD_SPENDENSTOCK", "Bundesprojektliste.PFAD_BOSSBAR_RADIUS",
            "Bundesprojektliste.PFAD_KNOEPFE",
            "Fundliste.PFAD_WELT", "Fundliste.PFAD_STUFEN", "Fundliste.PFAD_ALLE",
            "Fundliste.PFAD_STELLEN",
            "Jagdliste.PFAD_AN", "Jagdliste.PFAD_WELT", "Jagdliste.PFAD_JE_WOCHE",
            "Jagdliste.PFAD_UMLAND", "Jagdliste.PFAD_TIPP", "Jagdliste.PFAD_LIMIT",
            "Jagdliste.PFAD_GESCHAFFT", "Jagdliste.PFAD_WOCHENBESTER",
            "Jagdliste.PFAD_TAFELBREITE", "Jagdliste.PFAD_AUSHANG",
            "Jagdliste.PFAD_STARTKNOPF", "Jagdliste.PFAD_STATIONEN",
            "Rennliste.PFAD_WELT", "Rennliste.PFAD_ZEITLIMIT", "Rennliste.PFAD_BELOHNUNG",
            "Rennliste.PFAD_JE_STRECKE", "Rennliste.PFAD_PLAN", "Rennliste.PFAD_STRECKEN",
            "Rennliste.PFAD_PFERD", "Rennliste.PFAD_FLUG", "Rennliste.PFAD_RUECKWEG",
            "Rennliste.PFAD_STARTGELD", "Rennliste.PFAD_STARTGELD_JE_STRECKE",
            "Schmiedeliste.PFAD_AN", "Schmiedeliste.PFAD_RADIUS", "Schmiedeliste.PFAD_JE_PUNKT",
            "Schmiedeliste.PFAD_MINDEST", "Schmiedeliste.PFAD_AUFSCHLAEGE",
            "Schmiedeliste.PFAD_ZAEHLER", "Schmiedeliste.PFAD_WELT", "Schmiedeliste.PFAD_THEKE",
            "Schmiedeliste.PFAD_TAFEL", "Schmiedeliste.PFAD_VERZIERUNG",
            "Schmiedeliste.PFAD_ANWENDEN", "Schmiedeliste.PFAD_ENTFERNEN",
            "Schmiedeliste.PFAD_MATERIALIEN", "Schmiedeliste.PFAD_MUSTER",
            "Schmiedeliste.PFAD_GRAVUR", "Schmiedeliste.PFAD_GRAVUR_PREIS",
            "Schmiedeliste.PFAD_GRAVUR_ENTFERNEN", "Schmiedeliste.PFAD_GRAVUR_LAENGE",
            "Schmiedeliste.PFAD_GRAVUR_FARBEN");

    /** Jede Sichtbarkeit, Ziffern im Namen (PFAD_STUFE_0 - 31cw sieht sie nicht). */
    private static final Pattern PFAD = Pattern.compile(
            "static\\s+final\\s+String\\s+(PFAD_[A-Z0-9_]+)\\s*=");

    /** Der Kopf einer Neuladezeilen-Methode; ihr Rumpf beginnt an der naechsten Klammer. */
    private static final Pattern NEULADEZEILEN = Pattern.compile(
            "static\\s+[\\w<>, ]+\\s+neuladezeilen\\s*\\(");

    /** Der Rumpf ab dem Kopf bis zur schliessenden Klammer, oder null ohne Methode. */
    private static String rumpf(String text) {
        Matcher kopf = NEULADEZEILEN.matcher(text);
        if (!kopf.find()) {
            return null;
        }
        int anfang = text.indexOf('{', kopf.end());
        int tiefe = 0;
        for (int i = anfang; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                tiefe++;
            } else if (c == '}') {
                tiefe--;
                if (tiefe == 0) {
                    return text.substring(anfang, i + 1);
                }
            }
        }
        throw new AssertionError("Rumpf von neuladezeilen endet nicht");
    }

    @Test
    @DisplayName("A - jeder PFAD_* der paper-Leser steht in einer Neuladezeile oder"
            + " begruendet in OHNE_NEULADEZEILE")
    void jederPaperPfadHatEineNeuladezeile() {
        var dateien = Quellen.alle();
        String plugin = null;
        for (Path datei : dateien) {
            if (datei.getFileName().toString().equals("FreimarkenPlugin.java")) {
                plugin = Quellen.text(datei);
            }
        }
        assertTrue(plugin != null, "FreimarkenPlugin.java nicht gefunden");

        var alle = new TreeSet<String>();
        var ohneZeile = new TreeSet<String>();
        var leser = new TreeSet<String>();
        for (Path datei : dateien) {
            String name = datei.getFileName().toString();
            String klasse = name.substring(0, name.length() - ".java".length());
            String text = Quellen.text(datei);
            // Gezaehlt wird ein Rumpf nur, wenn das Plugin ihn aufruft (Lehre
            // regel-ohne-anschluss): sonst erreicht keine Zeile die Antwort.
            String zeilen = rumpf(text);
            if (zeilen != null && plugin.contains(klasse + ".neuladezeilen(")) {
                leser.add(klasse);
            } else {
                zeilen = "";
            }
            var suche = PFAD.matcher(text);
            while (suche.find()) {
                String pfad = suche.group(1);
                alle.add(klasse + "." + pfad);
                // Wortgrenze: PFAD_AN darf nicht in PFAD_ANWENDEN gefunden werden.
                if (!Pattern.compile("\\b" + pfad + "\\b").matcher(zeilen).find()) {
                    ohneZeile.add(klasse + "." + pfad);
                }
            }
        }
        assertTrue(alle.size() >= 100, "nur " + alle.size() + " Pfade gefunden - die Suche"
                + " laeuft leer, und dann ist dieser Waechter blind");
        assertTrue(leser.containsAll(Set.of("Hausliste", "Wappenliste")),
                "die Rumpfsuche ist blind - gefunden nur: " + leser);

        assertEquals(new TreeSet<>(OHNE_NEULADEZEILE), ohneZeile,
                "Ein paper-Pfad ohne Neuladezeile wechselt beim Neuladen STUMM, wenn sein"
                        + " Leser neu liest. Wer einen neuen Pfad anlegt, nennt ihn in"
                        + " neuladezeilen oder traegt ihn mit Grund in OHNE_NEULADEZEILE ein;"
                        + " wer eine Zeile nachgetragen hat, nimmt ihn dort heraus.");
    }
}
