package de.freimarken.paper;

import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Preisstaffel;
import de.freimarken.kern.Sprungregel;
import de.freimarken.kern.Steuerwerte;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zeitwerte;
import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Liest die Stammwerte der Wirtschaft aus der {@code config.yml} - der eine Leser.
 *
 * <p>Nach demselben Muster wie {@link Weltenliste}: reine Dateiarbeit, deshalb ohne Server
 * pruefbar, und mit gesammelten KLAGEN statt Ausnahmen. Ein Tippfehler in einer Zahl darf
 * keinen Serverstart mitreissen; er darf aber auch nicht still gelten.
 *
 * <p>Der Unterschied zwischen den beiden Listen ist genau die Entscheidungsgrundlage fuer
 * das Neuladen:
 * <ul>
 *   <li>KLAGE heisst: Was du getippt hast, gilt NICHT. Beim Start gilt dann die Vorgabe,
 *       beim Neuladen wird gar nichts uebernommen.
 *   <li>BERICHT heisst: Es ist nichts dagegen zu sagen, aber du sollst es gelesen haben -
 *       eine fehlende Zeile, ein Grundpreis von 0, und die Staffel im Klartext.
 * </ul>
 *
 * <p>Was GILT, sagt dieser Leser nur ueber einen neuladbaren Schluessel. Fuer die aus
 * {@link Wirtschaftsstand#NUR_BEIM_START} weiss es allein der Halter: Beim Neuladen werden
 * sie gelesen und gemeldet, aber nicht uebernommen. Diese Trennung sitzt an EINER Stelle,
 * naemlich in {@link #fehltText}, und die Liste dazu an EINER Stelle, naemlich in der
 * Klasse, die es entscheidet.
 *
 * <p><b>Sieben Helfer sind paketweit und nicht privat</b>: {@code betrag},
 * {@code ganzeZahl}, beide {@code esBleibt}, {@code wieGetippt} und {@code fehltText}
 * benutzen auch {@link Berufsliste} und {@link Verdienstliste}. Sie sind nicht abgeschrieben, sondern geteilt -
 * {@code ganzeZahl} faengt den Punkt, der in YAML keine Tausender trennt, und
 * {@code fehltText} entscheidet je Schluessel, ob ein "es gilt" dazu stimmt. Zweimal
 * gebaut wichen die beiden eines Tages ab, und dann klagte die eine Haelfte der Datei
 * anders als die andere. {@code nenneFehlende} bleibt privat: Zwei Berichte, die dieselbe
 * Zahl verschieden nennen, sind schlimmer als zwei Zeilen, also zaehlt Berufsliste selbst.
 *
 * <p>Gelesen wird ROH ueber {@code get}. Bei einer Weltkante faengt das einen fehlenden
 * Rand; bei einem Preis faengt es ein tausendfach zu billiges Grundstueck:
 * {@code getLong} macht aus {@code grundpreis: 25.000} eine 25 und aus {@code "25000"}
 * eine 0 - beides in die Richtung, die sich nicht zurueckholen laesst, weil das
 * entstandene Geld binnen Minuten auf vielen Konten liegt.
 */
final class Wirtschaftsliste {

    /** Alle Schluessel, die diese Klasse liest - fuer die Meldung ueber fehlende Zeilen. */
    private static final List<String> SCHLUESSEL = List.of(
            Wirtschaftswerte.PFAD_GRUNDPREIS,
            Wirtschaftswerte.PFAD_ZUSAMMENLEGUNG,
            Wirtschaftswerte.PFAD_HOECHSTZAHL,
            Wirtschaftswerte.PFAD_GRUPPEN_FELDER,
            Wirtschaftswerte.PFAD_RANG_WERBUNG,
            Wirtschaftswerte.PFAD_STARTGUTHABEN,
            Zeitwerte.PFAD_ZONE,
            Zeitwerte.PFAD_TAKT,
            Zeitwerte.PFAD_UNTAETIG);

    /**
     * Die vier Weltnamen, die ein Neuladen NICHT uebernimmt - der Teil der Liste, den der
     * Kern nicht kennen kann.
     *
     * <p>{@link Wirtschaftsstand#NUR_BEIM_START} ist die Liste in der Klasse, die es
     * entscheidet; sie nennt die Schluessel des Kerns. Ein Weltname ist aber kein
     * Wirtschaftswert: Er steht in keinem Wertesatz, sondern wird aus dem Leser heraus
     * gleich an die Welt gebunden, und die vier Pfadkonstanten sind darum paketprivat und
     * liegen je bei ihrem Leser. Der Kern kann sie nicht aufzaehlen und auch nicht sagen,
     * welche Welt gerade gilt - also steht der Riegel hier, beim engsten Verbraucher.
     *
     * <p>Gefunden am 20.11.2026: Die vier trugen in der Datei "NUR BEIM START GELESEN",
     * standen aber in keiner Liste. Fehlte die Zeile, schrieb {@link #fehltText}
     * "es gilt wolkenwerder" - eine Geltung, die ein Neuladen gar nicht herstellt, denn
     * die vier laufenden Namen werden ausschliesslich beim Start zugewiesen.
     */
    static final List<String> NUR_BEIM_START_WELTEN = List.of(
            Freistadtliste.PFAD_WELT, Inselliste.PFAD_WELT,
            Ladenliste.PFAD_WELT, Wolkenliste.PFAD_WELT,
            // Der Rundgang [21.11.2026]: Seine Stationen sind ORTE und werden nur beim
            // Start gelesen. Verschoebe ein Neuladen einen Bereich, haette ein Spieler
            // eine Station gesehen, an der er nie war - und eine andere, an der er
            // stand, nicht. Dieselbe Entscheidung wie bei den vier daneben.
            Rundgangsliste.PFAD_WELT,
            // Die Platzhalterbauten [23.11.2026]: Derselbe Grund, nur haerter.
            // Ein Quader hier ist nicht nur ein gelesener Ort, sondern einer, an dem
            // GESETZT wird. Verschoebe ein Neuladen ihn, stuende das Haus an der alten
            // Stelle und das Programm rechnete mit der neuen - und der naechste Start
            // setzte ein zweites daneben, ohne das erste abzuraeumen.
            Bautenliste.PFAD_WELT);

    /** Wie viele Preisstufen die Rechenprobe im Protokoll nennt. */
    private static final int STUFEN_IM_BERICHT = 4;

    /** Was in der Datei stand - und woran es gehapert hat. */
    record Ergebnis(Wirtschaftswerte werte, List<String> klagen, List<String> bericht) {
    }

    private Wirtschaftsliste() {
    }

    /**
     * @param wurzel die ganze Konfiguration, darf {@code null} sein - die Schluessel
     *               liegen in fuenf verschiedenen Abschnitten
     * @param gilt   das Berufsverzeichnis, das JETZT gilt. Es gehoert nicht in diesen
     *               Leser und wird deshalb hereingegeben: Die Liste der Berufe ist nicht
     *               neuladbar, aber die Platzzahlen muessen gegen sie geprueft werden -
     *               und zwar gegen die LAUFENDE, nicht gegen die in der Datei. Dieselbe
     *               Trennung wie bei Takt und Untaetigkeitsgrenze
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel,
                                     Berufsverzeichnis gilt) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        if (wurzel == null) {
            // Kein "es gelten die Vorgaben": Fuer die Schluessel aus
            // Wirtschaftsstand.NUR_BEIM_START waere das beim Neuladen falsch - dort gilt
            // weiter der Wert vom Start. Dieser Leser kennt nur die Datei.
            bericht.add("Keine Einstellungen zu lesen - gelesen wurden die Vorgaben des"
                    + " Plugins.");
            return new Ergebnis(Wirtschaftswerte.VORGABE, klagen, bericht);
        }
        nenneFehlende(wurzel, bericht);

        long grundpreis = betrag(wurzel, Wirtschaftswerte.PFAD_GRUNDPREIS, "grundpreis",
                Preisstaffel.VORGABE_GRUNDPREIS, Preisstaffel.HOECHSTER_GRUNDPREIS,
                "Mark", klagen, bericht);
        long jeFeld = betrag(wurzel, Wirtschaftswerte.PFAD_ZUSAMMENLEGUNG,
                "zusammenlegung-je-feld", Preisstaffel.VORGABE_ZUSAMMENLEGUNG_JE_FELD,
                Preisstaffel.HOECHSTE_GEBUEHR, "Mark je Feld", klagen, bericht);
        long startguthaben = betrag(wurzel, Wirtschaftswerte.PFAD_STARTGUTHABEN,
                "startguthaben", Wirtschaftswerte.VORGABE_STARTGUTHABEN,
                Wirtschaftswerte.HOECHSTES_STARTGUTHABEN, "Mark", klagen, bericht);
        int hoechstzahl = anzahl(wurzel, Wirtschaftswerte.PFAD_HOECHSTZAHL,
                Wirtschaftswerte.VORGABE_HOECHSTZAHL, klagen, bericht);
        int gruppenFelder = anzahl(wurzel, Wirtschaftswerte.PFAD_GRUPPEN_FELDER,
                Wirtschaftswerte.VORGABE_GRUPPEN_FELDER, klagen, bericht);
        String werbung = werbung(wurzel, klagen, bericht);
        // Der Takt VOR der Untaetigkeitsgrenze, und einzeln: Die Grenze wird gegen ihn
        // geprueft, weil die beiden Zahlen je einzeln im Bereich liegen und zusammen
        // trotzdem gemessene Spielzeit vernichten koennen. Der Konstruktor von Zeitwerte
        // verweigert das Paar - und dieser Leser darf nicht werfen.
        ZoneId zone = zone(wurzel, klagen, bericht);
        long taktSekunden = taktSekunden(wurzel, klagen, bericht);
        long untaetigMinuten = untaetigMinuten(wurzel, taktSekunden, klagen, bericht);
        Zeitwerte zeit = new Zeitwerte(zone, Duration.ofSeconds(taktSekunden),
                Duration.ofMinutes(untaetigMinuten));

        // Die Berufe liest ein eigener Leser: Er hat eigene Schranken, eine eigene
        // Querpruefung gegen die Liste und einen eigenen Zaehlsatz fuer fehlende Zeilen.
        // Seine Klagen und sein Bericht kommen hier dazu, denn der Aufrufer soll EINE
        // Antwort bekommen und nicht zwei.
        Berufsliste.Werte beruf = Berufsliste.werteAus(wurzel, gilt);
        klagen.addAll(beruf.klagen());
        bericht.addAll(beruf.bericht());

        // Der Verdienst ebenso: eigene Schranken, eigene Querpruefung gegen das
        // Verzeichnis, eigener Zaehlsatz - und EINE Antwort fuer den Aufrufer.
        Verdienstliste.Ergebnis verdienst = Verdienstliste.ausKonfiguration(wurzel, gilt);
        klagen.addAll(verdienst.klagen());
        bericht.addAll(verdienst.bericht());
        // Der Bundesmarkt braucht das Berufsverzeichnis NICHT: Was der Bund kauft, haengt
        // an keinem Beruf - jeder darf alles verkaufen, was im Sortiment steht.
        Marktliste.Ergebnis markt = Marktliste.ausKonfiguration(wurzel);
        klagen.addAll(markt.klagen());
        bericht.addAll(markt.bericht());
        // Die Messstelle braucht es ebenso nicht: Sie zaehlt Lebenszeichen und fragt
        // weder nach einem Beruf noch nach einem Lohn. Dass sie trotzdem einen eigenen
        // Leser hat, liegt an ihrem Wertepaar - die verlangte Artenzahl wird gegen die
        // Laenge der Artenliste geprueft.
        Messliste.Ergebnis messung = Messliste.ausKonfiguration(wurzel);
        klagen.addAll(messung.klagen());
        bericht.addAll(messung.bericht());
        // Der Tagesbonus ebenso: eigene Schranken, ein eigenes Wertepaar (der
        // Hoechstbetrag wird gegen den Grundbetrag geprueft) und eine eigene Rechenprobe,
        // die die Staffel im Klartext nennt.
        Bonusliste.Ergebnis bonus = Bonusliste.ausKonfiguration(wurzel);
        klagen.addAll(bonus.klagen());
        bericht.addAll(bonus.bericht());
        // Die Ladenmiete zuletzt: eigene Schranken, ein eigenes Wertepaar (die Kaution
        // wird gegen die Tagesmiete geprueft) und eine eigene Rechenprobe, die den
        // vollen Mietzeitraum ausrechnet. Die EINHEITEN im selben Abschnitt liest
        // Ladenliste - sie braucht die Weltgrenzen, die der Aufrufer hat, und dieser
        // Leser nicht.
        Mietliste.Ergebnis laeden = Mietliste.ausKonfiguration(wurzel);
        klagen.addAll(laeden.klagen());
        bericht.addAll(laeden.bericht());

        Freistadtliste.Ergebnis freistaedte = Freistadtliste.ausKonfiguration(wurzel);
        klagen.addAll(freistaedte.klagen());
        bericht.addAll(freistaedte.bericht());

        // Die Meerinseln, und der WELTNAME daraus wird hier NICHT gebraucht: Den liest
        // das Plugin vor den Welten noch einmal, genau wie bei den Freistaedten. Zwei
        // Aufrufe desselben Lesers sind kein Widerspruch - er hat keinen Zustand -, und
        // beklagt wird nur hier, damit dieselbe Klage nicht zweimal im Protokoll steht.
        Inselliste.Ergebnis inseln = Inselliste.ausKonfiguration(wurzel);
        klagen.addAll(inseln.klagen());
        bericht.addAll(inseln.bericht());

        // Die Angeltabelle von Hafenwerder [Schritt 10]. Hier und nicht bei der
        // Inselliste: Jene beschreibt, was eine Insel KOSTET, diese, was im Wasser
        // haengt - zwei Fragen, zwei Abschnitte, zwei Haende.
        Angelliste.Ergebnis angeln = Angelliste.ausKonfiguration(wurzel);
        klagen.addAll(angeln.klagen());
        bericht.addAll(angeln.bericht());

        // Wolkenwerder [Schritt 11]. Derselbe Schnitt wie bei den Meerinseln: Der
        // WELTNAME daraus wird hier nicht gebraucht, den liest das Plugin vor den Welten
        // noch einmal - beklagt wird nur hier, damit dieselbe Klage nicht zweimal im
        // Protokoll steht.
        Wolkenliste.Ergebnis wolken = Wolkenliste.ausKonfiguration(wurzel);
        klagen.addAll(wolken.klagen());
        bericht.addAll(wolken.bericht());

        // Und der Handel: ein eigener Abschnitt (handel:), eine eigene Schranke fuer
        // beide Gebuehren und ein Wort, das auf ein Schild passen muss. Ein eigener
        // Leser und nicht drei Zeilen hier, aus demselben Grund wie bei der Ladenmiete:
        // Seine drei Zeilen haben eine gemeinsame Rechenprobe, und die gehoert zu ihnen.
        Shopliste.Ergebnis handel = Shopliste.ausKonfiguration(wurzel);
        klagen.addAll(handel.klagen());
        bericht.addAll(handel.bericht());

        // Die Freie Truhe: zwei neuladbare Angaben aus dem Abschnitt freie-truhe:. Die
        // STELLEN im selben Abschnitt liest Truhenliste.stellen - sie braucht den
        // Weltschluessel und die Ladeneinheiten, die der Aufrufer hat, und dieser Leser
        // nicht. Derselbe Schnitt wie bei der Ladenmiete und ihren Einheiten.
        Truhenliste.Ergebnis truhe = Truhenliste.ausKonfiguration(wurzel);
        klagen.addAll(truhe.klagen());
        bericht.addAll(truhe.bericht());

        // Die Rangleiter [Schritt 12]. Sie steht hier bei den uebrigen Teillesern und
        // nicht oben bei parzellen.hoechstzahl, obwohl sie dieselbe Grenze meint: Jene
        // Zahl gilt fuer JEDEN und ist eine Untergrenze, die Leiter hebt sie je Spieler.
        // Zwei Dinge, zwei Abschnitte - und der Startbericht sagt, wenn die Untergrenze
        // so hoch steht, dass die Leiter nichts mehr heben kann.
        Rangliste.Ergebnis raenge = Rangliste.ausKonfiguration(wurzel);
        klagen.addAll(raenge.klagen());
        bericht.addAll(raenge.bericht());

        // Die Wechselstube [Schritt 12 Teil F]: zwei Kurse und der Wechseldeckel. Ein
        // eigener Leser und nicht drei Zeilen hier, und zwar aus einem Grund, den keiner
        // der anderen hat: Seine beiden Kurse muessen GEGENEINANDER geprueft werden.
        // Jeder fuer sich kann im erlaubten Bereich liegen, und zusammen erzeugen sie
        // Geld - diese Pruefung gehoert zu ihnen und nicht in die Mitte dieser Methode.
        Wechselliste.Ergebnis wechsel = Wechselliste.ausKonfiguration(wurzel);
        klagen.addAll(wechsel.klagen());
        bericht.addAll(wechsel.bericht());

        // Das Muenzhaus [Schritt 12 Teil G]: der Katalog in Goldmark. NACH der
        // Wechselstube, und das ist keine Geschmacksfrage - seine Rechenprobe nennt jeden
        // Preis auch in Mark, und dafuer braucht sie die GELESENEN Kurse. Mit der Vorgabe
        // gerechnet stuende im Bericht ein Markbetrag, den dieser Server nicht verlangt.
        Muenzliste.Ergebnis muenzhaus =
                Muenzliste.ausKonfiguration(wurzel, wechsel.werte());
        klagen.addAll(muenzhaus.klagen());
        bericht.addAll(muenzhaus.bericht());

        // Die Anmeldung im Buergeramt [Schritt 13 Teil C]: ob sie verlangt wird und
        // welche Fassung der Regeln gilt. Haengt an keinem anderen Leser - die Fassung
        // ist eine Bezeichnung, die der Betreiber setzt, und keine gerechnete Zahl.
        Anmeldeliste.Ergebnis anmeldung = Anmeldeliste.ausKonfiguration(wurzel);
        klagen.addAll(anmeldung.klagen());
        bericht.addAll(anmeldung.bericht());

        // Die Lotterie in Altfurt (Plan 14): Lospreis, Tagesgrenze, Gewinntabelle. Haengt
        // an keinem anderen Leser, aber ihre Rechenprobe nennt den mittleren Markgewinn -
        // die einzige Zahl, an der zu sehen ist, ob die Lotterie eine Senke ist.
        Lotterieliste.Ergebnis lotterie = Lotterieliste.ausKonfiguration(wurzel);
        klagen.addAll(lotterie.klagen());
        bericht.addAll(lotterie.bericht());

        // Der Angelwettbewerb (Plan 14): Fenster, Startgeld, Verteilung, Punkte. Seine
        // Rechenprobe nennt das ENDE des Fensters - aus "18:00" und "600 Minuten" das
        // zu rechnen macht niemand im Kopf, und ein Fenster bis 4:00 des naechsten Tages
        // sieht in der Datei aus wie eines von einer Stunde.
        Wettbewerbsliste.Ergebnis wettbewerb = Wettbewerbsliste.ausKonfiguration(wurzel);
        klagen.addAll(wettbewerb.klagen());
        bericht.addAll(wettbewerb.bericht());

        // Die Teamrollen (Plan 12c.2): welche es gibt und welche Rechte jede vergibt.
        // Ihre Rechenprobe steht beim Start im Protokoll und nicht hier - sie nennt je
        // Rolle eine Zahl, und das gehoert neben die der Raenge.
        Teamliste.Ergebnis team = Teamliste.ausKonfiguration(wurzel);
        klagen.addAll(team.klagen());
        bericht.addAll(team.bericht());

        // Das Meldewesen (Plan 12c.3): ein Schalter und drei Bremsen. Seine
        // Rechenprobe steht beim Start im Protokoll und nennt BEIDE Bremsen in
        // einem Satz - sie wirken nur zusammen.
        Meldeliste.Ergebnis melden = Meldeliste.ausKonfiguration(wurzel);
        klagen.addAll(melden.klagen());
        bericht.addAll(melden.bericht());

        // Die Strafen (Plan 12c.3): Hoechstdauer je Art, zwei Schalter, die
        // Seitenlaenge und die Befehle, die eine Stummschaltung mitsperrt. Die
        // Hoechstdauer ist die Grenze aus Plan 12c.2 zwischen Moderator und
        // Verwalter; ihre Rechenprobe steht beim Start im Protokoll und nennt sie
        // je Art.
        Strafliste.Ergebnis strafen = Strafliste.ausKonfiguration(wurzel);
        klagen.addAll(strafen.klagen());
        bericht.addAll(strafen.bericht());

        // Das Einsehen (Plan 12c.3): EINE Zahl, die Frist. Ihre Rechenprobe steht beim
        // Start im Protokoll und nennt die Minuten dazu - "300" liest sich nicht als
        // fuenf Minuten.
        Einsichtsliste.Ergebnis einsehen = Einsichtsliste.ausKonfiguration(wurzel);
        klagen.addAll(einsehen.klagen());
        bericht.addAll(einsehen.bericht());

        // /verknuepfen (Plan 12b.6): Frist und Adresse der Spielerseite. Die
        // Rechenprobe steht im Bericht und nennt die Adresse - ein Vertipper im
        // Hostnamen ist eine gueltige Adresse, und keine Grenze faengt ihn.
        Verknuepfliste.Ergebnis verknuepfung = Verknuepfliste.ausKonfiguration(wurzel);
        klagen.addAll(verknuepfung.klagen());
        bericht.addAll(verknuepfung.bericht());

        // Die Gutscheinwache (Plan 12b.7, 01.12.2026): welche Befehle keinen Code tragen
        // duerfen. Die Rechenprobe steht im Bericht und nennt die Namen - ein Tippfehler
        // im Befehlsnamen ist ein gueltiger Name, und keine Grenze faengt ihn.
        Gutscheinliste.Ergebnis gutschein = Gutscheinliste.ausKonfiguration(wurzel);
        klagen.addAll(gutschein.klagen());
        bericht.addAll(gutschein.bericht());

        // Die Werbebremse [D40]: keine fremde Serveradresse im Spiel. Die Rechenprobe
        // nennt Endungen, Ausnahmen und freie Befehle.
        Werbebremsliste.Ergebnis werbebremse = Werbebremsliste.ausKonfiguration(wurzel);
        klagen.addAll(werbebremse.klagen());
        bericht.addAll(werbebremse.bericht());

        Zweitkontenliste.Ergebnis zweitkonten = Zweitkontenliste.ausKonfiguration(wurzel);
        klagen.addAll(zweitkonten.klagen());
        bericht.addAll(zweitkonten.bericht());

        Handelsliste.Ergebnis spielerhandel = Handelsliste.ausKonfiguration(wurzel);
        klagen.addAll(spielerhandel.klagen());
        bericht.addAll(spielerhandel.bericht());

        Kalenderliste.Ergebnis kalender = Kalenderliste.ausKonfiguration(wurzel);
        klagen.addAll(kalender.klagen());
        bericht.addAll(kalender.bericht());

        Berichtsliste.Ergebnis wochenbericht = Berichtsliste.ausKonfiguration(wurzel);
        klagen.addAll(wochenbericht.klagen());
        bericht.addAll(wochenbericht.bericht());

        Steuerwerte grundsteuer = grundsteuer(wurzel, klagen, bericht);
        Reisekostenliste.Ergebnis reisekosten = Reisekostenliste.ausKonfiguration(wurzel);
        Werbeliste.Ergebnis marktwerbung = Werbeliste.ausKonfiguration(wurzel);
        klagen.addAll(marktwerbung.klagen());
        bericht.addAll(marktwerbung.bericht());
        Berufsstufenliste.Ergebnis berufsstufen = Berufsstufenliste.ausKonfiguration(wurzel, gilt);
        klagen.addAll(berufsstufen.klagen());
        bericht.addAll(berufsstufen.bericht());
        Umbenennliste.Ergebnis umbenennen = Umbenennliste.ausKonfiguration(wurzel);
        klagen.addAll(umbenennen.klagen());
        bericht.addAll(umbenennen.bericht());
        klagen.addAll(reisekosten.klagen());
        bericht.addAll(reisekosten.bericht());

        Preisstaffel preise = new Preisstaffel(grundpreis, jeFeld);
        if (grundpreis == 0L) {
            bericht.add(Wirtschaftswerte.PFAD_GRUNDPREIS + " ist 0 - jede weitere Parzelle"
                    + " ist damit gratis, und die Bremse gegen Flaechenhorten ist aus.");
        }
        if (jeFeld == 0L) {
            bericht.add(Wirtschaftswerte.PFAD_ZUSAMMENLEGUNG + " ist 0 - Zusammenlegen"
                    + " kostet nichts.");
        }
        // Die Rechenprobe: Die einzige Schranke gegen den Wert, der im erlaubten Bereich
        // liegt und trotzdem falsch ist. Wer "2. Parzelle 25" liest, sieht den Vertipper,
        // den keine Zahlengrenze sieht.
        bericht.add("Preisstaffel: " + preise.alsText(STUFEN_IM_BERICHT)
                + " - Gruppe aus " + gruppenFelder + " Feldern "
                + preise.zusammenlegungsGebuehr(Math.max(gruppenFelder, 2)));
        // Das Startguthaben steht hier mit ABSICHT nicht. Es stand einmal hier, und im
        // Spiel sah man die Folge: zwei Zeilen untereinander nannten denselben
        // Schluessel mit derselben Zahl - "in der Datei: 50000" und darunter "50000 -
        // wird nur beim Start gelesen". Dieser Leser kennt nur die Datei; was GILT, sagt
        // der Aufrufer, beim Start das Protokoll und beim Neuladen der Block darunter.
        // Dass eine fehlende oder unbrauchbare Zeile genannt wird, besorgen ganzeZahl
        // und betrag ohnehin.

        // Die Tageswechselzeile zur Zone steht mit ABSICHT nicht im Bericht - sie kommt aus
        // Tagesgrenze.tageswechselText und wird beim Start vom Aufrufer protokolliert.
        // Derselbe Grund wie beim Startguthaben: Dieser Leser kennt nur die Datei, die Zone
        // ist aber nicht neuladbar. Beim Neuladen nennte eine Zeile hier die Zone aus der
        // Datei, waehrend eine andere darunter sagt, dass die alte weiter gilt.
        return new Ergebnis(new Wirtschaftswerte(preise, startguthaben, hoechstzahl,
                gruppenFelder, werbung, zeit, beruf.werte(), verdienst.werte(),
                markt.werte(), messung.werte(), bonus.werte(), laeden.werte(),
                handel.werte(), truhe.werte(), freistaedte.werte(),
                inseln.werte(), angeln.werte(), wolken.werte(),
                raenge.werte(), wechsel.werte(), muenzhaus.werte(),
                anmeldung.werte(), lotterie.werte(), wettbewerb.werte(),
                team.werte(), melden.werte(), strafen.werte(),
                einsehen.werte(),
            // Die WELTREGELN liest Weltregelliste, nicht dieser Leser: Sie
            // brauchen die Weltnamen und den Schluesselmacher, und dieser
            // Leser kennt beide nicht. Hier steht die Vorgabe, und das Plugin
            // setzt die gelesenen mit mitWeltregeln ein - an EINER Stelle
            // fuer Start und Neuladen.
            de.freimarken.kern.Weltregelwerte.VORGABE,
                verknuepfung.werte(), gutschein.werte(), spielerhandel.werte(),
                kalender.werte(), wochenbericht.werte(), grundsteuer,
                reisekosten.werte(), marktwerbung.werte(), umbenennen.werte(),
                berufsstufen.werte(), werbebremse.werte(), zweitkonten.werte()), klagen,
                bericht);
    }

    /**
     * Die Grundsteuer [06.12.2026, B1] - vier Wochensaetze mit Sprungschutz und die
     * Nachholwochen (1 bis 52).
     */
    static Steuerwerte grundsteuer(ConfigurationSection wurzel, List<String> klagen,
                                   List<String> bericht) {
        Steuerwerte v = Steuerwerte.VORGABE;
        long feld = betrag(wurzel, Steuerwerte.PFAD_FELD, "grundsteuer-feld", v.feld(),
                Steuerwerte.HOECHSTER_SATZ, "Mark", klagen, bericht);
        long insel = betrag(wurzel, Steuerwerte.PFAD_INSEL, "grundsteuer-insel", v.insel(),
                Steuerwerte.HOECHSTER_SATZ, "Mark", klagen, bericht);
        long wolke = betrag(wurzel, Steuerwerte.PFAD_WOLKE, "grundsteuer-wolke", v.wolke(),
                Steuerwerte.HOECHSTER_SATZ, "Mark", klagen, bericht);
        long zelle = betrag(wurzel, Steuerwerte.PFAD_STADTZELLE, "grundsteuer-stadtzelle",
                v.stadtzelle(), Steuerwerte.HOECHSTER_SATZ, "Mark", klagen, bericht);
        int wochen = v.nachholwochen();
        Long gelesen = ganzeZahl(wurzel, Steuerwerte.PFAD_NACHHOLWOCHEN, wochen, klagen,
                bericht);
        if (gelesen != null) {
            if (gelesen < 1L || gelesen > 52L) {
                klagen.add(Steuerwerte.PFAD_NACHHOLWOCHEN + " ist " + gelesen
                        + " - verworfen. Erlaubt sind 1 bis 52. " + esBleibt(wochen));
            } else {
                wochen = gelesen.intValue();
            }
        }
        return new Steuerwerte(feld, insel, wolke, zelle, wochen);
    }

    /**
     * Ein Geldbetrag: roh gelesen, am Typ geprueft, im Bereich geprueft und gegen einen
     * grossen Sprung gesichert.
     *
     * @param name    der Schluessel im Abschnitt {@code sprung-bestaetigt}
     * @param vorgabe der ausgelieferte Wert - zugleich der Rueckfall UND der Vergleichswert
     *                fuer den Sprung
     */
    static long betrag(ConfigurationSection wurzel, String pfad, String name,
                       long vorgabe, long hoechstens, String einheit,
                       List<String> klagen, List<String> bericht) {
        return betrag(wurzel, pfad, name, vorgabe, hoechstens, einheit, false, klagen,
                bericht);
    }

    /**
     * Ein Tagesdeckel, bei dem 0 "kein Deckel" heisst [08.12.2026]: dieselbe Pruefung, nur
     * ist ein Wechsel von oder zu 0 kein Sprung ({@link Sprungregel#grosserDeckelsprung}).
     */
    static long deckelbetrag(ConfigurationSection wurzel, String pfad, String name,
                             long vorgabe, long hoechstens, String einheit,
                             List<String> klagen, List<String> bericht) {
        return betrag(wurzel, pfad, name, vorgabe, hoechstens, einheit, true, klagen,
                bericht);
    }

    private static long betrag(ConfigurationSection wurzel, String pfad, String name,
                               long vorgabe, long hoechstens, String einheit,
                               boolean nullHeisstOhne, List<String> klagen,
                               List<String> bericht) {
        Long gelesen = ganzeZahl(wurzel, pfad, vorgabe, klagen, bericht);
        if (gelesen == null) {
            return vorgabe;
        }
        long wert = gelesen;
        if (wert < 0 || wert > hoechstens) {
            klagen.add(pfad + " ist " + wert + " - verworfen. Erlaubt sind 0 bis "
                    + hoechstens + " " + einheit + "; darueber laeuft die Rechnung ueber,"
                    + " und ein uebergelaufener Preis ist NEGATIV - also eine Gutschrift"
                    + " beim Kauf. " + esBleibt(vorgabe));
            return vorgabe;
        }
        if (wert != vorgabe && (nullHeisstOhne ? Sprungregel.grosserDeckelsprung(vorgabe, wert)
                : Sprungregel.grosserSprung(vorgabe, wert))) {
            String schluessel = Wirtschaftswerte.PFAD_BESTAETIGT + "." + name;
            if (!Sprungregel.bestaetigt(wurzel.getString(schluessel), vorgabe, wert)) {
                klagen.add(pfad + " ist " + wert + ", ausgeliefert sind " + vorgabe
                        + " - das ist mehr als Faktor 2, und bei einem Geldwert braucht"
                        + " das eine zweite Bestaetigung: Was zu billig verkauft oder zu"
                        + " reichlich ausgegeben wurde, liegt binnen Minuten auf vielen"
                        + " Konten und ist nur mit einer Ruecksicherung des ganzen"
                        + " Servers zurueckzuholen. " + esBleibt(vorgabe) + " Fuer den"
                        + " Sprung: " + schluessel + ": \""
                        + Sprungregel.sprungText(vorgabe, wert) + "\"");
                return vorgabe;
            }
            // Kein "gilt": Fuer kasse.startguthaben waere das beim Neuladen falsch, denn
            // uebernimm() laesst diesen Wert ausdruecklich stehen - zwei Zeilen derselben
            // Antwort widersprachen sich. Was gilt, sagt der Aufrufer; hier steht nur,
            // dass die Bestaetigung zur Datei passt.
            bericht.add("Bestaetigung erkannt: " + schluessel + " deckt " + pfad + " "
                    + Sprungregel.sprungText(vorgabe, wert) + ".");
        }
        return wert;
    }

    /** Eine Obergrenze: dieselbe Pruefung, aber als {@code int} und mindestens 1. */
    private static int anzahl(ConfigurationSection wurzel, String pfad, int vorgabe,
                              List<String> klagen, List<String> bericht) {
        Long gelesen = ganzeZahl(wurzel, pfad, vorgabe, klagen, bericht);
        if (gelesen == null) {
            return vorgabe;
        }
        long wert = gelesen;
        // Geprueft wird der long und NICHT der verkuerzte int: (int) -2147483649 ist
        // 2147483647, und eine negative Zahl gaelte so als unbegrenzte Parzellenzahl.
        if (!Wirtschaftswerte.brauchbareAnzahl(wert)) {
            klagen.add(pfad + " ist " + wert + " - verworfen. Erlaubt ist eine ganze Zahl"
                    + " von 1 bis " + Integer.MAX_VALUE + "; eine 0 hiesse, niemand darf"
                    + " eine Parzelle. " + esBleibt(vorgabe)
                    + " Dieser Wert ist ohnehin nur die Untergrenze - mehr erlauben die"
                    + " Rechte.");
            return vorgabe;
        }
        return (int) wert;
    }

    /**
     * Die Rangwerbung: Text, leer erlaubt.
     *
     * <p>Keine Zahl und kein Bereich - die einzige Falle ist eine Zeile, die gar kein Text
     * ist. Eine Liste an dieser Stelle kommt als etwas an, dessen {@code toString} dem
     * Spieler ins Gesicht faellt.
     */
    private static String werbung(ConfigurationSection wurzel, List<String> klagen,
                                  List<String> bericht) {
        String pfad = Wirtschaftswerte.PFAD_RANG_WERBUNG;
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            bericht.add(fehltText(pfad, "\"" + Wirtschaftswerte.VORGABE_RANG_WERBUNG + "\""));
            return Wirtschaftswerte.VORGABE_RANG_WERBUNG;
        }
        if (!(roh instanceof String text)) {
            klagen.add(pfad + " ist kein Text (" + wieGetippt(roh) + ") - verworfen."
                    + " Statt dessen nimmt der Leser die Vorgabe (ausgeliefert: \""
                    + Wirtschaftswerte.VORGABE_RANG_WERBUNG + "\"). Mehrere Zeilen"
                    + " gehoeren in Anfuehrungszeichen, nicht in eine Liste.");
            return Wirtschaftswerte.VORGABE_RANG_WERBUNG;
        }
        if (text.isBlank()) {
            bericht.add(pfad + " ist leer - es wird kein Hinweis angehaengt.");
        }
        return text;
    }

    /**
     * Die Tagesgrenze als Zonenname - nach dem Muster von {@link #werbung}: roh gelesen, am
     * Typ geprueft, Klage statt Wurf.
     *
     * <p>Angenommen wird nur ein Name aus {@link ZoneId#getAvailableZoneIds()}. Diese eine
     * Regel weist zwei verschiedene Eingaben ab: den Tippfehler ({@code Europe/Berln}) und
     * den festen Versatz ({@code UTC+2}). Der Versatz ist die gefaehrlichere von beiden,
     * denn {@code ZoneId.of("UTC+2")} nimmt ihn an - und ein Versatz kennt keine Sommerzeit.
     * Die Tagesgrenze laege damit vom letzten Sonntag im Maerz an um 01:00 Ortszeit und
     * bliebe den ganzen Sommer dort. {@code UTC} selbst steht in der Liste und ist erlaubt;
     * dagegen hilft keine Pruefung, sondern nur die Tageswechselzeile im Startprotokoll.
     *
     * <p>Kein {@code try/catch} um {@code ZoneId.of}: Fuer einen Namen aus dieser Liste
     * wirft es nicht. Die Liste IST die Pruefung, und ein gefangener Wurf daneben waere eine
     * zweite Regel fuer dieselbe Frage.
     */
    private static ZoneId zone(ConfigurationSection wurzel, List<String> klagen,
                               List<String> bericht) {
        String pfad = Zeitwerte.PFAD_ZONE;
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            bericht.add(fehltText(pfad, Zeitwerte.VORGABE_ZONE.getId()));
            return Zeitwerte.VORGABE_ZONE;
        }
        if (!(roh instanceof String text)) {
            klagen.add(pfad + " ist kein Text (" + wieGetippt(roh) + ") - verworfen. "
                    + esBleibt(Zeitwerte.VORGABE_ZONE.getId()));
            return Zeitwerte.VORGABE_ZONE;
        }
        String name = text.trim();
        if (!ZoneId.getAvailableZoneIds().contains(name)) {
            klagen.add(pfad + " ist \"" + name + "\" - verworfen. Erlaubt ist ein Zonenname"
                    + " wie Europe/Berlin oder UTC. " + esBleibt(Zeitwerte.VORGABE_ZONE.getId())
                    + " Ein fester Versatz wie \"UTC+2\" wird ebenfalls abgewiesen: Er kennt"
                    + " keine Sommerzeit, und die Tagesgrenze laege vom letzten Sonntag im"
                    + " Maerz an um 01:00 Ortszeit.");
            return Zeitwerte.VORGABE_ZONE;
        }
        return ZoneId.of(name);
    }

    /**
     * Der Taktabstand in Sekunden.
     *
     * <p>Geprueft wird die ROH gelesene Zahl an {@link Zeitwerte#brauchbarerTakt}, nicht am
     * Konstruktor von {@link Zeitwerte}: Der wirft, und dieser Leser darf nicht werfen. Dass
     * beide dieselbe Regel benutzen, ist der Grund, warum sie oeffentlich dort steht.
     */
    private static long taktSekunden(ConfigurationSection wurzel, List<String> klagen,
                                     List<String> bericht) {
        String pfad = Zeitwerte.PFAD_TAKT;
        Long gelesen = ganzeZahl(wurzel, pfad, Zeitwerte.VORGABE_TAKT_SEKUNDEN, klagen,
                bericht);
        if (gelesen == null) {
            return Zeitwerte.VORGABE_TAKT_SEKUNDEN;
        }
        if (!Zeitwerte.brauchbarerTakt(gelesen)) {
            klagen.add(pfad + " ist " + gelesen + " - verworfen. Erlaubt sind "
                    + Zeitwerte.KUERZESTER_TAKT_SEKUNDEN + " bis "
                    + Zeitwerte.LAENGSTER_TAKT_SEKUNDEN + " Sekunden. "
                    + esBleibt(Zeitwerte.VORGABE_TAKT_SEKUNDEN) + " Darunter schreibt der"
                    + " Takt oefter, als jede Anzeige unterscheidet; darueber kostet ein"
                    + " Absturz mehr als zehn Minuten je anwesendem Spieler.");
            return Zeitwerte.VORGABE_TAKT_SEKUNDEN;
        }
        return gelesen;
    }

    /**
     * Die Untaetigkeitsgrenze in Minuten; 0 ist erlaubt und heisst: Abwesenheit zaehlt mit.
     *
     * <p>Zwei Pruefungen und nicht eine: der eigene Bereich, und das VERHAELTNIS zum Takt.
     * Beide Zahlen koennen einzeln erlaubt sein und zusammen Spielzeit vernichten - die
     * Grenze ist eine Stufe und kein Schnitt, also faellt bei {@code takt-sekunden: 600}
     * und {@code untaetig-minuten: 1} der GANZE Takt weg, sobald der Spieler die letzte
     * Minute stillsteht. 540 aktiv gespielte Sekunden, ohne Protokollzeile, bei jedem Takt
     * erneut. Die Regel dazu steht EINMAL, in
     * {@link Zeitwerte#brauchbareGrenzeZumTakt} - derselbe Satz, den der Konstruktor
     * fordert; hier wird er auf den roh gelesenen Zahlen gefragt, damit geklagt und
     * zurueckgefallen wird, statt den Konstruktor werfen zu lassen.
     *
     * <p>Geprueft wird gegen den Takt AUS DER DATEI, denn mehr kennt dieser Leser nicht.
     * Beim Neuladen kann der LAUFENDE Takt ein anderer sein (er wird nur beim Start
     * gelesen); dagegen prueft {@link Wirtschaftsstand#uebernimm} ein zweites Mal und laesst
     * die alte Grenze stehen.
     *
     * @param taktSekunden der Takt, wie er aus derselben Datei gelesen wurde - schon mit
     *                     seinem eigenen Rueckfall, also immer ein brauchbarer Wert
     */
    private static long untaetigMinuten(ConfigurationSection wurzel, long taktSekunden,
                                        List<String> klagen, List<String> bericht) {
        String pfad = Zeitwerte.PFAD_UNTAETIG;
        Long gelesen = ganzeZahl(wurzel, pfad, Zeitwerte.VORGABE_UNTAETIG_MINUTEN, klagen,
                bericht);
        if (gelesen == null) {
            return Zeitwerte.VORGABE_UNTAETIG_MINUTEN;
        }
        if (!Zeitwerte.brauchbareUntaetigkeit(gelesen)) {
            klagen.add(pfad + " ist " + gelesen + " - verworfen. Erlaubt sind 0 bis "
                    + Zeitwerte.LAENGSTE_UNTAETIGKEIT_MINUTEN + " Minuten; 0 heisst"
                    + " ausdruecklich, dass Abwesenheit mitzaehlt. "
                    + esBleibt(Zeitwerte.VORGABE_UNTAETIG_MINUTEN));
            return Zeitwerte.VORGABE_UNTAETIG_MINUTEN;
        }
        if (!Zeitwerte.brauchbareGrenzeZumTakt(taktSekunden, gelesen)) {
            // Der Rueckfall ist hier IMMER gueltig, und das ist nachgerechnet: Die Vorgabe
            // sind 10 Minuten, also 600 Sekunden, und das deckt auch den laengsten
            // erlaubten Takt (600 s). Es braucht also keine zweite Rettung.
            klagen.add(pfad + " ist " + gelesen + " - verworfen. Zu einem Takt von "
                    + taktSekunden + " s ist das zu kurz: Die Grenze ist eine STUFE und"
                    + " kein Schnitt, also faellt der GANZE Takt weg, sobald sie reisst -"
                    + " auch die aktiv gespielte Zeit darin, und zwar ohne Protokollzeile. "
                    + esBleibt(Zeitwerte.VORGABE_UNTAETIG_MINUTEN) + " Zu diesem Takt"
                    + " passen mindestens " + Math.ceilDiv(taktSekunden, 60L) + " Minuten;"
                    + " 0 schaltet die Regel ganz ab, oder " + Zeitwerte.PFAD_TAKT
                    + " kuerzen.");
            return Zeitwerte.VORGABE_UNTAETIG_MINUTEN;
        }
        if (gelesen == 0L) {
            bericht.add(pfad + " ist 0 - Abwesenheit zaehlt mit. Wer ueber Nacht im"
                    + " Startbildschirm stehen bleibt, sammelt Spielzeit.");
        }
        return gelesen;
    }

    /**
     * Ein Ja oder Nein, roh gelesen und am TYP geprueft - oder {@code null}.
     *
     * <p>Dieselbe Form wie {@link #ganzeZahl} daneben, und aus demselben Grund: Bukkits
     * {@code getBoolean} gibt fuer jedes andere Wort stillschweigend ein {@code false}
     * zurueck. Das waere eine Regel, die der Betreiber eingeschaltet glaubt, weil er
     * {@code an: ja} getippt hat - und YAML kennt dieses Wort nicht.
     *
     * <p><b>{@link Freistadtliste} und {@link Angelliste} haben eigene Fassungen</b>, und
     * das ist Absicht, nicht Nachlaessigkeit: Jene melden eine ABWEICHUNG mit einem Satz,
     * der nur fuer ihre Sache stimmt ("die Regel wirkt hier NICHT"). Hier bleibt der
     * Bericht beim Aufrufer - diese Methode prueft nur, was dasteht.
     */
    static Boolean jaNein(ConfigurationSection wurzel, String pfad, boolean vorgabe,
                          List<String> klagen, List<String> bericht) {
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            bericht.add(fehltText(pfad, String.valueOf(vorgabe)));
            return null;
        }
        if (!(roh instanceof Boolean wert)) {
            klagen.add(pfad + " ist kein Ja oder Nein (" + wieGetippt(roh)
                    + ") - verworfen. " + esBleibt(String.valueOf(vorgabe))
                    + " YAML kennt nur true und false; aus jedem anderen Wort liest"
                    + " getBoolean stillschweigend ein false.");
            return null;
        }
        return wert;
    }

    /**
     * Roh lesen und am TYP pruefen - oder {@code null}, wenn daraus keine Zahl wird.
     *
     * <p>Am Typ und nicht am Nachkommarest: YAML macht aus {@code 25.000} eine 25.0, und
     * die ist ganzzahlig. Gemeint waren 25000 - die Kommentare dieser Datei schreiben
     * Tausender selbst mit Punkt. Eine Fliesskommazahl entsteht in YAML nur dort, wo ein
     * Punkt oder ein Exponent steht; als Betrag war sie nie gemeint.
     */
    static Long ganzeZahl(ConfigurationSection wurzel, String pfad, long vorgabe,
                          List<String> klagen, List<String> bericht) {
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            bericht.add(fehltText(pfad, String.valueOf(vorgabe)));
            return null;
        }
        if (!(roh instanceof Number zahl)) {
            klagen.add(pfad + " ist keine Zahl (" + wieGetippt(roh) + ") - verworfen. "
                    + esBleibt(vorgabe) + " Anfuehrungszeichen machen aus einer Zahl Text,"
                    + " und getLong liest daraus stillschweigend eine 0.");
            return null;
        }
        double wert = zahl.doubleValue();
        if (zahl instanceof Double || zahl instanceof Float || wert != Math.floor(wert)) {
            klagen.add(pfad + " ist keine ganze Zahl (" + roh + ") - verworfen. "
                    + esBleibt(vorgabe) + " Ein Punkt trennt in YAML keine Tausender,"
                    + " sondern die Nachkommastellen: aus 25.000 wird 25.");
            return null;
        }
        return zahl.longValue();
    }

    /**
     * Was statt des verworfenen Wertes gilt - in einem Satz, der auf BEIDEN Wegen stimmt.
     *
     * <p>Vorher stand hier "Es gilt 25000". Beim Start war das richtig, beim Neuladen
     * nicht: Dort bleibt der laufende Wert stehen, und der kann 40.000 sein. Dann
     * widersprachen sich zwei Zeilen derselben Antwort. Dieser Leser weiss nicht, was
     * gerade gilt - er kennt nur die Datei und die Vorgabe -, also sagt er es auch nicht.
     * Was gilt, sagt der Aufrufer: beim Start die Rechenprobe, beim Neuladen die Zeile
     * "Es gilt unveraendert weiter".
     */
    static String esBleibt(long vorgabe) {
        return esBleibt(String.valueOf(vorgabe));
    }

    /** Dasselbe fuer einen Wert, der keine Zahl ist - die Zone. */
    static String esBleibt(String vorgabe) {
        // Was der LESER tut, nicht was auf dem Server laeuft [08.12.2026, Probeserver]: "der
        // bisher galt" war falsch, sobald sich die Vorgabe geaendert hatte (20000 lief, die
        // Vorgabe war 0). Beim Neuladen lehnt das Plugin mit einer Klage ohnehin alles ab.
        return "Statt dessen nimmt der Leser die Vorgabe (ausgeliefert: " + vorgabe + ").";
    }

    /**
     * Den gelesenen Wert so zeigen, wie er in der Datei steht.
     *
     * <p>Ein Text in Anfuehrungszeichen kam im Protokoll als {@code (10000)} an - also
     * genau so, wie eine Zahl aussieht. Der Unterschied, um den die ganze Klage geht,
     * war damit unsichtbar.
     */
    static String wieGetippt(Object roh) {
        return roh instanceof String text ? "\"" + text + "\"" : String.valueOf(roh);
    }

    /**
     * Eine Zeile, die das Plugin mitbringt und die Datei nicht hat.
     *
     * <p>Zwei Saetze, und zwar genau nach {@link Wirtschaftsstand#NUR_BEIM_START} getrennt:
     * <ul>
     *   <li>Ein NEULADBARER Schluessel bekommt wieder "es gilt 4". Das ist richtig und auf
     *       beiden Wegen: Beim Start wirkt der Rueckfall, beim Neuladen wird er uebernommen.
     *       Eine Zeit lang stand hier fuer alle neun nur, was ausgeliefert ist - damit
     *       erfuhr der Betreiber bei fehlendem {@code parzellen.hoechstzahl} in der ganzen
     *       Antwort nicht mehr, welche Hoechstzahl gilt: {@code uebernimm} nennt nur
     *       GEAENDERTE Zeilen, und im Block darunter steht die Hoechstzahl nicht.</li>
     *   <li>Ein Schluessel aus {@code NUR_BEIM_START} bekommt kein "gilt". Dort wird gelesen
     *       und gemeldet, aber NICHT uebernommen - es gilt weiter der Wert vom Start, und
     *       welcher das ist, weiss dieser Leser nicht. Er verweist auf den Block, der es
     *       weiss. Derselbe Grund wie bei {@link #esBleibt}.</li>
     * </ul>
     *
     * @param wert der ausgelieferte Wert - fuer einen neuladbaren Schluessel zugleich der,
     *             der gilt
     */
    static String fehltText(String pfad, String wert) {
        String nachsatz = " Eine vorhandene Datei wird beim Update nie ueberschrieben; die"
                + " Zeile muss von Hand hinein, sonst ist der Wert nicht einstellbar.";
        if (NUR_BEIM_START_WELTEN.contains(pfad)) {
            return pfad + " steht nicht in deiner config.yml - ausgeliefert ist " + wert
                    + ". Diese Zeile wird nur beim Start gelesen; ein /freimarken"
                    + " neuladen verschiebt keine Welt. Bis zum naechsten Start"
                    + " bleibt es bei der Welt, die beim Start gelesen wurde."
                    + nachsatz;
        }
        if (Wirtschaftsstand.NUR_BEIM_START.contains(pfad)) {
            return pfad + " steht nicht in deiner config.yml - ausgeliefert ist " + wert
                    + ". Diese Zeile wird ohnehin nur beim Start gelesen; was der Server"
                    + " JETZT benutzt, steht im Block \"Nur beim Start gelesen\"."
                    + nachsatz;
        }
        return pfad + " steht nicht in deiner config.yml - es gilt " + wert + "."
                + nachsatz;
    }

    /**
     * Uebernimmt ein Neuladen diesen Schluessel nicht?
     *
     * <p>Die EINE Frage fuer beide Satzbauer: {@link #fehltText} fuer den einzelnen
     * Schluessel und {@link #fehlendeZeilen} fuer die Sammelzeile eines Abschnitts.
     * Zweimal gefragt wichen die zwei eines Tages ab, und dann behauptete die Sammelzeile
     * eine Geltung, die die Zeile darunter bestritt - genau das ist am 20.11.2026 in drei
     * Lesern gefunden worden.
     */
    static boolean nurBeimStart(String pfad) {
        return Wirtschaftsstand.NUR_BEIM_START.contains(pfad)
                || NUR_BEIM_START_WELTEN.contains(pfad);
    }

    /**
     * Die Sammelzeile eines Abschnitts: wie viele seiner Zeilen in der Datei fehlen.
     *
     * <p>Diese Zeile nennt ALLE fehlenden Schluessel auf einmal - und darf darum nur
     * behaupten, was fuer jeden einzelnen davon stimmt. Fuer einen neuladbaren Schluessel
     * ist "dafuer gelten die Vorgaben" auf beiden Wegen richtig: Beim Start wirkt der
     * Rueckfall, beim Neuladen wird er uebernommen. Fuer einen aus
     * {@link #nurBeimStart} ist er beim Neuladen falsch, denn dort bleibt der Wert vom
     * Start stehen - und welcher das ist, weiss dieser Leser nicht.
     *
     * <p>Gefunden am 20.11.2026 in Freistadtliste, Inselliste und Wolkenliste: Alle drei
     * zaehlen ihren Weltschluessel mit und hingen die Behauptung an die Sammelzeile.
     * Dieselbe Lehre stand seit dem 02.11. zwei Dateien weiter -
     * {@link #nenneFehlende} hat den Satz "Sie gelten aus den Vorgaben des Plugins"
     * deswegen schon einmal verloren. Fuenf weitere Leser benutzen den Helfer ohne
     * Aenderung an ihrer Zeile: Sie zaehlen heute keinen solchen Schluessel, und wer dort
     * morgen einen eintraegt, bekommt den richtigen Satz von selbst.
     *
     * <p>Kein Satz haengt an der ANZAHL der Ausnahmen: Eine Grammatik, die bei einem
     * Schluessel anders lautet als bei zwei, ist eine zweite Zeile, die niemand prueft.
     *
     * <p>Und kein Zweig, der einen solchen Schluessel NENNT, benutzt das Wort "gilt" oder
     * "gelten" - auch nicht in einem Nebensatz, der es gleich wieder einschraenkt. Das
     * haelt {@code WirtschaftslisteTest.keineGeltungsbehauptung} ueber die Wortfamilie,
     * und das ist genau richtig: Wer die Zeile querliest, nimmt die Behauptung mit und
     * die Ausnahme nicht.
     *
     * @param bereich der Abschnitt im Genitiv, wie er in der Zeile steht - etwa
     *                "der Freistaedte"
     */
    static String fehlendeZeilen(List<String> fehlen, int gesamt, String bereich) {
        List<String> nurStart = fehlen.stream().filter(Wirtschaftsliste::nurBeimStart)
                .toList();
        String zeile = fehlen.size() + " von " + gesamt + " Zeilen " + bereich
                + " fehlen in deiner config.yml: " + String.join(", ", fehlen) + ".";
        String nurStartSatz = " Was dort fehlt, wird nur beim Start gelesen, und es"
                + " bleibt bei dem Wert, der bisher galt.";
        if (nurStart.isEmpty()) {
            return zeile + " Dafuer gelten die Vorgaben des Programms.";
        }
        if (nurStart.size() == fehlen.size()) {
            return zeile + nurStartSatz;
        }
        return zeile + " Die uebrigen fallen auf die Vorgaben des Programms"
                + " zurueck - ausgenommen davon: " + String.join(", ", nurStart) + "."
                + nurStartSatz;
    }

    /** Der Name der Einstellungsdatei - einmal, damit kein zweiter Name entsteht. */
    static final String DATEI = "config.yml";

    /**
     * Ob die Einstellungsdatei ueberhaupt gelesen werden kann - die Luecke, die kein
     * Pfad in dieser Klasse sieht.
     *
     * <p>{@code reloadConfig()} verschluckt jeden Lesefehler: Bei kaputtem YAML loggt
     * Bukkit selbst eine Zeile und liefert eine LEERE Konfiguration, bei fehlender Datei
     * schweigt es ganz. Danach haengt es die Vorgaben aus der Jar an - und weil
     * {@code get} auf die Vorgabe zurueckfaellt, liest dieser Leser brav lauter
     * ausgelieferte Werte, findet nichts zu klagen und meldet Erfolg. Aus einem
     * Tabulator in der Datei wurde so ein gruenes "Uebernommen: grundpreis
     * 200000 -&gt; 25000" - und ein zu billiger Preis macht Mark, die nur eine
     * Ruecksicherung des ganzen Servers zurueckholt.
     *
     * <p>Deshalb wird die Datei hier ein zweites Mal geladen, ohne Vorgaben und mit
     * gesehener Ausnahme. Das kostet eine Dateiarbeit je Neuladen und ist der einzige
     * Weg, "Datei unlesbar" von "Datei leer" zu trennen.
     *
     * @param ordner der Datenordner des Plugins
     * @return die Meldung im Klartext, oder {@code null}, wenn die Datei gelesen wurde
     */
    static String lesefehler(File ordner) {
        File datei = new File(ordner, DATEI);
        if (!datei.isFile()) {
            return DATEI + " liegt nicht in " + ordner.getPath() + " - ohne Datei liefert"
                    + " Bukkit stumm die ausgelieferten Werte, und die waeren hier als"
                    + " deine gemeldet.";
        }
        try {
            new YamlConfiguration().load(datei);
            return null;
        } catch (IOException | InvalidConfigurationException fehler) {
            // SnakeYAML nennt die Quelle 'reader' - wer das liest, sucht nach einer Datei
            // dieses Namens. Die Zeilennummer darin ist das Brauchbare an der Meldung.
            return DATEI + " ist nicht lesbar: "
                    + String.join(" ", String.valueOf(fehler.getMessage())
                            .lines().map(String::trim).toList())
                            .replace("'reader'", DATEI)
                    + " - solange das so ist, kennt der Server deine Werte nicht.";
        }
    }

    /**
     * Nennt jede Zeile, die das Plugin mitbringt, die aber in der Datei des Betreibers
     * nicht steht.
     *
     * <p>Am 02.11.2026 gemessen: Auf dem Probeserver fehlten 16 von 42 Schluesseln, und
     * alle wirkten trotzdem - {@code get} fuer einen einzelnen Schluessel holt die Vorgabe
     * stumm aus der Jar. Genau das ist die Falle: Was der Betreiber nicht sieht, kann er
     * nicht aendern, und Plan 12a.6 verlangt, dass alles Anpassbare anpassbar ist. Kein
     * Grund zur Klage - es wirkt ja das Richtige - aber einer, es zu lesen.
     *
     * <p>Diese Zeile nennt ALLE fehlenden Schluessel auf einmal und behauptet deshalb von
     * KEINEM, dass er gelte. Hier stand "Sie gelten aus den Vorgaben des Plugins", und das
     * war fuer {@code zeit.zone} und {@code zeit.takt-sekunden} beim Neuladen falsch: In
     * derselben Antwort stand zwei Zeilen tiefer "zeit.zone: es gilt weiter
     * America/New_York", also zwei verschiedene Tagesgrenzen. Was fuer den einzelnen
     * Schluessel gilt, sagt {@link #fehltText} - dort ist es je Schluessel entschieden und
     * nicht fuer alle neun zusammen geraten.
     */
    private static void nenneFehlende(ConfigurationSection wurzel, List<String> bericht) {
        List<String> fehlen = new ArrayList<>();
        for (String pfad : SCHLUESSEL) {
            if (!wurzel.contains(pfad, true)) {
                fehlen.add(pfad);
            }
        }
        if (!fehlen.isEmpty()) {
            bericht.add(fehlen.size() + " von " + SCHLUESSEL.size() + " Wirtschaftszeilen"
                    + " stehen nicht in deiner config.yml: " + String.join(", ", fehlen)
                    + ". Sichtbar und aenderbar sind sie erst, wenn sie in der Datei"
                    + " stehen; was das Plugin ohne die Zeile mitbringt, nennt die eigene"
                    + " Zeile zu jedem Schluessel.");
        }
    }
}
