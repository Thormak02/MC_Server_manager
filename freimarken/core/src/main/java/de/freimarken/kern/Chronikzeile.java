package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Eine Zeile der Chronik.
 *
 * @param nummer    vergibt die Ablage; {@link #KEINE_NUMMER}, solange sie noch nicht dort steht
 * @param bezug     worauf sie sich bezieht - eindeutig je Art und darum der Riegel gegen
 *                  einen zweiten Eintrag
 * @param name      Stadtname oder Termintitel, sonst leer. Nie der Name eines Spielers
 * @param welt      nur bei Staedten, sonst {@code null}
 * @param spieler   nur bei Bestleistungen, sonst {@code null}
 * @param wert      die Punkte der Bestleistung, sonst {@code null}
 * @param verborgen der Betreiber hat sie entfernt; sie bleibt als Riegel stehen
 */
public record Chronikzeile(long nummer, Chronikart art, String bezug, Instant am, String name,
                           String welt, UUID spieler, Long wert, boolean verborgen) {

    public static final long KEINE_NUMMER = 0L;

    /** Die Laengen der Spalten: Ein still gekuerzter Bezug waere beim Abgleich unbekannt. */
    public static final int BEZUG_HOECHSTENS = 40;
    public static final int NAME_HOECHSTENS = 48;

    public Chronikzeile {
        if (art == null || am == null) {
            throw new IllegalArgumentException("Eine Chronikzeile braucht Art und Zeitpunkt");
        }
        bezug = Klartext.geprueft(bezug, BEZUG_HOECHSTENS, "Bezug");
        if (bezug.isEmpty()) {
            throw new IllegalArgumentException("Eine Chronikzeile ohne Bezug: " + art);
        }
        name = Klartext.geprueft(name, NAME_HOECHSTENS, "Name");
    }

    static Chronikzeile mitName(Chronikart art, String bezug, Instant am, String name,
                                String welt) {
        return new Chronikzeile(KEINE_NUMMER, art, bezug, am, name, welt, null, null, false);
    }

    static Chronikzeile mitPerson(Chronikart art, String bezug, Instant am, UUID spieler,
                                  long wert) {
        return new Chronikzeile(KEINE_NUMMER, art, bezug, am, "", null, spieler, wert, false);
    }
}
