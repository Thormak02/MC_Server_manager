package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Ein laufender Mietvertrag eines Hauses [08.12.2026, D1] - eine Zeile der Tabelle
 * {@code hausmiete}.
 *
 * <p><b>Bestandsschutz:</b> Miete und Kaution stehen am Vertrag; eine neue Miete in der
 * config gilt nur fuer neue Vertraege. Die Schuld ist {@code ausfaelle * miete} (Muster
 * {@link Bankfach}) - keine zweite Zahl daneben.
 *
 * @param haus        der Schluessel des Hauses
 * @param mieter      wer mietet
 * @param miete       die Wochenmiete, beim Mieten festgeschrieben
 * @param kaution     die hinterlegte Kaution
 * @param bezahltBis  der letzte bezahlte (oder als Schuld gezaehlte) Tag
 * @param ausfaelle   wie viele Wochen offen sind - ueber 0 ist das Haus GESPERRT
 * @param gekuendigt  ob der Mieter gekuendigt hat - der Vertrag endet nach der bezahlten
 *                    Woche
 * @param schildtext  der Text am Tuerschild (B2), leer wenn keiner
 * @param gemietetAm  der Mietbeginn - zugleich die Kennung dieses Vertrags
 * @param version     zaehlt jede Aenderung der Zeile - der Riegel jeder bedingten Aenderung
 */
public record Hausvertrag(String haus, UUID mieter, long miete, long kaution,
                          LocalDate bezahltBis, int ausfaelle, boolean gekuendigt,
                          String schildtext, Instant gemietetAm, long version) {

    public Hausvertrag {
        if (haus == null || haus.isBlank() || mieter == null || bezahltBis == null
                || gemietetAm == null) {
            throw new IllegalArgumentException("Ein Hausvertrag braucht Haus, Mieter,"
                    + " bezahlt-bis und Mietbeginn");
        }
        if (miete < 0L || kaution < 0L || ausfaelle < 0 || version < 0L) {
            throw new IllegalArgumentException("Hausvertrag " + haus + ": Miete, Kaution,"
                    + " Ausfaelle und Version nie negativ");
        }
        schildtext = schildtext == null ? "" : schildtext;
    }

    /** Ob das Haus gesperrt ist - offene Miete. */
    public boolean gesperrt() {
        return ausfaelle > 0;
    }

    /** Die offene Miete - {@code ausfaelle * miete}. */
    public long schuld() {
        return Math.multiplyExact((long) ausfaelle, miete);
    }
}
