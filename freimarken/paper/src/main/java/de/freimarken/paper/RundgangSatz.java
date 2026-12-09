package de.freimarken.paper;

import java.util.Set;

/**
 * Was ein Spieler auf dem Rundgang liest - die FESTEN Saetze (Plan 10.2).
 *
 * <p><b>Die Saetze der einzelnen Stationen stehen hier nicht.</b> Sie heissen
 * {@code rundgang.station.<name>.name} und {@code .text} und werden von
 * {@link Stationssatz} geholt - welche Stationen es gibt, steht in der
 * {@code config.yml}, und ein {@code enum} kann das nicht. Hier stehen die Saetze, die
 * den RAHMEN bilden: der Fortschritt und der Abschluss.
 *
 * <p><b>Beim ERSTEN Betreten einer Station liest ein Spieler drei Zeilen:</b> ihren Namen
 * mit dem Fortschritt ({@link #STATION}), ihren eigenen Text (aus
 * {@link Stationssatz.Teil#TEXT}) und - wenn es die letzte war - den Abschluss
 * ({@link #ABGESCHLOSSEN}). Beim zweiten Betreten keine: Ein Stationstext bei jedem
 * Schritt durch dieselbe Tuer waere eine Plage.
 */
enum RundgangSatz implements Satz {

    /**
     * Die Kopfzeile einer gerade entdeckten Station - mit dem Fortschritt.
     *
     * <p>{@code {station}} ist ihr Name (aus {@link Stationssatz.Teil#NAME}),
     * {@code {gesehen}} und {@code {alle}} sind die Zahlen. BEIDE Zahlen, und nicht nur
     * die erste: "Station 2" sagt nicht, wie weit es noch ist - und der Rundgang ist ein
     * Einstieg, bei dem man wissen soll, wann er fertig ist.
     *
     * <p>{@code Art.GEZAEHLT} waere falsch: Gezaehlt wird hier nichts in Einzahl und
     * Mehrzahl, sondern zwei Zahlen stehen in einem Satz. Die Form "2 von 6" braucht
     * keine zweite Fassung.
     */
    STATION("rundgang.station-entdeckt", Art.SATZ, "station", "gesehen", "alle"),

    /**
     * Der Abschluss - die letzte Station ist gesehen.
     *
     * <p>Er kommt GENAU EINMAL, und dafuer sorgt {@code Rundgang.Bescheid}: Der Abschluss
     * ist der Augenblick, in dem eine Rangbedingung umschlaegt, und eine zweite Meldung
     * sieht aus, als waere die erste nicht gewirkt.
     *
     * <p>MEHRZEILIG erlaubt: Hier gehoert hin, was ein Neuling als Naechstes tun soll -
     * Plan 10 nennt "ein sichtbares naechstes Ziel". Das ist mehr als eine Zeile wert.
     */
    ABGESCHLOSSEN("rundgang.abgeschlossen", Art.SATZ),

    // --- Die Fuehrung [05.12.2026] -------------------------------------------

    /**
     * Die Anzeige oben am Bildschirm, solange der Rundgang offen ist - "Rundgang 3/13 -
     * Osttor - noch 85 m". {@code {nummer}} ist der Platz des Ziels auf dem Weg,
     * {@code {rest}} der Weg dorthin in Bloecken. EINE Zeile ({@code Art.HANDBALKEN}): Eine
     * Anzeige nimmt ein Component und keine Liste.
     */
    BALKEN("rundgang.balken", Art.HANDBALKEN, "nummer", "alle", "station", "rest"),

    /** Nach jeder Station, solange der Weg nicht fertig ist - wohin es weitergeht. */
    WEITER("rundgang.weiter", Art.SATZ, "station"),

    /**
     * Derselbe Hinweis OHNE Spur - die Fuehrung laeuft auf dem Server nicht, oder der
     * Spieler hat sie ausgeschaltet. Sonst versprach der Satz eine Spur, die nie kommt.
     */
    WEITER_OHNE_SPUR("rundgang.weiter-ohne-spur", Art.SATZ, "station"),

    /**
     * Das Ende einer NEUEN Runde ({@code /rundgang neu}). Ein eigener Satz und nicht der
     * Abschluss: Jener sagt, was ein Neuling als Naechstes tun soll, und kommt genau
     * einmal; wer die Runde wiederholt, kennt das schon.
     */
    RUNDE_FERTIG("rundgang.runde-fertig", Art.SATZ),

    /**
     * Das Ende einer Runde, in die der Abschluss FIEL (sie begann vor ihm) - ein "noch
     * einmal geschafft" waere dann falsch, denn es war das erste Mal.
     */
    RUNDE_ENDE("rundgang.runde-ende", Art.SATZ),

    // --- /rundgang -------------------------------------------------------------

    /** Die Kopfzeile von {@code /rundgang} - wie weit er ist. */
    STAND_KOPF("rundgang.stand.kopf", Art.SATZ, "gesehen", "alle"),

    /** Das naechste Ziel, mit seinem Platz auf dem Weg. */
    STAND_ZIEL("rundgang.stand.ziel", Art.SATZ, "station", "nummer", "alle"),

    /** Er steht in Altfurt, die Spur ist an - wie weit es noch ist. */
    STAND_SPUR("rundgang.stand.spur", Art.SATZ, "rest"),

    /** Er ist woanders - die Spur zeigt sich erst in Altfurt. */
    STAND_ANDERSWO("rundgang.stand.anderswo", Art.SATZ),

    /** Er hat die Spur ausgeschaltet - und wie sie wieder angeht. */
    STAND_AUS("rundgang.stand.aus", Art.SATZ),

    /** Alles gesehen - und wie man noch einmal gefuehrt wird. */
    STAND_FERTIG("rundgang.stand.fertig", Art.SATZ),

    /**
     * Alles gesehen, aber die Spur laeuft auf dem Server nicht - dann ohne den Hinweis auf
     * {@code /rundgang neu}, das hier nur "laeuft gerade nicht" antwortete [06.12.2026].
     */
    STAND_FERTIG_OHNE_SPUR("rundgang.stand.fertig-ohne-spur", Art.SATZ),

    /** {@code /rundgang aus}. */
    AUS("rundgang.aus", Art.SATZ),

    /** {@code /rundgang an}. */
    AN("rundgang.an", Art.SATZ),

    /** {@code /rundgang neu} - und die erste Station. */
    NEU("rundgang.neu", Art.SATZ, "station"),

    /**
     * Die Spur laeuft nicht ({@code an: false} in der config.yml, oder die Welt ist nicht
     * geladen) - aus, an und neu gibt es dann nicht.
     */
    ABGESCHALTET("rundgang.abgeschaltet", Art.SATZ),

    /** Es gibt keine Stationen. */
    KEINER("rundgang.keiner", Art.SATZ),

    /** Auf der Konsole gibt es keinen eigenen Rundgang. */
    KEINE_KONSOLE("rundgang.keine-konsole", Art.SATZ),

    /** Die Ablage hat nicht geantwortet. */
    NICHT_LESBAR("rundgang.nicht-lesbar", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    RundgangSatz(String pfad, Art art, String... platzhalter) {
        this.pfad = pfad;
        this.art = art;
        this.platzhalter = Set.of(platzhalter);
    }

    @Override
    public String pfad() {
        return pfad;
    }

    @Override
    public Art art() {
        return art;
    }

    @Override
    public Set<String> platzhalter() {
        return platzhalter;
    }

    @Override
    public boolean darfLeerSein() {
        // Keiner von beiden: Eine leere Stationszeile waere ein Schritt, der nichts sagt,
        // und ein leerer Abschluss ein Rundgang, der stumm endet. Leer erlaubt ist im
        // ganzen Projekt nur, was gar keine Zeile SENDET.
        return false;
    }
}
