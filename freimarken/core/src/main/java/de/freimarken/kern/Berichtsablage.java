package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Woher der Wirtschaftsbericht liest und wohin er schreibt. Der {@code BerichtVertrag} haelt
 * jede Umsetzung daran.
 *
 * <p>Geschrieben werden nur fertige Summen: Keine Schreibmethode nimmt eine Spielerkennung.
 *
 * <p>Jede Methode wirft {@link IllegalStateException}, wenn die Ablage nicht antwortet.
 */
public interface Berichtsablage {

    /**
     * Eine Zeile aus dem Markbuch.
     *
     * @param grund wie er in der Datenbank steht - vielleicht einer, den diese Fassung nicht
     *              kennt. Darum keine {@link Buchung}
     */
    record Zeile(long id, UUID spieler, Instant zeitpunkt, String grund, long betrag) {

        public Zeile {
            if (spieler == null || zeitpunkt == null || grund == null) {
                throw new IllegalArgumentException("Buchung " + id
                        + " ohne Spieler, Zeitpunkt oder Grund");
            }
        }
    }

    /** Die Woche mit dem spaetesten letzten Tag; leer vor dem ersten Lauf. */
    Optional<Wirtschaftswoche> letzteWoche();

    /** Die Buchungen NACH dieser Nummer, nach Nummer geordnet. */
    List<Zeile> buchungenNach(long id, int hoechstens);

    /** Die hoechste Nummer, deren Buchung nicht spaeter ist als dieser Zeitpunkt; sonst 0. */
    long letzteBuchungBis(Instant grenze);

    /**
     * Was alle Spieler zusammen direkt nach dieser Buchung hatten: die Kontostaende von jetzt
     * ohne Stadtkassen, minus alles, was seither auf Spielerkonten gebucht ist. Aus EINEM
     * Lesestand, sonst zaehlt eine Buchung dazwischen halb.
     */
    long geldmengeNach(long id);

    /** Wie viele Spieler an diesen Tagen - beide eingeschlossen - taetige Zeit haben. */
    int aktive(LocalDate von, LocalDate bis);

    /**
     * Schreibt die Woche und ihre Gruppen, ganz oder gar nicht.
     *
     * @throws IllegalStateException auch dann, wenn es eine Woche mit diesem letzten Tag schon
     *         gibt
     */
    void schliesseAb(Wirtschaftswoche woche, Map<Wirtschaftsgruppe, Long> netto);

    /** Schreibt die Preise eines Tages. Eine Ware, die dort schon steht, wird ersetzt. */
    void schreibePreise(LocalDate tag, List<Warenpreis> preise);
}
