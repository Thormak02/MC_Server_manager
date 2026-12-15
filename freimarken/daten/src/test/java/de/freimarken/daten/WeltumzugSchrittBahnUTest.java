package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Schemaschritt 126 (bis Merge 48: 124) [U44, Bahnnummer 126] ohne Datenbank: jede Weltspalte steht im Umzug.
 *
 * <p>UMZUG-ALT-DATEI: nennt den alten Namen als Quelle; die mechanische Umbenennung
 * laesst die Datei aus.
 */
@DisplayName("44u Weltumzug im Schema (Text)")
class WeltumzugSchrittBahnUTest {

    private static final String ALT_KURZ = "marktstadt";
    private static final String NEU_KURZ = "markstadt";

    private static String schritt() {
        return Datenbank.SCHRITTE.stream()
                .filter(s -> s.contains("UPDATE kistenshop_freigabe SET welt"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("kein Schemaschritt zieht die Welt um"));
    }

    @Test
    @DisplayName("44u-3 Jede Weltspalte des Schemas steht im Umzug")
    void jedeWeltspalteZiehtUm() {
        // Gegen eine NEUE Weltspalte, die der Umzug nicht kennt: aus den Schritttexten
        // VOR ihm gelesen. Spalten heissen welt oder enden auf _welt.
        String umzug = schritt();
        java.util.Set<String> fehlt = new java.util.TreeSet<>();
        java.util.regex.Pattern tabelle = java.util.regex.Pattern.compile(
                "(?:CREATE TABLE(?: IF NOT EXISTS)?|ALTER TABLE) ([a-z_]+)");
        java.util.regex.Pattern spalte = java.util.regex.Pattern.compile(
                "(?m)^\\s*(?:ADD COLUMN (?:IF NOT EXISTS )?)?([a-z_]*welt)\\s+(?:VARCHAR|CHAR)");
        for (String text : Datenbank.SCHRITTE) {
            if (text == umzug) {
                break;
            }
            java.util.regex.Matcher t = tabelle.matcher(text);
            if (!t.find()) {
                continue;
            }
            java.util.regex.Matcher s = spalte.matcher(text);
            while (s.find()) {
                String satz = "UPDATE " + t.group(1) + " SET " + s.group(1) + " = '" + NEU_KURZ
                        + "' WHERE " + s.group(1) + " = '" + ALT_KURZ + "'";
                if (!umzug.contains(satz)) {
                    fehlt.add(t.group(1) + "." + s.group(1));
                }
            }
        }
        assertEquals(java.util.Set.of(), fehlt);
    }
}
