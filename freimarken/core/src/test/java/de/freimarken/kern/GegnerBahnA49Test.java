package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerablage.Stand;
import de.freimarken.kern.Gegnerablage.Weg;
import de.freimarken.kern.Gegnerbuch.Platzstand;
import de.freimarken.kern.Gegnerwerte.Auftritt;
import de.freimarken.kern.Gegnerwerte.Taktform;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn A49 - der Vanilla-Kern: Stufe vanilla, Schalter je Art, Takt in drei Formen mit
 * Platz, Ueberfaelle, Titelleitern je Art, Obergrenze und Beute-Riegel. Nur der Kern, ohne
 * Bukkit (die ausgelieferte Datei liest GegnerBahnQ45Test in paper).
 */
@DisplayName("Vanilla-Kern (Bahn A49)")
class GegnerBahnA49Test {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final Set<String> BAUSTEINE = Set.of("kreis", "ruf", "zorn", "treffer",
            "schild");
    private static final Gegnerleser.Weltlage LAGE = new Gegnerleser.Weltlage(
            Map.of("hochwald", "gewoehnlich", "nether", "gewoehnlich", "end", "gewoehnlich",
                    "stollenberg", "gewoehnlich", "kornmark", "gewoehnlich",
                    "hafenwerder", "inseln"),
            Set.of(), Set.of("hochwald"),
            Map.of("end", "ende", "nether", "nether", "hochwald", "normal",
                    "stollenberg", "normal", "kornmark", "normal", "hafenwerder", "normal"));

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> aus = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            aus.put((String) kv[i], kv[i + 1]);
        }
        return aus;
    }

    private static Gegnerleser.Ergebnis lies(Map<String, Object> d) {
        return Gegnerleser.lies(d, LAGE, BAUSTEINE, Set.of("ruf"), w -> true, g -> true,
                p -> true, u -> true, g -> Set.of("natural", "build_wither", "default")
                        .contains(g));
    }

    private static Map<String, Object> drache() {
        return m("anzeige", "Enderdrache", "stufe", "vanilla", "basis", "ender_dragon",
                "topf", 1300, "bleibt", true, "leine", 0, "gruppenzuschlag", false,
                "leiste", "vanilla", "mindest-prozent", 1);
    }

    private static Map<String, Object> wither() {
        return m("stufe", "vanilla", "basis", "wither", "topf", 1300, "bloecke", "vanilla",
                "vanilla-beute", "erbauer", "leine", 40, "leine-tiefe", 20);
    }

    private static Map<String, Object> datei(Map<String, Object> arten,
                                             Map<String, Object> welten) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("arten", arten);
        d.put("welten", welten);
        return d;
    }

    private static boolean klagt(Gegnerleser.Ergebnis e, String teil) {
        return e.klagen().stream().anyMatch(k -> k.contains(teil));
    }

    // ------------------------------------------------------------------ Leser

    @Test
    @DisplayName("49a-k1 Stufe vanilla mit Schaltern und drei Takt-Formen liest sich ohne Klage")
    void vanillaOhneKlage() {
        Gegnerleser.Ergebnis e = lies(datei(
                m("wither", wither(), "enderdrache", drache(),
                        "waechter", m("stufe", "vanilla", "basis", "elder_guardian",
                                "topf", 300)),
                m("nether", m("wither", m("abklingzeit-minuten", 720,
                                "gruende", List.of("build_wither"), "ankunft-abstand", 128,
                                "je-erbauer", 1, "hoechstens-je-welt", 2,
                                "erstattung", m("wither_skeleton_skull", 3, "soul_sand", 4))),
                        "end", m("enderdrache", m("termin", m("wochentag", "samstag",
                                        "uhrzeit", "20:00", "vorlauf-minuten", 10),
                                "kampf-hoechstens-minuten", 60, "wecken", List.of("abend"),
                                "ritual-radius", 4, "kampf-radius", 150,
                                "erstsieg-ei", "bezwinger")),
                        "kornmark", m("waechter", m("toepfe-je-tag", 2,
                                "struktur", "monument")))));
        assertEquals(List.of(), e.klagen());
        Gegnerwerte w = e.werte();
        Gegnerwerte.Art wi = w.arten().get("wither");
        assertTrue(wi.stufe().istVanilla() && wi.stufe().hatKampf() && !wi.stufe().istBoss());
        assertEquals(Gegnerwerte.Bloecke.VANILLA, wi.schalter().bloecke());
        assertEquals(Gegnerwerte.Vanillabeute.ERBAUER, wi.schalter().vanillaBeute());
        assertEquals(Gegnerwerte.Erfahrung.ANTEIL, wi.schalter().erfahrung());
        assertEquals(40, wi.leine(24));
        assertEquals(20, wi.leineTiefe(w.leineTiefe()));
        Gegnerwerte.Art dr = w.arten().get("enderdrache");
        assertTrue(dr.schalter().bleibt());
        assertEquals(0, dr.leine(24), "0 = keine Leine");
        assertEquals(1, dr.mindestProzent(5));
        assertEquals(Gegnerwerte.Leiste.VANILLA, dr.schalter().leiste());
        Gegnerwerte.Art wae = w.arten().get("waechter");
        assertEquals(24, wae.leine(24), "ohne eigenen Wert die allgemeine Leine");
        assertEquals(5, wae.mindestProzent(5));

        Auftritt aw = w.auftritt("nether", "wither");
        assertEquals(Taktform.ABKLINGZEIT, aw.takt().form());
        assertEquals(Set.of("build_wither"), aw.uebernahme().gruende());
        assertEquals(Map.of("wither_skeleton_skull", 3, "soul_sand", 4),
                aw.uebernahme().erstattung());
        assertEquals(128, aw.uebernahme().ankunftAbstand());
        Auftritt ad = w.auftritt("end", "enderdrache");
        assertEquals(Taktform.TERMIN, ad.takt().form());
        assertEquals(DayOfWeek.SATURDAY, ad.takt().termin().wochentag());
        assertEquals(LocalTime.of(20, 0), ad.takt().termin().uhrzeit());
        assertEquals(60, ad.kampfHoechstensMinuten());
        assertTrue(ad.uebernahme().weckeAmAbend());
        assertFalse(ad.uebernahme().ritualFrei(), "ohne ritual ist das Kristallritual gesperrt");
        assertEquals(150, ad.uebernahme().kampfRadius());
        Auftritt ak = w.auftritt("kornmark", "waechter");
        assertEquals(Taktform.TOEPFE_JE_TAG, ak.takt().form());
        assertEquals(2, ak.takt().toepfeJeTag());
        assertEquals("monument", ak.uebernahme().struktur());
        assertEquals(30, ak.kampfHoechstensMinuten(), "die Vorgabe");
        // Minibosse behalten ihren Takt: die Abklingzeit, ohne Uebernahme.
        assertNull(new Auftritt("hochwald", "x", Gegnerwerte.Ortsregel.OFFEN, 720, null, true,
                null, 0).uebernahme());
    }

    @Test
    @DisplayName("49a-k2 Klagen: zwei Takt-Formen, bloecke vanilla beim Drachen und in einer"
            + " Welt mit Besitz, Drache ausserhalb des Endes, Lockmittel, falsche Basis")
    void klagenVanilla() {
        Map<String, Object> drache = drache();
        drache.put("bloecke", "vanilla");
        drache.put("lockmittel-preis", 2000);
        Gegnerleser.Ergebnis e = lies(datei(
                m("enderdrache", drache, "wither", wither(),
                        "zombieboss", m("stufe", "vanilla", "basis", "zombie", "topf", 10),
                        "waerter", m("stufe", "vanilla", "basis", "warden", "topf", 10,
                                "bloecke", "vanilla")),
                m("end", m("enderdrache", m("abklingzeit-minuten", 720, "toepfe-je-tag", 1)),
                        "hochwald", m("wither", m("abklingzeit-minuten", 720),
                                "enderdrache", m("abklingzeit-minuten", 720)),
                        "nether", m("wither", m("termin", m("wochentag", "samstag",
                                "uhrzeit", 1200))))));
        // [R50 B50] Beim Drachen ist vanilla erlaubt: es schaltet den Blockschutz im
        // Kampfgebiet aus. Jede andere Art (hier der Waerter) klagt weiter und bekommt nie.
        assertFalse(klagt(e, "arten.enderdrache.bloecke"), e.klagen().toString());
        assertEquals(Gegnerwerte.Bloecke.VANILLA,
                e.werte().arten().get("enderdrache").schalter().bloecke());
        assertTrue(klagt(e, "arten.waerter.bloecke: vanilla gibt es nur beim Wither und beim"
                + " Enderdrachen"), e.klagen().toString());
        assertEquals(Gegnerwerte.Bloecke.NIE,
                e.werte().arten().get("waerter").schalter().bloecke());
        assertTrue(klagt(e, "Vanilla-Bosse ruft man wie im Spiel"), e.klagen().toString());
        assertEquals(0L, e.werte().arten().get("enderdrache").lockmittelPreis());
        assertTrue(klagt(e, "arten.zombieboss.basis"), e.klagen().toString());
        assertNull(e.werte().arten().get("zombieboss"));
        assertTrue(klagt(e, "welten.end.enderdrache: zwei Takt-Formen zugleich"),
                e.klagen().toString());
        assertNull(e.werte().auftritt("end", "enderdrache"));
        assertTrue(klagt(e, "welten.hochwald.wither: bloecke: vanilla"), e.klagen().toString());
        assertNull(e.werte().auftritt("hochwald", "wither"), "Hochwald hat Sicherungen");
        assertTrue(klagt(e, "welten.hochwald.enderdrache: der Enderdrache nur"),
                e.klagen().toString());
        assertTrue(klagt(e, "welten.nether.wither.termin.uhrzeit"), e.klagen().toString());
        assertNull(e.werte().auftritt("nether", "wither"));
    }

    @Test
    @DisplayName("49a-k3 Vanilla-Bosse sind nie wild, Lockmittel oder Truhenwache; Minibosse"
            + " kennen weder Termin noch Uebernahme; vanilla-Schalter wirken nur bei vanilla")
    void wegeGetrennt() {
        Gegnerleser.Ergebnis e = lies(datei(
                m("wither", wither(),
                        "grauschatten", m("stufe", "miniboss", "basis", "wolf", "topf", 600,
                                "bleibt", true, "leine", 30)),
                m("nether", m("wither", m("wild", m("ersetzt", List.of("ghast")),
                                "lockmittel", true)),
                        "hochwald", m("grauschatten", m("wild", m("ersetzt", List.of("zombie")),
                                "termin", m("wochentag", "montag", "uhrzeit", "10:00"),
                                "gruende", List.of("natural"))))));
        assertTrue(klagt(e, "welten.nether.wither.wild: Vanilla-Bosse erzeugt das Plugin nie"),
                e.klagen().toString());
        assertNull(e.werte().auftritt("nether", "wither").wild());
        assertTrue(klagt(e, "welten.hochwald.grauschatten.termin: nur bei Vanilla-Bossen"),
                e.klagen().toString());
        assertTrue(klagt(e, "welten.hochwald.grauschatten.gruende: nur bei Vanilla-Bossen"),
                e.klagen().toString());
        assertEquals(Taktform.ABKLINGZEIT, e.werte().auftritt("hochwald", "grauschatten")
                .takt().form());
        assertTrue(klagt(e, "arten.grauschatten.bleibt: nur bei stufe vanilla"),
                e.klagen().toString());
        assertEquals(30, e.werte().arten().get("grauschatten").leine(24),
                "die Leine je Art gilt auch fuer Minibosse");
    }

    @Test
    @DisplayName("49a-k4 Beute: Endkristall und Unheilvolle Flasche sind gesperrt, der Rest"
            + " der Tabelle bleibt")
    void beuteRiegel() {
        Map<String, Object> d = datei(m(), m());
        d.put("beute", m("t", m("wuerfe", 1, "zeilen", m(
                "kristall", m("gegenstand", "end_crystal"),
                "flasche", m("gegenstand", "ominous_bottle"),
                "perle", m("gegenstand", "ender_pearl")))));
        Gegnerleser.Ergebnis e = lies(d);
        assertTrue(klagt(e, "end_crystal ist als Beute gesperrt"), e.klagen().toString());
        assertTrue(klagt(e, "ominous_bottle ist als Beute gesperrt"), e.klagen().toString());
        assertEquals(1, e.werte().beute().get("t").zeilen().size());
    }

    @Test
    @DisplayName("49a-k5 Ueberfaelle und Titelleitern je Art: gelesen, mit Klagen")
    void ueberfallUndTitel() {
        Map<String, Object> d = datei(m("wither", wither(),
                "hauptmann", m("stufe", "elite", "basis", "pillager"),
                "grauschatten", m("stufe", "miniboss", "basis", "wolf")), m());
        d.put("beute", m("ueberfall", m("wuerfe", 1, "zeilen",
                m("bolzen", m("gegenstand", "arrow")))));
        d.put("ueberfall", m("welten", List.of("hochwald", "kornmark", "markstadt"),
                "pruef-radius", 112, "hoechstens-gleichzeitig", 3, "beute", "ueberfall",
                "hauptmann", "hauptmann", "bannerherr", "grauschatten", "topf", 400));
        d.put("titel", m("arten", m(
                "wither", List.of(m("ab", 1, "kosmetik", "titel-witherbezwinger"),
                        m("ab", 10, "kosmetik", "titel-seelenfuerst")),
                "ueberfall", List.of(m("ab", 1, "kosmetik", "titel-dorfretter")),
                "hauptmann", List.of(m("ab", 1, "kosmetik", "titel-x")))));
        Gegnerleser.Ergebnis e = lies(d);
        Gegnerwerte.Ueberfallwerte u = e.werte().ueberfall();
        assertTrue(u.an());
        assertEquals(Set.of("hochwald", "kornmark"), u.welten());
        assertTrue(u.erlaubt("hochwald") && !u.erlaubt("markstadt"));
        assertEquals(112, u.pruefRadius());
        assertEquals("hauptmann", u.hauptmann());
        assertNull(u.bannerherr(), "ein Miniboss ist kein Hauptmann");
        assertEquals("ueberfall", u.art());
        assertEquals(70, u.spielerSchadenMindestProzent());
        assertTrue(klagt(e, "ueberfall.welten: markstadt"), e.klagen().toString());
        assertTrue(klagt(e, "ueberfall.topf: Ueberfaelle haben keinen Topf"),
                e.klagen().toString());
        assertTrue(klagt(e, "ueberfall.bannerherr: grauschatten ist keine Art der Stufe elite"),
                e.klagen().toString());
        Gegnerwerte.Titelwerte t = e.werte().titel();
        assertEquals(List.of("titel-witherbezwinger"), t.zustehendArt("wither", 9));
        assertEquals(List.of("titel-witherbezwinger", "titel-seelenfuerst"),
                t.zustehendArt("wither", 10));
        assertEquals(List.of("titel-dorfretter"), t.zustehendArt("ueberfall", 1));
        assertEquals(List.of(), t.zustehendArt("waerter", 99));
        assertTrue(klagt(e, "titel.arten.hauptmann: keine Art mit Kampf"),
                e.klagen().toString());
        // Ohne Block: keine Ueberfaelle.
        assertFalse(lies(datei(m(), m())).werte().ueberfall().an());
        assertTrue(Gegnerleser.bericht(lies(datei(m(), m())).werte()).stream()
                .anyMatch(z -> z.contains("Ueberfaelle werden nicht gefuehrt")));
    }

    @Test
    @DisplayName("49a-k7 Chronik: ein Ueberfall heisst wie ueberfall.anzeige, ein Vanilla-Boss"
            + " wie seine Art")
    void chronikname() {
        Map<String, Object> d = datei(m("wither", wither()), m());
        d.put("ueberfall", m("welten", List.of("hochwald"), "anzeige", "Ueberfall"));
        Gegnerwerte w = lies(d).werte();
        Gegnerablage.Kampf raid = new Gegnerablage.Kampf(UUID.randomUUID(), "hochwald",
                "ueberfall", Weg.UEBERFALL, null, 0L, Instant.parse("2026-12-13T12:00:00Z"),
                Stand.SIEG);
        assertEquals("Ueberfall (Hochwald)", Chronikbuch.siegname(raid, w, welt -> "Hochwald"));
        Gegnerablage.Kampf boss = new Gegnerablage.Kampf(UUID.randomUUID(), "nether", "wither",
                Weg.UEBERNAHME, null, 0L, Instant.parse("2026-12-13T12:00:00Z"),
                Stand.SIEG_OHNE_PLATZ);
        assertEquals("wither (Nether)", Chronikbuch.siegname(boss, w, welt -> "Nether"),
                "ohne anzeige: der Name der Art");
    }

    @Test
    @DisplayName("49a-k6 leine-tiefe steht in der Datei (Vorgabe 20, 1 bis 64)")
    void leinentiefe() {
        assertEquals(20, lies(datei(m(), m())).werte().leineTiefe());
        Map<String, Object> d = datei(m(), m());
        d.put("leine-tiefe", 32);
        assertEquals(32, lies(d).werte().leineTiefe());
        d.put("leine-tiefe", 99);
        Gegnerleser.Ergebnis e = lies(d);
        assertEquals(20, e.werte().leineTiefe());
        assertTrue(klagt(e, "leine-tiefe: 99 liegt nicht zwischen 1 und 64"),
                e.klagen().toString());
    }

    // ------------------------------------------------------------------ Obergrenze

    @Test
    @DisplayName("49a-o1 Obergrenze: Abklingzeit 720 = 2 Toepfe, toepfe-je-tag = n, Termin = 1"
            + " (8.300 Mark fuer die Vorgabe der Vanilla-Bosse)")
    void obergrenze() {
        Map<String, Object> waechter = m("stufe", "vanilla", "basis", "elder_guardian",
                "topf", 300);
        Map<String, Object> waechterVogtei = m("stufe", "vanilla", "basis", "elder_guardian",
                "topf", 0);
        Map<String, Object> waerter = m("stufe", "vanilla", "basis", "warden", "topf", 1300);
        Gegnerleser.Ergebnis e = lies(datei(
                m("wither", wither(), "enderdrache", drache(), "waerter", waerter,
                        "waechter", waechter, "waechter_vogtei", waechterVogtei),
                m("nether", m("wither", m("abklingzeit-minuten", 720)),
                        "end", m("enderdrache", m("termin", m("wochentag", "samstag",
                                "uhrzeit", "20:00"))),
                        "stollenberg", m("waerter", m("abklingzeit-minuten", 720),
                                "waechter", m("toepfe-je-tag", 2)),
                        "hochwald", m("waechter", m("toepfe-je-tag", 2)),
                        "kornmark", m("waechter", m("toepfe-je-tag", 2),
                                "waechter_vogtei", m("toepfe-je-tag", 2)))));
        assertEquals(List.of(), e.klagen());
        assertEquals(2600L + 2600L + 1300L + 1800L, Gegnerleser.obergrenzeJeTag(e.werte()));
        assertEquals(8300L, Gegnerleser.obergrenzeJeTag(e.werte()));
        assertTrue(Gegnerleser.bericht(e.werte()).stream()
                .anyMatch(z -> z.contains("Vanilla-Bosse - ") && z.contains("Termin samstag")),
                Gegnerleser.bericht(e.werte()).toString());
        // Der Ankauf rechnet dieselben Toepfe: 1 Wurf je Empfaenger, beim Drachen bis 100.
        Map<String, Object> d = datei(m("enderdrache", withBeute(drache())),
                m("end", m("enderdrache", m("termin", m("wochentag", "samstag",
                        "uhrzeit", "20:00")))));
        d.put("beute", m("drache", m("wuerfe", 1, "zeilen",
                m("perle", m("gegenstand", "ender_pearl", "menge", 2)))));
        Gegnerwerte mitBeute = lies(d).werte();
        Gegnerankauf.Pruefung p = Gegnerankauf.pruefe(mitBeute,
                Map.of("ender_pearl", new Gegnerankauf.Preis(10L, 1)));
        assertEquals(100L * 20L, p.tagesbeuteMark(), "Mindestanteil 1: 100 Empfaenger");
    }

    private static Map<String, Object> withBeute(Map<String, Object> art) {
        art.put("beute", "drache");
        return art;
    }

    // ------------------------------------------------------------------ Termin

    @Test
    @DisplayName("49a-k5 Termin ohne Wochentag, als Text oder leer: eine Klage, keine Ausnahme,"
            + " die Zeile faellt weg, der Rest der Datei gilt")
    void terminKaputt() {
        Gegnerleser.Ergebnis e = lies(datei(
                m("wither", wither(), "enderdrache", drache()),
                m("nether", m("wither", m("termin", "samstag")),
                        "stollenberg", m("wither", m("termin", m())),
                        "kornmark", m("wither", m("termin", m("wochentag", "",
                                "uhrzeit", "20:00"))),
                        "end", m("enderdrache", m("termin", m("wochentag", "samstag",
                                "uhrzeit", "20:00"))))));
        assertTrue(klagt(e, "welten.nether.wither.termin"), e.klagen().toString());
        assertTrue(klagt(e, "welten.stollenberg.wither.termin.wochentag"),
                e.klagen().toString());
        assertTrue(klagt(e, "welten.kornmark.wither.termin.wochentag"), e.klagen().toString());
        assertEquals(3, e.klagen().size(), e.klagen().toString());
        assertNull(e.werte().auftritt("nether", "wither"));
        assertNull(e.werte().auftritt("stollenberg", "wither"));
        assertNull(e.werte().auftritt("kornmark", "wither"));
        assertEquals(Taktform.TERMIN, e.werte().auftritt("end", "enderdrache").takt().form(),
                "der Rest der Datei gilt");
    }

    @Test
    @DisplayName("49a-t1 Termin in Ortszeit: letzter und naechster Beginn, Fenster ueber"
            + " Mitternacht und ueber den Wochenwechsel, Sommerzeit")
    void termin() {
        Gegnerwerte.Termin sa20 = new Gegnerwerte.Termin(DayOfWeek.SATURDAY,
                LocalTime.of(20, 0), 10);
        Instant samstag2030 = ZonedDateTime.of(2026, 12, 19, 20, 30, 0, 0, BERLIN).toInstant();
        Instant samstag20 = ZonedDateTime.of(2026, 12, 19, 20, 0, 0, 0, BERLIN).toInstant();
        assertEquals(samstag20, sa20.letzterBeginn(samstag2030, BERLIN));
        assertEquals(samstag20.plusSeconds(7 * 24 * 3600L),
                sa20.naechsterBeginn(samstag2030, BERLIN));
        Gegnerwerte.Fenster f = sa20.fenster(samstag2030, BERLIN, 60);
        assertNotNull(f);
        assertEquals(samstag20.plusSeconds(3600), f.ende());
        assertNull(sa20.fenster(samstag20.plusSeconds(3600), BERLIN, 60), "das Ende gehoert"
                + " nicht mehr zum Fenster");
        assertNull(sa20.fenster(samstag20.minusSeconds(1), BERLIN, 60));
        // UTC: 20:00 in Berlin ist im Winter 19:00 UTC.
        assertEquals(Instant.parse("2026-12-19T19:00:00Z"), samstag20);
        // Ueber Mitternacht und den Wochenwechsel: Sonntag 23:30 + 60 Minuten.
        Gegnerwerte.Termin so2330 = new Gegnerwerte.Termin(DayOfWeek.SUNDAY,
                LocalTime.of(23, 30), 0);
        Instant montag0010 = ZonedDateTime.of(2026, 12, 21, 0, 10, 0, 0, BERLIN).toInstant();
        Gegnerwerte.Fenster ueber = so2330.fenster(montag0010, BERLIN, 60);
        assertNotNull(ueber, "Montag 00:10 liegt noch im Fenster vom Sonntag");
        assertEquals(ZonedDateTime.of(2026, 12, 20, 23, 30, 0, 0, BERLIN).toInstant(),
                ueber.beginn());
        assertNull(so2330.fenster(montag0010.plusSeconds(20 * 60), BERLIN, 60));
        // Sommerzeit: Samstag 20:00 im Juli ist 18:00 UTC.
        Instant juli = ZonedDateTime.of(2027, 7, 3, 20, 5, 0, 0, BERLIN).toInstant();
        assertEquals(Instant.parse("2027-07-03T18:00:00Z"), sa20.letzterBeginn(juli, BERLIN));
        assertThrows(IllegalArgumentException.class,
                () -> new Gegnerwerte.Termin(null, LocalTime.NOON, 0));
    }

    // ------------------------------------------------------------------ Platz

    private static Auftritt auftritt(String art, Gegnerwerte.Takt takt, int dauer) {
        return new Auftritt("nether", art, Gegnerwerte.Ortsregel.OFFEN, 1440, null, false, null,
                0, takt, dauer, null);
    }

    private static Gegnerbuch buch(SpeicherGegner ablage) {
        return new Gegnerbuch(ablage, new SpeicherKasse(0L), new Speicherzug());
    }

    @Test
    @DisplayName("49a-p1 Platz mit Abklingzeit: belegt, verbraucht beim Sieg, frei beim Rueckzug,"
            + " verfallen nach der Hoechstdauer")
    void platzAbklingzeit() {
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch b = buch(ablage);
        Auftritt a = auftritt("wither", Gegnerwerte.Takt.abklingzeit(720), 30);
        Instant t = Instant.parse("2026-12-13T12:00:00Z");
        UUID eins = UUID.randomUUID();
        UUID zwei = UUID.randomUUID();
        assertEquals(Platzstand.FREI, b.platz(a, t, BERLIN));
        assertTrue(b.belege(eins, a, t, BERLIN));
        assertEquals(Platzstand.BELEGT, b.platz(a, t, BERLIN));
        assertFalse(b.belege(zwei, a, t, BERLIN), "ein zweiter Kampf laeuft ohne Platz");
        assertTrue(b.haeltPlatz(eins, t.plusSeconds(29 * 60)));
        // Rueckzug gibt frei.
        b.gibPlatzFrei(eins);
        assertEquals(Platzstand.FREI, b.platz(a, t, BERLIN));
        // Hoechstdauer: nach 30 Minuten verfallen, der Platz ist frei, kein Topf.
        assertTrue(b.belege(eins, a, t, BERLIN));
        assertFalse(b.haeltPlatz(eins, t.plusSeconds(30 * 60)));
        assertFalse(b.verbrauchePlatz(eins, t.plusSeconds(31 * 60), BERLIN),
                "nach der Hoechstdauer gibt es keinen Topf");
        assertEquals(Platzstand.FREI, b.platz(a, t.plusSeconds(31 * 60), BERLIN));
        // Sieg mit Platz: verbraucht 720 Minuten, gespeichert.
        assertTrue(b.belege(zwei, a, t, BERLIN));
        assertTrue(b.verbrauchePlatz(zwei, t.plusSeconds(600), BERLIN));
        assertEquals(Platzstand.VERBRAUCHT, b.platz(a, t.plusSeconds(601), BERLIN));
        assertEquals(t.plusSeconds(600 + 720 * 60L),
                ablage.abklingzeiten().get(Gegnerablage.schluessel("nether", "wither")));
        assertEquals(Platzstand.VERBRAUCHT, buch(ablage).platz(a, t.plusSeconds(601), BERLIN),
                "ein Neustart verkuerzt nichts");
        assertEquals(Platzstand.FREI, b.platz(a, t.plusSeconds(600 + 720 * 60L), BERLIN));
    }

    @Test
    @DisplayName("49a-p2 Platz mit toepfe-je-tag: zwei Kaempfe zugleich, zwei Toepfe bis"
            + " Mitternacht Ortszeit, der dritte ohne Platz")
    void platzToepfeJeTag() {
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch b = buch(ablage);
        Auftritt a = auftritt("waechter", Gegnerwerte.Takt.toepfeJeTag(2), 30);
        Instant t = ZonedDateTime.of(2026, 12, 13, 22, 0, 0, 0, BERLIN).toInstant();
        UUID eins = UUID.randomUUID();
        UUID zwei = UUID.randomUUID();
        UUID drei = UUID.randomUUID();
        assertTrue(b.belege(eins, a, t, BERLIN));
        assertTrue(b.belege(zwei, a, t, BERLIN), "drei Waechter je Monument: zwei zugleich");
        assertEquals(Platzstand.BELEGT, b.platz(a, t, BERLIN));
        assertFalse(b.belege(drei, a, t, BERLIN));
        assertTrue(b.verbrauchePlatz(eins, t.plusSeconds(60), BERLIN));
        assertEquals(Platzstand.BELEGT, b.platz(a, t.plusSeconds(61), BERLIN));
        assertTrue(b.verbrauchePlatz(zwei, t.plusSeconds(120), BERLIN));
        assertEquals(Platzstand.VERBRAUCHT, b.platz(a, t.plusSeconds(121), BERLIN));
        assertFalse(b.belege(drei, a, t.plusSeconds(121), BERLIN));
        Instant mitternacht = ZonedDateTime.of(2026, 12, 14, 0, 0, 0, 0, BERLIN).toInstant();
        assertEquals(mitternacht, ablage.abklingzeiten().get(Gegnerablage.schluessel("nether",
                "waechter#1")));
        assertEquals(Platzstand.VERBRAUCHT, buch(ablage).platz(a, mitternacht.minusSeconds(1),
                BERLIN), "ein Neustart verkuerzt nichts");
        assertEquals(Platzstand.FREI, b.platz(a, mitternacht, BERLIN), "ein neuer Tag");
    }

    @Test
    @DisplayName("49a-p3 Platz mit Termin: ausserhalb zaehlt nichts, im Fenster ein Topf - auch"
            + " ueber einen Neustart im Fenster, der naechste Termin ist wieder frei")
    void platzTermin() {
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch b = buch(ablage);
        Gegnerwerte.Termin sa20 = new Gegnerwerte.Termin(DayOfWeek.SATURDAY,
                LocalTime.of(20, 0), 10);
        Auftritt a = auftritt("enderdrache", Gegnerwerte.Takt.termin(sa20), 60);
        Instant beginn = ZonedDateTime.of(2026, 12, 19, 20, 0, 0, 0, BERLIN).toInstant();
        UUID vorher = UUID.randomUUID();
        UUID kampf = UUID.randomUUID();
        assertEquals(Platzstand.AUSSERHALB, b.platz(a, beginn.minusSeconds(60), BERLIN));
        assertFalse(b.belege(vorher, a, beginn.minusSeconds(60), BERLIN),
                "ausserhalb des Abends: kein Platz, der Kampf zaehlt nicht");
        assertEquals(Platzstand.FREI, b.platz(a, beginn, BERLIN));
        assertTrue(b.belege(kampf, a, beginn.plusSeconds(600), BERLIN));
        assertTrue(b.haeltPlatz(kampf, beginn.plusSeconds(3599)));
        assertFalse(b.haeltPlatz(kampf, beginn.plusSeconds(3600)), "das Fenster ist zu");
        // Ein zweiter Lauf: Sieg im Fenster.
        UUID sieg = UUID.randomUUID();
        Gegnerbuch b2 = buch(ablage);
        assertTrue(b2.belege(sieg, a, beginn.plusSeconds(60), BERLIN));
        assertTrue(b2.verbrauchePlatz(sieg, beginn.plusSeconds(1800), BERLIN));
        assertEquals(Platzstand.VERBRAUCHT, b2.platz(a, beginn.plusSeconds(1801), BERLIN));
        // Neustart im Fenster: kein zweiter Topf.
        Gegnerbuch nachNeustart = buch(ablage);
        assertEquals(Platzstand.VERBRAUCHT, nachNeustart.platz(a, beginn.plusSeconds(1900),
                BERLIN));
        assertFalse(nachNeustart.belege(UUID.randomUUID(), a, beginn.plusSeconds(1900), BERLIN));
        // Nach dem Fenster: ausserhalb; eine Woche spaeter wieder frei.
        assertEquals(Platzstand.AUSSERHALB, nachNeustart.platz(a, beginn.plusSeconds(3600),
                BERLIN));
        assertEquals(Platzstand.FREI, nachNeustart.platz(a, beginn.plusSeconds(7 * 24 * 3600L),
                BERLIN));
    }

    @Test
    @DisplayName("49a-p5 Riegel: SIEG mit noch belegtem Platz (ohne verbrauchePlatz) und"
            + " SIEG_OHNE_PLATZ mit Mark werden abgewiesen - nichts gebucht, Platz und Kampf"
            + " bleiben; der richtige Weg verbraucht den Platz")
    void siegRiegel() {
        SpeicherGegner ablage = new SpeicherGegner();
        SpeicherKasse kasse = new SpeicherKasse(0L);
        Gegnerbuch b = new Gegnerbuch(ablage, kasse, new Speicherzug());
        Auftritt a = auftritt("wither", Gegnerwerte.Takt.abklingzeit(720), 30);
        Instant t = Instant.parse("2026-12-13T12:00:00Z");
        List<Gegnertopf.Anteil> topf = List.of(new Gegnertopf.Anteil(GegnerVertrag.ANNA, 1L,
                1000, 1300L));
        UUID k = b.beginne("nether", "wither", Weg.UEBERNAHME, null, 0L, t);
        assertTrue(b.belege(k, a, t, BERLIN));
        assertThrows(IllegalStateException.class, () -> b.sieg(k, topf, Stand.SIEG),
                "erst verbrauchePlatz, sonst zahlt der Topf ohne Takt");
        assertEquals(0L, kasse.guthaben(GegnerVertrag.ANNA), "nichts gebucht");
        assertEquals(Stand.OFFEN, ablage.kampf(k).stand());
        assertEquals(Platzstand.BELEGT, b.platz(a, t, BERLIN), "der Platz bleibt belegt");
        UUID ohne = b.beginne("nether", "wither", Weg.UEBERNAHME, null, 0L, t);
        assertFalse(b.belege(ohne, a, t, BERLIN));
        assertThrows(IllegalArgumentException.class,
                () -> b.sieg(ohne, topf, Stand.SIEG_OHNE_PLATZ), "ohne Platz kein Geld");
        assertEquals(0L, kasse.guthaben(GegnerVertrag.ANNA));
        assertEquals(Stand.OFFEN, ablage.kampf(ohne).stand());
        // Der richtige Weg: verbrauchePlatz true -> SIEG mit Topf, der Takt laeuft.
        assertTrue(b.verbrauchePlatz(k, t.plusSeconds(60), BERLIN));
        assertTrue(b.sieg(k, topf, Stand.SIEG));
        assertEquals(1300L, kasse.guthaben(GegnerVertrag.ANNA));
        assertEquals(Platzstand.VERBRAUCHT, b.platz(a, t.plusSeconds(61), BERLIN));
        // Ohne Platz: SIEG_OHNE_PLATZ mit 0 Mark.
        assertTrue(b.sieg(ohne, List.of(new Gegnertopf.Anteil(GegnerVertrag.ANNA, 1L, 1000,
                0L)), Stand.SIEG_OHNE_PLATZ));
        assertEquals(Stand.SIEG_OHNE_PLATZ, ablage.kampf(ohne).stand());
        assertEquals(1300L, kasse.guthaben(GegnerVertrag.ANNA));
        // Der alte Weg ohne Belegung bleibt: SIEG ueber die Boolean-Ueberladung.
        UUID alt = b.beginne("hochwald", "grauschatten", Weg.WILD, null, 0L, t);
        assertTrue(b.sieg(alt, topf, false));
        assertEquals(2600L, kasse.guthaben(GegnerVertrag.ANNA));
    }

    @Test
    @DisplayName("49a-p4 Der Sieg schliesst als SIEG oder SIEG_OHNE_PLATZ und gibt den Platz"
            + " frei; Rueckzug gibt ihn frei")
    void siegMitStand() {
        SpeicherGegner ablage = new SpeicherGegner();
        Gegnerbuch b = buch(ablage);
        Auftritt a = auftritt("wither", Gegnerwerte.Takt.abklingzeit(720), 30);
        Instant t = Instant.parse("2026-12-13T12:00:00Z");
        UUID k = b.beginne("nether", "wither", Weg.UEBERNAHME, null, 0L, t);
        assertTrue(b.belege(k, a, t, BERLIN));
        UUID ohne = b.beginne("nether", "wither", Weg.UEBERNAHME, null, 0L, t);
        assertFalse(b.belege(ohne, a, t, BERLIN));
        assertTrue(b.sieg(ohne, List.of(new Gegnertopf.Anteil(GegnerVertrag.ANNA, 1L, 1000, 0L)),
                Stand.SIEG_OHNE_PLATZ));
        assertEquals(Stand.SIEG_OHNE_PLATZ, ablage.kampf(ohne).stand());
        assertTrue(b.rueckzug(k));
        assertEquals(Platzstand.FREI, b.platz(a, t, BERLIN), "Rueckzug gibt den Platz frei");
        assertThrows(IllegalArgumentException.class, () -> b.sieg(k, List.of(), Stand.OFFEN));
        assertTrue(Stand.SIEG_OHNE_PLATZ.istSieg() && Stand.SIEG.istSieg());
        assertFalse(Stand.VERFALLEN.istSieg());
    }
}
