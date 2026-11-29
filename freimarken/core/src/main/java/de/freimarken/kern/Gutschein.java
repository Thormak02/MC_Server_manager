package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein Gutschein, wie er abgelegt ist - eine Zeile in {@code gutscheine} (Plan 12b.7).
 *
 * <p>Er traegt den HASH des Codes und nie den Code selbst. Angelegt wird er mit seinem
 * {@link Freischaltbeleg} in einem Zug; eingeloest wird er genau einmal, und danach
 * stehen Einloeser und Zeitpunkt in der Zeile. Ein Gutschein verfaellt nicht.
 *
 * @param codeHash     SHA-256 des Codes ({@link Gutscheincode#hash})
 * @param goldmark     was er beim Einloesen gutschreibt
 * @param bestellung   aus welcher Bestellung er stammt
 * @param angelegtAm   wann er freigeschaltet wurde
 * @param eingeloestVon wer ihn eingeloest hat - {@code null}, solange er offen ist
 * @param eingeloestAm wann - {@code null}, solange er offen ist; beide oder keines
 */
public record Gutschein(String codeHash, long goldmark, String bestellung,
                        Instant angelegtAm, UUID eingeloestVon, Instant eingeloestAm) {

    public Gutschein {
        if (!Gutscheincode.istHash(codeHash)) {
            throw new IllegalArgumentException("Ein Gutschein traegt den Hash seines"
                    + " Codes und nie den Code selbst");
        }
        if (goldmark <= 0L || bestellung == null || angelegtAm == null) {
            throw new IllegalArgumentException("Betrag, Bestellung und Anlagezeit sind"
                    + " Pflicht");
        }
        if ((eingeloestVon == null) != (eingeloestAm == null)) {
            throw new IllegalArgumentException("Eingeloest heisst: von wem UND wann");
        }
    }

    /** Ob er schon eingeloest ist. */
    public boolean eingeloest() {
        return eingeloestAm != null;
    }
}
