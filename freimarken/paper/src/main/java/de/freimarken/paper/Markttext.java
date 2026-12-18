package de.freimarken.paper;

import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Marktwerte;
import de.freimarken.kern.Seitenregel;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import net.kyori.adventure.text.Component;

/**
 * Die Zeilen von {@code /markt} - reine Rechnung, kein Bukkit, kein Senden.
 *
 * <p><b>Das ist DIE NAHT dieses Bereichs</b>, wie {@link Beruftext} fuer die Berufe:
 * {@link MarktBefehle} holt sich hier seine Zeilen und schickt sie nur hinaus. Dadurch
 * ist jedes Wort, jede Farbe und jede Reihenfolge ohne Server pruefbar - und
 * {@code BildGleichTest} haengt genau an diesen Methoden.
 *
 * <p>Kein Wort steht hier: Der Wortlaut kommt aus {@code sprache-vorlage.yml} ueber
 * {@link MarktSatz}.
 *
 * <p><b>Gezeigt werden die STAENDE und nicht eine Liste aus der Datei</b> [10.11.2026].
 * Die Tafel {@code bundesmarkt.ankauf} ist gefallen: "es kann ja nur ge- und verkauft
 * werden, wofuer es ein Schild gibt." Diese Naht bekommt darum Kistenshops herein und
 * keine Materialtabelle - und die Rechnung, welche davon auf welche Seite fallen, steht
 * in {@link Seitenregel}, geteilt mit {@code /shop liste}.
 */
final class Markttext {

    private Markttext() {
    }

    /**
     * Eine Seite der Staende des Bundes - Kopf, Zeilen, Hinweis.
     *
     * <p><b>Die LEERE Liste kommt zuerst</b>, und sie ist hier keine Randerscheinung:
     * Solange kein Schild steht, kauft und verkauft der Bund nichts, und das ist der
     * Normalzustand eines frischen Servers. Ein Kopf mit "0 Staende" und nichts darunter
     * liesse einen Spieler nach der Liste suchen.
     *
     * @param staende  alle Staende, geordnet - die Reihenfolge ist die der Ablage
     *                 ({@code Kistenshop.NACH_STELLE})
     * @param seite    welche Seite gewuenscht ist, ab 1
     * @param jeSeite  wie viele Staende auf eine Seite gehen
     * @param heuteSchon was dieser Spieler heute schon aus Verkaeufen bekommen hat
     */
    static List<Component> listeZeilen(Sprache sprache, List<Kistenshop> staende,
            int seite, int jeSeite, Marktwerte werte, OptionalLong heuteSchon,
            java.util.function.Function<String, String> weltname) {
        List<Component> zeilen = new ArrayList<>();
        if (staende.isEmpty()) {
            zeilen.add(sprache.eineZeile(MarktSatz.LEER, Einsatz.keine()));
            return zeilen;
        }
        int seiten = Seitenregel.seiten(staende.size(), jeSeite);
        if (!Seitenregel.gibtEs(seite, staende.size(), jeSeite)) {
            zeilen.add(sprache.eineZeile(MarktSatz.KEINE_SEITE,
                    Einsatz.von("seite", seite).mit("seiten", seiten)));
            return zeilen;
        }
        zeilen.add(sprache.eineZeile(MarktSatz.KOPF,
                Einsatz.von("anzahl", staende.size()).mit("seite", seite)
                        .mit("seiten", seiten)));
        int von = Seitenregel.ersteZeile(seite, staende.size(), jeSeite);
        int bis = Seitenregel.letzteZeile(seite, staende.size(), jeSeite);
        for (Kistenshop stand : staende.subList(von, bis)) {
            zeilen.add(sprache.eineZeile(MarktSatz.ZEILE, zeilenwerte(sprache, stand, weltname)));
        }
        if (Seitenregel.gehtWeiter(seite, staende.size(), jeSeite)) {
            zeilen.add(sprache.eineZeile(MarktSatz.WEITER,
                    Einsatz.von("naechste", seite + 1)));
        }
        // Und was heute noch zu holen ist - oder dass es keine Grenze gibt. DREI Saetze
        // und nicht eine Zahl: "noch 0 Mark" waere bei einem abgeschalteten Deckel das
        // Gegenteil der Wahrheit, eine riesige Zahl liest niemand, und eine 0 fuer eine
        // ungelesene Kasse waere eine Zahl, die der Spieler fuer gemessen haelt.
        //
        // Die Reihenfolge der Fragen ist die Zusage: Ohne Deckel spielt die Kasse keine
        // Rolle, darum wird sie dann gar nicht erst gefragt (und der Aufrufer fragt sie
        // auch nicht). Erst der gedeckelte Markt braucht die Zahl - und nur dort ist
        // eine fehlende Zahl eine eigene Zeile wert.
        if (!werte.gedeckelt()) {
            zeilen.add(sprache.eineZeile(MarktSatz.OHNE_DECKEL, Einsatz.keine()));
        } else if (heuteSchon.isEmpty()) {
            zeilen.add(sprache.eineZeile(MarktSatz.DECKEL_UNLESBAR, Einsatz.keine()));
        } else {
            zeilen.add(sprache.eineZeile(MarktSatz.FREI, Einsatz.von("betrag",
                    sprache.betrag(Math.max(0L, werte.tagesdeckel()
                            - heuteSchon.getAsLong())))));
        }
        return zeilen;
    }

    /**
     * Die Antwort auf {@code /markt suchen} - Kopf, die billigsten Treffer als
     * {@link MarktSatz#ZEILE} und wie viele nicht gezeigt sind [11.12.2026].
     */
    static List<Component> suchZeilen(Sprache sprache, String gesucht,
            List<Kistenshop> treffer, int hoechstens) {
        return suchZeilen(sprache, gesucht, treffer, hoechstens, wer -> "?", "",
                ware -> false, w -> w);
    }

    /**
     * Wie oben, mit Anbieter und Besonderheit je Treffer [12.12.2026, Befund B40 Nr. 4].
     *
     * @param namen      Spielername zu einer Kennung - im Spiel {@code Spielername::von}
     * @param bundWort   was beim Bundshop als Anbieter steht - das Wort vom Bundschild
     * @param besonders  ob die Ware eine Besonderheit hat (Name, Verzauberung)
     * @param weltname   Schluessel der Welt zu ihrem Anzeigenamen [R50 D50]
     */
    static List<Component> suchZeilen(Sprache sprache, String gesucht,
            List<Kistenshop> treffer, int hoechstens,
            java.util.function.Function<java.util.UUID, String> namen, String bundWort,
            java.util.function.Predicate<de.freimarken.kern.Warenprobe> besonders,
            java.util.function.Function<String, String> weltname) {
        List<Component> zeilen = new ArrayList<>();
        if (treffer.isEmpty()) {
            zeilen.add(sprache.eineZeile(MarktSatz.SUCHE_LEER,
                    Einsatz.von("gegenstand", gesucht)));
            return zeilen;
        }
        zeilen.add(sprache.eineZeile(MarktSatz.SUCHE_KOPF,
                Einsatz.von("gegenstand", gesucht).mit("anzahl", treffer.size())));
        int zeigen = Math.min(treffer.size(), Math.max(1, hoechstens));
        for (Kistenshop shop : treffer.subList(0, zeigen)) {
            zeilen.add(sprache.eineZeile(MarktSatz.SUCHE_ZEILE, zeilenwerte(sprache, shop, weltname)
                    .mit("anbieter", shop.demBund() ? bundWort : namen.apply(shop.besitzer()))
                    .mit("besonders", besonders.test(shop.ware())
                            ? sprache.wort(MarktSatz.BESONDERS, Einsatz.keine()) : "")));
        }
        if (treffer.size() > zeigen) {
            zeilen.add(sprache.eineZeile(MarktSatz.SUCHE_MEHR,
                    Einsatz.von("weitere", treffer.size() - zeigen)));
        }
        return zeilen;
    }

    /**
     * Der Block "Haendler-Tipps" ueber der Liste [07.12.2026, C4]: bezahlte Hervorhebungen
     * stehender Spielershops, Zeilen wie die Bundzeilen. Ohne Tipp gibt es keinen Block -
     * auch keinen Kopf. Welche Shops noch stehen, entscheidet der Aufrufer.
     */
    static List<Component> tippZeilen(Sprache sprache, List<Kistenshop> tipps,
            java.util.function.Function<String, String> weltname) {
        List<Component> zeilen = new ArrayList<>();
        if (tipps.isEmpty()) {
            return zeilen;
        }
        zeilen.add(sprache.eineZeile(MarktSatz.TIPPS_KOPF, Einsatz.keine()));
        for (Kistenshop shop : tipps) {
            zeilen.add(sprache.eineZeile(MarktSatz.ZEILE, zeilenwerte(sprache, shop, weltname)));
        }
        return zeilen;
    }

    /** Die acht Werte einer Standzeile - die zwei Preisstuecke eingesetzt. */
    private static Einsatz zeilenwerte(Sprache sprache, Kistenshop stand,
            java.util.function.Function<String, String> weltname) {
        // [R50 D50] Der Anzeigename der Welt (welten.<welt>.anzeigename), nicht ihr Schluessel
        // mit Namensraum: "freimarken:markstadt" liest kein Spieler.
        return Einsatz.von("welt", weltname.apply(stand.schildWelt()))
                .mit("x", stand.schildX())
                .mit("y", stand.schildY())
                .mit("z", stand.schildZ())
                .mit("menge", stand.menge())
                .mit("ware", stand.ware().name())
                // DIE ZWEI BLICKWINKEL, und sie sind hier schon einmal vertauscht
                // worden (Shoptext, 08.11.2026): verkauftWare() heisst "der Shop
                // verkauft", also KAUFT der Kunde. Wer die zwei tauscht, bekommt an
                // einem Stand, der nur ankauft, die Zeile "Kauf 0 Mark".
                .mit("kauf", preisstueck(sprache, MarktSatz.KAUF,
                        stand.verkauftWare(), stand.kaufpreis()))
                .mit("verkauf", preisstueck(sprache, MarktSatz.VERKAUF,
                        stand.kauftWare(), stand.verkaufpreis()));
    }

    /**
     * Ein Preisstueck - oder NICHTS, wenn der Stand in dieser Richtung nicht handelt.
     *
     * <p>Dasselbe Mittel wie {@code parzelle.liste.mitbauer}: Ein leerer Wert
     * verschwindet rueckstandslos, und darum stehen die Trenner in den Stuecken. Ein
     * Stand, der nur ankauft, hat so gar keine Kaufangabe - statt einer "0 Mark", die
     * {@code Shopschild} als {@code PREIS_BEIDE_NULL} abweist.
     */
    private static String preisstueck(Sprache sprache, MarktSatz satz, boolean handelt,
            long preis) {
        return handelt
                ? sprache.wort(satz, Einsatz.von("preis", sprache.betrag(preis)))
                : "";
    }
}
