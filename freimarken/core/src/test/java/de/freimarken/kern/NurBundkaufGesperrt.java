package de.freimarken.kern;

import java.util.UUID;

/**
 * Eine Steuersperre fuer Verhaltensproben [08.12.2026, F4]: {@code gesperrt} und
 * {@code stadtGesperrt} sind IMMER falsch, nur {@code bundkaufGesperrt} ist fuer den
 * genannten Spieler wahr. Ein Buch, das die falsche Frage stellt, faellt damit auf -
 * {@link GesperrteSteuer} sagt bei beiden Fragen ja und saehe es nicht.
 */
final class NurBundkaufGesperrt implements Steuersperre {

    private final UUID spieler;

    NurBundkaufGesperrt(UUID spieler) {
        this.spieler = spieler;
    }

    @Override
    public boolean gesperrt(UUID wer) {
        return false;
    }

    @Override
    public boolean stadtGesperrt(Parzelle stadt) {
        return false;
    }

    @Override
    public boolean bundkaufGesperrt(UUID wer) {
        return spieler.equals(wer);
    }
}
