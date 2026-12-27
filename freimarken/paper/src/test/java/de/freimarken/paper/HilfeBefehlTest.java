package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /hilfe} GETIPPT - und die Liste fuer jede Rechtelage.
 *
 * <p>Dieselbe Bauart wie {@link RangBefehlTest}: Der Baum wird gebaut und der Befehl
 * getippt. Die LISTE selbst wird zusaetzlich unmittelbar gebaut, und zwar fuer drei
 * Rechtelagen - das geht nur so, weil {@code HilfeBefehle.zeilen} eine Rechtefrage
 * hereinbekommt und keinen Spieler.
 *
 * <p><b>Geprueft wird die GANZE Antwort und nicht ein contains:</b> Eine Zeile zu wenig
 * ist ein Befehl, von dem ein Neuling nie erfaehrt; eine Zeile zu viel ist ein Befehl,
 * den er tippt und nicht darf. Beides sieht ein contains nicht.
 */
@DisplayName("/hilfe getippt")
class HilfeBefehlTest {

    private static final UUID DORA = Spielerprobe.kennungAus(213);

    /** Die ganze Liste - jeder Befehl, jede Gruppe. */
    private static final List<String> ALLES = List.of(
                "&#c6a15bAlle Befehle des Freimarkenbundes",
                        "&#edf1f3Grund und Bauen",
                        "&#e3c57e/parzelle&#6e7a82 - &#a5b4bfParzellen nehmen, ansehen und "
                                + "verwalten",
                        // 08.12.2026, B2: /haus fuer jeden, beim Grund.
                        "&#e3c57e/haus&#6e7a82 - &#a5b4bfHaeuser in Altfurt mieten, Miete "
                                + "zahlen, Gaeste einladen, kuendigen",
                        // 11.12.2026, B39: /heirat fuer jeden, nach /haus.
                        "&#e3c57e/heirat&#6e7a82 - &#a5b4bfHeiraten: Antrag machen, annehmen, "
                                + "beim Pfarrer oder mit /heirat trauung trauen lassen, Scheidung, "
                                + "gemeinsames Zuhause",
                        "&#e3c57e/laden&#6e7a82 - &#a5b4bfDie Markthalle und ihre "
                                + "Ladeneinheiten",
                        "&#edf1f3Geld und Handel",
                        "&#e3c57e/mark&#6e7a82 - &#a5b4bfDein Guthaben in Mark",
                        "&#e3c57e/handel&#6e7a82 - &#a5b4bfMit einem anderen Spieler direkt "
                                + "tauschen - Gegenstaende und Mark",
                        "&#e3c57e/markt&#6e7a82 - &#a5b4bfWas der Bundesmarkt ankauft - "
                                + "verkauft wird an seinen Schildern",
                        "&#e3c57e/shop&#6e7a82 - &#a5b4bfDeine Kistenshops auflisten, freigeben und die "
                                + "Shopmeldung waehlen - gesammelt, sofort oder aus",
                        // 13.12.2026, Q45 G3: /lockmittel fuer jeden (freimarken.lockmittel).
                        "&#e3c57e/lockmittel&#6e7a82 - &#a5b4bfLockmittel fuer Minibosse - "
                                + "Preisliste und Kauf, wie beim Lockmittel-Haendler",
                        // [R49b G49b] /ueberfall fuer jeden (freimarken.ueberfall).
                        "&#e3c57e/ueberfall&#6e7a82 - &#a5b4bfUeberfaelle - wo sie erlaubt sind, "
                                + "wie die Regeln stehen und dein Dorfretter-Stand",
                        // 07.12.2026: /steuer - am eigenen Recht (default true).
                        "&#e3c57e/steuer&#6e7a82 - &#a5b4bfDeine Grundsteuer je Art, deine "
                                + "Schuld und die deiner Staedte - und begleichen",
                        "&#edf1f3Rang und Beruf",
                        "&#e3c57e/rang&#6e7a82 - &#a5b4bfDein Rang, die naechste Stufe und die "
                                + "ganze Leiter",
                        "&#e3c57e/beruf&#6e7a82 - &#a5b4bfDeinen Beruf waehlen, ansehen und "
                                + "aufgeben",
                        // 12.12.2026, P44: /fertigkeiten mit dem Recht von /beruf.
                        "&#e3c57e/fertigkeiten&#6e7a82 - &#a5b4bfDeine Fertigkeiten - Stufe, "
                                + "Erfahrung und Faehigkeiten je Beruf",
                        // 05.12.2026: /rundgang haengt an freimarken.rundgang (default
                        // true) und nicht an JEDER - wie /rang.
                        "&#e3c57e/rundgang&#6e7a82 - &#a5b4bfDein Rundgang durch Altfurt - "
                                + "Stand, Spur aus und an, von vorn",
                        // 10.12.2026, A31: /vorrat fuer jeden (freimarken.vorrat.nutzen).
                        "&#e3c57e/vorrat&#6e7a82 - &#a5b4bfDein Vorrat an Feuerwerk und "
                                + "anderer Verbrauchsware - kaufen im Muenzhaus, zuenden,"
                                + " ausrufen",
                        // 12.12.2026, H44b: /auktion fuer jeden (freimarken.auktion.nutzen).
                        "&#e3c57e/auktion&#6e7a82 - &#a5b4bfAuktionen ansehen, einstellen, "
                                + "bieten und zurueckziehen - beim Auktionator oder hier",
                        // 09.12.2026, C12: /mitglied fuer jeden (freimarken.mitglied).
                        "&#e3c57e/mitglied&#6e7a82 - &#a5b4bfDeine Mitgliedschaft - Stand, "
                                + "Abzeichen an/aus, Stiftertafel an/aus",
                        // 06.12.2026: /weg - die Spur zu einem Portal oder Ort, am eigenen
                        // Recht (default true).
                        "&#e3c57e/weg&#6e7a82 - &#a5b4bfDie Spur zu einem Portal oder Ort in "
                                + "Altfurt - Liste, Ziel, aus",
                        "&#edf1f3Reisen und Treffen",
                        "&#e3c57e/warp&#6e7a82 - &#a5b4bfReisen zwischen den Welten des "
                                + "Freimarkenbunds",
                        // 07.12.2026: /zuhause am eigenen Recht (default true).
                        "&#e3c57e/zuhause&#6e7a82 - &#a5b4bfHeimatpunkte setzen, kaufen und "
                                + "anreisen",
                        "&#e3c57e/zurueck&#6e7a82 - &#a5b4bfZurueck zum letzten Ort - nach Tod, "
                                + "Reise oder Teleport",
                        "&#e3c57e/tpa&#6e7a82 - &#a5b4bfFrage einen Spieler, ob du zu ihm "
                                + "kommen darfst",
                        "&#e3c57e/tpahere&#6e7a82 - &#a5b4bfLade einen Spieler ein, zu dir zu "
                                + "kommen",
                        "&#e3c57e/tpaccept&#6e7a82 - &#a5b4bfEine Teleportanfrage annehmen",
                        // 09.12.2026, C8: /pferd fuer jeden (freimarken.pferd), beim Reisen.
                        "&#e3c57e/pferd&#6e7a82 - &#a5b4bfDein Pferd rufen und heimschicken",
                        "&#e3c57e/tpdeny&#6e7a82 - &#a5b4bfTeleportanfragen ablehnen",
                        "&#edf1f3Eigene Welten",
                        "&#e3c57e/freistadt&#6e7a82 - &#a5b4bfDie Freistaedte - Liste, "
                                + "gruenden, Grundstuecke, Stadtbuerger, Regeln, Kasse, Ausbau, Gebuehr",
                        "&#e3c57e/werder&#6e7a82 - &#a5b4bfMeerinseln auf Hafenwerder ansehen "
                                + "und eine nehmen",
                        // 11.12.2026, A39: /buendnis fuer jeden (freimarken.buendnis).
                        "&#e3c57e/buendnis&#6e7a82 - &#a5b4bfBuendnisse zwischen Freistaedten - "
                                + "gruenden, einladen, Buendnis-Chat",
                        // 13.12.2026, V45: /hochwald fuer jeden (freimarken.hochwald).
                        "&#e3c57e/hochwald&#6e7a82 - &#a5b4bfIm Hochwald ein Feld sichern - "
                                + "nur du baust und oeffnest darin",
                        "&#e3c57e/wolke&#6e7a82 - &#a5b4bfdie eigenen Wolkeninseln, eine "
                                + "nehmen, heimreisen",
                        "&#edf1f3Kleine Spiele in Altfurt",
                        "&#e3c57e/lotterie&#6e7a82 - &#a5b4bfEin Los ziehen - das erste am Tag ist gratis",
                        "&#e3c57e/wettbewerb&#6e7a82 - &#a5b4bfDer Angelwettbewerb - Stand, Rangliste, anmelden",
                        "&#e3c57e/termine&#6e7a82 - &#a5b4bfWas der Server plant - ansehen und anmelden",
                        // 05.12.2026: /funde haengt an freimarken.funde (default true)
                        // und nicht an JEDER - wie /rang.
                        "&#e3c57e/funde&#6e7a82 - &#a5b4bfDeine Fundstuecke in Altfurt - wie viele du schon hast",
                        // 05.12.2026: /rennen haengt an freimarken.rennen (default true).
                        "&#e3c57e/rennen&#6e7a82 - &#a5b4bfBootsrennen, Jump and Run, Pferderennen, Ringflug, Schiessstand und Labyrinth - starten, stoppen, nochmal, zurueck, Bestzeiten, anmelden",
                        // 06.12.2026: /jagd haengt an freimarken.jagd (default true).
                        "&#e3c57e/jagd&#6e7a82 - &#a5b4bfDie Schnitzeljagd in Altfurt - Stempelpass, Raetsel, Tipp",
                        "&#edf1f3Der Bund",
                        "&#e3c57e/menu&#6e7a82 - &#a5b4bfDas Hauptmenue - jeder Befehl mit "
                                + "einem Klick",
                        // 10.12.2026, F32: /hilfe ist das Mini-Wiki, /wiki daneben.
                        "&#e3c57e/hilfe&#6e7a82 - &#a5b4bfDas Mini-Wiki mit den Themen - "
                                + "/hilfe befehle zeigt alle Befehle",
                        "&#e3c57e/wiki&#6e7a82 - &#a5b4bfDer Link auf das Spieler-Wiki - mit "
                                + "einem Thema auf genau dessen Seite",
                        // 19.12.2026, R56 J56: /frage fuer jeden (freimarken.frage).
                        "&#e3c57e/frage&#6e7a82 - &#a5b4bfDie Auskunft fragen - eine KI "
                                + "antwortet zu Regeln, Befehlen, Orten und Wirtschaft",
                        "&#e3c57e/regeln&#6e7a82 - &#a5b4bfWas auf diesem Server gilt - mit /regeln chat im Chat",
                        "&#e3c57e/freimarken&#6e7a82 - &#a5b4bfStand, Preise und Welt des "
                                + "Freimarkenbunds",
                        // Schritt 17: /verknuepfen haengt an freimarken.verknuepfen
                        // (default true) und nicht an JEDER - wie /rang. In
                        // OHNE_RECHTE und NUR_RANG fehlt die Zeile darum, denn dort
                        // ist das Recht nicht gesetzt.
                        "&#e3c57e/verknuepfen&#6e7a82 - &#a5b4bfEin Code, um dein Konto mit der Spielerseite zu verknuepfen",
                        // Plan 12b.7: /gutschein haengt an freimarken.gutschein
                        // (default true) und nicht an JEDER - wie /verknuepfen. In
                        // OHNE_RECHTE und NUR_RANG fehlt die Zeile darum.
                        "&#e3c57e/gutschein&#6e7a82 - &#a5b4bfEinen Gutschein aus dem Shop einloesen",
                        // Schritt 16a Teil A: /team, in derselben Gruppe wie
                        // /freimarken. In OHNE_RECHTE und NUR_RANG steht die
                        // Zeile mit Absicht NICHT - dort ist ihr Fehlen die
                        // Zusage, denn freimarken.team gehoert ab Werk nur
                        // Operatoren.
                        "&#e3c57e/team&#6e7a82 - &#a5b4bfTeamrollen ansehen, vergeben und entziehen",
                        // 07.12.2026: /spenden fuer jeden, /bundesprojekt nur mit Recht.
                        "&#e3c57e/spenden&#6e7a82 - &#a5b4bfMark fuer Bundesprojekte spenden - "
                                + "Liste, Stand, Titel",
                        "&#e3c57e/bundesprojekt&#6e7a82 - &#a5b4bfBundesprojekte anlegen, "
                                + "beschreiben, schliessen und als gebaut markieren",
                        // 07.12.2026: /schmied fuer jeden.
                        "&#e3c57e/schmied&#6e7a82 - &#a5b4bfDer Schmied in Altfurt - "
                                + "Reparatur, Zu-teuer-Zaehler, Verzierungen und Gravur, Preise",
                        // 07.12.2026, C3: /bankfach fuer jeden.
                        "&#e3c57e/bankfach&#6e7a82 - &#a5b4bfDeine Bankfaecher im Muenzhaus - "
                                + "Liste, mieten, offene Miete zahlen, kuendigen",
                        // 07.12.2026, C4: /werbung fuer jeden.
                        "&#e3c57e/werbung&#6e7a82 - &#a5b4bfMarktwerbung - eigenen Shop in "
                                + "/markt hervorheben und Zeile am Aushang im Kontor",
                        // Schritt 16a Teil C: /melden gehoert JEDEM (siehe Hilfeplan),
                        // /meldung haengt an freimarken.meldungen und steht nur in
                        // dieser Liste, weil hier jedes Recht gesetzt ist.
                        "&#e3c57e/melden&#6e7a82 - &#a5b4bfEinen Spieler melden - mit Grund, ein Moderator sieht es sich an",
                        "&#e3c57e/bugreport&#6e7a82 - &#a5b4bfEinen Fehler im Spiel melden und den Stand deiner Berichte sehen",
                        "&#e3c57e/meldung&#6e7a82 - &#a5b4bfOffene Meldungen ansehen, annehmen und erledigen",
                        // Schritt 16a Teil B: /strafe haengt am Recht fuer die Sperre
                        // (das schwerste der drei Artrechte), /bannliste gehoert
                        // JEDEM - darum steht sie auch in den zwei Listen darunter.
                        "&#e3c57e/strafe&#6e7a82 - &#a5b4bfStummschalten, hinauswerfen, sperren - mit Dauer und Grund",
                        "&#e3c57e/bannliste&#6e7a82 - &#a5b4bfWer gesperrt ist, warum und bis wann",
                        // Schritt 16a Teil D: /einsehen steht NUR in dieser
                        // Liste - es haengt an freimarken.einsehen, und wer
                        // das nicht hat, soll nicht lesen, dass es das gibt.
                        "&#e3c57e/einsehen&#6e7a82 - &#a5b4bfIn fremde Behaelter sehen, ohne etwas zu nehmen",
                        // /auftrag [A14] steht NUR hier - es haengt am Teamrecht.
                        "&#e3c57e/auftrag&#6e7a82 - &#a5b4bfAuftragsbrett fuers Team - Streitfaelle entscheiden, anstoessige Auftraege entfernen",
                        // [D40] /zweitkonten - nur mit freimarken.zweitkonten.
                        "&#e3c57e/zweitkonten&#6e7a82 - &#a5b4bfKonten mit gemeinsamer Adresse - ein Hinweis, kein Beweis",
                        "&#e3c57e/portal&#6e7a82 - &#a5b4bfTore in den Torhaeusern Altfurts setzen und entfernen",
                        // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
                        "&#6e7a82Jeder Befehl ohne Zusatz zeigt, was er kann.");

    /** Was ein Spieler OHNE jedes Recht sieht: drei Befehle in zwei Gruppen. */
    private static final List<String> OHNE_RECHTE = List.of(
                "&#c6a15bAlle Befehle des Freimarkenbundes",
                        "&#edf1f3Grund und Bauen",
                        "&#e3c57e/parzelle&#6e7a82 - &#a5b4bfParzellen nehmen, ansehen und "
                                + "verwalten",
                        "&#edf1f3Geld und Handel",
                        "&#e3c57e/mark&#6e7a82 - &#a5b4bfDein Guthaben in Mark",
                        "&#e3c57e/handel&#6e7a82 - &#a5b4bfMit einem anderen Spieler direkt "
                                + "tauschen - Gegenstaende und Mark",
                        "&#edf1f3Der Bund",
                        "&#e3c57e/freimarken&#6e7a82 - &#a5b4bfStand, Preise und Welt des "
                                + "Freimarkenbunds",
                        // /melden und /bannliste stehen AUCH hier: Beide Eintraege
                        // tragen JEDER, und das gilt unabhaengig von jedem Recht -
                        // genau wie /parzelle, /mark und /freimarken darueber. Plan
                        // 12c.4 macht die Bannliste ausdruecklich oeffentlich.
                        "&#e3c57e/melden&#6e7a82 - &#a5b4bfEinen Spieler melden - mit Grund, ein Moderator sieht es sich an",
                        "&#e3c57e/bugreport&#6e7a82 - &#a5b4bfEinen Fehler im Spiel melden und den Stand deiner Berichte sehen",
                        "&#e3c57e/bannliste&#6e7a82 - &#a5b4bfWer gesperrt ist, warum und bis wann",
                        // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
                        "&#6e7a82Jeder Befehl ohne Zusatz zeigt, was er kann.");

    /** Dieselbe Lage mit EINEM Recht - die Gruppe Rang und Beruf kommt dazu. */
    private static final List<String> NUR_RANG = List.of(
                "&#c6a15bAlle Befehle des Freimarkenbundes",
                        "&#edf1f3Grund und Bauen",
                        "&#e3c57e/parzelle&#6e7a82 - &#a5b4bfParzellen nehmen, ansehen und "
                                + "verwalten",
                        "&#edf1f3Geld und Handel",
                        "&#e3c57e/mark&#6e7a82 - &#a5b4bfDein Guthaben in Mark",
                        "&#e3c57e/handel&#6e7a82 - &#a5b4bfMit einem anderen Spieler direkt "
                                + "tauschen - Gegenstaende und Mark",
                        "&#edf1f3Rang und Beruf",
                        "&#e3c57e/rang&#6e7a82 - &#a5b4bfDein Rang, die naechste Stufe und die "
                                + "ganze Leiter",
                        "&#edf1f3Der Bund",
                        "&#e3c57e/freimarken&#6e7a82 - &#a5b4bfStand, Preise und Welt des "
                                + "Freimarkenbunds",
                        // /melden und /bannliste stehen AUCH hier: Beide Eintraege
                        // tragen JEDER, und das gilt unabhaengig von jedem Recht -
                        // genau wie /parzelle, /mark und /freimarken darueber. Plan
                        // 12c.4 macht die Bannliste ausdruecklich oeffentlich.
                        "&#e3c57e/melden&#6e7a82 - &#a5b4bfEinen Spieler melden - mit Grund, ein Moderator sieht es sich an",
                        "&#e3c57e/bugreport&#6e7a82 - &#a5b4bfEinen Fehler im Spiel melden und den Stand deiner Berichte sehen",
                        "&#e3c57e/bannliste&#6e7a82 - &#a5b4bfWer gesperrt ist, warum und bis wann",
                        // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
                        // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
                        "&#6e7a82Jeder Befehl ohne Zusatz zeigt, was er kann.");

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private HilfeBefehle befehle() {
        return new HilfeBefehle(Sprachprobe.spracheAusDemJar());
    }

    private List<String> zeilen(String... rechte) {
        Set<String> hat = Set.of(rechte);
        return befehle().zeilen(hat::contains).stream().map(Sprachprobe::bild).toList();
    }

    @Test
    @DisplayName("1 - mit allen Rechten steht jeder Befehl in seiner Gruppe")
    void mitAllenRechtenStehtJederBefehlDa() {
        var rechte = new java.util.TreeSet<String>();
        for (Hilfeplan.Eintrag eintrag : Hilfeplan.ALLE.eintraege()) {
            if (!eintrag.fuerJeden()) {
                rechte.add(eintrag.recht());
            }
        }

        assertEquals(ALLES, zeilen(rechte.toArray(new String[0])));
    }

    @Test
    @DisplayName("2 - ohne jedes Recht bleiben die drei Befehle, die jedem gehoeren")
    void ohneRechteBleibenDreiBefehle() {
        // UND DIE LEEREN GRUPPEN VERSCHWINDEN MIT, Ueberschrift und allem. Eine
        // Ueberschrift ohne eine Zeile darunter sieht aus wie ein Fehler, und ein
        // Spieler, der "Reisen und Treffen" ohne Inhalt liest, sucht den Rest.
        assertEquals(OHNE_RECHTE, zeilen());
    }

    @Test
    @DisplayName("3 - ein einziges Recht holt genau eine Gruppe und eine Zeile dazu")
    void einRechtHoltEineGruppeDazu() {
        assertEquals(NUR_RANG, zeilen(RangBefehle.RECHT));
    }

    @Test
    @DisplayName("4 - getippt kommt dieselbe Liste beim Spieler an")
    void getipptKommtDieselbeListeAn() throws CommandSyntaxException {
        // DER WEG DURCH BRIGADIER, und er prueft etwas, das der unmittelbare Aufruf
        // nicht kann: dass der Zweig ueberhaupt erreichbar ist und dass die Rechtefrage
        // am Spieler haengt und nicht an einer leeren Menge.
        var dora = new Spielerprobe("Dora", DORA, HilfeBefehle.RECHT,
                RangBefehle.RECHT);
        var baum = new Befehlsprobe(List.of(befehle().hilfe()));

        // Seit F32 [10.12.2026] ist die Liste der Zweig /hilfe befehle - /hilfe allein
        // zeigt das Mini-Wiki (HilfeWikiTest).
        assertEquals(1, baum.tippe("hilfe befehle", dora));

        assertEquals(zeilen(HilfeBefehle.RECHT, RangBefehle.RECHT), dora.chatBild());
    }

    @Test
    @DisplayName("5 - ohne das Recht gibt es den Befehl nicht")
    void ohneRechtGibtEsDenBefehlNicht() {
        var dora = new Spielerprobe("Dora", DORA);
        var baum = new Befehlsprobe(List.of(befehle().hilfe()));

        assertThrows(CommandSyntaxException.class, () -> baum.tippe("hilfe", dora));
    }

    @Test
    @DisplayName("6 - die Konsole bekommt die ganze Liste")
    void konsoleBekommtDieGanzeListe() throws CommandSyntaxException {
        // Die Konsole darf alles, und das ist richtig: Der Betreiber soll sehen, was
        // seine Spieler sehen koennen. Eine eigene Absage braucht /hilfe nicht - eine
        // Liste von Befehlen liest sich auch im Serverprotokoll.
        var baum = new Befehlsprobe(List.of(befehle().hilfe()));

        assertEquals(1, baum.tippeAufDerKonsole("hilfe befehle"));

        assertEquals(ALLES, baum.konsoleBild());
    }

    @Test
    @DisplayName("7 - die Liste ist so lang wie der Plan Eintraege und Gruppen hat")
    void dieListeIstSoLangWieDerPlan() {
        // EINE ZAHL, und sie ist bewusst nicht die ganze Zusicherung: Sie faengt den
        // Fall, in dem jemand eine Gruppe in den Plan setzt und die Tafel ALLES oben
        // mitzieht, ohne die Zeile zu lesen. Der Wortlaut steht dort, die RECHNUNG steht
        // hier - Kopf, Fuss, je Gruppe eine Ueberschrift, je Eintrag eine Zeile.
        int erwartet = 2 + Hilfeplan.ALLE.gruppen().size()
                + Hilfeplan.ALLE.eintraege().size();

        assertEquals(erwartet, ALLES.size());
        assertEquals(70, ALLES.size()); // [27.12.2026: 69 -> 70, /bugreport] [R56 J56: 68 -> 69, /frage] [G49b: 67 -> 68, /ueberfall] Merge 44/45: H44 /auktion + P44 /fertigkeiten + Q45 /lockmittel + V45 /hochwald
    }

    @Test
    @DisplayName("8 - ein leerer Fuss sendet keine leere Zeile")
    void leererFussSendetKeineLeereZeile() {
        // Der Fuss darf leer bleiben (Satz.LEER_ERLAUBT). Wer ihn leer laesst, soll
        // keine leere Zeile im Chat bekommen - die liest sich wie ein verschluckter Satz.
        var sprache = Sprachprobe.mitZeilen(Map.of(HilfeSatz.FUSS.pfad(), ""));

        List<String> zeilen = new HilfeBefehle(sprache).zeilen(recht -> false).stream()
                .map(Sprachprobe::bild).toList();

        assertEquals(OHNE_RECHTE.subList(0, OHNE_RECHTE.size() - 1), zeilen);
        assertTrue(sprache.leerGelassen(HilfeSatz.FUSS));
    }
}
