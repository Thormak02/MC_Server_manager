package de.freimarken.paper;

import de.freimarken.kern.Befehlszeile;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import org.apache.logging.log4j.core.filter.CompositeFilter;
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
 *
 * <p><b>Eine NEUE Konfiguration bekommt ihn auch</b> (Punkt 37 der Shop-Sichtung): Er
 * haengt an der Wurzel-LoggerConfig der Konfiguration, die beim Anhaengen galt. Ein
 * {@code reconfigure} oder {@code setConfiguration} - durch ein anderes Plugin oder
 * einen Befehl - baut neue LoggerConfigs, und ohne Hoerer waere der Filter bis zum
 * naechsten Start weg: {@code latest.log} stuende wieder im Klartext da. Der Hoerer am
 * Kontext haengt ihn an die Wurzel jeder neuen Konfiguration. log4j meldet den Wechsel
 * erst NACH dem Umschalten; eine Zeile, die genau dazwischen geschrieben wird, sieht er
 * nicht.
 */
final class Befehlsfilter extends AbstractFilter {

    private final LoggerContext kontext;

    /** Der Hoerer am Kontext - EIN Exemplar, damit {@link #nimmAb} genau ihn abnimmt. */
    private final PropertyChangeListener hoerer = this::nachDemWechsel;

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
        // ERST der Hoerer, DANN die Wurzel: Andersherum ginge ein Wechsel genau
        // dazwischen verloren. Doppelt haengt er dabei nicht - siehe anDieWurzel.
        kontext.addPropertyChangeListener(filter.hoerer);
        filter.anDieWurzel(kontext.getConfiguration());
        kontext.updateLoggers();
        return filter;
    }

    /** Nimmt diesen Filter wieder von der Wurzel - und den Hoerer vom Kontext. */
    void nimmAb() {
        // Erst der Hoerer: Sonst haengte das updateLoggers unten den Filter gleich
        // wieder an - log4j meldet auch dabei einen Wechsel.
        kontext.removePropertyChangeListener(hoerer);
        synchronized (this) {
            wurzel(kontext).removeFilter(this);
        }
        kontext.updateLoggers();
        stop();
    }

    /**
     * Ein Wechsel am Kontext: Haengt der Filter an der Wurzel der neuen Konfiguration?
     *
     * <p>log4j meldet {@code PROPERTY_CONFIG} auch bei JEDEM {@code updateLoggers},
     * mit derselben Konfiguration - darum wird erst gefragt und nur dann angehaengt.
     * Kein {@code updateLoggers} hier drin: Es meldete wieder einen Wechsel, und der
     * Filter an der LoggerConfig wirkt ohnehin sofort.
     */
    private void nachDemWechsel(PropertyChangeEvent wechsel) {
        if (LoggerContext.PROPERTY_CONFIG.equals(wechsel.getPropertyName())
                && wechsel.getNewValue() instanceof Configuration neu) {
            anDieWurzel(neu);
        }
    }

    /**
     * Haengt ihn an die Wurzel dieser Konfiguration, wenn er dort noch nicht haengt.
     *
     * <p>Synchronisiert: Zwei Wechsel auf zwei Faeden haengten ihn sonst beide an. Und
     * gestartet, falls die alte Konfiguration ihn beim Abschalten mit gestoppt hat.
     */
    private synchronized void anDieWurzel(Configuration konfiguration) {
        LoggerConfig wurzel = konfiguration.getRootLogger();
        if (haengtAn(wurzel)) {
            return;
        }
        wurzel.addFilter(this);
        if (!isStarted()) {
            start();
        }
    }

    /** Ob GENAU dieser Filter an dieser LoggerConfig haengt - allein oder unter mehreren. */
    private boolean haengtAn(LoggerConfig wurzel) {
        Filter dort = wurzel.getFilter();
        if (dort == this) {
            return true;
        }
        if (dort instanceof CompositeFilter mehrere) {
            for (Filter einer : mehrere) {
                if (einer == this) {
                    return true;
                }
            }
        }
        return false;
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
