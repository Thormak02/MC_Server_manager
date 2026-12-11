package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Kauf der Verbrauchsware [10.12.2026, A31, 31kd-1..]: Goldmark, MUENZHAUS_KAUF,
 * Hoechstvorrat, Steuersperre, Preisbindung, Rueckrollen. Die Werte setzt die Probe selbst
 * (Lehre probe-haengt-nicht-an-der-vorgabe).
 */
@DisplayName("Vorratskauf der Bahn A")
class VorratskaufBahnATest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final Instant T0 = Instant.parse("2026-12-10T12:00:00Z");

    private final SpeicherKasse goldInnen = new SpeicherKasse(0L);
    private final Goldkasse gold = new Goldkasse(goldInnen);
    private final SpeicherVorrat ablage = new SpeicherVorrat();
    private final Vorratsbuch buch = new Vorratsbuch(ablage, () -> T0);
    private final AtomicReference<Vorratswerte> werte = new AtomicReference<>(
            werte(true, 7L, 10, 25));
    private final AtomicBoolean offen = new AtomicBoolean(true);
    private final Vorratskauf kauf = new Vorratskauf(buch, gold, new Speicherzug(),
            werte::get, offen::get);

    private static Vorratswerte werte(boolean an, long preis, int ladungen, int hoechst) {
        Map<Vorratsart, Vorratswerte.Ware> w = new EnumMap<>(Vorratsart.class);
        for (Vorratsart art : Vorratsart.values()) {
            w.put(art, new Vorratswerte.Ware(false, 1L, 1, 0));
        }
        w.put(Vorratsart.FEUERWERKSKISTE, new Vorratswerte.Ware(an, preis, ladungen, hoechst));
        return new Vorratswerte(w, Vorratswerte.VORGABE.kiste());
    }

    private List<Buchungsgrund> gruende() {
        return gold.verlauf(ANNA, 20).stream().map(Buchung::grund)
                .filter(g -> g != Buchungsgrund.EROEFFNUNG).toList();
    }

    private Vorratskauf.Bescheid kaufe(long genannt) {
        return kauf.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, genannt).bescheid();
    }

    @Test
    @DisplayName("31kd-1 Kauf: Ladungen dazu, Goldmark ab mit MUENZHAUS_KAUF im Goldbuch")
    void gekauft() {
        gold.gutschreiben(ANNA, 20L, Buchungsgrund.GOLDKAUF);
        Vorratskauf.Entscheid e = kauf.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, 7L);
        assertEquals(Vorratskauf.Bescheid.GEKAUFT, e.bescheid());
        assertEquals(10, e.bestand());
        assertEquals(10, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertEquals(13L, gold.guthaben(ANNA));
        // Der Verlauf steht neueste zuerst.
        assertEquals(List.of(Buchungsgrund.MUENZHAUS_KAUF, Buchungsgrund.GOLDKAUF), gruende());
        // Ohne genannten Preis (der getippte Befehl) kauft er zum geltenden.
        assertEquals(Vorratskauf.Bescheid.GEKAUFT, kaufe(-1L));
        assertEquals(20, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertEquals(6L, gold.guthaben(ANNA));
    }

    @Test
    @DisplayName("31kd-2 ueber dem Hoechstvorrat: abgewiesen, keine Buchung, Ladungen gleich")
    void ueberHoechstvorrat() {
        gold.gutschreiben(ANNA, 100L, Buchungsgrund.GOLDKAUF);
        buch.fuegeHinzu(ANNA, Vorratsart.FEUERWERKSKISTE, 16);
        Vorratskauf.Entscheid e = kauf.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, 7L);
        assertEquals(Vorratskauf.Bescheid.UEBER_HOECHSTVORRAT, e.bescheid());
        assertEquals(16, e.bestand());
        assertEquals(16, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertEquals(100L, gold.guthaben(ANNA));
        assertEquals(List.of(Buchungsgrund.GOLDKAUF), gruende());
        // Genau bis an den Deckel geht es (15 + 10 = 25).
        Vorratsbuch frisch = new Vorratsbuch(new SpeicherVorrat(), () -> T0);
        frisch.fuegeHinzu(ANNA, Vorratsart.FEUERWERKSKISTE, 15);
        Vorratskauf bisDeckel = new Vorratskauf(frisch, gold, new Speicherzug(), werte::get,
                offen::get);
        assertEquals(Vorratskauf.Bescheid.GEKAUFT,
                bisDeckel.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, 7L).bescheid());
        assertEquals(25, frisch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        // 0 = kein Deckel.
        werte.set(werte(true, 7L, 10, 0));
        assertEquals(Vorratskauf.Bescheid.GEKAUFT, kaufe(7L));
        assertEquals(26, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
    }

    @Test
    @DisplayName("31kd-3 zu wenig, Muenzhaus zu, Ware aus, neuer Preis, Steuerschuld: nichts")
    void absagen() {
        gold.gutschreiben(ANNA, 6L, Buchungsgrund.GOLDKAUF);
        assertEquals(Vorratskauf.Bescheid.ZU_WENIG_GOLDMARK, kaufe(7L));
        gold.gutschreiben(ANNA, 4L, Buchungsgrund.GOLDKAUF);
        offen.set(false);
        assertEquals(Vorratskauf.Bescheid.AUS, kaufe(7L));
        offen.set(true);
        werte.set(werte(false, 7L, 10, 25));
        assertEquals(Vorratskauf.Bescheid.WARE_AUS, kaufe(7L));
        werte.set(werte(true, 8L, 10, 25));
        assertEquals(Vorratskauf.Bescheid.NEUES_ANGEBOT, kaufe(7L));
        kauf.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Vorratskauf.Bescheid.STEUERSCHULD, kaufe(8L));
        assertEquals(0, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertEquals(10L, gold.guthaben(ANNA));
        assertEquals(List.of(Buchungsgrund.GOLDKAUF, Buchungsgrund.GOLDKAUF), gruende());
        // Pruefen allein bucht nie.
        kauf.gibSteuersperre(Steuersperre.NIE);
        assertEquals(Vorratskauf.Bescheid.BEREIT,
                kauf.pruefe(ANNA, Vorratsart.FEUERWERKSKISTE).bescheid());
        assertEquals(0, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
    }

    @Test
    @DisplayName("31kd-4 Kasse sagt nein im Zug: wirft, GESTOERT, der Zug bekommt den Wurf")
    void kasseSagtNein() {
        AtomicBoolean geworfen = new AtomicBoolean();
        Zug zug = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                try {
                    return tat.get();
                } catch (RuntimeException e) {
                    geworfen.set(true);
                    throw e;
                }
            }
        };
        Kasse luegt = new Kasse() {
            @Override
            public long guthaben(UUID spieler) {
                return spieler.equals(ANNA) ? 1_000L : 0L;
            }

            @Override
            public boolean eroeffne(UUID spieler) {
                return false;
            }

            @Override
            public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
                return false;
            }

            @Override
            public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
            }

            @Override
            public List<Buchung> verlauf(UUID spieler, int hoechstens) {
                return List.of();
            }

            @Override
            public long summeSeit(UUID spieler, Instant ab, Buchungsgrund grund) {
                return 0L;
            }
        };
        Vorratskauf k = new Vorratskauf(buch, new Goldkasse(luegt), zug, werte::get,
                offen::get);
        assertEquals(Vorratskauf.Bescheid.GESTOERT,
                k.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, 7L).bescheid());
        assertEquals(true, geworfen.get());
    }

    @Test
    @DisplayName("31kd-5 Zug ungewiss: eigener Bescheid UNGEWISS (vielleicht gebucht)")
    void ungewiss() {
        gold.gutschreiben(ANNA, 20L, Buchungsgrund.GOLDKAUF);
        Zug zug = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new RuntimeException("Leitung"));
            }
        };
        Vorratskauf k = new Vorratskauf(buch, gold, zug, werte::get, offen::get);
        assertEquals(Vorratskauf.Bescheid.UNGEWISS,
                k.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, 7L).bescheid());
    }

    @Test
    @DisplayName("35j-2b ein zweiter Kauf zwischen Pruefung und Zug: der Deckel haelt im Zug,"
            + " UEBER_HOECHSTVORRAT, keine Goldmark ab")
    void deckelImZug() {
        gold.gutschreiben(ANNA, 100L, Buchungsgrund.GOLDKAUF);
        buch.fuegeHinzu(ANNA, Vorratsart.FEUERWERKSKISTE, 10);
        // Die Pruefung sieht 10 (+10 = 20 <= 25). Bevor der Zug laeuft, legt ein
        // gleichzeitiger Kauf 10 dazu - danach ginge eine Packung auf 30.
        Zug dazwischen = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                ablage.fuegeHinzu(ANNA, Vorratsart.FEUERWERKSKISTE, 10, T0);
                return new Speicherzug().fuehreAus(tat);
            }
        };
        Vorratskauf k = new Vorratskauf(buch, gold, dazwischen, werte::get, offen::get);
        Vorratskauf.Entscheid e = k.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, 7L);
        assertEquals(Vorratskauf.Bescheid.UEBER_HOECHSTVORRAT, e.bescheid());
        assertEquals(20, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertEquals(100L, gold.guthaben(ANNA));
        assertEquals(List.of(Buchungsgrund.GOLDKAUF), gruende());
    }
}
