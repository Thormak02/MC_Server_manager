package de.freimarken.paper;

import de.freimarken.kern.Shopregel;
import de.freimarken.kern.Spielerhandel;
import de.freimarken.kern.Spielerhandel.Posten;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongFunction;
import org.bukkit.Material;

/**
 * Was einer der beiden in seinem Handelsfenster sieht: je Fach ein Knopf oder ein Posten.
 *
 * <p>Ohne Server, damit eine Probe durchgehen kann, wann welcher Knopf dasteht - vor allem,
 * wann "Du bekommst NICHTS" dasteht.
 */
record Handelsbild<W>(Map<Integer, Knopf> knoepfe, Map<Integer, Posten<W>> ware) {

    /** @param werte fuer den Namen und fuer die Hinweise darunter */
    record Knopf(Material art, HandelSatz name, List<HandelSatz> hinweise, Einsatz werte) {

        private Knopf(Material art, HandelSatz name, Einsatz werte) {
            this(art, name, List.of(), werte);
        }
    }

    /**
     * @param ich    fuer wen gezeichnet wird; jeder sieht sich links
     * @param er     der Name des anderen
     * @param tasten die Betragstasten, wie sie beim Oeffnen galten
     */
    static <W> Handelsbild<W> von(Spielerhandel<W> handel, UUID ich, String er,
                                  List<Long> tasten, LongFunction<String> betrag,
                                  long jetztNs) {
        UUID anderer = handel.andere(ich);
        Map<Integer, Posten<W>> ware = new HashMap<>();
        List<Posten<W>> meine = handel.posten(ich);
        for (int i = 0; i < meine.size(); i++) {
            ware.put(Handelsfach.meinPosten(i), meine.get(i));
        }
        List<Posten<W>> seine = handel.posten(anderer);
        for (int i = 0; i < seine.size(); i++) {
            ware.put(Handelsfach.seinPosten(i), seine.get(i));
        }

        Map<Integer, Knopf> knoepfe = new HashMap<>();
        for (int i = 0; i < tasten.size(); i++) {
            knoepfe.put(Handelsfach.marktaste(i), handel.mitMark()
                    ? new Knopf(Material.GOLD_NUGGET, HandelSatz.TASTE,
                            List.of(HandelSatz.TASTE_HINWEIS),
                            Einsatz.von("betrag", betrag.apply(tasten.get(i))))
                    : new Knopf(Material.BARRIER, HandelSatz.TASTE_GESTOERT, Einsatz.keine()));
        }
        for (int zeile = 0; zeile < Handelsfach.LETZTE_ZEILE; zeile++) {
            knoepfe.put(Handelsfach.trenner(zeile),
                    new Knopf(Material.GRAY_STAINED_GLASS_PANE, HandelSatz.TRENNER,
                            List.of(HandelSatz.ANBIETEN, HandelSatz.ZURUECKNEHMEN),
                            Einsatz.von("name", er)));
        }
        knoepfe.put(Handelsfach.MEIN_GELD, new Knopf(Material.GOLD_INGOT,
                HandelSatz.MEIN_GELD, geld(handel, ich, betrag)));
        knoepfe.put(Handelsfach.SEIN_GELD, new Knopf(Material.GOLD_INGOT,
                HandelSatz.SEIN_GELD, geld(handel, anderer, betrag).mit("name", er)));
        // Mit der echten Summe: Einen Barren, der nach Geld aussieht, kann jeder am Amboss
        // benennen und als Ware anbieten.
        Knopf meiner = meinKnopf(handel, ich, jetztNs);
        knoepfe.put(Handelsfach.BESTAETIGEN, new Knopf(meiner.art(), meiner.name(),
                List.of(HandelSatz.SUMME), geld(handel, anderer, betrag)
                        .mit("betrag", betrag.apply(handel.mark(ich)))));
        knoepfe.put(Handelsfach.SEIN_STAND, handel.bestaetigt(anderer)
                ? new Knopf(Material.LIME_CONCRETE, HandelSatz.ER_BESTAETIGT,
                        Einsatz.von("name", er))
                : new Knopf(Material.GRAY_CONCRETE, HandelSatz.ER_WARTET,
                        Einsatz.von("name", er)));
        knoepfe.put(Handelsfach.ABBRECHEN,
                new Knopf(Material.RED_CONCRETE, HandelSatz.ABBRECHEN, Einsatz.keine()));
        return new Handelsbild<>(knoepfe, ware);
    }

    private static Knopf meinKnopf(Spielerhandel<?> handel, UUID ich, long jetztNs) {
        boolean erGibtNichts = gibtNichts(handel, handel.andere(ich));
        if (handel.bestaetigt(ich)) {
            return new Knopf(Material.LIME_CONCRETE, HandelSatz.BESTAETIGT, Einsatz.keine());
        }
        if (erGibtNichts && gibtNichts(handel, ich)) {
            return new Knopf(Material.GRAY_CONCRETE, HandelSatz.LEER, Einsatz.keine());
        }
        if (handel.gesperrt(jetztNs)) {
            return new Knopf(Material.GRAY_CONCRETE, HandelSatz.WARTEN, Einsatz.keine());
        }
        return erGibtNichts
                ? new Knopf(Material.ORANGE_CONCRETE, HandelSatz.BESTAETIGEN_NICHTS,
                        Einsatz.keine())
                : new Knopf(Material.GREEN_CONCRETE, HandelSatz.BESTAETIGEN, Einsatz.keine());
    }

    private static boolean gibtNichts(Spielerhandel<?> handel, UUID wer) {
        return handel.posten(wer).isEmpty() && handel.mark(wer) == 0L;
    }

    /** Was er gibt und was davon ankommt. */
    private static Einsatz geld(Spielerhandel<?> handel, UUID wer, LongFunction<String> betrag) {
        long mark = handel.mark(wer);
        return Einsatz.von("betrag", betrag.apply(mark)).mit("netto",
                betrag.apply(mark - Shopregel.gebuehrAuf(mark, handel.prozent())));
    }
}
