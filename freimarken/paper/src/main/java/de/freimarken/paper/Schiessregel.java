package de.freimarken.paper;

/**
 * Wie der Schiessstand zaehlt - aus {@code rennen.schiessen} der {@code config.yml}
 * [06.12.2026].
 *
 * <p>{@code fest}: jede Scheibe zaehlt, in beliebiger Reihenfolge. {@code klapp}: immer
 * leuchtet EINE zufaellige noch offene Scheibe {@code fenster-sekunden} lang auf, nur sie
 * zaehlt; ein Treffer auf eine dunkle Scheibe oder daneben kostet
 * {@code fehlschuss-strafe-sekunden}.
 *
 * @param klapp    ob die Klappscheiben gelten
 * @param fensterMs so lange leuchtet eine Scheibe
 * @param strafeMs  so viel kostet ein Fehlschuss
 */
record Schiessregel(boolean klapp, long fensterMs, long strafeMs) {

    /** Die Modi in der Datei. */
    static final String FEST = "fest";
    static final String KLAPP = "klapp";

    /** Ohne Datei und in den Proben: wie bisher, jede Scheibe zaehlt. */
    static final Schiessregel OHNE_KLAPP = new Schiessregel(false, 3_000L, 2_000L);

    /** Die ausgelieferte Datei: Klappscheiben, 3 Sekunden, 2 Strafsekunden. */
    static final Schiessregel VORGABE = new Schiessregel(true, 3_000L, 2_000L);

    Schiessregel {
        if (fensterMs < 500L || fensterMs > 60_000L || strafeMs < 0L || strafeMs > 600_000L) {
            throw new IllegalArgumentException("Das Fenster liegt zwischen 0,5 und 60"
                    + " Sekunden, die Strafe zwischen 0 und 600 Sekunden");
        }
    }
}
