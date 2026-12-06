package de.freimarken.kern;

import java.util.Optional;

/**
 * Ein Ziel von {@code /weg} [06.12.2026] - ein Portal oder ein Ort in Altfurt, mit dem
 * Kasten, in dem man angekommen ist, und dem Baum der Wege dorthin.
 *
 * @param schluessel der Name, den man tippt - kleingeschrieben, ohne Leerzeichen
 * @param name       wie das Ziel in Texten heisst
 * @param art        Portal oder Ort
 * @param farbe      die Spurfarbe als {@code #rrggbb}; leer: es gilt die der Fuehrung
 * @param kasten     wer hier steht, ist angekommen
 * @param baum       die Wege dorthin
 */
public record Wegziel(String schluessel, String name, Art art, Optional<String> farbe,
                      Quader kasten, Wegbaum baum) {

    /** Was fuer ein Ziel es ist. */
    public enum Art {
        PORTAL, ORT
    }

    public Wegziel {
        if (schluessel == null || !schluessel.matches("[a-z0-9_-]+")) {
            throw new IllegalArgumentException("Der Schluessel eines Ziels besteht aus"
                    + " a-z, 0-9, _ und -, nicht aus \"" + schluessel + "\"");
        }
        if (schluessel.equals("aus")) {
            throw new IllegalArgumentException("\"aus\" ist das Wort, das /weg beendet,"
                    + " und kein Ziel");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Ein Ziel braucht einen Namen");
        }
        if (art == null || farbe == null || kasten == null || baum == null) {
            throw new IllegalArgumentException("Ein Ziel braucht Art, Farbe, Kasten, Baum");
        }
        if (farbe.isPresent() && !farbe.get().matches("#[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException("Die Farbe " + farbe.get() + " ist nicht"
                    + " von der Form #rrggbb");
        }
    }

    /** Ob dieser Block im Ankunftskasten liegt. */
    public boolean angekommen(int x, int y, int z) {
        return kasten.enthaelt(x, y, z);
    }
}
