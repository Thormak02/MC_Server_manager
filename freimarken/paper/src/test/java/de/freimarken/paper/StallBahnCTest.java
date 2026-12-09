package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherPferde;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stallbuch;
import de.freimarken.kern.Steuersperre;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Stall im Paper-Teil [09.12.2026, C5]: Leser stall:, Menue des Stallmeisters. */
class StallBahnCTest {

    private static final UUID ANNA = new UUID(0L, 7L);
    private static final Instant T0 = Instant.parse("2026-12-09T00:00:00Z");

    // --- Stallliste -------------------------------------------------------------------

    @Test
    @DisplayName("C5: die ausgelieferte config.yml liest sich ohne Klage zur Vorgabe")
    void ausgeliefertOhneKlage() {
        var datei = Sprachprobe.class.getResourceAsStream("/config.yml");
        assertNotNull(datei);
        YamlConfiguration jar = YamlConfiguration.loadConfiguration(
                new java.io.InputStreamReader(datei, java.nio.charset.StandardCharsets.UTF_8));
        Stallliste.Ergebnis e = Stallliste.ausKonfiguration(jar);
        assertEquals(List.of(), e.klagen());
        assertEquals(Pferdewerte.VORGABE, e.werte());
        assertEquals("Stall: Kauf 10000, Stufen bis 5, tempo 4000, sprung 3000, leben 2000,"
                + " Ruestung {leather_horse_armor=2000, iron_horse_armor=6000,"
                + " golden_horse_armor=10000, diamond_horse_armor=25000}, Tierarzt 1000 + 400"
                + " je Stufe (wirkt mit dem Begleiter), Reichweite 6",
                e.bericht().get(e.bericht().size() - 1));
        // plaetze ist bewusst KEIN wirksamer Schluessel (ein Pferd je Spieler).
        assertTrue(!jar.contains("stall.plaetze"));
    }

    @Test
    @DisplayName("C5: kaputte Werte -> Klage, es gilt die Vorgabe")
    void kaputteWerte() {
        Stallliste.Ergebnis e = Stallliste.ausKonfiguration(yaml("""
                stall:
                  an: vielleicht
                  kaufpreis: viel
                  stufen-hoechstens: 9
                  umbenennen: -5
                  reichweite: 0
                """));
        Pferdewerte v = Pferdewerte.VORGABE;
        assertEquals(v.an(), e.werte().an());
        assertEquals(v.kaufpreis(), e.werte().kaufpreis());
        assertEquals(v.stufenHoechstens(), e.werte().stufenHoechstens());
        assertEquals(v.umbenennen(), e.werte().umbenennen());
        assertEquals(v.reichweite(), e.werte().reichweite());
        String alle = String.join("\n", e.klagen());
        for (String pfad : List.of("stall.an ", "stall.kaufpreis ", "stall.stufen-hoechstens ",
                "stall.umbenennen ", "stall.reichweite ")) {
            assertTrue(alle.contains(pfad), pfad + " fehlt in den Klagen: " + alle);
        }
    }

    @Test
    @DisplayName("C5: ueber dem Wildpferd wird gekappt - mit Klage")
    void wildpferdKappung() {
        Stallliste.Ergebnis e = Stallliste.ausKonfiguration(yaml("""
                stall:
                  stufe-5: { tempo: 0.5, sprung: 1.0, leben: 40 }
                """));
        assertEquals(Pferdewerte.WILD_TEMPO, e.werte().stufe5().tempo());
        assertEquals(1.0, e.werte().stufe5().sprung());
        assertEquals(Pferdewerte.WILD_LEBEN, e.werte().stufe5().leben());
        String alle = String.join("\n", e.klagen());
        assertTrue(alle.contains("stall.stufe-5.tempo ist 0.5 - mehr als das Wildpferd"), alle);
        assertTrue(alle.contains("stall.stufe-5.leben ist 40.0 - mehr als das Wildpferd"), alle);
        assertTrue(!alle.contains("stall.stufe-5.sprung"), alle);
    }

    @Test
    @DisplayName("C5: unbekannte Ruestung und unbekanntes Fell fallen mit Klage")
    void unbekanntesFaellt() {
        Stallliste.Ergebnis e = Stallliste.ausKonfiguration(yaml("""
                stall:
                  ruestung: { iron_horse_armor: 7000, stone: 5, wooden_horse_armor: 1 }
                  felle: [black, lila]
                  abzeichen: [streifen]
                """));
        assertEquals(java.util.Map.of("iron_horse_armor", 7000L), e.werte().ruestung());
        assertEquals(List.of("black"), e.werte().felle());
        assertEquals(Pferdewerte.VORGABE.abzeichen(), e.werte().abzeichen());
        String alle = String.join("\n", e.klagen());
        assertTrue(alle.contains("stall.ruestung.stone: stone ist keine Pferderuestung"), alle);
        assertTrue(alle.contains("stall.ruestung.wooden_horse_armor: wooden_horse_armor ist"
                + " keine Pferderuestung"), alle);
        assertTrue(alle.contains("stall.felle: \"lila\" kennt das Pferd nicht"), alle);
        assertTrue(alle.contains("stall.abzeichen hat keinen gueltigen Eintrag"), alle);
    }

    @Test
    @DisplayName("C5: Sprungschutz - ohne Bestaetigung die Vorgabe, mit Bestaetigung der Wert")
    void sprungschutz() {
        Stallliste.Ergebnis ohne = Stallliste.ausKonfiguration(yaml("""
                stall:
                  kaufpreis: 30000
                  stufenpreis: { tempo: 9000, sprung: 3000, leben: 2000 }
                """));
        assertEquals(10_000L, ohne.werte().kaufpreis());
        assertEquals(4_000L, ohne.werte().stufenpreis().get(Pferdestand.Eigenschaft.TEMPO));
        String alle = String.join("\n", ohne.klagen());
        assertTrue(alle.contains("wirtschaft.sprung-bestaetigt.stall-kauf: \"10000 -> 30000\""),
                alle);
        assertTrue(alle.contains(
                "wirtschaft.sprung-bestaetigt.stall-stufe-tempo: \"4000 -> 9000\""), alle);
        Stallliste.Ergebnis mit = Stallliste.ausKonfiguration(yaml("""
                wirtschaft:
                  sprung-bestaetigt:
                    stall-kauf: "10000 -> 30000"
                    stall-stufe-tempo: "4000 -> 9000"
                stall:
                  kaufpreis: 30000
                  stufenpreis: { tempo: 9000, sprung: 3000, leben: 2000 }
                """));
        assertEquals(List.of(), mit.klagen());
        assertEquals(30_000L, mit.werte().kaufpreis());
        assertEquals(9_000L, mit.werte().stufenpreis().get(Pferdestand.Eigenschaft.TEMPO));
    }

    @Test
    @DisplayName("C5: Neuladezeile nur bei Aenderung - je Wert eine Zeile")
    void neuladezeile() {
        Pferdewerte v = Pferdewerte.VORGABE;
        assertEquals(List.of(), Stallliste.aenderungen(v, v));
        Pferdewerte teurer = new Pferdewerte(v.an(), 12_000L, v.stufenHoechstens(), v.stufe0(),
                v.stufe5(), v.stufenpreis(), v.ruestung(), v.felle(), v.abzeichen(),
                v.tierarztGrund(), v.tierarztJeStufe(), v.umbenennen(), v.reichweite());
        assertEquals(List.of("Neu geladen: stall.kaufpreis 10000 -> 12000."),
                Stallliste.aenderungen(v, teurer));
    }

    // --- Stallmenue -------------------------------------------------------------------

    private SpeicherKasse kasse;
    private SpeicherPferde ablage;
    private AtomicReference<Pferdewerte> werte;
    private Stallbuch buch;
    private Stallmenue menue;
    private List<String> gesagt;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        ablage = new SpeicherPferde();
        werte = new AtomicReference<>(Pferdewerte.VORGABE);
        buch = new Stallbuch(ablage, werte::get, kasse, new Speicherzug());
        menue = new Stallmenue(buch, werte::get, b -> b + " M", Pferdestand.Eigenschaft::schluessel,
                () -> T0);
        gesagt = new ArrayList<>();
    }

    private Menuetafel seite(String seite, boolean nah) {
        return menue.seite(ANNA, "Stallmeister Ulrich", seite, () -> nah,
                (satz, einsatz) -> gesagt.add(satz.pfad()));
    }

    private static List<String> ziele(Menuetafel t) {
        List<String> z = new ArrayList<>();
        for (Menuetafel.Eintrag e : t.eintraege()) {
            if (e.ziel() instanceof Menuetafel.Ziel.Seite s) {
                z.add(s.name());
            }
        }
        return z;
    }

    private void gib(long betrag) {
        kasse.gutschreiben(ANNA, betrag, Buchungsgrund.BETREIBER_GUTSCHRIFT);
    }

    @Test
    @DisplayName("C5: Startseite je Lage - ohne Pferd Kaufen, mit Pferd Aufwerten")
    void startJeLage() {
        assertEquals(List.of(Stallmenue.KAUFEN), ziele(seite(Stallmenue.START, true)));
        gib(10_000L);
        assertNotNull(seite("pkj:black:none:10000", true));
        List<String> mitPferd = List.of(Stallmenue.STUFEN, Stallmenue.RUESTUNGEN,
                Stallmenue.NAME, Stallmenue.RUFEN);
        assertEquals(mitPferd, ziele(seite(Stallmenue.START, true)));
        // Unbekannter oder kaputter Seitenname -> Startseite.
        assertEquals(mitPferd, ziele(seite("quatsch", true)));
        assertEquals(mitPferd, ziele(seite("pkj:black:none:-1", true)));
        assertEquals(mitPferd, ziele(seite("pk:lila:none", true)));
        assertEquals(mitPferd, ziele(seite("prj:stone:5", true)));
    }

    @Test
    @DisplayName("C5: Kaufweg Fell -> Abzeichen -> Bestaetigung -> Ja bucht genau einmal")
    void kaufweg() {
        gib(30_000L);
        Menuetafel felle = seite(Stallmenue.KAUFEN, true);
        assertTrue(ziele(felle).contains("pf:black"));
        assertTrue(ziele(seite("pf:black", true)).contains("pk:black:white_dots"));
        Menuetafel ja = seite("pk:black:white_dots", true);
        assertEquals(List.of("pkj:black:white_dots:10000", "pf:black"), ziele(ja));
        Menuetafel danach = seite("pkj:black:white_dots:10000", true);
        assertEquals(List.of("stall.gekauft"), gesagt);
        assertEquals(List.of(Stallmenue.STUFEN, Stallmenue.RUESTUNGEN,
                Stallmenue.NAME, Stallmenue.RUFEN), ziele(danach));
        assertEquals(20_000L, kasse.guthaben(ANNA));
        assertEquals("white_dots", ablage.stand(ANNA).orElseThrow().abzeichen());
        // Doppelklick: kein zweites Pferd, keine zweite Buchung.
        assertNull(seite("pkj:black:white_dots:10000", true));
        assertEquals("stall.absage.schon-pferd", gesagt.get(1));
        assertEquals(20_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("C5: ausser Reichweite -> Absage, nichts gebucht (Kauf und Stufe)")
    void reichweite() {
        gib(100_000L);
        assertNull(seite("pkj:black:none:10000", false));
        assertEquals(List.of("stall.absage.fern"), gesagt);
        assertTrue(ablage.stand(ANNA).isEmpty());
        assertEquals(100_000L, kasse.guthaben(ANNA));
        seite("pkj:black:none:10000", true);
        assertNull(seite("psj:tempo:4000", false));
        assertEquals("stall.absage.fern", gesagt.get(2));
        assertEquals(0, ablage.stand(ANNA).orElseThrow().tempo());
        assertEquals(90_000L, kasse.guthaben(ANNA));
        assertTrue(Stallmenue.nahGenug(3.0, 0.0, 4.0, 5));
        assertTrue(!Stallmenue.nahGenug(3.0, 1.0, 4.0, 5));
    }

    @Test
    @DisplayName("C5: Bestaetigung mit geaendertem Preis -> neues Angebot, nichts gebucht")
    void neuesAngebot() {
        gib(100_000L);
        Pferdewerte v = Pferdewerte.VORGABE;
        werte.set(new Pferdewerte(v.an(), 12_000L, v.stufenHoechstens(), v.stufe0(), v.stufe5(),
                v.stufenpreis(), v.ruestung(), v.felle(), v.abzeichen(), v.tierarztGrund(),
                v.tierarztJeStufe(), v.umbenennen(), v.reichweite()));
        Menuetafel neu = seite("pkj:black:none:10000", true);
        assertEquals(List.of("stall.absage.neues-angebot"), gesagt);
        assertEquals(List.of("pkj:black:none:12000", "pf:black"), ziele(neu));
        assertTrue(ablage.stand(ANNA).isEmpty());
        assertEquals(100_000L, kasse.guthaben(ANNA));
        // Der Fehlversuch laesst das Angebot stehen: der neue Knopf bucht.
        seite("pkj:black:none:12000", true);
        assertEquals(88_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("C5: Stufentafel - erreicht, naechste mit Knopf, Stufe max ohne Knopf")
    void stufentafel() {
        gib(1_000_000L);
        seite("pkj:black:none:10000", true);
        assertEquals(List.of("ps:tempo", "ps:sprung", "ps:leben", Stallmenue.START),
                ziele(seite(Stallmenue.STUFEN, true)));
        long[] preise = {4000, 8000, 16000, 32000, 64000};
        for (long p : preise) {
            assertEquals(List.of("psj:tempo:" + p, Stallmenue.STUFEN),
                    ziele(seite("ps:tempo", true)));
            assertNotNull(seite("psj:tempo:" + p, true));
        }
        assertEquals(5, ablage.stand(ANNA).orElseThrow().tempo());
        assertEquals(List.of("ps:sprung", "ps:leben", Stallmenue.START),
                ziele(seite(Stallmenue.STUFEN, true)));
        gesagt.clear();
        assertNull(seite("ps:tempo", true));
        assertEquals(List.of("stall.absage.stufe-max"), gesagt);
    }

    @Test
    @DisplayName("C5: Ruestung - Wahl, Bestaetigung, Ja bucht; dieselbe noch einmal -> GLEICH")
    void ruestung() {
        gib(100_000L);
        seite("pkj:black:none:10000", true);
        assertEquals(List.of("pr:leather_horse_armor", "pr:iron_horse_armor",
                "pr:golden_horse_armor", "pr:diamond_horse_armor", Stallmenue.START),
                ziele(seite(Stallmenue.RUESTUNGEN, true)));
        assertEquals(List.of("prj:iron_horse_armor:6000", Stallmenue.RUESTUNGEN),
                ziele(seite("pr:iron_horse_armor", true)));
        gesagt.clear();
        assertNull(seite("prj:iron_horse_armor:6000", false));
        assertEquals(List.of("stall.absage.fern"), gesagt);
        assertEquals(90_000L, kasse.guthaben(ANNA));
        assertNotNull(seite("prj:iron_horse_armor:6000", true));
        assertEquals("iron_horse_armor", ablage.stand(ANNA).orElseThrow().ruestung());
        assertEquals(84_000L, kasse.guthaben(ANNA));
        assertNull(seite("pr:iron_horse_armor", true));
        assertEquals("stall.absage.gleich", gesagt.get(gesagt.size() - 1));
        assertEquals(84_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("C5: Steuerschuld -> der vorhandene Steuersatz, nichts gebucht")
    void steuerschuld() {
        gib(100_000L);
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return ANNA.equals(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        assertNull(seite("pk:black:none", true));
        assertNull(seite("pkj:black:none:10000", true));
        assertEquals(List.of(MarkSatz.STEUERSCHULD_KAUF.pfad(),
                MarkSatz.STEUERSCHULD_KAUF.pfad()), gesagt);
        assertTrue(ablage.stand(ANNA).isEmpty());
    }

    @Test
    @DisplayName("C5: jeder Absage-Bescheid hat einen Satz; ANGEBOT/ERLEDIGT sind keine")
    void jederBescheidHatEinenSatz() {
        for (Stallbuch.Bescheid b : Stallbuch.Bescheid.values()) {
            if (b == Stallbuch.Bescheid.ANGEBOT || b == Stallbuch.Bescheid.ERLEDIGT) {
                continue;
            }
            assertNotNull(Stallmenue.absage(b), b.name());
        }
        assertEquals(StallSatz.UNGEWISS, Stallmenue.absage(Stallbuch.Bescheid.UNGEWISS));
        assertEquals(MarkSatz.STEUERSCHULD_KAUF,
                Stallmenue.absage(Stallbuch.Bescheid.STEUERSCHULD));
    }

    // --- Name per Eingabefenster [C6] ---------------------------------------------------

    private void umbenennenKostet(long betrag) {
        Pferdewerte v = Pferdewerte.VORGABE;
        werte.set(new Pferdewerte(v.an(), v.kaufpreis(), v.stufenHoechstens(), v.stufe0(),
                v.stufe5(), v.stufenpreis(), v.ruestung(), v.felle(), v.abzeichen(),
                v.tierarztGrund(), v.tierarztJeStufe(), betrag, v.reichweite()));
    }

    private void kaufePferd() {
        gib(30_000L);
        seite("pkj:black:none:10000", true);
        gesagt.clear();
        assertEquals(20_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("C6: Name - Bestaetigung, erster Name frei, Doppelklick bucht nicht")
    void nameErsterFrei() {
        umbenennenKostet(2_500L);
        kaufePferd();
        assertTrue(menue.merkeName(ANNA, "  Blitz "));
        Menuetafel ja = seite(Stallmenue.NAME_BESTAETIGEN, true);
        assertEquals(List.of("pnj:0", Stallmenue.START), ziele(ja));
        assertTrue(gesagt.isEmpty());
        Menuetafel danach = seite("pnj:0", true);
        assertEquals(List.of("stall.benannt-frei"), gesagt);
        assertTrue(ziele(danach).contains(Stallmenue.NAME));
        assertEquals("blitz", ablage.stand(ANNA).orElseThrow().name());
        assertEquals(20_000L, kasse.guthaben(ANNA));
        // Doppelklick: kein Merker mehr -> Startseite, kein Satz, keine Buchung.
        assertNotNull(seite("pnj:0", true));
        assertEquals(1, gesagt.size());
        assertEquals(20_000L, kasse.guthaben(ANNA));
        assertEquals(1, ablage.stand(ANNA).orElseThrow().umbenannt());
    }

    @Test
    @DisplayName("C6: Name - zweiter kostet umbenennen; fern und neues Angebot buchen nichts")
    void nameZweiterKostet() {
        umbenennenKostet(2_500L);
        kaufePferd();
        menue.merkeName(ANNA, "blitz");
        seite("pnj:0", true);
        gesagt.clear();
        assertTrue(menue.merkeName(ANNA, "donner"));
        // Altes Angebot (frei) -> neues Angebot, nichts gebucht, der Merker bleibt.
        Menuetafel neu = seite("pnj:0", true);
        assertEquals(List.of("stall.absage.neues-angebot"), gesagt);
        assertEquals(List.of("pnj:2500", Stallmenue.START), ziele(neu));
        assertEquals("blitz", ablage.stand(ANNA).orElseThrow().name());
        // Ausser Reichweite -> Absage, nichts gebucht, der Merker bleibt.
        assertNull(seite("pnj:2500", false));
        assertEquals("stall.absage.fern", gesagt.get(1));
        assertEquals("blitz", ablage.stand(ANNA).orElseThrow().name());
        assertEquals(20_000L, kasse.guthaben(ANNA));
        seite("pnj:2500", true);
        assertEquals("stall.benannt", gesagt.get(2));
        assertEquals("donner", ablage.stand(ANNA).orElseThrow().name());
        assertEquals(17_500L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("C6: Name - ohne Merker oder ohne Pferd nur die Startseite, nichts gesagt")
    void nameOhneMerker() {
        assertEquals(List.of(Stallmenue.KAUFEN), ziele(seite(Stallmenue.NAME_BESTAETIGEN, true)));
        assertTrue(menue.merkeName(ANNA, "blitz"));
        // Ohne Pferd: Startseite, kein Satz.
        assertEquals(List.of(Stallmenue.KAUFEN), ziele(seite("pnj:0", true)));
        kaufePferd();
        assertEquals(List.of(Stallmenue.STUFEN, Stallmenue.RUESTUNGEN, Stallmenue.NAME,
                Stallmenue.RUFEN),
                ziele(seite("pnj:x", true)));
        assertTrue(gesagt.isEmpty());
        assertTrue(ablage.stand(ANNA).orElseThrow().name() == null);
    }

    @Test
    @DisplayName("C6: Name - Eingabefenster: leer, zu lang, falsche Zeichen; Merker nimmt nur Brauchbares")
    void namenseingabe() {
        Texteingabe ein = Stallmenue.namenseingabe();
        assertEquals(32, ein.hoechstlaenge());
        assertEquals(Texteingabe.Bescheid.LEER, ein.pruefe("   ").bescheid());
        assertEquals(Texteingabe.Bescheid.ZU_LANG, ein.pruefe("a".repeat(33)).bescheid());
        assertEquals(Texteingabe.Bescheid.GUT, ein.pruefe("a".repeat(32)).bescheid());
        assertEquals(Texteingabe.Bescheid.GUT, ein.pruefe("Blitz").bescheid());
        assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN, ein.pruefe("<b>x").bescheid());
        assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN, ein.pruefe("ab").bescheid());
        assertTrue(!menue.merkeName(ANNA, "<b>x"));
        assertTrue(!menue.merkeName(ANNA, ""));
        assertTrue(!menue.merkeName(ANNA, null));
        // Nichts gemerkt -> die Bestaetigung bleibt die Startseite.
        kaufePferd();
        assertEquals(List.of(Stallmenue.STUFEN, Stallmenue.RUESTUNGEN, Stallmenue.NAME,
                Stallmenue.RUFEN),
                ziele(seite(Stallmenue.NAME_BESTAETIGEN, true)));
    }

    @Test
    @DisplayName("C5: melde(\"gestuet\") steht genau einmal, in richteBahnCEin - nie im Neuladen")
    void meldeNurBeimStart() {
        String text = null;
        for (var datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals("FreimarkenPlugin.java")) {
                text = Quellen.text(datei);
            }
        }
        assertNotNull(text);
        String zeile = "ortsmenues.melde(\"gestuet\"";
        assertEquals(text.indexOf(zeile), text.lastIndexOf(zeile), "zweimal gemeldet");
        assertTrue(text.indexOf(zeile) >= 0, "der Stallmeister ist nicht gemeldet");
        int start = text.indexOf("private void richteBahnCEin()");
        int ende = text.indexOf("\n    }\n", start);
        assertTrue(start >= 0 && text.indexOf(zeile) > start && text.indexOf(zeile) < ende,
                "melde steht nicht in richteBahnCEin");
        int neu = text.indexOf("private List<String> uebernimmBahnC(");
        String neuladen = text.substring(neu, text.indexOf("\n    }\n", neu));
        assertTrue(!neuladen.contains("melde("), neuladen);
        assertTrue(text.contains("STALL_RECHT = \"freimarken.pferd\""));
    }

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration datei = new YamlConfiguration();
        try {
            datei.loadFromString(text);
        } catch (org.bukkit.configuration.InvalidConfigurationException kaputt) {
            throw new AssertionError(kaputt);
        }
        return datei;
    }
}
