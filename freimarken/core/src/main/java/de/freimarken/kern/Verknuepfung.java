package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Regel hinter {@code /verknuepfen}: Code ziehen, Hash ablegen, Frist rechnen
 * (Schritt 17, Plan 12b.2 und 12b.6).
 *
 * <p><b>Drei Naehte und keine Uhr:</b> die Ablage, die Werte (beim Gebrauch gefragt,
 * damit ein Neuladen wirkt) und der Zufall. Der Zeitpunkt kommt bei jedem Aufruf von
 * aussen - eine Regel mit eigener Uhr waere nur in einem Fenster am Tag pruefbar.
 *
 * <p><b>Der Klartext verlaesst diese Klasse genau einmal</b>: in der
 * {@link Ausstellung}, die der Befehl dem Spieler zeigt. Abgelegt wird nur der Hash, und
 * die {@code toString} der Ausstellung nennt den Code nicht - eine Protokollzeile, die
 * sie arglos ausgibt, verraet ihn damit auch nicht.
 */
public final class Verknuepfung {

    /**
     * Was der Spieler bekommt.
     *
     * @param code         der Klartext, acht Zeichen ohne Strich - NUR fuer die Antwort
     *                     an den Spieler
     * @param giltBis      bis wann er gilt, ausschliesslich
     * @param fristMinuten die Frist, aus der {@code giltBis} gerechnet ist - fuer den
     *                     Satz "gueltig 10 Minuten"
     * @param adresse      wo er einzugeben ist
     */
    public record Ausstellung(String code, Instant giltBis, int fristMinuten,
                              String adresse) {

        /** Der Code, wie der Spieler ihn liest: {@code XXXX-XXXX}. */
        public String anzeige() {
            return Verknuepfcode.anzeige(code);
        }

        /**
         * OHNE den Code - mit Absicht.
         *
         * <p>Die erzeugte {@code toString} eines Records nennt jedes Feld. Eine Zeile wie
         * {@code protokoll.info("ausgestellt: " + ausstellung)} schriebe sonst den
         * Klartext ins Serverprotokoll, und das liest mehr als ein Mensch.
         */
        @Override
        public String toString() {
            return "Ausstellung[giltBis=" + giltBis + ", fristMinuten=" + fristMinuten
                    + ", adresse=" + adresse + "]";
        }
    }

    private final Verknuepfablage ablage;
    private final Supplier<Verknuepfwerte> werte;
    private final Verknuepfcode.Zufall zufall;
    private final Codegeheimnis geheimnis;

    public Verknuepfung(Verknuepfablage ablage, Supplier<Verknuepfwerte> werte,
                        Verknuepfcode.Zufall zufall) {
        this(ablage, werte, zufall, Codegeheimnis.OHNE);
    }

    /**
     * Mit dem gemeinsamen Geheimnis [S48]: abgelegt wird dann HMAC-SHA256 statt SHA-256.
     * {@link Codegeheimnis#OHNE} heisst: wie bisher.
     */
    public Verknuepfung(Verknuepfablage ablage, Supplier<Verknuepfwerte> werte,
                        Verknuepfcode.Zufall zufall, Codegeheimnis geheimnis) {
        if (ablage == null || werte == null || zufall == null || geheimnis == null) {
            throw new IllegalArgumentException("Die Verknuepfung braucht die Ablage, die"
                    + " Werte und einen Zufall");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.zufall = zufall;
        this.geheimnis = geheimnis;
    }

    /**
     * Stellt einen neuen Code aus - und nimmt den vorigen dieses Spielers weg.
     *
     * <p>Die Werte werden EINMAL gefragt: Frist und Adresse der Antwort stammen aus
     * demselben Stand wie die abgelegte Frist, auch wenn mitten darin neu geladen wird.
     *
     * @throws IllegalStateException wenn die Ablage gestoert ist; dann gilt der vorige
     *                               Code weiter, und der Spieler bekommt keinen neuen
     */
    public Ausstellung stelleAus(UUID spieler, Instant jetzt) {
        if (spieler == null || jetzt == null) {
            throw new IllegalArgumentException("Spieler und Zeitpunkt sind Pflicht");
        }
        Verknuepfwerte stand = werte.get();
        String code = Verknuepfcode.ziehe(zufall);
        Instant bis = giltBis(jetzt, stand.fristMinuten());
        ablage.ersetze(new Verknuepfeintrag(Verknuepfcode.hash(code, geheimnis), spieler, jetzt,
                bis));
        return new Ausstellung(code, bis, stand.fristMinuten(), stand.adresse());
    }

    /**
     * Raeumt jeden Code, der zu diesem Zeitpunkt abgelaufen ist - fuer den Tageslauf.
     *
     * @return wie viele weg sind
     */
    public int raeumeAb(Instant jetzt) {
        return ablage.raeumeAb(jetzt);
    }

    /** Bis wann ein jetzt ausgestellter Code gilt - die EINE Rechnung dafuer. */
    public static Instant giltBis(Instant jetzt, int fristMinuten) {
        return jetzt.plus(Duration.ofMinutes(fristMinuten));
    }
}
