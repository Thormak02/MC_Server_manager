package de.freimarken.paper;

import de.freimarken.kern.Befehlszeile;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.message.SimpleMessage;

/**
 * Kein Gutscheincode im Serverprotokoll - der Filter am Wurzellogger (Plan 12b.7,
 * Reparatur R2).
 *
 * <p><b>Paper schreibt jeden Spielerbefehl selbst</b>, und zwar VOR der Ausfuehrung:
 * {@code "Anna issued server command: /gutschein ..."}. Das Plugin kommt dagegen nur
 * ueber das Protokoll an. Die Regel, WAS geschwaerzt wird, steht im Kern
 * ({@link Befehlszeile#schwaerze}); hier steht nur, WO sie greift.
 *
 * <p><b>An der Wurzel-LoggerConfig und nicht an einem Appender</b>: Dort laeuft jedes
 * Ereignis durch, bevor es irgendeinen Appender erreicht - die Konsole (stdout, also auch
 * den Mitschnitt des Managers) UND {@code latest.log}. Ein Ereignis, das {@code schwaerze}
 * aendert, wird verworfen und geschwaerzt auf DEMSELBEN Logger mit DERSELBEN Stufe neu
 * geschrieben. Die neue Zeile laeuft noch einmal hier durch und bleibt unveraendert, denn
 * {@code schwaerze} ist idempotent - darum gibt es keine Schleife.
 *
 * <p><b>Beim Abschalten geht er wieder ab</b> ({@link #nimmAb}): Sonst haengt nach einem
 * Neuladen ein Filter aus einem geschlossenen Klassenlader an der Wurzel - und dazu ein
 * zweiter, neuer.
 */
final class Befehlsfilter extends AbstractFilter {

    private final LoggerContext kontext;

    private Befehlsfilter(LoggerContext kontext) {
        this.kontext = kontext;
    }

    /** Haengt einen neuen Filter an die Wurzel dieses Kontexts und gibt ihn zurueck. */
    static Befehlsfilter haengeAn(LoggerContext kontext) {
        if (kontext == null) {
            throw new IllegalArgumentException("Der Befehlsfilter braucht den"
                    + " Protokollkontext, an dessen Wurzel er haengt");
        }
        Befehlsfilter filter = new Befehlsfilter(kontext);
        filter.start();
        wurzel(kontext).addFilter(filter);
        kontext.updateLoggers();
        return filter;
    }

    /** Nimmt diesen Filter wieder von der Wurzel. */
    void nimmAb() {
        wurzel(kontext).removeFilter(this);
        kontext.updateLoggers();
        stop();
    }

    private static LoggerConfig wurzel(LoggerContext kontext) {
        return kontext.getConfiguration().getRootLogger();
    }

    @Override
    public Result filter(LogEvent ereignis) {
        Message nachricht = ereignis.getMessage();
        if (nachricht == null) {
            return Result.NEUTRAL;
        }
        String zeile = nachricht.getFormattedMessage();
        String geschwaerzt = Befehlszeile.schwaerze(zeile);
        if (geschwaerzt == null || geschwaerzt.equals(zeile)) {
            return Result.NEUTRAL;
        }
        // Alles vom Ereignis lesen, BEVOR neu geschrieben wird: log4j verwendet ein
        // Ereignis je Faden wieder.
        String name = ereignis.getLoggerName();
        Level stufe = ereignis.getLevel();
        Marker marke = ereignis.getMarker();
        Throwable wurf = ereignis.getThrown();
        // Als Message und nicht als Text: Eine geschweifte Klammer in einem getippten
        // Befehl ist kein Platzhalter.
        Message neu = new SimpleMessage(geschwaerzt);
        kontext.getLogger(name != null ? name : LogManager.ROOT_LOGGER_NAME)
                .log(stufe, marke, neu, wurf);
        return Result.DENY;
    }
}
