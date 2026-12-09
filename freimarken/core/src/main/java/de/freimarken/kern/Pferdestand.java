package de.freimarken.kern;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Das eigene Pferd eines Spielers [08.12.2026, Teil 7 D5, C3] - nur der Stand in der
 * Datenbank; in C3 erscheint noch kein Pferd in der Welt (Rufen und Heim kommen mit C4).
 *
 * <p>Ein Pferd je Spieler: Der Spieler ist der Schluessel. Die Stufen liegen je Eigenschaft
 * in {@code 0..}{@link #HOECHSTE_STUFE}; was eine Stufe bewirkt, rechnet
 * {@link Pferdewerte#werteFuer}. {@code umbenannt} zaehlt die gesetzten Namen - der erste
 * ist frei, und weil die Zeile nie geloescht wird, ueberlebt der Zaehler alles, was das
 * Pferd betrifft.
 *
 * <p>Alle Zeitpunkte auf Millisekunden gekuerzt: So viel traegt {@code DATETIME(3)}, und
 * {@code geaendertAm} ist die Schranke gegen einen Doppelzug (Vergleich beim Ersetzen).
 */
public record Pferdestand(UUID spieler, String name, int umbenannt, String fell,
                          String abzeichen, int tempo, int sprung, int leben, String ruestung,
                          String zustand, Instant verletztAm, Instant gekauftAm,
                          Instant geaendertAm) {

    /** Die hoechste Stufe je Eigenschaft - Tabelle und Rechnung kennen keine hoehere. */
    public static final int HOECHSTE_STUFE = 5;

    /** Der Zustand eines frisch gekauften Pferdes. */
    public static final String GESUND = "gesund";

    /**
     * Der Zustand nach dem Tod in der Welt [09.12.2026, C9]: Rufen ist gesperrt, bis der
     * Tierarzt im Gestuet behandelt hat ({@link Stallbuch#tierarzt}).
     */
    public static final String VERLETZT = "verletzt";

    /** Die drei Eigenschaften, die sich aufwerten lassen. */
    public enum Eigenschaft {
        TEMPO, SPRUNG, LEBEN;

        /** Der Schluessel in Datei und Befehl - klein geschrieben. */
        public String schluessel() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Die Eigenschaft zu einem Wort, leer bei einem unbekannten. */
        public static Optional<Eigenschaft> aus(String wort) {
            for (Eigenschaft e : values()) {
                if (e.schluessel().equals(wort == null ? "" : wort.trim()
                        .toLowerCase(Locale.ROOT))) {
                    return Optional.of(e);
                }
            }
            return Optional.empty();
        }
    }

    public Pferdestand {
        if (spieler == null || fell == null || fell.isBlank() || abzeichen == null
                || abzeichen.isBlank() || zustand == null || zustand.isBlank()
                || gekauftAm == null || geaendertAm == null) {
            throw new IllegalArgumentException("Ein Pferd braucht Spieler, Fell, Abzeichen,"
                    + " Zustand und beide Zeitpunkte");
        }
        if (umbenannt < 0) {
            throw new IllegalArgumentException("umbenannt ist negativ: " + umbenannt);
        }
        for (int stufe : new int[] {tempo, sprung, leben}) {
            if (stufe < 0 || stufe > HOECHSTE_STUFE) {
                throw new IllegalArgumentException("Stufe ausserhalb 0.." + HOECHSTE_STUFE
                        + ": " + stufe);
            }
        }
        if (name != null && name.isBlank()) {
            name = null;
        }
        if (ruestung != null && ruestung.isBlank()) {
            ruestung = null;
        }
        verletztAm = verletztAm == null ? null : verletztAm.truncatedTo(ChronoUnit.MILLIS);
        gekauftAm = gekauftAm.truncatedTo(ChronoUnit.MILLIS);
        geaendertAm = geaendertAm.truncatedTo(ChronoUnit.MILLIS);
    }

    /** Ein frisch gekauftes Pferd: alle Stufen 0, ohne Name, ohne Ruestung, gesund. */
    public static Pferdestand neu(UUID spieler, String fell, String abzeichen, Instant jetzt) {
        return new Pferdestand(spieler, null, 0, fell, abzeichen, 0, 0, 0, null, GESUND, null,
                jetzt, jetzt);
    }

    /** Die Stufe einer Eigenschaft. */
    public int stufe(Eigenschaft eigenschaft) {
        return switch (eigenschaft) {
            case TEMPO -> tempo;
            case SPRUNG -> sprung;
            case LEBEN -> leben;
        };
    }

    /** Derselbe Stand mit einer Stufe mehr in dieser Eigenschaft. */
    public Pferdestand mitStufe(Eigenschaft eigenschaft, Instant jetzt) {
        Instant am = spaeter(jetzt);
        return new Pferdestand(spieler, name, umbenannt, fell, abzeichen,
                tempo + (eigenschaft == Eigenschaft.TEMPO ? 1 : 0),
                sprung + (eigenschaft == Eigenschaft.SPRUNG ? 1 : 0),
                leben + (eigenschaft == Eigenschaft.LEBEN ? 1 : 0),
                ruestung, zustand, verletztAm, gekauftAm, am);
    }

    /** Ob das Pferd verletzt ist - nur dann behandelt der Tierarzt [C9]. */
    public boolean istVerletzt() {
        return VERLETZT.equals(zustand);
    }

    /** Derselbe Stand, verletzt seit {@code jetzt} - nach dem Tod in der Welt [C9]. */
    public Pferdestand mitVerletzung(Instant jetzt) {
        Instant am = spaeter(jetzt);
        return new Pferdestand(spieler, name, umbenannt, fell, abzeichen, tempo, sprung, leben,
                ruestung, VERLETZT, am, gekauftAm, am);
    }

    /** Derselbe Stand, wieder gesund - nach dem Tierarzt [C9]. */
    public Pferdestand geheilt(Instant jetzt) {
        return new Pferdestand(spieler, name, umbenannt, fell, abzeichen, tempo, sprung, leben,
                ruestung, GESUND, null, gekauftAm, spaeter(jetzt));
    }

    /** Derselbe Stand mit dieser Ruestung. */
    public Pferdestand mitRuestung(String art, Instant jetzt) {
        return new Pferdestand(spieler, name, umbenannt, fell, abzeichen, tempo, sprung, leben,
                art, zustand, verletztAm, gekauftAm, spaeter(jetzt));
    }

    /** Derselbe Stand mit diesem Namen - {@code umbenannt} zaehlt eins hoch. */
    public Pferdestand mitName(String neuerName, Instant jetzt) {
        return new Pferdestand(spieler, neuerName, umbenannt + 1, fell, abzeichen, tempo,
                sprung, leben, ruestung, zustand, verletztAm, gekauftAm, spaeter(jetzt));
    }

    /**
     * Der neue Aenderungszeitpunkt - immer NACH dem alten, auch bei zwei Taten in derselben
     * Millisekunde; sonst saehe der Vergleich beim Ersetzen keinen Unterschied.
     */
    private Instant spaeter(Instant jetzt) {
        Instant am = jetzt.truncatedTo(ChronoUnit.MILLIS);
        return am.isAfter(geaendertAm) ? am : geaendertAm.plusMillis(1);
    }
}
