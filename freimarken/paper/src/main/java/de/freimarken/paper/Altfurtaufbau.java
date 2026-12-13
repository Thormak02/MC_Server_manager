package de.freimarken.paper;

import de.freimarken.kern.Bauplan;
import de.freimarken.kern.Bautenverzeichnis;
import de.freimarken.kern.Platzhalterbau;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Richtung;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Sign;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.sign.Side;

/**
 * Setzt die Platzhalterbauten in Altfurt - die Hand, die dort die Haeuser macht.
 *
 * <p>Bis zum 23.11.2026 war das Handarbeit: "Programm
 * setzt keine Bloecke in Altfurt". Der Mangel daran ist nicht die Muehe, sondern die
 * Haltbarkeit: Ein von Hand gesetztes Haus ueberlebt keinen Weltverlust, und keine Probe
 * haelt, dass der Quader in der {@code config.yml} zu dem passt, was wirklich steht.
 *
 * <p><b>Geschrieben wird der GANZE Quader, auch die Luft darin</b> - dieselbe tragende
 * Entscheidung wie bei {@code Wolkenaufbau}: Damit sind Aufsetzen und Zuruecksetzen
 * dieselbe Hand. Wer nur die Schale setzte und das Innere ausliesse, hinterliesse beim
 * zweiten Lauf, was vorher dort stand - und ein Haus saehe anders aus als das andere.
 *
 * <p>Die Bloecke gehen OHNE Physik in die Welt ({@code Weltgriff#setze}): Bei neun
 * Haeusern sind das fast sechstausend Bloecke, und wenn jeder davon seine Nachbarn
 * benachrichtigt, steht der Server.
 *
 * <p>Der {@code Weltgriff} kommt JE AUFRUF und nicht als Feld - wie bei
 * {@code Wolkenaufbau}: Die Welt kann beim Start gefehlt haben und spaeter da sein, und
 * ein gemerkter Griff auf eine entladene Welt waere ein Griff ins Leere.
 */
final class Altfurtaufbau {

    /**
     * Tuer und Schild setzen - die zweite Bukkit-Naht dieser Klasse.
     *
     * <p>Getrennt vom {@link Weltgriff}, weil es etwas anderes ist: Jener setzt einen
     * Block, dies setzt einen Block MIT DATEN und beschreibt ein Blockwesen. Eine Tuer
     * traegt eine Richtung, eine Haelfte und ein Scharnier; ein Schild traegt Zeilen.
     *
     * <p>Und sie MUSS eine Naht sein - dieselbe Lage wie beim {@code Truhengriff} der
     * Wolkeninsel: {@code Material.createBlockData()} geht ueber
     * {@code Bukkit.getServer()} und wirft ohne laufenden Server. Waere sie keine Naht,
     * liesse sich das Setzen von keiner Probe durchlaufen.
     *
     * <p>Hereingegeben werden eine {@link Richtung}, ein {@link Material} und ZEILEN
     * als Text - keine Blockdaten und keine fertigen Bauteile. Dieselbe Linie wie beim
     * {@code Truhengriff}, der Namen und Anzahlen nimmt: Alles andere zoege Bukkit in
     * die Geometrie des Kerns.
     */
    interface Feingriff {

        /**
         * Setzt eine Tuer: BEIDE Haelften, bei {@code y} die untere.
         *
         * <p>Zwei Bloecke und nicht einer: Eine halbe Tuer ist nichts, was Minecraft
         * stehen laesst. Ohne Physik, wie alles hier - mit Nachbarschaftsmeldungen fiele
         * sie, noch waehrend die Wand daneben entsteht.
         */
        void setzeTuer(int x, int y, int z, Richtung zeigt, Material art);

        /** Haengt ein Wandschild auf und beschreibt seine Vorderseite. */
        void setzeSchild(int x, int y, int z, Richtung zeigt, Material art,
                List<String> zeilen);

        /**
         * Setzt eine Dachtreppe, die in diese Richtung BERGAUF steigt.
         *
         * <p><b>Warum das eine eigene Naht braucht</b> [23.11.2026]: Der
         * {@link Weltgriff} setzt einen Block OHNE Blockdaten. Eine Treppe bekommt dann
         * die Vorgabe {@code facing=north} - auf den Bildern des ersten Versuchs zeigten
         * ALLE Dachtreppen nach Norden, und eine der zwei Dachseiten lag damit falsch
         * herum. Das war der groesste Mangel der ersten Fassung.
         *
         * <p>Die Richtung zeigt zum FIRST, an Mojangs eigenen Daechern gemessen: Dort
         * traegt die Traufenreihe im Norden {@code facing=south}.
         */
        void setzeDachtreppe(int x, int y, int z, Richtung bergauf, Material art);

        /**
         * Setzt eine Glasscheibe, die sich nach BEIDEN Seiten dieser Achse verbindet.
         *
         * <p>Ohne Blockdaten steht eine Scheibe als Pfosten mitten im Wandfeld, statt die
         * Fuge zu fuellen - dieselbe Lage wie bei der Dachtreppe, und derselbe Grund: Der
         * Weltgriff setzt einen Block, keine Blockdaten, und Physik waehrend des Bauens
         * laesst Tuer und Schild fallen.
         *
         * <p>{@code achse} ist EINE Richtung; die zweite Seite ist ihre Gegenrichtung.
         */
        void setzeFensterscheibe(int x, int y, int z, Richtung achse, Material art);

        /**
         * Legt einen Balken auf diese Achse.
         *
         * <p>Ohne Blockdaten liegt ein Balken mit {@code axis=y} - am Server gemessen.
         * Die geschaelte Laengstextur laeuft dann senkrecht ueber einen waagerechten
         * Balken, und das Band sieht aus wie gestapelte Pfosten.
         */
        void setzeBalkenachse(int x, int y, int z, Richtung achse, Material art);

        /**
         * Setzt eine Leiter, die in diese Richtung ZEIGT.
         *
         * <p>Eine Leiter ohne Blockdaten haengt an der Vorgabeseite - also an der
         * falschen Wand. Dieselbe Falle wie bei Dachtreppe, Glasscheibe und liegendem
         * Balken, und darum derselbe Weg: eine eigene Naht.
         *
         * @param zeigt die Richtung, in die der Kletterer schaut - VON der Wand weg
         */
        void setzeLeiter(int x, int y, int z, Richtung zeigt, Material art);

        /** Der Griff auf die echte Welt. */
        record AufDerWelt(World welt) implements Feingriff {

            @Override
            public void setzeTuer(int x, int y, int z, Richtung zeigt, Material art) {
                // JE HAELFTE EIN EIGENES Blockdatum und nicht zweimal dasselbe Objekt:
                // setBlockData kopiert nicht zwingend, und eine geteilte Fassung haette
                // am Ende zwei obere Haelften.
                BlockData unten = haelfte(art, zeigt, Bisected.Half.BOTTOM);
                BlockData oben = haelfte(art, zeigt, Bisected.Half.TOP);
                if (unten == null || oben == null) {
                    // Kein Wurf: Der Leser hat den Block schon geprueft und beklagt. Das
                    // Haus steht dann, nur die Tuer nicht - und ein Wurf hier liesse den
                    // Betreiber mit einem halben Altfurt und einer Ausnahme im Protokoll
                    // stehen.
                    return;
                }
                welt.getBlockAt(x, y, z).setBlockData(unten, false);
                welt.getBlockAt(x, y + 1, z).setBlockData(oben, false);
            }

            private static BlockData haelfte(Material art, Richtung zeigt,
                    Bisected.Half haelfte) {
                BlockData daten = art.createBlockData();
                if (!(daten instanceof Door tuer)) {
                    return null;
                }
                tuer.setFacing(blockseite(zeigt));
                tuer.setHalf(haelfte);
                // LINKS und zu: Ein Platzhalter mit offener Tuer sieht aus wie einer, in
                // dem jemand war.
                tuer.setHinge(Door.Hinge.LEFT);
                tuer.setOpen(false);
                return tuer;
            }

            @Override
            public void setzeSchild(int x, int y, int z, Richtung zeigt, Material art,
                    List<String> zeilen) {
                BlockData daten = art.createBlockData();
                if (!(daten instanceof WallSign wandschild)) {
                    return;
                }
                wandschild.setFacing(blockseite(zeigt));
                Block block = welt.getBlockAt(x, y, z);
                block.setBlockData(wandschild, false);
                if (!(block.getState() instanceof Sign schild)) {
                    // Kann nur vorkommen, wenn zwischen dem Setzen und dieser Zeile etwas
                    // anderes dort steht - dieselbe Lage wie bei der Truhe der Insel.
                    return;
                }
                var seite = schild.getSide(Side.FRONT);
                for (int zeile = 0; zeile < zeilen.size() && zeile < SCHILDZEILEN;
                        zeile++) {
                    seite.line(zeile, Component.text(zeilen.get(zeile)));
                }
                // force=true, applyPhysics=false: Das Schild haengt an der Wand, und eine
                // Physikmeldung liesse es fallen, bevor der Nachbarblock steht.
                schild.update(true, false);
            }

            @Override
            public void setzeDachtreppe(int x, int y, int z, Richtung bergauf,
                    Material art) {
                BlockData daten = art.createBlockData();
                if (!(daten instanceof Stairs treppe)) {
                    // Kein Wurf: Wer in der Dachart einen Block eintraegt, der keine
                    // Treppe ist, bekommt ein flaches Dach und keine Ausnahme im
                    // Protokoll. Der Weltgriff hat den Block schon gesetzt.
                    return;
                }
                treppe.setFacing(blockseite(bergauf));
                // UNTEN und GERADE: Die obere Haelfte waere ein Vordach, und eine Ecke
                // (inner/outer) entsteht nur dort, wo zwei Daecher sich treffen - das
                // tun die zwei Seiten eines Satteldachs nie.
                treppe.setHalf(Bisected.Half.BOTTOM);
                treppe.setShape(Stairs.Shape.STRAIGHT);
                welt.getBlockAt(x, y, z).setBlockData(treppe, false);
            }

            @Override
            public void setzeFensterscheibe(int x, int y, int z, Richtung achse,
                    Material art) {
                BlockData daten = art.createBlockData();
                if (!(daten instanceof MultipleFacing scheibe)) {
                    // Kein Wurf: Wer in der Palette ein Fenster eintraegt, das keine
                    // Scheibe ist (etwa Glas als Vollblock), bekommt eben einen
                    // Vollblock. Der Weltgriff hat ihn schon gesetzt.
                    return;
                }
                // BEIDE Seiten der Achse: Eine Scheibe, die nur nach einer Seite
                // verbunden ist, endet mitten in der Fuge.
                scheibe.setFace(blockseite(achse), true);
                scheibe.setFace(blockseite(Bauplan.gegenrichtung(achse)), true);
                welt.getBlockAt(x, y, z).setBlockData(scheibe, false);
            }

            @Override
            public void setzeLeiter(int x, int y, int z, Richtung zeigt, Material art) {
                BlockData daten = art.createBlockData();
                if (!(daten instanceof Directional leiter)) {
                    // Kein Wurf, dieselbe Linie wie bei der Tuer: Das Haus steht dann,
                    // nur die Leiter nicht.
                    return;
                }
                leiter.setFacing(blockseite(zeigt));
                welt.getBlockAt(x, y, z).setBlockData(leiter, false);
            }

            @Override
            public void setzeBalkenachse(int x, int y, int z, Richtung achse,
                    Material art) {
                BlockData daten = art.createBlockData();
                if (!(daten instanceof Orientable balken)) {
                    // Kein Wurf: Wer in der Palette einen Balken eintraegt, der keine
                    // Achse hat (etwa Bruchstein), bekommt eben einen Block ohne Achse.
                    return;
                }
                balken.setAxis(achse == Richtung.OST || achse == Richtung.WEST
                        ? Axis.X : Axis.Z);
                welt.getBlockAt(x, y, z).setBlockData(balken, false);
            }

            /** Die Bukkit-Seite zu einer Richtung - die EINE Stelle dieser Zuordnung. */
            private static BlockFace blockseite(Richtung zeigt) {
                return switch (zeigt) {
                    case NORD -> BlockFace.NORTH;
                    case OST -> BlockFace.EAST;
                    case SUED -> BlockFace.SOUTH;
                    case WEST -> BlockFace.WEST;
                };
            }
        }
    }

    /** So viele Zeilen traegt ein Schild - mehr nimmt Minecraft nicht an. */
    static final int SCHILDZEILEN = 4;

    private final Baustoffe stoffe;

    Altfurtaufbau(Baustoffe stoffe) {
        if (stoffe == null) {
            throw new IllegalArgumentException("Ohne Baustoffe gibt es keinen Bau");
        }
        this.stoffe = stoffe;
    }

    Baustoffe stoffe() {
        return stoffe;
    }

    /**
     * Ob dieser Bau schon steht - gefragt an EINEM Block.
     *
     * <p>Gefragt wird die SOCKELecke eine Ebene ueber dem Boden und NICHT der Boden selbst:
     * Altfurt ist eine Ebene, dort liegt auf Bodenhoehe ueberall schon etwas. Der Boden
     * koennte also nie zwischen "gebaut" und "unberuehrt" unterscheiden, die Wand sehr
     * wohl - ueber dem Boden einer Ebene ist Luft.
     *
     * <p><b>Es ist EIN Block, und das ist die Grenze dieser Frage</b>: Ein Haus, dem
     * jemand die Rueckwand abgetragen hat, gilt hier als stehend. Das ist die gewollte
     * Richtung - der naechste Start soll nicht ueber die Einrichtung eines Betreibers
     * hinwegbauen. Wer neu setzen will, nimmt diesen einen Block weg.
     */
    boolean stehtSchon(Platzhalterbau bau, Weltgriff griff) {
        if (bau == null || griff == null) {
            throw new IllegalArgumentException("Ohne Bau und Welt gibt es keine Antwort");
        }
        Quader bereich = bau.bereich();
        return griff.bei(bereich.vonX(), bereich.vonY() + 1, bereich.vonZ())
                == stoffe.block(bau.stil(), bau.dach(), Bauplan.Stueck.SOCKEL);
    }

    /** Welchen Weg ein Bau genommen hat. */
    enum Weg {
        /** Eine gespeicherte Struktur wurde gesetzt - Handarbeit, die ueberlebt. */
        STRUKTUR,
        /**
         * Nichts gesetzt: keine Datei, sie passt nicht oder liess sich nicht setzen. Der
         * gerechnete Rueckfall ist gestrichen [Nutzerentscheid 12.12.2026].
         */
        NICHTS
    }

    /**
     * Was beim Bauen herauskam.
     *
     * @param klage eine Zeile fuer den Betreiber, oder {@code null} - sie kommt bei
     *              {@link Weg#NICHTS}: Der Betreiber muss erfahren, warum der Bau nicht
     *              steht
     */
    record Ergebnis(Weg weg, int bloecke, String klage) {
    }

    /**
     * Setzt diesen Bau aus seiner gespeicherten Struktur.
     *
     * <p><b>Nur die Datei baut</b> [Nutzerentscheid 12.12.2026]: Der gerechnete Bauplan war
     * der Rueckfall, bis ein Haus gebaut und gesichert war. Altfurt ist gebaut und kommt
     * als Welt; ein gerechnetes Haus in ihr waere ein Fremdkoerper. Fehlt die Datei, wird
     * NICHTS gesetzt, und die Klage sagt es.
     *
     * <p><b>Welche Datei</b> entscheidet {@link Bauplan#dateilage}: die eigene oder die
     * Vorlage, ungedreht oder gedreht. Beides aus einer Hand, denn beides haengt
     * zusammen.
     *
     * <p>Passt die Struktur nicht in den Quader, wird sie NICHT gesetzt: Ein Haus, das
     * ueber seinen Quader hinausragt, steht in der Nachbarwand oder im Ankunftsweg - und
     * genau dagegen ist jeder Quader geprueft. Die Klage nennt beide Masse.
     */
    Ergebnis baue(Platzhalterbau bau, Strukturgriff strukturen) {
        if (bau == null || strukturen == null) {
            throw new IllegalArgumentException("Ohne Bau und Strukturgriff gibt es nichts"
                    + " zu bauen");
        }
        // WELCHE Datei und WIE gedreht kommt aus EINER Hand - eine eigene Datei steht
        // in der Weltlage und dreht sich nicht, eine Vorlage steht in der Normlage.
        Bauplan.Dateilage lage = Bauplan.dateilage(bau);
        int[] masse = strukturen.groesse(lage.datei());
        if (masse == null) {
            return new Ergebnis(Weg.NICHTS, 0, bau.schluessel() + ": keine Datei "
                    + lage.datei() + " - nichts gesetzt. Bauen, mit /freimarken altfurt"
                    + " sichern, neu starten.");
        }
        String klage = Bauplan.passtNicht(bau, masse[0], masse[1], masse[2]);
        if (klage != null) {
            return new Ergebnis(Weg.NICHTS, 0, bau.schluessel() + ": " + klage
                    + " Nichts gesetzt.");
        }
        int gesetzt = strukturen.setze(lage.datei(), bau.bereich(), lage.grad());
        if (gesetzt <= 0) {
            return new Ergebnis(Weg.NICHTS, 0, bau.schluessel() + ": die Datei liess sich"
                    + " nicht setzen - nichts gesetzt.");
        }
        return new Ergebnis(Weg.STRUKTUR, gesetzt, null);
    }

    /**
     * Was beim Sichern herauskam.
     *
     * @param gesichert die Namen, deren Quader in eine Datei geschrieben wurden
     * @param schonDa   die Namen, die schon eine Datei HABEN und darum ohne
     *                  Bestaetigung nicht ueberschrieben wurden
     * @param klagen    je Bau eine Zeile, wenn das Schreiben scheiterte
     * @param unbekannt der genannte Name, den es nicht gibt - sonst {@code null}
     */
    record Sicherung(List<String> gesichert, List<String> schonDa, List<String> klagen,
            String unbekannt) {
    }

    /**
     * Schreibt die Quader Altfurts in Strukturdateien - alle oder einen.
     *
     * <p><b>Der Gegenweg zu {@link #baue}</b>: Dort gewinnt die Datei, hier entsteht sie.
     * Wer ein Haus von Hand in den Quader baut, macht es damit haltbar; beim naechsten
     * Start wird es aus der Datei gesetzt; ohne Datei setzt der Start nichts und klagt
     * [Nutzerentscheid 12.12.2026].
     *
     * <p><b>Eine vorhandene Datei wird NICHT ohne Bestaetigung ueberschrieben.</b> Das ist
     * der einzige Schritt an Altfurt, den nichts heilt: Ein gerechnetes Haus gibt es nicht mehr,
     * und eine von Hand gebaute Datei laesst sich nicht wiederherstellen.
     * Steht die Datei schon und fehlt die Bestaetigung, kommt der Name in
     * {@code schonDa} - und der Aufrufer sagt dem Betreiber, wie er sie trotzdem
     * ueberschreibt. Dieselbe Linie wie bei {@code /freimarken besitz freigeben}.
     *
     * <p>Ein unbekannter Name ist KEINE stille Nichtbehandlung: Er kommt als
     * {@code unbekannt} zurueck, damit die Antwort die vorhandenen Namen nennen kann. Ein
     * Tippfehler, der nichts tut und nichts sagt, sieht aus wie ein stummer Fehlschlag.
     *
     * @param name {@code null} sichert alle Bauten des Verzeichnisses
     */
    Sicherung sichere(Bautenverzeichnis verzeichnis, Strukturgriff strukturen, String name,
            boolean bestaetigt) {
        if (verzeichnis == null || strukturen == null) {
            throw new IllegalArgumentException("Ohne Verzeichnis und Strukturgriff gibt es"
                    + " nichts zu sichern");
        }
        List<Platzhalterbau> welche;
        if (name == null) {
            welche = verzeichnis.alle();
        } else {
            Platzhalterbau einer = verzeichnis.mitNamen(name);
            if (einer == null) {
                return new Sicherung(List.of(), List.of(), List.of(), name);
            }
            welche = List.of(einer);
        }
        List<String> gesichert = new ArrayList<>();
        List<String> schonDa = new ArrayList<>();
        List<String> klagen = new ArrayList<>();
        for (Platzhalterbau bau : welche) {
            if (!bestaetigt && strukturen.groesse(bau.schluessel()) != null) {
                schonDa.add(bau.schluessel());
                continue;
            }
            String klage = strukturen.sichere(bau.schluessel(), bau.bereich());
            if (klage != null) {
                klagen.add(klage);
            } else {
                gesichert.add(bau.schluessel());
            }
        }
        return new Sicherung(List.copyOf(gesichert), List.copyOf(schonDa),
                List.copyOf(klagen), null);
    }

}
