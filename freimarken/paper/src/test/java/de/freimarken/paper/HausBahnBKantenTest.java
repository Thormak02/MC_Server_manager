package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Abholstueck;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Rueckbaueintrag;
import de.freimarken.kern.Rueckbaujournal;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherRueckbau;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.block.Campfire;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Rueckbau-Kanten [09.12.2026, B15]: Lagerfeuer, Kerzenkuchen, Klage - 31rq bis 31rt. */
class HausBahnBKantenTest {

    private static final UUID MIETER = Spielerprobe.kennungAus(51);
    private static final Instant AM = Instant.parse("2026-12-09T10:00:00Z");

    // --- a) Lagerfeuer -----------------------------------------------------------------

    /** Ein Lagerfeuer als Attrappe: Plaetze, setItem schreibt mit. */
    private static Campfire feuer(Material art, ItemStack[] plaetze, List<String> mitschrift) {
        return (Campfire) Proxy.newProxyInstance(Campfire.class.getClassLoader(),
                new Class<?>[] {Campfire.class}, (p, m, a) -> switch (m.getName()) {
                    case "getSize" -> plaetze.length;
                    case "getItem" -> plaetze[(Integer) a[0]];
                    case "setItem" -> {
                        mitschrift.add("leer " + a[0] + (a[1] == null ? "" : " NICHT"));
                        plaetze[(Integer) a[0]] = (ItemStack) a[1];
                        yield null;
                    }
                    case "getType" -> art;
                    case "hashCode" -> System.identityHashCode(p);
                    case "equals" -> p == a[0];
                    case "toString" -> "Lagerfeuer " + art;
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    @Test
    @DisplayName("31rq - Lagerfeuer und Seelenlagerfeuer: belegte Plaetze ins Gut, leere"
            + " uebergangen, leeres Feuer gibt nichts; vor dem Setzen geleert")
    void lagerfeuer() {
        for (Material art : List.of(Material.CAMPFIRE, Material.SOUL_CAMPFIRE)) {
            ItemStack fleisch = new Wesenprobe.Probestapel(Material.BEEF, 1);
            ItemStack fisch = new Wesenprobe.Probestapel(Material.COD, 1);
            List<String> mitschrift = new ArrayList<>();
            Campfire voll = feuer(art, new ItemStack[] {fleisch, null, fisch, null}, mitschrift);
            List<ItemStack> gut = Rueckbau.ImSpiel.inhaltStapel(voll);
            assertEquals(2, gut.size(), art + ": zwei Stueck");
            assertSame(fleisch, gut.get(0));
            assertSame(fisch, gut.get(1));
            assertEquals(List.of(), Rueckbau.ImSpiel.inhaltStapel(
                    feuer(art, new ItemStack[4], mitschrift)), art + ": leer gibt nichts");
            Rueckbau.ImSpiel.leere(voll);
            assertEquals(List.of("leer 0", "leer 1", "leer 2", "leer 3"), mitschrift,
                    art + ": jeder Platz geleert");
            assertEquals(List.of(), Rueckbau.ImSpiel.inhaltStapel(voll), art + ": nachher leer");
        }
    }

    // --- b) Kerzenkuchen ---------------------------------------------------------------

    private static Rueckbau.Stueck stueck(String material) {
        return new Rueckbau.Stueck(material, 1);
    }

    @Test
    @DisplayName("31rr - Kerzenkuchen (rot und ohne Farbe): Kuchen und passende Kerze, rein"
            + " ueber den Blocktyp; anderes ist kein Kerzenkuchen")
    void kerzenkuchen() {
        List<Rueckbau.Stueck> rot = List.of(stueck("CAKE"), stueck("RED_CANDLE"));
        List<Rueckbau.Stueck> weiss = List.of(stueck("CAKE"), stueck("CANDLE"));
        // Das Platzierungsmaterial ist fuer candle_cake ungemessen: jede Antwort gibt dasselbe.
        for (String platzierung : Arrays.asList("CAKE", "RED_CANDLE_CAKE", "CANDLE", null)) {
            assertEquals(rot, Rueckbau.stuecke("minecraft:red_candle_cake[lit=true]",
                    platzierung), "rot, Platzierung " + platzierung);
            assertEquals(weiss, Rueckbau.stuecke("minecraft:candle_cake[lit=false]",
                    platzierung), "ohne Farbe, Platzierung " + platzierung);
        }
        assertEquals(rot, Rueckbau.kerzenkuchen("RED_CANDLE_CAKE"));
        assertEquals(weiss, Rueckbau.kerzenkuchen("candle_cake"));
        for (String kein : Arrays.asList("cake", "candle", "red_candle", "CAKE", null)) {
            assertEquals(List.of(), Rueckbau.kerzenkuchen(kein), "kein Kerzenkuchen: " + kein);
        }
        assertEquals(List.of(stueck("CAKE")), Rueckbau.stuecke("minecraft:cake[bites=0]",
                "CAKE"), "Kuchen ohne Kerze bleibt Kuchen");
        assertEquals(List.of(new Rueckbau.Stueck("RED_CANDLE", 3)), Rueckbau.stuecke(
                "minecraft:red_candle[candles=3,lit=false,waterlogged=false]", "RED_CANDLE"),
                "Kerzen allein bleiben Kerzen");
    }

    // --- c) Klage fuer Material ohne Gegenstand ----------------------------------------

    /** Die Welt: je Ort ein Block; "minecraft:ohne_gegenstand" hat keinen Gegenstand. */
    private static final class Welt implements Rueckbau.Welt {
        final Map<Haus.Punkt, String> bloecke = new HashMap<>();

        @Override
        public String jetzt(Haus.Punkt ort) {
            return bloecke.getOrDefault(ort, "minecraft:air");
        }

        @Override
        public boolean setzbar(Haus.Punkt ort, String ursprung) {
            return true;
        }

        @Override
        public List<Abholgut> gut(Haus.Punkt ort) {
            throw new AssertionError("der Rueckbau fragt mit Klage-Empfaenger");
        }

        @Override
        public List<Abholgut> gut(Haus.Punkt ort, Consumer<String> ohneGegenstand) {
            String da = jetzt(ort);
            if (da.contains("ohne_gegenstand")) {
                ohneGegenstand.accept("OHNE_GEGENSTAND");
                return List.of();
            }
            return List.of(new Abholgut(da, da));
        }

        @Override
        public void setze(Haus.Punkt ort, String ursprung) {
            bloecke.put(ort, ursprung);
        }
    }

    /** Fasst jede Protokollzeile. */
    private static final class Mitschrift extends Handler {
        final List<String> zeilen = new ArrayList<>();

        @Override
        public void publish(LogRecord zeile) {
            zeilen.add(zeile.getMessage());
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }

    @Test
    @DisplayName("31rs - Material ohne Gegenstand: genau EINE Klage-Zeile je Rueckbau und"
            + " Material (auch ueber mehrere Schlaege), das Gut ohne den Block")
    void klageOhneGegenstand() {
        Haus.Punkt a = new Haus.Punkt(1, -60, 1);
        Haus.Punkt b = new Haus.Punkt(2, -60, 1);
        Haus.Punkt c = new Haus.Punkt(3, -60, 1);
        SpeicherRueckbau zeilen = new SpeicherRueckbau();
        for (Haus.Punkt ort : List.of(a, b, c)) {
            zeilen.merke(new Rueckbaueintrag("anker", ort, "minecraft:air", AM, MIETER));
        }
        Welt welt = new Welt();
        welt.bloecke.put(a, "minecraft:ohne_gegenstand");
        welt.bloecke.put(b, "minecraft:oak_planks");
        welt.bloecke.put(c, "minecraft:ohne_gegenstand[x=1]");
        SpeicherAbholfach fach = new SpeicherAbholfach();
        Logger protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        Mitschrift mitschrift = new Mitschrift();
        protokoll.addHandler(mitschrift);
        Rueckbau r = new Rueckbau(Rueckbaujournal.aus(zeilen.alle()), zeilen, fach, h -> null,
                () -> AM, Runnable::run, (wer, haus) -> { }, protokoll);
        // Ein Ort je Schlag: die Zusammenfassung muss ueber Schlaege halten.
        assertEquals(1, r.schlag(welt, 1));
        assertEquals(1, r.schlag(welt, 1));
        assertEquals(1, r.schlag(welt, 1));
        assertEquals(List.of("Rueckbau anker: OHNE_GEGENSTAND hat keinen Gegenstand - nicht"
                + " erstattet."), mitschrift.zeilen, "genau eine Zeile");
        List<String> imFach = new ArrayList<>();
        for (Abholstueck s : fach.fuerSpieler(MIETER)) {
            imFach.add(s.gut().beschriftung());
        }
        assertEquals(List.of("minecraft:oak_planks"), imFach, "Gut ohne den Block");
        assertEquals("minecraft:air", welt.jetzt(a), "der Ort ist trotzdem zurueckgesetzt");
    }

    @Test
    @DisplayName("31rt - Naht: ImSpiel meldet Material ohne Gegenstand an den Empfaenger, Luft"
            + " nicht; der Rueckbau fragt mit Empfaenger")
    void nahtMeldet() {
        String rueckbau = null;
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals("Rueckbau.java")) {
                rueckbau = Quellen.text(datei);
            }
        }
        assertTrue(rueckbau != null, "Rueckbau.java gefunden");
        assertEquals(1, zaehle(rueckbau, "ohneGegenstand.accept(s.material());"), "Naht meldet");
        assertEquals(1, zaehle(rueckbau, "welt.gut(s.ort(), ohne::add)"), "Rueckbau fragt");
        assertEquals(1, zaehle(rueckbau, "klageOhneGegenstand(haus, ohne);"), "und klagt");
        // Platzierung AIR bei einem echten Block (kelp_plant, fire ...) klagt mit dem Blocktyp;
        // still bleibt nur ein Block, der selbst Luft ist.
        int luft = rueckbau.indexOf("if (als != null && als.isAir()) {");
        int blockKlage = rueckbau.indexOf("if (!block.getType().isAir()) {", luft);
        int blockAccept = rueckbau.indexOf("ohneGegenstand.accept(block.getType().name());", luft);
        int klage = rueckbau.indexOf("ohneGegenstand.accept(s.material());");
        assertTrue(luft > 0 && blockKlage > luft && blockAccept > blockKlage
                && blockAccept < klage, "Platzierung Luft: Klage mit dem Blocktyp");
        assertEquals(1, zaehle(rueckbau, "inhaltStapel(zustand)"), "eine Sammelstelle");
        assertEquals(1, zaehle(rueckbau, "leere(block.getState(false));"), "vor dem Setzen");
    }

    private static int zaehle(String text, String stueck) {
        int n = 0;
        for (int i = text.indexOf(stueck); i >= 0; i = text.indexOf(stueck, i + 1)) {
            n++;
        }
        return n;
    }
}
