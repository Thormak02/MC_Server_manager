package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Chronikart;
import de.freimarken.kern.Chronikzeile;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Rest des Drachenabends [17.12.2026, R50 Bahn B50]: "heute schon besiegt" in /termine
 * und an der Drachenwartin, die Chronikzeile der ersten Bezwingung, der Kristallzuender als
 * erster Treffer, der Blockschutz im Kampfgebiet und die Klage zu bei-phase/ansage.
 */
@DisplayName("Rest des Drachenabends (Bahn B50)")
class GegnerBahnB50Test {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    /** Samstag, 19.12.2026, 20:30 Ortszeit - im Fenster (60 Minuten). */
    private static final Instant SAMSTAG_ABEND = Instant.parse("2026-12-19T19:30:00Z");
    /** Samstag, 19.12.2026, 21:05 Ortszeit - nach dem Fenster. */
    private static final Instant SAMSTAG_SPAET = Instant.parse("2026-12-19T20:05:00Z");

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

    private static String quelle(String datei) {
        return Quellen.ohneKommentare(Quellen.text(Quellen.ordner().resolve(datei)));
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ, Map<String, Object> antworten) {
        return (T) java.lang.reflect.Proxy.newProxyInstance(typ.getClassLoader(),
                new Class<?>[] {typ}, (selbst, m, a) -> switch (m.getName()) {
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "equals" -> selbst == a[0];
                    case "toString" -> typ.getSimpleName();
                    default -> antworten.get(m.getName());
                });
    }

    private static String klar(net.kyori.adventure.text.Component c) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(c);
    }

    // ------------------------------------------------------------ 1. heute schon besiegt

    @Test
    @DisplayName("B50-1 Abendstand: nach dem gueltigen Sieg im Fenster 'besiegt' und der naechste Termin")
    void heuteBesiegt() {
        Gegnerwerte w = werte();
        Drachenwache.Abendstand offen = Drachenwache.abendstand(w, SAMSTAG_ABEND, BERLIN,
                a -> false);
        assertNotNull(offen.laeuft(), "ohne Sieg laeuft der Abend");
        assertFalse(offen.besiegt());
        Drachenwache.Abendstand besiegt = Drachenwache.abendstand(w, SAMSTAG_ABEND, BERLIN,
                a -> true);
        assertTrue(besiegt.besiegt());
        assertNull(besiegt.laeuft(), "kein 'Geh ins Ende!' mehr");
        assertEquals("Samstag, 26.12., 20:00", Drachenwache.terminText(besiegt.termin(), BERLIN),
                "der NAECHSTE Drachenabend");
        assertEquals(1300L, besiegt.topf());
        // Ausserhalb des Fensters fragt niemand nach dem Platz.
        Drachenwache.Abendstand spaet = Drachenwache.abendstand(w, SAMSTAG_SPAET, BERLIN, a -> {
            throw new AssertionError("ausserhalb des Fensters nicht gefragt");
        });
        assertFalse(spaet.besiegt());
        assertNull(spaet.laeuft());
    }

    @Test
    @DisplayName("B50-2 Abendstand am echten Gegnerbuch: verbrauchter Platz = besiegt, Ende des Fensters = wieder normal")
    void heuteBesiegtAmBuch() {
        Gegnerwerte w = werte();
        Gegnerwerte.Auftritt au = w.welten().get("end").get("enderdrache");
        Gegnerbuch buch = new Gegnerbuch(new SpeicherGegner(), new SpeicherKasse(0L),
                new Speicherzug());
        java.util.function.Function<Instant, Drachenwache.Abendstand> stand = t ->
                Drachenwache.abendstand(w, t, BERLIN,
                        a -> buch.platz(a, t, BERLIN) == Gegnerbuch.Platzstand.VERBRAUCHT);
        UUID id = buch.beginne("end", "enderdrache", Gegnerablage.Weg.UEBERNAHME, null, 0L,
                SAMSTAG_ABEND);
        assertTrue(buch.belege(id, au, SAMSTAG_ABEND, BERLIN));
        assertFalse(stand.apply(SAMSTAG_ABEND).besiegt(), "ein laufender Kampf ist kein Sieg");
        assertTrue(buch.verbrauchePlatz(id, SAMSTAG_ABEND.plusSeconds(60), BERLIN));
        assertTrue(stand.apply(SAMSTAG_ABEND.plusSeconds(120)).besiegt());
        assertFalse(stand.apply(SAMSTAG_SPAET).besiegt(), "nach dem Fenster: naechster Termin");
        // Die Instanz fragt genau diesen Platz (Speicher, keine Datenbank).
        String dw = quelle("Drachenwache.java");
        int m = dw.indexOf("Abendstand abendstand() {");
        int frage = dw.indexOf("buch.platz(a, nun, z) == Gegnerbuch.Platzstand.VERBRAUCHT", m);
        assertTrue(m > 0 && frage > m && frage < dw.indexOf("String terminZeile()"));
    }

    @Test
    @DisplayName("B50-3 /termine und Drachenwartin: eigene Saetze nach dem Sieg, verdrahtet im Plugin")
    void besiegtSaetze() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        TerminBefehle befehle = new TerminBefehle(null, sprache, null, null, null, null, null,
                null);
        befehle.gibDrachenabend(() -> "Samstag, 26.12., 20:00");
        String vorher = klar(befehle.drachenabendZeilen().get(0));
        assertFalse(vorher.contains("besiegt"), vorher);
        befehle.gibDrachenBesiegt(() -> true);
        String nachher = klar(befehle.drachenabendZeilen().get(0));
        assertTrue(nachher.contains("heute schon besiegt")
                && nachher.contains("Samstag, 26.12., 20:00"), nachher);
        befehle.gibDrachenBesiegt(() -> {
            throw new IllegalStateException("gestoert");
        });
        assertEquals(vorher, klar(befehle.drachenabendZeilen().get(0)),
                "eine Stoerung heisst: die alte Zeile");
        Gegnerwerte w = werte();
        Drachenabendseite seite = new Drachenabendseite(
                () -> Drachenwache.abendstand(w, SAMSTAG_ABEND, BERLIN, a -> true),
                () -> BERLIN, b -> b + " Mark");
        assertSame(GegnerSatz.DRACHE_MENUE_BESIEGT_ERKLAERUNG, seite.seite(
                Drachenabendseite.START).imFach(Drachenabendseite.TERMIN).get().erklaerung());
        String plugin = quelle("FreimarkenPlugin.java");
        assertTrue(plugin.contains("terminBefehle.gibDrachenBesiegt(dw::heuteBesiegt);"),
                "der Haken ist im Plugin verdrahtet");
        assertTrue(plugin.contains("new Drachenabendseite(dw::abendstand,"),
                "die Seite fragt die Instanz (mit dem Platz)");
    }

    // ------------------------------------------------------------ 2. Erste Bezwingung

    @Test
    @DisplayName("B50-4 Chronik: Erste Bezwingung nur beim Drachen, nur wenn nie besiegt, mit dem Bezwinger")
    void erstbezwingung() {
        UUID kampf = UUID.randomUUID();
        UUID a = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        UUID b = UUID.fromString("00000000-0000-0000-0000-00000000000b");
        List<Gegnertopf.Anteil> anteile = List.of(new Gegnertopf.Anteil(a, 900L, 900, 0L),
                new Gegnertopf.Anteil(b, 100L, 100, 0L));
        Chronikzeile z = Gegnerwache.erstbezwingung(true, false, kampf, b, anteile,
                SAMSTAG_ABEND);
        assertNotNull(z);
        assertEquals(Chronikart.ERSTBEZWINGUNG, z.art());
        assertEquals(kampf.toString(), z.bezug(), "einmal je Kampf (UNIQUE art, bezug)");
        assertEquals(b, z.spieler(), "der Toeter mit Anteil - wie das Ei");
        assertEquals("", z.name(), "nie der Gegner als Name");
        assertNull(z.wert());
        assertEquals(a, Gegnerwache.erstbezwingung(true, false, kampf, UUID.randomUUID(),
                anteile, SAMSTAG_ABEND).spieler(), "Toeter ohne Anteil: der groesste Anteil");
        assertNull(Gegnerwache.erstbezwingung(true, true, kampf, b, anteile, SAMSTAG_ABEND),
                "vorher schon besiegt: keine Zeile");
        assertNull(Gegnerwache.erstbezwingung(false, false, kampf, b, anteile, SAMSTAG_ABEND),
                "nur beim Drachen");
        assertNull(Gegnerwache.erstbezwingung(true, false, kampf, b, List.of(), SAMSTAG_ABEND));
        assertEquals(Chronikart.ERSTBEZWINGUNG, Chronikart.ausSchluessel("erstbezwingung")
                .orElseThrow());
        assertEquals("Erste Bezwingung des Enderdrachen", Sprachprobe.spracheAusDemJar()
                .wort(ChronikSatz.ERSTBEZWINGUNG, Einsatz.keine()));
    }

    @Test
    @DisplayName("B50-5 Chronik: die Meldung sitzt im gueltigen Sieg neben dem Ei, das Plugin schreibt sie in die Chronik")
    void erstbezwingungVerdrahtet() {
        String gw = quelle("Gegnerwache.java");
        int lohn = gw.indexOf("private void vanillaLohn(");
        int ei = gw.indexOf("merkeErstsiegEi(k, anteile, toeter);", lohn);
        int meldung = gw.indexOf("meldeErstbezwingung(k, anteile, toeter);", lohn);
        assertTrue(lohn > 0 && ei > lohn && meldung > ei, "dieselbe Stelle wie das Ei");
        int melde = gw.indexOf("private void meldeErstbezwingung(");
        assertTrue(gw.indexOf("kampf.hasBeenPreviouslyKilled()", melde) > melde,
                "vor dem Sieg nie besiegt - aus dem Drachenkampf");
        assertTrue(gw.indexOf("erstbezwingung.accept(zeile);", melde) > melde);
        String plugin = quelle("FreimarkenPlugin.java");
        int haken = plugin.indexOf("gegnerwache.gibErstbezwingung(");
        int merke = plugin.indexOf("erstChronik.merke(zeile);", haken);
        int ende = plugin.indexOf("terminBefehle.gibDrachenBesiegt(", haken);
        assertTrue(haken > 0 && merke > haken && merke < ende,
                "der Haken schreibt die Zeile in die Chronikablage");
        assertFalse(plugin.substring(haken, merke).contains("runTaskAsynchronously"),
                "im Hauptfaden: Nebenfaeden schreiben nicht ueber die gemeinsame Verbindung");
    }

    // ------------------------------------------------------------ 3. Kristall als erster Treffer

    @Test
    @DisplayName("B50-6 Erster Treffer: der Zuender eines Endkristalls am Drachen uebernimmt, Bett und TNT nicht")
    void kristallAlsErsterTreffer() {
        org.bukkit.entity.Player spieler = proxy(org.bukkit.entity.Player.class, Map.of());
        org.bukkit.entity.EnderDragon drache = proxy(org.bukkit.entity.EnderDragon.class,
                Map.of());
        org.bukkit.entity.EnderCrystal kristall = proxy(org.bukkit.entity.EnderCrystal.class,
                Map.of());
        org.bukkit.damage.DamageSource vomSpieler = proxy(org.bukkit.damage.DamageSource.class,
                Map.of("getCausingEntity", spieler));
        org.bukkit.damage.DamageSource ohne = proxy(org.bukkit.damage.DamageSource.class,
                Map.of());
        assertSame(spieler, Gegnerwache.ersterAusloeser(drache, kristall, vomSpieler));
        assertNull(Gegnerwache.ersterAusloeser(drache, kristall, ohne), "ohne Zuender");
        assertNull(Gegnerwache.ersterAusloeser(drache, kristall, null));
        assertNull(Gegnerwache.ersterAusloeser(drache, null, vomSpieler),
                "Bett/Anker: kein Wesen");
        assertNull(Gegnerwache.ersterAusloeser(drache,
                proxy(org.bukkit.entity.TNTPrimed.class, Map.of()), vomSpieler),
                "TNT bleibt wie bisher");
        assertNull(Gegnerwache.ersterAusloeser(proxy(org.bukkit.entity.Warden.class, Map.of()),
                kristall, vomSpieler), "nur beim Drachen");
        assertSame(spieler, Gegnerwache.ersterAusloeser(drache, spieler, ohne), "Nahkampf");
        org.bukkit.entity.Arrow pfeil = proxy(org.bukkit.entity.Arrow.class,
                Map.of("getShooter", spieler));
        assertSame(spieler, Gegnerwache.ersterAusloeser(drache, pfeil, ohne), "Geschoss");
        String gw = quelle("Gegnerwache.java");
        int hoerer = gw.indexOf("public void nachSchaden(EntityDamageEvent ereignis)");
        int frage = gw.indexOf(
                "ersterAusloeser(lv, erst.getDamager(), ereignis.getDamageSource())", hoerer);
        int uebernahme = gw.indexOf("k = versucheUebernahme(lv, erster);", hoerer);
        assertTrue(hoerer > 0 && frage > hoerer && uebernahme > frage,
                "die Uebernahme fragt den ersten Ausloeser");
    }

    // ------------------------------------------------------------ 4. Blockschutz

    private static World ende() {
        Map<String, Object> antworten = new java.util.HashMap<>();
        World welt = proxy(World.class, antworten);
        org.bukkit.boss.DragonBattle kampf = proxy(org.bukkit.boss.DragonBattle.class,
                Map.of("getEndPortalLocation", new Location(welt, 0.0, 64.0, 0.0)));
        antworten.put("getEnderDragonBattle", kampf);
        return welt;
    }

    private static Drachenwache wache(Gegnerwerte w) {
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        return new Drachenwache(null, () -> w, null, welt -> "end", () -> SAMSTAG_SPAET,
                () -> BERLIN, log);
    }

    @Test
    @DisplayName("B50-7 Blockschutz: im kampf-radius bei bloecke nie (ab Werk), immer - auch ausserhalb des Abends")
    void blockschutz() {
        assertTrue(Drachenwache.schuetzt(Gegnerwerte.Bloecke.NIE, true));
        assertFalse(Drachenwache.schuetzt(Gegnerwerte.Bloecke.VANILLA, true));
        assertFalse(Drachenwache.schuetzt(Gegnerwerte.Bloecke.NIE, false));
        Gegnerwerte w = werte();
        assertEquals(Gegnerwerte.Bloecke.NIE, w.arten().get("enderdrache").schalter().bloecke(),
                "ab Werk: Schutz an");
        World welt = ende();
        Drachenwache dw = wache(w);
        assertTrue(dw.blockschutz(new Location(welt, 100.0, 70.0, 100.0)), "im Radius 150");
        assertFalse(dw.blockschutz(new Location(welt, 200.0, 70.0, 0.0)), "ausserhalb");
        assertFalse(wache(w).blockschutz(null));
        // bloecke: vanilla - der Leser nimmt es beim Drachen an, der Schutz ist aus.
        YamlConfiguration g = lade("gegner.yml");
        g.set("arten.enderdrache.bloecke", "vanilla");
        Gegnerleser.Ergebnis e = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), g);
        assertTrue(e.klagen().stream().noneMatch(k -> k.contains("enderdrache.bloecke")),
                String.join("; ", e.klagen()));
        assertEquals(Gegnerwerte.Bloecke.VANILLA,
                e.werte().arten().get("enderdrache").schalter().bloecke());
        assertNotNull(e.werte().auftritt("end", "enderdrache"),
                "vanilla schaltet nur den Schutz aus - der Drachenabend bleibt");
        assertFalse(wache(e.werte()).blockschutz(new Location(welt, 100.0, 70.0, 100.0)));
        // Bei anderen Arten bleibt die Klage (nur Wither und Drache).
        YamlConfiguration h = lade("gegner.yml");
        h.set("arten.waerter.bloecke", "vanilla");
        Gegnerleser.Ergebnis f = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), h);
        assertTrue(f.klagen().stream().anyMatch(k -> k.contains("waerter.bloecke: vanilla gibt"
                + " es nur beim Wither und beim Enderdrachen")), String.join("; ", f.klagen()));
        assertEquals(Gegnerwerte.Bloecke.NIE, f.werte().arten().get("waerter").schalter()
                .bloecke());
    }

    @Test
    @DisplayName("B50-8 Blockschutz: Bett/Anker, Endkristall, Explosionsfeuer - Liste leeren, nie abbrechen")
    void blockschutzHoerer() throws Exception {
        Map<String, Class<?>> hoerer = Map.of(
                "beimBlockKnall", org.bukkit.event.block.BlockExplodeEvent.class,
                "beimKristallKnall", org.bukkit.event.entity.EntityExplodeEvent.class,
                "beimKnallfeuer", org.bukkit.event.block.BlockIgniteEvent.class);
        for (Map.Entry<String, Class<?>> h : hoerer.entrySet()) {
            Method m = Drachenwache.class.getMethod(h.getKey(), h.getValue());
            EventHandler a = m.getAnnotation(EventHandler.class);
            assertNotNull(a, h.getKey());
            assertEquals(EventPriority.HIGH, a.priority(), h.getKey());
            assertTrue(a.ignoreCancelled(), h.getKey());
        }
        String dw = quelle("Drachenwache.java");
        String knall = dw.substring(dw.indexOf("public void beimBlockKnall("),
                dw.indexOf("public void beimKristallKnall("));
        assertTrue(knall.contains("blockschutz(ereignis.getBlock().getLocation())")
                && knall.contains("ereignis.blockList().clear();")
                && !knall.contains("setCancelled"), "Bett/Anker: nur die Bloecke");
        String kristall = dw.substring(dw.indexOf("public void beimKristallKnall("),
                dw.indexOf("public void beimKnallfeuer("));
        assertTrue(kristall.contains("ereignis.getEntity() instanceof EnderCrystal")
                && kristall.contains("ereignis.blockList().clear();")
                && !kristall.contains("setCancelled"), "Kristall: nur die Bloecke");
        String feuer = dw.substring(dw.indexOf("public void beimKnallfeuer("));
        assertTrue(feuer.contains("BlockIgniteEvent.IgniteCause.EXPLOSION")
                && feuer.contains("ereignis.setCancelled(true);")
                && !feuer.contains("ENDER_CRYSTAL"), "nur Explosionsfeuer, nie das der Saeulen");
    }

    // ------------------------------------------------------------ 6. bei-phase / ansage

    private static Gegnerleser.Ergebnis mitBaustein(String art, String name,
                                                    Map<String, Object> baustein) {
        YamlConfiguration g = lade("gegner.yml");
        g.set("arten." + art + ".bausteine." + name, baustein);
        return Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), g);
    }

    private static boolean hat(Gegnerleser.Ergebnis e, String art, String baustein) {
        return e.werte().arten().get(art).bausteine().stream()
                .anyMatch(b -> b.name().equals(baustein));
    }

    @Test
    @DisplayName("B50-9 Leser: bei-phase an einem Baustein ohne Takt faellt weg, ansage dort klagt nur")
    void taktKlagen() {
        Map<String, Object> phase = new LinkedHashMap<>();
        phase.put("typ", "rueckschlag");
        phase.put("bei-phase", List.of("hover"));
        Gegnerleser.Ergebnis e = mitBaustein("enderdrache", "r", phase);
        assertFalse(hat(e, "enderdrache", "r"));
        assertTrue(e.klagen().stream().anyMatch(k -> k.contains(
                "enderdrache.bausteine.r.bei-phase: rueckschlag wirkt nicht im Takt")),
                String.join("; ", e.klagen()));
        Map<String, Object> ansage = new LinkedHashMap<>();
        ansage.put("typ", "rueckschlag");
        ansage.put("ansage", "Zurueck!");
        Gegnerleser.Ergebnis f = mitBaustein("wither", "r", ansage);
        assertTrue(hat(f, "wither", "r"), "der Baustein bleibt");
        assertTrue(f.klagen().stream().anyMatch(k -> k.contains(
                "wither.bausteine.r.ansage: rueckschlag wirkt nicht im Takt")),
                String.join("; ", f.klagen()));
        // Im Takt (ruf) bleibt alles still - die Knochengarde des Withers ab Werk.
        assertTrue(Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), lade("gegner.yml"))
                .klagen().isEmpty());
        Map<String, Object> takt = new LinkedHashMap<>();
        takt.put("typ", "aura");
        takt.put("ansage", "Gift!");
        takt.put("bei-phase", List.of("hover"));
        Gegnerleser.Ergebnis g = mitBaustein("enderdrache", "a", takt);
        assertTrue(g.klagen().stream().noneMatch(k -> k.contains("wirkt nicht im Takt")),
                String.join("; ", g.klagen()));
    }

    @Test
    @DisplayName("B50-10 Leser: die Liste ohne Takt ist genau die der Bausteintafel (imTakt false)")
    void taktListe() {
        Set<String> tafel = new TreeSet<>();
        Bausteintafel.TAFEL.forEach((typ, wirkung) -> {
            if (!wirkung.imTakt()) {
                tafel.add(typ);
            }
        });
        assertEquals(tafel, new TreeSet<>(Gegnerleser.NICHT_IM_TAKT));
    }
}
