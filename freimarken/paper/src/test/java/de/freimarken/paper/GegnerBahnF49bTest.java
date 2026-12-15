package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerablage;
import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerleser;
import de.freimarken.kern.Gegnertopf;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.SpeicherGegner;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Rand des Drachenabends [14.12.2026, R49b Bahn F49b]: Drachenei des Erstsiegs,
 * Heilkristall als Beitrag, kein Betten-Kaese, Rettungsnetz je Uebernahme, Ansage am Termin
 * beim Erstdrachen, /termine und die Seite der Drachenwartin.
 */
@DisplayName("Rand des Drachenabends (Bahn F49b)")
class GegnerBahnF49bTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    /** Samstag, 19.12.2026, 12:00 Ortszeit - vor dem Abend um 20:00. */
    private static final Instant SAMSTAG_MITTAG = Instant.parse("2026-12-19T11:00:00Z");
    /** Samstag, 19.12.2026, 20:30 Ortszeit - im Fenster (60 Minuten). */
    private static final Instant SAMSTAG_ABEND = Instant.parse("2026-12-19T19:30:00Z");

    private static Path resourcen() {
        return Quellen.ordner().getParent().getParent().getParent().getParent()
                .resolve("resources");
    }

    private static YamlConfiguration lade(String name) {
        return YamlConfiguration.loadConfiguration(new File(resourcen().resolve(name).toString()));
    }

    private static Gegnerwerte werte() {
        Gegnerleser.Ergebnis e = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")),
                lade("gegner.yml"));
        return e.werte();
    }

    private static Gegnerkampf kampf(Gegnerwerte w, String art, String welt,
                                     Gegnerablage.Weg weg) {
        return new Gegnerkampf(UUID.randomUUID(), w.arten().get(art),
                w.welten().get(welt).get(art), welt, weg, null, null, null, null, true, 0L);
    }

    @Test
    @DisplayName("49b-1 - Rettungsnetz: der Drache faengt netz-hoechstens (5), sonst die allgemeine Zahl")
    void netzJeUebernahme() {
        Gegnerwerte w = werte();
        assertEquals(3, w.netzHoechstens(), "rettungsnetz.hoechstens ab Werk");
        assertEquals(5, Gegnerwache.netzHoechstens(kampf(w, "enderdrache", "end",
                Gegnerablage.Weg.UEBERNAHME), w), "netz-hoechstens der Drachenzeile");
        // Eine Uebernahme ohne eigene Zahl (0) - die allgemeine.
        assertEquals(3, Gegnerwache.netzHoechstens(kampf(w, "grosser_waechter", "hochwald",
                Gegnerablage.Weg.UEBERNAHME), w));
        assertEquals(3, Gegnerwache.netzHoechstens(null, w));
    }

    @Test
    @DisplayName("49b-2 - Rettungsnetz: keine der vier Stellen fragt mehr die allgemeine Zahl direkt")
    void netzStellen() throws Exception {
        String quelle = java.nio.file.Files.readString(Quellen.ordner().resolve(
                "Gegnerwache.java"));
        assertEquals(1, quelle.split("w\\.netzHoechstens\\(\\)", -1).length - 1,
                "nur der Helfer fragt die allgemeine Zahl - sonst umgeht eine Netzstelle"
                        + " netz-hoechstens je Uebernahme");
        assertEquals(4, quelle.split("netzHoechstens\\(k, w\\)", -1).length - 1);
    }

    @Test
    @DisplayName("49b-3 - Drachenei: nur bezwinger, nur beim ersten Sieg, an den Toeter mit Anteil")
    void eiEmpfaenger() {
        UUID toeter = UUID.randomUUID();
        UUID gross = UUID.randomUUID();
        List<Gegnertopf.Anteil> anteile = List.of(new Gegnertopf.Anteil(gross, 900L, 900, 0L),
                new Gegnertopf.Anteil(toeter, 100L, 100, 0L));
        assertEquals(toeter, Gegnerwache.eiEmpfaenger(Gegnerwerte.Erstsiegei.BEZWINGER, false,
                toeter, anteile));
        // Toeter ohne Anteil -> der groesste Anteil.
        assertEquals(gross, Gegnerwache.eiEmpfaenger(Gegnerwerte.Erstsiegei.BEZWINGER, false,
                UUID.randomUUID(), anteile));
        // Schon einmal besiegt: kein Ei (Paper bildet ohnehin keins) - kein zweites Ei.
        assertNull(Gegnerwache.eiEmpfaenger(Gegnerwerte.Erstsiegei.BEZWINGER, true, toeter,
                anteile));
        assertNull(Gegnerwache.eiEmpfaenger(Gegnerwerte.Erstsiegei.VANILLA, false, toeter,
                anteile));
        assertNull(Gegnerwache.eiEmpfaenger(Gegnerwerte.Erstsiegei.AUSSTELLEN, false, toeter,
                anteile));
        // Verfallen (keine Anteile): das Ei bleibt am Portal.
        assertNull(Gegnerwache.eiEmpfaenger(Gegnerwerte.Erstsiegei.BEZWINGER, false, toeter,
                List.of()));
    }

    @Test
    @DisplayName("49b-4 - Drachenei: ohne gemerkten Bezwinger bleibt das Ei am Portal (kein Verlust)")
    void eiOhneEmpfaenger() {
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        Gegnerwerte w = werte();
        Gegnerbuch buch = new Gegnerbuch(new SpeicherGegner(), new SpeicherKasse(0L),
                new Speicherzug());
        Gegnerwache wache = new Gegnerwache(null, () -> w, buch, () -> null, x -> "end", null,
                () -> 1_000L, () -> SAMSTAG_ABEND, log);
        UUID welt = UUID.randomUUID();
        assertFalse(wache.eiGemerkt(welt));
        assertFalse(wache.gibErstsiegEi(welt, null), "nichts gemerkt - nicht abbrechen");
    }

    @Test
    @DisplayName("49b-5 - Drachenei: der Hoerer laesst abgebrochene Ereignisse aus (nur das Ei des Erstsiegs)")
    void eiHoererNurErstsieg() throws Exception {
        Method m = Drachenwache.class.getDeclaredMethod("beimEi",
                io.papermc.paper.event.block.DragonEggFormEvent.class);
        EventHandler h = m.getAnnotation(EventHandler.class);
        assertNotNull(h);
        assertTrue(h.ignoreCancelled(), "Paper bricht das Ei spaeterer Siege vorab ab - ohne"
                + " ignoreCancelled gaebe es jede Woche ein Ei");
        // Der Ei-Empfaenger wird im gemeinsamen Siegweg gemerkt (vanillaLohn), nicht bei DYING.
        String quelle = java.nio.file.Files.readString(Quellen.ordner().resolve(
                "Gegnerwache.java"));
        assertEquals(1, quelle.split("merkeErstsiegEi\\(k, anteile, toeter\\);", -1).length - 1);
    }

    @Test
    @DisplayName("49b-6 - Heilkristall: zaehlt als abgewehrt (1000 Punkte), nie als Schaden")
    void kristallBeitrag() {
        Gegnerwerte w = werte();
        Gegnerkampf k = kampf(w, "enderdrache", "end", Gegnerablage.Weg.UEBERNAHME);
        UUID bogen = UUID.randomUUID();
        Gegnerwache.kristallBeitrag(k, bogen, 5L);
        Gegnerwache.kristallBeitrag(k, bogen, 6L);
        Gegnerkampf.Beitrag b = k.beitraege.get(bogen);
        assertEquals(50.0, b.abgewehrt, 1e-9);
        assertEquals(0.0, b.schaden, 1e-9, "ein Kristall ist kein Schaden (70-%-Regel)");
        assertEquals(6L, b.letzterTrefferMs);
        assertEquals(1000L, Math.round(Gegnerwache.KRISTALL_ABGEWEHRT
                * w.anteil().gewichtAbgewehrt()), "ein Kristall = 10 Schaden x gewicht-schaden");
        // Die 70-%-Regel bleibt beim Schaden: ein Schuetze mit Kristallen und ein Kaempfer.
        UUID schwert = UUID.randomUUID();
        Gegnertopf.Teilung t = Gegnertopf.teile(List.of(
                new Gegnertopf.Beitrag(bogen, bogen.toString(), 0.0, 0.0, b.abgewehrt, 0, false),
                new Gegnertopf.Beitrag(schwert, schwert.toString(), 200.0, 0.0, 0.0, 0, false)),
                200.0, 1300L, w.anteil());
        assertFalse(t.verfallen());
        assertEquals(2, t.anteile().size(), "der Kristallschuetze ist dabei");
    }

    @Test
    @DisplayName("49b-7 - Explosionen: Bett und Anker nie, eigene Kristalle nie, Heilkristalle ja")
    void explosionen() {
        // Bett, Seelenanker: Blockexplosion ohne Wesen (bad_respawn_point).
        assertTrue(Drachenwache.explosionOhneSchaden(
                EntityDamageEvent.DamageCause.BLOCK_EXPLOSION, false, false, false));
        // Gezuendetes TNT: ebenfalls BLOCK_EXPLOSION (javap), aber mit dem TNT - es bleibt.
        assertFalse(Drachenwache.explosionOhneSchaden(
                EntityDamageEvent.DamageCause.BLOCK_EXPLOSION, true, false, false),
                "TNT bleibt");
        // Eigener Endkristall: gesperrt; Heilkristall der Saeulen: bleibt.
        assertTrue(Drachenwache.explosionOhneSchaden(
                EntityDamageEvent.DamageCause.ENTITY_EXPLOSION, true, true, false));
        assertFalse(Drachenwache.explosionOhneSchaden(
                EntityDamageEvent.DamageCause.ENTITY_EXPLOSION, true, true, true));
        // Creeper, Feuerball: bleibt.
        assertFalse(Drachenwache.explosionOhneSchaden(
                EntityDamageEvent.DamageCause.ENTITY_EXPLOSION, true, false, false));
        assertFalse(Drachenwache.explosionOhneSchaden(
                EntityDamageEvent.DamageCause.ENTITY_ATTACK, true, false, false));
        assertFalse(Drachenwache.explosionOhneSchaden(
                EntityDamageEvent.DamageCause.PROJECTILE, true, true, false));
    }

    @Test
    @DisplayName("49b-14 - Heilkristall: nur Kristalle aus getHealingCrystals zaehlen und duerfen den Drachen treffen")
    void heilkristallFilter() throws Exception {
        UUID saeule = UUID.randomUUID();
        org.bukkit.entity.EnderCrystal kristall = kristall(saeule, new boolean[] {false});
        // [F49b Behebung] Paper zaehlt nach Lage: ein selbst gesetzter Kristall auf einer
        // Saeulenspitze steht MIT in getHealingCrystals - nur die Marke trennt ihn.
        UUID aufDerSpitze = UUID.randomUUID();
        org.bukkit.entity.EnderCrystal gesetzt = kristall(aufDerSpitze, new boolean[] {true});
        org.bukkit.boss.DragonBattle kampf = (org.bukkit.boss.DragonBattle)
                java.lang.reflect.Proxy.newProxyInstance(
                        org.bukkit.boss.DragonBattle.class.getClassLoader(),
                        new Class<?>[] {org.bukkit.boss.DragonBattle.class},
                        (selbst, m, a) -> "getHealingCrystals".equals(m.getName())
                                ? List.of(kristall, gesetzt) : null);
        assertTrue(Drachenwache.istHeilkristall(kampf, saeule));
        assertFalse(Drachenwache.istHeilkristall(kampf, UUID.randomUUID()),
                "ein Kristall abseits der Saeulen ist kein Heilkristall");
        assertFalse(Drachenwache.istHeilkristall(kampf, aufDerSpitze),
                "ein selbst gesetzter Kristall auf einer Saeule ist kein Heilkristall - sonst"
                        + " Beitrag ohne Drachentreffer und seine Explosion an der Sperre vorbei");
        // Beide Hoerer fragen den Filter bzw. das Kampfgebiet.
        String quelle = java.nio.file.Files.readString(Quellen.ordner().resolve(
                "Drachenwache.java"));
        assertTrue(quelle.contains(
                "if (kampf == null || !istHeilkristall(kampf, kristall.getUniqueId())) {"),
                "der Beitrag zaehlt jeden Kristall - selbst gesetzte waeren farmbar");
        assertTrue(quelle.contains("kristall && heilkristalle.containsKey(von.getUniqueId())"));
        assertTrue(quelle.contains("Math.max(1, a.uebernahme().kampfRadius())"),
                "die Sperre gilt im Kampfgebiet um das Portal");
    }

    /**
     * Ein Endkristall als Attrappe [F49b Behebung]: Kennung und ein Datenbehaelter, dessen
     * Marke {@code marke[0]} ist ({@code set} setzt sie, {@code has} fragt sie).
     */
    private static org.bukkit.entity.EnderCrystal kristall(UUID id, boolean[] marke) {
        org.bukkit.persistence.PersistentDataContainer daten =
                (org.bukkit.persistence.PersistentDataContainer)
                java.lang.reflect.Proxy.newProxyInstance(
                        org.bukkit.persistence.PersistentDataContainer.class.getClassLoader(),
                        new Class<?>[] {org.bukkit.persistence.PersistentDataContainer.class},
                        (selbst, m, a) -> {
                            if ("set".equals(m.getName())
                                    && Drachenwache.GESETZT.equals(a[0])) {
                                marke[0] = true;
                                return null;
                            }
                            if ("has".equals(m.getName())) {
                                return Drachenwache.GESETZT.equals(a[0]) && marke[0];
                            }
                            return null;
                        });
        return (org.bukkit.entity.EnderCrystal) java.lang.reflect.Proxy.newProxyInstance(
                org.bukkit.entity.EnderCrystal.class.getClassLoader(),
                new Class<?>[] {org.bukkit.entity.EnderCrystal.class},
                (selbst, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> id;
                    case "getPersistentDataContainer" -> daten;
                    default -> null;
                });
    }

    @Test
    @DisplayName("49b-16 - Heilkristall: jeder gesetzte Endkristall bekommt die Marke, auch ausserhalb des Abends")
    void kristallMarke() throws Exception {
        boolean[] marke = {false};
        UUID id = UUID.randomUUID();
        org.bukkit.entity.EnderCrystal neu = kristall(id, marke);
        // Ohne Gegnerwache, Werte, Welt: die Marke haengt an nichts davon.
        Drachenwache wache = new Drachenwache(null, null, null, null, null, null, null);
        wache.beimKristallGesetzt(new org.bukkit.event.entity.EntityPlaceEvent(neu, null, null,
                null, org.bukkit.inventory.EquipmentSlot.HAND));
        assertTrue(marke[0], "der gesetzte Kristall traegt die Marke");
        assertTrue(Drachenwache.selbstGesetzt(neu));
        org.bukkit.boss.DragonBattle kampf = (org.bukkit.boss.DragonBattle)
                java.lang.reflect.Proxy.newProxyInstance(
                        org.bukkit.boss.DragonBattle.class.getClassLoader(),
                        new Class<?>[] {org.bukkit.boss.DragonBattle.class},
                        (selbst, m, a) -> "getHealingCrystals".equals(m.getName())
                                ? List.of(neu) : null);
        assertFalse(Drachenwache.istHeilkristall(kampf, id),
                "gesetzt und dann auf der Saeule: zaehlt nicht");
        // Erst nach dem Setzen (MONITOR, ignoreCancelled) - ein abgebrochenes Setzen
        // (Ritual) bringt keinen Kristall in die Welt.
        EventHandler h = Drachenwache.class.getDeclaredMethod("beimKristallGesetzt",
                org.bukkit.event.entity.EntityPlaceEvent.class).getAnnotation(EventHandler.class);
        assertEquals(EventPriority.MONITOR, h.priority());
        assertTrue(h.ignoreCancelled());
        // Eigener Schluesselraum: im Raum "freimarken" hielte der Strukturgriff den Kristall
        // fuer ein Wesen des Plugins.
        assertFalse(Strukturgriff.vomPlugin(java.util.Set.of(),
                java.util.Set.of(Drachenwache.GESETZT.getNamespace())));
    }

    @Test
    @DisplayName("49b-17 - Heilkristall: hoechstens 10 je Drache zaehlen (so viele Saeulen)")
    void kristallObergrenze() throws Exception {
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        Gegnerwerte w = werte();
        Gegnerbuch buch = new Gegnerbuch(new SpeicherGegner(), new SpeicherKasse(0L),
                new Speicherzug());
        Gegnerwache wache = new Gegnerwache(null, () -> w, buch, () -> null, x -> "end", null,
                () -> 1_000L, () -> SAMSTAG_ABEND, log);
        assertEquals(10, Gegnerwache.KRISTALLE_JE_DRACHE);
        UUID drache = UUID.randomUUID();
        for (int i = 0; i < 10; i++) {
            assertTrue(wache.kristallFrei(drache), "Kristall " + (i + 1));
        }
        assertFalse(wache.kristallFrei(drache), "der elfte zaehlt nicht mehr");
        assertTrue(wache.kristallFrei(UUID.randomUUID()), "ein anderer Drache zaehlt neu");
        // Der Beitrag fragt die Grenze, bevor er gutschreibt.
        String quelle = java.nio.file.Files.readString(Quellen.ordner().resolve(
                "Gegnerwache.java"));
        int frage = quelle.indexOf("if (k == null || !kristallFrei(drache.getUniqueId())) {");
        assertTrue(frage > 0, "heilkristallZerstoert fragt die Grenze");
        assertTrue(frage < quelle.indexOf("kristallBeitrag(k, wer.getUniqueId(), jetztMs());"));
    }

    @Test
    @DisplayName("49b-15 - Drachenei: ins Abholfach, einmal, nach der Frist nie; Fach gestoert -> am Portal")
    void eiUebergabe() {
        Serverprobe.einmalSetzen();
        Serverprobe.niemandMehrDa();
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        Gegnerwerte w = werte();
        Gegnerbuch buch = new Gegnerbuch(new SpeicherGegner(), new SpeicherKasse(0L),
                new Speicherzug());
        long[] uhr = {1_000L};
        Gegnerwache wache = new Gegnerwache(null, () -> w, buch, () -> null, x -> "end", null,
                () -> uhr[0], () -> SAMSTAG_ABEND, log);
        List<UUID> fach = new java.util.ArrayList<>();
        boolean[] stoerung = {false};
        wache.gibAnbindung(new Gegnerwache.Anbindung() {
            @Override
            public void insFach(UUID spieler, List<org.bukkit.inventory.ItemStack> stuecke) {
                if (stoerung[0]) {
                    throw new IllegalStateException("Fach gestoert");
                }
                fach.add(spieler);
            }
        });
        UUID welt = UUID.randomUUID();
        UUID bezwinger = UUID.randomUUID();
        // Ein Probestapel ohne Server: die Uebergabe reicht ihn offline nur weiter.
        org.bukkit.inventory.ItemStack ei = new Wesenprobe.Probestapel(
                org.bukkit.Material.DRAGON_EGG, 1);
        wache.merkeEiFuer(welt, bezwinger);
        assertTrue(wache.gibErstsiegEi(welt, ei), "offline: ins Abholfach");
        assertEquals(List.of(bezwinger), fach);
        assertFalse(wache.gibErstsiegEi(welt, ei), "kein zweites Ei");
        // Nach der Frist: nichts (das Ei bleibt am Portal).
        wache.merkeEiFuer(welt, bezwinger);
        uhr[0] += Gegnerwache.EI_FRIST_MS + 1L;
        assertFalse(wache.gibErstsiegEi(welt, ei));
        // Fach gestoert: false - das Ei entsteht am Portal, nicht verloren.
        wache.merkeEiFuer(welt, bezwinger);
        stoerung[0] = true;
        assertFalse(wache.gibErstsiegEi(welt, ei));
        assertEquals(1, fach.size());
    }

    @Test
    @DisplayName("49b-8 - Hoerer: Sperre vor dem Zaehlen (HIGH), Kristall-Beitrag danach (MONITOR)")
    void hoerer() throws Exception {
        EventHandler sperre = Drachenwache.class.getDeclaredMethod("beimExplosionAmDrachen",
                EntityDamageEvent.class).getAnnotation(EventHandler.class);
        assertEquals(EventPriority.HIGH, sperre.priority());
        assertTrue(sperre.ignoreCancelled());
        EventHandler kristall = Drachenwache.class.getDeclaredMethod("beimKristallschaden",
                EntityDamageEvent.class).getAnnotation(EventHandler.class);
        assertEquals(EventPriority.MONITOR, kristall.priority());
        assertTrue(kristall.ignoreCancelled());
    }

    @Test
    @DisplayName("49b-9 - Erstdrache am Termin: eine eigene Ansage statt Schweigen")
    void erstdracheAnsage() {
        assertSame(GegnerSatz.DRACHE_ERSTDRACHE,
                Drachenwache.abendAnsage(Drachenwache.Weckschritt.ERSTDRACHE));
        assertSame(GegnerSatz.DRACHE_WARTET,
                Drachenwache.abendAnsage(Drachenwache.Weckschritt.DRACHE_WARTET));
        assertSame(GegnerSatz.DRACHE_ERWACHT,
                Drachenwache.abendAnsage(Drachenwache.Weckschritt.WECKEN));
        assertNull(Drachenwache.abendAnsage(Drachenwache.Weckschritt.WARTE_AUF_SPIELER));
        assertNull(Drachenwache.abendAnsage(Drachenwache.Weckschritt.NICHTS));
    }

    @Test
    @DisplayName("49b-13 - Erstdrache am Termin: der Takt sagt ihn an (einmal je Fenster, wie wartet)")
    void erstdracheImTakt() throws Exception {
        String quelle = java.nio.file.Files.readString(Quellen.ordner().resolve(
                "Drachenwache.java"));
        assertTrue(quelle.contains("case DRACHE_WARTET, ERSTDRACHE -> {"),
                "der Erstdrache faellt wieder ins Schweigen");
        assertTrue(quelle.contains("gegnerwache.sendeAn(p, abendAnsage(schritt), Einsatz.keine());"));
    }

    @Test
    @DisplayName("49b-10 - Abendstand aus gegner.yml: Samstag 20:00, 60 Minuten, Topf 1300, Netz 5")
    void abendstand() {
        Gegnerwerte w = werte();
        Drachenwache.Abendstand vor = Drachenwache.abendstand(w, SAMSTAG_MITTAG, BERLIN);
        assertNotNull(vor);
        assertNull(vor.laeuft());
        assertEquals("Samstag, 19.12., 20:00", Drachenwache.terminText(vor.termin(), BERLIN));
        assertEquals(60, vor.minuten());
        assertEquals(1300L, vor.topf());
        assertEquals(70, vor.mindestProzent());
        assertEquals(5, vor.netz());
        Drachenwache.Abendstand im = Drachenwache.abendstand(w, SAMSTAG_ABEND, BERLIN);
        assertNotNull(im.laeuft());
        assertEquals("Samstag, 19.12., 20:00", Drachenwache.terminText(im.termin(), BERLIN),
                "im Fenster zeigt er den laufenden Abend");
        assertEquals("21:00", Drachenwache.uhrzeit(im.laeuft().ende(), BERLIN));
    }

    @Test
    @DisplayName("49b-11 - /termine: die Zeile Drachenabend kommt aus gegner.yml, sonst keine")
    void termineZeile() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        TerminBefehle befehle = new TerminBefehle(null, sprache, null, null, null, null, null,
                null);
        assertTrue(befehle.drachenabendZeilen().isEmpty(), "ohne Drachenwache keine Zeile");
        befehle.gibDrachenabend(() -> "Samstag, 19.12., 20:00");
        List<net.kyori.adventure.text.Component> zeilen = befehle.drachenabendZeilen();
        assertEquals(1, zeilen.size());
        String text = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(zeilen.get(0));
        assertTrue(text.contains("Drachenabend") && text.contains("Samstag, 19.12., 20:00"),
                text);
        befehle.gibDrachenabend(() -> {
            throw new IllegalStateException("gestoert");
        });
        assertTrue(befehle.drachenabendZeilen().isEmpty(), "eine Stoerung kostet nur die Zeile");
    }

    @Test
    @DisplayName("49b-12 - Drachenwartin: der Knopf kommt in eine neue Reihe, die Seite zeigt Termin, Topf, Regeln")
    void drachenwartin() {
        Gegnerwerte w = werte();
        Drachenabendseite seite = new Drachenabendseite(
                () -> Drachenwache.abendstand(w, SAMSTAG_MITTAG, BERLIN), () -> BERLIN,
                betrag -> betrag + " Mark");
        // Startseite "noch nicht freigeschaltet": drei Reihen, Fach 13.
        Menuetafel frei = new Menuetafel(DrachenSatz.MENUE_TITEL, 3, List.of(
                new Menuetafel.Eintrag(13, DrachenSatz.MENUE_FREI_NAME,
                        DrachenSatz.MENUE_FREI_ERKLAERUNG, "dragon_egg",
                        new Menuetafel.Ziel.Nichts(), Einsatz.keine())));
        Menuetafel mit = seite.mitKnopf(frei);
        assertEquals(4, mit.zeilen());
        assertTrue(mit.imFach(31).isPresent(), "Knopf unten in der Mitte");
        assertTrue(mit.imFach(13).isPresent(), "die Seite der Figur bleibt");
        // Routen ab Fach 0, eine Reihe.
        Menuetafel routen = new Menuetafel(DrachenSatz.MENUE_TITEL, 1, List.of(
                new Menuetafel.Eintrag(0, DrachenSatz.MENUE_KEINE_NAME,
                        DrachenSatz.MENUE_KEINE_ERKLAERUNG, "barrier",
                        new Menuetafel.Ziel.Nichts(), Einsatz.keine())));
        Menuetafel r = seite.mitKnopf(routen);
        assertEquals(2, r.zeilen());
        assertTrue(r.imFach(13).isPresent());
        // Drachenfluege aus (null) und ohne Drachenabend: unveraendert.
        assertNull(seite.mitKnopf(null));
        Drachenabendseite ohne = new Drachenabendseite(() -> null, () -> BERLIN, b -> "");
        assertSame(frei, ohne.mitKnopf(frei));
        // Die Seite selbst.
        Menuetafel tafel = seite.seite(Drachenabendseite.START);
        assertTrue(tafel.imFach(Drachenabendseite.TERMIN).isPresent());
        assertTrue(tafel.imFach(Drachenabendseite.TOPF).isPresent());
        assertTrue(tafel.imFach(Drachenabendseite.REGEL).isPresent());
        assertTrue(tafel.imFach(Drachenabendseite.ZURUECK).isPresent());
        assertSame(GegnerSatz.DRACHE_MENUE_TERMIN_ERKLAERUNG,
                tafel.imFach(Drachenabendseite.TERMIN).get().erklaerung());
        Drachenabendseite abends = new Drachenabendseite(
                () -> Drachenwache.abendstand(w, SAMSTAG_ABEND, BERLIN), () -> BERLIN,
                betrag -> betrag + " Mark");
        assertSame(GegnerSatz.DRACHE_MENUE_LAEUFT_ERKLAERUNG, abends.seite(
                Drachenabendseite.START).imFach(Drachenabendseite.TERMIN).get().erklaerung());
    }

    @Test
    @DisplayName("49d-1 - Explosionen ab Werk vanilla; gesperrt wirkt nur am Abend (Fenster oder Kampf)")
    void explosionenNurAmAbend() {
        Gegnerwerte w = werte();
        Gegnerwerte.Uebernahme u = w.welten().get("end").get("enderdrache").uebernahme();
        assertEquals(Gegnerwerte.Explosionen.VANILLA, u.explosionen(),
                "der Drache bleibt Vanilla (Nutzerentscheid) - Betten schaden ihm ab Werk");
        assertFalse(Drachenwache.sperreWirkt(Gegnerwerte.Explosionen.VANILLA, true, true));
        assertTrue(Drachenwache.sperreWirkt(Gegnerwerte.Explosionen.GESPERRT, true, false));
        assertTrue(Drachenwache.sperreWirkt(Gegnerwerte.Explosionen.GESPERRT, false, true));
        assertFalse(Drachenwache.sperreWirkt(Gegnerwerte.Explosionen.GESPERRT, false, false),
                "ausserhalb des Abends gilt immer Vanilla");
        String quelle = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Drachenwache.java")));
        int hoerer = quelle.indexOf("public void beimExplosionAmDrachen");
        int frage = quelle.indexOf("if (!sperreWirkt(a.uebernahme().explosionen(), imFenster,",
                hoerer);
        int abbruch = quelle.indexOf("ereignis.setCancelled(true);", hoerer);
        assertTrue(hoerer > 0 && frage > hoerer && frage < abbruch,
                "der Hoerer fragt den Schalter, bevor er abbricht");
        int kampf = quelle.indexOf("gegnerwache.imKampf(drache.getUniqueId())", frage);
        assertTrue(kampf > frage && kampf < abbruch, "im uebernommenen Kampf zaehlt als Abend");
        int fenster = quelle.indexOf(".fenster(jetzt.get(), zone.get(),", hoerer);
        assertTrue(fenster > hoerer && fenster < frage, "das Fenster kommt aus dem Termin");
    }

    @Test
    @DisplayName("49d-3 - Endkristall am Drachen zaehlt fuer den Zuender, Bett und TNT nicht")
    void kristallZaehltFuerZuender() {
        org.bukkit.entity.EnderDragon drache = proxy(org.bukkit.entity.EnderDragon.class);
        org.bukkit.entity.EnderCrystal kristall = proxy(org.bukkit.entity.EnderCrystal.class);
        assertTrue(Gegnerwache.kristallAmDrachen(drache, kristall));
        assertFalse(Gegnerwache.kristallAmDrachen(drache,
                proxy(org.bukkit.entity.TNTPrimed.class)), "TNT bleibt wie bisher");
        assertFalse(Gegnerwache.kristallAmDrachen(proxy(org.bukkit.entity.Wither.class),
                kristall), "nur beim Drachen (Plan)");
        assertFalse(Gegnerwache.kristallAmDrachen(drache, null), "Bett: kein Wesen");
        String quelle = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Gegnerwache.java")));
        int hoerer = quelle.indexOf("public void nachSchaden(EntityDamageEvent ereignis)");
        int frage = quelle.indexOf("kristallAmDrachen(k.boss, d.getDamager())", hoerer);
        int quelleFrage = quelle.indexOf("q.getCausingEntity() instanceof Player p", frage);
        int zaehlen = quelle.indexOf("zaehle(k, schaden,", hoerer);
        assertTrue(hoerer > 0 && frage > hoerer && quelleFrage > frage && quelleFrage < zaehlen,
                "der Zuender wird vor dem Zaehlen aus der Schadensquelle geholt");
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ) {
        return (T) java.lang.reflect.Proxy.newProxyInstance(typ.getClassLoader(),
                new Class<?>[] {typ}, (selbst, m, a) -> null);
    }

    @Test
    @DisplayName("49d-2 - kristall-beitrag und explosionen aus gegner.yml, Unsinn klagt")
    void kristallBeitragEinstellbar() {
        Gegnerwerte w = werte();
        Gegnerkampf k = kampf(w, "enderdrache", "end", Gegnerablage.Weg.UEBERNAHME);
        assertEquals(Gegnerleser.KRISTALL_BEITRAG, k.auftritt.uebernahme().kristallBeitrag());
        assertEquals(25.0, Gegnerwache.kristallMenge(k), 1e-9);
        YamlConfiguration g = lade("gegner.yml");
        g.set("welten.end.enderdrache.kristall-beitrag", 40);
        g.set("welten.end.enderdrache.explosionen", "gesperrt");
        Gegnerwerte.Uebernahme u = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), g)
                .werte().welten().get("end").get("enderdrache").uebernahme();
        assertEquals(40, u.kristallBeitrag());
        assertEquals(Gegnerwerte.Explosionen.GESPERRT, u.explosionen());
        Gegnerkampf vierzig = new Gegnerkampf(UUID.randomUUID(), w.arten().get("enderdrache"),
                Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), g).werte().welten()
                        .get("end").get("enderdrache"), "end", Gegnerablage.Weg.UEBERNAHME,
                null, null, null, null, true, 0L);
        UUID wer = UUID.randomUUID();
        Gegnerwache.kristallBeitrag(vierzig, wer, 1L);
        assertEquals(40.0, vierzig.beitraege.get(wer).abgewehrt, 1e-9);
        g.set("welten.end.enderdrache.explosionen", "aus");
        g.set("welten.end.enderdrache.kristall-beitrag", 5000);
        Gegnerleser.Ergebnis falsch = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), g);
        Gegnerwerte.Uebernahme f = falsch.werte().welten().get("end").get("enderdrache")
                .uebernahme();
        assertEquals(Gegnerwerte.Explosionen.VANILLA, f.explosionen());
        assertEquals(Gegnerleser.KRISTALL_BEITRAG, f.kristallBeitrag());
        assertTrue(falsch.klagen().stream().anyMatch(s -> s.contains("explosionen")),
                String.valueOf(falsch.klagen()));
        assertTrue(falsch.klagen().stream().anyMatch(s -> s.contains("kristall-beitrag")),
                String.valueOf(falsch.klagen()));
    }
}
