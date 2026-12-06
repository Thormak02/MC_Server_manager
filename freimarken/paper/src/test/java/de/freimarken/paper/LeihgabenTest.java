package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Rennwerte;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Leihgaben (Elytra, Bogen, Pfeil, Pferd) und die neuen Streckenarten im Leser und in der
 * Rennleitung [06.12.2026]. Ein Gegenstand laesst sich ohne Server nicht bauen - darum
 * pruefen die Proben die reinen Regeln mit Platzhaltern und dazu, dass JEDE Tuer ihren
 * Waechter hat (eine Regel ohne Anschluss wirkt stumm nicht).
 */
@DisplayName("Die Leihgaben und die neuen Strecken")
class LeihgabenTest {

    /** Ein Platzhalter: "L..." ist markiert, alles andere nicht. */
    private static boolean markiert(String stueck) {
        return stueck.startsWith("L");
    }

    @Test
    @DisplayName("Ein Klick ist gesperrt, sobald EIN beteiligtes Stueck markiert ist")
    void klickMitLeihgabe() {
        assertTrue(Leihgaben.beteiligt(LeihgabenTest::markiert, "Lelytra", null, null));
        assertTrue(Leihgaben.beteiligt(LeihgabenTest::markiert, "brot", "Lbogen"));
        // Zifferntaste / Nebenhand: das Stueck an der dritten Stelle.
        assertTrue(Leihgaben.beteiligt(LeihgabenTest::markiert, null, null, "Lpfeil"));
        assertFalse(Leihgaben.beteiligt(LeihgabenTest::markiert, "brot", null, "erde"));
        assertFalse(Leihgaben.beteiligt(LeihgabenTest::markiert, (String) null));
    }

    @Test
    @DisplayName("Abgeraeumt wird JEDE markierte Stelle - auch Ruestung und Nebenhand am Ende")
    void raeumtJedeStelle() {
        // 0..35 Rucksack, 36..39 Ruestung (38 Brust), 40 Nebenhand - wie getContents().
        String[] inhalt = new String[41];
        inhalt[3] = "Lbogen";
        inhalt[4] = "brot";
        inhalt[17] = "Lpfeil";
        inhalt[38] = "Lelytra";
        inhalt[40] = "Lpfeil";
        assertEquals(List.of(3, 17, 38, 40),
                Leihgaben.markierteStellen(inhalt, LeihgabenTest::markiert));
        assertEquals(List.of(), Leihgaben.markierteStellen(new String[] {"brot", null},
                LeihgabenTest::markiert));
    }

    @Test
    @DisplayName("Bogen und Pfeil brauchen ZWEI freie Plaetze")
    void zweiFreiePlaetze() {
        assertEquals(2, Leihgaben.freiePlaetze(new String[] {"brot", null, "", "erde"},
                String::isEmpty));
        assertEquals(0, Leihgaben.freiePlaetze(new String[] {"brot", "erde"}, String::isEmpty));
    }

    /**
     * Jede Tuer aus der Vorgabe hat ihren Waechter - nach dem Ereignis gefragt, nicht nach dem
     * Methodennamen. Faellt einer weg, wird die Tafel rot.
     */
    @Test
    @DisplayName("Jede Tuer der Leihgaben hat einen Waechter")
    void jedeTuerBewacht() {
        Set<String> ereignisse = new TreeSet<>();
        for (Method methode : Leihgaben.class.getDeclaredMethods()) {
            if (methode.isAnnotationPresent(EventHandler.class)) {
                ereignisse.add(methode.getParameterTypes()[0].getSimpleName());
            }
        }
        assertEquals(new TreeSet<>(List.of("EntitiesLoadEvent", "EntityBreedEvent",
                "EntityDamageEvent", "EntityDeathEvent", "EntityKnockbackEvent",
                "EntityLoadCrossbowEvent", "EntityPotionEffectEvent", "EntityShootBowEvent",
                "InventoryClickEvent", "InventoryDragEvent", "InventoryOpenEvent",
                "ItemSpawnEvent", "PlayerArmorStandManipulateEvent", "PlayerChangedWorldEvent",
                "PlayerDeathEvent", "PlayerDropItemEvent", "PlayerInteractEntityEvent",
                "PlayerInteractEvent", "PlayerJoinEvent", "PlayerLeashEntityEvent",
                "PlayerPickupArrowEvent", "PlayerQuitEvent", "PlayerRespawnEvent",
                "PlayerSwapHandItemsEvent", "ProjectileHitEvent")), ereignisse);
    }

    /** Die Rennleitung nimmt bei JEDEM Ende zurueck - der eine Weg ist trageAus. */
    @Test
    @DisplayName("Die Rennleitung gibt Leihgaben nur ueber trageAus zurueck, und das Plugin"
            + " raeumt beim Start und Ende")
    void rueckgabeAmEinenWeg() throws Exception {
        String leitung = Quellen.text(Quellen.ordner().resolve("Rennleitung.java"));
        int austragen = leitung.indexOf("private void trageAus(Fahrt fahrt)");
        int ende = leitung.indexOf("\n    }\n", austragen);
        assertTrue(austragen > 0 && leitung.substring(austragen, ende)
                .contains("leihgaben.nimmZurueck(wer)"), "trageAus nimmt die Leihgaben");
        assertEquals(1, zaehle(leitung, "leihgaben.nimmZurueck("));
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        assertEquals(2, zaehle(plugin, "leihgaben.raeumeAlle("),
                "beim Start und beim Ende des Plugins");
        assertTrue(plugin.contains("registerEvents(leihgaben, this)"));
    }

    private static int zaehle(String text, String muster) {
        int anzahl = 0;
        for (int stelle = text.indexOf(muster); stelle >= 0;
                stelle = text.indexOf(muster, stelle + 1)) {
            anzahl++;
        }
        return anzahl;
    }

    private static final Quader START = new Quader(0, -40, 0, 4, -38, 4);
    private static final Quader ZIEL = new Quader(100, -60, 0, 110, -58, 10);

    private static Rennstrecke ringflug() {
        return new Rennstrecke("ringflug", Rennstrecke.Art.FLUG, "Ringflug", START, List.of(),
                List.of(Rennstrecke.Tor.boot(new Quader(20, -45, 0, 20, -40, 5))), ZIEL,
                OptionalInt.empty());
    }

    @Test
    @DisplayName("Ringflug: gelandet heisst Boden oder Wasser ausserhalb von Start und Ziel")
    void landeregel() {
        Rennstrecke flug = ringflug();
        // Gleiten ist der Sinn; der freie Fall vor dem Aufspannen ist keine Landung.
        assertFalse(Rennleitung.gelandet(flug, true, false, false, 50, -50, 2));
        assertFalse(Rennleitung.gelandet(flug, false, false, false, 50, -50, 2));
        assertTrue(Rennleitung.gelandet(flug, false, true, false, 50, -60, 2));
        assertTrue(Rennleitung.gelandet(flug, true, false, true, 50, -60, 2));
        // Auf der Startplattform und auf der Landewiese nicht.
        assertFalse(Rennleitung.gelandet(flug, false, true, false, 2, -40, 2));
        assertFalse(Rennleitung.gelandet(flug, false, true, false, 105, -59, 5));
    }

    private static Rennliste.Ergebnis lies(String... zeilen) throws Exception {
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString(String.join("\n", zeilen) + "\n");
        return Rennliste.ausKonfiguration(datei, Map.of("altfurt", 800), Kosmetikwerte.VORGABE);
    }

    @Test
    @DisplayName("Der Leser nimmt pferd (pferde:), flug und schiessen (scheiben:, ohne Ziel)")
    void leserNeueArten() throws Exception {
        Rennliste.Ergebnis ergebnis = lies("rennen:",
                "  pferd: { tempo: 0.25, sprung: 0.8, leben: 30 }",
                "  bootsrennen: { an: false }",
                "  strecken:",
                "    koppel:",
                "      art: pferd",
                "      titel: \"Pferderennen auf der Koppel\"",
                "      start: { von: [200, -60, 0], bis: [206, -57, 6] }",
                "      pferde: [[201, -60, 1, 90], [203, -60, 1, 90]]",
                "      tore:",
                "        - { von: [220, -60, 0], bis: [220, -56, 4] }",
                "      ziel: { von: [200, -60, 0], bis: [206, -57, 6] }",
                "    ringflug:",
                "      art: flug",
                "      titel: \"Ringflug am Wolkenturm\"",
                "      start: { von: [0, -20, 0], bis: [4, -18, 4] }",
                "      tore:",
                "        - { von: [20, -25, 0], bis: [20, -20, 5] }",
                "      ziel: { von: [100, -60, 0], bis: [110, -58, 10] }",
                "    schiessstand:",
                "      art: schiessen",
                "      titel: \"Schiessstand\"",
                "      start: { von: [300, -60, 0], bis: [304, -57, 4] }",
                "      scheiben: [[320, -58, 2], [330, -57, 0]]");
        assertEquals(List.of(), ergebnis.klagen());
        Rennstrecke koppel = ergebnis.verzeichnis().mitNamen("koppel");
        assertEquals(Rennstrecke.Art.PFERD, koppel.art());
        assertEquals(2, koppel.boote().size());
        assertEquals(Rennstrecke.Art.FLUG, ergebnis.verzeichnis().mitNamen("ringflug").art());
        Rennstrecke stand = ergebnis.verzeichnis().mitNamen("schiessstand");
        assertEquals(Rennstrecke.Art.SCHIESSEN, stand.art());
        assertEquals(2, stand.anzahlTore());
        assertEquals(1, stand.scheibeAn(330, -57, 0));
        assertEquals(new Rennwerte.Pferd(0.25, 0.8, 30.0), ergebnis.werte().pferd());
        String bericht = String.join("\n", ergebnis.bericht());
        assertTrue(bericht.contains("koppel (pferd, 1 Tore, 2 Plaetze)"), bericht);
        assertTrue(bericht.contains("ringflug (flug, 1 Ringe)"), bericht);
        assertTrue(bericht.contains("schiessstand (schiessen, 2 Scheiben)"), bericht);
        assertTrue(bericht.contains("schiessen: erstes Ziel 500 Mark, Wochenbester 1500 Mark"
                + " + titel-meisterschuetze"), bericht);
    }

    @Test
    @DisplayName("Der Leser klagt: Pferd ohne pferde, Schiessstand ohne scheiben, Pferdewert"
            + " ausserhalb")
    void leserKlagen() throws Exception {
        Rennliste.Ergebnis ergebnis = lies("rennen:",
                "  pferd: { tempo: 3, sprung: 0.8, leben: 30 }",
                "  strecken:",
                "    koppel:",
                "      art: pferd",
                "      titel: \"Koppel\"",
                "      start: { von: [200, -60, 0], bis: [206, -57, 6] }",
                "      tore:",
                "        - { von: [220, -60, 0], bis: [220, -56, 4] }",
                "      ziel: { von: [200, -60, 0], bis: [206, -57, 6] }",
                "    stand:",
                "      art: schiessen",
                "      titel: \"Stand\"",
                "      start: { von: [300, -60, 0], bis: [304, -57, 4] }");
        List<String> klagen = new ArrayList<>(ergebnis.klagen());
        assertTrue(klagen.stream().anyMatch(k -> k.startsWith("rennen.pferd.tempo ist 3")),
                klagen.toString());
        assertTrue(klagen.stream().anyMatch(k -> k.startsWith(
                "rennen.strecken.koppel.pferde fehlt")), klagen.toString());
        assertTrue(klagen.stream().anyMatch(k -> k.startsWith(
                "rennen.strecken.stand.scheiben fehlt")), klagen.toString());
        assertTrue(ergebnis.verzeichnis().leer());
        assertEquals(Rennwerte.Pferd.VORGABE.tempo(), ergebnis.werte().pferd().tempo());
    }
}
