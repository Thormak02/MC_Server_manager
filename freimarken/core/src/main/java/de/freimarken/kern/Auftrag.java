package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein Auftrag am Auftragsbrett [09.12.2026, A8, E8] - eine Zeile von {@code auftraege}.
 *
 * <p>Der Kern kennt die Ware nur als {@code muster} (der Text eines Stuecks, wie
 * {@code Ladenware.text}) und vergleicht Texte; Ware nehmen ist Sache des Menues.
 *
 * @param id        0 vor dem Ablegen
 * @param rest      was davon noch in der Treuhand liegt
 * @param zustand   siehe {@link Zustand}
 * @param nehmer    wer einen Dienst angenommen hat; sonst {@code null} [A12]
 * @param fertigAm  wann der Nehmer "fertig" meldete (Dienst) oder alles geliefert war (Ware);
 *                  sonst {@code null} [A12]
 */
public record Auftrag(long id, UUID geber, String art, String muster, int menge,
                      int geliefert, String text, long belohnung, long rest, long gebuehr,
                      Zustand zustand, Instant eingestellt, Instant frist, UUID nehmer,
                      Instant fertigAm) {

    /** Lieferauftrag - die Art seit A8. */
    public static final String WARE = "ware";

    /**
     * Dienstauftrag [A12, E8]: menge 0, kein muster. Der Kern steht (Buch, Ablage, Takt), die
     * Bedienung NICHT - ohne Streit waere jeder Dienst ein Geldloch (A13).
     */
    public static final String DIENST = "dienst";

    /** Wie ein Auftrag steht; der Schluessel ist die Spalte {@code zustand}. */
    public enum Zustand {
        OFFEN("offen"),
        ERLEDIGT("erledigt"),
        ABGELAUFEN("abgelaufen"),
        ZURUECK("zurueck"),
        /** Dienst: genau ein Nehmer hat ihn angenommen [A12]. */
        ANGENOMMEN("angenommen"),
        /** Dienst: der Nehmer meldet fertig; ab {@code fertigAm} laeuft die Abnahmefrist. */
        FERTIG("fertig"),
        /** Dienst: abgenommen (Geber oder Frist) - die Belohnung ist beim Nehmer. */
        ABGENOMMEN("abgenommen"),
        /**
         * Dienst: der Geber lehnt die Abnahme ab [A13]. Die Abnahmefrist steht, die Belohnung
         * bleibt in der Treuhand, bis das Team entscheidet.
         */
        STREIT("streit"),
        /** Dienst: das Team hat den Streit entschieden (ganz oder anteilig) [A13]. */
        ENTSCHIEDEN("entschieden");

        private final String schluessel;

        Zustand(String schluessel) {
            this.schluessel = schluessel;
        }

        public String schluessel() {
            return schluessel;
        }

        /** Der Zustand zu einem Schluessel aus der Datenbank. */
        public static Zustand ausSchluessel(String text) {
            for (Zustand z : values()) {
                if (z.schluessel.equals(text)) {
                    return z;
                }
            }
            throw new IllegalArgumentException("Unbekannter Auftragszustand: " + text);
        }
    }

    public Auftrag {
        if (geber == null || zustand == null || eingestellt == null || frist == null) {
            throw new IllegalArgumentException("Auftrag ohne Geber, Zustand oder Zeit");
        }
        boolean dienst = DIENST.equals(art);
        if ((dienst ? menge != 0 || muster != null : menge < 1) || geliefert < 0
                || geliefert > menge || belohnung < 0L || rest < 0L || rest > belohnung
                || gebuehr < 0L) {
            throw new IllegalArgumentException("Auftrag mit unmoeglichen Zahlen: art " + art
                    + ", menge " + menge + ", geliefert " + geliefert + ", belohnung "
                    + belohnung + ", rest " + rest);
        }
        if (dienst && (zustand == Zustand.ANGENOMMEN || nachFertig(zustand)) && nehmer == null) {
            throw new IllegalArgumentException("Dienst " + id + " " + zustand + " ohne Nehmer");
        }
        if (dienst && nachFertig(zustand) && fertigAm == null) {
            throw new IllegalArgumentException("Dienst " + id + " " + zustand + " ohne fertig_am");
        }
    }

    /** Die Dienst-Zustaende ab "fertig": sie tragen Nehmer UND fertig_am [A12, A13]. */
    private static boolean nachFertig(Zustand zustand) {
        return zustand == Zustand.FERTIG || zustand == Zustand.ABGENOMMEN
                || zustand == Zustand.STREIT || zustand == Zustand.ENTSCHIEDEN;
    }

    /** Ohne Nehmer und fertig_am - die Gestalt der Lieferauftraege (A8). */
    public Auftrag(long id, UUID geber, String art, String muster, int menge, int geliefert,
                   String text, long belohnung, long rest, long gebuehr, Zustand zustand,
                   Instant eingestellt, Instant frist) {
        this(id, geber, art, muster, menge, geliefert, text, belohnung, rest, gebuehr, zustand,
                eingestellt, frist, null, null);
    }

    /** Derselbe Auftrag in einem neuen Stand - fuer die Ablagen. */
    public Auftrag mit(int geliefertNeu, long restNeu, Zustand zustandNeu, UUID nehmerNeu,
                       Instant fertigAmNeu) {
        return new Auftrag(id, geber, art, muster, menge, geliefertNeu, text, belohnung,
                restNeu, gebuehr, zustandNeu, eingestellt, frist, nehmerNeu, fertigAmNeu);
    }

    /** Wie viel noch fehlt. */
    public int offen() {
        return menge - geliefert;
    }
}
