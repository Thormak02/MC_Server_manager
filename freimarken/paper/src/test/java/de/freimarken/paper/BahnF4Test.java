package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Mietvertrag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Reste [08.12.2026, Bahn F4]: Steuerschuld sperrt laufende Mieten, stumpfes Werkzeug. */
@DisplayName("Bahn F4: Mieten bei Steuerschuld, Satz bei stumpfem Werkzeug")
class BahnF4Test {

    private static final Mietvertrag HALLE = new Mietvertrag("halle-1",
            UUID.fromString("00000000-0000-0000-0000-00000000000a"), LocalDate.of(2026, 12, 8),
            LocalDate.of(2026, 12, 8).plusDays(29), 500L, 5_000L);

    private static String quelle(String name) {
        for (java.nio.file.Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(Sprachprobe.nurText(z)).append('|'));
        return s.toString();
    }

    @Test
    @DisplayName("Ladenmiete im Lauf mit Steuerschuld: Ausfallzeile UND der Grund, in dieser Reihenfolge")
    void laufZeilenMitGrund() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        String bild = text(Miettext.laufZeilen(sprache, new Mietlauf.Posten(
                Mietlauf.Ausgang.STEUERSCHULD, HALLE, 500L, 2, 1, 0L, 0)));
        int ausfall = bild.indexOf("Das war Ausfall 2 von 3");
        int grund = bild.indexOf("laufen deine Mieten nicht weiter");
        assertTrue(ausfall >= 0 && grund > ausfall, bild);
        assertTrue(bild.contains("Aufgelaufene Mietschuld nachzahlen geht weiter"), bild);
        String gewarnt = text(Miettext.laufZeilen(sprache, new Mietlauf.Posten(
                Mietlauf.Ausgang.GEWARNT, HALLE, 500L, 2, 1, 0L, 0)));
        assertTrue(!gewarnt.contains("Grundsteuerschuld"), "ohne Steuer kein Steuersatz");
    }

    @Test
    @DisplayName("Laden verlaengern mit Steuerschuld: der Mietsatz, kein Wurf")
    void verlaengernMitSteuerschuld() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        List<Component> zeilen = Miettext.verlaengernZeilen(sprache,
                new Mietbuch.Verlaengerung(Mietbuch.Bescheid.STEUERSCHULD, null, 0L), 30);
        assertEquals(text(Steuerwache.mieteZeilen(sprache)), text(zeilen));
        assertTrue(text(zeilen).contains("Grundsteuerschuld"), text(zeilen));
    }

    @Test
    @DisplayName("Stumpfes Werkzeug: die Balkenzeile sagt es und nennt den Werkzeugschmied")
    void stumpfZeile() {
        String bild = Sprachprobe.nurText(Werkzeughand.stumpfZeile(
                Sprachprobe.spracheAusDemJar()));
        assertEquals("Dieses Werkzeug ist stumpf und tut nichts mehr. Der Werkzeugschmied"
                + " repariert es.", bild);
    }

    @Test
    @DisplayName("Bankfach-Takt: Steuergrund aus dem Posten, Satz nur dann, keine zweite Frage")
    void bankfachTakt() {
        String s = quelle("BankfachBefehle.java");
        int fall = s.indexOf("case GESPERRT -> {");
        int ende = s.indexOf("case GERAEUMT ->", fall);
        String rumpf = s.substring(fall, ende);
        assertTrue(rumpf.contains("Bankfachbuch.GRUND_STEUERSCHULD.equals(p.grund())"), rumpf);
        assertTrue(rumpf.contains("sende(da, Steuerwache.mieteZeilen(sprache));"), rumpf);
        assertTrue(!rumpf.contains("Gesperrt("), "die Sperre wird nicht noch einmal gefragt");
    }
}
