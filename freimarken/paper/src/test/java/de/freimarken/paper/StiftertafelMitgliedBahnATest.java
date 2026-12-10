package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Mitgliedsrecht;
import de.freimarken.kern.Mitgliedswerte;
import de.freimarken.kern.SpeicherMitgliedseinstellungen;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Stiftertafel aus /mitglied und beim Abschalten [10.12.2026, A25, Pruefer 23]: die
 * Stufenfrage an EINER Stelle, sofort neu stellen, beende raeumt auf.
 */
@DisplayName("Stiftertafel - /mitglied tafel, Stufen-Satz, erneuern, beende (Bahn A, A25)")
class StiftertafelMitgliedBahnATest {

    private static final Instant BIS = Instant.parse("2027-01-01T00:00:00Z");
    private static final UUID STIFTER = new UUID(0L, 0x51L);
    private static final UUID FOERDERER = new UUID(0L, 0x52L);

    private final SpeicherMitgliedseinstellungen einstellungen =
            new SpeicherMitgliedseinstellungen();
    private final Map<UUID, List<Mitgliedsrecht>> gueltig = new HashMap<>();
    private final Sprache sprache = Sprachprobe.spracheAusDemJar();

    private void stufe(UUID wer, String stufe) {
        gueltig.computeIfAbsent(wer, w -> new ArrayList<>()).add(new Mitgliedsrecht(wer,
                Mitgliedsfrage.VORSILBE + stufe, BIS, "beleg", BIS.minusSeconds(60)));
    }

    private Stiftertafel tafel(World welt) {
        return new Stiftertafel(welt, welt == null ? null : new de.freimarken.kern.Rennstrecke
                .Punkt(0, -60, 0, 0.0F), () -> einstellungen,
                wer -> gueltig.getOrDefault(wer, List.of()), () -> List.of("stifter"), sprache,
                wer -> wer.equals(STIFTER) ? "Sina" : "Fred", Logger.getLogger("A25"),
                Clock.fixed(BIS.minusSeconds(3_600L), ZoneOffset.UTC));
    }

    private static Player spieler(UUID wer) {
        return (Player) Proxy.newProxyInstance(StiftertafelMitgliedBahnATest.class
                .getClassLoader(), new Class<?>[] {Player.class}, (eigen, m, a) ->
                switch (m.getName()) {
                    case "getUniqueId" -> wer;
                    case "hashCode" -> wer.hashCode();
                    case "equals" -> eigen == a[0];
                    default -> null;
                });
    }

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(PlainTextComponentSerializer.plainText().serialize(z))
                .append('|'));
        return s.toString();
    }

    @Test
    @DisplayName("31kc-88 - /mitglied tafel an ohne gelistete Stufe: Stufen-Satz (gespeichert,"
            + " nicht auf der Tafel), auch im Stand; mit Stufe der alte Satz; jedes an/aus"
            + " erneuert genau einmal; ohne Tafel der alte Weg")
    void mitglied() {
        stufe(STIFTER, "stifter");
        stufe(FOERDERER, "foerderer");
        Stiftertafel echt = tafel(null);
        int[] erneuert = {0};
        MitgliedBefehle befehle = new MitgliedBefehle(
                wer -> Optional.of(new Mitgliedswerte.Stufe("x", List.of(), "x")),
                wer -> Optional.of("31.12.2026"), () -> einstellungen, wer -> { }, sprache,
                Logger.getLogger("A25"));
        befehle.gibTafel(new MitgliedBefehle.Tafelfrage() {
            @Override
            public boolean stuendeDrauf(UUID wer) {
                return echt.stuendeDrauf(wer);
            }

            @Override
            public List<String> stufen() {
                return echt.stufen();
            }

            @Override
            public void erneuere() {
                erneuert[0]++;
            }
        });
        String ohne = "Deine Zustimmung ist gespeichert - auf der Tafel stehen aber nur:"
                + " stifter.|";
        assertEquals(ohne, text(befehle.tafel(spieler(FOERDERER), true)));
        assertEquals(1, erneuert[0]);
        assertTrue(einstellungen.lies(FOERDERER).orElseThrow().tafel(), "gespeichert");
        assertEquals(List.of(), Stiftertafel.namen(einstellungen.mitTafel(),
                wer -> gueltig.getOrDefault(wer, List.of()), List.of("stifter"), wer -> "Fred"),
                "nicht auf der Tafel");
        assertTrue(text(befehle.stand(FOERDERER)).endsWith(ohne), text(befehle.stand(FOERDERER)));

        String mit = text(befehle.tafel(spieler(STIFTER), true));
        assertEquals(2, erneuert[0]);
        assertTrue(!mit.contains("stehen aber nur") && !mit.isEmpty(), mit);
        assertTrue(!text(befehle.stand(STIFTER)).contains("stehen aber nur"));

        String aus = text(befehle.tafel(spieler(FOERDERER), false));
        assertEquals(3, erneuert[0], "tafel aus erneuert genau einmal");
        assertTrue(!aus.contains("stehen aber nur"), aus);

        befehle.gibTafel(null);
        assertEquals(text(befehle.tafel(spieler(FOERDERER), true)).contains("stehen aber nur"),
                false, "ohne Tafel der alte Weg");
        assertEquals(3, erneuert[0]);
    }

    @Test
    @DisplayName("31kc-89 - beende haelt den Zeitgeber an und nimmt die Anzeige weg; ein"
            + " zweites beende tut nichts")
    void beende() {
        List<String> mitschrift = new ArrayList<>();
        TextDisplay anzeige = (TextDisplay) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {TextDisplay.class}, (eigen, m, a) -> {
                    mitschrift.add("anzeige." + m.getName());
                    return leer(m.getReturnType(), m.getName());
                });
        World welt = (World) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {World.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "spawn" -> anzeige;
                    case "isChunkLoaded" -> true;
                    case "hashCode" -> 1;
                    case "equals" -> eigen == a[0];
                    default -> leer(m.getReturnType(), m.getName());
                });
        BukkitTask lauf = (BukkitTask) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {BukkitTask.class}, (eigen, m, a) -> {
                    mitschrift.add("lauf." + m.getName());
                    return leer(m.getReturnType(), m.getName());
                });
        Stiftertafel t = tafel(welt);
        t.gibLauf(lauf);
        t.erneuere();
        assertTrue(mitschrift.contains("anzeige.text"), mitschrift.toString());
        mitschrift.clear();
        t.beende();
        assertEquals(List.of("lauf.cancel", "anzeige.isValid", "anzeige.remove"), mitschrift);
        mitschrift.clear();
        t.beende();
        assertEquals(List.of(), mitschrift);
    }

    private static Object leer(Class<?> typ, String name) {
        if (typ == boolean.class) {
            return "isValid".equals(name);
        }
        if (typ == int.class) {
            return 0;
        }
        if (typ == long.class) {
            return 0L;
        }
        if (typ == float.class) {
            return 0.0F;
        }
        if (typ == double.class) {
            return 0.0;
        }
        return null;
    }
}
