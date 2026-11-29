package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Befehlsfilter an der Wurzel des Protokolls (Plan 12b.7, Reparatur R2).
 *
 * <p><b>Ein eigener Protokollkontext je Probe</b>, gebaut wie der von Paper: zwei
 * Appender an der Wurzel (Konsole und Datei), ein Kindlogger ohne eigene Appender und
 * ein Filter, der schon an der Wurzel haengt. Der Kontext des Probenlaufs bleibt
 * unberuehrt.
 */
@DisplayName("Der Befehlsfilter")
class BefehlsfilterTest {

    private static final String ANNA = "Anna issued server command: ";

    /** Ein Appender, der mitschreibt - Logger, Stufe und Zeile. */
    private static final class Sammler extends AbstractAppender {

        final List<String> zeilen = new CopyOnWriteArrayList<>();

        Sammler(String name) {
            super(name, null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent ereignis) {
            zeilen.add(ereignis.getLoggerName() + "|" + ereignis.getLevel() + "|"
                    + ereignis.getMessage().getFormattedMessage());
        }
    }

    /** Ein Filter, der schon da ist - wie der MarkerFilter in der log4j2.xml von Paper. */
    private static final class Vorhanden extends AbstractFilter {
    }

    private LoggerContext kontext;
    private LoggerConfig wurzel;
    private Sammler konsole;
    private Sammler datei;
    private Vorhanden vorhanden;

    @BeforeEach
    void bauen() {
        kontext = new LoggerContext("befehlsfilter-probe");
        kontext.start(new DefaultConfiguration());
        Configuration konfiguration = kontext.getConfiguration();
        wurzel = konfiguration.getRootLogger();
        for (String name : List.copyOf(wurzel.getAppenders().keySet())) {
            wurzel.removeAppender(name);
        }
        konsole = new Sammler("konsole");
        datei = new Sammler("datei");
        for (Sammler sammler : List.of(konsole, datei)) {
            sammler.start();
            konfiguration.addAppender(sammler);
            wurzel.addAppender(sammler, Level.ALL, null);
        }
        wurzel.setLevel(Level.ALL);
        vorhanden = new Vorhanden();
        vorhanden.start();
        wurzel.addFilter(vorhanden);
        konfiguration.addLogger("net.minecraft", LoggerConfig.newBuilder()
                .setLoggerName("net.minecraft")
                .setLevel(Level.ALL)
                .setAdditivity(true)
                .setConfig(konfiguration)
                .build());
        kontext.updateLoggers();
    }

    @AfterEach
    void abbauen() {
        kontext.stop();
    }

    @Test
    @DisplayName("1 - eine Zeile mit Code kommt geschwaerzt in JEDEN Appender, genau einmal, auf demselben Logger mit derselben Stufe")
    void geschwaerztInJedenAppender() {
        Befehlsfilter.haengeAn(kontext);
        kontext.getLogger("Minecraft").info(ANNA + "/gutschein ABCD-EFGH-JKLM-NPQR");
        // Die FORMATIERTE Nachricht zaehlt - der Code kann ein Parameter sein.
        kontext.getLogger("Minecraft").info("{} issued server command: {}", "Anna",
                "/GUTSCHEIN abcd efgh jklm npqr");
        // Ueber einen Kindlogger ohne eigene Appender - er gibt an die Wurzel weiter.
        kontext.getLogger("net.minecraft.server.Spieler").warn(
                "Bob issued server command: /gutscheine 23456789WXYZ2345");

        List<String> erwartet = List.of(
                "Minecraft|INFO|" + ANNA + "/gutschein ****",
                "Minecraft|INFO|" + ANNA + "/GUTSCHEIN ****",
                "net.minecraft.server.Spieler|WARN|Bob issued server command: /gutscheine"
                        + " ****");
        assertEquals(erwartet, konsole.zeilen, "Konsole - und damit der Manager");
        assertEquals(erwartet, datei.zeilen, "latest.log");
    }

    @Test
    @DisplayName("2 - jede andere Zeile geht unveraendert und genau einmal durch")
    void andereZeilenUnveraendert() {
        Befehlsfilter.haengeAn(kontext);
        List<String> zeilen = List.of(ANNA + "/restart", ANNA + "/geld",
                ANNA + "/gutschein", "[Server] ABCD-EFGH-JKLM-NPQR");
        for (String zeile : zeilen) {
            kontext.getLogger("Minecraft").info(zeile);
        }
        List<String> erwartet = zeilen.stream().map(zeile -> "Minecraft|INFO|" + zeile)
                .toList();
        assertEquals(erwartet, konsole.zeilen);
        assertEquals(erwartet, datei.zeilen);
    }

    @Test
    @DisplayName("3 - abgenommen ist er wirklich weg, und der vorhandene Filter bleibt")
    void abnehmen() {
        // DER ZUSTAND, in dem der Riegel greift: Ohne Filter steht der Code in diesem
        // Kontext im Klartext da - sonst bewiese Probe 1 nichts.
        kontext.getLogger("Minecraft").info(ANNA + "/gutschein ABCD-EFGH-JKLM-NPQR");
        Befehlsfilter filter = Befehlsfilter.haengeAn(kontext);
        filter.nimmAb();
        kontext.getLogger("Minecraft").info(ANNA + "/gutschein ABCD-EFGH-JKLM-NPQR");

        String klartext = "Minecraft|INFO|" + ANNA + "/gutschein ABCD-EFGH-JKLM-NPQR";
        assertEquals(List.of(klartext, klartext), konsole.zeilen);
        assertSame(vorhanden, wurzel.getFilter(),
                "nach dem Abnehmen haengt an der Wurzel wieder GENAU der Filter von"
                        + " vorher");
    }
}
