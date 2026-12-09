package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Werkzeugwerte;
import java.nio.file.Path;
import java.util.List;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Reste aus Runde 1 [08.12.2026, Bahn F3]. */
@DisplayName("Bahn F3: Steuersperre-Rest, Reise zum Start, Stumm im Menueweg, Rutenpause")
class BahnF3Test {

    private static Werkzeugwerte.Rute rute(String pause) throws InvalidConfigurationException {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString("spezialwerkzeuge:\n  an: true\n  wuenschelrute:\n    pause: " + pause
                + "\n");
        return Werkzeugliste.ausKonfiguration(c).werte().rute();
    }

    @Test
    @DisplayName("rute.pause: 0 ist eine Klage und gilt nicht, 1 gilt")
    void rutenpause() throws InvalidConfigurationException {
        assertEquals(1_000L, rute("1").pauseMs());
        assertEquals(Werkzeugwerte.Rute.VORGABE.pauseMs(), rute("0").pauseMs());
        assertThrows(IllegalArgumentException.class, () -> new Werkzeugwerte.Rute(32, 1_000,
                999L, List.of("diamond_ore")));
        assertEquals(1_000L, new Werkzeugwerte.Rute(32, 1_000, 1_000L,
                List.of("diamond_ore")).pauseMs());
    }

    @Test
    @DisplayName("Bundshop: nur der KAUF fragt die Sperre, vor dem Handel und im Fang")
    void bundshop() {
        String s = quelle("Shophandel.java");
        int riegel = s.indexOf("steuersperre.bundkaufGesperrt(kunde)");
        assertTrue(riegel > 0);
        String davor = s.substring(s.lastIndexOf("if (", riegel), riegel);
        assertTrue(davor.contains("shop.demBund() && art == Handelsart.KUNDE_KAUFT"), davor);
        assertTrue(davor.contains("!Bundankauf.istAnkaufstand(shop, art)"), davor);
        int handel = s.indexOf("return pruefeUndHandle(kunde, shop, art, ganzerStapel);");
        assertTrue(riegel < handel && s.lastIndexOf("try {", riegel) > s.lastIndexOf("}",
                s.lastIndexOf("try {", riegel)) - 1);
    }

    @Test
    @DisplayName("Mieten, Verlaengern und die Miete im Lauf fragen die Sperre [F4], Startgeld nicht")
    void mieteNurBeimMieten() {
        assertEquals(2, Quellen.zaehle(quelle("Mietbuch.java"),
                "steuersperre.bundkaufGesperrt(wer)"), "mieten und verlaengern");
        assertTrue(quelle("Mietlauf.java").contains(
                "steuersperre.bundkaufGesperrt(vertrag.mieter())"));
        assertFalse(quelle("Rennleitung.java").contains("bundkaufGesperrt"),
                "Startgeld bleibt frei");
    }

    @Test
    @DisplayName("Heimat fragt schon beim Angebot")
    void heimatBeimAngebot() {
        String s = quelle("HeimatBefehle.java");
        int biete = s.indexOf("void biete(Object empfaenger");
        int angebot = s.indexOf("angebote.put(", biete);
        int riegel = s.indexOf("buch.bundkaufGesperrt(", biete);
        assertTrue(biete > 0 && riegel > biete && riegel < angebot);
    }

    @Test
    @DisplayName("Weltwechsel an den Start ueber die Reise, frei")
    void reiseZumStart() {
        String r = quelle("Rennleitung.java");
        int start = r.indexOf("List<Component> anDenStart(");
        int ende = r.indexOf("List<Component> zumStart(", start);
        String rumpf = r.substring(start, ende);
        assertTrue(rumpf.contains("weltwechsel.fuehre(wer, werft.startplatz(welt, strecke),"));
        String p = quelle("FreimarkenPlugin.java");
        assertTrue(p.contains("rennleitung.gibWeltwechsel("));
        assertTrue(p.contains("reise.fuehre(wer, ort, name, null, Reise.FREI);"));
    }

    @Test
    @DisplayName("Stumm: Aushang und Gravur fragen an der Tat, das Plugin gibt die Strafwache")
    void stummImMenueweg() {
        String w = quelle("WerbungBefehle.java");
        int aushang = w.indexOf("List<Component> aushang(UUID id, int wochen, String roh,");
        assertTrue(w.indexOf("stumm.apply(id)", aushang) > aushang
                && w.indexOf("stumm.apply(id)", aushang) < w.indexOf("buch.haengeAus(",
                aushang));
        String s = quelle("SchmiedBefehle.java");
        for (String methode : List.of("List<Component> bieteGravur(", "List<Component> graviere(")) {
            int m = s.indexOf(methode);
            int naechste = s.indexOf("\n    }\n", m);
            assertTrue(s.substring(m, naechste).contains("stumm.apply(spieler.getUniqueId())"),
                    methode);
        }
        String p = quelle("FreimarkenPlugin.java");
        assertTrue(p.contains("werbungBefehle.gibStummfrage("));
        assertTrue(p.contains("schmiedBefehle.gibStummfrage("));
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }
}
