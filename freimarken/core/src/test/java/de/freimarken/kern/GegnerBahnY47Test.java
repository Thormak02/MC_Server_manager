package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerablage.Kampf;
import de.freimarken.kern.Gegnerablage.Stand;
import de.freimarken.kern.Gegnerablage.Weg;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Minibosse-Rest A [Y47]: Chronik bei Sieg, Beute im Bundesmarkt-Ankauf, Weltwarnung. */
@DisplayName("Gegner-Rest A (Bahn Y47)")
class GegnerBahnY47Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000047001");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000047002");
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    /** 10:00 in Berlin am 13.12. */
    private static final Instant T0 = Instant.parse("2026-12-13T09:00:00Z");
    private static final Gegnerleser.Weltlage LAGE = new Gegnerleser.Weltlage(
            Map.of("hochwald", "gewoehnlich", "nether", "gewoehnlich"), Set.of());
    private static final Function<String, String> WELTEN =
            w -> Map.of("hochwald", "Hochwald").get(w);

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> aus = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            aus.put((String) kv[i], kv[i + 1]);
        }
        return aus;
    }

    private static Map<String, Object> datei(Object... oben) {
        Map<String, Object> d = m("an", true,
                "beute", m(
                        "grau", m("wuerfe", 2, "zeilen", m(
                                "knochen", m("gegenstand", "bone", "menge", List.of(1, 3),
                                        "gewicht", 10),
                                "eisen", m("gegenstand", "minecraft:iron_ingot", "menge",
                                        List.of(2, 4), "gewicht", 2, "anzeige", "Krallen"),
                                "leer", m("nichts", true, "gewicht", 5))),
                        "moos", m("wuerfe", 1, "zeilen", m(
                                "eisen", m("gegenstand", "iron_ingot", "gewicht", 1)))),
                "arten", m(
                        "grauschatten", m("stufe", "miniboss", "basis", "wolf",
                                "anzeige", "Grauschatten, der Rudelfuehrer",
                                "attribute", m("max_health", 130), "topf", 600,
                                "lockmittel-preis", 600, "beute", "grau"),
                        "moosling", m("stufe", "elite", "basis", "zombie", "lohn-faktor", 3,
                                "beute", "moos")),
                "welten", m(
                        "hochwald", m(
                                "grauschatten", m("ort", "offen", "abklingzeit-minuten", 720,
                                        "lockmittel", true,
                                        "wild", m("ersetzt", List.of("wolf"),
                                                "chance-promille", 2)),
                                "moosling", m("ort", "offen",
                                        "wild", m("ersetzt", List.of("zombie"),
                                                "chance-promille", 5))),
                        "nether", m("grauschatten", m("ort", "offen", "lockmittel", true))));
        for (int i = 0; i < oben.length; i += 2) {
            d.put((String) oben[i], oben[i + 1]);
        }
        return d;
    }

    private static Gegnerleser.Ergebnis lies(Map<String, Object> d) {
        return Gegnerleser.lies(d, LAGE, Set.of("ruf"),
                w -> Set.of("wolf", "zombie").contains(w),
                g -> !g.isEmpty() && !g.contains(" "), t -> true);
    }

    private static Gegnerwerte werte(Object... oben) {
        Gegnerleser.Ergebnis e = lies(datei(oben));
        assertEquals(List.of(), e.klagen());
        return e.werte();
    }

    private static Kampf sieg(String welt, String art, Instant beginn) {
        return new Kampf(UUID.randomUUID(), welt, art, Weg.WILD, null, 0L, beginn, Stand.SIEG);
    }

    // ------------------------------------------------------------------ Chronik

    @Test
    @DisplayName("47y-1 Chronik: je Art, Welt und Tag hoechstens chronik.je-tag Zeilen, Bezwinger = meiste Punkte")
    void chronikGedrosselt() {
        Gegnerwerte w = werte();
        Kampf a = sieg("hochwald", "grauschatten", T0);
        Kampf b = sieg("hochwald", "grauschatten", T0.plusSeconds(3600L));
        Kampf c = sieg("nether", "grauschatten", T0.plusSeconds(60L));
        // 23:30 in Berlin: noch derselbe Tag; 00:30 am 14.: der naechste.
        Kampf spaet = sieg("hochwald", "grauschatten", Instant.parse("2026-12-13T22:30:00Z"));
        Kampf morgen = sieg("hochwald", "grauschatten", Instant.parse("2026-12-13T23:30:00Z"));
        Kampf lava = new Kampf(UUID.randomUUID(), "hochwald", "moosling", Weg.WILD, null, 0L,
                T0, Stand.VERFALLEN);
        Map<UUID, List<Gegnertopf.Anteil>> anteile = Map.of(
                a.id(), List.of(new Gegnertopf.Anteil(ANNA, 10L, 400, 240L),
                        new Gegnertopf.Anteil(BERT, 15L, 600, 360L)),
                b.id(), List.of(new Gegnertopf.Anteil(ANNA, 1L, 1000, 600L)),
                c.id(), List.of(new Gegnertopf.Anteil(ANNA, 3L, 1000, 600L)),
                spaet.id(), List.of(new Gegnertopf.Anteil(ANNA, 3L, 1000, 600L)),
                morgen.id(), List.of(new Gegnertopf.Anteil(BERT, 3L, 1000, 600L)),
                lava.id(), List.of(new Gegnertopf.Anteil(ANNA, 3L, 1000, 0L)));
        List<Chronikzeile> neu = new Chronikbuch(List.of()).gegnerSiege(
                List.of(morgen, spaet, c, b, a, lava), anteile::get, w, WELTEN, BERLIN);
        assertEquals(List.of(a.id().toString(), c.id().toString(), morgen.id().toString()),
                neu.stream().map(Chronikzeile::bezug).toList());
        Chronikzeile erste = neu.getFirst();
        assertEquals(Chronikart.GEGNER_SIEG, erste.art());
        assertEquals(BERT, erste.spieler());
        assertEquals("Grauschatten, der Rudelfuehrer (Hochwald)", erste.name());
        assertEquals("hochwald", erste.welt());
        assertEquals(T0, erste.am());
        assertEquals(null, erste.wert());
        // Ohne Anzeigenamen der Welt steht ihr Schluessel da.
        assertEquals("Grauschatten, der Rudelfuehrer (nether)", neu.get(1).name());
    }

    @Test
    @DisplayName("47y-1b Chronik: je Tag hoechstens chronik.je-tag-gesamt Zeilen ueber alle Gegner und Welten, 0 = ohne diese Grenze")
    void chronikGesamtgrenze() {
        Gegnerwerte w = werte();
        assertEquals(3, w.chronik().jeTagGesamt(), "ab Werk 3");
        // Fuenf verschiedene Gegner in zwei Welten an einem Tag - je-tag (1) haelt keinen
        // davon auf, denn jede Gruppe aus Art und Welt hat nur einen Sieg.
        String[] arten = {"grauschatten", "moosling", "eber", "hirsch", "vogt"};
        List<Kampf> heute = new ArrayList<>();
        Map<UUID, List<Gegnertopf.Anteil>> anteile = new HashMap<>();
        for (int i = 0; i < arten.length; i++) {
            Kampf k = sieg(i % 2 == 0 ? "hochwald" : "nether", arten[i],
                    T0.plusSeconds(600L * i));
            heute.add(k);
            anteile.put(k.id(), List.of(new Gegnertopf.Anteil(ANNA, 1L, 1000, 1L)));
        }
        Kampf morgen = sieg("hochwald", "grauschatten", Instant.parse("2026-12-14T09:00:00Z"));
        anteile.put(morgen.id(), List.of(new Gegnertopf.Anteil(BERT, 1L, 1000, 1L)));
        List<Kampf> alle = new ArrayList<>(List.of(morgen));
        alle.addAll(heute.reversed());
        SpeicherChronik chronik = new SpeicherChronik();
        List<Chronikzeile> neu = new Chronikbuch(chronik.alle()).gegnerSiege(
                alle, anteile::get, w, WELTEN, BERLIN);
        assertEquals(List.of(heute.get(0).id().toString(), heute.get(1).id().toString(),
                        heute.get(2).id().toString(), morgen.id().toString()),
                neu.stream().map(Chronikzeile::bezug).toList(),
                "die drei fruehesten des Tages; der naechste Tag hat eigene Plaetze");
        // Der naechste Durchgang gibt nichts nach - auch nicht, wenn der Betreiber eine
        // Zeile entfernt hat: Sie belegt ihren Platz weiter.
        neu.forEach(chronik::merke);
        chronik.verbirg(Chronikart.GEGNER_SIEG, heute.get(0).id().toString());
        assertEquals(List.of(), new Chronikbuch(chronik.alle()).gegnerSiege(
                alle, anteile::get, w, WELTEN, BERLIN), "der Tag ist voll");
        // 0 = ohne Gesamtgrenze: Es gilt nur je-tag.
        assertEquals(6, new Chronikbuch(List.of()).gegnerSiege(alle, anteile::get,
                werte("chronik", m("je-tag-gesamt", 0)), WELTEN, BERLIN).size());
        // Die engere Grenze gewinnt: je-tag 5, gesamt 1 - einer je Tag.
        assertEquals(List.of(heute.get(0).id().toString(), morgen.id().toString()),
                new Chronikbuch(List.of()).gegnerSiege(alle, anteile::get,
                        werte("chronik", m("je-tag", 5, "je-tag-gesamt", 1)), WELTEN, BERLIN)
                        .stream().map(Chronikzeile::bezug).toList());
        Gegnerleser.Ergebnis zuviel = lies(datei("chronik", m("je-tag-gesamt", 101)));
        assertEquals(1, zuviel.klagen().size(), zuviel.klagen().toString());
        assertEquals(Gegnerwerte.Chronikwerte.VORGABE, zuviel.werte().chronik());
    }

    @Test
    @DisplayName("47y-2 Chronik: eine geschriebene (auch verborgene) Zeile belegt ihren Platz; ohne Anteil kein Platz verbraucht")
    void chronikBelegtUndOhneAnteil() {
        Gegnerwerte w = werte("chronik", m("je-tag", 2));
        Kampf a = sieg("hochwald", "grauschatten", T0);
        Kampf b = sieg("hochwald", "grauschatten", T0.plusSeconds(60L));
        Kampf c = sieg("hochwald", "grauschatten", T0.plusSeconds(120L));
        Kampf d = sieg("hochwald", "grauschatten", T0.plusSeconds(180L));
        SpeicherChronik chronik = new SpeicherChronik();
        Map<UUID, List<Gegnertopf.Anteil>> anteile = Map.of(
                a.id(), List.of(new Gegnertopf.Anteil(ANNA, 1L, 1000, 1L)),
                b.id(), List.of(),
                c.id(), List.of(new Gegnertopf.Anteil(ANNA, 1L, 1000, 1L)),
                d.id(), List.of(new Gegnertopf.Anteil(ANNA, 1L, 1000, 1L)));
        // Erster Durchgang kennt nur a.
        new Chronikbuch(chronik.alle()).gegnerSiege(List.of(a), anteile::get, w, WELTEN, BERLIN)
                .forEach(chronik::merke);
        chronik.verbirg(Chronikart.GEGNER_SIEG, a.id().toString());
        List<Chronikzeile> neu = new Chronikbuch(chronik.alle()).gegnerSiege(
                List.of(a, b, c, d), anteile::get, w, WELTEN, BERLIN);
        assertEquals(List.of(c.id().toString()), neu.stream().map(Chronikzeile::bezug).toList(),
                "a (verborgen) belegt einen Platz, b ohne Anteil keinen, c den zweiten");
        neu.forEach(chronik::merke);
        assertEquals(List.of(), new Chronikbuch(chronik.alle()).gegnerSiege(
                List.of(a, b, c, d), anteile::get, w, WELTEN, BERLIN), "zweimal nie");
        assertEquals(List.of(), new Chronikbuch(List.of()).gegnerSiege(List.of(a), anteile::get,
                werte("chronik", m("je-tag", 0)), WELTEN, BERLIN), "0 = keine Zeilen");
    }

    @Test
    @DisplayName("47y-3 Chronik: der Text wird auf die Spalte gekuerzt, ein Steuerzeichen faellt auf den Schluessel zurueck")
    void chronikName() {
        Kampf a = sieg("hochwald", "grauschatten", T0);
        Gegnerwerte lang = werte("chronik", m("name", "{gegner} bezwungen in der Welt {welt},"
                + " ein langer Satz"));
        String text = Chronikbuch.siegname(a, lang, WELTEN);
        assertTrue(text.length() <= Chronikzeile.NAME_HOECHSTENS && text.length() > 40, text);
        assertTrue(text.startsWith("Grauschatten, der Rudelfuehrer bezwungen"), text);
        Gegnerwerte farbe = werte("chronik", m("name", "{gegner} \u00a7c{welt}"));
        assertEquals("grauschatten", Chronikbuch.siegname(a, farbe, WELTEN));
        Gegnerleser.Ergebnis ohneMarke = lies(datei("chronik", m("name", "nur Text")));
        assertEquals(1, ohneMarke.klagen().size(), ohneMarke.klagen().toString());
        assertEquals(Gegnerwerte.Chronikwerte.VORGABE, ohneMarke.werte().chronik());
        assertEquals(Gegnerwerte.Chronikwerte.VORGABE, Gegnerwerte.AUS.chronik());
    }

    // ------------------------------------------------------------------ Bundesmarkt

    @Test
    @DisplayName("47y-4 Ankauf: Beute auf einem Ankaufschild - Warnung, Tagesbeute, Empfehlung; Name und Namensraum zaehlen nicht")
    void ankaufGegenBeute() {
        Gegnerwerte w = werte();
        // 3 Mark je 2 Stueck iron_ingot (das bessere von zwei Schildern), Knochen nicht.
        Map<String, Gegnerankauf.Preis> ankauf = Map.of("iron_ingot",
                Gegnerankauf.Preis.hoeher(new Gegnerankauf.Preis(1L, 1),
                        new Gegnerankauf.Preis(3L, 2)),
                "stone", new Gegnerankauf.Preis(1L, 64));
        Gegnerankauf.Pruefung p = Gegnerankauf.pruefe(w, ankauf);
        // Je Empfaenger: 2 Wuerfe x (4 Eisen zu 1,5 = 6) = 12; 100/5 = 20 Empfaenger;
        // 2 Runden je Tag nur in Hochwald (wild) -> 12 x 20 x 2 = 480.
        assertEquals(480L, p.tagesbeuteMark());
        assertEquals(3, p.zeilen().size(), p.zeilen().toString());
        assertTrue(p.zeilen().get(0).contains("iron_ingot") && p.zeilen().get(0)
                .contains("grau, moos"), p.zeilen().get(0));
        String summe = p.zeilen().get(1);
        assertTrue(summe.contains("hoechstens " + (Gegnerleser.obergrenzeJeTag(w) + 480L)
                + " Mark"), summe);
        assertTrue(summe.contains("Lockmittel-Kampf bis 240 Mark"), summe);
        assertTrue(summe.contains("moosling"), summe);
        assertTrue(p.zeilen().get(2).startsWith("Gegner: Empfehlung"), p.zeilen().get(2));
        // Die Topf-Obergrenze bleibt, wie sie war (45q-p2).
        assertEquals(1200L, Gegnerleser.obergrenzeJeTag(w));
    }

    @Test
    @DisplayName("47y-5 Ankauf: ohne Treffer schweigt die Pruefung; mindest-prozent 0 rechnet mit 1 Empfaenger und sagt es")
    void ankaufOhneTreffer() {
        Gegnerwerte w = werte();
        assertEquals(new Gegnerankauf.Pruefung(0L, List.of()), Gegnerankauf.pruefe(w,
                Map.of("stone", new Gegnerankauf.Preis(1L, 1))));
        assertEquals(new Gegnerankauf.Pruefung(0L, List.of()), Gegnerankauf.pruefe(w, Map.of()));
        Gegnerwerte offen = werte("anteil", m("mindest-prozent", 0));
        Gegnerankauf.Pruefung p = Gegnerankauf.pruefe(offen, Map.of("bone",
                new Gegnerankauf.Preis(1L, 1)));
        // 2 Wuerfe x 3 Knochen = 6 je Empfaenger, 1 Empfaenger, 2 Runden.
        assertEquals(12L, p.tagesbeuteMark());
        assertTrue(p.zeilen().get(1).contains("UNBEGRENZT"), p.zeilen().get(1));
        assertEquals("iron_ingot", Gegnerankauf.material(" Minecraft:Iron_Ingot "));
    }

    // ------------------------------------------------------------------ Welten

    @Test
    @DisplayName("47y-6 Welt aus gegner.yml nicht geladen: eine Warnzeile je Welt, geladene schweigen")
    void nichtGeladen() {
        Gegnerwerte w = werte();
        List<String> z = Gegnerleser.nichtGeladen(w, Set.of("hochwald"));
        assertEquals(1, z.size(), z.toString());
        assertTrue(z.getFirst().contains("nether") && z.getFirst().contains("grauschatten"),
                z.getFirst());
        assertEquals(List.of(), Gegnerleser.nichtGeladen(w, Set.of("hochwald", "nether")));
        assertEquals(2, Gegnerleser.nichtGeladen(w, Set.of()).size());
    }
}
