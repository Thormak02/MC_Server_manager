package de.freimarken.kern;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Die Nutzlast von {@code freimarken bugreport <nummer> <spieler-uuid> <nutzlast>}
 * [27.12.2026]: Base64URL ohne Auffuellung aus genau zwei Zeilen, dem {@link Fehlerstand} und
 * der Antwort. Zeichenvorrat und Pruefung wie bei {@link GeschenkNutzlast}. Die Klagen nennen
 * den Inhalt nicht, denn sie stehen im Serverprotokoll.
 */
public record FehlerNutzlast(Fehlerstand stand, String antwort) {

    public FehlerNutzlast {
        if (stand == null) {
            throw new IllegalArgumentException("Der Stand fehlt");
        }
        antwort = antwort == null ? "" : antwort;
        if (antwort.codePointCount(0, antwort.length()) > Fehlerbericht.LAENGSTER_TEXT) {
            throw new IllegalArgumentException("Die Antwort hat mehr als "
                    + Fehlerbericht.LAENGSTER_TEXT + " Zeichen");
        }
    }

    public static FehlerNutzlast lies(String nutzlast) {
        String[] teile = KiNutzlast.klartext(nutzlast).split("\n", -1);
        if (teile.length != 2) {
            throw new IllegalArgumentException("Die Nutzlast hat nicht genau zwei Felder"
                    + " (stand, antwort)");
        }
        for (Fehlerstand stand : Fehlerstand.values()) {
            if (stand.name().equals(teile[0])) {
                return new FehlerNutzlast(stand, teile[1]);
            }
        }
        throw new IllegalArgumentException("Den Stand kennt das Plugin nicht");
    }

    /** Die Gegenrichtung zu {@link #lies} - fuer Proben und als Beispiel fuer den Manager. */
    public String schreibe() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                (stand.name() + "\n" + antwort).getBytes(StandardCharsets.UTF_8));
    }
}
