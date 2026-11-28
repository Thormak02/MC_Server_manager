package de.freimarken.paper;

import de.freimarken.kern.Verknuepfwerte;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code verknuepfung:} (Schritt 17, Plan 12b.6).
 *
 * <p>Zwei Werte, je einzeln geprueft: die Frist in Minuten und die Adresse der Seite.
 * Dieselbe Bauart wie {@link Einsichtsliste} - ein eigener Leser und nicht ein paar
 * Zeilen in {@link Wirtschaftsliste}, denn dort liegen die Werte der Wirtschaft.
 *
 * <p><b>Ein unbrauchbarer Wert faellt auf die Vorgabe zurueck</b> und verwirft nicht den
 * Abschnitt: Ein Tippfehler in der Adresse soll die Frist nicht mitnehmen, und ein
 * Server, auf dem sich nach einem Tippfehler niemand mehr verknuepfen kann, ist
 * schlimmer als einer mit zehn Minuten. Die Klage nennt den getippten Wert.
 */
final class Verknuepfliste {

    /** Die Zeilen, die das Plugin mitbringt - fuer den Bericht ueber Fehlende. */
    static final List<String> SCHLUESSEL = List.of(Verknuepfwerte.PFAD_FRIST,
            Verknuepfwerte.PFAD_ADRESSE);

    record Ergebnis(Verknuepfwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Verknuepfliste() {
    }

    /**
     * Der Abschnitt {@code verknuepfung:}.
     *
     * @param wurzel die ganze Konfiguration, darf {@code null} sein
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        if (wurzel == null) {
            return fertig(Verknuepfwerte.VORGABE, klagen, bericht);
        }
        nenneFehlende(wurzel, bericht);

        int frist = Verknuepfwerte.VORGABE.fristMinuten();
        if (wurzel.contains(Verknuepfwerte.PFAD_FRIST, true)) {
            Object roh = wurzel.get(Verknuepfwerte.PFAD_FRIST);
            // Als long geprueft - aus dem Grund, der an
            // Wirtschaftswerte.brauchbareAnzahl steht: Wer vorher auf int verkuerzt,
            // prueft nicht mehr den getippten Wert, sondern dessen untere 32 Bit.
            if (!(roh instanceof Number zahl)
                    || zahl.doubleValue() != Math.floor(zahl.doubleValue())
                    || !Verknuepfwerte.brauchbareFrist(zahl.longValue())) {
                klagen.add(Verknuepfwerte.PFAD_FRIST + " ist "
                        + Wirtschaftsliste.wieGetippt(roh) + " - erwartet wird eine"
                        + " ganze Zahl von " + Verknuepfwerte.KUERZESTE_FRIST + " bis "
                        + Verknuepfwerte.LAENGSTE_FRIST + " Minuten. Darunter ist ein"
                        + " Code abgelaufen, bevor jemand ihn abgetippt hat; darueber"
                        + " hat, wer raten will, zu viele Versuche. "
                        + Wirtschaftsliste.esBleibt(frist));
            } else {
                frist = zahl.intValue();
            }
        }

        String adresse = Verknuepfwerte.VORGABE.adresse();
        if (wurzel.contains(Verknuepfwerte.PFAD_ADRESSE, true)) {
            Object roh = wurzel.get(Verknuepfwerte.PFAD_ADRESSE);
            if (!(roh instanceof String text)
                    || !Verknuepfwerte.brauchbareAdresse(text.trim())) {
                klagen.add(Verknuepfwerte.PFAD_ADRESSE + " ist "
                        + Wirtschaftsliste.wieGetippt(roh) + " - erwartet wird eine"
                        + " Adresse, die mit https:// beginnt, ohne Leerzeichen und"
                        + " hoechstens " + Verknuepfwerte.LAENGSTE_ADRESSE + " Zeichen."
                        + " Sie steht in jeder Antwort auf /verknuepfen. "
                        + Wirtschaftsliste.esBleibt(adresse));
            } else {
                adresse = text.trim();
            }
        }

        try {
            return fertig(new Verknuepfwerte(frist, adresse), klagen, bericht);
        } catch (IllegalArgumentException unbrauchbar) {
            // Kommt aus einer Zusage, die dieser Leser nicht selbst prueft. Heute kann
            // das nicht eintreten - beide Werte sind einzeln geprueft -, und genau darum
            // steht der Zweig hier: Wer einen dritten Wert hinzufuegt und die Pruefung
            // vergisst, bekommt eine Klage und keine Ausnahme beim Start.
            klagen.add("verknuepfung: " + unbrauchbar.getMessage() + " "
                    + Wirtschaftsliste.esBleibt("die Vorgabe des Programms"));
            return fertig(Verknuepfwerte.VORGABE, klagen, bericht);
        }
    }

    /**
     * Die Rechenprobe fuer den Startbericht: was ein Spieler liest, in einem Satz.
     *
     * <p>Sie nennt die Adresse, weil genau sie der Wert ist, der falsch sein kann, ohne
     * dass eine Grenze ihn faengt - ein Vertipper im Hostnamen ist eine gueltige Adresse.
     */
    static String rechenprobe(Verknuepfwerte werte) {
        if (werte == null) {
            return "Verknuepfung: es gilt die Vorgabe des Programms.";
        }
        return "Verknuepfung: /verknuepfen gibt einen Code fuer " + werte.fristMinuten()
                + " Minute(n); eingeloest wird er unter " + werte.adresse() + ".";
    }

    /** Das Ergebnis - und JEDER Rueckweg geht hier durch. */
    private static Ergebnis fertig(Verknuepfwerte werte, List<String> klagen,
                                   List<String> bericht) {
        // Dieselbe Bauart wie in Einsichtsliste: Ein frueher Rueckweg bei fehlendem
        // Abschnitt uebersprang dort einmal die Ungereimtheiten.
        bericht.addAll(werte.ungereimtheiten());
        // Die Rechenprobe IM BERICHT und nicht als eigene Startzeile: Der Bericht kommt
        // beim Start UND bei jedem Neuladen - und eine Adresse ist am ehesten falsch,
        // kurz nachdem jemand sie geaendert hat.
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, klagen, bericht);
    }

    /** Welche Schluessel dieses Abschnitts in der Datei fehlen - fuer den Bericht. */
    private static void nenneFehlende(ConfigurationSection wurzel,
                                      List<String> bericht) {
        List<String> fehlen = new ArrayList<>();
        for (String schluessel : SCHLUESSEL) {
            if (!wurzel.isSet(schluessel)) {
                fehlen.add(schluessel);
            }
        }
        if (!fehlen.isEmpty()) {
            bericht.add("Nicht in der Datei, es gilt die Vorgabe: "
                    + String.join(", ", fehlen));
        }
    }
}
