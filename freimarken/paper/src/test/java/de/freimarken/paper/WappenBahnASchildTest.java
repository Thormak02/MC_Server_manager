package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherWappen;
import de.freimarken.kern.Steuersperre;
import de.freimarken.kern.Wappen;
import de.freimarken.kern.Wappenablage;
import de.freimarken.kern.Wappenbuch;
import de.freimarken.kern.Wappenwerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Schildwappen beim Ruestungsschmied [09.12.2026, A18, Bahn A Runde 18]. */
@DisplayName("Wappenrolle - Schildwappen beim Ruestungsschmied (Bahn A)")
class WappenBahnASchildTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Instant JETZT = Instant.parse("2026-12-09T20:00:00Z");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Wappenschild.Schild SCHILD =
            new Wappenschild.Schild("shield", false, false, false, "0:1:AAA");
    private static final Wappenschild.Schild ANDERER =
            new Wappenschild.Schild("shield", false, false, false, "0:1:BBB");

    private Goldkasse gold;
    private SpeicherWappen ablage;
    private AtomicReference<Wappenwerte> werte;
    private Wappenbuch buch;
    private Wappenschild schild;
    private List<String> gesagt;
    private List<Wappen> getragen;
    private List<String> klagen;
    /** Je ungewisse Zahlung "Stoerung Preis" - der Haken zur Wartesperre [A19]. */
    private List<String> ungewisse;

    @BeforeEach
    void frisch() {
        gold = new Goldkasse(new SpeicherKasse(0L));
        ablage = new SpeicherWappen();
        werte = new AtomicReference<>(
                new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L, 3L));
        buch = new Wappenbuch(ablage, gold, werte::get, () -> JETZT);
        gesagt = new ArrayList<>();
        getragen = new ArrayList<>();
        klagen = new ArrayList<>();
        ungewisse = new ArrayList<>();
        Wappenmenue menue = new Wappenmenue(buch, werte::get, b -> b + " GM", SPRACHE::wort,
                new Wappenbanner<>(k -> k), klagen::add,
                new Wappensperre(() -> 0L, klagen::add));
        schild = new Wappenschild(buch, werte::get, b -> b + " GM", menue, klagen::add);
    }

    private static Wappen kreuz() {
        return Wappen.nurGrund("red").mitZeichen(Bannerform.KREUZ, "yellow");
    }

    private void traegt(UUID wer, Wappen w) {
        ablage.lege(wer, Wappenablage.ART_SPIELER, w, ablage.lies(wer), JETZT);
    }

    private void gib(UUID wer, long goldmark) {
        gold.gutschreiben(wer, goldmark, Buchungsgrund.WECHSEL_GOLDMARK_HER);
    }

    private long gebucht(UUID wer) {
        return gold.verlauf(wer, 50).stream()
                .filter(b -> b.grund() == Buchungsgrund.WAPPEN).count();
    }

    private static final Menuetafel START = new Menuetafel(SchmiedSatz.MENUE_TITEL, 4,
            List.of(), Einsatz.von("name", "Ruestungsschmied Konrad"));

    private Menuetafel seite(String seite, Wappenschild.Schild jetzt) {
        return schild.seite(ANNA, "Ruestungsschmied Konrad", seite, jetzt, getragen::add,
                (satz, einsatz) -> gesagt.add(satz.pfad()), this::merkeUngewiss, () -> START);
    }

    private void merkeUngewiss(Throwable fehler, long preis) {
        ungewisse.add(fehler.getClass().getSimpleName() + " " + preis);
    }

    private static String ja(Menuetafel t) {
        for (Menuetafel.Eintrag e : t.eintraege()) {
            if (e.fach() == Schmiedmenue.FACH_JA
                    && e.ziel() instanceof Menuetafel.Ziel.Seite s) {
                return s.name();
            }
        }
        throw new AssertionError("kein Ja-Knopf");
    }

    @Test
    @DisplayName("31kc-39 - der Knopf: grau mit Grund (kein Schild, Leihgabe, verziert,"
            + " graviert, kein Wappen, aus), sonst zur Ja-Seite mit dem Preis")
    void knopf() {
        Wappenwerte w = werte.get();
        assertEquals(Wappenschild.Stand.OHNE_SCHILD,
                Wappenschild.stand(w, true, Wappenschild.Schild.LEER));
        assertEquals(Wappenschild.Stand.OHNE_SCHILD, Wappenschild.stand(w, true,
                new Wappenschild.Schild("diamond_chestplate", false, false, false, "x")));
        assertEquals(Wappenschild.Stand.LEIHGABE, Wappenschild.stand(w, true,
                new Wappenschild.Schild("shield", true, false, false, "x")));
        assertEquals(Wappenschild.Stand.VERZIERT, Wappenschild.stand(w, true,
                new Wappenschild.Schild("shield", false, true, false, "x")));
        assertEquals(Wappenschild.Stand.VERZIERT, Wappenschild.stand(w, true,
                new Wappenschild.Schild("shield", false, false, true, "x")));
        assertEquals(Wappenschild.Stand.OHNE_WAPPEN, Wappenschild.stand(w, false, SCHILD));
        assertEquals(Wappenschild.Stand.GUT, Wappenschild.stand(w, true, SCHILD));
        assertEquals(Wappenschild.Stand.AUS, Wappenschild.stand(
                new Wappenwerte(false, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L, 3L), true, SCHILD));
        // Ohne Wappen: grau, Grund "ohne-wappen", kein Ziel.
        Menuetafel.Eintrag grau = schild.knopf(ANNA, SCHILD);
        assertEquals(Wappenschild.FACH, grau.fach());
        assertEquals(WappenSatz.SCHILD_NICHT_NAME, grau.name());
        assertEquals(WappenSatz.SCHILD_OHNE_WAPPEN, grau.erklaerung());
        assertTrue(grau.ziel() instanceof Menuetafel.Ziel.Nichts);
        traegt(ANNA, kreuz());
        Menuetafel.Eintrag gut = schild.knopf(ANNA, SCHILD);
        assertEquals(WappenSatz.SCHILD_NAME, gut.name());
        assertEquals(new Menuetafel.Ziel.Seite(Wappenschild.JA), gut.ziel());
        assertEquals("3 GM", gut.einsatz().werte().get("preis"));
        assertEquals(WappenSatz.SCHILD_LEIHGABE, schild.knopf(ANNA,
                new Wappenschild.Schild("shield", true, false, false, "x")).erklaerung());
        // Der Knopf steht auf der Startseite - auch mit leerer Hand.
        Schmiedmenue.Lage lage = new Schmiedmenue.Lage("ruestung", "Konrad",
                de.freimarken.kern.Schmiedebuch.Stueck.leer(0), null, null, null, false, false,
                false, "Ruestung", gut);
        assertTrue(Schmiedmenue.seite(lage, Schmiedmenue.START, b -> b + " M").eintraege()
                .contains(gut));
        assertFalse(Wappenschild.istSeite(Schmiedmenue.START));
        assertTrue(Wappenschild.istSeite(Wappenschild.JA));
        assertTrue(Wappenschild.istSeite(Wappenschild.AUFTRAGEN + "3"));
    }

    @Test
    @DisplayName("31kc-40 - Kauf: Ja-Seite merkt Preis und Schild; derselbe Schild -> einmal"
            + " gebucht, DANN getragen; ein anderer Schild -> Absage ohne Buchung und ohne Meta")
    void kauf() {
        traegt(ANNA, kreuz());
        gib(ANNA, 10L);
        Menuetafel ja = seite(Wappenschild.JA, SCHILD);
        assertNotNull(ja);
        assertEquals(Wappenschild.AUFTRAGEN + "3", ja(ja));
        // Getauscht zwischen Ja-Seite und Klick: nichts gebucht, nichts getragen.
        assertNull(seite(ja(ja), ANDERER));
        assertEquals(List.of("wappen.absage.schild-getauscht"), gesagt);
        assertEquals(0L, gebucht(ANNA));
        assertEquals(List.of(), getragen);
        // Kein Schild mehr in der Hand: ebenso.
        gesagt.clear();
        assertNull(seite(ja(ja), Wappenschild.Schild.LEER));
        assertEquals(List.of("wappen.absage.schild-getauscht"), gesagt);
        assertEquals(List.of(), getragen);
        // Derselbe Schild: gebucht, dann getragen.
        gesagt.clear();
        assertNull(seite(ja(ja), SCHILD));
        assertEquals(List.of("wappen.schild-bezahlt"), gesagt);
        assertEquals(1L, gebucht(ANNA));
        assertEquals(7L, gold.guthaben(ANNA));
        assertEquals(List.of(kreuz()), getragen);
        // Noch einmal derselbe Klick: kein Angebot, nichts gebucht.
        gesagt.clear();
        assertNull(seite(ja(ja), SCHILD));
        assertEquals(List.of("wappen.absage.kein-angebot"), gesagt);
        assertEquals(1L, gebucht(ANNA));
        assertEquals(1, getragen.size());
    }

    @Test
    @DisplayName("31kc-41 - Absagen ohne Buchung: kein Wappen, Steuerschuld, zu wenig Goldmark;"
            + " Preisabweichung -> neue Ja-Seite; ungewiss -> Schild unveraendert")
    void absagen() {
        // Kein Wappen: Ja-Seite sagt ab.
        assertNotNull(seite(Wappenschild.JA, SCHILD), "nicht GUT -> Startseite");
        assertEquals(List.of(), gesagt);
        traegt(ANNA, kreuz());
        // Leihgabe/verziert: die Ja-Seite zeigt nur den Start.
        assertEquals(START, seite(Wappenschild.JA,
                new Wappenschild.Schild("shield", true, false, false, "x")));
        assertEquals(START, seite(Wappenschild.JA,
                new Wappenschild.Schild("shield", false, true, false, "x")));
        assertTrue(buch.schildAngebot(ANNA).isEmpty(), "kein Angebot gemerkt");
        // Steuerschuld: Absage, nichts gemerkt.
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return ANNA.equals(spieler);
            }

            @Override
            public boolean stadtGesperrt(de.freimarken.kern.Parzelle stadt) {
                return false;
            }
        });
        assertNull(seite(Wappenschild.JA, SCHILD));
        assertEquals(List.of("mark.steuerschuld-kauf"), gesagt);
        assertTrue(buch.schildAngebot(ANNA).isEmpty());
        buch.gibSteuersperre(Steuersperre.NIE);
        // Zu wenig Goldmark.
        gesagt.clear();
        Menuetafel ja = seite(Wappenschild.JA, SCHILD);
        assertNull(seite(ja(ja), SCHILD));
        assertEquals(List.of("wappen.absage.zu-wenig-goldmark"), gesagt);
        assertEquals(0L, gebucht(ANNA));
        // Preis geaendert: neue Ja-Seite mit dem neuen Preis, nichts gebucht.
        gib(ANNA, 10L);
        werte.set(new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L, 4L));
        gesagt.clear();
        Menuetafel neu = seite(ja(ja), SCHILD);
        assertEquals(List.of("wappen.absage.neues-angebot"), gesagt);
        assertEquals(Wappenschild.AUFTRAGEN + "4", ja(neu));
        assertEquals(0L, gebucht(ANNA));
        assertEquals(List.of(), getragen);
        assertEquals(START, seite(Wappenschild.AUFTRAGEN + "x", SCHILD));
    }

    @Test
    @DisplayName("31kc-42 - ungewisse Zahlung: 'vielleicht gebucht', der Schild bleibt"
            + " unveraendert, das Angebot ist weg")
    void ungewiss() {
        de.freimarken.kern.Kasse leer = new SpeicherKasse(0L);
        Goldkasse wirft = new Goldkasse(new de.freimarken.kern.Kasse() {
            @Override public long guthaben(UUID s) { return leer.guthaben(s); }
            @Override public boolean eroeffne(UUID s) { return leer.eroeffne(s); }
            @Override public boolean abbuchen(UUID s, long b, Buchungsgrund g) {
                throw new IllegalStateException("Leitung weg"); }
            @Override public void gutschreiben(UUID s, long b, Buchungsgrund g) {
                leer.gutschreiben(s, b, g); }
            @Override public List<de.freimarken.kern.Buchung> verlauf(UUID s, int h) {
                return leer.verlauf(s, h); }
            @Override public long summeSeit(UUID s, Instant a, Buchungsgrund g) {
                return leer.summeSeit(s, a, g); }
        });
        Wappenbuch b = new Wappenbuch(ablage, wirft, werte::get, () -> JETZT);
        Wappenmenue menue = new Wappenmenue(b, werte::get, x -> x + " GM", SPRACHE::wort,
                new Wappenbanner<>(k -> k), klagen::add,
                new Wappensperre(() -> 0L, klagen::add));
        Wappenschild s = new Wappenschild(b, werte::get, x -> x + " GM", menue, klagen::add);
        traegt(ANNA, kreuz());
        wirft.gutschreiben(ANNA, 10L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        Menuetafel ja = s.seite(ANNA, "K", Wappenschild.JA, SCHILD, getragen::add,
                (satz, einsatz) -> gesagt.add(satz.pfad()), this::merkeUngewiss, () -> START);
        assertNull(s.seite(ANNA, "K", ja(ja), SCHILD, getragen::add,
                (satz, einsatz) -> gesagt.add(satz.pfad()), this::merkeUngewiss, () -> START));
        assertEquals(List.of("wappen.absage.zahlung-ungewiss"), gesagt);
        assertTrue(Sprachprobe.bild(SPRACHE.bau(WappenSatz.ZAHLUNG_UNGEWISS, 1L, Einsatz.keine())).contains("vielleicht gebucht"));
        assertEquals(List.of(), getragen, "der Schild bleibt unveraendert");
        // [A19] Die Zeile schreibt jetzt der Haken (Schmied: Sperre + Preis), nicht klage.
        assertEquals(List.of(), klagen);
        assertEquals(List.of("IllegalStateException 3"), ungewisse);
        assertTrue(b.schildAngebot(ANNA).isEmpty());
    }

    @Test
    @DisplayName("31kc-43 - dieselbe Muster-Rechnung: legeMuster ist die einzige Stelle mit"
            + " Pattern (Wappen*: setPatterns); Banner und Schild rufen sie; ein Schild mit Marke ist"
            + " kein Wappenbanner (Werkstattwache still)")
    void eineRechnung() {
        String banner = Quellen.text(Quellen.alle().stream().filter(d -> d.getFileName()
                .toString().equals("Wappenbanner.java")).findFirst().orElseThrow());
        String schildText = Quellen.text(Quellen.alle().stream().filter(d -> d.getFileName()
                .toString().equals("Wappenschild.java")).findFirst().orElseThrow());
        int pattern = 0;
        int setzen = 0;
        for (java.nio.file.Path datei : Quellen.alle()) {
            String t = Quellen.text(datei);
            pattern += Quellen.zaehle(t, "new org.bukkit.block.banner.Pattern(");
            setzen += Quellen.zaehle(t, "addPattern(");
            if (datei.getFileName().toString().startsWith("Wappen")) {
                setzen += Quellen.zaehle(t, "setPatterns(");
            }
        }
        assertEquals(1, pattern, "nur in legeMuster");
        assertEquals(1, setzen, "nur in legeMuster");
        assertEquals(1, Quellen.zaehle(banner, "legeMuster(meta, banner, wappen);"), banner);
        assertEquals(1, Quellen.zaehle(schildText, "Wappenbanner.legeMuster(meta, muster,"
                + " wappen);"), schildText);
        assertFalse(Wappenbanner.istWappenbanner("shield", ANNA.toString()));
        assertTrue(Wappenbanner.istWappenbanner("red_banner", ANNA.toString()));
        // Die Reihenfolge am Klick: erst der Schild, dann der Zug, dann die Meta.
        int frisch = schildText.indexOf("gemerkt.equals(jetzt.abdruck())");
        int zug = schildText.indexOf("buch.schild(wer, Long.parseLong(zahl), gleich)");
        int meta = schildText.indexOf("trage.accept(a.wappen().orElseThrow())");
        assertTrue(frisch > 0 && frisch < zug && zug < meta, frisch + " " + zug + " " + meta);
    }

    @Test
    @DisplayName("31kc-44 - wappen.schildwappen: gelesen, Vorgabe 1, Neuladezeile; der Satz"
            + " zur Kopiersperre nennt den Ruestungsschmied")
    void datei() {
        org.bukkit.configuration.file.YamlConfiguration c =
                new org.bukkit.configuration.file.YamlConfiguration();
        c.set("wappen.an", true);
        c.set("wappen.schildwappen", 9);
        Wappenliste.Ergebnis e = Wappenliste.ausKonfiguration(c);
        assertEquals(9L, e.werte().schildwappen());
        assertEquals(List.of("wappen.schildwappen: 1 -> 9"),
                Wappenliste.neuladezeilen(Wappenwerte.VORGABE, e.werte()));
        assertTrue(Sprachprobe.bild(SPRACHE.bau(WappenSatz.KOPIE_GESPERRT, 1L, Einsatz.keine())).contains("Ruestungsschmied"));
    }
}
