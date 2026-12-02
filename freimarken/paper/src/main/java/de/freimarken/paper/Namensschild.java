package de.freimarken.paper;

import de.freimarken.kern.Kosmetikwerte;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * Die Naht zu Bukkit fuer die Anzeige am Namen - Anzeigename, Tabliste und das Team ueber
 * dem Kopf (Plan 15 Zeile 18a).
 *
 * <p><b>Hier wird nur gesetzt und zurueckgesetzt, nichts gerechnet.</b> Was zu sehen ist,
 * steht fertig im {@link Kosmetikstand.Schnappschuss}; diese Klasse entscheidet nur noch,
 * welcher Ort eingeschaltet ist ({@code muenzhaus.kosmetik.anzeige}) und ob ein Team
 * angefasst werden darf.
 *
 * <p><b>Das Team steht auf dem HAUPT-Scoreboard.</b> Eigene Scoreboards je Spieler
 * verdraengten die Seitenleisten anderer Plugins. Das Haupt-Scoreboard wird aber in
 * {@code scoreboard.dat} der Hauptwelt gespeichert - darum traegt jedes unserer Teams die
 * Vorsilbe {@link #VORSILBE}, wird beim Verlassen aufgeloest, beim Abschalten
 * weggeraeumt ({@link #fegeReste}) und nach einem Absturz beim naechsten Start
 * weggefegt. Gefegt wird nur, was GENAU unser {@link #MUSTER} traegt; ein Team mit einem
 * aehnlichen Namen gehoert jemand anderem.
 *
 * <p><b>Ein fremdes Team wird nicht angefasst.</b> Steht der Spieler schon in einem Team,
 * das nicht unser Muster traegt (ein {@code /team join} von Hand, ein Tablisten-Plugin),
 * haengt diese Klasse ihn nicht um; eine FINE-Zeile sagt es. Ueber dem Kopf fehlt dann
 * sein Titel - die Abhilfe ist {@code anzeige.kopf: false}.
 *
 * <p><b>Zurueckgesetzt wird nur, was WIR gesetzt haben</b> [R2, K5-G3]. Je Spieler merkt
 * sich diese Klasse den Anzeigenamen und den Tablistennamen, die sie zuletzt gesetzt hat.
 * Soll ein Ort frei werden, setzt sie ihn nur dann auf {@code null}, wenn dort NOCH
 * UNSER Wert steht - sonst bleibt er unberuehrt, und ein Nick- oder Tablisten-Plugin
 * behaelt seinen. Paper gibt beim Lesen genau das Stueck zurueck, das gesetzt wurde
 * (gemessen an paper-26.3: {@code displayName} haelt es direkt, {@code playerListName}
 * in einer Huelle, die es beim Lesen wieder herausgibt) - der Vergleich ist also kein
 * Raten. Das Team ueber dem Kopf ist schon am Namen unseres: Aufgeloest wird nur ein Team
 * mit {@link #VORSILBE}, und ein Spieler, den jemand in ein fremdes umgehaengt hat,
 * bleibt dort.
 *
 * <p>Das Scoreboard kommt als Naht herein: Im Plugin ist es
 * {@code getScoreboardManager().getMainScoreboard()}, in einer Probe ein Stellvertreter.
 * Dass das Plugin wirklich das Haupt-Scoreboard hereingibt, haelt eine Quelltextzusage.
 */
final class Namensschild {

    /** Die Vorsilbe jedes Teams dieser Klasse. */
    static final String VORSILBE = "fmk_";

    /**
     * Unser Teamname - die Vorsilbe und ein Spielername, kleingeschrieben.
     *
     * <p>EIN Muster fuer beides, Bauen und Fegen: Ein Team, das wir anlegen, ohne dass das
     * Fegen es erkennt, bliebe nach einem Absturz fuer immer in der {@code scoreboard.dat}.
     * Darum bekommt ein Spieler, dessen Name nicht hineinpasst, gar kein Team.
     */
    static final Pattern MUSTER = Pattern.compile("^fmk_[a-z0-9_]{3,16}$");

    private final Supplier<Scoreboard> tafel;
    private final Logger protokoll;

    /** Der Anzeigename, den WIR je Spieler zuletzt gesetzt haben - siehe oben. */
    private final Map<UUID, Component> unsereAnzeigenamen = new ConcurrentHashMap<>();

    /** Der Tablistenname, den WIR je Spieler zuletzt gesetzt haben - siehe oben. */
    private final Map<UUID, Component> unsereTablisten = new ConcurrentHashMap<>();

    /**
     * @param tafel     das Scoreboard, auf dem die Teams stehen - beim Gebrauch geholt
     * @param protokoll fuer die FINE-Zeile ueber ein fremdes Team
     */
    Namensschild(Supplier<Scoreboard> tafel, Logger protokoll) {
        if (tafel == null || protokoll == null) {
            throw new IllegalArgumentException("Das Namensschild braucht Scoreboard und"
                    + " Protokoll");
        }
        this.tafel = tafel;
        this.protokoll = protokoll;
    }

    /** Unser Teamname fuer diesen Spieler - leer, wenn sein Name nicht ins Muster passt. */
    static Optional<String> teamname(String spielername) {
        if (spielername == null) {
            return Optional.empty();
        }
        String name = VORSILBE + spielername.toLowerCase(Locale.ROOT);
        return MUSTER.matcher(name).matches() ? Optional.of(name) : Optional.empty();
    }

    /**
     * Setzt, was der Schnappschuss am Namen zeigt - und setzt zurueck, was abgeschaltet ist.
     *
     * <p>Der Anzeigename traegt NUR die Namensfarbe und keinen Titel, und er haengt an
     * keinem Schalter: Todes- und Beitrittszeilen setzen den Teamtitel ueber dem Kopf
     * davor, ein Titel auch im Anzeigenamen stuende dort doppelt.
     *
     * <p>Ein Ort ohne Wert (kein Anzeigename, weil keine Namensfarbe; Tabliste
     * abgeschaltet) wird nur zurueckgesetzt, wenn dort noch UNSER Wert steht.
     */
    void zeige(Player spieler, Kosmetikstand.Schnappschuss bild, Kosmetikwerte.Anzeige anzeige) {
        setze(spieler, bild.anzeigename(), unsereAnzeigenamen, spieler::displayName,
                spieler::displayName);
        setze(spieler, anzeige.tabliste() ? bild.tabliste() : Optional.empty(),
                unsereTablisten, spieler::playerListName, spieler::playerListName);
        if (anzeige.kopf() && bild.kopf().isPresent()) {
            haengeAn(spieler, bild);
        } else {
            nimmAb(spieler);
        }
    }

    /**
     * Nimmt alles zurueck, was {@link #zeige} gesetzt hat - und nur das: Steht an einem Ort
     * inzwischen der Wert eines anderen Plugins, bleibt er.
     */
    void raeume(Player spieler) {
        setze(spieler, Optional.empty(), unsereAnzeigenamen, spieler::displayName,
                spieler::displayName);
        setze(spieler, Optional.empty(), unsereTablisten, spieler::playerListName,
                spieler::playerListName);
        nimmAb(spieler);
    }

    /**
     * Setzt einen Ort - oder macht ihn frei, wenn dort noch UNSER Wert steht.
     *
     * @param neu    was dort stehen soll; leer heisst: frei machen
     * @param unsere was wir je Spieler an diesem Ort zuletzt gesetzt haben
     * @param heute  was dort jetzt steht
     * @param setzen der Setzer des Ortes; {@code null} heisst Vorgabe des Spiels
     */
    private static void setze(Player spieler, Optional<Component> neu,
                              Map<UUID, Component> unsere, Supplier<Component> heute,
                              Consumer<Component> setzen) {
        UUID wer = spieler.getUniqueId();
        if (neu.isPresent()) {
            setzen.accept(neu.get());
            unsere.put(wer, neu.get());
            return;
        }
        Component gesetzt = unsere.remove(wer);
        if (gesetzt != null && gesetzt.equals(heute.get())) {
            setzen.accept(null);
        }
    }

    /**
     * Loest jedes Team auf, das unser Muster traegt - beim Start die Reste eines Absturzes,
     * beim Abschalten alles, was noch steht.
     *
     * @return wie viele es waren
     */
    int fegeReste() {
        int gefegt = 0;
        for (Team team : new ArrayList<>(tafel.get().getTeams())) {
            if (MUSTER.matcher(team.getName()).matches()) {
                team.unregister();
                gefegt++;
            }
        }
        return gefegt;
    }

    private void haengeAn(Player spieler, Kosmetikstand.Schnappschuss bild) {
        String name = spieler.getName();
        Optional<String> teamname = teamname(name);
        if (teamname.isEmpty()) {
            protokoll.fine(name + " bekommt kein Team ueber dem Kopf - der Name passt nicht"
                    + " in das Muster " + MUSTER.pattern() + ", und ein Team, das das Fegen"
                    + " nicht erkennt, bliebe nach einem Absturz stehen.");
            return;
        }
        Scoreboard brett = tafel.get();
        Team bisher = brett.getEntryTeam(name);
        if (bisher != null && !MUSTER.matcher(bisher.getName()).matches()) {
            protokoll.fine(name + " steht schon im Team " + bisher.getName() + " und wird"
                    + " nicht umgehaengt - ueber dem Kopf fehlt darum sein Titel.");
            return;
        }
        Team team = brett.getTeam(teamname.get());
        if (team == null) {
            team = brett.registerNewTeam(teamname.get());
        }
        team.prefix(bild.kopf().get());
        team.color(bild.kopffarbe().map(Farbtafel::teamfarbe).orElse(null));
        if (!team.hasEntry(name)) {
            team.addEntry(name);
        }
    }

    private void nimmAb(Player spieler) {
        Optional<String> teamname = teamname(spieler.getName());
        if (teamname.isEmpty()) {
            return;
        }
        Team team = tafel.get().getTeam(teamname.get());
        if (team != null) {
            team.unregister();
        }
    }
}
