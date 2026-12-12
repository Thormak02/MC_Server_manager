package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Drachenfluege im Kern [11.12.2026, E40]: Freischaltung und Flugbahn. */
class DrachenBahnETest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000004011");
    private static final Instant T0 = Instant.parse("2026-12-11T12:00:00Z");

    /** Eigene Zahlen, nicht die Vorgabe. */
    private static Drachenwerte werte(boolean an, long gold) {
        return new Drachenwerte(an, gold, 333L, 20, 40, 15L, 3, 5, 6, "dragon_head", 3.0,
                12.0, Map.of());
    }

    private final SpeicherKasse goldInnen = new SpeicherKasse(0L);
    private final Goldkasse gold = new Goldkasse(goldInnen);
    private final SpeicherDrachen ablage = new SpeicherDrachen();
    private final AtomicReference<Drachenwerte> stand = new AtomicReference<>(werte(true, 7L));
    private final Drachenbuch buch = new Drachenbuch(ablage, gold, new Speicherzug(),
            stand::get, () -> T0);

    private List<Buchungsgrund> gruende() {
        return goldInnen.verlauf(ANNA, 20).stream().map(Buchung::grund)
                .filter(g -> g != Buchungsgrund.EROEFFNUNG).toList();
    }

    @Test
    @DisplayName("40e-1 Freischaltung: genau einmal, MUENZHAUS_KAUF im Goldbuch")
    void einmal() {
        gold.gutschreiben(ANNA, 20L, Buchungsgrund.GOLDKAUF);
        assertEquals(new Drachenbuch.Ergebnis(Drachenbuch.Bescheid.GUT, 7L), buch.biete(ANNA));
        assertEquals(Drachenbuch.Bescheid.GUT, buch.schalteFrei(ANNA, 7L).bescheid());
        assertEquals(13L, gold.guthaben(ANNA));
        assertTrue(buch.istFrei(ANNA));
        assertEquals(Drachenbuch.Bescheid.SCHON_FREI, buch.schalteFrei(ANNA, 7L).bescheid());
        assertEquals(13L, gold.guthaben(ANNA));
        assertEquals(List.of(Buchungsgrund.MUENZHAUS_KAUF, Buchungsgrund.GOLDKAUF), gruende());
    }

    @Test
    @DisplayName("40e-2 Freischaltung: geaenderter Preis bucht nicht (NEUES_ANGEBOT)")
    void neuesAngebot() {
        gold.gutschreiben(ANNA, 20L, Buchungsgrund.GOLDKAUF);
        assertEquals(new Drachenbuch.Ergebnis(Drachenbuch.Bescheid.NEUES_ANGEBOT, 7L),
                buch.schalteFrei(ANNA, 6L));
        assertEquals(20L, gold.guthaben(ANNA));
        assertFalse(ablage.istFrei(ANNA));
    }

    @Test
    @DisplayName("40e-3 Freischaltung: zu wenig Goldmark - nichts eingetragen, nichts gebucht")
    void zuWenig() {
        gold.gutschreiben(ANNA, 6L, Buchungsgrund.GOLDKAUF);
        assertEquals(Drachenbuch.Bescheid.ZU_WENIG_GOLDMARK,
                buch.schalteFrei(ANNA, 7L).bescheid());
        assertFalse(ablage.istFrei(ANNA));
        assertEquals(List.of(Buchungsgrund.GOLDKAUF), gruende());
    }

    @Test
    @DisplayName("40e-4 Freischaltung: Steuerschuld sperrt sie (Kauf beim Bund)")
    void steuer() {
        gold.gutschreiben(ANNA, 20L, Buchungsgrund.GOLDKAUF);
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return true;
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        assertEquals(Drachenbuch.Bescheid.STEUERSCHULD, buch.schalteFrei(ANNA, 7L).bescheid());
        assertFalse(ablage.istFrei(ANNA));
        assertEquals(20L, gold.guthaben(ANNA));
    }

    @Test
    @DisplayName("40e-5 Freischaltung: aus heisst aus; Preis 0 heisst frei fuer jeden")
    void ausUndGratis() {
        stand.set(werte(false, 7L));
        assertEquals(Drachenbuch.Bescheid.AUS, buch.schalteFrei(ANNA, 7L).bescheid());
        stand.set(werte(true, 0L));
        assertTrue(buch.istFrei(ANNA));
        assertEquals(Drachenbuch.Bescheid.SCHON_FREI, buch.biete(ANNA).bescheid());
        assertFalse(ablage.istFrei(ANNA));
    }

    @Test
    @DisplayName("40e-7 Flugbahn: beginnt am ersten, endet am letzten Punkt, geht durch die Mitte")
    void bahnDurchPunkte() {
        Flugbahn bahn = new Flugbahn(List.of(new Drachenwerte.Punkt(0, 0, 0),
                new Drachenwerte.Punkt(10, 5, 0), new Drachenwerte.Punkt(20, 0, 10)));
        assertEquals(new Drachenwerte.Punkt(0, 0, 0), bahn.bei(0.0));
        Drachenwerte.Punkt ende = bahn.bei(1.0);
        assertEquals(20.0, ende.x(), 1e-9);
        assertEquals(10.0, ende.z(), 1e-9);
        boolean mitte = false;
        for (int i = 0; i <= 1000; i++) {
            Drachenwerte.Punkt p = bahn.bei(i / 1000.0);
            if (Math.abs(p.x() - 10) < 0.2 && Math.abs(p.y() - 5) < 0.2 && Math.abs(p.z()) < 0.2) {
                mitte = true;
            }
        }
        assertTrue(mitte);
        assertEquals(bahn.bei(-1.0), bahn.bei(0.0));
        assertEquals(bahn.bei(2.0), bahn.bei(1.0));
    }

    @Test
    @DisplayName("40e-8 Flugbahn: gleich schnell - gleiche Anteile, gleiche Wegstuecke")
    void gleichSchnell() {
        Flugbahn bahn = new Flugbahn(List.of(new Drachenwerte.Punkt(0, 0, 0),
                new Drachenwerte.Punkt(1, 0, 0), new Drachenwerte.Punkt(100, 0, 0)));
        double a = bahn.bei(0.25).x() - bahn.bei(0.0).x();
        double b = bahn.bei(1.0).x() - bahn.bei(0.75).x();
        assertEquals(a, b, 0.5);
        assertEquals(100.0, bahn.laenge(), 1.0);
        double vorher = -1.0;
        for (int i = 0; i <= 200; i++) {
            double x = bahn.bei(i / 200.0).x();
            assertTrue(x >= vorher - 1e-9, "rueckwaerts bei " + i);
            vorher = x;
        }
    }

    @Test
    @DisplayName("40e-9 Flugbahn: Blick nach Osten ist -90 Grad, nach Sueden 0")
    void richtung() {
        Flugbahn ost = new Flugbahn(List.of(new Drachenwerte.Punkt(0, 0, 0),
                new Drachenwerte.Punkt(10, 0, 0)));
        assertEquals(-90.0f, ost.richtung(0.5), 0.01f);
        Flugbahn sued = new Flugbahn(List.of(new Drachenwerte.Punkt(0, 0, 0),
                new Drachenwerte.Punkt(0, 0, 10)));
        assertEquals(0.0f, sued.richtung(1.0), 0.01f);
    }

    @Test
    @DisplayName("40e-10 Routen: nur die der Flugstelle, nach Kennung sortiert")
    void routenVon() {
        List<Drachenwerte.Punkt> p = List.of(new Drachenwerte.Punkt(0, 0, 0),
                new Drachenwerte.Punkt(1, 1, 1));
        Drachenwerte.Route b = new Drachenwerte.Route("b", "B", "wart", "altfurt", 1L, 20, "",
                p, p.get(1), 0f, "map");
        Drachenwerte.Route a = new Drachenwerte.Route("a", "A", "wart", "altfurt", 1L, 20, "",
                p, p.get(1), 0f, "map");
        Drachenwerte.Route c = new Drachenwerte.Route("c", "C", "andere", "altfurt", 1L, 20,
                "", p, p.get(1), 0f, "map");
        Drachenwerte w = new Drachenwerte(true, 1L, 1L, 20, 40, 0L, 0, 0, 6, "dragon_head", 1.0,
                12.0, Map.of("b", b, "a", a, "c", c));
        assertEquals(List.of(a, b), w.routenVon("wart"));
        assertThrows(IllegalArgumentException.class, () -> new Drachenwerte.Route("x", "X",
                "wart", "altfurt", 1L, 20, "", List.of(p.get(0)), p.get(0), 0f, "map"));
    }
}
