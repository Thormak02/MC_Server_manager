package de.freimarken.paper;

import de.freimarken.kern.Bauplan;
import de.freimarken.kern.Bautenverzeichnis;
import de.freimarken.kern.Platzhalterbau;
import de.freimarken.kern.Quader;
import java.util.ArrayList;
import java.util.List;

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
