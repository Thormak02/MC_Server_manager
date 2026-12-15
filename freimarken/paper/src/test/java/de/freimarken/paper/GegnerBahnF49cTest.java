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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Rand der Vanilla-Bosse ohne Drachenabend [14.12.2026, R49b Bahn F49c]: Wither-Erstattung
 * nach einem Absturz (nie doppelt), Monument-Zeile, Bausteintafel (ruf mitte: portal,
 * bei-phase, dragon_fireball), Portalwache im End, Baustein-Ansage, Jaegerlohn bei VERFALLEN.
 */
@DisplayName("Rand der Vanilla-Bosse (Bahn F49c)")
class GegnerBahnF49cTest {

    private static final Instant T0 = Instant.parse("2026-12-14T10:00:00Z");
    private static final Map<String, Integer> WITHER_ERSTATTUNG = Map.of(
            "wither_skeleton_skull", 3, "soul_sand", 4);

    private static Path resourcen() {
        return Quellen.ordner().getParent().getParent().getParent().getParent()
                .resolve("resources");
    }

    private static YamlConfiguration lade(String name) {
        return YamlConfiguration.loadConfiguration(new File(resourcen().resolve(name).toString()));
    }

    private static Gegnerwerte werte() {
        return Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), lade("gegner.yml"))
                .werte();
    }

    private static Logger stumm() {
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        return log;
    }

    /** Ein Fach, das mitschreibt. */
    private static final class Fach implements Gegnerwerk.Fach {
        final List<UUID> an = new ArrayList<>();
        final List<Map<String, Integer>> was = new ArrayList<>();

        @Override
        public void lege(UUID spieler, Map<String, Integer> stuecke) {
            an.add(spieler);
            was.add(stuecke);
        }
    }

    /** Ein Wesen als Attrappe: zaehlt remove(), hat einen PDC im Speicher. */
    static final class Attrappe {
        final UUID kennung = UUID.randomUUID();
        final Map<NamespacedKey, Object> pdc = new HashMap<>();
        int entfernt;
        boolean gueltig = true;
        final LivingEntity wesen;

        Attrappe() {
            PersistentDataContainer behaelter = (PersistentDataContainer) Proxy.newProxyInstance(
                    PersistentDataContainer.class.getClassLoader(),
                    new Class<?>[] {PersistentDataContainer.class},
                    (selbst, m, a) -> switch (m.getName()) {
                        case "has" -> pdc.containsKey((NamespacedKey) a[0]);
                        case "get" -> pdc.get((NamespacedKey) a[0]);
                        case "set" -> pdc.put((NamespacedKey) a[0], a[2]);
                        case "remove" -> pdc.remove((NamespacedKey) a[0]);
                        case "hashCode" -> System.identityHashCode(selbst);
                        case "equals" -> selbst == a[0];
                        default -> throw new UnsupportedOperationException(m.getName());
                    });
            wesen = (LivingEntity) Proxy.newProxyInstance(LivingEntity.class.getClassLoader(),
                    new Class<?>[] {LivingEntity.class}, (selbst, m, a) -> switch (m.getName()) {
                        case "getUniqueId" -> kennung;
                        case "isValid" -> gueltig;
                        case "isDead" -> !gueltig;
                        case "remove" -> {
                            entfernt++;
                            gueltig = false;
                            yield null;
                        }
                        case "getPersistentDataContainer" -> behaelter;
                        case "getAttribute", "customName" -> null;
                        case "hashCode" -> System.identityHashCode(selbst);
                        case "equals" -> selbst == a[0];
                        case "toString" -> "Vanilla-Attrappe";
                        default -> throw new UnsupportedOperationException(
                                "Attrappe beantwortet " + m.getName() + " nicht.");
                    });
        }
    }

    // ------------------------------------------------------------ 1. Erstattung

    @Test
    @DisplayName("49c-1 Absturz: der naechste Start erstattet dem Erbauer EINMAL ins Fach")
    void absturzErstattetEinmal() {
        Gegnerwerte w = werte();
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
        UUID erbauer = UUID.randomUUID();
        UUID id = buch.beginne("nether", "wither", Gegnerablage.Weg.UEBERNAHME, erbauer, 0L,
                T0);
        Fach fach = new Fach();
        assertEquals(1, Gegnerwerk.erstatteNachAbsturz(w, ablage, new Speicherzug(), fach,
                stumm()));
        assertEquals(List.of(erbauer), fach.an);
        assertEquals(List.of(WITHER_ERSTATTUNG), fach.was);
        assertEquals(Gegnerablage.Stand.ERSTATTET, ablage.kampf(id).stand());
        // Ein zweiter Start und die Lockmittel-Schleife danach: nichts mehr.
        assertEquals(0, Gegnerwerk.erstatteNachAbsturz(w, ablage, new Speicherzug(), fach,
                stumm()));
        assertTrue(buch.erstatteNachNeustart().isEmpty());
        assertEquals(1, fach.an.size(), "nie doppelt");
        assertEquals(Gegnerablage.Stand.ERSTATTET, ablage.kampf(id).stand());
    }

    @Test
    @DisplayName("49c-2 Geordnetes Abschalten erstattet und schliesst - der Start danach erstattet NICHT")
    void abschaltenDannStartNichtDoppelt() throws Exception {
        Serverprobe.einmalSetzen();
        Serverprobe.niemandMehrDa();
        Gegnerwerte w = werte();
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
        UUID erbauer = UUID.randomUUID();
        UUID id = buch.beginne("nether", "wither", Gegnerablage.Weg.UEBERNAHME, erbauer, 0L,
                T0);
        Gegnerwache wache = new Gegnerwache(null, () -> w, buch, () -> null, x -> "nether",
                null, () -> 1_000L, () -> T0, stumm());
        Attrappe a = new Attrappe();
        Gegnermarke.markiereVanilla(a.wesen, "wither", false, -1.0);
        // Die Erstattung des laufenden Kampfes mit einem Namen ohne Gegenstand: ein
        // ItemStack braucht den Server (Wesenprobe) - die Zeile zaehlt hier, nicht das Stueck.
        Gegnerwerte.Auftritt au = w.welten().get("nether").get("wither");
        Gegnerwerte.Uebernahme u = au.uebernahme();
        Gegnerwerte.Auftritt ohneStueck = new Gegnerwerte.Auftritt(au.welt(), au.art(), au.ort(),
                au.abklingzeitMinuten(), au.wild(), au.lockmittel(), au.truhenwache(),
                au.mindestInselstufe(), au.takt(), au.kampfHoechstensMinuten(),
                new Gegnerwerte.Uebernahme(u.gruende(), u.ankunftAbstand(), u.jeErbauer(),
                        u.hoechstensJeWelt(), Map.of("kein_gegenstand_f49c", 1), u.kampfRadius(),
                        u.wecken(), u.ritualRadius(), u.erstsiegEi(), u.netzHoechstens(),
                        u.struktur(), u.explosionen(), u.kristallBeitrag()));
        Gegnerkampf k = new Gegnerkampf(id, w.arten().get("wither"), ohneStueck,
                "nether", Gegnerablage.Weg.UEBERNAHME, erbauer, a.wesen,
                new Location(null, 0, 64, 0), BossBar.bossBar(Component.text("wither"), 1.0F,
                BossBar.Color.RED, BossBar.Overlay.PROGRESS), false, 1_000L);
        k.grundleben = -1.0;
        Field feld = Gegnerwache.class.getDeclaredField("kaempfe");
        feld.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<UUID, Gegnerkampf> kaempfe = (Map<UUID, Gegnerkampf>) feld.get(wache);
        kaempfe.put(a.kennung, k);
        wache.beende();
        assertEquals(Gegnerablage.Stand.ERSTATTET, ablage.kampf(id).stand(),
                "das Abschalten schliesst die Zeile beim Erstatten");
        Fach fach = new Fach();
        assertEquals(0, Gegnerwerk.erstatteNachAbsturz(w, ablage, new Speicherzug(), fach,
                stumm()));
        assertTrue(fach.an.isEmpty(), "nach dem Abschalten erstattet der Start nicht noch einmal");
    }

    @Test
    @DisplayName("49c-3 Nur Wither mit Erbauer: kein Erbauer, Grosser Waechter, Lockmittel, ohne Fach")
    void nurWitherMitErbauer() {
        Gegnerwerte w = werte();
        UUID wer = UUID.randomUUID();
        assertEquals(WITHER_ERSTATTUNG, Gegnerwerk.erstattungNachAbsturz(w, kampf("nether",
                "wither", Gegnerablage.Weg.UEBERNAHME, wer)));
        assertTrue(Gegnerwerk.erstattungNachAbsturz(w, kampf("nether", "wither",
                Gegnerablage.Weg.UEBERNAHME, null)).isEmpty(), "ohne Erbauer nichts");
        assertTrue(Gegnerwerk.erstattungNachAbsturz(w, kampf("hochwald", "grosser_waechter",
                Gegnerablage.Weg.UEBERNAHME, wer)).isEmpty(), "bleibt: kein Verlust");
        assertTrue(Gegnerwerk.erstattungNachAbsturz(w, kampf("nether", "aschenfuerst",
                Gegnerablage.Weg.LOCKMITTEL, wer)).isEmpty(), "Lockmittel: Geld, kein Fach");
        // Ohne Fach: nichts geschlossen - die Lockmittel-Schleife schliesst sie danach.
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
        UUID id = buch.beginne("nether", "wither", Gegnerablage.Weg.UEBERNAHME, wer, 0L, T0);
        assertEquals(0, Gegnerwerk.erstatteNachAbsturz(w, ablage, new Speicherzug(), null,
                stumm()));
        assertEquals(Gegnerablage.Stand.OFFEN, ablage.kampf(id).stand());
    }

    @Test
    @DisplayName("49c-4 Quelltext: baue erstattet VOR erstatteNachNeustart, das Plugin gibt das Fach VOR baue")
    void erstattungReihenfolge() {
        String werk = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Gegnerwerk.java")));
        int baue = werk.indexOf("Gegnerwache baue(");
        int absturz = werk.indexOf("erstatteNachAbsturz(werte, ablage, zug, fach, log);", baue);
        int neustart = werk.indexOf("buch.erstatteNachNeustart()", baue);
        assertTrue(baue > 0 && absturz > baue && neustart > absturz,
                "die Absturz-Erstattung laeuft vor der Lockmittel-Schleife");
        String plugin = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("FreimarkenPlugin.java")));
        int fach = plugin.indexOf("gegnerwerk.gibFach(this::legeGegnererstattung);");
        assertTrue(fach > 0 && fach < plugin.indexOf("gegnerwache = gegnerwerk.baue("),
                "das Fach kommt vor baue");
        String yml = Quellen.text(resourcen().resolve("gegner.yml"));
        assertFalse(yml.contains("nicht nach einem Absturz"),
                "gegner.yml verspricht die Erstattung auch nach einem Absturz");
    }

    // ------------------------------------------------------------ 2. Monument

    @Test
    @DisplayName("49c-5 Monument-Zeile: je Welt mit struktur, innen ja / aussen nein / keins")
    void monumentZeile() {
        Map<String, String> welten = Monumentzeile.welten(werte());
        assertEquals("monument", welten.get("hochwald"));
        assertEquals("monument", welten.get("kornmark"));
        assertEquals("monument", welten.get("stollenberg"));
        assertFalse(welten.containsKey("nether"), "nur Welten mit Bauwerk-Auftritt");
        // V49: Hochwald -272/-512 in Grenze 5000 um 0/0.
        String ja = Monumentzeile.zeile("hochwald", "monument", true, -272, -512, 0, 0, 5000);
        assertTrue(ja.startsWith("Monument innerhalb der Grenze (hochwald): ja"), ja);
        String aussen = Monumentzeile.zeile("kornmark", "monument", true, 1040, 16, 0, 0, 2000);
        assertTrue(aussen.startsWith("Monument innerhalb der Grenze (kornmark): nein"), aussen);
        assertTrue(aussen.contains("1040/16"), aussen);
        String keins = Monumentzeile.zeile("kornmark", "monument", false, 0, 0, 0, 0, 2000);
        assertTrue(keins.contains("nein - keins nahe der Grenze um 0/0 gefunden"), keins);
        // Mittelpunkt verschoben: 900/0 liegt in einer Grenze 2000 um 500/0.
        assertTrue(Monumentzeile.zeile("vogtei", "monument", true, 900, 0, 500, 0, 2000)
                .contains(": ja"));
        // Ringe der Monument-Abstaende (512 Bloecke): halbe Grenze plus einer, hoechstens 8.
        assertEquals(3, Monumentzeile.umkreisRinge(2000));
        assertEquals(6, Monumentzeile.umkreisRinge(5000));
        assertEquals(Monumentzeile.HOECHSTENS_RINGE, Monumentzeile.umkreisRinge(6.0e7));
        assertEquals(1, Monumentzeile.umkreisRinge(0));
        String plugin = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("FreimarkenPlugin.java")));
        int zeile = plugin.indexOf("zeilen.addAll(berichtMonumente());");
        assertTrue(zeile > 0 && zeile < plugin.indexOf("zeilen.addAll(berichtUeberfall());"),
                "die Zeile steht im Startbericht der Runde 49");
    }

    // ------------------------------------------------------------ 3. Bausteintafel

    /** gegner.yml mit einem zusaetzlichen Baustein an einer Art. */
    private static Gegnerleser.Ergebnis mitBaustein(String art, String name,
                                                    Map<String, Object> baustein) {
        YamlConfiguration g = lade("gegner.yml");
        g.set("arten." + art + ".bausteine." + name, baustein);
        return Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), g);
    }

    private static boolean klagt(Gegnerleser.Ergebnis e, String teil) {
        return e.klagen().stream().anyMatch(k -> k.contains(teil));
    }

    private static boolean hat(Gegnerleser.Ergebnis e, String art, String baustein) {
        return e.werte().arten().get(art).bausteine().stream()
                .anyMatch(b -> b.name().equals(baustein));
    }

    @Test
    @DisplayName("49c-6 Leser: ruf mitte portal und bei-phase nur beim Drachen, dragon_fireball, Klagen")
    void drachenBausteineLesen() {
        Map<String, Object> brut = new java.util.LinkedHashMap<>();
        brut.put("typ", "ruf");
        brut.put("wesen", "endermite");
        brut.put("anzahl", 4);
        brut.put("mitte", "portal");
        brut.put("abstand", 5);
        brut.put("bei-phase", List.of("land_on_portal", "hover"));
        Gegnerleser.Ergebnis gut = mitBaustein("enderdrache", "brut", brut);
        assertTrue(hat(gut, "enderdrache", "brut"), String.join("; ", gut.klagen()));
        assertFalse(klagt(gut, "enderdrache.bausteine.brut"), String.join("; ", gut.klagen()));
        Gegnerleser.Ergebnis wither = mitBaustein("wither", "brut", brut);
        assertFalse(hat(wither, "wither", "brut"));
        assertTrue(klagt(wither, "wither.bausteine.brut.mitte: portal gibt es nur beim"
                + " Enderdrachen"), String.join("; ", wither.klagen()));
        Map<String, Object> phase = new java.util.LinkedHashMap<>(brut);
        phase.remove("mitte");
        assertTrue(klagt(mitBaustein("wither", "p", phase), "wither.bausteine.p.bei-phase:"
                + " Drachenphasen gibt es nur beim Enderdrachen"));
        phase.put("bei-phase", List.of("fliegen"));
        assertTrue(klagt(mitBaustein("enderdrache", "p", phase),
                "bausteine.p.bei-phase: unbekannte Drachenphase fliegen"));
        phase.put("bei-phase", "hover");
        assertTrue(klagt(mitBaustein("enderdrache", "p", phase), "bei-phase: eine Liste"));
        Map<String, Object> mitte = new java.util.LinkedHashMap<>(brut);
        mitte.put("mitte", "himmel");
        assertTrue(klagt(mitBaustein("enderdrache", "m", mitte), "m.mitte: himmel"));
        Map<String, Object> wurf = new java.util.LinkedHashMap<>();
        wurf.put("typ", "wurf");
        wurf.put("geschoss", "dragon_fireball");
        Gegnerleser.Ergebnis feuer = mitBaustein("enderdrache", "feuer", wurf);
        assertTrue(hat(feuer, "enderdrache", "feuer"), String.join("; ", feuer.klagen()));
        wurf.put("geschoss", "rakete");
        Gegnerleser.Ergebnis rakete = mitBaustein("wither", "feuer", wurf);
        assertFalse(hat(rakete, "wither", "feuer"));
        assertTrue(klagt(rakete, "feuer.geschoss: unbekanntes Geschoss rakete"));
        // Die Datei ab Werk klagt nicht.
        assertTrue(Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), lade("gegner.yml"))
                .klagen().isEmpty());
    }

    @Test
    @DisplayName("49c-7 Drachenphasen und Geschosse: Leser und Bausteintafel kennen dieselben Namen")
    void namenGleich() {
        java.util.Set<String> phasen = new java.util.TreeSet<>();
        for (org.bukkit.entity.EnderDragon.Phase p : org.bukkit.entity.EnderDragon.Phase.values()) {
            phasen.add(p.name().toLowerCase(java.util.Locale.ROOT));
        }
        assertEquals(phasen, new java.util.TreeSet<>(Gegnerleser.DRACHENPHASEN));
        String tafel = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Bausteintafel.java")));
        for (String g : Gegnerleser.GESCHOSSE) {
            assertTrue(g.equals("snowball") || tafel.contains("case \"" + g + "\" ->"),
                    "die Bausteintafel wirft " + g);
        }
        assertTrue(tafel.contains("case \"dragon_fireball\" -> org.bukkit.entity.DragonFireball"
                + ".class;"));
    }

    @Test
    @DisplayName("49c-8 bei-phase: nur in den Phasen, VOR dem Merken; ohne bei-phase immer")
    void beiPhase() {
        Gegnerwerte.Baustein ohne = new Gegnerwerte.Baustein("a", "ruf", Map.of("wesen",
                "endermite"));
        assertTrue(Bausteintafel.phasePasst(ohne, null));
        assertTrue(Bausteintafel.phasePasst(ohne, "circling"));
        Gegnerwerte.Baustein mit = new Gegnerwerte.Baustein("b", "ruf", Map.of("bei-phase",
                List.of("land_on_portal", "hover")));
        assertTrue(Bausteintafel.phasePasst(mit, "hover"));
        assertFalse(Bausteintafel.phasePasst(mit, "circling"));
        assertFalse(Bausteintafel.phasePasst(mit, null), "kein Drache - nie");
        String gw = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Gegnerwache.java")));
        int methode = gw.indexOf("private void bausteine(");
        int gate = gw.indexOf("Bausteintafel.phasePasst(b, Bausteintafel.drachenphase(k.boss))",
                methode);
        int merken = gw.indexOf("k.zuletzt.put(b.name(), nun);", methode);
        assertTrue(methode > 0 && gate > methode && merken > gate,
                "bei-phase vor dem Merken - ein einmal-Baustein brennt sonst ab");
    }

    // ------------------------------------------------------------ 4. Portalwache

    @Test
    @DisplayName("49c-12 End-Portale per Schluessel: nur Endtor/Ausgang, nur in den Welten; Nether nie")
    void endPortale() {
        java.util.Set<String> welten = java.util.Set.of("freimarken:end");
        java.util.Set<String> arten = java.util.Set.of("end_gateway");
        assertEquals("end_gateway", Portalwache.art(org.bukkit.PortalType.END_GATEWAY));
        assertEquals("end_portal", Portalwache.art(org.bukkit.PortalType.ENDER));
        assertEquals(null, Portalwache.art(org.bukkit.PortalType.NETHER));
        assertEquals("end_gateway", Portalwache.art(
                org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.END_GATEWAY));
        assertEquals(null, Portalwache.art(
                org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.NETHER_PORTAL));
        assertTrue(Portalwache.endFrei(welten, arten, "freimarken:end", "end_gateway"));
        assertFalse(Portalwache.endFrei(welten, arten, "freimarken:end", "end_portal"),
                "das Ausgangsportal ist ab Werk zu");
        assertFalse(Portalwache.endFrei(welten, arten, "freimarken:nether", "end_gateway"));
        assertFalse(Portalwache.endFrei(welten, arten, "freimarken:end", null), "Nether nie");
        assertFalse(Portalwache.endFrei(java.util.Set.of(), arten, "freimarken:end",
                "end_gateway"), "leer = alle zu");
        YamlConfiguration c = lade("config.yml");
        assertEquals(List.of("end"), c.getStringList("reisen.end-portale.welten"));
        assertEquals(List.of("end_gateway"), c.getStringList("reisen.end-portale.arten"));
        String pw = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Portalwache.java")));
        int betreten = pw.indexOf("public void beimBetreten(");
        int frei = pw.indexOf("endFrei(spieler.getWorld(), art(ereignis.getPortalType()))",
                betreten);
        assertTrue(betreten > 0 && frei > betreten
                && frei < pw.indexOf("ereignis.setCancelled(true);", betreten),
                "das Betreten fragt den Schluessel vor der Sperre");
        assertTrue(pw.contains("ziel.getWorld().getWorldBorder().isInside(ziel)"),
                "ein Ziel hinter der Weltgrenze bleibt zu");
        String plugin = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("FreimarkenPlugin.java")));
        int ein = plugin.indexOf("private void richteEndportaleEin(");
        assertTrue(ein > 0 && plugin.indexOf("w.getEnvironment() != World.Environment.THE_END",
                ein) > ein, "nur ein Ende gibt End-Portale frei - Bau-, Farm- und Netherwelten nie");
    }

    // ------------------------------------------------------------ 5. Ansage

    @Test
    @DisplayName("49c-9 Ansage: die Zeile aus gegner.yml wie geschrieben, beim ersten Wirken je Kampf")
    void ansage() {
        Gegnerwerte w = werte();
        Gegnerwerte.Baustein garde = w.arten().get("wither").bausteine().stream()
                .filter(b -> b.name().equals("garde")).findFirst().orElseThrow();
        assertEquals("Der Wither legt seine Panzerung an - Pfeile prallen ab!",
                Gegnerwache.ansage(garde));
        assertEquals(null, Gegnerwache.ansage(new Gegnerwerte.Baustein("x", "zorn", Map.of())));
        String gw = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Gegnerwache.java")));
        int methode = gw.indexOf("private void bausteine(");
        int takt = gw.indexOf("wirkung.takt(this, k, b);", methode);
        int an = gw.indexOf("if (mitGefolge && letzte < 0L) {", takt);
        assertTrue(takt > methode && an > takt && an < gw.indexOf("sagAn(k, b);", takt) + 1
                && gw.indexOf("sagAn(k, b);", takt) < gw.indexOf("catch (RuntimeException", takt),
                "die Ansage kommt nach dem Wirken, nur beim ersten Mal");
        assertTrue(gw.contains("sende(p, GegnerSatz.PHASE, Einsatz.von(\"name\", k.art.anzeige())"
                + ".mit(\"text\", text));"));
    }

    // ------------------------------------------------------------ 6. Befunde

    @Test
    @DisplayName("49c-10 Wither-Saetze: ohne Abstand kein 'mindestens 0', Grenzen aus gegner.yml")
    void witherSaetze() {
        Gegnerwerte w = werte();
        Gegnerwerte.Auftritt a = w.welten().get("nether").get("wither");
        assertEquals(GegnerSatz.VANILLA_WITHER_ORT, Gegnerwache.witherSatz(
                GegnerSatz.VANILLA_WITHER_ORT, a, false));
        assertEquals(GegnerSatz.VANILLA_WITHER_ORT_FREI, Gegnerwache.witherSatz(
                GegnerSatz.VANILLA_WITHER_ORT, null, false), "Hochwald: keine Zahl");
        Gegnerwerte.Uebernahme u = a.uebernahme();
        Gegnerwerte.Auftritt null0 = new Gegnerwerte.Auftritt(a.welt(), a.art(), a.ort(),
                a.abklingzeitMinuten(), a.wild(), a.lockmittel(), a.truhenwache(),
                a.mindestInselstufe(), a.takt(), a.kampfHoechstensMinuten(),
                new Gegnerwerte.Uebernahme(u.gruende(), 0, u.jeErbauer(), u.hoechstensJeWelt(),
                        u.erstattung(), u.kampfRadius(), u.wecken(), u.ritualRadius(),
                        u.erstsiegEi(), u.netzHoechstens(), u.struktur(), u.explosionen(),
                        u.kristallBeitrag()));
        assertEquals(GegnerSatz.VANILLA_WITHER_ORT_FREI, Gegnerwache.witherSatz(
                GegnerSatz.VANILLA_WITHER_ORT, null0, false), "ankunft-abstand 0");
        assertEquals(GegnerSatz.VANILLA_WITHER_GRENZE, Gegnerwache.witherSatz(
                GegnerSatz.VANILLA_WITHER_GRENZE, a, true));
        assertEquals(GegnerSatz.VANILLA_WITHER_GRENZE_WELT, Gegnerwache.witherSatz(
                GegnerSatz.VANILLA_WITHER_GRENZE, a, false));
        String vorlage = Quellen.text(resourcen().resolve("sprache-vorlage.yml"));
        assertFalse(vorlage.contains("der Nether hat zwei"), "keine feste Grenzzahl");
        String gw = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Gegnerwache.java")));
        assertFalse(gw.contains("sende(p, grund, Einsatz.von(\"abstand\""),
                "der Witherbau sendet ueber sendeWitherGrund");
    }

    @Test
    @DisplayName("49c-11 VERFALLEN (unter 70 %): kein Jaegerlohn, auch ohne Platz")
    void verfallenOhneLohn() {
        Attrappe a = new Attrappe();
        assertEquals(1, Gegnermarke.lohnfaktor(a.wesen), "ohne Platz: Jaegerlohn");
        Gegnermarke.setzeOhneLohn(a.wesen);
        assertEquals(0, Gegnermarke.lohnfaktor(a.wesen), "verfallen: kein Jaegerlohn");
        String gw = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Gegnerwache.java")));
        int zweig = gw.indexOf("if (t.verfallen()) {");
        int marke = gw.indexOf("Gegnermarke.setzeOhneLohn(k.boss);", zweig);
        int buchung = gw.indexOf("Gegnerablage.Stand.VERFALLEN", zweig);
        assertTrue(zweig > 0 && marke > zweig && buchung > marke,
                "der Verfall-Zweig nimmt den Lohn vor der Buchung");
    }

    private static Gegnerablage.Kampf kampf(String welt, String art, Gegnerablage.Weg weg,
                                           UUID wer) {
        return new Gegnerablage.Kampf(UUID.randomUUID(), welt, art, weg, wer, 0L, T0,
                Gegnerablage.Stand.OFFEN);
    }
}
