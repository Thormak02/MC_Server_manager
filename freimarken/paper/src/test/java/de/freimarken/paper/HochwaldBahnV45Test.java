package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Hochwaldbuch;
import de.freimarken.kern.Hochwaldwerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherSicherungen;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Tat;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Hochwald-Sicherung in der Schutzwache und in der config.yml [13.12.2026, V45]. */
@DisplayName("Die Hochwald-Sicherung (V45)")
class HochwaldBahnV45Test {

    private static final String HOCHWALD = "freimarken:hochwald";
    private static final String KORNMARK = "freimarken:kornmark";
    private static final UUID ANNA = Spielerprobe.kennungAus(1);
    private static final UUID BERT = Spielerprobe.kennungAus(2);

    private Hochwaldbuch buch;
    private Spielerprobe anna;
    private Spielerprobe bert;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
        Serverprobe.nenne(ANNA, "Anna");
        Serverprobe.nenne(BERT, "Bert");
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        SpeicherKasse kasse = new SpeicherKasse(100_000L);
        kasse.eroeffne(ANNA);
        buch = new Hochwaldbuch(new SpeicherSicherungen(), kasse, new Speicherzug(),
                () -> new Hochwaldwerte(true, 5_000L, 3, 16, 0), 16);
        buch.lade();
        anna = new Spielerprobe("Anna", ANNA);
        bert = new Spielerprobe("Bert", BERT);
    }

    @Test
    @DisplayName("45v-10: Freibau ohne Sicherung, im gesicherten Feld nur der Eigentuemer, andere Welt unberuehrt")
    void wacheUrteilt() {
        Hochwaldwache wache = new Hochwaldwache(buch, HOCHWALD,
                Sprachprobe.spracheAusDemJar());
        assertEquals(Schutzwache.Ortsregel.Urteil.NICHT_ZUSTAENDIG,
                wache.pruefe(bert.spieler(), Tat.BAUEN, ort(HOCHWALD, 5, 5)));
        assertTrue(buch.sichern(HOCHWALD, ANNA, 5, 5, 1_000, 1_000).erteilt());
        assertEquals(Schutzwache.Ortsregel.Urteil.VERBOTEN,
                wache.pruefe(bert.spieler(), Tat.BAUEN, ort(HOCHWALD, 15, 0)));
        assertEquals(Schutzwache.Ortsregel.Urteil.VERBOTEN,
                wache.pruefe(bert.spieler(), Tat.BEHAELTER, ort(HOCHWALD, 0, 15)));
        assertEquals(Schutzwache.Ortsregel.Urteil.ERLAUBT,
                wache.pruefe(anna.spieler(), Tat.BAUEN, ort(HOCHWALD, 15, 15)));
        // Das Nachbarfeld bleibt Freibau, und dieselbe Stelle in einer anderen Welt auch.
        assertEquals(Schutzwache.Ortsregel.Urteil.NICHT_ZUSTAENDIG,
                wache.pruefe(bert.spieler(), Tat.BAUEN, ort(HOCHWALD, 16, 0)));
        assertEquals(Schutzwache.Ortsregel.Urteil.NICHT_ZUSTAENDIG,
                wache.pruefe(bert.spieler(), Tat.BAUEN, ort(KORNMARK, 5, 5)));
        assertTrue(wache.zustaendig(ort(HOCHWALD, 900, 900)));
        assertTrue(!wache.zustaendig(ort(KORNMARK, 5, 5)));
    }

    @Test
    @DisplayName("45v-11: ohne geladenes Buch ist der ganze Hochwald zu - die sichere Richtung")
    void ohneBuchVerboten() {
        Hochwaldwache wache = new Hochwaldwache(null, HOCHWALD,
                Sprachprobe.spracheAusDemJar());
        assertEquals(Schutzwache.Ortsregel.Urteil.VERBOTEN,
                wache.pruefe(bert.spieler(), Tat.BAUEN, ort(HOCHWALD, 5, 5)));
        assertEquals(Schutzwache.Ortsregel.Urteil.NICHT_ZUSTAENDIG,
                wache.pruefe(bert.spieler(), Tat.BAUEN, ort(KORNMARK, 5, 5)));
    }

    @Test
    @DisplayName("45v-12: die ausgelieferte config.yml traegt genau die Programmvorgabe, ohne Klage")
    void configGleichVorgabe() throws Exception {
        YamlConfiguration datei;
        try (var ein = HochwaldBahnV45Test.class.getClassLoader()
                .getResourceAsStream("config.yml")) {
            datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(ein, StandardCharsets.UTF_8));
        }
        Hochwaldliste.Ergebnis e = Hochwaldliste.ausKonfiguration(datei);
        assertEquals(List.of(), e.klagen());
        assertEquals(Hochwaldwerte.VORGABE, e.werte());
        assertEquals("hochwald", e.welt());
    }

    @Test
    @DisplayName("45v-13: Neuladen nennt jede Aenderung; Feldgroesse und Welt erst nach dem Neustart")
    void neuladen() {
        YamlConfiguration d = new YamlConfiguration();
        d.set("hochwald.sicherung.welt", "wald");
        d.set("hochwald.sicherung.preis", 6_000);
        d.set("hochwald.sicherung.feldgroesse", 64);
        d.set("hochwald.sicherung.hoechstzahl", "viele");
        Hochwaldliste.Ergebnis e = Hochwaldliste.ausKonfiguration(d);
        assertEquals(1, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).startsWith("hochwald.sicherung.hoechstzahl ist"),
                e.klagen().get(0));
        List<String> zeilen = Hochwaldliste.neuladezeilen(Hochwaldwerte.VORGABE, "hochwald", e);
        assertEquals(List.of("hochwald.sicherung.preis: 5000 -> 6000",
                "hochwald.sicherung.feldgroesse: 32 -> 64 - gilt erst nach einem Neustart",
                "hochwald.sicherung.welt: hochwald -> wald - gilt erst nach einem Neustart"),
                zeilen);
        assertEquals(32, Hochwaldliste.mitStartfeld(e.werte(), 32).feldgroesse());
        assertEquals(6_000L, Hochwaldliste.mitStartfeld(e.werte(), 32).preis());
    }

    @Test
    @DisplayName("45v-14: die Regel ist ANGESCHLOSSEN - eine echte Schutzwache fragt sie, und das Plugin haengt sie in die Kette")
    void angeschlossen() {
        de.freimarken.kern.Besitzbuch besitz = new de.freimarken.kern.Besitzbuch(
                de.freimarken.kern.Stadtgrenze.alt(), new de.freimarken.kern.SpeicherLager(),
                new SpeicherKasse(0L),
                new de.freimarken.kern.Wirtschaftsstand(de.freimarken.kern.Wirtschaftswerte.VORGABE),
                new Speicherzug());
        Schutzwache schutz = new Schutzwache(besitz, "freimarken:markstadt",
                Sprachprobe.spracheAusDemJar(),
                Schutzwache.Ortsregel.nacheinander(new Hochwaldwache(buch, HOCHWALD,
                        Sprachprobe.spracheAusDemJar())),
                Schutzwache.KEIN_HANDEL);
        assertTrue(schutz.darfHandeln(bert.spieler(), Tat.BAUEN, ort(HOCHWALD, 5, 5)),
                "Freibau ohne Sicherung");
        assertTrue(buch.sichern(HOCHWALD, ANNA, 5, 5, 1_000, 1_000).erteilt());
        assertTrue(!schutz.darfHandeln(bert.spieler(), Tat.BAUEN, ort(HOCHWALD, 5, 5)),
                "fremdes gesichertes Feld");
        assertTrue(!schutz.darfHandeln(bert.spieler(), Tat.BEHAELTER, ort(HOCHWALD, 1, 1)),
                "fremde Kiste im gesicherten Feld");
        assertTrue(schutz.darfHandeln(anna.spieler(), Tat.BAUEN, ort(HOCHWALD, 5, 5)),
                "Eigentuemer");
        assertTrue(schutz.darfHandeln(bert.spieler(), Tat.BAUEN, ort(HOCHWALD, 16, 5)),
                "Nachbarfeld bleibt Freibau");
        // Und im Plugin steht sie IN der Kette der Schutzwache.
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        int von = plugin.indexOf("schutzwache = new Schutzwache(");
        int bis = plugin.indexOf("registerEvents(schutzwache, this)", von);
        assertTrue(von > 0 && bis > von, "Aufbau der Schutzwache nicht gefunden");
        assertTrue(plugin.substring(von, bis)
                        .contains("Schutzwache.Ortsregel.spaet(() -> hochwaldwache)"),
                "die Hochwaldwache haengt nicht in der Kette der Schutzwache");
    }

    @Test
    @DisplayName("45v-15: die Kaufsperre ueber fremdem Bau ist ANGESCHLOSSEN - ueber das Blockbuch, mit dessen Frist")
    void fremdbauAngeschlossen() {
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        int von = plugin.indexOf("private void richteHochwaldEin()");
        int bis = plugin.indexOf("hochwaldwache = new Hochwaldwache(hochwaldbuch", von);
        assertTrue(von > 0 && bis > von, "richteHochwaldEin nicht gefunden");
        String aufbau = plugin.substring(von, bis);
        int sperre = aufbau.indexOf("hochwaldbuch.gibFremdbau(de.freimarken.kern.Fremdbau.ausBlockbuch(");
        assertTrue(sperre > 0, "die Kaufsperre ueber fremdem Bau ist nicht angeschlossen");
        assertTrue(aufbau.indexOf("blockbuchwerte.fristTage()", sperre) > 0,
                "die Frist kommt nicht aus dem Blockbuch");
        assertTrue(sperre < aufbau.indexOf("hochwaldbuch.lade()"),
                "die Sperre muss vor dem ersten Kauf stehen");
    }

    private static Location ort(String welt, int x, int z) {
        return new Location(Serverprobe.welt(welt), x, 64, z);
    }
}
