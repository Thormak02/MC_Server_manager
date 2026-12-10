package de.freimarken.kern;

import java.util.List;

/**
 * Die Einstellungen der Gedenktafeln [09.12.2026, D2, J10/D11] - gelesen aus
 * {@code gedenken:}. Alles in Mark.
 *
 * @param an                     ob gestiftet werden darf (Freigabe, Ablehnung und Entfernung
 *                               gehen immer)
 * @param tafelPreis             der Preis einer Gedenktafel, vorab gebucht
 * @param erstattenBeiAblehnung  ob eine Ablehnung den Preis zurueckgibt
 * @param erstattenBeiEntfernung ob das Entfernen einer stehenden Tafel den Preis zurueckgibt
 * @param plaetze                die Platznamen der Tafeln in ihrer Reihenfolge (Bauseite,
 *                               nur beim Start gelesen); leer heisst: keine Plaetze
 * @param statuePreis            der Preis einer Statue [D13, Kern - noch ohne Leser]
 * @param sockel                 die Sockelnamen der Statuen in ihrer Reihenfolge (Bauseite);
 *                               leer heisst: keine Statue
 * @param vorlagen               die Schluessel der waehlbaren Statuen-Vorlagen; leer heisst:
 *                               keine Statue
 */
public record Gedenkwerte(boolean an, long tafelPreis, boolean erstattenBeiAblehnung,
                          boolean erstattenBeiEntfernung, List<String> plaetze,
                          long statuePreis, List<String> sockel, List<String> vorlagen) {

    /** Die Art einer Gedenktafel in der Spalte {@code art}. */
    public static final String TAFEL = "tafel";

    /** Die Art einer Statue in der Spalte {@code art} [D13]. */
    public static final String STATUE = "statue";

    /** Der Preis einer Statue ab Werk [D13, wirtschaft.md D2: SEHR teuer]. */
    public static final long STATUE_PREIS = 750_000L;

    /** Die ausgelieferten Werte - ohne Bauseite keine Plaetze. */
    public static final Gedenkwerte VORGABE = new Gedenkwerte(true, 50_000L, true, false,
            List.of());

    /**
     * Die Form eines Vorlagenschluessels [D14, Pruefer 13 Befund 4]: passt in die Spalte
     * {@code vorlage} (VARCHAR 32) und taugt als Teil eines Dateinamens - ohne Punkt und
     * Schraegstrich, also nie ein Pfad.
     */
    public static final String VORLAGENWORT = "[a-z0-9_-]{1,32}";

    public Gedenkwerte {
        if (tafelPreis < 0L || statuePreis < 0L) {
            throw new IllegalArgumentException("Ein Preis ist nie negativ: " + tafelPreis
                    + " / " + statuePreis);
        }
        plaetze = plaetze == null ? List.of() : List.copyOf(plaetze);
        sockel = sockel == null ? List.of() : List.copyOf(sockel);
        vorlagen = vorlagen == null ? List.of() : List.copyOf(vorlagen);
        for (String vorlage : vorlagen) {
            if (!vorlage.matches(VORLAGENWORT)) {
                throw new IllegalArgumentException("Kein Vorlagenschluessel (a-z, 0-9, _ und -,"
                        + " hoechstens 32 Zeichen): \"" + vorlage + "\"");
            }
        }
    }

    /** Nur Tafeln: Statue ab Werk ohne Sockel und Vorlagen (also nicht stiftbar). */
    public Gedenkwerte(boolean an, long tafelPreis, boolean erstattenBeiAblehnung,
                       boolean erstattenBeiEntfernung, List<String> plaetze) {
        this(an, tafelPreis, erstattenBeiAblehnung, erstattenBeiEntfernung, plaetze,
                STATUE_PREIS, List.of(), List.of());
    }

    /**
     * Dieselben Werte mit der Bauseite (Tafelplaetze, Sockel UND Vorlagen) von {@code alt} -
     * die Bauseite kommt nur beim Start, das Neuladen behaelt sie [D14, D15: sonst waere
     * nach dem Neuladen jede Vorlage unbekannt].
     */
    public Gedenkwerte mitBauseite(Gedenkwerte alt) {
        return new Gedenkwerte(an, tafelPreis, erstattenBeiAblehnung, erstattenBeiEntfernung,
                alt.plaetze, statuePreis, alt.sockel, alt.vorlagen);
    }

    /** Dieselben Werte mit diesen Vorlagen - beim Start, nach der Pruefung der Dateien [D15]. */
    public Gedenkwerte mitVorlagen(List<String> neu) {
        return new Gedenkwerte(an, tafelPreis, erstattenBeiAblehnung, erstattenBeiEntfernung,
                plaetze, statuePreis, sockel, neu);
    }

    /** Die Plaetze einer Art: Tafel -> {@link #plaetze}, Statue -> {@link #sockel}. */
    public List<String> plaetze(String art) {
        return STATUE.equals(art) ? sockel : TAFEL.equals(art) ? plaetze : List.of();
    }

    /** Der Preis einer Art. */
    public long preis(String art) {
        return STATUE.equals(art) ? statuePreis : tafelPreis;
    }
}
