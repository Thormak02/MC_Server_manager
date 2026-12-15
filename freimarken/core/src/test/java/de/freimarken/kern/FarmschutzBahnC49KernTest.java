package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Farmschutz-Kern [13.12.2026, R49 Bahn C] - Werte, Leser und das reine Urteil. */
class FarmschutzBahnC49KernTest {

    private static final Set<String> WELTEN = Set.of("hochwald", "nether", "kornmark");
    private static final Function<String, String> SCHLUESSEL = n -> "freimarken:" + n;

    private static Farmschutzleser.Ergebnis lies(Map<String, Object> abschnitt) {
        return Farmschutzleser.lies(abschnitt, WELTEN, SCHLUESSEL,
                p -> p.equals("poof") || p.equals("smoke"),
                u -> Set.of("fire_tick", "fire", "lava", "fall", "void", "drowning",
                        "poison", "wither", "magic", "freeze", "hot_floor", "contact")
                        .contains(u),
                w -> Set.of("ender_dragon", "wither", "zombie").contains(w),
                g -> Set.of("nether_star", "dragon_egg").contains(g));
    }

    private static Map<String, Object> karte(Object... paare) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < paare.length; i += 2) {
            m.put((String) paare[i], paare[i + 1]);
        }
        return m;
    }

    // ------------------------------------------------------------------ Leser

    @Test
    @DisplayName("C49-K1: die Datei ab Werk ergibt genau die Vorgabe - ohne Klage")
    void abWerkIstVorgabe() {
        Map<String, Object> ab = karte(
                "regeln", Farmregel.namenAbWerk(),
                "welten", karte(),
                "hinweis", karte("umkreis", 24, "chunk-sekunden", 60, "spieler-sekunden", 120,
                        "partikel", "poof"),
                "ertrag", karte("spieler-schaden-mindest-prozent", 50, "nachwirkung-ticks", 60,
                        "nachwirkung-ursachen", List.of("fire_tick", "fire", "lava", "fall",
                                "void", "drowning", "poison", "wither", "magic", "freeze",
                                "hot_floor", "contact"),
                        "frei-arten", List.of("ender_dragon", "wither"),
                        "frei-gegenstaende", List.of()),
                "dichte", karte("tode", 40, "umkreis", 32, "minuten", 10),
                "herkunft", karte("bloecke", 48),
                "farmgebiete", karte());
        Farmschutzleser.Ergebnis e = lies(ab);
        assertEquals(List.of(), e.klagen());
        assertEquals(Farmschutzwerte.VORGABE.vorgabe(), e.werte().vorgabe());
        assertEquals(List.of(), Farmschutzwerte.neuladezeilen(Farmschutzwerte.VORGABE,
                e.werte()));
        assertTrue(e.werte().gilt("freimarken:hochwald", Farmregel.ERTRAG));
        assertTrue(e.werte().gilt("freimarken:hochwald", Farmregel.DICHTE));
        assertFalse(e.werte().gilt("freimarken:hochwald", Farmregel.HERKUNFT));
        assertFalse(e.werte().gilt("freimarken:hochwald", Farmregel.SPAWNER_ERTRAG));
    }

    @Test
    @DisplayName("C49-K2: welten gilt STATT der Vorgabe, [] schaltet ab - nach SCHLUESSEL")
    void weltenStattVorgabe() {
        Farmschutzleser.Ergebnis e = lies(karte(
                "regeln", List.of("ertrag", "dichte"),
                "welten", karte("nether", List.of("ertrag"), "kornmark", List.of())));
        assertEquals(List.of(), e.klagen());
        Farmschutzwerte w = e.werte();
        // Der WeltNAME trifft nie - die Wache fragt den Schluessel.
        assertTrue(w.gilt("freimarken:nether", Farmregel.ERTRAG));
        assertFalse(w.gilt("freimarken:nether", Farmregel.DICHTE));
        assertFalse(w.gilt("freimarken:kornmark", Farmregel.ERTRAG));
        assertTrue(w.gilt("freimarken:hochwald", Farmregel.DICHTE));
        assertEquals(Set.of("freimarken:nether", "freimarken:kornmark"), w.jeWelt().keySet());
        // Ein Weltname als Schluessel ist ein Fehler im Plugin - die Werte werfen.
        assertThrows(IllegalArgumentException.class, () -> new Farmschutzwerte(Set.of(),
                Map.of("nether", Set.of()), Farmschutzwerte.HINWEIS_VORGABE,
                Farmschutzwerte.ERTRAG_VORGABE, Farmschutzwerte.DICHTE_VORGABE,
                Farmschutzwerte.HERKUNFT_VORGABE, List.of()));
    }

    @Test
    @DisplayName("C49-K3: Klagen mit Pfad - Regelname, Welt, Zahl, Partikel, Ursache, Art")
    void klagen() {
        Farmschutzleser.Ergebnis e = lies(karte(
                "regeln", List.of("ertrag", "ertrg"),
                "welten", karte("mond", List.of("ertrag")),
                "hinweis", karte("partikel", "dust"),
                "ertrag", karte("spieler-schaden-mindest-prozent", 150,
                        "nachwirkung-ursachen", List.of("fire", "zauber"),
                        "frei-arten", List.of("drache")),
                "dichte", karte("tode", "viele")));
        String alle = String.join("\n", e.klagen());
        assertTrue(alle.contains("farmschutz.regeln: unbekannte Farmregel \"ertrg\""), alle);
        assertTrue(alle.contains("farmschutz.welten.mond"), alle);
        assertTrue(alle.contains("farmschutz.hinweis.partikel"), alle);
        assertTrue(alle.contains("farmschutz.ertrag.spieler-schaden-mindest-prozent"), alle);
        assertTrue(alle.contains("\"zauber\""), alle);
        assertTrue(alle.contains("\"drache\""), alle);
        assertTrue(alle.contains("farmschutz.dichte.tode"), alle);
        assertEquals(7, e.klagen().size(), alle);
        // Was nicht taugt, faellt auf die Vorgabe - nie auf 0.
        assertEquals(50, e.werte().ertrag().mindestProzent());
        assertEquals(40, e.werte().dichte().tode());
        assertEquals("poof", e.werte().hinweis().partikel());
        assertEquals(Set.of("fire"), e.werte().ertrag().nachwirkungUrsachen());
        assertEquals(EnumSet.of(Farmregel.ERTRAG), e.werte().vorgabe());
    }

    @Test
    @DisplayName("C49-K4: farmgebiete - Karte und Liste, Quader und Rechteck, Klagen")
    void farmgebiete() {
        Farmschutzleser.Ergebnis karteForm = lies(karte("farmgebiete", karte(
                "xp-turm", karte("welt", "hochwald", "von", List.of(100, -64, 200),
                        "bis", List.of(140, 0, 240)),
                "feld", karte("welt", "kornmark", "von", List.of(10, 10),
                        "bis", List.of(-10, -10)),
                "kaputt", karte("welt", "hochwald", "von", List.of(1, 2, 3),
                        "bis", List.of(4, 5)),
                "fremd", karte("welt", "mond", "von", List.of(0, 0), "bis", List.of(1, 1)))));
        assertEquals(2, karteForm.klagen().size(), karteForm.klagen().toString());
        Farmschutzwerte w = karteForm.werte();
        assertEquals(2, w.farmgebiete().size());
        assertEquals("xp-turm", w.farmgebiet("freimarken:hochwald", 120, -10, 220).name());
        assertNull(w.farmgebiet("freimarken:hochwald", 120, 5, 220), "ueber dem Quader");
        assertNull(w.farmgebiet("freimarken:nether", 120, -10, 220), "andere Welt");
        // Rechteck ueber die ganze Hoehe, Ecken in beliebiger Reihenfolge.
        assertEquals("feld", w.farmgebiet("freimarken:kornmark", 0, 300, -10).name());
        assertNull(w.farmgebiet("freimarken:kornmark", 11, 0, 0));

        Farmschutzleser.Ergebnis listenForm = lies(karte("farmgebiete", List.of(
                karte("name", "Turm", "welt", "nether", "von", List.of(0, 0, 0),
                        "bis", List.of(5, 5, 5)),
                karte("welt", "nether", "von", List.of(0, 0), "bis", List.of(1, 1)))));
        assertEquals(1, listenForm.klagen().size(), listenForm.klagen().toString());
        assertEquals("turm", listenForm.werte().farmgebiet("freimarken:nether", 3, 3, 3)
                .name());
    }

    @Test
    @DisplayName("G49b-1: ein Gebietsname nur aus Leerzeichen - Kartenzweig klagt wie der Listenzweig, keine Ausnahme")
    void farmgebietOhneNamen() {
        Farmschutzleser.Ergebnis karteForm = lies(karte("farmgebiete", karte(
                "  ", karte("welt", "hochwald", "von", List.of(0, 0), "bis", List.of(1, 1)),
                "gut", karte("welt", "hochwald", "von", List.of(10, 10),
                        "bis", List.of(20, 20)))));
        assertEquals(1, karteForm.klagen().size(), karteForm.klagen().toString());
        assertTrue(karteForm.klagen().get(0).contains("ohne Namen"), karteForm.klagen().get(0));
        assertEquals(1, karteForm.werte().farmgebiete().size());
        assertEquals("gut", karteForm.werte().farmgebiete().get(0).name());
        Farmschutzleser.Ergebnis listenForm = lies(karte("farmgebiete", List.of(
                karte("name", "  ", "welt", "hochwald", "von", List.of(0, 0),
                        "bis", List.of(1, 1)))));
        assertEquals(1, listenForm.klagen().size(), listenForm.klagen().toString());
        assertEquals(0, listenForm.werte().farmgebiete().size());
    }

    @Test
    @DisplayName("C49-K5: Bericht nennt je Welt, was GILT; Neuladezeilen je Teil")
    void berichtUndNeuladen() {
        Farmschutzwerte w = lies(karte("welten", karte("nether", List.of("ertrag"))))
                .werte();
        String bericht = String.join("\n", w.bericht());
        assertTrue(bericht.startsWith("Farmschutz je Welt: Vorgabe [ertrag, dichte"), bericht);
        assertTrue(bericht.contains("freimarken:nether [ertrag]"), bericht);
        assertTrue(bericht.contains("ab 50 %"), bericht);
        assertEquals(List.of("farmschutz.welten.freimarken:nether: (Vorgabe) -> [ertrag]"),
                Farmschutzwerte.neuladezeilen(Farmschutzwerte.VORGABE, w));
        assertTrue(Farmschutzwerte.AUS.bericht().get(0).contains("in keiner Welt"));
        assertFalse(Farmschutzwerte.AUS.giltIrgendwo());
    }

    // ------------------------------------------------------------------ Urteil

    @Test
    @DisplayName("C49-K6: Fallturm mit einem Schlag - 1 von 20 Leben, 5 %: kein Ertrag")
    void fallturm() {
        Farmurteil.Trefferkarte k = new Farmurteil.Trefferkarte();
        UUID z = UUID.randomUUID();
        // 19 Fallschaden VOR dem ersten Spielertreffer - kein Eintrag, zaehlt nie.
        k.fremd(z, "fall", 20.0, 19.0, 0L, 0L, Farmschutzwerte.ERTRAG_VORGABE);
        assertFalse(k.hat(z));
        // Ein Schwertschlag von 7 auf 1 Leben: zaehlt 1 (Ueberschaden).
        k.spieler(z, 1.0, 7.0, 10L, 500L);
        Farmurteil.Treffer t = k.nimm(z);
        assertNotNull(t);
        assertEquals(1.0, t.spielerSchaden(), 1e-9);
        int anteil = Farmurteil.anteilProzent(t.spielerSchaden(), 20.0);
        assertEquals(5, anteil);
        assertEquals(Farmurteil.Grund.ANTEIL,
                Farmurteil.urteil(true, true, anteil, 50, false, false, false));
        // Ohne Spieler als Toeter (Lava-, Cramming-Farm): kein Ertrag.
        assertEquals(Farmurteil.Grund.OHNE_SPIELER,
                Farmurteil.urteil(true, false, 0, 50, false, false, false));
        // Regel ertrag aus: erlaubt.
        assertEquals(Farmurteil.Grund.ERLAUBT,
                Farmurteil.urteil(false, false, 0, 50, false, false, false));
    }

    @Test
    @DisplayName("C49-K7: Schwert von voll - 100 %; Feueraspekt zaehlt 60 Ticks nach")
    void schwertUndNachwirkung() {
        Farmurteil.Trefferkarte k = new Farmurteil.Trefferkarte();
        UUID z = UUID.randomUUID();
        k.spieler(z, 20.0, 7.0, 0L, 0L);
        k.fremd(z, "fire_tick", 13.0, 1.0, 20L, 1000L, Farmschutzwerte.ERTRAG_VORGABE);
        k.fremd(z, "fire_tick", 12.0, 1.0, 40L, 2000L, Farmschutzwerte.ERTRAG_VORGABE);
        k.fremd(z, "fire_tick", 11.0, 1.0, 60L, 3000L, Farmschutzwerte.ERTRAG_VORGABE);
        // Nach 61 Ticks zaehlt das Feuer nicht mehr - und eine fremde Ursache nie.
        k.fremd(z, "fire_tick", 10.0, 1.0, 61L, 3050L, Farmschutzwerte.ERTRAG_VORGABE);
        k.fremd(z, "entity_attack", 9.0, 5.0, 30L, 1500L, Farmschutzwerte.ERTRAG_VORGABE);
        assertEquals(10.0, k.nimm(z).spielerSchaden(), 1e-9);
        assertEquals(50, Farmurteil.anteilProzent(10.0, 20.0));
        assertEquals(49, Farmurteil.anteilProzent(9.99, 20.0));
        assertEquals(100, Farmurteil.anteilProzent(26.0, 20.0), "Heilung: hoechstens 100");
        assertEquals(Farmurteil.Grund.ERLAUBT,
                Farmurteil.urteil(true, true, 50, 50, false, false, false));
        assertEquals(Farmurteil.Grund.ANTEIL,
                Farmurteil.urteil(true, true, 49, 50, false, false, false));
        assertEquals(5.0, Farmurteil.zaehlbar(100.0, 5.0), 1e-9);
        assertEquals(0.0, Farmurteil.zaehlbar(3.0, 0.0), 1e-9);
    }

    @Test
    @DisplayName("C49-K8: Dichte - der 40. Tod gibt noch, der 41. ruht; Umkreis und Zeit")
    void dichte() {
        Farmurteil.Dichtezaehler d = new Farmurteil.Dichtezaehler();
        Farmschutzwerte.Dichte w = Farmschutzwerte.DICHTE_VORGABE;
        for (int i = 1; i <= 40; i++) {
            assertFalse(d.zaehle("freimarken:hochwald", "zombie", i % 5, 0, i * 1000L, w),
                    "Tod " + i);
        }
        assertTrue(d.zaehle("freimarken:hochwald", "zombie", 0, 0, 41_000L, w), "Tod 41");
        // Andere Art, anderer Ort (33 weg), andere Welt: frei.
        assertFalse(d.zaehle("freimarken:hochwald", "skeleton", 0, 0, 42_000L, w));
        assertFalse(d.zaehle("freimarken:hochwald", "zombie", 0, 40, 42_000L, w));
        assertFalse(d.zaehle("freimarken:nether", "zombie", 0, 0, 42_000L, w));
        // Zehn Minuten spaeter sind die alten Tode vergessen.
        assertFalse(d.zaehle("freimarken:hochwald", "zombie", 0, 0, 41_000L + 600_001L, w));
        assertEquals(Farmurteil.Grund.DICHTE,
                Farmurteil.urteil(true, true, 100, 50, false, false, true));
    }

    @Test
    @DisplayName("C49-K9: Herkunft und Spawner - Reihenfolge der Gruende")
    void herkunftUndSpawner() {
        assertFalse(Farmurteil.zuWeit(true, 48.0, 0.0, 0.0, 48));
        assertTrue(Farmurteil.zuWeit(true, 48.0, 1.0, 0.0, 48));
        assertTrue(Farmurteil.zuWeit(false, 0.0, 0.0, 0.0, 48), "andere Welt");
        assertEquals(Farmurteil.Grund.SPAWNER,
                Farmurteil.urteil(true, true, 100, 50, true, true, true));
        assertEquals(Farmurteil.Grund.HERKUNFT,
                Farmurteil.urteil(false, true, 0, 50, false, true, true));
        assertTrue(Farmurteil.nachwirkung("lava", 60L, 0L, Farmschutzwerte.ERTRAG_VORGABE));
        assertFalse(Farmurteil.nachwirkung("lava", 60L, -1L, Farmschutzwerte.ERTRAG_VORGABE));
    }

    @Test
    @DisplayName("C49-K10: nie-besitz lesen; Dichteweg - Spross folgt, Zucht frei, Ei zaehlt")
    void nieBesitzUndDichteweg() {
        // Fehlt nie-besitz: die Vorgabe (Drowned-Schale, Hauptmann-Banner).
        assertEquals(Set.of("nautilus_shell"),
                lies(karte("ertrag", karte())).werte().ertrag().nieBesitz("drowned"));
        assertEquals(Set.of("white_banner"),
                Farmschutzwerte.ERTRAG_VORGABE.nieBesitz("pillager"));
        assertEquals(Set.of(), Farmschutzwerte.ERTRAG_VORGABE.nieBesitz("zombie"));
        // Eigene Liste mit einer unbekannten Art und einem unbekannten Gegenstand.
        Farmschutzleser.Ergebnis e = Farmschutzleser.lies(karte("ertrag", karte("nie-besitz",
                        karte("drowned", List.of("nautilus_shell", "kein_ding"),
                                "minecraft:zombie", List.of("nautilus_shell"),
                                "kein_wesen", List.of("nautilus_shell")))),
                WELTEN, SCHLUESSEL, p -> true, u -> true,
                w -> Set.of("drowned", "zombie").contains(w),
                g -> g.equals("nautilus_shell"));
        assertEquals(Map.of("drowned", Set.of("nautilus_shell"),
                "zombie", Set.of("nautilus_shell")), e.werte().ertrag().nieBesitz());
        assertEquals(List.of(
                "config.yml farmschutz.ertrag.nie-besitz.drowned: \"kein_ding\" ist keine"
                        + " bekannte Gegenstand - uebersprungen.",
                "config.yml farmschutz.ertrag.nie-besitz: \"kein_wesen\" ist keine bekannte"
                        + " Wesensart - uebersprungen."), e.klagen());
        // {} schaltet ab, eine Liste statt Abschnitt wird beklagt (Vorgabe gilt).
        assertEquals(Map.of(), lies(karte("ertrag", karte("nie-besitz", karte())))
                .werte().ertrag().nieBesitz());
        Farmschutzleser.Ergebnis falsch = lies(karte("ertrag", karte("nie-besitz",
                List.of("nautilus_shell"))));
        assertEquals(Farmschutzwerte.NIE_BESITZ_VORGABE, falsch.werte().ertrag().nieBesitz());
        assertEquals(1, falsch.klagen().size(), falsch.klagen().toString());

        assertEquals(Farmurteil.Dichteweg.FOLGT, Farmurteil.dichteweg("SLIME_SPLIT"));
        assertEquals(Farmurteil.Dichteweg.FREI, Farmurteil.dichteweg("BREEDING"));
        assertEquals(Farmurteil.Dichteweg.ZAEHLT, Farmurteil.dichteweg("EGG"));
        assertEquals(Farmurteil.Dichteweg.ZAEHLT, Farmurteil.dichteweg("NATURAL"));
        assertEquals(Farmurteil.Dichteweg.ZAEHLT, Farmurteil.dichteweg(null));

        // voll fragt nur: es zaehlt nicht mit und ist erst nach dem 41. Tod wahr.
        Farmurteil.Dichtezaehler d = new Farmurteil.Dichtezaehler();
        Farmschutzwerte.Dichte w = Farmschutzwerte.DICHTE_VORGABE;
        assertFalse(d.voll("freimarken:hochwald", "slime", 0, 0, 1_000L, w), "leer");
        for (int i = 1; i <= 40; i++) {
            d.zaehle("freimarken:hochwald", "slime", 0, 0, 1_000L, w);
            assertFalse(d.voll("freimarken:hochwald", "slime", 0, 0, 1_000L, w), "nach " + i);
        }
        assertTrue(d.zaehle("freimarken:hochwald", "slime", 0, 0, 1_000L, w),
                "voll hat nicht mitgezaehlt - erst dieser ist der 41. gezaehlte Tod");
        assertTrue(d.voll("freimarken:hochwald", "slime", 0, 0, 1_000L, w));
        assertFalse(d.voll("freimarken:hochwald", "slime", 0, 0, 1_000L + 600_001L, w),
                "zehn Minuten spaeter vergessen");
    }

    @Test
    @DisplayName("C49-K11: Stammort - Text, nah bis genau umkreis, Spross am Stammort und fern")
    void stammortUndSpross() {
        String hw = "freimarken:hochwald";
        Farmurteil.Stammort s = new Farmurteil.Stammort(hw, 10, -20, false);
        assertEquals("freimarken:hochwald|10|-20|0", s.text());
        assertEquals(s, Farmurteil.Stammort.aus(s.text()));
        assertEquals(new Farmurteil.Stammort(hw, 10, -20, true),
                Farmurteil.Stammort.aus("freimarken:hochwald|10|-20|1"));
        for (String kaputt : new String[] {null, "", "kaputt", "w|1|2", "w|x|2|0", "w|1|2|2",
                "|1|2|0", "w|1|2|0|9"}) {
            assertNull(Farmurteil.Stammort.aus(kaputt), String.valueOf(kaputt));
        }
        // Nah wie der Dichtezaehler: genau umkreis ist nah, einer mehr fern; andere Welt fern.
        assertTrue(s.nah(hw, 42, -20, 32));
        assertFalse(s.nah(hw, 43, -20, 32));
        assertTrue(s.nah(hw, 32, 2, 32), "22/22 schraeg = 31,1");
        assertFalse(s.nah("minecraft:the_nether", 10, -20, 32), "andere Welt");

        Farmschutzwerte.Dichte w = Farmschutzwerte.DICHTE_VORGABE;
        Farmurteil.Dichtezaehler d = new Farmurteil.Dichtezaehler();
        // Am Stammort zaehlt der Spross nicht: 100 Sprosse, der Ort bleibt leer.
        for (int i = 0; i < 100; i++) {
            assertFalse(d.spross(s, hw, "slime", 20, -20, 1_000L, w));
        }
        assertFalse(d.voll(hw, "slime", 10, -20, 1_000L, w));
        // Fern (60 Bloecke) zaehlt er selbst: der 41. am fernen Ort ruht.
        for (int i = 1; i <= 41; i++) {
            assertEquals(i > 40, d.spross(s, hw, "slime", 10, 40, 1_000L, w), "fern " + i);
        }
        // Am Stammort ruht er, sobald der Stammort ODER sein Todesort voll ist.
        assertFalse(d.spross(s, hw, "slime", 10, -20, 1_000L, w), "Stammort noch leer");
        assertTrue(d.spross(s, hw, "slime", 10, 10, 1_000L, w),
                "30 Bloecke vom Stamm - noch nah -, aber der Todesort (30 vom fernen) ist voll");
        // Der Stamm ruhte: der Spross ruht nah wie fern, auch nach dem Vergessen.
        Farmurteil.Stammort ruhte = new Farmurteil.Stammort(hw, 500, 500, true);
        assertTrue(d.spross(ruhte, hw, "slime", 500, 500, 99_000_000L, w));
        assertTrue(d.spross(ruhte, hw, "slime", 500, 900, 99_000_000L, w));
        // Ohne Stammort: nur fragen am Todesort, wie vor der Behebung.
        assertFalse(d.spross(null, hw, "slime", 1000, 1000, 1_000L, w));
        assertFalse(d.voll(hw, "slime", 1000, 1000, 1_000L, w));
    }
}
