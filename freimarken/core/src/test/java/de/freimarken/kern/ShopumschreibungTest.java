package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Der Shop folgt dem Grund [B41, Nutzerentscheid 12.12.2026]. */
class ShopumschreibungTest {

    private static final String WELT = "freimarken:altfurt";
    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();
    private final UUID cora = UUID.randomUUID();
    private ZwischenspeicherShops ablage;

    /** Der gewechselte Grund: x 0..15, z 0..15 in WELT. */
    private static final Shopumschreibung.Grund GRUND = (w, x, z) ->
            WELT.equals(w) && x >= 0 && x <= 15 && z >= 0 && z <= 15;

    @BeforeEach
    void leer() {
        ablage = new ZwischenspeicherShops(new SpeicherShops());
        ablage.fuellen();
    }

    private Kistenshop shop(int sx, int kx, UUID wem, Set<UUID> frei) {
        return new Kistenshop(WELT, sx, 70, 5, kx, 70, 5, wem, 16, 100L, 80L,
                new Warenprobe("Stein", "inhalt"), frei);
    }

    @Test
    void b41_1_shop_des_alten_geht_mit_freigaben_leer() {
        ablage.schreibe(shop(3, 4, anna, Set.of(cora)));
        assertEquals(1, Shopumschreibung.uebertrage(ablage, GRUND, anna, bert));
        Kistenshop neu = ablage.anDemSchild(WELT, 3, 70, 5);
        assertEquals(bert, neu.besitzer());
        assertEquals(Set.of(), neu.freigegeben());
        // Alles andere bleibt: Menge, Preise, Ware, Kiste.
        assertEquals(16, neu.menge());
        assertEquals(100L, neu.kaufpreis());
        assertEquals(4, neu.kisteX());
        assertEquals(0, ablage.vonSpieler(anna).size());
    }

    @Test
    void b41_2_schild_oder_kiste_draussen_bleibt() {
        ablage.schreibe(shop(15, 16, anna, Set.of()));   // Kiste draussen
        ablage.schreibe(shop(-1, 0, anna, Set.of()));    // Schild draussen
        assertEquals(0, Shopumschreibung.uebertrage(ablage, GRUND, anna, bert));
        assertEquals(anna, ablage.anDemSchild(WELT, 15, 70, 5).besitzer());
        assertEquals(anna, ablage.anDemSchild(WELT, -1, 70, 5).besitzer());
    }

    @Test
    void b41_3_dritte_und_bund_bleiben() {
        ablage.schreibe(shop(3, 4, cora, Set.of()));
        ablage.schreibe(shop(6, 7, null, Set.of()));
        assertEquals(0, Shopumschreibung.uebertrage(ablage, GRUND, anna, bert));
        assertEquals(cora, ablage.anDemSchild(WELT, 3, 70, 5).besitzer());
        assertNull(ablage.anDemSchild(WELT, 6, 70, 5).besitzer());
    }

    @Test
    void b41_4_kein_wechsel_kein_schreiben() {
        ablage.schreibe(shop(3, 4, anna, Set.of(cora)));
        assertEquals(0, Shopumschreibung.uebertrage(ablage, GRUND, anna, anna));
        assertEquals(Set.of(cora), ablage.anDemSchild(WELT, 3, 70, 5).freigegeben());
        assertEquals(0, Shopumschreibung.uebertrage(ablage, GRUND, null, bert));
        assertThrows(IllegalArgumentException.class,
                () -> Shopumschreibung.uebertrage(null, GRUND, anna, bert));
    }

    /**
     * 41b-12, Prueferbefund B41: Der Ankauf des Alten zahlte nach der Uebernahme vom Konto des
     * Neuen. Ohne Behebung kauft der Shop weiter an (KUNDE_VERKAUFT moeglich).
     */
    @Test
    void b41_12_ankauf_ruht_nach_uebernahme() {
        ablage.schreibe(shop(3, 4, anna, Set.of()));          // 100 / 80: kauft an
        ablage.schreibe(new Kistenshop(WELT, 8, 70, 5, 9, 70, 5, anna, 16, 0L, 500L,
                new Warenprobe("Erde", "inhalt"), Set.of())); // reiner Ankaufstand
        assertEquals(2, Shopumschreibung.uebertrage(ablage, GRUND, anna, bert));
        Kistenshop neu = ablage.anDemSchild(WELT, 3, 70, 5);
        assertEquals(bert, neu.besitzer());
        assertFalse(Handelsart.KUNDE_VERKAUFT.moeglichAn(neu),
                "der uebernommene Shop darf nicht auf Kosten des Neuen ankaufen");
        assertTrue(Handelsart.KUNDE_KAUFT.moeglichAn(neu), "verkaufen darf er weiter");
        assertEquals(100L, neu.kaufpreis());
        // Der reine Ankaufstand handelte nichts mehr - er ist abgebaut, nicht umgeschrieben.
        assertNull(ablage.anDemSchild(WELT, 8, 70, 5));
        for (Kistenshop s : ablage.vonSpieler(bert)) {
            assertFalse(Handelsart.KUNDE_VERKAUFT.moeglichAn(s));
        }
        assertEquals(0, ablage.vonSpieler(anna).size());
    }

    /**
     * 42i-10 [Nutzerentscheid 12.12.2026]: Die Regel meldet jedes umgeschriebene Schild
     * (zum Neubeschriften, mit dem NEUEN Besitzer und ohne Ankauf), jedes abgebaute
     * (zum Entfernen) und ruft danach den Abbau der Shops Dritter - genau einmal.
     */
    @Test
    void b42i_10_folge_im_spiel() {
        ablage.schreibe(shop(3, 4, anna, Set.of()));
        ablage.schreibe(new Kistenshop(WELT, 8, 70, 5, 9, 70, 5, anna, 16, 0L, 500L,
                new Warenprobe("Erde", "inhalt"), Set.of())); // reiner Ankaufstand
        java.util.List<String> mitschrift = new java.util.ArrayList<>();
        Shopumschreibung.Folge folge = new Shopumschreibung.Folge() {
            @Override
            public void umgeschrieben(Kistenshop neu) {
                mitschrift.add("neu " + neu.schildX() + " " + (neu.besitzer() == bert)
                        + " " + neu.verkaufpreis());
            }

            @Override
            public void abgebaut(Kistenshop alt) {
                mitschrift.add("ab " + alt.schildX());
            }

            @Override
            public void dritte(Shopumschreibung.Grund grund, UUID alt, UUID neu) {
                mitschrift.add("dritte " + (alt == anna) + " " + (neu == bert)
                        + " " + grund.traegt(WELT, 3, 5));
            }
        };
        assertEquals(2, Shopumschreibung.uebertrage(ablage, GRUND, anna, bert, folge));
        assertEquals(java.util.List.of("neu 3 true 0", "ab 8", "dritte true true true"),
                mitschrift);
        assertThrows(IllegalArgumentException.class,
                () -> Shopumschreibung.uebertrage(ablage, GRUND, anna, bert, null));
    }

    /**
     * 42i-15 [Prueferbefund I42]: Grund von der Stadt gekauft (kein Vorbesitzer): Es gibt
     * nichts umzuschreiben, aber die Shops Dritter (verwaist) gehen trotzdem ab - die
     * Folge wird gerufen. Ohne Kaeufer und bei alt == neu geschieht nichts.
     */
    @Test
    void b42i_15_ohne_vorbesitzer_gehen_dritte_trotzdem_ab() {
        java.util.List<String> mitschrift = new java.util.ArrayList<>();
        Shopumschreibung.Folge folge = new Shopumschreibung.Folge() {
            @Override
            public void umgeschrieben(Kistenshop neu) {
                mitschrift.add("neu");
            }

            @Override
            public void abgebaut(Kistenshop alt) {
                mitschrift.add("ab");
            }

            @Override
            public void dritte(Shopumschreibung.Grund grund, UUID alt, UUID neu) {
                mitschrift.add("dritte " + (alt == null) + " " + (neu == bert));
            }
        };
        assertEquals(0, Shopumschreibung.uebertrage(ablage, GRUND, null, bert, folge));
        assertEquals(java.util.List.of("dritte true true"), mitschrift);
        mitschrift.clear();
        assertEquals(0, Shopumschreibung.uebertrage(ablage, GRUND, bert, bert, folge));
        assertEquals(0, Shopumschreibung.uebertrage(ablage, GRUND, anna, null, folge));
        assertEquals(java.util.List.of(), mitschrift);
    }
}
