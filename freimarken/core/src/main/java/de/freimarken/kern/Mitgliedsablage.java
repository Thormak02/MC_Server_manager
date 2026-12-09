package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Wo die Mitgliedsrechte und ihre Belege liegen [08.12.2026, Teil 8 M1] - der Vertrag, den
 * {@link SpeicherMitglieder} und {@code MariaMitglieder} halten.
 *
 * <p>Das Plugin fuehrt die Rechte SELBST (kein LuckPerms). Schreiber ist nur der
 * Konsolenzweig {@code /freimarken mitglied setze}, den der Manager sendet - fuer den
 * Shop-Takt, den Handeintrag, die Ruecknahme und den Stufenwechsel gleich.
 *
 * <p>Zusagen von {@link #setze}, alles in EINEM Zug:
 * <ol>
 *   <li>Gibt es den Beleg (beleg, knoten) schon mit gleichem Spieler UND gleichem Ende:
 *       {@link Ergebnis#GLEICH}, nichts geaendert (der Manager darf wiederholen).</li>
 *   <li>Gibt es ihn mit anderem Spieler oder anderem Ende: {@link Ergebnis#ABWEICHEND},
 *       nichts geaendert - der Manager haelt dann an.</li>
 *   <li>Sonst: Beleg schreiben und das Recht (spieler, knoten) auf GENAU das gesendete Ende
 *       setzen, auch kleiner als vorher - KEIN Maximum, der Manager rechnet das Ende.
 *       {@link Ergebnis#NEU}.</li>
 * </ol>
 * Die Ablage hat keine Uhr: jeder Zeitpunkt kommt von aussen.
 */
public interface Mitgliedsablage {

    /** Die Form eines Belegs: Bestellnummer oder {@code <nummer>-R}. */
    Pattern BELEGFORM = Pattern.compile("[A-Za-z0-9-]{1,24}");

    /** Die laengste Knotenzeile - die Spaltenbreite in beiden Tabellen. */
    int KNOTEN_HOECHSTENS = 96;

    /** Was {@link #setze} getan hat. */
    enum Ergebnis {
        /** Beleg und Recht geschrieben. */
        NEU,
        /** Derselbe Beleg stand schon so da - nichts geaendert. */
        GLEICH,
        /** Derselbe Beleg stand mit anderem Spieler oder Ende da - nichts geaendert. */
        ABWEICHEND
    }

    /**
     * Setzt das Recht - siehe den Klassenkopf.
     *
     * @throws IllegalStateException wenn die Ablage gestoert ist - dann ist nichts geaendert
     */
    Ergebnis setze(Mitgliedsbeleg beleg);

    /** Die Rechte des Spielers, die zu diesem Zeitpunkt gelten, nach Knoten sortiert. */
    List<Mitgliedsrecht> gueltige(UUID spieler, Instant jetzt);

    /** Alle Rechtezeilen des Spielers, auch abgelaufene, nach Knoten sortiert. */
    List<Mitgliedsrecht> alle(UUID spieler);

    /** Ob dieser Text die Form eines Belegs hat. */
    static boolean istBeleg(String text) {
        return text != null && BELEGFORM.matcher(text).matches();
    }

    /**
     * Die Kennung aus dem Text - nur in der vollen Form mit Strichen (36 Zeichen).
     *
     * <p>{@code UUID.fromString} nimmt auch "1-2-3-4-5" an und fuellt auf; der Vergleich
     * mit der eigenen Textform weist das ab (dieselbe Regel wie {@code Freischaltung}).
     *
     * @return die Kennung, oder {@code null} bei falscher Form
     */
    static UUID kennung(String text) {
        if (text == null || text.length() != 36) {
            return null;
        }
        try {
            UUID wer = UUID.fromString(text);
            return wer.toString().equalsIgnoreCase(text) ? wer : null;
        } catch (IllegalArgumentException keine) {
            return null;
        }
    }

    /** Die eine Pruefung, die beide Umsetzungen von {@link #setze} machen. */
    static void pruefePflichten(Mitgliedsbeleg beleg) {
        if (beleg == null || !istBeleg(beleg.beleg()) || beleg.knoten().isEmpty()
                || beleg.knoten().length() > KNOTEN_HOECHSTENS) {
            throw new IllegalArgumentException("Gesetzt wird ein Beleg in der Form "
                    + BELEGFORM.pattern() + " mit einem Knoten von 1 bis "
                    + KNOTEN_HOECHSTENS + " Zeichen");
        }
    }
}
