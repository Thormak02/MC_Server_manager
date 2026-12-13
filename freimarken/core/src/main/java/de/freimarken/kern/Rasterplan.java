package de.freimarken.kern;

/**
 * Die Geometrie der Markstadt: Wo ist Parzelle, wo Mauer, wo Weg.
 *
 * <p>Reine Rechnerei, bewusst ohne Minecraft. Derselbe Plan beantwortet drei Fragen, die
 * sonst an drei Stellen auseinanderlaufen wuerden: Was erzeugt der Weltgenerator? Wem
 * gehoert der Block, auf den jemand klickt? Welche Flaeche raeumt ein Zuruecksetzen?
 *
 * <p>Die Parzelle ist ein RECHTECK: {@code breite} auf der X-Achse, {@code tiefe} auf der
 * Z-Achse [Nutzerentscheid 12.12.2026: 24 x 32 statt 64 x 64, Weg bleibt 7]. Die Masse
 * stehen in der config.yml (welten.markstadt.raster), nicht hier - eine Welt haelt aber
 * das Raster fest, mit dem sie entstand (Rasterstempel), und das gilt dann fuer sie.
 *
 * <p>Aufbau einer Rasterzelle auf einer Achse bei Parzelle 24 und Weg 7 (Weite 31):
 *
 * <pre>
 *   0 .. 23   Parzelle   (24 Felder, voll bebaubar)
 *       24    Mauer      (Rand zur eigenen Parzelle)
 *   25 .. 29  Weg        (5 Felder begehbar)
 *       30    Mauer      (Rand zur naechsten Parzelle)
 * </pre>
 *
 * <p>Die Parzelle bleibt damit volle 24 x 32 - die Mauer steht auf dem Weg, nicht auf dem
 * Bauland. Wer 24 x 32 verspricht, sollte 24 x 32 liefern.
 */
public final class Rasterplan {

    /** Welche Art Feld an einer Stelle liegt. */
    public enum Feld {
        /** Bauland. */
        PARZELLE,
        /** Umrandung einer Parzelle. */
        MAUER,
        /** Begehbarer Weg zwischen den Parzellen. */
        WEG
    }

    /** Vorgabe der Parzellenbreite (X), wenn die config.yml nichts Brauchbares nennt. */
    public static final int VORGABE_BREITE = 24;
    /** Vorgabe der Parzellentiefe (Z). */
    public static final int VORGABE_TIEFE = 32;
    /** Vorgabe der Wegbreite samt beider Mauern. */
    public static final int VORGABE_WEG = 7;

    private final int breite;
    private final int tiefe;
    private final int wegBreite;

    /**
     * Ein quadratischer Plan - fuer Proben und fuer {@link #alt()}.
     *
     * @param parzellenKante Kantenlaenge der Parzelle in Bloecken, mindestens 1
     * @param wegBreite      Breite des Wegs inklusive beider Mauern, mindestens 2
     */
    public Rasterplan(int parzellenKante, int wegBreite) {
        this(parzellenKante, parzellenKante, wegBreite);
    }

    /**
     * @param breite    Parzellenbreite auf der X-Achse, mindestens 1
     * @param tiefe     Parzellentiefe auf der Z-Achse, mindestens 1
     * @param wegBreite Breite des Wegs inklusive beider Mauern, mindestens 2
     */
    public Rasterplan(int breite, int tiefe, int wegBreite) {
        if (breite < 1 || tiefe < 1) {
            throw new IllegalArgumentException(
                    "Parzellenmasse muessen mindestens 1 sein, nicht " + breite + " x " + tiefe);
        }
        if (wegBreite < 2) {
            throw new IllegalArgumentException(
                    "Der Weg braucht Platz fuer zwei Mauern, also mindestens 2, nicht "
                            + wegBreite);
        }
        this.breite = breite;
        this.tiefe = tiefe;
        this.wegBreite = wegBreite;
    }

    /** Die Vorgabe ab Werk: 24 x 32, Weg 7 [Nutzerentscheid 12.12.2026]. */
    public static Rasterplan vorgabe() {
        return new Rasterplan(VORGABE_BREITE, VORGABE_TIEFE, VORGABE_WEG);
    }

    /**
     * Das Raster jeder Welt, die noch keinen Rasterstempel traegt: 64 x 64, Weg 7.
     *
     * <p>Bis zum 12.12.2026 stand dieses Raster fest im Code, und jede bis dahin erzeugte
     * Markstadt hat es. Eine solche Welt bekommt NIE stillschweigend das Raster aus der
     * config.yml - sonst laege ein neues Raster quer ueber verkauften Parzellen.
     */
    public static Rasterplan alt() {
        return new Rasterplan(64, 64, 7);
    }

    /** Der Rasterstempel als Text, etwa "24x32x7" (Breite x Tiefe x Weg). */
    public String alsText() {
        return breite + "x" + tiefe + "x" + wegBreite;
    }

    /**
     * Liest einen Rasterstempel wie "24x32x7".
     *
     * @throws IllegalArgumentException wenn der Text kein gueltiges Raster nennt
     */
    public static Rasterplan ausText(String text) {
        String[] teile = text == null ? new String[0] : text.trim().split("x");
        if (teile.length != 3) {
            throw new IllegalArgumentException("Kein Rasterstempel: " + text);
        }
        try {
            return new Rasterplan(Integer.parseInt(teile[0].trim()),
                    Integer.parseInt(teile[1].trim()), Integer.parseInt(teile[2].trim()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Kein Rasterstempel: " + text, e);
        }
    }

    /** Parzellenbreite auf der X-Achse. */
    public int parzellenBreite() {
        return breite;
    }

    /** Parzellentiefe auf der Z-Achse. */
    public int parzellenTiefe() {
        return tiefe;
    }

    public int wegBreite() {
        return wegBreite;
    }

    /** Weite einer Rasterzelle auf der X-Achse: Parzellenbreite plus Weg. */
    public int rasterWeiteX() {
        return breite + wegBreite;
    }

    /** Weite einer Rasterzelle auf der Z-Achse: Parzellentiefe plus Weg. */
    public int rasterWeiteZ() {
        return tiefe + wegBreite;
    }

    /**
     * Was an dieser Weltkoordinate liegt.
     *
     * <p>Die beiden Achsen werden einzeln eingeordnet und dann zusammengefuehrt: Ein Weg
     * gewinnt immer, damit sich Wege kreuzen koennen, statt an jeder Kreuzung eine Mauer
     * stehen zu haben. Zwei Parzellenachsen ergeben Bauland, alles uebrige ist Mauer.
     */
    public Feld feldBei(int x, int z) {
        Feld aufX = aufAchse(x, breite, rasterWeiteX());
        Feld aufZ = aufAchse(z, tiefe, rasterWeiteZ());
        if (aufX == Feld.WEG || aufZ == Feld.WEG) {
            return Feld.WEG;
        }
        if (aufX == Feld.PARZELLE && aufZ == Feld.PARZELLE) {
            return Feld.PARZELLE;
        }
        return Feld.MAUER;
    }

    private static Feld aufAchse(int wert, int kante, int weite) {
        int imRaster = Math.floorMod(wert, weite);
        if (imRaster < kante) {
            return Feld.PARZELLE;
        }
        if (imRaster == kante || imRaster == weite - 1) {
            return Feld.MAUER;
        }
        return Feld.WEG;
    }

    /**
     * Ob diese X-Koordinate im Band aus Mauer und Weg liegt.
     *
     * <p>Dort grenzen zwei Zellen aneinander: die, die {@link #parzelleX} nennt, und die
     * naechste. Auf Bauland ist es nur eine. Dieser Unterschied traegt
     * {@link #imInneren} - und er ist auch der Grund, warum ein Schreibbefehl seine Zeile
     * nie aus {@code parzelleX} eines Wegfeldes ziehen darf: Er traefe immer die
     * kleinere der beiden Nachbarzellen, also unter Umstaenden fremdes Grundstueck.
     */
    public boolean zwischenZellenX(int x) {
        return Math.floorMod(x, rasterWeiteX()) >= breite;
    }

    /** Wie {@link #zwischenZellenX}, auf der Z-Achse. */
    public boolean zwischenZellenZ(int z) {
        return Math.floorMod(z, rasterWeiteZ()) >= tiefe;
    }

    /** Ob eine Rasterzelle zu einer betrachteten Flaeche gehoert. */
    @FunctionalInterface
    public interface ZellenPruefung {

        boolean gehoert(int zelleX, int zelleZ);
    }

    /**
     * Liegt diese Weltkoordinate im INNEREN einer Flaeche aus Rasterzellen?
     *
     * <p>Anliegend sind EINE Zelle auf Bauland, ZWEI auf einem Streifen zwischen zwei
     * Zellen und VIER auf einer Kreuzung. Innen liegt die Koordinate nur, wenn alle
     * anliegenden Zellen dazugehoeren.
     *
     * <p>Alle, nicht irgendeine: Bei der L-Form aus 0/0, 1/0 und 0/1 liegt die Kreuzung
     * zwischen allen vieren - aber die vierte Zelle 1/1 ist fremdes Grundstueck. Wuerde
     * dort gefuellt, bekaeme der Nachbar einen Grasfleck vor die Tuer, ueber den jeder
     * auf sein Grundstueck sieht.
     *
     * <p>Der Aussenring einer Gruppe bleibt damit von selbst Weg: Dort liegt jenseits des
     * Bandes immer eine Zelle, die nicht dazugehoert. Das ist gewollt - ohne ihn waere
     * die Gruppe von aussen nicht mehr abgegrenzt.
     */
    public boolean imInneren(int weltX, int weltZ, ZellenPruefung gehoertDazu) {
        int vonX = parzelleX(weltX);
        int vonZ = parzelleZ(weltZ);
        int bisX = zwischenZellenX(weltX) ? vonX + 1 : vonX;
        int bisZ = zwischenZellenZ(weltZ) ? vonZ + 1 : vonZ;
        for (int x = vonX; x <= bisX; x++) {
            for (int z = vonZ; z <= bisZ; z++) {
                if (!gehoertDazu.gehoert(x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Nummer der Parzelle auf der X-Achse; auch negativ, Parzelle 0 beginnt bei x=0. */
    public int parzelleX(int x) {
        return Math.floorDiv(x, rasterWeiteX());
    }

    /** Nummer der Parzelle auf der Z-Achse. */
    public int parzelleZ(int z) {
        return Math.floorDiv(z, rasterWeiteZ());
    }

    /** Kleinste X-Koordinate der Parzelle mit dieser Nummer. */
    public int ursprungX(int parzelleX) {
        return parzelleX * rasterWeiteX();
    }

    /** Kleinste Z-Koordinate der Parzelle mit dieser Nummer. */
    public int ursprungZ(int parzelleZ) {
        return parzelleZ * rasterWeiteZ();
    }

    /** Mitte der Parzelle auf der X-Achse - der Punkt, auf den man teleportiert. */
    public int mitteX(int parzelleX) {
        return ursprungX(parzelleX) + breite / 2;
    }

    /** Mitte der Parzelle auf der Z-Achse. */
    public int mitteZ(int parzelleZ) {
        return ursprungZ(parzelleZ) + tiefe / 2;
    }

    /** Wie viele Bloecke eine Parzelle bedeckt - fuer Preis und Aufwandsabschaetzung. */
    public long flaeche() {
        return (long) breite * tiefe;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Rasterplan r && r.breite == breite && r.tiefe == tiefe
                && r.wegBreite == wegBreite;
    }

    @Override
    public int hashCode() {
        return (breite * 31 + tiefe) * 31 + wegBreite;
    }

    @Override
    public String toString() {
        return alsText();
    }
}
