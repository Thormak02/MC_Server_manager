package de.freimarken.paper;

import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Stadtmarke;
import de.freimarken.kern.Wappen;
import java.util.List;
import java.util.Optional;

/**
 * Wohin der {@link Kartenlauf} die Freistaedte schreibt [Plan 15 Zeile 18a, K7].
 *
 * <p><b>Eine Schnittstelle, damit genau EINE Klasse BlueMap kennt</b> ({@link Stadtkarte}).
 * Der Lauf rechnet, vergleicht und uebergibt; ob und wie das auf eine Karte kommt, ist
 * Sache der Umsetzung. Ohne BlueMap auf dem Server wird keine BlueMap-Klasse geladen, und
 * der Lauf entsteht gar nicht.
 */
interface Kartenziel {

    /**
     * Zeigt diesen Stand - die Ebene ganz, wie sie ist. Was vorher dort stand und hier
     * fehlt, verschwindet.
     *
     * <p>Kehrt sofort zurueck: Geschrieben wird ausserhalb des Hauptfadens. Einen Fehler
     * dort schreibt die Umsetzung selbst ins Protokoll - und meldet ihn ueber
     * {@code gescheitert} an den Lauf zurueck [R3, K7-Fund 2]: Der hat den Stand schon als
     * geschrieben gemerkt und schriebe ihn sonst nie wieder, solange sich nichts aendert.
     *
     * @param gescheitert was geschieht, wenn dieser Stand nicht ganz auf die Karte kam -
     *                    gerufen aus dem Faden des Schreibens, also nur etwas, das einen
     *                    Merker setzt
     */
    void zeige(Stand stand, Runnable gescheitert);

    /**
     * Meldet sich ab und nimmt die Ebene von der Karte - beim Abschalten des Plugins.
     *
     * <p>Pflicht und nicht Ordnung: Ein angemeldeter Rueckruf riefe nach dem Abschalten in
     * ein Plugin, das keine Aufgaben mehr planen darf.
     */
    void beende();

    /**
     * Ob gerade eine Karte da ist, auf der Stadtschmuck erscheint - LIVE gefragt
     * [R3, K7-Fund 4].
     *
     * <p>Daran haengt, ob Stadtschmuck zu kaufen ist: Ohne Karte waere er Goldmark fuer
     * nichts. Gefragt bei jedem Kauf im Hauptfaden, also schnell und ohne Wurf.
     */
    boolean angemeldet();

    /**
     * Ob Stadtschmuck gerade zu sehen waere - der Zustand fuer den EINEN Riegel im
     * Kosmetikhaus ({@code Bescheid.OHNE_KARTE}) [R3, K7-Fund 4; R4].
     *
     * <p>Zwei Bedingungen, beide LIVE: die Karte ist eingeschaltet
     * ({@code muenzhaus.kosmetik.karte.an} - sonst nimmt der Lauf die ganze Ebene von der
     * Karte, und gekaufter Schmuck waere Goldmark fuer Unsichtbares), und das Ziel ist
     * angemeldet. Der Schalter zuerst: Ist er aus, wird BlueMap gar nicht gefragt.
     *
     * <p>Eine Methode und kein Lambda im Plugin: Nur so ist die Frage ohne Server zu
     * pruefen. Dass das Plugin genau sie hereingibt, mit den GELTENDEN Werten und dem
     * Feld beim Aufruf gelesen, haelt GrenzeTest 31ew.
     *
     * @param werte die Kartenwerte, die gerade gelten - nach jedem Neuladen die neuen
     * @param ziel  das Ziel der Karte, oder {@code null} ohne BlueMap
     */
    static boolean stadtschmuckSichtbar(Kosmetikwerte.Kartenwerte werte, Kartenziel ziel) {
        return werte.an() && ziel != null && ziel.angemeldet();
    }

    /**
     * Was auf der Karte steht - unveraenderlich, weil es den Faden wechselt.
     *
     * <p>Der Lauf vergleicht zwei Staende mit {@code equals} und schreibt nur, wenn sie
     * sich unterscheiden. Darum gehoeren die Kartenwerte hinein: Eine geaenderte Deckkraft
     * ist eine andere Karte, auch wenn keine Stadt sich bewegt hat.
     *
     * @param werte   wie die Karte aussieht - und ob es sie gibt ({@code an})
     * @param ebene   der Name der Ebene aus der Sprachdatei, Klartext
     * @param staedte je gezeigter Stadt ihre Marke und ihre Zeilen
     */
    record Stand(Kosmetikwerte.Kartenwerte werte, String ebene, List<Stadt> staedte) {

        public Stand {
            staedte = List.copyOf(staedte);
        }
    }

    /**
     * Eine Stadt auf der Karte und ihre Zeilen.
     *
     * @param marke  was gerechnet ist - Flaeche, Farbe, Banner, Zahlen
     * @param detail die Zeilen beim Anklicken, KLARTEXT aus der Sprachdatei (maskiert wird
     *               beim Schreiben)
     * @param wappen das eingetragene Stadtwappen [09.12.2026, E16] - es steht VOR dem
     *               gekauften Stadtbanner auf der Karte; im Stand, damit der Vergleich des
     *               Kartenlaufs ein neues Wappen sieht
     */
    record Stadt(Stadtmarke marke, List<String> detail, Optional<Wappen> wappen) {

        public Stadt {
            detail = List.copyOf(detail);
            wappen = wappen == null ? Optional.empty() : wappen;
        }

        /** Eine Stadt ohne Stadtwappen. */
        Stadt(Stadtmarke marke, List<String> detail) {
            this(marke, detail, Optional.empty());
        }
    }
}
