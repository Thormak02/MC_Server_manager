package de.freimarken.paper;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Handelskasse;
import de.freimarken.kern.Handelswerte;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Spielerhandel;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Der direkte Handel ohne Server: Befehl, Fenster, Wache, Uebergabe, Rucksack und Kasse sind
 * die echten Klassen, zusammengesetzt wie im Plugin. Zeit und Takte laufen nur, wenn die Probe
 * es sagt.
 *
 * <p>Die Rucksaecke geben wie Bukkit den LEBENDEN Gegenstand heraus.
 */
final class Handelsprobe {

    /** Ein Gegenstand, dessen Merkmal sich aendern laesst - wie die Haltbarkeit bei Mending. */
    static class Stueck extends ItemStack {

        private final Material art;
        private int menge;
        String merkmal = "";
        /** Was unter dem Namen eines Knopfes steht. */
        List<String> zeilen = List.of();

        Stueck(Material art, int menge) {
            this.art = art;
            this.menge = menge;
        }

        @Override
        public Material getType() {
            return art;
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
        public int getMaxStackSize() {
            return art == Material.ENDER_PEARL ? 16 : 64;
        }

        @Override
        public boolean isSimilar(ItemStack anderes) {
            return anderes instanceof Stueck stueck && stueck.art == art
                    && stueck.merkmal.equals(merkmal);
        }

        @Override
        public boolean equals(Object anderes) {
            return anderes instanceof Stueck stueck && isSimilar(stueck)
                    && stueck.menge == menge;
        }

        @Override
        public int hashCode() {
            return art.hashCode();
        }

        @Override
        public Stueck clone() {
            Stueck kopie = new Stueck(art, menge);
            kopie.merkmal = merkmal;
            return kopie;
        }

        @Override
        public String toString() {
            return menge + "x " + art + merkmal;
        }
    }

    final class Handelnder {

        final Spielerprobe probe;
        final ItemStack[] rucksack = new ItemStack[36];
        Inventory fenster;
        ItemStack[] gespeichert;
        boolean tot;
        boolean oeffnetNicht;
        Player siehtNicht;
        ItemStack amZeiger = new Stueck(Material.AIR, 0);
        /** Was er sonst gerade offen hat - das Fenster einer Kiste oder einer Werkbank. */
        final Inventory anderes = kiste(null, 5);
        /** Ob das Setzen des Rucksacks beim naechsten Mal wirft. */
        boolean setzenWirft;
        int jePlatz = 99;

        private Handelnder(String name, int nummer) {
            probe = new Spielerprobe(name, Spielerprobe.kennungAus(nummer));
            PlayerInventory inventar = inventar();
            probe.mitAntworten(Map.of(
                    "getInventory", werte -> inventar,
                    "getOpenInventory", werte -> sicht(),
                    "getItemOnCursor", werte -> amZeiger,
                    "isDead", werte -> tot,
                    "canSee", werte -> werte[0] != siehtNicht,
                    "saveData", werte -> {
                        gespeichert = kopie(rucksack);
                        return null;
                    },
                    "openInventory", werte -> {
                        mitschrift.add(name + " auf");
                        if (oeffnetNicht) {
                            return null;
                        }
                        fenster = (Inventory) werte[0];
                        return sicht();
                    },
                    "closeInventory", werte -> {
                        schliesst();
                        return null;
                    }));
            Serverprobe.anmelden(probe, name);
            alle.add(this);
        }

        UUID kennung() {
            return probe.kennung();
        }

        Player spieler() {
            return probe.spieler();
        }

        Handelnder hat(int platz, Material art, int menge) {
            rucksack[platz] = new Stueck(art, menge);
            return this;
        }

        List<String> inhalt() {
            return Stream.of(rucksack).filter(stueck -> stueck != null && !stueck.isEmpty())
                    .map(String::valueOf).toList();
        }

        /** Was im offenen Fenster auf diesem Fach liegt - als Text. */
        String fach(int nummer) {
            return String.valueOf(fenster.getItem(nummer));
        }

        List<String> zeilen(int nummer) {
            return ((Stueck) fenster.getItem(nummer)).zeilen;
        }

        /** Das Fenster geht zu - von Hand, durch Tod oder durch das Plugin. */
        void schliesst() {
            mitschrift.add(probe.spieler().getName() + " zu");
            if (fenster != null) {
                wache.beimSchliessen(new InventoryCloseEvent(sicht(),
                        InventoryCloseEvent.Reason.PLAYER));
                fenster = null;
            }
        }

        InventoryClickEvent klick(int rohesFach, ClickType art) {
            return new InventoryClickEvent(sicht(), InventoryType.SlotType.CONTAINER, rohesFach,
                    art, InventoryAction.PICKUP_ALL);
        }

        InventoryClickEvent klickt(int rohesFach, ClickType art) {
            InventoryClickEvent ereignis = klick(rohesFach, art);
            wache.beimKlicken(ereignis);
            return ereignis;
        }

        /** Bietet den ganzen Stapel von diesem Platz an. */
        void bietet(int platz) {
            klickt(rohesFachVon(platz), ClickType.LEFT);
        }

        void bestaetigt() {
            klickt(Handelsfach.BESTAETIGEN, ClickType.LEFT);
        }

        InventoryView sicht() {
            return Handelsprobe.sicht(spieler(),
                    fenster != null ? fenster : anderes, spieler().getInventory());
        }

        private PlayerInventory inventar() {
            return stellvertreter(PlayerInventory.class, (methode, werte) -> switch (methode) {
                case "getStorageContents" -> rucksack;
                case "setStorageContents" -> {
                    if (setzenWirft) {
                        setzenWirft = false;
                        throw new IllegalStateException("Rucksack");
                    }
                    System.arraycopy(werte[0], 0, rucksack, 0, rucksack.length);
                    yield null;
                }
                case "getItem" -> rucksack[(int) werte[0]];
                case "firstEmpty" -> Arrays.asList(rucksack).indexOf(null);
                case "getSize" -> rucksack.length;
                case "getMaxStackSize" -> jePlatz;
                default -> throw new UnsupportedOperationException(methode);
            });
        }
    }

    static int rohesFachVon(int platz) {
        return Handelsfach.FAECHER + (platz < 9 ? platz + 27 : platz - 9);
    }

    private final List<Handelnder> alle = new ArrayList<>();
    final List<String> mitschrift = new ArrayList<>();
    final List<LogRecord> protokoll = new ArrayList<>();
    final Kasse kasse;
    final Handelskasse handelskasse;
    final Handelsklaerung klaerung;
    final Handelsfenster fenster;
    final Handelswache wache;
    final Anfragen anfragen = new Anfragen(() -> this.werte.anfrageSekunden());
    final Handelnder anna;
    final Handelnder ben;
    Handelswerte werte = new Handelswerte(true, 10, Handelswerte.UEBERALL, 3L, 60L,
            List.of(1L, 100L));
    long uhr = 1_000L;

    private record Geplant(long takt, Runnable was) { }

    private final List<Geplant> geplant = new ArrayList<>();
    private final Befehlsprobe befehle;
    private long takt;

    Handelsprobe(Kasse kasse) {
        Serverprobe.einmalSetzen();
        Serverprobe.niemandMehrDa();
        this.kasse = kasse;
        Logger logger = schreibtIn(protokoll);
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        handelskasse = new Handelskasse(kasse, new Speicherzug(),
                Handelskasse.Merker.keiner(), Optional.empty());
        klaerung = new Handelsklaerung(handelskasse, Spielername::von, sprache::betrag, logger);
        fenster = new Handelsfenster(new Handelsfenster.Hand() {
            @Override
            public Inventory inventar(InventoryHolder halter, int faecher, Component titel) {
                return kiste(halter, faecher);
            }

            @Override
            public ItemStack knopf(Material art, Component name, List<Component> zeilen) {
                Stueck knopf = new Stueck(art, 1);
                knopf.merkmal = " " + Sprachprobe.bild(name);
                knopf.zeilen = zeilen.stream().map(Sprachprobe::bild).toList();
                return knopf;
            }
        }, this::spieler, sprache, this::plane, () -> uhr);
        wache = new Handelswache(fenster, new Handelsvollzug<>(
                new Handelsgepaeck(this::spieler, () -> werte), handelskasse, klaerung, fenster,
                Spielername::von, sprache::betrag, () -> uhr, logger),
                anfragen, this::plane, () -> uhr);
        befehle = new Befehlsprobe(List.of(new HandelBefehle(anfragen, () -> werte, kasse,
                fenster, sprache, () -> uhr, logger).handel()));
        anna = new Handelnder("Anna", 701);
        ben = new Handelnder("Ben", 702);
        kasse.eroeffne(anna.kennung());
        kasse.eroeffne(ben.kennung());
    }

    /** Ein Merkzettel, der einen Neustart uebersteht - oder eben nicht. */
    static Handelskasse.Merker merker(boolean merkt) {
        return new Handelskasse.Merker() {
            @Override
            public boolean merke(Handelskasse.Fall fall) {
                return merkt;
            }

            @Override
            public boolean vergiss() {
                return true;
            }
        };
    }

    static Logger schreibtIn(List<LogRecord> protokoll) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokoll.add(satz);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return logger;
    }

    /** Ein Dritter auf dem Server. */
    Handelnder dazu(String name, int nummer) {
        return new Handelnder(name, nummer);
    }

    int geplant() {
        return geplant.size();
    }

    void tippt(Handelnder wer, String befehl) {
        try {
            befehle.tippe(befehl, wer.probe);
        } catch (CommandSyntaxException fehler) {
            throw new AssertionError(befehl, fehler);
        }
    }

    /** Anna fragt, Ben nimmt an. Danach ist die erste Sperre vorbei. */
    Handelsprobe offen() {
        tippt(anna, "handel Ben");
        tippt(ben, "handel Anna");
        warte();
        anna.probe.vergessen();
        ben.probe.vergessen();
        return this;
    }

    Spielerhandel<ItemStack> handel() {
        return Handelshalter.von(anna.fenster).orElseThrow().handel();
    }

    /** Beide sehen es sich an und bestaetigen; der naechste Takt uebergibt. */
    void besiegelt() {
        warte();
        anna.bestaetigt();
        ben.bestaetigt();
        takt();
        takt();
    }

    /** Laesst die Sperre nach einer Aenderung ablaufen. */
    void warte() {
        uhr += 3_000_000_000L;
    }

    void takt() {
        takt++;
        List<Geplant> faellig = geplant.stream().filter(tat -> tat.takt() <= takt).toList();
        geplant.removeAll(faellig);
        faellig.forEach(tat -> tat.was().run());
    }

    /** Alles, was es gibt - in beiden Rucksaecken zusammen. */
    int stueck(Material art) {
        return Stream.of(anna, ben).flatMap(wer -> Arrays.stream(wer.rucksack))
                .filter(stueck -> stueck != null && stueck.getType() == art)
                .mapToInt(ItemStack::getAmount).sum();
    }

    List<Long> guthaben() {
        return List.of(kasse.guthaben(anna.kennung()), kasse.guthaben(ben.kennung()));
    }

    private Player spieler(UUID kennung) {
        return alle.stream().filter(wer -> wer.kennung().equals(kennung))
                .map(Handelnder::spieler).findFirst().orElse(null);
    }

    private Runnable plane(long takte, Runnable was) {
        geplant.add(new Geplant(takt + takte, was));
        return () -> { };
    }

    private static ItemStack[] kopie(ItemStack[] plaetze) {
        return Arrays.stream(plaetze).map(stueck -> stueck == null ? null : stueck.clone())
                .toArray(ItemStack[]::new);
    }

    static Inventory kiste(InventoryHolder halter, int faecher) {
        ItemStack[] inhalt = new ItemStack[faecher];
        return stellvertreter(Inventory.class, (methode, werte) -> switch (methode) {
            case "getHolder" -> halter;
            case "getSize" -> faecher;
            case "getType" -> InventoryType.CHEST;
            case "getItem" -> inhalt[(int) werte[0]];
            case "isEmpty" -> Arrays.stream(inhalt).allMatch(stueck -> stueck == null);
            case "setItem" -> {
                inhalt[(int) werte[0]] = (ItemStack) werte[1];
                yield null;
            }
            default -> throw new UnsupportedOperationException(methode);
        });
    }

    static InventoryView sicht(Player wer, Inventory oben, Inventory unten) {
        return stellvertreter(InventoryView.class, (methode, werte) -> switch (methode) {
            case "getPlayer" -> wer;
            case "getTopInventory" -> oben;
            case "getBottomInventory" -> unten;
            case "getType" -> InventoryType.CHEST;
            case "convertSlot" -> (int) werte[0] < oben.getSize() ? werte[0]
                    : (int) werte[0] - oben.getSize();
            case "getInventory" -> (int) werte[0] < oben.getSize() ? oben : unten;
            case "getSlotType" -> InventoryType.SlotType.CONTAINER;
            default -> throw new UnsupportedOperationException(methode);
        });
    }

    private interface Antwort {
        Object auf(String methode, Object[] werte);
    }

    /** Beantwortet, was {@code antwort} kennt; auf alles andere wirft es. */
    private static <T> T stellvertreter(Class<T> art, Antwort antwort) {
        return art.cast(Proxy.newProxyInstance(Handelsprobe.class.getClassLoader(),
                new Class<?>[] {art}, (eigen, methode, werte) -> switch (methode.getName()) {
                    case "toString" -> art.getSimpleName();
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == werte[0];
                    default -> antwort.auf(methode.getName(), werte);
                }));
    }
}
