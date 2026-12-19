package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerleser;
import de.freimarken.kern.Gegnertopf;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.SpeicherGegner;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn E51 - das Drachenei des ersten Sieges auf dem Podest ({@code erstsieg-ei:
 * ausstellen}): die Bedingung, der Merker bis zum Ei-Ereignis, erst setzen und DANN am
 * Portal abbrechen, WARNING mit Grund, einmal je Sieg.
 */
@DisplayName("Drachenei auf dem Podest (Bahn E51)")
class GegnerBahnE51Test {

    private static final Instant SAMSTAG_ABEND = Instant.parse("2026-12-19T19:30:00Z");
    private static final Gegnerwerte.Eipodest PODEST =
            new Gegnerwerte.Eipodest("altfurt", -12, -60, -340);

    private static Path resourcen() {
        return Quellen.ordner().getParent().getParent().getParent().getParent()
                .resolve("resources");
    }

    private static YamlConfiguration lade(String name) {
        return YamlConfiguration.loadConfiguration(new File(resourcen().resolve(name).toString()));
    }

    /** Die Zeilen des Protokolls, ohne Ausgabe. */
    private static final class Mitschrift extends Handler {
        final List<LogRecord> zeilen = new ArrayList<>();

        @Override
        public void publish(LogRecord r) {
            zeilen.add(r);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }

        List<String> mit(Level stufe) {
            return zeilen.stream().filter(r -> r.getLevel() == stufe).map(LogRecord::getMessage)
                    .toList();
        }
    }

    /** Gegnerwache (Merker) und Drachenwache (Setzen) wie im Plugin verbunden. */
    private record Paar(Gegnerwache gegner, Drachenwache drache) {
    }

    private static Paar paar(long[] uhr, Mitschrift mitschrift) {
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        log.addHandler(mitschrift);
        Gegnerwerte w = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")),
                lade("gegner.yml")).werte();
        Gegnerbuch buch = new Gegnerbuch(new SpeicherGegner(), new SpeicherKasse(0L),
                new Speicherzug());
        Gegnerwache gegner = new Gegnerwache(null, () -> w, buch, () -> null, x -> "end",
                null, () -> uhr[0], () -> SAMSTAG_ABEND, log);
        return new Paar(gegner, new Drachenwache(gegner, () -> w, buch, x -> "end",
                () -> SAMSTAG_ABEND, () -> ZoneId.of("Europe/Berlin"), log));
    }

    /** Was beimEi tut, ohne das Ereignis (new ItemStack braucht einen Server). */
    private static boolean amEi(Paar p, UUID welt) {
        return p.drache().stelleAus(p.gegner().nimmPodest(welt));
    }

    @Test
    @DisplayName("51-p1 Bedingung: nur ausstellen MIT Podest, gueltiger Sieg, vorher nie besiegt")
    void bedingung() {
        List<Gegnertopf.Anteil> anteile = List.of(
                new Gegnertopf.Anteil(UUID.randomUUID(), 900L, 900, 0L));
        assertTrue(Gegnerwache.eiAusstellen(Gegnerwerte.Erstsiegei.AUSSTELLEN, PODEST, false,
                anteile));
        assertFalse(Gegnerwache.eiAusstellen(Gegnerwerte.Erstsiegei.AUSSTELLEN, null, false,
                anteile), "ohne Podest: am Portal");
        assertFalse(Gegnerwache.eiAusstellen(Gegnerwerte.Erstsiegei.AUSSTELLEN, PODEST, true,
                anteile), "schon einmal besiegt: kein zweites Ei");
        assertFalse(Gegnerwache.eiAusstellen(Gegnerwerte.Erstsiegei.AUSSTELLEN, PODEST, false,
                List.of()), "verfallen (keine Anteile): am Portal");
        assertFalse(Gegnerwache.eiAusstellen(Gegnerwerte.Erstsiegei.AUSSTELLEN, PODEST, false,
                null));
        assertFalse(Gegnerwache.eiAusstellen(Gegnerwerte.Erstsiegei.BEZWINGER, PODEST, false,
                anteile));
        assertFalse(Gegnerwache.eiAusstellen(Gegnerwerte.Erstsiegei.VANILLA, PODEST, false,
                anteile));
    }

    @Test
    @DisplayName("51-p2 Ausstellen: gesetzt -> true und INFO; einmal; ohne Merker setzt nichts")
    void ausstellenEinmal() {
        long[] uhr = {1_000L};
        Mitschrift mitschrift = new Mitschrift();
        Paar paar = paar(uhr, mitschrift);
        List<Gegnerwerte.Eipodest> gesetzt = new ArrayList<>();
        paar.drache().gibPodestsetzer(p -> {
            gesetzt.add(p);
            return null;
        });
        UUID welt = UUID.randomUUID();
        assertFalse(amEi(paar, welt), "nichts gemerkt - nicht abbrechen");
        assertEquals(List.of(), gesetzt);
        paar.gegner().merkePodestFuer(welt, PODEST);
        assertFalse(amEi(paar, UUID.randomUUID()), "eine andere Welt");
        assertTrue(amEi(paar, welt));
        assertEquals(List.of(PODEST), gesetzt);
        assertEquals(List.of("Drachenabend: Drachenei des Erstsiegs ausgestellt auf altfurt -12"
                + " -60 -340."), mitschrift.mit(Level.INFO));
        assertFalse(amEi(paar, welt), "kein zweites Ei");
        assertEquals(1, gesetzt.size());
        // Das Ei an den Bezwinger bleibt davon unberuehrt.
        assertFalse(paar.gegner().eiGemerkt(welt));
    }

    @Test
    @DisplayName("51-p3 Setzen scheitert (Grund oder Wurf): false, WARNING mit Grund, Ei am Portal")
    void scheitern() {
        long[] uhr = {1_000L};
        Mitschrift mitschrift = new Mitschrift();
        Paar paar = paar(uhr, mitschrift);
        UUID welt = UUID.randomUUID();
        paar.drache().gibPodestsetzer(p -> "Welt altfurt nicht geladen");
        paar.gegner().merkePodestFuer(welt, PODEST);
        assertFalse(amEi(paar, welt));
        paar.drache().gibPodestsetzer(p -> {
            throw new IllegalStateException("Chunk");
        });
        paar.gegner().merkePodestFuer(welt, PODEST);
        assertFalse(amEi(paar, welt));
        assertEquals(List.of(
                "Drachenabend: Drachenei des Erstsiegs NICHT ausgestellt auf altfurt -12 -60"
                        + " -340 (Welt altfurt nicht geladen) - es bleibt am Portal.",
                "Drachenabend: Drachenei des Erstsiegs NICHT ausgestellt auf altfurt -12 -60"
                        + " -340 (Stoerung IllegalStateException) - es bleibt am Portal."),
                mitschrift.mit(Level.WARNING));
        assertEquals(List.of(), mitschrift.mit(Level.INFO));
    }

    @Test
    @DisplayName("51-p4 Nach der Frist (120 s) stellt nichts mehr aus")
    void frist() {
        long[] uhr = {1_000L};
        Mitschrift mitschrift = new Mitschrift();
        Paar paar = paar(uhr, mitschrift);
        int[] gerufen = {0};
        paar.drache().gibPodestsetzer(p -> {
            gerufen[0]++;
            return null;
        });
        UUID welt = UUID.randomUUID();
        paar.gegner().merkePodestFuer(welt, PODEST);
        uhr[0] += Gegnerwache.EI_FRIST_MS + 1L;
        assertFalse(amEi(paar, welt));
        assertEquals(0, gerufen[0]);
        // Genau an der Frist gilt der Merker noch.
        paar.gegner().merkePodestFuer(welt, PODEST);
        uhr[0] += Gegnerwache.EI_FRIST_MS;
        assertTrue(amEi(paar, welt));
        assertEquals(1, gerufen[0]);
    }

    @Test
    @DisplayName("51-p5 Verdrahtung: Sieg merkt das Podest, beimEi bricht erst NACH dem Setzen ab")
    void verdrahtung() {
        String gw = Quellen.text(Quellen.ordner().resolve("Gegnerwache.java"));
        int merke = gw.indexOf("private void merkeErstsiegEi(");
        int ende = gw.indexOf("\n    }\n", merke);
        String rumpf = gw.substring(merke, ende);
        assertTrue(rumpf.contains("eiAusstellen(k.auftritt.uebernahme().erstsiegEi(),"),
                rumpf);
        assertTrue(rumpf.indexOf("merkePodestFuer(") > rumpf.indexOf("eiAusstellen("));
        assertTrue(rumpf.contains("kampf.hasBeenPreviouslyKilled(), anteile)"),
                "dieselbe Erstsieg-Frage wie beim Ei an den Bezwinger");
        // Die Gegnerwache setzt selbst keinen Block (45q-p5, 47g-p3) - das tut die
        // Drachenwache. Der echte Setzer: Luft pruefen, setzen, NACHLESEN.
        assertFalse(gw.contains("setzeEiAufPodest"));
        String dw = Quellen.text(Quellen.ordner().resolve("Drachenwache.java"));
        int setzer = dw.indexOf("private String setzeEiAufPodest(");
        String s = dw.substring(setzer, dw.indexOf("\n    }\n", setzer));
        // [R55 G55] Die Pruefung steht in pruefePodest (auch fuer den Bericht bei Start und
        // Neuladen) - dort in derselben Reihenfolge; der Setzer ruft sie VOR dem Setzen.
        int pruefung = dw.indexOf("Podestbefund pruefePodest(Gegnerwerte.Eipodest p) {");
        assertTrue(pruefung > 0);
        String pr = dw.substring(pruefung, dw.indexOf("\n    }\n", pruefung));
        int welt = pr.indexOf("p.welt().equals(weltname.apply(w))");
        int luft = pr.indexOf("if (!block.isEmpty()) {");
        int traegt = pr.indexOf("if (unten.isEmpty() || unten.isLiquid() || unten.isReplaceable())");
        assertTrue(welt > 0 && luft > welt && traegt > luft, pr);
        int vorher = s.indexOf("Podestbefund befund = pruefePodest(p);");
        int abbruch = s.indexOf("if (befund.grund() != null) {\n            return befund.grund();");
        int setzen = s.indexOf("try {\n            block.setType(Material.DRAGON_EGG);");
        // [R51 Nachlese] Nachlesen auch nach einem Wurf: steht das Ei, gilt es (nie doppelt).
        int nachlesen = s.indexOf("if (block.getType() == Material.DRAGON_EGG) {");
        int erfolg = s.indexOf("return null;", nachlesen);
        int grund = s.indexOf("return stoerung == null ? \"Block nicht gesetzt\"");
        assertTrue(vorher > 0 && abbruch > vorher && setzen > abbruch
                && nachlesen > setzen && erfolg > nachlesen && grund > erfolg, s);
        // [R51 Nachlese] Die Ausnahme von 45q-p5/47g-p3 ausdruecklich: die Drachenwache setzt
        // genau EINEN Block (das Ei in setzeEiAufPodest) und bricht, sprengt, zuendet keinen.
        for (String folge : List.of(".setType(", ".setBlockData(", ".breakNaturally(",
                ".createExplosion(", "strikeLightning(", ".setBlock(")) {
            assertEquals(".setType(".equals(folge) ? 1 : 0, Quellen.zaehle(dw, folge), folge);
        }
        assertEquals(1, Quellen.zaehle(s, ".setType("));
        assertEquals(1, Quellen.zaehle(dw, "Podestsetzer podestsetzer = this::setzeEiAufPodest;"));
        // beimEi: das Ei an den Bezwinger zuerst, dann das Podest; abbrechen nur bei true.
        int ei = dw.indexOf("public void beimEi(");
        String b = dw.substring(ei, dw.indexOf("\n    }\n", ei));
        assertTrue(b.contains("} else if (stelleAus(gegnerwache.nimmPodest(ereignis.getBlock()"
                + ".getWorld().getUID()))) {\n            ereignis.setCancelled(true);\n"), b);
        assertEquals(2, Quellen.zaehle(b, "ereignis.setCancelled(true);"), b);
    }

    @Test
    @DisplayName("51-p6 Die ausgelieferte Datei: ab Werk kein Podest; das Beispiel aus dem Kommentar liest sich ohne Klage")
    void ausgelieferteDatei() {
        Gegnerleser.Weltlage lage = Gegnerwerk.weltlage(lade("config.yml"));
        YamlConfiguration gegner = lade("gegner.yml");
        Gegnerleser.Ergebnis ab = Gegnerwerk.lies(lage, gegner);
        Gegnerwerte.Uebernahme u = ab.werte().auftritt("end", "enderdrache").uebernahme();
        assertEquals(Gegnerwerte.Erstsiegei.BEZWINGER, u.erstsiegEi());
        assertEquals(null, u.eiPodest(), "ab Werk nicht gesetzt");
        assertEquals(List.of(), ab.klagen());
        // Das Beispiel aus dem Kommentar WOERTLICH einkommentiert und durch den YAML-Leser
        // (ein blankes y darf kein Wahrheitswert werden; altfurt ist eine Welt der config.yml).
        String text = Quellen.mitKommentaren(resourcen().resolve("gegner.yml"));
        String kommentiert = "      erstsieg-ei: bezwinger\n"
                + "      # [R51 E51] Beispiel (ab Werk aus): erstsieg-ei: ausstellen und\n"
                + "      # ei-podest: {welt: altfurt, x: 0, y: -60, z: 0}\n";
        assertEquals(1, Quellen.zaehle(text, kommentiert));
        YamlConfiguration beispiel = new YamlConfiguration();
        try {
            beispiel.loadFromString(text.replace(kommentiert, "      erstsieg-ei: ausstellen\n"
                    + "      ei-podest: {welt: altfurt, x: 0, y: -60, z: 0}\n"));
        } catch (org.bukkit.configuration.InvalidConfigurationException fehler) {
            throw new AssertionError(fehler);
        }
        Gegnerleser.Ergebnis mit = Gegnerwerk.lies(lage, beispiel);
        assertEquals(List.of(), mit.klagen());
        Gegnerwerte.Uebernahme v = mit.werte().auftritt("end", "enderdrache").uebernahme();
        assertEquals(Gegnerwerte.Erstsiegei.AUSSTELLEN, v.erstsiegEi());
        assertEquals(new Gegnerwerte.Eipodest("altfurt", 0, -60, 0), v.eiPodest());
    }
}
