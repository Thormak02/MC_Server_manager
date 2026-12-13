package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Mietende/Wegfall baut die Kistenshops ab [I42, Nutzerentscheid 12.12.2026]. */
class ShopabbauTest {

    private static final String WELT = "freimarken:markthalle";
    private static final Instant JETZT = Instant.parse("2026-12-12T12:00:00Z");
    private final UUID mieter = UUID.randomUUID();
    private final UUID dritter = UUID.randomUUID();
    private ZwischenspeicherShops ablage;
    private SpeicherShops wahr;
    private SpeicherAbholfach fach;
    private FalscheWelt welt;

    /** Der weggefallene Grund: x 0..9 in WELT. */
    private static final Shopabbau.Raum RAUM = (w, x, y, z) ->
            WELT.equals(w) && x >= 0 && x <= 9;

    /** Kisten als Listen je Stelle, Schilder als Menge. */
    private static final class FalscheWelt implements Shopabbau.Welt {
        final Map<String, List<Abholgut>> kisten = new HashMap<>();
        final Set<String> schilder = new HashSet<>();

        @Override
        public Shopabbau.Kiste kiste(String w, int x, int y, int z) {
            List<Abholgut> drin = kisten.get(Kistenshop.schluesselVon(w, x, y, z));
            if (drin == null) {
                return null;
            }
            List<Abholgut> gelesen = List.copyOf(drin);
            return new Shopabbau.Kiste() {
                @Override
                public List<Abholgut> inhalt() {
                    return gelesen;
                }

                @Override
                public void leere() {
                    drin.removeAll(gelesen);
                }
            };
        }

        @Override
        public void schildWeg(String w, int x, int y, int z) {
            schilder.remove(Kistenshop.schluesselVon(w, x, y, z));
        }
    }

    @BeforeEach
    void leer() {
        wahr = new SpeicherShops();
        ablage = new ZwischenspeicherShops(wahr);
        ablage.fuellen();
        fach = new SpeicherAbholfach();
        welt = new FalscheWelt();
    }

    private void shop(int sx, int kx, UUID wem, String... ware) {
        ablage.schreibe(new Kistenshop(WELT, sx, 70, 5, kx, 70, 5, wem, 16, 100L, 80L,
                new Warenprobe("Stein", "inhalt"), Set.of()));
        welt.schilder.add(Kistenshop.schluesselVon(WELT, sx, 70, 5));
        List<Abholgut> drin = welt.kisten.computeIfAbsent(
                Kistenshop.schluesselVon(WELT, kx, 70, 5), k -> new ArrayList<>());
        for (String w : ware) {
            drin.add(new Abholgut(w, w + "-bytes"));
        }
    }

    private Shopabbau.Ergebnis abbau(Zug zug) {
        return Shopabbau.baueAb(ablage, fach, zug, welt, RAUM, "Laden A1", JETZT);
    }

    private List<Abholgut> kiste(int kx) {
        return welt.kisten.get(Kistenshop.schluesselVon(WELT, kx, 70, 5));
    }

    private boolean schild(int sx) {
        return welt.schilder.contains(Kistenshop.schluesselVon(WELT, sx, 70, 5));
    }

    @Test
    void b42i_1_shop_weg_inhalt_ins_fach_schild_weg() {
        shop(3, 4, mieter, "Stein", "Holz");
        Shopabbau.Ergebnis e = abbau(new Speicherzug());
        assertEquals(new Shopabbau.Ergebnis(1, 2, 0), e);
        assertNull(ablage.anDemSchild(WELT, 3, 70, 5));
        assertNull(wahr.anDemSchild(WELT, 3, 70, 5));
        assertEquals(2, fach.anzahlFuer(mieter));
        assertEquals("Laden A1", fach.fuerSpieler(mieter).get(0).herkunft());
        assertTrue(kiste(4).isEmpty());
        assertFalse(schild(3));
    }

    @Test
    void b42i_2_shop_eines_dritten_geht_an_den_dritten() {
        shop(3, 4, dritter, "Gold");
        assertEquals(1, abbau(new Speicherzug()).abgebaut());
        assertEquals(1, fach.anzahlFuer(dritter));
        assertEquals(0, fach.anzahlFuer(mieter));
        assertTrue(kiste(4).isEmpty());
    }

    @Test
    void b42i_3_zwei_schilder_eine_kiste_inhalt_einmal() {
        shop(3, 4, mieter, "Stein", "Holz");
        shop(5, 4, mieter);
        Shopabbau.Ergebnis e = abbau(new Speicherzug());
        assertEquals(new Shopabbau.Ergebnis(2, 2, 0), e);
        assertEquals(2, fach.anzahlFuer(mieter));
        assertFalse(schild(3));
        assertFalse(schild(5));
        assertTrue(ablage.alle().isEmpty());
    }

    @Test
    void b42i_4_zug_scheitert_alles_bleibt() {
        shop(3, 4, mieter, "Stein");
        Zug kaputt = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                throw new IllegalStateException("Datenbank weg");
            }
        };
        assertEquals(new Shopabbau.Ergebnis(0, 0, 1), abbau(kaputt));
        assertNotNull(ablage.anDemSchild(WELT, 3, 70, 5));
        assertEquals(1, kiste(4).size());
        assertTrue(schild(3));
        assertEquals(0, fach.anzahlFuer(mieter));
    }

    @Test
    void b42i_5_kiste_nicht_erreichbar_bleibt_stehen() {
        shop(3, 4, mieter, "Stein");
        welt.kisten.clear();
        assertEquals(new Shopabbau.Ergebnis(0, 0, 1), abbau(new Speicherzug()));
        assertNotNull(ablage.anDemSchild(WELT, 3, 70, 5));
        assertTrue(schild(3));
    }

    @Test
    void b43b_4_betroffen_nennt_die_stehenden_nach_dem_abbau() {
        shop(3, 4, mieter, "Stein");        // Kiste unerreichbar - bleibt stehen
        shop(9, 10, dritter, "Holz");       // nur das Schild drin, erreichbar - geht ab
        shop(20, 21, mieter, "Sand");       // draussen - nie betroffen
        ablage.schreibe(new Kistenshop(WELT, 7, 70, 5, 8, 70, 5, null, 16, 100L, 80L,
                new Warenprobe("Stein", "inhalt"), Set.of()));   // Bundshop - nie
        assertEquals(List.of(3, 9), Shopabbau.betroffen(ablage, RAUM, Set.of()).stream()
                .map(Kistenshop::schildX).sorted().toList());
        assertEquals(List.of(3), Shopabbau.betroffen(ablage, RAUM, Set.of(dritter)).stream()
                .map(Kistenshop::schildX).sorted().toList());
        welt.kisten.remove(Kistenshop.schluesselVon(WELT, 4, 70, 5));
        assertEquals(new Shopabbau.Ergebnis(1, 1, 1), abbau(new Speicherzug()));
        // Danach nennt dieselbe Auswahl genau den stehenden Shop - WELCHER und WO.
        assertEquals(List.of(3), Shopabbau.betroffen(ablage, RAUM, Set.of()).stream()
                .map(Kistenshop::schildX).sorted().toList());
    }

    @Test
    void b42i_6_draussen_und_bund_bleiben() {
        shop(20, 21, mieter, "Stein");      // ganz draussen - bleibt
        shop(9, 10, mieter, "Holz");        // nur das Schild drin - geht ab
        ablage.schreibe(new Kistenshop(WELT, 7, 70, 5, 8, 70, 5, null, 16, 100L, 80L,
                new Warenprobe("Stein", "inhalt"), Set.of()));   // Bundshop - bleibt
        Shopabbau.Ergebnis e = abbau(new Speicherzug());
        assertEquals(1, e.abgebaut());
        assertNotNull(ablage.anDemSchild(WELT, 20, 70, 5));
        assertNull(ablage.anDemSchild(WELT, 9, 70, 5));
        assertNotNull(ablage.anDemSchild(WELT, 7, 70, 5));
        assertThrows(IllegalArgumentException.class, () -> Shopabbau.baueAb(null, fach,
                new Speicherzug(), welt, RAUM, "x", JETZT));
    }

    @Test
    void b42i_7_ungewiss_fragt_die_ablage() {
        shop(3, 4, mieter, "Stein");
        // Angekommen, aber das Festschreiben meldete Ungewiss: Die Kiste MUSS leer werden.
        Zug angekommen = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new IllegalStateException("Antwort verloren"));
            }
        };
        assertEquals(1, abbau(angekommen).abgebaut());
        assertTrue(kiste(4).isEmpty());
        assertEquals(1, fach.anzahlFuer(mieter));
        assertNull(ablage.anDemSchild(WELT, 3, 70, 5), "die Karte zieht nach");
        // Nicht angekommen: alles bleibt.
        shop(5, 6, mieter, "Holz");
        Zug nichtAngekommen = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                throw new Zug.Ungewiss(new IllegalStateException("weg"));
            }
        };
        assertEquals(1, abbau(nichtAngekommen).stehen());
        assertEquals(1, kiste(6).size());
    }

    @Test
    void b42i_11_ausser_alt_und_neu_nur_dritte() {
        shop(3, 4, mieter, "Stein");       // der Alte - schon umgeschrieben, bleibt
        shop(5, 6, dritter, "Gold");       // ein Dritter - geht ab
        Shopabbau.Ergebnis e = Shopabbau.baueAb(ablage, fach, new Speicherzug(), welt,
                RAUM, "Besitzwechsel", JETZT, Set.of(mieter));
        assertEquals(new Shopabbau.Ergebnis(1, 1, 0), e);
        assertNotNull(ablage.anDemSchild(WELT, 3, 70, 5));
        assertNull(ablage.anDemSchild(WELT, 5, 70, 5));
        assertEquals(1, fach.anzahlFuer(dritter));
        assertEquals(0, fach.anzahlFuer(mieter));
    }

    /**
     * 42i-14 [Prueferbefund I42]: Der Zug rollt zurueck - einmal mit Ungewiss, einmal mit
     * einem gewoehnlichen Fehler. Die Ablage vor der Datenbank (Zwischenspeicher) darf den
     * Shop nicht schon im Zug vergessen haben: Sonst hielte die Ungewiss-Frage ihn fuer
     * weg, die Kiste wuerde geleert, und die Ware waere weder dort noch im Fach.
     */
    @Test
    void b42i_14_zurueckgerollt_kiste_bleibt_voll_karte_kennt_den_shop() {
        shop(3, 4, mieter, "Stein", "Holz");
        for (boolean ungewiss : new boolean[] {true, false}) {
            Zug zurueck = new Zug() {
                @Override
                public <T> T fuehreAus(Supplier<T> tat) {
                    List<Kistenshop> vorher = wahr.alle();
                    Set<Long> davor = new HashSet<>();
                    fach.fuerSpieler(mieter).forEach(a -> davor.add(a.id()));
                    tat.get();
                    // Zurueckgerollt: Zeilen wieder da, Fach wie vorher.
                    for (Kistenshop s : vorher) {
                        wahr.schreibe(s);
                    }
                    List<Long> neu = new ArrayList<>();
                    fach.fuerSpieler(mieter).forEach(a -> {
                        if (!davor.contains(a.id())) {
                            neu.add(a.id());
                        }
                    });
                    fach.nimm(mieter, neu);
                    if (ungewiss) {
                        throw new Zug.Ungewiss(new IllegalStateException("Verbindung weg"));
                    }
                    throw new IllegalStateException("zweites Loeschen gescheitert");
                }
            };
            Shopabbau.Ergebnis e = abbau(zurueck);
            assertEquals(new Shopabbau.Ergebnis(0, 0, 1), e, "ungewiss=" + ungewiss);
            assertEquals(2, kiste(4).size(), "die Ware bleibt in der Kiste");
            assertEquals(0, fach.anzahlFuer(mieter));
            assertNotNull(ablage.anDemSchild(WELT, 3, 70, 5),
                    "die Karte kennt den Shop noch - Handel und Schutz bleiben");
            assertEquals(1, ablage.anDerKiste(WELT, 4, 70, 5).size());
            assertTrue(schild(3));
        }
        // Und ein gelungener Abbau zieht die Karte nach.
        assertEquals(1, abbau(new Speicherzug()).abgebaut());
        assertNull(ablage.anDemSchild(WELT, 3, 70, 5));
        assertTrue(ablage.anDerKiste(WELT, 4, 70, 5).isEmpty());
    }

    private Shopabbau.Loesung loese(Zug zug, int x) {
        return Shopabbau.loese(ablage, fach, zug, welt, WELT, x, 70, 5, "Shop geloest",
                JETZT);
    }

    @Test
    void b43bn_1_loesen_erreichbare_kiste_geht_regulaer_ab() {
        shop(3, 4, mieter, "Stein", "Erz");
        shop(6, 7, dritter, "Holz");
        Shopabbau.Loesung l = loese(new Speicherzug(), 3);
        assertEquals(1, l.abgebaut());
        assertEquals(0, l.geloest());
        assertEquals(0, l.stehen());
        assertEquals(2, fach.anzahlFuer(mieter));
        assertTrue(kiste(4).isEmpty());
        assertFalse(schild(3));
        // Der andere Shop bleibt.
        assertNotNull(ablage.anDemSchild(WELT, 6, 70, 5));
        assertTrue(schild(6));
    }

    @Test
    void b43bn_2_loesen_ohne_kiste_loescht_eintraege_dieser_kiste_ohne_fach() {
        shop(3, 4, mieter, "Stein");
        // Zweiter Shop an DERSELBEN Kiste, genannt wird die Kistenstelle.
        ablage.schreibe(new Kistenshop(WELT, 5, 70, 5, 4, 70, 5, mieter, 8, 10L, 5L,
                new Warenprobe("Erz", "inhalt"), Set.of()));
        welt.schilder.add(Kistenshop.schluesselVon(WELT, 5, 70, 5));
        shop(6, 7, dritter, "Holz");
        welt.kisten.remove(Kistenshop.schluesselVon(WELT, 4, 70, 5));
        Shopabbau.Loesung l = loese(new Speicherzug(), 4);
        assertEquals(0, l.abgebaut());
        assertEquals(2, l.geloest());
        assertEquals(0, l.stehen());
        assertEquals(2, l.shops().size());
        assertNull(ablage.anDemSchild(WELT, 3, 70, 5));
        assertNull(ablage.anDemSchild(WELT, 5, 70, 5));
        assertNull(wahr.anDemSchild(WELT, 3, 70, 5));
        assertFalse(schild(3));
        assertFalse(schild(5));
        assertEquals(0, fach.anzahlFuer(mieter));
        assertNotNull(ablage.anDemSchild(WELT, 6, 70, 5));
        assertEquals(1, kiste(7).size());
    }

    @Test
    void b43bn_3_loesen_ohne_kiste_zug_scheitert_alles_bleibt_und_leer_ohne_treffer() {
        shop(3, 4, mieter, "Stein");
        welt.kisten.remove(Kistenshop.schluesselVon(WELT, 4, 70, 5));
        Zug kaputt = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                throw new IllegalStateException("Datenbank weg");
            }
        };
        Shopabbau.Loesung l = loese(kaputt, 3);
        assertEquals(0, l.geloest());
        assertEquals(1, l.stehen());
        assertNotNull(ablage.anDemSchild(WELT, 3, 70, 5));
        assertTrue(schild(3));
        assertEquals(new Shopabbau.Loesung(0, 0, 0, List.of()), loese(new Speicherzug(), 9));
        // Erreichbare Kiste, Zug kaputt: NICHT ohne Inhalt loeschen.
        shop(6, 7, dritter, "Holz");
        Shopabbau.Loesung l2 = loese(kaputt, 6);
        assertEquals(0, l2.geloest());
        assertEquals(1, l2.stehen());
        assertNotNull(ablage.anDemSchild(WELT, 6, 70, 5));
        assertEquals(1, kiste(7).size());
    }

    @Test
    void b43bn_4_anschluss_ab_werk_nennt_keine_stehenden() {
        assertTrue(Shopabbau.Anschluss.KEINER.stehend(RAUM).isEmpty());
    }
}
