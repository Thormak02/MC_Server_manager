package de.freimarken.kern;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Freischaltungen des Shops ohne Abo und die Gutscheine liegen - der Vertrag, den
 * beide Umsetzungen halten (Plan 12b.7, Vertrag 9; Tabellen {@code freischaltungen} und
 * {@code gutscheine}).
 *
 * <p>SCHREIBER ist nur das Plugin: der Konsolenzweig {@code /freimarken freischaltung},
 * den der Manager nach der bestaetigten Zahlung sendet, und {@code /gutschein}. Der
 * Manager LIEST {@code freischaltungen}, um zu sehen, ob sein Befehl angekommen ist - die
 * Antwortzeile der Konsole ist dafuer kein sicherer Beleg.
 *
 * <p>Fuenf Zusagen:
 *
 * <ol>
 *   <li><b>Je Bestellung hoechstens EIN Beleg.</b> Ein zweites {@link #belege} mit
 *       derselben Bestellnummer gibt {@code false} und aendert nichts - auch nicht, wenn
 *       Art, Spieler oder Betrag andere sind. Darauf baut der Aufrufer: Er bucht nur bei
 *       {@code true}.</li>
 *   <li><b>Ein Gutschein kommt mit seinem Beleg in EINEM Zug</b> - beide Zeilen oder
 *       keine. Ein Beleg ohne Gutschein hiesse, die Bestellung gilt als erledigt, und der
 *       Code, den der Kaeufer bekommt, laesst sich nirgends einloesen.</li>
 *   <li><b>Ein Hash gehoert hoechstens einem Gutschein.</b> Stoesst ein neuer auf einen
 *       vorhandenen, wirft {@link #belege} eine {@link IllegalStateException}, und es
 *       steht weder der neue Beleg noch ein neuer Gutschein da.</li>
 *   <li><b>Eingeloest wird hoechstens einmal, atomar.</b> {@link #beanspruche} gibt nur
 *       dem EINEN Aufruf {@code true}, der den offenen Gutschein in den Zustand
 *       "eingeloest" bringt; jeder weitere bekommt {@code false}. Erst danach bucht der
 *       Aufrufer - zwei Spieler mit demselben Code bekommen nie beide Gold.</li>
 *   <li><b>Nur der Hash, und die Ablage hat keine Uhr.</b> Kein Eintrag kann einen
 *       Klartext tragen, und jeder Zeitpunkt kommt von aussen.</li>
 * </ol>
 */
public interface Freischaltablage {

    /**
     * Legt den Beleg an - beim Gutschein samt Gutscheinzeile, in einem Zug.
     *
     * @return {@code true}, wenn die Bestellung bis eben keinen Beleg hatte;
     *         {@code false}, wenn sie schon einen hat - dann ist nichts geaendert
     * @throws IllegalStateException wenn der Hash schon einem anderen Gutschein gehoert
     *                               oder die Ablage gestoert ist - in beiden Faellen ist
     *                               nichts geaendert
     */
    boolean belege(Freischaltbeleg beleg);

    /** Der Beleg dieser Bestellung - leer, wenn sie nicht freigeschaltet ist. */
    Optional<Freischaltbeleg> beleg(String bestellung);

    /** Der Gutschein zu diesem Hash - auch ein eingeloester. */
    Optional<Gutschein> gutschein(String codeHash);

    /**
     * Loest den Gutschein ein, wenn er offen ist - der atomare Griff.
     *
     * @return {@code true}, wenn GENAU dieser Aufruf ihn eingeloest hat; {@code false},
     *         wenn es ihn nicht gibt oder er schon eingeloest ist
     * @throws IllegalStateException wenn die Ablage gestoert ist - dann ist nichts
     *                               eingeloest
     */
    boolean beanspruche(String codeHash, UUID spieler, Instant am);

    /** Die eine Pruefung, die beide Umsetzungen von {@link #belege} machen. */
    static void pruefePflichten(Freischaltbeleg beleg) {
        if (beleg == null) {
            throw new IllegalArgumentException("Ohne Beleg gibt es nichts anzulegen");
        }
    }

    /** Die eine Pruefung, die beide Umsetzungen von {@link #beanspruche} machen. */
    static void pruefePflichten(String codeHash, UUID spieler, Instant am) {
        if (!Gutscheincode.istHash(codeHash) || spieler == null || am == null) {
            throw new IllegalArgumentException("Eingeloest wird ein Hash, von einem"
                    + " Spieler, zu einem Zeitpunkt");
        }
    }
}
