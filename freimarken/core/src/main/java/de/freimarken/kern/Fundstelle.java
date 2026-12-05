package de.freimarken.kern;

import java.util.Locale;
import java.util.Optional;

/**
 * EIN Fundstueck in Altfurt - ein Block zum Anklicken oder ein Ort zum Erreichen
 * (Easter Eggs, Entscheidung des Bauherrn vom 05.12.2026).
 *
 * <p><b>Was es gibt, steht in der {@code config.yml}</b> unter {@code fundstuecke.stellen},
 * geschrieben von der Bauseite ({@code funde.json} ueber {@code einmessen.js}). Ab Werk
 * steht dort keine Stelle: Die Fundstuecke liegen in gebauten Haeusern, und eine Stelle
 * auf einem leeren Platz waere eine, die niemand findet.
 *
 * <p><b>Der Name ist der Schluessel in der Ablage und bleibt fuer immer gleich.</b> Unter
 * ihm stehen die Funde jedes Spielers; ein umbenanntes Fundstueck waere fuer jeden, der es
 * schon hatte, ein neues - und er bekaeme die Belohnung ein zweites Mal.
 *
 * <p><b>Der Titel steht hier und nicht in der Sprachdatei</b>, anders als der Name einer
 * Rundgangsstation: Er kommt mit der Stelle aus der Bauseite, und eine zweite Datei, in
 * die jemand je Stelle eine Zeile nachtragen muss, waere ein Fundstueck mit einem Pfad
 * statt einer Ueberschrift. Eingesetzt wird er als BLATT - eine spitze Klammer darin
 * bleibt Text und wird nie zu einer Farbe.
 *
 * <p><b>Der Ort ist immer ein {@link Quader}</b>, auch beim Klick: Dort umfasst er genau
 * einen Block. So gibt es eine Form fuer beide Arten und keine zweite Rechnung.
 *
 * @param schluessel der Name, klein, ohne Umlaute
 * @param art        wie man es findet
 * @param stufe      wie schwer - sie entscheidet die Belohnung
 * @param bereich    wo es liegt - nur fuer den eigenen Stand in {@code /funde}
 * @param ort        der Block (Klick) oder der Raum (Ort), beide Ecken eingeschlossen
 * @param titel      die Ueberschrift der Fundmeldung, hoechstens
 *                   {@link #HOECHSTE_TITELLAENGE} Zeichen
 */
public record Fundstelle(String schluessel, Art art, Stufe stufe, Bereich bereich,
                         Quader ort, String titel) {

    /** So lang darf ein Name sein - so lang ist die Spalte in der Ablage. */
    public static final int HOECHSTE_SCHLUESSELLAENGE = 32;

    /** So lang darf ein Titel sein - er steht in einer Chatzeile mit Zahlen dahinter. */
    public static final int HOECHSTE_TITELLAENGE = 30;

    /**
     * Welche Zeichen ein Name tragen darf - dasselbe Muster wie bei einer Rundgangsstation.
     *
     * <p>Es laesst {@link Fundablage#ALLE_GEFUNDEN} nicht zu, und das ist Absicht: Jene
     * Zeile ist der Riegel gegen die zweite Belohnung fuer "alle gefunden" und darf nie
     * der Name einer Stelle sein.
     */
    public static final String MUSTER = "[a-z][a-z0-9_-]*";

    /**
     * So viele Bloecke darf ein Ort hoechstens umfassen - 32 x 32 x 32.
     *
     * <p>Ein Fundort ist eine Turmspitze, ein Keller, eine Hoehle - kein Stadtteil. Ein
     * vertippter Riesenquader gaebe jedem Spieler, der vorbeilaeuft, einen schweren Fund;
     * die Grenze macht aus dem Tippfehler eine Klage beim Start.
     */
    public static final long HOECHSTE_BLOECKE = 32L * 32L * 32L;

    /** Wie man ein Fundstueck findet. */
    public enum Art {

        /** Den Block mit der rechten Maustaste anklicken. */
        KLICK("klick"),

        /** Den Raum betreten. */
        ORT("ort");

        private final String schluessel;

        Art(String schluessel) {
            this.schluessel = schluessel;
        }

        /** Das Wort in der Datei. */
        public String schluessel() {
            return schluessel;
        }

        /** Die Art zu diesem Wort - leer, wenn es sie nicht gibt. */
        public static Optional<Art> ausSchluessel(String roh) {
            for (Art art : values()) {
                if (art.schluessel.equals(klein(roh))) {
                    return Optional.of(art);
                }
            }
            return Optional.empty();
        }
    }

    /** Wie schwer ein Fundstueck ist - jede Stufe hat ihre Belohnung. */
    public enum Stufe {

        LEICHT("leicht"),

        MITTEL("mittel"),

        SCHWER("schwer");

        private final String schluessel;

        Stufe(String schluessel) {
            this.schluessel = schluessel;
        }

        /** Das Wort in der Datei. */
        public String schluessel() {
            return schluessel;
        }

        /** Die Stufe zu diesem Wort - leer, wenn es sie nicht gibt. */
        public static Optional<Stufe> ausSchluessel(String roh) {
            for (Stufe stufe : values()) {
                if (stufe.schluessel.equals(klein(roh))) {
                    return Optional.of(stufe);
                }
            }
            return Optional.empty();
        }
    }

    /** Wo ein Fundstueck liegt - in der Stadt oder im Umland. */
    public enum Bereich {

        STADT("stadt"),

        UMLAND("umland");

        private final String schluessel;

        Bereich(String schluessel) {
            this.schluessel = schluessel;
        }

        /** Das Wort in der Datei. */
        public String schluessel() {
            return schluessel;
        }

        /** Der Bereich zu diesem Wort - leer, wenn es ihn nicht gibt. */
        public static Optional<Bereich> ausSchluessel(String roh) {
            for (Bereich bereich : values()) {
                if (bereich.schluessel.equals(klein(roh))) {
                    return Optional.of(bereich);
                }
            }
            return Optional.empty();
        }
    }

    public Fundstelle {
        if (schluessel == null || schluessel.isBlank()) {
            throw new IllegalArgumentException("Ein Fundstueck ohne Namen - der Name ist"
                    + " sein Schluessel in der Ablage");
        }
        schluessel = klein(schluessel);
        if (!schluessel.matches(MUSTER)) {
            throw new IllegalArgumentException("Der Name \"" + schluessel + "\" taugt"
                    + " nicht: erlaubt sind Kleinbuchstaben, Ziffern, Unterstrich und"
                    + " Bindestrich, und beginnen muss er mit einem Buchstaben.");
        }
        if (schluessel.length() > HOECHSTE_SCHLUESSELLAENGE) {
            throw new IllegalArgumentException("Der Name \"" + schluessel + "\" ist"
                    + " laenger als " + HOECHSTE_SCHLUESSELLAENGE + " Zeichen - so lang ist"
                    + " die Spalte in der Ablage.");
        }
        if (art == null || stufe == null || bereich == null || ort == null) {
            throw new IllegalArgumentException("Das Fundstueck \"" + schluessel + "\""
                    + " braucht Art, Stufe, Bereich und Ort.");
        }
        if (art == Art.KLICK && ort.bloecke() != 1L) {
            throw new IllegalArgumentException("Das Fundstueck \"" + schluessel + "\" ist"
                    + " ein Klick und braucht genau EINEN Block, nicht " + ort.bloecke()
                    + ".");
        }
        if (ort.bloecke() > HOECHSTE_BLOECKE) {
            throw new IllegalArgumentException("Das Fundstueck \"" + schluessel + "\" hat "
                    + ort.bloecke() + " Bloecke, erlaubt sind " + HOECHSTE_BLOECKE
                    + ". Ein Fundort ist ein Raum und kein Stadtteil - sonst faende ihn"
                    + " jeder, der vorbeilaeuft.");
        }
        if (titel == null || titel.isBlank()) {
            throw new IllegalArgumentException("Das Fundstueck \"" + schluessel + "\" hat"
                    + " keinen Titel - er ist die Ueberschrift der Fundmeldung.");
        }
        titel = titel.strip();
        if (titel.codePointCount(0, titel.length()) > HOECHSTE_TITELLAENGE) {
            throw new IllegalArgumentException("Der Titel von \"" + schluessel + "\" ist"
                    + " laenger als " + HOECHSTE_TITELLAENGE + " Zeichen: " + titel);
        }
        if (titel.indexOf('\n') >= 0 || titel.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Der Titel von \"" + schluessel + "\""
                    + " traegt einen Zeilenumbruch - er steht in EINER Chatzeile.");
        }
    }

    /** Ob dieser Block die Stelle ist (Klick) oder in ihrem Raum liegt (Ort). */
    public boolean enthaelt(int x, int y, int z) {
        return ort.enthaelt(x, y, z);
    }

    private static String klein(String roh) {
        return roh == null ? "" : roh.trim().toLowerCase(Locale.ROOT);
    }
}
