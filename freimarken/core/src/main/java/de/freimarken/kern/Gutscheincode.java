package de.freimarken.kern;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Die Form des Gutscheincodes - normalisieren und hashen (Plan 12b.7, Vertrag 9 und 10).
 *
 * <p><b>Diese Klasse ist die Haelfte einer Absprache.</b> Der Manager zieht den Code
 * (HMAC aus der Bestellnummer), hasht ihn und schickt dem Plugin NUR den Hash; das
 * Plugin hasht, was der Spieler bei {@code /gutschein} tippt, und sucht danach. Beide
 * setzen darum GENAU dieselbe Festlegung um:
 *
 * <ul>
 *   <li>Alphabet: dieselben 32 Zeichen wie beim Verknuepfungscode
 *       ({@link Verknuepfcode#ALPHABET}) - was sich verwechseln laesst, fehlt.</li>
 *   <li>Sechzehn Zeichen ({@link #LAENGE}), gezeigt als vier Vierergruppen mit
 *       Strich. Die Anzeige baut der Manager; das Plugin zeigt den Code nie.</li>
 *   <li>Gehasht wird SHA-256 ueber die sechzehn Zeichen in Grossbuchstaben OHNE Strich
 *       und ohne Leerzeichen, als ASCII-Bytes, hexadezimal in Kleinbuchstaben.</li>
 * </ul>
 *
 * <p><b>Sechzehn und nicht acht Zeichen wie beim Verknuepfungscode.</b> Ein Hash ohne
 * Salz ueber 2^40 Codes ist in Minuten durchprobiert; beim Verknuepfungscode haelt das
 * die Frist von zehn Minuten aus. Ein Gutschein verfaellt nie und steht mit seinem Hash
 * in jeder Sicherung - erst 2^80 macht das Durchprobieren aussichtslos.
 *
 * <p>Das feste Beispiel steht in beiden Probensuiten: {@code "ABCD-EFGH-JKLM-NPQR"}
 * ergibt den Hash von {@code "ABCDEFGHJKLMNPQR"}.
 */
public final class Gutscheincode {

    /** Dasselbe Alphabet wie beim Verknuepfungscode - eine Festlegung, nicht zwei. */
    public static final String ALPHABET = Verknuepfcode.ALPHABET;

    /** Wie viele Zeichen ein Code hat - ohne Striche. */
    public static final int LAENGE = 16;

    private Gutscheincode() {
    }

    /**
     * Eine Eingabe in die Form, die gehasht wird - oder leer, wenn sie keine ist.
     *
     * <p>Leerzeichen und Striche entfernen, in Grossbuchstaben, dann genau
     * {@link #LAENGE} Zeichen aus dem {@link #ALPHABET}. Eine 0 oder ein O werden NICHT
     * umgebogen - der Manager tut es auch nicht, und zwei verschiedene Umbiegungen
     * ergaeben zwei Hashes.
     *
     * <p><b>Davor muss die Eingabe (ohne Leerzeichen am Rand) EIN Block sein, wie ihn
     * {@link Befehlszeile#CODEBLOCK} schwaerzt</b> - Vierergruppen, dazwischen hoechstens
     * drei Leerzeichen oder Striche. Ohne diesen Riegel nahm die Methode Formen an, die im
     * Protokoll im Klartext stehen blieben: {@code "AB-CDEFGH-JKLMNPQR"}, vier Striche
     * zwischen zwei Gruppen, oder ein scharfes s, das erst {@code toUpperCase} zu
     * {@code "SS"} macht. Ein Code, den die Schwaerzung nicht erkennt, ist ungueltig.
     *
     * <p>Dass das Muster seit dem 01.12.2026 nur noch Leerzeichen und Strich als Trenner
     * kennt, aendert hier nichts: Jedes andere Zeichen blieb schon vorher stehen und
     * scheiterte an den sechzehn Zeichen ({@code GutscheincodeTest}, Probe 7).
     */
    public static Optional<String> normalisiere(String eingabe) {
        if (eingabe == null
                || !Befehlszeile.CODEBLOCK.matcher(eingabe.strip()).matches()) {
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
     * Der Hash, wie er in {@code gutscheine.code_hash} steht.
     *
     * @throws IllegalArgumentException wenn {@code code} kein gueltiger Code ist. Die
     *                                  Meldung nennt den Code NICHT - sie koennte in einem
     *                                  Protokoll landen
     */
    public static String hash(String code) {
        return formen(code, Codegeheimnis.OHNE).get(0);
    }

    /**
     * Die Formen, nach denen {@code /gutschein} sucht [S48]: mit Geheimnis erst
     * HMAC-SHA256, dann SHA-256 - ein Gutschein, den der Manager vor dem Geheimnis
     * angelegt hat, bleibt so einloesbar. Ohne Geheimnis nur SHA-256.
     *
     * @throws IllegalArgumentException wenn {@code code} kein gueltiger Code ist. Die
     *                                  Meldung nennt den Code NICHT
     */
    public static List<String> formen(String code, Codegeheimnis geheimnis) {
        String rein = normalisiere(code).orElseThrow(() -> new IllegalArgumentException(
                "Kein gueltiger Gutscheincode - erwartet werden " + LAENGE
                        + " Zeichen aus " + ALPHABET));
        return (geheimnis == null ? Codegeheimnis.OHNE : geheimnis).formen(rein);
    }

    /** Ob dieser Text die Form eines gespeicherten Hashes hat - 64 Zeichen 0-9 und a-f. */
    public static boolean istHash(String text) {
        return Verknuepfcode.istHash(text);
    }
}
