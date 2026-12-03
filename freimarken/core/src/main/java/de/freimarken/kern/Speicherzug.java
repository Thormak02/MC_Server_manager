package de.freimarken.kern;

import java.util.function.Supplier;

/**
 * Der {@link Zug} ohne Datenbank: Er fuehrt die Tat einfach aus.
 *
 * <p>"Ganz oder gar nicht" haelt er NICHT: Wirft die Tat, bleibt stehen, was sie bis dahin
 * tat. Den Ablagen im Arbeitsspeicher kann dabei keine Verbindung abreissen - es braucht
 * schon einen Programmfehler, und ein Neustart wirft hier ohnehin alles weg.
 */
public final class Speicherzug implements Zug {

    private final ThreadLocal<Boolean> laeuft = ThreadLocal.withInitial(() -> false);

    @Override
    public <T> T fuehreAus(Supplier<T> tat) {
        if (laeuft.get()) {
            // Wie in der Datenbank: Sonst waere ein geschachtelter Zug in jeder Probe gruen
            // und im Betrieb jedes Mal rot.
            throw new IllegalStateException("Auf diesem Faden laeuft schon ein Zug");
        }
        laeuft.set(true);
        try {
            return tat.get();
        } finally {
            laeuft.remove();
        }
    }
}
