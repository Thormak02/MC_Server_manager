package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufswerte;
import de.freimarken.kern.Fertigkeitsart;
import de.freimarken.kern.Fertigkeitsbuch;
import de.freimarken.kern.Fertigkeitswerte;
import de.freimarken.kern.Lohntafel;
import de.freimarken.kern.SpeicherFertigkeiten;
import de.freimarken.kern.Taetigkeit;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntUnaryOperator;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reiche Beute [13.12.2026, P44 Nacharbeit]: die Jaeger-Fertigkeit - genau ein Wurf am
 * Toeten-Hoerer, +1 auf einen Stapel der Liste, nie neben einer aktiven Sauberen Beute.
 */
@DisplayName("Reiche Beute (P44 Nacharbeit)")
class ReicheBeuteP44Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000004401");

    private static YamlConfiguration jar() throws Exception {
        try (var strom = ReicheBeuteP44Test.class.getResourceAsStream("/config.yml")) {
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
    }

    private static Lohntafel loehne(YamlConfiguration d) {
        var verzeichnis = Berufsliste.listeAus(d.getConfigurationSection(
                Berufswerte.PFAD_LISTE)).verzeichnis();
        return Wirtschaftsliste.ausKonfiguration(d, verzeichnis).werte().verdienst().loehne();
    }

    /** Jaeger mit Reicher Beute ab Stufe 0 (50 %), Bergmann mit doppeltem Ertrag (50 %). */
    private static Fertigkeitswerte werte() {
        return new Fertigkeitswerte(true, Map.of(Taetigkeit.TOETEN, 5, Taetigkeit.ABBAUEN, 1),
                100, 50, 100, Map.of(
                        "jaeger", List.of(new Fertigkeitswerte.Faehigkeit(
                                Fertigkeitsart.REICHE_BEUTE, true, 0, 500, 0, 500,
                                List.of("zombie"), List.of("rotten_flesh"))),
                        "bergmann", List.of(new Fertigkeitswerte.Faehigkeit(
                                Fertigkeitsart.DOPPELTER_ERTRAG, true, 0, 500, 0, 500,
                                List.of("coal_ore")))));
    }

    private static Fertigkeitswache wache(Lohntafel loehne, IntUnaryOperator zufall) {
        return wache(loehne, zufall, new SpeicherFertigkeiten());
    }

    private static Fertigkeitswache wache(Lohntafel loehne, IntUnaryOperator zufall,
                                          SpeicherFertigkeiten ablage) {
        Fertigkeitswerte w = werte();
        return new Fertigkeitswache(new Fertigkeitsbuch(ablage, () -> w,
                () -> 0L), () -> w, () -> loehne, beruf -> beruf, zufall, () -> 7L, p -> false,
                id -> Audience.empty(), Sprachprobe.spracheAusDemJar(),
                Logger.getLogger("ReicheBeuteP44Test"));
    }

    @Test
    @DisplayName("44p-n1 Genau ein Wurf je Kill: die Zaehlstelle wuerfelt fuer TOETEN nie, der"
            + " Toeten-Hoerer genau einmal; der doppelte Ertrag wuerfelt weiter an der"
            + " Zaehlstelle")
    void genauEinWurf() throws Exception {
        Lohntafel loehne = loehne(jar());
        int[] wuerfe = {0};
        int[] ergebnis = {0};
        Fertigkeitswache w = wache(loehne, n -> {
            wuerfe[0]++;
            return ergebnis[0];
        });
        Set<String> jaeger = Set.of("jaeger");
        w.erfahre(ANNA, jaeger, Taetigkeit.TOETEN, "zombie");
        assertEquals(0, wuerfe[0], "die Zaehlstelle hat fuer TOETEN gewuerfelt");
        assertFalse(w.nimmDoppelt(ANNA));
        assertEquals(List.of("rotten_flesh"), w.wurfBeute(ANNA, jaeger, "zombie"));
        assertEquals(1, wuerfe[0]);
        ergebnis[0] = 999;
        assertEquals(List.of(), w.wurfBeute(ANNA, jaeger, "zombie"), "Fehlwurf gibt nichts");
        assertEquals(2, wuerfe[0]);
        // Ohne Lohnsatz fuer diesen Beruf kein Wurf (eine Kuh zahlt dem Jaeger nichts).
        assertEquals(List.of(), w.wurfBeute(ANNA, jaeger, "cow"));
        assertEquals(2, wuerfe[0]);
        // Gegenprobe: der doppelte Ertrag wuerfelt weiter an der Zaehlstelle.
        ergebnis[0] = 0;
        w.erfahre(ANNA, Set.of("bergmann"), Taetigkeit.ABBAUEN, "coal_ore");
        assertEquals(3, wuerfe[0]);
        assertTrue(w.nimmDoppelt(ANNA));
        // Der Name in /fertigkeiten und im Meisterbuch.
        assertEquals("Reiche Beute", w.artwort(Fertigkeitsart.REICHE_BEUTE));
    }

    @Test
    @DisplayName("44p-n2 Zweigwahl: volle Stunde, kein Lohn (Spawner/Zucht/Haustier) und fremder"
            + " Grund geben nichts; aktive Saubere Beute schliesst die Reiche Beute aus")
    void zweigwahl() {
        assertEquals(Faehigkeitshand.Beutezweig.REICHE_BEUTE,
                Faehigkeitshand.beutezweig(false, () -> true, () -> true, false));
        assertEquals(Faehigkeitshand.Beutezweig.KEINER,
                Faehigkeitshand.beutezweig(true, () -> true, () -> true, false));
        assertEquals(Faehigkeitshand.Beutezweig.KEINER,
                Faehigkeitshand.beutezweig(false, () -> false, () -> true, false));
        assertEquals(Faehigkeitshand.Beutezweig.KEINER,
                Faehigkeitshand.beutezweig(false, () -> true, () -> false, false));
        assertEquals(Faehigkeitshand.Beutezweig.SAUBERE_BEUTE,
                Faehigkeitshand.beutezweig(false, () -> true, () -> true, true));
        // Die Riegel gelten auch fuer die Saubere Beute.
        assertEquals(Faehigkeitshand.Beutezweig.KEINER,
                Faehigkeitshand.beutezweig(true, () -> true, () -> true, true));
    }

    @Test
    @DisplayName("44p-n3 +1 statt Verdopplung: ein getragener Stapel der Liste (32 Stueck)"
            + " bekommt hoechstens ein Stueck; ein voller nichts; fremde Drops nie")
    void plusEins() throws Exception {
        List<String> liste = List.of("rotten_flesh");
        assertEquals(1, Faehigkeitshand.reicheBeuteZiel(List.of("iron_ingot", "rotten_flesh"),
                List.of(false, false), liste));
        assertEquals(-1, Faehigkeitshand.reicheBeuteZiel(List.of("rotten_flesh"),
                List.of(true), liste));
        assertEquals(-1, Faehigkeitshand.reicheBeuteZiel(List.of("iron_ingot"),
                List.of(false), liste));
        assertEquals(-1, Faehigkeitshand.reicheBeuteZiel(List.of("rotten_flesh"),
                List.of(false), List.of()));
        // Die Wirkung ist "+ 1" am gewaehlten Stapel - nie die Menge mal zwei.
        String hand = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Faehigkeitshand.java"));
        int zweig = hand.indexOf("if (zweig == Beutezweig.REICHE_BEUTE) {");
        int ziel = hand.indexOf("int i = reicheBeuteZiel(namen, voll, liste);");
        assertTrue(zweig > 0 && ziel > zweig, "Reiche-Beute-Zweig fehlt");
        String danach = hand.substring(ziel, hand.indexOf("return;", ziel));
        assertTrue(danach.contains("drops.get(i).setAmount(drops.get(i).getAmount() + 1);"),
                danach);
        assertFalse(danach.contains("verdopp") || danach.contains("* 2"), danach);
    }

    @Test
    @DisplayName("44p-n4 Angeschlossen: der Hoerer fragt den Wurf nur im Reiche-Beute-Zweig, das"
            + " Plugin setzt ihn auf die Fertigkeitswache, die Zaehlstelle fragt die Art")
    void angeschlossen() throws Exception {
        String hand = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Faehigkeitshand.java"));
        int beginn = hand.indexOf("public void beimToeten(");
        String toeten = hand.substring(beginn, hand.indexOf("\n    }\n", beginn));
        assertTrue(toeten.contains("Beutezweig zweig = beutezweig("), toeten);
        assertEquals(1, toeten.split("reicheBeute\\.apply\\(wer, wesen\\)", -1).length - 1);
        assertTrue(toeten.indexOf("if (zweig == Beutezweig.REICHE_BEUTE) {")
                < toeten.indexOf("reicheBeute.apply(wer, wesen)"), toeten);
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int setze = plugin.indexOf("hand.setzeReicheBeute(");
        assertTrue(setze > 0, "setzeReicheBeute fehlt im Plugin");
        int wurf = plugin.indexOf("fw.wurfBeute(wer.getUniqueId(), b,", setze);
        assertTrue(wurf > setze);
        // Dieselbe Weltfrage wie der Lohn, VOR dem Wurf - und dieselbe Menge wie die Lage
        // der Faehigkeiten (welten in richteFaehigkeitenEin), keine zweite Liste.
        int welt = plugin.indexOf(
                "if (fw == null || !welten.contains(wer.getWorld().key().asString())) {", setze);
        assertTrue(welt > setze && welt < wurf, "Weltriegel fehlt vor dem Wurf");
        int methode = plugin.lastIndexOf("private void richteFaehigkeitenEin(", setze);
        int menge = plugin.indexOf("Set<String> welten = Set.copyOf(arbeitswelten);", methode);
        assertTrue(methode > 0 && menge > methode && menge < setze,
                "welten ist nicht die Arbeitswelt-Menge");
        String verdienst = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Verdienstwache.java"));
        assertTrue(verdienst.contains("String welt = wer.getWorld().key().asString();\n"
                + "        if (!welten.contains(welt)) {"), "Weltfrage des Lohns verschoben");
        String wache = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Fertigkeitswache.java"));
        assertTrue(wache.contains("f.get().art().wurfAnDerZaehlstelle()"), "Zaehlstelle");
        assertFalse(Fertigkeitsart.REICHE_BEUTE.wurfAnDerZaehlstelle());
        assertTrue(Fertigkeitsart.DOPPELTER_ERTRAG.wurfAnDerZaehlstelle());
    }

    @Test
    @DisplayName("44p-n5 Leser: reiche-beute ohne beute oder mit leerer beute klagt und faellt"
            + " weg; die Lieferung traegt den Jaeger-Eintrag")
    void leser() throws Exception {
        YamlConfiguration d = jar();
        List<?> roh = d.getList("fertigkeiten.berufe.jaeger");
        assertEquals(1, roh.size());
        Map<?, ?> eintrag = (Map<?, ?>) roh.get(0);
        assertEquals("reiche-beute", eintrag.get("art"));
        for (Object beute : new Object[] {null, List.of()}) {
            Map<Object, Object> ohne = new java.util.LinkedHashMap<>(eintrag);
            if (beute == null) {
                ohne.remove("beute");
            } else {
                ohne.put("beute", beute);
            }
            d.set("fertigkeiten.berufe.jaeger", new ArrayList<>(List.of(ohne)));
            Fertigkeitsliste.Ergebnis e = Fertigkeitsliste.ausKonfiguration(d);
            assertEquals(1, e.klagen().size(), e.klagen().toString());
            assertTrue(e.klagen().get(0).startsWith(
                    "fertigkeiten.berufe.jaeger[0].beute fehlt oder ist leer"), e.klagen().get(0));
            assertEquals(List.of(), e.werte().faehigkeiten("jaeger"));
        }
        assertEquals(List.of("rotten_flesh", "bone", "arrow", "string", "spider_eye",
                "gunpowder", "slime_ball", "magma_cream", "phantom_membrane",
                "prismarine_shard"), Fertigkeitswerte.VORGABE.faehigkeiten("jaeger").get(0)
                .beute());
    }

    // --- C3: Abklingzeit sinkt mit der Fertigkeitsstufe ---------------------------------

    @Test
    @DisplayName("44p-n6 Abklingnachlass: Stufe 0 keiner, Stufe n je Stufe, am Deckel Schluss;"
            + " aus oder unbekannt keiner; bereitAb kuerzt um genau diesen Anteil")
    void abklingNachlass() {
        Fertigkeitswerte v = Fertigkeitswerte.VORGABE;
        assertEquals(5, v.abklingJeStufePromille());
        assertEquals(300, v.abklingHoechstensPromille());
        Fertigkeitswerte w = new Fertigkeitswerte(true, Map.of(), 100, 50, 100, Map.of(), 7, 210);
        assertEquals(0, w.abklingNachlass(0));
        assertEquals(0, w.abklingNachlass(-1));
        assertEquals(70, w.abklingNachlass(10));
        assertEquals(203, w.abklingNachlass(29));
        assertEquals(210, w.abklingNachlass(30));
        assertEquals(210, w.abklingNachlass(100));
        assertEquals(0, new Fertigkeitswerte(false, Map.of(), 100, 50, 100, Map.of(), 7, 210)
                .abklingNachlass(50));
        var art = de.freimarken.kern.Faehigkeitsart.SAUBERE_BEUTE;
        var fw = de.freimarken.kern.Faehigkeitswerte.VORGABE;
        long basis = fw.einstellung(art).abklingzeit();
        assertTrue(basis >= 10, "Probe braucht eine Abklingzeit");
        java.time.Instant jetzt = java.time.Instant.parse("2026-12-13T00:00:00Z");
        assertEquals(jetzt.plusSeconds(basis),
                de.freimarken.kern.Faehigkeitsregel.bereitAb(fw, art, jetzt, 0));
        assertEquals(jetzt.plusSeconds(basis),
                de.freimarken.kern.Faehigkeitsregel.bereitAb(fw, art, jetzt));
        assertEquals(jetzt.plusSeconds(basis * 700 / 1000),
                de.freimarken.kern.Faehigkeitsregel.bereitAb(fw, art, jetzt, 300));
        assertEquals(jetzt, de.freimarken.kern.Faehigkeitsregel.bereitAb(fw, art, jetzt, 5000));
        assertEquals(jetzt.plusSeconds(basis),
                de.freimarken.kern.Faehigkeitsregel.bereitAb(fw, art, jetzt, -5));
    }

    @Test
    @DisplayName("44p-n7 Die Wache rechnet den Nachlass aus der Stufe des genannten Berufs;"
            + " Leser klagt ausser Bereich; Neuladen nennt den Pfad; angeschlossen")
    void abklingAngeschlossen() throws Exception {
        SpeicherFertigkeiten ablage = new SpeicherFertigkeiten();
        ablage.addiere(ANNA, "jaeger", 3_250L); // Stufe 10 (100/50)
        Fertigkeitswache w = wache(loehne(jar()), n -> 0, ablage);
        assertEquals(50, w.abklingNachlass(ANNA, "jaeger"));
        assertEquals(0, w.abklingNachlass(ANNA, "bergmann"));
        YamlConfiguration d = jar();
        d.set("fertigkeiten.abklingzeit.je-stufe-promille", 2000);
        d.set("fertigkeiten.abklingzeit.hoechstens-promille", 250);
        Fertigkeitsliste.Ergebnis e = Fertigkeitsliste.ausKonfiguration(d);
        assertEquals(1, e.klagen().size(), e.klagen().toString());
        assertEquals(Fertigkeitswerte.ABKLING_JE_STUFE_VORGABE,
                e.werte().abklingJeStufePromille());
        assertEquals(250, e.werte().abklingHoechstensPromille());
        assertEquals(List.of("fertigkeiten.abklingzeit.hoechstens-promille: 300 -> 250"),
                Fertigkeitsliste.neuladezeilen(Fertigkeitswerte.VORGABE, e.werte()));
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int setze = plugin.indexOf("faehigkeiten.setzeAbklingNachlass(");
        assertTrue(setze > 0 && plugin.indexOf("fw.abklingNachlass(wer, beruf)", setze) > setze,
                "Abklingnachlass nicht angeschlossen");
        String faehigkeiten = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Faehigkeiten.java"));
        assertTrue(faehigkeiten.contains("Faehigkeitsregel.bereitAb(w, art, jetzt,\n"
                + "                nachlass(id, u.stelle()))"), "bereitAb ohne Nachlass");
        assertEquals(1, faehigkeiten.split("Faehigkeitsregel\\.bereitAb\\(", -1).length - 1);
    }
}
