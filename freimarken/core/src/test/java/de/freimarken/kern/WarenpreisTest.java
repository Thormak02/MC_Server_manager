package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WarenpreisTest {

    private final List<Kistenshop> shops = new ArrayList<>();

    /** @param haendler 0 ist der Bund */
    private void biete(int haendler, String ware, int menge, long kaufpreis) {
        shops.add(new Kistenshop("altfurt", shops.size(), 1, 0, shops.size(), 0, 0,
                haendler == 0 ? null : new UUID(0L, haendler), menge, kaufpreis,
                kaufpreis == 0L ? 1L : 0L, new Warenprobe("Ware", ware), Set.of()));
    }

    /** Was mit "besonders" beginnt, hat eine Besonderheit. */
    private List<Warenpreis> preise() {
        return Warenpreis.aus(shops, probe -> Optional.of(probe.inhalt())
                        .filter(inhalt -> !inhalt.startsWith("besonders")),
                new Berichtswerte(3, Map.of("stone", "Stein")));
    }

    @Test
    @DisplayName("Der Median je Stueck in hundertstel Mark, nicht der Durchschnitt")
    void median() {
        biete(1, "stone", 64, 128L);
        biete(2, "stone", 1, 1_000L);
        biete(3, "stone", 10, 15L);
        assertEquals(List.of(new Warenpreis("Stein", 200L, 3)), preise());

        biete(4, "stone", 8, 24L);
        assertEquals(List.of(new Warenpreis("Stein", 250L, 4)), preise(),
                "bei gerader Zahl die Mitte der zwei mittleren");
    }

    @Test
    @DisplayName("Gezaehlt werden Haendler und nicht Schilder, jeder mit seinem guenstigsten")
    void jeHaendlerEiner() {
        biete(1, "stone", 1, 9L);
        biete(1, "stone", 1, 2L);
        biete(1, "stone", 1, 8L);
        biete(2, "stone", 1, 1L);
        assertEquals(List.of(), preise());

        biete(3, "stone", 1, 5L);
        assertEquals(List.of(new Warenpreis("Stein", 200L, 3)), preise());
    }

    @Test
    @DisplayName("Bundshop, reiner Ankauf, Besonderes und Fremdes zaehlen nicht")
    void nurGewoehnlicheAngebote() {
        biete(1, "stone", 1, 5L);
        biete(2, "stone", 1, 5L);
        biete(0, "stone", 1, 5L);
        biete(3, "stone", 1, 0L);
        biete(4, "besonders stone", 1, 5L);
        biete(5, "dirt", 1, 5L);
        biete(6, "dirt", 1, 5L);
        biete(7, "dirt", 1, 5L);

        assertEquals(List.of(), preise());
    }

    @Test
    @DisplayName("Der Preis je Stueck ist kaufmaennisch gerundet")
    void gerundet() {
        for (int haendler = 1; haendler <= 3; haendler++) {
            biete(haendler, "stone", 3, 5L);
        }
        assertEquals(167L, preise().getFirst().hundertstel());
    }

    @Test
    @DisplayName("Ein Preis ohne Ware oder Haendler ist keiner")
    void unbrauchbares() {
        assertThrows(IllegalArgumentException.class, () -> new Warenpreis(null, 1L, 1));
        assertThrows(IllegalArgumentException.class, () -> new Warenpreis("Stein", -1L, 1));
        assertThrows(IllegalArgumentException.class, () -> new Warenpreis("Stein", 1L, 0));
    }
}
