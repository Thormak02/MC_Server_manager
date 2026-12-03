package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Handelsrechnung.Stapel;
import de.freimarken.kern.Spielerhandel.Posten;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.SortedMap;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Was nach einem Handel in welchem Rucksack liegt")
class HandelsrechnungTest {

    private static final int PLAETZE = 36;
    private static final List<String> WAREN = List.of("Erde", "Perle", "Schwert");

    private final Handelsrechnung<String> rechnung =
            new Handelsrechnung<>(PLAETZE, String::equals, HandelsrechnungTest::hoechstens);

    private static int hoechstens(String ware) {
        return switch (ware) {
            case "Perle" -> 16;
            case "Schwert" -> 1;
            default -> 64;
        };
    }

    @Test
    @DisplayName("Ein Stueck von 64 wechselt, und nicht der Stapel")
    void einesVonVielen() {
        SortedMap<Integer, Stapel<String>> anna = inhalt(0, "Erde", 64);
        Posten<String> eines = new Posten<>(0, 1, "Erde");

        assertEquals(inhalt(0, "Erde", 63), rechnung.neu(anna, List.of(eines), List.of())
                .orElseThrow());
        assertEquals(inhalt(0, "Erde", 1), rechnung.neu(new TreeMap<>(), List.of(),
                List.of(eines)).orElseThrow());
        assertEquals(inhalt(0, "Erde", 64), anna, "die Eingabe bleibt, wie sie war");
    }

    @Test
    @DisplayName("Angefangene Stapel zuerst, der Rest auf den naechsten freien Platz")
    void auffuellen() {
        SortedMap<Integer, Stapel<String>> ben = inhalt(0, "Schwert", 1);
        ben.put(5, new Stapel<>("Erde", 60));

        SortedMap<Integer, Stapel<String>> neu = rechnung.neu(ben, List.of(),
                List.of(new Posten<>(9, 64, "Erde"))).orElseThrow();

        SortedMap<Integer, Stapel<String>> erwartet = inhalt(0, "Schwert", 1);
        erwartet.put(1, new Stapel<>("Erde", 60));
        erwartet.put(5, new Stapel<>("Erde", 64));
        assertEquals(erwartet, neu);
    }

    @Test
    @DisplayName("Fasst der Rucksack weniger je Platz als der Stapel, wird er geteilt")
    void kleinerePlaetze() {
        Handelsrechnung<String> eng = new Handelsrechnung<>(2, String::equals, ware -> 40);
        SortedMap<Integer, Stapel<String>> erwartet = inhalt(0, "Erde", 40);
        erwartet.put(1, new Stapel<>("Erde", 24));

        assertEquals(erwartet, eng.neu(new TreeMap<>(), List.of(),
                List.of(new Posten<>(0, 64, "Erde"))).orElseThrow());
    }

    @Test
    @DisplayName("Der abgegebene Platz zaehlt als frei - sonst tauscht kein voller Rucksack")
    void eigenerPlatz() {
        SortedMap<Integer, Stapel<String>> voll = new TreeMap<>();
        for (int platz = 0; platz < PLAETZE; platz++) {
            voll.put(platz, new Stapel<>("Schwert", 1));
        }
        List<Posten<String>> dazu = List.of(new Posten<>(0, 64, "Erde"));

        assertEquals(Optional.empty(), rechnung.neu(voll, List.of(), dazu));
        assertEquals(new Stapel<>("Erde", 64), rechnung.neu(voll,
                List.of(new Posten<>(7, 1, "Schwert")), dazu).orElseThrow().get(7));
    }

    @Test
    @DisplayName("Liegt nicht da, was angeboten ist, rechnet sie nicht weiter")
    void nichtDa() {
        SortedMap<Integer, Stapel<String>> anna = inhalt(0, "Erde", 5);

        for (Posten<String> falsch : List.of(new Posten<>(0, 6, "Erde"),
                new Posten<>(1, 1, "Erde"), new Posten<>(0, 5, "Perle"))) {
            assertThrows(IllegalArgumentException.class,
                    () -> rechnung.neu(anna, List.of(falsch), List.of()), falsch.toString());
        }
    }

    @Test
    @DisplayName("Von jeder Ware gibt es nachher so viel wie vorher, und kein Stapel ist zu hoch")
    void nichtsVerdoppelt() {
        Random zufall = new Random(20261203L);
        int getauscht = 0;
        for (int lauf = 0; lauf < 2_000; lauf++) {
            SortedMap<Integer, Stapel<String>> anna = zufaellig(zufall);
            SortedMap<Integer, Stapel<String>> ben = zufaellig(zufall);
            List<Posten<String>> vonAnna = angebot(anna, zufall);
            List<Posten<String>> vonBen = angebot(ben, zufall);
            Optional<SortedMap<Integer, Stapel<String>>> annaNeu =
                    rechnung.neu(anna, vonAnna, vonBen);
            Optional<SortedMap<Integer, Stapel<String>>> benNeu =
                    rechnung.neu(ben, vonBen, vonAnna);
            if (annaNeu.isEmpty() || benNeu.isEmpty()) {
                continue;
            }
            getauscht++;
            for (String ware : WAREN) {
                assertEquals(stueck(ware, anna) + stueck(ware, ben),
                        stueck(ware, annaNeu.get()) + stueck(ware, benNeu.get()), ware);
            }
            annaNeu.get().forEach((platz, stapel) -> {
                assertTrue(platz >= 0 && platz < PLAETZE);
                assertTrue(stapel.menge() <= hoechstens(stapel.muster()));
            });
            assertTrue(rechnung.gleicheSumme(beide(anna, ben),
                    beide(annaNeu.get(), benNeu.get())));
        }
        assertTrue(getauscht > 500, "nur " + getauscht + " Faelle gingen durch");
    }

    @Test
    @DisplayName("Die Gegenrechnung merkt ein Stueck zu viel, eines zu wenig und die falsche Ware")
    void gegenrechnung() {
        List<Stapel<String>> vorher = List.of(new Stapel<>("Erde", 5), new Stapel<>("Perle", 5));

        assertTrue(rechnung.gleicheSumme(vorher, List.of(new Stapel<>("Perle", 5),
                new Stapel<>("Erde", 2), new Stapel<>("Erde", 3))));
        assertFalse(rechnung.gleicheSumme(vorher, List.of(new Stapel<>("Erde", 6),
                new Stapel<>("Perle", 5))));
        assertFalse(rechnung.gleicheSumme(vorher, List.of(new Stapel<>("Erde", 5),
                new Stapel<>("Perle", 4))));
        assertFalse(rechnung.gleicheSumme(vorher, List.of(new Stapel<>("Erde", 6),
                new Stapel<>("Perle", 4))));
        assertFalse(rechnung.gleicheSumme(vorher, List.of(new Stapel<>("Erde", 5))));
        assertFalse(rechnung.gleicheSumme(List.of(), vorher), "aus nichts wird nichts");
    }

    private static SortedMap<Integer, Stapel<String>> inhalt(int platz, String ware, int menge) {
        SortedMap<Integer, Stapel<String>> inhalt = new TreeMap<>();
        inhalt.put(platz, new Stapel<>(ware, menge));
        return inhalt;
    }

    private static SortedMap<Integer, Stapel<String>> zufaellig(Random zufall) {
        SortedMap<Integer, Stapel<String>> inhalt = new TreeMap<>();
        for (int platz = 0; platz < PLAETZE; platz++) {
            if (zufall.nextInt(100) < 85) {
                String ware = WAREN.get(zufall.nextInt(WAREN.size()));
                inhalt.put(platz, new Stapel<>(ware, 1 + zufall.nextInt(hoechstens(ware))));
            }
        }
        return inhalt;
    }

    private static List<Posten<String>> angebot(SortedMap<Integer, Stapel<String>> inhalt,
                                                Random zufall) {
        List<Posten<String>> angebot = new ArrayList<>();
        inhalt.forEach((platz, stapel) -> {
            if (angebot.size() < Spielerhandel.FAECHER && zufall.nextInt(5) == 0) {
                angebot.add(new Posten<>(platz, 1 + zufall.nextInt(stapel.menge()),
                        stapel.muster()));
            }
        });
        return angebot;
    }

    private static List<Stapel<String>> beide(SortedMap<Integer, Stapel<String>> a,
                                              SortedMap<Integer, Stapel<String>> b) {
        List<Stapel<String>> alle = new ArrayList<>(a.values());
        alle.addAll(b.values());
        return alle;
    }

    private static long stueck(String ware, SortedMap<Integer, Stapel<String>> inhalt) {
        return inhalt.values().stream().filter(stapel -> stapel.muster().equals(ware))
                .mapToLong(Stapel::menge).sum();
    }
}
