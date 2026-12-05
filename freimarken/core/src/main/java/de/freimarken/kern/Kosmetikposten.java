package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * EIN Posten der Kosmetik im Muenzhaus - was er ist, was er kostet und wie er aussieht
 * (Plan 15 Zeile 18a).
 *
 * <p><b>Der Kern prueft nur die FORM</b>: ob eine Farbe wie {@code #rrggbb} aussieht, ob
 * ein Name nur aus Kleinbuchstaben besteht, ob die Zahl der Farben stimmt. Ob ein Name im
 * SPIEL gilt - eine der sechzehn Namensfarben, ein Partikel, den dieser Server kennt -,
 * weiss nur die Paper-Haelfte, und dort prueft es der Leser der Einstellungsdatei. Eine
 * Abschrift der Spielnamen hier waere eine zweite Liste, die beim naechsten Update stumm
 * veraltet.
 *
 * <p><b>Alles wird beim Bauen klein und ohne Leerzeichen abgelegt</b> - Schluessel, Namen
 * und Farben. Der Leser der Datei tut es NICHT noch einmal: Zwei Stellen fuer dieselbe
 * Regel machen sich gegenseitig unpruefbar.
 *
 * <p><b>Der Name des Postens steht nicht hier</b>, sondern in der Sprachdatei unter
 * {@code muenzhaus.posten.<schluessel>} - dieselbe Familie wie beim Katalog, und beim Titel
 * ist genau dieses Wort der Titel.
 *
 * <p><b>Ein Posten NUR ALS BELOHNUNG</b> [05.12.2026] wird nie verkauft: Er steht in keiner
 * Kaufliste, ein Kaufversuch wird mit eigenem Satz abgelehnt, und wer ihn besitzt - etwa
 * durch ein Fundstueck -, legt ihn an wie jeden anderen. Preis und Bedingungen hat er
 * darum nicht: Sie wirkten nie, und eine Zeile, die nie wirkt, ist eine Zusage, die keiner
 * haelt. Die Kennung ist eine Eigenschaft der WARE und keine Bedingung des Kaeufers - eine
 * unerreichbare Bedingung zeigte im Muenzhaus einen Preis und einen Weg, den es nicht gibt.
 *
 * @param schluessel  der Name in der Datei, kleingeschrieben - er steht in der Sprachdatei,
 *                    im getippten Befehl und in der Ablage
 * @param art         welche Art Kosmetik - sie muss zum Merkmal passen
 * @param preis       was er kostet, in GOLDMARK; 0 heisst gratis
 * @param bedingungen was der ZAHLER erfuellen muss - leer heisst: fuer jeden
 * @param merkmal     wie er aussieht
 * @param nurBelohnung ob es ihn nur als Belohnung gibt - dann sind Preis 0 und keine
 *                     Bedingung Pflicht
 */
public record Kosmetikposten(String schluessel, Kosmetikart art, long preis,
                             Map<Bedingungsart, Long> bedingungen, Merkmal merkmal,
                             boolean nurBelohnung) {

    /** Ein Posten, der im Muenzhaus verkauft wird - die gewoehnliche Form. */
    public Kosmetikposten(String schluessel, Kosmetikart art, long preis,
                          Map<Bedingungsart, Long> bedingungen, Merkmal merkmal) {
        this(schluessel, art, preis, bedingungen, merkmal, false);
    }

    /** Ein Posten NUR als Belohnung - ohne Preis und ohne Bedingung. */
    public static Kosmetikposten nurAlsBelohnung(String schluessel, Kosmetikart art,
                                                 Merkmal merkmal) {
        return new Kosmetikposten(schluessel, art, 0L, Map.of(), merkmal, true);
    }

    /** Wie eine Farbe als Zahl aussieht - immer mit Raute, immer klein. */
    static final String HEX = "#[0-9a-f]{6}";

    /** Wie ein Name aus dem Spiel aussieht - eine Farbe, ein Partikel, eine Feuerwerksform. */
    static final String NAME = "[a-z][a-z_]*";

    /** Wie viele Farben ein Feuerwerk hoechstens hat. */
    public static final int HOECHSTE_FARBEN = 8;

    /** Wie viele Farben zum Verblassen ein Feuerwerk hoechstens hat. */
    public static final int HOECHSTE_VERBLASSEN = 8;

    /** Wie viele Zeichen ein Stadtbanner hoechstens traegt. */
    public static final int HOECHSTE_ZEICHEN = 6;

    public Kosmetikposten {
        if (schluessel == null || schluessel.isBlank()) {
            throw new IllegalArgumentException("Ein Kosmetikposten ohne Schluessel gibt es"
                    + " nicht - an ihm haengen sein Name, der Befehl und die Ablage");
        }
        schluessel = schluessel.trim().toLowerCase(Locale.ROOT);
        if (!Postengrenzen.schluessel(schluessel)) {
            throw new IllegalArgumentException("Der Schluessel \"" + schluessel
                    + "\" taugt nicht: erlaubt sind Kleinbuchstaben, Ziffern, Unterstrich"
                    + " und Bindestrich, hoechstens " + Muenzwerte.HOECHSTE_SCHLUESSELLAENGE
                    + " Zeichen, und beginnen muss er mit einem Buchstaben.");
        }
        if (art == null) {
            throw new IllegalArgumentException("Der Kosmetikposten \"" + schluessel
                    + "\" hat keine Art.");
        }
        if (merkmal == null) {
            throw new IllegalArgumentException("Der Kosmetikposten \"" + schluessel
                    + "\" hat kein Merkmal.");
        }
        if (merkmal.art() != art) {
            // Ein Titel mit einer Farbe oder eine Laufspur ohne Partikel: Die Art sagt,
            // WO der Posten erscheint, das Merkmal, WIE. Passen sie nicht, zeigte die
            // Stelle der Art etwas, das sie nicht lesen kann.
            throw new IllegalArgumentException("Der Kosmetikposten \"" + schluessel
                    + "\" ist als " + art.schluessel() + " eingetragen, beschreibt aber "
                    + merkmal.art().schluessel() + ".");
        }
        if (!Postengrenzen.preis(preis)) {
            throw new IllegalArgumentException("Der Preis von \"" + schluessel + "\" ist "
                    + preis + " und liegt nicht zwischen 0 und " + Muenzwerte.HOECHSTER_PREIS
                    + " Goldmark.");
        }
        bedingungen = Postengrenzen.bedingungen(schluessel, bedingungen);
        if (nurBelohnung && (preis != 0L || !bedingungen.isEmpty())) {
            throw new IllegalArgumentException("Der Kosmetikposten \"" + schluessel
                    + "\" gibt es nur als Belohnung - ein Preis oder eine Bedingung wirkten"
                    + " nie, denn verkauft wird er nicht.");
        }
    }

    /** Ob das Muenzhaus diesen Posten verkauft. */
    public boolean kaeuflich() {
        return !nurBelohnung;
    }

    /** Ob dieser Posten jedem offensteht. */
    public boolean ohneBedingung() {
        return bedingungen.isEmpty();
    }

    /**
     * Wie ein Posten aussieht - je Art ein Record.
     *
     * <p>Versiegelt, damit jede Stelle, die je Art verzweigt, vom Uebersetzer an eine
     * fehlende Art erinnert wird.
     */
    public sealed interface Merkmal permits Titel, Namensfarbe, Chatfarbe, Laufspur,
            Feuerwerk, Stadtbanner, Kartenfarbe {

        /** Zu welcher Art dieses Merkmal gehoert. */
        Kosmetikart art();

        /**
         * Das Merkmal in EINER Zeile, mit den Woertern der Datei - fuer die Antwort beim
         * Neuladen.
         *
         * <p>Eine Zeile und nicht je Schluessel eine: Wer eine Farbe aendert, liest
         * {@code "farbe: gold" -> "farbe: aqua"} und nicht drei Zeilen fuer einen Posten.
         */
        String text();
    }

    /** Ein Titel - das Wort ist der Name des Postens in der Sprachdatei. */
    public record Titel() implements Merkmal {

        @Override
        public Kosmetikart art() {
            return Kosmetikart.TITEL;
        }

        @Override
        public String text() {
            return "";
        }
    }

    /**
     * Eine Namensfarbe.
     *
     * @param name eine der sechzehn benannten Farben - nur die kennt die Teamfarbe ueber
     *             dem Kopf
     */
    public record Namensfarbe(String name) implements Merkmal {

        public Namensfarbe {
            name = spielname("Die Namensfarbe", name);
        }

        @Override
        public Kosmetikart art() {
            return Kosmetikart.NAMENSFARBE;
        }

        @Override
        public String text() {
            return Kosmetikwerte.SCHLUESSEL_FARBE + ": " + name;
        }
    }

    /**
     * Eine Chatfarbe.
     *
     * @param farbe ein Farbname oder {@code #rrggbb}
     */
    public record Chatfarbe(String farbe) implements Merkmal {

        public Chatfarbe {
            farbe = klein("Die Chatfarbe", farbe);
            if (!farbe.matches(HEX) && !farbe.matches(NAME)) {
                throw new IllegalArgumentException("Die Chatfarbe \"" + farbe + "\" ist"
                        + " weder ein Farbname noch eine Farbe wie #9fd3ff.");
            }
        }

        @Override
        public Kosmetikart art() {
            return Kosmetikart.CHATFARBE;
        }

        @Override
        public String text() {
            return Kosmetikwerte.SCHLUESSEL_FARBE + ": " + farbe;
        }
    }

    /**
     * Eine Laufspur.
     *
     * @param partikel der Name des Partikels, klein
     * @param farbe    eine Farbe wie {@code #ff7a1a} - nur fuer Partikel, die eine brauchen
     */
    public record Laufspur(String partikel, Optional<String> farbe) implements Merkmal {

        public Laufspur {
            partikel = spielname("Der Partikel", partikel);
            if (farbe == null) {
                throw new IllegalArgumentException("Eine Laufspur ohne Angabe zur Farbe -"
                        + " KEINE Farbe ist Optional.empty(), null nicht");
            }
            farbe = farbe.map(roh -> hex("Die Farbe der Laufspur", roh));
        }

        @Override
        public Kosmetikart art() {
            return Kosmetikart.LAUFSPUR;
        }

        @Override
        public String text() {
            return Kosmetikwerte.SCHLUESSEL_PARTIKEL + ": " + partikel
                    + farbe.map(wert -> ", " + Kosmetikwerte.SCHLUESSEL_FARBE + ": " + wert)
                            .orElse("");
        }
    }

    /**
     * Ein Beitrittsfeuerwerk.
     *
     * @param form       die Form in der Schreibung von Minecraft ({@code star},
     *                   {@code small_ball} ...)
     * @param farben     1 bis {@link Kosmetikposten#HOECHSTE_FARBEN} Farben
     * @param verblassen 0 bis {@link Kosmetikposten#HOECHSTE_VERBLASSEN} Farben, in die
     *                   es verblasst
     * @param funkeln    ob es funkelt
     * @param schweif    ob es einen Schweif zieht
     */
    public record Feuerwerk(String form, List<String> farben, List<String> verblassen,
                            boolean funkeln, boolean schweif) implements Merkmal {

        public Feuerwerk {
            form = spielname("Die Feuerwerksform", form);
            farben = hexliste("Die Farben des Feuerwerks", farben, 1, HOECHSTE_FARBEN);
            verblassen = hexliste("Die Farben zum Verblassen", verblassen, 0,
                    HOECHSTE_VERBLASSEN);
        }

        @Override
        public Kosmetikart art() {
            return Kosmetikart.FEUERWERK;
        }

        @Override
        public String text() {
            return Kosmetikwerte.SCHLUESSEL_FORM + ": " + form + ", "
                    + Kosmetikwerte.SCHLUESSEL_FEUERWERKSFARBEN + ": " + farben + ", "
                    + Kosmetikwerte.SCHLUESSEL_VERBLASSEN + ": " + verblassen + ", "
                    + Kosmetikwerte.SCHLUESSEL_FUNKELN + ": " + funkeln + ", "
                    + Kosmetikwerte.SCHLUESSEL_SCHWEIF + ": " + schweif;
        }
    }

    /**
     * Ein Stadtbanner - ein Grund und darueber die Zeichen, in dieser Reihenfolge.
     *
     * @param grund  die Farbe des Grundes
     * @param zeichen 1 bis {@link Kosmetikposten#HOECHSTE_ZEICHEN} Zeichen; das spaetere
     *                liegt oben
     */
    public record Stadtbanner(String grund, List<Zeichen> zeichen) implements Merkmal {

        public Stadtbanner {
            grund = hex("Der Grund des Banners", grund);
            if (zeichen == null || zeichen.isEmpty() || zeichen.size() > HOECHSTE_ZEICHEN) {
                throw new IllegalArgumentException("Ein Stadtbanner traegt 1 bis "
                        + HOECHSTE_ZEICHEN + " Zeichen, nicht "
                        + (zeichen == null ? 0 : zeichen.size()) + ".");
            }
            for (Zeichen eines : zeichen) {
                if (eines == null) {
                    throw new IllegalArgumentException("Ein leeres Zeichen im Banner");
                }
            }
            zeichen = List.copyOf(zeichen);
        }

        @Override
        public Kosmetikart art() {
            return Kosmetikart.STADTBANNER;
        }

        @Override
        public String text() {
            List<String> teile = new ArrayList<>();
            for (Zeichen eines : zeichen) {
                teile.add(eines.text());
            }
            return Kosmetikwerte.SCHLUESSEL_GRUND + ": " + grund + ", "
                    + Kosmetikwerte.SCHLUESSEL_ZEICHEN + ": " + teile;
        }
    }

    /**
     * Ein Zeichen auf einem Stadtbanner.
     *
     * @param form  welche Maske
     * @param farbe in welcher Farbe
     */
    public record Zeichen(Bannerform form, String farbe) {

        public Zeichen {
            if (form == null) {
                throw new IllegalArgumentException("Ein Zeichen ohne Form");
            }
            farbe = hex("Die Farbe eines Zeichens", farbe);
        }

        /**
         * Ein Zeichen aus seiner Zeile in der Datei - {@code "kreuz #c6a15b"}.
         *
         * <p>Eine Zeile Text und kein Abschnitt je Zeichen: Das Dashboard des Managers
         * stellt eine Liste aus Abschnitten schlecht dar, eine Liste aus Texten gut.
         */
        public static Zeichen ausText(String zeile) {
            if (zeile == null || zeile.isBlank()) {
                throw new IllegalArgumentException("Ein leeres Zeichen - erwartet wird eine"
                        + " Form und eine Farbe, etwa \"kreuz #c6a15b\".");
            }
            String[] teile = zeile.trim().split("\\s+");
            if (teile.length != 2) {
                throw new IllegalArgumentException("Das Zeichen \"" + zeile + "\" hat nicht"
                        + " genau eine Form und eine Farbe - erwartet wird etwa"
                        + " \"kreuz #c6a15b\".");
            }
            var form = Bannerform.ausSchluessel(teile[0]);
            if (form.isEmpty()) {
                throw new IllegalArgumentException("Die Bannerform \"" + teile[0]
                        + "\" gibt es nicht. Es gibt: "
                        + String.join(", ", Bannerform.alleSchluessel()) + ".");
            }
            return new Zeichen(form.get(), teile[1]);
        }

        /** Die Zeile, wie sie in der Datei steht. */
        public String text() {
            return form.schluessel() + " " + farbe;
        }
    }

    /**
     * Die Farbe einer Stadtflaeche auf der Karte.
     *
     * @param farbe eine Farbe wie {@code #395948}
     */
    public record Kartenfarbe(String farbe) implements Merkmal {

        public Kartenfarbe {
            farbe = hex("Die Kartenfarbe", farbe);
        }

        @Override
        public Kosmetikart art() {
            return Kosmetikart.KARTENFARBE;
        }

        @Override
        public String text() {
            return Kosmetikwerte.SCHLUESSEL_FARBE + ": " + farbe;
        }
    }

    /**
     * Eine Farbe wie {@code #9fd3ff}, klein - oder leer, wenn der Text keine ist.
     *
     * <p>Fuer den Leser der Datei, der ohne Wurf fragen muss, und fuer die Vorgabefarbe der
     * Karte. Dieselbe Pruefung, die jedes Merkmal beim Bauen macht.
     */
    public static Optional<String> hexfarbe(String roh) {
        if (roh == null) {
            return Optional.empty();
        }
        String klein = roh.trim().toLowerCase(Locale.ROOT);
        return klein.matches(HEX) ? Optional.of(klein) : Optional.empty();
    }

    /** Ein Text, klein und ohne Leerzeichen am Rand - oder ein Wurf, wenn er fehlt. */
    private static String klein(String was, String roh) {
        if (roh == null || roh.isBlank()) {
            throw new IllegalArgumentException(was + " fehlt.");
        }
        return roh.trim().toLowerCase(Locale.ROOT);
    }

    /** Ein Name aus dem Spiel, klein - oder ein Wurf. */
    private static String spielname(String was, String roh) {
        String klein = klein(was, roh);
        if (!klein.matches(NAME)) {
            throw new IllegalArgumentException(was + " \"" + klein + "\" ist kein Name -"
                    + " erlaubt sind Kleinbuchstaben und Unterstrich.");
        }
        return klein;
    }

    /** Eine Farbe wie {@code #9fd3ff}, klein - oder ein Wurf. */
    private static String hex(String was, String roh) {
        String klein = klein(was, roh);
        if (!klein.matches(HEX)) {
            throw new IllegalArgumentException(was + " \"" + klein + "\" ist keine Farbe"
                    + " wie #9fd3ff.");
        }
        return klein;
    }

    /** Eine Liste von Farben mit ihrer Laenge - oder ein Wurf. */
    private static List<String> hexliste(String was, List<String> roh, int wenigstens,
                                         int hoechstens) {
        int laenge = roh == null ? 0 : roh.size();
        if (laenge < wenigstens || laenge > hoechstens) {
            throw new IllegalArgumentException(was + ": " + laenge + " Farben, erlaubt sind "
                    + wenigstens + " bis " + hoechstens + ".");
        }
        List<String> abgelegt = new ArrayList<>();
        if (roh != null) {
            for (String farbe : roh) {
                abgelegt.add(hex(was, farbe));
            }
        }
        return List.copyOf(abgelegt);
    }
}
