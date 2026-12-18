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
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.SpeicherGegner;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Raid;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Raider;
import org.bukkit.event.entity.EntityBreakDoorEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.raid.RaidFinishEvent;
import org.bukkit.event.raid.RaidSpawnWaveEvent;
import org.bukkit.event.raid.RaidStopEvent;
import org.bukkit.event.raid.RaidTriggerEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Ueberfaelle [13.12.2026, R49 Bahn G]: Ort, Abweisung mit EINER Flasche, Blockriegel,
 * Beitrag, Sieg mit und ohne Platz, Verfall, Niederlage, Neustart, Hauptleute ueber den
 * Elitehaken (Attrappe), die Seite an der Jaeger-Figur. Die Raids, Spieler und Wesen sind
 * Attrappen; Gegnerbuch und gegner.yml sind echt.
 */
class UeberfallBahnG49Test {

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static final Instant NUN = Instant.parse("2026-12-13T18:00:00Z");
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** Das Omen je Spieler-Attrappe (Verstaerker, -1 = keins). */
    private static final Map<UUID, int[]> OMEN = new java.util.concurrent.ConcurrentHashMap<>();

    // ------------------------------------------------------------------ Aufbau

    private static Path resourcen() {
        return Quellen.ordner().getParent().getParent().getParent().getParent()
                .resolve("resources");
    }

    private static YamlConfiguration lade(String name) {
        return YamlConfiguration.loadConfiguration(new File(resourcen().resolve(name).toString()));
    }

    private static Gegnerwerte jarWerte() {
        Gegnerleser.Ergebnis e = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")),
                lade("gegner.yml"));
        return e.werte();
    }

    /** Eine Attrappe: beantwortet nur, was in der Tafel steht. */
    @SuppressWarnings("unchecked")
    private static <T> T attrappe(Class<T> art, Map<String, Object> antworten) {
        return (T) Proxy.newProxyInstance(art.getClassLoader(), new Class<?>[] {art},
                (selbst, m, a) -> {
                    switch (m.getName()) {
                        case "hashCode":
                            return System.identityHashCode(selbst);
                        case "equals":
                            return selbst == a[0];
                        case "toString":
                            return art.getSimpleName() + "-Attrappe";
                        default:
                            break;
                    }
                    Object w = antworten.get(m.getName());
                    if (w instanceof java.util.function.Function<?, ?> f) {
                        return ((java.util.function.Function<Object[], Object>) f).apply(a);
                    }
                    if (!antworten.containsKey(m.getName())) {
                        throw new UnsupportedOperationException(art.getSimpleName()
                                + "-Attrappe beantwortet " + m.getName() + " nicht.");
                    }
                    return w;
                });
    }

    /** Ein PDC aus einer Karte (Schluessel als Text). */
    private static PersistentDataContainer pdc() {
        Map<String, Object> werte = new HashMap<>();
        return attrappe(PersistentDataContainer.class, Map.of(
                "has", (java.util.function.Function<Object[], Object>) a ->
                        werte.containsKey(a[0].toString()),
                "get", (java.util.function.Function<Object[], Object>) a ->
                        werte.get(a[0].toString()),
                "set", (java.util.function.Function<Object[], Object>) a -> {
                    werte.put(a[0].toString(), a[2]);
                    return null;
                }));
    }

    private static World welt(String schluessel) {
        return attrappe(World.class, Map.of("getName", schluessel));
    }

    /** Ein Raid: Kennung (-1 = neu), Status, Wellen. */
    private static Raid raid(int id, Raid.RaidStatus[] status, int[] wellen, World w) {
        PersistentDataContainer pdc = pdc();
        Location mitte = new Location(w, 812, 64, -340);
        return attrappe(Raid.class, Map.of(
                "getId", id,
                "getPersistentDataContainer", pdc,
                "getLocation", (java.util.function.Function<Object[], Object>) a -> mitte.clone(),
                "getStatus", (java.util.function.Function<Object[], Object>) a -> status[0],
                "isStarted", id >= 0,
                "getSpawnedGroups", (java.util.function.Function<Object[], Object>) a -> wellen[0],
                "getTotalGroups", (java.util.function.Function<Object[], Object>) a -> wellen[1]));
    }

    /** Ein Spieler: sammelt seine Zeilen; Omen (Verstaerker) oder keins. */
    private static Player spieler(UUID kennung, List<String> zeilen, int[] omen) {
        OMEN.put(kennung, omen);
        return attrappe(Player.class, Map.of(
                "getUniqueId", kennung,
                "getName", "Anna",
                "sendMessage", (java.util.function.Function<Object[], Object>) a -> {
                    zeilen.add(PlainTextComponentSerializer.plainText()
                            .serialize((Component) a[0]));
                    return null;
                },
                "isOnline", true));
    }

    private static Raider raider(EntityType typ, Raid raid) {
        UUID kennung = UUID.randomUUID();
        return attrappe(Raider.class, Map.of("getType", typ, "getRaid",
                (java.util.function.Function<Object[], Object>) a -> raid,
                "getUniqueId", kennung));
    }

    /** Die Probe: Welten, Hand und Haken als Tafeln. */
    private static final class Probe {
        final Gegnerwerte werte;
        final SpeicherGegner ablage;
        Gegnerbuch buch;
        final Map<String, String> namen = new HashMap<>(Map.of("freimarken:kornmark",
                "kornmark", "freimarken:markstadt", "markstadt"));
        boolean fremd;
        int laufende;
        /** [R50 A50] Die Raids der Welten (wie World.getRaids()); loese() traegt neue ein. */
        final List<Raid> raids = new ArrayList<>();
        /** [R50 A50] Ob die Mitten geladen sind (false: alle eingefroren). */
        boolean geladen = true;
        /** [R50 A50] Die Uhr der Wache - die Probe stellt sie vor. */
        Instant uhr = NUN;
        boolean stoerung;
        final Map<UUID, Player> online = new HashMap<>();
        final List<String> flaschen = new ArrayList<>();
        final List<String> beute = new ArrayList<>();
        final List<String> haken = new ArrayList<>();
        final List<String> verliehen = new ArrayList<>();
        Ueberfallwache wache;

        Probe(Gegnerwerte werte, SpeicherGegner ablage) {
            this.werte = werte;
            this.ablage = ablage;
            this.buch = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
            this.wache = baue();
        }

        Ueberfallwache baue() {
            Ueberfallwache.Welten welten = new Ueberfallwache.Welten() {
                @Override
                public String name(World w) {
                    return namen.get(w.getName());
                }

                @Override
                public String anzeige(String w) {
                    return w.equals("kornmark") ? "Kornmark" : w;
                }

                @Override
                public boolean fremderBesitz(Location mitte, int radius, UUID wer) {
                    if (stoerung) {
                        throw new IllegalStateException("kaputt");
                    }
                    return fremd;
                }

                @Override
                public List<Ueberfallwache.Raidstand> raids() {
                    // [R50 A50] Die Welten sehen die Raids selbst (wie getRaids() im Spiel);
                    // dazu "laufende" Raids ohne Marke (vor dem Update).
                    List<Ueberfallwache.Raidstand> alle = new ArrayList<>(
                            Ueberfallwache.raidstaende(raids, m -> geladen, uhr.toEpochMilli()));
                    for (int i = 0; i < laufende; i++) {
                        alle.add(new Ueberfallwache.Raidstand(null, 0L, true));
                    }
                    return alle;
                }

                @Override
                public Collection<? extends Player> nahe(Location mitte, int radius) {
                    return online.values();
                }

                @Override
                public Player spieler(UUID kennung) {
                    return online.get(kennung);
                }
            };
            Ueberfallwache.Hand hand = new Ueberfallwache.Hand() {
                @Override
                public int nimmOmen(Player wer) {
                    int[] omen = OMEN.get(wer.getUniqueId());
                    int v = omen[0];
                    omen[0] = -1;
                    return v;
                }

                @Override
                public Ueberfallwache.Ablage flasche(Player wer, int verstaerker) {
                    flaschen.add(wer.getUniqueId() + ":" + verstaerker);
                    return Ueberfallwache.Ablage.INVENTAR;
                }

                @Override
                public Ueberfallwache.Ablage beute(Player wer, Gegnerwerte.Beutetabelle t) {
                    beute.add(wer.getUniqueId().toString());
                    return Ueberfallwache.Ablage.FACH;
                }
            };
            Elitehaken attrappe = new Elitehaken() {
                @Override
                public boolean werteAuf(LivingEntity wesen, String art, String welt) {
                    haken.add(wesen.getType().name().toLowerCase(java.util.Locale.ROOT) + ">"
                            + art + "@" + welt);
                    return true;
                }
            };
            Gegnerwache.Anbindung an = new Gegnerwache.Anbindung() {
                @Override
                public List<String> verleihe(UUID wer, List<String> kosmetik) {
                    verliehen.addAll(kosmetik);
                    return kosmetik;
                }
            };
            Sprache sprache = Sprachprobe.spracheAusDemJar();
            return new Ueberfallwache(() -> werte, () -> buch, () -> sprache, () -> attrappe,
                    () -> an, welten, hand, Ueberfallwache.Planer.SOFORT, () -> uhr,
                    () -> ZONE, () -> 1_000L, Logger.getLogger("probe"));
        }

        /** Ein Ausloeser durch den ECHTEN Zuhoerer: HIGH, dann MONITOR. */
        RaidTriggerEvent loese(Raid raid, World w, Player wer) {
            RaidTriggerEvent e = new RaidTriggerEvent(raid, w, wer);
            wache.beimAusloesen(e);
            wache.nachAusloesen(e);
            if (!e.isCancelled() && !raids.contains(raid)) {
                raids.add(raid);
            }
            return e;
        }
    }

    // ------------------------------------------------------------------ Proben

    @Test
    @DisplayName("G49-1 Abweisung: Omen ab, EINE Flasche derselben Stufe - ein zweiter Lauf"
            + " gibt keine zweite")
    void abweisungOhneVerdopplung() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        List<String> zeilen = new ArrayList<>();
        int[] omen = {2};
        UUID anna = UUID.randomUUID();
        Player p = spieler(anna, zeilen, omen);
        World stadt = welt("freimarken:markstadt");
        RaidTriggerEvent e = pr.loese(raid(-1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING},
                new int[] {0, 5}, stadt), stadt, p);
        assertTrue(e.isCancelled());
        assertEquals(List.of(anna + ":2"), pr.flaschen);
        assertEquals(-1, omen[0], "das Omen ist ab");
        assertEquals(2, zeilen.size(), "Absage und Flasche: " + zeilen);
        assertTrue(zeilen.get(0).contains("markstadt"), zeilen.get(0));
        assertTrue(zeilen.get(1).contains("Stufe 3"), zeilen.get(1));
        // Derselbe Ausloeser noch einmal (MONITOR doppelt, kein Omen mehr): keine Flasche.
        pr.wache.beimAusloesen(e);
        pr.wache.nachAusloesen(e);
        assertEquals(1, pr.flaschen.size(), "nie eine zweite Flasche");
        assertTrue(pr.ablage.offene().isEmpty(), "kein Kampf");
    }

    @Test
    @DisplayName("G49-2 Reihenfolge Welt, Zahl (nur neu), Besitz; Stoerung sagt ab;"
            + " flasche-zurueck und fremde Absage geben nichts")
    void reihenfolgeUndAusnahmen() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        World korn = welt("freimarken:kornmark");
        Raid neu = raid(-1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, new int[] {0, 3},
                korn);
        Player p = spieler(UUID.randomUUID(), new ArrayList<>(), new int[] {0});
        pr.laufende = 3;
        pr.fremd = true;
        assertEquals(Ueberfallwache.Grund.ZAHL, pr.wache.pruefe(neu, korn, p));
        Raid laufend = raid(4, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING},
                new int[] {1, 3}, korn);
        assertEquals(Ueberfallwache.Grund.BESITZ, pr.wache.pruefe(laufend, korn, p),
                "eine Verlaengerung zaehlt nicht gegen hoechstens-gleichzeitig");
        pr.laufende = 2;
        assertEquals(Ueberfallwache.Grund.BESITZ, pr.wache.pruefe(neu, korn, p));
        pr.fremd = false;
        assertNull(pr.wache.pruefe(neu, korn, p));
        pr.stoerung = true;
        RaidTriggerEvent e = pr.loese(neu, korn, p);
        assertTrue(e.isCancelled(), "eine Stoerung sagt ab");
        assertEquals(1, pr.flaschen.size());
        // Eine fremde Absage (anderer Hoerer): Paper nimmt das Omen - wir geben nichts.
        pr.stoerung = false;
        RaidTriggerEvent fremd = new RaidTriggerEvent(neu, korn, p);
        fremd.setCancelled(true);
        pr.wache.nachAusloesen(fremd);
        assertEquals(1, pr.flaschen.size());
        // flasche-zurueck: false - Absage ja, Flasche nein.
        Gegnerwerte w = pr.werte;
        Gegnerwerte.Ueberfallwerte u = w.ueberfall();
        Gegnerwerte.Ueberfallwerte ohne = new Gegnerwerte.Ueberfallwerte(u.an(), u.welten(),
                u.pruefRadius(), u.hoechstensGleichzeitig(), u.spielerSchadenMindestProzent(),
                u.abklingzeitMinuten(), u.kampfHoechstensMinuten(), u.art(), u.anzeige(),
                u.beute(), u.hauptmann(), u.bannerherr(), false);
        Probe ohneFlasche = new Probe(mitUeberfall(w, ohne), new SpeicherGegner());
        ohneFlasche.fremd = true;
        assertTrue(ohneFlasche.loese(neu, korn, spieler(UUID.randomUUID(), new ArrayList<>(),
                new int[] {1})).isCancelled());
        assertTrue(ohneFlasche.flaschen.isEmpty());
    }

    private static Gegnerwerte mitUeberfall(Gegnerwerte w, Gegnerwerte.Ueberfallwerte u) {
        return new Gegnerwerte(w.an(), w.taktTicks(), w.hoechstensGleichzeitig(),
                w.ankuendigungRadius(), w.leine(), w.rueckzugSekunden(),
                w.gruppenzuschlagProzent(), w.gruppenzuschlagBis(), w.netzHoechstens(),
                w.netzSchaden(), w.netzWelten(), w.vorlaufSekunden(), w.anteil(), w.arten(),
                w.welten(), w.beute(), w.titel(), w.chronik(), w.leineTiefe(), u);
    }

    @Test
    @DisplayName("G49-3 Blockriegel: Tuer, Feld und Laub bleiben heil - nur ohne Raid nicht")
    void blockriegel() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        World korn = welt("freimarken:kornmark");
        Raid raid = raid(1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, new int[] {1, 3},
                korn);
        Raider diener = raider(EntityType.VINDICATOR, raid);
        EntityBreakDoorEvent tuer = new EntityBreakDoorEvent(diener, null, null);
        pr.wache.beimBlock(tuer);
        assertTrue(tuer.isCancelled(), "die Tuer bleibt");
        EntityChangeBlockEvent feld = new EntityChangeBlockEvent(raider(EntityType.RAVAGER,
                raid), null, null);
        pr.wache.beimBlock(feld);
        assertTrue(feld.isCancelled(), "Feld und Laub bleiben");
        EntityChangeBlockEvent ohne = new EntityChangeBlockEvent(raider(EntityType.VINDICATOR,
                null), null, null);
        pr.wache.beimBlock(ohne);
        assertFalse(ohne.isCancelled(), "ein Diener ohne Ueberfall ist Vanilla");
    }

    /** Ein erlaubter Ueberfall: Ausloeser, Beitraege (Spieler und Golem), Sieg. */
    private static Raid kampf(Probe pr, UUID anna, double annaSchaden, double golem,
                              List<String> zeilen) {
        World korn = welt("freimarken:kornmark");
        Raid.RaidStatus[] status = {Raid.RaidStatus.ONGOING};
        Raid raid = raid(-1, status, new int[] {0, 3}, korn);
        Player p = spieler(anna, zeilen, new int[] {0});
        pr.online.put(anna, p);
        assertFalse(pr.loese(raid, korn, p).isCancelled());
        Ueberfallwache.Lauf l = pr.wache.lauf(raid);
        assertNotNull(l, "der Raid traegt seine Marke");
        Gegnerwerte.Anteilwerte aw = pr.werte.anteil();
        UUID angreifer = UUID.randomUUID();
        Ueberfallwache.zaehle(l, angreifer, annaSchaden, "entity_attack", anna, 1_000L, aw);
        Ueberfallwache.zaehle(l, angreifer, golem, "entity_attack", null, 1_000L, aw);
        status[0] = Raid.RaidStatus.VICTORY;
        pr.wache.beimEnde(new RaidFinishEvent(raid, korn, List.of(p)));
        return raid;
    }

    @Test
    @DisplayName("G49-4 Sieg mit Platz: Weg UEBERFALL, Stand SIEG, 0 Mark, Beute, Dorfretter;"
            + " der zweite in der Welt ohne Platz - Titel ja, Beute nein")
    void siegMitUndOhnePlatz() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        UUID anna = UUID.randomUUID();
        List<String> zeilen = new ArrayList<>();
        Raid erster = kampf(pr, anna, 80.0, 20.0, zeilen);
        UUID k1 = Ueberfallwache.marke(erster);
        Gegnerablage.Kampf kampf = pr.ablage.kampf(k1);
        assertEquals(Gegnerablage.Weg.UEBERFALL, kampf.weg());
        assertEquals(Gegnerablage.Stand.SIEG, kampf.stand());
        assertEquals("ueberfall", kampf.art());
        assertEquals(0L, pr.ablage.anteile(k1).get(0).mark(), "kein Topf");
        assertEquals(List.of(anna.toString()), pr.beute);
        assertEquals(List.of("titel-dorfretter"), pr.verliehen);
        assertTrue(zeilen.stream().anyMatch(z -> z.contains("gerettet")), "" + zeilen);
        assertTrue(zeilen.stream().anyMatch(z -> z.contains("Abholfach")), "" + zeilen);
        Raid zweiter = kampf(pr, anna, 90.0, 0.0, zeilen);
        assertEquals(Gegnerablage.Stand.SIEG_OHNE_PLATZ,
                pr.ablage.kampf(Ueberfallwache.marke(zweiter)).stand());
        assertEquals(1, pr.beute.size(), "ohne Platz keine Beute");
        assertEquals(2, pr.ablage.siegeArten(anna, java.util.Set.of("ueberfall")));
        assertEquals(0, pr.ablage.siege(anna, java.util.Set.of("kornmark")),
                "Ueberfaelle zaehlen nie fuer die Welttitel");
    }

    @Test
    @DisplayName("G49-5 Zu wenig Spielerschaden (Golem, Lava): VERFALLEN - kein Titel, keine"
            + " Beute, der Platz bleibt")
    void verfallen() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        UUID anna = UUID.randomUUID();
        List<String> zeilen = new ArrayList<>();
        Raid raid = kampf(pr, anna, 60.0, 40.0, zeilen);
        assertEquals(Gegnerablage.Stand.VERFALLEN,
                pr.ablage.kampf(Ueberfallwache.marke(raid)).stand());
        assertTrue(pr.beute.isEmpty());
        assertTrue(pr.verliehen.isEmpty());
        assertTrue(zeilen.stream().anyMatch(z -> z.contains("60 %") && z.contains("70 %")),
                "" + zeilen);
        // Der Platz blieb: der naechste ehrliche Sieg bekommt die Beute.
        kampf(pr, anna, 100.0, 0.0, zeilen);
        assertEquals(1, pr.beute.size());
    }

    @Test
    @DisplayName("G49-6 Die Schwelle kommt aus ueberfall (nicht aus anteil): 50 % genuegen"
            + " bei spieler-schaden-mindest-prozent 50")
    void schwelleAusUeberfall() {
        Gegnerwerte w = jarWerte();
        Gegnerwerte.Ueberfallwerte u = w.ueberfall();
        Gegnerwerte.Ueberfallwerte halb = new Gegnerwerte.Ueberfallwerte(u.an(), u.welten(),
                u.pruefRadius(), u.hoechstensGleichzeitig(), 50, u.abklingzeitMinuten(),
                u.kampfHoechstensMinuten(), u.art(), u.anzeige(), u.beute(), u.hauptmann(),
                u.bannerherr(), u.flascheZurueck());
        Probe pr = new Probe(mitUeberfall(w, halb), new SpeicherGegner());
        Raid raid = kampf(pr, UUID.randomUUID(), 60.0, 40.0, new ArrayList<>());
        assertEquals(Gegnerablage.Stand.SIEG, pr.ablage.kampf(Ueberfallwache.marke(raid))
                .stand());
    }

    @Test
    @DisplayName("G49-7 Niederlage und Abzug: Rueckzug, kein Titel; das Stopp nach dem Ende"
            + " ist still")
    void niederlageUndAbzug() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        World korn = welt("freimarken:kornmark");
        UUID anna = UUID.randomUUID();
        List<String> zeilen = new ArrayList<>();
        Player p = spieler(anna, zeilen, new int[] {0});
        pr.online.put(anna, p);
        Raid.RaidStatus[] status = {Raid.RaidStatus.ONGOING};
        Raid raid = raid(-1, status, new int[] {0, 3}, korn);
        pr.loese(raid, korn, p);
        status[0] = Raid.RaidStatus.LOSS;
        pr.wache.beimEnde(new RaidFinishEvent(raid, korn, List.of()));
        assertEquals(Gegnerablage.Stand.RUECKZUG,
                pr.ablage.kampf(Ueberfallwache.marke(raid)).stand());
        assertTrue(zeilen.stream().anyMatch(z -> z.contains("gefallen")), "" + zeilen);
        int vorher = zeilen.size();
        pr.wache.beimAbbruch(new RaidStopEvent(raid, korn, RaidStopEvent.Reason.FINISHED));
        assertEquals(vorher, zeilen.size(), "nach dem Ende still");
        Raid zweiter = raid(-1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING},
                new int[] {0, 3}, korn);
        pr.loese(zweiter, korn, p);
        Ueberfallwache.zaehle(pr.wache.lauf(zweiter), UUID.randomUUID(), 5.0,
                "entity_attack", anna, 1_000L, pr.werte.anteil());
        pr.wache.beimAbbruch(new RaidStopEvent(zweiter, korn, RaidStopEvent.Reason.TIMEOUT));
        assertEquals(Gegnerablage.Stand.RUECKZUG,
                pr.ablage.kampf(Ueberfallwache.marke(zweiter)).stand());
        assertTrue(zeilen.get(zeilen.size() - 1).contains("abgezogen"), "" + zeilen);
        assertTrue(pr.verliehen.isEmpty());
    }

    @Test
    @DisplayName("G49-8 Neustart mitten im Ueberfall: Rueckzug beim Start, der Sieg danach ohne"
            + " Wertung, kein zweiter Kampf")
    void neustart() {
        SpeicherGegner ablage = new SpeicherGegner();
        Probe vorher = new Probe(jarWerte(), ablage);
        World korn = welt("freimarken:kornmark");
        UUID anna = UUID.randomUUID();
        List<String> zeilen = new ArrayList<>();
        Player p = spieler(anna, zeilen, new int[] {0});
        Raid.RaidStatus[] status = {Raid.RaidStatus.ONGOING};
        Raid raid = raid(-1, status, new int[] {0, 3}, korn);
        vorher.loese(raid, korn, p);
        UUID kampf = Ueberfallwache.marke(raid);
        assertEquals(1, ablage.offene().size());
        // Der Neustart: neues Buch auf derselben Ablage (wie Gegnerwerk.baue), neue Wache.
        Probe nachher = new Probe(jarWerte(), ablage);
        nachher.buch.erstatteNachNeustart();
        assertEquals(Gegnerablage.Stand.RUECKZUG, ablage.kampf(kampf).stand());
        nachher.online.put(anna, p);
        assertNull(nachher.wache.lauf(raid), "kein Lauf nach dem Neustart");
        status[0] = Raid.RaidStatus.VICTORY;
        nachher.wache.beimEnde(new RaidFinishEvent(raid, korn, List.of(p)));
        assertEquals(Gegnerablage.Stand.RUECKZUG, ablage.kampf(kampf).stand());
        assertTrue(ablage.offene().isEmpty(), "kein zweiter Kampf");
        assertTrue(nachher.beute.isEmpty());
        assertTrue(nachher.verliehen.isEmpty());
        assertTrue(zeilen.get(zeilen.size() - 1).contains("Neustart"), "" + zeilen);
    }

    @Test
    @DisplayName("G49-9 Hauptleute ueber den Elitehaken (Attrappe): Anfuehrer mit Grundart,"
            + " sonst der erste passende, letzte Welle Bannerherr; Wellenzeilen")
    void hauptleute() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        World korn = welt("freimarken:kornmark");
        List<String> zeilen = new ArrayList<>();
        UUID anna = UUID.randomUUID();
        Player p = spieler(anna, zeilen, new int[] {0});
        pr.online.put(anna, p);
        int[] wellen = {0, 3};
        Raid raid = raid(-1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, wellen, korn);
        pr.loese(raid, korn, p);
        Raider pluenderer = raider(EntityType.PILLAGER, raid);
        Raider diener = raider(EntityType.VINDICATOR, raid);
        wellen[0] = 1;
        pr.wache.beiWelle(new RaidSpawnWaveEvent(raid, korn, pluenderer,
                List.of(pluenderer, diener)));
        wellen[0] = 2;
        pr.wache.beiWelle(new RaidSpawnWaveEvent(raid, korn, diener, List.of(diener,
                pluenderer)));
        wellen[0] = 3;
        pr.wache.beiWelle(new RaidSpawnWaveEvent(raid, korn, pluenderer,
                List.of(pluenderer, diener)));
        assertEquals(List.of("pillager>hauptmann@kornmark", "pillager>hauptmann@kornmark",
                "vindicator>bannerherr@kornmark"), pr.haken);
        // Keiner passt: kein Aufruf.
        assertNull(Ueberfallwache.hauptmann(diener, List.of(diener),
                pr.werte.arten().get("hauptmann")));
        assertTrue(zeilen.get(0).contains("812 / -340") && zeilen.get(0).contains("Kornmark")
                && zeilen.get(0).contains("3 Wellen"), "" + zeilen);
        assertEquals(4, zeilen.size(), "Beginn und drei Wellen: " + zeilen);
        // Ein Raid ohne Marke (vor dem Update): keine Zeile, kein Haken.
        Raid alt = raid(9, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, wellen, korn);
        pr.wache.beiWelle(new RaidSpawnWaveEvent(alt, korn, pluenderer, List.of(pluenderer)));
        assertEquals(3, pr.haken.size());
    }

    @Test
    @DisplayName("G49-10 Brandschaden zaehlt fuer den letzten eigenen Schlag am selben"
            + " Angreifer")
    void brand() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        Ueberfallwache.Lauf l = new Ueberfallwache.Lauf(UUID.randomUUID(), "kornmark", false);
        UUID anna = UUID.randomUUID();
        UUID a1 = UUID.randomUUID();
        UUID a2 = UUID.randomUUID();
        Gegnerwerte.Anteilwerte aw = pr.werte.anteil();
        Ueberfallwache.zaehle(l, a1, 4.0, "entity_attack", anna, 1_000L, aw);
        Ueberfallwache.zaehle(l, a1, 2.0, "fire_tick", null, 2_000L, aw);
        Ueberfallwache.zaehle(l, a2, 3.0, "fire_tick", null, 2_000L, aw);
        assertEquals(6.0, l.beitraege.get(anna).schaden, 1e-9);
        assertEquals(9.0, l.gesamt, 1e-9);
    }

    @Test
    @DisplayName("G49-11 Die Seite: Knopf auf der vierreihigen Startseite, Welten mit Stand,"
            + " Zurueck zum Start")
    void seite() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        Ueberfallwache.Welten welten = new Ueberfallwache.Welten() {
            @Override
            public String name(World w) {
                return null;
            }

            @Override
            public String anzeige(String w) {
                return w;
            }

            @Override
            public boolean fremderBesitz(Location m, int r, UUID s) {
                return false;
            }

            @Override
            public List<Ueberfallwache.Raidstand> raids() {
                return List.of(new Ueberfallwache.Raidstand(null, 0L, true));
            }

            @Override
            public Collection<? extends Player> nahe(Location m, int r) {
                return List.of();
            }

            @Override
            public Player spieler(UUID k) {
                return null;
            }
        };
        Ueberfallseite seite = new Ueberfallseite(() -> pr.werte, () -> pr.buch, welten,
                "vogtei"::equals, () -> 1, Ueberfallwache.Planer.SOFORT, () -> NUN,
                () -> ZONE, Logger.getLogger("probe"));
        Menuetafel start = new Menuetafel(GegnerSatz.MENUE_TITEL, 4, List.of());
        Menuetafel mit = seite.mitKnopf(start, null);
        assertEquals(1, mit.eintraege().size());
        assertEquals(Ueberfallseite.KNOPF, mit.eintraege().get(0).fach());
        Menuetafel klein = new Menuetafel(GegnerSatz.MENUE_TITEL, 3, List.of());
        assertSame(klein, seite.mitKnopf(klein, null), "die Ja-Seite bleibt");
        // Den Platz in der Kornmark verbrauchen.
        UUID k = pr.buch.beginne("kornmark", "ueberfall", Gegnerablage.Weg.UEBERFALL, null, 0L,
                NUN);
        Gegnerwerte.Ueberfallwerte u = pr.werte.ueberfall();
        assertTrue(pr.buch.belege(k, Ueberfallwache.auftritt("kornmark", u), NUN, ZONE));
        assertTrue(pr.buch.verbrauchePlatz(k, NUN, ZONE));
        Menuetafel t = seite.seite(null, Ueberfallseite.START);
        Map<String, Satz> stand = new HashMap<>();
        AtomicInteger i = new AtomicInteger();
        List<String> welt = u.welten().stream().sorted().toList();
        t.eintraege().stream().filter(e -> e.name() == UeberfallSatz.MENUE_WELT_NAME)
                .forEach(e -> stand.put(welt.get(i.getAndIncrement()), e.erklaerung()));
        assertEquals(UeberfallSatz.MENUE_WELT_RUHT, stand.get("kornmark"));
        assertEquals(UeberfallSatz.MENUE_WELT_BELEGT, stand.get("vogtei"));
        assertEquals(UeberfallSatz.MENUE_WELT_BEREIT, stand.get("hochwald"));
        assertEquals(4, stand.size());
        assertTrue(t.eintraege().stream().anyMatch(e -> e.ziel()
                .equals(new Menuetafel.Ziel.Seite(Figurmenue.START))));
    }

    // ------------------------------------------------------------------ [R49b G49b]

    /** Die Welten fuer die Seite: nichts besitzt, nichts laeuft ausser {@code laufen}. */
    private static Ueberfallwache.Welten einfacheWelten(int laufen) {
        return new Ueberfallwache.Welten() {
            @Override
            public String name(World w) {
                return null;
            }

            @Override
            public String anzeige(String w) {
                return w.equals("kornmark") ? "Kornmark" : w;
            }

            @Override
            public boolean fremderBesitz(Location m, int r, UUID s) {
                return false;
            }

            @Override
            public List<Ueberfallwache.Raidstand> raids() {
                return java.util.Collections.nCopies(laufen,
                        new Ueberfallwache.Raidstand(null, 0L, true));
            }

            @Override
            public Collection<? extends Player> nahe(Location m, int r) {
                return List.of();
            }

            @Override
            public Player spieler(UUID k) {
                return null;
            }
        };
    }

    @Test
    @DisplayName("G49b-1 Hoechstens 3: auch eingefrorene Raids (Mitte nicht geladen) zaehlen"
            + " ueber die eigene Liste; beendete und abgebrochene fallen heraus")
    void hoechstzahlMitEingefrorenen() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        World korn = welt("freimarken:kornmark");
        Player p = spieler(UUID.randomUUID(), new ArrayList<>(), new int[] {0});
        pr.online.put(p.getUniqueId(), p);
        // Die Welten sehen NICHTS laufen (alle drei Mitten sind entladen) - die Liste der
        // Wache kennt sie trotzdem (Kampfkennung im Raid-PDC).
        pr.laufende = 0;
        Raid.RaidStatus[] erster = {Raid.RaidStatus.ONGOING};
        Raid r1 = raid(-1, erster, new int[] {0, 3}, korn);
        Raid.RaidStatus[] zweiterStatus = {Raid.RaidStatus.ONGOING};
        Raid r2 = raid(-1, zweiterStatus, new int[] {0, 3}, korn);
        Raid r3 = raid(-1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, new int[] {0, 3},
                korn);
        for (Raid r : List.of(r1, r2, r3)) {
            assertFalse(pr.loese(r, korn, p).isCancelled());
        }
        assertEquals(3, pr.wache.zahl());
        Raid vierter = raid(-1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING},
                new int[] {0, 3}, korn);
        assertEquals(Ueberfallwache.Grund.ZAHL, pr.wache.pruefe(vierter, korn, p),
                "drei eingefrorene belegen die Grenze");
        RaidTriggerEvent abgewiesen = pr.loese(vierter, korn, p);
        assertTrue(abgewiesen.isCancelled());
        assertEquals(1, pr.flaschen.size(), "die Flasche kommt zurueck");
        // Eine Verlaengerung eines der drei zaehlt nicht gegen die Grenze.
        Raid verlaengert = raid(5, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING},
                new int[] {1, 3}, korn);
        assertNull(pr.wache.pruefe(verlaengert, korn, p));
        // Abgebrochen: faellt heraus.
        erster[0] = Raid.RaidStatus.STOPPED;
        pr.wache.beimAbbruch(new RaidStopEvent(r1, korn, RaidStopEvent.Reason.TIMEOUT));
        assertEquals(2, pr.wache.zahl());
        assertNull(pr.wache.pruefe(vierter, korn, p));
        // Der vierte beginnt, dann steht die Zahl wieder auf drei; beendet: faellt heraus.
        assertFalse(pr.loese(vierter, korn, p).isCancelled());
        assertEquals(3, pr.wache.zahl());
        Raid.RaidStatus[] status = {Raid.RaidStatus.LOSS};
        Raid zweiter = r2;
        zweiterStatus[0] = Raid.RaidStatus.LOSS;
        pr.wache.beimEnde(new RaidFinishEvent(zweiter, korn, List.of()));
        assertEquals(2, pr.wache.zahl());
        // Ein Raid ohne Marke, den nur die Welten sehen (vor dem Update), zaehlt dazu.
        pr.laufende = 1;
        assertEquals(3, pr.wache.zahl());
        assertEquals(Ueberfallwache.Grund.ZAHL, pr.wache.pruefe(
                raid(-1, status, new int[] {0, 3}, korn), korn, p));
    }

    @Test
    @DisplayName("G49b-2 Zweitkonten: wer nur Treffer einsteckt, wird wie die Angreifer nach"
            + " seiner Adresse gefragt")
    @SuppressWarnings({"deprecation", "removal"})
    void zweitkontoNurEingesteckt() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        World korn = welt("freimarken:kornmark");
        UUID anna = UUID.randomUUID();
        Player p = spieler(anna, new ArrayList<>(), new int[] {0});
        pr.online.put(anna, p);
        Raid raid = raid(-1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, new int[] {0, 3},
                korn);
        assertFalse(pr.loese(raid, korn, p).isCancelled());
        Ueberfallwache.Lauf l = pr.wache.lauf(raid);
        assertTrue(l.adressen.isEmpty());
        Map<org.bukkit.event.entity.EntityDamageEvent.DamageModifier, Double> mod =
                new java.util.EnumMap<>(
                        org.bukkit.event.entity.EntityDamageEvent.DamageModifier.class);
        mod.put(org.bukkit.event.entity.EntityDamageEvent.DamageModifier.BASE, 4.0);
        Map<org.bukkit.event.entity.EntityDamageEvent.DamageModifier,
                com.google.common.base.Function<? super Double, Double>> fn =
                new java.util.EnumMap<>(
                        org.bukkit.event.entity.EntityDamageEvent.DamageModifier.class);
        fn.put(org.bukkit.event.entity.EntityDamageEvent.DamageModifier.BASE, x -> 0.0);
        org.bukkit.damage.DamageSource quelle = attrappe(org.bukkit.damage.DamageSource.class,
                Map.of("hashCode", 9));
        // Der Spieler ist das OPFER, der Angreifer der Raider: nur Treffer eingesteckt.
        pr.wache.nachSchaden(new org.bukkit.event.entity.EntityDamageByEntityEvent(
                raider(EntityType.PILLAGER, raid), p,
                org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK, quelle,
                mod, fn));
        assertTrue(l.adressen.containsKey(anna), "nach der Adresse gefragt: " + l.adressen);
        assertTrue(l.beitraege.containsKey(anna), "und als Beitrag vermerkt");
    }

    /** Eine Welt, die nur ihren Namen und den Rauch kennt (wie in der Farmschutz-Probe). */
    private static World farmwelt() {
        org.bukkit.NamespacedKey name = org.bukkit.NamespacedKey.fromString(
                "freimarken:kornmark");
        return (World) Proxy.newProxyInstance(UeberfallBahnG49Test.class.getClassLoader(),
                new Class<?>[] {World.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "key", "getKey" -> name;
                    case "spawnParticle" -> null;
                    case "getNearbyPlayers" -> List.of();
                    case "hashCode" -> 3;
                    case "equals" -> eigen == a[0];
                    case "toString" -> "Welt kornmark";
                    default -> throw new UnsupportedOperationException("Welt." + m.getName());
                });
    }

    /** Ein Magier (Evoker) mit Leben, Marken und seinem Toeter. */
    private static LivingEntity magier(World w, Player toeter, double[] leben) {
        UUID kennung = UUID.randomUUID();
        Map<org.bukkit.NamespacedKey, Object> marken = new HashMap<>();
        PersistentDataContainer pdc = (PersistentDataContainer) Proxy.newProxyInstance(
                UeberfallBahnG49Test.class.getClassLoader(),
                new Class<?>[] {PersistentDataContainer.class}, (eigen, m, a) ->
                        switch (m.getName()) {
                            case "has" -> marken.containsKey(a[0]);
                            case "getKeys" -> Set.copyOf(marken.keySet());
                            case "get" -> marken.get(a[0]);
                            case "set" -> {
                                marken.put((org.bukkit.NamespacedKey) a[0], a[2]);
                                yield null;
                            }
                            case "remove" -> {
                                marken.remove(a[0]);
                                yield null;
                            }
                            default -> throw new UnsupportedOperationException(
                                    "Marken." + m.getName());
                        });
        org.bukkit.inventory.EntityEquipment ausr =
                (org.bukkit.inventory.EntityEquipment) Proxy.newProxyInstance(
                        UeberfallBahnG49Test.class.getClassLoader(),
                        new Class<?>[] {org.bukkit.inventory.EntityEquipment.class},
                        (eigen, m, a) -> switch (m.getName()) {
                            case "getDropChance" -> 0.085f;
                            case "getItem" -> null;
                            default -> throw new UnsupportedOperationException(
                                    "Ausruestung." + m.getName());
                        });
        return (LivingEntity) Proxy.newProxyInstance(
                UeberfallBahnG49Test.class.getClassLoader(),
                new Class<?>[] {LivingEntity.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "getType" -> EntityType.EVOKER;
                    case "getKiller" -> toeter;
                    case "getUniqueId" -> kennung;
                    case "getHealth" -> leben[0];
                    case "getPersistentDataContainer" -> pdc;
                    case "getLocation" -> new Location(w, 10.5, 64.0, 10.5);
                    case "getWorld" -> w;
                    case "getScoreboardTags" -> Set.of();
                    case "getEquipment" -> ausr;
                    case "getEntitySpawnReason" ->
                            org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.RAID;
                    case "getOrigin" -> null;
                    case "customName" -> null;
                    case "isLeashed" -> false;
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == a[0];
                    case "toString" -> "Evoker";
                    default -> throw new UnsupportedOperationException("Wesen." + m.getName());
                });
    }

    private static List<String> namen(List<org.bukkit.inventory.ItemStack> drops) {
        return drops.stream().map(s -> s.getType().name().toLowerCase(java.util.Locale.ROOT)
                + " x" + s.getAmount()).toList();
    }

    @Test
    @DisplayName("G49b-3 Totem nur von Hand: der Totem des Magiers faellt nur bei genug"
            + " Spielerschaden (Regel ertrag) - Golem, Lava und ein Kratzer geben keinen")
    void totemNurVonHand() {
        java.util.concurrent.atomic.AtomicLong takt = new java.util.concurrent.atomic.AtomicLong(
                1000L);
        Farmschutz schutz = new Farmschutz();
        schutz.setzeWerte(de.freimarken.kern.Farmschutzwerte.VORGABE);
        schutz.gibTakt(takt::get);
        schutz.gibUhr(() -> 5_000_000L);
        schutz.gibVollesLeben(w -> 24.0);
        World w = farmwelt();
        Player cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(1)).spieler();
        java.util.function.Supplier<List<org.bukkit.inventory.ItemStack>> totem = () ->
                new ArrayList<>(List.of(new Wesenprobe.Probestapel(
                        org.bukkit.Material.TOTEM_OF_UNDYING)));

        // 1) Der Golem (oder Lava) erschlaegt ihn: kein Killer, kein Spielerschaden.
        double[] leben = {24.0};
        LivingEntity ohneSpieler = magier(w, null, leben);
        schutz.zaehle(ohneSpieler, null, org.bukkit.event.entity.EntityDamageEvent.DamageCause
                .ENTITY_ATTACK, 24.0);
        org.bukkit.event.entity.EntityDeathEvent a = new org.bukkit.event.entity.EntityDeathEvent(
                ohneSpieler, null, totem.get(), 0);
        assertEquals(de.freimarken.kern.Farmurteil.Grund.OHNE_SPIELER, schutz.richte(a));
        assertEquals(List.of(), namen(a.getDrops()), "kein Totem aus der Golem-Farm");

        // 2) Ein Kratzer vom Spieler (5 von 24), den Rest macht der Golem: zu wenig Anteil.
        double[] leben2 = {24.0};
        LivingEntity kratzer = magier(w, cara, leben2);
        schutz.zaehle(kratzer, cara, org.bukkit.event.entity.EntityDamageEvent.DamageCause
                .ENTITY_ATTACK, 5.0);
        leben2[0] = 19.0;
        schutz.zaehle(kratzer, null, org.bukkit.event.entity.EntityDamageEvent.DamageCause
                .ENTITY_ATTACK, 19.0);
        org.bukkit.event.entity.EntityDeathEvent b = new org.bukkit.event.entity.EntityDeathEvent(
                kratzer, null, totem.get(), 0);
        assertEquals(de.freimarken.kern.Farmurteil.Grund.ANTEIL, schutz.richte(b));
        assertEquals(List.of(), namen(b.getDrops()), "ein Kratzer gibt keinen Totem");

        // 3) Von Hand erlegt: der Totem faellt.
        double[] leben3 = {24.0};
        LivingEntity hand = magier(w, cara, leben3);
        schutz.zaehle(hand, cara, org.bukkit.event.entity.EntityDamageEvent.DamageCause
                .ENTITY_ATTACK, 24.0);
        org.bukkit.event.entity.EntityDeathEvent c = new org.bukkit.event.entity.EntityDeathEvent(
                hand, null, totem.get(), 0);
        assertEquals(de.freimarken.kern.Farmurteil.Grund.ERLAUBT, schutz.richte(c));
        assertEquals(List.of("totem_of_undying x1"), namen(c.getDrops()));

        // 4) Ohne die Regel ertrag (Welt ohne Farmschutz) bliebe es Vanilla: der Totem faellt
        // - die Probe zeigt, dass SIE (nicht die Ueberfallwache) die Sperre ist.
        schutz.setzeWerte(new de.freimarken.kern.Farmschutzwerte(Set.of(), Map.of(),
                de.freimarken.kern.Farmschutzwerte.HINWEIS_VORGABE,
                de.freimarken.kern.Farmschutzwerte.ERTRAG_VORGABE,
                de.freimarken.kern.Farmschutzwerte.DICHTE_VORGABE,
                de.freimarken.kern.Farmschutzwerte.HERKUNFT_VORGABE, List.of()));
        LivingEntity frei = magier(w, null, new double[] {24.0});
        org.bukkit.event.entity.EntityDeathEvent d = new org.bukkit.event.entity.EntityDeathEvent(
                frei, null, totem.get(), 0);
        assertNull(schutz.richte(d));
        assertEquals(List.of("totem_of_undying x1"), namen(d.getDrops()));
    }

    /** Die Probe fuer Seite und Befehl: zwei Siege der Anna, eine Leiter mit drei Stufen. */
    private static Gegnerwerte mitLeiter(Gegnerwerte w, int... ab) {
        List<Gegnerwerte.Titelstufe> stufen = new ArrayList<>();
        for (int a : ab) {
            stufen.add(new Gegnerwerte.Titelstufe(a, "titel-" + a));
        }
        Gegnerwerte.Titelwerte alt = w.titel();
        Map<String, List<Gegnerwerte.Titelstufe>> arten = new HashMap<>(alt.arten());
        arten.put(w.ueberfall().art(), stufen);
        return new Gegnerwerte(w.an(), w.taktTicks(), w.hoechstensGleichzeitig(),
                w.ankuendigungRadius(), w.leine(), w.rueckzugSekunden(),
                w.gruppenzuschlagProzent(), w.gruppenzuschlagBis(), w.netzHoechstens(),
                w.netzSchaden(), w.netzWelten(), w.vorlaufSekunden(), w.anteil(), w.arten(),
                w.welten(), w.beute(), new Gegnerwerte.Titelwerte(alt.zaehltAls(),
                        alt.welten(), alt.wochenbester(), arten), w.chronik(), w.leineTiefe(),
                w.ueberfall());
    }

    @Test
    @DisplayName("G49b-4 Dorfretter-Stand: Siege und naechste Stufe auf der Seite - nie im"
            + " Hauptfaden gelesen, beim Oeffnen der Startseite vorgeholt")
    void dorfretterStandAufDerSeite() {
        Probe pr = new Probe(mitLeiter(jarWerte(), 1, 3, 10), new SpeicherGegner());
        UUID anna = UUID.randomUUID();
        List<String> zeilen = new ArrayList<>();
        kampf(pr, anna, 90.0, 0.0, zeilen);
        kampf(pr, anna, 90.0, 0.0, zeilen);
        assertEquals(2, pr.ablage.siegeArten(anna, Set.of("ueberfall")));
        // Der Planer sammelt: nebenher laeuft NICHT sofort - der Hauptfaden liest nie selbst.
        List<Runnable> nebenher = new ArrayList<>();
        List<Runnable> danach = new ArrayList<>();
        Ueberfallwache.Planer planer = new Ueberfallwache.Planer() {
            @Override
            public void nebenher(Runnable tat) {
                nebenher.add(tat);
            }

            @Override
            public void danach(Runnable tat) {
                danach.add(tat);
            }
        };
        Ueberfallseite seite = new Ueberfallseite(() -> pr.werte, () -> pr.buch,
                einfacheWelten(1), welt -> false, () -> 1, planer, () -> NUN, () -> ZONE,
                Logger.getLogger("probe"));
        Player p = spieler(anna, new ArrayList<>(), new int[] {0});
        // Die Startseite oeffnet: der Stand wird vorgeholt (nur eingereiht).
        seite.mitKnopf(new Menuetafel(GegnerSatz.MENUE_TITEL, 4, List.of()), p);
        assertEquals(1, nebenher.size());
        assertNull(seite.stand(anna), "noch nicht gelesen");
        // Die Seite vor dem Lesen: "wird gelesen".
        Menuetafel vor = seite.seite(p, Ueberfallseite.START);
        assertEquals(UeberfallSatz.MENUE_STAND_LIEST, standEintrag(vor).erklaerung());
        nebenher.forEach(Runnable::run);
        Ueberfallseite.Stand s = seite.stand(anna);
        assertEquals(2, s.siege());
        assertEquals(3, s.ab());
        assertEquals(1, s.noch());
        Menuetafel nach = seite.seite(p, Ueberfallseite.START);
        assertEquals(UeberfallSatz.MENUE_STAND_NAECHSTE, standEintrag(nach).erklaerung());
        // Frisch: kein neues Lesen eingereiht (nur das schon laufende vom ersten Rendern).
        int vorherNebenher = nebenher.size();
        seite.seite(p, Ueberfallseite.START);
        assertEquals(vorherNebenher, nebenher.size(), "ein frischer Stand wird nicht neu gelesen");
        // Hoechste Stufe: Leiter nur bis 1 und 2.
        assertEquals(0, Ueberfallseite.naechsteStufe(mitLeiter(jarWerte(), 1, 2), 2));
        assertEquals(10, Ueberfallseite.naechsteStufe(pr.werte, 5));
    }

    private static Menuetafel.Eintrag standEintrag(Menuetafel t) {
        return t.eintraege().stream().filter(e -> e.fach() == Ueberfallseite.STAND)
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("G49b-5 /ueberfall: durch den echten Befehlsbaum - Kopf, Welten, Regeln und"
            + " der eigene Dorfretter-Stand im Chat; ohne Recht kein Befehl")
    void befehlImChat() throws Exception {
        Probe pr = new Probe(mitLeiter(jarWerte(), 1, 3), new SpeicherGegner());
        UUID anna = Spielerprobe.kennungAus(7);
        List<String> zeilen = new ArrayList<>();
        kampf(pr, anna, 90.0, 0.0, zeilen);
        Ueberfallseite seite = new Ueberfallseite(() -> pr.werte, () -> pr.buch,
                einfacheWelten(2), welt -> welt.equals("vogtei"), () -> 2,
                Ueberfallwache.Planer.SOFORT, () -> NUN, () -> ZONE, Logger.getLogger("probe"));
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Befehlsprobe baum = new Befehlsprobe(List.of(
                new UeberfallBefehle(() -> seite, sprache).ueberfall()));
        List<net.kyori.adventure.text.Component> las = new ArrayList<>();
        Spielerprobe mit = new Spielerprobe("Anna", anna, UeberfallBefehle.RECHT)
                .schreibtNach(las);
        assertEquals(1, baum.tippe("ueberfall", mit));
        List<String> text = las.stream().map(c -> PlainTextComponentSerializer.plainText()
                .serialize(c)).toList();
        assertTrue(text.get(0).contains("Ueberfaelle"), "" + text);
        assertTrue(text.stream().anyMatch(z -> z.contains("Kornmark")
                && z.contains("persoenliche Beute")), "" + text);
        assertTrue(text.stream().anyMatch(z -> z.contains("vogtei")
                && z.contains("laeuft gerade")), "" + text);
        assertTrue(text.stream().anyMatch(z -> z.contains("hoechstens 3 zugleich (jetzt 2)")),
                "" + text);
        assertTrue(text.get(text.size() - 1).contains("1 abgewehrt")
                && text.get(text.size() - 1).contains("bei 3 (noch 2)"), "" + text);
        // Ohne das Recht gibt es den Befehl nicht.
        Spielerprobe ohne = new Spielerprobe("Bert", Spielerprobe.kennungAus(8));
        org.junit.jupiter.api.Assertions.assertThrows(
                com.mojang.brigadier.exceptions.CommandSyntaxException.class,
                () -> baum.tippe("ueberfall", ohne));
        // Ohne Seite (Wache nicht angemeldet): ein Satz, keine Ausnahme.
        List<net.kyori.adventure.text.Component> las2 = new ArrayList<>();
        new Befehlsprobe(List.of(new UeberfallBefehle(() -> null, sprache).ueberfall()))
                .tippe("ueberfall", new Spielerprobe("Anna", anna, UeberfallBefehle.RECHT)
                        .schreibtNach(las2));
        assertEquals(1, las2.size());
    }

    // ------------------------------------------------------------------ [R50 A50]

    /** Drei laufende Ueberfaelle in der Kornmark (durch den echten Zuhoerer). */
    private static List<Raid> drei(Probe pr, Player p) {
        World korn = welt("freimarken:kornmark");
        List<Raid> alle = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Raid r = raid(-1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING},
                    new int[] {0, 3}, korn);
            assertFalse(pr.loese(r, korn, p).isCancelled());
            alle.add(r);
        }
        return alle;
    }

    private static Gegnerwerte mitHoechstens(Gegnerwerte w, int minuten) {
        Gegnerwerte.Ueberfallwerte u = w.ueberfall();
        return mitUeberfall(w, new Gegnerwerte.Ueberfallwerte(u.an(), u.welten(),
                u.pruefRadius(), u.hoechstensGleichzeitig(), u.spielerSchadenMindestProzent(),
                u.abklingzeitMinuten(), u.kampfHoechstensMinuten(), u.art(), u.anzeige(),
                u.beute(), u.hauptmann(), u.bannerherr(), u.flascheZurueck(), minuten));
    }

    @Test
    @DisplayName("A50-1 Die Grenze zaehlt aus den Raids: nach einem Neustart (leere Liste der"
            + " Wache) stehen die drei Ueberfaelle weiter in der Zahl")
    void grenzeUeberlebtNeustart() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        Player p = spieler(UUID.randomUUID(), new ArrayList<>(), new int[] {0});
        pr.online.put(p.getUniqueId(), p);
        List<Raid> raids = drei(pr, p);
        assertEquals(3, pr.wache.zahl());
        // Neustart: eine neue Wache mit leerer Liste, die Raids (samt PDC) bleiben.
        pr.wache = pr.baue();
        assertEquals(0, pr.wache.gewertet(), "die Liste ist leer");
        assertEquals(3, pr.wache.zahl(), "die Raids tragen Marke und Beginn");
        World korn = welt("freimarken:kornmark");
        Raid vierter = raid(-1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING},
                new int[] {0, 3}, korn);
        assertEquals(Ueberfallwache.Grund.ZAHL, pr.wache.pruefe(vierter, korn, p));
        assertNotNull(Ueberfallwache.marke(raids.get(0)));
        assertTrue(Ueberfallwache.start(raids.get(0)) > 0L, "der Beginn steht im Raid");
    }

    @Test
    @DisplayName("A50-2 Verwaiste Eintraege: ein Lauf ohne laufenden Raid (ohne Ereignis"
            + " beendet, Welt entladen) faellt heraus und sein Kampf wird geschlossen")
    void verwaisterLaufFaelltHeraus() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        Player p = spieler(UUID.randomUUID(), new ArrayList<>(), new int[] {0});
        pr.online.put(p.getUniqueId(), p);
        List<Raid> raids = drei(pr, p);
        assertEquals(3, pr.wache.gewertet());
        assertEquals(3, pr.ablage.offene().size());
        pr.raids.remove(raids.get(0));
        assertEquals(2, pr.wache.zahl(), "ohne Raid kein Platz");
        assertEquals(2, pr.wache.gewertet(), "der Eintrag ist abgeglichen");
        assertEquals(2, pr.ablage.offene().size(), "sein Kampf ist als Rueckzug geschlossen");
        // Ein beendeter Raid (Status VICTORY ohne Ereignis) zaehlt ebenso nicht mehr.
        Raid.RaidStatus[] st = {Raid.RaidStatus.VICTORY};
        pr.raids.remove(raids.get(1));
        pr.raids.add(raid(raids.get(1).getId(), st, new int[] {3, 3},
                welt("freimarken:kornmark")));
        assertEquals(1, pr.wache.zahl());
    }

    @Test
    @DisplayName("A50-3 Eingefroren: ein Raid mit Marke zaehlt auch ohne geladene Mitte; ein"
            + " Raid ohne Marke nur mit geladener Mitte")
    void eingefrorenZaehlt() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        Player p = spieler(UUID.randomUUID(), new ArrayList<>(), new int[] {0});
        pr.online.put(p.getUniqueId(), p);
        drei(pr, p);
        pr.geladen = false;
        assertEquals(3, pr.wache.zahl(), "gewertet und eingefroren zaehlt");
        pr.raids.add(raid(9, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, new int[] {1, 3},
                welt("freimarken:kornmark")));
        assertEquals(3, pr.wache.zahl(), "ohne Marke und eingefroren: nicht");
        pr.geladen = true;
        assertEquals(4, pr.wache.zahl(), "ohne Marke und geladen: ja");
    }

    @Test
    @DisplayName("A50-4 Hoechstdauer: wer laenger als hoechstens-minuten besteht, zaehlt nicht"
            + " mehr (auch eingefroren, auch nach einem Neustart); 0 = ohne Hoechstdauer")
    void hoechstdauerZaehltNichtMehr() {
        Probe pr = new Probe(jarWerte(), new SpeicherGegner());
        assertEquals(60, pr.werte.ueberfall().hoechstensMinuten(), "Vorgabe der gegner.yml");
        Player p = spieler(UUID.randomUUID(), new ArrayList<>(), new int[] {0});
        pr.online.put(p.getUniqueId(), p);
        drei(pr, p);
        pr.geladen = false;
        pr.uhr = NUN.plusSeconds(60 * 60);
        assertEquals(3, pr.wache.zahl(), "genau 60 Minuten: noch drin");
        pr.uhr = NUN.plusSeconds(60 * 60 + 1);
        assertEquals(0, pr.wache.zahl(), "eine Sekunde ueber 60 Minuten: raus");
        pr.wache = pr.baue();
        assertEquals(0, pr.wache.zahl(), "auch nach einem Neustart (Beginn im Raid)");
        World korn = welt("freimarken:kornmark");
        Raid neu = raid(-1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, new int[] {0, 3},
                korn);
        assertNull(pr.wache.pruefe(neu, korn, p), "die Plaetze sind wieder frei");
        // Ohne Hoechstdauer (0) zaehlt es immer.
        Probe ohne = new Probe(mitHoechstens(jarWerte(), 0), new SpeicherGegner());
        ohne.online.put(p.getUniqueId(), p);
        drei(ohne, p);
        ohne.uhr = NUN.plusSeconds(100L * 24 * 3600);
        assertEquals(3, ohne.wache.zahl());
    }

    @Test
    @DisplayName("A50-5 Hoechstdauer: ein Sieg nach laenger als hoechstens-minuten VERFAELLT -"
            + " keine Beute, kein Titel; kurz davor zaehlt er")
    void siegNachHoechstdauerVerfaellt() {
        for (int min : new int[] {59, 61}) {
            Probe pr = new Probe(jarWerte(), new SpeicherGegner());
            UUID anna = UUID.randomUUID();
            List<String> zeilen = new ArrayList<>();
            World korn = welt("freimarken:kornmark");
            Raid.RaidStatus[] status = {Raid.RaidStatus.ONGOING};
            Raid raid = raid(-1, status, new int[] {0, 3}, korn);
            Player p = spieler(anna, zeilen, new int[] {0});
            pr.online.put(anna, p);
            assertFalse(pr.loese(raid, korn, p).isCancelled());
            Ueberfallwache.Lauf l = pr.wache.lauf(raid);
            Ueberfallwache.zaehle(l, UUID.randomUUID(), 90.0, "entity_attack", anna, 1_000L,
                    pr.werte.anteil());
            pr.uhr = NUN.plusSeconds(min * 60L);
            status[0] = Raid.RaidStatus.VICTORY;
            pr.wache.beimEnde(new RaidFinishEvent(raid, korn, List.of(p)));
            Gegnerablage.Stand stand = pr.ablage.kampf(Ueberfallwache.marke(raid)).stand();
            if (min < 60) {
                assertEquals(Gegnerablage.Stand.SIEG, stand);
                assertEquals(List.of("titel-dorfretter"), pr.verliehen);
            } else {
                assertEquals(Gegnerablage.Stand.VERFALLEN, stand);
                assertTrue(pr.beute.isEmpty(), "keine Beute");
                assertTrue(pr.verliehen.isEmpty(), "kein Titel");
                assertTrue(zeilen.stream().anyMatch(z -> z.contains("laenger als 60 Minuten")),
                        "" + zeilen);
            }
        }
    }

    @Test
    @DisplayName("A50-6 raidstaende (die Stelle, die das Plugin aus World.getRaids() fuellt):"
            + " nur ONGOING, Marke und Beginn aus dem PDC, ein fehlender Beginn wird gestempelt")
    void raidstaendeLiestDieRaids() {
        World korn = welt("freimarken:kornmark");
        Raid lauft = raid(1, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, new int[] {1, 3},
                korn);
        Raid vorbei = raid(2, new Raid.RaidStatus[] {Raid.RaidStatus.VICTORY}, new int[] {3, 3},
                korn);
        Raid gestoppt = raid(3, new Raid.RaidStatus[] {Raid.RaidStatus.STOPPED},
                new int[] {1, 3}, korn);
        Raid alt = raid(4, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, new int[] {1, 3},
                korn);
        UUID kampf = UUID.randomUUID();
        alt.getPersistentDataContainer().set(Ueberfallwache.MARKE,
                org.bukkit.persistence.PersistentDataType.STRING, kampf.toString());
        Raid neu = raid(5, new Raid.RaidStatus[] {Raid.RaidStatus.ONGOING}, new int[] {1, 3},
                korn);
        neu.getPersistentDataContainer().set(Ueberfallwache.MARKE,
                org.bukkit.persistence.PersistentDataType.STRING, kampf.toString());
        neu.getPersistentDataContainer().set(Ueberfallwache.START,
                org.bukkit.persistence.PersistentDataType.LONG, 777L);
        List<Ueberfallwache.Raidstand> aus = Ueberfallwache.raidstaende(
                List.of(lauft, vorbei, gestoppt, alt, neu), m -> false, 5_000L);
        assertEquals(List.of(new Ueberfallwache.Raidstand(null, 0L, false),
                new Ueberfallwache.Raidstand(kampf, 5_000L, false),
                new Ueberfallwache.Raidstand(kampf, 777L, false)), aus);
        assertEquals(5_000L, Ueberfallwache.start(alt), "gestempelt, damit er verfaellt");
        assertEquals(0L, Ueberfallwache.start(lauft), "ohne Marke kein Stempel");
    }

    @Test
    @DisplayName("A50-7 Das Plugin fuellt Welten.raids() ueber raidstaende aus World.getRaids()"
            + " - die alte Liste-Zaehlung ist weg")
    void pluginRuftRaidstaende() {
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("Ueberfallwache.raidstaende(w.getRaids()"),
                "Welten.raids liest die Raids der Welt");
        assertFalse(plugin.contains("laufende(java.util.Set"), "keine Zaehlung nach Liste mehr");
        String wache = Quellen.text(Quellen.ordner().resolve("Ueberfallwache.java"));
        assertTrue(wache.contains("welten.raids()"), "zahl() fragt die Raids");
        assertFalse(wache.contains("laeufe.size() + "), "nie wieder die Liste plus Rest");
    }

    @Test
    @DisplayName("A50-8 gegner.yml: hoechstens-minuten (Vorgabe 60, 0 = ohne), Unsinn klagt")
    void leserHoechstensMinuten() {
        YamlConfiguration y = lade("gegner.yml");
        Gegnerleser.Ergebnis vorgabe = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), y);
        assertEquals(60, vorgabe.werte().ueberfall().hoechstensMinuten());
        for (Object schlecht : new Object[] {-5, 10_081, "viel", 1.5}) {
            YamlConfiguration k = lade("gegner.yml");
            k.set("ueberfall.hoechstens-minuten", schlecht);
            Gegnerleser.Ergebnis e = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), k);
            assertTrue(e.klagen().stream().anyMatch(z -> z.contains("hoechstens-minuten")),
                    schlecht + ": " + e.klagen());
            assertEquals(60, e.werte().ueberfall().hoechstensMinuten(), "Vorgabe bei Unsinn");
        }
        for (int gut : new int[] {0, 90, 10_080}) {
            YamlConfiguration k = lade("gegner.yml");
            k.set("ueberfall.hoechstens-minuten", gut);
            Gegnerleser.Ergebnis e = Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), k);
            assertTrue(e.klagen().stream().noneMatch(z -> z.contains("hoechstens-minuten")),
                    "" + e.klagen());
            assertEquals(gut, e.werte().ueberfall().hoechstensMinuten());
        }
    }

    @Test
    @DisplayName("A50-9 /ueberfall ohne Ueberfallwache: eigener Satz, nicht \"Pruefung gestoert\"")
    void befehlOhneWache() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        List<String> zeilen = new ArrayList<>();
        Player p = spieler(UUID.randomUUID(), zeilen, new int[] {0});
        new UeberfallBefehle(() -> null, sprache).zeige(p);
        assertEquals(1, zeilen.size(), "" + zeilen);
        assertTrue(zeilen.get(0).contains("auf diesem Server aus"), zeilen.get(0));
        assertFalse(zeilen.get(0).contains("gestoert"), zeilen.get(0));
    }

    @Test
    @DisplayName("A50-10 Leere Titelleiter: eigener Fall auf Seite und im Chat - nicht"
            + " \"hoechste Titelstufe\" bei 0 Siegen")
    void leereLeiterIstKeineHoechsteStufe() {
        Probe pr = new Probe(mitLeiter(jarWerte()), new SpeicherGegner());
        assertEquals(Ueberfallseite.OHNE_LEITER, Ueberfallseite.naechsteStufe(pr.werte, 0));
        assertEquals(0, Ueberfallseite.naechsteStufe(mitLeiter(jarWerte(), 1, 2), 5),
                "echte hoechste Stufe bleibt hoechste Stufe");
        Ueberfallseite seite = new Ueberfallseite(() -> pr.werte, () -> pr.buch,
                einfacheWelten(0), welt -> false, () -> 0, Ueberfallwache.Planer.SOFORT,
                () -> NUN, () -> ZONE, Logger.getLogger("probe"));
        UUID anna = UUID.randomUUID();
        Player p = spieler(anna, new ArrayList<>(), new int[] {0});
        seite.auffrischen(anna, null);
        assertEquals(UeberfallSatz.MENUE_STAND_OHNE,
                standEintrag(seite.seite(p, Ueberfallseite.START)).erklaerung());
        List<Satz> gesendet = new ArrayList<>();
        seite.imChat(anna, (satz, e) -> gesendet.add(satz));
        assertTrue(gesendet.contains(UeberfallSatz.CHAT_STAND_OHNE), "" + gesendet);
        assertFalse(gesendet.contains(UeberfallSatz.CHAT_STAND_HOECHSTE), "" + gesendet);
        // Mit Leiter bleibt es beim alten Bild.
        Probe mit = new Probe(mitLeiter(jarWerte(), 1, 3), new SpeicherGegner());
        Ueberfallseite s2 = new Ueberfallseite(() -> mit.werte, () -> mit.buch,
                einfacheWelten(0), welt -> false, () -> 0, Ueberfallwache.Planer.SOFORT,
                () -> NUN, () -> ZONE, Logger.getLogger("probe"));
        List<Satz> g2 = new ArrayList<>();
        s2.imChat(anna, (satz, e) -> g2.add(satz));
        assertTrue(g2.contains(UeberfallSatz.CHAT_STAND_NAECHSTE), "" + g2);
    }
}
