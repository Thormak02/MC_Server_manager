package de.freimarken.paper;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Die Wartesperre des Wappenmeisters [09.12.2026, A20]: Riss die Goldkasse beim Banner, ist
 * vielleicht gebucht - ein zweiter Versuch gleich danach koennte doppelt zahlen. So lange
 * nimmt der Wappenmeister keinen Banner-Kauf dieses Spielers an. Die Frist ist die des
 * Schmieds ({@link SchmiedBefehle#UNGEWISS_SPERRE_MS}), nicht abgeschrieben.
 *
 * <p>Bewusst ohne Vergessen beim Ausloggen: Weggehen hebt die Sperre nicht auf (wie beim
 * Schmied). Die Zeit kommt herein (Millisekunden), damit die Probe sie stellen kann.
 */
final class Wappensperre {

    private final LongSupplier uhr;
    private final Consumer<String> klage;
    /** Bis wann ein Spieler warten muss (Millisekunden der Uhr). */
    private final Map<UUID, Long> bis = new ConcurrentHashMap<>();

    /**
     * @param uhr   die Zeit in Millisekunden
     * @param klage eine Zeile ins Protokoll - je ungewisser Zahlung genau eine
     */
    Wappensperre(LongSupplier uhr, Consumer<String> klage) {
        this.uhr = Objects.requireNonNull(uhr, "uhr");
        this.klage = Objects.requireNonNull(klage, "klage");
    }

    /**
     * Eine ungewisse Zahlung: die Frist beginnt, und EINE Protokollzeile nennt Tat, Preis
     * und Fehlertyp - das Team erstattet ohne Suche.
     *
     * @param was    die Tat samt Preis, zum Beispiel "Banner 7 Goldmark"
     * @param fehler was die Kasse geworfen hat
     */
    void ungewiss(UUID spieler, String was, Throwable fehler) {
        bis.put(spieler, uhr.getAsLong() + SchmiedBefehle.UNGEWISS_SPERRE_MS);
        klage.accept("Wappenrolle: " + was + " fuer " + spieler
                + " - ungewiss, ob abgebucht ist (" + fehler.getClass().getSimpleName()
                + "); " + SchmiedBefehle.UNGEWISS_SPERRE_MS / 1_000L + " s gesperrt");
    }

    /** Die Sekunden bis zum Ende der Sperre, aufgerundet - 0 heisst frei. */
    long rest(UUID spieler) {
        Long ende = bis.get(spieler);
        if (ende == null) {
            return 0L;
        }
        long rest = ende - uhr.getAsLong();
        if (rest > 0L) {
            return (rest + 999L) / 1_000L;
        }
        bis.remove(spieler, ende);
        return 0L;
    }
}
