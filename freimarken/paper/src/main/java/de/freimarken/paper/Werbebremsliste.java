package de.freimarken.paper;

import de.freimarken.kern.Werbebremswerte;
import de.freimarken.kern.Wortfilterwerte;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest die Abschnitte {@code moderation.werbebremse:} [D40] und {@code moderation.wortfilter:}.
 *
 * <p>Dieselbe Bauart wie {@link Gutscheinliste}: Eine FEHLENDE Liste heisst die Vorgabe,
 * eine ausdruecklich leere ({@code []}) gilt, ein kaputter Eintrag wird einzeln
 * uebersprungen. Dieser Leser wirft nie - er laeuft beim Start und beim Neuladen.
 */
final class Werbebremsliste {

    record Ergebnis(Werbebremswerte werte, List<String> klagen, List<String> bericht) {
    }

    private Werbebremsliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        if (wurzel == null) {
            return fertig(Werbebremswerte.VORGABE, klagen, bericht);
        }
        Boolean an = Wirtschaftsliste.jaNein(wurzel, Werbebremswerte.PFAD_AN,
                Werbebremswerte.VORGABE.an(), klagen, bericht);
        List<String> endungen = liste(wurzel, Werbebremswerte.PFAD_ENDUNGEN,
                Werbebremswerte.VORGABE_ENDUNGEN, klagen, bericht);
        List<String> ausnahmen = liste(wurzel, Werbebremswerte.PFAD_AUSNAHMEN,
                Werbebremswerte.VORGABE_AUSNAHMEN, klagen, bericht);
        List<String> frei = liste(wurzel, Werbebremswerte.PFAD_FREIE_BEFEHLE,
                Werbebremswerte.VORGABE_FREIE_BEFEHLE, klagen, bericht);
        Long ruheGelesen = Wirtschaftsliste.ganzeZahl(wurzel, Werbebremswerte.PFAD_AMBOSS_RUHE,
                Werbebremswerte.VORGABE_AMBOSS_RUHE, klagen, bericht);
        int ruhe = Werbebremswerte.VORGABE_AMBOSS_RUHE;
        if (ruheGelesen != null) {
            if (ruheGelesen < 0 || ruheGelesen > Werbebremswerte.LAENGSTE_AMBOSS_RUHE) {
                klagen.add(Werbebremswerte.PFAD_AMBOSS_RUHE + " ist " + ruheGelesen
                        + " - erlaubt sind 0 bis " + Werbebremswerte.LAENGSTE_AMBOSS_RUHE + ". "
                        + Wirtschaftsliste.esBleibt(Werbebremswerte.VORGABE_AMBOSS_RUHE));
            } else {
                ruhe = ruheGelesen.intValue();
            }
        }
        Wortfilterwerte wortfilter = wortfilter(wurzel, klagen, bericht);
        bericht.add(wortfilter.rechenprobe());
        try {
            return fertig(new Werbebremswerte(an == null ? Werbebremswerte.VORGABE.an() : an,
                    endungen, ausnahmen, frei, ruhe, wortfilter), klagen, bericht);
        } catch (IllegalArgumentException unbrauchbar) {
            klagen.add("moderation.werbebremse: " + unbrauchbar.getMessage() + " "
                    + Wirtschaftsliste.esBleibt("die Vorgabe des Programms"));
            return fertig(Werbebremswerte.VORGABE, klagen, bericht);
        }
    }

    private static Wortfilterwerte wortfilter(ConfigurationSection wurzel, List<String> klagen,
                                              List<String> bericht) {
        Boolean an = Wirtschaftsliste.jaNein(wurzel, Wortfilterwerte.PFAD_AN,
                Wortfilterwerte.VORGABE.an(), klagen, bericht);
        List<String> brauchbar = new ArrayList<>();
        for (String eintrag : liste(wurzel, Wortfilterwerte.PFAD_WOERTER,
                Wortfilterwerte.VORGABE_WOERTER, klagen, bericht, true)) {
            try {
                new Wortfilterwerte(true, List.of(eintrag));
                brauchbar.add(eintrag);
            } catch (IllegalArgumentException unbrauchbar) {
                klagen.add(unbrauchbar.getMessage() + ". Er wird uebersprungen.");
            }
        }
        return new Wortfilterwerte(an == null ? Wortfilterwerte.VORGABE.an() : an, brauchbar);
    }

    private static List<String> liste(ConfigurationSection wurzel, String pfad,
                                      List<String> vorgabe, List<String> klagen,
                                      List<String> bericht) {
        return liste(wurzel, pfad, vorgabe, klagen, bericht, false);
    }

    /**
     * Eine Liste von Woertern - leere Eintraege werden uebersprungen, mehrteilige auch, ausser
     * {@code mitLeerzeichen}.
     */
    private static List<String> liste(ConfigurationSection wurzel, String pfad,
                                      List<String> vorgabe, List<String> klagen,
                                      List<String> bericht, boolean mitLeerzeichen) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(pfad + " fehlt oder hat keinen Wert - es gilt die Vorgabe des"
                    + " Programms (" + (vorgabe.isEmpty() ? "leer"
                            : mitLeerzeichen ? vorgabe.size() + " Eintraege"
                            : String.join(", ", vorgabe))
                    + "). Wer keinen Eintrag will, schreibt eine leere Liste: [].");
            return vorgabe;
        }
        Object roh = wurzel.get(pfad);
        if (!(roh instanceof List<?> eintraege)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh)
                    + " - erwartet wird eine Liste. "
                    + Wirtschaftsliste.esBleibt("die Vorgabe des Programms"));
            return vorgabe;
        }
        List<String> namen = new ArrayList<>();
        for (Object eintrag : eintraege) {
            String name = eintrag == null ? "" : String.valueOf(eintrag).trim();
            if (name.isEmpty() || (!mitLeerzeichen && name.contains(" "))) {
                klagen.add(pfad + " enthaelt den Eintrag " + Wirtschaftsliste.wieGetippt(eintrag)
                        + " - leer oder mit Leerzeichen. Er wird uebersprungen.");
                continue;
            }
            namen.add(name);
        }
        return namen;
    }

    private static Ergebnis fertig(Werbebremswerte werte, List<String> klagen,
                                   List<String> bericht) {
        bericht.addAll(werte.ungereimtheiten());
        bericht.add(werte.rechenprobe());
        return new Ergebnis(werte, klagen, bericht);
    }
}
