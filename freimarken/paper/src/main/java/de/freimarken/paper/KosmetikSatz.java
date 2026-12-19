package de.freimarken.paper;

import de.freimarken.kern.Kosmetikart;
import java.util.Set;

/**
 * Die Saetze der Kosmetik im Muenzhaus (Plan 15 Zeile 18a) - die Tafel, die Rueckfrage,
 * der Kauf, das Anlegen und das Ablegen, dazu die Anzeige am Namen (Chat, Tabliste, ueber
 * dem Kopf) und die Freistaedte auf der Karte.
 *
 * <p><b>Ein eigener Bereich und keine Zeilen unter {@code mark.muenzhaus}</b>, obwohl der
 * Befehl dort haengt: Die Kosmetik ist BESITZ und kein Gegenstand, und ihre Saetze reden
 * von Dingen, die der Katalog nicht kennt - Anlegen, Ablegen, die Freistadt als Traeger.
 * Was beide Teile gleich sagen, wird geborgt und nicht abgeschrieben: das geschlossene
 * Haus, die fehlende Bedingung, das fehlende Geld (alle aus {@link MarkSatz}). Den
 * Tippfehler beim KAUFEN beantwortet der Katalog, denn die Weiche schickt jeden Namen,
 * den die Kosmetik nicht kennt, dorthin; beim Anlegen und Ablegen ist er
 * {@link #UNBEKANNT} [R2].
 *
 * <p><b>Die NAMEN der Posten stehen nicht hier</b>, sondern in der offenen Familie
 * {@code muenzhaus.posten.<schluessel>} ({@link Muenzname}) - beim Titel ist diese Zeile
 * der Titel selbst. Welche Posten es gibt, entscheidet die {@code config.yml}.
 *
 * <p><b>Die sieben Arten sind eine GESCHLOSSENE Familie</b>, gewaehlt ueber
 * {@link #artwort} - dieselbe Bauart wie {@code StrafSatz.artwort}. Ein {@code switch}
 * ohne {@code default}: Wer {@link Kosmetikart} eine achte Art hinzufuegt, wird vom
 * Uebersetzer gefragt, wie sie heisst.
 *
 * <p><b>Kein Satz verspricht, was nicht sicher ist.</b> Ein Kauf greift ERST den Besitz
 * und zahlt DANN; scheitert dazwischen etwas, ist der Posten womoeglich schon da. Darum
 * sagt {@link #GESTOERT} nicht "es ist nichts passiert", sondern was sicher ist (abgebucht
 * ist nichts) und wo der Spieler nachsieht.
 */
enum KosmetikSatz implements Satz {

    /** Das Wort fuer die Art Titel - eingesetzt in die Gruppenzeile und die Rueckfrage. */
    ART_TITEL("kosmetik.art.titel", Art.WORT),

    /** Siehe {@link #ART_TITEL}. */
    ART_NAMENSFARBE("kosmetik.art.namensfarbe", Art.WORT),

    /** Siehe {@link #ART_TITEL}. */
    ART_CHATFARBE("kosmetik.art.chatfarbe", Art.WORT),

    /** Siehe {@link #ART_TITEL}. */
    ART_LAUFSPUR("kosmetik.art.laufspur", Art.WORT),

    /** Siehe {@link #ART_TITEL}. */
    ART_FEUERWERK("kosmetik.art.feuerwerk", Art.WORT),

    /** Siehe {@link #ART_TITEL}. */
    ART_STADTBANNER("kosmetik.art.stadtbanner", Art.WORT),

    /** Siehe {@link #ART_TITEL}. */
    ART_KARTENFARBE("kosmetik.art.kartenfarbe", Art.WORT),

    /** Siehe {@link #ART_TITEL} [08.12.2026, E7]. */
    ART_PFEILSPUR("kosmetik.art.pfeilspur", Art.WORT),

    /** Siehe {@link #ART_TITEL}. */
    ART_FLUGSPUR("kosmetik.art.flugspur", Art.WORT),

    /** Siehe {@link #ART_TITEL}. */
    ART_REITSPUR("kosmetik.art.reitspur", Art.WORT),

    /** Das Wort fuer die Decke des eigenen Pferdes [C14]. */
    ART_PFERDEDECKE("kosmetik.art.pferdedecke", Art.WORT),

    /** Das Wort fuer die Namensfarbe des eigenen Pferdes [C14]. */
    ART_PFERDENAMENSFARBE("kosmetik.art.pferdename", Art.WORT),

    /** Das Wort fuer das Haustier [C15]. */
    ART_HAUSTIER("kosmetik.art.haustier", Art.WORT),

    /** Das Wort fuer den weiteren Heimatpunkt [I44]. */
    ART_HEIMATPLATZ("kosmetik.art.heimatplatz", Art.WORT),

    /** Das Wort fuer die Aura im Stand [18.12.2026, R55 A55]. */
    ART_AURA("kosmetik.art.aura", Art.WORT),

    /**
     * Die eine Zeile unter der Tafel des Muenzhauses - der Weg zur Kosmetik.
     *
     * <p>Nur, wenn es Kosmetikposten gibt: Ohne Kosmetik bleibt die Tafel zeichengleich
     * mit dem Bild von vorher.
     */
    HINWEIS("kosmetik.hinweis", Art.SATZ),

    /** Die erste Zeile der Kosmetiktafel - mit dem Goldmarkstand. */
    KOPF("kosmetik.kopf", Art.SATZ, "stand"),

    /** Je Art eine Ueberschrift, in der Reihenfolge der Datei. */
    GRUPPE("kosmetik.gruppe", Art.SATZ, "art"),

    /** Ein Posten, den der Spieler jetzt kaufen koennte. */
    ZEILE("kosmetik.zeile", Art.SATZ, "name", "preis"),

    /**
     * Ein Posten, dessen Preis er heute nicht aufbringt - wie im Katalog.
     *
     * <p>Ein eigener Satz neben {@link #ZEILE}, weil die Tafel des Kerns diese Frage schon
     * beantwortet ({@code Kosmetikhaus.Zeile.bezahlbar}); eine Tafel, die sie nicht zeigt,
     * boete einen Kauf an, der an der ersten Frage scheitert.
     */
    ZEILE_ZU_TEUER("kosmetik.zeile-zu-teuer", Art.SATZ, "name", "preis"),

    /** Ein Posten, dessen BEDINGUNG er nicht erfuellt - was genau fehlt, sagt der Versuch. */
    ZEILE_GESPERRT("kosmetik.zeile-gesperrt", Art.SATZ, "name", "preis"),

    /** Ein gekaufter Posten, der gerade nicht angelegt ist. */
    ZEILE_BESITZ("kosmetik.zeile-besitz", Art.SATZ, "name"),

    /**
     * Ein Posten NUR ALS BELOHNUNG, den der Spieler besitzt und gerade nicht traegt
     * [05.12.2026]. Ein eigener Satz neben {@link #ZEILE_BESITZ}: Jener sagt "gekauft", und
     * gekauft hat diesen niemand. Ohne Besitz steht eine Belohnung gar nicht in der Tafel.
     */
    ZEILE_BELOHNUNG("kosmetik.zeile-belohnung", Art.SATZ, "name"),

    /** Ein gekaufter Posten, der gerade angelegt ist. */
    ZEILE_ANGELEGT("kosmetik.zeile-angelegt", Art.SATZ, "name"),

    /**
     * Ein Posten, der nur aus einem FRUEHEREN Angebot gehoert - unter einer Art, die die
     * Datei heute nicht mehr fuehrt [R2].
     *
     * <p>Ein eigener Satz neben {@link #ZEILE_BESITZ}: Jener sagt "gekauft", und die Hilfe
     * darunter bietet das Anlegen an - das hier gleich danach "nicht gekauft" laese.
     */
    ZEILE_ALTE_ART("kosmetik.zeile-alte-art", Art.SATZ, "name"),

    /**
     * Schmuck einer Freistadt, wenn der Spieler NICHT in seiner eigenen Stadt steht - der
     * Preis und wo es geht [K7].
     *
     * <p>Ein eigener Satz neben {@link #ZEILE}: Jener boete einen Kauf an, den die
     * Rueckfrage gleich mit "stell dich in deine Stadt" abweist.
     */
    ZEILE_OHNE_STADT("kosmetik.zeile-ohne-stadt", Art.SATZ, "name", "preis"),

    /**
     * Schmuck einer Freistadt in der eigenen, aber VERFALLENEN Stadt [K7] - dieselbe Frage,
     * die die Rueckfrage vor jedem Besitz stellt.
     */
    ZEILE_STADT_VERFALLEN("kosmetik.zeile-stadt-verfallen", Art.SATZ, "name", "preis"),

    /**
     * Schmuck einer Freistadt, solange GERADE keine Karte die Freistaedte zeigt [R3,
     * K7-Fund 4] - statt des Preises, dass er jetzt nicht zu kaufen ist. "Gerade" und
     * nicht "auf diesem Server" [R4]: Auch waehrend BlueMap laedt, gibt es keine. Und
     * "zeigt keine Karte die Freistaedte" statt "keine Karte" [R5]: Mit
     * {@code karte.an: false} laeuft BlueMap weiter, nur ohne die Freistaedte.
     *
     * <p>Ohne Preis: Ein Preis boete einen Kauf an, den die Rueckfrage gleich abweist.
     * Schon Gekauftes steht weiter mit {@link #ZEILE_BESITZ} da, denn anlegen geht.
     */
    ZEILE_OHNE_KARTE("kosmetik.zeile-ohne-karte", Art.SATZ, "name"),

    /** Stadtschmuck, den es erst ab einer hoeheren Ausbaustufe gibt [07.12.2026, C1]. */
    ZEILE_STUFE_ZU_NIEDRIG("kosmetik.zeile-stufe-zu-niedrig", Art.SATZ, "name", "preis"),

    /**
     * Ein Posten, den es nur in bestimmten Monaten gibt, und heute ist keiner davon
     * [08.12.2026, E9]. {@code monate} die Monate als Wortliste ({@code Kosmetiktext.monat}),
     * {@code wieder} der Monat, ab dessen Erstem es ihn wieder gibt. Nur, solange er nicht
     * gekauft ist - Gekauftes laesst sich das ganze Jahr anlegen.
     */
    ZEILE_AUSSER_SAISON("kosmetik.zeile-ausser-saison", Art.SATZ, "name", "preis", "monate",
            "wieder"),

    /** Es gibt keine Kosmetik - statt einer leeren Tafel. */
    LEER("kosmetik.leer", Art.SATZ),

    /** Die letzte Zeile der Tafel: kaufen, anlegen, ablegen. */
    HILFE("kosmetik.hilfe", Art.SATZ),

    /**
     * Die RUECKFRAGE vor dem Kauf eines Spielerpostens - mit Preis, Art und Stand danach.
     *
     * <p>Dieselbe Sicherung wie beim Katalog: Der Posten wird getippt, er kostet Goldmark,
     * und zurueck geht nichts.
     */
    FRAGE("kosmetik.frage", Art.SATZ, "name", "art", "posten", "preis", "danach"),

    /**
     * Die Rueckfrage vor dem Kauf von Stadtschmuck - mit der STADT im Befehl.
     *
     * <p>Die Stadt steht im Bestaetigungsbefehl wie die Nummer bei
     * {@code /parzelle aufgeben bestaetigen}: Wer zwei Staedte besitzt, in der einen fragt
     * und in der anderen bestaetigt, kauft sonst fuer die falsche. Der Satz sagt ausserdem,
     * dass der Schmuck der STADT gehoert und mit ihr endet.
     *
     * <p><b>Zwei Pflichtmarken</b> [R2, K4-G4]: {@code {posten}} und {@code {stadt}} bilden
     * den Befehl, der bestaetigt. Fehlt die Stadt, fragt ein "bestaetigen" ohne sie nur
     * neu, mit derselben Zeile ohne Stadt - Stadtschmuck waere still unkaufbar. Fehlt eine
     * in der Datei des Betreibers, gilt fuer diesen Satz der ausgelieferte.
     */
    FRAGE_STADT("kosmetik.frage-stadt", Art.SATZ, Set.of("posten", "stadt"), "name", "art",
            "posten", "preis", "danach", "stadt"),

    /** Gekauft, bezahlt und angelegt - mit dem Stand danach. */
    GEKAUFT("kosmetik.gekauft", Art.SATZ, "name", "stand"),

    /** Dasselbe fuer Stadtschmuck - er gehoert der Stadt. */
    GEKAUFT_STADT("kosmetik.gekauft-stadt", Art.SATZ, "name", "stadt", "stand"),

    /** Gekauft und bezahlt - nur das Anlegen ging nicht. Mit dem Befehl, der es nachholt. */
    NICHT_ANGELEGT_NACH_KAUF("kosmetik.nicht-angelegt-nach-kauf", Art.SATZ, "name",
            "posten"),

    /**
     * Gekauft, aber ob die Abbuchung ankam, weiss niemand.
     *
     * <p>Der Satz verspricht nicht, das Team sehe nach: Die Zeile steht im
     * Serverprotokoll, und das liest niemand von selbst. Er sagt, wo der Spieler es selbst
     * sieht - im Goldverlauf.
     */
    ZAHLUNG_OFFEN("kosmetik.zahlung-offen", Art.SATZ, "name"),

    /**
     * Die Kasse sagte "zu wenig", und der Griff liess sich nicht zuruecknehmen - gebucht ist
     * NICHTS, der Posten bleibt trotzdem.
     *
     * <p>Ein eigener Satz neben {@link #ZAHLUNG_OFFEN}: Hier ist sicher, dass nichts
     * abgebucht wurde - "ob es ankam, ist unsicher" waere eine falsche Auskunft.
     */
    OHNE_ZAHLUNG("kosmetik.ohne-zahlung", Art.SATZ, "name"),

    /**
     * Das Muenzhaus hat nicht geantwortet - beim Fragen, Kaufen, Anlegen oder Ablegen.
     *
     * <p>Er sagt NICHT "es ist nichts passiert" [K1-F2]: Wirft der Griff beim Kauf, ist
     * ungewiss, ob der Posten schon angelegt wurde. Sicher ist nur, dass nichts abgebucht
     * ist - abgebucht wird erst nach dem Griff.
     */
    GESTOERT("kosmetik.gestoert", Art.SATZ),

    /**
     * Der Posten ist schon gekauft - mit dem Befehl zum Anlegen.
     *
     * <p>Ohne Buchung und ohne Absage zu einer Bedingung: Wer etwas schon besitzt, soll
     * keine Absage lesen, die ihn nicht betrifft.
     */
    SCHON_IM_BESITZ("kosmetik.schon-im-besitz", Art.SATZ, "name", "posten"),

    /**
     * Der Posten wird nicht verkauft - es gibt ihn nur als Belohnung, etwa fuer ein
     * Fundstueck [05.12.2026]. Nichts ist geschehen, nichts gebucht.
     */
    NUR_BELOHNUNG("kosmetik.nur-belohnung", Art.SATZ, "name"),

    /**
     * Der Posten wird heute nicht verkauft - es gibt ihn nur in bestimmten Monaten
     * [08.12.2026, E9]. Nichts ist geschehen, nichts gebucht. {@code monate} wie bei
     * {@link #ZEILE_AUSSER_SAISON}.
     */
    AUSSER_SAISON("kosmetik.ausser-saison", Art.SATZ, "name", "monate"),

    /**
     * Der Name ist gekauft, aber nur unter einer FRUEHEREN Art - er laesst sich nicht
     * anlegen und nicht noch einmal kaufen [R2, R1-G2].
     *
     * <p>Ohne Befehl zum Anlegen: {@link #SCHON_IM_BESITZ} boete ihn an, und er antwortete
     * "noch nicht gekauft". Helfen kann nur das Team, das die alte Art wieder einstellt.
     */
    ALTE_ART("kosmetik.alte-art", Art.SATZ, "name"),

    /**
     * Anlegen oder Ablegen eines Namens, der keine Kosmetik ist - ein Katalogposten oder
     * ein Tippfehler - {@code {posten}} ist, was getippt wurde [R2, K4-G3].
     *
     * <p>Ein eigener Satz und nicht {@code mark.muenzhaus.unbekannt}: Jener sagt, den
     * Posten gebe es "im Katalog nicht" - und fuer einen Katalogposten ist das falsch.
     */
    UNBEKANNT("kosmetik.unbekannt", Art.SATZ, "posten"),

    /** Stadtschmuck, aber der Spieler steht in keiner Freistadt. */
    KEINE_STADT("kosmetik.keine-stadt", Art.SATZ, "name"),

    /** Stadtschmuck in einer Stadt, die ihm nicht gehoert - auch nicht als Mitbauer. */
    FREMDE_STADT("kosmetik.fremde-stadt", Art.SATZ),

    /** Stadtschmuck in einer verfallenen Stadt. */
    STADT_VERFALLEN("kosmetik.stadt-verfallen", Art.SATZ),

    /**
     * Stadtschmuck, solange gerade keine Karte die Freistaedte zeigt - {@code {name}}
     * [R3, K7-Fund 4; R4; R5: der Satz sagt es genau so, denn mit {@code karte.an: false}
     * laeuft BlueMap weiter].
     *
     * <p>Er waere nirgends zu sehen, also nimmt das Haus keine Goldmark dafuer. Der Satz
     * sagt, dass nichts abgebucht ist; Gekauftes anlegen geht weiter.
     */
    OHNE_KARTE("kosmetik.ohne-karte", Art.SATZ, "name"),

    /** Stadtschmuck erst ab einer hoeheren Ausbaustufe - {@code {name}} [07.12.2026, C1]. */
    STUFE_ZU_NIEDRIG("kosmetik.stufe-zu-niedrig", Art.SATZ, "name"),

    /** Angelegt. */
    ANGELEGT("kosmetik.angelegt", Art.SATZ, "name"),

    /** Abgelegt - und er gehoert weiter dem Traeger. */
    ABGELEGT("kosmetik.abgelegt", Art.SATZ, "name"),

    /** Anlegen ohne Kauf - mit dem Befehl zum Kaufen. */
    NICHT_IM_BESITZ("kosmetik.nicht-im-besitz", Art.SATZ, "name", "posten"),

    /** Anlegen eines nur-mitglied-Postens ohne Stufe [09.12.2026, C11] - Besitz bleibt. */
    NUR_MITGLIED("kosmetik.nur-mitglied", Art.SATZ, "name"),

    /** Ablegen, was gerade nicht angelegt ist. */
    NICHT_ANGELEGT("kosmetik.nicht-angelegt", Art.SATZ, "name"),

    /**
     * Die Decke ist angelegt oder gekauft, aber das eigene Pferd traegt keine Lederruestung
     * (oder es gibt keins) [09.12.2026, C16] - ein Hinweis, keine Sperre.
     */
    DECKE_RUHT("kosmetik.decke-ruht", Art.SATZ),

    /**
     * DIE ANZEIGE AM NAMEN: der Titel, wie er vor dem Namen steht - {@code {titel}} ist das
     * Wort des Postens aus {@code muenzhaus.posten.<name>}.
     *
     * <p>Ein Satz und kein Wort, obwohl er eingesetzt wird: Er traegt die Farben der
     * Klammern, und eingesetzt wird er als fertiges Stueck mit diesen Farben in die drei
     * Zeilen darunter. Genau eine Zeile ({@link Einzeiler}).
     */
    ANZEIGE_TITEL("kosmetik.anzeige.titel", Art.SATZ, "titel"),

    /**
     * Die Chatzeile eines geschmueckten Spielers - {@code {titel}} der Titel von oben oder
     * nichts, {@code {name}} der Name in seiner Namensfarbe, {@code {nachricht}} was er
     * geschrieben hat, in seiner Chatfarbe.
     *
     * <p><b>Zwei Pflichtmarken</b>: Ohne {@code {nachricht}} verschluckte die Zeile jede
     * Nachricht, ohne {@code {name}} wuesste niemand, wer spricht. Fehlt eine in der Datei
     * des Betreibers, gilt fuer diesen Satz der ausgelieferte.
     */
    ANZEIGE_CHAT("kosmetik.anzeige.chat", Art.SATZ, Set.of("name", "nachricht"), "titel",
            "name", "nachricht"),

    /**
     * Der Name in der Tabliste - Titel und Name in seiner Farbe.
     *
     * <p><b>Eine Pflichtmarke</b> [R2, K5-G5]: Ohne {@code {name}} stuende fuer jeden
     * Geschmueckten nur sein Titel in der Liste, und niemand wuesste, wer da ist. Fehlt
     * sie in der Datei des Betreibers, gilt fuer diesen Satz der ausgelieferte.
     */
    ANZEIGE_TABLISTE("kosmetik.anzeige.tabliste", Art.SATZ, Set.of("name"), "titel", "name"),

    /**
     * Was ueber dem Kopf VOR dem Namen steht - der Titel. Den Namen und seine Farbe setzt
     * das Spiel selbst dahinter.
     */
    ANZEIGE_KOPF("kosmetik.anzeige.kopf", Art.SATZ, "titel"),

    /**
     * Das Abzeichen der Mitgliedsstufe vor Titel und Name [09.12.2026, C12] - {@code
     * {abzeichen}} ist der Text aus {@code mitgliedschaft.stufen[].abzeichen}, als fertiges
     * Stueck. Genau eine Zeile.
     */
    ANZEIGE_ABZEICHEN("kosmetik.anzeige.abzeichen", Art.SATZ, "abzeichen"),

    /**
     * Die zwoelf Monatsnamen [08.12.2026, E9] - eine GESCHLOSSENE Familie, gewaehlt ueber
     * {@code Kosmetiktext.monat}. KEIN FARBTAG: Sie stehen mitten in anderen Saetzen.
     */
    MONAT_1("kosmetik.monat.januar", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_2("kosmetik.monat.februar", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_3("kosmetik.monat.maerz", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_4("kosmetik.monat.april", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_5("kosmetik.monat.mai", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_6("kosmetik.monat.juni", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_7("kosmetik.monat.juli", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_8("kosmetik.monat.august", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_9("kosmetik.monat.september", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_10("kosmetik.monat.oktober", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_11("kosmetik.monat.november", Art.WORT),

    /** Siehe {@link #MONAT_1}. */
    MONAT_12("kosmetik.monat.dezember", Art.WORT),

    /** Das Wort zwischen den letzten zwei Monaten einer Liste - "Dezember und Januar". */
    MONAT_UND("kosmetik.monat.und", Art.WORT),

    /**
     * DIE KARTE [K7]: der Name der Ebene, unter der die Freistaedte auf der Karte stehen.
     *
     * <p>Ein Wort, weil es als Klartext auf die Karte geht - ein Farbtag wirkte dort nicht.
     */
    KARTE_EBENE("kosmetik.karte.ebene", Art.WORT),

    /**
     * Die Zeile zu einer Stadt auf der Karte - {@code {stadt}} ihr Name, {@code {anzahl}}
     * ihre Stadtbuerger. Gezaehlt, weil sich der Wortlaut mit der Zahl aendert.
     *
     * <p>Geht als KLARTEXT auf die Karte, Zeile fuer Zeile maskiert
     * ({@code Kartentext.html}).
     */
    KARTE_DETAIL("kosmetik.karte.detail", Art.GEZAEHLT, "stadt", "anzahl"),

    /**
     * [41c] Die Zeile unter {@link #KARTE_DETAIL}, wenn die Stadt in einem Buendnis ist -
     * {@code {buendnis}} sein Name. Ohne Buendnis steht sie nicht da.
     *
     * <p>Geht als KLARTEXT auf die Karte wie die Zeile darueber.
     */
    KARTE_BUENDNIS("kosmetik.karte.buendnis", Art.SATZ, "buendnis"),

    /**
     * DAS MENUE "MEINE KOSMETIK" [13.12.2026, K48] - eine Seite im Menue der Muenzhaus-Figur
     * (menue: vorrat). Der Titel der Seite.
     */
    MENUE_TITEL("kosmetik.menue.titel", Art.SATZ),

    /** Der Knopf auf der Startseite des Vorrats - Name und Erklaerung. */
    MENUE_KNOPF_NAME("kosmetik.menue.knopf.name", Art.SATZ),

    /** Siehe {@link #MENUE_KNOPF_NAME}. */
    MENUE_KNOPF_ERKLAERUNG("kosmetik.menue.knopf.erklaerung", Art.SATZ),

    /** Ein Posten des Spielers - {@code {name}}. */
    MENUE_POSTEN_NAME("kosmetik.menue.posten.name", Art.SATZ, "name"),

    /** Ein Posten, der angelegt werden kann - {@code {art}} ihr Wort. Klick: anlegen. */
    MENUE_POSTEN_ERKLAERUNG("kosmetik.menue.posten.erklaerung", Art.SATZ, "art"),

    /** Ein angelegter Posten. Klick: ablegen. */
    MENUE_POSTEN_ANGELEGT_ERKLAERUNG("kosmetik.menue.posten.angelegt", Art.SATZ, "art"),

    /** Ein Posten, der gerade nicht anlegbar ist (frueheres Angebot, Stufe, Ort der Stadt). */
    MENUE_POSTEN_RUHT_ERKLAERUNG("kosmetik.menue.posten.ruht", Art.SATZ, "art"),

    /** Ein Posten, der durch den Besitz wirkt - nichts anzulegen. */
    MENUE_POSTEN_BESITZ_ERKLAERUNG("kosmetik.menue.posten.besitz", Art.SATZ, "art"),

    /** Der Hinweis, wenn der Spieler nichts besitzt. */
    MENUE_LEER_NAME("kosmetik.menue.leer.name", Art.SATZ),

    /** Siehe {@link #MENUE_LEER_NAME}. */
    MENUE_LEER_ERKLAERUNG("kosmetik.menue.leer.erklaerung", Art.SATZ),

    /** Blaettern vor. */
    MENUE_WEITER_NAME("kosmetik.menue.weiter.name", Art.SATZ),

    /** Blaettern zurueck. */
    MENUE_VORHER_NAME("kosmetik.menue.vorher.name", Art.SATZ),

    /** Die Erklaerung beider Blaetterknoepfe - {@code {seite}} von {@code {seiten}}. */
    MENUE_BLAETTERN_ERKLAERUNG("kosmetik.menue.blaettern.erklaerung", Art.SATZ, "seite",
            "seiten");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;
    private final Set<String> pflicht;

    KosmetikSatz(String pfad, Art art, String... platzhalter) {
        this(pfad, art, Set.of(), platzhalter);
    }

    KosmetikSatz(String pfad, Art art, Set<String> pflicht, String... platzhalter) {
        this.pfad = pfad;
        this.art = art;
        this.platzhalter = Set.of(platzhalter);
        this.pflicht = pflicht;
    }

    /**
     * Das Wort fuer eine Art - je Art eines.
     *
     * <p><b>Ein Schalter ohne {@code default}</b>, wie {@code MarkSatz.bedingungssatz}: Eine
     * Karte daneben waere eine stille Vorgabe, und die fehlende Zeile faende man erst im
     * Chat. Die Pfade folgen den Schluesseln der Aufzaehlung; dass sie es tun und jede Art
     * durch die ausgelieferte Vorlage geht, sichert {@code KosmetiktextTest} zu.
     */
    static KosmetikSatz artwort(Kosmetikart art) {
        return switch (art) {
            case TITEL -> ART_TITEL;
            case NAMENSFARBE -> ART_NAMENSFARBE;
            case CHATFARBE -> ART_CHATFARBE;
            case LAUFSPUR -> ART_LAUFSPUR;
            case FEUERWERK -> ART_FEUERWERK;
            case STADTBANNER -> ART_STADTBANNER;
            case KARTENFARBE -> ART_KARTENFARBE;
            case PFEILSPUR -> ART_PFEILSPUR;
            case FLUGSPUR -> ART_FLUGSPUR;
            case REITSPUR -> ART_REITSPUR;
            case PFERDEDECKE -> ART_PFERDEDECKE;
            case PFERDENAMENSFARBE -> ART_PFERDENAMENSFARBE;
            case HAUSTIER -> ART_HAUSTIER;
            case HEIMATPLATZ -> ART_HEIMATPLATZ;
            case AURA -> ART_AURA;
        };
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

    @Override
    public Set<String> pflicht() {
        return pflicht;
    }
}
