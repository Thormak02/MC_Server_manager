package de.freimarken.paper;

import java.util.List;
import java.util.function.Supplier;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;

/**
 * Die Antworten von {@code /freimarken boden} [F37] - Team-Text, seit F40 aus der
 * Sprachdatei ({@code boden-nachzug.*}).
 *
 * <p>Die Regel steht in {@link Wegbau#nachzugLauf}, der Ablauf in
 * {@link ParzellenBefehle#bodenNachziehen}. Hier nur Worte, ohne Server pruefbar.
 */
final class Bodennachzug {

    private Bodennachzug() {
    }

    /** Solange kein Zweig eingehaengt ist: ohne Marktstadt gibt es keinen Weg [F37]. */
    static BundBefehle.Bodenzweig nichtBereit(Supplier<Sprache> sprache) {
        return (an, wer, x, z, ok) -> sende(an, sprache.get().bau(
                BodennachzugSatz.NICHT_BEREIT, 1L, Einsatz.keine()));
    }

    /** Die Benutzung - fuer jede unvollstaendige Form. */
    static List<Component> hilfeZeilen(Sprache sprache) {
        return sprache.bau(BodennachzugSatz.HILFE, 1L, Einsatz.keine());
    }

    /** Was die Vorschau oder das Nachziehen um diese Zelle sagt. */
    static List<Component> zeilen(Sprache sprache, int zelleX, int zelleZ, boolean tun,
            Wegbau.Nachzug n) {
        Einsatz um = Einsatz.von("x", String.valueOf(zelleX)).mit("z", String.valueOf(zelleZ));
        if (tun) {
            return sprache.bau(BodennachzugSatz.NACHGEZOGEN, 1L,
                    um.mit("spalten", n.spalten()).mit("bloecke", n.geaendert()));
        }
        if (n.spalten() == 0) {
            return sprache.bau(BodennachzugSatz.PASST, 1L, um);
        }
        Wegbau.Bereich b = n.bereich();
        return sprache.bau(BodennachzugSatz.VORSCHAU, 1L, um.mit("spalten", n.spalten())
                .mit("von-x", String.valueOf(b.vonX())).mit("bis-x", String.valueOf(b.bisX()))
                .mit("von-z", String.valueOf(b.vonZ())).mit("bis-z", String.valueOf(b.bisZ()))
                .mit("verschwindet", n.aufwand().verschwindet())
                .mit("verfuellt", n.aufwand().verfuellt()));
    }

    /** Der Lauf ist abgebrochen - die Klage steht im Protokoll. */
    static List<Component> fehlerZeilen(Sprache sprache, int zelleX, int zelleZ) {
        return sprache.bau(BodennachzugSatz.ABGEBROCHEN, 1L,
                Einsatz.von("x", String.valueOf(zelleX)).mit("z", String.valueOf(zelleZ)));
    }

    /** Die eine Sendestelle dieser Datei. */
    static void sende(Audience an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }
}
