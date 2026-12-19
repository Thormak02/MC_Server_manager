package de.freimarken.paper;

import de.freimarken.kern.Bedingungsart;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Muenzwerte;
import de.freimarken.kern.Wechselwerte;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.bukkit.FireworkEffect;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Unterabschnitt {@code muenzhaus.kosmetik} - Posten fuer Posten, dazu die Werte
 * fuer Anzeige, Laufspur, Feuerwerk und Karte (Plan 15 Zeile 18a).
 *
 * <p>Nach demselben Muster wie {@link Muenzliste}: reine Dateiarbeit, gesammelte KLAGEN
 * statt Ausnahmen, alles roh gelesen und am Typ abgelehnt. <b>Ein kaputter Posten faellt
 * GANZ weg</b>, die uebrigen gelten - ein Posten, dem eine Farbe fehlt, ist ein anderer
 * Posten.
 *
 * <p><b>Hier wird geprueft, ob ein Name im SPIEL gilt</b>: die sechzehn Namensfarben, die
 * Partikel und die Feuerwerksformen dieses Servers. Der Kern prueft nur die Form und kennt
 * kein Bukkit. Gemessen am 02.12.2026 gegen {@code paper-api-26.3.build.231-stable}, ohne
 * Server: {@code Particle.valueOf}, {@code getDataType}, {@code FireworkEffect.Type} und
 * die sechzehn Farbnamen ({@link Farbtafel#istFarbname}) gehen alle - eine Naht dafuer
 * braucht es nicht.
 *
 * <p><b>Ein gemeinsamer Namensraum mit dem Katalog</b>: Steht ein Schluessel auch unter
 * {@code muenzhaus.katalog}, faellt der KOSMETIKPOSTEN weg. Der Katalog ist aelter, und
 * sein Posten hat vielleicht schon Kaeufer.
 *
 * <p><b>Fehlt der ganze Unterabschnitt</b> - auf jedem Server, dessen {@code config.yml}
 * aelter ist als die Kosmetik -, gelten die Vorgaben ohne eine Zeile je Schluessel: Die
 * Sammelzeile von {@link Muenzliste} nennt ihn, und die Rechenprobe sagt, was gilt.
 * Siebzehn Saetze zu einer Tatsache waeren eine Wand.
 */
final class Kosmetikliste {

    /**
     * Die Feuerwerksformen in der Schreibung von Minecraft - und ihr Typ in Bukkit.
     *
     * <p>Eine feste Zuordnung und kein {@code valueOf}: Bukkit nennt sie {@code BALL} und
     * {@code BALL_LARGE}, Minecraft {@code small_ball} und {@code large_ball}. Der Betreiber
     * soll die Woerter schreiben, die er aus dem Spiel kennt. In fester Reihenfolge, weil
     * die Klage sie aufzaehlt.
     */
    static final Map<String, FireworkEffect.Type> FEUERWERKSFORMEN = formen();

    /** Der Abschnitt mit den Welten - derselbe, den das Plugin vor den Welten liest. */
    private static final String WELTEN = "welten";

    /**
     * Die Teile unter {@code muenzhaus.kosmetik}, die ein Abschnitt sein muessen - aus den
     * Pfaden ihrer Zeilen gerechnet und nicht abgeschrieben. Die Posten fehlen hier: Ihr
     * Leser klagt schon selbst ueber "keine Liste von Posten".
     */
    private static final List<String> TEILE = List.of(
            elternpfad(Kosmetikwerte.PFAD_ANZEIGE_CHAT),
            elternpfad(Kosmetikwerte.PFAD_SPUR_ABSTAND),
            elternpfad(Kosmetikwerte.PFAD_FEUERWERK_PAUSE),
            elternpfad(Kosmetikwerte.PFAD_KARTE_AN),
            elternpfad(Kosmetikwerte.PFAD_PFEILSPUR_ANZAHL),
            elternpfad(Kosmetikwerte.PFAD_FLUGSPUR_ANZAHL),
            elternpfad(Kosmetikwerte.PFAD_REITSPUR_ANZAHL),
            elternpfad(Kosmetikwerte.PFAD_AURA_ANZAHL));

    /** Was in der Datei stand - und woran es gehapert hat. */
    record Ergebnis(Kosmetikwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Kosmetikliste() {
    }

    /**
     * Der ganze Unterabschnitt {@code muenzhaus.kosmetik}.
     *
     * @param wurzel  die ganze Konfiguration, darf {@code null} sein
     * @param katalog die Schluessel des Katalogs, der GILT - gegen sie wird der Namensraum
     *                geprueft, auch fuer die ausgelieferten Posten
     * @param kurs    die gelesenen Kurse der Wechselstube, fuer die Rechenprobe
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel, Set<String> katalog,
                                     Wechselwerte kurs) {
        return ausKonfiguration(wurzel, katalog, kurs, java.time.LocalDate.now());
    }

    /**
     * Wie oben, mit dem Tag, fuer den die Rechenprobe "gerade gueltig" zaehlt [09.12.2026,
     * A4 Befund 3] - hereingegeben, damit keine Probe an der Tageszeit haengt.
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel, Set<String> katalog,
                                     Wechselwerte kurs, java.time.LocalDate heute) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Kosmetikwerte vorgabe = Kosmetikwerte.VORGABE;
        Set<String> bekannte = bekannteWelten(wurzel);

        List<Kosmetikposten> posten;
        Kosmetikwerte.Anzeige anzeige;
        Kosmetikwerte.Spurwerte spur;
        Kosmetikwerte.Feuerwerkwerte feuerwerk;
        Kosmetikwerte.Kartenwerte karte;
        Kosmetikwerte.Pfeilspurwerte pfeilspur = vorgabe.pfeilspur();
        Kosmetikwerte.Flugspurwerte flugspur = vorgabe.flugspur();
        Kosmetikwerte.Reitspurwerte reitspur = vorgabe.reitspur();
        Kosmetikwerte.Aurawerte aura = vorgabe.aura();
        boolean abWerk = wurzel == null || !wurzel.contains(Kosmetikwerte.PFAD_KOSMETIK, true);
        if (!abWerk && keinAbschnitt(wurzel, Kosmetikwerte.PFAD_KOSMETIK,
                " Wer keine Kosmetik verkaufen will, schreibt darunter posten: {}.",
                "die ausgelieferte Kosmetik", klagen)) {
            // Getippt, aber kein Abschnitt: Klage - und dann wie ab Werk.
            abWerk = true;
        }
        if (abWerk) {
            // Der ganze Unterabschnitt fehlt. Die Werte ab Werk gehen trotzdem durch
            // dieselben Riegel wie getippte - der Namensraum und die Welten -, nur sagt es
            // der BERICHT und keine Klage: Getippt hat sie niemand, und eine Klage
            // verhinderte jedes Neuladen.
            posten = ohneKatalog(vorgabe.posten(), katalog, bericht);
            anzeige = vorgabe.anzeige();
            spur = new Kosmetikwerte.Spurwerte(vorgabe.spur().abstandMs(),
                    vorgabe.spur().sichtweite(), vorgabe.spur().anzahl(),
                    vorgabeWelten(Kosmetikwerte.PFAD_SPUR_WELTEN, vorgabe.spur().welten(),
                            bekannte, bericht));
            feuerwerk = new Kosmetikwerte.Feuerwerkwerte(
                    vorgabe.feuerwerk().verzoegerungTicks(),
                    vorgabe.feuerwerk().pauseMinuten(),
                    vorgabe.feuerwerk().abstandSekunden(),
                    vorgabeWelten(Kosmetikwerte.PFAD_FEUERWERK_WELTEN,
                            vorgabe.feuerwerk().welten(), bekannte, bericht));
            karte = vorgabe.karte();
        } else {
            // Ein Teil, der kein Abschnitt ist ("laufspur: aus"), fehlt fuer die Zeilen
            // darunter - es gilt also seine Vorgabe. Die Klage sagt, warum.
            for (String teil : TEILE) {
                keinAbschnitt(wurzel, teil, "", "die ausgelieferten Werte", klagen);
            }
            List<Kosmetikposten> getippt = posten(wurzel, klagen, bericht);
            posten = getippt == null ? ohneKatalog(vorgabe.posten(), katalog, bericht)
                    : ohneKatalog(getippt, katalog, klagen);
            if (getippt != null) {
                fehlende(vorgabe.posten(), getippt).ifPresent(bericht::add);
            }
            anzeige = new Kosmetikwerte.Anzeige(
                    jaNein(wurzel, Kosmetikwerte.PFAD_ANZEIGE_CHAT, vorgabe.anzeige().chat(),
                            klagen, bericht),
                    jaNein(wurzel, Kosmetikwerte.PFAD_ANZEIGE_TABLISTE,
                            vorgabe.anzeige().tabliste(), klagen, bericht),
                    jaNein(wurzel, Kosmetikwerte.PFAD_ANZEIGE_KOPF, vorgabe.anzeige().kopf(),
                            klagen, bericht));
            spur = new Kosmetikwerte.Spurwerte(
                    zahl(wurzel, Kosmetikwerte.PFAD_SPUR_ABSTAND, vorgabe.spur().abstandMs(),
                            Kosmetikwerte.SPUR_ABSTAND_VON, Kosmetikwerte.SPUR_ABSTAND_BIS,
                            "Millisekunden", klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_SPUR_SICHTWEITE,
                            vorgabe.spur().sichtweite(), Kosmetikwerte.SPUR_SICHTWEITE_VON,
                            Kosmetikwerte.SPUR_SICHTWEITE_BIS, "Bloecke", klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_SPUR_ANZAHL, vorgabe.spur().anzahl(),
                            Kosmetikwerte.SPUR_ANZAHL_VON, Kosmetikwerte.SPUR_ANZAHL_BIS,
                            "Partikel je Spur", klagen, bericht),
                    welten(wurzel, Kosmetikwerte.PFAD_SPUR_WELTEN, "die Laufspur",
                            vorgabe.spur().welten(), bekannte, klagen, bericht));
            feuerwerk = new Kosmetikwerte.Feuerwerkwerte(
                    zahl(wurzel, Kosmetikwerte.PFAD_FEUERWERK_VERZOEGERUNG,
                            vorgabe.feuerwerk().verzoegerungTicks(),
                            Kosmetikwerte.FEUERWERK_VERZOEGERUNG_VON,
                            Kosmetikwerte.FEUERWERK_VERZOEGERUNG_BIS, "Ticks - darunter"
                                    + " zuendete es, bevor die Ankunftswache den Spieler"
                                    + " heimholt", klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_FEUERWERK_PAUSE,
                            vorgabe.feuerwerk().pauseMinuten(),
                            Kosmetikwerte.FEUERWERK_PAUSE_VON,
                            Kosmetikwerte.FEUERWERK_PAUSE_BIS, "Minuten", klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_FEUERWERK_ABSTAND,
                            vorgabe.feuerwerk().abstandSekunden(),
                            Kosmetikwerte.FEUERWERK_ABSTAND_VON,
                            Kosmetikwerte.FEUERWERK_ABSTAND_BIS, "Sekunden", klagen, bericht),
                    welten(wurzel, Kosmetikwerte.PFAD_FEUERWERK_WELTEN, "das Feuerwerk",
                            vorgabe.feuerwerk().welten(), bekannte, klagen, bericht));
            karte = new Kosmetikwerte.Kartenwerte(
                    jaNein(wurzel, Kosmetikwerte.PFAD_KARTE_AN, vorgabe.karte().an(), klagen,
                            bericht),
                    farbe(wurzel, Kosmetikwerte.PFAD_KARTE_FARBE,
                            vorgabe.karte().vorgabefarbe(), klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_KARTE_DECKKRAFT,
                            vorgabe.karte().deckkraftProzent(), Kosmetikwerte.KARTE_PROZENT_VON,
                            Kosmetikwerte.KARTE_PROZENT_BIS, "Prozent", klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_KARTE_LINIE,
                            vorgabe.karte().linieProzent(), Kosmetikwerte.KARTE_PROZENT_VON,
                            Kosmetikwerte.KARTE_PROZENT_BIS, "Prozent", klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_KARTE_BANNER,
                            vorgabe.karte().bannerGroesse(), Kosmetikwerte.KARTE_BANNER_VON,
                            Kosmetikwerte.KARTE_BANNER_BIS, "fach", klagen, bericht));
            pfeilspur = new Kosmetikwerte.Pfeilspurwerte(
                    zahl(wurzel, Kosmetikwerte.PFAD_PFEILSPUR_ANZAHL, pfeilspur.anzahl(),
                            Kosmetikwerte.SPUR_ANZAHL_VON, Kosmetikwerte.SPUR_ANZAHL_BIS,
                            "Partikel je Takt", klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_PFEILSPUR_TAKT, pfeilspur.taktTicks(),
                            Kosmetikwerte.SPURTAKT_VON, Kosmetikwerte.SPURTAKT_BIS, "Ticks",
                            klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_PFEILSPUR_HOECHSTENS,
                            pfeilspur.hoechstensTicks(), Kosmetikwerte.PFEIL_HOECHSTENS_VON,
                            Kosmetikwerte.PFEIL_HOECHSTENS_BIS, "Ticks", klagen, bericht));
            flugspur = new Kosmetikwerte.Flugspurwerte(
                    zahl(wurzel, Kosmetikwerte.PFAD_FLUGSPUR_ANZAHL, flugspur.anzahl(),
                            Kosmetikwerte.SPUR_ANZAHL_VON, Kosmetikwerte.SPUR_ANZAHL_BIS,
                            "Partikel je Takt", klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_FLUGSPUR_TAKT, flugspur.taktTicks(),
                            Kosmetikwerte.SPURTAKT_VON, Kosmetikwerte.SPURTAKT_BIS, "Ticks",
                            klagen, bericht),
                    weg(wurzel, Kosmetikwerte.PFAD_FLUGSPUR_MINDESTWEG, flugspur.mindestweg(),
                            klagen, bericht));
            reitspur = new Kosmetikwerte.Reitspurwerte(
                    zahl(wurzel, Kosmetikwerte.PFAD_REITSPUR_ANZAHL, reitspur.anzahl(),
                            Kosmetikwerte.SPUR_ANZAHL_VON, Kosmetikwerte.SPUR_ANZAHL_BIS,
                            "Partikel je Takt", klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_REITSPUR_TAKT, reitspur.taktTicks(),
                            Kosmetikwerte.SPURTAKT_VON, Kosmetikwerte.SPURTAKT_BIS, "Ticks",
                            klagen, bericht),
                    weg(wurzel, Kosmetikwerte.PFAD_REITSPUR_MINDESTWEG, reitspur.mindestweg(),
                            klagen, bericht),
                    jaNein(wurzel, Kosmetikwerte.PFAD_REITSPUR_IN_RENNEN, reitspur.inRennen(),
                            klagen, bericht),
                    reittiere(wurzel, reitspur.reittiere(), klagen, bericht));
            // DIE AURA IM STAND [18.12.2026, R55 A55]: dieselben Riegel wie die Spuren.
            aura = new Kosmetikwerte.Aurawerte(
                    zahl(wurzel, Kosmetikwerte.PFAD_AURA_ANZAHL, aura.anzahl(),
                            Kosmetikwerte.SPUR_ANZAHL_VON, Kosmetikwerte.SPUR_ANZAHL_BIS,
                            "Partikel je Takt", klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_AURA_TAKT, aura.taktTicks(),
                            Kosmetikwerte.SPURTAKT_VON, Kosmetikwerte.SPURTAKT_BIS, "Ticks",
                            klagen, bericht),
                    zahl(wurzel, Kosmetikwerte.PFAD_AURA_STILLSTAND, aura.stillstandMs(),
                            Kosmetikwerte.AURA_STILLSTAND_VON, Kosmetikwerte.AURA_STILLSTAND_BIS,
                            "Millisekunden", klagen, bericht));
        }

        // DIE POSTENGRENZE AUS DER DATEI [R49 A]: Was darueber steht, faellt von HINTEN weg -
        // mit einer Klage, die jeden Namen nennt. Frueher verwarf ein Posten zu viel die
        // GANZE Liste (Kosmetikwerte:630), und mit ihr jeden Titel eines Spielers.
        int grenze = abWerk ? Kosmetikwerte.POSTENGRENZE_VORGABE
                : zahl(wurzel, Kosmetikwerte.PFAD_HOECHSTENS_POSTEN,
                        Kosmetikwerte.POSTENGRENZE_VORGABE, 1, Kosmetikwerte.HOECHSTE_POSTENZAHL,
                        "Posten", klagen, bericht);
        if (posten.size() > grenze) {
            List<String> weg = new ArrayList<>();
            for (Kosmetikposten zuviel : posten.subList(grenze, posten.size())) {
                weg.add(zuviel.schluessel());
            }
            klagen.add(Kosmetikwerte.PFAD_POSTEN + ": " + posten.size() + " Posten, erlaubt sind "
                    + grenze + " (" + Kosmetikwerte.PFAD_HOECHSTENS_POSTEN + "). Es fallen die"
                    + " letzten " + weg.size() + " weg: " + String.join(", ", weg)
                    + ". Die uebrigen gelten.");
            posten = List.copyOf(posten.subList(0, grenze));
        }
        Kosmetikwerte werte;
        try {
            werte = new Kosmetikwerte(posten, anzeige, spur, feuerwerk, karte, pfeilspur,
                    flugspur, reitspur, aura);
        } catch (IllegalArgumentException unbrauchbar) {
            // Der Leser wirft NIE, der record sehr wohl. Hierher kommt nur, was die Posten
            // ZUSAMMEN verletzen koennen: zwei Namen, die erst klein geschrieben gleich sind
            // (zu viele schneidet die Postengrenze oben schon ab [R49 A]).
            klagen.add(Kosmetikwerte.PFAD_POSTEN + ": " + unbrauchbar.getMessage()
                    + " Die ganze Postenliste ist verworfen; es gelten die ausgelieferten"
                    + " Posten.");
            werte = new Kosmetikwerte(ohneKatalog(vorgabe.posten(), katalog, bericht),
                    anzeige, spur, feuerwerk, karte, pfeilspur, flugspur, reitspur, aura);
        }
        bericht.add(rechenprobe(werte, kurs) + saison(werte, heute));
        bericht.add(betrieb(werte));
        return new Ergebnis(werte, klagen, bericht);
    }

    /**
     * Der Hinweis auf Posten der Vorgabe, die in der Datei fehlen [08.12.2026, Rest A2] -
     * leer, wenn keiner fehlt.
     *
     * <p>Ein Hinweis und keine Klage, und angelegt wird nichts: Ein Betreiber darf einen
     * Posten absichtlich streichen. Ein Bestandsserver mit alter Datei sieht so aber, dass
     * neue Posten (Saison, Spuren) bei ihm nicht zu kaufen sind.
     */
    static Optional<String> fehlende(List<Kosmetikposten> vorgabe,
                                     List<Kosmetikposten> getippt) {
        Set<String> da = new LinkedHashSet<>();
        for (Kosmetikposten eines : getippt) {
            da.add(eines.schluessel().toLowerCase(Locale.ROOT));
        }
        List<String> fehlen = new ArrayList<>();
        for (Kosmetikposten eines : vorgabe) {
            if (!da.contains(eines.schluessel().toLowerCase(Locale.ROOT))) {
                fehlen.add(eines.schluessel());
            }
        }
        if (fehlen.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("Kosmetik: Die Vorgabe kennt " + fehlen.size() + " Posten, die in"
                + " der config fehlen: " + String.join(", ", fehlen) + ". Sie sind nicht zu"
                + " kaufen; angelegt wird nichts (der Installer ergaenzt sie).");
    }

    /**
     * Die Zeile, die die Posten im Zusammenhang nennt - je Art die Zahl, dazu der billigste
     * und der teuerste in BEIDEN Waehrungen.
     *
     * <p>Dieselbe Schranke wie beim Katalog: Sie ist die einzige gegen den Preis, der im
     * erlaubten Bereich liegt und trotzdem falsch ist.
     */
    static String rechenprobe(Kosmetikwerte werte, Wechselwerte kurs) {
        if (werte.posten().isEmpty()) {
            return "Kosmetik: keine Posten - im Muenzhaus gibt es keine Kosmetik zu kaufen.";
        }
        List<String> jeArt = new ArrayList<>();
        for (Kosmetikart art : Kosmetikart.values()) {
            long zahl = werte.posten().stream().filter(eines -> eines.art() == art).count();
            if (zahl > 0) {
                jeArt.add(art.schluessel() + " " + zahl);
            }
        }
        // Die Preisspanne nur ueber das, was VERKAUFT wird: Ein Posten nur als Belohnung
        // hat keinen Preis, und eine "0" als billigster zeigte eine Ware, die es nicht gibt.
        List<String> belohnungen = new ArrayList<>();
        Kosmetikposten billigster = null;
        Kosmetikposten teuerster = null;
        for (Kosmetikposten eines : werte.posten()) {
            if (eines.nurBelohnung()) {
                belohnungen.add(eines.schluessel());
                continue;
            }
            if (billigster == null || eines.preis() < billigster.preis()) {
                billigster = eines;
            }
            if (teuerster == null || eines.preis() > teuerster.preis()) {
                teuerster = eines;
            }
        }
        String kopf = "Kosmetik: " + werte.posten().size() + " Posten (je Art: "
                + String.join(", ", jeArt) + ")";
        String nurBelohnung = belohnungen.isEmpty() ? ""
                : " Nur als Belohnung: " + String.join(", ", belohnungen) + ".";
        if (billigster == null) {
            return kopf + ", keiner davon zu kaufen." + nurBelohnung;
        }
        return kopf + " von " + Muenzliste.preisText(billigster.preis(), kurs) + " bis "
                + Muenzliste.preisText(teuerster.preis(), kurs) + "; der teuerste ist "
                + teuerster.schluessel() + "." + nurBelohnung;
    }

    /**
     * Der Saisonteil der Rechenprobe [09.12.2026, A4 Befund 3]: welche Posten nur in
     * bestimmten Monaten verkauft werden, mit ihren Monaten in der Reihenfolge der Datei, und
     * wie viele davon am Tag {@code heute} zu kaufen sind. Ohne Saisonposten ein eigener
     * kurzer Satz - sonst saehe der Betreiber nicht, ob die Zeile ueberhaupt gezaehlt hat.
     */
    static String saison(Kosmetikwerte werte, java.time.LocalDate heute) {
        List<String> namen = new ArrayList<>();
        int gerade = 0;
        for (Kosmetikposten eines : werte.posten()) {
            if (eines.ganzjaehrig()) {
                continue;
            }
            List<String> monate = new ArrayList<>();
            eines.monate().forEach(monat -> monate.add(String.valueOf(monat)));
            namen.add(eines.schluessel() + " " + String.join("/", monate));
            if (eines.kaufbarAm(heute)) {
                gerade++;
            }
        }
        if (werte.posten().isEmpty()) {
            return "";
        }
        if (namen.isEmpty()) {
            return " Saison: keine Posten, alle das ganze Jahr.";
        }
        return " Saison: " + namen.size() + " Posten (" + String.join(", ", namen)
                + "), gerade gueltig: " + gerade + ".";
    }

    /**
     * Die Zeile mit den Werten des Betriebs - je Teil die Zahlen, wie sie gelten.
     *
     * <p>Eine Zahl, die niemand im Zusammenhang liest, faellt beim Vertippen nicht auf:
     * "alle 15 ms" sieht man, {@code abstand-ms: 15} nicht.
     */
    static String betrieb(Kosmetikwerte werte) {
        var anzeige = werte.anzeige();
        var spur = werte.spur();
        var feuerwerk = werte.feuerwerk();
        var karte = werte.karte();
        return "Kosmetik im Betrieb: Titel und Namensfarbe im Chat " + jaNein(anzeige.chat())
                + ", in der Tabliste " + jaNein(anzeige.tabliste()) + ", ueber dem Kopf "
                + jaNein(anzeige.kopf()) + "; Laufspur alle " + spur.abstandMs() + " ms mit "
                + spur.anzahl() + " Partikeln, sichtbar bis " + spur.sichtweite()
                + " Bloecke, " + weltenText(spur.welten()) + "; Feuerwerk "
                + feuerwerk.verzoegerungTicks() + " Ticks nach dem Beitritt, je Spieler"
                + " hoechstens alle " + feuerwerk.pauseMinuten() + " Minuten, fuer alle"
                + " hoechstens alle " + feuerwerk.abstandSekunden() + " Sekunden, "
                + weltenText(feuerwerk.welten()) + "; Karte "
                // [R4] AUS heisst auch: Stadtschmuck ist nicht zu kaufen (siehe
                // Kartenziel.stadtschmuckSichtbar). Die Zeile kommt beim Start UND nach
                // jedem Neuladen - dort sieht der Betreiber, dass sein Schalter so wirkt.
                + (karte.an() ? "an" : "AUS (Stadtschmuck ist nicht zu kaufen)")
                + ", Vorgabefarbe " + karte.vorgabefarbe() + ", Flaeche "
                + karte.deckkraftProzent() + " %, Rand " + karte.linieProzent()
                + " %, Banner " + karte.bannerGroesse() + "fach; Pfeilspur alle "
                + werte.pfeilspur().taktTicks() + " Ticks mit " + werte.pfeilspur().anzahl()
                + " Partikeln, hoechstens " + werte.pfeilspur().hoechstensTicks()
                + " Ticks je Pfeil; Flugspur alle " + werte.flugspur().taktTicks()
                + " Ticks mit " + werte.flugspur().anzahl() + " Partikeln ab "
                + werte.flugspur().mindestweg() + " Bloecken Weg; Reitspur alle "
                + werte.reitspur().taktTicks() + " Ticks mit " + werte.reitspur().anzahl()
                + " Partikeln ab " + werte.reitspur().mindestweg() + " Bloecken Weg, im Rennen "
                + jaNein(werte.reitspur().inRennen()) + ", auf "
                + werte.reitspur().reittiere().size() + " Reittierarten; Aura alle "
                + werte.aura().taktTicks() + " Ticks mit " + werte.aura().anzahl()
                + " Partikeln nach " + werte.aura().stillstandMs() + " ms Stillstand.";
    }

    /**
     * Ob ein Merkmal im SPIEL gilt - {@code null}, wenn ja, sonst der Grund.
     *
     * <p>Paketweit, weil die Probe jeden Zweig ohne Datei erreichen soll.
     */
    static String imSpielUnbrauchbar(Kosmetikposten.Merkmal merkmal) {
        return switch (merkmal) {
            case Kosmetikposten.Titel _ -> null;
            case Kosmetikposten.Namensfarbe farbe -> !Farbtafel.istFarbname(farbe.name())
                    ? "Die Namensfarbe \"" + farbe.name() + "\" gibt es nicht."
                    + " Erlaubt sind nur die sechzehn benannten Farben ("
                    + String.join(", ", Farbtafel.farbnamen()) + "), denn die Teamfarbe"
                    + " ueber dem Kopf kennt keine andere - auch keine wie #rrggbb." : null;
            case Kosmetikposten.Chatfarbe farbe -> farbe.farbe().startsWith("#")
                    || Farbtafel.istFarbname(farbe.farbe()) ? null
                    : "Die Chatfarbe \"" + farbe.farbe() + "\" gibt es nicht. Erlaubt sind"
                    + " eine Farbe wie \"#9fd3ff\" oder einer der sechzehn Namen ("
                    + String.join(", ", Farbtafel.farbnamen()) + ").";
            case Kosmetikposten.Laufspur spur -> partikel(spur);
            case Kosmetikposten.Feuerwerk feuerwerk ->
                    FEUERWERKSFORMEN.containsKey(feuerwerk.form()) ? null
                            : "Die Feuerwerksform \"" + feuerwerk.form() + "\" gibt es nicht."
                            + " Es gibt: " + String.join(", ", FEUERWERKSFORMEN.keySet())
                            + ".";
            case Kosmetikposten.Stadtbanner _ -> null;
            case Kosmetikposten.Kartenfarbe _ -> null;
            case Kosmetikposten.Pferdefarbe farbe -> farbe.farbe().startsWith("#")
                    || Farbtafel.istFarbname(farbe.farbe()) ? null
                    : "Die Pferdefarbe \"" + farbe.farbe() + "\" gibt es nicht. Erlaubt sind"
                    + " eine Farbe wie \"#9fd3ff\" oder einer der sechzehn Namen ("
                    + String.join(", ", Farbtafel.farbnamen()) + ").";
            case Kosmetikposten.Haustierart tier -> Haustier.typ(tier.tier()).isPresent() ? null
                    : "Das Haustier \"" + tier.tier() + "\" kennt dieser Server nicht als"
                    + " zuechtbares Tier.";
            case Kosmetikposten.Heimatplatz _ -> null;
        };
    }

    /** Ein Partikel, den dieser Server kennt und den die Datei beschreiben kann. */
    static String partikel(Kosmetikposten.Laufspur spur) {
        Particle partikel;
        try {
            partikel = Particle.valueOf(spur.partikel().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unbekannt) {
            return "Den Partikel \"" + spur.partikel() + "\" kennt dieser Server nicht. Die"
                    + " Namen stehen in Minecraft unter /particle, ohne minecraft: davor.";
        }
        if (partikel == Particle.DUST) {
            return spur.farbe().isPresent() ? null : "Der Partikel dust braucht eine "
                    + Kosmetikwerte.SCHLUESSEL_FARBE + " wie \"#ff7a1a\" - ohne sie waere"
                    + " er unsichtbar.";
        }
        if (partikel.getDataType() != Void.class) {
            return "Der Partikel \"" + spur.partikel() + "\" braucht Angaben, die diese Datei"
                    + " nicht beschreiben kann. Erlaubt sind Partikel ohne Angaben und dust"
                    + " mit einer " + Kosmetikwerte.SCHLUESSEL_FARBE + ".";
        }
        if (spur.farbe().isPresent()) {
            return "Der Partikel \"" + spur.partikel() + "\" hat keine Farbe - die Zeile "
                    + Kosmetikwerte.SCHLUESSEL_FARBE + " wirkte nie. Eine Farbe kennt nur"
                    + " dust.";
        }
        return null;
    }

    /**
     * Die Posten aus der Datei - oder {@code null}, wenn die Vorgabe gilt.
     *
     * <p>Wie beim Katalog: Abschnitt fehlt heisst Vorgabe plus Bericht; Abschnitt ist keine
     * Tabelle heisst Klage plus Vorgabe; ein LEERER Abschnitt GILT - wer alles herausnimmt,
     * will keine Kosmetik verkaufen.
     */
    private static List<Kosmetikposten> posten(ConfigurationSection wurzel,
                                               List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(Kosmetikwerte.PFAD_POSTEN, true)) {
            bericht.add(Wirtschaftsliste.fehltText(Kosmetikwerte.PFAD_POSTEN,
                    Kosmetikwerte.VORGABE_POSTEN.size() + " Posten"));
            return null;
        }
        ConfigurationSection abschnitt =
                wurzel.getConfigurationSection(Kosmetikwerte.PFAD_POSTEN);
        if (abschnitt == null) {
            klagen.add(Kosmetikwerte.PFAD_POSTEN + " ist keine Liste von Posten ("
                    + Wirtschaftsliste.wieGetippt(wurzel.get(Kosmetikwerte.PFAD_POSTEN))
                    + ") - verworfen. Erwartet wird je Posten ein Abschnitt mit "
                    + Kosmetikwerte.SCHLUESSEL_ART + ": und " + Kosmetikwerte.SCHLUESSEL_PREIS
                    + ":. " + Wirtschaftsliste.esBleibt(
                            Kosmetikwerte.VORGABE_POSTEN.size() + " Posten"));
            return null;
        }
        List<Kosmetikposten> posten = new ArrayList<>();
        for (String name : abschnitt.getKeys(false)) {
            Kosmetikposten gelesen = einer(abschnitt, name, klagen);
            if (gelesen != null) {
                posten.add(gelesen);
            }
        }
        if (posten.isEmpty() && !abschnitt.getKeys(false).isEmpty()) {
            bericht.add(Kosmetikwerte.PFAD_POSTEN + ": kein einziger Posten war brauchbar -"
                    + " das Muenzhaus verkauft keine Kosmetik. Was schon gekauft ist, bleibt"
                    + " Besitz und erscheint wieder, sobald sein Posten wieder in der Datei"
                    + " steht.");
        }
        return posten;
    }

    /**
     * EIN Posten - oder {@code null}, wenn er wegfaellt.
     *
     * <p>Jede Klage nennt den vollen Pfad UND die Folge, wie beim Katalog.
     */
    private static Kosmetikposten einer(ConfigurationSection abschnitt, String name,
                                        List<String> klagen) {
        String pfad = Kosmetikwerte.PFAD_POSTEN + "." + name;
        String folge = " Dieser Posten faellt weg, die uebrigen gelten.";
        ConfigurationSection eintrag = abschnitt.getConfigurationSection(name);
        if (eintrag == null) {
            klagen.add(pfad + " ist kein Posten ("
                    + Wirtschaftsliste.wieGetippt(abschnitt.get(name))
                    + ") - erwartet wird ein Abschnitt mit " + Kosmetikwerte.SCHLUESSEL_ART
                    + ": und " + Kosmetikwerte.SCHLUESSEL_PREIS + ":." + folge);
            return null;
        }
        if (!Muenzwerte.brauchbarerSchluessel(name.trim().toLowerCase(Locale.ROOT))) {
            klagen.add(pfad + ": der Name taugt nicht. Erlaubt sind Kleinbuchstaben,"
                    + " Ziffern, Unterstrich und Bindestrich, hoechstens "
                    + Muenzwerte.HOECHSTE_SCHLUESSELLAENGE + " Zeichen, und beginnen muss"
                    + " er mit einem Buchstaben. Er steht in der sprache.yml, im getippten"
                    + " Befehl und in der Datenbank." + folge);
            return null;
        }
        Object rohArt = eintrag.get(Kosmetikwerte.SCHLUESSEL_ART);
        Optional<Kosmetikart> art = rohArt instanceof String wort
                ? Kosmetikart.ausSchluessel(wort) : Optional.empty();
        if (art.isEmpty()) {
            klagen.add(pfad + "." + Kosmetikwerte.SCHLUESSEL_ART + " ist "
                    + Wirtschaftsliste.wieGetippt(rohArt) + " - erwartet wird eine der"
                    + " Arten " + String.join(", ", artnamen()) + "." + folge);
            return null;
        }
        List<String> erlaubt = erlaubteSchluessel(art.get());
        for (String schluessel : eintrag.getKeys(false)) {
            if (!erlaubt.contains(schluessel)) {
                // Ein vertippter Schluessel oder einer, der zu einer anderen Art gehoert:
                // Er wirkte nie, und an der Datei saehe man das nicht. Ein Titel mit
                // "farbe:" waere ein Titel, den sein Betreiber fuer farbig haelt.
                klagen.add(pfad + "." + schluessel + " gehoert nicht zu einem Posten der"
                        + " Art " + art.get().schluessel() + " - erlaubt sind "
                        + String.join(", ", erlaubt) + "." + folge);
                return null;
            }
        }
        boolean nurBelohnung;
        boolean nurMitglied;
        try {
            nurBelohnung = schalter(eintrag, Kosmetikwerte.SCHLUESSEL_NUR_BELOHNUNG);
            nurMitglied = schalter(eintrag, Kosmetikwerte.SCHLUESSEL_NUR_MITGLIED);
        } catch (IllegalArgumentException unbrauchbar) {
            klagen.add(pfad + "." + unbrauchbar.getMessage() + folge);
            return null;
        }
        if (nurBelohnung && nurMitglied) {
            // [09.12.2026, C11] Eine Belohnung, die ohne Stufe nie zu sehen ist, waere ein
            // Fund, den der Finder nicht tragen darf.
            klagen.add(pfad + ": " + Kosmetikwerte.SCHLUESSEL_NUR_MITGLIED + " und "
                    + Kosmetikwerte.SCHLUESSEL_NUR_BELOHNUNG + " widersprechen sich - nimm"
                    + " eines heraus." + folge);
            return null;
        }
        Set<Integer> monate;
        try {
            monate = monate(eintrag);
        } catch (IllegalArgumentException unbrauchbar) {
            klagen.add(pfad + "." + Kosmetikwerte.SCHLUESSEL_MONATE + " " + unbrauchbar.getMessage()
                    + folge);
            return null;
        }
        Kosmetikposten posten;
        if (nurBelohnung) {
            // NUR ALS BELOHNUNG [05.12.2026]: Preis und Bedingungen wirkten nie, denn
            // verkauft wird er nicht. Wer sie trotzdem eintraegt, glaubt an einen Verkauf,
            // den es nicht gibt - das ist eine Klage wie bei jedem Schluessel, der nie
            // wirkt. Ebenso die Monate [08.12.2026, Nutzerentscheidung]: Verkauft wird er nie.
            for (String nieWirksam : List.of(Kosmetikwerte.SCHLUESSEL_PREIS,
                    Kosmetikwerte.SCHLUESSEL_BEDINGUNGEN, Kosmetikwerte.SCHLUESSEL_MONATE)) {
                if (eintrag.contains(nieWirksam, true)) {
                    klagen.add(pfad + "." + nieWirksam + " wirkt nie: Mit "
                            + Kosmetikwerte.SCHLUESSEL_NUR_BELOHNUNG + ": true wird der"
                            + " Posten nicht verkauft. Nimm die Zeile heraus." + folge);
                    return null;
                }
            }
            try {
                posten = Kosmetikposten.nurAlsBelohnung(name, art.get(),
                        merkmal(eintrag, art.get()), monate);
            } catch (IllegalArgumentException unbrauchbar) {
                klagen.add(pfad + ": " + unbrauchbar.getMessage() + folge);
                return null;
            }
        } else {
            Long preis = Muenzliste.preis(eintrag, pfad, klagen);
            if (preis == null) {
                return null;
            }
            Map<Bedingungsart, Long> bedingungen = Muenzliste.bedingungen(eintrag, pfad,
                    klagen);
            if (bedingungen == null) {
                return null;
            }
            try {
                posten = new Kosmetikposten(name, art.get(), preis, bedingungen,
                        merkmal(eintrag, art.get()), false, monate, nurMitglied);
            } catch (IllegalArgumentException unbrauchbar) {
                klagen.add(pfad + ": " + unbrauchbar.getMessage() + folge);
                return null;
            }
        }
        String warum = imSpielUnbrauchbar(posten.merkmal());
        if (warum != null) {
            klagen.add(pfad + ": " + warum + folge);
            return null;
        }
        return posten;
    }

    /** Das Merkmal eines Postens, roh gelesen - ein Wurf nennt, was fehlt. */
    private static Kosmetikposten.Merkmal merkmal(ConfigurationSection eintrag,
                                                  Kosmetikart art) {
        return switch (art) {
            case TITEL -> new Kosmetikposten.Titel();
            case NAMENSFARBE -> new Kosmetikposten.Namensfarbe(
                    text(eintrag, Kosmetikwerte.SCHLUESSEL_FARBE));
            case CHATFARBE -> new Kosmetikposten.Chatfarbe(
                    text(eintrag, Kosmetikwerte.SCHLUESSEL_FARBE));
            case LAUFSPUR, PFEILSPUR, FLUGSPUR, REITSPUR, AURA -> new Kosmetikposten.Laufspur(art,
                    text(eintrag, Kosmetikwerte.SCHLUESSEL_PARTIKEL),
                    eintrag.contains(Kosmetikwerte.SCHLUESSEL_FARBE, true)
                            ? Optional.of(text(eintrag, Kosmetikwerte.SCHLUESSEL_FARBE))
                            : Optional.empty());
            case FEUERWERK -> new Kosmetikposten.Feuerwerk(
                    text(eintrag, Kosmetikwerte.SCHLUESSEL_FORM),
                    texte(eintrag, Kosmetikwerte.SCHLUESSEL_FEUERWERKSFARBEN, true),
                    texte(eintrag, Kosmetikwerte.SCHLUESSEL_VERBLASSEN, false),
                    schalter(eintrag, Kosmetikwerte.SCHLUESSEL_FUNKELN),
                    schalter(eintrag, Kosmetikwerte.SCHLUESSEL_SCHWEIF));
            case STADTBANNER -> new Kosmetikposten.Stadtbanner(
                    text(eintrag, Kosmetikwerte.SCHLUESSEL_GRUND), zeichen(eintrag));
            case KARTENFARBE -> new Kosmetikposten.Kartenfarbe(
                    text(eintrag, Kosmetikwerte.SCHLUESSEL_FARBE));
            case PFERDEDECKE, PFERDENAMENSFARBE -> new Kosmetikposten.Pferdefarbe(art,
                    text(eintrag, Kosmetikwerte.SCHLUESSEL_FARBE));
            case HAUSTIER -> new Kosmetikposten.Haustierart(
                    text(eintrag, Kosmetikwerte.SCHLUESSEL_TIER));
            case HEIMATPLATZ -> new Kosmetikposten.Heimatplatz();
        };
    }

    /**
     * Die Monate eines Postens [08.12.2026, E9] - leer, wenn die Zeile fehlt (das ganze
     * Jahr), in der Reihenfolge der Datei. Ein Wurf nennt, was nicht stimmt.
     *
     * <p>Eine LEERE Liste ist eine Klage und nicht "das ganze Jahr": Wer {@code monate: []}
     * schreibt, hat die Monate vergessen und nicht das Jahr gemeint - das ganze Jahr heisst,
     * die Zeile herauszunehmen. Ein doppelter Monat ebenso: Er wirkte nie.
     */
    private static Set<Integer> monate(ConfigurationSection eintrag) {
        if (!eintrag.contains(Kosmetikwerte.SCHLUESSEL_MONATE, true)) {
            return Set.of();
        }
        List<?> roh = eintrag.getList(Kosmetikwerte.SCHLUESSEL_MONATE);
        if (roh == null) {
            throw new IllegalArgumentException("ist "
                    + Wirtschaftsliste.wieGetippt(eintrag.get(Kosmetikwerte.SCHLUESSEL_MONATE))
                    + " und keine Liste - erwartet wird etwa [12, 1].");
        }
        if (roh.isEmpty()) {
            throw new IllegalArgumentException("ist leer. Das ganze Jahr heisst: die Zeile"
                    + " herausnehmen; sonst die Monate als Zahlen, etwa [12, 1].");
        }
        Set<Integer> monate = new LinkedHashSet<>();
        for (Object eines : roh) {
            if (!(eines instanceof Integer monat) || monat < Kosmetikposten.MONAT_VON
                    || monat > Kosmetikposten.MONAT_BIS) {
                throw new IllegalArgumentException("nennt " + Wirtschaftsliste.wieGetippt(eines)
                        + " - erlaubt sind die Zahlen " + Kosmetikposten.MONAT_VON + " bis "
                        + Kosmetikposten.MONAT_BIS + ", etwa [12, 1] fuer Dezember und"
                        + " Januar.");
            }
            if (!monate.add(monat)) {
                throw new IllegalArgumentException("nennt den Monat " + monat
                        + " zweimal - er wirkte nur einmal.");
            }
        }
        return monate;
    }

    /** Welche Schluessel ein Posten dieser Art tragen darf - in der Reihenfolge der Datei. */
    static List<String> erlaubteSchluessel(Kosmetikart art) {
        List<String> erlaubt = new ArrayList<>(List.of(Kosmetikwerte.SCHLUESSEL_ART,
                Kosmetikwerte.SCHLUESSEL_PREIS, Kosmetikwerte.SCHLUESSEL_BEDINGUNGEN,
                Kosmetikwerte.SCHLUESSEL_NUR_BELOHNUNG, Kosmetikwerte.SCHLUESSEL_MONATE,
                Kosmetikwerte.SCHLUESSEL_NUR_MITGLIED));
        erlaubt.addAll(switch (art) {
            case TITEL -> List.of();
            case NAMENSFARBE, CHATFARBE, KARTENFARBE, PFERDEDECKE, PFERDENAMENSFARBE ->
                    List.of(Kosmetikwerte.SCHLUESSEL_FARBE);
            case LAUFSPUR, PFEILSPUR, FLUGSPUR, REITSPUR, AURA -> List.of(
                    Kosmetikwerte.SCHLUESSEL_PARTIKEL, Kosmetikwerte.SCHLUESSEL_FARBE);
            case FEUERWERK -> List.of(Kosmetikwerte.SCHLUESSEL_FORM,
                    Kosmetikwerte.SCHLUESSEL_FEUERWERKSFARBEN,
                    Kosmetikwerte.SCHLUESSEL_VERBLASSEN, Kosmetikwerte.SCHLUESSEL_FUNKELN,
                    Kosmetikwerte.SCHLUESSEL_SCHWEIF);
            case STADTBANNER -> List.of(Kosmetikwerte.SCHLUESSEL_GRUND,
                    Kosmetikwerte.SCHLUESSEL_ZEICHEN);
            case HAUSTIER -> List.of(Kosmetikwerte.SCHLUESSEL_TIER);
            case HEIMATPLATZ -> List.of();
        });
        return List.copyOf(erlaubt);
    }

    /**
     * Ein Text - oder ein Wurf, der sagt, warum keiner dasteht.
     *
     * <p>Der haeufigste Fehler steht im Satz: Eine Farbe wie {@code #9fd3ff} OHNE
     * Anfuehrungszeichen liest YAML ab der Raute als Kommentar, und der Schluessel ist leer.
     */
    private static String text(ConfigurationSection eintrag, String schluessel) {
        Object roh = eintrag.get(schluessel);
        if (roh == null) {
            throw new IllegalArgumentException(schluessel + " fehlt. Eine Farbe wie"
                    + " \"#9fd3ff\" braucht Anfuehrungszeichen - ohne sie liest YAML ab der"
                    + " Raute einen Kommentar.");
        }
        if (!(roh instanceof String wort)) {
            throw new IllegalArgumentException(schluessel + " ist "
                    + Wirtschaftsliste.wieGetippt(roh) + " und kein Text.");
        }
        return wort;
    }

    /** Eine Liste von Texten - leer, wenn sie fehlen darf und fehlt. */
    private static List<String> texte(ConfigurationSection eintrag, String schluessel,
                                      boolean pflicht) {
        if (!eintrag.contains(schluessel, true)) {
            if (pflicht) {
                throw new IllegalArgumentException(schluessel + " fehlt - erwartet wird eine"
                        + " Liste wie [\"#c6a15b\"].");
            }
            return List.of();
        }
        List<?> roh = eintrag.getList(schluessel);
        if (roh == null) {
            throw new IllegalArgumentException(schluessel + " ist "
                    + Wirtschaftsliste.wieGetippt(eintrag.get(schluessel))
                    + " und keine Liste - erwartet wird etwa [\"#c6a15b\"].");
        }
        List<String> texte = new ArrayList<>();
        for (Object eines : roh) {
            if (!(eines instanceof String wort)) {
                throw new IllegalArgumentException(schluessel + " enthaelt "
                        + Wirtschaftsliste.wieGetippt(eines) + " und das ist kein Text.");
            }
            texte.add(wort);
        }
        return texte;
    }

    /** Ein Ja oder Nein im Posten - fehlt es, heisst es nein. */
    private static boolean schalter(ConfigurationSection eintrag, String schluessel) {
        Object roh = eintrag.get(schluessel);
        if (roh == null) {
            return false;
        }
        if (!(roh instanceof Boolean wert)) {
            throw new IllegalArgumentException(schluessel + " ist "
                    + Wirtschaftsliste.wieGetippt(roh) + " und kein Ja oder Nein - YAML"
                    + " kennt nur true und false.");
        }
        return wert;
    }

    /** Die Zeichen eines Banners, je Zeile Form und Farbe. */
    private static List<Kosmetikposten.Zeichen> zeichen(ConfigurationSection eintrag) {
        List<Kosmetikposten.Zeichen> zeichen = new ArrayList<>();
        for (String zeile : texte(eintrag, Kosmetikwerte.SCHLUESSEL_ZEICHEN, true)) {
            zeichen.add(Kosmetikposten.Zeichen.ausText(zeile));
        }
        return zeichen;
    }

    /**
     * Nimmt jeden Posten heraus, dessen Schluessel auch im Katalog steht.
     *
     * @param wohin die Klagen fuer getippte Posten, der Bericht fuer die ausgelieferten -
     *              die hat niemand getippt, und eine Klage verhinderte jedes Neuladen
     */
    private static List<Kosmetikposten> ohneKatalog(List<Kosmetikposten> posten,
                                                    Set<String> katalog, List<String> wohin) {
        List<Kosmetikposten> uebrig = new ArrayList<>();
        for (Kosmetikposten eines : posten) {
            if (katalog.contains(eines.schluessel())) {
                wohin.add(Kosmetikwerte.PFAD_POSTEN + "." + eines.schluessel()
                        + " steht auch unter " + Muenzwerte.PFAD_KATALOG + "."
                        + eines.schluessel() + " - ein Name, zwei Waren: Der Befehl"
                        + " /mark muenzhaus kaufen " + eines.schluessel() + " und der Name in"
                        + " der sprache.yml gelten fuer beide. Der Kosmetikposten faellt weg,"
                        + " der Katalogposten bleibt.");
                continue;
            }
            uebrig.add(eines);
        }
        return uebrig;
    }

    /** Ein Ja oder Nein - fehlt es oder taugt es nicht, gilt die Vorgabe. */
    private static boolean jaNein(ConfigurationSection wurzel, String pfad, boolean vorgabe,
                                  List<String> klagen, List<String> bericht) {
        Boolean gelesen = Wirtschaftsliste.jaNein(wurzel, pfad, vorgabe, klagen, bericht);
        return gelesen == null ? vorgabe : gelesen;
    }

    /** Eine ganze Zahl in ihrem Bereich - fehlt sie oder taugt sie nicht, gilt die Vorgabe. */
    private static int zahl(ConfigurationSection wurzel, String pfad, int vorgabe, int von,
                            int bis, String einheit, List<String> klagen,
                            List<String> bericht) {
        Long gelesen = Wirtschaftsliste.ganzeZahl(wurzel, pfad, vorgabe, klagen, bericht);
        if (gelesen == null) {
            return vorgabe;
        }
        if (gelesen < von || gelesen > bis) {
            klagen.add(pfad + " ist " + gelesen + " - erwartet wird eine ganze Zahl von "
                    + von + " bis " + bis + " " + einheit + ". "
                    + Wirtschaftsliste.esBleibt(vorgabe));
            return vorgabe;
        }
        return gelesen.intValue();
    }

    /**
     * Ein Weg in Bloecken, auch mit Komma wie {@code 0.5} - fehlt er oder taugt er nicht, gilt
     * die Vorgabe [08.12.2026, E7].
     */
    private static double weg(ConfigurationSection wurzel, String pfad, double vorgabe,
                              List<String> klagen, List<String> bericht) {
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, String.valueOf(vorgabe)));
            return vorgabe;
        }
        if (!(roh instanceof Number zahl) || Double.isNaN(zahl.doubleValue())
                || zahl.doubleValue() < Kosmetikwerte.MINDESTWEG_VON
                || zahl.doubleValue() > Kosmetikwerte.MINDESTWEG_BIS) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet wird"
                    + " eine Zahl von " + Kosmetikwerte.MINDESTWEG_VON + " bis "
                    + Kosmetikwerte.MINDESTWEG_BIS + " Bloecke. "
                    + Wirtschaftsliste.esBleibt(String.valueOf(vorgabe)));
            return vorgabe;
        }
        return zahl.doubleValue();
    }

    /**
     * Die Reittiere der Reitspur - jedes muss ein Wesen des Spiels sein. Ein unbekanntes
     * wird beklagt und faellt weg; die anderen gelten [08.12.2026, E7].
     */
    private static Set<String> reittiere(ConfigurationSection wurzel, Set<String> vorgabe,
                                         List<String> klagen, List<String> bericht) {
        String pfad = Kosmetikwerte.PFAD_REITSPUR_REITTIERE;
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, "[" + String.join(", ", vorgabe)
                    + "]"));
            return vorgabe;
        }
        List<?> roh = wurzel.getList(pfad);
        if (roh == null) {
            klagen.add(pfad + " ist keine Liste (" + Wirtschaftsliste.wieGetippt(
                    wurzel.get(pfad)) + ") - verworfen. Erwartet wird eine Liste in eckigen"
                    + " Klammern, etwa [horse, camel]. "
                    + Wirtschaftsliste.esBleibt("[" + String.join(", ", vorgabe) + "]"));
            return vorgabe;
        }
        Set<String> namen = new LinkedHashSet<>();
        for (Object eintrag : roh) {
            String sauber = eintrag instanceof String name
                    ? name.trim().toLowerCase(Locale.ROOT) : "";
            if (sauber.startsWith("minecraft:")) {
                sauber = sauber.substring("minecraft:".length());
            }
            if (sauber.isEmpty() || !istWesen(sauber)) {
                klagen.add(pfad + ": " + Wirtschaftsliste.wieGetippt(eintrag)
                        + " ist kein Wesen des Spiels - uebersprungen. Erlaubt sind Namen"
                        + " aus /summon, etwa horse oder camel.");
                continue;
            }
            namen.add(sauber);
        }
        return namen;
    }

    /** Ob es ein Wesen dieses Namens gibt - ueber die Aufzaehlung, ohne Server. */
    static boolean istWesen(String name) {
        for (org.bukkit.entity.EntityType wesen : org.bukkit.entity.EntityType.values()) {
            if (wesen != org.bukkit.entity.EntityType.UNKNOWN
                    && wesen.name().toLowerCase(Locale.ROOT).equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Eine Farbe wie {@code #9aa5ab} - fehlt sie oder taugt sie nicht, gilt die Vorgabe. */
    private static String farbe(ConfigurationSection wurzel, String pfad, String vorgabe,
                                List<String> klagen, List<String> bericht) {
        Object roh = wurzel.get(pfad);
        if (roh == null) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, vorgabe));
            return vorgabe;
        }
        Optional<String> farbe = roh instanceof String wort
                ? Kosmetikposten.hexfarbe(wort) : Optional.empty();
        if (farbe.isEmpty()) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet wird"
                    + " eine Farbe wie \"#9aa5ab\", in Anfuehrungszeichen. "
                    + Wirtschaftsliste.esBleibt(vorgabe));
            return vorgabe;
        }
        return farbe.get();
    }

    /**
     * Die Welten eines Teils - jede muss ein Schluessel unter {@code welten:} sein.
     *
     * <p>Eine unbekannte Welt wird uebersprungen und beklagt: Sie ist eine Zeile, die nie
     * wirkt, und an der Datei sieht man das nicht. Eine LEERE Liste gilt und heisst "in
     * keiner Welt" - wer alles herausnimmt, will den Teil nirgends.
     */
    private static Set<String> welten(ConfigurationSection wurzel, String pfad, String was,
                                      Set<String> vorgabe, Set<String> bekannte,
                                      List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, "[" + String.join(", ", vorgabe)
                    + "]"));
            return vorgabeWelten(pfad, vorgabe, bekannte, bericht);
        }
        List<?> roh = wurzel.getList(pfad);
        if (roh == null) {
            klagen.add(pfad + " ist keine Liste (" + Wirtschaftsliste.wieGetippt(
                    wurzel.get(pfad)) + ") - verworfen. Erwartet wird eine Liste in eckigen"
                    + " Klammern, etwa [markstadt, altfurt]. "
                    + Wirtschaftsliste.esBleibt("[" + String.join(", ", vorgabe) + "]"));
            return vorgabeWelten(pfad, vorgabe, bekannte, bericht);
        }
        Set<String> namen = new LinkedHashSet<>();
        for (Object eintrag : roh) {
            if (!(eintrag instanceof String name) || name.isBlank()) {
                klagen.add(pfad + ": " + Wirtschaftsliste.wieGetippt(eintrag)
                        + " ist kein Weltname - uebersprungen.");
                continue;
            }
            String sauber = name.trim().toLowerCase(Locale.ROOT);
            if (bekannte == null || !bekannte.contains(sauber)) {
                klagen.add(pfad + ": Die Welt \"" + name + "\" steht nicht in " + WELTEN
                        + ": - uebersprungen. Eine Welt, die es nicht gibt, ist eine Zeile,"
                        + " die nie wirkt.");
                continue;
            }
            namen.add(sauber);
        }
        if (namen.isEmpty()) {
            bericht.add(pfad + " nennt keine Welt - " + was + " erscheint damit in KEINER"
                    + " Welt.");
        }
        return namen;
    }

    /**
     * Die Welten ab Werk, gegen {@code welten:} geprueft - eine fehlende im BERICHT.
     *
     * <p>Ohne den Abschnitt {@code welten:} bleibt die Vorgabe, wie sie ist: Dann gibt es
     * nichts, wogegen zu pruefen waere, und ein Name ohne Welt trifft ohnehin nie.
     */
    private static Set<String> vorgabeWelten(String pfad, Set<String> vorgabe,
                                             Set<String> bekannte, List<String> bericht) {
        if (bekannte == null) {
            return vorgabe;
        }
        Set<String> namen = new LinkedHashSet<>();
        for (String name : vorgabe) {
            if (bekannte.contains(name)) {
                namen.add(name);
            } else {
                bericht.add(pfad + ": Die ausgelieferte Welt \"" + name + "\" steht nicht in "
                        + WELTEN + ": - sie faellt weg.");
            }
        }
        return namen;
    }

    /** Die Weltnamen unter {@code welten:}, klein - oder {@code null} ohne den Abschnitt. */
    private static Set<String> bekannteWelten(ConfigurationSection wurzel) {
        ConfigurationSection abschnitt = wurzel == null ? null
                : wurzel.getConfigurationSection(WELTEN);
        if (abschnitt == null) {
            return null;
        }
        Set<String> namen = new LinkedHashSet<>();
        for (String name : abschnitt.getKeys(false)) {
            namen.add(name.trim().toLowerCase(Locale.ROOT));
        }
        return namen;
    }

    /** Welten im Bericht - "in markstadt, altfurt" oder "in KEINER Welt". */
    private static String weltenText(Set<String> welten) {
        return welten.isEmpty() ? "in KEINER Welt" : "in " + String.join(", ", welten);
    }

    private static String jaNein(boolean wert) {
        return wert ? "ja" : "nein";
    }

    /** Die Arten in der Reihenfolge der Aufzaehlung - fuer die Klage. */
    private static List<String> artnamen() {
        List<String> namen = new ArrayList<>();
        for (Kosmetikart art : Kosmetikart.values()) {
            namen.add(art.schluessel());
        }
        return namen;
    }

    private static Map<String, FireworkEffect.Type> formen() {
        Map<String, FireworkEffect.Type> formen = new LinkedHashMap<>();
        formen.put("small_ball", FireworkEffect.Type.BALL);
        formen.put("large_ball", FireworkEffect.Type.BALL_LARGE);
        formen.put("star", FireworkEffect.Type.STAR);
        formen.put("burst", FireworkEffect.Type.BURST);
        formen.put("creeper", FireworkEffect.Type.CREEPER);
        return java.util.Collections.unmodifiableMap(formen);
    }

    /**
     * Ob an diesem Pfad ein WERT steht, wo ein Abschnitt hingehoert - dann eine Klage.
     *
     * <p>Wie beim Katalog wird am TYP abgelehnt: {@code kosmetik: false} oder
     * {@code laufspur: aus} saehe sonst aus wie ein fehlender Abschnitt. Es gaelte still
     * die Vorgabe, im Bericht stuende je Zeile nur "steht nicht in deiner config.yml" -
     * und wer die Kosmetik so abschalten wollte, verkaufte weiter.
     *
     * @param wie    ein Satz, wie es richtig geht - leer, wenn es keinen eigenen braucht
     * @param bleibt was stattdessen gilt, fuer den Schluss der Klage
     */
    private static boolean keinAbschnitt(ConfigurationSection wurzel, String pfad, String wie,
                                         String bleibt, List<String> klagen) {
        if (!wurzel.contains(pfad, true) || wurzel.isConfigurationSection(pfad)) {
            return false;
        }
        klagen.add(pfad + " ist kein Abschnitt (" + Wirtschaftsliste.wieGetippt(
                wurzel.get(pfad)) + ") - verworfen. Darunter gehoeren eingerueckte Zeilen."
                + wie + " " + Wirtschaftsliste.esBleibt(bleibt));
        return true;
    }

    /** Der Pfad ohne seinen letzten Teil - aus {@code a.b.c} wird {@code a.b}. */
    private static String elternpfad(String pfad) {
        return pfad.substring(0, pfad.lastIndexOf('.'));
    }
}
