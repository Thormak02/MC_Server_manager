package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bundesprojektbuch;
import de.freimarken.kern.Bundesprojektwerte;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Kosmetikablage;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.SpeicherBundesprojekte;
import de.freimarken.kern.Zug;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Klick auf den Spendenstock [07.12.2026, B2 F2] am echten Ereignis: Das Fass oeffnet
 * sich NIE - fuer beide Haende, ohne Recht, fuer jeden -, geantwortet wird nur der Haupthand.
 * Dazu die Naht des Gebuehrstands: der Hinweis auf eine hoehere Stufe nur, wenn es eine gibt.
 */
@DisplayName("Spendenstock: der Klick und der Gebuehrstand")
class SpendenstockKlickTest {

    private static <T> T attrappe(Class<T> art, java.lang.reflect.InvocationHandler wer) {
        return art.cast(Proxy.newProxyInstance(SpendenstockKlickTest.class.getClassLoader(),
                new Class<?>[] {art}, wer));
    }

    private static Object standard(Object selbst, java.lang.reflect.Method m, Object[] a) {
        return switch (m.getName()) {
            case "equals" -> selbst == a[0];
            case "hashCode" -> System.identityHashCode(selbst);
            case "toString" -> m.getDeclaringClass().getSimpleName();
            default -> {
                Class<?> r = m.getReturnType();
                if (r == boolean.class) {
                    yield false;
                }
                if (r == int.class) {
                    yield 0;
                }
                if (r == long.class) {
                    yield 0L;
                }
                yield null;
            }
        };
    }

    private static final World ALTFURT = attrappe(World.class, SpendenstockKlickTest::standard);
    private static final World ANDERE = attrappe(World.class, SpendenstockKlickTest::standard);

    private static Block block(World welt, int x, int y, int z) {
        return attrappe(Block.class, (selbst, m, a) -> switch (m.getName()) {
            case "getWorld" -> welt;
            case "getX" -> x;
            case "getY" -> y;
            case "getZ" -> z;
            default -> standard(selbst, m, a);
        });
    }

    private static Player spieler(boolean recht) {
        UUID kennung = UUID.randomUUID();
        return attrappe(Player.class, (selbst, m, a) -> switch (m.getName()) {
            case "hasPermission" -> recht;
            case "getUniqueId" -> kennung;
            default -> standard(selbst, m, a);
        });
    }

    private static Bundesprojektbuch buch() {
        return new Bundesprojektbuch(new SpeicherBundesprojekte(),
                () -> Bundesprojektwerte.VORGABE,
                attrappe(Kasse.class, SpendenstockKlickTest::standard),
                attrappe(Kosmetikablage.class, SpendenstockKlickTest::standard),
                () -> Kosmetikwerte.VORGABE,
                attrappe(Zug.class, SpendenstockKlickTest::standard));
    }

    private static final de.freimarken.kern.Parzelle STADT = new de.freimarken.kern.Parzelle(
            7L, "freimarken:freistaedte", 3, 4, UUID.randomUUID(), java.util.Set.of(),
            400_000L, java.time.Instant.EPOCH, de.freimarken.kern.Art.FREISTADT,
            de.freimarken.kern.Parzelle.KEIN_ELTERNTEIL,
            de.freimarken.kern.Zustand.AKTIV, "annastadt",
            de.freimarken.kern.Parzelle.KEINE_RECHTE, UUID.randomUUID(),
            de.freimarken.kern.Parzelle.KEINE_REGELN, de.freimarken.kern.Parzelle.NIE_BESUCHT);

    private static PlayerInteractEvent klick(Player wer, Block block, EquipmentSlot hand) {
        return new PlayerInteractEvent(wer, Action.RIGHT_CLICK_BLOCK, null, block,
                BlockFace.NORTH, hand);
    }

    @Test
    @DisplayName("Haupthand: abgebrochen, einmal geantwortet; Nebenhand und ohne Recht:"
            + " abgebrochen, still; anderer Block und andere Welt: unberuehrt")
    void klick() {
        List<Player> gerufen = new ArrayList<>();
        Spendenhalle halle = new Spendenhalle(ALTFURT, new Jagdliste.Knopf(-2, -59, -53), 12,
                buch(), Sprachprobe.spracheAusDemJar(), gerufen::add, kennung -> null,
                Logger.getAnonymousLogger(), Clock.systemUTC());
        Block stock = block(ALTFURT, -2, -59, -53);

        Player anna = spieler(true);
        PlayerInteractEvent haupt = klick(anna, stock, EquipmentSlot.HAND);
        halle.beimKlicken(haupt);
        assertEquals(Event.Result.DENY, haupt.useInteractedBlock(), "das Fass bleibt zu");
        assertEquals(List.of(anna), gerufen);

        PlayerInteractEvent neben = klick(anna, stock, EquipmentSlot.OFF_HAND);
        halle.beimKlicken(neben);
        assertEquals(Event.Result.DENY, neben.useInteractedBlock(), "auch die Nebenhand");
        assertEquals(1, gerufen.size(), "die Nebenhand antwortet nicht");

        PlayerInteractEvent ohne = klick(spieler(false), stock, EquipmentSlot.HAND);
        halle.beimKlicken(ohne);
        assertEquals(Event.Result.DENY, ohne.useInteractedBlock(), "auch ohne Recht zu");
        assertEquals(1, gerufen.size(), "ohne Recht keine Knoepfe");

        PlayerInteractEvent daneben = klick(anna, block(ALTFURT, -2, -59, -52),
                EquipmentSlot.HAND);
        halle.beimKlicken(daneben);
        assertNotEquals(Event.Result.DENY, daneben.useInteractedBlock(),
                "ein anderer Block bleibt frei");
        PlayerInteractEvent fremd = klick(anna, block(ANDERE, -2, -59, -53),
                EquipmentSlot.HAND);
        halle.beimKlicken(fremd);
        assertNotEquals(Event.Result.DENY, fremd.useInteractedBlock(),
                "dieselbe Stelle in einer anderen Welt bleibt frei");
        assertEquals(1, gerufen.size());
    }

    @Test
    @DisplayName("Ohne Spendenstock und mit Radius 0: kein Anschluss, kein Takt")
    void ohneStock() {
        Spendenhalle ohne = new Spendenhalle(ALTFURT, null, 12, buch(),
                Sprachprobe.spracheAusDemJar(), wer -> { }, kennung -> null,
                Logger.getAnonymousLogger(), Clock.systemUTC());
        assertFalse(ohne.hatStock());
        assertFalse(ohne.hatBalken());
        Spendenhalle nullRadius = new Spendenhalle(ALTFURT, new Jagdliste.Knopf(0, 0, 0), 0,
                buch(), Sprachprobe.spracheAusDemJar(), wer -> { }, kennung -> null,
                Logger.getAnonymousLogger(), Clock.systemUTC());
        assertTrue(nullRadius.hatStock());
        assertFalse(nullRadius.hatBalken());
    }

    @Test
    @DisplayName("Gebuehrstand: der Hinweis auf eine hoehere Stufe nur, wenn es mehr gibt")
    void gebuehrstand() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        for (boolean mehr : new boolean[] {true, false}) {
            Freistadtbuch.Gebuehrentscheid stand = new Freistadtbuch.Gebuehrentscheid(
                    Freistadtbuch.Gebuehrbescheid.STAND, Optional.of(STADT), 4, 0, 8, mehr);
            String text = Sprachprobe.nurText(net.kyori.adventure.text.Component.join(
                    net.kyori.adventure.text.JoinConfiguration.newlines(),
                    Freistadttext.gebuehrZeilen(sprache, stand, kennung -> "Anna")));
            assertTrue(text.contains("Setzbar von 0 bis 8 Prozent"), text);
            assertEquals(mehr, text.contains("hoehere Ausbaustufe"), text);
        }
    }
}
