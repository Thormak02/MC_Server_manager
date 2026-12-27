package de.freimarken.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Die Saetze von {@code /freimarken} selbst - und die Befehlsbeschreibungen.
 *
 * <p>Die neun {@code befehl.beschreibung.*} ziehen in Schritt 1 um und nicht spaeter, und
 * zwar aus einem Probengrund: {@link Sprachstand#NUR_BEIM_START} sichert in
 * {@code SprachstandTest} die GENAUE Menge zu. Eine Probe ueber eine leere Liste sichert
 * nichts zu, und niemand sieht sie sich danach noch einmal an.
 *
 * <p>Mit Bauschritt 7 sind die eigenen Spielersaetze von {@code zeigeStand} und
 * {@code zeigePreis} dazugekommen, Schluesselebenen {@code stand.} und {@code preis.} -
 * der letzte Textumzug des Projekts. Hier standen sie vorher als Fehlstelle angekuendigt,
 * und zwar mit der Zahl ACHT. Nachgezaehlt sind es NEUN: Zwei der sieben Sendestellen
 * trugen je einen Ternaer, also je zwei Wortlaute.
 *
 * <p><b>Zwei Arten in dieser Aufzaehlung - darum traegt jede Konstante ihre eigene.</b>
 * Die neun Beschreibungen sind {@link Art#WORT}, und das ist kein Versehen:
 * {@code verzeichnis.register(knoten, beschreibung, kurzformen)} nimmt eine Zeichenkette
 * und kein Component (FreimarkenPlugin:529-564). Ein Farbtag darin stuende dem Spieler
 * woertlich in {@code /help} - also ist er eine Klage. Die neun Spielerzeilen sind
 * {@link Art#SATZ} und tragen Farbe. Welche Konstante welche Art hat, nagelt
 * {@code GrenzeTest} fest: Eine vertauschte Art faellt sonst erst dem Spieler auf, als
 * Tag mitten im Text oder als Wurf aus {@link Sprache#wort}.
 */
enum BundSatz implements Satz {

    // --- Die neun Befehlsbeschreibungen: Art.WORT, nur beim Start -----------
    BEFEHL_FREIMARKEN("befehl.beschreibung.freimarken", Art.WORT),
    BEFEHL_PARZELLE("befehl.beschreibung.parzelle", Art.WORT),
    BEFEHL_MARK("befehl.beschreibung.mark", Art.WORT),
    BEFEHL_WARP("befehl.beschreibung.warp", Art.WORT),
    BEFEHL_ZUHAUSE("befehl.beschreibung.zuhause", Art.WORT),
    BEFEHL_ZURUECK("befehl.beschreibung.zurueck", Art.WORT),
    BEFEHL_TPA("befehl.beschreibung.tpa", Art.WORT),
    BEFEHL_TPAHERE("befehl.beschreibung.tpahere", Art.WORT),
    BEFEHL_TPACCEPT("befehl.beschreibung.tpaccept", Art.WORT),
    BEFEHL_TPDENY("befehl.beschreibung.tpdeny", Art.WORT),
    BEFEHL_BERUF("befehl.beschreibung.beruf", Art.WORT),
    BEFEHL_MARKT("befehl.beschreibung.markt", Art.WORT),
    BEFEHL_HANDEL("befehl.beschreibung.handel", Art.WORT),
    BEFEHL_TERMINE("befehl.beschreibung.termine", Art.WORT),

    /** Die Beschreibung von {@code /laden} in der Befehlsliste. */
    BEFEHL_LADEN("befehl.beschreibung.laden", Art.WORT),
    BEFEHL_FREISTADT("befehl.beschreibung.freistadt", Art.WORT),

    /** Die Beschreibung von {@code /shop} in der Befehlsliste. */
    BEFEHL_SHOP("befehl.beschreibung.shop", Art.WORT),

    /** Die Beschreibung von {@code /werder} in der Befehlsliste [Schritt 10]. */
    BEFEHL_WERDER("befehl.beschreibung.werder", Art.WORT),

    /** Die Beschreibung von {@code /wolke} in der Befehlsliste [Schritt 11]. */
    BEFEHL_WOLKE("befehl.beschreibung.wolke", Art.WORT),

    /** Die Beschreibung von {@code /rang} in der Befehlsliste [20.11.2026]. */
    BEFEHL_RANG("befehl.beschreibung.rang", Art.WORT),

    /** Die Beschreibung von {@code /menu} in der Befehlsliste [21.11.2026]. */
    BEFEHL_MENU("befehl.beschreibung.menu", Art.WORT),

    /** Die Beschreibung von {@code /regeln} in der Befehlsliste [21.11.2026]. */
    BEFEHL_REGELN("befehl.beschreibung.regeln", Art.WORT),

    /** Die Beschreibung von {@code /hilfe} in der Befehlsliste [21.11.2026]. */
    BEFEHL_HILFE("befehl.beschreibung.hilfe", Art.WORT),

    /** Die Beschreibung von {@code /wiki} in der Befehlsliste [10.12.2026, F32]. */
    BEFEHL_WIKI("befehl.beschreibung.wiki", Art.WORT),

    /** Die Beschreibung von {@code /lotterie} in der Befehlsliste [22.11.2026]. */
    BEFEHL_LOTTERIE("befehl.beschreibung.lotterie", Art.WORT),

    /** Die Beschreibung von {@code /wettbewerb} in der Befehlsliste [22.11.2026]. */
    BEFEHL_WETTBEWERB("befehl.beschreibung.wettbewerb", Art.WORT),

    /** Die Beschreibung von {@code /team} in der Befehlsliste [Schritt 16a Teil A]. */
    BEFEHL_TEAM("befehl.beschreibung.team", Art.WORT),

    /** Die Beschreibung von {@code /melden} in der Befehlsliste [Schritt 16a Teil C]. */
    BEFEHL_MELDEN("befehl.beschreibung.melden", Art.WORT),

    /** Die Beschreibung von {@code /meldung} in der Befehlsliste [Schritt 16a Teil C]. */
    BEFEHL_MELDUNG("befehl.beschreibung.meldung", Art.WORT),

    /** Die Beschreibung von {@code /bugreport} in der Befehlsliste [27.12.2026]. */
    BEFEHL_BUGREPORT("befehl.beschreibung.bugreport", Art.WORT),

    /** Die Beschreibung von {@code /strafe} in der Befehlsliste [Schritt 16a Teil B]. */
    BEFEHL_STRAFE("befehl.beschreibung.strafe", Art.WORT),

    /**
     * Die Beschreibung von {@code /bannliste} in der Befehlsliste [Schritt 16a Teil B].
     *
     * <p>Sie steht fuer JEDEN in der Liste - Plan 12c.4 macht die Bannliste
     * ausdruecklich oeffentlich. Eine Liste, die niemand findet, zwingt zu keiner
     * Begruendung.
     */
    BEFEHL_BANNLISTE("befehl.beschreibung.bannliste", Art.WORT),

    /** Die Beschreibung von {@code /einsehen} in der Befehlsliste [Schritt 16a Teil D]. */
    BEFEHL_EINSEHEN("befehl.beschreibung.einsehen", Art.WORT),

    /**
     * Die Beschreibung von {@code /verknuepfen} in der Befehlsliste [Schritt 17].
     *
     * <p>Sie steht in JEDER Befehlsliste - der Befehl ist fuer jeden Spieler, und wer
     * die Seite kennt, sucht hier, wie er hineinkommt.
     */
    BEFEHL_VERKNUEPFEN("befehl.beschreibung.verknuepfen", Art.WORT),

    /**
     * Die Beschreibung von {@code /gutschein} in der Befehlsliste [Plan 12b.7].
     *
     * <p>In JEDER Befehlsliste: Wer einen Gutschein geschenkt bekommt, kennt den Shop
     * nicht und sucht hier, wo er den Code eingibt.
     */
    BEFEHL_GUTSCHEIN("befehl.beschreibung.gutschein", Art.WORT),

    /**
     * {@code /portal} - das Betreiberwerkzeug fuer die Tore am Bundesmarkt.
     *
     * <p>Auch dieser Name steht in der Sprachdatei, obwohl ihn nur ein Verwalter
     * tippt: Die Hausregel kennt keine Ausnahme fuer Betreiberbefehle, und ein
     * deutscher Server, auf dem ein Befehl englisch heisst, hat genau dort einen
     * Bruch.
     */
    BEFEHL_PORTAL("befehl.beschreibung.portal", Art.WORT),

    /**
     * {@code /funde} - der eigene Stand der Fundstuecke in Altfurt [05.12.2026]. Fuer
     * jeden, und darum auch in {@code /hilfe}.
     */
    BEFEHL_FUNDE("befehl.beschreibung.funde", Art.WORT),

    /**
     * {@code /rennen} - Bootsrennen und Jump and Run in Altfurt [05.12.2026]. Fuer jeden, und
     * darum auch in {@code /hilfe}.
     */
    BEFEHL_RENNEN("befehl.beschreibung.rennen", Art.WORT),

    /**
     * {@code /jagd} - die Schnitzeljagd in Altfurt [06.12.2026]. Fuer jeden, und darum auch
     * in {@code /hilfe}.
     */
    BEFEHL_JAGD("befehl.beschreibung.jagd", Art.WORT),

    /**
     * {@code /rundgang} - der gefuehrte Rundgang durch Altfurt [05.12.2026]: Stand, Spur aus
     * und an, von vorn. Fuer jeden, und darum auch in {@code /hilfe}.
     */
    BEFEHL_RUNDGANG("befehl.beschreibung.rundgang", Art.WORT),

    /**
     * {@code /weg} - die Spur zu einem Portal oder Ort in Altfurt [06.12.2026]. Fuer jeden,
     * und darum auch in {@code /hilfe}.
     */
    BEFEHL_WEG("befehl.beschreibung.weg", Art.WORT),

    /**
     * {@code /steuer} - die eigene Grundsteuer, ansehen und begleichen [07.12.2026]. Fuer
     * jeden, und darum auch in {@code /hilfe}.
     */
    BEFEHL_STEUER("befehl.beschreibung.steuer", Art.WORT),

    /** {@code /spenden} - Mark fuer Bundesprojekte [07.12.2026, B2]. Fuer jeden. */
    BEFEHL_SPENDEN("befehl.beschreibung.spenden", Art.WORT),

    /** {@code /bundesprojekt} - Bundesprojekte verwalten [07.12.2026, B2]. Nur das Team. */
    BEFEHL_BUNDESPROJEKT("befehl.beschreibung.bundesprojekt", Art.WORT),

    /** {@code /schmied} - Reparatur und Zaehler beim Schmied [07.12.2026, C2]. Fuer jeden. */
    BEFEHL_SCHMIED("befehl.beschreibung.schmied", Art.WORT),

    /** {@code /bankfach} - Bankfaecher im Muenzhaus [07.12.2026, C3]. Fuer jeden. */
    BEFEHL_BANKFACH("befehl.beschreibung.bankfach", Art.WORT),
    /** {@code /haus} - Hausmiete in Altfurt [08.12.2026, B2]. Fuer jeden. */
    BEFEHL_HAUS("befehl.beschreibung.haus", Art.WORT),
    /** {@code /heirat} - Antrag, Trauung, Scheidung [11.12.2026, B39]. Fuer jeden. */
    BEFEHL_HEIRAT("befehl.beschreibung.heirat", Art.WORT),
    /** {@code /pferd} - das eigene Pferd rufen und heimschicken [09.12.2026, C8]. */
    BEFEHL_PFERD("befehl.beschreibung.pferd", Art.WORT),
    /** {@code /mitglied} - der eigene Mitgliedsstand [09.12.2026, C12]. Fuer jeden. */
    BEFEHL_MITGLIED("befehl.beschreibung.mitglied", Art.WORT),
    /** {@code /auftrag} - Streit um Dienstauftraege [09.12.2026, A13]. Nur das Team. */
    BEFEHL_AUFTRAG("befehl.beschreibung.auftrag", Art.WORT),
    /** {@code /vorrat} - die eigene Verbrauchsware [10.12.2026, A31]. Fuer jeden. */
    BEFEHL_VORRAT("befehl.beschreibung.vorrat", Art.WORT),
    /** {@code /auktion} - die einfache Auktion [12.12.2026, H44b]. Fuer jeden. */
    BEFEHL_AUKTION("befehl.beschreibung.auktion", Art.WORT),
    /** {@code /zweitkonten} - Konten mit gemeinsamer Adresse [D40]. Nur das Team. */
    BEFEHL_ZWEITKONTEN("befehl.beschreibung.zweitkonten", Art.WORT),
    /** {@code /hochwald} - die Hochwald-Sicherung [13.12.2026, V45]. Fuer jeden. */
    BEFEHL_HOCHWALD("befehl.beschreibung.hochwald", Art.WORT),
    // /buendnis [11.12.2026, A39] - Buendnisse zwischen Freistaedten.
    BEFEHL_BUENDNIS("befehl.beschreibung.buendnis", Art.WORT),
    /** {@code /lockmittel} - Lockmittel fuer Minibosse [13.12.2026, Q45 G3]. Fuer jeden. */
    BEFEHL_LOCKMITTEL("befehl.beschreibung.lockmittel", Art.WORT),
    /** {@code /ueberfall} - die Seite Ueberfaelle im Chat [R49b G49b]. Fuer jeden. */
    BEFEHL_UEBERFALL("befehl.beschreibung.ueberfall", Art.WORT),
    /** {@code /frage} - die Auskunft, eine KI [R56 J56]. Fuer jeden. */
    BEFEHL_FRAGE("befehl.beschreibung.frage", Art.WORT),
    /** {@code /werbung} - Marktwerbung [07.12.2026, C4]. Fuer jeden. */
    BEFEHL_WERBUNG("befehl.beschreibung.werbung", Art.WORT),
    /** {@code /fertigkeiten} - die eigenen Fertigkeiten [P44]. Fuer jeden mit /beruf. */
    BEFEHL_FERTIGKEITEN("befehl.beschreibung.fertigkeiten", Art.WORT),

    // --- Das nackte /freimarken: vier oder fuenf Chatzeilen -----------------
    STAND_KOPF("stand.kopf", Art.SATZ),
    STAND_VERSION("stand.version", Art.SATZ, "version", "java", "minecraft"),
    STAND_ABLAGE_FLUECHTIG("stand.ablage-fluechtig", Art.SATZ),
    STAND_ABLAGE_MARIADB("stand.ablage-mariadb", Art.SATZ),
    STAND_BEFEHLE("stand.befehle", Art.SATZ),
    STAND_BEFEHLE_VERWALTUNG("stand.befehle-verwaltung", Art.SATZ),

    // --- /freimarken preis: zwei Chatzeilen, zwei Lagen ---------------------
    PREIS_GRATIS("preis.gratis", Art.SATZ),
    PREIS_KOSTET("preis.kostet", Art.SATZ, "nummer", "betrag"),
    PREIS_AUSGEGEBEN("preis.ausgegeben", Art.SATZ, "betrag");

    /** Der Anfang jedes Pfades, der nur beim Start gilt - siehe {@link #beschreibungen}. */
    private static final String BESCHREIBUNG = "befehl.beschreibung.";

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    BundSatz(String pfad, Art art, String... platzhalter) {
        this.pfad = pfad;
        this.art = art;
        this.platzhalter = Set.of(platzhalter);
    }

    @Override
    public String pfad() {
        return pfad;
    }

    @Override
    public Art art() {
        return art;
    }

    @Override
    public Set<String> platzhalter() {
        return platzhalter;
    }

    @Override
    public boolean darfLeerSein() {
        return false;
    }

    /**
     * Die neun Befehlsbeschreibungen, in der Reihenfolge, in der sie angemeldet werden.
     *
     * <p><b>Gefiltert und nicht {@code values()}</b> - und der Unterschied ist seit
     * Bauschritt 7 kein Geschmack mehr, denn diese Liste IST
     * {@link Sprachstand#NUR_BEIM_START}. Gaebe sie alle Konstanten zurueck, waeren auch
     * die neun Spielerzeilen von {@code /freimarken} nicht mehr neuladbar: Der Betreiber
     * aendert seine {@code sprache.yml}, {@code /freimarken neuladen} meldet Erfolg, und
     * im Spiel steht weiter der alte Wortlaut.
     *
     * <p>Gefiltert wird am PFAD und nicht an einer Namensliste. Eine Liste von Hand waere
     * bei einem zehnten Befehl stumm falsch - dieselbe Begruendung, aus der
     * {@link Sprachschluessel} seine Familiendeckung mechanisch baut.
     */
    static List<Satz> beschreibungen() {
        List<Satz> nurBeschreibungen = new ArrayList<>();
        for (BundSatz satz : values()) {
            if (satz.pfad.startsWith(BESCHREIBUNG)) {
                nurBeschreibungen.add(satz);
            }
        }
        return List.copyOf(nurBeschreibungen);
    }
}
