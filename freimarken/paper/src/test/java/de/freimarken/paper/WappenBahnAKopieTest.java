package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import de.freimarken.kern.Werkstattregel;
import de.freimarken.kern.Werkstattregel.Stueck;
import de.freimarken.kern.Werkstattregel.Weg;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.CraftingRecipe;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Kopiersperre der Wappenbanner [09.12.2026, A11, geld-3] und das Vergessen der
 * Auftragsentwuerfe beim Verlassen [A11, last-4].
 *
 * <p>Gewoehnliches Banner und Wappenbanner sind aus DEMSELBEN Material und unterscheiden
 * sich nur in der Marke (Lehre unterschied-muss-der-gepruefte-sein). Jede Probe laeuft mit
 * {@code werkstatt.an: false} - die Sperre hat keinen Schalter.
 */
@DisplayName("Wappenbanner - Kopiersperre an Werkbank und Crafter (Bahn A)")
class WappenBahnAKopieTest {

    private static final String WAPPEN = "00000000-0000-0000-0000-00000000000a";

    /** Je Stapel (Identitaet), sonst je Material - ein Rezept legt ein Abbild an. */
    private final Map<ItemStack, Stueck> tafel = new IdentityHashMap<>();
    private final Map<Material, Stueck> nachArt = new HashMap<>();
    private final Map<ItemStack, String> marken = new IdentityHashMap<>();
    private final Map<Material, String> markeNachArt = new HashMap<>();
    private ItemStack[] crafterRaster = new ItemStack[0];
    private final List<Object> gesetzt = new ArrayList<>();
    private Spielerprobe anna;

    private final Werkstattwache.Hand hand = new Werkstattwache.Hand() {
        @Override
        public Stueck lies(ItemStack stueck) {
            if (stueck == null) {
                return Stueck.LEER;
            }
            Stueck gelesen = tafel.get(stueck);
            return gelesen != null ? gelesen
                    : nachArt.getOrDefault(stueck.getType(), Stueck.LEER);
        }

        @Override
        public ItemStack ohneMending(ItemStack stueck) {
            return stueck;
        }

        @Override
        public boolean istMending(Enchantment verzauberung) {
            return false;
        }

        @Override
        public boolean graviert(ItemStack stueck) {
            return false;
        }

        @Override
        public String name(ItemStack stueck) {
            return "";
        }

        @Override
        public String wappenmarke(ItemStack stueck) {
            if (stueck == null) {
                return null;
            }
            return marken.containsKey(stueck) ? marken.get(stueck)
                    : markeNachArt.get(stueck.getType());
        }

        @Override
        public ItemStack[] crafterRaster(Block crafter) {
            return crafterRaster;
        }
    };

    @BeforeEach
    void frisch() {
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(7));
    }

    private Werkstattwache wache() {
        return new Werkstattwache(new Werkstattregel.Werte(false, EnumSet.allOf(Weg.class), ""),
                hand, Sprachprobe.spracheAusDemJar());
    }

    private ItemStack stapel(Material art, String marke) {
        ItemStack stueck = new Wesenprobe.Probestapel(art);
        Stueck wie = new Stueck(art.name().toLowerCase(java.util.Locale.ROOT),
                art == Material.SHIELD, 0, false);
        tafel.put(stueck, wie);
        nachArt.put(art, wie);
        marken.put(stueck, marke);
        markeNachArt.put(art, marke);
        return stueck;
    }

    private ItemStack wappenbanner() {
        return stapel(Material.RED_BANNER, WAPPEN);
    }

    private ItemStack banner() {
        return stapel(Material.RED_BANNER, null);
    }

    @SuppressWarnings("unchecked")
    private static <T> T stell(Class<T> art, Map<String, Function<Object[], Object>> antworten) {
        return (T) Proxy.newProxyInstance(WappenBahnAKopieTest.class.getClassLoader(),
                new Class<?>[] {art}, (eigen, methode, werte) -> {
                    var antwort = antworten.get(methode.getName());
                    if (antwort != null) {
                        return antwort.apply(werte);
                    }
                    return switch (methode.getName()) {
                        case "toString" -> art.getSimpleName() + "-Probe";
                        case "hashCode" -> System.identityHashCode(eigen);
                        case "equals" -> eigen == (werte == null ? null : werte[0]);
                        default -> throw new UnsupportedOperationException(
                                "WappenBahnAKopieTest beantwortet " + art.getSimpleName() + "."
                                        + methode.getName() + " nicht");
                    };
                });
    }

    private PrepareItemCraftEvent werkbank(ItemStack ergebnis, ItemStack... raster) {
        Map<String, Function<Object[], Object>> antworten = new HashMap<>();
        antworten.put("getResult", w -> ergebnis);
        antworten.put("getMatrix", w -> raster);
        antworten.put("setResult", w -> {
            gesetzt.add(w[0] == null ? "leer" : w[0]);
            return null;
        });
        CraftingInventory inventar = stell(CraftingInventory.class, antworten);
        Map<String, Function<Object[], Object>> sicht = new HashMap<>();
        sicht.put("getPlayer", w -> anna.spieler());
        sicht.put("getTopInventory", w -> inventar);
        return new PrepareItemCraftEvent(inventar, stell(InventoryView.class, sicht), false);
    }

    private CrafterCraftEvent crafter(String rezept, ItemStack ergebnis, ItemStack... raster) {
        crafterRaster = raster;
        return new CrafterCraftEvent(stell(Block.class, Map.of()),
                new CraftingRecipe(NamespacedKey.fromString(rezept), ergebnis) {
                }, ergebnis);
    }

    @Test
    @DisplayName("31kb-01 - istWappenbanner: Banner mit Marke ja; Banner ohne Marke, anderes"
            + " Material mit Marke, leere Marke, nichts: nein")
    void istWappenbanner() {
        assertTrue(Wappenbanner.istWappenbanner("red_banner", WAPPEN));
        assertTrue(Wappenbanner.istWappenbanner("black_banner", "x"));
        assertFalse(Wappenbanner.istWappenbanner("red_banner", null));
        assertFalse(Wappenbanner.istWappenbanner("red_banner", " "));
        assertFalse(Wappenbanner.istWappenbanner("shield", WAPPEN));
        assertFalse(Wappenbanner.istWappenbanner("banner_pattern", WAPPEN));
        assertFalse(Wappenbanner.istWappenbanner("", WAPPEN));
        assertFalse(Wappenbanner.istWappenbanner(null, null));
    }

    @Test
    @DisplayName("31kb-02 - Werkbank: Ergebnis Wappenbanner (Kopie) -> leer und Handbalken, auch"
            + " mit werkstatt.an false; ein gewoehnliches Banner bleibt")
    void werkbankKopie() {
        wache().beimBasteln(werkbank(wappenbanner()));
        assertEquals(List.of("leer"), gesetzt);
        assertEquals(List.of("&#e3c57eEin Wappenbanner laesst sich hier nicht kopieren und nicht"
                + " auf einen Schild legen - dein Wappen auf den Schild legt der"
                + " Ruestungsschmied"), anna.handbalkenBild());

        gesetzt.clear();
        tafel.clear();
        marken.clear();
        nachArt.clear();
        markeNachArt.clear();
        ItemStack gewoehnlich = banner();
        wache().beimBasteln(werkbank(gewoehnlich, banner(), banner()));
        assertEquals(List.of(), gesetzt, "ein gewoehnliches Banner kopiert sich weiter");
    }

    @Test
    @DisplayName("31kb-03 - Werkbank: Wappenbanner als Zutat der Schild-Verzierung -> leer;"
            + " gewoehnliches Banner bleibt; Wappenbanner ohne Ergebnis: keine Sperre, kein Satz")
    void werkbankSchild() {
        ItemStack wappen = wappenbanner();
        ItemStack schild = stapel(Material.SHIELD, null);
        wache().beimBasteln(werkbank(schild, wappen, stapel(Material.SHIELD, null)));
        assertEquals(List.of("leer"), gesetzt);

        gesetzt.clear();
        tafel.clear();
        marken.clear();
        nachArt.clear();
        markeNachArt.clear();
        ItemStack einfach = banner();
        ItemStack anderes = stapel(Material.SHIELD, null);
        wache().beimBasteln(werkbank(anderes, einfach, stapel(Material.SHIELD, null)));
        assertEquals(List.of(), gesetzt, "Schild mit gewoehnlichem Banner bleibt");

        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(8));
        anna = bert;
        wache().beimBasteln(werkbank(null, wappenbanner()));
        assertEquals(List.of(), gesetzt, "ohne Ergebnis nichts zu sperren");
        assertEquals(List.of(), bert.handbalkenBild(), "und kein Handbalken");
    }

    @Test
    @DisplayName("31kb-04 - Crafter: Kopie und Schild-Verzierung mit Wappenbanner abgebrochen,"
            + " gewoehnliches Banner bleibt - ohne Schalter")
    void crafterSperre() {
        ItemStack wappen = wappenbanner();
        var kopie = crafter("minecraft:banner_duplicate", wappen);
        wache().beimCrafter(kopie);
        assertTrue(kopie.isCancelled(), "Ergebnis Wappenbanner");

        ItemStack schild = stapel(Material.SHIELD, null);
        var verziert = crafter("minecraft:shield_decoration", schild, wappen,
                stapel(Material.SHIELD, null));
        wache().beimCrafter(verziert);
        assertTrue(verziert.isCancelled(), "Wappenbanner als Zutat");

        tafel.clear();
        marken.clear();
        nachArt.clear();
        markeNachArt.clear();
        ItemStack einfach = banner();
        var gewoehnlich = crafter("minecraft:banner_duplicate", einfach, banner(), banner());
        wache().beimCrafter(gewoehnlich);
        assertFalse(gewoehnlich.isCancelled(), "gewoehnliches Banner");
    }

    @Test
    @DisplayName("31kb-05 - Anschluss: Werkbank und Crafter fragen wappenImRezept zuerst, das"
            + " fragt Wappenbanner.istWappenbanner; die Bukkit-Hand liest die Marke als Text")
    void anschluss() throws Exception {
        String quelle = Files.readString(Path.of("src/main/java/de/freimarken/paper/"
                + "Werkstattwache.java"));
        for (String zuhoerer : List.of("beimBasteln", "beimCrafter")) {
            Matcher rumpf = Pattern.compile("public void " + zuhoerer
                    + "\\([^)]*\\) \\{\\n        if \\(wappenImRezept\\(", Pattern.DOTALL)
                    .matcher(quelle);
            assertTrue(rumpf.find(), zuhoerer + " fragt wappenImRezept nicht zuerst");
        }
        Matcher frage = Pattern.compile("private boolean wappenImRezept\\(.*?\\n    \\}\\n",
                Pattern.DOTALL).matcher(quelle);
        assertTrue(frage.find());
        assertTrue(frage.group().contains("Wappenbanner.istWappenbanner(hand.lies(stueck).art(),"
                + "\n                    hand.wappenmarke(stueck))"), frage.group());
        assertTrue(frage.group().contains("stuecke.add(ergebnis);"), "das Ergebnis");
        assertTrue(frage.group().contains("stuecke.addAll(java.util.Arrays.asList(raster));"),
                "die Zutaten");
        assertTrue(quelle.contains("NamespacedKey.fromString(Wappenbanner.MARKE)"));
        assertTrue(quelle.contains("hand.crafterRaster(ereignis.getBlock())"));
        assertTrue(quelle.contains("ereignis.getInventory().getMatrix()"));
    }

    @Test
    @DisplayName("31kb-06 - Verlassen: die Auftragwache laesst das Menue den Entwurf vergessen")
    void verlassenLeertEntwurf() {
        Auftragsbuch buch = new Auftragsbuch(new SpeicherAuftraege(), new SpeicherKasse(1_000L),
                new Treuhand(new SpeicherKasse(0L)), new Speicherzug(),
                () -> Auftragswerte.VORGABE, () -> 0, Instant::now);
        Auftragmenue menue = new Auftragmenue(buch, new SpeicherAbholfach(), Instant::now,
                b -> b + " M", muster -> new Auftragmenue.Bild("Weizen", "wheat"),
                (wer, satz, e) -> true, klage -> { });
        UUID kennung = anna.kennung();
        UUID andere = Spielerprobe.kennungAus(9);
        assertTrue(menue.wareGewaehlt(kennung, Optional.of("muster-weizen"), (s, e) -> { }));
        assertTrue(menue.wareGewaehlt(andere, Optional.of("muster-weizen"), (s, e) -> { }));
        assertTrue(menue.entwurf(kennung).isPresent());
        new Auftragwache(menue).beimVerlassen(new PlayerQuitEvent(anna.spieler(),
                Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertTrue(menue.entwurf(kennung).isEmpty(), "Annas Entwurf ist weg");
        assertTrue(menue.entwurf(andere).isPresent(), "der fremde bleibt");
    }
}
