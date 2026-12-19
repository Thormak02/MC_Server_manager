package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Der Unterabschnitt {@code muenzhaus.kosmetik} - welche Kosmetik es gibt und wie sie im
 * Betrieb erscheint (Plan 15 Zeile 18a).
 *
 * <p><b>Was hier steht, ist Einstellung</b>: Preise, Farben, Partikel, Formen, Muster,
 * Grenzen und Welten. Im Programm stehen nur die Arten ({@link Kosmetikart}) und die Formen
 * der Banner ({@link Bannerform}), denn beides ist Mechanik.
 *
 * <p><b>Die Reihenfolge der Datei ist eine Aussage</b> und wird gehalten, darum eine LISTE:
 * So stehen die Posten auch auf der Tafel im Spiel.
 *
 * <p><b>Ein Posten, der aus der Datei verschwindet, wird niemandem genommen.</b> Was ein
 * Spieler besitzt, liegt in der {@link Kosmetikablage} unter seinem Schluessel; steht der
 * Schluessel hier nicht mehr, ist der Posten nur unsichtbar - und wieder da, sobald er
 * zurueck in der Datei steht.
 *
 * @param posten    die Posten in der Reihenfolge der Datei
 * @param anzeige   wo Titel und Namensfarbe erscheinen
 * @param spur      wie die Laufspur gezeichnet wird
 * @param feuerwerk wann das Beitrittsfeuerwerk zuendet
 * @param karte     wie die Freistaedte auf der Karte erscheinen
 * @param pfeilspur wie die Pfeilspur gezeichnet wird [08.12.2026, E7]
 * @param flugspur  wie die Flugspur gezeichnet wird
 * @param reitspur  wie die Reitspur gezeichnet wird
 * @param aura      wann und wie die Aura im Stand erscheint [18.12.2026, R55 A55]
 */
public record Kosmetikwerte(List<Kosmetikposten> posten, Anzeige anzeige, Spurwerte spur,
                            Feuerwerkwerte feuerwerk, Kartenwerte karte,
                            Pfeilspurwerte pfeilspur, Flugspurwerte flugspur,
                            Reitspurwerte reitspur, Aurawerte aura) {

    /** Der Unterabschnitt selbst - kein Wert, sondern der Ort, an dem die Werte stehen. */
    public static final String PFAD_KOSMETIK = "muenzhaus.kosmetik";
    /**
     * Wie viele Posten die Kosmetik hoechstens hat - DIE DATEI [R49 A, "alles variabel"]:
     * {@code muenzhaus.kosmetik.hoechstens-posten}. Mehr Posten fallen von hinten weg (mit
     * Klage, die sie nennt) - nie die ganze Liste.
     */
    public static final String PFAD_HOECHSTENS_POSTEN = PFAD_KOSMETIK + ".hoechstens-posten";
    /**
     * Die Postengrenze ab Werk [R49 A]: 100. Die Vorgabe hat 90 Posten (79 nach B48, dazu
     * die Titelleitern der Vanilla-Bosse 1/10/50 und der Dorfretter, und die Aura R55) - es
     * bleiben 10 Plaetze fuer eigene Posten des Betreibers. Das Kosmetik-Menue (R48) traegt
     * sie seitenweise.
     */
    public static final int POSTENGRENZE_VORGABE = 100;
    /**
     * Der Riegel UEBER der Datei [R49 A]: hoeher laesst sich hoechstens-posten nicht setzen -
     * ein vertippter Wert ("1000") soll keine Liste ohne Ende erlauben.
     */
    public static final int HOECHSTE_POSTENZAHL = 200;

    /** Die Posten - je Posten ein Abschnitt. */
    public static final String PFAD_POSTEN = PFAD_KOSMETIK + ".posten";

    /** Je Posten: die Art. */
    public static final String SCHLUESSEL_ART = "art";

    /** Je Posten: der Preis in Goldmark - an das Wort des Katalogs gebunden. */
    public static final String SCHLUESSEL_PREIS = Muenzwerte.SCHLUESSEL_PREIS;

    /** Je Posten: die Bedingungen, gemessen am Zahler - an das Wort des Katalogs gebunden. */
    public static final String SCHLUESSEL_BEDINGUNGEN = Muenzwerte.SCHLUESSEL_BEDINGUNGEN;

    /**
     * Die Kennung eines Postens, den es NUR ALS BELOHNUNG gibt - etwa fuer ein Fundstueck.
     * Mit {@code true} traegt der Posten weder Preis noch Bedingung.
     */
    public static final String SCHLUESSEL_NUR_BELOHNUNG = "nur-belohnung";

    /**
     * Ob ein Posten nur mit einer Mitgliedsstufe angelegt und gezeigt wird [09.12.2026, C11].
     * Fehlt er, {@code false}. Zusammen mit {@link #SCHLUESSEL_NUR_BELOHNUNG} eine Klage.
     */
    public static final String SCHLUESSEL_NUR_MITGLIED = "nur-mitglied";

    /**
     * In welchen Monaten ein Posten verkauft wird - eine Liste wie {@code [12, 1]}, jede Zahl
     * von 1 bis 12. Fehlt sie, das ganze Jahr. Gekauftes bleibt anlegbar [08.12.2026, E9].
     */
    public static final String SCHLUESSEL_MONATE = "monate";

    /** Namensfarbe, Chatfarbe, Kartenfarbe und die Farbe einer Laufspur. */
    public static final String SCHLUESSEL_FARBE = "farbe";

    /** Laufspur: der Partikel. */
    public static final String SCHLUESSEL_PARTIKEL = "partikel";

    /** Haustier: das Tier nach seinem Namen im Spiel [C15]. */
    public static final String SCHLUESSEL_TIER = "tier";

    /** Feuerwerk: die Form. */
    public static final String SCHLUESSEL_FORM = "form";

    /** Feuerwerk: die Farben. */
    public static final String SCHLUESSEL_FEUERWERKSFARBEN = "farben";

    /** Feuerwerk: die Farben zum Verblassen. */
    public static final String SCHLUESSEL_VERBLASSEN = "verblassen";

    /** Feuerwerk: ob es funkelt. */
    public static final String SCHLUESSEL_FUNKELN = "funkeln";

    /** Feuerwerk: ob es einen Schweif zieht. */
    public static final String SCHLUESSEL_SCHWEIF = "schweif";

    /** Stadtbanner: die Farbe des Grundes. */
    public static final String SCHLUESSEL_GRUND = "grund";

    /** Stadtbanner: die Zeichen, je Zeile Form und Farbe. */
    public static final String SCHLUESSEL_ZEICHEN = "zeichen";

    /** Ob Titel und Namensfarbe im Chat erscheinen. */
    public static final String PFAD_ANZEIGE_CHAT = PFAD_KOSMETIK + ".anzeige.chat";

    /** Ob Titel und Namensfarbe in der Tabliste erscheinen. */
    public static final String PFAD_ANZEIGE_TABLISTE = PFAD_KOSMETIK + ".anzeige.tabliste";

    /** Ob Titel und Namensfarbe ueber dem Kopf erscheinen. */
    public static final String PFAD_ANZEIGE_KOPF = PFAD_KOSMETIK + ".anzeige.kopf";

    /** Laufspur: wie viele Millisekunden zwischen zwei Spuren eines Spielers liegen. */
    public static final String PFAD_SPUR_ABSTAND = PFAD_KOSMETIK + ".laufspur.abstand-ms";

    /** Laufspur: bis zu welcher Entfernung andere die Spur sehen, in Bloecken. */
    public static final String PFAD_SPUR_SICHTWEITE = PFAD_KOSMETIK + ".laufspur.sichtweite";

    /** Laufspur: wie viele Partikel je Spur. */
    public static final String PFAD_SPUR_ANZAHL = PFAD_KOSMETIK + ".laufspur.anzahl";

    /** Laufspur: in welchen Welten. */
    public static final String PFAD_SPUR_WELTEN = PFAD_KOSMETIK + ".laufspur.welten";

    // DIE DREI NEUEN SPUREN [08.12.2026, E7]. Sichtweite und Welten teilen sie mit der
    // Laufspur (laufspur.sichtweite, laufspur.welten) - eine Spur, die in einer Welt
    // erscheint, in der die andere schweigt, waere eine zweite Antwort auf dieselbe Frage.

    /** Pfeilspur: wie viele Partikel je Takt. */
    public static final String PFAD_PFEILSPUR_ANZAHL = PFAD_KOSMETIK + ".pfeilspur.anzahl";

    /** Pfeilspur: alle wie viele Ticks gezeichnet wird. */
    public static final String PFAD_PFEILSPUR_TAKT = PFAD_KOSMETIK + ".pfeilspur.takt-ticks";

    /** Pfeilspur: wie viele Ticks ein Geschoss hoechstens verfolgt wird. */
    public static final String PFAD_PFEILSPUR_HOECHSTENS =
            PFAD_KOSMETIK + ".pfeilspur.hoechstens-ticks";

    /** Flugspur: wie viele Partikel je Takt. */
    public static final String PFAD_FLUGSPUR_ANZAHL = PFAD_KOSMETIK + ".flugspur.anzahl";

    /** Flugspur: alle wie viele Ticks gezeichnet wird. */
    public static final String PFAD_FLUGSPUR_TAKT = PFAD_KOSMETIK + ".flugspur.takt-ticks";

    /** Flugspur: wie weit er seit der letzten gezeichneten Spur gekommen sein muss. */
    public static final String PFAD_FLUGSPUR_MINDESTWEG = PFAD_KOSMETIK + ".flugspur.mindestweg";

    /** Reitspur: wie viele Partikel je Takt. */
    public static final String PFAD_REITSPUR_ANZAHL = PFAD_KOSMETIK + ".reitspur.anzahl";

    /** Reitspur: alle wie viele Ticks gezeichnet wird. */
    public static final String PFAD_REITSPUR_TAKT = PFAD_KOSMETIK + ".reitspur.takt-ticks";

    /** Reitspur: wie weit er seit der letzten gezeichneten Spur gekommen sein muss. */
    public static final String PFAD_REITSPUR_MINDESTWEG = PFAD_KOSMETIK + ".reitspur.mindestweg";

    /** Reitspur: ob sie auch waehrend eines Rennens erscheint. */
    public static final String PFAD_REITSPUR_IN_RENNEN = PFAD_KOSMETIK + ".reitspur.in-rennen";

    /** Reitspur: auf welchen Tieren - Namen aus /summon, ohne minecraft: davor. */
    public static final String PFAD_REITSPUR_REITTIERE = PFAD_KOSMETIK + ".reitspur.reittiere";

    // DIE AURA IM STAND [18.12.2026, R55 A55]. Sichtweite und Welten teilt sie ebenso mit
    // der Laufspur - aus demselben Grund wie die drei Spuren oben.

    /** Aura: wie viele Partikel je Takt - sie stehen im Kreis um den Spieler. */
    public static final String PFAD_AURA_ANZAHL = PFAD_KOSMETIK + ".aura.anzahl";

    /** Aura: alle wie viele Ticks gezeichnet wird. */
    public static final String PFAD_AURA_TAKT = PFAD_KOSMETIK + ".aura.takt-ticks";

    /** Aura: wie viele Millisekunden er still stehen muss, bevor sie erscheint. */
    public static final String PFAD_AURA_STILLSTAND = PFAD_KOSMETIK + ".aura.stillstand-ms";

    /** Pfeil-, Flug-, Reitspur und Aura: wenigstens ein Takt-Tick. */
    public static final int SPURTAKT_VON = 1;

    /** Pfeil-, Flug-, Reitspur und Aura: hoechstens eine Sekunde zwischen zwei Takten. */
    public static final int SPURTAKT_BIS = 20;

    /** Aura: kein Warten - dann erscheint sie beim ersten Takt, der ihn still sieht. */
    public static final int AURA_STILLSTAND_VON = 0;

    /** Aura: hoechstens zehn Sekunden Warten - laenger merkt niemand mehr, dass sie kommt. */
    public static final int AURA_STILLSTAND_BIS = 10_000;

    /** Pfeilspur: wenigstens eine Sekunde Verfolgung. */
    public static final int PFEIL_HOECHSTENS_VON = 20;

    /** Pfeilspur: hoechstens zwanzig Sekunden - ein Pfeil, der so lange fliegt, faellt. */
    public static final int PFEIL_HOECHSTENS_BIS = 400;

    /** Flug- und Reitspur: kein Mindestweg - dann auch im Stehen. */
    public static final double MINDESTWEG_VON = 0.0;

    /** Flug- und Reitspur: hoechstens fuenf Bloecke je Takt. */
    public static final double MINDESTWEG_BIS = 5.0;

    /** Feuerwerk: wie viele Ticks nach dem Beitritt es zuendet. */
    public static final String PFAD_FEUERWERK_VERZOEGERUNG =
            PFAD_KOSMETIK + ".feuerwerk.verzoegerung-ticks";

    /** Feuerwerk: wie viele Minuten je Spieler zwischen zwei Feuerwerken liegen. */
    public static final String PFAD_FEUERWERK_PAUSE =
            PFAD_KOSMETIK + ".feuerwerk.pause-minuten";

    /** Feuerwerk: wie viele Sekunden zwischen zwei Feuerwerken aller Spieler liegen. */
    public static final String PFAD_FEUERWERK_ABSTAND =
            PFAD_KOSMETIK + ".feuerwerk.abstand-sekunden";

    /** Feuerwerk: in welchen Welten. */
    public static final String PFAD_FEUERWERK_WELTEN = PFAD_KOSMETIK + ".feuerwerk.welten";

    /** Karte: ob die Freistaedte auf der Karte erscheinen. */
    public static final String PFAD_KARTE_AN = PFAD_KOSMETIK + ".karte.an";

    /** Karte: die Flaechenfarbe einer Stadt ohne gekaufte Kartenfarbe. */
    public static final String PFAD_KARTE_FARBE = PFAD_KOSMETIK + ".karte.vorgabe-farbe";

    /** Karte: wie deckend die Flaeche ist, in Prozent. */
    public static final String PFAD_KARTE_DECKKRAFT = PFAD_KOSMETIK + ".karte.deckkraft";

    /** Karte: wie deckend der Rand ist, in Prozent. */
    public static final String PFAD_KARTE_LINIE = PFAD_KOSMETIK + ".karte.linie";

    /** Karte: um wie viel das Bannerbild vergroessert wird. */
    public static final String PFAD_KARTE_BANNER = PFAD_KOSMETIK + ".karte.banner-groesse";

    /** Laufspur: der kleinste Abstand - darunter ist eine Spur eine Wolke. */
    public static final int SPUR_ABSTAND_VON = 50;

    /** Laufspur: der groesste Abstand - darueber ist eine Spur keine mehr. */
    public static final int SPUR_ABSTAND_BIS = 2000;

    /** Laufspur: die kleinste Sichtweite. */
    public static final int SPUR_SICHTWEITE_VON = 8;

    /**
     * Laufspur: die groesste Sichtweite - 32 Bloecke [R3, K6-Fund 1].
     *
     * <p>Mehr geht nicht, ohne die Spur zu ERZWINGEN: Ein Partikel ohne {@code force}
     * schickt der Server nur bis 32 Bloecke, und auch der Client zeichnet ihn weiter weg
     * nicht. Die Spur bleibt ungezwungen ({@code Effekthand}), damit die
     * Partikeleinstellung des Spielers gilt - wer wenige will, bekommt auch hier wenige.
     * Eine hoehere Grenze waere eine Zusage, die nichts einloest.
     */
    public static final int SPUR_SICHTWEITE_BIS = 32;

    /** Laufspur: wenigstens ein Partikel je Spur. */
    public static final int SPUR_ANZAHL_VON = 1;

    /** Laufspur: hoechstens zehn - mehr ist Last und keine schoenere Spur. */
    public static final int SPUR_ANZAHL_BIS = 10;

    /**
     * Feuerwerk: die kleinste Verzoegerung.
     *
     * <p>Zwei und nicht null: Die Ankunftswache holt einen Spieler einen Tick nach dem
     * Beitritt heim, und ein Feuerwerk davor zuendete am Ort, an dem er gar nicht bleibt.
     */
    public static final int FEUERWERK_VERZOEGERUNG_VON = 2;

    /** Feuerwerk: die groesste Verzoegerung, zehn Sekunden. */
    public static final int FEUERWERK_VERZOEGERUNG_BIS = 200;

    /** Feuerwerk: die kleinste Pause je Spieler - 0 heisst bei jedem Beitritt. */
    public static final int FEUERWERK_PAUSE_VON = 0;

    /** Feuerwerk: die groesste Pause je Spieler, ein Tag. */
    public static final int FEUERWERK_PAUSE_BIS = 1440;

    /** Feuerwerk: der kleinste Abstand aller Feuerwerke - 0 heisst keiner. */
    public static final int FEUERWERK_ABSTAND_VON = 0;

    /** Feuerwerk: der groesste Abstand aller Feuerwerke, eine Minute. */
    public static final int FEUERWERK_ABSTAND_BIS = 60;

    /** Karte: kleinste Deckkraft von Flaeche und Rand, in Prozent. */
    public static final int KARTE_PROZENT_VON = 0;

    /** Karte: groesste Deckkraft von Flaeche und Rand, in Prozent. */
    public static final int KARTE_PROZENT_BIS = 100;

    /** Karte: kleinste Vergroesserung des Bannerbildes. */
    public static final int KARTE_BANNER_VON = 1;

    /** Karte: groesste Vergroesserung - ein Bild von 80 mal 160 Punkten. */
    public static final int KARTE_BANNER_BIS = 4;

    /**
     * Wo Titel und Namensfarbe erscheinen.
     *
     * <p>Je Ort ein Schalter, damit ein Betreiber mit einem eigenen Chat- oder Tablisten-
     * Plugin genau diesen Ort abschalten kann und die anderen behaelt.
     *
     * @param chat     vor der eigenen Nachricht
     * @param tabliste in der Liste der Anwesenden
     * @param kopf     ueber dem Kopf
     */
    public record Anzeige(boolean chat, boolean tabliste, boolean kopf) {
    }

    /**
     * Wie eine Laufspur gezeichnet wird.
     *
     * @param abstandMs  Millisekunden zwischen zwei Spuren eines Spielers
     * @param sichtweite bis zu welcher Entfernung andere sie sehen, in Bloecken
     * @param anzahl     Partikel je Spur
     * @param welten     die NAMEN der Welten aus {@code welten:} - leer heisst in keiner
     */
    public record Spurwerte(int abstandMs, int sichtweite, int anzahl, Set<String> welten) {

        public Spurwerte {
            bereich(PFAD_SPUR_ABSTAND, abstandMs, SPUR_ABSTAND_VON, SPUR_ABSTAND_BIS);
            bereich(PFAD_SPUR_SICHTWEITE, sichtweite, SPUR_SICHTWEITE_VON,
                    SPUR_SICHTWEITE_BIS);
            bereich(PFAD_SPUR_ANZAHL, anzahl, SPUR_ANZAHL_VON, SPUR_ANZAHL_BIS);
            welten = weltnamen(PFAD_SPUR_WELTEN, welten);
        }
    }

    /**
     * Wie eine Pfeilspur gezeichnet wird [08.12.2026, E7].
     *
     * @param anzahl          Partikel je Takt
     * @param taktTicks       alle wie viele Ticks
     * @param hoechstensTicks wie lange ein Geschoss hoechstens verfolgt wird
     */
    public record Pfeilspurwerte(int anzahl, int taktTicks, int hoechstensTicks) {

        public Pfeilspurwerte {
            bereich(PFAD_PFEILSPUR_ANZAHL, anzahl, SPUR_ANZAHL_VON, SPUR_ANZAHL_BIS);
            bereich(PFAD_PFEILSPUR_TAKT, taktTicks, SPURTAKT_VON, SPURTAKT_BIS);
            bereich(PFAD_PFEILSPUR_HOECHSTENS, hoechstensTicks, PFEIL_HOECHSTENS_VON,
                    PFEIL_HOECHSTENS_BIS);
        }
    }

    /**
     * Wie eine Flugspur gezeichnet wird.
     *
     * @param anzahl     Partikel je Takt
     * @param taktTicks  alle wie viele Ticks
     * @param mindestweg wie weit er seit dem letzten gezeichneten Takt gekommen sein muss
     */
    public record Flugspurwerte(int anzahl, int taktTicks, double mindestweg) {

        public Flugspurwerte {
            bereich(PFAD_FLUGSPUR_ANZAHL, anzahl, SPUR_ANZAHL_VON, SPUR_ANZAHL_BIS);
            bereich(PFAD_FLUGSPUR_TAKT, taktTicks, SPURTAKT_VON, SPURTAKT_BIS);
            weg(PFAD_FLUGSPUR_MINDESTWEG, mindestweg);
        }
    }

    /**
     * Wie eine Reitspur gezeichnet wird.
     *
     * @param anzahl     Partikel je Takt
     * @param taktTicks  alle wie viele Ticks
     * @param mindestweg wie weit er seit dem letzten gezeichneten Takt gekommen sein muss
     * @param inRennen   ob sie auch im Rennen erscheint
     * @param reittiere  die Tiere, klein und ohne {@code minecraft:} - leer heisst auf keinem
     */
    public record Reitspurwerte(int anzahl, int taktTicks, double mindestweg, boolean inRennen,
                                Set<String> reittiere) {

        public Reitspurwerte {
            bereich(PFAD_REITSPUR_ANZAHL, anzahl, SPUR_ANZAHL_VON, SPUR_ANZAHL_BIS);
            bereich(PFAD_REITSPUR_TAKT, taktTicks, SPURTAKT_VON, SPURTAKT_BIS);
            weg(PFAD_REITSPUR_MINDESTWEG, mindestweg);
            reittiere = weltnamen(PFAD_REITSPUR_REITTIERE, reittiere);
        }
    }

    /**
     * Wann und wie die Aura im Stand erscheint [18.12.2026, R55 A55].
     *
     * @param anzahl       Partikel je Takt, im Kreis um den Spieler
     * @param taktTicks    alle wie viele Ticks
     * @param stillstandMs wie lange er still stehen muss, bevor sie erscheint
     */
    public record Aurawerte(int anzahl, int taktTicks, int stillstandMs) {

        public Aurawerte {
            bereich(PFAD_AURA_ANZAHL, anzahl, SPUR_ANZAHL_VON, SPUR_ANZAHL_BIS);
            bereich(PFAD_AURA_TAKT, taktTicks, SPURTAKT_VON, SPURTAKT_BIS);
            bereich(PFAD_AURA_STILLSTAND, stillstandMs, AURA_STILLSTAND_VON,
                    AURA_STILLSTAND_BIS);
        }
    }

    /**
     * Wann das Beitrittsfeuerwerk zuendet.
     *
     * @param verzoegerungTicks Ticks nach dem Beitritt
     * @param pauseMinuten      Minuten je Spieler bis zum naechsten
     * @param abstandSekunden   Sekunden bis zum naechsten Feuerwerk irgendeines Spielers
     * @param welten            die NAMEN der Welten aus {@code welten:} - leer heisst in
     *                          keiner
     */
    public record Feuerwerkwerte(int verzoegerungTicks, int pauseMinuten,
                                 int abstandSekunden, Set<String> welten) {

        public Feuerwerkwerte {
            bereich(PFAD_FEUERWERK_VERZOEGERUNG, verzoegerungTicks,
                    FEUERWERK_VERZOEGERUNG_VON, FEUERWERK_VERZOEGERUNG_BIS);
            bereich(PFAD_FEUERWERK_PAUSE, pauseMinuten, FEUERWERK_PAUSE_VON,
                    FEUERWERK_PAUSE_BIS);
            bereich(PFAD_FEUERWERK_ABSTAND, abstandSekunden, FEUERWERK_ABSTAND_VON,
                    FEUERWERK_ABSTAND_BIS);
            welten = weltnamen(PFAD_FEUERWERK_WELTEN, welten);
        }
    }

    /**
     * Wie die Freistaedte auf der Karte erscheinen.
     *
     * @param an               ob ueberhaupt
     * @param vorgabefarbe     die Flaechenfarbe einer Stadt ohne gekaufte Kartenfarbe
     * @param deckkraftProzent wie deckend die Flaeche ist
     * @param linieProzent     wie deckend der Rand ist
     * @param bannerGroesse    um wie viel das Bannerbild vergroessert wird
     */
    public record Kartenwerte(boolean an, String vorgabefarbe, int deckkraftProzent,
                              int linieProzent, int bannerGroesse) {

        public Kartenwerte {
            vorgabefarbe = Kosmetikposten.hexfarbe(vorgabefarbe).orElseThrow(
                    () -> new IllegalArgumentException(PFAD_KARTE_FARBE
                            + " ist keine Farbe wie #9aa5ab."));
            bereich(PFAD_KARTE_DECKKRAFT, deckkraftProzent, KARTE_PROZENT_VON,
                    KARTE_PROZENT_BIS);
            bereich(PFAD_KARTE_LINIE, linieProzent, KARTE_PROZENT_VON, KARTE_PROZENT_BIS);
            bereich(PFAD_KARTE_BANNER, bannerGroesse, KARTE_BANNER_VON, KARTE_BANNER_BIS);
        }
    }

    /** Die Welten, in denen Laufspur und Feuerwerk ab Werk erscheinen. */
    private static final List<String> VORGABE_WELTEN = List.of(
            "markstadt", "altfurt", "freistaedte", "hafenwerder", "wolkenwerder");

    /** Pfeilspur ab Werk - gleich der ausgelieferten {@code config.yml}. */
    public static final Pfeilspurwerte VORGABE_PFEILSPUR = new Pfeilspurwerte(2, 2, 100);

    /** Flugspur ab Werk. */
    public static final Flugspurwerte VORGABE_FLUGSPUR = new Flugspurwerte(3, 4, 0.5);

    /** Reitspur ab Werk - die Tiere, auf denen ein Spieler sitzt und lenkt. */
    public static final Reitspurwerte VORGABE_REITSPUR = new Reitspurwerte(2, 4, 0.5, true,
            new LinkedHashSet<>(List.of("horse", "donkey", "mule", "camel", "skeleton_horse",
                    "zombie_horse", "pig", "strider", "happy_ghast")));

    /**
     * Aura ab Werk [R55 A55] - dezent: vier Partikel alle halbe Sekunde, nach einer Sekunde
     * Stillstand.
     */
    public static final Aurawerte VORGABE_AURA = new Aurawerte(4, 10, 1000);

    /**
     * Die ausgelieferten Posten - Titel, Namens- und Chatfarben, Laufspuren, ein
     * Beitrittsfeuerwerk und der Schmuck einer Freistadt: ein Banner und eine Kartenfarbe.
     *
     * <p>Die Preise folgen Plan 8.1 ("Partikel, Hut, Rangfarbe 2-5 Goldmark"). Jede Art kam
     * erst mit dem Bauschritt dazu, der sie ZEIGT: Ein Posten davor waere Goldmark fuer
     * etwas, das niemand sieht. Der Stadtschmuck erscheint auf der Karte (BlueMap) - und
     * darum ist er nicht zu kaufen, solange keine Karte die Freistaedte zeigt (kein
     * BlueMap, oder {@code karte.an: false}; {@code Kosmetikhaus}, Bescheid OHNE_KARTE)
     * [R3, K7-Fund 4; R4]; der Start sagt es.
     */
    public static final List<Kosmetikposten> VORGABE_POSTEN = List.of(
            new Kosmetikposten("titel-baumeister", Kosmetikart.TITEL, 3L,
                    Map.of(Bedingungsart.TAETIGE_STUNDEN, 10L), new Kosmetikposten.Titel()),
            new Kosmetikposten("titel-wanderer", Kosmetikart.TITEL, 2L, Map.of(),
                    new Kosmetikposten.Titel()),
            // Die zwei Titel der FUNDSTUECKE [05.12.2026]: freigeschaltet von einem schweren
            // Fund und von "alle gefunden" (Fundwerte.VORGABE). NUR ALS BELOHNUNG - sie
            // stehen in keiner Kaufliste, und ein Kaufversuch wird abgelehnt [Entscheidung
            // des Bauherrn: reine Belohnungen, nicht kaeuflich].
            Kosmetikposten.nurAlsBelohnung("titel-spurensucher", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-entdecker", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            // Die zwei Titel der RENNEN [05.12.2026]: der Wochenbeste der Regatta und der des
            // Jump and Run (Rennwerte.VORGABE). Ebenso NUR ALS BELOHNUNG.
            Kosmetikposten.nurAlsBelohnung("titel-hafenkapitaen", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-turmlaeufer", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            // Die drei Titel der neuen Strecken [06.12.2026]: Pferderennen, Ringflug,
            // Schiessstand. Ebenso NUR ALS BELOHNUNG.
            Kosmetikposten.nurAlsBelohnung("titel-reiter", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-himmelsstuermer", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-meisterschuetze", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            // Der Titel der SCHNITZELJAGD [06.12.2026]: der Schnellste der Woche
            // (Jagdwerte.VORGABE). Ebenso NUR ALS BELOHNUNG.
            Kosmetikposten.nurAlsBelohnung("titel-faehrtenleser", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            // Die drei Titel der BUNDESPROJEKTE [07.12.2026] (Bundesprojektwerte.VORGABE):
            // nach der Summe aller eigenen Spenden. Ebenso NUR ALS BELOHNUNG.
            Kosmetikposten.nurAlsBelohnung("titel-goenner", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-maezen", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-stadtvater", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            // Die Titel der MINIBOSSE [Q45 G3] (gegner.yml titel:): je Welt der erste Sieg,
            // Vogtei zaehlt zur Kornmark. NUR ALS BELOHNUNG.
            Kosmetikposten.nurAlsBelohnung("titel-bezwinger-hochwald", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-bezwinger-kornmark", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-bezwinger-stollenberg", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-bezwinger-nether", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-bezwinger-end", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-bezwinger-wolkenwerder", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-bezwinger-hafenwerder", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            // Die Stufen 10 und 50 je Welt und der Wochenbeste Bezwinger [B48]. NUR ALS
            // BELOHNUNG.
            Kosmetikposten.nurAlsBelohnung("titel-held-hochwald", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-legende-hochwald", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-held-kornmark", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-legende-kornmark", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-held-stollenberg", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-legende-stollenberg", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-held-nether", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-legende-nether", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-held-end", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-legende-end", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-held-wolkenwerder", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-legende-wolkenwerder", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-held-hafenwerder", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-legende-hafenwerder", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-bezwinger-der-woche", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            // DIE TITELLEITERN DER VANILLA-BOSSE [R49 A] (gegner.yml titel.arten): 1/10/50
            // Siege ueber Wither, Waerter und Drache, dazu der Dorfretter (Ueberfaelle).
            Kosmetikposten.nurAlsBelohnung("titel-witherbezwinger", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-seelenfuerst", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-witherlegende", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-waerterbezwinger", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-stille-der-tiefe", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-tiefenlegende", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-drachentoeter", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-drachenbann", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-herr-des-endes", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            Kosmetikposten.nurAlsBelohnung("titel-dorfretter", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel()),
            new Kosmetikposten("namensfarbe-gold", Kosmetikart.NAMENSFARBE, 4L, Map.of(),
                    new Kosmetikposten.Namensfarbe("gold")),
            new Kosmetikposten("namensfarbe-aqua", Kosmetikart.NAMENSFARBE, 4L, Map.of(),
                    new Kosmetikposten.Namensfarbe("aqua")),
            new Kosmetikposten("chatfarbe-himmel", Kosmetikart.CHATFARBE, 3L, Map.of(),
                    new Kosmetikposten.Chatfarbe("#9fd3ff")),
            new Kosmetikposten("chatfarbe-gold", Kosmetikart.CHATFARBE, 3L, Map.of(),
                    new Kosmetikposten.Chatfarbe("gold")),
            new Kosmetikposten("laufspur-herzen", Kosmetikart.LAUFSPUR, 5L, Map.of(),
                    new Kosmetikposten.Laufspur("heart", Optional.empty())),
            new Kosmetikposten("laufspur-glut", Kosmetikart.LAUFSPUR, 5L, Map.of(),
                    new Kosmetikposten.Laufspur("dust", Optional.of("#ff7a1a"))),
            new Kosmetikposten("feuerwerk-goldstern", Kosmetikart.FEUERWERK, 5L, Map.of(),
                    new Kosmetikposten.Feuerwerk("star", List.of("#c6a15b"),
                            List.of("#ffffff"), true, false)),
            new Kosmetikposten("stadtbanner-kreuz", Kosmetikart.STADTBANNER, 5L, Map.of(),
                    new Kosmetikposten.Stadtbanner("#8c3431", List.of(
                            new Kosmetikposten.Zeichen(Bannerform.KREUZ, "#c6a15b"),
                            new Kosmetikposten.Zeichen(Bannerform.RAND, "#2b2b2b")))),
            new Kosmetikposten("kartenfarbe-forst", Kosmetikart.KARTENFARBE, 4L, Map.of(),
                    new Kosmetikposten.Kartenfarbe("#395948")),
            // DIE NEUEN POSTEN [08.12.2026, A4], alle in GOLDMARK: vier Titel, drei
            // Namensfarben, zwei Chatfarben, zwei Laufspuren, zwei Feuerwerke, ein Banner,
            // eine Kartenfarbe.
            new Kosmetikposten("titel-zunftbruder", Kosmetikart.TITEL, 2L, Map.of(),
                    new Kosmetikposten.Titel()),
            new Kosmetikposten("titel-kaufherr", Kosmetikart.TITEL, 3L, Map.of(),
                    new Kosmetikposten.Titel()),
            new Kosmetikposten("titel-seefahrer", Kosmetikart.TITEL, 2L, Map.of(),
                    new Kosmetikposten.Titel()),
            new Kosmetikposten("titel-weltenbummler", Kosmetikart.TITEL, 3L, Map.of(),
                    new Kosmetikposten.Titel()),
            new Kosmetikposten("namensfarbe-gruen", Kosmetikart.NAMENSFARBE, 4L, Map.of(),
                    new Kosmetikposten.Namensfarbe("green")),
            new Kosmetikposten("namensfarbe-purpur", Kosmetikart.NAMENSFARBE, 4L, Map.of(),
                    new Kosmetikposten.Namensfarbe("light_purple")),
            new Kosmetikposten("namensfarbe-rot", Kosmetikart.NAMENSFARBE, 4L, Map.of(),
                    new Kosmetikposten.Namensfarbe("red")),
            new Kosmetikposten("chatfarbe-moos", Kosmetikart.CHATFARBE, 3L, Map.of(),
                    new Kosmetikposten.Chatfarbe("#8fbf7f")),
            new Kosmetikposten("chatfarbe-rose", Kosmetikart.CHATFARBE, 3L, Map.of(),
                    new Kosmetikposten.Chatfarbe("#e8a0b4")),
            new Kosmetikposten("laufspur-noten", Kosmetikart.LAUFSPUR, 5L, Map.of(),
                    new Kosmetikposten.Laufspur("note", Optional.empty())),
            new Kosmetikposten("laufspur-zauber", Kosmetikart.LAUFSPUR, 5L, Map.of(),
                    new Kosmetikposten.Laufspur("enchant", Optional.empty())),
            new Kosmetikposten("feuerwerk-rotgold", Kosmetikart.FEUERWERK, 5L, Map.of(),
                    new Kosmetikposten.Feuerwerk("burst", List.of("#8c3431", "#c6a15b"),
                            List.of(), false, false)),
            new Kosmetikposten("feuerwerk-blaukugel", Kosmetikart.FEUERWERK, 5L, Map.of(),
                    new Kosmetikposten.Feuerwerk("large_ball", List.of("#3b6fb6"),
                            List.of(), false, false)),
            new Kosmetikposten("stadtbanner-schraegkreuz", Kosmetikart.STADTBANNER, 5L,
                    Map.of(), new Kosmetikposten.Stadtbanner("#ffffff", List.of(
                            new Kosmetikposten.Zeichen(Bannerform.SCHRAEGKREUZ, "#8c3431")))),
            new Kosmetikposten("kartenfarbe-meer", Kosmetikart.KARTENFARBE, 4L, Map.of(),
                    new Kosmetikposten.Kartenfarbe("#2f5d7c")),
            // DIE SAISONPOSTEN [08.12.2026, E9]: nur in ihren Monaten zu kaufen, gekauft
            // das ganze Jahr anlegbar.
            new Kosmetikposten("laufspur-schnee", Kosmetikart.LAUFSPUR, 6L, Map.of(),
                    new Kosmetikposten.Laufspur("snowflake", Optional.empty()), false,
                    monate(12, 1)),
            new Kosmetikposten("titel-winterwanderer", Kosmetikart.TITEL, 5L, Map.of(),
                    new Kosmetikposten.Titel(), false,
                    monate(12)),
            new Kosmetikposten("feuerwerk-silvester", Kosmetikart.FEUERWERK, 6L, Map.of(),
                    new Kosmetikposten.Feuerwerk("star", List.of("#ffffff", "#c6a15b"),
                            List.of(), true, false), false,
                    monate(12, 1)),
            new Kosmetikposten("laufspur-bluete", Kosmetikart.LAUFSPUR, 6L, Map.of(),
                    new Kosmetikposten.Laufspur("cherry_leaves", Optional.empty()), false,
                    monate(4, 5)),
            new Kosmetikposten("titel-maienkoenig", Kosmetikart.TITEL, 5L, Map.of(),
                    new Kosmetikposten.Titel(), false,
                    monate(5)),
            new Kosmetikposten("laufspur-irrlicht", Kosmetikart.LAUFSPUR, 6L, Map.of(),
                    new Kosmetikposten.Laufspur("soul_fire_flame", Optional.empty()), false,
                    monate(10)),
            new Kosmetikposten("titel-erntedank", Kosmetikart.TITEL, 5L, Map.of(),
                    new Kosmetikposten.Titel(), false,
                    monate(9, 10)),
            // PFERDEKOSMETIK [09.12.2026, C14], in GOLDMARK: Decke (nur auf Lederruestung) und
            // Namensfarbe des eigenen Pferdes. Das Fell waehlt man beim Kauf im Stall.
            new Kosmetikposten("pferdedecke-weinrot", Kosmetikart.PFERDEDECKE, 5L, Map.of(),
                    new Kosmetikposten.Pferdefarbe(Kosmetikart.PFERDEDECKE, "#7b2335")),
            new Kosmetikposten("pferdename-gold", Kosmetikart.PFERDENAMENSFARBE, 4L,
                    Map.of(), new Kosmetikposten.Pferdefarbe(Kosmetikart.PFERDENAMENSFARBE,
                            "gold")),
            // HAUSTIERE [09.12.2026, C15], in GOLDMARK: Jungtiere, die folgen.
            new Kosmetikposten("haustier-ferkel", Kosmetikart.HAUSTIER, 3L, Map.of(),
                    new Kosmetikposten.Haustierart("pig")),
            new Kosmetikposten("haustier-kueken", Kosmetikart.HAUSTIER, 3L, Map.of(),
                    new Kosmetikposten.Haustierart("chicken")),
            new Kosmetikposten("haustier-lamm", Kosmetikart.HAUSTIER, 3L, Map.of(),
                    new Kosmetikposten.Haustierart("sheep")),
            new Kosmetikposten("haustier-fuchswelpe", Kosmetikart.HAUSTIER, 3L, Map.of(),
                    new Kosmetikposten.Haustierart("fox")),
            new Kosmetikposten("haustier-hase", Kosmetikart.HAUSTIER, 3L, Map.of(),
                    new Kosmetikposten.Haustierart("rabbit")),
            // WEITERE HEIMATPUNKTE [12.12.2026, I44], in GOLDMARK: je besessenem Posten ein
            // Platz ueber der Rangsgrenze (Kosmetikhaus.heimatplaetze). 5 Goldmark sind der
            // Preis des ersten Markplatzes (5.000 Mark).
            new Kosmetikposten("heimatplatz-eins", Kosmetikart.HEIMATPLATZ, 5L, Map.of(),
                    new Kosmetikposten.Heimatplatz()),
            new Kosmetikposten("heimatplatz-zwei", Kosmetikart.HEIMATPLATZ, 8L, Map.of(),
                    new Kosmetikposten.Heimatplatz()),
            // DIE NEUEN SPUREN [08.12.2026, E7], in GOLDMARK: Pfeil, Flug, Ritt - und die
            // Sternschnuppe nur im August (Perseiden).
            new Kosmetikposten("pfeilspur-funken", Kosmetikart.PFEILSPUR, 5L, Map.of(),
                    new Kosmetikposten.Laufspur(Kosmetikart.PFEILSPUR, "crit",
                            Optional.empty())),
            new Kosmetikposten("flugspur-wolke", Kosmetikart.FLUGSPUR, 6L, Map.of(),
                    new Kosmetikposten.Laufspur(Kosmetikart.FLUGSPUR, "cloud",
                            Optional.empty())),
            new Kosmetikposten("reitspur-staub", Kosmetikart.REITSPUR, 5L, Map.of(),
                    new Kosmetikposten.Laufspur(Kosmetikart.REITSPUR, "dust",
                            Optional.of("#8b6b4a"))),
            new Kosmetikposten("pfeilspur-sternschnuppe", Kosmetikart.PFEILSPUR, 6L,
                    Map.of(), new Kosmetikposten.Laufspur(Kosmetikart.PFEILSPUR, "end_rod",
                            Optional.empty()), false,
                    monate(8)),
            // DIE AURA IM STAND [18.12.2026, R55 A55], in GOLDMARK zum Preis der Laufspuren.
            // NICHT in der Leihe einer Mitgliedsstufe - nur einzeln zu kaufen.
            new Kosmetikposten("aura-funken", Kosmetikart.AURA, 5L, Map.of(),
                    new Kosmetikposten.Laufspur(Kosmetikart.AURA, "electric_spark",
                            Optional.empty())));

    /** Was ohne Datei gilt - gleich der ausgelieferten {@code config.yml}. */
    public static final Kosmetikwerte VORGABE = new Kosmetikwerte(VORGABE_POSTEN,
            new Anzeige(true, true, true),
            new Spurwerte(150, 32, 2, new LinkedHashSet<>(VORGABE_WELTEN)),
            new Feuerwerkwerte(40, 30, 5, new LinkedHashSet<>(VORGABE_WELTEN)),
            new Kartenwerte(true, "#9aa5ab", 35, 80, 2), VORGABE_PFEILSPUR, VORGABE_FLUGSPUR,
            VORGABE_REITSPUR, VORGABE_AURA);

    /**
     * Die Werte mit den drei neuen Spuren und der Aura ab Werk - fuer jede Stelle, die nur
     * die fuenf alten Teile kennt.
     */
    public Kosmetikwerte(List<Kosmetikposten> posten, Anzeige anzeige, Spurwerte spur,
                         Feuerwerkwerte feuerwerk, Kartenwerte karte) {
        this(posten, anzeige, spur, feuerwerk, karte, VORGABE_PFEILSPUR, VORGABE_FLUGSPUR,
                VORGABE_REITSPUR, VORGABE_AURA);
    }

    /**
     * Die Werte mit der Aura ab Werk [R55 A55] - fuer jede Stelle, die die drei Spuren
     * kennt, aber die Aura nicht.
     */
    public Kosmetikwerte(List<Kosmetikposten> posten, Anzeige anzeige, Spurwerte spur,
                         Feuerwerkwerte feuerwerk, Kartenwerte karte,
                         Pfeilspurwerte pfeilspur, Flugspurwerte flugspur,
                         Reitspurwerte reitspur) {
        this(posten, anzeige, spur, feuerwerk, karte, pfeilspur, flugspur, reitspur,
                VORGABE_AURA);
    }

    public Kosmetikwerte {
        if (posten == null) {
            throw new IllegalArgumentException("Kosmetik ohne Postenliste gibt es nicht -"
                    + " eine LEERE Liste ist erlaubt, null nicht");
        }
        if (posten.size() > HOECHSTE_POSTENZAHL) {
            throw new IllegalArgumentException("Die Kosmetik hat " + posten.size()
                    + " Posten, erlaubt sind " + HOECHSTE_POSTENZAHL + ".");
        }
        var gesehen = new LinkedHashSet<String>();
        for (Kosmetikposten eines : posten) {
            if (eines == null) {
                throw new IllegalArgumentException("Eine leere Zeile in der Kosmetik");
            }
            if (!gesehen.add(eines.schluessel())) {
                throw new IllegalArgumentException("Der Posten \"" + eines.schluessel()
                        + "\" steht zweimal in der Kosmetik.");
            }
        }
        posten = List.copyOf(posten);
        if (anzeige == null || spur == null || feuerwerk == null || karte == null
                || pfeilspur == null || flugspur == null || reitspur == null
                || aura == null) {
            throw new IllegalArgumentException("Kosmetik ohne Anzeige, Laufspur,"
                    + " Feuerwerk, Karte, eine der drei Spuren oder die Aura - jeder Teil"
                    + " braucht seine Werte");
        }
    }

    /** Der Posten zu diesem Schluessel - leer, wenn es ihn nicht gibt. */
    public Optional<Kosmetikposten> posten(String schluessel) {
        if (schluessel == null) {
            return Optional.empty();
        }
        String klein = schluessel.trim().toLowerCase(Locale.ROOT);
        for (Kosmetikposten eines : posten) {
            if (eines.schluessel().equals(klein)) {
                return Optional.of(eines);
            }
        }
        return Optional.empty();
    }

    /**
     * Die Schluessel der Posten, die das Muenzhaus VERKAUFT - fuer den Vorschlag beim
     * Kaufen. Ein Posten nur als Belohnung steht in keiner Kaufliste.
     */
    public List<String> kaeuflicheSchluessel() {
        List<String> namen = new ArrayList<>();
        for (Kosmetikposten eines : posten) {
            if (eines.kaeuflich()) {
                namen.add(eines.schluessel());
            }
        }
        return List.copyOf(namen);
    }

    /** Alle Postenschluessel in der Reihenfolge der Datei - fuer Vorschlag und Bericht. */
    public List<String> schluessel() {
        List<String> namen = new ArrayList<>();
        for (Kosmetikposten eines : posten) {
            namen.add(eines.schluessel());
        }
        return List.copyOf(namen);
    }

    /**
     * Welche Bedingungsarten in der Kosmetik ueberhaupt vorkommen - in der Reihenfolge der
     * Aufzaehlung.
     *
     * <p>Dieselbe Frage wie {@link Muenzwerte#gebraucht} und zum selben Zweck: Gemessen wird
     * nur, was jemand verlangt.
     */
    public List<Bedingungsart> gebraucht() {
        List<Bedingungsart> arten = new ArrayList<>();
        for (Bedingungsart art : Bedingungsart.values()) {
            for (Kosmetikposten eines : posten) {
                if (eines.bedingungen().containsKey(art)) {
                    arten.add(art);
                    break;
                }
            }
        }
        return List.copyOf(arten);
    }

    /** Dieselben Werte mit anderen Posten. */
    public Kosmetikwerte mitPosten(List<Kosmetikposten> andere) {
        return new Kosmetikwerte(andere, anzeige, spur, feuerwerk, karte, pfeilspur, flugspur,
                reitspur, aura);
    }

    /** Monate in der Reihenfolge der Datei - {@code Set.of} waere ungeordnet. */
    private static Set<Integer> monate(Integer... monate) {
        return new LinkedHashSet<>(List.of(monate));
    }

    /** Ein Weg in Bloecken im erlaubten Bereich - oder ein Wurf, der den Pfad nennt. */
    private static void weg(String pfad, double wert) {
        if (Double.isNaN(wert) || wert < MINDESTWEG_VON || wert > MINDESTWEG_BIS) {
            throw new IllegalArgumentException(pfad + " ist " + wert
                    + " und liegt nicht zwischen " + MINDESTWEG_VON + " und " + MINDESTWEG_BIS
                    + ".");
        }
    }

    /** Eine Zahl im erlaubten Bereich - oder ein Wurf, der den Pfad nennt. */
    private static void bereich(String pfad, long wert, long von, long bis) {
        if (wert < von || wert > bis) {
            throw new IllegalArgumentException(pfad + " ist " + wert
                    + " und liegt nicht zwischen " + von + " und " + bis + ".");
        }
    }

    /**
     * Weltnamen, klein und in der Reihenfolge der Datei.
     *
     * <p>Ein {@code LinkedHashSet} und nicht {@code Set.copyOf}: Die Namen stehen im Bericht,
     * und eine Menge ohne Reihenfolge nennte sie bei jedem Lauf anders.
     */
    private static Set<String> weltnamen(String pfad, Set<String> roh) {
        if (roh == null) {
            throw new IllegalArgumentException(pfad + " fehlt - KEINE Welt ist eine leere"
                    + " Menge, null nicht");
        }
        Set<String> namen = new LinkedHashSet<>();
        for (String name : roh) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException(pfad + " nennt eine Welt ohne Namen.");
            }
            namen.add(name.trim().toLowerCase(Locale.ROOT));
        }
        return Collections.unmodifiableSet(namen);
    }
}
