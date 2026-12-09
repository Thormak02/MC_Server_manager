package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Werbungen liegen [07.12.2026, C4]. Jede Aenderung ist bedingt auf den gelesenen
 * Stand und gehoert in denselben Zug wie die Buchung dahinter. Entfernen und Verlaengern
 * nennen die Kennung UND eine Bedingung, denn die AUTO_INCREMENT-Nummer kommt nach einem
 * Neustart wieder.
 */
public interface Werbeablage {

    /** Die laufenden Werbungen einer Art (nicht entfernt, {@code bis} nach jetzt), nach id. */
    List<Werbung> laufende(String art, Instant jetzt);

    /** Legt eine Werbung an - mit ihrer neuen id. */
    Werbung lege(Werbung neu);

    /**
     * Verlaengert: {@code bis} und {@code bezahlt} neu, NUR wenn die Zeile noch die gelesene
     * ist (gleicher Spieler, gleiches {@code bis}, nicht entfernt).
     */
    boolean verlaengere(Werbung alt, Instant neuBis, long neuBezahlt);

    /** Entfernt (Team) - nur eine Zeile der Art {@code art}, die noch steht. */
    boolean entferne(long id, String art, UUID team);

    /** Loescht Zeilen, die vor {@code vor} abgelaufen sind. @return wie viele */
    int raeumeAb(Instant vor);
}
