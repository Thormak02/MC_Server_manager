package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Zeiten, Marken und Anmeldungen der Rennen - der Vertrag beider Umsetzungen
 * ({@code RennVertrag} prueft sie mit denselben Proben).
 *
 * <p>Sechs Zusagen:
 *
 * <ol>
 *   <li><b>EINE Bestzeit je Spieler und Strecke</b>, und sie wird nur besser:
 *       {@link #merkeZeit} schreibt eine schlechtere Zeit nicht und sagt, was vorher
 *       galt.</li>
 *   <li><b>EINE Wochenzeit je Woche, Strecke und Spieler</b> - die beste dieser Woche,
 *       geschrieben im selben Aufruf. Aus ihr kommt der Wochenbeste.</li>
 *   <li><b>Die Marke "erstes Ziel" ist der Riegel gegen die zweite Belohnung.</b>
 *       {@link #merkeErstesZiel} sagt {@code true} genau einmal je Spieler und Strecke, und
 *       sie steht als ERSTER Schritt in dem Zug, der bucht - wie {@link Fundablage#merke}.</li>
 *   <li><b>Die Marke "Wochenpreis" ebenso</b>, einmal je Woche und Strecke.</li>
 *   <li><b>Anmeldung und Abrechnung eines geplanten Rennens</b> wie beim Angelwettbewerb:
 *       {@link #meldeAn} sagt {@code false}, wenn der Spieler schon dabei ist, und
 *       {@link #merkeAbgerechnet} genau einmal je Rennen.</li>
 *   <li><b>Die Ablage hat keine Uhr.</b> Jeder Zeitpunkt und jede Woche kommt von aussen.</li>
 * </ol>
 *
 * <p>Die Reihenfolge der Listen sagt die Ablage zu, und die Probe haelt sie: Bestzeiten
 * aufsteigend nach Zeit, bei Gleichstand wer sie zuerst fuhr, dann die Kennung.
 */
public interface Rennablage {

    /**
     * Eine gefahrene Zeit.
     *
     * @param pferdStufe die Tempostufe des eigenen Pferdes beim Pferderennen [C10] (0 = das
     *                   blanke Leihpferd) - {@code null} auf jeder anderen Strecke
     */
    record Zeitzeile(UUID spieler, String strecke, long zeitMs, Instant am, Integer pferdStufe) {

        public Zeitzeile {
            if (spieler == null || strecke == null || am == null || zeitMs < 0L
                    || (pferdStufe != null && pferdStufe < 0)) {
                throw new IllegalArgumentException("Eine Zeit braucht Spieler, Strecke,"
                        + " Zeitpunkt und eine Zahl ab 0");
            }
        }

        /** Eine Zeit ohne Pferdestufe - jede Strecke ausser dem Pferderennen. */
        public Zeitzeile(UUID spieler, String strecke, long zeitMs, Instant am) {
            this(spieler, strecke, zeitMs, am, null);
        }
    }

    /** Eine Anmeldung zu einem geplanten Rennen - mit dem, was WIRKLICH gezahlt wurde. */
    record Anmeldung(UUID spieler, long eingezahlt, Instant am) {

        public Anmeldung {
            if (spieler == null || am == null || eingezahlt < 0L) {
                throw new IllegalArgumentException("Eine Anmeldung braucht Spieler, Zeitpunkt"
                        + " und einen Betrag ab 0");
            }
        }
    }

    /** So lang darf der Schluessel eines Rennens sein - so lang ist die Spalte. */
    int HOECHSTE_LAUFLAENGE = 64;

    /** Die Bestzeit dieses Spielers auf dieser Strecke - leer, wenn er nie im Ziel war. */
    Optional<Zeitzeile> bestzeit(UUID spieler, String strecke);

    /**
     * Traegt eine Zeit ein - als Bestzeit, wenn sie besser ist, und als Wochenzeit, wenn sie
     * die beste dieser Woche ist.
     *
     * @param woche der Montag der Woche, in der gefahren wurde
     * @return die Bestzeit VORHER - leer, wenn es die erste Zeit auf dieser Strecke ist
     */
    default Optional<Long> merkeZeit(UUID spieler, String strecke, LocalDate woche,
                                     long zeitMs, Instant jetzt) {
        return merkeZeit(spieler, strecke, woche, zeitMs, jetzt, null);
    }

    /**
     * Wie oben, mit der Tempostufe des eigenen Pferdes [C10] - sie steht an der Bestzeit
     * und an der Wochenzeit, und sie wechselt nur mit der Zeit (eine schlechtere Zeit
     * aendert sie nicht).
     *
     * @param pferdStufe {@code null} ausser beim Pferderennen
     */
    Optional<Long> merkeZeit(UUID spieler, String strecke, LocalDate woche, long zeitMs,
                             Instant jetzt, Integer pferdStufe);

    /** Die besten Zeiten einer Strecke, die beste zuerst - hoechstens so viele. */
    List<Zeitzeile> bestzeiten(String strecke, int hoechstens);

    /** Der Platz dieses Spielers auf der Bestenliste - 0, wenn er keine Zeit hat. */
    int platz(UUID spieler, String strecke);

    /** Wie viele Spieler auf dieser Strecke eine Zeit haben. */
    int fahrer(String strecke);

    /** Die beste Zeit einer Woche - leer, wenn niemand gefahren ist. */
    Optional<Zeitzeile> wochenbester(String strecke, LocalDate woche);

    /**
     * Die besten Zeiten einer Woche, die beste zuerst - hoechstens so viele (die Tafel an
     * der Strecke [06.12.2026]). Die Vorgabe kennt nur den Besten.
     */
    default List<Zeitzeile> wochenbeste(String strecke, LocalDate woche, int hoechstens) {
        return hoechstens <= 0 ? List.of()
                : wochenbester(strecke, woche).map(List::of).orElse(List.of());
    }

    /** @return {@code true}, wenn dieser Spieler zum ERSTEN Mal im Ziel ist - nur dann wird belohnt */
    boolean merkeErstesZiel(UUID spieler, String strecke, Instant jetzt);

    /** @return {@code true}, wenn der Preis dieser Woche und Strecke noch nicht vergeben war */
    boolean merkeWochenpreis(LocalDate woche, String strecke, UUID spieler, long zeitMs,
                             Instant jetzt);

    /** Ob der Preis dieser Woche und Strecke schon vergeben ist. */
    boolean wochenpreisVergeben(LocalDate woche, String strecke);

    /**
     * Raeumt die Wochenzeiten vor dieser Woche weg - sie sind abgerechnet.
     *
     * @return wie viele Zeilen es waren
     */
    int raeumeWochen(LocalDate vor);

    /**
     * Nimmt Bestzeiten, Wochenzeiten und die Marke "erstes Ziel" dieses Spielers heraus.
     *
     * @param strecke nur diese Strecke - {@code null} heisst alle
     * @return wie viele Zeilen es waren
     */
    int vergiss(UUID spieler, String strecke);

    /**
     * Meldet einen Spieler zu einem geplanten Rennen an.
     *
     * @param beginn das Startsignal - danach erkennt {@link #offeneLaeufe} ein Rennen, das
     *               nie abgerechnet wurde
     * @return {@code true}, wenn die Anmeldung neu war; der Aufrufer bucht nur dann ab
     */
    boolean meldeAn(String lauf, Instant beginn, UUID spieler, long eingezahlt, Instant jetzt);

    /** Die Anmeldungen eines Rennens, die frueheste zuerst. */
    List<Anmeldung> anmeldungen(String lauf);

    /**
     * Streicht EINE Anmeldung - fuer den, der beim Start kein Boot bekam.
     *
     * @return was er eingezahlt hatte; leer, wenn es die Zeile nicht (mehr) gibt. Der
     *         Aufrufer erstattet nur dann - ein zweites Streichen zahlt nie
     */
    Optional<Long> streiche(String lauf, UUID spieler);

    /** @return {@code true}, wenn das Rennen noch nicht abgerechnet war - nur dann wird gezahlt */
    boolean merkeAbgerechnet(String lauf, Instant jetzt);

    /** Ob dieses Rennen abgerechnet ist. */
    boolean istAbgerechnet(String lauf);

    /**
     * Die Rennen mit Anmeldungen, deren Startsignal vor {@code beginnVor} lag und die nie
     * abgerechnet wurden - fuer die Nachlese nach einem Neustart.
     */
    List<String> offeneLaeufe(Instant beginnVor);

    /** Die eine Pruefung eines Strecken- oder Laufnamens. */
    static String pruefeName(String name, int hoechstens) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Ohne Namen gibt es nichts abzulegen");
        }
        String rein = name.trim().toLowerCase(Locale.ROOT);
        if (rein.length() > hoechstens) {
            throw new IllegalArgumentException("Der Name \"" + rein + "\" ist laenger als "
                    + hoechstens + " Zeichen - so lang ist die Spalte.");
        }
        return rein;
    }

    /** Die eine Pruefung des Lauf-Schluessels - Gross und Klein bleiben, er traegt eine Zeit. */
    static String pruefeLauf(String lauf) {
        if (lauf == null || lauf.isBlank()) {
            throw new IllegalArgumentException("Ein Rennen ohne Schluessel");
        }
        if (lauf.length() > HOECHSTE_LAUFLAENGE) {
            throw new IllegalArgumentException("Der Schluessel \"" + lauf + "\" ist laenger"
                    + " als " + HOECHSTE_LAUFLAENGE + " Zeichen.");
        }
        return lauf;
    }

    /** Die eine Pruefung der Pflichtangaben. */
    static void pruefePflicht(Object... angaben) {
        for (Object angabe : angaben) {
            if (angabe == null) {
                throw new IllegalArgumentException("Spieler, Zeitpunkt und Woche sind Pflicht;"
                        + " die Ablage hat keine eigene Uhr");
            }
        }
    }
}
