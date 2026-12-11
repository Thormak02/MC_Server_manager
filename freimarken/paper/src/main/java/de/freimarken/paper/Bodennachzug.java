package de.freimarken.paper;

import java.util.List;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;

/**
 * Die Antworten von {@code /freimarken boden} [F37] - Team-Text, wie bei
 * {@link Vorgabeabgleich} ohne Sprachdatei: Den Satz liest nur, wer den Boden nachzieht.
 *
 * <p>Die Regel steht in {@link Wegbau#nachzugLauf}, der Ablauf in
 * {@link ParzellenBefehle#bodenNachziehen}. Hier nur Worte, ohne Server pruefbar.
 */
final class Bodennachzug {

    private Bodennachzug() {
    }

    /** Solange kein Zweig eingehaengt ist: ohne Marktstadt gibt es keinen Weg [F37]. */
    static final BundBefehle.Bodenzweig NICHT_BEREIT = (an, wer, x, z, ok) -> sende(an,
            List.of("/freimarken boden ist nicht bereit - ohne Marktstadt gibt es keinen Weg"
                    + " nachzuziehen."));

    /** Die Benutzung - fuer jede unvollstaendige Form. */
    static List<String> hilfeZeilen() {
        return List.of("Benutzung: /freimarken boden x z zeigt, was am Weg um Parzelle x/z"
                + " nicht zur Ablage passt; mit ok dahinter wird nachgezogen.");
    }

    /** Was die Vorschau oder das Nachziehen um diese Zelle sagt. */
    static List<String> zeilen(int zelleX, int zelleZ, boolean tun, Wegbau.Nachzug n) {
        String um = "Boden um Parzelle " + zelleX + "/" + zelleZ;
        if (tun) {
            return List.of(um + " nachgezogen: " + n.spalten() + " Spalten, "
                    + n.geaendert() + " Bloecke gesetzt.");
        }
        if (n.spalten() == 0) {
            return List.of(um + ": Weg und Mauer passen zur Ablage - nichts zu tun.");
        }
        Wegbau.Bereich b = n.bereich();
        return List.of(um + ": " + n.spalten() + " Spalten passen nicht zur Ablage.",
                "Betroffen: x " + b.vonX() + " bis " + b.bisX() + ", z " + b.vonZ() + " bis "
                        + b.bisZ() + " - Weg-Schmuck der Stadt dort wuerde mit geraeumt.",
                "Dabei verschwinden " + n.aufwand().verschwindet() + " Bloecke, "
                        + n.aufwand().verfuellt() + " Fehlstellen werden gefuellt.",
                "Nachziehen mit /freimarken boden " + zelleX + " " + zelleZ + " ok");
    }

    /** Der Lauf ist abgebrochen - die Klage steht im Protokoll. */
    static List<String> fehlerZeilen(int zelleX, int zelleZ) {
        return List.of("Boden um Parzelle " + zelleX + "/" + zelleZ
                + ": abgebrochen, siehe Serverprotokoll.");
    }

    /** Die eine Sendestelle dieser Datei. */
    static void sende(Audience an, List<String> zeilen) {
        zeilen.forEach(zeile -> an.sendMessage(Component.text(zeile)));
    }
}
