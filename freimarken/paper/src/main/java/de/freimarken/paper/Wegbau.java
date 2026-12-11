package de.freimarken.paper;

import de.freimarken.kern.Gruppenflaeche;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Rasterplan;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Material;

/**
 * Der Boden einer Gruppe: den Weg fuellen und den Weg zurueckbauen.
 *
 * <p>Hier wird nichts entschieden und nichts gerechnet. Welche Koordinate was wird, sagt
 * die {@link Gruppenflaeche} im Kern; welcher Block wohin gehoert und wie eine Stelle zu
 * werten ist, sagt {@link Stadtboden}. Diese Klasse laeuft die Koordinaten ab und zaehlt.
 *
 * <p>Die Welt erreicht sie ueber den {@link Weltgriff} und nicht ueber {@code World} -
 * damit sind die Blockzahlen ohne Server pruefbar.
 *
 * <p>Zaehlen und Herstellen laufen dieselbe Spalte ({@link #ueberDieSpalte}) mit denselben
 * zwei Sollwerten. Sonst nennt die Warnung eine Zahl und das Bestaetigen nimmt etwas
 * anderes mit - und das ist hier besonders teuer, weil das eine die Zusage ist und das
 * andere die Tat.
 *
 * <p>Die Ablage fuehrt, die Welt folgt - deshalb laeuft der Fuellauftrag immer NACH dem
 * Besitzbuch. Gefuellte Bloecke ohne Recht darauf waeren das Fehlerbild, das wie ein
 * Rechtefehler aussieht und keiner ist.
 *
 * <p><b>In Spalten zerlegt [F37]:</b> Jede Arbeit ist ein {@link Lauf} - erst sammelt die
 * Geometrie die Stellen (ohne einen Blockzugriff), dann geht der Lauf sie Spalte fuer
 * Spalte ab. So kann der {@link Bodenlauf} sie ueber mehrere Ticks verteilen, statt eine
 * grosse Flaeche mit einigen hunderttausend Blockzugriffen in einem Befehl zu lesen.
 * Gezaehlt wird jeder Zugriff hier ({@link #zugriffe}), an EINER Stelle.
 */
final class Wegbau {

    /**
     * Was das Auftrennen dieser Flaeche in der Welt anrichtet.
     *
     * <p>Zwei Zahlen und nicht eine, weil es zwei verschiedene Dinge sind: Das eine ist
     * ein Verlust, das andere nicht.
     *
     * @param verschwindet Bloecke, die dort stehen und danach weg sind
     * @param verfuellt    Fehlstellen unter der Flaeche, die der Weg wieder zumacht
     */
    record Aufwand(int verschwindet, int verfuellt) {

        boolean istNichts() {
            return verschwindet == 0 && verfuellt == 0;
        }
    }

    /**
     * Was der Nachzug [F37] um eine Rasterzelle findet oder getan hat.
     *
     * @param spalten   Spalten, deren Boden nicht zur Ablage passt
     * @param aufwand   was das Nachziehen dort raeumt und fuellt (nur in der Vorschau)
     * @param geaendert wie viele Bloecke das Nachziehen gesetzt hat (nur beim Tun)
     * @param bereich   wo diese Spalten liegen - {@code null}, wenn es keine gibt. Die
     *                  Vorschau nennt ihn, damit das Team sieht, ob der Rest eines
     *                  Rueckbaus gemeint ist oder Schmuck der Stadt am Weg.
     */
    record Nachzug(int spalten, Aufwand aufwand, int geaendert, Bereich bereich) {
    }

    /** Ein Rechteck aus Spalten, beide Ecken eingeschlossen [F37]. */
    record Bereich(int vonX, int vonZ, int bisX, int bisZ) {

        /** Das Rechteck, das auch diese Spalte umfasst. */
        Bereich mit(int x, int z) {
            return new Bereich(Math.min(vonX, x), Math.min(vonZ, z), Math.max(bisX, x),
                    Math.max(bisZ, z));
        }
    }

    /** Eine Stelle der Naht mit beiden Sollwerten - vorab aus der Geometrie gesammelt. */
    record Stelle(int x, int z, Rasterplan.Feld ohneGruppe, Rasterplan.Feld mitGruppe) {
    }

    /**
     * Eine Arbeit am Boden, Spalte fuer Spalte [F37].
     *
     * <p>Das Ergebnis steht erst fest, wenn die letzte Spalte getan ist; vorher ist es ein
     * Zwischenstand. Wer den Lauf ganz will (die Proben, das Leerlaufen beim Abschalten),
     * nimmt {@link #bisZumEnde}.
     */
    static final class Lauf<T> {

        private final List<Stelle> stellen;
        private final Consumer<Stelle> je;
        private final Supplier<T> ergebnis;
        private int naechste;

        private Lauf(List<Stelle> stellen, Consumer<Stelle> je, Supplier<T> ergebnis) {
            this.stellen = stellen;
            this.je = je;
            this.ergebnis = ergebnis;
        }

        /**
         * Arbeitet die naechste Spalte ab.
         *
         * @return ob danach nichts mehr offen ist
         */
        boolean spalte() {
            if (naechste < stellen.size()) {
                je.accept(stellen.get(naechste++));
            }
            return naechste >= stellen.size();
        }

        /** Wie viele Spalten noch offen sind. */
        int offen() {
            return stellen.size() - naechste;
        }

        /** Das Ergebnis - fertig erst, wenn {@link #offen} null ist. */
        T ergebnis() {
            return ergebnis.get();
        }

        /** Arbeitet alles Offene ab und gibt das Ergebnis. */
        T bisZumEnde() {
            boolean fertig = spalte();
            while (!fertig) {
                fertig = spalte();
            }
            return ergebnis();
        }
    }

    /** Eine Hoehe in der Spalte, mit beiden Sollwerten. */
    @FunctionalInterface
    private interface AufDerHoehe {

        /**
         * @param ist      was dort jetzt liegt
         * @param gefuellt was dort liegt, solange die Gruppe besteht
         * @param zurueck  was der Zurueckbau dort hinschreibt
         */
        void an(int y, Material ist, Material gefuellt, Material zurueck);
    }

    private final Rasterplan plan;
    private final Weltgriff welt;
    /** Jeder Blockzugriff dieses Wegbaus, gelesen oder gesetzt [F37]. */
    private long zugriffe;

    Wegbau(Rasterplan plan, Weltgriff welt) {
        this.plan = plan;
        this.welt = welt;
    }

    /** Wie viele Blockzugriffe dieser Wegbau bisher gemacht hat - das Mass des Bodenlaufs. */
    long zugriffe() {
        return zugriffe;
    }

    /**
     * Legt die Naht der Gruppe: Fugen werden Bauland, die Bandenden werden zugemauert.
     *
     * <p>Angefasst werden genau die zwei Schichten, die der Generator je Feldart
     * verschieden setzt: die Oberflaeche und der Block darueber. Alles andere bleibt, wie
     * es ist - unter einem Weg liegt dieselbe Erde wie unter einer Parzelle, und was
     * jemand darueber gebaut hat, ist nicht im Weg.
     *
     * <p>Geschrieben wird stur {@code mitGruppe}. Welche Stelle Bauland wird und welche
     * Mauer, hat die {@link Gruppenflaeche} schon entschieden; hier noch einmal zu
     * unterscheiden hiesse, dieselbe Regel zweimal zu haben.
     *
     * @param schonGelegt die Gruppen, die es vor dieser Zusammenlegung schon gab - deren
     *                    Fugen sind Bauland, auf dem gebaut wurde, und bleiben unberuehrt
     * @return wie viele Bloecke sich geaendert haben
     */
    int fuelle(List<Parzelle> felder, Collection<List<Parzelle>> schonGelegt) {
        return fuellLauf(felder, schonGelegt).bisZumEnde();
    }

    /**
     * {@link #fuelle} als Lauf in Spalten [F37].
     *
     * <p>Ueberschrieben wird nur, was der Weg-Generator gelegt hat: die Oberflaeche nur
     * ueber Glattstein oder Steinziegeln, darueber nur Luft oder die Halbstufe. Seit das
     * Fuellen hinten in der Schlange steht, ist die Fuge laut Ablage schon Bauland, bevor
     * die Spalte dran ist - was der Spieler in diesen Ticks dort gebaut oder ersetzt hat,
     * bleibt stehen (sonst waere ein gesetzter Block weg und ein abgebauter Weg-Stein
     * doppelt).
     */
    Lauf<Integer> fuellLauf(List<Parzelle> felder, Collection<List<Parzelle>> schonGelegt) {
        int[] geaendert = {0};
        return new Lauf<>(naht(felder, schonGelegt), s -> {
            Material flaeche = bei(s.x(), Stadtboden.BODEN, s.z());
            if (vomWeg(flaeche)) {
                geaendert[0] += setze(s.x(), Stadtboden.BODEN, s.z(),
                        Stadtboden.oberflaeche(s.mitGruppe()));
            }
            Material darueber = bei(s.x(), Stadtboden.BODEN + 1, s.z());
            if (darueber == Stadtboden.darueber(Rasterplan.Feld.WEG)
                    || darueber == Stadtboden.darueber(Rasterplan.Feld.MAUER)) {
                geaendert[0] += setze(s.x(), Stadtboden.BODEN + 1, s.z(),
                        Stadtboden.darueber(s.mitGruppe()));
            }
        }, () -> geaendert[0]);
    }

    /** Ob diese Oberflaeche vom Weg-Generator stammt - Weg oder Mauer. */
    private static boolean vomWeg(Material flaeche) {
        return flaeche == Stadtboden.oberflaeche(Rasterplan.Feld.WEG)
                || flaeche == Stadtboden.oberflaeche(Rasterplan.Feld.MAUER);
    }

    /**
     * Was das Auftrennen kosten wuerde - die Zahlen fuer die Warnung.
     *
     * <p>Absichtlich nicht "wie viele Bloecke aendert der Zurueckbau": Der Weg selbst kommt
     * ja zurueck, das sind bei zwei Feldern immer dieselben 596 Bloecke. Gezaehlt wird nur,
     * was dem Spieler gehoert - direkt nach dem Zusammenlegen also nichts.
     *
     * <p>Die Mauerstuecke an den Bandenden bleiben aussen vor: Dort durfte nie jemand
     * bauen, die Mauerkrone darueber hat das Zusammenlegen selbst gesetzt, und der
     * Zurueckbau fasst dort nur diese zwei Schichten an.
     *
     * @param bleibend die Gruppen, die danach noch bestehen - deren Naht bleibt liegen und
     *                 kostet nichts. Beim Herausloesen eines einzelnen Feldes ist das der
     *                 Rest des Grundstuecks, beim ganzen Auftrennen nichts.
     */
    Aufwand aufwandBeimAuftrennen(List<Parzelle> felder,
                                  Collection<List<Parzelle>> bleibend) {
        return aufwandLauf(felder, bleibend).bisZumEnde();
    }

    /** {@link #aufwandBeimAuftrennen} als Lauf in Spalten [F37] - nur die Fugen. */
    Lauf<Aufwand> aufwandLauf(List<Parzelle> felder, Collection<List<Parzelle>> bleibend) {
        int[] zahl = {0, 0};
        List<Stelle> fugen = naht(felder, bleibend).stream()
                .filter(s -> s.mitGruppe() == Rasterplan.Feld.PARZELLE)
                .toList();
        return new Lauf<>(fugen, s -> ueberDieSpalte(s.x(), s.z(), s.mitGruppe(),
                s.ohneGruppe(), (y, ist, gefuellt, zurueck) -> zaehle(zahl, ist, gefuellt,
                        zurueck)), () -> new Aufwand(zahl[0], zahl[1]));
    }

    /**
     * Baut den Weg zurueck - und raeumt dafuer, was auf ihm steht.
     *
     * <p>Zurueckgeschrieben wird stur {@code ohneGruppe} - dieselbe Stelle, die das
     * Fuellen als {@code mitGruppe} bekommen hat. Deshalb verschwindet auch das
     * Mauerstueck am Bandende wieder und gibt die Querstrasse frei.
     *
     * <p>Das Raeumen ist der Preis des Auftrennens, nicht ein Nebenschaden: Ohne ihn
     * stuende eine Mauer quer ueber einer oeffentlichen Strasse, die niemand mehr
     * entfernen darf. Die Warnung nennt die Zahlen vorher, und bestaetigen muss der
     * Spieler mit einem zweiten Befehl.
     *
     * <p>Geraeumt wird nur ueber den Fugen. Ein Mauerstueck am Bandende war oeffentlicher
     * Weg: Dort durfte niemand bauen oder graben, und was trotzdem steht - eine Laterne der
     * Stadt etwa -, gehoert nicht dem Eigentuemer. Es mit abzureissen waere Schaden an
     * fremdem Werk, und gewarnt haette davor nichts, weil die Zaehlung diese Stellen
     * auslaesst.
     *
     * @param bleibend die Gruppen, die danach noch bestehen - deren Naht bleibt Bauland.
     *                 Das ist dieselbe Auslassung wie beim Fuellen, nur in die andere
     *                 Richtung: Loest ein Feld sich heraus, kommt nur der Weg dorthin
     *                 zurueck, nicht jeder Weg im Grundstueck.
     * @return wie viele Bloecke sich geaendert haben
     */
    int baueZurueck(List<Parzelle> felder, Collection<List<Parzelle>> bleibend) {
        return rueckbauLauf(felder, bleibend).bisZumEnde();
    }

    /** {@link #baueZurueck} als Lauf in Spalten [F37]. */
    Lauf<Integer> rueckbauLauf(List<Parzelle> felder, Collection<List<Parzelle>> bleibend) {
        int[] geaendert = {0};
        return new Lauf<>(naht(felder, bleibend),
                s -> geaendert[0] += zurueck(s.x(), s.z(), s.mitGruppe(), s.ohneGruppe()),
                () -> geaendert[0]);
    }

    /**
     * Zieht den Boden um eine Rasterzelle der Ablage nach - oder zeigt vorher, was das
     * hiesse [F37].
     *
     * <p>Wofuer: Bricht ein Zurueckbau ab (Wurf, Abschalten mitten im Lauf), ist die
     * Gruppe in der Ablage schon weg, und kein Spielerbefehl kommt mehr an die Stelle -
     * auf der wieder oeffentlichen Strasse bliebe Gras. Dieser Lauf kennt keine alte Gruppe;
     * er vergleicht den Ring aus Weg und Kreuzungen um die Zelle mit dem, was die Ablage
     * dort verlangt ({@link Gruppenflaeche#anspruch} - dieselbe Regel wie beim Auftrennen).
     *
     * <p>Je Spalte, nur nach der Oberflaeche:
     * <ul>
     *   <li>Sie stimmt: nichts. Was darueber steht, eine Laterne der Stadt etwa, bleibt.</li>
     *   <li>Die Ablage sagt Bauland einer Gruppe: nie. Auch ein Boden aus Glattstein oder
     *       Steinziegeln kann der Eigentuemer gelegt haben, und ein halbes Fuellen ist die
     *       harmlose Haelfte: er darf dort bauen, es sieht nur nicht danach aus.</li>
     *   <li>Die Ablage sagt Weg oder Mauer, und dort liegt die andere der beiden: die zwei
     *       Schichten wie am Mauerstueck - nie geraeumt.</li>
     *   <li>Sonst (Gras, Erde, ein Bau): die ganze Spalte wie beim Zurueckbau einer Fuge.</li>
     * </ul>
     *
     * @param gruppen die Gruppen um die Zelle, je Gruppe ihre Felder
     * @param tun     {@code false}: nur zaehlen (Vorschau), {@code true}: setzen
     */
    Lauf<Nachzug> nachzugLauf(int zelleX, int zelleZ, Collection<List<Parzelle>> gruppen,
                              boolean tun) {
        List<Gruppenflaeche> flaechen = flaechen(gruppen);
        int weg = plan.wegBreite();
        int vonX = plan.ursprungX(zelleX) - weg;
        int vonZ = plan.ursprungZ(zelleZ) - weg;
        int bisX = plan.ursprungX(zelleX) + plan.parzellenKante() + weg - 1;
        int bisZ = plan.ursprungZ(zelleZ) + plan.parzellenKante() + weg - 1;
        List<Stelle> ring = new ArrayList<>();
        for (int x = vonX; x <= bisX; x++) {
            for (int z = vonZ; z <= bisZ; z++) {
                if (plan.feldBei(x, z) != Rasterplan.Feld.PARZELLE) {
                    ring.add(new Stelle(x, z, Gruppenflaeche.anspruch(plan, flaechen, x, z),
                            null));
                }
            }
        }
        // spalten, verschwindet, verfuellt, geaendert
        int[] zahl = {0, 0, 0, 0};
        Bereich[] bereich = {null};
        return new Lauf<>(ring, s -> ziehNach(s.x(), s.z(), s.ohneGruppe(), tun, zahl, bereich),
                () -> new Nachzug(zahl[0], new Aufwand(zahl[1], zahl[2]), zahl[3],
                        bereich[0]));
    }

    /** Eine Spalte des Nachzugs - die Regel steht an {@link #nachzugLauf}. */
    private void ziehNach(int x, int z, Rasterplan.Feld soll, boolean tun, int[] zahl,
                          Bereich[] bereich) {
        Material flaeche = bei(x, Stadtboden.BODEN, z);
        if (flaeche == Stadtboden.oberflaeche(soll)) {
            return;
        }
        boolean wegOderMauer = vomWeg(flaeche);
        if (soll == Rasterplan.Feld.PARZELLE) {
            return;
        }
        zahl[0]++;
        bereich[0] = bereich[0] == null ? new Bereich(x, z, x, z) : bereich[0].mit(x, z);
        if (wegOderMauer) {
            if (tun) {
                zahl[3] += setze(x, Stadtboden.BODEN + 1, z, Stadtboden.darueber(soll));
                zahl[3] += setze(x, Stadtboden.BODEN, z, Stadtboden.oberflaeche(soll));
            }
            return;
        }
        if (tun) {
            zahl[3] += zurueck(x, z, Rasterplan.Feld.PARZELLE, soll);
            return;
        }
        int[] aufwand = {0, 0};
        ueberDieSpalte(x, z, Rasterplan.Feld.PARZELLE, soll,
                (y, ist, gefuellt, zurueck) -> zaehle(aufwand, ist, gefuellt, zurueck));
        zahl[1] += aufwand[0];
        zahl[2] += aufwand[1];
    }

    /**
     * Eine Stelle zurueckbauen: ueber einer Fuge die ganze Spalte, sonst die zwei Schichten.
     *
     * @return wie viele Bloecke sich geaendert haben
     */
    private int zurueck(int x, int z, Rasterplan.Feld mitGruppe, Rasterplan.Feld ohneGruppe) {
        int[] geaendert = {0};
        if (mitGruppe == Rasterplan.Feld.PARZELLE) {
            ueberDieSpalte(x, z, mitGruppe, ohneGruppe,
                    (y, ist, gefuellt, zurueck) -> geaendert[0] += setze(x, y, z, zurueck));
            return geaendert[0];
        }
        geaendert[0] += setze(x, Stadtboden.BODEN + 1, z, Stadtboden.darueber(ohneGruppe));
        geaendert[0] += setze(x, Stadtboden.BODEN, z, Stadtboden.oberflaeche(ohneGruppe));
        return geaendert[0];
    }

    /** Zaehlt eine Hoehe in Verlust und Fuellung - dieselbe Wertung fuer jede Warnung. */
    private static void zaehle(int[] zahl, Material ist, Material gefuellt, Material zurueck) {
        switch (Stadtboden.wertung(ist, gefuellt, zurueck)) {
            case VERSCHWINDET -> zahl[0]++;
            case WIRD_VERFUELLT -> zahl[1]++;
            case UNVERAENDERT -> { }
        }
    }

    /** Die Stellen der Naht, vorab gesammelt - reine Geometrie, kein Blockzugriff. */
    private List<Stelle> naht(List<Parzelle> felder, Collection<List<Parzelle>> andere) {
        List<Stelle> stellen = new ArrayList<>();
        Gruppenflaeche.aus(felder).ueberDieNaht(plan, flaechen(andere),
                (x, z, ohneGruppe, mitGruppe) ->
                        stellen.add(new Stelle(x, z, ohneGruppe, mitGruppe)));
        return stellen;
    }

    /** Die Flaechen dieser Gruppen - leere Listen fallen weg. */
    private static List<Gruppenflaeche> flaechen(Collection<List<Parzelle>> gruppen) {
        return gruppen.stream()
                .filter(gruppe -> !gruppe.isEmpty())
                .map(Gruppenflaeche::aus)
                .toList();
    }

    /**
     * Laeuft eine Spalte der Fuge ab und nennt je Hoehe beide Sollwerte.
     *
     * <p>Die eine Stelle, an der steht, welche Hoehen eine Fuge ausmachen - einmal zum
     * Zaehlen und einmal zum Herstellen. Zwei Formulierungen waeren genau der Fehler, der
     * sich erst im Nachhinein zeigt.
     *
     * <p>Nach oben ab dem hoechsten Block, mindestens aber ab der Schicht ueber dem Boden:
     * Ueber einer abgegrabenen Spalte liegt der hoechste Block UNTER der Oberflaeche, und
     * ohne das Mindestmass fiele genau die Schicht aus, um die es geht.
     *
     * <p>Nach unten bis zur Weltunterkante, und genannt wird nur, was nicht stimmt [F37].
     * Frueher brach sie an der ersten Schicht ab, die schon stimmte - dann blieb ein Keller
     * unter einer stehengelassenen Decke (auf 61 wieder Erde) als Hohlraum unter der wieder
     * oeffentlichen Strasse. Das kostet je Spalte rund 126 Lesezugriffe statt einem; seit der
     * {@link Bodenlauf} die Arbeit ueber Ticks verteilt, ist das kein Stillstand mehr. Die
     * Marktstadt ist flach erzeugt: Luft dort unten hat ein Spieler gegraben.
     */
    private void ueberDieSpalte(int x, int z, Rasterplan.Feld mitGruppe,
                                Rasterplan.Feld ohneGruppe, AufDerHoehe arbeit) {
        int unten = unten();
        int oben = Math.max(oben(x, z), Stadtboden.BODEN + 1);
        for (int y = oben; y >= Stadtboden.BODEN; y--) {
            arbeit.an(y, bei(x, y, z),
                    Stadtboden.soll(y, mitGruppe, unten),
                    Stadtboden.soll(y, ohneGruppe, unten));
        }
        for (int y = Stadtboden.BODEN - 1; y >= unten; y--) {
            Material ist = bei(x, y, z);
            Material zurueck = Stadtboden.soll(y, ohneGruppe, unten);
            if (ist != zurueck) {
                arbeit.an(y, ist, Stadtboden.soll(y, mitGruppe, unten), zurueck);
            }
        }
    }

    /**
     * Setzt einen Block, falls dort nicht schon der richtige steht.
     *
     * @return 1, wenn sich etwas geaendert hat, sonst 0
     */
    private int setze(int x, int y, int z, Material soll) {
        if (bei(x, y, z) == soll) {
            return 0;
        }
        zugriffe++;
        welt.setze(x, y, z, soll);
        return 1;
    }

    // Die drei Lesewege - jeder Zugriff zaehlt, damit das Mass des Bodenlaufs stimmt.

    private Material bei(int x, int y, int z) {
        zugriffe++;
        return welt.bei(x, y, z);
    }

    private int oben(int x, int z) {
        zugriffe++;
        return welt.oben(x, z);
    }

    private int unten() {
        return welt.unten();
    }
}
