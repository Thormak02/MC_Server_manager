package de.freimarken.kern;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Die Arten der passiven Fertigkeits-Faehigkeiten [11.12.2026, C39] - die Arten sind
 * Programm, die ZUORDNUNG zu Beruf, Freischaltstufe, Chance und Materialien steht in der
 * config.yml ({@code fertigkeiten.berufe.<beruf>}, je Beruf eine Liste).
 *
 * <p>Abgrenzung zu {@link Faehigkeitsart}: jene sind AKTIVE Faehigkeiten mit Abklingzeit an
 * gekauften Berufsstufen (Ganzer Stamm, Aderabbau, Tiefseefang, Saubere Beute ...). Eine
 * Fertigkeit wirkt von selbst mit einer Chance, die mit der Fertigkeitsstufe waechst.
 */
public enum Fertigkeitsart {

    /**
     * Doppelter Ertrag: der Abbau, die Ernte oder der Fang zaehlt doppelt - nur fuer die
     * Taetigkeiten, an denen die Wirkung gebaut ist (Block faellt, Fang kommt an).
     */
    DOPPELTER_ERTRAG("doppelter-ertrag",
            Set.of(Taetigkeit.ABBAUEN, Taetigkeit.ERNTEN, Taetigkeit.FISCHEN), true),

    /**
     * Reiche Beute [13.12.2026, P44]: ein erlegtes Wesen gibt EIN Stueck mehr eines schon
     * fallenden Drops der Liste {@code beute} - nie eine Verdopplung (Getragenes und
     * Aufgesammeltes faellt mit). Der Wurf faellt am Toeten-Hoerer, nicht an der Zaehlstelle;
     * eine aktive Saubere Beute geht vor.
     */
    REICHE_BEUTE("reiche-beute", Set.of(Taetigkeit.TOETEN), false);

    private final String schluessel;
    private final Set<Taetigkeit> taetigkeiten;
    private final boolean wurfAnDerZaehlstelle;

    Fertigkeitsart(String schluessel, Set<Taetigkeit> taetigkeiten,
                   boolean wurfAnDerZaehlstelle) {
        this.schluessel = schluessel;
        this.taetigkeiten = Set.copyOf(taetigkeiten);
        this.wurfAnDerZaehlstelle = wurfAnDerZaehlstelle;
    }

    /**
     * Ob der Wurf an der Zaehlstelle des Lohns faellt (doppelter Ertrag) - sonst an der
     * Wirkstelle der Art (Reiche Beute: Toeten-Hoerer). Genau ein Wurf je Tat.
     */
    public boolean wurfAnDerZaehlstelle() {
        return wurfAnDerZaehlstelle;
    }

    /** Der Name in der config.yml. */
    public String schluessel() {
        return schluessel;
    }

    /** Ob die Art an dieser Taetigkeit wirkt. */
    public boolean wirktBei(Taetigkeit taetigkeit) {
        return taetigkeiten.contains(taetigkeit);
    }

    /** Die Art zu einem Namen aus der Datei. */
    public static Optional<Fertigkeitsart> von(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String klein = name.trim().toLowerCase(Locale.ROOT);
        for (Fertigkeitsart a : values()) {
            if (a.schluessel.equals(klein)) {
                return Optional.of(a);
            }
        }
        return Optional.empty();
    }
}
