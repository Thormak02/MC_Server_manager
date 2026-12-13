package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo laufende Auktionen stehen [12.12.2026, H44] - Tabelle {@code auktionen}, eine Zeile je
 * Auktion. Eine beendete Auktion wird GELOESCHT: Ihre Spur sind die Buchungen und das
 * Abholfach, nicht eine Zeile, die niemand mehr braucht.
 *
 * <p>Versprechen, die der {@code AuktionVertrag} fuer jede Umsetzung prueft:
 * <ul>
 *   <li>{@link #setzeGebot} und {@link #entferne} sind BEDINGT: Sie wirken nur, wenn
 *       Bieter und Gebot noch die erwarteten sind, und sagen mit {@code true}, dass sie
 *       gewirkt haben. Das ist die Erlaubnis, Geld zu bewegen - zwei Gebote auf denselben
 *       Stand bekommen nie beide ein {@code true}.</li>
 *   <li>Die Ablage entscheidet nie, was "jetzt" ist: Die Zeit kommt herein.</li>
 *   <li>Listen kommen nach Ende sortiert (das frueheste zuerst), bei gleichem Ende nach
 *       Kennung.</li>
 * </ul>
 */
public interface Auktionsablage {

    /** Schreibt eine neue Auktion. {@code false}, wenn die Kennung schon steht. */
    boolean lege(Auktion auktion);

    /** Die Auktion mit dieser Kennung, wenn sie (noch) laeuft. */
    Optional<Auktion> lies(UUID kennung);

    /**
     * Wie {@link #lies}, aber SPERREND ({@code FOR UPDATE}) - im Zug. Nach Ungewiss beim
     * Einstellen wartet das auf commit oder rollback des ersten Zugs; ein nicht sperrendes Lesen
     * saehe eine noch nicht festgeschriebene Zeile nicht [12.12.2026, H44 Behebung].
     */
    default Optional<Auktion> liesGesperrt(UUID kennung) {
        return lies(kennung);
    }

    /** Alle Auktionen - auch die abgelaufenen, die noch nicht abgerechnet sind. */
    List<Auktion> alle();

    /** Die Auktionen dieses Einstellers. */
    List<Auktion> vonEinsteller(UUID einsteller);

    /** Die Auktionen, auf die dieser Spieler zur Zeit am hoechsten bietet. */
    List<Auktion> mitGebotVon(UUID bieter);

    /** Die abgelaufenen Auktionen, hoechstens so viele - das frueheste Ende zuerst. */
    List<Auktion> faellig(Instant jetzt, int hoechstens);

    /**
     * Setzt das Hoechstgebot - nur, wenn die Zeile noch {@code alterBieter}/{@code altesGebot}
     * traegt ({@code null}/0 = noch kein Gebot).
     */
    boolean setzeGebot(UUID kennung, UUID alterBieter, long altesGebot, UUID neuerBieter,
                       long neuesGebot);

    /** Loescht die Zeile - nur, wenn sie noch {@code bieter}/{@code gebot} traegt. */
    boolean entferne(UUID kennung, UUID bieter, long gebot);

    /**
     * Die KOEPFE der laufenden Auktionen ({@code ende > jetzt}) fuer Listen und Menues - ohne
     * den Inhalt der Ware, eine Seite: {@code ab} uebersprungen, hoechstens {@code anzahl}
     * [12.12.2026, H44b, Prueferbefund]. {@code einsteller}/{@code bieter} schraenken ein,
     * {@code null} = jeder. Reihe wie bei den Listen.
     *
     * <p>Die Vorgabe geht ueber {@link #alle()} (Speicher); MariaDB fragt ohne {@code ware}
     * und mit LIMIT.
     */
    default List<Auktionskopf> koepfe(Instant jetzt, UUID einsteller, UUID bieter, int ab,
                                      int anzahl) {
        return alle().stream()
                .filter(a -> a.ende().isAfter(jetzt))
                .filter(a -> einsteller == null || einsteller.equals(a.einsteller()))
                .filter(a -> bieter == null || bieter.equals(a.bieter()))
                .skip(Math.max(0, ab)).limit(Math.max(0, anzahl))
                .map(Auktionskopf::von).toList();
    }

    /** Gemeinsame Pruefung der bedingten Schreibzugriffe. */
    static void pruefe(UUID kennung, UUID bieter, long gebot) {
        if (kennung == null) {
            throw new IllegalArgumentException("Ohne Kennung keine Auktion");
        }
        if ((bieter == null) != (gebot == 0L) || gebot < 0L) {
            throw new IllegalArgumentException("Bieter und Gebot gehoeren zusammen: "
                    + bieter + " / " + gebot);
        }
    }
}
