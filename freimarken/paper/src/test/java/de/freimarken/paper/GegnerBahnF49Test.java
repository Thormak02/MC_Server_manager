package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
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
 * Vanilla-Laufzeit [13.12.2026, R49 Bahn F]: Lebenszyklus ohne {@code remove()} bei
 * {@code bleibt}, Platz beim Sieg, Lohnregel, Drachenabend, Ritual, Elite-Haken.
 */
@DisplayName("Vanilla-Laufzeit (Bahn F49)")
class GegnerBahnF49Test {

    private static final Instant T0 = Instant.parse("2026-12-13T10:00:00Z");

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

    /** Ein Wesen als Attrappe: zaehlt remove(), hat einen PDC im Speicher. */
    private static final class Attrappe {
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

    /** Eine Wache mit einem laufenden Vanilla-Kampf der Art {@code art} (Platz belegt). */
    private static Object[] wacheMitKampf(String art, String welt, Attrappe a) throws Exception {
        return wacheMitKampf(art, welt, a, T0);
    }

    /** Wie oben zu einer Zeit {@code t0} (der Drache braucht das Fenster seines Termins). */
    private static Object[] wacheMitKampf(String art, String welt, Attrappe a, Instant t0)
            throws Exception {
        Serverprobe.einmalSetzen();
        Serverprobe.niemandMehrDa();
        Gegnerwerte w = werte();
        Gegnerwerte.Art va = w.arten().get(art);
        Gegnerwerte.Auftritt au = w.welten().get(welt).get(art);
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
        UUID id = buch.beginne(welt, art, Gegnerablage.Weg.UEBERNAHME, null, 0L, t0);
        assertTrue(buch.belege(id, au, t0, ZoneId.of("Europe/Berlin")));
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        Gegnerwache wache = new Gegnerwache(null, () -> w, buch, () -> null, x -> welt, null,
                () -> 1_000L, () -> t0, log);
        Gegnermarke.markiereVanilla(a.wesen, art, true, 80.0);
        Gegnerkampf k = new Gegnerkampf(id, va, au, welt, Gegnerablage.Weg.UEBERNAHME, null,
                a.wesen, new Location(null, 0, 64, 0), BossBar.bossBar(Component.text(art),
                1.0F, BossBar.Color.RED, BossBar.Overlay.PROGRESS), false, 1_000L);
        k.mitPlatz = true;
        // Ohne Grundleben (-1) faellt das Zurueckschreiben weg - Attribute braucht die Registry.
        k.grundleben = -1.0;
        Field feld = Gegnerwache.class.getDeclaredField("kaempfe");
        feld.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<UUID, Gegnerkampf> kaempfe = (Map<UUID, Gegnerkampf>) feld.get(wache);
        kaempfe.put(a.kennung, k);
        return new Object[] {wache, ablage, id, buch};
    }

    @Test
    @DisplayName("49f-1 Grosser Waechter entladen (isValid=false): Rueckzug, KEIN remove()")
    void waechterEntladenOhneRemove() throws Exception {
        Attrappe a = new Attrappe();
        Object[] o = wacheMitKampf("grosser_waechter", "hochwald", a);
        a.gueltig = false;
        ((Gegnerwache) o[0]).takt();
        assertEquals(0, a.entfernt, "ein entladener Grosser Waechter darf nie entfernt werden");
        assertEquals(0, ((Gegnerwache) o[0]).laufende());
        assertEquals(Gegnerablage.Stand.RUECKZUG, ((SpeicherGegner) o[1]).kampf((UUID) o[2])
                .stand());
    }

    @Test
    @DisplayName("49f-2 Grosser Waechter beim Abschalten: KEIN remove(), Marken ab, Platz frei")
    void waechterAbschaltenOhneRemove() throws Exception {
        Attrappe a = new Attrappe();
        Object[] o = wacheMitKampf("grosser_waechter", "hochwald", a);
        ((Gegnerwache) o[0]).beende();
        assertEquals(0, a.entfernt, "ein Grosser Waechter kommt nie wieder - nie remove()");
        assertFalse(Gegnermarke.istVanilla(a.wesen), "die Vanilla-Marke ist ab");
        assertFalse(a.pdc.containsKey(Gegnermarke.VANILLA_TOPF));
        assertFalse(a.pdc.containsKey(Gegnermarke.VANILLA_LEBEN));
    }

    @Test
    @DisplayName("49f-3 Drache beim Abschalten: KEIN remove(); Gegenprobe Wither (bleibt nein): remove()")
    void drachBleibtWitherGeht() throws Exception {
        Attrappe drache = new Attrappe();
        // Samstag 20:30 Ortszeit - im Fenster des Drachenabends.
        Object[] o = wacheMitKampf("enderdrache", "end", drache,
                Instant.parse("2026-12-12T19:30:00Z"));
        ((Gegnerwache) o[0]).beende();
        assertEquals(0, drache.entfernt);
        Attrappe wither = new Attrappe();
        Object[] w = wacheMitKampf("wither", "nether", wither);
        ((Gegnerwache) w[0]).beende();
        assertEquals(1, wither.entfernt, "der Wither wird nie gespeichert - beim Abschalten weg");
    }

    @Test
    @DisplayName("49f-4 Laden mit Vanilla-Marke ohne Kampf: bleibt -> wieder Vanilla, nie remove()")
    void ladenMitMarke() {
        Serverprobe.einmalSetzen();
        Gegnerwerte w = werte();
        Gegnerbuch buch = new Gegnerbuch(new SpeicherGegner(), new SpeicherKasse(0L),
                new Speicherzug());
        Logger log = Logger.getAnonymousLogger();
        Gegnerwache wache = new Gegnerwache(null, () -> w, buch, () -> null, x -> "hochwald",
                null, () -> 1_000L, () -> T0, log);
        Attrappe a = new Attrappe();
        Gegnermarke.markiereVanilla(a.wesen, "grosser_waechter", true, -1.0);
        wache.beimLaden(new org.bukkit.event.world.EntitiesLoadEvent(chunk(), List.of(a.wesen)));
        assertEquals(0, a.entfernt, "ein gespeicherter Grosser Waechter bleibt");
        assertFalse(Gegnermarke.istVanilla(a.wesen));
        Attrappe b = new Attrappe();
        Gegnermarke.markiereVanilla(b.wesen, "wither", true, 300.0);
        wache.beimLaden(new org.bukkit.event.world.EntitiesLoadEvent(chunk(), List.of(b.wesen)));
        assertEquals(1, b.entfernt, "ein Wither ohne Kampf (nie gespeichert) ist weg");
    }

    private static org.bukkit.Chunk chunk() {
        return (org.bukkit.Chunk) Proxy.newProxyInstance(org.bukkit.Chunk.class.getClassLoader(),
                new Class<?>[] {org.bukkit.Chunk.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "equals" -> selbst == a[0];
                    default -> null;
                });
    }

    @Test
    @DisplayName("49f-5 Lohnregel: mit Platz 0 (Topf), ohne Platz der Jaegerlohn, Miniboss nie")
    void lohnregel() {
        Attrappe a = new Attrappe();
        Gegnermarke.markiereVanilla(a.wesen, "waerter", true, 500.0);
        assertEquals(0, Gegnermarke.lohnfaktor(a.wesen));
        Gegnermarke.setzeTopf(a.wesen, false);
        assertEquals(1, Gegnermarke.lohnfaktor(a.wesen));
        assertTrue(Gegnermarke.markiert(a.wesen), "Sperren und Riegel sehen den Vanilla-Boss");
        assertEquals(500.0, Gegnermarke.vanillaLeben(a.wesen));
        Gegnermarke.loeseVanilla(a.wesen);
        assertFalse(Gegnermarke.markiert(a.wesen));
        assertEquals(-1.0, Gegnermarke.vanillaLeben(a.wesen));
    }

    @Test
    @DisplayName("49f-6 Drachenabend: geweckt nur im Fenster, bei FREIEM Platz, nach einem Sieg, mit Spieler")
    void weckTafel() {
        Gegnerbuch.Platzstand frei = Gegnerbuch.Platzstand.FREI;
        assertEquals(Drachenwache.Weckschritt.WECKEN,
                Drachenwache.entscheide(true, frei, true, true, false, true, true));
        assertEquals(Drachenwache.Weckschritt.WARTE_AUF_SPIELER,
                Drachenwache.entscheide(true, frei, true, true, false, true, false));
        assertEquals(Drachenwache.Weckschritt.NICHTS,
                Drachenwache.entscheide(false, frei, true, true, false, true, true));
        // Nach dem Sieg ist der Termin VERBRAUCHT: Neustart im Fenster weckt keinen zweiten.
        assertEquals(Drachenwache.Weckschritt.NICHTS, Drachenwache.entscheide(true,
                Gegnerbuch.Platzstand.VERBRAUCHT, true, true, false, true, true));
        assertEquals(Drachenwache.Weckschritt.NICHTS, Drachenwache.entscheide(true,
                Gegnerbuch.Platzstand.BELEGT, true, true, false, true, true));
        assertEquals(Drachenwache.Weckschritt.ERSTDRACHE,
                Drachenwache.entscheide(true, frei, true, false, false, true, true));
        assertEquals(Drachenwache.Weckschritt.DRACHE_WARTET,
                Drachenwache.entscheide(true, frei, true, true, true, true, true));
        // Ein Ablauf laeuft schon (Phase nicht NONE): nichts - nach dem Abbruch neu.
        assertEquals(Drachenwache.Weckschritt.NICHTS,
                Drachenwache.entscheide(true, frei, true, true, false, false, true));
        assertEquals(Drachenwache.Weckschritt.NICHTS,
                Drachenwache.entscheide(true, frei, false, true, false, true, true));
    }

    @Test
    @DisplayName("49f-7 Ritual: der Umkreis um das Portal, waagerecht")
    void ritualUmkreis() {
        assertTrue(Drachenwache.amPortal(0, 0, 2, 2, 4));
        assertFalse(Drachenwache.amPortal(0, 0, 3, 3, 4), "3/3 liegt ausserhalb von 4");
        assertTrue(Drachenwache.amPortal(0, 0, 4, 0, 4));
        assertFalse(Drachenwache.amPortal(0, 0, 4, 1, 4));
        assertFalse(Drachenwache.amPortal(0, 0, 30, 0, 4));
    }

    @Test
    @DisplayName("49f-8 Vanilla-Beute: Erbauer mit Anteil, sonst Toeter mit Anteil, sonst der groesste")
    void beuteFuer() {
        UUID erbauer = UUID.randomUUID();
        UUID toeter = UUID.randomUUID();
        UUID dritter = UUID.randomUUID();
        List<Gegnertopf.Anteil> mit = List.of(new Gegnertopf.Anteil(erbauer, 10, 100, 0),
                new Gegnertopf.Anteil(toeter, 30, 300, 0), new Gegnertopf.Anteil(dritter, 60, 600, 0));
        assertEquals(erbauer, Gegnerwache.beuteFuer(Gegnerwerte.Vanillabeute.ERBAUER, erbauer,
                toeter, mit));
        assertEquals(toeter, Gegnerwache.beuteFuer(Gegnerwerte.Vanillabeute.BEZWINGER, erbauer,
                toeter, mit));
        List<Gegnertopf.Anteil> ohneErbauer = mit.subList(1, 3);
        assertEquals(toeter, Gegnerwache.beuteFuer(Gegnerwerte.Vanillabeute.ERBAUER, erbauer,
                toeter, ohneErbauer));
        assertEquals(dritter, Gegnerwache.beuteFuer(Gegnerwerte.Vanillabeute.BEZWINGER, null,
                UUID.randomUUID(), ohneErbauer));
        assertNull(Gegnerwache.beuteFuer(Gegnerwerte.Vanillabeute.BEZWINGER, null, null,
                List.of()));
        assertEquals(List.of(0L, 0L), Gegnerwache.ohneMark(List.of(
                new Gegnertopf.Anteil(toeter, 1, 500, 650), new Gegnertopf.Anteil(dritter, 1, 500, 650)))
                .stream().map(Gegnertopf.Anteil::mark).toList());
    }

    @Test
    @DisplayName("49f-9 Elite-Haken: nur Stufe elite, nie ein markiertes Wesen")
    void elitehaken() {
        Serverprobe.einmalSetzen();
        Gegnerwerte w = werte();
        Gegnerwache wache = new Gegnerwache(null, () -> w, new Gegnerbuch(new SpeicherGegner(),
                new SpeicherKasse(0L), new Speicherzug()), () -> null, x -> "hochwald", null,
                () -> 1_000L, () -> T0, Logger.getAnonymousLogger());
        Elitehaken haken = wache.elitehaken();
        assertNotNull(haken);
        assertFalse(haken.werteAuf(null, "hauptmann", "hochwald"));
        Attrappe a = new Attrappe();
        Gegnermarke.markiereVanilla(a.wesen, "waerter", false, 500.0);
        assertFalse(haken.werteAuf(a.wesen, "hauptmann", "hochwald"),
                "ein markiertes Wesen wird nie Elite");
        assertFalse(wache.werteAufHaken(new Attrappe().wesen, "wither", "nether"),
                "nur Stufe elite");
        assertFalse(wache.werteAufHaken(new Attrappe().wesen, "gibtesnicht", "nether"));
    }

    @Test
    @DisplayName("49f-10 Verdrahtung: Sieg ohne remove, Platz nach A49, Elite fragt den Farmschutz")
    void verdrahtung() {
        String gw = Quellen.text(Quellen.ordner().resolve("Gegnerwache.java"));
        assertTrue(gw.contains("entferne(k, true);"), "der Sieg entfernt keinen Vanilla-Boss");
        assertTrue(gw.contains("buch.verbrauchePlatz(k.id, jetzt.get(), zone.get())"));
        assertTrue(gw.contains("Gegnerablage.Stand.SIEG_OHNE_PLATZ"));
        assertTrue(gw.contains("if (!ertragErlaubt.test(tot)) {"));
        assertTrue(gw.contains("k.art.leineTiefe(w.leineTiefe())"),
                "die Leinentiefe kommt aus der Datei, nicht fest 20");
        assertFalse(gw.contains("k.anker.getY() - 20.0"));
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("gegnerwache.gibFarmschutz(farmschutz::erlaubt);"));
        assertTrue(plugin.contains("elitehaken = gegnerwache.elitehaken();"));
        assertTrue(plugin.contains("registerEvents(drachenwache, this);"));
        String drache = Quellen.text(Quellen.ordner().resolve("Drachenwache.java"));
        assertTrue(drache.contains("initiateRespawn(List.of())"),
                "nur die Fassung mit leerer Liste (V49 3)");
        assertFalse(drache.contains("initiateRespawn()"));
        assertFalse(drache.contains(".remove()"), "der Drache wird nie entfernt");
    }

    @Test
    @DisplayName("49f-11 Wither-Bau: ohne Auftritt, zu nah an der Ankunft oder ohne Erbauer abgesagt")
    void witherGrund() {
        Serverprobe.einmalSetzen();
        Gegnerwerte w = werte();
        Gegnerwache wache = new Gegnerwache(null, () -> w, new Gegnerbuch(new SpeicherGegner(),
                new SpeicherKasse(0L), new Speicherzug()), () -> null, x -> "nether", null,
                () -> 1_000L, () -> T0, Logger.getAnonymousLogger());
        Gegnerwerte.Auftritt a = Gegnerwache.vanillaAuftritt(w, "nether", "wither");
        assertNotNull(a);
        assertNull(Gegnerwache.vanillaAuftritt(w, "hochwald", "wither"),
                "ausserhalb des Nethers kein Wither-Auftritt");
        assertEquals(GegnerSatz.VANILLA_WITHER_ORT, wache.witherGrund(w, null, "hochwald",
                null, UUID.randomUUID()));
        UUID wer = UUID.randomUUID();
        UUID welt = UUID.randomUUID();
        wache.merkeSchaedel(welt, 200, 70, 200, wer);
        assertEquals(wer, wache.erbauer(welt, 201, 69, 199));
        assertNull(wache.erbauer(welt, 210, 70, 200), "mehr als 3 Bloecke weg: kein Erbauer");
        assertNull(wache.erbauer(UUID.randomUUID(), 200, 70, 200));
    }

    @Test
    @DisplayName("49f-12 [Behebung] Vorlagen-Sperre: die Gezeiten-Vorlage geht nie in die Vanilla-Beute")
    void vorlagenSperre() {
        List<String> drops = List.of("tide_armor_trim_smithing_template", "wet_sponge",
                "prismarine_shard");
        List<String> beute = Gegnerwache.ohneGesperrte(drops,
                de.freimarken.kern.Werkstattregel::istVerzierungsvorlage);
        assertEquals(List.of("wet_sponge", "prismarine_shard"), beute);
        assertEquals(3, drops.size(), "die Drops selbst bleiben (BODEN filtert die Werkstatt)");
        String gw = Quellen.text(Quellen.ordner().resolve("Gegnerwache.java"));
        assertTrue(gw.contains("ohneGesperrte(ereignis.getDrops(), beuteGesperrt)"),
                "die Kopie VOR dem Leeren ist schon gefiltert - auch fuer Inventar und Fach");
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("gegnerwache.gibVorlagenSperre("));
        assertTrue(plugin.contains("Werkstattregel.Weg.VORLAGEN_MOBS"));
    }

    @Test
    @DisplayName("49f-13 [Behebung] Uebernahme bei 10 % Leben, ein Treffer: VERFALLEN")
    void vorschadenZaehlt() {
        Serverprobe.einmalSetzen();
        Gegnerwerte w = werte();
        assertEquals(72.0, Gegnerwache.vorschaden(80.0, 8.0));
        assertEquals(0.0, Gegnerwache.vorschaden(80.0, 80.0));
        assertEquals(0.0, Gegnerwache.vorschaden(80.0, 90.0), "nie negativ");
        UUID schuetze = UUID.randomUUID();
        List<Gegnertopf.Beitrag> b = List.of(new Gegnertopf.Beitrag(schuetze, schuetze.toString(),
                8.0, 0.0, 0.0, 0, false));
        assertTrue(Gegnertopf.teile(b, Gegnerwache.vorschaden(80.0, 8.0) + 8.0, 300L,
                w.anteil()).verfallen(), "Betten/TNT vorher: der letzte Pfeil holt keinen Topf");
        assertFalse(Gegnertopf.teile(b, Gegnerwache.vorschaden(8.0, 8.0) + 8.0, 300L,
                w.anteil()).verfallen());
        String gw = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Gegnerwache.java")));
        assertTrue(gw.contains("k.schadenGesamt += vorschaden("),
                "die Uebernahme durch Treffer merkt das fehlende Leben vor");
        assertEquals(1, gw.split("vorschaden\\(", -1).length - 2,
                "nur beim Treffer - nie beim Witherbau (er erscheint mit einem Drittel Leben)");
    }

    @Test
    @DisplayName("49f-14 [Behebung] Drachenabend: hoechstens EIN Drache je Fenster, auch nach VERFALLEN")
    void drachEinmalJeFenster() {
        Gegnerbuch.Platzstand frei = Gegnerbuch.Platzstand.FREI;
        assertEquals(Drachenwache.Weckschritt.NICHTS,
                Drachenwache.entscheide(true, frei, true, true, false, true, true, true),
                "der erste Drache starb ohne Topf - kein zweiter");
        assertEquals(Drachenwache.Weckschritt.DRACHE_WARTET,
                Drachenwache.entscheide(true, frei, true, true, true, true, true, true));
        assertEquals(Drachenwache.Weckschritt.WECKEN,
                Drachenwache.entscheide(true, frei, true, true, false, true, true, false));
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
        Instant beginn = Instant.parse("2026-12-12T19:00:00Z");
        Instant ende = beginn.plusSeconds(3600L);
        assertFalse(Drachenwache.schonGeweckt(buch, "end", "enderdrache", beginn));
        Drachenwache.merkeDrache(buch, "end", "enderdrache", beginn.plusSeconds(120L), ende);
        assertTrue(Drachenwache.schonGeweckt(buch, "end", "enderdrache",
                beginn.plusSeconds(1800L)));
        Gegnerbuch nachNeustart = new Gegnerbuch(ablage, new SpeicherKasse(0L),
                new Speicherzug());
        assertTrue(Drachenwache.schonGeweckt(nachNeustart, "end", "enderdrache",
                beginn.plusSeconds(1800L)), "neustartfest");
        assertFalse(Drachenwache.schonGeweckt(nachNeustart, "end", "enderdrache",
                ende.plusSeconds(60L)), "das naechste Fenster weckt wieder");
        assertTrue(nachNeustart.frei("end", "enderdrache", beginn.plusSeconds(1800L)),
                "die Zeile verbraucht nicht den Topf des Fensters");
        // [F49 Nachlese] Der Takt-Draht: erst heilen (nur vor dem ersten Merken und ohne
        // laufenden Kampf), dann merken, dann schonGeweckt an entscheide geben.
        String dw = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Drachenwache.java")));
        int takt = dw.indexOf("private void taktWelt(");
        int heile = dw.indexOf("heileVoll(drache);", takt);
        int merke = dw.indexOf("merkeDrache(buch, name, a.art(), nun, fenster.ende());", takt);
        int frage = dw.indexOf("schonGeweckt(buch, name, a.art(), nun));", takt);
        assertTrue(takt > 0 && heile > takt && merke > heile && frage > merke,
                "taktWelt: heileVoll vor merkeDrache vor entscheide(..., schonGeweckt)");
        assertTrue(dw.indexOf("!gegnerwache.imKampf(drache.getUniqueId())", takt) > takt
                && dw.indexOf("!gegnerwache.imKampf(drache.getUniqueId())", takt) < heile,
                "kein Heilen mitten in einem laufenden Kampf");
    }

    @Test
    @DisplayName("49f-15 [Behebung] Wither beim Abschalten: die Erstattung geht an den Erbauer ins Fach")
    void witherErstattung() throws Exception {
        Serverprobe.einmalSetzen();
        Gegnerwerte w = werte();
        UUID erbauer = UUID.randomUUID();
        Gegnerkampf mit = kampfMitErbauer(w, "wither", "nether", new Attrappe(), erbauer);
        assertEquals(Map.of("wither_skeleton_skull", 3, "soul_sand", 4),
                Gegnerwache.erstattungBeimAbschalten(mit));
        assertTrue(Gegnerwache.erstattungBeimAbschalten(kampfMitErbauer(w, "wither", "nether",
                new Attrappe(), null)).isEmpty(), "ohne Erbauer nichts");
        assertTrue(Gegnerwache.erstattungBeimAbschalten(kampfMitErbauer(w, "grosser_waechter",
                "hochwald", new Attrappe(), erbauer)).isEmpty(), "bleibt: kein Verlust");
        String gw = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Gegnerwache.java")));
        int beende = gw.indexOf("void beende() {");
        int schleife = gw.indexOf("erstatteBeimAbschalten(k);", beende);
        assertTrue(beende > 0 && schleife > beende && schleife < gw.indexOf("kaempfe.clear();",
                beende), "beende() erstattet vor dem Entfernen");
    }

    private static Gegnerkampf kampfMitErbauer(Gegnerwerte w, String art, String welt,
                                               Attrappe a, UUID erbauer) {
        return new Gegnerkampf(UUID.randomUUID(), w.arten().get(art), w.welten().get(welt)
                .get(art), welt, Gegnerablage.Weg.UEBERNAHME, erbauer, a.wesen,
                new Location(null, 0, 64, 0), BossBar.bossBar(Component.text(art), 1.0F,
                BossBar.Color.RED, BossBar.Overlay.PROGRESS), false, 1_000L);
    }

    @Test
    @DisplayName("49f-16 [Behebung] Witherbau: zu nah an der Ankunft und ueber den Grenzen abgesagt")
    void witherAbstandUndGrenzen() throws Exception {
        Serverprobe.einmalSetzen();
        Gegnerwerte w = werte();
        Gegnerwache wache = new Gegnerwache(null, () -> w, new Gegnerbuch(new SpeicherGegner(),
                new SpeicherKasse(0L), new Speicherzug()), () -> null, x -> "nether", null,
                () -> 1_000L, () -> T0, Logger.getAnonymousLogger());
        Gegnerwerte.Auftritt a = Gegnerwache.vanillaAuftritt(w, "nether", "wither");
        org.bukkit.World welt = (org.bukkit.World) Proxy.newProxyInstance(
                org.bukkit.World.class.getClassLoader(), new Class<?>[] {org.bukkit.World.class},
                (selbst, m, x) -> switch (m.getName()) {
                    case "getSpawnLocation" -> new Location(null, 0, 64, 0);
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "equals" -> selbst == x[0];
                    default -> null;
                });
        UUID wer = UUID.randomUUID();
        int abstand = a.uebernahme().ankunftAbstand();
        assertTrue(abstand > 0);
        assertEquals(GegnerSatz.VANILLA_WITHER_ORT, wache.witherGrund(w, a, "nether",
                new Location(welt, abstand - 1, 70, 0), wer), "zu nah an der Ankunft");
        assertNull(wache.witherGrund(w, a, "nether", new Location(welt, abstand + 1, 70, 0),
                wer));
        Field feld = Gegnerwache.class.getDeclaredField("kaempfe");
        feld.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<UUID, Gegnerkampf> kaempfe = (Map<UUID, Gegnerkampf>) feld.get(wache);
        Attrappe erster = new Attrappe();
        kaempfe.put(erster.kennung, kampfMitErbauer(w, "wither", "nether", erster, wer));
        assertEquals(GegnerSatz.VANILLA_WITHER_GRENZE, wache.witherGrund(w, a, "nether",
                new Location(welt, abstand + 1, 70, 0), wer), "je-erbauer erreicht");
        UUID anderer = UUID.randomUUID();
        assertNull(wache.witherGrund(w, a, "nether", new Location(welt, abstand + 1, 70, 0),
                anderer));
        Attrappe zweiter = new Attrappe();
        kaempfe.put(zweiter.kennung, kampfMitErbauer(w, "wither", "nether", zweiter,
                UUID.randomUUID()));
        assertEquals(GegnerSatz.VANILLA_WITHER_GRENZE, wache.witherGrund(w, a, "nether",
                new Location(welt, abstand + 1, 70, 0), anderer), "hoechstens-je-welt erreicht");
    }
}
