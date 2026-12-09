package de.freimarken.paper;

import de.freimarken.kern.Stadtname;
import de.freimarken.kern.Umbenennwerte;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code umbenennen:} [08.12.2026, J7] - Teil der Wirtschaftswerte, also auch beim
 * Neuladen. Die drei Preise gehen durch {@link Wirtschaftsliste#betrag} mit Sprungschutz
 * ({@code umbenennen-insel}, {@code umbenennen-laden}, {@code umbenennen-freistadt}).
 */
final class Umbenennliste {

    private static final List<String> SCHLUESSEL = List.of(Umbenennwerte.PFAD_INSEL,
            Umbenennwerte.PFAD_LADEN, Umbenennwerte.PFAD_FREISTADT,
            Umbenennwerte.PFAD_HOECHSTENS_ZEICHEN);

    private static final String MARK = "Mark";

    record Ergebnis(Umbenennwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Umbenennliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        List<String> fehlen = SCHLUESSEL.stream()
                .filter(pfad -> !wurzel.contains(pfad, true)).toList();
        if (!fehlen.isEmpty()) {
            bericht.add(Wirtschaftsliste.fehlendeZeilen(fehlen, SCHLUESSEL.size(),
                    "des Umbenennens"));
        }
        Umbenennwerte v = Umbenennwerte.VORGABE;
        Umbenennwerte werte = new Umbenennwerte(
                Wirtschaftsliste.betrag(wurzel, Umbenennwerte.PFAD_INSEL, "umbenennen-insel",
                        v.insel(), Umbenennwerte.HOECHSTER_BETRAG, MARK, klagen, bericht),
                Wirtschaftsliste.betrag(wurzel, Umbenennwerte.PFAD_LADEN, "umbenennen-laden",
                        v.laden(), Umbenennwerte.HOECHSTER_BETRAG, MARK, klagen, bericht),
                Wirtschaftsliste.betrag(wurzel, Umbenennwerte.PFAD_FREISTADT,
                        "umbenennen-freistadt", v.freistadt(), Umbenennwerte.HOECHSTER_BETRAG,
                        MARK, klagen, bericht),
                Jagdliste.ganz(wurzel, Umbenennwerte.PFAD_HOECHSTENS_ZEICHEN,
                        v.hoechstensZeichen(), Stadtname.MINDESTENS_ZEICHEN,
                        Stadtname.HOECHSTENS_ZEICHEN, klagen, bericht));
        bericht.add("Umbenennen: Insel " + werte.insel() + ", Laden " + werte.laden()
                + ", Freistadt " + werte.freistadt() + " Mark vom Konto des Besitzers (erster"
                + " Name von Insel und Laden frei), hoechstens " + werte.hoechstensZeichen()
                + " Zeichen.");
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }
}
