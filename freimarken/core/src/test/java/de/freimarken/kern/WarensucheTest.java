package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Ladenverzeichnis zum Suchen - /markt suchen [11.12.2026]. */
@DisplayName("Warensuche")
class WarensucheTest {

    private static final UUID ANNA = UUID.randomUUID();

    /** Die Naht: der INHALT nennt den Gegenstand, der NAME ist absichtlich etwas anderes. */
    private static final Function<Warenprobe, String> NAHT = ware -> Map.of(
            "i-dia", "diamond", "i-stein", "stone").get(ware.inhalt());

    private static Kistenshop shop(int x, int menge, long kauf, long verkauf, String inhalt) {
        // Name "WARE" fuer alle: Gesucht wird nie nach dem Schildnamen.
        return new Kistenshop("w", x, 64, 0, x, 63, 0, ANNA, menge, kauf, verkauf,
                new Warenprobe("WARE", inhalt), Set.of());
    }

    @Test
    @DisplayName("40b-12 Verkaeufer nach Preis je Stueck, dann Ankaeufer, fremde Ware nicht")
    void reihenfolge() {
        Kistenshop teuer = shop(1, 1, 10L, 0L, "i-dia");     // 10 je Stueck
        Kistenshop billig = shop(2, 4, 20L, 0L, "i-dia");    // 5 je Stueck
        Kistenshop ankauf = shop(3, 1, 0L, 7L, "i-dia");
        Kistenshop stein = shop(4, 1, 1L, 0L, "i-stein");

        assertEquals(List.of(billig, teuer, ankauf), Warensuche.finde(
                List.of(teuer, ankauf, stein, billig), "minecraft:DIAMOND", NAHT));
    }

    @Test
    @DisplayName("40b-13 Leere Suche findet nichts, Vorschlaege sind sortiert und einmalig")
    void leerUndVorschlaege() {
        List<Kistenshop> shops = List.of(shop(1, 1, 1L, 0L, "i-stein"),
                shop(2, 1, 1L, 0L, "i-dia"), shop(3, 1, 1L, 0L, "i-dia"),
                shop(4, 1, 1L, 0L, "unlesbar"));

        assertEquals(List.of(), Warensuche.finde(shops, " ", NAHT));
        assertEquals(List.of("diamond", "stone"), Warensuche.gegenstaende(shops, NAHT));
    }
}
