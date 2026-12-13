package de.freimarken.paper;

import java.lang.reflect.Proxy;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * Wesen und Gegenstaende fuer die Proben - der Teil der Werkstatt, der nicht Server ist.
 *
 * <p>Gleiche Bauart und gleicher Grundsatz wie {@link Serverprobe} und
 * {@link Spielerprobe}: Beantwortet wird NUR, was gemessen gebraucht wird, und alles
 * andere wirft mit seinem eigenen Namen. Ein stilles {@code null} waere schlimmer - dann
 * liefe die Probe durch einen anderen Zweig und waere gruen, ohne etwas gesehen zu haben.
 *
 * <p><b>Eine eigene Datei und nicht in {@link Serverprobe}</b>: Jene ist der Server, und
 * ein Fisch am Haken gehoert nicht dorthin. Gebraucht wird das hier seit Teil E2, wo vier
 * neue Ereigniszweige Wesen und Gegenstaende lesen.
 *
 * <p><b>Der Gegenstandsstapel ist eine Unterklasse und kein Stellvertreter</b>, und das
 * ist gemessen und nicht gewaehlt: {@code ItemStack} ist eine KLASSE, also kann kein
 * Proxy darauf entstehen - und {@code new ItemStack(Material)} wirft ohne laufenden
 * Server, weil es ueber {@code Material.asItemType} in die Registry greift
 * ({@code ExceptionInInitializerError}). Was ohne Server geht, ist allein der
 * {@code protected ItemStack()} einer Unterklasse; die traegt dann kein Material, und
 * darum beantwortet diese hier {@code getType} selbst.
 */
final class Wesenprobe {

    private Wesenprobe() {
    }

    /**
     * Ein Gegenstandsstapel, der nur seine Art kennt.
     *
     * <p>Mehr braucht kein Zweig dieses Projekts: Der Fischzug liest die ART des Fangs,
     * und daran haengt der Lohnsatz.
     */
    static final class Probestapel extends ItemStack {

        private final Material art;

        /**
         * Die Menge, selbst gehalten.
         *
         * <p>Gemessen und nicht gewaehlt: {@code ItemStack.setAmount} wirft ohne
         * laufenden Server eine NullPointerException - sein {@code craftDelegate} ist
         * null. Ein Zweig, der Stuecke aus der Hand nimmt, waere damit nicht pruefbar;
         * also haelt dieser Stapel seine Menge selbst.
         */
        private int menge;

        Probestapel(Material art) {
            this(art, 1);
        }

        Probestapel(Material art, int menge) {
            this(art, menge, false);
        }

        /**
         * Ob dieser Stapel die Marke der Leihgaben traegt [06.12.2026]. Ohne laufenden
         * Server gibt es keinen Bauplan, also auch keine Marke darin - dieser Stapel
         * beantwortet {@code hasItemMeta} und {@code getItemMeta} darum selbst.
         */
        private final boolean markiert;

        private Probestapel(Material art, int menge, boolean markiert) {
            this.art = art;
            this.menge = menge;
            this.markiert = markiert;
        }

        /** Ein Stueck mit der Marke der Leihgaben - Leihbogen, Leihpfeil, Leih-Elytra. */
        static Probestapel leihgabe(Material art) {
            return new Probestapel(art, 1, true);
        }

        boolean markiert() {
            return markiert;
        }

        /**
         * Leer ist Luft oder kein Stueck - gemessen und nicht gewaehlt: Das echte
         * {@code isEmpty} geht ueber den Bauplan und wirft ohne Server.
         */
        @Override
        public boolean isEmpty() {
            return art == Material.AIR || menge < 1;
        }

        @Override
        public boolean hasItemMeta() {
            return markiert;
        }

        /** Nur fuer den markierten Stapel - ein Bauplan, dessen Datenbehaelter die Marke hat. */
        @Override
        public org.bukkit.inventory.meta.ItemMeta getItemMeta() {
            if (!markiert) {
                throw new UnsupportedOperationException("Probestapel ohne Marke hat keinen"
                        + " Bauplan - frag erst hasItemMeta.");
            }
            org.bukkit.persistence.PersistentDataContainer daten =
                    mitMarke(org.bukkit.persistence.PersistentDataContainer.class);
            return (org.bukkit.inventory.meta.ItemMeta) Proxy.newProxyInstance(
                    Wesenprobe.class.getClassLoader(),
                    new Class<?>[] {org.bukkit.inventory.meta.ItemMeta.class},
                    (eigen, methode, werte) -> switch (methode.getName()) {
                        case "getPersistentDataContainer" -> daten;
                        case "toString" -> "Bauplanprobe mit Marke";
                        case "hashCode" -> 1;
                        case "equals" -> eigen == (werte == null ? null : werte[0]);
                        default -> throw new UnsupportedOperationException(
                                "Wesenprobe beantwortet ItemMeta." + methode.getName()
                                        + " nicht");
                    });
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
            this.menge = andere;
        }

        /**
         * Ein Abbild - gemessen und nicht gewaehlt.
         *
         * <p>{@code ItemStack.clone()} legt ohne laufenden Server keinen brauchbaren
         * Stapel vor: Es kopiert seinen Bauplan mit, und der ist hier keiner. Der
         * Rueckweg der Freien Truhe leitet JEDEN Stapel aus einem vorhandenen ab - ohne
         * diese Antwort laeuft kein Zweig, der etwas zurueckgibt.
         */
        @Override
        public Probestapel clone() {
            return new Probestapel(art, menge, markiert);
        }

        /**
         * Vierundsechzig - die Zahl, die die Probe selbst mitgibt.
         *
         * <p>Die echte kommt aus der Registry und wirft ohne Server. Gebraucht wird sie,
         * wo ein Zweig Stuecke in Stapel teilt; welche Zahl dort steht, darf die Probe
         * entscheiden, solange sie es sagt.
         */
        @Override
        public int getMaxStackSize() {
            return 64;
        }

        @Override
        public String toString() {
            return "Probestapel " + menge + " x " + art + (markiert ? " (Leihgabe)" : "");
        }
    }

    /**
     * Ein Datenbehaelter, der nur die Marke der Leihgaben kennt - fuer Stapel, Pferd und
     * Pfeil [06.12.2026]. {@code has} antwortet fuer jede Frage nach {@link Leihgaben#MARKE}
     * mit ja, fuer jede andere mit nein.
     */
    static <T> T mitMarke(Class<T> art) {
        return art.cast(Proxy.newProxyInstance(Wesenprobe.class.getClassLoader(),
                new Class<?>[] {art},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "has" -> Leihgaben.MARKE.equals(werte[0]);
                    case "toString" -> "Datenbehaelter mit Marke";
                    case "hashCode" -> 2;
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Wesenprobe beantwortet PersistentDataContainer."
                                    + methode.getName() + " nicht");
                }));
    }

    /**
     * Ein Gegenstand am Boden - das, was beim Angeln aus dem Wasser kommt.
     *
     * <p><b>Der Stapel ist seit dem 18.11.2026 TAUSCHBAR</b>, und das ist die ganze
     * Sache der {@link Angelwache}: Sie ersetzt den Fang mit {@code setItemStack}. Ohne
     * diese Antwort warf der Stellvertreter mit seiner eigenen Meldung - richtig, aber
     * dann liesse sich der Zweig nicht durchlaufen. Was gesetzt wurde, gibt
     * {@code getItemStack} danach zurueck; so sieht eine Probe, WAS im Netz liegt.
     */
    static Item gegenstand(Material art) {
        ItemStack[] stapel = {new Probestapel(art)};
        return (Item) Proxy.newProxyInstance(Wesenprobe.class.getClassLoader(),
                new Class<?>[] {Item.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getItemStack" -> stapel[0];
                    case "setItemStack" -> {
                        stapel[0] = (ItemStack) werte[0];
                        yield null;
                    }
                    case "getType" -> EntityType.ITEM;
                    case "toString" -> "Gegenstandsprobe " + art;
                    case "hashCode" -> art.hashCode();
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Wesenprobe beantwortet Item." + methode.getName()
                                    + " nicht. Der Zweig, den du gerade durchlaeufst,"
                                    + " braucht sie - also gehoert sie hierher, mit einer"
                                    + " Antwort, die die Probe selbst mitgibt.");
                });
    }

    /**
     * Ein Wesen am Haken - fuer den Fall, der KEIN Fang ist.
     *
     * <p>Gebraucht, weil {@code PlayerFishEvent.getCaught()} eine {@code Entity} liefert
     * und nicht einen Gegenstand: Ein gehakter Tintenfisch kommt genauso herein, und ein
     * Zweig, der darauf castet, wirft.
     */
    static Entity wesenAmHaken() {
        return (Entity) Proxy.newProxyInstance(Wesenprobe.class.getClassLoader(),
                new Class<?>[] {Entity.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getType" -> EntityType.SQUID;
                    case "toString" -> "Wesenprobe am Haken";
                    case "hashCode" -> 4711;
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Wesenprobe beantwortet Entity." + methode.getName()
                                    + " nicht");
                });
    }

    /**
     * Ein Wesen MIT Inventar - eine Kisten-Lore, ein Truhenboot.
     *
     * <p>Das Merkmal, an dem {@code Schutzwache.tatAmWesen} einen Behaelter erkennt, und
     * dasselbe, an dem {@code gehoertZumGrundstueck} ein Wesen ueberhaupt festhaelt. Es
     * beantwortet keine Inventarmethode: Gefragt ist nur, OB es eines hat.
     */
    static Entity mitInventar() {
        return (Entity) Proxy.newProxyInstance(Wesenprobe.class.getClassLoader(),
                new Class<?>[] {Entity.class, InventoryHolder.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getType" -> EntityType.CHEST_MINECART;
                    case "toString" -> "Wesenprobe mit Inventar";
                    case "hashCode" -> 4712;
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Wesenprobe beantwortet an einem Behaelterwesen "
                                    + methode.getName() + " nicht - es ist nur fuer die"
                                    + " Frage da, OB es ein Inventar hat");
                });
    }

    /**
     * Ein Wesen OHNE Inventar - ein Ruestungsstaender, ein Bilderrahmen, ein Tier.
     *
     * <p>Die Gegenprobe zu {@link #mitInventar}: Ohne sie waere jede Probe, die BEHAELTER
     * erwartet, auch mit einer Methode gruen, die immer BEHAELTER sagt.
     */
    static Entity schlicht() {
        return (Entity) Proxy.newProxyInstance(Wesenprobe.class.getClassLoader(),
                new Class<?>[] {Entity.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getType" -> EntityType.ARMOR_STAND;
                    case "toString" -> "Wesenprobe schlicht";
                    case "hashCode" -> 4713;
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Wesenprobe beantwortet an einem schlichten Wesen "
                                    + methode.getName() + " nicht");
                });
    }

    /**
     * Die Angel im Wasser.
     *
     * @param imOffenenWasser was {@code isInOpenWater} sagt - daran haengt, ob ein
     *                        Ein-Block-Loch zahlt
     */
    static FishHook angel(boolean imOffenenWasser) {
        return (FishHook) Proxy.newProxyInstance(Wesenprobe.class.getClassLoader(),
                new Class<?>[] {FishHook.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "isInOpenWater" -> imOffenenWasser;
                    case "getType" -> EntityType.FISHING_BOBBER;
                    case "toString" -> "Angelprobe offen=" + imOffenenWasser;
                    case "hashCode" -> Boolean.hashCode(imOffenenWasser);
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Wesenprobe beantwortet FishHook." + methode.getName()
                                    + " nicht");
                });
    }

    /**
     * Ein lebendes Wesen mit Art, Toeter und Entstehungsgrund.
     *
     * @param art    die Wesensart - sie wird zum Namen in der Lohnliste
     * @param toeter wer es erschlagen hat, oder {@code null} fuer Fall, Lava und
     *               Ersticken
     * @param grund  woraus es entstanden ist, oder {@code null} - daran haengt, ob es
     *               ueberhaupt zahlt
     */
    static LivingEntity wesen(EntityType art, Player toeter,
                              CreatureSpawnEvent.SpawnReason grund) {
        return haustier(art, toeter, grund, "");
    }

    /**
     * Die Marken eines Wesens [Q45]: leer - ausser bei den Merkmalen {@code elite:<faktor>}
     * (besonderer Mob) und {@code boss} (Gegner). Nur has und get, alles andere wirft.
     */
    static org.bukkit.persistence.PersistentDataContainer marken(String merkmal) {
        java.util.Map<org.bukkit.NamespacedKey, Object> werte = new java.util.HashMap<>();
        if (merkmal.startsWith("elite:")) {
            werte.put(Gegnermarke.ELITE, "moosling");
            werte.put(Gegnermarke.FAKTOR, Integer.parseInt(merkmal.substring(6)));
        } else if (merkmal.equals("boss")) {
            werte.put(Gegnermarke.GEGNER, "grauschatten:probe");
        }
        return (org.bukkit.persistence.PersistentDataContainer) Proxy.newProxyInstance(
                Wesenprobe.class.getClassLoader(),
                new Class<?>[] {org.bukkit.persistence.PersistentDataContainer.class},
                (eigen, methode, a) -> switch (methode.getName()) {
                    case "has" -> werte.containsKey(a[0]);
                    case "get" -> werte.get(a[0]);
                    default -> throw new UnsupportedOperationException(
                            "Wesenprobe beantwortet PersistentDataContainer."
                                    + methode.getName() + " nicht");
                });
    }

    /**
     * Ein Wesen mit EINEM Haustier-Merkmal [J4]: {@code zahm} (ein Tameable, gezaehmt),
     * {@code name} (traegt einen Namen), {@code leine} (angeleint) - oder {@code ""} fuer
     * keines. Sonst gleich: So unterscheidet sich das Gegenbeispiel nur im Merkmal.
     */
    static LivingEntity haustier(EntityType art, Player toeter,
                                 CreatureSpawnEvent.SpawnReason grund, String merkmal) {
        UUID kennung = UUID.randomUUID();
        Class<?>[] arten = merkmal.equals("zahm")
                ? new Class<?>[] {LivingEntity.class, org.bukkit.entity.Tameable.class}
                : new Class<?>[] {LivingEntity.class};
        return (LivingEntity) Proxy.newProxyInstance(Wesenprobe.class.getClassLoader(),
                arten,
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getType" -> art;
                    case "getKiller" -> toeter;
                    case "getEntitySpawnReason" -> grund;
                    case "customName" -> merkmal.equals("name") || merkmal.startsWith("elite:")
                            ? net.kyori.adventure.text.Component.text("Bello") : null;
                    case "isLeashed" -> merkmal.equals("leine");
                    case "isTamed" -> merkmal.equals("zahm");
                    case "getPersistentDataContainer" -> marken(merkmal);
                    case "getUniqueId" -> kennung;
                    case "getName" -> art.name();
                    case "toString" -> "Wesenprobe " + art;
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Wesenprobe beantwortet LivingEntity." + methode.getName()
                                    + " nicht. Der Zweig, den du gerade durchlaeufst,"
                                    + " braucht sie - also gehoert sie hierher.");
                });
    }
}
