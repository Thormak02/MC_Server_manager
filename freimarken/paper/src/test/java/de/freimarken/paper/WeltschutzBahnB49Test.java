package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Einheit;
import de.freimarken.kern.Weltregel;
import de.freimarken.kern.Weltregelwerte;
import de.freimarken.kern.Zustaendigkeit;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityTargetEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * R49 Bahn B - Weltschutz: der Besitzschutz der Weltwache (Hochwald-Sicherungen und
 * Einheiten gegen Explosion, Feuer, Sculk und Wesen), die Zielsperre der Figuren und die
 * Spielregeln je Welt.
 */
@DisplayName("R49 Bahn B: Weltschutz")
class WeltschutzBahnB49Test {

    private static final String HOCHWALD = "freimarken:hochwald";
    private static final String NETHER = "freimarken:nether";
    private static final String MARKSTADT = "freimarken:markstadt";
    private static final String ALTFURT = "freimarken:altfurt";
    private static final int FELD = 16;

    private World hochwald;
    private World nether;
    private World markstadt;
    private World altfurt;
    private final List<String> gemeldet = new ArrayList<>();
    /** Die gesicherten Felder des Probe-Hochwalds (fx/fz). */
    private final Set<String> gesichert = new java.util.HashSet<>();
    private boolean gestoert;

    @BeforeEach
    void vorher() {
        Serverprobe.einmalSetzen();
        Serverprobe.keineWeltenMehr();
        gemeldet.clear();
        gesichert.clear();
        gestoert = false;
        hochwald = Serverprobe.welt(HOCHWALD);
        nether = Serverprobe.welt(NETHER);
        markstadt = Serverprobe.welt(MARKSTADT);
        altfurt = Serverprobe.welt(ALTFURT);
        gesichert.add("2/2"); // x 32..47, z 32..47
    }

    /** Die Sicherungen als Zustaendigkeit - dieselbe Form wie Hochwaldwache.einheitAn. */
    private Optional<Einheit> sicherung(String welt, int x, int z) {
        if (!HOCHWALD.equals(welt)) {
            return Optional.empty();
        }
        if (gestoert) {
            throw new IllegalStateException("Die Hochwald-Sicherungen sind nicht geladen");
        }
        String feld = Math.floorDiv(x, FELD) + "/" + Math.floorDiv(z, FELD);
        return gesichert.contains(feld) ? Optional.of(new Einheit("sicherung", 1))
                : Optional.empty();
    }

    private Weltwache.Besitzschutz schutz(Weltregel... regeln) {
        Set<Weltregel> menge = regeln.length == 0 ? Set.of() : EnumSet.of(regeln[0], regeln);
        return new Weltwache.Besitzschutz() {
            @Override
            public Set<Weltregel> regeln() {
                return menge;
            }

            @Override
            public Zustaendigkeit ausserhalb(String weltschluessel) {
                return HOCHWALD.equals(weltschluessel) ? (w, x, z) -> sicherung(w, x, z)
                        : null;
            }
        };
    }

    /** Hochwald und Nether ohne weltregeln (Freibau), die Markstadt mit Parzelle 7 bei x>=0. */
    private Weltwache wache(Weltwache.Besitzschutz besitz) {
        Weltregelwerte werte = new Weltregelwerte(Set.of(), Map.of(HOCHWALD, Set.of(),
                NETHER, Set.of(), MARKSTADT, Set.of(), ALTFURT, Set.of()));
        Zustaendigkeit parzellen = (w, x, z) -> x >= 0 ? Optional.of(new Einheit("parzelle", 7))
                : Optional.empty();
        return new Weltwache(() -> werte, Map.of(MARKSTADT, parzellen,
                ALTFURT, Zustaendigkeit.ganzGebauteWelt()), besitz, mitschreiber());
    }

    private Logger mitschreiber() {
        Logger protokoll = Logger.getLogger("WeltschutzB49Probe");
        protokoll.setUseParentHandlers(false);
        for (Handler alter : protokoll.getHandlers()) {
            protokoll.removeHandler(alter);
        }
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                gemeldet.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return protokoll;
    }

    private static Location in(World welt, int x, int z) {
        return new Location(welt, x, 64, z);
    }

    // === Der Besitzschutz der Weltwache ======================================

    @Test
    @DisplayName("B49-10 Im Hochwald greift er nur, wo eine Sicherung liegt")
    void sicherungImHochwald() {
        Weltwache wache = wache(schutz(Weltregel.EXPLOSION, Weltregel.FEUER, Weltregel.WESEN));
        assertTrue(wache.besitzGreift(in(hochwald, 40, 40), Weltregel.EXPLOSION));
        assertTrue(wache.imBesitz(in(hochwald, 40, 40)), "in der Sicherung");
        assertFalse(wache.imBesitz(in(hochwald, 10, 40)), "Freibau daneben");
        assertFalse(wache.imBesitz(in(hochwald, 48, 40)), "erste Spalte des Nachbarfelds");
        assertFalse(wache.greift(in(hochwald, 40, 40), Weltregel.EXPLOSION),
                "weltregeln.hochwald bleibt leer - der Freibau bleibt frei");
    }

    @Test
    @DisplayName("B49-11 Nether, End und Farmwelten: keine Besitzquelle, keine Frage")
    void ohneBesitzquelle() {
        Weltwache wache = wache(schutz(Weltregel.EXPLOSION, Weltregel.FEUER, Weltregel.WESEN));
        assertFalse(wache.besitzGreift(in(nether, 40, 40), Weltregel.EXPLOSION),
                "die Krater des Withers im Nether bleiben unberuehrt");
        assertFalse(wache.besitzGreift(in(altfurt, 40, 40), Weltregel.EXPLOSION),
                "die ganz gebaute Welt schaltet nur ueber weltregeln");
        assertTrue(wache.besitzGreift(in(markstadt, 40, 40), Weltregel.EXPLOSION),
                "die Einheiten der Bauwelten zaehlen auch");
        assertTrue(wache.imBesitz(in(markstadt, 5, 0)));
        assertFalse(wache.imBesitz(in(markstadt, -5, 0)), "Weg");
    }

    @Test
    @DisplayName("B49-12 Nur die eingetragenen Regeln - ohne Besitzschutz wie vor R49")
    void nurEingetrageneRegeln() {
        Weltwache nurFeuer = wache(schutz(Weltregel.FEUER));
        assertTrue(nurFeuer.besitzGreift(in(hochwald, 40, 40), Weltregel.FEUER));
        assertFalse(nurFeuer.besitzGreift(in(hochwald, 40, 40), Weltregel.EXPLOSION));
        Weltwache keiner = wache(Weltwache.Besitzschutz.KEINER);
        for (Weltregel regel : List.of(Weltregel.EXPLOSION, Weltregel.FEUER,
                Weltregel.WESEN)) {
            assertFalse(keiner.besitzGreift(in(hochwald, 40, 40), regel));
            assertFalse(keiner.besitzGreift(in(markstadt, 40, 40), regel));
        }
        assertThrows(IllegalArgumentException.class,
                () -> nurFeuer.besitzGreift(in(hochwald, 40, 40), Weltregel.KOLBEN),
                "eine Grenzregel hat im Besitzschutz nichts zu suchen");
        assertThrows(IllegalArgumentException.class, () -> new Weltwache(
                () -> Weltregelwerte.VORGABE, Map.of(), null, mitschreiber()));
    }

    @Test
    @DisplayName("B49-13 Krater: nur die Bloecke der Sicherung bleiben, je Spalte eine Frage")
    void kraterNimmtNurBesitzHeraus() {
        Weltwache wache = wache(schutz(Weltregel.EXPLOSION));
        List<Block> bloecke = new ArrayList<>();
        for (int x = 28; x <= 36; x++) {
            for (int y = 60; y <= 62; y++) {
                bloecke.add(hochwald.getBlockAt(x, y, 40));
            }
        }
        wache.nimmBesitzHeraus(hochwald, bloecke);
        assertEquals(12, bloecke.size(), "x 28..31 (Freibau) je 3 Hoehen bleiben im Krater");
        for (Block block : bloecke) {
            assertTrue(block.getX() < 32, "Block der Sicherung im Krater: " + block.getX());
        }
        List<Block> imNether = new ArrayList<>(List.of(nether.getBlockAt(40, 60, 40)));
        wache.nimmBesitzHeraus(nether, imNether);
        assertEquals(1, imNether.size(), "im Nether bleibt der Krater Vanilla");
    }

    @Test
    @DisplayName("B49-14 Ausbreitung: Feuer und Sculk nach dem Ziel, Gras nur von aussen")
    void ausbreitung() {
        Weltwache wache = wache(schutz(Weltregel.FEUER));
        Location drinnen = in(hochwald, 40, 40);
        Location nebenan = in(hochwald, 41, 40);
        Location draussen = in(hochwald, 31, 40);
        for (Material art : List.of(Material.FIRE, Material.SOUL_FIRE, Material.SCULK,
                Material.SCULK_VEIN, Material.SCULK_SENSOR, Material.SCULK_SHRIEKER,
                Material.SCULK_CATALYST)) {
            assertTrue(Weltwache.zerstoerendeAusbreitung(art), art.name());
            assertTrue(wache.ausbreitungTrifftBesitz(nebenan, drinnen, art),
                    art + " auch von drinnen: es ersetzt Bloecke");
            assertFalse(wache.ausbreitungTrifftBesitz(drinnen, draussen, art),
                    art + " ausserhalb der Sicherung bleibt frei");
        }
        for (Material art : List.of(Material.GRASS_BLOCK, Material.VINE,
                Material.RED_MUSHROOM, Material.MYCELIUM)) {
            assertFalse(Weltwache.zerstoerendeAusbreitung(art), art.name());
            assertFalse(wache.ausbreitungTrifftBesitz(nebenan, drinnen, art),
                    art + " waechst in der eigenen Sicherung weiter");
            assertTrue(wache.ausbreitungTrifftBesitz(draussen, drinnen, art),
                    art + " laeuft nicht von aussen hinein");
            assertFalse(wache.ausbreitungTrifftBesitz(drinnen, draussen, art),
                    art + " von drinnen nach draussen ist kein Uebergriff");
        }
    }

    @Test
    @DisplayName("B49-15 Stoerung der Ablage: streng (geschuetzt) und gedrosselt geklagt")
    void stoerungIstStreng() {
        Weltwache wache = wache(schutz(Weltregel.EXPLOSION, Weltregel.FEUER));
        gestoert = true;
        assertTrue(wache.imBesitz(in(hochwald, 10, 10)));
        assertTrue(wache.ausbreitungTrifftBesitz(in(hochwald, 9, 10), in(hochwald, 10, 10),
                Material.GRASS_BLOCK));
        assertEquals(1, gemeldet.size(), "eine Klage je Pause: " + gemeldet);
        assertTrue(gemeldet.get(0).contains("IllegalStateException"), gemeldet.get(0));
    }

    @Test
    @DisplayName("B49-16 Sechs weltweite Zweige fragen den Besitz - Kolben und Fluss nie")
    void zweigeFragenDenBesitz() {
        Map<String, String> erwartet = Map.of(
                "beimSprengen", "Weltregel.EXPLOSION",
                "beimBlocksprengen", "Weltregel.EXPLOSION",
                "beimHaengendenAbreissen", "Weltregel.EXPLOSION",
                "beimAbbrennen", "Weltregel.FEUER",
                "beimAusbreiten", "Weltregel.FEUER",
                "beimWesenblock", "Weltregel.WESEN");
        String[] stuecke = Quellen.text(datei("Weltwache.java")).split("@EventHandler");
        assertEquals(11, stuecke.length); // [R50 G50] +beimAusgeben (Werfer mit Eimer)
        int gefunden = 0;
        for (int nummer = 1; nummer < stuecke.length; nummer++) {
            String rumpf = stuecke[nummer].substring(0, stuecke[nummer].indexOf("\n    }"));
            String name = null;
            for (String kandidat : erwartet.keySet()) {
                if (rumpf.contains(" " + kandidat + "(")) {
                    name = kandidat;
                }
            }
            if (name == null) {
                assertFalse(rumpf.contains("besitzGreift("),
                        "eine Grenzregel (Kolben, Fluss) fragt den Besitzschutz:\n" + rumpf);
                continue;
            }
            gefunden++;
            assertTrue(rumpf.contains("besitzGreift(") && rumpf.indexOf(erwartet.get(name))
                    != rumpf.lastIndexOf(erwartet.get(name)),
                    name + " fragt den Besitz nicht mit " + erwartet.get(name) + ":\n"
                            + rumpf);
            // UND TUT ETWAS: ein Besitzzweig, der fragt und nichts nimmt, schuetzt nichts.
            assertTrue(rumpf.contains("nimmBesitzHeraus(") || rumpf.contains("imBesitz(ort)")
                    || rumpf.contains("ausbreitungTrifftBesitz("),
                    name + " fragt den Besitz, handelt aber nicht danach:\n" + rumpf);
        }
        assertEquals(6, gefunden);
        String wesen = Quellen.text(datei("Weltwache.java"));
        assertTrue(wesen.contains("!(ereignis.getEntity() instanceof Player)"),
                "der Spieler ist Sache der Schutzwache");
    }

    @Test
    @DisplayName("B49-17 Echtes Hochwaldbuch: Einheit, Eigentum, andere Welt, Buch fehlt")
    void echteSicherung() {
        de.freimarken.kern.SpeicherKasse kasse = new de.freimarken.kern.SpeicherKasse(100_000L);
        java.util.UUID anna = Spielerprobe.kennungAus(1);
        java.util.UUID bert = Spielerprobe.kennungAus(2);
        kasse.eroeffne(anna);
        de.freimarken.kern.Hochwaldbuch buch = new de.freimarken.kern.Hochwaldbuch(
                new de.freimarken.kern.SpeicherSicherungen(), kasse,
                new de.freimarken.kern.Speicherzug(),
                () -> new de.freimarken.kern.Hochwaldwerte(true, 5_000L, 3, 16, 0), 16);
        buch.lade();
        assertTrue(buch.sichern(HOCHWALD, anna, 5, 5, 1_000, 1_000).erteilt());
        Hochwaldwache wache = new Hochwaldwache(buch, HOCHWALD,
                Sprachprobe.spracheAusDemJar());
        Optional<Einheit> drin = wache.einheitAn(HOCHWALD, 15, 0);
        assertTrue(drin.isPresent());
        assertEquals(Hochwaldwache.ART, drin.get().art());
        assertTrue(wache.einheitAn(HOCHWALD, 16, 0).isEmpty(), "Nachbarfeld ist Freibau");
        assertTrue(wache.einheitAn("freimarken:kornmark", 5, 5).isEmpty(), "andere Welt");
        assertTrue(wache.istEigen(anna, HOCHWALD, 5, 5));
        assertFalse(wache.istEigen(bert, HOCHWALD, 5, 5));
        assertFalse(wache.istEigen(anna, HOCHWALD, 20, 5), "Freibau ist niemandes");
        assertEquals(16, wache.feldgroesse());
        // [R50 G50] Die Weltwache fragt je EIGENTUEMER, nicht je Feld.
        assertEquals(Hochwaldwache.ART_EIGENTUEMER,
                wache.alsZustaendigkeit().fuer(HOCHWALD, 15, 0).orElseThrow().art());
        assertTrue(wache.alsZustaendigkeit().fuer(HOCHWALD, 16, 0).isEmpty());

        // Die Weltwache mit DIESER Wache als zweiter Quelle.
        Weltwache weltwache = new Weltwache(() -> Weltregelwerte.VORGABE, Map.of(),
                new Weltwache.Besitzschutz() {
                    @Override
                    public Set<Weltregel> regeln() {
                        return EnumSet.of(Weltregel.EXPLOSION);
                    }

                    @Override
                    public Zustaendigkeit ausserhalb(String weltschluessel) {
                        return wache.weltschluessel().equals(weltschluessel)
                                ? wache.alsZustaendigkeit() : null;
                    }
                }, mitschreiber());
        assertTrue(weltwache.imBesitz(in(hochwald, 5, 5)));
        assertFalse(weltwache.imBesitz(in(hochwald, 20, 5)));

        // Buch nicht geladen: einheitAn wirft, die Weltwache schuetzt streng und klagt.
        Hochwaldwache ohneBuch = new Hochwaldwache(null, HOCHWALD,
                Sprachprobe.spracheAusDemJar());
        assertThrows(IllegalStateException.class, () -> ohneBuch.einheitAn(HOCHWALD, 5, 5));
        assertTrue(ohneBuch.einheitAn("freimarken:kornmark", 5, 5).isEmpty());
        assertFalse(ohneBuch.istEigen(anna, HOCHWALD, 5, 5));
        Weltwache streng = new Weltwache(() -> Weltregelwerte.VORGABE, Map.of(),
                new Weltwache.Besitzschutz() {
                    @Override
                    public Set<Weltregel> regeln() {
                        return EnumSet.of(Weltregel.EXPLOSION);
                    }

                    @Override
                    public Zustaendigkeit ausserhalb(String weltschluessel) {
                        return ohneBuch.alsZustaendigkeit();
                    }
                }, mitschreiber());
        gemeldet.clear();
        assertTrue(streng.imBesitz(in(hochwald, 100, 100)));
        assertEquals(1, gemeldet.size(), "eine Klage: " + gemeldet);
    }

    // === Wesen im Besitz: die Ausnahmen [Behebung] ==============================

    /** Ein Wesen aus Schnittstellen - Art, Schuetze, Mitfahrer; sonst wirft es. */
    @SuppressWarnings("unchecked")
    private static <T extends org.bukkit.entity.Entity> T wesen(Class<T> art,
            EntityType typ, Object schuetze,
            List<org.bukkit.entity.Entity> mitfahrer) {
        java.util.UUID kennung = java.util.UUID.randomUUID();
        return (T) java.lang.reflect.Proxy.newProxyInstance(
                WeltschutzBahnB49Test.class.getClassLoader(), new Class<?>[] {art},
                (eigen, m, a) -> switch (m.getName()) {
                    case "getType" -> typ;
                    case "getShooter" -> schuetze;
                    case "getPassengers" -> mitfahrer;
                    case "getUniqueId" -> kennung;
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == a[0];
                    case "toString" -> art.getSimpleName();
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private static org.bukkit.entity.Entity wesen(Class<? extends org.bukkit.entity.Entity> art,
            EntityType typ) {
        return wesen(art, typ, null, List.of());
    }

    /** Durch den ECHTEN Zuhoerer: Wird die Blockaenderung dieses Wesens abgebrochen? */
    private static boolean gesperrt(Weltwache wache, org.bukkit.entity.Entity wer, Block ziel) {
        org.bukkit.event.entity.EntityChangeBlockEvent ereignis =
                new org.bukkit.event.entity.EntityChangeBlockEvent(wer, ziel, null);
        wache.beimWesenblock(ereignis);
        return ereignis.isCancelled();
    }

    @Test
    @DisplayName("B49-18 Wesen im Besitz: Zucht frei, Schuetze und Fahrer nur mit Baurecht,"
            + " Enderman, Verwuester, fremder Pfeil und leeres Boot bleiben gesperrt")
    void wesenAusnahmen() {
        org.bukkit.entity.Player anna = wesen(org.bukkit.entity.Player.class,
                EntityType.PLAYER, null, List.of());
        org.bukkit.entity.Player bert = wesen(org.bukkit.entity.Player.class,
                EntityType.PLAYER, null, List.of());
        List<Location> gefragt = new ArrayList<>();
        Weltwache wache = wache(new Weltwache.Besitzschutz() {
            @Override
            public Set<Weltregel> regeln() {
                return EnumSet.of(Weltregel.WESEN);
            }

            @Override
            public Zustaendigkeit ausserhalb(String weltschluessel) {
                return HOCHWALD.equals(weltschluessel) ? (w, x, z) -> sicherung(w, x, z)
                        : null;
            }

            @Override
            public Set<String> wesenFrei() {
                return Weltschutzliste.WESEN_FREI_VORGABE;
            }

            @Override
            public boolean darfBauen(org.bukkit.entity.Player spieler, Location ort) {
                gefragt.add(ort);
                return spieler == anna; // Anna ist die Eigentuemerin der Sicherung 2/2
            }
        });
        Block drin = hochwald.getBlockAt(40, 64, 40);
        Block draussen = hochwald.getBlockAt(10, 64, 40);

        // FREI in der eigenen Sicherung: Zucht ...
        assertFalse(gesperrt(wache, wesen(org.bukkit.entity.Turtle.class, EntityType.TURTLE),
                drin), "die Schildkroete legt ihr Ei");
        assertFalse(gesperrt(wache, wesen(org.bukkit.entity.Frog.class, EntityType.FROG),
                drin), "der Frosch legt Laich");
        assertFalse(gesperrt(wache, wesen(org.bukkit.entity.Bee.class, EntityType.BEE), drin),
                "die Biene laesst das Feld wachsen");
        assertFalse(gesperrt(wache, wesen(org.bukkit.entity.Sniffer.class,
                EntityType.SNIFFER), drin), "der Schnueffler");
        // ... und die Hand der Eigentuemerin hinter Geschoss und Fahrzeug.
        assertFalse(gesperrt(wache, wesen(org.bukkit.entity.Arrow.class, EntityType.ARROW,
                anna, List.of()), drin), "Annas Pfeil zuendet Annas TNT");
        assertFalse(gesperrt(wache, wesen(org.bukkit.entity.Trident.class, EntityType.TRIDENT,
                anna, List.of()), drin), "Annas Dreizack zerbricht Annas Krug");
        assertFalse(gesperrt(wache, wesen(org.bukkit.entity.Boat.class, EntityType.OAK_BOAT,
                null, List.of(anna, bert)), drin), "Anna lenkt das Boot auf ihre Seerose");
        assertEquals(in(hochwald, 40, 40).getBlockX(), gefragt.get(0).getBlockX(),
                "gefragt wird am ZIELBLOCK");

        // GESPERRT in der Sicherung: alles andere.
        org.bukkit.entity.Entity skelett = wesen(org.bukkit.entity.Skeleton.class,
                EntityType.SKELETON);
        Object werfer = java.lang.reflect.Proxy.newProxyInstance(
                WeltschutzBahnB49Test.class.getClassLoader(),
                new Class<?>[] {org.bukkit.projectiles.BlockProjectileSource.class},
                (eigen, m, a) -> "toString".equals(m.getName()) ? "Werfer"
                        : "hashCode".equals(m.getName()) ? 1 : null);
        Map<String, org.bukkit.entity.Entity> sperre = new java.util.LinkedHashMap<>();
        sperre.put("Enderman", wesen(org.bukkit.entity.Enderman.class, EntityType.ENDERMAN));
        sperre.put("Verwuester", wesen(org.bukkit.entity.Ravager.class, EntityType.RAVAGER));
        sperre.put("Schaf", wesen(org.bukkit.entity.Sheep.class, EntityType.SHEEP));
        sperre.put("Wither", wesen(org.bukkit.entity.Wither.class, EntityType.WITHER));
        sperre.put("Berts Pfeil", wesen(org.bukkit.entity.Arrow.class, EntityType.ARROW, bert,
                List.of()));
        sperre.put("Skelettpfeil", wesen(org.bukkit.entity.Arrow.class, EntityType.ARROW,
                skelett, List.of()));
        sperre.put("Pfeil ohne Schuetzen", wesen(org.bukkit.entity.Arrow.class,
                EntityType.ARROW, null, List.of()));
        sperre.put("Pfeil aus dem Werfer", wesen(org.bukkit.entity.Arrow.class,
                EntityType.ARROW, werfer, List.of()));
        sperre.put("leeres Boot", wesen(org.bukkit.entity.Boat.class, EntityType.OAK_BOAT,
                null, List.of()));
        sperre.put("Bert lenkt", wesen(org.bukkit.entity.Boat.class, EntityType.OAK_BOAT,
                null, List.of(bert, anna)));
        sperre.put("Skelett im Boot", wesen(org.bukkit.entity.Boat.class, EntityType.OAK_BOAT,
                null, List.of(skelett)));
        for (Map.Entry<String, org.bukkit.entity.Entity> fall : sperre.entrySet()) {
            assertTrue(gesperrt(wache, fall.getValue(), drin), fall.getKey()
                    + " aendert einen Block der Sicherung");
            assertFalse(gesperrt(wache, fall.getValue(), draussen), fall.getKey()
                    + " im Freibau daneben ist frei");
        }

        // [] = die alte Strenge: ohne Liste legt auch die Schildkroete nichts.
        Weltwache ohneListe = wache(schutz(Weltregel.WESEN));
        assertTrue(gesperrt(ohneListe, wesen(org.bukkit.entity.Turtle.class,
                EntityType.TURTLE), drin));
        assertTrue(gesperrt(ohneListe, wesen(org.bukkit.entity.Arrow.class, EntityType.ARROW,
                anna, List.of()), drin), "ohne Baurechtsfrage bleibt auch Annas Pfeil stehen");
        assertTrue(Weltwache.Besitzschutz.KEINER.wesenFrei().isEmpty());
        assertFalse(Weltwache.Besitzschutz.KEINER.darfBauen(anna, in(hochwald, 40, 40)));
        assertFalse(Weltwache.wesenFrei(Set.of("turtle"), null));
    }

    // === Zielsperre der Figuren ==============================================

    @Test
    @DisplayName("B49-20 Zielsperre: eigener Haken auf HIGHEST, ein fehlendes Ziel ist keins")
    void zielsperre() throws Exception {
        assertFalse(Ortsfiguren.zielIstFigur(null));
        var methode = Ortsfiguren.class.getDeclaredMethod("beimZielen",
                EntityTargetEvent.class);
        EventHandler anmerkung = methode.getAnnotation(EventHandler.class);
        assertNotNull(anmerkung);
        assertEquals(EventPriority.HIGHEST, anmerkung.priority());
        assertTrue(anmerkung.ignoreCancelled());
        String quelle = Quellen.text(datei("Ortsfiguren.java"));
        int ab = quelle.indexOf("public void beimZielen(");
        String rumpf = quelle.substring(ab, quelle.indexOf("\n    }", ab));
        assertTrue(rumpf.contains("zielIstFigur(ereignis.getTarget())")
                && rumpf.contains("setCancelled(true)"), rumpf);
        assertTrue(Quellen.text(datei("Ortsfiguren.java"))
                .contains("return ziel != null && istFigur(ziel);"));
    }

    // === weltschutz in der config.yml ========================================

    private static YamlConfiguration jarDatei() throws Exception {
        try (InputStream strom = WeltschutzBahnB49Test.class.getClassLoader()
                .getResourceAsStream("config.yml")) {
            assertNotNull(strom);
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
    }

    private static final Set<String> WELTEN = Set.of("markstadt", "altfurt", "freistaedte",
            "hafenwerder", "wolkenwerder", "hochwald", "kornmark", "nether", "end", "vogtei",
            "stollenberg");
    private static final Set<String> FARMWELTEN = Set.of("hochwald", "kornmark",
            "stollenberg", "vogtei");
    private static final Set<String> BAUWELTEN = Set.of("markstadt", "freistaedte",
            "hafenwerder", "wolkenwerder");

    @Test
    @DisplayName("B49-30 Vorgabe: Besitz gegen alle drei, Patrouillen und Waerter nach Plan")
    void vorgabe() throws Exception {
        YamlConfiguration datei = jarDatei();
        Weltschutzliste.Ergebnis gelesen = Weltschutzliste.aus(datei, WELTEN);
        assertEquals(List.of(), gelesen.klagen());
        assertEquals(EnumSet.of(Weltregel.EXPLOSION, Weltregel.FEUER, Weltregel.WESEN),
                gelesen.werte().besitz());
        assertEquals(Set.of("turtle", "frog", "bee", "sniffer"), gelesen.werte().wesenFrei(),
                "Zucht ab Werk frei - die Jar und die Vorgabe ohne Datei sagen dasselbe");
        assertEquals(Weltschutzliste.Werte.VORGABE.wesenFrei(), gelesen.werte().wesenFrei());
        Map<String, Map<String, Object>> regeln = gelesen.werte().spielregeln();
        for (String welt : WELTEN) {
            Map<String, Object> hier = regeln.getOrDefault(welt, Map.of());
            assertFalse(hier.containsKey("raids"),
                    welt + ": raids bleibt an (V49 Punkt 7, das Omen ginge stumm verloren)");
            if (FARMWELTEN.contains(welt)) {
                assertTrue(hier.isEmpty(), welt + ": Farmwelt behaelt Patrouillen und"
                        + " Waerter (Bahn F braucht den Waerter in stollenberg)");
            } else if (!"altfurt".equals(welt)) {
                assertEquals(false, hier.get("spawn_patrols"), welt);
                assertEquals(BAUWELTEN.contains(welt) ? false : null,
                        hier.get("spawn_wardens"), welt);
            }
        }
        for (String welt : WELTEN) {
            Object erwartet = "markstadt".equals(welt) ? false : null;
            Map<String, Object> hier = regeln.getOrDefault(welt, Map.of());
            assertEquals(erwartet, hier.get("spawn_mobs"), welt);
            assertEquals(erwartet, hier.get("spawn_monsters"), welt);
        }
        assertFalse(regeln.containsKey("altfurt"), "Altfurt steht unter frieden.spielregeln");
        ConfigurationSection frieden = datei.getConfigurationSection("frieden.spielregeln");
        assertEquals(false, frieden.get("spawn_patrols"));
        assertEquals(false, frieden.get("spawn_wardens"));
        assertFalse(frieden.contains("raids"));
    }

    @Test
    @DisplayName("B49-31 Klagen: unbekannte Regel, Grenzregel, fremde Welt, falscher Wert")
    void klagen() {
        YamlConfiguration datei = YamlConfiguration.loadConfiguration(new StringReader(
                "weltschutz:\n  besitz: [explosion, kolben, blitz]\n  spielregeln:\n"
                        + "    markstadt:\n      spawn_patrols: false\n      raids: vielleicht\n"
                        + "    atlantis:\n      spawn_patrols: false\n"));
        Weltschutzliste.Ergebnis gelesen = Weltschutzliste.aus(datei, WELTEN);
        assertEquals(EnumSet.of(Weltregel.EXPLOSION), gelesen.werte().besitz());
        assertEquals(Map.of("markstadt", Map.of("spawn_patrols", false)),
                gelesen.werte().spielregeln());
        assertEquals(4, gelesen.klagen().size(), String.join("\n", gelesen.klagen()));
        String alle = String.join("\n", gelesen.klagen());
        assertTrue(alle.contains("\"blitz\"") && alle.contains("Grenzregel")
                && alle.contains("atlantis") && alle.contains("vielleicht"), alle);
    }

    @Test
    @DisplayName("B49-32 Fehlt der Abschnitt, gilt die Jar-Vorgabe - ohne leeren Abschnitt")
    void fehlenderAbschnitt() throws Exception {
        YamlConfiguration datei = YamlConfiguration.loadConfiguration(new StringReader(
                "frieden:\n  welten: [altfurt]\n"));
        datei.setDefaults(jarDatei());
        Weltschutzliste.Ergebnis gelesen = Weltschutzliste.aus(datei, WELTEN);
        assertEquals(Weltschutzliste.aus(jarDatei(), WELTEN).werte(), gelesen.werte());
        assertFalse(datei.isSet(Weltschutzliste.PFAD_SPIELREGELN),
                "der Leser hat einen leeren Abschnitt angelegt");
        YamlConfiguration aus = YamlConfiguration.loadConfiguration(new StringReader(
                "weltschutz:\n  besitz: []\n  spielregeln: {}\n"));
        aus.setDefaults(jarDatei());
        Weltschutzliste.Ergebnis leer = Weltschutzliste.aus(aus, WELTEN);
        assertEquals(Set.of(), leer.werte().besitz(), "[] = aus");
        assertEquals(Map.of(), leer.werte().spielregeln());
        assertTrue(Weltschutzliste.bericht(leer.werte(), List.of()).get(0)
                .contains("weltschutz.besitz ist leer"));
        // Neuladen: zwei Zeilen bei Aenderung, keine ohne.
        Weltschutzliste.Werte vorher = Weltschutzliste.aus(jarDatei(), WELTEN).werte();
        assertEquals(List.of(), Weltschutzliste.neuladezeilen(vorher, vorher));
        List<String> zeilen = Weltschutzliste.neuladezeilen(vorher, leer.werte());
        assertEquals(2, zeilen.size(), String.join("\n", zeilen));
        assertTrue(zeilen.get(0).startsWith("weltschutz.besitz: [explosion, feuer, wesen] -> []"),
                zeilen.get(0));
        assertTrue(zeilen.get(1).startsWith("weltschutz.spielregeln: "), zeilen.get(1));
    }

    @Test
    @DisplayName("B49-34 wesen-frei: Namen klein, unbekannte beklagt, [] = keine, Neuladezeile")
    void wesenFreiLesen() throws Exception {
        YamlConfiguration datei = YamlConfiguration.loadConfiguration(new StringReader(
                "weltschutz:\n  besitz: [wesen]\n  wesen-frei: [Turtle, ' bee ', einhorn]\n"));
        Weltschutzliste.Ergebnis gelesen = Weltschutzliste.aus(datei, WELTEN);
        assertEquals(Set.of("turtle", "bee"), gelesen.werte().wesenFrei());
        assertEquals(1, gelesen.klagen().size(), String.join("\n", gelesen.klagen()));
        assertTrue(gelesen.klagen().get(0).contains("weltschutz.wesen-frei")
                && gelesen.klagen().get(0).contains("\"einhorn\""), gelesen.klagen().get(0));
        YamlConfiguration leer = YamlConfiguration.loadConfiguration(new StringReader(
                "weltschutz:\n  wesen-frei: []\n"));
        leer.setDefaults(jarDatei());
        Weltschutzliste.Werte aus = Weltschutzliste.aus(leer, WELTEN).werte();
        assertEquals(Set.of(), aus.wesenFrei(), "[] = keine Ausnahme");
        Weltschutzliste.Werte vorher = Weltschutzliste.aus(jarDatei(), WELTEN).werte();
        List<String> zeilen = Weltschutzliste.neuladezeilen(vorher, aus);
        assertEquals(1, zeilen.size(), String.join("\n", zeilen));
        assertTrue(zeilen.get(0).startsWith("weltschutz.wesen-frei: [bee, frog, sniffer,"
                + " turtle] -> []"), zeilen.get(0));
        // Der Weg in die Wache: Das Plugin reicht BEIDE Ausnahmen durch, im Ereignis gelesen.
        String plugin = java.nio.file.Files.readString(datei("FreimarkenPlugin.java"));
        int ab = plugin.indexOf("private Weltwache.Besitzschutz besitzschutz() {");
        String rumpf = plugin.substring(ab, plugin.indexOf("\n    }", ab));
        assertTrue(rumpf.contains("public Set<String> wesenFrei() {\n"
                + "                return weltschutzwerte.wesenFrei();"), rumpf);
        assertTrue(rumpf.contains("public boolean darfBauen(Player spieler, Location ort) {")
                && rumpf.contains("wache.darfHandeln(spieler, de.freimarken.kern.Tat.BAUEN,"
                        + " ort)"), rumpf);
    }

    @Test
    @DisplayName("B49-33 Plugin: Anmeldung, Leser, Bericht an Anker B; Weltwache mit Besitz")
    void verdrahtung() throws Exception {
        String plugin = java.nio.file.Files.readString(datei("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("        richteWeltschutzEin();\n"
                + "        // BAHN-B-R49: Anmeldung"));
        assertTrue(plugin.contains("        geaendert.addAll(uebernimmWeltschutz(datei));\n"
                + "        // BAHN-B-R49: Leser beim Neuladen"));
        assertTrue(plugin.contains("zeilen.addAll(Weltschutzliste.bericht(weltschutzwerte,"
                + " weltschutzgeschrieben));\n        // BAHN-B-R49: Startbericht"));
        assertTrue(plugin.contains("bauwelten, besitzschutz(), getLogger()), this);"),
                "die Weltwache bekommt den Besitzschutz");
        assertTrue(plugin.contains("return wer == null ? sicherungAn(schluessel, x, z)\n"),
                "die Ortsregel der Gegner kennt die Sicherungen");
        assertTrue(plugin.contains("Stadtfrieden.setzeSpielregeln(welt,"),
                "eine Hand fuer Spielregeln - die des Stadtfriedens");
        assertTrue(plugin.contains("private boolean fremderBesitzImUmkreis(Location mitte,"
                + " int radius, java.util.UUID spieler)"), "die Naht fuer Bahn G");
    }

    private static Path datei(String name) {
        return Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError(name + " nicht gefunden"));
    }
}
