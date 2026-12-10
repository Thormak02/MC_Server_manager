package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.Horse;
import org.bukkit.inventory.HorseInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Pferdekosmetik [09.12.2026, C14]: Decke (nur Leder) und Namensfarbe des eigenen Pferdes. */
class PferdekosmetikBahnCTest {

    /** Ein Stapel ohne Server, mit eigenem Bauplan. */
    private static final class Stapel extends ItemStack {
        private final Material art;
        private final ItemMeta bauplan;
        int gefragt;

        Stapel(Material art, ItemMeta bauplan) {
            this.art = art;
            this.bauplan = bauplan;
        }

        @Override
        public Material getType() {
            return art;
        }

        @Override
        public ItemMeta getItemMeta() {
            gefragt++;
            return bauplan;
        }

        @Override
        public boolean setItemMeta(ItemMeta neu) {
            return true;
        }
    }

    /** Ein Leder-Bauplan, der die gesetzte Farbe mitschreibt. */
    private static LeatherArmorMeta leder(List<Object> farben) {
        return (LeatherArmorMeta) Proxy.newProxyInstance(
                LeatherArmorMeta.class.getClassLoader(), new Class<?>[] {LeatherArmorMeta.class},
                (p, m, a) -> {
                    if (m.getName().equals("setColor")) {
                        farben.add(a[0] == null ? "keine" : a[0]);
                        return null;
                    }
                    throw new UnsupportedOperationException("LeatherArmorMeta." + m.getName());
                });
    }

    /** Ein Pferd mit Ruestung und Namen; schreibt gesetzte Ruestung und Namen mit. */
    private static Horse pferd(ItemStack ruestung, Component name, List<ItemStack> gesetzt,
                               List<Component> namen) {
        HorseInventory inventar = (HorseInventory) Proxy.newProxyInstance(
                HorseInventory.class.getClassLoader(), new Class<?>[] {HorseInventory.class},
                (p, m, a) -> switch (m.getName()) {
                    case "getArmor" -> ruestung;
                    case "setArmor" -> {
                        gesetzt.add((ItemStack) a[0]);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException("HorseInventory."
                            + m.getName());
                });
        return (Horse) Proxy.newProxyInstance(Horse.class.getClassLoader(),
                new Class<?>[] {Horse.class}, (p, m, a) -> switch (m.getName()) {
                    case "getInventory" -> inventar;
                    case "customName" -> {
                        if (a == null || a.length == 0) {
                            yield namen.isEmpty() ? name : namen.get(namen.size() - 1);
                        }
                        namen.add((Component) a[0]);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException("Horse." + m.getName());
                });
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError("nicht gefunden: " + name);
    }

    private static int zaehle(String text, String was) {
        Matcher m = Pattern.compile(Pattern.quote(was)).matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    @Test
    @DisplayName("31qu-15 Decke nur bei Leder: Leder wird gefaerbt und neu angelegt; Eisen bleibt"
            + " unberuehrt; Ablegen setzt die Grundfarbe")
    void deckeNurBeiLeder() {
        Pferdekosmetik.Stand stand = new Pferdekosmetik.Stand(Optional.of("#7b2335"),
                Optional.empty());
        List<Object> farben = new ArrayList<>();
        List<ItemStack> gesetzt = new ArrayList<>();
        Stapel lederdecke = new Stapel(Material.LEATHER_HORSE_ARMOR, leder(farben));
        Pferdekosmetik.trageAuf(pferd(lederdecke, null, gesetzt, new ArrayList<>()), stand);
        assertEquals(List.of(Color.fromRGB(0x7b2335)), farben);
        assertEquals(1, gesetzt.size());

        List<Object> eisenfarben = new ArrayList<>();
        List<ItemStack> eisenGesetzt = new ArrayList<>();
        Stapel eisen = new Stapel(Material.IRON_HORSE_ARMOR, leder(eisenfarben));
        Pferdekosmetik.trageAuf(pferd(eisen, null, eisenGesetzt, new ArrayList<>()), stand);
        assertEquals(List.of(), eisenfarben);
        assertEquals(List.of(), eisenGesetzt);
        assertEquals(0, eisen.gefragt, "Eisen: nicht einmal der Bauplan wird gefragt");

        // Ablegen: derselbe Aufruf mit leerem Stand - zurueck zur Grundfarbe.
        Pferdekosmetik.trageAuf(pferd(lederdecke, null, gesetzt, new ArrayList<>()),
                Pferdekosmetik.Stand.KEINE);
        assertEquals("keine", farben.get(1));
    }

    @Test
    @DisplayName("31qu-16 Namensfarbe: der Name des Pferdes wird gefaerbt (Name und #rrggbb),"
            + " Ablegen nimmt die Farbe; ohne Namen nichts")
    void namensfarbe() {
        List<Component> namen = new ArrayList<>();
        Horse blitz = pferd(null, Component.text("Blitz"), new ArrayList<>(), namen);
        Pferdekosmetik.trageAuf(blitz, new Pferdekosmetik.Stand(Optional.empty(),
                Optional.of("gold")));
        assertEquals(Component.text("Blitz").color(NamedTextColor.GOLD), namen.get(0));
        Pferdekosmetik.trageAuf(blitz, new Pferdekosmetik.Stand(Optional.empty(),
                Optional.of("#9fd3ff")));
        assertEquals("#9fd3ff",
                namen.get(1).color().asHexString().toLowerCase(java.util.Locale.ROOT));
        Pferdekosmetik.trageAuf(blitz, Pferdekosmetik.Stand.KEINE);
        assertNull(namen.get(2).color());

        List<Component> ohne = new ArrayList<>();
        Pferdekosmetik.trageAuf(pferd(null, null, new ArrayList<>(), ohne),
                new Pferdekosmetik.Stand(Optional.empty(), Optional.of("gold")));
        assertEquals(List.of(), ohne);
    }

    @Test
    @DisplayName("31qu-17 Stand aus Auswahl: die angelegten Pferdeposten der Vorgabe; fremde Art"
            + " unter dem Schluessel zaehlt nicht")
    void standAusAuswahl() {
        Kosmetikwerte werte = Kosmetikwerte.VORGABE;
        Pferdekosmetik.Stand stand = Pferdekosmetik.aus(Map.of(
                Kosmetikart.PFERDEDECKE, "pferdedecke-weinrot",
                Kosmetikart.PFERDENAMENSFARBE, "pferdename-gold"), werte, Optional.empty());
        assertEquals(Optional.of("#7b2335"), stand.decke());
        assertEquals(Optional.of("gold"), stand.namensfarbe());
        // Ein Spielerposten anderer Art unter der Pferdeart wirkt nicht.
        Pferdekosmetik.Stand falsch = Pferdekosmetik.aus(Map.of(
                Kosmetikart.PFERDEDECKE, "namensfarbe-gold"), werte, Optional.empty());
        assertEquals(Pferdekosmetik.Stand.KEINE, falsch);
        // Beide Arten gehoeren dem SPIELER - kein Traeger PFERD.
        assertEquals(Kosmetikart.Traeger.SPIELER, Kosmetikart.PFERDEDECKE.traeger());
        assertEquals(Kosmetikart.Traeger.SPIELER, Kosmetikart.PFERDENAMENSFARBE.traeger());
    }

    @Test
    @DisplayName("31qu-18 Unbekannte Farbe: Klage beim Laden; Farbname und #rrggbb gehen")
    void unbekannteFarbe() {
        String klage = Kosmetikliste.imSpielUnbrauchbar(
                new Kosmetikposten.Pferdefarbe(Kosmetikart.PFERDEDECKE, "rosa"));
        assertNotNull(klage);
        assertTrue(klage.contains("rosa"), klage);
        assertNull(Kosmetikliste.imSpielUnbrauchbar(
                new Kosmetikposten.Pferdefarbe(Kosmetikart.PFERDEDECKE, "#7b2335")));
        assertNull(Kosmetikliste.imSpielUnbrauchbar(
                new Kosmetikposten.Pferdefarbe(Kosmetikart.PFERDENAMENSFARBE, "dark_red")));
        // Die Art passt nur zu den zwei Pferdearten.
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikposten.Pferdefarbe(Kosmetikart.CHATFARBE, "gold"));
    }

    @Test
    @DisplayName("31qu-19 Tafel: EINE Methode trageAuf - Erscheinen, Neuzeichnen und Rennpferd"
            + " rufen sie; Anlegen/Ablegen geht ueber Kosmetikstand.erneuere")
    void eineStelle() {
        String wache = quelle("Begleiterwache.java");
        String renn = quelle("Rennleitung.java");
        String stand = quelle("Kosmetikstand.java");
        String plugin = quelle("FreimarkenPlugin.java");
        int definiert = 0;
        for (Path datei : Quellen.alle()) {
            definiert += zaehle(Quellen.text(datei), "static void trageAuf(");
        }
        assertEquals(1, definiert, "trageAuf nur einmal");
        assertEquals(2, zaehle(wache, "Pferdekosmetik.trageAuf("), "rufe und schmuecke");
        int rufe = wache.indexOf("Rufantwort rufe(Player spieler)");
        int erscheint = wache.indexOf("Pferdekosmetik.trageAuf(neu, schmuck);", rufe);
        assertTrue(rufe > 0 && erscheint > rufe, "rufe traegt beim Erscheinen auf");
        assertEquals(1, zaehle(renn, "Pferdekosmetik.trageAuf(pferd, pferdeschmuck.apply("));
        int eineStelle = renn.indexOf(
                "rennpferd.werte(), rennpferd.fell(), rennpferd.abzeichen());");
        int schmuck = renn.indexOf(
                "schmueckeRennpferd(rennpferdWesen, wer.getUniqueId(), eigenes);", eineStelle);
        assertTrue(eineStelle > 0 && schmuck > eineStelle && schmuck - eineStelle < 300,
                "die C10-Stelle schmueckt das Rennpferd");
        int erneuere = stand.indexOf("void erneuere(Player spieler)");
        int neu = stand.indexOf("pferdNeu.accept(wer);", erneuere);
        int naechste = stand.indexOf("int alleErneuern()", erneuere);
        assertTrue(erneuere > 0 && neu > erneuere && neu < naechste,
                "erneuere zeichnet das Pferd neu");
        assertTrue(plugin.contains("kosmetikstand.gibPferdNeu(wer -> {"));
        assertTrue(plugin.contains("wache.schmuecke(wer);"));
        assertTrue(plugin.contains("begleiterwache.gibPferdeschmuck(pferdeschmuck);"));
        assertTrue(plugin.contains("rennleitung.gibPferdeschmuck(pferdeschmuck);"));
    }
}
