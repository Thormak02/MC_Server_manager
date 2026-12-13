package de.freimarken.kern;

/**
 * Wie weit die Markstadt reicht.
 *
 * <p>Reine Rechnerei wie der {@link Rasterplan}, bewusst ohne Minecraft. Die Klasse haelt
 * den Rasterplan mit - sonst gaebe es zwei Plaene, aus denen zwei verschiedene Kanten
 * folgen, und damit eine Grenze, die mitten durch eine Parzelle laeuft.
 *
 * <p>Die Kante wird nie uebernommen, wie sie dasteht, sondern <b>aus dem Raster
 * abgeleitet</b>, und zwar JE ACHSE: Die Parzelle ist ein Rechteck (Breite X, Tiefe Z),
 * die Weltgrenze aber ein Quadrat. Bei 24 x 32 und Weg 7 sind die Zellen 31 (X) und 39 (Z)
 * weit; aus dem Wunsch 3.000 werden 96 Zellen auf X (Nummern -48 bis 47) und 76 auf Z
 * (-38 bis 37), zusammen 7.296 Parzellen. Die Kante ist die laengere der beiden
 * Ausdehnungen plus Weg: 96 x 31 + 7 = 2.983. So kann kein Zahlenwert in einer
 * Einstellungsdatei eine Parzelle halbieren.
 *
 * <pre>
 *   Zelle n belegt (X)   31n .. 31n+30
 *   davon Bauland        31n .. 31n+23
 *   davon Mauer+Weg      31n+24 .. 31n+30
 * </pre>
 *
 * <p>Auf der laengeren Achse faellt die Grenze auf die Aussenflaeche des umlaufenden
 * Mauer-Weg-Rings. Auf der anderen Achse bleibt ein Streifen bis zur Grenze, der zu
 * keiner vergebbaren Parzelle gehoert (bei 2.983 sind es 6 Bloecke je Seite) - eine
 * Parzelle wird nur vergeben, wenn sie GANZ innen liegt. Genau auf beiden Ringen landen
 * Kanten der Form 2.418 x n + 7 (2.425, 4.843), weil 2.418 das kleinste gemeinsame
 * Vielfache von 2 x 31 und 2 x 39 ist.
 *
 * <p>Die Mitte ist immer {@code -wegBreite/2}, also -3,5 - unabhaengig davon, wie viele
 * Zellen die Grenze umfasst. Deshalb bleibt sie bei jeder spaeteren Erweiterung gleich,
 * und Erweitern ist rein additiv: Was heute drin liegt, liegt auch danach drin.
 */
public final class Stadtgrenze {

    /** Bukkits Hoechstmass fuer die Weltgrenze - und die Vorgabe einer frischen Welt. */
    public static final double WELTGRENZE_HOECHSTMASS = Grenzregel.HOECHSTMASS;

    /** Die Kante aus Plan Abschnitt 4. Rueckfall, wenn die Einstellung unbrauchbar ist. */
    public static final int MARKSTADT_KANTE = 3000;

    private final Rasterplan plan;
    private final int zellenX;
    private final int zellenZ;

    private Stadtgrenze(Rasterplan plan, int zellenX, int zellenZ) {
        this.plan = plan;
        this.zellenX = zellenX;
        this.zellenZ = zellenZ;
    }

    /**
     * Die Grenze zu einer gewuenschten Kante - abgerundet auf ganze Rasterzellen und auf
     * eine gerade Zellenzahl.
     *
     * <p>Gerade muss die Zahl sein, damit die Zellen symmetrisch um den Ursprung liegen und
     * die Mitte wirklich {@code -wegBreite/2} ist. Bei ungerader Zahl laege das Fenster um
     * eine ganze Rasterzelle schief, und {@link #kante()} waere keine ehrliche Angabe mehr.
     *
     * @throws IllegalArgumentException wenn die Kante keine zwei Zellen traegt oder
     *                                  oberhalb dessen liegt, was eine Weltgrenze annimmt
     */
    public static Stadtgrenze ausKante(Rasterplan plan, int gewuenschteKante) {
        int mindestens = mindestKante(plan);
        if (gewuenschteKante < mindestens) {
            throw new IllegalArgumentException("Die Kante muss mindestens " + mindestens
                    + " sein, damit zwei Rasterzellen hineinpassen, nicht " + gewuenschteKante);
        }
        if (gewuenschteKante > WELTGRENZE_HOECHSTMASS) {
            throw new IllegalArgumentException("Eine Weltgrenze nimmt hoechstens "
                    + (long) WELTGRENZE_HOECHSTMASS + " an, nicht " + gewuenschteKante);
        }
        int frei = gewuenschteKante - plan.wegBreite();
        return new Stadtgrenze(plan, 2 * (frei / (2 * plan.rasterWeiteX())),
                2 * (frei / (2 * plan.rasterWeiteZ())));
    }

    /** Die Grenze einer Markstadt ohne Rasterstempel ({@link Rasterplan#alt()}), Plan 4. */
    public static Stadtgrenze alt() {
        return ausKante(Rasterplan.alt(), MARKSTADT_KANTE);
    }

    /** Die kleinste Kante, die noch eine Stadt ergibt: zwei Rasterzellen je Achse und ein Weg. */
    public static int mindestKante(Rasterplan plan) {
        return 2 * Math.max(plan.rasterWeiteX(), plan.rasterWeiteZ()) + plan.wegBreite();
    }

    /**
     * Welche Kante wirklich gilt - die eine Stelle, an der ueber das Verkleinern
     * entschieden wird.
     *
     * <p>Eine Weltgrenze wird nie nach innen geschoben; Plan 12a.6 fuehrt sie als nur
     * lesbar. Eine bezahlte Parzelle darf nicht vor die Tuer geraten, nur weil jemand eine
     * Zahl in einer Datei kleiner macht. Deshalb gilt der groessere Wert aus Einstellung
     * und dem, was in der Welt steht - und die Parzellennummern werden aus genau dieser
     * Zahl abgeleitet. Dadurch kann das, was der Spieler sieht, nie von dem abweichen, was
     * {@code nehmen()} zulaesst.
     *
     * <p>Nach oben gibt es die Gegenrichtung: Mehr als eine Verdopplung ist genauso
     * unumkehrbar wie eine Verkleinerung und braucht deshalb eine zweite Bestaetigung
     * (Plan 12a.6, Schranken gegen Vertipper).
     *
     * @param ausEinstellung   was in der Einstellungsdatei steht
     * @param inDerWelt        was die Welt heute als Kante fuehrt
     * @param sprungBestaetigt ob ein Sprung ueber das Doppelte ausdruecklich bestaetigt ist
     */
    public static int wirksameKante(Rasterplan plan, int ausEinstellung, double inDerWelt,
                                    boolean sprungBestaetigt) {
        // Die Regel selbst steht in Grenzregel - sie gilt fuer jede Welt und nicht nur fuer
        // die mit einem Raster. Hier bleibt nur, was die Markstadt ausmacht: ihr
        // Mindestmass sind zwei Rasterzellen, und ihr Rueckfall ist die Kante aus Plan 4.
        //
        // Der Riegel nach unten ist wichtiger, als er aussieht: Ohne ihn wuerde ausKante()
        // weiter unten werfen - mitten im Start, zwischen Welt und Schutzwache.
        return (int) Grenzregel.wirksam(ausEinstellung, inDerWelt, mindestKante(plan),
                MARKSTADT_KANTE, sprungBestaetigt);
    }

    /** Der Text, mit dem ein Sprung ueber das Doppelte bestaetigt wird, etwa "2989 -> 8000". */
    public static String sprungText(int ausEinstellung, double inDerWelt) {
        return Grenzregel.sprungText(ausEinstellung, inDerWelt);
    }

    public Rasterplan plan() {
        return plan;
    }

    /** Wie viele Rasterzellen auf der X-Achse liegen - immer gerade. */
    public int zellenX() {
        return zellenX;
    }

    /** Wie viele Rasterzellen auf der Z-Achse liegen - immer gerade. */
    public int zellenZ() {
        return zellenZ;
    }

    /** Kleinste Parzellennummer auf der X-Achse. */
    public int vonX() {
        return -zellenX / 2;
    }

    /** Groesste Parzellennummer auf der X-Achse. */
    public int bisX() {
        return zellenX / 2 - 1;
    }

    /** Kleinste Parzellennummer auf der Z-Achse. */
    public int vonZ() {
        return -zellenZ / 2;
    }

    /** Groesste Parzellennummer auf der Z-Achse. */
    public int bisZ() {
        return zellenZ / 2 - 1;
    }

    /** Kleinste Nummer auf irgendeiner Achse - der Zahlenbereich im Befehlsbaum. */
    public int vonNummer() {
        return Math.min(vonX(), vonZ());
    }

    /** Groesste Nummer auf irgendeiner Achse; die genaue Pruefung macht enthaeltParzelle. */
    public int bisNummer() {
        return Math.max(bisX(), bisZ());
    }

    /** Die Nummernbereiche fuer Meldungen, etwa "X -48..47, Z -38..37". */
    public String bereichText() {
        return "X " + vonX() + ".." + bisX() + ", Z " + vonZ() + ".." + bisZ();
    }

    /** Wie viele Parzellen die Stadt insgesamt hat. */
    public long parzellenZahl() {
        return (long) zellenX * zellenZ;
    }

    /** Liegt diese Parzelle in der Stadt? */
    public boolean enthaeltParzelle(int parzelleX, int parzelleZ) {
        return parzelleX >= vonX() && parzelleX <= bisX()
                && parzelleZ >= vonZ() && parzelleZ <= bisZ();
    }

    /**
     * Liegt die Parzelle an dieser Weltkoordinate in der Stadt?
     *
     * <p>Antwortet ueber die Parzellennummer und nicht ueber den Block: Eine Parzelle, die
     * zur Haelfte draussen laege, ist damit von vornherein unmoeglich. Achtung - der
     * aeusserste Weg ist innerhalb der Grenze begehbar, gehoert aber zur Rasterzelle
     * davor. Wer eine Meldung fuer den Spieler baut, fragt deshalb erst
     * {@link Rasterplan#feldBei} und erst danach hier.
     */
    public boolean enthaelt(int weltX, int weltZ) {
        return enthaeltParzelle(plan.parzelleX(weltX), plan.parzelleZ(weltZ));
    }

    /** Die Kantenlaenge der Weltgrenze - ein Durchmesser, kein Radius. */
    public double kante() {
        return (double) Math.max((long) plan.rasterWeiteX() * zellenX,
                (long) plan.rasterWeiteZ() * zellenZ) + plan.wegBreite();
    }

    /** Die Mitte der Weltgrenze auf beiden Achsen. Immer -wegBreite/2. */
    public double mitte() {
        return -plan.wegBreite() / 2.0;
    }

    /**
     * Kleinste Weltkoordinate innerhalb der Grenze, auf beiden Achsen gleich (die Grenze
     * ist ein Quadrat um {@link #mitte()}). Auf der laengeren Achse ist das die aeussere
     * Randmauer, auf der anderen liegt davor noch der Streifen ohne Parzelle.
     */
    public int kleinsterBlock() {
        return (int) Math.ceil(mitte() - kante() / 2.0);
    }

    /** Groesste Weltkoordinate innerhalb der Grenze, auf beiden Achsen gleich. */
    public int groessterBlock() {
        return (int) Math.ceil(mitte() + kante() / 2.0) - 1;
    }
}
