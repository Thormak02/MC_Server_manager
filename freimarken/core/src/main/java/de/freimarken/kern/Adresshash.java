package de.freimarken.kern;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Der gesalzene Hash einer Anmeldeadresse [D40, Zweitkonten].
 *
 * <p><b>Warum mit Salz:</b> Es gibt nur rund vier Milliarden IPv4-Adressen - ein blosses
 * SHA-256 waere in Sekunden zurueckgerechnet, und "nur gehasht" eine leere Zusage. Mit
 * einem geheimen Salz (HMAC-SHA256) ist der Hash ohne das Salz wertlos; das Salz liegt nur
 * im Pluginordner, nie in der Datenbank und nie im Repo.
 *
 * <p><b>IPv6 nur mit den ersten 64 Bit:</b> Datenschutz-Adressen wechseln den hinteren Teil
 * taeglich; ein Anschluss ist das Netz davor.
 */
public final class Adresshash {

    /** Kleinste Salzlaenge in Byte. */
    public static final int KUERZESTES_SALZ = 16;

    private Adresshash() {
    }

    /** Ob diese Adresse nie gemerkt wird: Schleife, lokales Netz, Verbindungslokal, ULA. */
    public static boolean lokal(InetAddress adresse) {
        if (adresse == null) {
            return true;
        }
        if (adresse.isLoopbackAddress() || adresse.isSiteLocalAddress()
                || adresse.isLinkLocalAddress() || adresse.isAnyLocalAddress()) {
            return true;
        }
        byte[] roh = adresse.getAddress();
        return adresse instanceof Inet6Address && (roh[0] & 0xFE) == 0xFC;
    }

    /** Der Hash als 64 Hexzeichen. */
    public static String von(byte[] salz, InetAddress adresse) {
        if (salz == null || salz.length < KUERZESTES_SALZ) {
            throw new IllegalArgumentException("Das Salz braucht mindestens "
                    + KUERZESTES_SALZ + " Byte");
        }
        if (adresse == null) {
            throw new IllegalArgumentException("Ohne Adresse kein Hash");
        }
        byte[] roh = adresse.getAddress();
        byte[] teil = adresse instanceof Inet6Address ? Arrays.copyOf(roh, 8) : roh;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(salz, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(teil));
        } catch (NoSuchAlgorithmException | InvalidKeyException fehler) {
            throw new IllegalStateException("HmacSHA256 fehlt in dieser Java", fehler);
        }
    }
}
