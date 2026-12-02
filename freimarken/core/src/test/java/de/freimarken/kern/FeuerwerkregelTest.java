package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Regel des Beitrittsfeuerwerks - jeder Ausschluss in beide Richtungen, beide Drosseln
 * an der Grenze.
 *
 * <p>Jede Probe aendert GENAU EINE Sache gegenueber dem Grundfall, der zuendet. Die
 * Grenzen liegen eine Millisekunde neben der Pause: Eine Regel, die in ganzen Minuten
 * rechnete, liesse 29:59,999 als 30 durch - und das sieht nur eine Probe, die so nah
 * herangeht.
 */
@DisplayName("Die Regel des Beitrittsfeuerwerks")
class FeuerwerkregelTest {

    private static final Instant JETZT = Instant.parse("2026-12-02T12:00:00Z");

    /** 30 Minuten je Spieler, 5 Sekunden fuer alle, in der Datei der NAME altfurt. */
    private static final Kosmetikwerte.Feuerwerkwerte WERTE =
            new Kosmetikwerte.Feuerwerkwerte(40, 30, 5, Set.of("altfurt"));

    private static final Set<String> SCHLUESSEL = Set.of("freimarken:altfurt");

    private static final Effektlage OFFEN =
            new Effektlage("freimarken:altfurt", false, false, false);

    private static final Duration MS = Duration.ofMillis(1);

    private static boolean zuende(Effektlage lage) {
        return Feuerwerkregel.zuende(lage, JETZT, Optional.empty(), Optional.empty(), WERTE,
                SCHLUESSEL);
    }

    private static boolean zuende(Optional<Instant> seine, Optional<Instant> aller,
                                  Kosmetikwerte.Feuerwerkwerte werte) {
        return Feuerwerkregel.zuende(OFFEN, JETZT, seine, aller, werte, SCHLUESSEL);
    }

    @Test
    @DisplayName("1 - der Grundfall zuendet - die Gegenrichtung jedes Ausschlusses")
    void grundfall() {
        assertTrue(zuende(OFFEN));
    }

    @Test
    @DisplayName("2 - nur in einer der Welten, und verglichen wird der SCHLUESSEL")
    void welt() {
        assertFalse(zuende(new Effektlage("freimarken:marktstadt", false, false, false)));
        assertFalse(zuende(new Effektlage("altfurt", false, false, false)),
                "der NAME ist nicht der Schluessel");
        assertFalse(Feuerwerkregel.zuende(OFFEN, JETZT, Optional.empty(), Optional.empty(),
                WERTE, Set.of()), "eine leere Liste heisst in keiner Welt");
    }

    @Test
    @DisplayName("3 - kein Zuschauer, nicht unsichtbar, nicht versteckt - je einzeln")
    void verborgen() {
        assertFalse(zuende(new Effektlage("freimarken:altfurt", true, false, false)),
                "ein Zuschauer");
        assertFalse(zuende(new Effektlage("freimarken:altfurt", false, true, false)),
                "ein Unsichtbarer - das Feuerwerk verriete, dass er gekommen ist");
        assertFalse(zuende(new Effektlage("freimarken:altfurt", false, false, true)),
                "ein Versteckter");
    }

    @Test
    @DisplayName("4 - die Pause je Spieler an der Grenze, und 0 heisst bei jedem Beitritt")
    void pauseJeSpieler() {
        Instant vorDreissig = JETZT.minus(Duration.ofMinutes(30));
        assertFalse(zuende(Optional.of(vorDreissig.plus(MS)), Optional.empty(), WERTE),
                "eine Millisekunde zu frueh");
        assertTrue(zuende(Optional.of(vorDreissig), Optional.empty(), WERTE), "genau 30");
        assertTrue(zuende(Optional.of(vorDreissig.minus(MS)), Optional.empty(), WERTE));

        var ohnePause = new Kosmetikwerte.Feuerwerkwerte(40, 0, 5, Set.of("altfurt"));
        assertTrue(zuende(Optional.of(JETZT), Optional.empty(), ohnePause),
                "pause-minuten 0: gerade eben gezuendet, und trotzdem wieder");

        assertTrue(Feuerwerkregel.pauseUm(vorDreissig, JETZT, WERTE));
        assertFalse(Feuerwerkregel.pauseUm(vorDreissig.plus(MS), JETZT, WERTE));
    }

    @Test
    @DisplayName("5 - der Abstand fuer alle an der Grenze, und 0 heisst keiner")
    void abstandFuerAlle() {
        Instant vorFuenf = JETZT.minus(Duration.ofSeconds(5));
        assertFalse(zuende(Optional.empty(), Optional.of(vorFuenf.plus(MS)), WERTE),
                "eine Millisekunde zu frueh");
        assertTrue(zuende(Optional.empty(), Optional.of(vorFuenf), WERTE), "genau 5");

        var ohneAbstand = new Kosmetikwerte.Feuerwerkwerte(40, 30, 0, Set.of("altfurt"));
        assertTrue(zuende(Optional.empty(), Optional.of(JETZT), ohneAbstand));
    }

    @Test
    @DisplayName("6 - die zwei Drosseln sind zwei: jede sperrt allein")
    void zweiDrosseln() {
        // Die Pause des Spielers ist um, der Abstand fuer alle nicht - und umgekehrt.
        Instant langeHer = JETZT.minus(Duration.ofHours(2));
        Instant geradeEben = JETZT.minus(Duration.ofSeconds(1));
        assertFalse(zuende(Optional.of(langeHer), Optional.of(geradeEben), WERTE));
        assertFalse(zuende(Optional.of(geradeEben), Optional.of(langeHer), WERTE));
        assertTrue(zuende(Optional.of(langeHer), Optional.of(langeHer), WERTE));
    }

    @Test
    @DisplayName("7 - ein Zeitpunkt in der Zukunft gilt als abgelaufen (die Uhr sprang zurueck)")
    void uhrSprangZurueck() {
        // Ohne diese Regel sperrte eine um eine Stunde zurueckgestellte Uhr jedes Feuerwerk
        // fuer eine Stunde und die Pause dazu.
        Instant spaeter = JETZT.plus(Duration.ofHours(1));
        assertTrue(zuende(Optional.of(spaeter), Optional.empty(), WERTE), "seine Pause");
        assertTrue(zuende(Optional.empty(), Optional.of(spaeter), WERTE), "der Abstand");
        assertTrue(Feuerwerkregel.pauseUm(spaeter, JETZT, WERTE));
    }
}
