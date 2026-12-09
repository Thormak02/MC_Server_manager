package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der EINE Riegel der Faehigkeiten [08.12.2026, E2, J2] - je Grund mit hergestelltem Zustand. */
class FaehigkeitsregelTest {

    private static final Instant T0 = Instant.parse("2026-12-08T10:00:00Z");
    private static final Faehigkeitswerte W = Faehigkeitswerte.VORGABE;
    private static final Faehigkeitsregel.Lage DRAUSSEN =
            new Faehigkeitsregel.Lage(true, false, true);

    /** Alles erfuellt - jede Probe dreht genau EINE Bedingung. */
    private static Faehigkeitsregel.Urteil gut(Faehigkeitsart art, String beruf, int stufe) {
        return Faehigkeitsregel.pruefe(W, art, Set.of(beruf), Map.of(beruf, stufe), DRAUSSEN,
                null, false, T0, () -> false);
    }

    @Test
    @DisplayName("1 - Alle vier gebauten wirken mit Beruf, Stufe, Welt; Stelle stimmt")
    void allesErfuellt() {
        assertEquals(Faehigkeitsregel.Grund.GUT,
                gut(Faehigkeitsart.ERZSPUERSINN, "bergmann", 1).grund());
        assertEquals(Faehigkeitsregel.Grund.GUT,
                gut(Faehigkeitsart.FAEHRTE, "jaeger", 1).grund());
        assertEquals(Faehigkeitsregel.Grund.GUT,
                gut(Faehigkeitsart.GLUECKSKOEDER, "fischer", 1).grund());
        assertEquals(Faehigkeitsregel.Grund.GUT,
                gut(Faehigkeitsart.SCHNELLBISS, "fischer", 2).grund());
        assertEquals(new Faehigkeitswerte.Stelle("fischer", 2),
                gut(Faehigkeitsart.SCHNELLBISS, "fischer", 3).stelle());
    }

    @Test
    @DisplayName("2 - Beruf noetig: ohne Bergmann kein Erzspuersinn, auch mit Stufe")
    void berufNoetig() {
        assertEquals(Faehigkeitsregel.Grund.KEIN_BERUF, Faehigkeitsregel.pruefe(W,
                Faehigkeitsart.ERZSPUERSINN, Set.of("jaeger"), Map.of("bergmann", 3), DRAUSSEN,
                null, false, T0, () -> false).grund());
    }

    @Test
    @DisplayName("3 - Stufe noetig: Schnellbiss braucht 2, mit 1 abgewiesen")
    void stufeNoetig() {
        assertEquals(Faehigkeitsregel.Grund.STUFE_FEHLT,
                gut(Faehigkeitsart.SCHNELLBISS, "fischer", 1).grund());
        assertEquals(Faehigkeitsregel.Grund.STUFE_FEHLT,
                gut(Faehigkeitsart.ERZSPUERSINN, "bergmann", 0).grund());
    }

    @Test
    @DisplayName("4 - Stadtfrieden, fremde Welt und fehlender Zutritt sperren")
    void weltUndFrieden() {
        assertEquals(Faehigkeitsregel.Grund.FRIEDEN, Faehigkeitsregel.pruefe(W,
                Faehigkeitsart.FAEHRTE, Set.of("jaeger"), Map.of("jaeger", 1),
                new Faehigkeitsregel.Lage(true, true, true), null, false, T0, () -> false)
                .grund());
        assertEquals(Faehigkeitsregel.Grund.WELT, Faehigkeitsregel.pruefe(W,
                Faehigkeitsart.FAEHRTE, Set.of("jaeger"), Map.of("jaeger", 1),
                new Faehigkeitsregel.Lage(false, false, true), null, false, T0, () -> false)
                .grund());
        assertEquals(Faehigkeitsregel.Grund.WELT, Faehigkeitsregel.pruefe(W,
                Faehigkeitsart.FAEHRTE, Set.of("jaeger"), Map.of("jaeger", 1),
                new Faehigkeitsregel.Lage(true, false, false), null, false, T0, () -> false)
                .grund());
    }

    @Test
    @DisplayName("5 - Abklingzeit: 1 ms vor Ende gesperrt (Rest aufgerundet 1 s), am Ende frei")
    void abklingzeit() {
        Instant ab = Faehigkeitsregel.bereitAb(W, Faehigkeitsart.ERZSPUERSINN, T0);
        assertEquals(T0.plusSeconds(600), ab);
        Faehigkeitsregel.Urteil kurz = Faehigkeitsregel.pruefe(W, Faehigkeitsart.ERZSPUERSINN,
                Set.of("bergmann"), Map.of("bergmann", 1), DRAUSSEN, ab, false,
                ab.minusMillis(1), () -> false);
        assertEquals(Faehigkeitsregel.Grund.ABKLINGEN, kurz.grund());
        assertEquals(1L, kurz.rest());
        assertEquals(600L, Faehigkeitsregel.pruefe(W, Faehigkeitsart.ERZSPUERSINN,
                Set.of("bergmann"), Map.of("bergmann", 1), DRAUSSEN, ab, false, T0,
                () -> false).rest());
        assertEquals(Faehigkeitsregel.Grund.GUT, Faehigkeitsregel.pruefe(W,
                Faehigkeitsart.ERZSPUERSINN, Set.of("bergmann"), Map.of("bergmann", 1),
                DRAUSSEN, ab, false, ab, () -> false).grund());
        assertEquals(Faehigkeitsregel.Grund.LAEUFT, Faehigkeitsregel.pruefe(W,
                Faehigkeitsart.ERZSPUERSINN, Set.of("bergmann"), Map.of("bergmann", 1),
                DRAUSSEN, null, true, T0, () -> false).grund());
    }

    @Test
    @DisplayName("6 - Wettbewerbs-Riegel: nur Angel-Arten, Frage wirft = gesperrt, im-wettbewerb oeffnet")
    void wettbewerb() {
        assertEquals(Faehigkeitsregel.Grund.WETTBEWERB, Faehigkeitsregel.pruefe(W,
                Faehigkeitsart.GLUECKSKOEDER, Set.of("fischer"), Map.of("fischer", 1),
                DRAUSSEN, null, false, T0, () -> true).grund());
        assertEquals(Faehigkeitsregel.Grund.WETTBEWERB, Faehigkeitsregel.pruefe(W,
                Faehigkeitsart.SCHNELLBISS, Set.of("fischer"), Map.of("fischer", 2),
                DRAUSSEN, null, false, T0, () -> {
                    throw new IllegalStateException("Ablage stumm");
                }).grund());
        // Faehrte angelt nicht: derselbe Wettbewerb sperrt sie nicht.
        assertEquals(Faehigkeitsregel.Grund.GUT, Faehigkeitsregel.pruefe(W,
                Faehigkeitsart.FAEHRTE, Set.of("jaeger"), Map.of("jaeger", 1), DRAUSSEN, null,
                false, T0, () -> true).grund());
        Map<Faehigkeitsart, Faehigkeitswerte.Einstellung> e =
                new java.util.EnumMap<>(W.einstellungen());
        Faehigkeitswerte.Einstellung v = W.einstellung(Faehigkeitsart.GLUECKSKOEDER);
        e.put(Faehigkeitsart.GLUECKSKOEDER, new Faehigkeitswerte.Einstellung(v.dauer(),
                v.abklingzeit(), v.zahlen(), v.liste(), true));
        Faehigkeitswerte offen = new Faehigkeitswerte(W.zuordnung(), W.werkzeug(), W.nurLinks(),
                e);
        assertFalse(Faehigkeitsregel.sperrtWettbewerb(offen, Faehigkeitsart.GLUECKSKOEDER,
                () -> true));
        assertTrue(Faehigkeitsregel.sperrtWettbewerb(W, Faehigkeitsart.GLUECKSKOEDER,
                () -> true));
    }

    @Test
    @DisplayName("7 - Nicht zugeordnet: eigener Grund vor allem anderen; seit J4g ist jede Art gebaut")
    void baldUndOhneStelle() {
        for (Faehigkeitsart a : Faehigkeitsart.values()) {
            assertTrue(a.gebaut(), a.toString());
        }
        Faehigkeitswerte ohne = new Faehigkeitswerte(Map.of("bergmann",
                Map.of(2, Faehigkeitsart.ADERABBAU)), W.werkzeug(), W.nurLinks(), Map.of());
        assertEquals(Faehigkeitsregel.Grund.NICHT_ZUGEORDNET, Faehigkeitsregel.pruefe(ohne,
                Faehigkeitsart.ERZSPUERSINN, Set.of("bergmann"), Map.of("bergmann", 3),
                DRAUSSEN, null, false, T0, () -> false).grund());
    }

    @Test
    @DisplayName("8 - Geste: Rechts 1, Links 2; nur-links: Links wartet, zweimal binnen 1 s = 2")
    void geste() {
        assertEquals(Gestenregel.Deutung.STUFE_1, Gestenregel.deute(false, true, null, T0));
        assertEquals(Gestenregel.Deutung.STUFE_2, Gestenregel.deute(false, false, null, T0));
        assertEquals(Gestenregel.Deutung.NICHTS, Gestenregel.deute(true, true, null, T0));
        assertEquals(Gestenregel.Deutung.STUFE_1_SPAETER,
                Gestenregel.deute(true, false, null, T0));
        assertEquals(Gestenregel.Deutung.STUFE_2,
                Gestenregel.deute(true, false, T0, T0.plusMillis(1000)));
        assertEquals(Gestenregel.Deutung.STUFE_1_SPAETER,
                Gestenregel.deute(true, false, T0, T0.plusMillis(1001)));
    }

    @Test
    @DisplayName("9 - Werkzeugmuster: *_pickaxe, fishing_rod, leer")
    void werkzeug() {
        assertTrue(W.passtWerkzeug("bergmann", "diamond_pickaxe"));
        assertFalse(W.passtWerkzeug("bergmann", "diamond_axe"));
        assertTrue(W.passtWerkzeug("fischer", "fishing_rod"));
        assertFalse(W.passtWerkzeug("fischer", "stick"));
        assertTrue(W.passtWerkzeug("baumeister", "air"));
        assertFalse(W.passtWerkzeug("niemand", "air"));
    }
    @Test
    @DisplayName("9 - Weltliste je Art verengt: nur kornmark - dort gut, hochwald und unbekannt WELT")
    void weltlisteJeArt() {
        java.util.Map<Faehigkeitsart, Faehigkeitswerte.Einstellung> e =
                new java.util.EnumMap<>(W.einstellungen());
        Faehigkeitswerte.Einstellung v = W.einstellung(Faehigkeitsart.ERZSPUERSINN);
        e.put(Faehigkeitsart.ERZSPUERSINN, new Faehigkeitswerte.Einstellung(v.dauer(),
                v.abklingzeit(), v.zahlen(), v.liste(), false, Set.of("kornmark")));
        Faehigkeitswerte eng = new Faehigkeitswerte(W.zuordnung(), W.werkzeug(), W.nurLinks(), e);
        java.util.function.Function<String, Faehigkeitsregel.Grund> in = welt ->
                Faehigkeitsregel.pruefe(eng, Faehigkeitsart.ERZSPUERSINN, Set.of("bergmann"),
                        Map.of("bergmann", 1), new Faehigkeitsregel.Lage(true, false, true, welt),
                        null, false, T0, () -> false).grund();
        assertEquals(Faehigkeitsregel.Grund.GUT, in.apply("kornmark"));
        assertEquals(Faehigkeitsregel.Grund.WELT, in.apply("hochwald"));
        assertEquals(Faehigkeitsregel.Grund.WELT, in.apply(null));
        assertEquals(Faehigkeitsregel.Grund.GUT, Faehigkeitsregel.pruefe(W,
                Faehigkeitsart.ERZSPUERSINN, Set.of("bergmann"), Map.of("bergmann", 1),
                new Faehigkeitsregel.Lage(true, false, true, "hochwald"), null, false, T0,
                () -> false).grund(), "ohne Liste gilt der Rahmen");
        assertEquals(Faehigkeitsregel.Grund.FRIEDEN, Faehigkeitsregel.pruefe(eng,
                Faehigkeitsart.ERZSPUERSINN, Set.of("bergmann"), Map.of("bergmann", 1),
                new Faehigkeitsregel.Lage(true, true, true, "kornmark"), null, false, T0,
                () -> false).grund(), "die Liste oeffnet nie den Frieden");
    }
}
