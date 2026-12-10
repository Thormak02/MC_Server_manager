package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Teamwerte;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F18 [09.12.2026]: Start-Hinweis fuer Rechte, die eine eigene Teamrolle der
 * config.yml gegenueber {@link Teamwerte#VORGABE_ROLLEN} nicht hat. Nur Protokoll -
 * nichts wird geschrieben.
 */
@DisplayName("Bahn F18: fehlende Rechte eigener Teamrollen")
class BahnF18Test {

    /** Die Vorgabe als Datei-Text, aus VORGABE_ROLLEN gebaut (wie die Jar-Vorgabe). */
    private static String rollenText(List<Teamwerte.Rolle> rollen, String ohneRolle,
            String ohneRecht) {
        StringBuilder s = new StringBuilder("team:\n  rollen:\n");
        for (Teamwerte.Rolle r : rollen) {
            if (r.schluessel().equals(ohneRolle)) {
                continue;
            }
            s.append("    ").append(r.schluessel()).append(":\n      rechte:\n");
            for (String recht : r.rechte()) {
                if (r.schluessel().equals("moderator") && recht.equals(ohneRecht)) {
                    continue;
                }
                s.append("        - ").append(recht).append('\n');
            }
        }
        return s.toString();
    }

    /** Die Datei mit der Vorgabe dahinter - so, wie das Plugin sie frisch laedt. */
    private static YamlConfiguration datei(String text) throws Exception {
        YamlConfiguration vorgabe = new YamlConfiguration();
        vorgabe.loadFromString(rollenText(Teamwerte.VORGABE_ROLLEN, "", ""));
        YamlConfiguration d = new YamlConfiguration();
        d.loadFromString(text);
        d.setDefaults(vorgabe);
        return d;
    }

    @Test
    @DisplayName("F18-1 ohne team: keine Zeile")
    void ohneTeam() throws Exception {
        assertEquals(List.of(), Vorgabeabgleich.fehlendeRollenrechte(datei("spur:\n  an: true\n")));
    }

    @Test
    @DisplayName("F18-2 Moderator ohne auftrag.schlichten: genau eine Zeile mit genau diesem Recht")
    void moderatorOhneSchlichten() throws Exception {
        List<String> zeilen = Vorgabeabgleich.fehlendeRollenrechte(datei(rollenText(
                Teamwerte.VORGABE_ROLLEN, "", "auftrag.schlichten")));
        assertEquals(List.of("team.rollen.moderator: fehlt auftrag.schlichten (Vorgabe hat sie)"
                + " - in der config nachtragen, unter rechte:\n"
                + "        - auftrag.schlichten"), zeilen);
    }

    @Test
    @DisplayName("F18-3 vollstaendige Liste: keine Zeile")
    void vollstaendig() throws Exception {
        assertEquals(List.of(), Vorgabeabgleich.fehlendeRollenrechte(datei(rollenText(
                Teamwerte.VORGABE_ROLLEN, "", ""))));
    }

    @Test
    @DisplayName("F18-4 Rolle nur in der config (eigene, ohne Rechte): keine Zeile")
    void eigeneRolle() throws Exception {
        String text = rollenText(Teamwerte.VORGABE_ROLLEN, "", "")
                + "    waechter:\n      rechte:\n        - tpa\n";
        assertEquals(List.of(), Vorgabeabgleich.fehlendeRollenrechte(datei(text)));
    }

    @Test
    @DisplayName("F18-5 Vorgabe-Rolle fehlt in der config: keine Zeile")
    void vorgabeRolleFehlt() throws Exception {
        // Der Moderator ist gestrichen - und ihm fehlte sonst auftrag.schlichten.
        assertEquals(List.of(), Vorgabeabgleich.fehlendeRollenrechte(datei(rollenText(
                Teamwerte.VORGABE_ROLLEN, "moderator", "auftrag.schlichten"))));
    }

    @Test
    @DisplayName("F18-6 nichts wird in die Datei geschrieben (Text vorher = nachher)")
    void schreibtNichts() throws Exception {
        List<String> texte = List.of(
                "spur:\n  an: true\n",
                "team:\n  hinweis: 1\n",
                "team:\n  rollen:\n    moderator: {}\n",
                rollenText(Teamwerte.VORGABE_ROLLEN, "", "auftrag.schlichten"));
        List<String> falsch = new ArrayList<>();
        for (String text : texte) {
            YamlConfiguration d = datei(text);
            String vorher = d.saveToString();
            Vorgabeabgleich.fehlendeRollenrechte(d);
            if (!vorher.equals(d.saveToString())) {
                falsch.add(text);
            }
        }
        assertEquals(List.of(), falsch);
        // Ohne eigene Liste unter team: gilt nichts als verglichen.
        assertEquals(List.of(), Vorgabeabgleich.fehlendeRollenrechte(datei("team:\n  hinweis: 1\n")));
    }

    @Test
    @DisplayName("F18-7 Moderator ohne Rechte-Zeile: alle Rechte der Vorgabe als Listenzeilen")
    void moderatorOhneRechteZeile() throws Exception {
        List<String> zeilen = Vorgabeabgleich.fehlendeRollenrechte(
                datei("team:\n  rollen:\n    moderator: {}\n"));
        assertEquals(1, zeilen.size(), zeilen.toString());
        List<String> erwartet = Teamwerte.VORGABE_ROLLEN.get(1).rechte();
        assertEquals("moderator", Teamwerte.VORGABE_ROLLEN.get(1).schluessel());
        String z = zeilen.get(0);
        assertTrue(z.startsWith("team.rollen.moderator: fehlt " + String.join(", ", erwartet)
                + " (Vorgabe hat sie)"), z);
        assertEquals(erwartet.size(), z.split("\n        - ", -1).length - 1, z);
    }

    @Test
    @DisplayName("F18-8 Tafel: Aufruf neben Vorgabeabgleich.zeile, Stufe warning")
    void aufrufNebenDemAbgleich() throws Exception {
        String text = Files.readString(
                Path.of("src/main/java/de/freimarken/paper/FreimarkenPlugin.java"),
                StandardCharsets.UTF_8);
        int anfang = text.indexOf("private java.util.Optional<String> vorgabeluecken()");
        assertTrue(anfang >= 0, "vorgabeluecken fehlt");
        String rumpf = text.substring(anfang, text.indexOf("\n    }\n", anfang));
        assertTrue(rumpf.contains("Vorgabeabgleich.zeile(frisch)"), rumpf);
        assertTrue(rumpf.contains(
                "Vorgabeabgleich.fehlendeRollenrechte(frisch).forEach(getLogger()::warning)"),
                rumpf);
        assertEquals(1, text.split("Vorgabeabgleich\\.fehlendeRollenrechte\\(", -1).length - 1);
        assertTrue(text.contains("vorgabeluecken().ifPresent(getLogger()::info)"),
                "Startaufruf fehlt");
    }
}
