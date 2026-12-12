package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Eine Zeile im Truhenbuch: ein Spieler hat in einen Behaelter etwas eingelegt oder
 * aus ihm etwas entnommen [12.12.2026, G42].
 *
 * <p><b>Eine Zeile je Oeffnen und Ware, nicht je Klick.</b> Die Wache vergleicht den
 * Inhalt beim Oeffnen mit dem beim Schliessen; zehn Klicks mit Diamanten werden eine
 * Zeile mit der Summe. {@code menge} ist darum vorzeichenbehaftet: positiv heisst
 * eingelegt, negativ entnommen, null gibt es nicht.
 *
 * <p>{@code ware} ist der lesbare Schluessel ({@code minecraft:diamond}),
 * {@code gestalt} das ganze Exemplar (Base64, eine Einheit) - der Rueckweg legt
 * GENAU dieses Exemplar zurueck bzw. nimmt nur gleiche Exemplare heraus, nie "irgend
 * einen Diamanten" (Lehre "Nie nach ART zurueckholen").
 */
public record Truhenzeile(long id, Instant zeitpunkt, UUID spieler, Blockort ort,
                          String ware, String gestalt, int menge) {

    /** Die Nummer einer Zeile, die noch nicht geschrieben ist. */
    public static final long OHNE_NUMMER = 0L;

    public Truhenzeile {
        if (id < OHNE_NUMMER) {
            throw new IllegalArgumentException("Eine Zeilennummer ist nie negativ: " + id);
        }
        if (zeitpunkt == null || spieler == null || ort == null) {
            throw new IllegalArgumentException("Zeitpunkt, Spieler und Ort sind Pflicht");
        }
        if (ware == null || ware.isBlank()) {
            throw new IllegalArgumentException("Eine Truhenzeile ohne Ware");
        }
        if (gestalt == null || gestalt.isBlank()) {
            throw new IllegalArgumentException("Eine Truhenzeile ohne Gestalt - ohne sie"
                    + " liesse sie sich nicht zurueckrollen");
        }
        if (menge == 0) {
            throw new IllegalArgumentException("Eine Truhenzeile ohne Menge ist keine"
                    + " Bewegung");
        }
    }

    /** Eine neue, noch nicht geschriebene Zeile. */
    public static Truhenzeile neu(Instant zeitpunkt, UUID spieler, Blockort ort,
                                  String ware, String gestalt, int menge) {
        return new Truhenzeile(OHNE_NUMMER, zeitpunkt, spieler, ort, ware, gestalt,
                menge);
    }

    /** Dieselbe Zeile mit der Nummer, die die Ablage vergeben hat. */
    public Truhenzeile mitNummer(long vergeben) {
        if (vergeben < 1L) {
            throw new IllegalArgumentException("Eine vergebene Nummer beginnt bei 1: "
                    + vergeben);
        }
        return new Truhenzeile(vergeben, zeitpunkt, spieler, ort, ware, gestalt, menge);
    }

    /**
     * Vorsatz vor {@code ware}, wenn die Zuordnung unsicher ist [G42-Behebung]: Waehrend
     * die Ansicht offen war, hat noch etwas anderes den Inhalt bewegt (zweiter
     * Betrachter, Trichter, Ofen, Kistenshop ...). Solche Entnahmen legt der Rueckweg nie
     * zurueck - er meldet sie nur. Ohne Schemaaenderung, darum im Warenschluessel.
     */
    public static final String UNSICHER = "unsicher:";

    /** Der Warenschluessel mit der Marke "unsicher" (einmal, nie doppelt). */
    public static String unsicher(String ware) {
        return ware.startsWith(UNSICHER) ? ware : UNSICHER + ware;
    }

    /** {@code true}, wenn die Zuordnung dieser Zeile unsicher ist. */
    public boolean unsicher() {
        return ware.startsWith(UNSICHER);
    }

    /** {@code true}, wenn eingelegt; {@code false}, wenn entnommen. */
    public boolean eingelegt() {
        return menge > 0;
    }
}
