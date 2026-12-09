package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Ein gemietetes Bankfach im Muenzhaus [07.12.2026, C3] - eine Zeile der Tabelle
 * {@code bankfaecher}.
 *
 * <p><b>Die Schuld ist keine eigene Zahl</b>, sondern {@code ausfaelle * miete}: Die Miete
 * steht fest am Fach (Bestandsschutz), und gezahlt wird je Fach nur ganz. Eine zweite
 * Zahl daneben waere eine zweite Wahrheit, die nach dem ersten Abbruch abweicht.
 *
 * @param id          die Zeilennummer - 0 vor dem Anlegen
 * @param nr          die Nummer des Fachs beim Spieler (1, 2, ...), sichtbar im Befehl
 * @param groesse     der Schluessel aus {@code bankfach.groessen}, wie beim Mieten
 * @param plaetze     die Plaetze, beim Mieten festgeschrieben
 * @param miete       die Wochenmiete, beim Mieten festgeschrieben
 * @param bezahltBis  der letzte bezahlte (oder als Schuld gezaehlte) Tag
 * @param ausfaelle   wie viele Wochen offen sind - ueber 0 ist das Fach GESPERRT
 * @param inhalt      der Inhalt als Text ({@link Bankfachinhalt}), leer bei leerem Fach
 * @param version     zaehlt jede Aenderung des Inhalts - der Riegel des Fensters (J5)
 * @param geraeumtAm  wann geraeumt wurde - {@code null}, solange das Fach laeuft. Eine
 *                    geraeumte Zeile wartet nur noch auf die Nachricht beim Beitritt
 */
public record Bankfach(long id, UUID spieler, int nr, String groesse, int plaetze, long miete,
                       LocalDate bezahltBis, int ausfaelle, String inhalt, long version,
                       Instant gemietetAm, Instant geraeumtAm) {

    public Bankfach {
        if (spieler == null || groesse == null || groesse.isBlank() || bezahltBis == null
                || gemietetAm == null) {
            throw new IllegalArgumentException("Ein Bankfach braucht Spieler, Groesse,"
                    + " bezahlt-bis und Mietbeginn");
        }
        if (nr < 1 || plaetze < 1 || miete < 0L || ausfaelle < 0 || version < 0L) {
            throw new IllegalArgumentException("Bankfach " + nr + ": Nummer und Plaetze ab 1,"
                    + " Miete, Ausfaelle und Version nie negativ");
        }
        inhalt = inhalt == null ? "" : inhalt;
    }

    /** Ob das Fach gesperrt ist - nichts hinein, nichts heraus, kein Kuendigen. */
    public boolean gesperrt() {
        return ausfaelle > 0;
    }

    /** Die offene Miete - {@code ausfaelle * miete}. */
    public long schuld() {
        return Math.multiplyExact((long) ausfaelle, miete);
    }

    /** Ob das Fach noch laeuft - nicht geraeumt. */
    public boolean aktiv() {
        return geraeumtAm == null;
    }
}
