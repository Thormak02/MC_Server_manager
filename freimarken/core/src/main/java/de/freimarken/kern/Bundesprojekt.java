package de.freimarken.kern;

import java.time.Instant;
import java.util.Locale;

/**
 * Ein Bundesprojekt [07.12.2026, B2] - ein Bau des Bundes, fuer den die Spieler Mark spenden.
 *
 * <p><b>Nach oben offen</b> [Nutzer 07.12.2026]: Der Stand darf ueber dem Ziel liegen. Ein
 * erreichtes Projekt nimmt weiter Spenden, bis das Team es als gebaut markiert oder schliesst.
 *
 * @param erreicht {@code null}, solange das Ziel nicht erreicht ist
 * @param beendet  {@code null}, solange das Projekt weder gebaut noch geschlossen ist
 */
public record Bundesprojekt(long id, String schluessel, String name, String beschreibung,
                            long ziel, long stand, Zustand zustand, boolean erstattet,
                            Instant eroeffnet, Instant erreicht, Instant beendet) {

    /** Der Lebenslauf eines Projekts. */
    public enum Zustand {
        /** Nimmt Spenden, Ziel noch nicht erreicht. */
        OFFEN,
        /** Ziel erreicht - nimmt weiter Spenden, bis das Team es baut oder schliesst. */
        ERREICHT,
        /** Vom Team gebaut. Nimmt nichts mehr. */
        GEBAUT,
        /** Vom Team abgebrochen; die Spenden sind erstattet. Nimmt nichts mehr. */
        GESCHLOSSEN;

        /** Das Wort in der Datenbank. */
        public String wort() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Zustand ausWort(String wort) {
            return valueOf(wort.trim().toUpperCase(Locale.ROOT));
        }

        /** Ob ein Projekt in diesem Zustand Spenden nimmt. */
        public boolean nimmtSpenden() {
            return this == OFFEN || this == ERREICHT;
        }
    }

    public Bundesprojekt {
        if (schluessel == null || name == null || beschreibung == null || zustand == null
                || eroeffnet == null) {
            throw new IllegalArgumentException("Ein Bundesprojekt braucht Schluessel, Name,"
                    + " Beschreibung, Zustand und Eroeffnung");
        }
        if (ziel <= 0L || stand < 0L) {
            throw new IllegalArgumentException("Ziel muss positiv, Stand darf nicht negativ"
                    + " sein: " + ziel + " / " + stand);
        }
    }

    /** Der Anteil am Ziel in ganzen Prozent, abgerundet - auch ueber 100. */
    public long prozent() {
        return prozent(stand, ziel);
    }

    /** Der Anteil in ganzen Prozent, abgerundet und ohne Ueberlauf. */
    public static long prozent(long stand, long ziel) {
        if (ziel <= 0L || stand <= 0L) {
            return 0L;
        }
        return stand > Long.MAX_VALUE / 100L ? stand / ziel * 100L : stand * 100L / ziel;
    }
}
