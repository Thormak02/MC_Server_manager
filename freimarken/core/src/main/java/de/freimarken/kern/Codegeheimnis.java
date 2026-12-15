package de.freimarken.kern;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Das gemeinsame Geheimnis fuer Verknuepf- und Gutscheincodes [S48, Nutzerentscheid
 * 13.12.2026].
 *
 * <p><b>Warum:</b> In {@code verknuepfcodes} und {@code gutscheine} steht nur ein Hash des
 * Codes. Als blosser SHA-256 laesst er sich aus einem gestohlenen Datenbankabzug
 * durchprobieren (2^40 Verknuepfcodes sind Minuten). Mit HMAC-SHA256 und einem Geheimnis,
 * das NICHT in der Datenbank steht, geht das nicht mehr.
 *
 * <p><b>Drei kennen es:</b> das Plugin (diese Klasse), die Spielerseite
 * ({@code code.geheimnis} in ihrer Zugangsdatei) und der Manager (er schickt dem Plugin den
 * Hash eines Gutscheins). Alle drei lesen es GLEICH: mindestens {@link #MINDESTENS_HEX}
 * Hexziffern, gerade Anzahl, hexadezimal dekodiert zu Bytes. Der Manager legt die Datei
 * {@link #DATEI} vor jedem Start in {@code plugins/Freimarken/} - nie in die config.yml,
 * die der Manager an vielen Stellen zeigt.
 *
 * <p><b>Ohne Geheimnis</b> ({@link #OHNE}) bleibt alles wie vorher: SHA-256. Darum prueft
 * {@link #formen} beim Suchen beide Formen, solange alte Zeilen leben koennen.
 *
 * <p>Der Wert steht in keiner Meldung und in keinem {@code toString}.
 */
public final class Codegeheimnis {

    /**
     * Der Dateiname im Datenordner des Plugins - eine Absprache mit dem Manager
     * ({@code app/services/code_geheimnis_service.py}, DATEINAME).
     */
    public static final String DATEI = "code.geheimnis";

    /** So viele Hexziffern braucht ein Geheimnis mindestens (32 Byte). */
    public static final int MINDESTENS_HEX = 64;

    /** Kein Geheimnis: Hashes wie bisher als SHA-256. */
    public static final Codegeheimnis OHNE = new Codegeheimnis(null);

    private static final String HMAC = "HmacSHA256";

    private final byte[] schluessel;

    private Codegeheimnis(byte[] schluessel) {
        this.schluessel = schluessel;
    }

    /**
     * Aus dem Text der Datei - oder {@link #OHNE}, wenn er keine brauchbare Form hat.
     * Zwischenraum am Rand zaehlt nicht.
     */
    public static Codegeheimnis aus(String text) {
        if (text == null) {
            return OHNE;
        }
        String rein = text.strip();
        if (rein.length() < MINDESTENS_HEX || rein.length() % 2 != 0) {
            return OHNE;
        }
        for (int i = 0; i < rein.length(); i++) {
            if (Character.digit(rein.charAt(i), 16) < 0) {
                return OHNE;
            }
        }
        return new Codegeheimnis(HexFormat.of().parseHex(rein.toLowerCase(
                java.util.Locale.ROOT)));
    }

    /**
     * Liest die Datei. Fehlt sie oder ist sie nicht lesbar oder unbrauchbar:
     * {@link #OHNE} - der Aufrufer schreibt die Warnzeile, ohne den Inhalt.
     */
    public static Codegeheimnis lies(Path datei) {
        if (datei == null || !Files.isRegularFile(datei)) {
            return OHNE;
        }
        try {
            return aus(Files.readString(datei, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException nichtLesbar) {
            return OHNE;
        }
    }

    /** Ob ein Geheimnis da ist - sonst SHA-256 wie bisher. */
    public boolean da() {
        return schluessel != null;
    }

    /**
     * Der Hash, der ABGELEGT bzw. gesendet wird: HMAC-SHA256 mit Geheimnis, sonst SHA-256 -
     * ueber den schon normalisierten Code als ASCII, hexadezimal klein.
     */
    public String hash(String normalisiert) {
        return da() ? hmac(normalisiert) : sha256(normalisiert);
    }

    /**
     * Die Formen, nach denen GESUCHT wird - zuerst die neue, dann die alte. Ohne Geheimnis
     * nur SHA-256.
     */
    public List<String> formen(String normalisiert) {
        return da() ? List.of(hmac(normalisiert), sha256(normalisiert))
                : List.of(sha256(normalisiert));
    }

    /** Zwei Hashes zeitkonstant vergleichen. */
    public static boolean gleich(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII),
                b.getBytes(StandardCharsets.US_ASCII));
    }

    private String hmac(String normalisiert) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(schluessel, HMAC));
            return HexFormat.of().formatHex(mac.doFinal(
                    normalisiert.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException | InvalidKeyException fehlt) {
            throw new IllegalStateException("Diese Java-Laufzeit kennt kein HmacSHA256",
                    fehlt);
        }
    }

    static String sha256(String normalisiert) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(normalisiert.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException fehlt) {
            throw new IllegalStateException("Diese Java-Laufzeit kennt kein SHA-256",
                    fehlt);
        }
    }

    /** OHNE den Wert - mit Absicht. */
    @Override
    public String toString() {
        return da() ? "Codegeheimnis[gesetzt]" : "Codegeheimnis[ohne]";
    }
}
