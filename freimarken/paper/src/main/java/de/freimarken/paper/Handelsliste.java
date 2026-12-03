package de.freimarken.paper;

import de.freimarken.kern.Handelswerte;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongPredicate;
import java.util.stream.Collectors;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code spielerhandel:} - den direkten Handel zwischen zwei Spielern.
 * Die Kistenshops liest {@link Shopliste}.
 *
 * <p>Dieser Leser darf nicht werfen: Er laeuft beim Start. Jede kaputte Zeile wird beklagt,
 * und fuer sie gilt die Vorgabe.
 */
final class Handelsliste {

    private static final List<String> SCHLUESSEL = List.of(Handelswerte.PFAD_AN,
            Handelswerte.PFAD_GEBUEHR, Handelswerte.PFAD_REICHWEITE,
            Handelswerte.PFAD_SPERRE, Handelswerte.PFAD_ANFRAGE,
            Handelswerte.PFAD_MARKTASTEN);

    record Ergebnis(Handelswerte werte, List<String> klagen, List<String> bericht) {
    }

    private Handelsliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        List<String> fehlen = SCHLUESSEL.stream()
                .filter(pfad -> !wurzel.contains(pfad, true)).toList();
        if (!fehlen.isEmpty()) {
            bericht.add(Wirtschaftsliste.fehlendeZeilen(fehlen, SCHLUESSEL.size(),
                    "des direkten Handels"));
        }
        Handelswerte vorgabe = Handelswerte.VORGABE;
        Boolean an = Wirtschaftsliste.jaNein(wurzel, Handelswerte.PFAD_AN, vorgabe.an(),
                klagen, bericht);
        Handelswerte werte = new Handelswerte(an == null ? vorgabe.an() : an,
                Shopliste.gebuehr(wurzel, Handelswerte.PFAD_GEBUEHR,
                        vorgabe.gebuehrProzent(), klagen, bericht),
                zahl(wurzel, Handelswerte.PFAD_REICHWEITE, vorgabe.reichweite(),
                        Handelswerte::brauchbareReichweite,
                        "0 (ueberall) oder eine Zahl von Bloecken", klagen, bericht),
                zahl(wurzel, Handelswerte.PFAD_SPERRE, vorgabe.sperreSekunden(),
                        Handelswerte::brauchbareSperre, Handelswerte.KUERZESTE_SPERRE
                                + " bis " + Handelswerte.LAENGSTE_SPERRE + " Sekunden",
                        klagen, bericht),
                zahl(wurzel, Handelswerte.PFAD_ANFRAGE, vorgabe.anfrageSekunden(),
                        Handelswerte::brauchbareAnfrage, Handelswerte.KUERZESTE_ANFRAGE
                                + " bis " + Handelswerte.LAENGSTE_ANFRAGE + " Sekunden",
                        klagen, bericht),
                markTasten(wurzel, klagen, bericht));
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, klagen, bericht);
    }

    static long zahl(ConfigurationSection wurzel, String pfad, long vorgabe,
                     LongPredicate brauchbar, String erlaubt, List<String> klagen,
                     List<String> bericht) {
        Long wert = Wirtschaftsliste.ganzeZahl(wurzel, pfad, vorgabe, klagen, bericht);
        if (wert == null) {
            return vorgabe;
        }
        if (!brauchbar.test(wert)) {
            klagen.add(pfad + " ist " + wert + " - verworfen. Erlaubt ist " + erlaubt + ". "
                    + Wirtschaftsliste.esBleibt(vorgabe));
            return vorgabe;
        }
        return wert;
    }

    /** Ein kaputter Eintrag wird einzeln uebersprungen; eine leere Liste gilt. */
    private static List<Long> markTasten(ConfigurationSection wurzel, List<String> klagen,
                                         List<String> bericht) {
        String pfad = Handelswerte.PFAD_MARKTASTEN;
        List<Long> vorgabe = Handelswerte.VORGABE.markTasten();
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, vorgabe.toString()));
            return vorgabe;
        }
        if (!(roh instanceof List<?> liste)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh)
                    + " - erwartet wird eine Liste von Betraegen. "
                    + Wirtschaftsliste.esBleibt(vorgabe.toString()));
            return vorgabe;
        }
        List<Long> tasten = new ArrayList<>();
        for (Object eintrag : liste) {
            // Nur diese zwei: Ein Punkt macht aus 1.000 eine 1.0.
            boolean ganz = eintrag instanceof Integer || eintrag instanceof Long;
            if (!ganz || !Handelswerte.brauchbareTaste(((Number) eintrag).longValue())) {
                klagen.add(pfad + " enthaelt " + Wirtschaftsliste.wieGetippt(eintrag)
                        + " - eine Taste braucht eine ganze Zahl ueber 0. Sie wird"
                        + " uebersprungen.");
            } else if (tasten.size() == Handelswerte.HOECHSTENS_TASTEN) {
                klagen.add(pfad + " enthaelt " + eintrag + " - das Fenster hat nur Platz"
                        + " fuer " + Handelswerte.HOECHSTENS_TASTEN + " Tasten. Sie wird"
                        + " uebersprungen.");
            } else {
                tasten.add(((Number) eintrag).longValue());
            }
        }
        return tasten;
    }

    private static String rechenprobe(Handelswerte werte) {
        if (!werte.an()) {
            return "Direkter Handel: geschlossen (" + Handelswerte.PFAD_AN + ").";
        }
        return "Direkter Handel: Von 1.000 Mark bleiben dem, der sie bekommt, "
                + Shopliste.bleibt(1_000L, werte.gebuehrProzent()) + ". Gehandelt wird "
                + (werte.reichweite() == Handelswerte.UEBERALL ? "ueberall"
                        : "bis " + werte.reichweite() + " Bloecke weit")
                + ", nach jeder Aenderung ist das Bestaetigen " + werte.sperreSekunden()
                + " Sekunden gesperrt. Betragstasten: "
                + (werte.markTasten().isEmpty() ? "keine - es wechselt nur Ware."
                        : werte.markTasten().stream().map(Sprache::deutscheZahl)
                                .collect(Collectors.joining(", ")) + ".");
    }
}
