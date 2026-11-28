package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Was an {@code /verknuepfen} einstellbar ist (Schritt 17, Plan 12b.6) - der Abschnitt
 * {@code verknuepfung:} der {@code config.yml}.
 *
 * <p><b>Zwei Werte:</b> wie lange ein Code gilt, und wo die Seite steht, auf der er
 * eingegeben wird. Beide neuladbar - wer die Frist enger zieht, weil Codes erraten
 * werden, braucht die Wirkung jetzt, und eine umgezogene Seite soll nicht auf einen
 * Neustart warten.
 *
 * @param fristMinuten wie lange ein Code nach dem Ausstellen gilt
 * @param adresse      die Adresse der Eingabeseite, so wie der Spieler sie liest
 */
public record Verknuepfwerte(int fristMinuten, String adresse) {

    /** Wie lange ein Code gilt. */
    public static final String PFAD_FRIST = "verknuepfung.frist-minuten";

    /** Wo die Seite steht. */
    public static final String PFAD_ADRESSE = "verknuepfung.adresse";

    /**
     * Die kuerzeste Frist - eine Minute.
     *
     * <p>Darunter ist der Code abgelaufen, bevor jemand die Seite geoeffnet und acht
     * Zeichen abgetippt hat. Eine 0 waere ein Befehl, der nie wirkt.
     */
    public static final int KUERZESTE_FRIST = 1;

    /**
     * Die laengste Frist - eine Stunde.
     *
     * <p>Eine Grenze, weil die Frist die BREMSE gegen das Raten ist: Je laenger ein Code
     * gilt, desto mehr Versuche hat jemand, der ihn nicht kennt. Wer {@code 6000} statt
     * {@code 60} tippt, haette einen Code, der vier Tage gilt.
     */
    public static final int LAENGSTE_FRIST = 60;

    /** Die laengste Adresse, die in einer Chatzeile noch lesbar ist. */
    public static final int LAENGSTE_ADRESSE = 200;

    /** Die ausgelieferte Adresse der Eingabeseite (Plan 12b.6). */
    public static final String VORGABE_ADRESSE =
            "https://die-freimarken.mc.friedrich-dietrich.de/verknuepfen";

    /**
     * Eine Adresse: http oder https, ohne Leerraum.
     *
     * <p>VOR der {@link #VORGABE} - und das ist gemessen: Statische Felder entstehen in
     * der Reihenfolge des Quelltextes, und die Vorgabe prueft ihre Adresse schon beim
     * Bauen. Dahinter stand das Muster noch auf {@code null}, und jede Klasse, die den
     * Wirtschaftssatz anfasste, warf beim Laden.
     */
    private static final Pattern ADRESSE = Pattern.compile("https?://\\S+");

    /** Die Vorgabe des Programms - zehn Minuten, wie Plan 12b.2 sie nennt. */
    public static final Verknuepfwerte VORGABE = new Verknuepfwerte(10, VORGABE_ADRESSE);

    public Verknuepfwerte {
        if (!brauchbareFrist(fristMinuten)) {
            throw new IllegalArgumentException("Ein Verknuepfungscode gilt zwischen "
                    + KUERZESTE_FRIST + " und " + LAENGSTE_FRIST + " Minuten, nicht "
                    + fristMinuten + ".");
        }
        if (!brauchbareAdresse(adresse)) {
            throw new IllegalArgumentException("Die Adresse der Spielerseite muss mit"
                    + " http:// oder https:// beginnen, darf keinen Leerraum enthalten"
                    + " und hoechstens " + LAENGSTE_ADRESSE + " Zeichen haben.");
        }
    }

    /**
     * Was an diesen Werten auffaellt, ohne dass es ein Fehler waere.
     *
     * <p>Ein Bericht und keine Klage - dieselbe Linie wie bei {@link Einsichtswerte}.
     */
    public List<String> ungereimtheiten() {
        List<String> saetze = new ArrayList<>();
        if (fristMinuten > 30) {
            saetze.add(PFAD_FRIST + " ist " + fristMinuten + " Minuten. Je laenger ein"
                    + " Code gilt, desto mehr Versuche hat jemand, der ihn erraten will;"
                    + " zehn Minuten reichen fuer das Abtippen.");
        }
        if (adresse.startsWith("http://")) {
            saetze.add(PFAD_ADRESSE + " beginnt mit http:// - der Code ginge dann"
                    + " unverschluesselt durchs Netz, und wer mitliest, verknuepft sich"
                    + " an Stelle des Spielers.");
        }
        return List.copyOf(saetze);
    }

    /** Dieselben Werte mit anderer Frist - fuer das Neuladen und fuer Proben. */
    public Verknuepfwerte mitFrist(int minuten) {
        return new Verknuepfwerte(minuten, adresse);
    }

    /** Dieselben Werte mit anderer Adresse - fuer das Neuladen und fuer Proben. */
    public Verknuepfwerte mitAdresse(String andere) {
        return new Verknuepfwerte(fristMinuten, andere);
    }

    /**
     * Ob aus dieser Zahl eine Frist werden kann - fuer den Leser der Datei.
     *
     * <p>Als {@code long}, aus dem Grund, der an {@link Wirtschaftswerte#brauchbareAnzahl}
     * steht: Wer vorher auf {@code int} verkuerzt, prueft nicht den getippten Wert.
     */
    public static boolean brauchbareFrist(long minuten) {
        return minuten >= KUERZESTE_FRIST && minuten <= LAENGSTE_FRIST;
    }

    /** Ob aus diesem Text eine Adresse werden kann - fuer den Leser der Datei. */
    public static boolean brauchbareAdresse(String text) {
        return text != null && text.length() <= LAENGSTE_ADRESSE
                && ADRESSE.matcher(text).matches();
    }
}
