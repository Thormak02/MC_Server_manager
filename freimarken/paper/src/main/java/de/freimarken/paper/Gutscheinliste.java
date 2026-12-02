package de.freimarken.paper;

import de.freimarken.kern.Befehlsname;
import de.freimarken.kern.Gutscheinwerte;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code gutschein:} (Plan 12b.7; Gutachten g4, Fund 1).
 *
 * <p>Ein eigener Leser und nicht ein Teil von {@link Wirtschaftsliste} - dieselbe Trennung
 * wie bei {@link Verknuepfliste}. Die Liste wird gelesen wie
 * {@code moderation.strafen.stumm-sperrt-befehle} in {@link Strafliste}: Eine FEHLENDE
 * Zeile heisst die Vorgabe des Programms, eine AUSDRUECKLICH leere Liste ({@code []}) gilt,
 * und ein kaputter Eintrag wird einzeln uebersprungen - ebenso der Befehl zum Einloesen.
 *
 * <p>Dieser Leser darf nicht werfen - er laeuft beim Start, und ein Wurf hiesse ein
 * Server, der wegen einer Zeile in einer Datei nicht hochkommt.
 */
final class Gutscheinliste {

    /** Die Zeilen, die das Plugin mitbringt - fuer den Bericht ueber Fehlende. */
    static final List<String> SCHLUESSEL = List.of(Gutscheinwerte.PFAD_WACHE_BEFEHLE);

    record Ergebnis(Gutscheinwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Gutscheinliste() {
    }

    /**
     * Der Abschnitt {@code gutschein:}.
     *
     * @param wurzel die ganze Konfiguration, darf {@code null} sein
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        if (wurzel == null) {
            return fertig(Gutscheinwerte.VORGABE, klagen, bericht);
        }
        List<String> namen = befehle(wurzel, klagen, bericht);
        try {
            return fertig(new Gutscheinwerte(namen), klagen, bericht);
        } catch (IllegalArgumentException unbrauchbar) {
            // Kommt aus einer Zusage, die dieser Leser nicht selbst prueft. Heute kann das
            // nicht eintreten - jeder Eintrag ist einzeln geprueft -, und genau darum steht
            // der Zweig hier: Wer eine zweite Zusage hinzufuegt und die Pruefung vergisst,
            // bekommt eine Klage und keine Ausnahme beim Start.
            klagen.add("gutschein: " + unbrauchbar.getMessage() + " "
                    + Wirtschaftsliste.esBleibt("die Befehle des Programms"));
            return fertig(Gutscheinwerte.VORGABE, klagen, bericht);
        }
    }

    /**
     * Die Liste der bewachten Befehle.
     *
     * <p>Eine fehlende Zeile faellt auf die Vorgabe zurueck: Wer sie aus der Datei nimmt,
     * meint meistens "wie ausgeliefert". Bukkit kann einen Schluessel ohne Wert nicht von
     * einem fehlenden unterscheiden (gemessen in diesem Projekt: ein leerer Eintrag
     * verschwindet beim Laden) - darum nennt die Berichtzeile beides.
     */
    private static List<String> befehle(ConfigurationSection wurzel, List<String> klagen,
                                        List<String> bericht) {
        String pfad = Gutscheinwerte.PFAD_WACHE_BEFEHLE;
        if (!wurzel.contains(pfad, true)) {
            bericht.add(pfad + " fehlt oder hat keinen Wert - es gelten die "
                    + Gutscheinwerte.VORGABE_WACHE_BEFEHLE.size() + " Befehle des Programms ("
                    + String.join(", ", Gutscheinwerte.VORGABE_WACHE_BEFEHLE) + "). Wer"
                    + " KEINEN bewachen will, schreibt eine leere Liste: [].");
            return Gutscheinwerte.VORGABE_WACHE_BEFEHLE;
        }
        Object roh = wurzel.get(pfad);
        if (!(roh instanceof List<?> liste)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh)
                    + " - erwartet wird eine Liste von Befehlsnamen. "
                    + Wirtschaftsliste.esBleibt("die Befehle des Programms"));
            return Gutscheinwerte.VORGABE_WACHE_BEFEHLE;
        }
        List<String> namen = new ArrayList<>();
        for (Object eintrag : liste) {
            String name = eintrag == null ? "" : String.valueOf(eintrag);
            if (Befehlsname.ausEintrag(name).isEmpty()) {
                // Ein leerer Eintrag wuerde auf JEDEN Befehl passen oder auf keinen.
                // Uebersprungen und geklagt, nicht geworfen: Die anderen Namen sind
                // brauchbar, und eine Wache, die drei von vier Befehlen kennt, ist besser
                // als keine.
                klagen.add(pfad + " enthaelt den Eintrag "
                        + Wirtschaftsliste.wieGetippt(eintrag) + " - ohne Schraegstrich und"
                        + " Namensraum bleibt kein Befehl uebrig. Er wird uebersprungen.");
                continue;
            }
            if (Befehlsname.ausEintrag(name).equals(Gutscheinwerte.EINLOESEBEFEHL)) {
                // Bewacht, braeche die Wache jedes Einloesen ab (Gutachten j1, Fund 3).
                // Einzeln uebersprungen wie oben: Die Gutscheinwerte nehmen ihn nicht an,
                // und ohne diesen Zweig fiele die GANZE Liste auf die Vorgabe zurueck.
                klagen.add(pfad + " enthaelt den Eintrag "
                        + Wirtschaftsliste.wieGetippt(eintrag) + " - das ist /"
                        + Gutscheinwerte.EINLOESEBEFEHL + ", der Befehl zum Einloesen."
                        + " Bewacht, braeche die Wache jedes Einloesen ab. Er wird"
                        + " uebersprungen.");
                continue;
            }
            namen.add(name);
        }
        return namen;
    }

    /**
     * Die Rechenprobe fuer den Bericht: wo ein Code abgefangen wird, mit den Namen.
     *
     * <p>Die Namen und nicht nur ihre Zahl - ein Tippfehler ({@code "mee"}) ist ein
     * gueltiger Name, und keine Grenze faengt ihn.
     */
    static String rechenprobe(Gutscheinwerte werte) {
        if (werte == null) {
            return "Gutscheinwache: es gilt die Vorgabe des Programms.";
        }
        if (werte.wacheBefehle().isEmpty()) {
            return "Gutscheinwache: ein Gutscheincode wird nur im Chat abgefangen.";
        }
        return "Gutscheinwache: ein Gutscheincode wird im Chat und in "
                + werte.wacheBefehle().size() + " Befehl(en) abgefangen: "
                + String.join(", ", werte.wacheBefehle()) + ".";
    }

    /** Das Ergebnis - und JEDER Rueckweg geht hier durch. */
    private static Ergebnis fertig(Gutscheinwerte werte, List<String> klagen,
                                   List<String> bericht) {
        // Dieselbe Bauart wie in Verknuepfliste.fertig: Ein frueher Rueckweg bei fehlendem
        // Abschnitt uebersprang dort einmal die Ungereimtheiten.
        bericht.addAll(werte.ungereimtheiten());
        // Die Rechenprobe IM BERICHT: Er kommt beim Start UND bei jedem Neuladen.
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, klagen, bericht);
    }
}
