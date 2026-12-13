package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Ob in einem Feld noch steht, was ein ANDERER gebaut hat [13.12.2026, V45-Nacharbeit].
 *
 * <p>Die Kaufsperre der Hochwald-Sicherung: Ohne sie sicherte B das Feld ueber dem
 * ungesicherten Haus von A, und A kaeme an den eigenen Bau nicht mehr heran - auf Dauer,
 * denn eine Sicherung verfaellt nicht.
 *
 * <p><b>Nur was noch steht</b>: Je Block entscheidet die NEUESTE gelungene Zeile, die den
 * Block veraendert. Ein gesetzter Block, den danach jemand abgebaut, gesprengt oder
 * abgebrannt hat, zaehlt nicht. Sonst koennte B mit einem einzigen Erdblock jedes Feld
 * fuer A sperren - A baut ihn ab (Freibau) und sichert.
 *
 * <p><b>Sichere Richtung</b>: Liefert das Buch mehr Zeilen als die Grenze, ist die Antwort
 * "fremd" - kein Geld fuer einen halben Blick. Kann das Buch nicht lesen, wirft es; der
 * Aufrufer sagt GESTOERT und bucht nichts.
 */
@FunctionalInterface
public interface Fremdbau {

    /** Keine Pruefung - die Vorgabe des Buches, bis der Aufbau eine gibt. */
    Fremdbau NIE = (welt, feld, kaeufer) -> false;

    /** Die Taten, die einen Block setzen oder wegnehmen. */
    Set<Blocktat> VERAENDERN = EnumSet.of(Blocktat.SETZEN, Blocktat.ABBAUEN,
            Blocktat.SPRENGEN, Blocktat.FEUER);

    /**
     * @param welt    der Weltschluessel ({@code freimarken:hochwald})
     * @param feld    das Feld, beide Ecken eingeschlossen
     * @param kaeufer wer sichern will - seine eigenen Bloecke zaehlen nicht
     * @return ob dort noch etwas steht, das ein anderer Spieler gesetzt hat
     * @throws IllegalStateException wenn das Buch nicht lesen kann
     */
    boolean steht(String welt, Quader feld, UUID kaeufer);

    /**
     * Die Pruefung ueber das Blockbuch: alles, was es noch weiss ({@code tage} = seine
     * Aufbewahrung), hoechstens {@code grenze} Zeilen.
     */
    static Fremdbau ausBlockbuch(Blockbuchablage buch, Supplier<Instant> jetzt,
                                 IntSupplier tage, IntSupplier grenze) {
        if (buch == null || jetzt == null || tage == null || grenze == null) {
            throw new IllegalArgumentException("Buch, Uhr, Tage und Grenze sind Pflicht");
        }
        return (welt, feld, kaeufer) -> {
            int frist = tage.getAsInt();
            int hoechstens = Math.max(1, grenze.getAsInt());
            if (frist <= 0) {
                return false;
            }
            Instant bis = jetzt.get();
            Instant von = bis.minus(Duration.ofDays(frist));
            List<Blockzeile> zeilen = buch.imBereich(welt, feld, von, bis, hoechstens + 1);
            if (zeilen.size() > hoechstens) {
                return true;
            }
            return stehtFremdes(zeilen, kaeufer);
        };
    }

    /**
     * Die reine Rechnung: Zeilen AELTESTE zuerst (wie {@code imBereich}), je Block die
     * neueste veraendernde gelungene Zeile - steht darunter ein fremdes Setzen?
     */
    static boolean stehtFremdes(List<Blockzeile> aeltesteZuerst, UUID kaeufer) {
        Map<Blockort, Blockzeile> letzte = new HashMap<>();
        for (Blockzeile z : aeltesteZuerst) {
            if (z.gelungen() && VERAENDERN.contains(z.tat())) {
                letzte.put(z.ort(), z);
            }
        }
        for (Blockzeile z : letzte.values()) {
            if (z.tat() == Blocktat.SETZEN && !z.ohneTaeter()
                    && !z.spieler().equals(kaeufer)) {
                return true;
            }
        }
        return false;
    }
}
