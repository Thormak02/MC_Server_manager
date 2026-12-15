package de.freimarken.kern;

import java.util.Locale;

/**
 * Warum Geld geflossen ist.
 *
 * <p>Eine Aufzaehlung und kein Freitext. Der Grund muss gruppierbar sein, sonst kann der
 * Wirtschaftsbericht aus Plan 12b nie eine Senkensumme bilden - ein Freitext spaltet
 * dieselbe Senke in Tippfehler auf, und zwei Jahre spaeter steht im Buch dreimal fast
 * dasselbe.
 *
 * <p><b>Die Richtung gehoert an den Grund</b>, nicht an das Vorzeichen allein. Die erste
 * Parzelle ist gratis: Das ist eine Buchung ueber 0 Mark, also ohne Vorzeichen - und
 * trotzdem eine Ausgabe. Nur so bleibt sie im Buch von einer Gutschrift ueber 0
 * unterscheidbar.
 *
 * <p>Der Schluessel ist ASCII und kleingeschrieben, denn er landet in der Datenbank und
 * muss die heutige Wortwahl ueberleben. Was ein Spieler liest, steht bei den uebrigen
 * Meldungen im Paper-Teil; wer die deutschen Woerter hier einfrieren wuerde, koennte sie
 * spaeter nicht mehr aendern, ohne alte Zeilen unlesbar zu machen.
 *
 * <p>Nur Gruende, die auch gebucht werden. Die Ladenmiete kommt mit dem taeglichen
 * Lauf und die Marktgebuehr mit dem Laden selbst - sie hier schon einzutragen waere
 * Vorbauen, und ein Grund, den niemand bucht, sieht im Bericht aus wie eine Senke, die
 * nicht funktioniert.
 */
public enum Buchungsgrund {

    /** Das Startguthaben, im Augenblick der Eroeffnung. */
    EROEFFNUNG("eroeffnung", Richtung.EINNAHME),

    /**
     * Der Stand, den ein Konto beim Einfuehren des Buchungsbuchs schon hatte.
     *
     * <p>Heisst ausdruecklich nicht {@code eroeffnung}: Was vor dem Buch geschah, wissen
     * wir nicht. Diese Zeile behauptet nur etwas ueber das Jetzt und erfindet keine
     * Geschichte.
     */
    BESTAND("bestand", Richtung.EINNAHME),

    /** Eine Parzelle genommen. */
    PARZELLE_GEKAUFT("parzelle_gekauft", Richtung.AUSGABE),

    /**
     * Eine Parzelle konnte nicht eingetragen werden - der Preis kommt zurueck.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    PARZELLE_ERSTATTET("parzelle_erstattet", Richtung.EINNAHME),

    /** Eine Freistadt gegruendet - Plan 6.2, 400.000 Mark. */
    FREISTADT_GEGRUENDET("freistadt_gegruendet", Richtung.AUSGABE),

    /**
     * Die Stadt konnte nicht eingetragen werden - der Preis kam zurueck.
     *
     * <p><b>Wird nicht mehr gebucht</b>: Preis und Stadt wechseln in einem {@link Zug}, es
     * gibt also nichts zurueckzubuchen. Der Grund bleibt, weil alte Buchungen ihn tragen -
     * ohne ihn waere ihr Verlauf nicht zu lesen.
     */
    FREISTADT_ERSTATTET("freistadt_erstattet", Richtung.EINNAHME),

    /**
     * Ein Grundstueck in einer Freistadt GEKAUFT - Plan 15, das Abnahmekriterium.
     *
     * <p><b>Der erste Kauf dieses Projekts, bei dem das Geld nicht beim Bund landet.</b>
     * Darum gibt es drei Gruende und nicht einen: Derselbe Betrag ist beim Kaeufer eine
     * Ausgabe und beim Verkaeufer eine Einnahme, und im Verlauf beider muss die
     * richtige Richtung stehen. Ein gemeinsamer Grund hiesse, dass einer von beiden
     * seinen Kontostand nicht mehr nachrechnen kann.
     */
    GRUNDSTUECK_GEKAUFT("grundstueck_gekauft", Richtung.AUSGABE),

    /** Die Gegenseite desselben Kaufs - der Erloes des Verkaeufers. */
    GRUNDSTUECK_VERKAUFT("grundstueck_verkauft", Richtung.EINNAHME),

    /**
     * Die Marktgebuehr auf einen Grundstuecksverkauf.
     *
     * <p>Dem abgezogen, der das Geld BEKOMMT - wie bei den Kistenshops, und nie als
     * Aufschlag auf den Preis. Der Preis im Angebot ist, was der Kaeufer zahlt.
     */
    GRUNDSTUECK_GEBUEHR("grundstueck_gebuehr", Richtung.AUSGABE),

    /**
     * Der Kauf ist nicht zustande gekommen - das Geld des Kaeufers kommt zurueck.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    GRUNDSTUECK_ERSTATTET("grundstueck_erstattet", Richtung.EINNAHME),

    /** Zwei Parzellen zusammengelegt. */
    ZUSAMMENLEGUNG("zusammenlegung", Richtung.AUSGABE),

    /**
     * Das Zusammenlegen ist gescheitert - die Gebuehr kommt zurueck.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    ZUSAMMENLEGUNG_ERSTATTET("zusammenlegung_erstattet", Richtung.EINNAHME),

    /**
     * Einen Beruf abgelegt - die Wechselgebuehr.
     *
     * <p>Das WAEHLEN bucht nicht und hat darum keinen Grund: Ein freier Platz kostet
     * nichts. Bezahlt wird das Verlassen, denn andersherum waere die Gebuehr umgehbar -
     * erst aufgeben, einen Tag warten, dann gratis etwas anderes waehlen.
     */
    BERUF_VERLASSEN("beruf_verlassen", Richtung.AUSGABE),

    /**
     * Das Ablegen ist gescheitert - die Gebuehr kommt zurueck.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    BERUF_ERSTATTET("beruf_erstattet", Richtung.EINNAHME),

    /**
     * Was ein Beruf eingebracht hat - die erste und wichtigste QUELLE dieser Wirtschaft.
     *
     * <p><b>Gesammelt und nicht je Block.</b> Eine Buchung je abgebautem Block waere bei
     * fuenfzig Spielern eine Viertelmillion Zeilen in der Stunde und 30 bis 150 Prozent
     * des Hauptfadens nur fuer das Buchen - gerechnet am 6.11.2026. Gebucht wird darum,
     * was ein Zeitgeber gesammelt hat; die einzelne Taetigkeit steht in keiner Zeile.
     *
     * <p>Wer wissen will, WAS ein Spieler getan hat, fragt das Logbuch - es ist ein
     * austauschbarer Nachbar, und dieses Buch ist das Geldbuch. Hier steht nur, dass Geld
     * aus Arbeit kam, und genau das braucht der Verdienstdeckel: Er rechnet seine
     * Tagessumme aus DIESEN Zeilen, statt eine zweite Wahrheit daneben zu fuehren.
     */
    BERUF_VERDIENST("beruf_verdienst", Richtung.EINNAHME),

    /**
     * Verkauf an den Bundesmarkt.
     *
     * <p>Die zweite gedeckelte Quelle (Plan 8.2: "Verkauf an den Bundesmarkt - kleines
     * Sortiment, niedrige Preise"). Ein EIGENER Grund und nicht derselbe wie die Arbeit,
     * und das ist die tragende Entscheidung dieses Schrittes: Beide Quellen haben einen
     * Tagesdeckel, und beide rechnen ihre Tagessumme aus diesen Zeilen. Mit einem
     * gemeinsamen Grund waere jeder der zwei Deckel durch die ANDERE Taetigkeit zu
     * fuellen - wer am Markt verkauft, koennte danach nicht mehr arbeiten.
     *
     * <p>WAS verkauft wurde, steht nicht hier: Dieses Buch ist das Geldbuch. Hier steht,
     * dass Geld aus einem Verkauf an den Bund kam - dieselbe Trennung wie bei der Arbeit.
     */
    BUNDESMARKT_VERKAUF("bundesmarkt_verkauf", Richtung.EINNAHME),

    /**
     * Der Tagesbonus - die dritte und kleinste Quelle (Plan 8.2).
     *
     * <p><b>Dieser Grund ist der Waechter ueber "heute schon bezahlt".</b> Nicht die
     * Serienzeile in der Datenbank, sondern DIESE Buchung: Das Buchungsbuch ist die
     * Wahrheit ueber Geld, und nur hier kann keine Reihenfolge von Abstuerzen eine zweite
     * Zahlung am selben Tag erzeugen. Wer den Schluessel aendert, macht jeden heute schon
     * gezahlten Bonus unsichtbar - und am naechsten Tageswechsel wird er ein zweites Mal
     * gezahlt.
     */
    TAGESBONUS("tagesbonus", Richtung.EINNAHME),

    /**
     * Die Ladenlizenz - einmalig (Plan 7.1: 50.000 Mark, [belegt]).
     *
     * <p><b>Diese Buchung IST der Beleg, dass die Lizenz bezahlt ist.</b> Es gibt keine
     * Spalte dafuer und keinen zweiten Ort: Gefragt wird mit
     * {@link Kasse#summeSeit}, genau wie beim Tagesbonus nach "heute schon bezahlt". Wer
     * den Schluessel aendert, laesst jeden Spieler seine Lizenz ein zweites Mal zahlen -
     * und das sind 50.000 Mark, die niemand zurueckbekommt, weil niemand es merkt.
     */
    LADEN_LIZENZ("laden_lizenz", Richtung.AUSGABE),

    /**
     * Die Kaution beim Abschluss eines Mietvertrags.
     *
     * <p>Sie wird GEBUCHT und nicht gehalten. Ein gehaltener Betrag waere eine zweite
     * Quelle neben dem Buchungsbuch, und bei Geld gibt es nur eine. Was der Spieler
     * zurueckbekommt, rechnet der Vertrag aus seiner Miete - nicht aus einem Topf.
     */
    LADEN_KAUTION("laden_kaution", Richtung.AUSGABE),

    /**
     * Die Kaution zurueck - bei ordentlicher Rueckgabe (Plan 7.1).
     *
     * <p>Ordentlich sind ZWEI Wege: das Kuendigen und das Ablaufen ohne Verlaengerung
     * [entschieden 08.11.2026]. Wer abgelaufen ist, hat jeden Tag gezahlt und nichts
     * falsch gemacht - die Kaution ist das Pfand gegen das Weglaufen, nicht gegen das
     * Nicht-Verlaengern.
     *
     * <p>Beim Raeumen wegen Zahlungsausfall faellt diese Buchung ausdruecklich NICHT. Das
     * ist der ganze Zweck der Kaution: Sie macht das Weglaufen teurer als das Kuendigen.
     */
    LADEN_KAUTION_ZURUECK("laden_kaution_zurueck", Richtung.EINNAHME),

    /**
     * Die taegliche Ladenmiete - die staerkste Geldsenke des Servers (Plan 7.1).
     *
     * <p><b>Diese Buchung IST der Beleg, dass heute bezahlt ist.</b> Gefragt wird mit
     * {@link Kasse#summeSeit} seit dem Tagesbeginn, genau wie beim {@link #TAGESBONUS}
     * und bei der {@link #LADEN_LIZENZ}: Steht eine Zeile da, ist der Tag erledigt -
     * unabhaengig davon, was sonst wo steht. Und wie dort gilt die Vorzeichenfalle: Die
     * Summe ist fuer eine AUSGABE negativ, also wird auf {@code == 0} gefragt und nie auf
     * ein Vorzeichen.
     *
     * <p><b>Es wird hoechstens ein Tag berechnet, nie nachgefordert.</b> Ein Server, der
     * drei Tage aus war, bucht beim naechsten Start EINE Miete und nicht drei. Das ist
     * eine Entscheidung und kein Versehen: In diesen drei Tagen konnte niemand seinen
     * Laden benutzen, und eine Nachforderung traefe genau den Spieler, der nichts dafuer
     * kann - samt der Ausfaelle, die ihn dann raeumen.
     */
    LADEN_MIETE("laden_miete", Richtung.AUSGABE),

    /**
     * Was bei einem Handel am Kistenshop GEZAHLT wurde (Plan 7.4).
     *
     * <p><b>Beide Richtungen, nicht nur der Kunde.</b> Beim Kauf zahlt der Kunde, beim
     * Ankauf der Shopbesitzer - es ist dieselbe Senke und darum derselbe Grund. Ein vierter
     * Grund fuer die zweite Richtung spaltete dieselbe Zahlung in zwei Schluessel, und
     * genau das soll der Kopf dieser Aufzaehlung verhindern.
     *
     * <p>Jeder Handel ist eine Buchung im Buchungsbuch, und das ist mehr als ChestShop
     * hat: Jenes fuehrt nur Logzeilen und kein abfragbares Protokoll. Der belegte Fall
     * dazu ist ChestShop #465 - eine Dupe-Meldung wurde geschlossen, WEIL der Melder kein
     * Log liefern konnte. Diese Lage kann hier nicht entstehen: Das Buch ist die Wahrheit
     * ueber Geld und beantwortet jede Frage nach einem Handel.
     */
    SHOP_GEKAUFT("shop_gekauft", Richtung.AUSGABE),

    /**
     * Was ein Verkaeufer an einem Kistenshop bekommen hat - der VOLLE Preis.
     *
     * <p><b>Der Preis und nicht der Erloes</b> [berichtigt 08.11.2026]. Hier stand bis
     * dahin das Gegenteil, und zusammen mit {@link #SHOP_GEBUEHR} - "eine EIGENE Zeile
     * und kein stiller Abzug" - zog das die Gebuehr ZWEIMAL ab: Bei 1000 Mark und 7
     * Prozent bekaeme der Verkaeufer 930 gutgeschrieben und 70 abgebucht, also 860 statt
     * 930. Beide Saetze koennten nur gleichzeitig gelten, wenn die Gebuehrzeile auf einem
     * DRITTEN Konto laege - und ein Staatskonto gibt es nicht, hier so wenig wie bei
     * {@link #LADEN_MIETE}.
     *
     * <p>Also: zwei Konten und eine Senke. Der Kunde zahlt (Zeile eins), der Verkaeufer
     * bekommt den vollen Preis (Zeile zwei), der Staat nimmt seinen Teil davon (Zeile
     * drei). Netto bleibt der Erloes, die Gebuehr ist sichtbar, und die Summe aller
     * Buchungen eines Kontos ist weiterhin sein Stand.
     *
     * <p>Die Reihenfolge ist zwingend: erst gutschreiben, dann die Gebuehr abbuchen.
     * Umgekehrt scheiterte das Abbuchen bei einem Verkaeufer ohne Guthaben, und er
     * behielte den ganzen Preis.
     */
    SHOP_VERKAUFT("shop_verkauft", Richtung.EINNAHME),

    /**
     * Die Marktgebuehr - was der Staat von einem Handel nimmt.
     *
     * <p>Eine EIGENE Zeile und kein stiller Abzug vom Erloes. Ohne sie waere die Gebuehr
     * nur als Differenz zweier Zahlen zu sehen, und ein Betreiber, der wissen will, was
     * seine Senke einbringt, muesste sie aus zwei Gruenden zusammenrechnen.
     *
     * <p>Auf dem Konto des EMPFAENGERS und nicht auf einem dritten - siehe
     * {@link #SHOP_VERKAUFT}. Netto bleibt damit der Erloes.
     *
     * <p><b>Die Zeile faellt nur, wenn die GERECHNETE Gebuehr ueber 0 liegt</b>, und das
     * entscheidet {@code Shopregel.Handel.kostetGebuehr} an einer Stelle. Nicht der SATZ
     * ist die Frage: Bei 0 Prozent oder 0 Mark ist die Gebuehr 0, und eine
     * Zeile ueber 0 Mark waere genau das, was {@link Kasse} verbietet - "Keine Zeile im
     * Buch ohne Geldbewegung". Ab Werk stehen alle drei Saetze auf 5 Prozent
     * (handel.marktgebuehr-*, Entscheidung 06.12.2026); 0 heisst keine Gebuehr.
     */
    SHOP_GEBUEHR("shop_gebuehr", Richtung.AUSGABE),

    /**
     * Ein Handel ist nach dem Zahlen gescheitert - das Geld kommt zurueck.
     *
     * <p>Dieselbe Antwort wie {@link #PARZELLE_ERSTATTET}, {@link #BERUF_ERSTATTET} und
     * {@link #LADEN_ERSTATTET}, und sie wird hier aus demselben Grund gebraucht: Der
     * Zahler wird ZUERST abgebucht - das ist die Reihenfolge, die kein Geld erzeugen
     * kann -, und wenn danach die Ware nicht kommt, hat er gezahlt und nichts
     * bekommen. Ohne diesen Grund gaebe es dafuer keine Buchung, denn
     * {@link Kasse} verlangt zu jeder Bewegung einen Grund und kennt keinen
     * Vorgabewert.
     *
     * <p><b>Nur die ZAHLUNG wird gedreht, nie die Gutschrift.</b> Scheitert die
     * Gutschrift an den Empfaenger, hat der Kunde seine Ware schon; was dann fehlt,
     * ist der Erloes, und der wird NACHgebucht und nicht gegengebucht. Dieser Fall
     * bekommt darum keine Buchung, sondern eine SEVERE-Zeile - dieselbe Entscheidung
     * wie in {@code Mietbuch.kuendigen}.
     *
     * <p>Nach einer genauen Platzrechnung ist der Fall nicht erreichbar. Er steht da,
     * weil "nicht erreichbar" kein Zustand ist, auf den man Geld setzt.
     */
    SHOP_ERSTATTET("shop_erstattet", Richtung.EINNAHME),

    /**
     * Was ein Kunde an einem Shop des BUNDES zahlt. Nicht {@link #SHOP_GEKAUFT}: Dort bekommt es
     * ein anderer Spieler, hier verschwindet es - im Wirtschaftsbericht ist das eine ein Umlauf
     * und das andere eine Senke.
     */
    BUNDSHOP_GEKAUFT("bundshop_gekauft", Richtung.AUSGABE),

    /** Der Kauf beim Bund ist nach dem Zahlen gescheitert - wie {@link #SHOP_ERSTATTET}. */
    BUNDSHOP_ERSTATTET("bundshop_erstattet", Richtung.EINNAHME),

    /**
     * Ein Abschluss ist gescheitert - die KAUTION kommt zurueck.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    LADEN_ERSTATTET("laden_erstattet", Richtung.EINNAHME),

    /**
     * Die Marktgebuehr, wie sie in der STADTKASSE ankommt [Teil E1].
     *
     * <p>Das Gegenstueck zu {@link #GRUNDSTUECK_GEBUEHR}, und bis heute gab es keines:
     * Die Gebuehr wurde dem Verkaeufer abgebucht und NIEMANDEM gutgeschrieben - eine
     * reine Senke, wie die Senkentabelle aus Plan 12b sie vorsieht. Ab jetzt faellt sie
     * der Stadt zu, in deren Feld das Grundstueck liegt.
     *
     * <p><b>Damit ist sie keine Senke mehr</b>, und das soll hier stehen, damit der
     * Wirtschaftsbericht aus Plan 12b sie nicht doppelt zaehlt: Dieselben Mark
     * erscheinen jetzt zweimal im Buch - einmal als Ausgabe beim Verkaeufer, einmal als
     * Einnahme bei der Stadt. Wer beide Gruende addiert, bekommt null; wer nur den
     * ersten nimmt, haelt eine Umverteilung fuer eine Senke.
     */
    STADTKASSE_GEBUEHR("stadtkasse_gebuehr", Richtung.EINNAHME),

    /**
     * Was der Stadtbesitzer aus der Kasse nimmt - auf dem Konto der STADT.
     *
     * <p>Zwei Gruende fuer eine Bewegung, und das ist keine Doppelung: Ein Konto traegt
     * nur seine eigenen Zeilen, und in der Stadtkasse ist das Abheben eine Ausgabe,
     * beim Spieler eine Einnahme. Mit einem einzigen Grund waere die eine der beiden
     * Zeilen falsch gerichtet, und die Summenprobe des Buches faende es nicht - sie
     * rechnet je Konto.
     */
    STADTKASSE_ABGEHOBEN("stadtkasse_abgehoben", Richtung.AUSGABE),

    /** Dieselbe Bewegung beim SPIELER - siehe {@link #STADTKASSE_ABGEHOBEN}. */
    STADTKASSE_AUSGEZAHLT("stadtkasse_ausgezahlt", Richtung.EINNAHME),

    /**
     * Was in die Kasse zurueckgelegt wurde, weil die Auszahlung scheiterte.
     *
     * <p><b>Wird nicht mehr gebucht</b>: Abheben und Auszahlen sind ein {@link Zug}. Der
     * Grund bleibt, weil alte Buchungen ihn tragen - und weil der Manager an ihm die Kasse
     * einer aufgeloesten Stadt erkennt.
     */
    STADTKASSE_ZURUECK("stadtkasse_zurueck", Richtung.EINNAHME),

    /**
     * Der Anteil, den ein Stadtbesitzer beim AUFGEBEN zurueckbekommt [Teil E6].
     *
     * <p>Ein eigener Grund und nicht {@link #FREISTADT_ERSTATTET}: Jener erzaehlt von
     * einer Gruendung, die SCHIEFGING - das Geld war abgebucht und die Stadt entstand
     * nicht. Dieser erzaehlt von einer Stadt, die es gab und die ihr Besitzer beendet
     * hat. Wer seinen Verlauf liest, soll den Unterschied sehen; mit einem gemeinsamen
     * Grund stuende dort "Gruendung erstattet" zu einer Stadt, in der er ein Jahr
     * gebaut hat.
     *
     * <p>Gerechnet vom EINGESETZTEN Preis der Zeile und nicht vom heutigen aus der
     * Datei - die Begruendung steht bei {@code Freistadtwerte.VORGABE_ERSTATTUNG}.
     */
    FREISTADT_AUFGEGEBEN("freistadt_aufgegeben", Richtung.EINNAHME),

    /**
     * Die LADENGEBUEHR, wie sie der Shopbesitzer zahlt [Teil E6].
     *
     * <p>Ein eigener Grund und nicht {@link #LADEN_LIZENZ}: Jene ist die einmalige
     * Gebuehr fuer einen Laden in der MARKTHALLE und geht an niemanden - eine Senke.
     * Diese geht an die STADT, in deren Feld der Kistenshop steht, und sie faellt
     * zweimal: einmal beim Anlegen und, wenn der Betreiber es einstellt, taeglich.
     *
     * <p><b>Ein Grund fuer beide Faelle</b>, anders als bei der Stadtkasse, wo Abheben
     * und Auszahlen getrennt sind: Dort geht es um ZWEI Konten, hier um dieselbe
     * Bewegung auf demselben. Was der Spieler im Verlauf lesen will, ist "Ladengebuehr"
     * - ob sie einmalig oder taeglich war, sagt ihm das Datum.
     */
    FREISTADT_LADENGEBUEHR("freistadt_ladengebuehr", Richtung.AUSGABE),

    /** Dieselbe Bewegung in der STADTKASSE - siehe {@link #FREISTADT_LADENGEBUEHR}. */
    STADTKASSE_LADENGEBUEHR("stadtkasse_ladengebuehr", Richtung.EINNAHME),

    /** Eine Meerinsel genommen - Plan 6.2, 75.000 Mark [Schritt 10]. */
    WERDER_GEKAUFT("werder_gekauft", Richtung.AUSGABE),

    /**
     * Die Insel konnte nicht eingetragen werden - der Preis kommt zurueck.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    WERDER_ERSTATTET("werder_erstattet", Richtung.EINNAHME),

    /**
     * Eine Wolkeninsel genommen - Plan 6.2, GRATIS [Schritt 11].
     *
     * <p><b>Ein Grund, obwohl ab Werk nichts fliesst</b>, und das ist derselbe Fall wie
     * bei der ersten Parzelle: {@code abbuchen(0)} geht immer durch und schreibt
     * trotzdem eine Buchung. Die Zeile mit 0 Mark ist die SPUR - sie sagt, wann die
     * Insel genommen wurde, und ohne sie fehlte dieser Vorgang im Kontobuch ganz.
     *
     * <p>Und sie ist nicht fuer immer 0: {@code wolken.preis} ist eine Einstellung.
     */
    WOLKE_GENOMMEN("wolke_genommen", Richtung.AUSGABE),

    /**
     * Die Wolkeninsel konnte nicht eingetragen werden - der Preis kommt zurueck.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    WOLKE_ERSTATTET("wolke_erstattet", Richtung.EINNAHME),

    /**
     * Eine Herausforderung auf der Wolkeninsel erfuellt - Plan 4.1 [Schritt 11].
     *
     * <p>Die Belohnung steht je Aufgabe in {@code wolken.aufgaben.liste} und darf 0 sein.
     * Auch dann wird gebucht, und zwar aus demselben Grund wie bei
     * {@link #WOLKE_GENOMMEN}: Die Zeile ist die SPUR. Sie sagt, WANN die Insel ihre
     * Stufe bekommen hat - und ohne sie fehlte der Vorgang im Kontobuch ganz.
     */
    WOLKE_AUFGABE("wolke_aufgabe", Richtung.EINNAHME),

    /**
     * Das Biom einer Wolkeninsel gewechselt - Plan 4.1 [Schritt 11, Teil F].
     *
     * <p>JEDES MAL, auch beim gleichen Biom: Der Wechsel setzt die Biomzellen eines
     * ganzen Feldes um, und das Biom entscheidet, was dort waechst und erscheint. Der
     * Preis steht in {@code wolken.biomwechsel} und darf 0 sein.
     */
    WOLKE_BIOM("wolke_biom", Richtung.AUSGABE),

    /**
     * Der Biomwechsel ist nicht zustande gekommen - der Preis kommt zurueck.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    WOLKE_BIOM_ERSTATTET("wolke_biom_erstattet", Richtung.EINNAHME),

    /**
     * Was ein Spieler fuer Goldmark BEZAHLT hat - im Markbuch [Schritt 12 Teil F].
     *
     * <p>Plan 8.1: 1.000 Mark = 1 Goldmark, unbegrenzt. Das ist die eine Richtung, die
     * keinen Deckel hat, und sie braucht auch keinen: Sie VERNICHTET Mark.
     *
     * <p><b>Vier Gruende fuer zwei Tauschgaenge, und das ist keine Doppelung.</b> Ein
     * Wechsel bewegt Geld in ZWEI Buechern - Mark hier, Goldmark dort -, und ein Konto
     * traegt nur seine eigenen Zeilen. Dieselbe Bewegung ist im Markbuch eine Ausgabe
     * und im Goldbuch eine Einnahme; mit einem gemeinsamen Grund waere eine der beiden
     * Zeilen falsch gerichtet, und die Summenprobe faende es nicht - sie rechnet je
     * Konto und je Buch.
     */
    WECHSEL_MARK_WEG("wechsel_mark_weg", Richtung.AUSGABE),

    /** Die Goldmark, die aus diesem Tausch kam - im GOLDBUCH. Siehe {@link #WECHSEL_MARK_WEG}. */
    WECHSEL_GOLDMARK_HER("wechsel_goldmark_her", Richtung.EINNAHME),

    /**
     * Die Goldmark, die ein Spieler zurueckgetauscht hat - im GOLDBUCH.
     *
     * <p>Der Rueckweg, und er ist der gedeckelte: Plan 8.1 gibt 1 Goldmark = 800 Mark und
     * hoechstens 10.000 Mark am Tag. Gezaehlt wird der Deckel aber NICHT an diesem Grund,
     * sondern an {@link #WECHSEL_MARK_HER} - der Deckel ist in MARK bemessen.
     */
    WECHSEL_GOLDMARK_WEG("wechsel_goldmark_weg", Richtung.AUSGABE),

    /**
     * Die Mark, die aus dem Rueckweg kam - und <b>der Zeuge des Wechseldeckels</b>.
     *
     * <p>Wie beim Tagesbonus und bei der Ladenmiete ist das BUCHUNGSBUCH die Wahrheit
     * ueber "heute schon": Gefragt wird {@link Kasse#summeSeit} mit DIESEM Grund seit dem
     * Tagesbeginn, und was dort steht, ist der verbrauchte Teil des Deckels. Eine zweite
     * Tabelle daneben waere eine zweite Wahrheit, die nach dem ersten Absturz von der
     * ersten abweicht.
     *
     * <p><b>Darum gibt es {@link #WECHSEL_MARK_ZURUECK} daneben.</b> Eine Erstattung ist
     * auch Mark, die ins Konto kommt - aber sie ist KEIN Wechsel, und mit demselben Grund
     * fuellte sie den Tagesdeckel eines Spielers, dem der Tausch misslungen ist. Wer den
     * Schluessel dieses Grundes aendert, macht jeden heute schon getauschten Betrag
     * unsichtbar: Der Deckel steht dann wieder auf voll, und die Grenze des Plans - 400.000
     * Mark brauchen mindestens 40 Tage - gilt an diesem Tag nicht.
     */
    WECHSEL_MARK_HER("wechsel_mark_her", Richtung.EINNAHME),

    /**
     * Der Kaufpreis kommt zurueck, weil die Goldmark nicht ankam.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    WECHSEL_MARK_ZURUECK("wechsel_mark_zurueck", Richtung.EINNAHME),

    /**
     * Die Goldmark kommt zurueck, weil die Mark nicht ankam - im GOLDBUCH.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    WECHSEL_GOLDMARK_ZURUECK("wechsel_goldmark_zurueck", Richtung.EINNAHME),

    /**
     * Ein Posten aus dem Muenzhaus - im GOLDBUCH [Teil G].
     *
     * <p>Der Preis eines Postens aus dem Muenzhaus, in Goldmark. Was dafuer kommt, ist ein
     * GEGENSTAND aus dem Katalog oder KOSMETIK [Plan 15 Zeile 18a] - Titel, Farben,
     * Laufspur, Feuerwerk, Stadtschmuck -, und nie ein Recht oder eine Zahl. Die Kosmetik
     * liegt danach als Besitz in der Kosmetikablage; bei Stadtkosmetik zahlt der Besitzer
     * und der Besitz gehoert der Stadt. Derselbe Grund fuer beides: Niemand liest ihn als
     * Marke, und eine Summe darueber gibt es nicht. Haustier und weiterer Heimatpunkt
     * [I44] sind Kosmetik; der Heimatpunkt wirkt durch Besitz.
     *
     * <p><b>Abgebucht wird erst, wenn der PLATZ sicher ist.</b> Das ist die Reihenfolge
     * des Kistenshops ({@code Shophandel}: erst der Vorrat, dann der Platz, dann das
     * Geld), und sie ist der Grund, warum es neben diesem Grund nur eine Erstattung fuer
     * den Programmfehler gibt und keine fuer den Alltag: Ein voller Rucksack sagt ab,
     * bevor sich etwas bewegt, und hinterlaesst keine zwei Zeilen im Verlauf. Bei der
     * Kosmetik gilt dasselbe in anderer Gestalt - erst wird der Besitz gegriffen, dann
     * abgebucht -, und eine Erstattung gibt es dort gar nicht.
     */
    MUENZHAUS_KAUF("muenzhaus_kauf", Richtung.AUSGABE),

    /**
     * Der Preis kommt zurueck, weil die Lieferung nicht zustandekam - im GOLDBUCH.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    MUENZHAUS_ERSTATTET("muenzhaus_erstattet", Richtung.EINNAHME),

    /**
     * Der Betreiber hat Geld gutgeschrieben - {@code /freimarken geld} mit einer
     * positiven Zahl.
     *
     * <p>Ein EIGENER Grund und nicht einer der vorhandenen geborgt: Mehrere Gruende
     * werden als Marke gelesen ("ist heute schon ein Bonus gezahlt?", "wie viel ist heute
     * an den Bund verkauft?"). Betreibergeld unter {@code tagesbonus} liesse den Bonus
     * ausfallen, unter {@code bundesmarkt_verkauf} fuellte es den Tagesdeckel eines
     * Spielers, der nichts verkauft hat. Und im Wirtschaftsbericht gehoert es ohnehin
     * getrennt: Es ist die eine Geldquelle, die nicht aus dem Spiel kommt.
     */
    BETREIBER_GUTSCHRIFT("betreiber_gutschrift", Richtung.EINNAHME),

    /**
     * Der Betreiber hat Geld abgezogen - {@code /freimarken geld} mit einem Minus.
     *
     * <p>ZWEI Gruende und nicht einer mit Vorzeichen, wie ueberall hier: Die Richtung
     * gehoert an den Grund. Mit einem Grund waeren eine Gutschrift und ein Abzug ueber 0
     * im Buch nicht zu unterscheiden, und {@code /mark verlauf} koennte die Zeile nicht
     * benennen.
     */
    BETREIBER_ABZUG("betreiber_abzug", Richtung.AUSGABE),

    /**
     * Der Betreiber hat GOLDMARK gutgeschrieben - {@code /freimarken goldgeld} mit einer
     * positiven Zahl [23.11.2026].
     *
     * <p><b>EIGENE Gruende und nicht {@link #BETREIBER_GUTSCHRIFT} auf {@link Buch#JEDES}
     * gehoben:</b> {@code JEDES} sagt von sich selbst, es sei "richtig fuer das, was die
     * Kasse selbst tut, und falsch fuer alles, was ein Aufrufer bucht" - und dieser Zweig
     * ist ein Aufrufer. Mit einem Grund fuer beide Buecher waere eine Zeile ueber 1 Mark
     * nicht mehr von einer ueber 1 Goldmark zu unterscheiden, sobald sie ihre Tabelle
     * verlaesst; zum Kurs des Plans ist das der Faktor 800. Und es waere nicht
     * nachholbar: Alte Zeilen im Goldbuch truegen fuer immer den Schluessel
     * {@code betreiber_gutschrift}.
     *
     * <p>Dazu kaeme {@code JEDES} der einzige Riegel abhanden, den es gibt - die
     * Goldkasse ist die EINZIGE Tuer zum Goldbuch, das Markbuch hat bewusst keinen. Mit
     * {@code JEDES} passten die Betreibergruende in beide Buecher, und eine vertauschte
     * Kasse fiele nirgends mehr auf. So ist die Verwechslung ein UEBERSETZUNGSFEHLER.
     *
     * <p>Und dies ist die erste Buchung, die Plan 8.1s zweite Goldmarkquelle - Echtgeld -
     * ueberhaupt in das Buch bringt. Bis heute gab es nur den Tausch aus Mark.
     */
    BETREIBER_GOLDGUTSCHRIFT("betreiber_goldgutschrift", Richtung.EINNAHME),

    /**
     * Der Betreiber hat Goldmark abgezogen - siehe {@link #BETREIBER_GOLDGUTSCHRIFT}.
     *
     * <p>ZWEI Gruende und nicht einer mit Vorzeichen, aus demselben Grund wie bei der
     * Mark: Die Richtung gehoert an den Grund.
     */
    BETREIBER_GOLDABZUG("betreiber_goldabzug", Richtung.AUSGABE),

    /**
     * Ein Los der Lotterie in Altfurt (Plan 14).
     *
     * <p>AUSGABE, auch wenn der Betrag 0 ist - dasselbe wie bei der ersten Parzelle, die
     * ebenfalls gratis ist. Die Richtung gehoert an den Grund, siehe den Klassenkopf.
     *
     * <p><b>Diese Buchung ist NICHT die Wahrheit darueber, wie viele Lose heute schon
     * gezogen wurden</b>, und darin unterscheidet sie sich von {@link #LADEN_LIZENZ} und
     * {@link #TAGESBONUS}, die beide als Marke gelesen werden. Das gratis Los bucht 0
     * Mark; {@link Kasse#summeSeit} bleibt danach 0, und "noch keines gezogen" waere von
     * "das gratis Los ist weg" nicht zu unterscheiden. Auch die Summe hilft nicht: Zwei
     * Lose zu je 500 Mark sehen aus wie eines zu 1000. Die Zahl steht deshalb in
     * {@link Losablage} - sie ist die einzige Stelle, die sie hat.
     */
    LOS_GEZOGEN("los_gezogen", Richtung.AUSGABE),

    /**
     * Der Lospreis ist zurueck - der Gewinn kam nicht an.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    LOS_ERSTATTET("los_erstattet", Richtung.EINNAHME),

    /** Was ein Los in Mark ausgezahlt hat. */
    LOTTERIE_GEWINN("lotterie_gewinn", Richtung.EINNAHME),

    /**
     * Was ein Los in Goldmark ausgezahlt hat.
     *
     * <p>Ein eigener Grund, weil er in ein anderes BUCH gehoert: Die Goldkasse fuehrt
     * ihr eigenes, und {@code pruefeWaehrung} wirft dort fuer jeden Markgrund - auch beim
     * Lesen. Ein gemeinsamer Grund fuer beide Waehrungen waere also nicht nur unscharf im
     * Bericht, sondern ein Wurf mitten im Spiel.
     *
     * <p>Damit hat Goldmark eine DRITTE Quelle neben Kauf und Wechsel. Das ist eine
     * Entscheidung des Betreibers vom 22.11.2026 und mit Absicht knapp gehalten: In der
     * ausgelieferten Tabelle hat die Goldmark Gewicht 3 von 1000 und bringt drei Stueck.
     * Wer sie gross macht, baut einen Weg um den Wechselkurs herum (Plan 9.2).
     */
    LOTTERIE_GOLDGEWINN("lotterie_goldgewinn", Richtung.EINNAHME),

    /**
     * Das Startgeld des Angelwettbewerbs (Plan 14).
     *
     * <p><b>Diese Buchung ist NICHT der Beleg dafuer, dass jemand angemeldet ist</b> -
     * anders als {@link #LADEN_LIZENZ}, die genau das ist. Das Startgeld darf 0 sein,
     * und dann waere die Summe aus {@link Kasse#summeSeit} nicht von "gar nicht
     * angemeldet" zu unterscheiden. Die Anmeldung steht deshalb in
     * {@link Wettbewerbsablage}, und dort liegt auch der Betrag, der WIRKLICH gezahlt
     * wurde - aus ihm wird der Topf gerechnet und nicht aus der Zahl der Teilnehmer.
     */
    WETTBEWERB_START("wettbewerb_start", Richtung.AUSGABE),

    /**
     * Der Preis aus dem Topf des Angelwettbewerbs.
     *
     * <p>Der Topf sind die Startgelder plus der Zuschuss des Betreibers. Ab Werk ist der
     * Zuschuss 0 - dann ist dieser Grund in der Summe genau so gross wie
     * {@link #WETTBEWERB_START}, und der Wettbewerb ist im Wirtschaftsbericht eine
     * Umverteilung und keine Quelle. Die Differenz zwischen beiden Gruenden IST der
     * Zuschuss, und das ist die Zahl, die ein Betreiber im Bericht sehen will.
     */
    WETTBEWERB_PREIS("wettbewerb_preis", Richtung.EINNAHME),

    /**
     * Das Startgeld ist zurueck - die Anmeldung kam nicht zustande.
     *
     * <p><b>Wird nicht mehr gebucht</b>, wie {@link #FREISTADT_ERSTATTET}.
     */
    WETTBEWERB_ERSTATTET("wettbewerb_erstattet", Richtung.EINNAHME),

    /** Ein Preis aus dem Kalender. Neues Geld - der Tagesdeckel steht in {@link Terminwerte}. */
    TERMIN_PREIS("termin_preis", Richtung.EINNAHME),

    /**
     * Ein FUNDSTUECK in Altfurt - die Belohnung je Stufe und die fuer "alle gefunden"
     * [Entscheidung 05.12.2026]. Neues Geld wie der Tagesbonus, darum dieselbe Gruppe im
     * Wirtschaftsbericht. EIN Grund fuer beide Belohnungen: Was ein Spieler wofuer bekam,
     * steht in der Ablage der Funde und nicht im Buch.
     */
    FUNDSTUECK("fundstueck", Richtung.EINNAHME),

    /**
     * Eine Belohnung der RENNEN in Altfurt - das erste Ziel je Strecke und der Preis des
     * Wochenbesten [Entscheidung 05.12.2026]. Neues Geld wie der Tagesbonus und die
     * Fundstuecke, darum dieselbe Gruppe. EIN Grund fuer beide: Wofuer ein Spieler es bekam,
     * steht in der Ablage der Rennen und nicht im Buch.
     */
    RENNEN_BELOHNUNG("rennen_belohnung", Richtung.EINNAHME),

    /**
     * Eine Belohnung der SCHNITZELJAGD in Altfurt - "geschafft" einmal je Woche und der Preis
     * des Wochenbesten [Entscheidung 06.12.2026]. Neues Geld wie die Fundstuecke, darum
     * dieselbe Gruppe. EIN Grund fuer beide; wofuer, steht in der Ablage der Jagd.
     */
    JAGD_BELOHNUNG("jagd_belohnung", Richtung.EINNAHME),

    /**
     * Das Startgeld eines geplanten Bootsrennens - es geht in den Topf. Wie
     * {@link #WETTBEWERB_START} ist diese Buchung NICHT der Beleg der Anmeldung; die steht in
     * {@link Rennablage} samt dem Betrag, der WIRKLICH gezahlt wurde.
     */
    RENNEN_START("rennen_start", Richtung.AUSGABE),

    /** Ein Preis aus dem Topf eines geplanten Bootsrennens - nach der Zielreihenfolge. */
    RENNEN_PREIS("rennen_preis", Richtung.EINNAHME),

    /**
     * Das Startgeld ist zurueck: Das Rennen fiel aus (zu wenige Starter, niemand im Ziel oder
     * nie gelaufen, etwa wegen eines Neustarts).
     */
    RENNEN_ERSTATTET("rennen_erstattet", Richtung.EINNAHME),

    /**
     * Das Startgeld eines WERTUNGSLAUFS auf einer Strecke der Rennleitung [07.12.2026, B4].
     * Anders als {@link #RENNEN_START} geht es in keinen Topf: eine reine Senke. Ein
     * eigener Grund, damit der Wochenbericht die Senke vom umverteilten Topfgeld trennt.
     */
    RENNEN_WERTUNG("rennen_wertung", Richtung.AUSGABE),

    /** Der Wertungslauf konnte nach dem Abbuchen technisch nicht beginnen - Geld zurueck. */
    RENNEN_WERTUNG_ERSTATTET("rennen_wertung_erstattet", Richtung.EINNAHME),

    /**
     * Das STADTRECHT einer Freistadt - einmal gekauft, danach darf dort gehandelt
     * werden [Chat 27.11.2026: "nur in der mall oder in der eigenen stadt mit
     * freihandels lizens / stadtrecht erlaubt (kostet geld)"].
     *
     * <p><b>Der Grund IST der Nachweis</b>, und darum steht das Stadtrecht nicht als
     * Spalte an der Parzelle: Gekauft heisst "es gibt eine Buchung dieses Grundes auf
     * die Stadtkasse", gefragt mit {@code Kasse.summeSeit(kasse, Instant.EPOCH,
     * STADTRECHT)}. Eine eigene Spalte waere ein zweiter Ort fuer dieselbe Tatsache -
     * und sie waere beim Blick ins Buch nicht zu erklaeren, denn dort stuende das Geld
     * ohne Grund.
     *
     * <p>AUSGABE: Die Stadt zahlt. Gebucht wird auf die Stadtkasse und nicht auf den
     * Besitzer - die Stadt kauft das Recht, nicht er. Verkauft er die Stadt, geht es
     * mit; das ist gewollt und der Grund, warum die Buchung an der Kasse haengt.
     */
    STADTRECHT("stadtrecht", Richtung.AUSGABE),

    /**
     * Goldmark aus dem Shop ohne Abo - gekauft fuer das eigene Konto oder geschenkt
     * (Plan 12b.7, Vertrag 9).
     *
     * <p>Gebucht vom Konsolenzweig {@code /freimarken freischaltung gold}, den der
     * Manager nach der bestaetigten Zahlung sendet - und erst NACHDEM der Beleg in
     * {@code freischaltungen} steht. Ein EIGENER Grund und nicht
     * {@link #BETREIBER_GOLDGUTSCHRIFT} geborgt: Im Bericht soll die Echtgeldquelle von
     * der Korrektur von Hand zu trennen sein. EIN Grund fuer Kauf und Geschenk - wer
     * gezahlt hat, steht in der Bestellung, nicht im Buch des Empfaengers.
     */
    GOLDKAUF("goldkauf", Richtung.EINNAHME),

    /**
     * Ein Gutschein ist eingeloest - {@code /gutschein <code>} (Plan 12b.7).
     *
     * <p>Ein eigener Grund neben {@link #GOLDKAUF}: Der Kauf eines Gutscheins bucht
     * nichts, erst das Einloesen bringt Goldmark ins Buch, und zwar beim Einloesenden.
     * Gebucht wird erst, NACHDEM der Gutschein atomar beansprucht ist.
     */
    GUTSCHEIN_EINGELOEST("gutschein_eingeloest", Richtung.EINNAHME),

    /** Mark im direkten Handel ({@code /handel}): Der eine zahlt ... */
    HANDEL_GEZAHLT("handel_gezahlt", Richtung.AUSGABE),

    /** ... und der andere bekommt den vollen Betrag. */
    HANDEL_ERHALTEN("handel_erhalten", Richtung.EINNAHME),

    /** Die Marktgebuehr darauf. Sie zahlt, wer die Mark bekommt. */
    HANDEL_GEBUEHR("handel_gebuehr", Richtung.AUSGABE),

    /** Die Ware hat nicht gewechselt: Der Zahler bekommt seine Mark zurueck ... */
    HANDEL_ERSTATTET("handel_erstattet", Richtung.EINNAHME),

    /** ... und der Empfaenger gibt sie wieder her. Zwei Gruende, weil jeder EINE Richtung hat. */
    HANDEL_ZURUECK("handel_zurueck", Richtung.AUSGABE),

    /**
     * Die woechentliche Grundsteuer [06.12.2026, B1] - vom Spieler und aus der Stadtkasse.
     * Eine reine Senke: Das Geld verschwindet.
     */
    GRUNDSTEUER("grundsteuer", Richtung.AUSGABE),

    /** Die Grundsteuer einer Freistadt, aus ihrer Stadtkasse [06.12.2026, B1]. */
    STADTKASSE_GRUNDSTEUER("stadtkasse_grundsteuer", Richtung.AUSGABE),

    /**
     * Was eine Komfortreise kostet [06.12.2026, B3]: /tpa, /tpahere, /zurueck, /warp. Eine
     * reine Senke - das Geld verschwindet. Tore und Portale buchen nie.
     */
    REISEKOSTEN("reisekosten", Richtung.AUSGABE),

    /** Die Reise kam nach dem Abbuchen nicht zustande - das Geld geht zurueck. */
    REISEKOSTEN_ERSTATTET("reisekosten_erstattet", Richtung.EINNAHME),

    /**
     * Ein weiterer Heimatpunkt-Platz, fuer Mark gekauft [06.12.2026, E1]. Eine reine Senke;
     * der Platz bleibt, das Geld verschwindet.
     */
    HEIMATPLATZ("heimatplatz", Richtung.AUSGABE),

    /** Ein Platz fuer einen eigenen Warp, fuer Mark gekauft [06.12.2026, E1]. */
    WARPPLATZ("warpplatz", Richtung.AUSGABE),

    /**
     * Eine AUSBAUSTUFE der Freistadt, aus der STADTKASSE bezahlt [07.12.2026, C1]. Eine
     * reine Senke wie das Stadtrecht; die Stufe bleibt bei der Stadt.
     */
    FREISTADT_AUSBAU("freistadt_ausbau", Richtung.AUSGABE),

    /**
     * Eine SPENDE fuer ein Bundesprojekt [07.12.2026, B2]. Eine reine Senke: Das Geld
     * verschwindet, das Projekt waechst.
     */
    SPENDE("spende", Richtung.AUSGABE),

    /**
     * Die Spenden eines Projekts, das das Team abgebrochen hat, kommen VOLL zurueck
     * [Nutzer 07.12.2026] - eine Zeile je Spender und Projekt.
     */
    SPENDE_ERSTATTET("spende_erstattet", Richtung.EINNAHME),

    /**
     * Eine REPARATUR beim Schmied in Altfurt [07.12.2026, C2]. Eine reine Senke: Der
     * Gegenstand ist wieder heil, das Geld verschwindet.
     */
    SCHMIED_REPARATUR("schmied_reparatur", Richtung.AUSGABE),

    /** Der "Zu teuer"-Zaehler des Ambosses, beim Schmied zurueckgesetzt [07.12.2026, C2]. */
    SCHMIED_ZAEHLER("schmied_zaehler", Richtung.AUSGABE),

    /**
     * Ein Verzierungsmuster beim Schmied FREIGESCHALTET, in Mark [07.12.2026, E4]. Ein
     * Goldmark-Muster bucht stattdessen {@link #MUENZHAUS_KAUF} ins Goldbuch.
     */
    SCHMIED_MUSTER("schmied_muster", Richtung.AUSGABE),

    /** Eine Verzierung beim Schmied angebracht oder entfernt [07.12.2026, E4]. */
    SCHMIED_ZIER("schmied_zier", Richtung.AUSGABE),
    /** Eine Gravur beim Schmied angebracht oder entfernt [07.12.2026, E5]. */
    SCHMIED_GRAVUR("schmied_gravur", Richtung.AUSGABE),

    /**
     * Die Wochenmiete eines Bankfachs im Muenzhaus [07.12.2026, C3] - beim Mieten, im
     * Wochenlauf und beim Nachzahlen einer offenen Miete.
     */
    BANKFACH_MIETE("bankfach_miete", Richtung.AUSGABE),

    /**
     * Marktwerbung [07.12.2026, C4] - Hervorhebung in /markt (je Tag) oder eine Zeile am
     * Aushang im Kontor (je Woche). Vorkasse, keine Erstattung beim Ablauf.
     */
    WERBUNG("werbung", Richtung.AUSGABE),

    /**
     * Eine Namensaenderung [D4, J7] - Insel, Laden oder Freistadt, vom Konto des Besitzers.
     * Der ERSTE Name von Insel und Laden ist frei und bucht nichts.
     */
    UMBENENNUNG("umbenennung", Richtung.AUSGABE),

    /**
     * Kauf einer Berufsstufe [08.12.2026, E2, J1] - Geselle, Meister, Altmeister am
     * Meisterbuch. Keine Erstattung; Ablegen des Berufs laesst die Stufe ruhen.
     */
    BERUFSSTUFE("berufsstufe", Richtung.AUSGABE),

    /**
     * Kauf eines Spezialwerkzeugs beim Werkzeugschmied [08.12.2026, E3, J5a] - eines je Art
     * und Spieler, an ihn gebunden. Keine Erstattung.
     */
    WERKZEUG_KAUF("werkzeug_kauf", Richtung.AUSGABE),

    /**
     * Ersatz eines Spezialwerkzeugs [08.12.2026, E3, J5a] - ein Teil des Kaufpreises; das
     * alte Stueck erlischt. Die Reparatur bucht SCHMIED_REPARATUR.
     */
    WERKZEUG_ERSATZ("werkzeug_ersatz", Richtung.AUSGABE),

    /**
     * Ein Wappen eintragen, aendern oder als Banner holen [08.12.2026, E6] - Kosmetik,
     * darum Goldmark. Das Bild wird VOR dem Geld gelegt und bei "zu wenig" zurueckgenommen;
     * eine Erstattung gibt es nicht.
     */
    WAPPEN("wappen", Richtung.AUSGABE),

    /**
     * Die Belohnung eines Auftrags geht beim Einstellen in die Treuhand [09.12.2026, A8, E8].
     * Gegenzeile auf dem Treuhandkonto: {@link #TREUHAND_EINGANG}.
     */
    AUFTRAG_HINTERLEGT("auftrag_hinterlegt", Richtung.AUSGABE),

    /** Der Lieferer bekommt seinen Teil der Belohnung aus der Treuhand [A8, E8]. */
    AUFTRAG_BELOHNUNG("auftrag_belohnung", Richtung.EINNAHME),

    /** Der offene Rest geht an den Geber zurueck - Zurueckziehen oder Ablauf [A8, E8]. */
    AUFTRAG_ERSTATTET("auftrag_erstattet", Richtung.EINNAHME),

    /** Die Gebuehr des Bundes beim Einstellen - keine Erstattung [A8, E8]. */
    AUFTRAG_GEBUEHR("auftrag_gebuehr", Richtung.AUSGABE),

    /** Geld kommt auf dem Treuhandkonto an - nie auf einem Spielerkonto [A8]. */
    TREUHAND_EINGANG("treuhand_eingang", Richtung.EINNAHME),

    /** Geld verlaesst das Treuhandkonto - an Lieferer oder Geber [A8]. */
    TREUHAND_AUSGANG("treuhand_ausgang", Richtung.AUSGABE),

    /** Ein Buendnis zwischen Freistaedten gegruendet [11.12.2026, A39] - eine Senke. */
    BUENDNIS_GRUENDUNG("buendnis_gruendung", Richtung.AUSGABE),

    /** Ein neuer Name fuer ein Buendnis [A39] - eine Senke. */
    BUENDNIS_UMBENENNUNG("buendnis_umbenennung", Richtung.AUSGABE),

    // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
    /**
     * Hausmiete [08.12.2026, D1] - die Wochenmiete eines Miethauses, auch die Nachzahlung
     * einer Hausschuld.
     */
    HAUS_MIETE("haus_miete", Richtung.AUSGABE),

    /** Die Kaution beim Mieten eines Hauses [08.12.2026, D1]. */
    HAUS_KAUTION("haus_kaution", Richtung.AUSGABE),

    /** Die Kaution kommt zurueck - nach der Kuendigung oder als Ueberschuss der Raeumung. */
    HAUS_KAUTION_ZURUECK("haus_kaution_zurueck", Richtung.EINNAHME),

    /**
     * Die Gebuehr der Trauung [11.12.2026, B39] - eine Senke, je nach heirat.trauung.zahlt
     * von einem oder beiden Partnern. Die Steuerschuld sperrt sie.
     */
    TRAUUNG("trauung", Richtung.AUSGABE),

    /** Die Gebuehr der Scheidung [B39] - zahlt, wer sie vollzieht; keine Steuersperre. */
    SCHEIDUNG("scheidung", Richtung.AUSGABE),
    // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
    /** Ein Pferd beim Stallmeister gekauft [08.12.2026, Teil 7 D5, C3]. */
    PFERD_KAUF("pferd_kauf", Richtung.AUSGABE),

    /** Eine Stufe Tempo, Sprung oder Leben fuer das eigene Pferd [C3]. */
    PFERD_STUFE("pferd_stufe", Richtung.AUSGABE),

    /** Eine (virtuelle) Ruestung fuer das eigene Pferd [C3]. */
    PFERD_RUESTUNG("pferd_ruestung", Richtung.AUSGABE),

    /** Ein neuer Name fuer das eigene Pferd - der erste ist frei [C3]. */
    PFERD_NAME("pferd_name", Richtung.AUSGABE),

    /**
     * Das eigene Pferd herbeigerufen [09.12.2026, C8] - gebucht erst, wenn es erschienen ist
     * und der Besitzer im Sattel sitzt. Die Steuerschuld sperrt es nicht (wie Reisekosten).
     */
    PFERD_RUFEN("pferd_rufen", Richtung.AUSGABE),

    /**
     * Der Tierarzt im Gestuet [09.12.2026, C9] - ein verletztes Pferd wird wieder gesund.
     * Die Steuerschuld sperrt ihn nicht: Die Behandlung kauft nichts Neues.
     */
    PFERD_TIERARZT("pferd_tierarzt", Richtung.AUSGABE),

    /**
     * Ein Spieler zahlt privat in die Buendniskasse [11.12.2026, C40]. Die Gegenzeile auf dem
     * Buendniskonto ist {@link #BUENDNISKASSE_EINGANG}.
     */
    BUENDNIS_SPENDE("buendnis_spende", Richtung.AUSGABE),

    /** Eine Stadtkasse zahlt in die Buendniskasse [C40] - nur der Stadtbesitzer. */
    STADTKASSE_AN_BUENDNIS("stadtkasse_an_buendnis", Richtung.AUSGABE),

    /**
     * Geld kommt auf dem Buendniskonto an - nie auf einem Spielerkonto [C40]. Gruppe TREUHAND:
     * ein Konto, das keinem Spieler gehoert, steht nie im Bericht.
     */
    BUENDNISKASSE_EINGANG("buendniskasse_eingang", Richtung.EINNAHME),

    /** Geld verlaesst das Buendniskonto - immer in eine Stadtkasse [C40]. */
    BUENDNISKASSE_AUSGANG("buendniskasse_ausgang", Richtung.AUSGABE),

    /** Geld aus der Buendniskasse in einer Stadtkasse - Auszahlung oder Aufloesung [C40]. */
    STADTKASSE_VON_BUENDNIS("stadtkasse_von_buendnis", Richtung.EINNAHME),
    // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
    /**
     * Eine Gedenktafel gestiftet [09.12.2026, D2, D11] - Vorkasse beim Antrag. Eine reine
     * Senke wie die Spende; die Steuerschuld sperrt sie (Bundkauf).
     */
    GEDENKEN("gedenken", Richtung.AUSGABE),

    /** Der Preis einer Gedenktafel zurueck - Ablehnung oder Entfernung nach Einstellung. */
    GEDENKEN_ERSTATTET("gedenken_erstattet", Richtung.EINNAHME),
    // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
    /**
     * Ein Stadtfest gebucht [09.12.2026, E17, J3] - aus der STADTKASSE; die Steuerschuld der
     * Stadt sperrt es wie das Abheben.
     */
    STADTKASSE_FEST("stadtkasse_fest", Richtung.AUSGABE),

    /** Ein Teil des Festpreises zurueck in die Stadtkasse - rechtzeitige Absage [E17]. */
    STADTKASSE_FEST_ZURUECK("stadtkasse_fest_zurueck", Richtung.EINNAHME),
    // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
    /** Die Einstellgebuehr einer Auktion [12.12.2026, H44] - eine Senke. */
    AUKTION_EINSTELLGEBUEHR("auktion_einstellgebuehr", Richtung.AUSGABE),

    /** Ein Gebot (oder ein Sofortkauf) - die Mark geht in die Treuhand [H44]. */
    AUKTION_GEBOT("auktion_gebot", Richtung.AUSGABE),

    /** Ueberboten: das Gebot aus der Treuhand zurueck, genau einmal [H44]. */
    AUKTION_UEBERBOTEN("auktion_ueberboten", Richtung.EINNAHME),

    /** Der Erloes einer Auktion an den Einsteller [H44]. */
    AUKTION_ERLOES("auktion_erloes", Richtung.EINNAHME),

    /** Die Marktgebuehr auf den Erloes - zahlt der Einsteller, eigene Zeile [H44]. */
    AUKTION_GEBUEHR("auktion_gebuehr", Richtung.AUSGABE),
    // BAHN-H44: neue Eintraege direkt UEBER dieser Zeile
    /**
     * Ein Anteil am festen Topf eines besiegten Minibosses [12.12.2026, Q45] - neues Geld,
     * nach Beitrag geteilt; die Summe je Sieg ist genau der Topf (Gegnertopf).
     */
    GEGNER_BEUTE("gegner_beute", Richtung.EINNAHME),

    /** Ein Lockmittel beim Haendler gekauft [Q45] - Senke, Preis wie der Topf. */
    GEGNER_LOCKMITTEL("gegner_lockmittel", Richtung.AUSGABE),

    /** Der Lockmittelpreis zurueck: der Server endete mitten im Kampf [Q45]. */
    GEGNER_ERSTATTET("gegner_erstattet", Richtung.EINNAHME),
    // BAHN-Q45: neue Eintraege direkt UEBER dieser Zeile
    /**
     * Eine Hochwald-Sicherung gekauft [13.12.2026, V45] - Plan 8.2, einmalig, eine Senke.
     * Aufgeben erstattet nichts, darum gibt es keinen Gegengrund.
     */
    HOCHWALD_SICHERUNG("hochwald_sicherung", Richtung.AUSGABE),
    // BAHN-V45: neue Eintraege direkt UEBER dieser Zeile
    /**
     * Der Wochenbeste der Rangliste Bezwinger [13.12.2026, B48] - neues Geld, einmal je
     * Woche (Riegel gegner_wochenpreis), hoechstens titel.wochenbester.mark der gegner.yml.
     */
    GEGNER_WOCHENBESTER("gegner_wochenbester", Richtung.EINNAHME),
    // BAHN-B48: neue Eintraege direkt UEBER dieser Zeile
    ;

    /** Ob Geld zum Spieler hin oder von ihm weg fliesst. */
    public enum Richtung {
        EINNAHME,
        AUSGABE
    }

    /**
     * In WELCHEM Buch dieser Grund steht - die Frage, die Teil F aufgeworfen hat.
     *
     * <p>Bis zum 19.11.2026 gab es nur ein Buch, und die Frage stellte sich nicht. Seit
     * der Goldmark gibt es zwei ({@code buchungen} und {@code goldbuchungen}), und ein
     * Grund, der im falschen landet, ist der schlimmste Fehler dieser Bauphase: Die Zeile
     * steht da, sie ist richtig gerichtet, die Summe des Kontos stimmt - und sie erzaehlt
     * von einer Waehrung, die dieses Konto nicht fuehrt. Niemand sieht es, bis jemand eine
     * Summe nachrechnet.
     *
     * <p><b>{@link #JEDES} ist der gemessene Fund dieses Teils</b> [19.11.2026]: Die
     * Aufzaehlung hiess zuerst {@code Waehrung} mit zwei Werten, und die erste Probe
     * gegen den Inhalt des Goldbuchs war rot - dort stand eine {@link #EROEFFNUNG}, und
     * die war als Markgrund eingetragen. Sie kommt nicht von einem Aufrufer, sondern von
     * der Kasse SELBST: Jede Umsetzung legt ein Konto mit einer Eroeffnungsbuchung an, in
     * welchem Buch sie auch fuehrt. Ein solcher Grund ist keine Waehrungsentscheidung,
     * und ihn einer Waehrung zuzuschlagen machte die Zusage "jede Zeile dieses Buches
     * traegt einen Grund dieses Buches" unhaltbar - also gibt es den dritten Wert.
     */
    public enum Buch {

        /** Nur im Markbuch - die Waehrung des Alltags. */
        MARK,

        /** Nur im Goldbuch (Plan 8.1). */
        GOLDMARK,

        /**
         * In jedem Buch - was eine Kasse von sich aus schreibt.
         *
         * <p>Sparsam zu vergeben: Jeder Grund hier ist einer, den der Riegel nicht mehr
         * prueft. Er ist richtig fuer das, was die Kasse selbst tut, und falsch fuer
         * alles, was ein Aufrufer bucht.
         */
        JEDES
    }

    private final String schluessel;
    private final Richtung richtung;

    Buchungsgrund(String schluessel, Richtung richtung) {
        this.schluessel = schluessel;
        this.richtung = richtung;
    }

    /** Wie der Grund in der Datenbank steht. */
    public String schluessel() {
        return schluessel;
    }

    /**
     * In welchem Buch dieser Grund steht.
     *
     * <p><b>Ein Schalter ohne {@code default} und mit allen Gruenden einzeln</b>, und das
     * ist der ganze Zweck: Ein Schalterausdruck ueber eine Aufzaehlung muss vollstaendig
     * sein, sonst uebersetzt er nicht. Wer einen neuen Grund eintraegt, wird vom
     * Uebersetzer gefragt, in welches Buch er gehoert - und bekommt keine stille Vorgabe,
     * die ihn in das Markbuch legt. Eine Liste der Goldmarkgruende daneben waere genau
     * diese stille Vorgabe gewesen: Wer sie zu ergaenzen vergisst, merkt es nie.
     */
    public Buch buch() {
        return switch (this) {
            case WECHSEL_GOLDMARK_HER, WECHSEL_GOLDMARK_WEG, WECHSEL_GOLDMARK_ZURUECK,
                     MUENZHAUS_KAUF, MUENZHAUS_ERSTATTET, LOTTERIE_GOLDGEWINN,
                     BETREIBER_GOLDGUTSCHRIFT,
                     BETREIBER_GOLDABZUG, GOLDKAUF,
                     GUTSCHEIN_EINGELOEST -> Buch.GOLDMARK;
            case EROEFFNUNG -> Buch.JEDES;
            case BESTAND, PARZELLE_GEKAUFT, PARZELLE_ERSTATTET,
                     FREISTADT_GEGRUENDET, FREISTADT_ERSTATTET, GRUNDSTUECK_GEKAUFT,
                     GRUNDSTUECK_VERKAUFT, GRUNDSTUECK_GEBUEHR, GRUNDSTUECK_ERSTATTET,
                     ZUSAMMENLEGUNG, ZUSAMMENLEGUNG_ERSTATTET, BERUF_VERLASSEN,
                     BERUF_ERSTATTET, BERUF_VERDIENST, BUNDESMARKT_VERKAUF, TAGESBONUS,
                     LADEN_LIZENZ, LADEN_KAUTION, LADEN_KAUTION_ZURUECK, LADEN_MIETE,
                     SHOP_GEKAUFT, SHOP_VERKAUFT, SHOP_GEBUEHR, SHOP_ERSTATTET,
                     BUNDSHOP_GEKAUFT, BUNDSHOP_ERSTATTET,
                     LADEN_ERSTATTET, STADTKASSE_GEBUEHR, STADTKASSE_ABGEHOBEN,
                     STADTKASSE_AUSGEZAHLT, STADTKASSE_ZURUECK, FREISTADT_AUFGEGEBEN,
                     FREISTADT_LADENGEBUEHR, STADTKASSE_LADENGEBUEHR, WERDER_GEKAUFT,
                     WERDER_ERSTATTET, WOLKE_GENOMMEN, WOLKE_ERSTATTET, WOLKE_AUFGABE,
                     WOLKE_BIOM, WOLKE_BIOM_ERSTATTET, WECHSEL_MARK_WEG, WECHSEL_MARK_HER,
                     WECHSEL_MARK_ZURUECK, BETREIBER_GUTSCHRIFT, BETREIBER_ABZUG,
                     LOS_GEZOGEN, LOS_ERSTATTET, LOTTERIE_GEWINN,
                     WETTBEWERB_START, WETTBEWERB_PREIS, TERMIN_PREIS, FUNDSTUECK,
                     RENNEN_BELOHNUNG, JAGD_BELOHNUNG, RENNEN_START, RENNEN_PREIS,
                     RENNEN_ERSTATTET, RENNEN_WERTUNG, RENNEN_WERTUNG_ERSTATTET,
                     WETTBEWERB_ERSTATTET, STADTRECHT, HANDEL_GEZAHLT, HANDEL_ERHALTEN,
                     HANDEL_GEBUEHR, HANDEL_ERSTATTET, HANDEL_ZURUECK,
                     GRUNDSTEUER, STADTKASSE_GRUNDSTEUER, REISEKOSTEN,
                     REISEKOSTEN_ERSTATTET, HEIMATPLATZ, WARPPLATZ,
                     FREISTADT_AUSBAU, SPENDE, SPENDE_ERSTATTET, SCHMIED_REPARATUR,
                     SCHMIED_ZAEHLER, SCHMIED_MUSTER, SCHMIED_ZIER,
                     SCHMIED_GRAVUR, BANKFACH_MIETE, WERBUNG, UMBENENNUNG,
                     BERUFSSTUFE, WERKZEUG_KAUF, WERKZEUG_ERSATZ -> Buch.MARK;
            // je Bahn EIGENE case-Zeilen, nie an eine bestehende Liste anhaengen
            case WAPPEN -> Buch.GOLDMARK;
            case AUFTRAG_HINTERLEGT, AUFTRAG_BELOHNUNG, AUFTRAG_ERSTATTET, AUFTRAG_GEBUEHR,
                     TREUHAND_EINGANG, TREUHAND_AUSGANG -> Buch.MARK;
            case BUENDNIS_GRUENDUNG, BUENDNIS_UMBENENNUNG -> Buch.MARK;
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            case HAUS_MIETE, HAUS_KAUTION, HAUS_KAUTION_ZURUECK -> Buch.MARK;
            case TRAUUNG, SCHEIDUNG -> Buch.MARK;
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            case PFERD_KAUF, PFERD_STUFE, PFERD_RUESTUNG, PFERD_NAME -> Buch.MARK;
            case PFERD_RUFEN -> Buch.MARK;
            case PFERD_TIERARZT -> Buch.MARK;
            case BUENDNIS_SPENDE, STADTKASSE_AN_BUENDNIS, BUENDNISKASSE_EINGANG,
                     BUENDNISKASSE_AUSGANG, STADTKASSE_VON_BUENDNIS -> Buch.MARK;
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            case GEDENKEN, GEDENKEN_ERSTATTET -> Buch.MARK;
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            case STADTKASSE_FEST, STADTKASSE_FEST_ZURUECK -> Buch.MARK;
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            case AUKTION_EINSTELLGEBUEHR, AUKTION_GEBOT, AUKTION_UEBERBOTEN, AUKTION_ERLOES,
                     AUKTION_GEBUEHR -> Buch.MARK;
            // BAHN-H44: neue Eintraege direkt UEBER dieser Zeile
            case GEGNER_BEUTE, GEGNER_LOCKMITTEL, GEGNER_ERSTATTET -> Buch.MARK;
            // BAHN-Q45: neue Eintraege direkt UEBER dieser Zeile
            case HOCHWALD_SICHERUNG -> Buch.MARK;
            // BAHN-V45: neue Eintraege direkt UEBER dieser Zeile
            case GEGNER_WOCHENBESTER -> Buch.MARK;
            // BAHN-B48: neue Eintraege direkt UEBER dieser Zeile
        };
    }

    /**
     * Wozu der Wirtschaftsbericht diesen Grund zaehlt - siehe {@link Wirtschaftsgruppe}. Ohne
     * {@code default}, aus demselben Grund wie {@link #buch()}.
     */
    public Wirtschaftsgruppe gruppe() {
        return switch (this) {
            case BERUF_VERLASSEN, BERUF_ERSTATTET, BERUF_VERDIENST,
                 BERUFSSTUFE -> Wirtschaftsgruppe.ARBEIT;
            case TAGESBONUS, FUNDSTUECK, RENNEN_BELOHNUNG,
                     JAGD_BELOHNUNG -> Wirtschaftsgruppe.BONUS;
            case BUNDESMARKT_VERKAUF -> Wirtschaftsgruppe.BUNDESMARKT;
            case BUNDSHOP_GEKAUFT, BUNDSHOP_ERSTATTET, SHOP_GEBUEHR,
                     HANDEL_GEBUEHR, REISEKOSTEN,
                     REISEKOSTEN_ERSTATTET, HEIMATPLATZ, WARPPLATZ, SCHMIED_REPARATUR,
                     SCHMIED_ZAEHLER, SCHMIED_MUSTER,
                     SCHMIED_ZIER, SCHMIED_GRAVUR, UMBENENNUNG, WERKZEUG_KAUF,
                     WERKZEUG_ERSATZ -> Wirtschaftsgruppe.HANDEL;
            case SPENDE, SPENDE_ERSTATTET -> Wirtschaftsgruppe.SPENDEN;
            case SHOP_GEKAUFT, SHOP_VERKAUFT, SHOP_ERSTATTET, HANDEL_GEZAHLT, HANDEL_ERHALTEN,
                     HANDEL_ERSTATTET, HANDEL_ZURUECK, GRUNDSTUECK_GEKAUFT,
                     GRUNDSTUECK_VERKAUFT, GRUNDSTUECK_ERSTATTET, GRUNDSTUECK_GEBUEHR,
                     FREISTADT_LADENGEBUEHR, STADTKASSE_AUSGEZAHLT -> Wirtschaftsgruppe.UMLAUF;
            case PARZELLE_GEKAUFT, PARZELLE_ERSTATTET, ZUSAMMENLEGUNG,
                     ZUSAMMENLEGUNG_ERSTATTET, FREISTADT_GEGRUENDET, FREISTADT_ERSTATTET,
                     FREISTADT_AUFGEGEBEN, WERDER_GEKAUFT, WERDER_ERSTATTET, WOLKE_GENOMMEN,
                     WOLKE_ERSTATTET, WOLKE_AUFGABE, WOLKE_BIOM,
                     WOLKE_BIOM_ERSTATTET, GRUNDSTEUER -> Wirtschaftsgruppe.BODEN;
            case LADEN_KAUTION, LADEN_KAUTION_ZURUECK,
                     LADEN_ERSTATTET -> Wirtschaftsgruppe.KAUTION;
            case LADEN_LIZENZ, LADEN_MIETE, BANKFACH_MIETE,
                     WERBUNG -> Wirtschaftsgruppe.LAEDEN;
            case LOS_GEZOGEN, LOS_ERSTATTET, LOTTERIE_GEWINN -> Wirtschaftsgruppe.LOTTERIE;
            case WETTBEWERB_START, WETTBEWERB_PREIS, WETTBEWERB_ERSTATTET, RENNEN_START,
                     RENNEN_PREIS, RENNEN_ERSTATTET, RENNEN_WERTUNG,
                     RENNEN_WERTUNG_ERSTATTET -> Wirtschaftsgruppe.WETTBEWERB;
            case TERMIN_PREIS -> Wirtschaftsgruppe.TERMINE;
            case WECHSEL_MARK_WEG, WECHSEL_MARK_HER,
                     WECHSEL_MARK_ZURUECK -> Wirtschaftsgruppe.WECHSEL;
            case BETREIBER_GUTSCHRIFT, BETREIBER_ABZUG -> Wirtschaftsgruppe.BUND;
            case EROEFFNUNG, BESTAND -> Wirtschaftsgruppe.ANFANG;
            case STADTKASSE_GEBUEHR, STADTKASSE_LADENGEBUEHR, STADTKASSE_ZURUECK,
                     STADTKASSE_ABGEHOBEN, STADTRECHT,
                     STADTKASSE_GRUNDSTEUER, FREISTADT_AUSBAU,
                     STADTKASSE_FEST, STADTKASSE_FEST_ZURUECK,
                     STADTKASSE_AN_BUENDNIS, STADTKASSE_VON_BUENDNIS
                    -> Wirtschaftsgruppe.STADTKASSEN;
            case WECHSEL_GOLDMARK_HER, WECHSEL_GOLDMARK_WEG, WECHSEL_GOLDMARK_ZURUECK,
                     MUENZHAUS_KAUF, MUENZHAUS_ERSTATTET, LOTTERIE_GOLDGEWINN,
                     BETREIBER_GOLDGUTSCHRIFT, BETREIBER_GOLDABZUG, GOLDKAUF,
                     GUTSCHEIN_EINGELOEST -> Wirtschaftsgruppe.GOLDMARK;
            // je Bahn EIGENE case-Zeilen, nie an eine bestehende Liste anhaengen
            case WAPPEN -> Wirtschaftsgruppe.GOLDMARK;
            case AUFTRAG_HINTERLEGT, AUFTRAG_BELOHNUNG,
                     AUFTRAG_ERSTATTET -> Wirtschaftsgruppe.UMLAUF;
            case AUFTRAG_GEBUEHR -> Wirtschaftsgruppe.HANDEL;
            case TREUHAND_EINGANG, TREUHAND_AUSGANG -> Wirtschaftsgruppe.TREUHAND;
            case BUENDNIS_GRUENDUNG, BUENDNIS_UMBENENNUNG -> Wirtschaftsgruppe.HANDEL;
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            case HAUS_MIETE -> Wirtschaftsgruppe.LAEDEN;
            case HAUS_KAUTION, HAUS_KAUTION_ZURUECK -> Wirtschaftsgruppe.KAUTION;
            case TRAUUNG, SCHEIDUNG -> Wirtschaftsgruppe.HANDEL;
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            case PFERD_KAUF, PFERD_STUFE, PFERD_RUESTUNG, PFERD_NAME -> Wirtschaftsgruppe.HANDEL;
            case PFERD_RUFEN -> Wirtschaftsgruppe.HANDEL;
            case PFERD_TIERARZT -> Wirtschaftsgruppe.HANDEL;
            case BUENDNIS_SPENDE -> Wirtschaftsgruppe.UMLAUF;
            // Das Buendniskonto gehoert keinem Spieler - wie das Treuhandkonto nie im Bericht.
            case BUENDNISKASSE_EINGANG, BUENDNISKASSE_AUSGANG -> Wirtschaftsgruppe.TREUHAND;
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            case GEDENKEN, GEDENKEN_ERSTATTET -> Wirtschaftsgruppe.SPENDEN;
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // [Merge 17] STADTKASSEN bleibt EINE case-Zeile (die Manager-Probe liest genau eine).
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            case AUKTION_GEBOT, AUKTION_UEBERBOTEN, AUKTION_ERLOES -> Wirtschaftsgruppe.UMLAUF;
            case AUKTION_EINSTELLGEBUEHR, AUKTION_GEBUEHR -> Wirtschaftsgruppe.HANDEL;
            // BAHN-H44: neue Eintraege direkt UEBER dieser Zeile
            case GEGNER_BEUTE -> Wirtschaftsgruppe.BONUS;
            case GEGNER_LOCKMITTEL, GEGNER_ERSTATTET -> Wirtschaftsgruppe.HANDEL;
            // BAHN-Q45: neue Eintraege direkt UEBER dieser Zeile
            case HOCHWALD_SICHERUNG -> Wirtschaftsgruppe.BODEN;
            // BAHN-V45: neue Eintraege direkt UEBER dieser Zeile
            case GEGNER_WOCHENBESTER -> Wirtschaftsgruppe.BONUS;
            // BAHN-B48: neue Eintraege direkt UEBER dieser Zeile
        };
    }

    /**
     * Ob dieser Grund in dieses Buch gehoert.
     *
     * <p>Die Frage, die die zwei Riegel stellen - und sie steht HIER und nicht zweimal
     * dort: {@link Buch#JEDES} passt in beide, und ein Vergleich mit {@code !=} an zwei
     * Stellen haette diesen dritten Wert zweimal uebersehen. Genau das war der Fehler, mit
     * dem dieser Teil anfing.
     */
    public boolean gehoertIn(Buch welches) {
        if (welches == null || welches == Buch.JEDES) {
            throw new IllegalArgumentException("Gefragt wird nach einem bestimmten Buch,"
                    + " nicht nach " + welches);
        }
        return buch() == welches || buch() == Buch.JEDES;
    }

    public Richtung richtung() {
        return richtung;
    }

    /** Ob Geld vom Spieler weg fliesst. */
    public boolean istAusgabe() {
        return richtung == Richtung.AUSGABE;
    }

    /**
     * Der Grund zu einem Schluessel aus der Datenbank.
     *
     * <p>Wirft bei einem unbekannten Schluessel, statt etwas zu raten. Eine Zeile, deren
     * Grund niemand kennt, kommt aus einer neueren Fassung des Plugins - und dann ist das
     * Buch nicht lesbar, sondern falsch lesbar, und das ist schlimmer.
     */
    public static Buchungsgrund ausSchluessel(String text) {
        if (text != null) {
            String klein = text.trim().toLowerCase(Locale.ROOT);
            for (Buchungsgrund grund : values()) {
                if (grund.schluessel.equals(klein)) {
                    return grund;
                }
            }
        }
        throw new IllegalArgumentException("Unbekannter Buchungsgrund: " + text);
    }
}
