package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Regattabuch;
import de.freimarken.kern.Rennbuch;
import de.freimarken.kern.Rennplan;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Rennverzeichnis;
import de.freimarken.kern.Rennwerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherRennen;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Befunde der Pruefung an Ringflug, Schiessstand und Pferderennen [06.12.2026] - am
 * Ereignis durchlaufen, wie Bukkit es zustellt ({@link #zustellen}): nach Prioritaet, und
 * wer abgebrochene Ereignisse nicht will, bekommt sie nicht.
 */
@DisplayName("Ringflug, Schiessstand und Pferd nach der Pruefung")
class LeihrennenTest {

    /** Die Oberflaeche der Probewelt - ueberall dieselbe Hoehe. */
    private static final int BODEN = -60;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    // --- Zustellen wie Bukkit -----------------------------------------------------------

    /**
     * Stellt ein Ereignis jedem Waechter dieser Zuhoerer zu, der es nimmt - nach
     * Prioritaet, und {@code ignoreCancelled} gilt. So scheitert eine Probe am alten Code,
     * statt nicht zu uebersetzen, wenn es den Waechter dort noch nicht gibt.
     */
    static void zustellen(Event ereignis, Listener... zuhoerer) {
        record Waechter(Listener wer, Method methode, EventHandler marke) {
        }
        List<Waechter> alle = new ArrayList<>();
        for (Listener wer : zuhoerer) {
            for (Method methode : wer.getClass().getMethods()) {
                EventHandler marke = methode.getAnnotation(EventHandler.class);
                if (marke != null && methode.getParameterCount() == 1
                        && methode.getParameterTypes()[0].isInstance(ereignis)
                        && liste(methode.getParameterTypes()[0]) == liste(ereignis.getClass())) {
                    alle.add(new Waechter(wer, methode, marke));
                }
            }
        }
        alle.sort(Comparator.comparingInt(w -> w.marke().priority().ordinal()));
        for (Waechter w : alle) {
            if (w.marke().ignoreCancelled() && ereignis instanceof Cancellable abbrechbar
                    && abbrechbar.isCancelled()) {
                continue;
            }
            try {
                w.methode().setAccessible(true);
                w.methode().invoke(w.wer(), ereignis);
            } catch (ReflectiveOperationException fehler) {
                throw new AssertionError(w.methode().getName() + ": " + fehler.getCause(),
                        fehler);
            }
        }
    }

    /**
     * Die Klasse, deren Handlerliste ein Ereignis traegt - wie Bukkit sie sucht. Ein
     * Waechter fuer PlayerMoveEvent bekommt darum KEIN PlayerTeleportEvent, obwohl jenes
     * eine Unterart ist: Es hat seine eigene Liste.
     */
    private static Class<?> liste(Class<?> art) {
        for (Class<?> c = art; c != null; c = c.getSuperclass()) {
            try {
                c.getDeclaredMethod("getHandlerList");
                return c;
            } catch (NoSuchMethodException weiter) {
                // eine Stufe hoeher
            }
        }
        return null;
    }

    // --- Strecken -----------------------------------------------------------------------

    private static final Quader FLUG_START = new Quader(0, -20, 0, 4, -18, 4);
    private static final Quader STAND = new Quader(300, -60, 0, 304, -57, 4);
    private static final Quader KOPPEL = new Quader(200, -60, 0, 206, -57, 6);

    static Rennstrecke ringflug() {
        return new Rennstrecke("ringflug", Rennstrecke.Art.FLUG, "Ringflug", FLUG_START,
                List.of(), List.of(Rennstrecke.Tor.flug(new Quader(20, -25, 0, 20, -20, 5),
                        new Rennstrecke.Punkt(20, -22, 2, 270f), 1, 1.5)),
                new Quader(100, -60, 0, 110, -58, 10), OptionalInt.empty());
    }

    static Rennstrecke schiessstand() {
        return new Rennstrecke("schiessstand", Rennstrecke.Art.SCHIESSEN, "Schiessstand",
                STAND, List.of(), List.of(Rennstrecke.Tor.boot(new Quader(320, -58, 2, 320,
                        -58, 2)), Rennstrecke.Tor.boot(new Quader(330, -57, 0, 330, -57, 0))),
                STAND, OptionalInt.empty());
    }

    static Rennstrecke koppel() {
        return new Rennstrecke("koppel", Rennstrecke.Art.PFERD, "Koppel", KOPPEL,
                List.of(new Rennstrecke.Punkt(201, -60, 1, 90f)),
                List.of(Rennstrecke.Tor.boot(new Quader(220, -60, 0, 220, -56, 4))), KOPPEL,
                OptionalInt.empty());
    }

    // --- Der Aufbau ---------------------------------------------------------------------

    /** Eine Welt, deren Oberflaeche ueberall auf {@link #BODEN} liegt. */
    static World welt(String schluessel) {
        return Serverprobe.welt(schluessel, new Weltgriff() {
            @Override
            public int unten() {
                return -64;
            }

            @Override
            public int oben(int x, int z) {
                return BODEN;
            }

            @Override
            public Material bei(int x, int y, int z) {
                return y <= BODEN ? Material.GRASS_BLOCK : Material.AIR;
            }

            @Override
            public void setze(int x, int y, int z, Material block) {
                throw new UnsupportedOperationException("die Probewelt bleibt, wie sie ist");
            }
        });
    }

    /** Ein Reiter, Flieger oder Schuetze, dessen Zustand die Probe stellt. */
    final class Flieger {
        final Location[] ort = new Location[1];
        final World[] wo = new World[1];
        final List<Location> teleportiert = new ArrayList<>();
        final List<Float> fallhoehe = new ArrayList<>();
        final ItemStack[] inhalt = new ItemStack[41];
        /** Sein Datenbehaelter - er bleibt ueber Abmelden und Beitreten bestehen. */
        final Map<org.bukkit.NamespacedKey, Object> daten = new HashMap<>();
        boolean amBoden;
        boolean imFahrzeug;
        boolean tot;
        boolean gleitet;
        org.bukkit.util.Vector tempo = new org.bukkit.util.Vector();
        final List<org.bukkit.util.Vector> geschoben = new ArrayList<>();
        final Spielerprobe probe;

        Flieger(World welt, int nummer, Location start) {
            ort[0] = start;
            wo[0] = welt;
            Map<String, Function<Object[], Object>> antworten = new HashMap<>();
            antworten.put("isFlying", w -> false);
            antworten.put("isGliding", w -> gleitet);
            antworten.put("setGliding", w -> {
                gleitet = (Boolean) w[0];
                return null;
            });
            antworten.put("getVelocity", w -> tempo.clone());
            antworten.put("setVelocity", w -> {
                tempo = ((org.bukkit.util.Vector) w[0]).clone();
                geschoben.add(tempo.clone());
                return null;
            });
            antworten.put("isRiptiding", w -> false);
            antworten.put("isInWater", w -> false);
            antworten.put("isClimbing", w -> false);
            antworten.put("isInsideVehicle", w -> imFahrzeug);
            antworten.put("isOnGround", w -> amBoden);
            antworten.put("isDead", w -> tot);
            antworten.put("getLocation", w -> ort[0].clone());
            antworten.put("getWorld", w -> wo[0]);
            antworten.put("teleport", w -> {
                Location ziel = (Location) w[0];
                teleportiert.add(ziel.clone());
                ort[0] = ziel.clone();
                return Boolean.TRUE;
            });
            antworten.put("setFallDistance", w -> {
                fallhoehe.add((Float) w[0]);
                return null;
            });
            antworten.put("getInventory", w -> inventar());
            antworten.put("getItemOnCursor", w -> null);
            antworten.put("getOpenInventory", w -> sicht());
            antworten.put("getPersistentDataContainer", w -> datenbehaelter());
            probe = new Spielerprobe("Flieger" + nummer, Spielerprobe.kennungAus(nummer),
                    RennBefehle.RECHT).inWelt(welt).mitAntworten(antworten)
                    .anOrt(start);
        }

        Player spieler() {
            return probe.spieler();
        }

        UUID kennung() {
            return probe.kennung();
        }

        org.bukkit.persistence.PersistentDataContainer datenbehaelter() {
            return (org.bukkit.persistence.PersistentDataContainer) Proxy.newProxyInstance(
                    getClass().getClassLoader(),
                    new Class<?>[] {org.bukkit.persistence.PersistentDataContainer.class},
                    (eigen, methode, werte) -> switch (methode.getName()) {
                        case "has" -> daten.containsKey(werte[0]);
                        case "set" -> {
                            daten.put((org.bukkit.NamespacedKey) werte[0], werte[2]);
                            yield null;
                        }
                        case "remove" -> {
                            daten.remove(werte[0]);
                            yield null;
                        }
                        case "toString" -> "Datenbehaelter des Fliegers " + daten.keySet();
                        case "hashCode" -> 8;
                        case "equals" -> eigen == (werte == null ? null : werte[0]);
                        default -> throw new UnsupportedOperationException(
                                "PersistentDataContainer." + methode.getName());
                    });
        }

        /** Rucksack 0..35, Ruestung 36..39 (38 die Brust), 40 die Nebenhand. */
        PlayerInventory inventar() {
            return (PlayerInventory) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {PlayerInventory.class},
                    (eigen, methode, werte) -> switch (methode.getName()) {
                        case "getContents" -> inhalt.clone();
                        case "getStorageContents" -> java.util.Arrays.copyOf(inhalt, 36);
                        case "getItem" -> inhalt[(Integer) werte[0]];
                        case "setItem" -> {
                            inhalt[(Integer) werte[0]] = (ItemStack) werte[1];
                            yield null;
                        }
                        case "getChestplate" -> inhalt[38];
                        case "getItemInMainHand" -> inhalt[0];
                        case "toString" -> "Inventar des Fliegers";
                        case "hashCode" -> 3;
                        case "equals" -> eigen == (werte == null ? null : werte[0]);
                        default -> throw new UnsupportedOperationException(
                                "PlayerInventory." + methode.getName());
                    });
        }

        /**
         * Das offene Fenster - das kleine Handwerksfeld, leer. Ohne {@code getType}: Die
         * Aufzaehlung der Fensterarten greift beim Laden in die Registry und wirft ohne
         * Server.
         */
        InventoryView sicht() {
            Inventory feld = (Inventory) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {org.bukkit.inventory.CraftingInventory.class},
                    (eigen, methode, werte) -> switch (methode.getName()) {
                        case "getContents" -> new ItemStack[5];
                        case "toString" -> "Handwerksfeld";
                        case "hashCode" -> 4;
                        case "equals" -> eigen == (werte == null ? null : werte[0]);
                        default -> throw new UnsupportedOperationException(
                                "Inventory." + methode.getName());
                    });
            return (InventoryView) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {InventoryView.class},
                    (eigen, methode, werte) -> switch (methode.getName()) {
                        case "getTopInventory" -> feld;
                        case "toString" -> "Sicht";
                        case "hashCode" -> 5;
                        case "equals" -> eigen == (werte == null ? null : werte[0]);
                        default -> throw new UnsupportedOperationException(
                                "InventoryView." + methode.getName());
                    });
        }

        void nach(double x, double y, double z) {
            ort[0] = new Location(wo[0], x, y, z);
        }
    }

    /** Eine Rennleitung mit Leihgaben, die nur mitschreiben - ohne Server baut keiner Gegenstaende. */
    final class Aufbau {
        final AtomicLong millis = new AtomicLong();
        final Map<UUID, Player> da = new HashMap<>();
        final World welt = welt("freimarken:leihrennen");
        final List<String> leihe = new ArrayList<>();
        final List<Entity> pferde = new ArrayList<>();
        final Leihgaben leihgaben = new Leihgaben(Sprachprobe.spracheAusDemJar(),
                Logger.getLogger("LeihrennenTest")) {
            @Override
            void gibElytra(Player wer) {
                leihe.add("elytra");
            }

            @Override
            void gibBogen(Player wer) {
                leihe.add("bogen");
            }

            @Override
            int nimmZurueck(Player wer) {
                leihe.add("zurueck");
                return 0;
            }
        };
        final Rennleitung leitung;

        Aufbau() {
            SpeicherRennen ablage = new SpeicherRennen();
            Rennverzeichnis verzeichnis = Rennverzeichnis.ausStrecken(List.of(
                    RennleitungTest.regatta(), ringflug(), schiessstand(), koppel()));
            Clock uhr = Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC);
            SpeicherKasse kasse = new SpeicherKasse(0L);
            // Ohne Startgeld: Diese Proben pruefen die Technik, nicht die Wahl am Start.
            Rennbuch buch = new Rennbuch(ablage, verzeichnis,
                    Rennwerte.VORGABE.mitStartgeld(0L, java.util.Map.of()), kasse,
                    new SpeicherKosmetik(), () -> Kosmetikwerte.VORGABE, new Speicherzug(),
                    () -> ZoneOffset.UTC, uhr);
            Regattabuch regatten = new Regattabuch(ablage, verzeichnis, new Rennplan(true,
                    "regatta", Set.of(DayOfWeek.SATURDAY), LocalTime.of(18, 0), 30, 100L, 0L,
                    List.of(100), 1, 5, 10, 0), kasse, new Speicherzug(), () -> ZoneOffset.UTC,
                    uhr);
            leitung = new Rennleitung(buch, regatten, welt, Sprachprobe.spracheAusDemJar(),
                    new Rennleitung.Werft() {
                        @Override
                        public Boat setze(World w, Rennstrecke.Punkt platz, Player fahrer) {
                            return null;
                        }

                        @Override
                        public boolean belegt(World w, Rennstrecke.Punkt platz) {
                            return false;
                        }

                        @Override
                        public Entity pferd(World w, Rennstrecke.Punkt platz, Player reiter,
                                            Rennwerte.Pferd werte) {
                            Entity pferd = LeihrennenTest.pferd(true);
                            pferde.add(pferd);
                            return pferd;
                        }

                        @Override
                        public void anLand(Player fahrer, World w, Rennstrecke strecke,
                                           BooleanSupplier nochFrei) {
                        }
                    }, (schlag, abstand) -> () -> { }, millis::get, uhr, (wer, klang) -> { },
                    block -> false, da::get, da::values, wer -> "Name",
                    new java.util.Random(1L), Logger.getLogger("LeihrennenTest"), leihgaben);
        }

        Flieger flieger(int nummer, double x, double y, double z) {
            Flieger f = new Flieger(welt, nummer, new Location(welt, x, y, z));
            da.put(f.kennung(), f.spieler());
            return f;
        }

        /** Ein Flieger, der vom Sprungbrett gestartet ist und jetzt hoch ueber dem Boden gleitet. */
        Flieger inDerLuft(int nummer) {
            Flieger f = flieger(nummer, 2.5, -19, 2.5);
            List<Component> zeilen = leitung.starte(f.spieler(), "ringflug");
            assertTrue(leitung.faehrt(f.kennung()), zeilen.stream()
                    .map(Sprachprobe::nurText).toList().toString());
            f.nach(50.5, -30, 2.5);
            return f;
        }
    }

    /** Ein Wesen (Leihpferd oder fremdes Pferd) - mit oder ohne Marke. */
    static LivingEntity pferd(boolean markiert) {
        UUID kennung = UUID.randomUUID();
        org.bukkit.persistence.PersistentDataContainer daten = markiert
                ? Wesenprobe.mitMarke(org.bukkit.persistence.PersistentDataContainer.class)
                : (org.bukkit.persistence.PersistentDataContainer) Proxy.newProxyInstance(
                        LeihrennenTest.class.getClassLoader(),
                        new Class<?>[] {org.bukkit.persistence.PersistentDataContainer.class},
                        (eigen, methode, werte) -> switch (methode.getName()) {
                            case "has" -> false;
                            case "hashCode" -> 6;
                            case "equals" -> eigen == (werte == null ? null : werte[0]);
                            default -> "leer";
                        });
        return (LivingEntity) Proxy.newProxyInstance(LeihrennenTest.class.getClassLoader(),
                new Class<?>[] {org.bukkit.entity.Horse.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getUniqueId" -> kennung;
                    case "getPersistentDataContainer" -> daten;
                    case "remove" -> null;
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    case "toString" -> "Pferdeprobe" + (markiert ? " (Leihgabe)" : "");
                    default -> throw new UnsupportedOperationException(
                            "Horse." + methode.getName());
                });
    }

    /** Ein Pfeil im Flug - mehr als seine Kennung fragt hier niemand. */
    static Entity pfeil() {
        UUID kennung = UUID.randomUUID();
        return (Entity) Proxy.newProxyInstance(LeihrennenTest.class.getClassLoader(),
                new Class<?>[] {org.bukkit.entity.Arrow.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getUniqueId" -> kennung;
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    case "toString" -> "Pfeilprobe";
                    default -> throw new UnsupportedOperationException(
                            "Arrow." + methode.getName());
                });
    }

    private static void abgesetzt(Flieger f) {
        assertEquals(1, f.teleportiert.size(), "abgesetzt, nicht fallen gelassen: "
                + f.teleportiert);
        Location ziel = f.teleportiert.getFirst();
        assertEquals(BODEN + 1.0, ziel.getY(), 1e-9, "auf den Boden darunter");
        assertEquals(50.5, ziel.getX(), 1e-9);
        assertEquals(2.5, ziel.getZ(), 1e-9);
        assertTrue(f.fallhoehe.contains(0f), "ohne Fallhoehe");
    }

    // --- Befund 1: Ringflug - Abbruch in der Luft ----------------------------------------

    @Test
    @DisplayName("1 - Windladung, Spielmoduswechsel, Abmelden und Plugin-Ende in der Luft:"
            + " der Flieger wird abgesetzt")
    void abbruchInDerLuftSetztAb() {
        Aufbau a = new Aufbau();
        Flieger schwung = a.inDerLuft(1);
        a.leitung.brecheLaufAb(schwung.spieler(), Rennleitung.Abbruch.SCHWUNG);
        assertFalse(a.leitung.faehrt(schwung.kennung()));
        abgesetzt(schwung);

        Flieger modus = a.inDerLuft(2);
        zustellen(new PlayerGameModeChangeEvent(modus.spieler(), GameMode.CREATIVE,
                PlayerGameModeChangeEvent.Cause.COMMAND, Component.empty()),
                a.leitung);
        assertFalse(a.leitung.faehrt(modus.kennung()));
        abgesetzt(modus);

        Flieger weg = a.inDerLuft(3);
        zustellen(new PlayerQuitEvent(weg.spieler(), Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED), a.leitung);
        assertFalse(a.leitung.faehrt(weg.kennung()));
        abgesetzt(weg);

        Flieger ende = a.inDerLuft(4);
        a.leitung.beende();
        assertFalse(a.leitung.faehrt(ende.kennung()));
        abgesetzt(ende);
    }

    @Test
    @DisplayName("1 - kein Absetzen nach Weltwechsel, Teleport, Tod oder Landung")
    void keinAbsetzenWoEsNichtHingehoert() {
        Aufbau a = new Aufbau();
        Flieger reist = a.inDerLuft(1);
        World anders = welt("freimarken:anderswo");
        reist.wo[0] = anders;
        reist.ort[0] = new Location(anders, 0.5, 80, 0.5);
        zustellen(new PlayerChangedWorldEvent(reist.spieler(), a.welt), a.leitung);
        assertFalse(a.leitung.faehrt(reist.kennung()));
        assertEquals(List.of(), reist.teleportiert, "nicht zurueck nach Altfurt");

        Flieger perle = a.inDerLuft(2);
        zustellen(new PlayerTeleportEvent(perle.spieler(), perle.ort[0].clone(),
                new Location(a.welt, 500.5, -59, 0.5)), a.leitung);
        assertFalse(a.leitung.faehrt(perle.kennung()));
        assertEquals(List.of(), perle.teleportiert, "der Teleport selbst bringt ihn hin");
        assertTrue(perle.fallhoehe.contains(0f));

        Flieger tot = a.inDerLuft(3);
        tot.tot = true;
        a.leitung.brecheLaufAb(tot.spieler(), Rennleitung.Abbruch.SCHWUNG);
        assertFalse(a.leitung.faehrt(tot.kennung()));
        assertEquals(List.of(), tot.teleportiert, "einen Toten setzt niemand ab");
    }

    @Test
    @DisplayName("1 - wer nach einem Absturz des Servers in der Luft beitritt, wird ohne"
            + " Elytra abgesetzt; wer am Boden steht, bleibt stehen")
    void beitrittInDerLuft() {
        World welt = welt("freimarken:leihrennen");
        Leihgaben leihgaben = new Leihgaben(Sprachprobe.spracheAusDemJar(),
                Logger.getLogger("LeihrennenTest"));
        Flieger oben = new Flieger(welt, 1, new Location(welt, 50.5, -30, 2.5));
        oben.inhalt[38] = Wesenprobe.Probestapel.leihgabe(Material.ELYTRA);
        // Der letzte Autosave meldete ihn "am Boden" - der Server glaubt das nicht.
        oben.amBoden = true;
        zustellen(new PlayerJoinEvent(oben.spieler(), Component.empty()), leihgaben);
        assertEquals(null, oben.inhalt[38], "die Leih-Elytra ist weg");
        abgesetzt(oben);

        Flieger unten = new Flieger(welt, 2, new Location(welt, 50.5, BODEN + 1, 2.5));
        unten.inhalt[38] = Wesenprobe.Probestapel.leihgabe(Material.ELYTRA);
        zustellen(new PlayerJoinEvent(unten.spieler(), Component.empty()), leihgaben);
        assertEquals(null, unten.inhalt[38]);
        assertEquals(List.of(), unten.teleportiert, "er steht schon");
        assertFalse(unten.daten.containsKey(Leihgaben.OHNE_ELYTRA), "die Marke ist verbraucht");
    }

    @Test
    @DisplayName("1 - wer sich in der Luft abgemeldet hat, wird beim Beitreten abgesetzt -"
            + " auch wenn der Teleport beim Abmelden nicht griff")
    void beitrittNachAbmeldenInDerLuft() {
        // Die Leih-Elytra wird beim Abmelden genommen; ob ein Teleport dann noch greift, ist
        // im Spiel nicht gesichert. Beim Beitreten hat er keine Elytra mehr - nur die Marke.
        World welt = welt("freimarken:leihrennen");
        Leihgaben echte = new Leihgaben(Sprachprobe.spracheAusDemJar(),
                Logger.getLogger("LeihrennenTest"));
        Flieger zurueck = new Flieger(welt, 1, new Location(welt, 50.5, -30, 2.5));
        zurueck.daten.put(Leihgaben.OHNE_ELYTRA, (byte) 1);
        zustellen(new PlayerJoinEvent(zurueck.spieler(), Component.empty()), echte);
        abgesetzt(zurueck);
        assertFalse(zurueck.daten.containsKey(Leihgaben.OHNE_ELYTRA));

        Flieger beimAbmelden = new Flieger(welt, 2, new Location(welt, 50.5, -30, 2.5));
        beimAbmelden.inhalt[38] = Wesenprobe.Probestapel.leihgabe(Material.ELYTRA);
        zustellen(new PlayerQuitEvent(beimAbmelden.spieler(), Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED), echte);
        assertEquals(null, beimAbmelden.inhalt[38]);
        assertTrue(beimAbmelden.daten.containsKey(Leihgaben.OHNE_ELYTRA),
                "die Marke bleibt fuer das naechste Beitreten");
    }

    // --- Befund 2: Schiessstand - Reiten umgeht die Standpruefung ------------------------

    @Test
    @DisplayName("2 - wer am Stand aufsteigt oder ohne eigenen Schritt den Stand verlaesst,"
            + " hoert auf")
    void standOhneSchritt() {
        Aufbau a = new Aufbau();
        Flieger reiter = a.flieger(1, 302.5, -59, 2.5);
        a.leitung.starte(reiter.spieler(), "schiessstand");
        assertTrue(a.leitung.faehrt(reiter.kennung()));
        a.leitung.schlag();
        reiter.imFahrzeug = true;
        a.leitung.schlag();
        assertFalse(a.leitung.faehrt(reiter.kennung()), "im Countdown aufs Pferd: Abbruch");

        Flieger weg = a.flieger(2, 302.5, -59, 2.5);
        a.millis.set(10_000L);
        a.leitung.starte(weg.spieler(), "schiessstand");
        a.millis.set(14_000L);
        a.leitung.schlag();
        assertTrue(a.leitung.faehrt(weg.kennung()), "nach dem LOS laeuft die Zeit");
        // Als Passagier gibt es keinen eigenen Schritt - nur der Zeitgeber sieht es.
        weg.nach(325.5, -59, 2.5);
        a.leitung.schlag();
        assertFalse(a.leitung.faehrt(weg.kennung()), "ausserhalb des Standes: Abbruch");
    }

    // --- Befund 3: Pferd - Windladung, Stoss und Traenke ---------------------------------

    @Test
    @DisplayName("3 - die eigene Windladung bricht das Pferderennen ab; Stoss und Trank"
            + " erreichen das Leihpferd nicht")
    void pferdBleibtGleich() {
        Aufbau a = new Aufbau();
        Flieger reiter = a.flieger(1, 203.5, -59, 3.5);
        a.leitung.starte(reiter.spieler(), "koppel");
        assertTrue(a.leitung.faehrt(reiter.kennung()));
        a.leitung.brecheLaufAb(reiter.spieler(), Rennleitung.Abbruch.SCHWUNG);
        assertFalse(a.leitung.faehrt(reiter.kennung()), "Windladung im Sattel");

        // Ein Dritter schleudert das Leihpferd: Der Stoss faellt aus, das Rennen bleibt.
        Flieger zweiter = a.flieger(2, 203.5, -59, 3.5);
        a.leitung.starte(zweiter.spieler(), "koppel");
        Entity pferd = a.pferde.getLast();
        io.papermc.paper.event.entity.EntityKnockbackEvent stoss =
                new io.papermc.paper.event.entity.EntityKnockbackEvent(pferd,
                        io.papermc.paper.event.entity.EntityKnockbackEvent.Cause.EXPLOSION,
                        new org.bukkit.util.Vector(3, 1, 0));
        zustellen(stoss, a.leitung, a.leihgaben);
        assertTrue(stoss.isCancelled(), "kein Explosionsstoss am Leihpferd");
        assertTrue(a.leitung.faehrt(zweiter.kennung()), "und kein Abbruch durch Dritte");

        org.bukkit.event.entity.EntityPotionEffectEvent trank =
                new org.bukkit.event.entity.EntityPotionEffectEvent((LivingEntity) pferd,
                        null, null, null,
                        org.bukkit.event.entity.EntityPotionEffectEvent.Cause.POTION_SPLASH,
                        org.bukkit.event.entity.EntityPotionEffectEvent.Action.ADDED, false);
        zustellen(trank, a.leihgaben);
        assertTrue(trank.isCancelled(), "kein Trank am Leihpferd");

        org.bukkit.event.entity.EntityPotionEffectEvent fremd =
                new org.bukkit.event.entity.EntityPotionEffectEvent(pferd(false),
                        null, null, null,
                        org.bukkit.event.entity.EntityPotionEffectEvent.Cause.POTION_SPLASH,
                        org.bukkit.event.entity.EntityPotionEffectEvent.Action.ADDED, false);
        zustellen(fremd, a.leihgaben);
        assertFalse(fremd.isCancelled(), "ein eigenes Pferd darf trinken");
    }

    // --- Befund 6: das bestromte Regal ----------------------------------------------------

    @Test
    @DisplayName("6 - mit einer Leihgabe in der Schnellleiste nimmt kein Block etwas an,"
            + " auch wenn die Hand etwas anderes haelt")
    void regalTauschtKeineLeihgabe() {
        Aufbau a = new Aufbau();
        Flieger schuetze = a.flieger(1, 302.5, -59, 2.5);
        schuetze.inhalt[0] = new Wesenprobe.Probestapel(Material.STONE);
        schuetze.inhalt[1] = Wesenprobe.Probestapel.leihgabe(Material.BOW);
        Block regal = block();
        PlayerInteractEvent klick = new PlayerInteractEvent(schuetze.spieler(),
                Action.RIGHT_CLICK_BLOCK, schuetze.inhalt[0], regal, BlockFace.NORTH,
                EquipmentSlot.HAND);
        zustellen(klick, a.leihgaben);
        assertEquals(Event.Result.DENY, klick.useInteractedBlock());

        Flieger ohne = a.flieger(2, 302.5, -59, 2.5);
        ohne.inhalt[0] = new Wesenprobe.Probestapel(Material.STONE);
        PlayerInteractEvent frei = new PlayerInteractEvent(ohne.spieler(),
                Action.RIGHT_CLICK_BLOCK, ohne.inhalt[0], regal, BlockFace.NORTH,
                EquipmentSlot.HAND);
        zustellen(frei, a.leihgaben);
        assertEquals(Event.Result.ALLOW, frei.useInteractedBlock(), "ohne Leihgabe frei");
    }

    private static Block block() {
        return (Block) Proxy.newProxyInstance(LeihrennenTest.class.getClassLoader(),
                new Class<?>[] {Block.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getType" -> Material.STONE;
                    case "hashCode" -> 7;
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    case "toString" -> "Regalprobe";
                    default -> throw new UnsupportedOperationException(
                            "Block." + methode.getName());
                });
    }

    // --- Befund 7: Landeregel ------------------------------------------------------------

    @Test
    @DisplayName("7 - im Ringflug aufsteigen ist eine Landung")
    void ringflugImFahrzeug() {
        Aufbau a = new Aufbau();
        Flieger f = a.inDerLuft(1);
        f.imFahrzeug = true;
        a.leitung.schlag();
        assertFalse(a.leitung.faehrt(f.kennung()), "als Passagier gibt es keinen Gleitflug");
        // Ein Reittier kann fliegen (Glueckshast) - ohne Elytra in der Luft wird abgesetzt.
        abgesetzt(f);
    }

    @Test
    @DisplayName("7 - am Boden ist, wer klettert oder auf festem Grund steht - auch wenn sein"
            + " Spiel etwas anderes meldet")
    void landeregelServerseitig() throws Exception {
        // Ueber die Reflexion, damit die Probe auch am alten Code uebersetzt und dort
        // scheitert, statt die ganze Datei mitzureissen.
        Method regel = Rennleitung.class.getDeclaredMethod("amBoden", boolean.class,
                boolean.class, boolean.class);
        regel.setAccessible(true);
        assertTrue((Boolean) regel.invoke(null, false, true, false), "Leiter oder Ranke");
        assertTrue((Boolean) regel.invoke(null, false, false, true),
                "fester Block unter den Fuessen");
        assertTrue((Boolean) regel.invoke(null, true, false, false), "das Spiel meldet Boden");
        assertFalse((Boolean) regel.invoke(null, false, false, false), "in der Luft");
    }

    // --- Befund 8: nur der Leihbogen zaehlt ----------------------------------------------

    @Test
    @DisplayName("8 - am Stand schiesst nur der Leihbogen; der Leihpfeil kommt in keine"
            + " Armbrust")
    void nurDerLeihbogen() {
        Aufbau a = new Aufbau();
        Flieger schuetze = a.flieger(1, 302.5, -59, 2.5);
        a.leitung.starte(schuetze.spieler(), "schiessstand");
        a.millis.set(4_000L);
        a.leitung.schlag();
        assertTrue(a.leitung.faehrt(schuetze.kennung()));

        org.bukkit.event.entity.EntityShootBowEvent eigener =
                new org.bukkit.event.entity.EntityShootBowEvent(schuetze.spieler(),
                        new Wesenprobe.Probestapel(Material.CROSSBOW),
                        Wesenprobe.Probestapel.leihgabe(Material.ARROW), pfeil(),
                        EquipmentSlot.HAND, 1f, true);
        zustellen(eigener, a.leitung);
        assertTrue(eigener.isCancelled(), "die eigene Armbrust zaehlt nicht");

        org.bukkit.event.entity.EntityShootBowEvent leih =
                new org.bukkit.event.entity.EntityShootBowEvent(schuetze.spieler(),
                        Wesenprobe.Probestapel.leihgabe(Material.BOW),
                        Wesenprobe.Probestapel.leihgabe(Material.ARROW), pfeil(),
                        EquipmentSlot.HAND, 1f, false);
        zustellen(leih, a.leitung);
        assertFalse(leih.isCancelled(), "der Leihbogen schiesst");

        Flieger lader = a.flieger(2, 302.5, -59, 2.5);
        lader.inhalt[5] = Wesenprobe.Probestapel.leihgabe(Material.ARROW);
        io.papermc.paper.event.entity.EntityLoadCrossbowEvent laden =
                new io.papermc.paper.event.entity.EntityLoadCrossbowEvent(lader.spieler(),
                        new Wesenprobe.Probestapel(Material.CROSSBOW), EquipmentSlot.HAND);
        zustellen(laden, a.leihgaben);
        assertTrue(laden.isCancelled(), "der Leihpfeil gehoert in keine eigene Armbrust");

        Flieger frei = a.flieger(3, 0.5, -59, 0.5);
        frei.inhalt[5] = new Wesenprobe.Probestapel(Material.ARROW, 16);
        io.papermc.paper.event.entity.EntityLoadCrossbowEvent eigenesLaden =
                new io.papermc.paper.event.entity.EntityLoadCrossbowEvent(frei.spieler(),
                        new Wesenprobe.Probestapel(Material.CROSSBOW), EquipmentSlot.HAND);
        zustellen(eigenesLaden, a.leihgaben);
        assertFalse(eigenesLaden.isCancelled(), "eigene Pfeile laedt jeder");
    }

    // --- Ringflug mit Etappen [06.12.2026] ------------------------------------------------

    /** Ein Schritt, wie der Server ihn meldet - am Ende steht der Flieger am Ziel des Schrittes. */
    private static org.bukkit.event.player.PlayerMoveEvent schritt(Aufbau a, Flieger f,
            double x, double y, double z) {
        Location von = f.ort[0].clone();
        Location zu = new Location(a.welt, x, y, z);
        org.bukkit.event.player.PlayerMoveEvent ereignis =
                new org.bukkit.event.player.PlayerMoveEvent(f.spieler(), von, zu);
        zustellen(ereignis, a.leitung);
        f.ort[0] = ereignis.getTo().clone();
        return ereignis;
    }

    @Test
    @DisplayName("Ringflug: Landung nach dem Ring - zurueck an seinen Punkt, Fallhoehe 0, im"
            + " naechsten Takt gleitet er weiter; die Zeit laeuft")
    void landungSetztZurueck() {
        Aufbau a = new Aufbau();
        Flieger f = a.flieger(1, 2.5, -19, 2.5);
        a.leitung.starte(f.spieler(), "ringflug");
        f.gleitet = true;
        a.millis.set(1_000L);
        schritt(a, f, 10.5, -21, 2.5);
        a.millis.set(2_000L);
        schritt(a, f, 25.5, -22, 2.5);
        assertFalse(f.geschoben.isEmpty(), "der Schubring hat geschoben");
        f.gleitet = false;
        f.amBoden = true;
        a.millis.set(3_000L);
        org.bukkit.event.player.PlayerMoveEvent landung = schritt(a, f, 40.5, -59, 2.5);
        assertTrue(a.leitung.faehrt(f.kennung()), "eine Landung ist kein Ende mehr");
        assertEquals(20.5, landung.getTo().getX(), 1e-9);
        assertEquals(-22.0, landung.getTo().getY(), 1e-9);
        assertTrue(f.fallhoehe.contains(0f), "ohne Fallhoehe");
        // Der Server meldet unseren Teleport - er bricht nichts ab.
        zustellen(new PlayerTeleportEvent(f.spieler(), new Location(a.welt, 40.5, -59, 2.5),
                landung.getTo().clone()), a.leitung);
        assertTrue(a.leitung.faehrt(f.kennung()));
        f.amBoden = false;
        a.leitung.schlag();
        assertTrue(f.gleitet, "im naechsten Takt gleitet er wieder");
        assertTrue(f.tempo.getX() > 0.5, "mit einem Anfangsschub nach Osten (Blick 270)");
        assertTrue(Sprachprobe.nurText(a.leitung.handbalken(f.kennung(), 4_000L))
                .contains("Ring 1 von 1"), "der Ring bleibt geschafft: "
                + Sprachprobe.nurText(a.leitung.handbalken(f.kennung(), 4_000L)));
    }

    @Test
    @DisplayName("Ringflug: Landung vor dem ersten Punkt - zurueck an den Start, der Lauf"
            + " beginnt neu")
    void landungVorDemErstenRing() {
        Aufbau a = new Aufbau();
        Flieger f = a.flieger(1, 2.5, -19, 2.5);
        a.leitung.starte(f.spieler(), "ringflug");
        schritt(a, f, 10.5, -30, 2.5);
        f.amBoden = true;
        org.bukkit.event.player.PlayerMoveEvent landung = schritt(a, f, 12.5, -59, 2.5);
        assertTrue(a.leitung.faehrt(f.kennung()));
        assertEquals(2.5, landung.getTo().getX(), 1e-9, "an den Ort des Starts");
        assertEquals(-19.0, landung.getTo().getY(), 1e-9);
    }

    /** Die F-Taste - im Gleitflug ein Schub. */
    private static void drueckeF(Aufbau a, Flieger f) {
        zustellen(new org.bukkit.event.player.PlayerSwapHandItemsEvent(f.spieler(), null, null),
                a.leihgaben, a.leitung);
    }

    private static String balken(Aufbau a, Flieger f, long jetzt) {
        return Sprachprobe.nurText(a.leitung.handbalken(f.kennung(), jetzt));
    }

    @Test
    @DisplayName("Ringflug: eine Landung gibt die F-Schuebe zurueck, die seit dem Ring verbraucht"
            + " sind - so viele wie beim Passieren, nicht mehr [06.12.2026]")
    void landungGibtSchuebeZurueck() {
        int voll = Rennwerte.Flug.VORGABE.schuebe();
        Aufbau a = new Aufbau();
        Flieger f = a.flieger(1, 2.5, -19, 2.5);
        a.leitung.starte(f.spieler(), "ringflug");
        f.gleitet = true;
        a.millis.set(1_000L);
        schritt(a, f, 10.5, -21, 2.5);
        drueckeF(a, f);
        a.millis.set(2_000L);
        // Der Ring mit Ruecksetzpunkt - jetzt hat er einen Schub weniger als voll.
        schritt(a, f, 25.5, -22, 2.5);
        for (int schub = 1; schub < voll; schub++) {
            drueckeF(a, f);
        }
        assertTrue(balken(a, f, 2_500L).contains("F-Schub: 0"), balken(a, f, 2_500L));
        f.gleitet = false;
        f.amBoden = true;
        a.millis.set(3_000L);
        schritt(a, f, 40.5, -59, 2.5);
        assertTrue(a.leitung.faehrt(f.kennung()));
        assertTrue(balken(a, f, 3_000L).contains("F-Schub: " + (voll - 1)),
                "die Schuebe wie am Ring: " + balken(a, f, 3_000L));

        // Noch einmal abstuerzen, ohne zu schieben: kein Gewinn.
        f.amBoden = false;
        a.leitung.schlag();
        assertTrue(f.gleitet);
        f.gleitet = false;
        f.amBoden = true;
        a.millis.set(4_000L);
        schritt(a, f, 40.5, -59, 2.5);
        assertTrue(balken(a, f, 4_000L).contains("F-Schub: " + (voll - 1)),
                balken(a, f, 4_000L));

        // Und genau so viele lassen sich wieder verbrauchen.
        f.amBoden = false;
        a.leitung.schlag();
        int vorher = f.geschoben.size();
        for (int schub = 0; schub < voll; schub++) {
            drueckeF(a, f);
        }
        assertEquals(voll - 1, f.geschoben.size() - vorher, "nur die vom Ring");
    }

    @Test
    @DisplayName("Ringflug: Landung vor dem ersten Punkt - die F-Schuebe sind wieder voll")
    void landungVorDemErstenRingFuelltSchuebe() {
        int voll = Rennwerte.Flug.VORGABE.schuebe();
        Aufbau a = new Aufbau();
        Flieger f = a.flieger(1, 2.5, -19, 2.5);
        a.leitung.starte(f.spieler(), "ringflug");
        f.gleitet = true;
        schritt(a, f, 10.5, -30, 2.5);
        drueckeF(a, f);
        drueckeF(a, f);
        assertTrue(balken(a, f, 0L).contains("F-Schub: " + (voll - 2)), balken(a, f, 0L));
        f.gleitet = false;
        f.amBoden = true;
        schritt(a, f, 12.5, -59, 2.5);
        f.amBoden = false;
        f.gleitet = true;
        schritt(a, f, 10.5, -21, 2.5);
        assertTrue(balken(a, f, 0L).contains("F-Schub: " + voll), balken(a, f, 0L));
    }

    @Test
    @DisplayName("Ringflug: F im Gleitflug ist ein Schub statt eines Tauschs - begrenzt; am"
            + " Boden bleibt F ein Tausch")
    void schubMitF() {
        Aufbau a = new Aufbau();
        Flieger f = a.inDerLuft(1);
        org.bukkit.event.player.PlayerSwapHandItemsEvent amBoden =
                new org.bukkit.event.player.PlayerSwapHandItemsEvent(f.spieler(), null, null);
        zustellen(amBoden, a.leihgaben, a.leitung);
        assertFalse(amBoden.isCancelled(), "ohne Gleitflug ein gewoehnlicher Tausch");
        f.gleitet = true;
        for (int schub = 0; schub < 4; schub++) {
            org.bukkit.event.player.PlayerSwapHandItemsEvent taste =
                    new org.bukkit.event.player.PlayerSwapHandItemsEvent(f.spieler(), null,
                            null);
            zustellen(taste, a.leihgaben, a.leitung);
            assertTrue(taste.isCancelled(), "kein Tausch im Gleitflug");
        }
        assertEquals(Rennwerte.Flug.VORGABE.schuebe(), f.geschoben.size(),
                "nur so viele Schuebe, wie die Konfig erlaubt");
        assertEquals(Rennwerte.Flug.VORGABE.schubStaerke(), f.geschoben.getFirst().length(),
                1e-9);
    }

    @Test
    @DisplayName("Ringflug: Aufwind hebt je Takt um die halbe Staerke, nie ueber sie hinaus")
    void aufwindHebt() {
        assertEquals(-0.2, Rennleitung.hebe(-0.5, 0.6), 1e-9);
        assertEquals(0.6, Rennleitung.hebe(0.5, 0.6), 1e-9);
        assertEquals(0.9, Rennleitung.hebe(0.9, 0.6), 1e-9, "schneller bleibt schneller");
    }
}
