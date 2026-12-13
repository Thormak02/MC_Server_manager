package de.freimarken.kern;

/**
 * Die AUSLOESE-ENTSCHEIDUNG eines Bausteins [12.12.2026, Q45] - rein, ohne Bukkit: Die
 * Wirkung (Partikel, Geschoss, Gefolge) ist eine duenne Schicht im Paper-Modul, OB sie
 * jetzt feuert, steht hier und ist pruefbar.
 *
 * <p>Gemeinsame Felder jeder Bausteinzeile: {@code alle-sekunden} (Abstand), {@code
 * ab-leben-prozent} (erst bei diesem Lebensanteil oder darunter), {@code einmal} (nur ein
 * einziges Mal je Kampf).
 */
public final class Bausteintakt {

    private Bausteintakt() {
    }

    /**
     * Ob der Baustein jetzt feuert.
     *
     * @param jetztMs        die Uhr in Millisekunden
     * @param letzteMs       wann er zuletzt feuerte, oder -1 fuer nie
     * @param lebenProzent   das Leben des Gegners in Prozent seines Hoechstlebens
     */
    public static boolean faellig(long jetztMs, long letzteMs, Gegnerwerte.Baustein b,
                                  double lebenProzent) {
        if (lebenProzent > b.abLebenProzent()) {
            return false;
        }
        if (letzteMs >= 0L && b.einmal()) {
            return false;
        }
        if (letzteMs < 0L) {
            return true;
        }
        return jetztMs - letzteMs >= Math.max(1, b.alleSekunden()) * 1000L;
    }
}
