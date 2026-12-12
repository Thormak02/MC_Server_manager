package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Truhenbuch im Speicher")
class SpeicherTruhenbuchTest extends TruhenbuchVertrag {

    private SpeicherTruhenbuch buch;

    @BeforeEach
    void neu() {
        buch = new SpeicherTruhenbuch();
    }

    @Override
    protected Truhenbuchablage ablage() {
        return buch;
    }

    @Test
    @DisplayName("42g-1: Unterschied je Gestalt - Einlage positiv, Entnahme negativ, Nullen fallen weg")
    void unterschied() {
        Map<String, Integer> vorher = new LinkedHashMap<>();
        vorher.put("dia", 10);
        vorher.put("gold", 4);
        vorher.put("eisen", 2);
        Map<String, Integer> nachher = new LinkedHashMap<>();
        nachher.put("dia", 3);
        nachher.put("eisen", 2);
        nachher.put("stein", 64);
        Map<String, Integer> aenderung = Truhenzaehlung.unterschied(vorher, nachher);
        assertEquals(Map.of("dia", -7, "gold", -4, "stein", 64), aenderung);
    }

    @Test
    @DisplayName("42g-2: Eine Zeile ohne Menge oder Gestalt gibt es nicht")
    void riegel() {
        java.time.Instant jetzt = java.time.Instant.EPOCH;
        Blockort ort = new Blockort("w", 0, 0, 0);
        java.util.UUID wer = new java.util.UUID(0L, 1L);
        assertThrows(IllegalArgumentException.class,
                () -> Truhenzeile.neu(jetzt, wer, ort, "minecraft:stone", "eA==", 0));
        assertThrows(IllegalArgumentException.class,
                () -> Truhenzeile.neu(jetzt, wer, ort, "minecraft:stone", " ", 1));
    }
}
