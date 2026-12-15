package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerablage;
import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerleser;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.SpeicherGegner;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Minibosse G2 [12.12.2026, Q45]: die ausgelieferte gegner.yml, die Bausteintafel, Riegel. */
@DisplayName("Gegner G2 (Bahn Q45)")
class GegnerBahnQ45Test {

    private static Path resourcen() {
        return Quellen.ordner().getParent().getParent().getParent().getParent()
                .resolve("resources");
    }

    private static YamlConfiguration lade(String name) {
        return YamlConfiguration.loadConfiguration(new File(resourcen().resolve(name).toString()));
    }

    private static Gegnerleser.Ergebnis ausgeliefert() {
        return Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), lade("gegner.yml"));
    }

    @Test
    @DisplayName("45q-p1 Die ausgelieferte gegner.yml liest der echte Leser OHNE Klage")
    void ausgelieferteDatei() {
        Gegnerleser.Ergebnis e = ausgeliefert();
        assertEquals(List.of(), e.klagen());
        assertEquals(37, e.werte().arten().size()); // [R49 A] + 5 Vanilla-Bosse, 2 Hauptleute
        assertEquals(new TreeSet<>(Set.of("hochwald", "kornmark", "vogtei", "stollenberg",
                "nether", "end", "wolkenwerder", "hafenwerder")),
                new TreeSet<>(e.werte().welten().keySet()));
    }

    @Test
    @DisplayName("45q-p2 Obergrenze der Vorgabe: Minibosse 22.000 Mark je Tag, dazu die"
            + " Vanilla-Bosse 8.300 [R49 A] - 30.300")
    void obergrenzeVorgabe() {
        assertEquals(30_300L, Gegnerleser.obergrenzeJeTag(ausgeliefert().werte()));
    }

    @Test
    @DisplayName("45q-p3 Die Vogtei zahlt keinen Topf, jedes Lockmittel kostet mindestens den Topf")
    void vogteiUndLockmittel() {
        Gegnerwerte w = ausgeliefert().werte();
        for (String art : w.welten().get("vogtei").keySet()) {
            assertEquals(0L, w.arten().get(art).topf(), art);
        }
        for (Gegnerwerte.Art a : w.arten().values()) {
            if (a.hatLockmittel()) {
                assertTrue(a.lockmittelPreis() >= a.topf(), a.name());
            }
        }
    }

    @Test
    @DisplayName("45q-p4 Die Bausteintafel hat GENAU die 15 Bausteine des Entwurfs und die 6 aus G47")
    void bausteintafel() {
        // [G47] Die sechs Einzelfaehigkeiten: schwaeche, rueckschlag, unsichtbar, gelassen,
        // knall, boot - zusammen 21.
        assertEquals(new TreeSet<>(Set.of("nahkampf", "treffer", "sprung", "kreis", "wurf",
                "aura", "ruf", "blink", "zug", "stoss", "zorn", "heilung", "schild", "flucht",
                "beimtod", "schwaeche", "rueckschlag", "unsichtbar", "gelassen", "knall",
                "boot")), new TreeSet<>(Bausteintafel.TAFEL.keySet()));
        assertEquals(21, Bausteintafel.TAFEL.size());
    }

    @Test
    @DisplayName("45q-p5 Kein Baustein und keine Wache der Gegner setzt oder bricht einen Block")
    void keinBlock() {
        for (String datei : List.of("Bausteintafel.java", "Gegnerwache.java",
                "Gegnerkampf.java", "Gegnermarke.java", "Gegnerwerk.java")) {
            String text = Quellen.text(Quellen.ordner().resolve(datei));
            for (String verboten : List.of(".setType(", ".setBlockData(", ".breakNaturally(",
                    ".createExplosion(", "strikeLightning(")) {
                assertFalse(text.contains(verboten), datei + " enthaelt " + verboten);
            }
        }
        String wache = Quellen.text(Quellen.ordner().resolve("Gegnerwache.java"));
        for (String riegel : List.of("EntityExplodeEvent", "ExplosionPrimeEvent",
                "EntityChangeBlockEvent", "BlockIgniteEvent")) {
            assertTrue(wache.contains("(" + riegel + " ereignis)"), riegel);
        }
    }

    @Test
    @DisplayName("45q-p6 Lohnregel an EINER Stelle: Verdienstwache fragt Gegnermarke.lohnfaktor")
    void lohnregel() {
        String text = Quellen.text(Quellen.ordner().resolve("Verdienstwache.java"));
        assertEquals(2, text.split("Gegnermarke\\.lohnfaktor\\(", -1).length - 1);
        assertTrue(text.contains("Gegnermarke.istElite(wesen) || !istHaustier(wesen)"));
    }

    @Test
    @DisplayName("45q-p7 Neuladen: gleiche Datei sagt nichts, eine geaenderte Leine eine Zeile")
    void neuladen() {
        Gegnerwerte a = ausgeliefert().werte();
        assertEquals(List.of(), Gegnerwerk.neuladezeilen(a, a));
        YamlConfiguration d = lade("gegner.yml");
        d.set("leine", 30);
        Gegnerwerte b = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), d).werte();
        assertEquals(1, Gegnerwerk.neuladezeilen(a, b).size());
    }

    @Test
    @DisplayName("45q-p8 Fehlende Schluessel der Vorgabe werden genannt, Eintraege unter arten nicht")
    void fehlendeSchluessel() {
        YamlConfiguration vorgabe = lade("gegner.yml");
        YamlConfiguration live = lade("gegner.yml");
        live.set("leine", null);
        live.set("arten.gorm", null);
        assertEquals(List.of("leine"), Gegnerwerk.fehlendeSchluessel(vorgabe.getKeys(true), live));
    }

    @Test
    @DisplayName("45q-p9 Lohnregel am Wesen: Elite mal Faktor trotz Namen, Boss und Glueckstier nie")
    void lohnregelAmWesen() {
        var natural = org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.NATURAL;
        var v = de.freimarken.kern.Verdienstwerte.VORGABE;
        var gewoehnlich = Wesenprobe.haustier(org.bukkit.entity.EntityType.ZOMBIE, null,
                natural, "");
        var elite = Wesenprobe.haustier(org.bukkit.entity.EntityType.ZOMBIE, null, natural,
                "elite:3");
        var glueck = Wesenprobe.haustier(org.bukkit.entity.EntityType.CHICKEN, null, natural,
                "elite:0");
        var boss = Wesenprobe.haustier(org.bukkit.entity.EntityType.WOLF, null, natural,
                "boss");
        var benannt = Wesenprobe.haustier(org.bukkit.entity.EntityType.ZOMBIE, null, natural,
                "name");
        assertEquals(List.of(1, 3, 0, 0, 1), List.of(Gegnermarke.lohnfaktor(gewoehnlich),
                Gegnermarke.lohnfaktor(elite), Gegnermarke.lohnfaktor(glueck),
                Gegnermarke.lohnfaktor(boss), Gegnermarke.lohnfaktor(benannt)));
        assertTrue(Verdienstwache.zahltWesen(v, gewoehnlich));
        assertTrue(Verdienstwache.zahltWesen(v, elite));
        assertFalse(Verdienstwache.zahltWesen(v, glueck));
        assertFalse(Verdienstwache.zahltWesen(v, boss));
        assertFalse(Verdienstwache.zahltWesen(v, benannt));
    }

    @Test
    @DisplayName("45q-p10 Entladener Boss (isValid=false, isDead=true): Rueckzug, kein Platz, keine Erstattung")
    void entladenerBossZiehtSichZurueck() throws Exception {
        // Paper entfernt einen nicht persistenten Boss beim Entladen seines Chunks - danach
        // ist er ungueltig UND "tot" (isDead heisst: zum Entfernen markiert). Ein echter
        // Sieg hat den Kampf in beimTod schon aus kaempfe genommen; was der Takt noch
        // ungueltig findet, ist Rueckzug.
        Serverprobe.einmalSetzen();
        Serverprobe.niemandMehrDa();
        Gegnerwerte w = ausgeliefert().werte();
        Gegnerwerte.Art art = w.arten().values().stream().filter(Gegnerwerte.Art::hatLockmittel)
                .findFirst().orElseThrow();
        SpeicherGegner ablage = new SpeicherGegner();
        SpeicherKasse kasse = new SpeicherKasse(0L);
        Gegnerbuch buch = new Gegnerbuch(ablage, kasse, new Speicherzug());
        UUID beschwoerer = UUID.fromString("00000000-0000-0000-0000-000000004501");
        Instant t0 = Instant.parse("2026-12-13T00:00:00Z");
        UUID id = buch.beginne("hochwald", art.name(), Gegnerablage.Weg.LOCKMITTEL, beschwoerer,
                art.lockmittelPreis(), t0);
        UUID kennung = UUID.fromString("00000000-0000-0000-0000-000000004502");
        LivingEntity boss = (LivingEntity) Proxy.newProxyInstance(
                LivingEntity.class.getClassLoader(), new Class<?>[] {LivingEntity.class},
                (selbst, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> kennung;
                    case "isValid" -> false;
                    case "isDead" -> true;
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "equals" -> selbst == a[0];
                    case "toString" -> "Bossattrappe";
                    default -> throw new UnsupportedOperationException(
                            "Bossattrappe beantwortet " + m.getName() + " nicht.");
                });
        List<String> klagen = new ArrayList<>();
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        log.setLevel(Level.ALL);
        log.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                klagen.add(r.getLevel() + " " + r.getMessage() + " " + r.getThrown());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Gegnerwache wache = new Gegnerwache(null, () -> w, buch, () -> null, x -> "hochwald",
                null, () -> 1_000L, () -> t0, log);
        BossBar leiste = BossBar.bossBar(Component.text(art.anzeige()), 1.0F,
                BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        Gegnerkampf k = new Gegnerkampf(id, art, null, "hochwald",
                Gegnerablage.Weg.LOCKMITTEL, beschwoerer, boss, new Location(null, 0, 64, 0),
                leiste, false, 1_000L);
        Field feld = Gegnerwache.class.getDeclaredField("kaempfe");
        feld.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<UUID, Gegnerkampf> kaempfe = (Map<UUID, Gegnerkampf>) feld.get(wache);
        kaempfe.put(kennung, k);

        wache.takt();

        assertEquals(List.of(), klagen);
        assertEquals(0, wache.laufende());
        assertEquals(Gegnerablage.Stand.RUECKZUG, ablage.kampf(id).stand());
        assertEquals(List.of(), buch.erstatteNachNeustart());
        assertEquals(0L, kasse.guthaben(beschwoerer));
    }

    // ------------------------------------------------------------------ Runde 46 (G3/G4)

    @Test
    @DisplayName("45q-p11 Anbindung verdrahtet: das Plugin setzt sie mit ALLEN vier Antworten")
    void anbindungVerdrahtet() {
        // Die Vorgaben der Anbindung sind stumm (keine Zweitkonten, kein Jaeger, kein Titel,
        // kein Fach) - ein verlorener Block bliebe sonst ueberall gruen.
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        int i = plugin.indexOf("gegnerwache.gibAnbindung(new Gegnerwache.Anbindung() {");
        assertTrue(i > 0, "gibAnbindung fehlt in FreimarkenPlugin");
        int ende = plugin.indexOf("registerEvents(gegnerwache, this);", i);
        assertTrue(ende > i, "die Anbindung steht nicht vor dem Anmelden der Wache");
        String block = plugin.substring(i, ende);
        for (String antwort : List.of("public java.util.Set<java.util.UUID> teilen(",
                "public boolean haeltBeruf(", "public List<String> verleihe(",
                "public void insFach(")) {
            assertTrue(block.contains(antwort), antwort);
        }
    }

    @Test
    @DisplayName("45q-p12 Titel der gegner.yml stehen als Titel nur-belohnung in der config.yml")
    void titelGegenKosmetik() {
        YamlConfiguration gegner = lade("gegner.yml");
        YamlConfiguration config = lade("config.yml");
        var welten = gegner.getConfigurationSection("titel.welten");
        assertTrue(welten != null && !welten.getKeys(false).isEmpty(), "keine Titel");
        Set<String> gegnerwelten = gegner.getConfigurationSection("welten").getKeys(false);
        int n = 0;
        for (String welt : welten.getKeys(false)) {
            assertTrue(gegnerwelten.contains(welt), "Titelwelt ohne Gegner: " + welt);
            for (Map<?, ?> stufe : welten.getMapList(welt)) {
                String k = String.valueOf(stufe.get("kosmetik"));
                String pfad = "muenzhaus.kosmetik.posten." + k;
                assertEquals("titel", config.getString(pfad + ".art"), pfad);
                assertTrue(config.getBoolean(pfad + ".nur-belohnung"), pfad);
                n++;
            }
        }
        assertEquals(21, n); // [B48] je Welt 1, 10 und 50 Siege: 7 + 14
        assertEquals("kornmark", gegner.getString("titel.zaehlt-als.vogtei"));
        // [B48] Der Wochenbeste Bezwinger: ein Titel nur-belohnung, 1500 Mark.
        String woche = "muenzhaus.kosmetik.posten."
                + gegner.getString("titel.wochenbester.kosmetik");
        assertEquals("titel", config.getString(woche + ".art"), woche);
        assertTrue(config.getBoolean(woche + ".nur-belohnung"), woche);
        assertEquals(1500, gegner.getInt("titel.wochenbester.mark"));
    }

    @Test
    @DisplayName("45q-p13 /lockmittel kaufen: unbekannte Art und alter Preis buchen NICHTS")
    void lockmittelKaufAbsagen() {
        Gegnerwerte w = ausgeliefert().werte();
        SpeicherKasse kasse = new SpeicherKasse(5_000L);
        Gegnerbuch buch = new Gegnerbuch(new SpeicherGegner(), kasse, new Speicherzug());
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        UUID wer = UUID.fromString("00000000-0000-0000-0000-000000045101");
        List<Object> gesendet = new ArrayList<>();
        org.bukkit.entity.Player p = (org.bukkit.entity.Player) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {org.bukkit.entity.Player.class},
                (selbst, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> wer;
                    case "sendMessage" -> {
                        gesendet.add(a[0]);
                        yield null;
                    }
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "equals" -> selbst == a[0];
                    case "toString" -> "Kaeuferattrappe";
                    default -> throw new UnsupportedOperationException(
                            "Kaeuferattrappe beantwortet " + m.getName() + " nicht.");
                });
        LockmittelBefehle befehle = new LockmittelBefehle(() -> w, () -> buch, sprache,
                Logger.getAnonymousLogger());
        befehle.kaufe(p, "drache", 900L);
        assertEquals(sprache.bau(GegnerSatz.HAENDLER_UNBEKANNT, 1L,
                Einsatz.von("art", "drache")), gesendet);
        gesendet.clear();
        long preis = w.arten().get("hirschkoenig").lockmittelPreis();
        befehle.kaufe(p, "hirschkoenig", preis - 1L);
        assertEquals(sprache.bau(GegnerSatz.HAENDLER_PREIS, 1L,
                Einsatz.von("preis", sprache.betrag(preis))), gesendet);
        assertEquals(5_000L, kasse.guthaben(wer));
    }

    @Test
    @DisplayName("45q-p14 Vorlauf gescheitert, Zeile schon zu: das Stueck kommt NICHT zurueck")
    void zurueckNurMitGeschlossenerZeile() throws Exception {
        SpeicherGegner ablage = new SpeicherGegner();
        SpeicherKasse kasse = new SpeicherKasse(0L);
        Gegnerbuch buch = new Gegnerbuch(ablage, kasse, new Speicherzug());
        UUID wer = UUID.fromString("00000000-0000-0000-0000-000000045102");
        Instant t0 = Instant.parse("2026-12-13T01:00:00Z");
        UUID kampf = buch.beginne("hochwald", "hirschkoenig", Gegnerablage.Weg.LOCKMITTEL, wer,
                900L, t0);
        // Schon geschlossen (etwa vom Start erstattet): kein zweiter Rueckweg.
        assertEquals(1, buch.erstatteNachNeustart().size());
        List<UUID> insFach = new ArrayList<>();
        Gegnerwache wache = new Gegnerwache(null, () -> ausgeliefert().werte(), buch,
                () -> null, x -> "hochwald", null, () -> 1_000L, () -> t0,
                Logger.getAnonymousLogger());
        wache.gibAnbindung(new Gegnerwache.Anbindung() {
            @Override
            public void insFach(UUID spieler, List<org.bukkit.inventory.ItemStack> stuecke) {
                insFach.add(spieler);
            }
        });
        var zurueck = Gegnerwache.class.getDeclaredMethod("zurueck", UUID.class, UUID.class,
                org.bukkit.inventory.ItemStack.class);
        zurueck.setAccessible(true);
        zurueck.invoke(wache, wer, kampf, null);
        assertEquals(List.of(), insFach);
        assertEquals(900L, kasse.guthaben(wer), "genau einmal erstattet");
        assertEquals(Gegnerablage.Stand.ERSTATTET, ablage.kampf(kampf).stand());
    }

    // ------------------------------------------------ Riegel im Vorlauf [Q45 Nachtlauf]

    /** Ein Lockmittel-Stapel ohne Server: Menge selbst gehalten, Marke im eigenen Bauplan. */
    private static final class Lockstapel extends org.bukkit.inventory.ItemStack {
        private int menge;

        Lockstapel(int menge) {
            this.menge = menge;
        }

        @Override
        public org.bukkit.Material getType() {
            return org.bukkit.Material.PAPER;
        }

        @Override
        public int getAmount() {
            return menge;
        }

        @Override
        public void setAmount(int andere) {
            menge = andere;
        }

        @Override
        public boolean isEmpty() {
            return menge < 1;
        }

        @Override
        public boolean hasItemMeta() {
            return true;
        }

        @Override
        public org.bukkit.inventory.meta.ItemMeta getItemMeta() {
            Object daten = Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {org.bukkit.persistence.PersistentDataContainer.class},
                    (selbst, m, a) -> switch (m.getName()) {
                        case "get" -> Gegnermarke.LOCKMITTEL.equals(a[0]) ? "hirschkoenig"
                                : null;
                        case "hashCode" -> 1;
                        case "equals" -> selbst == a[0];
                        case "toString" -> "Lockdaten";
                        default -> throw new UnsupportedOperationException(
                                "Lockdaten beantwortet " + m.getName() + " nicht.");
                    });
            return (org.bukkit.inventory.meta.ItemMeta) Proxy.newProxyInstance(
                    getClass().getClassLoader(),
                    new Class<?>[] {org.bukkit.inventory.meta.ItemMeta.class},
                    (selbst, m, a) -> switch (m.getName()) {
                        case "getPersistentDataContainer" -> daten;
                        case "hashCode" -> 2;
                        case "equals" -> selbst == a[0];
                        case "toString" -> "Lockbauplan";
                        default -> throw new UnsupportedOperationException(
                                "Lockbauplan beantwortet " + m.getName() + " nicht.");
                    });
        }

        @Override
        public Lockstapel clone() {
            return new Lockstapel(menge);
        }
    }

    private static org.bukkit.entity.Player locker(UUID wer, List<Object> gesendet) {
        return (org.bukkit.entity.Player) Proxy.newProxyInstance(
                GegnerBahnQ45Test.class.getClassLoader(),
                new Class<?>[] {org.bukkit.entity.Player.class},
                (selbst, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> wer;
                    case "getWorld" -> null;
                    case "getLocation" -> new Location(null, 100.5, 64.0, 100.5);
                    case "sendMessage" -> {
                        gesendet.add(a[0]);
                        yield null;
                    }
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "equals" -> selbst == a[0];
                    case "toString" -> "Lockerattrappe";
                    default -> throw new UnsupportedOperationException(
                            "Lockerattrappe beantwortet " + m.getName() + " nicht.");
                });
    }

    /** Offenes Land ohne Einheit und ohne Insel - der Ort erlaubt jedes Lockmittel. */
    private static Gegnerwache.Ortsfrage offenesLand() {
        de.freimarken.kern.Gegnerort.Lage lage = new de.freimarken.kern.Gegnerort.Lage() {
            @Override
            public java.util.Optional<de.freimarken.kern.Einheit> einheit(int x, int z) {
                return java.util.Optional.empty();
            }

            @Override
            public boolean ganzGebaut() {
                return false;
            }

            @Override
            public boolean imFrieden() {
                return false;
            }

            @Override
            public boolean istEigen(de.freimarken.kern.Einheit e, UUID s, int x, int z) {
                return false;
            }

            @Override
            public boolean offenesMeer(int x, int z) {
                return false;
            }
        };
        return new Gegnerwache.Ortsfrage() {
            @Override
            public de.freimarken.kern.Gegnerort.Lage lage(String welt) {
                return lage;
            }

            @Override
            public int inselstufe(String welt, int x, int z, UUID spieler) {
                return -1;
            }
        };
    }

    private static void klick(Gegnerwache wache, org.bukkit.entity.Player p, Lockstapel s) {
        wache.beimLocken(new org.bukkit.event.player.PlayerInteractEvent(p,
                org.bukkit.event.block.Action.RIGHT_CLICK_AIR, s, null, null,
                org.bukkit.inventory.EquipmentSlot.HAND));
    }

    @Test
    @DisplayName("45q-n7 Zwei Rechtsklicks im Vorlauf: EINE Zeile, EIN Stueck weg, beim zweiten ein Satz")
    void einVorlaufJeSpieler() {
        Serverprobe.einmalSetzen();
        Gegnerwerte w = ausgeliefert().werte();
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Instant t0 = Instant.parse("2026-12-13T02:00:00Z");
        UUID wer = UUID.fromString("00000000-0000-0000-0000-000000045107");
        List<Object> gesendet = new ArrayList<>();
        List<Map.Entry<Long, Runnable>> geplant = new ArrayList<>();
        List<UUID> insFach = new ArrayList<>();
        Gegnerwache wache = new Gegnerwache(null, () -> w, buch, () -> sprache,
                x -> "hochwald", offenesLand(), () -> 1_000L, () -> t0,
                Logger.getAnonymousLogger());
        wache.gibPlaner((tat, ticks) -> geplant.add(Map.entry(ticks, tat)));
        wache.gibAnbindung(new Gegnerwache.Anbindung() {
            @Override
            public void insFach(UUID spieler, List<org.bukkit.inventory.ItemStack> stuecke) {
                insFach.add(spieler);
            }
        });
        org.bukkit.entity.Player p = locker(wer, gesendet);
        Lockstapel stapel = new Lockstapel(3);

        klick(wache, p, stapel);
        assertEquals(1, ablage.offene().size());
        assertEquals(2, stapel.getAmount());
        assertEquals(sprache.bau(GegnerSatz.LOCKMITTEL_VORLAUF, 1L, Einsatz.von("name",
                w.arten().get("hirschkoenig").anzeige()).mit("sekunden", w.vorlaufSekunden())),
                gesendet);

        gesendet.clear();
        int geplantVorher = geplant.size();
        klick(wache, p, stapel);
        assertEquals(1, ablage.offene().size(), "keine zweite Zeile");
        assertEquals(2, stapel.getAmount(), "kein zweites Stueck");
        assertEquals(sprache.bau(GegnerSatz.LOCKMITTEL_LAEUFT, 1L, Einsatz.keine()), gesendet);
        assertEquals(geplantVorher, geplant.size(), "kein zweiter Vorlauf");

        // Der Vorlauf endet (Spieler abgemeldet): Zeile zu, Stueck ins Fach, Riegel frei.
        Serverprobe.niemandMehrDa();
        geplant.stream().max(Map.Entry.comparingByKey()).orElseThrow().getValue().run();
        assertEquals(List.of(wer), insFach);
        assertEquals(0, ablage.offene().size());
        klick(wache, p, stapel);
        assertEquals(1, ablage.offene().size(), "nach dem Vorlauf geht der naechste");
        assertEquals(1, stapel.getAmount());
    }

    @Test
    @DisplayName("45q-n8 Ein Vorlauf belegt einen Platz: bei hoechstens-gleichzeitig 1 wird der Zweite abgewiesen")
    void vorlaufBelegtPlatz() {
        Serverprobe.einmalSetzen();
        YamlConfiguration gegner = lade("gegner.yml");
        gegner.set("hoechstens-gleichzeitig", 1);
        Gegnerleser.Ergebnis e = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), gegner);
        assertEquals(List.of(), e.klagen());
        Gegnerwerte w = e.werte();
        assertEquals(1, w.hoechstensGleichzeitig());
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Instant t0 = Instant.parse("2026-12-13T02:00:00Z");
        Gegnerwache wache = new Gegnerwache(null, () -> w, buch, () -> sprache,
                x -> "hochwald", offenesLand(), () -> 1_000L, () -> t0,
                Logger.getAnonymousLogger());
        wache.gibPlaner((tat, ticks) -> { });
        List<Object> ersterHoert = new ArrayList<>();
        List<Object> zweiterHoert = new ArrayList<>();
        Lockstapel erster = new Lockstapel(1);
        Lockstapel zweiter = new Lockstapel(1);
        klick(wache, locker(UUID.fromString("00000000-0000-0000-0000-000000045108"),
                ersterHoert), erster);
        klick(wache, locker(UUID.fromString("00000000-0000-0000-0000-000000045109"),
                zweiterHoert), zweiter);
        assertEquals(1, ablage.offene().size());
        assertEquals(0, erster.getAmount());
        assertEquals(1, zweiter.getAmount(), "dem Zweiten wird nichts genommen");
        assertEquals(sprache.bau(GegnerSatz.LOCKMITTEL_VOLL, 1L, Einsatz.keine()), zweiterHoert);
    }
}
