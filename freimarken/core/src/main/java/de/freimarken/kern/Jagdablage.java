package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Was die Schnitzeljagd sich merkt - der Vertrag beider Umsetzungen [06.12.2026].
 *
 * <p>Drei Dinge, je Woche (der Montag): die ZIEHUNG, je Spieler der LAUF, und die
 * ZAHLUNGEN. Jede Methode, die einen Riegel traegt, antwortet mit {@code true} nur, wenn SIE
 * geschrieben hat - daran haengt, ob gezahlt wird.
 *
 * <ul>
 *   <li><b>Die Ziehung ist EINE Zeile je Woche</b> ({@link #merkeZiehung}); die gespeicherte
 *       gewinnt. Zwei gleichzeitige Ziehungen mischen sich so nie.</li>
 *   <li><b>Ein Stempel ist ein Vergleichen-und-Setzen</b> ({@link #stemple}): Er zaehlt nur,
 *       wenn der Lauf noch auf dem erwarteten Stand steht. Zwei Klicks im selben Takt
 *       stempeln einmal.</li>
 *   <li><b>Eine Zahlung ist eine Marke</b> ({@link #merkeZahlung}) je Woche und Marke - fuer
 *       "geschafft" je Spieler, fuer den Wochenbesten einmal je Woche.</li>
 *   <li><b>Die Ablage hat keine Uhr.</b> Jeder Zeitpunkt kommt von aussen.</li>
 * </ul>
 */
public interface Jagdablage {

    /** So breit ist die Spalte einer Marke. */
    int HOECHSTE_MARKENLAENGE = 48;

    /**
     * Der Anfang der Marke eines ZWEITLAUFS [06.12.2026]: Wer sie in einer Woche traegt, hatte
     * dort schon einen Lauf mit mindestens einem Stempel (abgelaufen und neu begonnen, oder
     * zurueckgesetzt) und kannte Stationen. Seine Zeit zaehlt nicht fuer {@link #wochenbeste}.
     * Wann die Marke gesetzt wird, entscheidet allein das Jagdbuch.
     */
    String ZWEITLAUF = "zweitlauf:";

    /** Die Zweitlauf-Marke eines Spielers. */
    static String markeZweitlauf(UUID spieler) {
        return ZWEITLAUF + spieler;
    }

    /**
     * Ein Lauf eines Spielers in einer Woche.
     *
     * @param stempel    wie viele Stationen gestempelt sind
     * @param begonnen   der Druck auf den Startknopf
     * @param gestempelt der letzte Stempel - beim Start gleich {@code begonnen}
     * @param zeitMs     die Zeit, wenn er fertig ist
     */
    record Lauf(int stempel, Instant begonnen, Instant gestempelt, OptionalLong zeitMs) {

        public boolean fertig() {
            return zeitMs.isPresent();
        }
    }

    /** Eine Zeit der Woche. */
    record Zeitzeile(UUID spieler, long zeitMs) {
    }

    /** Die Ziehung dieser Woche - die Schluessel in ihrer Reihenfolge, leer ohne Ziehung. */
    Optional<List<String>> ziehung(LocalDate woche);

    /** Traegt eine Ziehung ein - {@code false}, wenn es schon eine gibt (die bleibt). */
    boolean merkeZiehung(LocalDate woche, List<String> stationen, Instant jetzt);

    /**
     * Nimmt Ziehung UND Laeufe dieser Woche heraus, mit ihnen die {@link #ZWEITLAUF}-Marken
     * (neue Ziehung, neues Wissen). Zahlungen bleiben.
     */
    int verwirfWoche(LocalDate woche);

    /** Der Lauf - leer, wenn der Spieler diese Woche nicht begonnen hat. */
    Optional<Lauf> lauf(LocalDate woche, UUID spieler);

    /** Beginnt einen Lauf - {@code false}, wenn es schon einen gibt. */
    boolean beginne(LocalDate woche, UUID spieler, Instant jetzt);

    /** Beginnt einen abgelaufenen, nicht fertigen Lauf von vorn - {@code false} sonst. */
    boolean beginneNeu(LocalDate woche, UUID spieler, Instant jetzt);

    /** Ein Stempel - nur, wenn der Lauf auf {@code bisher} steht und nicht fertig ist. */
    boolean stemple(LocalDate woche, UUID spieler, int bisher, Instant jetzt);

    /** Traegt die Zeit ein - nur einmal. */
    boolean beende(LocalDate woche, UUID spieler, long zeitMs, Instant jetzt);

    /** Setzt eine Zahlungsmarke - {@code true} nur, wenn sie neu ist. */
    boolean merkeZahlung(LocalDate woche, String marke, UUID spieler, long mark, long zeitMs,
                         Instant jetzt);

    /** Ob diese Marke steht. */
    boolean zahlungVergeben(LocalDate woche, String marke);

    /**
     * Die schnellsten Fertigen der Woche, der Schnellste zuerst - ohne die, die in dieser Woche
     * eine {@link #ZWEITLAUF}-Marke tragen.
     */
    List<Zeitzeile> wochenbeste(LocalDate woche, int hoechstens);

    /** Wie viele diese Woche fertig sind. */
    int fertige(LocalDate woche);

    /** Nimmt den Lauf dieses Spielers in dieser Woche heraus. Zahlungen bleiben. */
    int vergiss(LocalDate woche, UUID spieler);

    /** Raeumt Ziehungen und Laeufe VOR dieser Woche weg. Zahlungen bleiben. */
    void raeumeWochen(LocalDate vor);

    /** Die eine Pruefung fuer Woche und Spieler. */
    static void pruefe(LocalDate woche, UUID spieler) {
        if (woche == null || spieler == null) {
            throw new IllegalArgumentException("Woche und Spieler sind Pflicht");
        }
    }

    /** Die eine Pruefung einer Marke. */
    static void pruefeMarke(String marke) {
        if (marke == null || marke.isBlank() || marke.length() > HOECHSTE_MARKENLAENGE) {
            throw new IllegalArgumentException("Eine Marke ist 1 bis "
                    + HOECHSTE_MARKENLAENGE + " Zeichen lang.");
        }
    }

    /** Die Ziehung als eine Zeile - so steht sie in der Datenbank. */
    static String alsZeile(List<String> stationen) {
        if (stationen == null || stationen.isEmpty()
                || stationen.size() > Jagdwerte.HOECHSTENS) {
            throw new IllegalArgumentException("Eine Ziehung hat 1 bis "
                    + Jagdwerte.HOECHSTENS + " Stationen.");
        }
        for (String name : stationen) {
            if (name == null || !name.matches(Jagdstation.MUSTER)
                    || name.length() > Jagdstation.HOECHSTE_SCHLUESSELLAENGE) {
                throw new IllegalArgumentException("\"" + name + "\" ist kein Stationsname.");
            }
        }
        return String.join(",", stationen);
    }

    /** Die Zeile zurueck in die Liste. */
    static List<String> ausZeile(String zeile) {
        return zeile == null || zeile.isBlank() ? List.of() : List.of(zeile.split(","));
    }
}
