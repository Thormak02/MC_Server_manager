package de.freimarken.paper;

import de.freimarken.kern.Besitzbuch;
import de.freimarken.kern.Blocktat;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Shopschild;
import de.freimarken.kern.Bedingungsart;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Handelsart;
import de.freimarken.kern.Taetigkeit;
import de.freimarken.kern.Tat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Das eine Verzeichnis aller Saetze - die Entsprechung zu {@code Wirtschaftsliste.SCHLUESSEL}.
 *
 * <p>Siebzehn Bereichsaufzaehlungen, EINE Liste. Die Liste der Bereiche steht einmal und
 * wird zweimal gebraucht: fuer {@link #alle()} und fuer die Probe, die nachsieht, ob ein
 * Bauschritt seinen Bereich auch angemeldet hat. Gab es sie zweimal, koennte ein Bereich in
 * der einen stehen und in der anderen fehlen.
 *
 * <p>Die Familienfunktionen ({@link #grund}) stehen hier und nicht am Sendeort. Das ist
 * derselbe Grund wie bei {@code Wirtschaftsstand.NUR_BEIM_START}: Die Zuordnung gehoert
 * dorthin, wo sie entschieden wird, nicht in jeden Zweig, der sie braucht.
 */
final class Sprachschluessel {

    /**
     * Die achtzehn Bereiche, in der Reihenfolge der Bauschritte.
     *
     * <p>Als {@code Class} und nicht als {@code values()}: So braucht ein noch leerer
     * Bereich keinen Platzhalterschluessel, und die Probe kann trotzdem nachsehen, dass
     * alle fuenfzehn gefuehrt werden.
     *
     * <p><b>{@link Berufsname} und {@link Aufgabenname} stehen hier NICHT</b>, und das ist
     * der Unterschied zwischen einem Bereich und einer offenen Familie: Diese Liste
     * verlangt, dass jeder Satz in der ausgelieferten Vorlage steht. Welche Berufe und
     * welche Herausforderungen es gibt, entscheidet aber die {@code config.yml}, und was
     * der Betreiber morgen eintraegt, kann die Vorlage nicht kennen. Darum werden sie
     * ueber {@link #zuPfad} erkannt und nicht aufgezaehlt - siehe dort.
     */
    private static final List<Class<? extends Satz>> BEREICHE = List.of(
            BundSatz.class,
            MarkSatz.class,
            ParzellenSatz.class,
            AnfragenSatz.class,
            SpielzeitSatz.class,
            ReiseSatz.class,
            WacheSatz.class,
            BerufSatz.class,
            MarktSatz.class,
            BonusSatz.class,
            LadenSatz.class,
            MietSatz.class,
            ShopSatz.class,
            BlockSatz.class,
            TruheSatz.class,
            FreistadtSatz.class,
            WerderSatz.class,
            WolkeSatz.class,
            RangSatz.class,
            MenueSatz.class,
            RegelnSatz.class,
            HilfeSatz.class,
            AnmeldeSatz.class,
            RundgangSatz.class,
            WegSatz.class,
            LotterieSatz.class,
            WettbewerbSatz.class,
            TeamSatz.class,
            MeldeSatz.class,
            StrafSatz.class,
            EinsichtSatz.class,
            PortalSatz.class,
            VerknuepfSatz.class,
            GutscheinSatz.class,
            KosmetikSatz.class,
            HandelSatz.class,
            TerminSatz.class,
            ChronikSatz.class,
            FundSatz.class,
            RennSatz.class,
            JagdSatz.class,
            SpendenSatz.class,
            WappenSatz.class,
            AuftragSatz.class,
            StiftertafelSatz.class,
            VorratSatz.class,
            AuktionSatz.class,
            BuendnisSatz.class,
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            HausSatz.class,
            HeiratSatz.class,
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            MitgliedSatz.class,
            StallSatz.class,
            FarmschutzSatz.class,
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            GedenkSatz.class,
            SchutzSatz.class,
            FarmwesenSatz.class,
            DorfschutzSatz.class,
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            StadtmenueSatz.class,
            DrachenSatz.class,
            PflanzenschutzSatz.class,
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            GegnerSatz.class,
            // BAHN-Q45: neue Eintraege direkt UEBER dieser Zeile
            HochwaldSatz.class,
            // BAHN-V45: neue Eintraege direkt UEBER dieser Zeile
            ChunkgrenzeSatz.class,
            BodennachzugSatz.class,
            SchmiedSatz.class,
            // [R49 G] Die Ueberfaelle.
            UeberfallSatz.class,
            // [R56 J56] Die Auskunft (/frage).
            KiSatz.class,
            // [24.12.2026] Die Nachricht zum Shop-Kauf.
            GeschenkSatz.class,
            // [27.12.2026] /bugreport.
            FehlerSatz.class,
            // [R61b] Die Ankunftshaeuser.
            AnkunftsSatz.class);

    /** Alle Saetze, aus ALLEN Bereichen - einmal gebaut, unveraenderlich. */
    private static final List<Satz> ALLE = sammle();

    /** Jeder Pfad der Datei auf seinen Satz - auch {@code .eins} und {@code .viele}. */
    private static final Map<String, Satz> NACH_PFAD = verzeichne();

    private Sprachschluessel() {
    }

    private static List<Satz> sammle() {
        List<Satz> alle = new ArrayList<>();
        for (Class<? extends Satz> bereich : BEREICHE) {
            Satz[] saetze = bereich.getEnumConstants();
            if (saetze == null) {
                throw new IllegalStateException(bereich.getName()
                        + " ist keine Aufzaehlung - ein Bereich muss values() haben,"
                        + " damit man keinen Satz vergessen kann.");
            }
            alle.addAll(List.of(saetze));
        }
        return List.copyOf(alle);
    }

    private static Map<String, Satz> verzeichne() {
        Map<String, Satz> nachPfad = new LinkedHashMap<>();
        for (Satz satz : ALLE) {
            for (String pfad : satz.pfade()) {
                Satz vorher = nachPfad.put(pfad, satz);
                if (vorher != null) {
                    throw new IllegalStateException(pfad + " steht zweimal im Verzeichnis:"
                            + " " + vorher + " und " + satz + ". Zwei Saetze mit demselben"
                            + " Pfad wuerden einander stumm ueberschreiben.");
                }
            }
            if (satz.art() == Satz.Art.GEZAEHLT) {
                // Der Grundpfad selbst ist kein Blatt, aber zuPfad soll ihn kennen - sonst
                // meldete der Leser den Elternknoten als ueberzaehlig.
                nachPfad.putIfAbsent(satz.pfad(), satz);
            }
        }
        return Map.copyOf(nachPfad);
    }

    /** Alle Saetze, aus allen dreizehn Bereichen - die EINE Liste. */
    static List<Satz> alle() {
        return ALLE;
    }

    /** Die dreizehn Bereiche - fuer die Probe, die ihre Vollstaendigkeit zusichert. */
    static List<Class<? extends Satz>> bereiche() {
        return BEREICHE;
    }

    /** Der Satz zu einem Pfad aus der Datei, oder {@code null} fuer einen unbekannten. */
    static Satz zuPfad(String pfad) {
        return ausVerzeichnis(NACH_PFAD, pfad);
    }

    /**
     * Derselbe Nachschlag in einem eigenen Verzeichnis - die EINE Stelle fuer die Regel.
     *
     * <p>Zwei Leser brauchen ihn: der fuer die ausgelieferte Vorlage (ueber
     * {@link #zuPfad}) und der fuer die Datei des Betreibers (ueber ein Verzeichnis aus
     * einer eigenen Satzliste). Stuende die Familienregel nur in einem von beiden, waere
     * ein Berufsname in der einen Datei ein Satz und in der anderen eine Zeile, die zu
     * keinem Satz gehoert - und der Betreiber koennte seinem Beruf kein Wort geben.
     *
     * <p>Die Familie wird NACH dem Verzeichnis gefragt: Ein Pfad, den eine Aufzaehlung
     * fuehrt, gewinnt immer. So kann eine spaetere Konstante {@code beruf.name.etwas}
     * nicht stumm von der Familie verdeckt werden.
     */
    static Satz ausVerzeichnis(Map<String, Satz> verzeichnis, String pfad) {
        Satz satz = verzeichnis.get(pfad);
        if (satz != null) {
            return satz;
        }
        if (Berufsname.passt(pfad)) {
            return Berufsname.ausPfad(pfad);
        }
        // Die ZWEITE Familie, seit es Herausforderungen gibt [Schritt 11, Teil D]. Sie
        // steht hier und nicht in einer zweiten Methode daneben: Beide Leser - der der
        // Vorlage und der der Betreiberdatei - gehen durch diese eine Stelle, und das ist
        // der ganze Grund, warum sie existiert.
        if (Aufgabenname.passt(pfad)) {
            return Aufgabenname.ausPfad(pfad);
        }
        // Die DRITTE Familie, seit es das Muenzhaus gibt [Schritt 12, Teil G].
        if (Muenzname.passt(pfad)) {
            return Muenzname.ausPfad(pfad);
        }
        // Die Stationen des Rundgangs [21.11.2026] - dieselbe offene Familie: Welche es
        // gibt, steht in der config.yml, und der Betreiber MUSS je Station zwei Zeilen
        // setzen koennen. Ohne diesen Zweig waere jede davon ein unbekannter Schluessel.
        if (Stationssatz.passt(pfad)) {
            return Stationssatz.ausPfad(pfad);
        }
        // Die FUENFTE Familie, seit es Teamrollen gibt [Schritt 16a Teil A]. Welche
        // Rollen ein Server hat, steht in der config.yml - ein Betreiber, der eine
        // sechste anlegt, muss ihr einen Namen geben koennen.
        if (Teamrolle.passt(pfad)) {
            return Teamrolle.ausPfad(pfad);
        }
        // Die Stufennamen und Faehigkeiten der Berufsstufen [08.12.2026, J1-Rest]: Stufen
        // und Berufe stehen in der config.yml.
        if (Stufenname.passt(pfad)) {
            return Stufenname.ausPfad(pfad);
        }
        // Die Themen des Mini-Wikis von /hilfe [10.12.2026, F32]: Themen stehen in der
        // config.yml unter hilfe.themen.
        if (Hilfethema.passt(pfad)) {
            return Hilfethema.ausPfad(pfad);
        }
        return Faehigkeitssatz.passt(pfad) ? Faehigkeitssatz.ausPfad(pfad) : null;
    }

    /**
     * Ob dieser Satz zu einer OFFENEN FAMILIE gehoert.
     *
     * <p>Die eine Stelle, an der die Familien aufgezaehlt sind - und sie ist der Grund,
     * warum es diese Methode gibt: {@link Sprachliste} muss jeden Familiensatz der
     * ausgelieferten Vorlage selbst ins Buch eintragen, weil die Schleife ueber
     * {@link #alle()} ihn nicht kennt. Stand dort ein {@code instanceof} je Familie, war
     * die zweite Familie beim ersten Gebrauch ein Wurf mitten im Spiel - gemessen am
     * 18.11.2026, als {@link Aufgabenname} dazukam: Das Wort fehlte im Buch, und
     * {@code /wolke aufgaben} lief in "steht nicht in diesem Buch".
     */
    static boolean gehoertZuFamilie(Satz satz) {
        return satz instanceof Berufsname || satz instanceof Aufgabenname
                || satz instanceof Muenzname
                // Die vierte offene Familie [21.11.2026]: die Stationen des Rundgangs.
                // Ohne diese Zeile wuerfe der erste Schritt in ein Gebaeude, dessen
                // Sprachzeile der Betreiber vergessen hat - mitten im Spiel, und
                // mitgerissen waere auch jede richtig benannte Station. Genau das ist
                // am 20.11.2026 beim Muenzhaus gemessen worden.
                || satz instanceof Stationssatz
                // Die fuenfte offene Familie [Schritt 16a Teil A]: die Teamrollen. Ohne
                // diese Zeile wuerfe /team bei einer Rolle, deren Namenszeile der
                // Betreiber vergessen hat - und mitgerissen waere die ganze Liste, also
                // auch jede richtig benannte Rolle. Dasselbe Fehlerbild wie beim
                // Muenzhaus, und mit demselben Unterschied: Hier trifft es ein
                // Betreiberwerkzeug, und der Betreiber ist der, der die Zeile vergessen
                // hat - aber die Liste, die er dann braucht, waere genau die, die wirft.
                || satz instanceof Teamrolle
                // Die sechste und siebte [08.12.2026, J1-Rest]: Stufennamen und Faehigkeiten.
                || satz instanceof Stufenname || satz instanceof Faehigkeitssatz
                // Die achte [10.12.2026, F32]: die Themen des Mini-Wikis.
                || satz instanceof Hilfethema;
    }

    /** Alle Pfade, die in der Datei stehen duerfen - mit {@code .eins}/{@code .viele}. */
    static List<String> allePfade() {
        List<String> pfade = new ArrayList<>();
        for (Satz satz : ALLE) {
            pfade.addAll(satz.pfade());
        }
        return List.copyOf(pfade);
    }

    /**
     * Der Satz, der eine Bedingung in Worte fasst - mechanisch gewaehlt wie der Grund.
     *
     * <p>Eine eigene Stelle und kein Zugriff auf {@code MarkSatz.bedingungssatz} von
     * aussen: Dieselbe Trennung, die {@link #grund} schon macht - wer einen Satz zu einem
     * Kernwert braucht, fragt hier und nicht die Satzaufzaehlung. So steht die Familie an
     * EINER Stelle, und {@link #familienDeckung()} kann sie aufzaehlen.
     */
    static Satz bedingung(Bedingungsart art) {
        return MarkSatz.bedingungssatz(art);
    }

    /**
     * Statt des {@code switch} in {@code Verlaufszeile:73-79} - das Wort zu einem
     * Buchungsgrund.
     *
     * <p>Der Pfad wird aus dem Aufzaehlungsnamen gebildet ({@link MarkSatz#grundpfad}),
     * nicht aus {@code Buchungsgrund.schluessel()}. Wirft, wenn dazu kein Satz steht -
     * ein fehlender Satz ist ein Bauunfall und kein Betriebsfall, und
     * {@code SendewegTest.grundIstVollstaendig} faengt ihn beim Bauen.
     */
    static Satz grund(Buchungsgrund grund) {
        String pfad = MarkSatz.grundpfad(grund);
        Satz satz = zuPfad(pfad);
        if (satz == null) {
            throw new IllegalStateException("Zu " + grund + " gehoert der Satz " + pfad
                    + ", und den gibt es nicht. Entweder fehlt er in MarkSatz, oder ein"
                    + " neuer Buchungsgrund wurde ohne Wort angelegt.");
        }
        return satz;
    }

    /**
     * Statt des {@code switch} in {@code ParzellenBefehle.absageZeilen} - der Satz zu
     * einem Bescheid des Besitzbuchs.
     *
     * <p><b>{@code NOCH_FREI} hat ZWEI Saetze</b>, gewaehlt an {@code amLimit}: "nimm sie
     * mit /parzelle nehmen" ist eine Einladung, und wer sein Limit schon erreicht hat,
     * soll sie nicht lesen. Das ist der Grund fuer den zweiten Parameter - und der Grund,
     * warum eine Probe ueber {@code values()} allein nicht genuegt: Sie wuerde nur zaehlen,
     * dass jeder Bescheid einen Satz hat, nicht dass er den richtigen von zwei bekommt.
     *
     * <p>Die Zuordnung steht hier und nicht am Sendeort, aus demselben Grund wie
     * {@link #grund}: Sie wird hier entschieden, und eine Probe kann sie unmittelbar
     * aufrufen. Der {@code switch} nennt jeden Bescheid, ohne {@code default} - ein neuer
     * Bescheid bricht damit den Bau und nicht erst das Spielbild.
     */
    static Satz bescheid(Besitzbuch.Bescheid bescheid, boolean amLimit) {
        return switch (bescheid) {
            case ERTEILT -> ParzellenSatz.BESCHEID_ERTEILT;
            case KEINE_PARZELLE -> ParzellenSatz.BESCHEID_KEINE_PARZELLE;
            case NOCH_FREI -> amLimit
                    ? ParzellenSatz.BESCHEID_NOCH_FREI_AM_LIMIT
                    : ParzellenSatz.BESCHEID_NOCH_FREI;
            case SCHON_VERGEBEN -> ParzellenSatz.BESCHEID_SCHON_VERGEBEN;
            case AUSSERHALB -> ParzellenSatz.BESCHEID_AUSSERHALB;
            case GRENZE_ERREICHT -> ParzellenSatz.BESCHEID_GRENZE_ERREICHT;
            case ZU_WENIG_MARK -> ParzellenSatz.BESCHEID_ZU_WENIG_MARK;
            case NICHT_EIGENTUEMER -> ParzellenSatz.BESCHEID_NICHT_EIGENTUEMER;
            case SCHON_EINGETRAGEN -> ParzellenSatz.BESCHEID_SCHON_EINGETRAGEN;
            case NICHT_EINGETRAGEN -> ParzellenSatz.BESCHEID_NICHT_EINGETRAGEN;
            case TEIL_EINER_GRUPPE -> ParzellenSatz.BESCHEID_TEIL_EINER_GRUPPE;
            case NACHBAR_FREI -> ParzellenSatz.BESCHEID_NACHBAR_FREI;
            case NACHBAR_FREMD -> ParzellenSatz.BESCHEID_NACHBAR_FREMD;
            case SCHON_IN_GRUPPE -> ParzellenSatz.BESCHEID_SCHON_IN_GRUPPE;
            case SCHON_ZUSAMMEN -> ParzellenSatz.BESCHEID_SCHON_ZUSAMMEN;
            case GRUPPE_ZU_GROSS -> ParzellenSatz.BESCHEID_GRUPPE_ZU_GROSS;
            case KEINE_GRUPPE -> ParzellenSatz.BESCHEID_KEINE_GRUPPE;
            case AUF_DEM_WEG -> ParzellenSatz.BESCHEID_AUF_DEM_WEG;
            case HAELT_ZUSAMMEN -> ParzellenSatz.BESCHEID_HAELT_ZUSAMMEN;
            case STEUERSCHULD -> ParzellenSatz.BESCHEID_STEUERSCHULD;
        };
    }

    /** Woher die Zahl kommt, die ein Bescheid in seinen Satz setzt - oder NICHTS. */
    enum Zahlquelle {
        KEINE,
        /** Wie viele Parzellen der Rang erlaubt - {@code hoechstzahl(spieler)}. */
        HOECHSTZAHL,
        /** Wie viele Felder eine Gruppe haben darf - {@code gruppenFelder(spieler)}. */
        GRUPPENFELDER
    }

    /**
     * Der zweite Teil derselben Antwort, damit {@code absageZeilen} nicht raten muss.
     *
     * <p>Gemessen setzen DREI der neunzehn Bescheide eine Zahl in den Satz, und zwar aus
     * ZWEI verschiedenen Quellen: {@code NOCH_FREI} am Limit und {@code GRENZE_ERREICHT}
     * nennen die Hoechstzahl der Parzellen, {@code GRUPPE_ZU_GROSS} die erlaubte
     * Gruppengroesse. Welche Zahl in welchen Satz geht, ist damit eine Angabe des
     * Verzeichnisses und keine Entscheidung am Sendeort - dort stuende sonst ein zweiter
     * {@code switch} ueber dieselbe Verzweigung, und zwei Verzweigungen ueber dieselbe
     * Frage laufen irgendwann auseinander.
     *
     * <p>Dass beide Quellen wirklich auseinandergehalten werden, haelt
     * {@code SendewegTest} fest: Seine Tafeln rufen {@code absageZeilen} mit
     * ABSICHTLICH verschiedenen Zahlen auf (7 Parzellen, 3 Felder). Mit zwei gleichen
     * Zahlen waere ein Vertauschen der Quellen gruen.
     */
    static Zahlquelle zahlquelle(Besitzbuch.Bescheid bescheid, boolean amLimit) {
        return switch (bescheid) {
            case NOCH_FREI -> amLimit ? Zahlquelle.HOECHSTZAHL : Zahlquelle.KEINE;
            case GRENZE_ERREICHT -> Zahlquelle.HOECHSTZAHL;
            case GRUPPE_ZU_GROSS -> Zahlquelle.GRUPPENFELDER;
            case ERTEILT, KEINE_PARZELLE, SCHON_VERGEBEN, AUSSERHALB, ZU_WENIG_MARK,
                    NICHT_EIGENTUEMER, SCHON_EINGETRAGEN, NICHT_EINGETRAGEN,
                    TEIL_EINER_GRUPPE, NACHBAR_FREI, NACHBAR_FREMD, SCHON_IN_GRUPPE,
                    SCHON_ZUSAMMEN, KEINE_GRUPPE, AUF_DEM_WEG, HAELT_ZUSAMMEN, STEUERSCHULD
                    -> Zahlquelle.KEINE;
        };
    }

    /**
     * Das Wort zu dem, was einer Stadt zur Auflage fehlt - fuer BEIDE Riegel.
     *
     * <p><b>Hier und nicht bei einem der beiden Aufrufer</b>, seit dem 17.11.2026:
     * Der Teleporter weist mit {@code warp.stadt-ohne-auflage} ab, das Ladenrecht mit
     * {@code shop.absage.kein-ladenrecht}, und beide setzen dasselbe Wort als
     * {@code was} ein. Stuende die Wahl zweimal, bekaeme die zweite den naechsten
     * Grund nicht mit - und ein Spieler lese je nach Riegel etwas anderes ueber
     * denselben Mangel.
     *
     * <p>Ein {@code switch} ohne {@code default}: Ein vierter Grund bricht hier die
     * Uebersetzung und nicht das Spiel.
     */
    static Satz auflagenwort(Freistadtbuch.Auflage auflage) {
        return switch (auflage) {
            case OHNE_REGELN -> FreistadtSatz.AUFLAGE_OHNE_REGELN;
            case OHNE_BUERGER -> FreistadtSatz.AUFLAGE_OHNE_BUERGER;
            case OHNE_BEIDES -> FreistadtSatz.AUFLAGE_OHNE_BEIDES;
            case OHNE_STADTRECHT -> FreistadtSatz.AUFLAGE_OHNE_STADTRECHT;
            // ERFUELLT kommt hier nicht an - jeder Aufrufer prueft erfuellt() vorher.
            // Dass es trotzdem dasteht, ist Absicht: Eine stille Ausnahme waere eine
            // Absage ohne Grund, ein Wurf ist ein Eintrag im Logbuch mit Zeile.
            case ERFUELLT -> throw new IllegalArgumentException("Eine erfuellte Auflage"
                    + " hat kein Wort - dieser Zweig wird nur fuer eine ABSAGE"
                    + " gerufen, und der Aufrufer prueft erfuellt() vorher");
        };
    }

    /**
     * Was ruht, wenn eine Freistadt die Auflage verliert [B43] - die EINE Wahl, ein
     * {@code switch} ohne {@code default} wie bei {@link #auflagenwort}.
     */
    static Satz auflagenfolge(Freistadtbuch.Gattert gattert) {
        return switch (gattert) {
            case TELEPORTER -> FreistadtSatz.AUFLAGE_FOLGE_TELEPORTER;
            case LADENRECHT -> FreistadtSatz.AUFLAGE_FOLGE_LADENRECHT;
            case BEIDES -> FreistadtSatz.AUFLAGE_FOLGE_BEIDES;
        };
    }

    /**
     * Statt eines {@code switch} in {@link Shoptext} - der Satz zu einem Anlagebescheid.
     *
     * <p>Dieselbe Bauart wie {@link #bescheid} und aus demselben Grund: Die Zuordnung
     * steht dort, wo sie entschieden wird, und eine Probe kann sie unmittelbar aufrufen.
     * Der {@code switch} nennt jeden Bescheid und jeden Schildfehler, ohne
     * {@code default} - ein neuer von beiden bricht damit den Bau und nicht erst das
     * Spielbild.
     *
     * <p><b>Zwei Aufzaehlungen in einer Funktion</b>, und das ist nicht Bequemlichkeit:
     * {@code SCHILD_FEHLERHAFT} ist gar kein Bescheid fuer einen Menschen, sondern die
     * Ansage, dass die Antwort im Fehler steckt. Stuenden die beiden Verzweigungen
     * getrennt, muesste der Sendeort entscheiden, welche er fragt - und das ist dieselbe
     * Verzweigung ein zweites Mal.
     *
     * <p><b>Drei Bescheide werfen</b>, und sie sind der Grund, warum diese Funktion
     * {@code Anlage} und nicht {@code Bescheid} heisst: {@code ABGEBAUT} und
     * {@code KEIN_SHOP} kommen nur von {@code Shopbuch.baueAb}, und dort gibt es keine
     * Wahl zu treffen - ein abgebauter Shop hat einen Satz, ein nicht vorhandener hat
     * absichtlich keinen. Sie hier mitzufuehren hiesse, eine Wahl vorzutaeuschen.
     *
     * @param fehler bei {@code SCHILD_FEHLERHAFT} Pflicht, sonst ohne Bedeutung
     */
    static Satz shopAnlage(Shopbuch.Bescheid bescheid, Shopschild.Fehler fehler) {
        return switch (bescheid) {
            case ANGELEGT -> ShopSatz.SHOP_ANGELEGT;
            case SCHILD_FEHLERHAFT -> schildfehler(fehler);
            case KEINE_KISTE -> ShopSatz.SHOP_KEINE_KISTE;
            case FREMDE_KISTE -> ShopSatz.SHOP_FREMDE_KISTE;
            case FREMDER_SHOP -> ShopSatz.SHOP_FREMDER_SHOP;
            case SCHON_EIN_SHOP -> ShopSatz.SHOP_SCHON_EIN_SHOP;
            case WARE_UNKLAR -> ShopSatz.SHOP_WARE_UNKLAR;
            case WARE_UNBEKANNT -> ShopSatz.SHOP_WARE_UNBEKANNT;
            case KEIN_BUNDRECHT -> ShopSatz.SHOP_KEIN_BUNDRECHT;
            case KEIN_LADENRECHT -> ShopSatz.SHOP_KEIN_LADENRECHT;
            case KEIN_HANDELSPLATZ -> ShopSatz.SHOP_KEIN_HANDELSPLATZ;
            case LADENGEBUEHR_ZU_TEUER -> ShopSatz.SHOP_LADENGEBUEHR_ZU_TEUER;
            case MEHR_ALS_DIE_ARBEIT -> ShopSatz.SHOP_MEHR_ALS_DIE_ARBEIT;
            case OHNE_LOHN_ZUM_VERGLEICH -> ShopSatz.SHOP_OHNE_LOHN;
            case GESTOERT -> ShopSatz.SHOP_GESTOERT;
            case ABGEBAUT, KEIN_SHOP -> throw new IllegalArgumentException(bescheid
                    + " kommt vom Abbauen und nicht vom Anlegen - dort waehlt niemand"
                    + " zwischen Saetzen. Wer hier danach fragt, hat die beiden Taten"
                    + " verwechselt.");
        };
    }

    /**
     * Statt eines {@code switch} im Klickzweig - der Satz zu einem Handelsbescheid.
     *
     * <p><b>Drei Achsen und darum drei Argumente.</b> Welcher Satz ein Spieler liest,
     * haengt am Bescheid, an der Richtung und - bei einem gelungenen Verkauf - daran,
     * ob eine Gebuehr angefallen ist. Derselbe Mangel heisst auf den zwei Seiten
     * verschieden: Die Kiste ist "ausverkauft", der Spieler "hat die Ware nicht",
     * und wer beides mit einem Satz beantwortet, schickt den Kunden zum Aufraeumen
     * eines Rucksacks, der nicht das Problem ist.
     *
     * <p>Die Zuordnung steht HIER und nicht im Klickzweig - derselbe Schnitt wie bei
     * {@link #shopAnlage} und aus demselben Grund: Eine Probe soll sie aufrufen
     * koennen, ohne einen Server zu starten. Der {@code switch} nennt jeden Bescheid
     * ohne {@code default}, also bricht ein neuer Bescheid den Bau und nicht erst das
     * Spielbild.
     *
     * <p>{@code KEIN_SHOP} wirft, wie {@code ABGEBAUT} bei {@link #shopAnlage}: Auf einen
     * Klick, an dem kein Shop haengt, wird GESCHWIEGEN - ein Satz dafuer waere ein Satz,
     * den nie jemand liest, und jeder Klick auf jedes Wegweiserschild beantwortet.
     *
     * @param art         Rechtsklick kauft, Linksklick verkauft
     * @param mitGebuehr  nur bei {@code GEHANDELT} von Bedeutung
     */
    static Satz shopHandel(Shophandel.Bescheid bescheid, Handelsart art,
            boolean mitGebuehr) {
        if (art == null) {
            throw new IllegalArgumentException("Ohne Handelsart gibt es keinen Satz -"
                    + " derselbe Mangel heisst beim Kauf und beim Verkauf"
                    + " verschieden.");
        }
        boolean kauf = art == Handelsart.KUNDE_KAUFT;
        return switch (bescheid) {
            case GEHANDELT -> kauf
                    ? ShopSatz.SHOP_KAUF_GELUNGEN
                    : (mitGebuehr
                            ? ShopSatz.SHOP_VERKAUF_GEBUEHR
                            : ShopSatz.SHOP_VERKAUF_GELUNGEN);
            case VERKAUFT_NICHT -> ShopSatz.SHOP_VERKAUFT_NICHT;
            case KAUFT_NICHT_AN -> ShopSatz.SHOP_KAUFT_NICHT_AN;
            case EIGENER_SHOP -> ShopSatz.SHOP_EIGENER_SHOP;
            case WARE_UNLESBAR -> ShopSatz.SHOP_WARE_UNLESBAR;
            case AUSVERKAUFT -> ShopSatz.SHOP_AUSVERKAUFT;
            case KEINE_WARE -> ShopSatz.SHOP_KEINE_WARE;
            case KEIN_PLATZ -> ShopSatz.SHOP_KEIN_PLATZ;
            case KISTE_VOLL -> ShopSatz.SHOP_KISTE_VOLL;
            case KEIN_GELD -> ShopSatz.SHOP_KEIN_GELD;
            case SHOP_PLEITE -> ShopSatz.SHOP_PLEITE;
            case BUND_DECKEL -> ShopSatz.SHOP_BUND_DECKEL;
            case NICHT_ANGEMELDET -> ShopSatz.SHOP_NICHT_ANGEMELDET;
            case GESTOERT -> ShopSatz.SHOP_HANDEL_GESTOERT;
            case UNGEWISS -> ShopSatz.SHOP_HANDEL_UNGEWISS;
            case STEUERSCHULD -> throw new IllegalArgumentException("Steuerschuld hat den"
                    + " Satz aller Bundkaeufe (Steuerwache.kaufZeilen), keinen Shopsatz.");
            case KEIN_SHOP -> throw new IllegalArgumentException("Auf einen Klick"
                    + " ohne Shop wird geschwiegen - dafuer gibt es keinen Satz,"
                    + " und wer hier danach fragt, hat die Pruefung auf KEIN_SHOP"
                    + " vergessen.");
        };
    }

    /**
     * Der Satz zu einem Schildfehler - acht Fehler, acht Hilfen.
     *
     * <p>Warum acht Saetze und nicht einer mit einem eingesetzten Grund, steht im Kopf
     * von {@link ShopSatz}. Was hier steht, ist der Grund fuer die NEUNTE Zeile:
     * {@code KEIN_SCHILD} bekommt die Stoerungsmeldung und keinen eigenen Satz. Dieser
     * Fehler heisst "es wurden weniger als vier Zeilen uebergeben", und am
     * {@code SignChangeEvent} sind immer vier da - er ist also kein Fall des Spielers,
     * sondern ein Fehler des Programms. Ein eigener Wortlaut dafuer waere ein Satz, den
     * nie jemand liest, und der Betreiber muesste ihn trotzdem uebersetzen.
     */
    static Satz schildfehler(Shopschild.Fehler fehler) {
        if (fehler == null) {
            throw new IllegalArgumentException("Ein fehlerhaftes Schild ohne Fehler gibt"
                    + " es nicht - Shopschild.lies liefert beides zusammen oder keines.");
        }
        return switch (fehler) {
            case KEIN_SCHILD -> ShopSatz.SHOP_GESTOERT;
            case MENGE_KEINE_ZAHL -> ShopSatz.SHOP_MENGE_KEINE_ZAHL;
            case MENGE_AUSSERHALB -> ShopSatz.SHOP_MENGE_AUSSERHALB;
            case PREIS_FORM -> ShopSatz.SHOP_PREIS_FORM;
            case PREIS_KEINE_ZAHL -> ShopSatz.SHOP_PREIS_KEINE_ZAHL;
            case PREIS_AUSSERHALB -> ShopSatz.SHOP_PREIS_AUSSERHALB;
            case PREIS_BEIDE_NULL -> ShopSatz.SHOP_PREIS_BEIDE_NULL;
            case PREIS_VERDREHT -> ShopSatz.SHOP_PREIS_VERDREHT;
            case WARE_FEHLT -> ShopSatz.SHOP_WARE_FEHLT;
        };
    }

    /**
     * Der aehnlichste bekannte Pfad zu einem unbekannten - fuer "meintest du ...?".
     *
     * <p>Die Levenshtein-Abstandsrechnung, und zwar auf dem GANZEN Pfad: Ein Tippfehler
     * steckt genauso oft in der Ebene wie im letzten Wort. Es gibt immer eine Antwort,
     * auch eine schlechte - sie steht in einem Bericht und nicht in einer Klage, also
     * kostet eine schlechte Antwort nichts.
     *
     * @return {@code null}, wenn es ueberhaupt keinen Pfad gibt
     */
    static String aehnlichster(String unbekannt) {
        String besser = null;
        int abstand = Integer.MAX_VALUE;
        for (String pfad : allePfade()) {
            int jetzt = abstand(unbekannt, pfad);
            if (jetzt < abstand) {
                abstand = jetzt;
                besser = pfad;
            }
        }
        return besser;
    }

    /** Levenshtein, mit zwei Zeilen statt einer Tabelle. */
    private static int abstand(String a, String b) {
        int[] vorher = new int[b.length() + 1];
        int[] jetzt = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            vorher[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            jetzt[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int kosten = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                jetzt[j] = Math.min(Math.min(jetzt[j - 1] + 1, vorher[j] + 1),
                        vorher[j - 1] + kosten);
            }
            int[] tausch = vorher;
            vorher = jetzt;
            jetzt = tausch;
        }
        return vorher[b.length()];
    }

    /**
     * Die Pfade, deren Deckung eine FAMILIENPROBE traegt und keine Textsuche.
     *
     * <p>Diese Saetze werden nirgends namentlich getippt: Sie werden ueber eine
     * Familienfunktion gewaehlt ({@link #grund}, {@link #bescheid}), und die steht in
     * dieser Datei. Eine Textsuche nach dem Namen der Konstante fand sie darum nur in
     * {@code Sprachschluessel.java} selbst - und ein Schluessel, der sich selbst
     * bescheinigt, bescheinigt nichts.
     *
     * <p>Die Liste wird MECHANISCH aus denselben Aufzaehlungen gebaut, nach denen die
     * Familienfunktionen verzweigen - nicht von Hand aufgeschrieben. Sonst stuende hier
     * eines Tages ein Pfad, den es nicht mehr gibt, und die Probe waere rot, ohne dass
     * etwas kaputt ist.
     *
     * <p>{@code GrenzeTest.jederSchluesselWirdGesendet} vergleicht diese Menge mit
     * {@code assertEquals} gegen die tatsaechlich nur hier gefundenen Schluessel. Wird ein
     * weiterer Satz selbstbescheinigend, ist die Probe rot; bekommt einer von diesen eine
     * Nennung draussen, ebenfalls. Was sie wirklich deckt, ist
     * {@code SendewegTest} - dort wird jeder Buchungsgrund durch die echte Zeile geschickt.
     */
    static List<String> familienDeckung() {
        List<String> pfade = new ArrayList<>();
        for (Buchungsgrund grund : Buchungsgrund.values()) {
            pfade.add(MarkSatz.grundpfad(grund));
        }
        // Beide Formen von amLimit, weil NOCH_FREI zwei verschiedene Saetze hat - mit
        // nur einem Durchlauf fehlte genau der Satz, den es am meisten braucht.
        for (Besitzbuch.Bescheid bescheid : Besitzbuch.Bescheid.values()) {
            pfade.add(bescheid(bescheid, false).pfad());
            pfade.add(bescheid(bescheid, true).pfad());
        }
        // Die Taetigkeitsworte: Sie werden von keinem Zweig namentlich geholt, sondern
        // ueber BerufSatz.taetigkeitswort - so wie die Buchungsgruende ueber grundpfad.
        // Gedeckt sind sie in VerdienstwacheTest: Dort geht JEDE Taetigkeit durch die
        // echte Zeile aus der ausgelieferten Vorlage.
        for (Taetigkeit taetigkeit : Taetigkeit.values()) {
            pfade.add(BerufSatz.taetigkeitswort(taetigkeit).pfad());
        }
        // Die Tatworte des Blockbuchs - dieselbe Bauart und derselbe Grund: Sie werden
        // ueber BlockSatz.tatwort gewaehlt und nirgends namentlich getippt. Gedeckt sind
        // sie in BlockBefehlTest: Dort geht JEDE Tat durch die echte Zeile aus der
        // ausgelieferten Vorlage.
        // Die vier Standworte der Meldungen [Schritt 16a Teil C] - dieselbe Bauart und
        // derselbe Grund: Sie werden ueber MeldeSatz.standwort gewaehlt und nirgends
        // namentlich getippt. Gedeckt sind sie in MeldungBefehlTest: Dort geht JEDER
        // Stand durch die echte Zeile aus der ausgelieferten Vorlage.
        for (de.freimarken.kern.Meldestand stand
                : de.freimarken.kern.Meldestand.values()) {
            pfade.add(MeldeSatz.standwort(stand).pfad());
        }
        // Die vier Standworte der Fehlerberichte [27.12.2026], gewaehlt ueber
        // FehlerSatz.standwort. Gedeckt in FehlerBefehlTest.
        for (de.freimarken.kern.Fehlerstand stand
                : de.freimarken.kern.Fehlerstand.values()) {
            pfade.add(FehlerSatz.standwort(stand).pfad());
        }
        // Die drei Artworte der Strafen [Schritt 16a Teil B] - dieselbe Bauart und
        // derselbe Grund: Sie werden ueber StrafSatz.artwort gewaehlt und nirgends
        // namentlich getippt. Gedeckt sind sie in StrafBefehlTest: Dort geht JEDE Art
        // durch die echte Zeile aus der ausgelieferten Vorlage.
        //
        // ALLE DREI, obwohl strafe.art.bann im Quelltext auch namentlich vorkommt
        // (StrafBefehle.antwort nimmt es als Rueckfall, wenn die Art nicht bekannt
        // ist). Die Deckung ist eine Zusage ueber die FAMILIE, und eine Liste, die
        // nach dem Zufall des Rueckfalls eine Art auslaesst, ist keine.
        for (de.freimarken.kern.Strafart art
                : de.freimarken.kern.Strafart.values()) {
            pfade.add(StrafSatz.artwort(art).pfad());
        }
        for (Blocktat tat : Blocktat.values()) {
            pfade.add(BlockSatz.tatwort(tat).pfad());
        }
        // Die Worte der Buergerrechte, ueber FreistadtSatz.rechtewort gewaehlt - und
        // nirgends namentlich getippt. Gedeckt sind sie in FreistadtBefehlTest: Dort
        // geht JEDES Recht durch die echte Zeile aus der ausgelieferten Vorlage.
        for (Tat recht : Tat.values()) {
            pfade.add(FreistadtSatz.rechtewort(recht).pfad());
        }
        // Die drei Worte der AUFLAGE, ueber auflagenwort gewaehlt - und seit dem
        // 17.11.2026 nirgends mehr namentlich getippt, weil BEIDE Riegel sie
        // brauchen. Gedeckt sind sie in ShoptextTest: Dort geht JEDER Grund durch die
        // echte Zeile aus der ausgelieferten Vorlage, und die drei Worte muessen sich
        // ausserdem unterscheiden - waeren zwei gleich, koennte der Satz die Angabe
        // ebenso gut weglassen.
        //
        // ERFUELLT faellt weg, wie ABGEBAUT bei den Shopbescheiden: auflagenwort
        // wirft dafuer, denn eine erfuellte Auflage hat keinen Mangel zu nennen.
        for (Freistadtbuch.Auflage auflage : Freistadtbuch.Auflage.values()) {
            if (auflage != Freistadtbuch.Auflage.ERFUELLT) {
                pfade.add(auflagenwort(auflage).pfad());
            }
        }
        // Die drei Worte, WAS ruht, wenn die Auflage wegfaellt [B43], ueber
        // auflagenfolge gewaehlt. Gedeckt in KantenB43Test: jede Art durch die echte
        // Zeile der ausgelieferten Vorlage.
        for (Freistadtbuch.Gattert gattert : Freistadtbuch.Gattert.values()) {
            pfade.add(auflagenfolge(gattert).pfad());
        }
        // Die Saetze der Kistenshops, ueber shopAnlage und schildfehler gewaehlt.
        // ABGEBAUT und KEIN_SHOP fehlen mit Absicht: Sie werfen dort, siehe die
        // Begruendung an der Funktion.
        // Die fuenf Worte der BEDINGUNGEN, ueber MarkSatz.bedingungssatz gewaehlt und
        // nirgends namentlich getippt - dieselbe Bauart wie die Buchungsgruende darueber.
        // Gedeckt sind sie in MuenztextTest: Dort geht JEDE Bedingungsart durch die echte
        // Zeile der ausgelieferten Vorlage, in beiden Zahlformen.
        for (Bedingungsart art : Bedingungsart.values()) {
            // Der BASISpfad und nicht pfade(): Diese Liste wird gegen die Schluessel
            // gehalten, die Tafel 30 im Programm sucht, und die kennt einen gezaehlten
            // Satz unter EINEM Namen - .eins und .viele sind zwei Zeilen DERSELBEN Sache.
            pfade.add(MarkSatz.bedingungssatz(art).pfad());
        }
        // Die sieben Worte der KOSMETIKARTEN [Plan 15 Zeile 18a], ueber
        // KosmetikSatz.artwort gewaehlt und nirgends namentlich getippt - dieselbe Bauart
        // wie die Artworte der Strafen. Gedeckt sind sie in KosmetiktextTest: Dort geht
        // JEDE Art durch die echte Zeile aus der ausgelieferten Vorlage.
        for (de.freimarken.kern.Kosmetikart art : de.freimarken.kern.Kosmetikart.values()) {
            pfade.add(KosmetikSatz.artwort(art).pfad());
        }
        Set<String> nurFamilie = new LinkedHashSet<>();
        for (Shopbuch.Bescheid bescheid : Shopbuch.Bescheid.values()) {
            if (bescheid != Shopbuch.Bescheid.ABGEBAUT
                    && bescheid != Shopbuch.Bescheid.KEIN_SHOP) {
                nurFamilie.add(shopAnlage(bescheid,
                        Shopschild.Fehler.MENGE_KEINE_ZAHL).pfad());
            }
        }
        for (Shopschild.Fehler fehler : Shopschild.Fehler.values()) {
            nurFamilie.add(schildfehler(fehler).pfad());
        }
        // Die Saetze des HANDELS, ueber shopHandel gewaehlt - und zwar ueber alle
        // drei Achsen: KEIN_SHOP faellt weg (es wirft dort), und GEHANDELT hat je
        // Richtung und Gebuehrlage einen eigenen Satz. Mit nur einem Durchlauf
        // fehlten genau die zwei, die ein Spieler am oeftesten liest.
        for (Shophandel.Bescheid bescheid : Shophandel.Bescheid.values()) {
            if (bescheid == Shophandel.Bescheid.KEIN_SHOP
                    || bescheid == Shophandel.Bescheid.STEUERSCHULD) {
                continue;
            }
            for (Handelsart art : Handelsart.values()) {
                nurFamilie.add(shopHandel(bescheid, art, false).pfad());
                nurFamilie.add(shopHandel(bescheid, art, true).pfad());
            }
        }
        // DREI DAVON WERDEN AUCH NAMENTLICH GESENDET, und darum muessen sie hier wieder
        // heraus: Diese Liste nennt die Pfade, deren Benutzung NUR eine Familienprobe
        // belegt. Ein Pfad, den auch die Textsuche findet, gehoert nicht hinein - die
        // Probe vergleicht die zwei Mengen auf GLEICHHEIT, und ein doppelt belegter Pfad
        // machte sie rot, obwohl nichts fehlt.
        //
        // Dass es genau diese drei sind, ist kein Zufall: Jeder von ihnen hat einen
        // zweiten Weg hinaus, der nicht durch shopAnlage geht. SHOP_ANGELEGT baut
        // Shoptext mit zwei bis vier Zeilen selbst; SHOP_SCHON_EIN_SHOP sendet die Wache
        // auch dann, wenn ein BESTEHENDES Shopschild umgeschrieben wird (da gibt es
        // keine Anlage); SHOP_GESTOERT kommt auch vom ABBAUEN.
        nurFamilie.remove(ShopSatz.SHOP_ANGELEGT.pfad());
        nurFamilie.remove(ShopSatz.SHOP_SCHON_EIN_SHOP.pfad());
        nurFamilie.remove(ShopSatz.SHOP_GESTOERT.pfad());
        pfade.addAll(nurFamilie);
        return List.copyOf(pfade);
    }

    /** Nur fuer die Proben: ein Verzeichnis aus einer eigenen Satzliste. */
    static Map<String, Satz> verzeichnisVon(List<Satz> saetze) {
        Map<String, Satz> nachPfad = new HashMap<>();
        for (Satz satz : saetze) {
            for (String pfad : satz.pfade()) {
                nachPfad.put(pfad, satz);
            }
            if (satz.art() == Satz.Art.GEZAEHLT) {
                nachPfad.putIfAbsent(satz.pfad(), satz);
            }
        }
        return nachPfad;
    }
}
