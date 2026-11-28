package de.freimarken.kern;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

/**
 * Die Form des Verknuepfungscodes - ziehen, zeigen, hashen (Schritt 17, Plan 12b.2).
 *
 * <p><b>Diese Klasse ist die Haelfte einer Absprache.</b> Die Spielerseite ist ein
 * eigenes Programm in einer anderen Sprache und rechnet denselben Hash aus dem, was der
 * Spieler tippt. Plugin und Seite setzen darum GENAU dieselbe Festlegung um:
 *
 * <ul>
 *   <li>Alphabet: die 32 Zeichen von {@link #ALPHABET} - Ziffern ohne 0 und 1,
 *       Grossbuchstaben ohne I und O. Was sich verwechseln laesst, fehlt.</li>
 *   <li>Acht Zeichen ({@link #LAENGE}), gezeigt als {@code XXXX-XXXX}.</li>
 *   <li>Gespeichert wird SHA-256 ueber die acht Zeichen in Grossbuchstaben OHNE Strich,
 *       als ASCII-Bytes, hexadezimal in Kleinbuchstaben - 64 Zeichen.</li>
 *   <li>Eingabe: Leerzeichen und Striche weg, in Grossbuchstaben; sind es danach nicht
 *       genau acht Zeichen aus dem Alphabet, ist sie ungueltig.</li>
 * </ul>
 *
 * <p>Ein festes Beispiel halten beide Seiten in ihren Proben: {@code "ABCD-2345"} ergibt
 * den Hash von {@code "ABCD2345"}. Weicht eine Seite ab, passt kein Code mehr, und das
 * merkt man erst, wenn sich niemand verknuepfen kann.
 *
 * <p><b>Der Zufall kommt als Naht herein</b> ({@link Zufall}). Im Betrieb steht dahinter
 * ein {@code SecureRandom} - ein vorhersagbarer Code waere ein Zugang zum Konto eines
 * anderen. In der Probe steht ein fester Wert, damit der gezogene Code bekannt ist.
 */
public final class Verknuepfcode {

    /**
     * Die 32 erlaubten Zeichen, in fester Reihenfolge.
     *
     * <p>Die Reihenfolge ist Teil der Absprache NICHT - die Seite prueft nur, ob ein
     * Zeichen dazugehoert. Sie ist Teil der Probe: Ein fester Zufall ergibt nur dann
     * einen bekannten Code, wenn die Zeichen an festen Stellen stehen.
     */
    public static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    /** Wie viele Zeichen ein Code hat - ohne den Strich. */
    public static final int LAENGE = 8;

    /** Wie lang ein Hash ist: SHA-256 hexadezimal. */
    public static final int HASHLAENGE = 64;

    /**
     * Woher die Zeichen kommen.
     *
     * <p>Eine Naht und kein {@code Random}-Feld: Im Betrieb steht dahinter
     * {@code SecureRandom::nextInt}, in der Probe eine feste Folge.
     */
    public interface Zufall {

        /** Eine Zahl von 0 bis ausschliesslich {@code grenze}. */
        int naechste(int grenze);
    }

    private Verknuepfcode() {
    }

    /**
     * Zieht einen neuen Code - acht Zeichen ohne Strich.
     *
     * @throws IllegalStateException wenn der Zufall eine Zahl ausserhalb der Grenze
     *                               liefert; ein stilles Abschneiden wuerde einzelne
     *                               Zeichen haeufiger machen als andere
     */
    public static String ziehe(Zufall zufall) {
        if (zufall == null) {
            throw new IllegalArgumentException("Ohne Zufall gibt es keinen Code");
        }
        StringBuilder code = new StringBuilder(LAENGE);
        for (int i = 0; i < LAENGE; i++) {
            int stelle = zufall.naechste(ALPHABET.length());
            if (stelle < 0 || stelle >= ALPHABET.length()) {
                throw new IllegalStateException("Der Zufall lieferte " + stelle
                        + ", erlaubt sind 0 bis " + (ALPHABET.length() - 1) + ".");
            }
            code.append(ALPHABET.charAt(stelle));
        }
        return code.toString();
    }

    /**
     * Was der Spieler liest: {@code XXXX-XXXX}.
     *
     * <p>Der Strich ist nur Anzeige - er macht acht Zeichen lesbar und abtippbar. In den
     * Hash geht er nicht ein.
     */
    public static String anzeige(String code) {
        String rein = normalisiere(code).orElseThrow(() -> new IllegalArgumentException(
                "Kein gueltiger Code - erwartet werden " + LAENGE + " Zeichen aus "
                        + ALPHABET));
        return rein.substring(0, LAENGE / 2) + "-" + rein.substring(LAENGE / 2);
    }

    /**
     * Eine Eingabe in die Form, die gehasht wird - oder leer, wenn sie keine ist.
     *
     * <p>Genau die Regel der Absprache: Leerzeichen und Striche entfernen, in
     * Grossbuchstaben, dann genau {@link #LAENGE} Zeichen aus dem {@link #ALPHABET}.
     * Eine 0 oder ein O werden NICHT in etwas Erlaubtes umgebogen - die Seite tut es
     * auch nicht, und zwei verschiedene Umbiegungen ergaeben zwei Hashes.
     */
    public static Optional<String> normalisiere(String eingabe) {
        if (eingabe == null) {
            return Optional.empty();
        }
        String rein = eingabe.replace(" ", "").replace("-", "")
                .toUpperCase(Locale.ROOT);
        if (rein.length() != LAENGE) {
            return Optional.empty();
        }
        for (int i = 0; i < rein.length(); i++) {
            if (ALPHABET.indexOf(rein.charAt(i)) < 0) {
                return Optional.empty();
            }
        }
        return Optional.of(rein);
    }

    /**
     * Der Hash, wie er in {@code verknuepfcodes.code_hash} steht.
     *
     * <p>SHA-256 ueber die normalisierten acht Zeichen als ASCII, hexadezimal in
     * Kleinbuchstaben. Ein Code mit Strich ergibt denselben Hash wie ohne.
     *
     * @throws IllegalArgumentException wenn {@code code} kein gueltiger Code ist
     */
    public static String hash(String code) {
        String rein = normalisiere(code).orElseThrow(() -> new IllegalArgumentException(
                "Kein gueltiger Code - erwartet werden " + LAENGE + " Zeichen aus "
                        + ALPHABET));
        try {
            byte[] summe = MessageDigest.getInstance("SHA-256")
                    .digest(rein.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(summe);
        } catch (NoSuchAlgorithmException fehlt) {
            // Jede Java-Laufzeit muss SHA-256 kennen; fehlt es, ist die Laufzeit kaputt
            // und nicht der Code.
            throw new IllegalStateException("Diese Java-Laufzeit kennt kein SHA-256",
                    fehlt);
        }
    }

    /** Ob dieser Text die Form eines gespeicherten Hashes hat - 64 Zeichen 0-9 und a-f. */
    public static boolean istHash(String text) {
        return text != null && text.length() == HASHLAENGE
                && text.chars().allMatch(z -> (z >= '0' && z <= '9')
                        || (z >= 'a' && z <= 'f'));
    }
}
