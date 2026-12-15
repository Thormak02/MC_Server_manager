package de.freimarken.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Abstand des Spielzeit-Zwischenstands [13.12.2026, H49] - Leser und Rechnung.
 *
 * <p>{@code zeit.zwischenstand-minuten}: In diesem Abstand geht der Stapel der Spielzeit
 * an einen eigenen Faden ({@link Spielzeitnebenzug}), damit ein Absturz hoechstens so viel
 * je Spieler kostet - auch bei einem Takt darueber und in der Sperre nach einem
 * Fehlschlag. 0 schaltet es ab (dann gilt, was im Absatz zu {@code zeit.takt-sekunden}
 * steht).
 *
 * <p>NUR BEIM START gelesen, wie der Takt: Ist der Takt laenger als der Abstand, wird der
 * EINE Zeitgeber der Spielzeit in Teilschlaege geteilt - ein Neuladen, das ihn neu stellte,
 * stellte einen zweiten.
 */
final class Zwischenstand {

    static final String PFAD = "zeit.zwischenstand-minuten";

    /** Ab Werk: fuenf Minuten [Nutzerentscheid 13.12.2026]. */
    static final long VORGABE_MINUTEN = 5L;

    /** Darueber ist es kein Zwischenstand mehr - eine Stunde. */
    static final long HOECHSTENS_MINUTEN = 60L;

    /**
     * Was gelesen wurde, worueber geklagt wird, und der Bericht - darin steht ein FEHLENDER
     * Schluessel im Wortlaut der Wirtschaftsliste ("... steht nicht in deiner config.yml").
     * Der {@code Vorgabeabgleich} laesst {@code zeit.*} aus (BLATT_GEMELDET), also meldet
     * dieser Leser es selbst - einmal, ohne Doppelhinweis (BahnF10Test).
     */
    record Ergebnis(long minuten, List<String> klagen, List<String> bericht) {
        Ergebnis {
            klagen = List.copyOf(klagen);
            bericht = List.copyOf(bericht);
        }

        /** Ob der Schluessel in der Datei fehlt. */
        boolean fehlt() {
            return !bericht.isEmpty();
        }
    }

    private Zwischenstand() {
    }

    /**
     * Liest den Abstand - wirft nie; eine unbrauchbare Zahl gibt die Vorgabe und eine Klage.
     * Ein FEHLENDER Schluessel (eine alte config.yml) gibt die Vorgabe ohne Klage, aber mit
     * {@link Ergebnis#fehlt()} - der Startbericht nennt es.
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        if (wurzel == null) {
            return new Ergebnis(VORGABE_MINUTEN, klagen, List.of());
        }
        // Ob die DATEI ihn hat - ohne die Vorgaben des Jars, die getConfig() mitbringt;
        // sonst faende dieser Leser nie ein Fehlen (dieselbe Frage wie
        // Wirtschaftsliste.nenneFehlende).
        Object roh = wurzel.contains(PFAD, true) ? wurzel.get(PFAD) : null;
        if (roh == null) {
            return new Ergebnis(VORGABE_MINUTEN, klagen, List.of(
                    Wirtschaftsliste.fehltText(PFAD, String.valueOf(VORGABE_MINUTEN))));
        }
        if (!(roh instanceof Integer) && !(roh instanceof Long)) {
            klagen.add("config.yml " + PFAD + ": \"" + roh + "\" ist keine ganze Zahl -"
                    + " es bleibt " + VORGABE_MINUTEN + ".");
            return new Ergebnis(VORGABE_MINUTEN, klagen, List.of());
        }
        long minuten = ((Number) roh).longValue();
        if (minuten < 0 || minuten > HOECHSTENS_MINUTEN) {
            klagen.add("config.yml " + PFAD + ": " + minuten + " liegt nicht zwischen 0 und "
                    + HOECHSTENS_MINUTEN + " - es bleibt " + VORGABE_MINUTEN + ".");
            return new Ergebnis(VORGABE_MINUTEN, klagen, List.of());
        }
        return new Ergebnis(minuten, klagen, List.of());
    }

    /**
     * In wie viele Teilschlaege der Takt geteilt wird: 1, solange er nicht laenger ist als
     * der Abstand (oder der Zwischenstand aus ist); sonst so viele, dass keiner laenger ist.
     * Takt 600 s und 5 min gibt 2 (alle 300 s), Takt 310 s gibt 2 (alle 155 s).
     */
    static int teileJeTakt(long taktSekunden, long minuten) {
        if (minuten <= 0) {
            return 1;
        }
        return (int) Math.max(1L, Math.ceilDiv(taktSekunden, minuten * 60L));
    }

    /**
     * Nach wie vielen Taktschlaegen ohne Schreibzug (Sperre) der Stapel an den Zug geht: so
     * viele, wie in den Abstand passen, mindestens einer. Takt 60 s und 5 min gibt 5.
     */
    static int schlaegeJeZug(long taktSekunden, long minuten) {
        if (minuten <= 0) {
            return 0;
        }
        return (int) Math.max(1L, (minuten * 60L) / taktSekunden);
    }
}
