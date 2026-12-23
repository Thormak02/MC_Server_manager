package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerankauf;
import de.freimarken.kern.Gegnerleser;
import de.freimarken.kern.Gegnertopf;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Warenprobe;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Gegner-Rest [13.12.2026, G48]: Brandschaden am Ereignisweg der Wache, die Fragen des
 * Lesers an den Server (Ursachen, Gefolge) und der Bundesmarkt-Ankauf nach Material.
 */
@DisplayName("Gegner-Rest (Bahn G48)")
class GegnerBahnG48Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000048101");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000048102");
    private static final UUID CLARA = UUID.fromString("00000000-0000-0000-0000-000000048103");

    private static Path resourcen() {
        return Quellen.ordner().getParent().getParent().getParent().getParent()
                .resolve("resources");
    }

    private static YamlConfiguration lade(String name) {
        return YamlConfiguration.loadConfiguration(new File(resourcen().resolve(name).toString()));
    }

    private static Gegnerwerte ausgeliefert() {
        Gegnerleser.Ergebnis e = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")),
                lade("gegner.yml"));
        assertEquals(List.of(), e.klagen());
        return e.werte();
    }

    /** Ein Kampf nur im Speicher - ohne Wesen, Ort und Leiste (die Zaehlung braucht sie nicht). */
    private static Gegnerkampf kampf(Gegnerwerte w) {
        Gegnerwerte.Art art = w.arten().get("erntewaechter");
        assertNotNull(art);
        return new Gegnerkampf(UUID.randomUUID(), art, null, "kornmark", null, null, null, null,
                null, false, 0L);
    }

    @Test
    @DisplayName("48g-p1 Ereignisweg: Brand zaehlt fuer den letzten eigenen Schlag, Lava und Golem fuer niemanden, nichts doppelt")
    void brandAmEreignisweg() {
        Gegnerwerte w = ausgeliefert();
        Gegnerwerte.Anteilwerte a = w.anteil();
        assertEquals(10, a.brandFristSekunden());
        assertEquals(Set.of("fire_tick"), a.brandUrsachen(), "fire (Feuerblock) ist Umgebung");
        Gegnerkampf k = kampf(w);
        // Clara steckt nur ein (Beitrag ohne eigenen Schlag) - sie bekommt nie Brand.
        Gegnerkampf.Beitrag clara = k.von(CLARA);
        clara.abgewehrt += 5.0;
        clara.letzterTrefferMs = 500L;
        Gegnerwache.zaehle(k, 2.0, "fire_tick", null, 600L, a);
        assertEquals(0.0, clara.schaden, 1e-9, "Einstecken ist kein Schlag");

        // Anna schlaegt mit Feueraspekt (t = 1 s), der Boss brennt nach. Danach steht er im
        // Feuerblock (fire): Umgebung wie Lava - fuer niemanden [G48-Behebung].
        Gegnerwache.zaehle(k, 10.0, "entity_attack", ANNA, 1_000L, a);
        Gegnerwache.zaehle(k, 1.5, "fire_tick", null, 2_000L, a);
        Gegnerwache.zaehle(k, 1.5, "fire", null, 3_000L, a);
        Gegnerkampf.Beitrag anna = k.beitraege.get(ANNA);
        assertEquals(11.5, anna.schaden, 1e-9, "das Nachbrennen ja, der Feuerblock nicht");
        assertEquals(1_000L, anna.letzterTrefferMs, "Brand ist kein neuer Treffer (Heilfenster)");
        assertEquals(1_000L, k.letzterSchlagMs.get(ANNA), "Brand ist kein neuer Schlag");
        // Lava, Blitz, ein Golem: fuer niemanden, auch in der Frist.
        Gegnerwache.zaehle(k, 4.0, "lava", null, 3_500L, a);
        Gegnerwache.zaehle(k, 5.0, "lightning", null, 3_600L, a);
        Gegnerwache.zaehle(k, 7.0, "entity_attack", null, 3_700L, a);
        assertEquals(11.5, anna.schaden, 1e-9);
        // Nach der Frist (11,001 s nach dem Schlag): fuer niemanden.
        Gegnerwache.zaehle(k, 1.0, "fire_tick", null, 11_001L, a);
        assertEquals(11.5, anna.schaden, 1e-9);
        // Bert trifft mit einem Flammpfeil - jetzt brennt es fuer Bert.
        Gegnerwache.zaehle(k, 6.0, "projectile", BERT, 12_000L, a);
        Gegnerwache.zaehle(k, 1.0, "fire_tick", null, 13_000L, a);
        assertEquals(7.0, k.beitraege.get(BERT).schaden, 1e-9);
        assertEquals(11.5, anna.schaden, 1e-9);
        assertEquals(Set.of(ANNA, BERT), k.letzterSchlagMs.keySet(),
                "nur wer selbst traf, steht im Vermerk");

        // Nie doppelt: Summe der Beitraege + Schaden fuer niemanden = schadenGesamt.
        double beitraege = k.beitraege.values().stream().mapToDouble(b -> b.schaden).sum();
        double niemand = 2.0 + 1.5 + 4.0 + 5.0 + 7.0 + 1.0;
        assertEquals(k.schadenGesamt, beitraege + niemand, 1e-9);
        assertEquals(18.5, beitraege, 1e-9);

        // Und das Geld: genau der Topf, nach Beitrag; Clara (nur eingesteckt) faellt
        // unter mindest-prozent oder bekommt ihren kleinen Teil - nie Brand.
        List<Gegnertopf.Beitrag> liste = new ArrayList<>();
        k.beitraege.forEach((u, b) -> liste.add(new Gegnertopf.Beitrag(u, null, b.schaden,
                b.heilung, b.abgewehrt, 0, false)));
        Gegnertopf.Teilung t = Gegnertopf.teile(liste, k.schadenGesamt, 600L, a);
        assertTrue(t.verfallen(), "18,5 von 39 sind Spieler - unter 70 %: Feuerblock, Lava,"
                + " Blitz und Golem");
        assertEquals(0L, t.summe());
    }

    @Test
    @DisplayName("48g-p5 Kein Schlag: Dornen-Rueckschaden und ein Wurf ohne Schaden setzen keinen Vermerk - der Brand bleibt beim Schlaeger")
    void dornenUndWurfSindKeinSchlag() {
        Gegnerwerte w = ausgeliefert();
        Gegnerwerte.Anteilwerte a = w.anteil();
        Gegnerkampf k = kampf(w);
        // Anna schlaegt mit Feueraspekt II.
        Gegnerwache.zaehle(k, 8.0, "entity_attack", ANNA, 1_000L, a);
        // Bert traegt Dornen III und steckt nur ein: der Rueckschaden trifft den Boss.
        Gegnerwache.zaehle(k, 3.0, "thorns", BERT, 2_000L, a);
        // Clara wirft ein Ei: ein eigenes Geschoss, aber ohne Schaden.
        Gegnerwache.zaehle(k, 0.0, "projectile", CLARA, 3_000L, a);
        assertEquals(Set.of(ANNA), k.letzterSchlagMs.keySet(), "Dornen und Ei sind kein Schlag");
        assertEquals(1_000L, k.letzterSchlagMs.get(ANNA));
        // Das Nachbrennen gehoert Anna - nicht dem Dornentraeger, nicht der Eierwerferin.
        Gegnerwache.zaehle(k, 1.0, "fire_tick", null, 4_000L, a);
        assertEquals(9.0, k.beitraege.get(ANNA).schaden, 1e-9);
        // Der Dornenschaden bleibt Berts Beitrag, sein Heilfenster laeuft (wie vor G48).
        Gegnerkampf.Beitrag bert = k.beitraege.get(BERT);
        assertEquals(3.0, bert.schaden, 1e-9);
        assertEquals(2_000L, bert.letzterTrefferMs);
        assertEquals(0.0, k.beitraege.get(CLARA).schaden, 1e-9);
        // Ein echter Schlag mit Schaden bleibt ein Schlag: Rundumschlag, dann Pfeil.
        Gegnerwache.zaehle(k, 2.0, "entity_sweep_attack", BERT, 5_000L, a);
        Gegnerwache.zaehle(k, 1.0, "fire_tick", null, 6_000L, a);
        assertEquals(6.0, bert.schaden, 1e-9);
        Gegnerwache.zaehle(k, 2.0, "projectile", CLARA, 7_000L, a);
        Gegnerwache.zaehle(k, 1.0, "fire_tick", null, 8_000L, a);
        assertEquals(3.0, k.beitraege.get(CLARA).schaden, 1e-9);
        assertEquals(9.0, k.beitraege.get(ANNA).schaden, 1e-9);
        assertEquals(Set.of(ANNA, BERT, CLARA), k.letzterSchlagMs.keySet());
        // Nichts doppelt, nichts verloren: alles ist hier Beitrag.
        double beitraege = k.beitraege.values().stream().mapToDouble(b -> b.schaden).sum();
        assertEquals(k.schadenGesamt, beitraege, 1e-9);
        assertEquals(18.0, beitraege, 1e-9);
    }

    @Test
    @DisplayName("48g-p2 Ereignisweg im Quelltext: nachSchaden zaehlt ueber zaehle, der Vermerk steht an EINER Stelle")
    void ereigniswegImQuelltext() {
        String wache = Quellen.text(Quellen.ordner().resolve("Gegnerwache.java"));
        int nach = wache.indexOf("public void nachSchaden(EntityDamageEvent ereignis)");
        assertTrue(nach > 0);
        String rumpf = wache.substring(nach, wache.indexOf("static void zaehle(", nach));
        assertTrue(rumpf.contains("zaehle(k, schaden, ereignis.getCause().name().toLowerCase("
                + "Locale.ROOT),"), "dieselbe Schreibweise wie immun:");
        assertTrue(rumpf.contains("? spielerHinter(d.getDamager()) : null;"),
                "nur ein Spieler oder sein eigenes Geschoss ist ein Schlag");
        assertFalse(rumpf.contains("k.schadenGesamt +="), "die Zaehlung steht nur in zaehle");
        assertEquals(1, Quellen.zaehle(wache, "letzterSchlagMs.put("));
        // Der Vermerk nur nach der Frage "eigener Schlag?" - Dornen und Ei nicht [Behebung].
        assertEquals(1, Quellen.zaehle(wache, "Gegnertopf.eigenerSchlag("));
        assertTrue(wache.contains("if (Gegnertopf.eigenerSchlag(ursache, schaden, w)) {\n"
                + "                k.letzterSchlagMs.put(wer, nun);"));
        assertEquals(1, Quellen.zaehle(wache, "k.schadenGesamt += schaden;"));
        assertEquals(1, Quellen.zaehle(wache, "Gegnertopf.brandVon("));
        // Brand legt keinen Beitrag an: nur beitraege.get, kein von().
        assertTrue(wache.contains("brand == null ? null : k.beitraege.get(brand);"));
    }

    @Test
    @DisplayName("48g-p3 Leser am Server: Ursachen und Gefolge der ausgelieferten Datei sind bekannt, ein Tippfehler klagt")
    void leserAmServer() {
        ausgeliefert();
        assertEquals(Set.of("ruf"), Bausteintafel.gefolgeTypen());
        for (String u : List.of("fire", "fire_tick", "lava", "fall", "suffocation",
                "drowning", "entity_explosion", "lightning", "entity_attack",
                "entity_sweep_attack", "projectile", "thorns")) {
            assertTrue(Gegnerwerk.ursacheBekannt(u), u);
        }
        for (String u : List.of("feuer", "FIRE", "fire-tick", "")) {
            assertFalse(Gegnerwerk.ursacheBekannt(u), u);
        }
        // Eine vom Betreiber geaenderte Datei: Tippfehler in immun und ruf.wesen, ruf an
        // einem besonderen Mob.
        YamlConfiguration datei = lade("gegner.yml");
        datei.set("arten.grauschatten.immun", List.of("fall", "suffocatoin"));
        datei.set("arten.grauschatten.bausteine.rudel.wesen", "wolff");
        datei.set("arten.moosling.bausteine.hilfe", Map.of("typ", "ruf", "wesen", "zombie"));
        datei.set("anteil.brand-ursachen", List.of("fire", "fire_tik"));
        Gegnerleser.Ergebnis e = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")),
                datei);
        assertEquals(List.of(
                "gegner.yml anteil.brand-ursachen: unbekannte Schadensursache fire_tik - der"
                        + " Eintrag faellt weg.",
                "gegner.yml arten.grauschatten.immun: unbekannte Schadensursache suffocatoin"
                        + " - der Eintrag faellt weg.",
                "gegner.yml arten.grauschatten.bausteine.rudel.wesen: unbekanntes Wesen wolff"
                        + " - die Zeile faellt weg.",
                "gegner.yml arten.moosling.bausteine.hilfe: ruf ruft Gefolge, das gibt es nur"
                        + " bei Minibossen - die Zeile faellt weg."), e.klagen());
        assertEquals(Set.of("fire"), e.werte().anteil().brandUrsachen());
    }

    @Test
    @DisplayName("48g-p4 Bundesmarkt-Ankauf: das Material zaehlt auch bei Besonderheit, Unlesbares faellt weg")
    void ankaufNachMaterial() {
        Warenprobe schlicht = new Warenprobe("Diamant", "schlicht");
        Warenprobe verzaubert = new Warenprobe("Diamantschwert", "verzaubert");
        Warenprobe kaputt = new Warenprobe("Kaputt", "kaputt");
        // Die Tafel steht fuer Shopware::materialVon: Material auch MIT Besonderheit.
        Map<String, String> tafel = Map.of("schlicht", "diamond", "verzaubert",
                "minecraft:diamond_sword");
        List<Kistenshop> shops = List.of(
                shop(null, 4, 40L, schlicht, 1),
                shop(null, 1, 15L, schlicht, 2),
                shop(null, 1, 300L, verzaubert, 3),
                shop(null, 1, 50L, kaputt, 4),
                shop(ANNA, 1, 999L, schlicht, 5));
        List<Kistenshop> unlesbar = new ArrayList<>();
        Map<String, Gegnerankauf.Preis> preise = FreimarkenPlugin.bundankaufpreise(shops,
                ware -> tafel.get(ware.inhalt()), unlesbar::add);
        assertEquals(Map.of("diamond", new Gegnerankauf.Preis(15L, 1),
                "diamond_sword", new Gegnerankauf.Preis(300L, 1)), preise,
                "das verzauberte Schwert zaehlt als Schwert; der hoehere Preis je Stueck;"
                + " ein Spielershop zaehlt nie");
        assertEquals(1, unlesbar.size());
        assertEquals(kaputt, unlesbar.get(0).ware());
        // Verdrahtet: das Plugin fragt das MATERIAL, nicht den Gegenstand ohne Besonderheit.
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        assertEquals(1, Quellen.zaehle(plugin,
                "return bundankaufpreise(shopablage.alle(), Shopware::materialVon,"));
        assertEquals(0, Quellen.zaehle(plugin, "Shopware.gegenstand(shop.ware())"));
    }

    @Test
    @DisplayName("48g-7 Ausgelieferte gegner.yml gegen Ankaufschilder des Bundes: Arten ohne eigene"
            + " Beutetabelle (Vanilla-Bosse) stuerzen nicht ab [23.12.2026, Startabsturz live]")
    void ankaufMitVanillabossen() {
        Gegnerwerte w = ausgeliefert();
        assertTrue(w.arten().values().stream().anyMatch(a -> a.beute() == null),
                "die Vorgabe braucht eine Art ohne Beutetabelle, sonst prueft das hier nichts");
        for (Gegnerwerte.Art art : w.arten().values()) {
            assertEquals(art.beute() == null, w.tabelleVon(art) == null, art.name());
        }
        // JEDE Beute steht auf einem Schild: so laeuft die Rechnung durch alle Arten.
        Map<String, Gegnerankauf.Preis> ankauf = new java.util.TreeMap<>();
        w.beute().values().forEach(t -> t.zeilen().forEach(z -> {
            String m = Gegnerankauf.material(z.gegenstand());
            if (m != null) {
                ankauf.put(m, new Gegnerankauf.Preis(1L, 1));
            }
        }));
        assertTrue(!ankauf.isEmpty());
        assertTrue(Gegnerankauf.pruefe(w, ankauf).tagesbeuteMark() > 0L);
    }

    private static Kistenshop shop(UUID besitzer, int menge, long ankauf, Warenprobe ware,
                                   int x) {
        return new Kistenshop("freimarken:markstadt", x, 70, 0, x, 69, 0, besitzer, menge,
                0L, ankauf, ware, Set.of());
    }
}
