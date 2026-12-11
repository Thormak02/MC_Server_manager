package de.freimarken.kern;

import java.time.Instant;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Das Buch der Verbrauchsware [10.12.2026, A28, A7 Stufe 1] - duenn: es reicht an die
 * {@link Vorratsablage} weiter und gibt ihr die Uhr. Ein Fehler des Speichers geht hinaus
 * (der Aufrufer entscheidet, was der Spieler hoert); gebucht wird hier nichts - Kauf und
 * Goldmark kommen mit Stufe 2.
 */
public final class Vorratsbuch {

    private final Vorratsablage ablage;
    private final Supplier<Instant> uhr;

    public Vorratsbuch(Vorratsablage ablage, Supplier<Instant> uhr) {
        this.ablage = Objects.requireNonNull(ablage, "ablage");
        this.uhr = Objects.requireNonNull(uhr, "uhr");
    }

    /** Die Ladungen dieses Traegers fuer diese Art - 0, wenn er keine hat. */
    public int ladungen(UUID traeger, Vorratsart art) {
        return ablage.gib(traeger, art);
    }

    /**
     * Legt Ladungen (mehr als 0) dazu; der neue Bestand. Die Mengenregel prueft die Ablage
     * selbst ({@link Vorratsablage#pruefeMenge}) - hier kein zweiter Riegel.
     */
    public int fuegeHinzu(UUID traeger, Vorratsart art, int mehr) {
        return ablage.fuegeHinzu(traeger, art, mehr, uhr.get());
    }

    /**
     * Legt Ladungen nur bis zum Deckel dazu [35j-2] - siehe
     * {@link Vorratsablage#fuegeHinzuHoechstens}. Leer: nichts gelegt.
     */
    public OptionalInt fuegeHinzuHoechstens(UUID traeger, Vorratsart art, int mehr,
                                            int hoechst) {
        return ablage.fuegeHinzuHoechstens(traeger, art, mehr, hoechst, uhr.get());
    }

    /** Ob der Schalter dieses Traegers fuer diese Art an ist [A33]; die Vorgabe ist an. */
    public boolean schalterAn(UUID traeger, Vorratsart art) {
        return ablage.schalterAn(traeger, art);
    }

    /** Setzt den Schalter [A33]; die Ladungen bleiben. */
    public void schalte(UUID traeger, Vorratsart art, boolean an) {
        ablage.schalte(traeger, art, an);
    }

    /** Nimmt eine Ladung; {@code true} genau dann, wenn eine genommen wurde. */
    public boolean verbrauche(UUID traeger, Vorratsart art) {
        return ablage.verbrauche(traeger, art, uhr.get());
    }
}
