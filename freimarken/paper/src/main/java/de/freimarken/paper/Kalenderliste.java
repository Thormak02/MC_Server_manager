package de.freimarken.paper;

import de.freimarken.kern.Terminwerte;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code kalender:}. Darf nicht werfen, denn er laeuft beim Start: Jede
 * kaputte Zeile wird beklagt, und fuer sie gilt die Vorgabe.
 */
final class Kalenderliste {

    private static final List<String> SCHLUESSEL = List.of(Terminwerte.PFAD_ANSAGE,
            Terminwerte.PFAD_DAUER, Terminwerte.PFAD_HOECHSTENS_OFFEN, Terminwerte.PFAD_ZEILEN,
            Terminwerte.PFAD_PREISGELD);

    record Ergebnis(Terminwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Kalenderliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        List<String> fehlen = SCHLUESSEL.stream()
                .filter(pfad -> !wurzel.contains(pfad, true)).toList();
        if (!fehlen.isEmpty()) {
            bericht.add(Wirtschaftsliste.fehlendeZeilen(fehlen, SCHLUESSEL.size(),
                    "des Kalenders"));
        }
        Terminwerte vorgabe = Terminwerte.VORGABE;
        Terminwerte werte = new Terminwerte(ansagen(wurzel, klagen, bericht),
                zahl(wurzel, Terminwerte.PFAD_DAUER, vorgabe.dauerMinuten(),
                        Terminwerte.LAENGSTE_DAUER.toMinutes(), klagen, bericht),
                zahl(wurzel, Terminwerte.PFAD_HOECHSTENS_OFFEN, vorgabe.hoechstensOffen(),
                        Terminwerte.HOECHSTE_OFFENE, klagen, bericht),
                zahl(wurzel, Terminwerte.PFAD_ZEILEN, vorgabe.zeilen(),
                        Terminwerte.HOECHSTE_ZEILEN, klagen, bericht),
                Wirtschaftsliste.betrag(wurzel, Terminwerte.PFAD_PREISGELD,
                        "kalender-preisgeld", vorgabe.preisgeldJeTag(),
                        Terminwerte.HOECHSTES_PREISGELD, "Mark", klagen, bericht));
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, klagen, bericht);
    }

    private static int zahl(ConfigurationSection wurzel, String pfad, int vorgabe,
                            long hoechstens, List<String> klagen, List<String> bericht) {
        return (int) Handelsliste.zahl(wurzel, pfad, vorgabe,
                wert -> wert >= 1L && wert <= hoechstens, "1 bis " + hoechstens, klagen,
                bericht);
    }

    /** Ein kaputter Eintrag wird einzeln uebersprungen; eine leere Liste gilt. */
    private static List<Integer> ansagen(ConfigurationSection wurzel, List<String> klagen,
                                         List<String> bericht) {
        String pfad = Terminwerte.PFAD_ANSAGE;
        List<Integer> vorgabe = Terminwerte.VORGABE.ansageMinuten();
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, vorgabe.toString()));
            return vorgabe;
        }
        if (!(roh instanceof List<?> liste)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh)
                    + " - erwartet wird eine Liste von Minuten. "
                    + Wirtschaftsliste.esBleibt(vorgabe.toString()));
            return vorgabe;
        }
        List<Integer> ansagen = new ArrayList<>();
        for (Object eintrag : liste) {
            if (eintrag instanceof Integer minuten && minuten >= 0
                    && minuten <= Terminwerte.LAENGSTER_VORLAUF) {
                ansagen.add(minuten);
            } else {
                klagen.add(pfad + " enthaelt " + Wirtschaftsliste.wieGetippt(eintrag)
                        + " - erwartet wird eine ganze Zahl von 0 bis "
                        + Terminwerte.LAENGSTER_VORLAUF + ". Sie wird uebersprungen.");
            }
        }
        return ansagen;
    }

    private static String rechenprobe(Terminwerte werte) {
        return "Kalender: Ein Termin dauert " + werte.dauerMinuten() + " Minuten, wenn niemand"
                + " etwas anderes sagt. Angesagt wird er "
                + (werte.ansageMinuten().isEmpty() ? "nicht"
                        : werte.ansageMinuten().stream().map(String::valueOf)
                                .collect(Collectors.joining(", ")) + " Minuten vorher")
                + ". Preise: "
                + (werte.preisgeldJeTag() == 0L
                        ? "aus - " + Terminwerte.PFAD_PREISGELD + " ist 0."
                        : "hoechstens " + Sprache.deutscheZahl(werte.preisgeldJeTag())
                                + " Mark am Tag, ueber alle Termine zusammen.");
    }
}
