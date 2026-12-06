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
 */
public record Kosmetikwerte(List<Kosmetikposten> posten, Anzeige anzeige, Spurwerte spur,
                            Feuerwerkwerte feuerwerk, Kartenwerte karte) {

    /** Der Unterabschnitt selbst - kein Wert, sondern der Ort, an dem die Werte stehen. */
    public static final String PFAD_KOSMETIK = "muenzhaus.kosmetik";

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

    /** Namensfarbe, Chatfarbe, Kartenfarbe und die Farbe einer Laufspur. */
    public static final String SCHLUESSEL_FARBE = "farbe";

    /** Laufspur: der Partikel. */
    public static final String SCHLUESSEL_PARTIKEL = "partikel";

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
            "marktstadt", "altfurt", "freistaedte", "hafenwerder", "wolkenwerder");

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
                    new Kosmetikposten.Kartenfarbe("#395948")));

    /** Was ohne Datei gilt - gleich der ausgelieferten {@code config.yml}. */
    public static final Kosmetikwerte VORGABE = new Kosmetikwerte(VORGABE_POSTEN,
            new Anzeige(true, true, true),
            new Spurwerte(150, 32, 2, new LinkedHashSet<>(VORGABE_WELTEN)),
            new Feuerwerkwerte(40, 30, 5, new LinkedHashSet<>(VORGABE_WELTEN)),
            new Kartenwerte(true, "#9aa5ab", 35, 80, 2));

    public Kosmetikwerte {
        if (posten == null) {
            throw new IllegalArgumentException("Kosmetik ohne Postenliste gibt es nicht -"
                    + " eine LEERE Liste ist erlaubt, null nicht");
        }
        if (posten.size() > Muenzwerte.HOECHSTE_POSTENZAHL) {
            throw new IllegalArgumentException("Die Kosmetik hat " + posten.size()
                    + " Posten, erlaubt sind " + Muenzwerte.HOECHSTE_POSTENZAHL + ".");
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
        if (anzeige == null || spur == null || feuerwerk == null || karte == null) {
            throw new IllegalArgumentException("Kosmetik ohne Anzeige, Laufspur,"
                    + " Feuerwerk oder Karte - jeder Teil braucht seine Werte");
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
        return new Kosmetikwerte(andere, anzeige, spur, feuerwerk, karte);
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
