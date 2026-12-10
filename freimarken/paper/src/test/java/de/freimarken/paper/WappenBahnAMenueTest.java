package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherWappen;
import de.freimarken.kern.Wappen;
import de.freimarken.kern.Steuersperre;
import de.freimarken.kern.Wappenbuch;
import de.freimarken.kern.Wappenfarbe;
import de.freimarken.kern.Wappenwerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Menue des Wappenmeisters [09.12.2026, E6, A6, Bahn A Runde 6]. */
@DisplayName("Wappenrolle - Menue am Wappenmeister (Bahn A)")
class WappenBahnAMenueTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Instant JETZT = Instant.parse("2026-12-09T20:00:00Z");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private Goldkasse gold;
    private AtomicReference<Wappenwerte> werte;
    private Wappenbuch buch;
    private Wappenmenue menue;
    private List<String> gesagt;
    private List<String> klagen;
    private boolean platz;
    private List<Wappen> gegeben;

    @BeforeEach
    void frisch() {
        gold = new Goldkasse(new SpeicherKasse(0L));
        werte = new AtomicReference<>(new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L));
        buch = new Wappenbuch(new SpeicherWappen(), gold, werte::get, () -> JETZT);
        gesagt = new ArrayList<>();
        klagen = new ArrayList<>();
        platz = true;
        gegeben = new ArrayList<>();
        menue = new Wappenmenue(buch, werte::get, b -> b + " GM", SPRACHE::wort,
                new Wappenbanner<>(k -> k),
                klagen::add, new Wappensperre(() -> 0L, klagen::add));
    }

    private Menuetafel seite(UUID wer, String seite, boolean nah) {
        return menue.seite(wer, "Wappenmeister Hartmut", seite, () -> nah, () -> platz,
                gegeben::add, (satz, einsatz) -> gesagt.add(satz.pfad()));
    }

    private Menuetafel seite(String seite) {
        return seite(ANNA, seite, true);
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

    private static String ding(Menuetafel t, int fach) {
        return t.eintraege().stream().filter(e -> e.fach() == fach).findFirst()
                .map(Menuetafel.Eintrag::gegenstand).orElse("");
    }

    private void gib(UUID wer, long goldmark) {
        gold.gutschreiben(wer, goldmark, Buchungsgrund.WECHSEL_GOLDMARK_HER);
    }

    private long gebucht(UUID wer) {
        return gold.verlauf(wer, 50).stream()
                .filter(b -> b.grund() == Buchungsgrund.WAPPEN).count();
    }

    /** Grund red, Kreuz gelb - ueber das Menue selbst. */
    private void entwirf(UUID wer) {
        seite(wer, "wg:red", true);
        seite(wer, "wz:kreuz:yellow", true);
    }

    @Test
    @DisplayName("31ka-53 - Startseite je Lage: kein Entwurf / Entwurf / eingetragen")
    void startJeLage() {
        Menuetafel leer = seite(Wappenmenue.START);
        assertEquals(List.of(Wappenmenue.GRUND), ziele(leer));
        assertEquals("white_banner", ding(leer, 5));
        seite("wg:red");
        assertEquals(List.of(Wappenmenue.GRUND, Wappenmenue.ZEICHEN, Wappenmenue.VERWERFEN,
                Wappenmenue.EINTRAGEN), ziele(seite(Wappenmenue.START)));
        Menuetafel mitZeichen = seite("wz:kreuz:yellow");
        assertEquals(List.of(Wappenmenue.GRUND, Wappenmenue.ZEICHEN, Wappenmenue.WEG,
                Wappenmenue.VERWERFEN, Wappenmenue.EINTRAGEN), ziele(mitZeichen));
        assertEquals("red_banner", ding(mitZeichen, 5));
        assertEquals("", ding(mitZeichen, 3), "noch nichts eingetragen");
        // Formseite: alle 19 Formen, dann die Farbseite zur Form mit 16 Farben.
        assertEquals(Bannerform.values().length + 1, ziele(seite(Wappenmenue.ZEICHEN)).size());
        List<String> farben = ziele(seite("wf:rand"));
        assertEquals(17, farben.size());
        assertTrue(farben.contains("wz:rand:light_blue"), farben.toString());
        gib(ANNA, 100L);
        seite(Wappenmenue.EINTRAGEN);
        seite("wj:eintragen:25");
        Menuetafel eingetragen = seite(Wappenmenue.START);
        assertEquals("red_banner", ding(eingetragen, 3));
        assertEquals(List.of(), gesagt.stream().filter(p -> !p.equals("wappen.eingetragen"))
                .toList());
        // Verwerfen: der Entwurf geht, das eingetragene Wappen bleibt.
        Menuetafel danach = seite(Wappenmenue.VERWERFEN);
        assertEquals(List.of(Wappenmenue.GRUND, Wappenmenue.BANNER), ziele(danach));
        assertEquals("red_banner", ding(danach, 3));
    }

    @Test
    @DisplayName("31ka-54 - unbekannte oder kaputte Seitennamen zeichnen die Startseite und"
            + " aendern nichts")
    void kaputt() {
        Menuetafel start = seite(Wappenmenue.START);
        for (String s : List.of("xyz", "wg:lila", "wz:kreuz", "wz:stern:red", "wz:kreuz:lila",
                "wf:stern", "wj:eintragen:-1", "wj:eintragen:abc", "wj:eintragen:",
                "wj:eintragen:1234567890123456789", "wz")) {
            assertEquals(ziele(start), ziele(seite(s)), s);
        }
        assertNull(seite(Wappenmenue.EINTRAGEN), "ohne Entwurf eine Absage");
        assertTrue(buch.entwurf(ANNA).isEmpty());
        assertEquals(List.of("wappen.absage.kein-entwurf"), gesagt, "nur 'we' ohne Entwurf");
        assertEquals(0L, gebucht(ANNA));
    }

    @Test
    @DisplayName("31ka-55 - Eintragen: Preis im Seitennamen geaendert -> neues Angebot, nichts"
            + " gebucht; dann einmal gebucht; Doppelklick bucht nicht doppelt")
    void eintragen() {
        gib(ANNA, 100L);
        entwirf(ANNA);
        Menuetafel frage = seite(Wappenmenue.EINTRAGEN);
        assertEquals(List.of("wj:eintragen:25", Wappenmenue.START), ziele(frage));
        assertEquals("red_banner", ding(frage, 4));
        Menuetafel neu = seite("wj:eintragen:24");
        assertEquals(List.of("wappen.absage.neues-angebot"), gesagt);
        assertEquals(List.of("wj:eintragen:25", Wappenmenue.START), ziele(neu));
        assertEquals(0L, gebucht(ANNA));
        gesagt.clear();
        assertNotNull(seite("wj:eintragen:25"));
        assertEquals(List.of("wappen.eingetragen"), gesagt);
        assertEquals(1L, gebucht(ANNA));
        assertEquals(75L, gold.guthaben(ANNA));
        gesagt.clear();
        seite("wj:eintragen:25");
        assertEquals(List.of("wappen.absage.kein-angebot"), gesagt);
        assertEquals(1L, gebucht(ANNA));
        // Dasselbe Bild noch einmal: nichts zu tun.
        gesagt.clear();
        assertNull(seite(Wappenmenue.EINTRAGEN));
        assertEquals(List.of("wappen.absage.unveraendert"), gesagt);
        // Ein weiteres Zeichen: Aendern kostet 10.
        seite("wz:rand:black");
        assertEquals(List.of("wj:eintragen:10", Wappenmenue.START),
                ziele(seite(Wappenmenue.EINTRAGEN)));
    }

    @Test
    @DisplayName("31ka-56 - ausser Reichweite: Absage, nichts gebucht, das Angebot bleibt")
    void fern() {
        gib(ANNA, 100L);
        entwirf(ANNA);
        seite(Wappenmenue.EINTRAGEN);
        assertNull(seite(ANNA, "wj:eintragen:25", false));
        assertEquals(List.of("wappen.absage.fern"), gesagt);
        assertEquals(0L, gebucht(ANNA));
        assertEquals(25L, buch.eintragAngebot(ANNA).orElseThrow());
        seite("wj:eintragen:25");
        assertEquals(1L, gebucht(ANNA));
    }

    @Test
    @DisplayName("31ka-57 - Steuerschuld sagt den Steuersatz; belegt, zu wenig Goldmark und"
            + " ungewiss je ihren Satz; nichts gebucht")
    void absagen() {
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
        entwirf(ANNA);
        assertNull(seite(Wappenmenue.EINTRAGEN));
        assertEquals(List.of(MarkSatz.STEUERSCHULD_KAUF.pfad()), gesagt);
        buch.gibSteuersperre(Steuersperre.NIE);
        // Zu wenig Goldmark: das Angebot kommt, der Ja-Knopf sagt nein.
        gesagt.clear();
        seite(Wappenmenue.EINTRAGEN);
        assertNull(seite("wj:eintragen:25"));
        assertEquals(List.of("wappen.absage.zu-wenig-goldmark"), gesagt);
        // Bert traegt dasselbe Bild ein - fuer Anna ist es belegt.
        gib(BERT, 100L);
        entwirf(BERT);
        seite(BERT, Wappenmenue.EINTRAGEN, true);
        seite(BERT, "wj:eintragen:25", true);
        assertEquals(1L, gebucht(BERT));
        gesagt.clear();
        gib(ANNA, 100L);
        assertNull(seite(Wappenmenue.EINTRAGEN));
        assertEquals(List.of("wappen.absage.belegt"), gesagt);
        assertEquals(0L, gebucht(ANNA));
        // Zu viele Zeichen (hoechstens 4): der Knopf faellt weg, der Seitenname sagt nein.
        gesagt.clear();
        seite("wz:rand:black");
        seite("wz:kreis:white");
        Menuetafel voll = seite("wz:raute:blue");
        assertTrue(!ziele(voll).contains(Wappenmenue.ZEICHEN), ziele(voll).toString());
        seite("wz:pfahl:green");
        assertEquals(List.of("wappen.absage.zu-viele-zeichen"), gesagt);
    }

    @Test
    @DisplayName("31ka-58 - jeder Bescheid des Wappenbuchs hat genau einen Satz; ENTWURF und"
            + " ANGEBOT zeichnen nur die Seite")
    void jederBescheid() {
        Set<Satz> saetze = new HashSet<>();
        for (Wappenbuch.Bescheid b : Wappenbuch.Bescheid.values()) {
            if (b == Wappenbuch.Bescheid.ENTWURF || b == Wappenbuch.Bescheid.ANGEBOT) {
                assertThrows(IllegalArgumentException.class, () -> Wappenmenue.satz(b));
                continue;
            }
            assertTrue(saetze.add(Wappenmenue.satz(b)), "doppelt: " + b);
        }
        assertEquals(Wappenbuch.Bescheid.values().length - 2, saetze.size());
        assertEquals(WappenSatz.ZAHLUNG_UNGEWISS,
                Wappenmenue.satz(Wappenbuch.Bescheid.ZAHLUNG_UNGEWISS));
        assertEquals(MarkSatz.STEUERSCHULD_KAUF,
                Wappenmenue.satz(Wappenbuch.Bescheid.STEUERSCHULD));
    }

    @Test
    @DisplayName("31ka-60 - Banner: Muster je Form in Ebenenreihenfolge; fehlendes Muster ->"
            + " Klage, Form ausgeblendet, kein Banner")
    void muster() {
        Wappenbanner<String> alle = new Wappenbanner<>(k -> "minecraft:" + k);
        assertEquals(List.of(), alle.klagen());
        Wappen w = Wappen.nurGrund("red").mitZeichen(Bannerform.RAND, "black")
                .mitZeichen(Bannerform.KREUZ, "yellow").mitZeichen(Bannerform.KREIS, "white");
        assertEquals(List.of(new Wappenbanner.Ebene<>("minecraft:border", "black"),
                new Wappenbanner.Ebene<>("minecraft:straight_cross", "yellow"),
                new Wappenbanner.Ebene<>("minecraft:circle", "white")),
                alle.ebenen(w).orElseThrow());
        Wappenbanner<String> ohneKreis = new Wappenbanner<>(Map.of(
                "border", "b", "straight_cross", "s")::get);
        assertEquals(Bannerform.values().length - 2, ohneKreis.klagen().size());
        assertTrue(ohneKreis.klagen().contains("Wappenrolle: Bannermuster minecraft:circle"
                + " fehlt - die Form kreis ist im Menue ausgeblendet."), ohneKreis.klagen()
                .toString());
        assertTrue(!ohneKreis.verfuegbar(Bannerform.KREIS) && ohneKreis.verfuegbar(Bannerform.RAND));
        assertTrue(ohneKreis.ebenen(w).isEmpty());
        // Im Menue: nur die zwei Formen, und ein Wappen mit Kreis gibt kein Banner.
        menue = new Wappenmenue(buch, werte::get, b -> b + " GM", SPRACHE::wort, ohneKreis,
                klagen::add, new Wappensperre(() -> 0L, klagen::add));
        seite("wg:red");
        assertEquals(List.of("wf:kreuz", "wf:rand", Wappenmenue.START),
                ziele(seite(Wappenmenue.ZEICHEN)));
    }

    @Test
    @DisplayName("31ka-61 - Banner holen: voller Rucksack -> nichts gebucht, nichts gegeben;"
            + " mit Platz einmal gebucht und gegeben; Doppelklick bucht nicht doppelt")
    void bannerHolen() {
        gib(ANNA, 100L);
        entwirf(ANNA);
        seite(Wappenmenue.EINTRAGEN);
        seite("wj:eintragen:25");
        assertEquals(List.of("wj:banner:1", Wappenmenue.START), ziele(seite(Wappenmenue.BANNER)));
        platz = false;
        gesagt.clear();
        assertNull(seite("wj:banner:1"));
        assertEquals(List.of("wappen.absage.kein-platz"), gesagt);
        assertEquals(List.of(), gegeben);
        assertEquals(1L, gebucht(ANNA), "nur das Eintragen");
        platz = true;
        gesagt.clear();
        assertNull(seite(ANNA, "wj:banner:1", false));
        assertEquals(List.of("wappen.absage.fern"), gesagt);
        gesagt.clear();
        seite("wj:banner:2");
        assertEquals(List.of("wappen.absage.neues-angebot"), gesagt);
        assertEquals(List.of(), gegeben);
        gesagt.clear();
        assertNotNull(seite("wj:banner:1"));
        assertEquals(List.of("wappen.banner-bezahlt"), gesagt);
        assertEquals(List.of(buch.eingetragen(ANNA).orElseThrow().wappen()), gegeben);
        assertEquals(2L, gebucht(ANNA));
        gesagt.clear();
        seite("wj:banner:1");
        assertEquals(List.of("wappen.absage.kein-angebot"), gesagt);
        assertEquals(1, gegeben.size());
        assertEquals(2L, gebucht(ANNA));
        // Ohne eingetragenes Wappen kein Knopf und eine Absage.
        gesagt.clear();
        assertNull(seite(BERT, Wappenmenue.BANNER, true));
        assertEquals(List.of("wappen.absage.kein-wappen"), gesagt);
    }

    @Test
    @DisplayName("31ka-62 - die Marke am Banner ist der Traeger: die Naht gibt die UUID des"
            + " Spielers herein, und gegenstand schreibt sie unter freimarken:wappen")
    void marke() {
        assertEquals("freimarken:wappen", Wappenbanner.MARKE);
        String roh = String.join(" ", Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString().equals("Wappenbanner.java"))
                .findFirst().orElseThrow()).split("\\s+"));
        // Seit A12 schreibt nur markiere die Marke (eine Stelle, WappenBahnAMarkeTest 31kb-18).
        assertTrue(roh.contains("SCHLUESSEL = java.util.Objects.requireNonNull("
                + "org.bukkit.NamespacedKey.fromString(MARKE));"), roh);
        assertTrue(roh.contains("markiere(meta.getPersistentDataContainer(),"
                + " traeger.toString());"), roh);
        String naht = String.join(" ", Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString().equals("Wappenmenue.java"))
                .findFirst().orElseThrow()).split("\\s+"));
        assertTrue(naht.contains("Wappenbanner.gegenstand(muster, wappen, wer.getUniqueId(),"),
                naht);
    }

    @Test
    @DisplayName("31ka-59 - das Menue wird genau einmal gemeldet, in richteBahnAEin, mit"
            + " dem Recht freimarken.wappen - nicht beim Neuladen")
    void gemeldet() {
        String roh = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        assertEquals(1, roh.split("melde\\(\"wappenrolle\"", -1).length - 1);
        int kopf = roh.indexOf("private void richteBahnAEin() {");
        int ende = roh.indexOf("\n    }\n", kopf);
        int melde = roh.indexOf("melde(\"wappenrolle\"");
        assertTrue(kopf >= 0 && kopf < melde && melde < ende, "melde steht in richteBahnAEin");
        String koerper = String.join(" ", roh.substring(kopf, ende).split("\\s+"));
        assertTrue(koerper.contains("if (ortsmenues != null) {")
                && koerper.contains("WAPPEN_RECHT);"), koerper);
        assertEquals("freimarken.wappen", FreimarkenPlugin.WAPPEN_RECHT);
        assertEquals(List.of(), klagen);
    }

    @Test
    @DisplayName("31ka-63 - jede Wappenfarbe und jede Form hat ein eigenes deutsches Wort"
            + " ohne Rohnamen")
    void woerter() {
        Set<String> farbwoerter = new HashSet<>();
        for (Wappenfarbe.Farbe farbe : Wappenfarbe.ALLE) {
            String wort = SPRACHE.wort(Wappenmenue.wort(farbe), Einsatz.keine());
            assertTrue(!wort.isBlank() && !wort.contains("_") && !wort.contains("-")
                    && !wort.equals(farbe.name()), farbe.name() + " -> " + wort);
            farbwoerter.add(wort);
        }
        assertEquals(16, farbwoerter.size(), farbwoerter.toString());
        Set<String> formwoerter = new HashSet<>();
        for (Bannerform form : Bannerform.values()) {
            String wort = SPRACHE.wort(Wappenmenue.wort(form), Einsatz.keine());
            assertTrue(!wort.isBlank() && !wort.contains("_") && !wort.contains("-")
                    && !wort.equals(form.schluessel()), form + " -> " + wort);
            formwoerter.add(wort);
        }
        assertEquals(19, formwoerter.size(), formwoerter.toString());
        // Stichproben gegen Literale - nicht aus wort() selbst geholt.
        assertEquals("Hellblau", SPRACHE.wort(Wappenmenue.wort(
                Wappenfarbe.zu("light_blue").orElseThrow()), Einsatz.keine()));
        assertEquals("Oberer Streifen", SPRACHE.wort(Wappenmenue.wort(
                Bannerform.STREIFEN_OBEN), Einsatz.keine()));
        assertThrows(IllegalArgumentException.class, () -> Wappenmenue.wort(
                new Wappenfarbe.Farbe("lila", "#000000")));
    }

    /** Name und Erklaerung jedes Eintrags als Klartext, dazu seine eingesetzten Werte. */
    private static List<String> texte(Menuetafel t) {
        List<String> texte = new ArrayList<>();
        for (Menuetafel.Eintrag e : t.eintraege()) {
            texte.addAll(e.einsatz().werte().values());
            for (Satz s : List.of(e.name(), e.erklaerung())) {
                SPRACHE.bau(s, 1L, e.einsatz()).forEach(z -> texte.add(Sprachprobe.nurText(z)));
            }
        }
        return texte;
    }

    @Test
    @DisplayName("31ka-64 - kein Knopf, keine Lore und keine Bestaetigung zeigt einen"
            + " Rohnamen: Woerter fuer Grund, Zeichen, Farben und Formen")
    void menueOhneRohnamen() {
        gib(ANNA, 100L);
        entwirf(ANNA);
        seite("wz:schraeg-links:light_blue");
        List<Menuetafel> seiten = new ArrayList<>(List.of(seite(Wappenmenue.START),
                seite(Wappenmenue.GRUND), seite(Wappenmenue.ZEICHEN), seite("wf:rand"),
                seite(Wappenmenue.EINTRAGEN)));
        seite("wj:eintragen:25");
        seiten.add(seite(Wappenmenue.START));
        seiten.add(seite(Wappenmenue.BANNER));
        Set<String> roh = new HashSet<>(Wappenfarbe.namen());
        roh.addAll(Bannerform.alleSchluessel());
        List<String> alle = new ArrayList<>();
        for (Menuetafel t : seiten) {
            assertNotNull(t);
            alle.addAll(texte(t));
        }
        for (String text : alle) {
            assertTrue(!text.contains("_") && !roh.contains(text)
                    && !text.matches(".*[a-z]:[a-z].*")
                    && Bannerform.alleSchluessel().stream().filter(k -> k.contains("-"))
                            .noneMatch(text::contains), text);
        }
        assertTrue(alle.contains("Zeichen (2 von 4): Kreuz in Gelb, Schraegbalken links in"
                + " Hellblau"), alle.toString());
        assertTrue(alle.contains("Dein eingetragenes Wappen: Grund Rot"), alle.toString());
        assertTrue(alle.contains("Klick: Rand in dieser Farbe obenauf"), alle.toString());
        assertTrue(alle.contains("Hellblau") && alle.contains("Oberer Streifen"),
                alle.toString());
    }
}
