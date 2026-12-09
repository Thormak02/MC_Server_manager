package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.daten.Datenbank;
import de.freimarken.daten.MariaRueckbau;
import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Rueckbaueintrag;
import de.freimarken.kern.Rueckbaujournal;
import de.freimarken.kern.SpeicherAbholfach;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reste [09.12.2026, Bahn F12]: der Journal-Schreibfaden mit eigener Verbindung (last-0) -
 * die Klage im Plugin-Teil und die Verdrahtung. Die Verbindungsproben selbst stehen in
 * daten ({@code RueckbauSchreibquelleBahnF12Test}).
 */
@DisplayName("Bahn F12: Journal-Schreibfaden mit eigener Verbindung")
class BahnF12Test {

    private static final UUID MIETER = UUID.fromString("00000000-0000-0000-0000-000000000029");
    private static final Haus.Punkt ORT = new Haus.Punkt(1, -60, 1);
    private static final Instant AM = Instant.parse("2026-12-09T10:00:00Z");

    /** Die Welt als Attrappe: ein gesetzter Block an ORT. */
    private static final class Welt implements Rueckbau.Welt {
        String da = "minecraft:oak_planks";

        @Override
        public String jetzt(Haus.Punkt ort) {
            return da;
        }

        @Override
        public boolean setzbar(Haus.Punkt ort, String ursprung) {
            return true;
        }

        @Override
        public List<Abholgut> gut(Haus.Punkt ort) {
            return List.of(new Abholgut(da, da));
        }

        @Override
        public void setze(Haus.Punkt ort, String ursprung) {
            da = ursprung;
        }
    }

    @Test
    @DisplayName("F12-7 - wirft die Schreibverbindung, steht die Klage mit Fehlertyp im"
            + " Protokoll (SEVERE, IllegalStateException), und die Ursache haengt daran")
    void wurfWirdKlage() {
        SQLException netz = new SQLException("Netz ist weg", "08S01");
        // Die gemeinsame Verbindung wird nie geoeffnet (nur gelesen wuerde ueber sie).
        Datenbank nie = new Datenbank("jdbc:mariadb://127.0.0.1:1/nie", "", "");
        MariaRueckbau ablage = new MariaRueckbau(nie, () -> {
            throw netz;
        });
        Rueckbaujournal journal = Rueckbaujournal.aus(List.of(
                new Rueckbaueintrag("anker", ORT, "minecraft:air", AM, MIETER)));
        List<LogRecord> zeilen = new ArrayList<>();
        Logger protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord zeile) {
                zeilen.add(zeile);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        List<UUID> fertig = new ArrayList<>();
        Rueckbau rueckbau = new Rueckbau(journal, ablage, new SpeicherAbholfach(),
                haus -> null, () -> AM, Runnable::run, (wer, haus) -> fertig.add(wer),
                protokoll);
        assertEquals(1, rueckbau.schlag(new Welt(), 64));
        assertEquals(1, zeilen.size(), "genau eine Klage: " + zeilen);
        LogRecord klage = zeilen.get(0);
        assertEquals(Level.SEVERE, klage.getLevel());
        assertTrue(klage.getMessage().contains("Journalzeile nicht geloescht"),
                klage.getMessage());
        assertTrue(klage.getMessage().contains("(IllegalStateException)"), klage.getMessage());
        assertNotNull(klage.getThrown());
        assertEquals(netz, klage.getThrown().getCause(), "die Ursache reist mit");
        assertEquals(List.of(MIETER), fertig);
    }

    @Test
    @DisplayName("F12-8 - Verdrahtung: genau ein MariaRueckbau, mit der Schreibverbindung"
            + " (ein Argument); beendeBahnB schliesst sie erst NACH dem Ende des Fadens")
    void verdrahtung() {
        Path plugin = Quellen.ordner().resolve("FreimarkenPlugin.java");
        String text = Quellen.text(plugin);
        Matcher bau = Pattern.compile("new\\s+de\\.freimarken\\.daten\\.MariaRueckbau\\s*\\(([^)]*)\\)")
                .matcher(text);
        List<String> argumente = new ArrayList<>();
        while (bau.find()) {
            argumente.add(bau.group(1).trim());
        }
        // Ein Argument heisst: geschrieben wird ueber Datenbank.schreibverbindung().
        assertEquals(List.of("datenbank"), argumente, "MariaRueckbau im Plugin");
        int anfang = text.indexOf("private void beendeBahnB()");
        assertTrue(anfang >= 0, "beendeBahnB fehlt");
        int ende = text.indexOf("\n    }\n", anfang);
        String rumpf = text.substring(anfang, ende);
        int warten = rumpf.indexOf("ausbauSchreiber.awaitTermination(");
        int schliessen = rumpf.indexOf("datenbank.schliesseSchreibverbindung()");
        assertTrue(warten > 0, "awaitTermination fehlt in beendeBahnB");
        assertTrue(schliessen > warten, "Schreibverbindung erst nach dem Faden schliessen");
        int bahnen = text.indexOf("this::beendeBahnB");
        int zu = text.indexOf("datenbank.close()", bahnen);
        assertTrue(bahnen > 0 && zu > bahnen, "die Bahnen enden vor datenbank.close()");
    }
}
