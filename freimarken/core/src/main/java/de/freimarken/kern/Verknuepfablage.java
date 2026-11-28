package de.freimarken.kern;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die ausgestellten Verknuepfungscodes liegen - der Vertrag, den beide Umsetzungen
 * halten (Schritt 17, Plan 12b.6).
 *
 * <p>Der SCHREIBER ist das Plugin ({@code /verknuepfen}), der LESER die Spielerseite:
 * Sie sucht den Hash dessen, was der Spieler tippt, und prueft {@code gilt_bis} selbst.
 * Eingeloest wird nicht hier - die Seite schreibt in keine Tabelle des Plugins.
 *
 * <p>Vier Zusagen:
 *
 * <ol>
 *   <li><b>Nur der Hash.</b> Die Ablage sieht den Klartext nie; ein
 *       {@link Verknuepfeintrag} kann keinen tragen.</li>
 *   <li><b>Ein Code je Spieler, und ein neuer ERSETZT den alten - alles oder
 *       nichts.</b> Wer zweimal {@code /verknuepfen} tippt, dessen erster Code gilt
 *       danach nicht mehr. Scheitert das Ersetzen, bleibt der alte Code stehen und
 *       nichts ist halb geschehen.</li>
 *   <li><b>Ein Hash gehoert hoechstens einem Spieler.</b> Stoesst ein neuer Code auf
 *       den Hash eines ANDEREN, wirft {@link #ersetze} eine
 *       {@link IllegalStateException}, und weder dessen Code noch der alte des
 *       Ausstellenden aendert sich. Bei 2^40 moeglichen Codes ist das praktisch nie -
 *       aber "die Zeile eines anderen ueberschreiben" waere die falsche Antwort.</li>
 *   <li><b>Die Ablage entscheidet nie, was "jetzt" ist.</b> Lesen gibt auch einen
 *       abgelaufenen Code zurueck; ob er noch gilt, fragt der Leser mit seiner Uhr
 *       ({@link Verknuepfeintrag#giltNoch}). Geraeumt wird mit einem hereingegebenen
 *       Zeitpunkt.</li>
 * </ol>
 */
public interface Verknuepfablage {

    /**
     * Legt den Code eines Spielers ab und nimmt seinen vorigen weg - in einem Zug.
     *
     * @throws IllegalStateException wenn der Hash schon einem anderen Spieler gehoert,
     *                               oder wenn die Ablage gestoert ist - in beiden Faellen
     *                               ist nichts geaendert
     */
    void ersetze(Verknuepfeintrag eintrag);

    /** Der Code dieses Spielers - auch ein abgelaufener, solange er nicht geraeumt ist. */
    Optional<Verknuepfeintrag> vonSpieler(UUID spieler);

    /** Der Code zu diesem Hash - die Frage, die die Spielerseite stellt. */
    Optional<Verknuepfeintrag> zuHash(String codeHash);

    /**
     * Raeumt jeden Code, der zu diesem Zeitpunkt abgelaufen ist ({@code giltBis <= jetzt}).
     *
     * @return wie viele weg sind
     */
    int raeumeAb(Instant jetzt);

    /** Die eine Pruefung, die beide Umsetzungen von {@link #ersetze} machen. */
    static void pruefePflichten(Verknuepfeintrag eintrag) {
        if (eintrag == null) {
            throw new IllegalArgumentException("Ohne Eintrag gibt es nichts abzulegen");
        }
    }
}
