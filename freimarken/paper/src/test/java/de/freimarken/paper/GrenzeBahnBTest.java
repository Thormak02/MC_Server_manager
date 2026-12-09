package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Quelltext-Tafeln der Bahn B [08.12.2026, D1 Hausmiete]. */
class GrenzeBahnBTest {

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }

    @Test
    @DisplayName("31le - Die Hausmiete wird gebaut, laeuft im Bankfach-Takt und liest beim Neuladen")
    void verdrahtung() {
        String plugin = quelle("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(plugin, "richteHausmieteEin();"), "einmal gerufen");
        assertEquals(1, Quellen.zaehle(plugin, "bankfachBefehle.gibMitlaeufer(this::hausTakt);"),
                "der Wochenlauf faehrt im Bankfach-Takt mit - sonst bucht nie jemand");
        int neu = plugin.indexOf("private List<String> uebernimmBahnB(");
        int ende = plugin.indexOf("private void beendeBahnB(", neu);
        assertTrue(neu > 0 && ende > neu);
        assertTrue(plugin.substring(neu, ende).contains("Hausliste.ausKonfiguration(datei)"),
                "das Neuladen liest die Spielwerte");
        assertTrue(plugin.contains("hausbuch.gibSteuersperre(steuerweiche);"));
    }

    @Test
    @DisplayName("31lf - Der Bankfach-Takt ruft den Mitlaeufer in eigenem Fang")
    void mitlaeufer() {
        String befehle = quelle("BankfachBefehle.java");
        int takt = befehle.indexOf("void takt(");
        int lauf = befehle.indexOf("mitlaeufer.run();", takt);
        assertTrue(takt > 0 && lauf > takt);
        assertTrue(befehle.lastIndexOf("try {", lauf) > befehle.lastIndexOf("}", lauf - 30),
                "eigener try um den Mitlaeufer");
    }
}
