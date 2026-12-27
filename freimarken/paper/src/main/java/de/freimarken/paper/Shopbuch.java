package de.freimarken.paper;

import de.freimarken.kern.Arbeitsriegel;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Shopweg;
import de.freimarken.kern.Shopablage;
import de.freimarken.kern.Shopschild;
import de.freimarken.kern.Warenprobe;
import de.freimarken.kern.Wirtschaftsstand;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Die Kistenshops - die eine Stelle, die anlegt und abbaut.
 *
 * <p>Kein Bukkit, derselbe Schnitt wie bei {@link Mietbuch} und {@link Mietlauf}. Das
 * Spiel kommt ueber zwei Schnittstellen herein: {@link Warenleser} loest eine Ware auf,
 * {@link Zugriff} sagt, ob ein Spieler an einer Stelle darf. Alles andere - welcher
 * Bescheid, welche Reihenfolge, welche Absage - ist ohne Server pruefbar.
 *
 * <p><b>Die Kistenstelle wird eigens geprueft, und das ist eine Luecke der Vorbilder.</b>
 * Ein Schild haengt auf eigenem Grund, die Kiste steht einen Block weiter auf fremdem:
 * Dann verkaufte dieser Shop die Ware eines anderen. ChestShop deckt das nur ueber
 * Fremdplugins ab ({@code CHECK_ACCESS_FOR_SHOP_USE}, LWC, WorldGuard, Residence);
 * QuickShop #2539 nennt denselben Fall von der anderen Seite - "they can place a hopper
 * underneath it to obtain the items". Hier ist die Frage Teil des Anlegens: Wer an der
 * KISTE nicht handeln darf, bekommt dort keinen Shop.
 *
 * <p><b>Nichts hiervon wirft nach aussen.</b> Jede Tat antwortet mit einem Bescheid, auch
 * wenn die Datenbank schweigt. Ein Wurf aus dem Schildschreiben liesse den Spieler mit
 * einem halben Schild stehen.
 */
final class Shopbuch {

    /** Was aus einer Tat geworden ist. */
    enum Bescheid {
        /** Der Shop steht. */
        ANGELEGT,
        /** Der Shop ist weg. */
        ABGEBAUT,
        /** Das Schild ist falsch beschriftet - {@link Anlage#fehler} nennt, wie. */
        SCHILD_FEHLERHAFT,
        /** Neben dem Schild steht keine Kiste. */
        KEINE_KISTE,
        /** An der Kiste darf dieser Spieler nicht handeln - sie gehoert einem anderen. */
        FREMDE_KISTE,
        /**
         * An dieser Kiste haengt schon der Shop eines anderen.
         *
         * <p>Ein anderer Fall als {@link #FREMDE_KISTE}: Dort gehoert der ORT einem
         * anderen, hier die KISTE. Draussen vor der Stadt gehoert kein Ort jemandem,
         * und dann ist das Shopschild die einzige Besitzerklaerung, die eine Kiste
         * tragen kann.
         */
        FREMDER_SHOP,
        /** An diesem Schild haengt schon ein Shop. */
        SCHON_EIN_SHOP,
        /** Das Fragezeichen, aber die Kiste ist leer oder haelt mehrere Arten. */
        WARE_UNKLAR,
        /** Den getippten Gegenstand gibt es nicht. */
        WARE_UNBEKANNT,
        /** Ein Bundshop, aber der Spieler hat das Recht dafuer nicht. */
        KEIN_BUNDRECHT,
        /**
         * Die Freistadt, in der die Kiste steht, hat noch kein LADENRECHT.
         *
         * <p>Ein anderer Fall als {@link #FREMDE_KISTE}: Dort darf DIESER Spieler
         * nicht, hier darf NIEMAND - auch die Stadtbesitzerin nicht. Das ist der
         * ganze Zweck der Auflage aus Plan 16; eine Ausnahme fuer sie machte den
         * Riegel zu einem Riegel gegen ihre Buerger.
         *
         * <p>{@link Anlage#stadt} und {@link Anlage#auflage} tragen den Namen der
         * Stadt und den Grund - der Satz an den Spieler nennt beides.
         */
        KEIN_LADENRECHT,

        /**
         * Hier darf ueberhaupt kein Shop stehen - nicht auf privatem Bauland.
         *
         * <p>[Chat 27.11.2026] "in der parzelle sind shops verboten, nur in der
         * mall oder in der eigenen stadt mit freihandels lizens / stadtrecht
         * erlaubt (kostet geld)". Betrifft die Parzelle, den Werder, die
         * Wolkeninsel und jede Farmwelt.
         *
         * <p>Ein eigener Bescheid und nicht {@link #KEIN_LADENRECHT}: Jener
         * sagt "deine Stadt erfuellt etwas nicht" und hat einen naechsten
         * Schritt. Dieser sagt "hier nicht, geh woanders hin" - eine andere
         * Absage mit einer anderen Antwort.
         */
        KEIN_HANDELSPLATZ,
        /**
         * Die Stadt nimmt eine Ladengebuehr, und er kann sie nicht zahlen [Teil E6].
         *
         * <p>Ein eigener Bescheid und nicht {@link #KEIN_LADENRECHT}: Dort darf
         * NIEMAND einen Laden anlegen, hier darf er nur gerade nicht - mit mehr Geld
         * schon. Wer "die Stadt hat kein Ladenrecht" laese, wartete auf den
         * Stadtbesitzer statt Mark zu verdienen.
         *
         * <p>{@link Anlage#gebuehr} traegt den Betrag, damit der Satz ihn nennen kann.
         */
        LADENGEBUEHR_ZU_TEUER,
        /**
         * Ein Bundschild, das je Stueck mehr ankauft, als die Gewinnung an Lohn bringt
         * [gebaut 11.12.2026, {@link Arbeitsriegel}]. {@link Anlage#gebuehr} traegt dabei
         * den hoechsten erlaubten Ankaufpreis fuer die Menge des Schildes.
         */
        MEHR_ALS_DIE_ARBEIT,
        /**
         * Ein Bundschild, das ankauft, wofuer kein Lohn zum Vergleichen steht - eine Ware
         * mit Besonderheit oder ein Gegenstand ohne Eintrag in der Herkunftstafel - und der
         * nicht in {@code bundesmarkt.ankauf-ohne-lohn} freigegeben ist [B40, 12.12.2026].
         * Vorher liess der blinde Riegel so jeden Preis durch.
         */
        OHNE_LOHN_ZUM_VERGLEICH,
        // DREI BESCHEIDE STANDEN HIER EINEN HALBEN TAG LANG und sind am 10.11.2026
        // wieder gegangen: BUND_ZWEI_RICHTUNGEN, BUND_KAUFT_NICHT und
        // BUND_MENGE_UNEBEN. Sie gehoerten zur Tafel bundesmarkt.ankauf, und die ist
        // gefallen - der Preis steht auf dem Schild. Damit ist ein Ankaufstand des
        // Bundes ein gewoehnlicher Kistenshop ohne Besitzer, und was an einem Schild
        // schiefgehen kann, sagen die Bescheide darueber.
        //
        // Der dritte war der Riegel gegen einen Rundlauf zwischen Tafelpreis und
        // Schildpreis. Ohne Tafel haelt der Satz Kistenshop beide Preise selbst ("der
        // Verkaufspreis darf nie ueber dem Kaufpreis liegen"), und der Rundlauf ist
        // unmoeglich - ein Bundschild darf wieder beide Richtungen tragen.
        /** Hier haengt gar kein Shop - beim Abbauen. */
        KEIN_SHOP,
        /** Die Datenbank hat geschwiegen. Steht im Protokoll. */
        GESTOERT
    }

    /**
     * Das Ergebnis von {@link #anlege}.
     *
     * @param shop   bei {@link Bescheid#ANGELEGT} der neue Shop, sonst {@code null}
     * @param fehler bei {@link Bescheid#SCHILD_FEHLERHAFT} der Grund, sonst {@code null}
     * @param zeile  bei {@link Bescheid#SCHILD_FEHLERHAFT} die Zeilennummer 1 bis 4,
     *               sonst 0. Ein Spieler soll lesen, WO er nachsehen muss
     * @param stadt  bei {@link Bescheid#KEIN_LADENRECHT} der Name der Freistadt, sonst
     *               {@code null}. Der NAME und nicht die Parzelle: Was der Satz
     *               einsetzt, ist ein Wort - gaebe es hier den ganzen Stadtsatz,
     *               muesste der Sendeort ihn auspacken, und das waere eine zweite
     *               Stelle, die weiss, wie eine Stadt heisst
     * @param auflage bei {@link Bescheid#KEIN_LADENRECHT} der GRUND, sonst
     *               {@code null}. Nie {@code ERFUELLT}: Mit dem gaebe es diesen
     *               Bescheid nicht, und das Wort dazu wirft
     * @param gebuehr bei {@link Bescheid#LADENGEBUEHR_ZU_TEUER} der Betrag, den die
     *               Stadt nimmt, sonst 0. Der Satz nennt ihn - eine Absage, die nicht
     *               sagt, wie viel fehlt, laesst den Spieler raten
     */
    record Anlage(Bescheid bescheid, Kistenshop shop, Shopschild.Fehler fehler,
                  int zeile, String stadt, Freistadtbuch.Auflage auflage,
                  long gebuehr) {
    }

    /**
     * Loest eine Ware auf - die eine Bukkit-Naht fuer Gegenstaende.
     *
     * <p>Zwei Wege, und beide kommen von Lumia: ein getippter Name oder ein Fragezeichen.
     * Der zweite ist seit der Entscheidung vom 08.11.2026 der Normalweg, denn verzauberte
     * Ausruestung passt auf kein Schild.
     */
    interface Warenleser {

        /**
         * Die Ware aus einem getippten Namen - oder {@code null}, wenn es sie nicht gibt.
         *
         * <p>Die Probe ist ein UNVERAENDERTES Exemplar: Wer {@code DIAMOND_PICKAXE}
         * tippt, handelt eine gewoehnliche Spitzhacke und keine verzauberte. Wer eine
         * verzauberte handeln will, legt sie in die Kiste und tippt ein Fragezeichen -
         * das ist der ganze Grund, warum es diesen zweiten Weg gibt.
         */
        Warenprobe ausNamen(String getippt);

        /**
         * Die EINE Warenart in dieser Kiste - oder {@code null}.
         *
         * <p>{@code null} heisst: leer, oder mehr als eine Art darin. Das ist Lumias
         * Regel, woertlich - "funktioniert jedoch nur, wenn von diesem Item nur ein
         * Gegenstand in der Kiste enthalten ist". Mit zwei Arten waere nicht zu
         * entscheiden, welche gemeint ist, und ein geratener Shop verkauft die falsche
         * Ware.
         */
        Warenprobe ausKiste(String welt, int x, int y, int z);

        /**
         * Ob an dieser Stelle ein Behaelter steht, der ein Shop sein darf.
         *
         * <p>Kiste, Redstonetruhe und Fass - nicht Ofen und Spender (QuickShops eigene
         * Warnliste nennt sie: mehrere Slots, Redstone-Zugriff) und ausdruecklich keine
         * Shulkerkiste: QuickShop #1889 liess mit einer Shulkerkiste als Shopblock
         * Shulker in Shulker, gegen das Vanilla-Verhalten.
         */
        boolean taugtAlsShopkiste(String welt, int x, int y, int z);

        /**
         * Der Gegenstand dieser Ware wie in {@code /give} - oder {@code null}, wenn sie
         * eine Besonderheit hat (Name, Verzauberung). Fuer den Lohnriegel am Bundschild
         * ({@link Arbeitsriegel}); der Kern kennt nur den Text der Ware.
         */
        String gegenstandsname(Warenprobe ware);
    }

    /**
     * Ob ein Spieler an einer Stelle handeln darf - die zweite Bukkit-Naht.
     *
     * <p>Dahinter liegt {@code Schutzwache.darfHandeln}, also derselbe Entscheid, der
     * ueber jeden Blockklick faellt. Eine zweite Rechtefrage daneben liefe auseinander -
     * und dann duerfte jemand einen Shop anlegen, wo er nicht bauen darf.
     */
    interface Zugriff {
        boolean darf(UUID wer, String welt, int x, int y, int z);
    }

    private final Shopablage ablage;
    private final Warenleser waren;
    private final Zugriff zugriff;
    private final Wirtschaftsstand wirtschaft;

    /**
     * Das Buch der Freistaedte - oder {@code null}, wenn es in diesem Lauf keine gibt.
     *
     * <p><b>Das Objekt selbst und keine dritte Naht</b>, obwohl diese Klasse sonst
     * alles ueber schmale Schnittstellen hereinnimmt: Jene zwei gibt es, weil dahinter
     * BUKKIT liegt und eine Probe sonst einen Server braeuchte. {@link Freistadtbuch}
     * liegt im Kern und kennt kein Bukkit - eine Attrappe davor waere eine Nachbildung
     * der Entscheidung, die der Kern schon trifft, und die Proben liefen gegen die
     * Nachbildung statt gegen die Regel.
     *
     * <p><b>Darf {@code null} sein, anders als {@link #wirtschaft}</b>: Fehlt die
     * Freistaedtewelt in der config.yml, entsteht gar kein Buch, und der Start sagt das
     * mit zwei eigenen Zeilen. Ein Wurf hier machte aus einer fehlenden Welt einen
     * Server ohne Kistenshops.
     */
    private final Freistadtbuch freistaedte;

    /**
     * Ob an dieser Stelle eine Ladeneinheit liegt - die Mall.
     *
     * <p>Eine Naht und kein Verzeichnis hier: Das Nachsehen braucht einen
     * {@code Location} und damit Bukkit, und {@code Ladenschutz.einheitAn} ist
     * schon die EINE Stelle, die es tut. Ein zweites Verzeichnis in diesem Buch
     * liefe von jenem weg.
     */
    interface Ladenfrage {

        /**
         * Ob diese Stelle in einer Ladeneinheit liegt.
         *
         * <p>MIT der Hoehe: Eine Ladeneinheit ist ein QUADER, und in einer
         * Markthalle liegen mehrere Stockwerke uebereinander. Ohne y waere der
         * Laden im Erdgeschoss die Erlaubnis fuer das Dach darueber.
         */
        boolean inEinerEinheit(String welt, int x, int y, int z);
    }

    /**
     * Ob an dieser Stelle PRIVATES Bauland liegt - Parzelle, Werder, Wolke.
     *
     * <p>Dieselbe Quelle, die die Weltregeln fragen
     * ({@code de.freimarken.kern.Zustaendigkeit}): "gehoert dieser Block
     * jemandem". Eine zweite Vorstellung davon waere genau die Luecke, vor der
     * jene Schnittstelle warnt.
     */
    interface Baulandfrage {

        /** Ob diese Stelle zu einer Besitzeinheit gehoert. */
        boolean istPrivatesBauland(String welt, int x, int z);
    }

    private final Ladenfrage laeden;
    private final Baulandfrage bauland;

    private final Logger protokoll;

    /**
     * @param wirtschaft der Halter und kein Schnappschuss - FUND VOM 10.11.2026. Das
     *                   Bundwort kam bis dahin als Text von der Wache herein, also aus
     *                   dem Stand beim SERVERSTART. Ein {@code /freimarken neuladen} baut
     *                   absichtlich kein Objekt neu, und darum wirkte ein geaendertes
     *                   {@code handel.bundshop-wort} nie - waehrend der Befehl
     *                   "uebernommen" meldete. Dieselbe Falle wie bei den Gebuehren in
     *                   {@code Shophandel}, gefunden beim Bau des Bundesmarktes
     * @param freistaedte das Buch der Freistaedte, oder {@code null} - siehe das Feld.
     *                   Ein Wert und kein spaeterer Nachtrag: Eine Regel, die gebaut
     *                   und gruen geprueft ist und nicht verdrahtet wird, ist im Spiel
     *                   unsichtbar wirkungslos, und ein vergessener Setzer faellt
     *                   niemandem auf. So fragt der Uebersetzer jede einzelne
     *                   Erzeugungsstelle
     */
    Shopbuch(Shopablage ablage, Warenleser waren, Zugriff zugriff,
            Wirtschaftsstand wirtschaft, Freistadtbuch freistaedte,
            Ladenfrage laeden, Baulandfrage bauland, Logger protokoll) {
        if (wirtschaft == null) {
            throw new IllegalArgumentException("Ohne Wirtschaftsstand gibt es kein"
                    + " Bundwort - und das wird im AUGENBLICK des Schildschreibens"
                    + " gefragt, nicht beim Start");
        }
        this.ablage = ablage;
        this.waren = waren;
        this.zugriff = zugriff;
        this.wirtschaft = wirtschaft;
        this.freistaedte = freistaedte;
        this.laeden = laeden;
        this.bauland = bauland;
        this.protokoll = protokoll;
    }

    /**
     * Legt einen Shop an - aus einem beschriebenen Schild und der Kiste daneben.
     *
     * <p><b>Die Reihenfolge der Absagen ist die der Kosten</b>, wie beim Mieten: erst das
     * Schild selbst (keine Abfrage), dann die Kiste in der Welt, dann das LADENRECHT der
     * Stadt, dann das Recht an der Kiste, dann die Ablage. Ein Spieler, der sich vertippt
     * hat, bekommt seine Absage, ohne dass die Datenbank gefragt wurde.
     *
     * <p>Das Ladenrecht steht dabei VOR dem Recht an der Kiste, und das ist nicht die
     * Kostenreihenfolge, sondern die der LAGE: Wo ueberhaupt kein Laden entstehen darf,
     * hilft es niemandem zu erfahren, wem die Kiste gehoert. Es fragt dabei selbst eine
     * Ablage (das Besitzlager, und ueber die Auflage die Grundstuecke) - die Zeile
     * darueber meint mit "die Ablage" die zwei SHOPfragen, und die bleiben zuletzt.
     *
     * <p><b>Eine Ausnahme davon ist die WARE, und sie steht zuletzt</b> [08.11.2026]:
     * Die zwei Ablagefragen sind eine Map im Arbeitsspeicher, das Lesen der Kiste ist ein
     * Griff in die Welt - und viel wichtiger ist, welche Absage der Spieler LIEST. Haengt
     * an der Kiste schon ein fremder Shop, soll das dastehen und nicht "die Kiste sagt
     * nicht, was du handeln willst", bloss weil der fremde Shop gerade ausverkauft ist.
     *
     * @param wer        wer das Schild beschrieben hat
     * @param welt       die Welt des Schildes
     * @param kisteX     wo die Kiste steht - von der Wache gefunden, weil nur sie die
     *                   sechs Nachbarn des Schildes ansehen kann
     * @param darfBund   ob dieser Spieler Bundshops anlegen darf
     * @param darfUeberall ob er {@code freimarken.bauen.ueberall} hat. Das Teamrecht
     *                   darf ein zweites Schild an eine fremde Shopkiste haengen,
     *                   damit ein verlassener Shop erreichbar bleibt. Hereingegeben
     *                   und nicht hier erfragt: Diese Klasse sieht keinen
     *                   {@code Player}, und genau deshalb ist sie ohne Server
     *                   pruefbar
     */
    Anlage anlege(UUID wer, String welt, int schildX, int schildY, int schildZ,
            int kisteX, int kisteY, int kisteZ, String[] zeilen, boolean darfBund,
            boolean darfUeberall) {
        // Das Bundwort aus dem HALTER und nicht als Argument - siehe den Konstruktor.
        Shopschild.Ergebnis gelesen = Shopschild.lies(zeilen,
                wirtschaft.werte().handel().bundWort());
        if (!gelesen.gelungen()) {
            return new Anlage(Bescheid.SCHILD_FEHLERHAFT, null, gelesen.fehler(),
                    gelesen.zeile(), null, null, 0L);
        }
        Shopschild.Gelesen schild = gelesen.schild();
        if (schild.bundshop() && !darfBund) {
            return absage(Bescheid.KEIN_BUNDRECHT);
        }
        // Die Kiste in der WELT, bevor die Ablage gefragt wird: Ein Schild ohne Kiste
        // daneben ist der haeufigste Fehlversuch, und er kostet keine Abfrage.
        if (!waren.taugtAlsShopkiste(welt, kisteX, kisteY, kisteZ)) {
            return absage(Bescheid.KEINE_KISTE);
        }
        // DAS LADENRECHT DER STADT [Plan 16, Teil E3b], und es steht VOR der
        // BESITZFRAGE an der Kiste (nicht vor der Frage, ob dort ueberhaupt eine
        // steht - die bleibt die erste): Wo gar kein Laden entstehen darf, hilft es
        // dem Spieler nicht zu erfahren, wem die Kiste gehoert - er kaufte ein
        // Grundstueck, das nichts aendert. Eine Absage, die auf einen Ausweg zeigt,
        // den es nicht gibt, ist schlechter als gar keine.
        Anlage ohneLadenrecht = ortsabsage(welt, kisteX, kisteY, kisteZ,
                schild.bundshop());
        if (ohneLadenrecht != null) {
            return ohneLadenrecht;
        }
        // Die KISTENSTELLE und nicht die Schildstelle - siehe den Klassenkopf. Dass er am
        // Schild bauen durfte, hat die Schutzwache schon entschieden, als er es setzte;
        // die Kiste kann einem anderen gehoeren.
        if (!schild.bundshop() && !zugriff.darf(wer, welt, kisteX, kisteY, kisteZ)) {
            return absage(Bescheid.FREMDE_KISTE);
        }
        // DIE ZWEI ABLAGEFRAGEN - und sie stehen beide VOR der Warenpruefung.
        //
        // Die zweite ist neu [08.11.2026] und die andere Haelfte des Kistenschutzes:
        // Wer die Kiste nicht OEFFNEN kann, haengt sonst einfach ein eigenes Schild
        // daneben und verkauft die fremde Ware auf sein Konto; mit dem Fragezeichen
        // sogar automatisch die, die drin liegt. Die Pruefung darueber sieht das
        // nicht: zugriff.darf fragt den ORT, und draussen vor der Stadt gehoert kein
        // Ort jemandem - das Shopschild ist dort die einzige Besitzerklaerung, die
        // eine Kiste tragen kann.
        //
        // DIE REIHENFOLGE IST DIE DER LAGE DES SPIELERS, nicht die der Kosten (beide
        // Fragen sind eine Map im Arbeitsspeicher - dahinter liegt
        // ZwischenspeicherShops). Wer sein EIGENES Schild ueberschreibt, soll "hier
        // haengt schon ein Shop" lesen und nicht "da haengt ein fremder": Das Schild
        // ist das, worauf er gerade tippt.
        //
        // UND BEIDE VOR DER WARE, aus demselben Grund: Sonst liest das Fragezeichen
        // die fremde Kiste, und wenn Annas Shop gerade ausverkauft ist, bekaeme Bert
        // "die Kiste sagt nicht, was du handeln willst" zu lesen. Dann wartet er auf
        // Ware, wo kein Warten hilft.
        //
        // Direkt an der Ablage und mit eigenem Fang: Ein Wurf gibt GESTOERT, und dann
        // entsteht kein Shop. Das ist hier die sichere Richtung - ein Schild tippt er
        // neu, eine gekaperte Kiste bekommt niemand zurueck. Die milderen Wege
        // anDemSchild und anDerKiste dieser Klasse passen dafuer NICHT: Jener gibt
        // bei einer Stoerung null und dieser eine leere Liste, und beides heisst hier
        // "nur zu".
        try {
            if (ablage.anDemSchild(welt, schildX, schildY, schildZ) != null) {
                return absage(Bescheid.SCHON_EIN_SHOP);
            }
            // ZWEITES_SCHILD, und das ist der eine Weg, den eine FREIGABE nicht
            // oeffnet: Wer an einer fremden Kiste ein eigenes Schild anhaengen duerfte,
            // verkaufte fremde Ware auf sein Konto - genau das Loch vom 08.11.2026, und
            // der Besitzer saehe nur, dass seine Kiste leerer wird. Die Begruendung
            // steht bei Shopweg.ZWEITES_SCHILD.
            if (Kistenshop.ersterFremder(
                    ablage.anDerKiste(welt, kisteX, kisteY, kisteZ), wer,
                    Shopweg.ZWEITES_SCHILD, darfUeberall, darfBund) != null) {
                return absage(Bescheid.FREMDER_SHOP);
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Shops an " + welt + " " + kisteX + "/"
                    + kisteY + "/" + kisteZ + " nicht lesbar - es entsteht kein"
                    + " Shop", fehler);
            return absage(Bescheid.GESTOERT);
        }
        Warenprobe ware = schild.warenangabe() == Shopschild.Warenangabe.AUS_KISTE
                ? waren.ausKiste(welt, kisteX, kisteY, kisteZ)
                : waren.ausNamen(schild.material());
        if (ware == null) {
            return absage(schild.warenangabe() == Shopschild.Warenangabe.AUS_KISTE
                    ? Bescheid.WARE_UNKLAR
                    : Bescheid.WARE_UNBEKANNT);
        }
        try {
            // Ein neuer Shop hat KEINE Freigaben - niemand ausser dem Besitzer darf an
            // die Kiste, bis er jemanden ausdruecklich eintraegt. Die leere Menge ist
            // hier die sichere Richtung und zugleich die einzige, die ein BUNDSHOP haben
            // darf: Er gehoert niemandem, also kann ihn auch niemand freigeben.
            Kistenshop shop = new Kistenshop(welt, schildX, schildY, schildZ, kisteX,
                    kisteY, kisteZ, schild.bundshop() ? null : wer, schild.menge(),
                    schild.kaufpreis(), schild.verkaufpreis(), ware, Set.of());
            // DER LOHNRIEGEL [11.12.2026]: Ein Bundschild zahlt nie mehr als die Arbeit.
            // Die Regel steht in Arbeitsriegel; hier wird nur gefragt.
            Arbeitsriegel.Urteil arbeit = urteilUeber(shop);
            if (!arbeit.erlaubt()) {
                return new Anlage(arbeit.ausgang() == Arbeitsriegel.Ausgang.ZU_TEUER
                        ? Bescheid.MEHR_ALS_DIE_ARBEIT : Bescheid.OHNE_LOHN_ZUM_VERGLEICH,
                        null, null, 0, null, null, arbeit.hoechsterPreis());
            }
            // DIE LADENGEBUEHR [Teil E6], und sie steht GANZ HINTEN: Der Shop ist
            // beschlossen, alles andere ist geprueft. Weiter vorn zahlte ein Spieler
            // und laese danach "die Kiste sagt nicht, was du handeln willst".
            //
            // GEPRUEFT wird hier, GEBUCHT nach dem Schreiben - die Begruendung steht
            // bei pruefeLadengebuehr: Wer nicht zahlen kann, soll keinen Shop bekommen
            // UND kein Geld verlieren.
            Freistadtbuch.Ladengebuehr gebuehr = ladengebuehr(welt, kisteX, kisteZ,
                    wer, schild.bundshop());
            if (gebuehr.faellt() && !gebuehr.bezahlbar()) {
                return new Anlage(Bescheid.LADENGEBUEHR_ZU_TEUER, null, null, 0, null,
                        null, gebuehr.betrag());
            }
            ablage.schreibe(shop);
            if (gebuehr.faellt()) {
                erhebe(welt, kisteX, kisteZ, wer, gebuehr.betrag());
            }
            protokoll.info("Kistenshop angelegt: " + shop.schluessel() + " - "
                    + shop.menge() + "x " + ware.name() + ", "
                    + Shopschild.preistext(shop.kaufpreis(), shop.verkaufpreis())
                    + (shop.demBund() ? " (Bund)" : " von " + wer));
            return new Anlage(Bescheid.ANGELEGT, shop, null, 0, null, null, 0L);
        } catch (RuntimeException fehler) {
            // Auch ein IllegalArgumentException aus dem Satz Kistenshop landet hier, und
            // das ist gewollt: Shopschild prueft dasselbe schon und laesst nichts durch,
            // was der Satz abweist. Bleibt doch etwas, ist es ein Fehler des Programms -
            // und dann soll der Spieler eine Absage lesen und keinen halben Shop haben.
            protokoll.log(Level.WARNING, "Kistenshop an " + welt + " " + schildX + "/"
                    + schildY + "/" + schildZ + " liess sich nicht anlegen", fehler);
            return absage(Bescheid.GESTOERT);
        }
    }

    /**
     * Das Urteil des Lohnriegels ueber einen Shop - beim Anlegen und fuer den
     * Startbericht ueber die stehenden Schilder dieselbe Frage.
     */
    Arbeitsriegel.Urteil urteilUeber(Kistenshop shop) {
        // Den Namen (eine Deserialisierung) nur fuer einen Ankauf des Bundes holen: Bei
        // allen anderen antwortet der Riegel NICHT_BETROFFEN, ohne ihn anzusehen - und
        // eine unlesbare Spielerware machte sonst den ganzen Bericht "nicht lesbar".
        boolean betroffen = shop.demBund() && shop.kauftWare();
        return Arbeitsriegel.pruefe(shop.demBund(),
                betroffen ? waren.gegenstandsname(shop.ware()) : null,
                shop.menge(), shop.verkaufpreis(), wirtschaft.werte().markt(),
                wirtschaft.werte().verdienst().loehne());
    }

    /**
     * Was ein Ankaufschild des Bundes nach der Preisliste zahlen soll - {@code -1}, wenn die
     * Liste nichts dazu sagt. Nie mehr als der eigene Verkaufspreis des Schildes, sonst
     * kaufte man vorn und verkaufte hinten mit Gewinn.
     */
    long listenpreis(Warenprobe ware, int menge, long kaufpreis) {
        if (ware == null) {
            return -1L;
        }
        long liste = wirtschaft.werte().markt().listenpreis(waren.gegenstandsname(ware),
                menge);
        if (liste < 1L) {
            return -1L;
        }
        return kaufpreis > 0L ? Math.min(liste, kaufpreis) : liste;
    }

    /** Stellt den Ankaufpreis eines Bundshops um. Wirft, wenn die Datenbank schweigt. */
    void stelleAnkauf(Kistenshop shop, long neuerPreis) {
        if (!shop.demBund()) {
            throw new IllegalArgumentException("Kein Bundshop: " + shop.schluessel());
        }
        ablage.schreibe(new Kistenshop(shop.schildWelt(), shop.schildX(), shop.schildY(),
                shop.schildZ(), shop.kisteX(), shop.kisteY(), shop.kisteZ(), null,
                shop.menge(), shop.kaufpreis(), neuerPreis, shop.ware(),
                shop.freigegeben()));
    }

    /** Der Startbericht des Lohnriegels ueber alle stehenden Schilder. */
    List<String> arbeitsbericht() {
        List<Arbeitsriegel.Benannt> zeilen = new java.util.ArrayList<>();
        for (Kistenshop shop : ablage.alle()) {
            zeilen.add(new Arbeitsriegel.Benannt("Bundschild " + shop.schluessel() + " ("
                    + shop.menge() + "x " + shop.ware().name() + " fuer "
                    + shop.verkaufpreis() + ")", urteilUeber(shop)));
        }
        return Arbeitsriegel.bericht(zeilen, wirtschaft.werte().markt());
    }

    /**
     * Baut den Shop an diesem Schild ab.
     *
     * <p>Gerufen vom Abbauen des Schildes UND vom Herabfallen, wenn der Block darunter
     * verschwindet. Darum ist {@link Bescheid#KEIN_SHOP} kein Fehler: Dieselbe Stelle
     * wird von zwei Seiten gemeldet, und das zweite Mal soll nicht klagen.
     *
     * <p><b>Die Ware bleibt in der Kiste.</b> Ein abgebauter Shop ist kein Verlust - das
     * Schild ist weg, die Kiste steht da, der Besitzer raeumt sie aus. Das ist der
     * Unterschied zur Raeumung eines Ladens, bei der die Ware ins Abholfach wandert: Dort
     * verliert der Spieler seinen Zugang, hier nicht.
     */
    Bescheid baueAb(String welt, int schildX, int schildY, int schildZ) {
        try {
            Kistenshop shop = ablage.anDemSchild(welt, schildX, schildY, schildZ);
            if (shop == null) {
                return Bescheid.KEIN_SHOP;
            }
            ablage.loesche(welt, schildX, schildY, schildZ);
            protokoll.info("Kistenshop abgebaut: " + shop.schluessel() + " - "
                    + shop.ware().name() + " bleibt in der Kiste.");
            return Bescheid.ABGEBAUT;
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Kistenshop an " + welt + " " + schildX + "/"
                    + schildY + "/" + schildZ + " liess sich nicht abbauen", fehler);
            return Bescheid.GESTOERT;
        }
    }

    /**
     * Der Shop an diesem Schild, oder {@code null} - fuer die Wache.
     *
     * <p>Gibt bei einer Stoerung {@code null} und klagt. Das ist die mildeste von drei
     * Moeglichkeiten: Der Klick bewirkt nichts, und was wirklich war, steht im Protokoll.
     */
    Kistenshop anDemSchild(String welt, int x, int y, int z) {
        try {
            return ablage.anDemSchild(welt, x, y, z);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Kistenshop an " + welt + " " + x + "/" + y + "/"
                    + z + " nicht lesbar", fehler);
            return null;
        }
    }

    /**
     * Ob an dieser Stelle eine SHOPKISTE steht - der heisse Pfad.
     *
     * <p>Die Frage, die bei jedem Trichtertakt, jeder Explosion und jedem Kolben gestellt
     * wird. Dahinter liegt {@code ZwischenspeicherShops}, also der Arbeitsspeicher und
     * nicht das Netz.
     *
     * <p><b>Bei einer Stoerung TRUE.</b> Das ist die umgekehrte Richtung als bei
     * {@link #anDemSchild}, und sie ist Absicht: Hier heisst die Antwort "schuetze diese
     * Kiste". Ein stilles Nein bei stummer Ablage waere eine Markthalle, aus der jeder
     * Trichter abzieht, solange die Datenbank schweigt - und eine leergezogene Kiste
     * bekommt niemand zurueck. Dass der Zwischenspeicher gar nicht fragen muss, macht
     * den Fall selten; selten ist nicht nie.
     */
    boolean istShopkiste(String welt, int x, int y, int z) {
        try {
            return !ablage.anDerKiste(welt, x, y, z).isEmpty();
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Shopkisten an " + welt + " " + x + "/" + y + "/"
                    + z + " nicht lesbar - die Kiste wird geschuetzt", fehler);
            return true;
        }
    }

    /**
     * Alle Shops an dieser Kiste - fuer den Kistenschutz.
     *
     * <p>Gibt bei einer Stoerung eine leere Liste. Wer die Kiste SCHUETZEN will, fragt
     * {@link #istShopkiste}; diese Antwort ist fuer die Meldung, wem sie gehoert, und da
     * ist eine leere Liste ehrlicher als eine erfundene.
     */
    List<Kistenshop> anDerKiste(String welt, int x, int y, int z) {
        try {
            return ablage.anDerKiste(welt, x, y, z);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Shopkisten an " + welt + " " + x + "/" + y + "/"
                    + z + " nicht lesbar", fehler);
            return List.of();
        }
    }

    /**
     * Die Bundshops, deren SCHILD in diesem Kasten steht - fuer den Startlauf nach einem
     * Altfurt-Einspielen [R59].
     *
     * <p><b>Wirft</b> bei einer Stoerung (IllegalStateException der Ablage), anders als
     * {@link #anDerKiste}: Eine leere Liste hiesse dort "nichts veraltet", und der Lauf
     * merkte einen Stand, obwohl er nie nachgesehen hat.
     */
    List<Kistenshop> bundshopsIm(String welt, int x, int y, int z, int radius) {
        return ablage.alle().stream()
                .filter(shop -> shop.demBund() && welt.equals(shop.schildWelt())
                        && Math.abs(shop.schildX() - x) <= radius
                        && Math.abs(shop.schildY() - y) <= radius
                        && Math.abs(shop.schildZ() - z) <= radius)
                .toList();
    }

    /**
     * Die Ware aus einem getippten Namen, wie beim Anlegen - {@code null}, wenn es sie nicht
     * gibt oder der Leser stoert. Fuer den Startlauf, der ein Schild mit seinem Shop
     * vergleicht [R59]; im Zweifel heisst {@code null} "veraltet", und das Schild wird neu
     * gelesen - mit derselben Antwort wie beim Anlegen.
     */
    Warenprobe wareAusNamen(String getippt) {
        try {
            return waren.ausNamen(getippt);
        } catch (RuntimeException fehler) {
            return null;
        }
    }

    /**
     * Das Wort, das einen Bundshop anzeigt - JETZT.
     *
     * <p>Die EINE Stelle, die es haelt: Diese Klasse hat den Wirtschaftsstand, und die
     * Wache braucht dasselbe Wort, um die erste Zeile eines fertigen Bundschildes zu
     * schreiben. Ein zweiter Halter daneben waere die zweite Wahrheit - und genau die
     * hat am 10.11.2026 dafuer gesorgt, dass ein Neuladen des Wortes nichts bewirkte.
     */
    String bundWort() {
        return wirtschaft.werte().handel().bundWort();
    }

    /**
     * Die Absage des LADENRECHTS - oder {@code null}, wenn der Shop entstehen darf.
     *
     * <p><b>Nach der KISTENSTELLE</b>, wie jede Ortsfrage dieser Klasse. Dass das
     * Schild in einer anderen Stadt haengen koennte, ist in der Stadtfelderwelt
     * ausgeschlossen: Zwischen zwei Feldern liegt die Leere, in der niemand bauen
     * darf - Schild und Kiste sind Nachbarbloecke und damit immer im selben Feld.
     *
     * <p><b>Ein BUNDSHOP geht durch</b>, dieselbe Ausnahme wie bei der Zugriffsfrage
     * eine Zeile tiefer: Er gehoert niemandem, die Stadt lizenziert ihn nicht, und
     * aufstellen kann ihn ohnehin nur, wer {@code freimarken.shop.bund} hat. Die
     * Auflage ist eine Auflage an die STADT und keine an das Team.
     *
     * <p><b>Das Teamrecht {@code bauen.ueberall} geht NICHT durch</b>, und das ist
     * Absicht: Es oeffnet Tueren, wo jemand etwas reparieren muss. Hier gibt es nichts
     * zu reparieren - die Stadt setzt Regeln und vergibt ein Grundstueck, und beides
     * geht ohne einen einzigen Laden.
     *
     * <p><b>Bei einer Stoerung entsteht der Shop</b>, und das ist die UMGEKEHRTE
     * Richtung als bei den zwei Ablagefragen weiter unten. Der Unterschied ist, was auf
     * dem Spiel steht: Dort geht es um eine fremde Kiste, also um Eigentum, und eine
     * leergezogene Kiste bekommt niemand zurueck. Hier geht es um eine
     * Wirtschaftsregel - und diese Frage steht im Weg JEDES neuen Shops in JEDER Welt.
     * Ein Nein bei stummem Lager hielte auch den Shop in der Wildnis auf, mit dem die
     * Freistaedte nichts zu tun haben. Die Klage steht im Protokoll.
     */
    private Anlage ortsabsage(String welt, int kisteX, int kisteY, int kisteZ,
            boolean bundshop) {
        // DER BETREIBER UEBERALL: Ein Bundshop ist kein Spielerhandel, und die
        // Markthalle selbst besteht aus ihnen.
        if (bundshop) {
            return null;
        }
        // DIE FREISTADT ZUERST, und das ist eine Entscheidung mit Grund: Ihre Absage
        // ist die SPRECHENDE - sie nennt die Stadt und was ihr fehlt. Die Mall
        // danach, denn dort gibt es nichts zu erklaeren.
        //
        // UEBERSCHNEIDEN KOENNEN SICH DIE ZWEI NICHT: Eine Ladeneinheit liegt in der
        // Ladenwelt, eine Freistadt in der Stadtfelderwelt. Die Reihenfolge ist
        // darum im Spiel ohne Wirkung - und in einer Probe entscheidet sie, ob die
        // Stadtfrage ueberhaupt gestellt wird.
        if (freistaedte == null) {
            // Ohne Freistadtbuch ist die Stadtfrage nicht zu beantworten. Dann
            // bleibt die Mall - und sonst das Verbot. Das ist die richtige Richtung:
            // Ein Shop auf einer Parzelle soll auch dann nicht entstehen, wenn ein
            // Buch fehlt.
            return inDerMall(welt, kisteX, kisteY, kisteZ)
                    ? null
                    : baulandabsage(welt, kisteX, kisteZ);
        }
        try {
            // DIE WELT KOMMT HIER BELIEBIG HEREIN - ein Shopschild kann in jeder
            // Welt haengen. Dass dabei keine gewoehnliche Rasterparzelle als Stadt
            // durchgeht, haelt stadtAn selbst: Der Riegel stand bis zum 17.11.2026 an
            // dieser Stelle und ist in den Kern gewandert, als der Besuchsstempel
            // einen zweiten Aufrufer mit beliebiger Welt dazugab. Die Begruendung
            // steht dort - samt dem Fall, der ihn noetig machte.
            Optional<Parzelle> stadt = freistaedte.stadtAn(welt, kisteX, kisteZ);
            if (stadt.isEmpty()) {
                // KEINE STADT - dann bleibt die Mall, und sonst ist hier kein
                // Handelsplatz. Bis zum 27.11.2026 stand hier ein return null,
                // also "erlaubt", und genau dadurch konnte ein Shop auf einer
                // Parzelle stehen.
                return inDerMall(welt, kisteX, kisteY, kisteZ)
                        ? null
                        : baulandabsage(welt, kisteX, kisteZ);
            }
            Freistadtbuch.Auflage auflage = freistaedte.darfLaden(stadt.get());
            if (auflage.erfuellt()) {
                return null;
            }
            return new Anlage(Bescheid.KEIN_LADENRECHT, null, null, 0,
                    stadt.get().name(), auflage, 0L);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Die Freistadt an " + welt + " " + kisteX
                    + "/" + kisteZ + " ist nicht zu lesen - das Ladenrecht faellt fuer"
                    + " diesen Shop aus, er entsteht. Eine Wirtschaftsregel darf bei"
                    + " ihrem Ausfall nicht jeden Shop des Servers aufhalten.", fehler);
            return null;
        }
    }

    /**
     * Was dieser Shop seiner Stadt zahlt - oder dass es keine gibt [Teil E6].
     *
     * <p>Dieselben drei Ausnahmen wie beim Ladenrecht, und aus denselben Gruenden:
     * ohne Freistadtbuch keine Stadt, ein BUNDSHOP zahlt nicht (er gehoert niemandem,
     * also gibt es niemanden, der zahlen koennte), und wo keine Stadt steht, gibt es
     * keine Kasse.
     *
     * <p>Bei einer Stoerung faellt die Gebuehr AUS - loud, nicht still. Dieselbe
     * Richtung wie beim Ladenrecht und aus demselben Grund: Diese Frage steht im Weg
     * JEDES neuen Shops in JEDER Welt, und ein Nein bei stummem Lager hielte auch den
     * Shop in der Wildnis auf.
     */
    private Freistadtbuch.Ladengebuehr ladengebuehr(String welt, int kisteX, int kisteZ,
            UUID wer, boolean bundshop) {
        if (freistaedte == null || bundshop) {
            return new Freistadtbuch.Ladengebuehr(0L, true);
        }
        try {
            Optional<Parzelle> stadt = freistaedte.stadtAn(welt, kisteX, kisteZ);
            if (stadt.isEmpty()) {
                return new Freistadtbuch.Ladengebuehr(0L, true);
            }
            return freistaedte.pruefeLadengebuehr(stadt.get(), wer);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Die Ladengebuehr an " + welt + " " + kisteX
                    + "/" + kisteZ + " liess sich nicht ermitteln - sie faellt fuer"
                    + " diesen Shop aus, er entsteht trotzdem.", fehler);
            return new Freistadtbuch.Ladengebuehr(0L, true);
        }
    }

    /**
     * Bucht sie - NACH dem Schreiben, und klagt nur.
     *
     * <p>Hier ist der Shop schon in der Ablage. Scheitert jetzt das Abbuchen, hat die
     * Stadt ihre Gebuehr nicht bekommen - und das ist der RICHTIGE Verlust von zweien:
     * Die Alternative waere ein Spieler, der fuer einen Shop zahlt, den es nicht gibt.
     * Dass ihm zwischen Pruefung und Abbuchung das Geld ausgeht, ist auf dem Haupttakt
     * ausgeschlossen - dazwischen laeuft kein anderer Zweig.
     */
    private void erhebe(String welt, int kisteX, int kisteZ, UUID wer, long betrag) {
        try {
            Optional<Parzelle> stadt = freistaedte.stadtAn(welt, kisteX, kisteZ);
            if (stadt.isPresent()
                    && freistaedte.erhebeLadengebuehr(stadt.get(), wer, betrag)) {
                return;
            }
            protokoll.warning("Die Ladengebuehr von " + betrag + " Mark fuer den Shop"
                    + " an " + welt + " " + kisteX + "/" + kisteZ + " liess sich nicht"
                    + " abbuchen. Der Shop steht; die Stadt hat sie nicht bekommen.");
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Die Ladengebuehr von " + betrag + " Mark fuer"
                    + " den Shop an " + welt + " " + kisteX + "/" + kisteZ + " liess"
                    + " sich nicht buchen. Der Shop steht; die Stadt hat sie nicht"
                    + " bekommen.", fehler);
        }
    }

    private static Anlage absage(Bescheid bescheid) {
        return new Anlage(bescheid, null, null, 0, null, null, 0L);
    }

    /**
     * Die Absage fuer eine Stelle, die kein Handelsplatz ist.
     *
     * <p>Getrennt von {@link #ortsabsage}, weil DREI Zweige dort hierher fuehren:
     * keine Stadt, kein Freistadtbuch, und eine Stoerung. Dreimal derselbe Rumpf
     * waere dreimal dieselbe Entscheidung - und beim naechsten Zweig vergessen.
     *
     * <p><b>Auf privatem Bauland ist es ein VERBOT, sonst auch</b>: Der Betreiber
     * sagt "nur in der mall oder in der eigenen stadt". Die Unterscheidung steht
     * trotzdem im Protokoll, denn sie erklaert dem Betreiber, warum ein Spieler
     * fragt - auf seiner eigenen Parzelle ist die Absage ueberraschender als
     * mitten in der Wildnis.
     */
    private Anlage baulandabsage(String welt, int kisteX, int kisteZ) {
        boolean privat = false;
        if (bauland != null) {
            try {
                privat = bauland.istPrivatesBauland(welt, kisteX, kisteZ);
            } catch (RuntimeException fehler) {
                // Die Absage steht ohnehin fest; die Art ist nur fuer das
                // Protokoll. Ein Ausfall darf sie nicht aufhalten.
                protokoll.log(Level.WARNING, "Das Bauland an " + welt + " "
                        + kisteX + "/" + kisteZ + " ist nicht zu lesen - die"
                        + " Absage bleibt, nur ihre Art steht nicht fest: "
                        + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage());
            }
        }
        protokoll.info("Kistenshop abgelehnt: " + welt + " " + kisteX + "/"
                + kisteZ + " ist kein Handelsplatz"
                + (privat ? " (privates Bauland)" : "")
                + " - erlaubt sind eine Ladeneinheit und eine Freistadt mit"
                + " Stadtrecht.");
        return absage(Bescheid.KEIN_HANDELSPLATZ);
    }

    /**
     * Liegt diese Stelle in einer Ladeneinheit - der Mall?
     *
     * <p>Wer dort bauen darf, ist ihr Mieter: Das haelt der {@code Ladenschutz}, und
     * darum fragt dieser Zweig nicht noch einmal nach dem Mieter - ohne Baurecht kommt
     * das Schild gar nicht zustande.
     *
     * <p>Herausgezogen, weil ZWEI Zweige von {@link #ortsabsage} hierher fuehren: mit
     * und ohne Freistadtbuch. Zweimal derselbe Rumpf waere zweimal dieselbe
     * Entscheidung.
     */
    private boolean inDerMall(String welt, int x, int y, int z) {
        return laeden != null && laeden.inEinerEinheit(welt, x, y, z);
    }
}
