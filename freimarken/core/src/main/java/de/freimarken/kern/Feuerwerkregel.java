package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/**
 * Ob das Beitrittsfeuerwerk eines Spielers JETZT zuendet (Plan 15 Zeile 18a).
 *
 * <p><b>Gefragt wird beim Zuenden und nicht beim Beitritt:</b> Zwischen beiden liegen die
 * Ticks aus {@code verzoegerung-ticks}, und in der Zeit kann der Spieler heimgeholt worden
 * sein, in den Zuschauermodus gewechselt haben oder wieder gegangen sein. Was in diese
 * Zeit oder in eine Pause faellt, entfaellt - nachgeholt wird nichts.
 *
 * <p><b>Zwei Drosseln:</b> {@code pause-minuten} je Spieler gegen das Ab- und Anmelden im
 * Kreis, {@code abstand-sekunden} fuer alle zusammen gegen eine Welle nach einem Neustart,
 * wenn alle zugleich zurueckkommen.
 *
 * <p><b>Die Uhr ist die Wanduhr</b> und kann zurueckspringen. Ein Zeitpunkt in der
 * ZUKUNFT gilt darum als abgelaufen: Sonst sperrte eine um eine Stunde zurueckgestellte
 * Uhr jedes Feuerwerk fuer eine Stunde und die Pause dazu. Danach zaehlt die Drossel ab
 * dem neuen Zuenden wieder richtig.
 */
public final class Feuerwerkregel {

    private Feuerwerkregel() {
    }

    /**
     * Ob das Feuerwerk jetzt zuendet.
     *
     * @param lage         wo er steht und ob ihn jemand sieht
     * @param jetzt        die Uhr
     * @param letzteSeine  wann SEIN letztes Feuerwerk zuendete - leer, wenn keines (oder
     *                     keines, das noch zaehlt)
     * @param letzteAller  wann das letzte Feuerwerk IRGENDEINES Spielers zuendete
     * @param werte        die Werte des Feuerwerks, die GELTEN
     * @param welten       die SCHLUESSEL zu {@code werte.welten()}
     */
    public static boolean zuende(Effektlage lage, Instant jetzt, Optional<Instant> letzteSeine,
                                 Optional<Instant> letzteAller,
                                 Kosmetikwerte.Feuerwerkwerte werte, Set<String> welten) {
        if (!lage.erlaubtIn(welten)) {
            return false;
        }
        if (letzteSeine.isPresent() && !pauseUm(letzteSeine.get(), jetzt, werte)) {
            return false;
        }
        return letzteAller.isEmpty() || abgelaufen(letzteAller.get(), jetzt,
                Duration.ofSeconds(werte.abstandSekunden()));
    }

    /**
     * Ob die Pause nach einem Feuerwerk um ist - dann zaehlt es fuer niemanden mehr.
     *
     * <p>Oeffentlich, weil die Wache damit ihre Karte stutzt: Die wird beim Verlassen NICHT
     * geleert, denn das Wieder-Anmelden ist genau der Fall, den sie abfangen soll. Ohne
     * Stutzen wuechse sie mit jedem, der je ein Feuerwerk hatte.
     */
    public static boolean pauseUm(Instant letzte, Instant jetzt,
                                  Kosmetikwerte.Feuerwerkwerte werte) {
        return abgelaufen(letzte, jetzt, Duration.ofMinutes(werte.pauseMinuten()));
    }

    /**
     * Ob seit {@code letzte} mindestens {@code dauer} vergangen ist.
     *
     * <p>Als Dauer verglichen und nicht in ganzen Minuten: Eine abgeschnittene Zahl liesse
     * eine Pause von 30 Minuten schon nach 29 Minuten und 59 Sekunden enden.
     */
    private static boolean abgelaufen(Instant letzte, Instant jetzt, Duration dauer) {
        Duration seit = Duration.between(letzte, jetzt);
        return seit.isNegative() || seit.compareTo(dauer) >= 0;
    }
}
