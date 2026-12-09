package de.freimarken.kern;

import java.util.Set;
import java.util.UUID;

/** Eine Steuersperre fuer Proben: gesperrt sind genau die genannten Spieler und Staedte. */
final class GesperrteSteuer implements Steuersperre {

    private final Set<UUID> spieler;
    private final Set<Long> staedte;

    private GesperrteSteuer(Set<UUID> spieler, Set<Long> staedte) {
        this.spieler = spieler;
        this.staedte = staedte;
    }

    static GesperrteSteuer spieler(UUID wer) {
        return new GesperrteSteuer(Set.of(wer), Set.of());
    }

    static GesperrteSteuer stadt(Parzelle stadt) {
        return new GesperrteSteuer(Set.of(), Set.of(stadt.id()));
    }

    @Override
    public boolean gesperrt(UUID wer) {
        return spieler.contains(wer);
    }

    @Override
    public boolean stadtGesperrt(Parzelle stadt) {
        return stadt != null && staedte.contains(stadt.id());
    }
}
