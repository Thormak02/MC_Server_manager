package de.freimarken.kern;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Der Beleg, dass eine Bestellung freigeschaltet ist - eine Zeile in
 * {@code freischaltungen} (Plan 12b.7, Vertrag 9).
 *
 * <p><b>Der Beleg ist der Riegel gegen doppeltes Gold.</b> Der Manager kann einen Befehl
 * wiederholen (Neustart, verlorene Antwortzeile); die Bestellnummer ist der
 * Hauptschluessel, und eine zweite Freischaltung derselben Bestellung findet ihren Beleg
 * schon vor. Der Manager liest den Ausgang ueber diese Tabelle und nicht ueber die
 * Antwortzeile.
 *
 * @param bestellung die Bestellnummer der Spielerseite, {@code FM-} und acht Zeichen
 * @param art        Goldmark auf ein Konto oder ein Gutschein zum Weitergeben
 * @param spieler    der Empfaenger bei {@link Art#GOLD}; {@code null} beim Gutschein
 * @param codeHash   der Hash des Codes bei {@link Art#GUTSCHEIN}; {@code null} bei Gold.
 *                   Der Klartext steht nirgends - der Manager leitet ihn jederzeit neu ab
 * @param goldmark   wie viel, immer positiv
 * @param am         wann - von aussen, die Ablage hat keine Uhr
 */
public record Freischaltbeleg(String bestellung, Art art, UUID spieler, String codeHash,
                              long goldmark, Instant am) {

    /** Das Vorwort jeder Bestellnummer. */
    public static final String VORWORT = "FM-";

    /** Wie viele Zeichen nach dem Vorwort folgen. */
    public static final int NUMMERNLAENGE = 8;

    /** Was freigeschaltet wurde - der Wert steht als Schluessel in der Spalte art. */
    public enum Art {

        /** Goldmark direkt auf das Konto des Empfaengers. */
        GOLD,

        /** Ein Gutschein - Goldmark erst, wenn jemand den Code einloest. */
        GUTSCHEIN;

        /** Wie die Art in der Datenbank steht - klein, ASCII. */
        public String schluessel() {
            return name().toLowerCase(Locale.ROOT);
        }

        /**
         * Die Art zu einem Schluessel aus der Datenbank.
         *
         * @throws IllegalStateException bei einem unbekannten Schluessel - eine Zeile,
         *                               die niemand kennt, ist nicht lesbar, sondern
         *                               falsch lesbar
         */
        public static Art ausSchluessel(String text) {
            for (Art art : values()) {
                if (art.schluessel().equals(text)) {
                    return art;
                }
            }
            throw new IllegalStateException("Unbekannte Freischaltart in der Datenbank: "
                    + text);
        }
    }

    public Freischaltbeleg {
        if (!istBestellnummer(bestellung)) {
            throw new IllegalArgumentException("Keine Bestellnummer: erwartet wird "
                    + VORWORT + " und " + NUMMERNLAENGE + " Zeichen aus "
                    + Verknuepfcode.ALPHABET);
        }
        if (art == null || am == null) {
            throw new IllegalArgumentException("Art und Zeitpunkt sind Pflicht; die"
                    + " Ablage hat keine eigene Uhr");
        }
        if (goldmark <= 0L) {
            throw new IllegalArgumentException("Eine Freischaltung ueber " + goldmark
                    + " Goldmark ist keine");
        }
        switch (art) {
            case GOLD -> {
                if (spieler == null || codeHash != null) {
                    throw new IllegalArgumentException("Gold geht an einen Spieler und"
                            + " traegt keinen Code");
                }
            }
            case GUTSCHEIN -> {
                if (spieler != null || !Gutscheincode.istHash(codeHash)) {
                    // Hier und nicht erst in der Datenbank: Ein Klartext an dieser
                    // Stelle waere genau das, was nie gespeichert werden darf.
                    throw new IllegalArgumentException("Ein Gutschein traegt den Hash"
                            + " seines Codes und keinen Spieler");
                }
            }
        }
    }

    /** Ein Beleg ueber Goldmark auf ein Konto. */
    public static Freischaltbeleg gold(String bestellung, UUID spieler, long goldmark,
                                       Instant am) {
        return new Freischaltbeleg(bestellung, Art.GOLD, spieler, null, goldmark, am);
    }

    /** Ein Beleg ueber einen Gutschein. */
    public static Freischaltbeleg gutschein(String bestellung, String codeHash,
                                            long goldmark, Instant am) {
        return new Freischaltbeleg(bestellung, Art.GUTSCHEIN, null, codeHash, goldmark,
                am);
    }

    /**
     * Ob dieser Text eine Bestellnummer ist - {@code FM-} und acht Zeichen aus dem
     * Alphabet der Codes.
     *
     * <p>Streng und nicht "irgendein Wort bis sechzehn Zeichen": Die Nummer kommt ueber
     * die Konsole, und dort steht nur, was eine gepruefte Form hat.
     */
    public static boolean istBestellnummer(String text) {
        if (text == null || text.length() != VORWORT.length() + NUMMERNLAENGE
                || !text.startsWith(VORWORT)) {
            return false;
        }
        for (int i = VORWORT.length(); i < text.length(); i++) {
            if (Verknuepfcode.ALPHABET.indexOf(text.charAt(i)) < 0) {
                return false;
            }
        }
        return true;
    }
}
