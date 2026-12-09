package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import de.freimarken.kern.Rennablage;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherPferde;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stallbuch;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockShearEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Rennlage mit Stufe und Begleiter-Reste [09.12.2026, C11, gutachten2 last-3/last-4].
 */
@DisplayName("C11: Rennlage mit Stufe, Spender-Schere, Gehen leert")
class BegleiterRestBahnCTest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final Instant T0 = Instant.parse("2026-12-09T12:00:00Z");

    private Instant jetzt = T0;
    private final Begleiterwache wache = new Begleiterwache(() -> jetzt, () -> 120,
            Logger.getLogger("probe"));

    private static Player spieler(UUID kennung) {
        return (Player) Proxy.newProxyInstance(BegleiterRestBahnCTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> kennung;
                    case "getName" -> "Spieler";
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == a[0];
                    default -> throw new UnsupportedOperationException("Player." + m.getName());
                });
    }

    @Test
    @DisplayName("31qt-01 Rennlage: eine Zeit mit Stufe traegt (Stufe N), ohne Stufe die blanke"
            + " Zeit - ueber Rennaushang.zeit")
    void rennlageMitStufe() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        var mit = new Rennablage.Zeitzeile(ANNA, "koppel", 61_230L, T0, 3);
        var ohne = new Rennablage.Zeitzeile(ANNA, "koppel", 61_230L, T0, null);
        String blank = Rennzeit.text(61_230L);
        assertEquals(new Figurmenue.Platz("Anna", blank + " (Stufe 3)"),
                RennBefehle.platz(sprache, "Anna", mit));
        assertEquals(new Figurmenue.Platz("Anna", blank), RennBefehle.platz(sprache, "Anna",
                ohne));
        // Die eigene Zeit und der Wochenbeste gehen durch dieselbe Stelle.
        String quelle = null;
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals("RennBefehle.java")) {
                quelle = Quellen.text(datei);
            }
        }
        assertTrue(quelle != null);
        int anfang = quelle.indexOf("Figurmenue.Rennlage lage(");
        int ende = quelle.indexOf("static Figurmenue.Platz platz(", anfang);
        String lage = quelle.substring(anfang, ende);
        assertFalse(lage.contains("Rennzeit.text("), "keine zweite Formatierung: " + lage);
        assertEquals(2, lage.split("platz[(]sprache, ", -1).length - 1, lage);
        assertTrue(lage.contains(".map(z -> Rennaushang.zeit(sprache, z))"), lage);
    }

    @Test
    @DisplayName("31qt-02 Spender-Schere: am Begleiter abgebrochen, am fremden Pferd nicht")
    void spenderSchere() {
        String marke = Begleiterwache.marke(ANNA, wache.neueGeneration());
        var b = new BegleiterBahnCTest.Pferd(marke);
        wache.trageEin(ANNA, b.wesen, marke);
        var am = new BlockShearEntityEvent(null, b.wesen, null, List.of());
        var fremd = new BlockShearEntityEvent(null, new BegleiterBahnCTest.Pferd(null).wesen,
                null, List.of());
        LeihrennenTest.zustellen(am, wache);
        LeihrennenTest.zustellen(fremd, wache);
        assertTrue(am.isCancelled());
        assertFalse(fremd.isCancelled());
    }

    @Test
    @DisplayName("31qt-03 Sperren: abgelaufene fallen beim Lesen und beim Gehen, eine laufende"
            + " bleibt ueber das Gehen")
    void sperrenFallen() {
        UUID bert = UUID.randomUUID();
        wache.sperre(ANNA);
        wache.sperre(bert);
        assertEquals(2, wache.gemerkteSperren());
        // Gehen mit laufender Sperre: sie bleibt (sonst hebt Neuanmelden die Abklingzeit auf).
        LeihrennenTest.zustellen(new PlayerQuitEvent(spieler(ANNA), Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED), wache);
        assertEquals(120, wache.wartezeit(ANNA).orElseThrow().toSeconds());
        assertEquals(2, wache.gemerkteSperren());
        jetzt = jetzt.plusSeconds(120);
        // Lesen raeumt ALLE abgelaufenen, auch die von Bert.
        assertTrue(wache.wartezeit(ANNA).isEmpty());
        assertEquals(0, wache.gemerkteSperren());
        wache.sperre(ANNA);
        jetzt = jetzt.plusSeconds(121);
        LeihrennenTest.zustellen(new PlayerQuitEvent(spieler(ANNA), Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED), wache);
        assertEquals(0, wache.gemerkteSperren(), "abgelaufen und gegangen -> weg");
    }

    @Test
    @DisplayName("31qt-04 Stallmenue: der gemerkte Name faellt beim Gehen; verdrahtet im Plugin")
    void stallnameFaellt() {
        SpeicherPferde ablage = new SpeicherPferde();
        ablage.lege(Pferdestand.neu(ANNA, "black", "none", T0));
        Stallbuch buch = new Stallbuch(ablage, () -> Pferdewerte.VORGABE, new SpeicherKasse(0L),
                new Speicherzug());
        Stallmenue menue = new Stallmenue(buch, () -> Pferdewerte.VORGABE, x -> x + " M",
                Pferdestand.Eigenschaft::schluessel, () -> T0);
        assertTrue(menue.merkeName(ANNA, "Blitz"));
        assertTrue(menue.merktNamen(ANNA));
        menue.vergiss(ANNA);
        assertFalse(menue.merktNamen(ANNA));
        String plugin = null;
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals("FreimarkenPlugin.java")) {
                plugin = Quellen.text(datei);
            }
        }
        assertTrue(plugin != null && plugin.contains(
                "stallmenue.vergiss(weg.getPlayer().getUniqueId());"));
    }
}
