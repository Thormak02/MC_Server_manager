package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerablage.Stand;
import de.freimarken.kern.Gegnerablage.Weg;
import de.freimarken.kern.Gegnerwerte.Anteilwerte;
import de.freimarken.kern.Gegnerwerte.Ortsregel;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Minibosse G1 [12.12.2026, Q45]: Leser, Ortsregel, Topf, Beute, Geldweg - ohne Bukkit. */
@DisplayName("Gegner G1 (Bahn Q45)")
@SuppressWarnings("unchecked")
class GegnerBahnQ45Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000045011");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000045012");
    private static final UUID CARL = UUID.fromString("00000000-0000-0000-0000-000000045013");
    private static final Instant T0 = Instant.parse("2026-12-12T22:00:00Z");
    private static final Set<String> TYPEN = Set.of("ruf", "kreis", "wurf");
    private static final Gegnerleser.Weltlage LAGE = new Gegnerleser.Weltlage(
            Map.of("hochwald", "gewoehnlich", "markt", "raster", "stadt", "flach",
                    "felder", "stadtfelder", "ruhe", "gewoehnlich", "wolken", "wolken"),
            Set.of("ruhe"));

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> aus = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            aus.put((String) kv[i], kv[i + 1]);
        }
        return aus;
    }

    private static Map<String, Object> boss() {
        return m("stufe", "miniboss", "basis", "wolf", "anzeige", "Grauschatten",
                "attribute", m("max_health", 130),
                "topf", 600, "lockmittel-preis", 600, "beute", "grau",
                "bausteine", m("rudel", m("typ", "ruf", "wesen", "wolf", "anzahl", 2)));
    }

    private static Map<String, Object> datei() {
        return m("an", true,
                "beute", m("grau", m("wuerfe", 2, "zeilen", m(
                        "knochen", m("gegenstand", "bone", "menge", List.of(1, 3), "gewicht", 10),
                        "gold", m("gegenstand", "gold_ingot", "gewicht", 2),
                        "leer", m("nichts", true, "gewicht", 5)))),
                "arten", m("grauschatten", boss()),
                "welten", m("hochwald", m("grauschatten", m("ort", "offen",
                        "abklingzeit-minuten", 720, "lockmittel", true,
                        "wild", m("ersetzt", List.of("wolf"), "chance-promille", 2,
                                "zeit", "nacht")))));
    }

    private static Gegnerleser.Ergebnis lies(Map<String, Object> d) {
        return Gegnerleser.lies(d, LAGE, TYPEN, w -> Set.of("wolf", "zombie").contains(w),
                g -> !g.isEmpty() && !g.contains(" "), t -> !t.equals("dust"));
    }

    // ------------------------------------------------------------------ Leser

    @Test
    @DisplayName("45q-1 Leser: eine gute Datei hat keine Klage, Beute gold_ingot ist erlaubt")
    void guteDatei() {
        Gegnerleser.Ergebnis e = lies(datei());
        assertEquals(List.of(), e.klagen());
        assertEquals(1, e.werte().arten().size());
        assertEquals(3, e.werte().beute().get("grau").zeilen().size());
        assertNotNull(e.werte().auftritt("hochwald", "grauschatten").wild());
    }

    @Test
    @DisplayName("45q-2 Leser: ein Schluessel goldmark in einer Art - Klage, die Art faellt weg")
    void goldmarkSchluessel() {
        Map<String, Object> d = datei();
        Map<String, Object> art = boss();
        art.put("goldmark", 5);
        ((Map<String, Object>) d.get("arten")).put("grauschatten", art);
        Gegnerleser.Ergebnis e = lies(d);
        assertTrue(e.klagen().stream().anyMatch(k -> k.contains("goldmark")
                && k.contains("Goldmark gibt es bei Gegnern nie")), e.klagen().toString());
        assertTrue(e.werte().arten().isEmpty());
    }

    @Test
    @DisplayName("45q-3 Leser: Mending und Schmiedevorlagen als Beute klagen, die Zeile faellt weg")
    void gesperrteBeute() {
        Map<String, Object> d = datei();
        Map<String, Object> zeilen = (Map<String, Object>) ((Map<String, Object>)
                ((Map<String, Object>) d.get("beute")).get("grau")).get("zeilen");
        zeilen.put("buch", m("gegenstand", "enchanted_book", "verzauberungen", m("mending", 1)));
        zeilen.put("vorlage", m("gegenstand", "netherite_upgrade_smithing_template"));
        zeilen.put("zier", m("gegenstand", "wild_armor_trim_smithing_template"));
        Gegnerleser.Ergebnis e = lies(d);
        assertEquals(3, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).contains("mending"));
        assertTrue(e.klagen().get(1).contains("netherite_upgrade_smithing_template"));
        assertEquals(3, e.werte().beute().get("grau").zeilen().size());
    }

    @Test
    @DisplayName("45q-4 Leser: Welten der Art raster/flach/stadtfelder und im Frieden haben keine Gegner")
    void verboteneWelten() {
        for (String welt : List.of("markt", "stadt", "felder", "ruhe", "unbekannt")) {
            Map<String, Object> d = datei();
            ((Map<String, Object>) d.get("welten")).put(welt,
                    ((Map<String, Object>) d.get("welten")).get("hochwald"));
            Gegnerleser.Ergebnis e = lies(d);
            assertEquals(1, e.klagen().size(), welt + ": " + e.klagen());
            assertTrue(e.klagen().get(0).contains("welten." + welt), e.klagen().toString());
            assertFalse(e.werte().welten().containsKey(welt));
            assertTrue(e.werte().welten().containsKey("hochwald"));
        }
    }

    @Test
    @DisplayName("45q-5 Leser: unbekannter Baustein klagt und faellt weg, die Art bleibt")
    void unbekannterBaustein() {
        Map<String, Object> d = datei();
        Map<String, Object> art = boss();
        ((Map<String, Object>) art.get("bausteine")).put("feuer", m("typ", "flammenwand"));
        ((Map<String, Object>) d.get("arten")).put("grauschatten", art);
        Gegnerleser.Ergebnis e = lies(d);
        assertEquals(1, e.klagen().size());
        assertTrue(e.klagen().get(0).contains("unbekannter Baustein flammenwand"));
        assertEquals(1, e.werte().arten().get("grauschatten").bausteine().size());
    }

    @Test
    @DisplayName("45q-6 Leser: Lockmittel unter dem Topf gibt es nicht, Elite hat nie einen Topf")
    void lockmittelPreis() {
        Map<String, Object> d = datei();
        Map<String, Object> art = boss();
        art.put("lockmittel-preis", 500);
        ((Map<String, Object>) d.get("arten")).put("grauschatten", art);
        ((Map<String, Object>) d.get("arten")).put("moosling", m("stufe", "elite",
                "basis", "zombie", "topf", 300));
        Gegnerleser.Ergebnis e = lies(d);
        assertEquals(0L, e.werte().arten().get("grauschatten").lockmittelPreis());
        assertEquals(0L, e.werte().arten().get("moosling").topf());
        assertEquals(3, e.werte().arten().get("moosling").lohnFaktor());
        // Lockmittel im Auftritt, aber die Art hat keins mehr: Klage, wild bleibt.
        assertFalse(e.werte().auftritt("hochwald", "grauschatten").lockmittel());
        assertEquals(3, e.klagen().size(), e.klagen().toString());
    }

    @Test
    @DisplayName("45q-7 Obergrenze: Topf mal Runden je Tag, nur wild und Truhenwache")
    void obergrenze() {
        Gegnerwerte w = lies(datei()).werte();
        // 600 Mark, 720 Minuten -> 2 Runden je Tag.
        assertEquals(1200L, Gegnerleser.obergrenzeJeTag(w));
        assertTrue(lies(datei()).bericht().get(1).contains("hoechstens 1200 Mark"));
        Map<String, Object> d = datei();
        ((Map<String, Object>) ((Map<String, Object>) ((Map<String, Object>) d.get("welten"))
                .get("hochwald")).get("grauschatten")).remove("wild");
        assertEquals(0L, Gegnerleser.obergrenzeJeTag(lies(d).werte()));
    }

    // ------------------------------------------------------------------ Ortsregel

    /** Eine gefaelschte Lage: Einheiten je Punkt aus einer Funktion. */
    private static Gegnerort.Lage lage(java.util.function.BiFunction<Integer, Integer,
            Optional<Einheit>> einheit, boolean meer, UUID eigentuemer) {
        return new Gegnerort.Lage() {
            @Override
            public Optional<Einheit> einheit(int x, int z) {
                return einheit.apply(x, z);
            }

            @Override
            public boolean ganzGebaut() {
                return false;
            }

            @Override
            public boolean imFrieden() {
                return false;
            }

            @Override
            public boolean istEigen(Einheit e, UUID spieler, int x, int z) {
                return spieler.equals(eigentuemer);
            }

            @Override
            public boolean offenesMeer(int x, int z) {
                return meer;
            }
        };
    }

    @Test
    @DisplayName("45q-8 Ortsregel offen: ein einziger Kreispunkt auf einem Grundstueck sperrt")
    void ortOffen() {
        Gegnerort.Lage leer = lage((x, z) -> Optional.empty(), false, null);
        assertTrue(Gegnerort.erlaubt(leer, 0, 0, 24, Ortsregel.OFFEN, null));
        Gegnerort.Lage rand = lage((x, z) -> x >= 24 ? Optional.of(new Einheit("grundstueck", 7))
                : Optional.empty(), false, null);
        assertFalse(Gegnerort.erlaubt(rand, 0, 0, 24, Ortsregel.OFFEN, null));
        assertTrue(Gegnerort.erlaubt(rand, 0, 0, 23, Ortsregel.OFFEN, null));
    }

    @Test
    @DisplayName("45q-9 Ortsregel: Stoerung der Ablage heisst nein, Meer braucht offenes Meer")
    void ortStoerungUndMeer() {
        Gegnerort.Lage stoerung = lage((x, z) -> {
            throw new IllegalStateException("Netz weg");
        }, true, null);
        assertFalse(Gegnerort.erlaubt(stoerung, 0, 0, 24, Ortsregel.OFFEN, null));
        assertTrue(Gegnerort.erlaubt(lage((x, z) -> Optional.empty(), true, null), 0, 0, 24,
                Ortsregel.MEER, null));
        assertFalse(Gegnerort.erlaubt(lage((x, z) -> Optional.empty(), false, null), 0, 0, 24,
                Ortsregel.MEER, null));
    }

    @Test
    @DisplayName("45q-10 Ortsregel eigene Einheit: nur der Eigentuemer, nur EINE Einheit unter allen Punkten")
    void ortEigeneEinheit() {
        Einheit insel = new Einheit("wolke", 3);
        Gegnerort.Lage ganz = lage((x, z) -> Optional.of(insel), false, ANNA);
        assertTrue(Gegnerort.erlaubt(ganz, 0, 0, 10, Ortsregel.EIGENE_EINHEIT, ANNA));
        assertFalse(Gegnerort.erlaubt(ganz, 0, 0, 10, Ortsregel.EIGENE_EINHEIT, BERT));
        assertFalse(Gegnerort.erlaubt(ganz, 0, 0, 10, Ortsregel.EIGENE_EINHEIT, null));
        Gegnerort.Lage zwei = lage((x, z) -> Optional.of(x > 5 ? new Einheit("wolke", 4)
                : insel), false, ANNA);
        assertFalse(Gegnerort.erlaubt(zwei, 0, 0, 10, Ortsregel.EIGENE_EINHEIT, ANNA));
        Gegnerort.Lage luecke = lage((x, z) -> x < -5 ? Optional.empty() : Optional.of(insel),
                false, ANNA);
        assertFalse(Gegnerort.erlaubt(luecke, 0, 0, 10, Ortsregel.EIGENE_EINHEIT, ANNA));
    }

    // ------------------------------------------------------------------ Topf

    private static final Anteilwerte W = Anteilwerte.VORGABE;

    @Test
    @DisplayName("45q-11 Topf: die Summe ist GENAU der Topf, der Rest geht an den Groessten")
    void topfSumme() {
        Gegnertopf.Teilung t = Gegnertopf.teile(List.of(
                new Gegnertopf.Beitrag(ANNA, null, 100, 0, 0, 0, false),
                new Gegnertopf.Beitrag(BERT, null, 100, 0, 0, 0, false),
                new Gegnertopf.Beitrag(CARL, null, 100, 0, 0, 0, false)), 300, 1000L, W);
        assertEquals(1000L, t.summe());
        assertEquals(List.of(334L, 333L, 333L),
                t.anteile().stream().map(Gegnertopf.Anteil::mark).toList());
    }

    @Test
    @DisplayName("45q-12 Topf: unter dem Mindestanteil faellt man heraus, der Rest wird hochgerechnet")
    void mindestanteil() {
        Gegnertopf.Teilung t = Gegnertopf.teile(List.of(
                new Gegnertopf.Beitrag(ANNA, null, 196, 0, 0, 0, false),
                new Gegnertopf.Beitrag(BERT, null, 4, 0, 0, 0, false)), 200, 900L, W);
        assertEquals(1, t.anteile().size());
        assertEquals(ANNA, t.anteile().get(0).spieler());
        assertEquals(900L, t.anteile().get(0).mark());
    }

    @Test
    @DisplayName("45q-13 Topf: Zweitkonten einer Adresse sind EIN Teilnehmer und schaffen kein Geld")
    void zweitkonten() {
        Gegnertopf.Teilung allein = Gegnertopf.teile(List.of(
                new Gegnertopf.Beitrag(ANNA, null, 100, 0, 0, 0, false),
                new Gegnertopf.Beitrag(BERT, null, 100, 0, 0, 0, false)), 200, 600L, W);
        Gegnertopf.Teilung zusammen = Gegnertopf.teile(List.of(
                new Gegnertopf.Beitrag(ANNA, "adresse-1", 100, 0, 0, 0, false),
                new Gegnertopf.Beitrag(BERT, null, 100, 0, 0, 0, false),
                new Gegnertopf.Beitrag(CARL, "adresse-1", 50, 0, 0, 0, false)), 250, 600L, W);
        assertEquals(600L, allein.summe());
        assertEquals(600L, zusammen.summe());
        assertEquals(2, zusammen.anteile().size());
        assertEquals(ANNA, zusammen.anteile().get(0).spieler());
        assertEquals(360L, zusammen.anteile().get(0).mark());
    }

    @Test
    @DisplayName("45q-14 Topf: unter 70 % Spielerschaden (Lava, Golem) zahlt der Topf nichts")
    void spielerschaden() {
        Gegnertopf.Teilung t = Gegnertopf.teile(List.of(
                new Gegnertopf.Beitrag(ANNA, null, 60, 0, 0, 0, false)), 100, 600L, W);
        assertTrue(t.verfallen());
        assertEquals(0L, t.summe());
        Gegnertopf.Teilung genug = Gegnertopf.teile(List.of(
                new Gegnertopf.Beitrag(ANNA, null, 70, 0, 0, 0, false)), 100, 600L, W);
        assertFalse(genug.verfallen());
        assertEquals(600L, genug.summe());
    }

    @Test
    @DisplayName("45q-15 Topf: Jaeger mal 1,25, Heilung zaehlt, Dabeistehen hoechstens 15 %")
    void jaegerHeilungAnwesenheit() {
        Gegnertopf.Teilung t = Gegnertopf.teile(List.of(
                new Gegnertopf.Beitrag(ANNA, null, 100, 0, 0, 0, true),
                new Gegnertopf.Beitrag(BERT, null, 0, 125, 0, 0, false)), 100, 1000L, W);
        // Anna 100*100*1,25 = 12500, Bert 125*80 = 10000.
        assertEquals(12500L, t.anteile().get(0).punkte());
        assertEquals(10000L, t.anteile().get(1).punkte());
        Gegnertopf.Teilung steher = Gegnertopf.teile(List.of(
                new Gegnertopf.Beitrag(ANNA, null, 100, 0, 0, 0, false),
                new Gegnertopf.Beitrag(BERT, null, 0, 0, 0, 600, false)), 100, 1000L, W);
        assertEquals(150, steher.anteile().get(1).promille());
    }

    // ------------------------------------------------------------------ Beute

    private static java.util.function.IntUnaryOperator folge(int... werte) {
        Deque<Integer> d = new ArrayDeque<>();
        for (int w : werte) {
            d.add(w);
        }
        return n -> Math.min(n - 1, d.isEmpty() ? 0 : d.poll());
    }

    @Test
    @DisplayName("45q-16 Beute: der Wurf folgt den Gewichten, nichts gibt keinen Fund")
    void beutewurf() {
        Gegnerwerte.Beutetabelle t = lies(datei()).werte().beute().get("grau");
        // Summe 17: 0..9 knochen, 10..11 gold, 12..16 nichts. Wurf 1: 3 -> knochen, Menge
        // 1 + 2 = 3; Wurf 2: 15 -> nichts.
        List<Gegnerbeute.Fund> f = Gegnerbeute.wirf(t, folge(3, 2, 15));
        assertEquals(1, f.size());
        assertEquals("bone", f.get(0).zeile().gegenstand());
        assertEquals(3, f.get(0).menge());
        List<Gegnerbeute.Fund> g = Gegnerbeute.wirf(t, folge(10, 0, 11, 0));
        assertEquals(List.of("gold_ingot", "gold_ingot"),
                g.stream().map(x -> x.zeile().gegenstand()).toList());
        assertTrue(Gegnerbeute.wirf(null, folge()).isEmpty());
    }

    // ------------------------------------------------------------------ Geldweg

    @Test
    @DisplayName("45q-17 Geldweg: ein Sieg zahlt GENAU EINMAL, der zweite Aufruf bucht nichts")
    void siegEinmal() {
        SpeicherKasse kasse = new SpeicherKasse(0L);
        Gegnerbuch buch = new Gegnerbuch(new SpeicherGegner(), kasse, new Speicherzug());
        UUID k = buch.beginne("hochwald", "grauschatten", Weg.WILD, null, 0L, T0);
        List<Gegnertopf.Anteil> a = List.of(new Gegnertopf.Anteil(ANNA, 10L, 600, 360L),
                new Gegnertopf.Anteil(BERT, 5L, 400, 240L));
        assertTrue(buch.sieg(k, a));
        assertFalse(buch.sieg(k, a));
        assertEquals(360L, kasse.guthaben(ANNA));
        assertEquals(240L, kasse.guthaben(BERT));
        assertEquals(2, buch.ablage().anteile(k).size());
        assertFalse(buch.rueckzug(k));
    }

    @Test
    @DisplayName("45q-18 Geldweg: Neustart erstattet nur das Lockmittel, einmal; wild geht auf Rueckzug")
    void neustartErstattung() {
        SpeicherGegner ablage = new SpeicherGegner();
        SpeicherKasse kasse = new SpeicherKasse(0L);
        Gegnerbuch buch = new Gegnerbuch(ablage, kasse, new Speicherzug());
        UUID lock = buch.beginne("hochwald", "grauschatten", Weg.LOCKMITTEL, ANNA, 600L, T0);
        UUID wild = buch.beginne("hochwald", "grauschatten", Weg.WILD, null, 0L, T0);
        UUID flucht = buch.beginne("hochwald", "grauschatten", Weg.LOCKMITTEL, BERT, 600L, T0);
        assertTrue(buch.rueckzug(flucht));
        assertEquals(1, buch.erstatteNachNeustart().size());
        assertEquals(600L, kasse.guthaben(ANNA));
        assertEquals(0L, kasse.guthaben(BERT));
        assertEquals(Stand.ERSTATTET, ablage.kampf(lock).stand());
        assertEquals(Stand.RUECKZUG, ablage.kampf(wild).stand());
        assertTrue(buch.erstatteNachNeustart().isEmpty());
        assertEquals(600L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("45q-19 Abklingzeit: im Speicher UND in der Ablage, ein neues Buch kennt sie")
    void abklingzeit() {
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
        assertTrue(buch.frei("hochwald", "grauschatten", T0));
        buch.verbrauche("hochwald", "grauschatten", T0, 720);
        assertFalse(buch.frei("hochwald", "grauschatten", T0.plusSeconds(719 * 60)));
        Gegnerbuch neu = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
        assertFalse(neu.frei("hochwald", "grauschatten", T0.plusSeconds(719 * 60)));
        assertTrue(neu.frei("hochwald", "grauschatten", T0.plusSeconds(720 * 60)));
        assertTrue(neu.frei("kornmark", "grauschatten", T0));
        assertEquals(1, neu.leereWelt("hochwald"));
        assertTrue(neu.frei("hochwald", "grauschatten", T0));
    }

    @Test
    @DisplayName("45q-20 Lockmittel: Kauf ist eine Senke, ohne Geld nichts gebucht")
    void lockmittelKauf() {
        SpeicherKasse kasse = new SpeicherKasse(1000L);
        Gegnerbuch buch = new Gegnerbuch(new SpeicherGegner(), kasse, new Speicherzug());
        assertTrue(buch.kaufeLockmittel(ANNA, 900L));
        assertEquals(100L, kasse.guthaben(ANNA));
        assertFalse(buch.kaufeLockmittel(ANNA, 900L));
        assertEquals(100L, kasse.guthaben(ANNA));
        assertNull(buch.ablage().kampf(UUID.randomUUID()));
    }

    @Test
    @DisplayName("45q-21 Bausteintakt: Abstand, Lebensanteil und einmal entscheiden das Feuern")
    void bausteintakt() {
        Gegnerwerte.Baustein alle = new Gegnerwerte.Baustein("k", "kreis",
                m("alle-sekunden", 12));
        assertTrue(Bausteintakt.faellig(0L, -1L, alle, 100.0));
        assertFalse(Bausteintakt.faellig(11_999L, 0L, alle, 100.0));
        assertTrue(Bausteintakt.faellig(12_000L, 0L, alle, 100.0));
        Gegnerwerte.Baustein spaet = new Gegnerwerte.Baustein("r", "ruf",
                m("ab-leben-prozent", 50, "einmal", true));
        assertFalse(Bausteintakt.faellig(0L, -1L, spaet, 50.1));
        assertTrue(Bausteintakt.faellig(0L, -1L, spaet, 50.0));
        assertFalse(Bausteintakt.faellig(999_999L, 0L, spaet, 10.0));
    }

    @Test
    @DisplayName("45q-22 Leser: eine Beutezeile, die gold heisst, ist ein NAME und kein Goldmark-Schluessel")
    void goldAlsName() {
        Gegnerleser.Ergebnis e = lies(datei());
        assertTrue(e.werte().beute().get("grau").zeilen().stream()
                .anyMatch(z -> z.name().equals("gold")));
        Map<String, Object> d = datei();
        ((Map<String, Object>) ((Map<String, Object>) ((Map<String, Object>) ((Map<String, Object>)
                d.get("beute")).get("grau")).get("zeilen")).get("gold")).put("goldmark", 1);
        Gegnerleser.Ergebnis f = lies(d);
        assertEquals(1, f.klagen().size(), f.klagen().toString());
        assertTrue(f.klagen().get(0).contains("zeilen.gold.goldmark"), f.klagen().toString());
    }

    // ------------------------------------------------------------------ Runde 46 (G3/G4)

    @Test
    @DisplayName("45q-n1 Gruppen: Zweitkonten ueber eine Kette sind EINE Gruppe, Unbekannte allein")
    void gruppenKette() {
        UUID dora = UUID.fromString("00000000-0000-0000-0000-000000045014");
        // DORA steht VORN in der Reihenfolge, ist aber nicht die kleinste Kennung: der Name
        // kommt aus der Kennung, nicht aus der Reihenfolge.
        Map<UUID, String> g = Gegnertopf.gruppen(List.of(dora, CARL, BERT, ANNA), Map.of(
                CARL, Set.of(BERT), BERT, Set.of(ANNA, CARL)));
        assertEquals(ANNA.toString(), g.get(CARL));
        assertEquals(ANNA.toString(), g.get(BERT));
        assertEquals(ANNA.toString(), g.get(ANNA));
        assertEquals(dora.toString(), g.get(dora));
        // Ein geteiltes Konto, das nicht mitkaempft, verbindet niemanden.
        Map<UUID, String> h = Gegnertopf.gruppen(List.of(ANNA, CARL), Map.of(
                ANNA, Set.of(BERT), CARL, Set.of(BERT)));
        assertEquals(ANNA.toString(), h.get(ANNA));
        assertEquals(CARL.toString(), h.get(CARL));
    }

    @Test
    @DisplayName("45q-n2 Topf mit Gruppen aus der Kette: ein Anteil, kein Geld dazu")
    void gruppenImTopf() {
        Map<UUID, String> g = Gegnertopf.gruppen(List.of(ANNA, BERT), Map.of(BERT, Set.of(ANNA)));
        List<Gegnertopf.Beitrag> b = List.of(
                new Gegnertopf.Beitrag(ANNA, g.get(ANNA), 60, 0, 0, 0, false),
                new Gegnertopf.Beitrag(BERT, g.get(BERT), 40, 0, 0, 0, false));
        Gegnertopf.Teilung t = Gegnertopf.teile(b, 100, 600, Anteilwerte.VORGABE);
        assertEquals(1, t.anteile().size());
        assertEquals(ANNA, t.anteile().get(0).spieler());
        assertEquals(600L, t.summe());
    }

    @Test
    @DisplayName("45q-n3 Weltreset: nur eine GEMERKTE Welt mit neuer Kennung ist neu; leereWelt leert nur sie")
    void weltreset() {
        assertEquals(List.of("kornmark"), Gegnerbuch.neueWelten(
                Map.of("kornmark", "a", "hochwald", "h"),
                new LinkedHashMap<>(Map.of("kornmark", "b", "hochwald", "h", "vogtei", "v"))));
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
        buch.verbrauche("kornmark", "borstenvater", T0, 720);
        buch.verbrauche("hochwald", "grauschatten", T0, 720);
        for (String welt : Gegnerbuch.neueWelten(Map.of("kornmark", "a"), Map.of("kornmark", "b"))) {
            buch.leereWelt(welt);
        }
        assertTrue(buch.frei("kornmark", "borstenvater", T0.plusSeconds(60)));
        assertFalse(buch.frei("hochwald", "grauschatten", T0.plusSeconds(60)));
    }

    @Test
    @DisplayName("45q-n4 Sieg mit verfallenem Topf: Zeile VERFALLEN, kein Geld, genau einmal")
    void siegVerfallen() {
        SpeicherKasse kasse = new SpeicherKasse(0L);
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch buch = new Gegnerbuch(ablage, kasse, new Speicherzug());
        UUID k = buch.beginne("hochwald", "grauschatten", Weg.WILD, null, 0L, T0);
        List<Gegnertopf.Anteil> a = List.of(new Gegnertopf.Anteil(ANNA, 10L, 1000, 0L));
        assertTrue(buch.sieg(k, a, true));
        assertFalse(buch.sieg(k, a, false));
        assertEquals(Stand.VERFALLEN, ablage.kampf(k).stand());
        assertEquals(0L, kasse.guthaben(ANNA));
        UUID k2 = buch.beginne("hochwald", "grauschatten", Weg.WILD, null, 0L, T0);
        assertTrue(buch.sieg(k2, a, false));
        assertEquals(Stand.SIEG, ablage.kampf(k2).stand());
    }

    @Test
    @DisplayName("45q-n5 Leser: Partikel mit Datenpflicht klagt, Lockmittel-Gegenstand und Jaeger-Beruf")
    void leserPartikelLockmittelJaeger() {
        Map<String, Object> d = datei();
        Map<String, Object> art = (Map<String, Object>) ((Map<String, Object>) d.get("arten"))
                .get("grauschatten");
        art.put("partikel", "dust");
        art.put("lockmittel-gegenstand", "goat_horn");
        art.put("lockmittel-name", "Waldhorn");
        ((Map<String, Object>) art.get("bausteine")).put("ring", m("typ", "kreis",
                "partikel", "dust"));
        d.put("anteil", m("jaeger-beruf", "Jaeger"));
        Gegnerleser.Ergebnis e = lies(d);
        assertEquals(2, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).contains("arten.grauschatten.partikel: dust"),
                e.klagen().toString());
        assertTrue(e.klagen().get(1).contains("bausteine.ring.partikel: dust"),
                e.klagen().toString());
        Gegnerwerte.Art a = e.werte().arten().get("grauschatten");
        assertNull(a.partikel());
        assertEquals("goat_horn", a.lockmittelGegenstand());
        assertEquals("Waldhorn", a.lockmittelName());
        assertEquals("jaeger", e.werte().anteil().jaegerBeruf());
        // Ohne Angaben: paper und die Anzeige der Art.
        Gegnerwerte.Art b = lies(datei()).werte().arten().get("grauschatten");
        assertEquals("paper", b.lockmittelGegenstand());
        assertEquals("Grauschatten", b.lockmittelName());
    }

    @Test
    @DisplayName("45q-n6 Titel: Vogtei zaehlt zur Kornmark, Stufen nach Siegen, kaputte Zeilen klagen")
    void titelstufen() {
        Map<String, Object> d = datei();
        d.put("titel", m("zaehlt-als", m("vogtei", "kornmark"),
                "welten", m("kornmark", List.of(m("ab", 1, "kosmetik", "titel-a"),
                                m("ab", 10, "kosmetik", "titel-b"), m("ab", 0, "kosmetik", "x")),
                        "vogtei", List.of(m("ab", 1, "kosmetik", "titel-v")))));
        Gegnerleser.Ergebnis e = lies(d);
        assertEquals(2, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).contains("titel.welten.kornmark"), e.klagen().toString());
        assertTrue(e.klagen().get(1).contains("titel.welten.vogtei"), e.klagen().toString());
        Gegnerwerte.Titelwerte t = e.werte().titel();
        assertEquals("kornmark", t.titelwelt("vogtei"));
        assertEquals("hochwald", t.titelwelt("hochwald"));
        assertEquals(Set.of("kornmark", "vogtei"), t.weltenFuer("kornmark"));
        assertEquals(List.of(), t.zustehend("kornmark", 0));
        assertEquals(List.of("titel-a"), t.zustehend("kornmark", 9));
        assertEquals(List.of("titel-a", "titel-b"), t.zustehend("kornmark", 10));
        assertEquals(List.of(), t.zustehend("vogtei", 50));
        // Ohne Abschnitt: keine Titel.
        assertTrue(lies(datei()).werte().titel().welten().isEmpty());
    }
}
