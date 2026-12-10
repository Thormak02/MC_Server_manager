package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Teamwerte;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F20 [09.12.2026, Gutachten 10]: Der Start-Hinweis fuer fehlende Rollenrechte nennt
 * nur den Weg, den es gibt - die config.yml. Der Teambefehl vergibt und entzieht Rollen,
 * er aendert keine Rechte einer Rolle; ein Satz, der ihn als Weg nennt, sagt etwas zu, das
 * nicht gebaut ist.
 */
@DisplayName("Bahn F20: Rollen-Hinweis nennt keinen Befehl als Weg")
class BahnF20Test {

    /** Die Vorgabe als Datei-Text; bei {@code ohneRecht} fehlt dem Moderator dieses Recht. */
    private static String rollenText(String ohneRecht) {
        StringBuilder s = new StringBuilder("team:\n  rollen:\n");
        for (Teamwerte.Rolle r : Teamwerte.VORGABE_ROLLEN) {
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
        vorgabe.loadFromString(rollenText(""));
        YamlConfiguration d = new YamlConfiguration();
        d.loadFromString(text);
        d.setDefaults(vorgabe);
        return d;
    }

    @Test
    @DisplayName("F20-1 Moderator ohne auftrag.schlichten: Liste zum Kopieren woertlich, kein Befehl im Text")
    void moderatorOhneSchlichten() throws Exception {
        List<String> zeilen = Vorgabeabgleich.fehlendeRollenrechte(
                datei(rollenText("auftrag.schlichten")));
        assertEquals(List.of("team.rollen.moderator: fehlt auftrag.schlichten (Vorgabe hat sie)"
                + " - in der config nachtragen, unter rechte:\n"
                + "        - auftrag.schlichten"), zeilen);
        assertFalse(zeilen.get(0).contains("/team"), zeilen.get(0));
    }

    @Test
    @DisplayName("F20-2 jede Vorgabe-Rolle ohne Rechte: je eine Zeile, keine nennt /team")
    void keineRolleNenntDenBefehl() throws Exception {
        StringBuilder text = new StringBuilder("team:\n  rollen:\n");
        for (Teamwerte.Rolle r : Teamwerte.VORGABE_ROLLEN) {
            text.append("    ").append(r.schluessel()).append(": {}\n");
        }
        List<String> zeilen = Vorgabeabgleich.fehlendeRollenrechte(datei(text.toString()));
        assertEquals(Teamwerte.VORGABE_ROLLEN.size(), zeilen.size(), zeilen.toString());
        for (int i = 0; i < zeilen.size(); i++) {
            String z = zeilen.get(i);
            assertTrue(z.startsWith("team.rollen." + Teamwerte.VORGABE_ROLLEN.get(i).schluessel()
                    + ": fehlt "), z);
            assertTrue(z.contains(" - in der config nachtragen, unter rechte:\n"), z);
            assertFalse(z.contains("/team"), z);
        }
    }
}
