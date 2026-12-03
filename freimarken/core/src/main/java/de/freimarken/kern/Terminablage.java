package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Termine liegen. Was jede Umsetzung haelt, steht im {@code TerminVertrag}.
 *
 * <p>Geloescht wird nie: An der Nummer haengen Preise, und eine geloeschte kaeme nach einem
 * Neustart wieder. Was weg soll, wird verborgen, und jeder Leseweg ausser
 * {@link #preisSumme} uebergeht es. Die Ablage urteilt nicht, das tut {@link Terminbuch}.
 *
 * <p>Werte, aus denen kein {@link Termin} wird, nehmen {@link #lege} und {@link #setzeFest}
 * nicht an: Sie werfen {@link IllegalArgumentException}, bevor etwas geschrieben ist. An EINER
 * unlesbaren Zeile scheiterte sonst jedes Lesen des Kalenders.
 */
public interface Terminablage {

    /** Ein vergebener Preis. */
    record Preis(UUID spieler, long mark) {

        public Preis {
            if (spieler == null || mark < 1L) {
                throw new IllegalArgumentException("Kein Preis: " + mark + " an " + spieler);
            }
        }
    }

    /** @param angelegtVon {@code null} = die Konsole */
    Termin lege(String titel, String beschreibung, Instant beginn, Instant ende,
                UUID angelegtVon, Instant jetzt);

    /**
     * Schreibt Beschreibung, Zeiten und Absage. Einen verborgenen Termin laesst sie, wie er
     * ist.
     */
    void aendere(Termin termin);

    Optional<Termin> hole(long nummer);

    /** Alle, die nach {@code jetzt} enden, auch abgesagte - der fruehste Beginn zuerst. */
    List<Termin> kommende(Instant jetzt);

    /**
     * Alle, die spaetestens {@code jetzt} endeten, das fruehste Ende zuerst: nur von Hand
     * angelegte und nicht abgesagte.
     */
    List<Termin> beendete(Instant jetzt);

    /**
     * Schreibt die eine Zeile zu diesem Schluessel neu; ihre Nummer behaelt sie. Wer sie aus
     * dem Kalender nehmen will, setzt Beginn und Ende auf {@code jetzt}.
     */
    void setzeFest(String schluessel, String titel, String beschreibung, Instant beginn,
                   Instant ende, Instant jetzt);

    /** @return ob er neu dabei ist */
    boolean meldeAn(long nummer, UUID spieler, Instant jetzt);

    void meldeAb(long nummer, UUID spieler);

    int anmeldungen(long nummer);

    /** Loescht die Anmeldungen der Termine, die spaetestens {@code jetzt} endeten. */
    void raeumeAnmeldungen(Instant jetzt);

    /** Alle Preise seit {@code ab} (einschliesslich), auch die verborgener Termine. */
    long preisSumme(Instant ab);

    /** @param vergebenVon {@code null} = die Konsole */
    void merkePreis(long nummer, UUID spieler, long mark, UUID vergebenVon, Instant jetzt);

    /** In der Reihenfolge, in der sie vergeben wurden. */
    List<Preis> preise(long nummer);

    /**
     * Verbirgt einen Termin und leert, was ueber Menschen darin steht: Titel, Beschreibung,
     * die Spieler der Preise und die Anmeldungen. Betrag und Zeit der Preise bleiben.
     *
     * @return ob es die Nummer gibt, auch wenn sie schon verborgen war
     */
    boolean verbirg(long nummer);
}
