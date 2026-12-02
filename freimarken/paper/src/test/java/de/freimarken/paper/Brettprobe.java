package de.freimarken.paper;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * Ein Scoreboard-Stellvertreter fuer die Anzeige am Namen - mit Teams, die mitschreiben.
 *
 * <p><b>Die Mitschrift steht VOR der Tat</b> (Notiz mitschrift-sieht-keinen-wurf): Ein
 * Aufruf, der wirft, ist trotzdem ein Aufruf. Sie nennt jede Tat mit dem Team, um das es
 * geht - so haelt eine Probe die Reihenfolge UND den Gegenstand fest.
 *
 * <p>Beantwortet wird nur, was die Anzeige gemessen braucht; alles andere wirft mit
 * seinem Namen, wie bei {@link Spielerprobe}. Ein Team verhaelt sich wie in Bukkit: Ein
 * Eintrag steht hoechstens in einem Team, {@code addEntry} nimmt ihn aus dem alten, ein
 * aufgeloestes Team ist weg, und ein zweites {@code registerNewTeam} desselben Namens
 * wirft.
 */
final class Brettprobe {

    /** Ein Team, wie das Brett es haelt. */
    private static final class Eintrag {
        private final String name;
        private final Set<String> namen = new LinkedHashSet<>();
        private Component prefix = Component.empty();
        private NamedTextColor farbe;
        private Team stellvertreter;

        private Eintrag(String name) {
            this.name = name;
        }
    }

    private final Map<String, Eintrag> teams = new LinkedHashMap<>();
    private final List<String> mitschrift = new ArrayList<>();
    private Scoreboard stellvertreter;
    private boolean gestoert;

    /** Von jetzt an wirft jede Frage an das Brett - fuer den Fang um die Naht. */
    Brettprobe gestoert() {
        this.gestoert = true;
        return this;
    }

    /** Legt ein Team an, das schon da ist - von einem anderen Plugin oder einem Absturz. */
    Brettprobe mitTeam(String name, String... eintraege) {
        Eintrag team = new Eintrag(name);
        team.namen.addAll(List.of(eintraege));
        teams.put(name, team);
        return this;
    }

    /** Was mit den Teams geschah, in der Reihenfolge. */
    List<String> mitschrift() {
        return List.copyOf(mitschrift);
    }

    /** Die Namen der Teams, die jetzt stehen. */
    List<String> teamnamen() {
        return List.copyOf(teams.keySet());
    }

    /** Wer in diesem Team steht - leer, wenn es das Team nicht gibt. */
    List<String> eintraege(String team) {
        Eintrag gefunden = teams.get(team);
        return gefunden == null ? List.of() : List.copyOf(gefunden.namen);
    }

    /** Das Praefix dieses Teams als Bild - {@code null}, wenn es das Team nicht gibt. */
    String praefix(String team) {
        Eintrag gefunden = teams.get(team);
        return gefunden == null ? null : Sprachprobe.bild(gefunden.prefix);
    }

    /** Die Farbe dieses Teams - {@code null} ohne Farbe oder ohne Team. */
    NamedTextColor farbe(String team) {
        Eintrag gefunden = teams.get(team);
        return gefunden == null ? null : gefunden.farbe;
    }

    /** Das Scoreboard, wie die Anzeige es sieht - einmal gebaut. */
    Scoreboard brett() {
        if (stellvertreter != null) {
            return stellvertreter;
        }
        stellvertreter = (Scoreboard) Proxy.newProxyInstance(
                Brettprobe.class.getClassLoader(), new Class<?>[] {Scoreboard.class},
                (eigen, methode, werte) -> switch (gestoert
                        && methode.getName().startsWith("get") ? "gestoert"
                        : methode.getName()) {
                    case "gestoert" -> throw new IllegalStateException("Brett gestoert");
                    case "getTeams" -> {
                        Set<Team> alle = new LinkedHashSet<>();
                        teams.values().forEach(team -> alle.add(team(team)));
                        yield alle;
                    }
                    case "getTeam" -> {
                        Eintrag team = teams.get((String) werte[0]);
                        yield team == null ? null : team(team);
                    }
                    case "getEntryTeam" -> {
                        Team gefunden = null;
                        for (Eintrag team : teams.values()) {
                            if (team.namen.contains((String) werte[0])) {
                                gefunden = team(team);
                            }
                        }
                        yield gefunden;
                    }
                    case "registerNewTeam" -> {
                        String name = (String) werte[0];
                        mitschrift.add("neu " + name);
                        if (teams.containsKey(name)) {
                            throw new IllegalArgumentException("Team " + name
                                    + " gibt es schon - wie in Bukkit");
                        }
                        Eintrag team = new Eintrag(name);
                        teams.put(name, team);
                        yield team(team);
                    }
                    case "toString" -> "Brettprobe";
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException("Brettprobe"
                            + " beantwortet Scoreboard." + methode.getName() + " nicht.");
                });
        return stellvertreter;
    }

    private Team team(Eintrag team) {
        if (team.stellvertreter != null) {
            return team.stellvertreter;
        }
        team.stellvertreter = (Team) Proxy.newProxyInstance(
                Brettprobe.class.getClassLoader(), new Class<?>[] {Team.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getName" -> team.name;
                    case "prefix" -> {
                        if (werte == null) {
                            yield team.prefix;
                        }
                        Component neu = (Component) werte[0];
                        mitschrift.add("praefix " + team.name + " <- "
                                + Sprachprobe.bild(neu));
                        team.prefix = neu;
                        yield null;
                    }
                    case "color" -> {
                        if (werte == null) {
                            yield team.farbe;
                        }
                        NamedTextColor neu = (NamedTextColor) werte[0];
                        mitschrift.add("farbe " + team.name + " <- " + neu);
                        team.farbe = neu;
                        yield null;
                    }
                    case "hasEntry" -> team.namen.contains((String) werte[0]);
                    case "addEntry" -> {
                        String name = (String) werte[0];
                        mitschrift.add("eintrag " + team.name + " <- " + name);
                        teams.values().forEach(anderes -> anderes.namen.remove(name));
                        team.namen.add(name);
                        yield null;
                    }
                    case "unregister" -> {
                        mitschrift.add("weg " + team.name);
                        if (teams.remove(team.name) == null) {
                            throw new IllegalStateException("Team " + team.name
                                    + " ist schon aufgeloest - wie in Bukkit");
                        }
                        yield null;
                    }
                    case "toString" -> "Team " + team.name;
                    case "hashCode" -> team.name.hashCode();
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException("Brettprobe"
                            + " beantwortet Team." + methode.getName() + " nicht.");
                });
        return team.stellvertreter;
    }
}
