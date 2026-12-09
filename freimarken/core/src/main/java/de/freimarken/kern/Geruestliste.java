package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Das Register der Leih-Geruestbloecke [08.12.2026, J4g] - die reine Rechnung. Gespeichert
 * wird es im CHUNK (Paper-Seite {@code Geruestwache}), nie in der Datenbank: Block und
 * Eintrag liegen in derselben Weltdatei, ein Absturz verliert beide oder keinen.
 *
 * <p>Je Block ein Eintrag aus fuenf Zahlen: Ort (gepackt wie Minecrafts Blockposition),
 * Setzzeit, Ablauf (beides Millisekunden der Wanduhr - ein Neustart laesst die Zeit
 * weiterlaufen) und der Besitzer. Jeder Block verschwindet EINZELN bei seinem Ablauf.
 */
public final class Geruestliste {

    /** Zahlen je Eintrag im gepackten Feld. */
    public static final int BREITE = 5;

    private Geruestliste() {
    }

    /** Ein gesetzter Leih-Geruestblock. */
    public record Eintrag(long ort, long gesetzt, long ablauf, UUID besitzer) {
        public Eintrag {
            if (besitzer == null) {
                throw new IllegalArgumentException("Ein Geruest ohne Besitzer");
            }
        }

        public int x() {
            return Geruestliste.x(ort);
        }

        public int y() {
            return Geruestliste.y(ort);
        }

        public int z() {
            return Geruestliste.z(ort);
        }
    }

    /** Der gepackte Ort: x und z je 26 Bit, y 12 Bit (-2048 bis 2047). */
    public static long ort(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFFL);
    }

    public static int x(long ort) {
        return (int) (ort >> 38);
    }

    public static int y(long ort) {
        return (int) (ort << 52 >> 52);
    }

    public static int z(long ort) {
        return (int) (ort << 26 >> 38);
    }

    /** Die Eintraege als Zahlenfeld fuer den Chunk. */
    public static long[] packe(Collection<Eintrag> eintraege) {
        long[] feld = new long[eintraege.size() * BREITE];
        int i = 0;
        for (Eintrag e : eintraege) {
            feld[i++] = e.ort();
            feld[i++] = e.gesetzt();
            feld[i++] = e.ablauf();
            feld[i++] = e.besitzer().getMostSignificantBits();
            feld[i++] = e.besitzer().getLeastSignificantBits();
        }
        return feld;
    }

    /** Das Zahlenfeld aus dem Chunk - ein abgerissener Rest am Ende faellt weg. */
    public static List<Eintrag> entpacke(long[] feld) {
        List<Eintrag> l = new ArrayList<>();
        if (feld == null) {
            return l;
        }
        for (int i = 0; i + BREITE <= feld.length; i += BREITE) {
            l.add(new Eintrag(feld[i], feld[i + 1], feld[i + 2],
                    new UUID(feld[i + 3], feld[i + 4])));
        }
        return l;
    }

    /**
     * Die faelligen Eintraege (Ablauf erreicht), von OBEN nach UNTEN - ein oberer Block
     * geht vor dem, auf dem er steht.
     */
    public static List<Eintrag> faellig(Collection<Eintrag> eintraege, long jetzt) {
        List<Eintrag> l = new ArrayList<>();
        for (Eintrag e : eintraege) {
            if (e.ablauf() <= jetzt) {
                l.add(e);
            }
        }
        l.sort(Comparator.comparingInt(Eintrag::y).reversed()
                .thenComparingLong(Eintrag::ablauf));
        return l;
    }

    /**
     * Ob ein abgebauter Block in den Leihstapel zurueckkommt: nur bei eingeschalteter
     * Rueckgabe, nur solange die Faehigkeit beim Besitzer wirkt, und nur fuer einen Block
     * DIESES Einsatzes - ein Block aus einem frueheren Einsatz (Lebenszeit laenger als die
     * Dauer) machte den Stapel sonst groesser als {@code stapel}.
     *
     * @param einsatzBeginn Beginn des laufenden Einsatzes in Millisekunden - {@code null},
     *                      wenn keiner laeuft
     */
    public static boolean zurueck(Eintrag e, boolean rueckgabeAn, boolean wirkt,
                                  Long einsatzBeginn) {
        return rueckgabeAn && wirkt && einsatzBeginn != null && e.gesetzt() >= einsatzBeginn;
    }
}
