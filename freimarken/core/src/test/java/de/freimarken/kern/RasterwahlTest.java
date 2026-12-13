package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** [43d] Das Raster einer erzeugten Welt aendert sich nie unter verkauften Parzellen. */
class RasterwahlTest {

    private final Rasterplan neu = Rasterplan.vorgabe();

    @Test
    void ohneWeltGiltDieEinstellungUndDerStempelEntsteht() {
        Rasterwahl.Wahl w = Rasterwahl.waehle("markstadt", neu, false, null);
        assertEquals(neu, w.plan());
        assertTrue(w.schreiben());
        assertNull(w.klage());
    }

    @Test
    void weltOhneStempelBehaeltDasAlteRaster() {
        Rasterwahl.Wahl w = Rasterwahl.waehle("markstadt", neu, true, null);
        assertEquals(Rasterplan.alt(), w.plan(), "nie die config ueber eine alte Welt legen");
        assertTrue(w.schreiben(), "Stempel nachtragen, damit der Manager ihn lesen kann");
        assertNotNull(w.klage());
        assertTrue(w.klage().contains("64x64x7"));
    }

    @Test
    void weltMitStempelBehaeltIhrRaster() {
        Rasterplan anders = new Rasterplan(20, 20, 7);
        Rasterwahl.Wahl w = Rasterwahl.waehle("markstadt", neu, true, anders);
        assertEquals(anders, w.plan());
        assertFalse(w.schreiben());
        assertNotNull(w.klage());
    }

    @Test
    void passtAllesGibtEsKeineKlage() {
        Rasterwahl.Wahl w = Rasterwahl.waehle("markstadt", neu, true, Rasterplan.vorgabe());
        assertEquals(neu, w.plan());
        assertFalse(w.schreiben());
        assertNull(w.klage());
    }

    @Test
    void stempelTextHinUndZurueck() {
        assertEquals("24x32x7", neu.alsText());
        assertEquals(neu, Rasterplan.ausText(" 24x32x7\n"));
        assertThrows(IllegalArgumentException.class, () -> Rasterplan.ausText("64x7"));
        assertThrows(IllegalArgumentException.class, () -> Rasterplan.ausText("ax32x7"));
        assertThrows(IllegalArgumentException.class, () -> Rasterplan.ausText("0x32x7"));
    }

    // --- [43d] Behebung: Ordner nach EINER Regel, Datenbank als Zeugin, Welt als 2. Quelle ---

    @Test
    @org.junit.jupiter.api.DisplayName("43d-1 Weltordner wie im Manager: Container/level-name/dimensions/freimarken/welt")
    void weltordnerWieImManager() {
        java.nio.file.Path c = java.nio.file.Path.of("srv");
        assertEquals(java.nio.file.Path.of("srv", "welt1", "dimensions", "freimarken", "markstadt"),
                Rasterwahl.weltordner(c, "welt1", "markstadt"));
        assertEquals(java.nio.file.Path.of("srv", "world", "dimensions", "freimarken", "markstadt"),
                Rasterwahl.weltordner(c, " ", "markstadt"));
    }

    @Test
    @org.junit.jupiter.api.DisplayName("43d-2 Kein Ordner, aber Parzellen in der DB: altes Raster, nichts schreiben, Sperre")
    void keinOrdnerAberParzellenSperrt() {
        Rasterwahl.Wahl w = Rasterwahl.waehle("markstadt", neu, false, null, true);
        assertEquals(Rasterplan.alt(), w.plan(), "nie das config-Raster unter vergebene Parzellen");
        assertFalse(w.schreiben());
        assertNotNull(w.klage());
        assertNotNull(w.sperre());
        Rasterwahl.Nachlauf n = Rasterwahl.nachDemLaden(w, false, true, true, false, null, true);
        assertFalse(n.stempelSchreiben());
        assertFalse(n.weltSchreiben());
        assertNotNull(n.sperre());
    }

    @Test
    @org.junit.jupiter.api.DisplayName("43d-3 Vorhersage falsch (vorher/nachher kein Ordner, nicht neu): Sperre statt nur Klage")
    void falscheVorhersageSperrt() {
        Rasterwahl.Wahl w = Rasterwahl.waehle("markstadt", neu, false, null, false);
        Rasterwahl.Nachlauf n = Rasterwahl.nachDemLaden(w, false, false, false, false, null, false);
        assertNotNull(n.sperre());
        assertFalse(n.stempelSchreiben());
    }

    @Test
    @org.junit.jupiter.api.DisplayName("43d-4 Stempeldatei fehlt, Welt haelt 24x32x7: kein 64er-Nachtrag, Sperre")
    void fehlenderStempelGegenWeltSperrt() {
        Rasterwahl.Wahl w = Rasterwahl.waehle("markstadt", neu, true, null, true);
        assertEquals(Rasterplan.alt(), w.plan());
        Rasterwahl.Nachlauf n = Rasterwahl.nachDemLaden(w, true, true, false, false, "24x32x7", true);
        assertFalse(n.stempelSchreiben(), "64x64x7 darf nie dauerhaft nachgetragen werden");
        assertFalse(n.weltSchreiben());
        assertNotNull(n.sperre());
        assertTrue(n.sperre().contains("24x32x7"));
    }

    @Test
    @org.junit.jupiter.api.DisplayName("43d-5 Regelfaelle: neue Welt schreibt beides, alte 64er ohne Spuren traegt nach, Welt neu trotz Parzellen sperrt")
    void regelfaelleNachDemLaden() {
        Rasterwahl.Nachlauf frisch = Rasterwahl.nachDemLaden(
                Rasterwahl.waehle("markstadt", neu, false, null, false), false, true, true, false, null, false);
        assertTrue(frisch.stempelSchreiben());
        assertTrue(frisch.weltSchreiben());
        assertNull(frisch.sperre());
        Rasterwahl.Nachlauf alt = Rasterwahl.nachDemLaden(
                Rasterwahl.waehle("markstadt", neu, true, null, true), true, true, false, false, null, true);
        assertTrue(alt.stempelSchreiben());
        assertTrue(alt.weltSchreiben());
        assertNull(alt.sperre());
        Rasterwahl.Nachlauf passt = Rasterwahl.nachDemLaden(
                Rasterwahl.waehle("markstadt", neu, true, neu, true), true, true, false, false, "24x32x7", true);
        assertFalse(passt.stempelSchreiben());
        assertFalse(passt.weltSchreiben());
        assertNull(passt.sperre());
        Rasterwahl.Nachlauf kaputt = Rasterwahl.nachDemLaden(
                Rasterwahl.waehle("markstadt", neu, true, neu, true), true, true, false, false, "x", true);
        assertNotNull(kaputt.sperre());
    }
}
