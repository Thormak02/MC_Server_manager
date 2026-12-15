package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerleser;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.SpeicherGegner;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Minibosse Rest B [13.12.2026, G47]: die sechs Einzelfaehigkeiten an den Arten des
 * Entwurfs, der Elite-Takt (Eintragen, Austragen), der zurueckgeschlagene Feuerball und der
 * Weltschutz im Quelltext.
 */
@DisplayName("Gegner Rest B (Bahn G47)")
class GegnerBahnG47Test {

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

    /** Der erste Baustein dieses Typs der Art - oder ein Fehlschlag mit Namen. */
    private static Gegnerwerte.Baustein baustein(Gegnerwerte w, String art, String typ) {
        Gegnerwerte.Art a = w.arten().get(art);
        assertNotNull(a, art);
        return a.bausteine().stream().filter(b -> typ.equals(b.typ())).findFirst()
                .orElseThrow(() -> new AssertionError(art + " hat keinen Baustein " + typ));
    }

    @Test
    @DisplayName("47g-p1 Jede Einzelfaehigkeit haengt an den Arten des Entwurfs, mit ihren Zahlen")
    void einzelfaehigkeitenAnDenArten() {
        Gegnerwerte w = ausgeliefert();
        Gegnerwerte.Baustein brennt = baustein(w, "erntewaechter", "schwaeche");
        assertEquals(List.of("fire", "fire_tick"), Bausteintafel.liste(brennt, "ursachen"),
                "lava nie: die Lavafalle zaehlt fuer keinen Spieler");
        assertEquals(150, brennt.zahl("prozent", 0));
        Gegnerwerte.Baustein zurueck = baustein(w, "glutmutter", "rueckschlag");
        assertEquals(12.0, de.freimarken.kern.Bausteinrechnung.rueckschlag(
                zurueck.kommazahl("grund", 0), zurueck.zahl("prozent", 0)), 1e-9,
                "trifft doppelt: 2 x 6");
        assertEquals(6.0, baustein(w, "schattenwanderer", "unsichtbar").kommazahl("abstand", 0),
                1e-9);
        baustein(w, "schattenwanderer", "gelassen");
        Gegnerwerte.Baustein knall = baustein(w, "sturmkriecher", "knall");
        assertEquals(4.0, knall.kommazahl("radius", 0), 1e-9);
        baustein(w, "haldor", "boot");
        baustein(w, "jormund", "boot");
        // Elite-Takt-Bausteine: Stampfkreis und "haelt Abstand".
        assertEquals("selbst", baustein(w, "magmakoloss", "kreis").text("mitte", ""));
        baustein(w, "grubenschuetze", "flucht");
        baustein(w, "knochenpilger", "flucht");
        // Nur diese Arten haben die neuen Faehigkeiten - nichts streut.
        Map<String, List<String>> soll = Map.of("schwaeche", List.of("erntewaechter"),
                "rueckschlag", List.of("glutmutter"), "unsichtbar", List.of("schattenwanderer"),
                "gelassen", List.of("schattenwanderer"), "knall", List.of("sturmkriecher"),
                "boot", List.of("haldor", "jormund"));
        soll.forEach((typ, arten) -> assertEquals(arten, w.arten().values().stream()
                .filter(a -> a.bausteine().stream().anyMatch(b -> typ.equals(b.typ())))
                .map(Gegnerwerte.Art::name).sorted().toList(), typ));
    }

    @Test
    @DisplayName("47g-p2 Kein besonderer Mob ruft Gefolge, und der Elite-Takt ueberspringt ruf")
    void eliteOhneRuf() {
        for (Gegnerwerte.Art a : ausgeliefert().arten().values()) {
            if (a.stufe() == Gegnerwerte.Stufe.ELITE) {
                for (Gegnerwerte.Baustein b : a.bausteine()) {
                    assertFalse(Bausteintafel.TAFEL.get(b.typ()).ruftGefolge(), a.name());
                }
            }
        }
        String wache = Quellen.text(Quellen.ordner().resolve("Gegnerwache.java"));
        assertTrue(wache.contains("(!mitGefolge && wirkung.ruftGefolge())"));
        assertTrue(wache.contains("bausteine(e, nun, e.lebenProzent(e.boss.getHealth(), hoechst),"
                + " false);"));
        assertTrue(wache.contains("bausteine(k, nun, prozent, true);"));
        assertTrue(Bausteintafel.TAFEL.get("ruf").ruftGefolge());
    }

    @Test
    @DisplayName("47g-p3 Weltschutz im Quelltext: Knall ohne Explosion, Geschossmarke, Boot, Ortsregel im Takt")
    void weltschutzImQuelltext() {
        String tafel = Quellen.text(Quellen.ordner().resolve("Bausteintafel.java"));
        String wache = Quellen.text(Quellen.ordner().resolve("Gegnerwache.java"));
        for (String verboten : List.of(".setType(", ".setBlockData(", ".breakNaturally(",
                ".createExplosion(", "strikeLightning(", ".setInvisible(", "INFINITE_DURATION",
                ".setPersistent(true")) {
            assertFalse(tafel.contains(verboten), "Bausteintafel enthaelt " + verboten);
            assertFalse(wache.contains(verboten), "Gegnerwache enthaelt " + verboten);
        }
        // Der Knall ist Schaden der Art Explosion OHNE Explosion; die Vanilla-Explosion wird
        // abgesagt und das Wesen entfernt.
        assertTrue(tafel.contains("DamageSource.builder(DamageType.EXPLOSION)"));
        assertTrue(wache.contains("Bausteintafel.Wirkung::ersetztExplosion"));
        assertTrue(wache.contains("ereignis.setCancelled(true);\n                try {\n"
                + "                    Bausteintafel.TAFEL.get(b.typ()).explosion(l, b);"));
        // Jedes Geschoss eines markierten Wesens traegt die Marke - auch Wurf-Geschosse.
        assertTrue(tafel.contains("Gegnermarke.markiereGeschoss(g);"));
        for (String ereignis : List.of("ProjectileLaunchEvent", "EndermanAttackPlayerEvent",
                "VehicleDestroyEvent", "EntitiesUnloadEvent", "EntitiesLoadEvent")) {
            assertTrue(wache.contains("(" + ereignis + " ereignis)"), ereignis);
        }
        // Kistenboot bleibt heil (keine Ladung verloren).
        assertTrue(wache.contains("if (boot instanceof InventoryHolder) {\n            return;"));
        // Die Ortsregel im Takt: EINE Frage an Gegnerort, fuer Boss UND Gefolge.
        assertEquals(1, wache.split("Gegnerort\\.bleibt\\(", -1).length - 1);
        assertTrue(wache.contains("} else if (!bleibt(k, hier)) {"));
        assertTrue(wache.contains("|| !bleibt(k, gl)) {"));
    }

    /** Ein Datenbehaelter, der nur die genannten Marken traegt (Wert: der Text). */
    private static PersistentDataContainer marken(Map<String, Object> werte) {
        return (PersistentDataContainer) Proxy.newProxyInstance(
                PersistentDataContainer.class.getClassLoader(),
                new Class<?>[] {PersistentDataContainer.class},
                (selbst, m, a) -> switch (m.getName()) {
                    case "has" -> werte.containsKey(a[0].toString());
                    case "get" -> werte.get(a[0].toString());
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "equals" -> selbst == a[0];
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private static <T> T attrappe(Class<T> art, Map<String, Object> antworten) {
        return art.cast(Proxy.newProxyInstance(art.getClassLoader(), new Class<?>[] {art},
                (selbst, m, a) -> {
                    if (m.getName().equals("hashCode")) {
                        return System.identityHashCode(selbst);
                    }
                    if (m.getName().equals("equals")) {
                        return selbst == a[0];
                    }
                    if (m.getName().equals("toString")) {
                        return art.getSimpleName() + "-Attrappe";
                    }
                    if (!antworten.containsKey(m.getName())) {
                        throw new UnsupportedOperationException(art.getSimpleName()
                                + "-Attrappe beantwortet " + m.getName() + " nicht.");
                    }
                    Object w = antworten.get(m.getName());
                    return w instanceof java.util.function.Supplier<?> s ? s.get() : w;
                }));
    }

    @Test
    @DisplayName("47g-p4 Zurueckgeschlagener Feuerball: erkannt am Geschoss, Aufprall wie Explosion; Riegel haelt")
    void zurueckgeschlagenerFeuerball() {
        Player spieler = attrappe(Player.class, Map.of("getPersistentDataContainer",
                marken(Map.of())));
        LivingEntity ghast = attrappe(LivingEntity.class, Map.of("getPersistentDataContainer",
                marken(Map.of("freimarken:gegner", "glutmutter:x"))));
        Fireball markiert = attrappe(Fireball.class, Map.of("getPersistentDataContainer",
                marken(Map.of("freimarken:gegner_geschoss", (byte) 1)), "getShooter", spieler));
        Fireball eigen = attrappe(Fireball.class, Map.of("getPersistentDataContainer",
                marken(Map.of("freimarken:gegner_geschoss", (byte) 1)), "getShooter", ghast));
        Fireball fremd = attrappe(Fireball.class, Map.of("getPersistentDataContainer",
                marken(Map.of()), "getShooter", spieler));
        assertTrue(Gegnerwache.zurueckgeschlagen(markiert),
                "Aufprall UND Explosion: Vanilla gibt beiden 1000 - wie viel zaehlt, sagt der"
                + " Baustein (47g-p7)");
        assertFalse(Gegnerwache.zurueckgeschlagen(eigen),
                "noch vom Ghast - nicht zurueckgeschlagen");
        assertFalse(Gegnerwache.zurueckgeschlagen(fremd),
                "ein Feuerball ohne Marke ist keiner des Gegners");
        assertFalse(Gegnerwache.zurueckgeschlagen(null));
        // WELTSCHUTZ: Der Schuetze ist jetzt ein Spieler - die Marke haelt den Riegel.
        assertTrue(Gegnermarke.markiertOderGeschoss(markiert));
        assertFalse(Gegnermarke.markiertOderGeschoss(fremd));
    }

    @Test
    @DisplayName("47g-p5 Elite-Takt: Laden traegt ein, Entladen und Ungueltig tragen aus, Abschalten leert - das Wesen bleibt")
    void eliteTaktLebenslauf() {
        Gegnerwerte w = ausgeliefert();
        List<String> klagen = new ArrayList<>();
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        log.setLevel(Level.ALL);
        log.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                klagen.add(r.getLevel() + " " + r.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Instant t0 = Instant.parse("2026-12-13T05:00:00Z");
        Gegnerwache wache = new Gegnerwache(null, () -> w,
                new Gegnerbuch(new SpeicherGegner(), new SpeicherKasse(0L), new Speicherzug()),
                () -> null, x -> "stollenberg", null, () -> 1_000L, () -> t0, log);
        AtomicBoolean gueltig = new AtomicBoolean(true);
        AtomicBoolean entfernt = new AtomicBoolean(false);
        UUID kennung = UUID.fromString("00000000-0000-0000-0000-000000004701");
        java.util.HashMap<String, Object> antworten = new java.util.HashMap<>();
        antworten.put("getUniqueId", kennung);
        antworten.put("isValid", (java.util.function.Supplier<Boolean>) gueltig::get);
        antworten.put("getPersistentDataContainer",
                marken(Map.of("freimarken:elite", "grubenschuetze")));
        antworten.put("getWorld", null);
        antworten.put("getLocation", (java.util.function.Supplier<Location>)
                () -> new Location(null, 0, -20, 0));
        antworten.put("remove", (java.util.function.Supplier<Object>) () -> {
            entfernt.set(true);
            return null;
        });
        LivingEntity schuetze = attrappe(LivingEntity.class, antworten);
        Entity anderes = attrappe(Entity.class, Map.of("getUniqueId", UUID.randomUUID(),
                "getPersistentDataContainer", marken(Map.of())));

        java.util.HashMap<String, Object> ohneWelt = new java.util.HashMap<>();
        ohneWelt.put("getWorld", null);
        org.bukkit.Chunk brocken = attrappe(org.bukkit.Chunk.class, ohneWelt);
        wache.beimLaden(new EntitiesLoadEvent(brocken, List.of(schuetze, anderes)));
        assertEquals(1, wache.eliteImTakt(), "der gespeicherte besondere Mob ist zurueck");
        wache.beimLaden(new EntitiesLoadEvent(brocken, List.of(schuetze)));
        assertEquals(1, wache.eliteImTakt(), "nie doppelt");

        wache.beimEntladen(new EntitiesUnloadEvent(brocken, List.of(schuetze)));
        assertEquals(0, wache.eliteImTakt(), "Entladen traegt aus");

        wache.beimLaden(new EntitiesLoadEvent(brocken, List.of(schuetze)));
        assertEquals(1, wache.eliteImTakt());
        gueltig.set(false);
        wache.takt();
        assertEquals(0, wache.eliteImTakt(), "ungueltig: ausgetragen im Takt");

        gueltig.set(true);
        wache.beimLaden(new EntitiesLoadEvent(brocken, List.of(schuetze)));
        assertEquals(1, wache.eliteImTakt());
        wache.beende();
        assertEquals(0, wache.eliteImTakt(), "Abschalten leert den Takt");
        assertFalse(entfernt.get(), "ein besonderer Mob ist ein normales Wesen - er bleibt");
        assertEquals(List.of(), klagen);
    }

    @Test
    @DisplayName("47g-p6 Die Tafel kennt jede neue Faehigkeit an GENAU einer Stelle")
    void tafelHaken() {
        assertTrue(Bausteintafel.TAFEL.get("knall").ersetztExplosion());
        assertTrue(Bausteintafel.TAFEL.get("gelassen").gelassen());
        assertTrue(Bausteintafel.TAFEL.get("boot").schuetztBoot());
        long ersetzt = Bausteintafel.TAFEL.values().stream()
                .filter(Bausteintafel.Wirkung::ersetztExplosion).count();
        long gelassen = Bausteintafel.TAFEL.values().stream()
                .filter(Bausteintafel.Wirkung::gelassen).count();
        long boot = Bausteintafel.TAFEL.values().stream()
                .filter(Bausteintafel.Wirkung::schuetztBoot).count();
        assertEquals(List.of(1L, 1L, 1L), List.of(ersetzt, gelassen, boot));
        for (String ereignis : List.of("schwaeche", "rueckschlag", "gelassen", "knall", "boot")) {
            assertFalse(Bausteintafel.TAFEL.get(ereignis).imTakt(), ereignis + " ist kein Takt");
        }
        assertTrue(Bausteintafel.TAFEL.get("unsichtbar").imTakt());
        // Schwaeche und Rueckschlag wirken ueber getroffen - ohne Takt-Eintrag.
        Gegnerwerte.Baustein brennt = new Gegnerwerte.Baustein("brennt", "schwaeche",
                Map.of("ursachen", List.of("fire"), "prozent", 150));
        Gegnerwerte.Baustein zurueck = new Gegnerwerte.Baustein("zurueck", "rueckschlag",
                Map.of("grund", 6, "prozent", 200));
        Bausteintafel.Schlag feuer = new Bausteintafel.Schlag("fire", false, false, 0L);
        Bausteintafel.Schlag ball = new Bausteintafel.Schlag("projectile", true, true, 0L);
        assertEquals(6.0, Bausteintafel.TAFEL.get("schwaeche").getroffen(null, brennt, 4.0,
                feuer), 1e-9);
        assertEquals(4.0, Bausteintafel.TAFEL.get("schwaeche").getroffen(null, brennt, 4.0,
                ball), 1e-9);
        assertEquals(12.0, Bausteintafel.TAFEL.get("rueckschlag").getroffen(null, zurueck,
                1000.0, ball), 1e-9, "statt 1000: doppelt");
        assertEquals(4.0, Bausteintafel.TAFEL.get("rueckschlag").getroffen(null, zurueck, 4.0,
                feuer), 1e-9);
    }

    @Test
    @DisplayName("47g-p7 Explosion nach Rueckschlag: abgesagt statt 0 (G48), der Aufprall bleibt 12")
    void explosionNachRueckschlag() {
        // Vanilla (Ghast.isReflectedFireball): auch die Explosion eines zurueckgeschlagenen
        // Feuerballs traegt den Ball als direkte Quelle und den Spieler als Verursacher - also
        // 1000 Schaden. Paper zieht nur lastHurt (12) ab; ohne Riegel blieben 988.
        Player spieler = attrappe(Player.class, Map.of("getPersistentDataContainer",
                marken(Map.of())));
        LivingEntity ghast = attrappe(LivingEntity.class, Map.of("getPersistentDataContainer",
                marken(Map.of("freimarken:gegner", "glutmutter:x"))));
        Fireball markiert = attrappe(Fireball.class, Map.of("getPersistentDataContainer",
                marken(Map.of("freimarken:gegner_geschoss", (byte) 1)), "getShooter", spieler));
        Fireball eigen = attrappe(Fireball.class, Map.of("getPersistentDataContainer",
                marken(Map.of("freimarken:gegner_geschoss", (byte) 1)), "getShooter", ghast));
        Fireball fremd = attrappe(Fireball.class, Map.of("getPersistentDataContainer",
                marken(Map.of()), "getShooter", spieler));
        Gegnerwerte.Baustein zurueck = baustein(ausgeliefert(), "glutmutter", "rueckschlag");
        Bausteintafel.Wirkung rueckschlag = Bausteintafel.TAFEL.get("rueckschlag");
        // Die Ursache wie in beimSchaden: der Name der Bukkit-Ursache, klein.
        String explosion = DamageCause.ENTITY_EXPLOSION.name().toLowerCase(Locale.ROOT);
        String geschoss = DamageCause.PROJECTILE.name().toLowerCase(Locale.ROOT);
        Bausteintafel.Schlag knall = new Bausteintafel.Schlag(explosion, true,
                Gegnerwache.zurueckgeschlagen(markiert), 0L);
        // [G48] Abgesagt statt 0: Schaden 0 setzte bei Paper lastHurt auf 0 - der
        // Trefferschutz des Aufpralls fiele weg.
        assertTrue(rueckschlag.sagtAb(zurueck, knall),
                "die Explosion des zurueckgeschlagenen Balls zaehlt nicht noch einmal");
        Bausteintafel.Schlag aufprall = new Bausteintafel.Schlag(geschoss, true,
                Gegnerwache.zurueckgeschlagen(markiert), 0L);
        assertFalse(rueckschlag.sagtAb(zurueck, aufprall), "der Aufprall zaehlt");
        assertEquals(12.0, rueckschlag.getroffen(null, zurueck, 1000.0, aufprall), 1e-9,
                "der Aufprall trifft doppelt: 2 x 6");
        // Gegenproben: Explosionen, die kein zurueckgeschlagener Ball des Gegners sind,
        // bleiben, wie sie sind.
        for (Fireball ball : List.of(eigen, fremd)) {
            Bausteintafel.Schlag anderer = new Bausteintafel.Schlag(explosion, true,
                    Gegnerwache.zurueckgeschlagen(ball), 0L);
            assertFalse(rueckschlag.sagtAb(zurueck, anderer));
            assertEquals(9.0, rueckschlag.getroffen(null, zurueck, 9.0, anderer), 1e-9,
                    ball == eigen ? "noch vom Ghast" : "ohne Marke");
        }
        Bausteintafel.Schlag creeper = new Bausteintafel.Schlag(explosion, false,
                Gegnerwache.zurueckgeschlagen(null), 0L);
        assertFalse(rueckschlag.sagtAb(zurueck, creeper));
        assertEquals(9.0, rueckschlag.getroffen(null, zurueck, 9.0, creeper), 1e-9,
                "ein Creeper o. ae.");
        // Die Wache sagt ab, BEVOR ein Baustein den Schaden setzt [G48].
        String wache = Quellen.text(Quellen.ordner().resolve("Gegnerwache.java"));
        int absage = wache.indexOf("wirkung.sagtAb(b, schlag)");
        assertTrue(absage > 0 && wache.indexOf("ereignis.setCancelled(true);", absage)
                < wache.indexOf("ereignis.setDamage(Math.max(0.0, schaden));", absage));
        assertEquals(1, Quellen.zaehle(wache, ".sagtAb("));
        // Kein anderer Baustein sagt eine Explosion oder einen Aufprall ab.
        for (Map.Entry<String, Bausteintafel.Wirkung> e : Bausteintafel.TAFEL.entrySet()) {
            if (!e.getKey().equals("rueckschlag")) {
                assertFalse(e.getValue().sagtAb(zurueck, knall), e.getKey());
            }
        }
    }
}
