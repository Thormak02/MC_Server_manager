package de.freimarken.paper;

import de.freimarken.kern.Zweitkontenwerte;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/** Liest {@code moderation.zweitkonten:} [D40] - wirft nie. */
final class Zweitkontenliste {

    record Ergebnis(Zweitkontenwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Zweitkontenliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Zweitkontenwerte v = Zweitkontenwerte.VORGABE;
        if (wurzel == null) {
            return fertig(v, klagen, bericht);
        }
        Boolean an = Wirtschaftsliste.jaNein(wurzel, Zweitkontenwerte.PFAD_AN, v.an(),
                klagen, bericht);
        Boolean hinweis = Wirtschaftsliste.jaNein(wurzel, Zweitkontenwerte.PFAD_HINWEIS,
                v.hinweisBeimBeitritt(), klagen, bericht);
        Long frist = Wirtschaftsliste.ganzeZahl(wurzel, Zweitkontenwerte.PFAD_FRIST,
                v.aufbewahrungTage(), klagen, bericht);
        int tage = v.aufbewahrungTage();
        if (frist != null) {
            if (frist < 1 || frist > Zweitkontenwerte.LAENGSTE_FRIST) {
                klagen.add(Zweitkontenwerte.PFAD_FRIST + " ist " + frist + " - erlaubt sind 1"
                        + " bis " + Zweitkontenwerte.LAENGSTE_FRIST + ". "
                        + Wirtschaftsliste.esBleibt(v.aufbewahrungTage()));
            } else {
                tage = frist.intValue();
            }
        }
        return fertig(new Zweitkontenwerte(an == null ? v.an() : an, tage,
                hinweis == null ? v.hinweisBeimBeitritt() : hinweis), klagen, bericht);
    }

    private static Ergebnis fertig(Zweitkontenwerte werte, List<String> klagen,
                                   List<String> bericht) {
        bericht.addAll(werte.ungereimtheiten());
        bericht.add(werte.rechenprobe());
        return new Ergebnis(werte, klagen, bericht);
    }
}
