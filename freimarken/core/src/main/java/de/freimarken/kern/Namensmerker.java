package de.freimarken.kern;

import java.util.UUID;

/**
 * Wer schon einmal einen Namen gesetzt hat [08.12.2026, J7-Rest, Nutzerentscheidung]: Der
 * erste Name ist EINMAL je Spieler und Art frei - nicht je Mietvertrag oder Insel. Der
 * Merker ueberlebt das Raeumen des Ladens und den Verlust der Insel; geschrieben wird er im
 * selben Zug wie der Name.
 */
public interface Namensmerker {

    /** Ob dieser Spieler fuer diese Art schon einen Namen gesetzt hat. Wirft bei stummer Ablage. */
    boolean hatSchon(UUID spieler, Umbenennung.Was was);

    /** Merkt den gesetzten Namen - mehrfach gerufen bleibt es EINE Zeile. */
    void merke(UUID spieler, Umbenennung.Was was);
}
