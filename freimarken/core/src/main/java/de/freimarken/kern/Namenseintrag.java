package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Der zuletzt gesehene Name eines Spielers - eine Zeile der Tabelle {@code spielernamen}
 * (Schritt 17, Plan 12b.6).
 *
 * <p><b>Warum es diese Zeile gibt:</b> Keine andere Tabelle des Plugins fuehrt einen
 * Namen. Das Plugin selbst braucht keinen - es fragt Bukkit. Die Spielerseite liest aber
 * nur die Datenbank, und ohne diese Zeile zeigte jede ihrer Listen (Ranglisten,
 * Bannliste, Teamliste, Buerger) nur Kennungen.
 *
 * <p><b>Der Name ist eine ANZEIGE und kein Schluessel.</b> Er wechselt, wenn der Spieler
 * ihn bei Mojang aendert, und zwei Zeilen duerfen denselben Namen tragen: Wer seinen
 * alten Namen abgibt, dessen Zeile nennt ihn weiter, bis er wiederkommt, und ein anderer
 * kann ihn inzwischen tragen. Wer einen Namen nachschlaegt, nimmt darum die Zeile mit dem
 * juengsten {@code zuletzt}.
 *
 * @param spieler wessen Name
 * @param name    der Name, wie Bukkit ihn beim Beitritt nennt - nicht kleingeschrieben,
 *                denn er wird angezeigt
 * @param zuletzt wann er zuletzt so beigetreten ist oder es versucht hat (beim Nachtragen:
 *                sein letzter Besuch laut Server) - von aussen, die Ablage hat keine Uhr
 */
public record Namenseintrag(UUID spieler, String name, Instant zuletzt) {

    /**
     * Die laengste Form eines Namens - und die Breite der Spalte.
     *
     * <p>Sechzehn ist die Grenze von Minecraft selbst. Hier und nicht erst in der
     * Datenbank geprueft: Die Speicherfassung kennt keine Spaltenbreite, und ohne diese
     * Zahl naehme sie an, was MariaDB abweist.
     */
    public static final int HOECHSTE_NAMENSLAENGE = 16;

    public Namenseintrag {
        if (spieler == null || zuletzt == null) {
            throw new IllegalArgumentException("Spieler und Zeitpunkt sind Pflicht;"
                    + " die Ablage hat keine eigene Uhr");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Ein Eintrag ohne Namen - dann gibt es"
                    + " nichts anzuzeigen, und die Zeile waere eine Kennung mit Loch.");
        }
        if (name.length() > HOECHSTE_NAMENSLAENGE) {
            throw new IllegalArgumentException("Der Name \"" + name + "\" ist laenger als "
                    + HOECHSTE_NAMENSLAENGE + " Zeichen - so lang ist die Spalte.");
        }
        for (int i = 0; i < name.length(); i++) {
            if (Character.isISOControl(name.charAt(i))) {
                // Ein Steuerzeichen in einem Namen kommt von keinem Client, wohl aber
                // von einer verdorbenen Quelle. Auf der Seite stuende es mitten in einer
                // Tabelle, und dort sieht man es nicht.
                throw new IllegalArgumentException("Der Name enthaelt ein Steuerzeichen"
                        + " an Stelle " + i + ".");
            }
        }
    }
}
