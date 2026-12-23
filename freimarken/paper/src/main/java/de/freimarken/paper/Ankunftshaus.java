package de.freimarken.paper;

import de.freimarken.kern.Inselplan;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Stadtfeldplan;
import de.freimarken.kern.Wolkenplan;
import java.util.Optional;
import org.bukkit.Material;
import org.bukkit.World;

/**
 * Die zehn Ankunftshaeuser [R61a] - je Welt eines, die Datei liegt im Jar unter
 * {@code ankunft/<welt>.nbt}.
 *
 * <p>Altfurt fehlt mit Absicht: Dort steht die gebaute Stadt, und ihr Erscheinungspunkt
 * gehoert zu ihr. Eine Welt, die ein Betreiber dazutraegt, hat kein Haus - sie verhaelt sich
 * wie vorher.
 */
enum Ankunftshaus {

    MARKSTADT("markstadt", Material.DIRT, Material.GRASS_BLOCK),
    HAFENWERDER("hafenwerder", Material.DIRT, Material.GRASS_BLOCK),
    WOLKENWERDER("wolkenwerder", Material.WHITE_WOOL, Material.WHITE_WOOL),
    FREISTAEDTE("freistaedte", Material.DIRT, Material.GRASS_BLOCK),
    HOCHWALD("hochwald", Material.DIRT, Material.PODZOL),
    KORNMARK("kornmark", Material.DIRT, Material.COARSE_DIRT),
    STOLLENBERG("stollenberg", Material.COBBLED_DEEPSLATE, Material.TUFF),
    NETHER("nether", Material.BLACKSTONE, Material.BLACKSTONE),
    END("end", Material.END_STONE, Material.END_STONE),
    VOGTEI("vogtei", Material.DIRT, Material.GRASS_BLOCK);

    /** Woher Hoehe und Platz kommen - folgt aus der Art der Welt, nicht aus ihrem Namen. */
    enum Lage {
        /** Feste Bodenhoehe aus {@link Stadtboden}. */
        RASTER,
        /** Feste Bodenhoehe aus {@link Inselboden}. */
        INSEL,
        /** Feste Bodenhoehe aus {@link Wolkenboden}; ringsum ist Leere, gefuellt wird nie. */
        WOLKE,
        /** Feste Bodenhoehe aus {@link Feldboden}. */
        STADTFELD,
        /** Gewachsenes Gelaende - die Hoehe wird gemessen. */
        GELAENDE,
        /** Unter der Decke und ueber dem Lavasee - die Hoehe wird gesucht. */
        NETHER,
        /** Auf der Hauptinsel, ausserhalb der Saeulen - auch der Ort wird gesucht. */
        ENDE
    }

    private final String welt;
    private final Material fuellung;
    private final Material deckschicht;

    Ankunftshaus(String welt, Material fuellung, Material deckschicht) {
        this.welt = welt;
        this.fuellung = fuellung;
        this.deckschicht = deckschicht;
    }

    /** Der Name der Welt, wie er unter {@code welten:} steht. */
    String welt() {
        return welt;
    }

    /** Womit Loecher unter Haus und Vorplatz gefuellt werden. */
    Material fuellung() {
        return fuellung;
    }

    /** Was obenauf liegt, wo Vorplatz und Rand neuen Boden brauchen. */
    Material deckschicht() {
        return deckschicht;
    }

    /** Der Pfad der Datei im Jar. */
    String datei() {
        return "ankunft/" + welt + ".nbt";
    }

    /** Welche Lage aus Art und Umgebung folgt - ohne {@code default}, siehe Weltangabe.Art. */
    static Lage lage(Weltangabe.Art art, World.Environment umgebung) {
        return switch (art) {
            case RASTER -> Lage.RASTER;
            case INSELN -> Lage.INSEL;
            case WOLKEN -> Lage.WOLKE;
            case STADTFELDER -> Lage.STADTFELD;
            case GEWOEHNLICH, FLACH, LEER -> switch (umgebung) {
                case NETHER -> Lage.NETHER;
                case THE_END -> Lage.ENDE;
                default -> Lage.GELAENDE;
            };
        };
    }

    /** Der oberste Bodenblock in Welten mit fester Hoehe - er wird zum Fussboden des Hauses. */
    static int bodenhoehe(Lage lage) {
        return switch (lage) {
            case RASTER -> Stadtboden.BODEN;
            case INSEL -> Inselboden.BODEN;
            case WOLKE -> Wolkenboden.BODEN;
            case STADTFELD -> Feldboden.BODEN;
            case GELAENDE, NETHER, ENDE -> throw new IllegalArgumentException(lage
                    + " hat keine feste Bodenhoehe - sie wird gemessen");
        };
    }

    /** Das Ankunftsfeld einer Felderwelt, ueber die ganze Hoehe - leer in jeder anderen. */
    static Optional<Quader> feld(Lage lage, Wolkenplan wolken) {
        return switch (lage) {
            case INSEL -> {
                Inselplan plan = Inselplan.hafenwerder();
                yield Optional.of(feld(plan.feldAnfang(Inselplan.ANKUNFTSINSEL),
                        plan.feldKante()));
            }
            case WOLKE -> Optional.of(feld(wolken.feldAnfang(0), wolken.feldKante()));
            case STADTFELD -> {
                Stadtfeldplan plan = Stadtfeldplan.freistaedte();
                yield Optional.of(feld(plan.feldAnfang(0), plan.feldKante()));
            }
            case RASTER, GELAENDE, NETHER, ENDE -> Optional.empty();
        };
    }

    private static Quader feld(int anfang, int kante) {
        return new Quader(anfang, Short.MIN_VALUE, anfang, anfang + kante - 1,
                Short.MAX_VALUE, anfang + kante - 1);
    }
}
