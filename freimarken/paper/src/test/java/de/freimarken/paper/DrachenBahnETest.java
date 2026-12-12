package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Drachenbuch;
import de.freimarken.kern.Drachenwerte;
import de.freimarken.kern.Flugbahn;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Reisekostenwerte;
import de.freimarken.kern.SpeicherDrachen;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Drachenfluege an der Paper-Seite [11.12.2026, E40]: Leser, Menue, Riegel. */
class DrachenBahnETest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000004021");
    private static final Instant T0 = Instant.parse("2026-12-11T12:00:00Z");
    private static final List<Drachenwerte.Punkt> BAHN = List.of(
            new Drachenwerte.Punkt(0, 0, 0), new Drachenwerte.Punkt(50, 20, 0),
            new Drachenwerte.Punkt(100, 0, 0));
    private static final Figurenliste.Figur WART = new Figurenliste.Figur("drachenwart",
            "altfurt", 0, -60, 0, 0f, "shepherd", "plains", "Drachenwart Ulf", "drachenflug",
            List.of());

    private static Drachenwerte.Route route(String id, String figur, String welt, long preis) {
        return new Drachenwerte.Route(id, "Ziel " + id, figur, welt, preis, 25, "", BAHN,
                BAHN.get(2), 0f, "map");
    }

    /** Eigene Zahlen, nicht die Vorgabe. */
    private static Drachenwerte werte(long gold, int gleichzeitig, long kampf,
                                      Drachenwerte.Route... routen) {
        Map<String, Drachenwerte.Route> m = new java.util.HashMap<>();
        for (Drachenwerte.Route r : routen) {
            m.put(r.id(), r);
        }
        return new Drachenwerte(true, gold, 333L, 20, 40, kampf, gleichzeitig, 5, 6,
                "dragon_head", 3.0, 12.0, m);
    }

    private final SpeicherKasse goldInnen = new SpeicherKasse(0L);
    private final Goldkasse gold = new Goldkasse(goldInnen);
    private final AtomicReference<Drachenwerte> stand = new AtomicReference<>(werte(7L, 2, 15L,
            route("hafen", "drachenwart", "altfurt", 444L),
            route("fremd", "anderer-wart", "altfurt", 444L),
            route("anderswo", "drachenwart", "kornmark", 444L)));
    private final Drachenbuch buch = new Drachenbuch(new SpeicherDrachen(), gold,
            new Speicherzug(), stand::get, () -> T0);
    private final Drachenmenue menue = new Drachenmenue(buch, b -> b + " Mark",
            b -> b + " Goldmark");
    private final List<Satz> gesagt = new ArrayList<>();
    private final List<String> geflogen = new ArrayList<>();

    private Menuetafel seite(String s, boolean nah) {
        return menue.seite(ANNA, WART, s, () -> nah, (satz, e) -> gesagt.add(satz),
                r -> geflogen.add(r.id()));
    }

    @Test
    @DisplayName("40e-p1 Menue ohne Freischaltung: nur der Knopf zur Freischaltung")
    void ohneFreischaltung() {
        Menuetafel t = seite("start", true);
        assertEquals(1, t.eintraege().size());
        assertEquals(DrachenSatz.MENUE_FREI_NAME, t.eintraege().get(0).name());
        assertEquals(DrachenSatz.MENUE_FREI_NAME,
                seite("drj:hafen:444", true).eintraege().get(0).name());
        assertEquals(List.of(DrachenSatz.GESPERRT), gesagt);
        assertTrue(geflogen.isEmpty());
    }

    @Test
    @DisplayName("40e-p2 Freischalten am Drachenwart: fern sagt ab, nah bucht Goldmark einmal")
    void freischalten() {
        gold.gutschreiben(ANNA, 10L, Buchungsgrund.GOLDKAUF);
        assertNull(seite("dfj:7", false));
        assertEquals(List.of(DrachenSatz.FERN), gesagt);
        assertEquals(10L, gold.guthaben(ANNA));
        Menuetafel danach = seite("dfj:7", true);
        assertEquals(3L, gold.guthaben(ANNA));
        assertEquals(DrachenSatz.FREIGESCHALTET, gesagt.get(1));
        assertEquals(DrachenSatz.MENUE_ROUTE_NAME, danach.eintraege().get(0).name());
    }

    @Test
    @DisplayName("40e-p3 Menue: nur Routen DIESER Flugstelle in IHRER Welt")
    void nurEigeneRouten() {
        stand.set(werte(0L, 2, 15L, route("hafen", "drachenwart", "altfurt", 444L),
                route("fremd", "anderer-wart", "altfurt", 444L),
                route("anderswo", "drachenwart", "kornmark", 444L)));
        Menuetafel t = seite("start", true);
        assertEquals(1, t.eintraege().size());
        assertEquals(1, seite("drj:fremd:444", true).eintraege().size());
        assertEquals(1, seite("drj:anderswo:444", true).eintraege().size());
        assertTrue(geflogen.isEmpty());
    }

    @Test
    @DisplayName("40e-p4 Flug: geaenderter Preis heisst neues Angebot, der richtige fliegt")
    void flugJa() {
        stand.set(werte(0L, 2, 15L, route("hafen", "drachenwart", "altfurt", 444L)));
        Menuetafel neu = seite("drj:hafen:400", true);
        assertEquals(DrachenSatz.MENUE_FLUG_JA_NAME, neu.eintraege().get(0).name());
        assertEquals(List.of(DrachenSatz.NEUES_ANGEBOT), gesagt);
        assertTrue(geflogen.isEmpty());
        assertNull(seite("drj:hafen:444", false));
        assertTrue(geflogen.isEmpty());
        assertNull(seite("drj:hafen:444", true));
        assertEquals(List.of("hafen"), geflogen);
    }

    @Test
    @DisplayName("40e-p5 Riegel vor der Reise: Rennen, Kampf - in dieser Reihenfolge")
    void riegel() {
        AtomicReference<Optional<Duration>> kampf = new AtomicReference<>(Optional.empty());
        AtomicReference<Boolean> rennen = new AtomicReference<>(false);
        Drachenflug flug = new Drachenflug(null, stand::get, Sprachprobe.spracheAusDemJar(),
                (wer, s) -> kampf.get(), wer -> rennen.get(), name -> null, () -> null,
                () -> 0L, null);
        assertEquals(Optional.empty(), flug.riegel(ANNA));
        kampf.set(Optional.of(Duration.ofMillis(1500)));
        assertEquals(new Drachenflug.Absage(DrachenSatz.KAMPF, Einsatz.von("sekunden", 2L)),
                flug.riegel(ANNA).orElseThrow());
        rennen.set(true);
        assertEquals(DrachenSatz.RENNEN, flug.riegel(ANNA).orElseThrow().satz());
    }

    @Test
    @DisplayName("40e-p6 Landemerker: Text hin und zurueck; Unsinn und fremde Welt sind leer")
    void merker() {
        String t = Drachenflug.merkertext("altfurt", 1.5, -60.0, 2.5, 90f);
        assertEquals("altfurt;1.5;-60.0;2.5;90.0", t);
        assertTrue(Drachenflug.landeplatz(t, name -> null).isEmpty());
        assertTrue(Drachenflug.landeplatz("kaputt", name -> null).isEmpty());
        assertTrue(Drachenflug.landeplatz(null, name -> null).isEmpty());
    }

    @Test
    @DisplayName("40e-p7 Chunks der Bahn: jeder einmal, Start und Ziel dabei")
    void chunks() {
        List<long[]> c = Drachenflug.chunksDer(new Flugbahn(BAHN));
        assertEquals(7, c.size());
        assertEquals(0L, c.get(0)[0]);
        assertEquals(6L, c.get(c.size() - 1)[0]);
    }

    @Test
    @DisplayName("40e-p8 Leser: Routen von der Bauseite, Sekunden geklemmt, kaputte fallen weg")
    void leser() {
        YamlConfiguration d = new YamlConfiguration();
        d.set("drachenfluege.an", true);
        d.set("drachenfluege.preis-vorgabe", 500);
        d.set("drachenfluege.routen.hafen.name", "Hafen");
        d.set("drachenfluege.routen.hafen.figur", "drachenwart");
        d.set("drachenfluege.routen.hafen.welt", "altfurt");
        d.set("drachenfluege.routen.hafen.punkte", List.of(List.of(0, 0, 0),
                List.of(10, 5, 0)));
        d.set("drachenfluege.routen.hafen.landung", List.of(10, -60, 0, 90));
        d.set("drachenfluege.routen.kaputt.name", "Kaputt");
        d.set("drachenfluege.routen.kaputt.figur", "drachenwart");
        d.set("drachenfluege.routen.kaputt.welt", "altfurt");
        d.set("drachenfluege.routen.kaputt.punkte", List.of(List.of(0, 0, 0)));
        Drachenliste.Ergebnis e = Drachenliste.ausKonfiguration(d, Reisekostenwerte.VORGABE,
                "altfurt");
        assertEquals(List.of("hafen"), List.copyOf(e.werte().routen().keySet()));
        Drachenwerte.Route r = e.werte().routen().get("hafen");
        assertEquals(500L, r.preis());
        assertEquals(20, r.sekunden());
        assertEquals(new Drachenwerte.Punkt(10, -60, 0), r.landung());
        assertEquals(1, e.klagen().size());
        assertTrue(e.klagen().get(0).startsWith("drachenfluege.routen.kaputt"));
    }

    @Test
    @DisplayName("40e-p9 Preisregel: nicht teurer als der Warp zum Ziel klagt, teurer nicht")
    void preisregel() {
        Drachenwerte.Route billig = new Drachenwerte.Route("tor", "Tor", "w", "altfurt",
                Reisekostenwerte.VORGABE_WARP, 25, "kornmark", BAHN, BAHN.get(2), 0f, "map");
        Drachenwerte.Route teuer = new Drachenwerte.Route("hafen", "Hafen", "w", "altfurt",
                Reisekostenwerte.VORGABE_WARP + 1, 25, "", BAHN, BAHN.get(2), 0f, "map");
        List<String> k = Drachenliste.preisregel(werte(0L, 0, 0L, billig, teuer),
                Reisekostenwerte.VORGABE, "altfurt");
        assertEquals(1, k.size());
        assertTrue(k.get(0).startsWith("drachenfluege.routen.tor:"));
        assertFalse(Drachenliste.preisregel(werte(0L, 0, 0L, teuer),
                Reisekostenwerte.VORGABE, "altfurt").iterator().hasNext());
    }

    @Test
    @DisplayName("40e-p10 Die Vorgabe des Flugpreises liegt ueber dem Warp")
    void vorgabeTeurer() {
        assertTrue(Drachenwerte.VORGABE.preisVorgabe() > Reisekostenwerte.VORGABE_WARP);
    }

    // --- Behebung nach der Pruefung [E40] ----------------------------------------------

    @SuppressWarnings("unchecked")
    private static <T> T attrappe(Class<T> art, java.lang.reflect.InvocationHandler wer) {
        return (T) java.lang.reflect.Proxy.newProxyInstance(
                DrachenBahnETest.class.getClassLoader(), new Class<?>[] {art}, wer);
    }

    private static Object leer(java.lang.reflect.Method m) {
        Class<?> r = m.getReturnType();
        if (r == boolean.class) {
            return false;
        }
        if (r == int.class) {
            return 0;
        }
        if (r == long.class) {
            return 0L;
        }
        if (r == float.class) {
            return 0f;
        }
        if (r == double.class) {
            return 0.0;
        }
        return null;
    }

    /** Eine Welt, deren getName() den Ordnerpfad traegt - wie die Welten des Plugins. */
    private static World weltMitOrdnerpfad() {
        return attrappe(World.class, (eigen, m, a) -> switch (m.getName()) {
            case "getName" -> "freimarken/altfurt";
            case "hashCode" -> 7;
            case "equals" -> eigen == a[0];
            default -> leer(m);
        });
    }

    @Test
    @DisplayName("40e-p11 Landemerker traegt den KURZEN Weltnamen der Route, nicht getName()")
    void merkerMitKurzemNamen() {
        World welt = weltMitOrdnerpfad();
        Location landung = new Location(welt, 10.5, -60.0, 0.5, 90f, 0f);
        String text = Drachenflug.merkertextFuer(route("hafen", "drachenwart", "altfurt", 500L),
                landung);
        // weltVon wie eigeneWelt: findet nur den kurzen Namen aus der config.yml.
        Optional<Location> ort = Drachenflug.landeplatz(text,
                name -> "altfurt".equals(name) ? welt : null);
        assertTrue(ort.isPresent(), text);
        assertEquals(10.5, ort.get().getX());
        assertEquals(-60.0, ort.get().getY());
        assertEquals(90f, ort.get().getYaw());
        // Ein Schluessel mit falschen Zeichen wirft im Weltsucher - das ist leer, kein Wurf.
        assertTrue(Drachenflug.landeplatz("Frei Marken/X;1;2;3;4", name -> {
            throw new IllegalArgumentException("Ungueltiger Schluessel " + name);
        }).isEmpty());
    }

    @Test
    @DisplayName("40e-p12 Beitritt mit unlesbarem Merker: Landeschutz, Protokollzeile, Merker weg")
    void beitrittOhneWelt() {
        org.bukkit.plugin.Plugin plugin = attrappe(org.bukkit.plugin.Plugin.class,
                (eigen, m, a) -> switch (m.getName()) {
                    case "getName" -> "Freimarken";
                    case "namespace" -> "freimarken";
                    default -> leer(m);
                });
        List<String> protokoll = new ArrayList<>();
        java.util.logging.Logger log = java.util.logging.Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        log.addHandler(new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord r) {
                protokoll.add(r.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Drachenflug flug = new Drachenflug(plugin, () -> werte(0L, 0, 0L),
                Sprachprobe.spracheAusDemJar(), (wer, s) -> Optional.empty(), wer -> false,
                name -> null, () -> null, () -> 1_000L, log);
        List<String> mitschrift = new ArrayList<>();
        PersistentDataContainer pdc = attrappe(PersistentDataContainer.class,
                (eigen, m, a) -> {
                    mitschrift.add(m.getName());
                    return "get".equals(m.getName()) ? "freimarken/altfurt;1.5;-60.0;2.5;90.0"
                            : leer(m);
                });
        Player anna = attrappe(Player.class, (eigen, m, a) -> {
            mitschrift.add(m.getName());
            return switch (m.getName()) {
                case "getUniqueId" -> ANNA;
                case "getName" -> "Anna";
                case "getPersistentDataContainer" -> pdc;
                case "hashCode" -> 11;
                case "equals" -> eigen == a[0];
                default -> leer(m);
            };
        });
        assertFalse(flug.geschuetzt(ANNA));
        flug.beimBeitritt(new PlayerJoinEvent(anna, (Component) null));
        assertTrue(flug.geschuetzt(ANNA), "der Sturz aus Flughoehe muss abgefangen sein");
        assertTrue(mitschrift.contains("setFallDistance"));
        assertTrue(mitschrift.contains("remove"));
        assertFalse(mitschrift.contains("teleport"));
        assertEquals(1, protokoll.size());
        assertTrue(protokoll.get(0).contains("Anna"), protokoll.get(0));
    }

    @Test
    @DisplayName("40e-p13 Im Flug wehrlos: Schlag, Geschoss und eigener Sprung sind gesperrt")
    void imFlugWehrlos() throws Exception {
        Player anna = attrappe(Player.class, (eigen, m, a) -> "getUniqueId".equals(m.getName())
                ? ANNA : leer(m));
        Projectile pfeil = attrappe(Projectile.class, (eigen, m, a) ->
                "getShooter".equals(m.getName()) ? anna : leer(m));
        Projectile wild = attrappe(Projectile.class, (eigen, m, a) -> leer(m));
        Entity schaf = attrappe(Entity.class, (eigen, m, a) -> leer(m));
        assertEquals(ANNA, Drachenflug.werGreiftAn(anna));
        assertEquals(ANNA, Drachenflug.werGreiftAn(pfeil));
        assertNull(Drachenflug.werGreiftAn(wild));
        assertNull(Drachenflug.werGreiftAn(schaf));
        assertTrue(Drachenflug.sperrtImFlug(PlayerTeleportEvent.TeleportCause.ENDER_PEARL));
        assertFalse(Drachenflug.sperrtImFlug(PlayerTeleportEvent.TeleportCause.PLUGIN));
        assertFalse(Drachenflug.sperrtImFlug(PlayerTeleportEvent.TeleportCause.COMMAND));
        assertFalse(Drachenflug.sperrtImFlug(null));
        // Verdrahtet: je ein Zuhoerer, der frueh abbricht (Schaden auf LOW, nach dem
        // Feuerwerk - GrenzeTest 31eu; Abschuss und Sprung auf LOWEST).
        Map<Class<?>, EventPriority> stufe = Map.of(EntityDamageByEntityEvent.class,
                EventPriority.LOW, ProjectileLaunchEvent.class, EventPriority.LOWEST,
                PlayerTeleportEvent.class, EventPriority.LOWEST);
        for (Map.Entry<Class<?>, EventPriority> e : stufe.entrySet()) {
            long treffer = java.util.Arrays.stream(Drachenflug.class.getMethods())
                    .filter(m -> m.getParameterCount() == 1
                            && m.getParameterTypes()[0] == e.getKey())
                    .map(m -> m.getAnnotation(EventHandler.class))
                    .filter(h -> h != null && h.priority() == e.getValue())
                    .count();
            assertEquals(1L, treffer, e.getKey().getSimpleName());
        }
    }

    @Test
    @DisplayName("40e-p14 Tempo aus der config.yml; sekunden ohne Zahl klagt und rechnet")
    void tempoUndSekunden() {
        YamlConfiguration d = new YamlConfiguration();
        d.set("drachenfluege.sekunden-mindestens", 5);
        d.set("drachenfluege.sekunden-hoechstens", 120);
        d.set("drachenfluege.bloecke-je-sekunde", 4.0);
        for (String id : List.of("hafen", "tor")) {
            d.set("drachenfluege.routen." + id + ".name", id);
            d.set("drachenfluege.routen." + id + ".figur", "drachenwart");
            d.set("drachenfluege.routen." + id + ".welt", "altfurt");
            d.set("drachenfluege.routen." + id + ".punkte", List.of(List.of(0, 0, 0),
                    List.of(100, 0, 0)));
            d.set("drachenfluege.routen." + id + ".landung", List.of(100, -60, 0, 90));
        }
        d.set("drachenfluege.routen.tor.sekunden", "zwanzig");
        Drachenliste.Ergebnis e = Drachenliste.ausKonfiguration(d, Reisekostenwerte.VORGABE,
                "altfurt");
        assertEquals(4.0, e.werte().bloeckeJeSekunde());
        assertEquals(25, e.werte().routen().get("hafen").sekunden());
        assertEquals(25, e.werte().routen().get("tor").sekunden());
        assertEquals(1, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).startsWith("drachenfluege.routen.tor.sekunden ist"),
                e.klagen().get(0));
        assertEquals(List.of("drachenfluege.bloecke-je-sekunde: 12.0 -> 4.0"),
                Drachenliste.neuladezeilen(Drachenwerte.VORGABE, e.werte()).stream()
                        .filter(z -> z.contains("bloecke")).toList());
        d.set("drachenfluege.bloecke-je-sekunde", 0);
        Drachenliste.Ergebnis falsch = Drachenliste.ausKonfiguration(d,
                Reisekostenwerte.VORGABE, "altfurt");
        assertEquals(Drachenwerte.VORGABE.bloeckeJeSekunde(),
                falsch.werte().bloeckeJeSekunde());
        assertTrue(falsch.klagen().stream()
                .anyMatch(k -> k.startsWith("drachenfluege.bloecke-je-sekunde ist")));
    }
}
