package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Absteckbuch;
import de.freimarken.kern.Art;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Grundstuecksbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.SpeicherWappen;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Steuersperre;
import de.freimarken.kern.Wappen;
import de.freimarken.kern.Wappenbuch;
import de.freimarken.kern.Wappenwerte;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Bahn E14 [09.12.2026]: Stadtwappen im Stadtmenue und Ratsherren nur nach Erfolg. */
@DisplayName("Stadtwappen und Ratsherren-Abgleich (Bahn E14)")
class StadtwappenBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T12:00:00Z");

    private SpeicherKasse kasse;
    private SpeicherLager lager;
    private Freistadtbuch buch;
    private FreistadtBefehle befehle;
    private Spielerprobe anna;
    private final AtomicInteger neuGestellt = new AtomicInteger();
    private Goldkasse gold;
    private SpeicherWappen ablage;
    private Wappenbuch wappenbuch;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Serverprobe.niemandMehrDa();
        kasse = new SpeicherKasse(1_000_000L);
        Stadtkasse stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
        lager = new SpeicherLager();
        SpeicherGrundstuecke grundstuecke = new SpeicherGrundstuecke();
        Wirtschaftsstand stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE);
        Speicherzug zug = new Speicherzug();
        buch = new Freistadtbuch(Feldgrenze.freistaedte(), lager, kasse, stadtkasse,
                Warpverzeichnis.ausWelten(List.of("kornmark", "freistaedte")), stand,
                new SpeicherKosmetik(), zug);
        buch.gibGrundstuecke(grundstuecke);
        de.freimarken.kern.Stadtausbau ausbau = new de.freimarken.kern.Stadtausbau(
                new de.freimarken.kern.SpeicherAusbau(), buch.plan(), stand);
        buch.gibAusbau(ausbau);
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return false;
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        Grundstuecksbuch gb = new Grundstuecksbuch(Feldgrenze.freistaedte(), lager,
                grundstuecke, kasse, stadtkasse, stand, zug);
        gb.gibAusbau(ausbau);
        befehle = new FreistadtBefehle(buch, kasse, Sprachprobe.spracheAusDemJar(), WELT,
                () -> stand.werte().freistaedte().hoechstzahl(),
                () -> stand.werte().rangWerbung(), gb, new Absteckbuch(),
                () -> java.time.ZoneId.of("Europe/Berlin"),
                Logger.getLogger("StadtwappenBahnETest"))
                .mitStadtfiguren(neuGestellt::incrementAndGet);
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                FreistadtBefehle.RECHT_AUFGEBEN, FreistadtBefehle.RECHT_KASSE)
                .inWelt(Serverprobe.welt(WELT));
        gold = new Goldkasse(new SpeicherKasse(0L));
        ablage = new SpeicherWappen();
        Wappenwerte werte = new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L);
        wappenbuch = new Wappenbuch(ablage, gold, () -> werte, () -> JETZT);
        // Derselbe Haken wie im Plugin (stadtwappenWeg): nimmZurueck mit leer.
        buch.gibWappenEnde(k -> ablage.nimmZurueck(k, Optional.empty()));
    }

    private void tippe(String befehl) throws CommandSyntaxException {
        new Befehlsprobe(List.of(befehle.freistadt())).tippe(befehl, anna);
    }

    private Parzelle gruende(String name) throws CommandSyntaxException {
        tippe("freistadt gruenden " + name + " bestaetigen");
        return lager.besitzIn(WELT, Art.FREISTADT).stream()
                .filter(s -> s.name().equals(name)).findFirst().orElseThrow(
                        () -> new AssertionError("nicht gegruendet: " + anna.chatBild()));
    }

    private UUID wer() {
        return anna.kennung();
    }

    private void entwirf(UUID spieler, String grund) {
        wappenbuch.verwerfen(spieler);
        assertEquals(Wappenbuch.Bescheid.ENTWURF, wappenbuch.grund(spieler, grund));
    }

    private long gebucht(UUID spieler) {
        return gold.verlauf(spieler, 50).stream()
                .filter(b -> b.grund() == Buchungsgrund.WAPPEN).count();
    }

    /** Traegt fuer die Stadt ein - ueber dieselbe Tat wie die Ja-Seite (Stufe reicht). */
    private Wappenbuch.Entscheid eintragen(Parzelle stadt) {
        Wappenbuch.Entscheid frage = Stadtmenue.wappenTat(wappenbuch, wer(), true, false, true,
                stadt.kasse(), -1L).orElseThrow();
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, frage.bescheid());
        return Stadtmenue.wappenTat(wappenbuch, wer(), true, false, true, stadt.kasse(),
                frage.preis()).orElseThrow();
    }

    @Test
    @DisplayName("31ua-16 - Ratsherren nur nach Erfolg: eine Absage stellt nichts neu, die"
            + " Gruendung einmal; Abgleich nimmt nur weggefallene oder geaenderte Figuren")
    void ratsherrenNurNachErfolg() throws CommandSyntaxException {
        gruende("eins");
        assertEquals(1, neuGestellt.get());
        tippe("freistadt gruenden eins bestaetigen");
        assertEquals(1, neuGestellt.get(), "eine Absage (Name vergeben) stellt nichts neu: "
                + anna.chatBild());
        Figurenliste.Figur a = new Figurenliste.Figur("ratsherr-a", "w", 1, 2, 3, 0F,
                "cleric", "plains", "A", Stadtmenue.MENUE, List.of());
        Figurenliste.Figur b = new Figurenliste.Figur("ratsherr-b", "w", 9, 2, 3, 0F,
                "cleric", "plains", "B", Stadtmenue.MENUE, List.of());
        Figurenliste.Figur bVerschoben = new Figurenliste.Figur("ratsherr-b", "w", 10, 2, 3,
                0F, "cleric", "plains", "B", Stadtmenue.MENUE, List.of());
        assertEquals(List.of(), Ortsfiguren.wegzunehmen(List.of(a, b), List.of(a, b)));
        assertEquals(List.of("ratsherr-b"), Ortsfiguren.wegzunehmen(List.of(a, b),
                List.of(a)));
        assertEquals(List.of("ratsherr-b"), Ortsfiguren.wegzunehmen(List.of(a, b),
                List.of(a, bVerschoben)));
        assertFalse(FreistadtBefehle.figurenNachGruendung(Freistadtbuch.Bescheid.NAME_VERGEBEN));
        assertFalse(FreistadtBefehle.figurenNachEnde(Freistadtbuch.Endebescheid.FREMDE_STADT));
    }

    @Test
    @DisplayName("31ua-17 - Stufe 1 und Fremder: grau mit Grund, die Tat verweigert, nichts"
            + " gebucht, keine Zeile")
    void stufeEinsUndFremder() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        gold.gutschreiben(wer(), 1_000L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        entwirf(wer(), "red");
        // Der Zustand, in dem der Riegel greift: Ausbau an, Stadtbanner ab Stufe 2.
        assertEquals(2, buch.ausbau().orElseThrow().werte().schmuckAb()
                .get(de.freimarken.kern.Kosmetikart.STADTBANNER));
        assertEquals(1, buch.ausbau().orElseThrow().stufe(eins));
        boolean stufe = Stadtmenue.stufeReicht(befehle, eins);
        assertFalse(stufe);
        assertEquals(Optional.of(StadtmenueSatz.WAPPEN_STUFE),
                Stadtmenue.wappenGrau(true, false, stufe, true));
        assertEquals(Optional.of(StadtmenueSatz.NUR_BESITZER),
                Stadtmenue.wappenGrau(false, false, true, true));
        assertEquals(Optional.of(StadtmenueSatz.WAPPEN_KEIN_ENTWURF),
                Stadtmenue.wappenGrau(true, false, true, false));
        assertEquals(Optional.empty(), Stadtmenue.wappenGrau(true, false, true, true));
        // Auch mit dem Preis des Angebots: Stufe 1 bucht nicht.
        long preis = wappenbuch.trageEinFuerStadt(wer(), eins.kasse(), -1L).preis();
        assertTrue(preis > 0L);
        assertEquals(Optional.empty(), Stadtmenue.wappenTat(wappenbuch, wer(), true, false, stufe,
                eins.kasse(), preis));
        assertEquals(Optional.empty(), Stadtmenue.wappenTat(wappenbuch, wer(), false, false, true,
                eins.kasse(), preis));
        assertEquals(0L, gebucht(wer()));
        assertEquals(1_000L, gold.guthaben(wer()));
        assertEquals(Optional.empty(), ablage.lies(eins.kasse()));
    }

    @Test
    @DisplayName("31ua-18 - Eintrag bucht WAPPEN beim Besitzer, Traeger = Kasse, Art stadt;"
            + " Preisabweichung und Spielerwappen-Bild buchen nicht")
    void eintragBuchtBeimBesitzer() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        gold.gutschreiben(wer(), 1_000L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        entwirf(wer(), "red");
        long preis = wappenbuch.trageEinFuerStadt(wer(), eins.kasse(), -1L).preis();
        Wappenbuch.Entscheid falsch = Stadtmenue.wappenTat(wappenbuch, wer(), true, false, true,
                eins.kasse(), preis + 1L).orElseThrow();
        assertEquals(Wappenbuch.Bescheid.NEUES_ANGEBOT, falsch.bescheid());
        assertEquals(0L, gebucht(wer()));
        Wappenbuch.Entscheid ent = eintragen(eins);
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, ent.bescheid());
        assertEquals(1L, gebucht(wer()));
        assertEquals(1_000L - preis, gold.guthaben(wer()));
        var zeile = ablage.lies(eins.kasse()).orElseThrow();
        assertEquals("stadt", zeile.art());
        assertEquals(eins.kasse(), zeile.traeger());
        assertEquals(Optional.empty(), ablage.lies(wer()), "kein Spielerwappen entstanden");
        // Dasselbe Bild wie ein Spielerwappen: Bert traegt "blue", Anna will es fuer die Stadt.
        UUID bert = Spielerprobe.kennungAus(2);
        gold.gutschreiben(bert, 1_000L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        entwirf(bert, "blue");
        Wappenbuch.Entscheid bertFrage = wappenbuch.bieteEintragen(bert);
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, wappenbuch.trageEin(bert).bescheid(),
                bertFrage.toString());
        entwirf(wer(), "blue");
        Wappenbuch.Entscheid belegt = Stadtmenue.wappenTat(wappenbuch, wer(), true, false, true,
                eins.kasse(), -1L).orElseThrow();
        assertEquals(Wappenbuch.Bescheid.BELEGT, belegt.bescheid());
        assertEquals(1L, gebucht(wer()));
        assertEquals("red", ablage.lies(eins.kasse()).orElseThrow().wappen().grund());
    }

    @Test
    @DisplayName("31ua-19 - Aufgeben, Raeumen und Verfall nehmen das Stadtwappen; das Bild"
            + " ist danach wieder eintragbar")
    void stadtendeNimmtWappen() throws CommandSyntaxException {
        gold.gutschreiben(wer(), 10_000L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        // Aufgeben.
        Parzelle eins = gruende("eins");
        entwirf(wer(), "red");
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, eintragen(eins).bescheid());
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT),
                buch.plan().feldMitte(eins.x()), Feldboden.BODEN + 1,
                buch.plan().feldMitte(eins.z())));
        tippe("freistadt aufgeben bestaetigen");
        assertEquals(List.of(), lager.besitzIn(WELT, Art.FREISTADT), anna.chatBild()
                .toString());
        assertEquals(Optional.empty(), ablage.lies(eins.kasse()), "Aufgeben");
        assertEquals(Optional.empty(), ablage.traegerVon(Wappen.nurGrund("red")
                .fingerabdruck()), "Bild frei");
        // Raeumen.
        Parzelle zwei = gruende("zwei");
        entwirf(wer(), "red");
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, eintragen(zwei).bescheid(),
                "das Bild ist wieder eintragbar");
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, buch.raeume(WELT, "zwei").bescheid());
        assertEquals(Optional.empty(), ablage.lies(zwei.kasse()), "Raeumen");
        // Verfall.
        Parzelle drei = gruende("drei");
        entwirf(wer(), "red");
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, eintragen(drei).bescheid());
        assertTrue(buch.lasseVerfallen(drei).geschrieben());
        assertEquals(Optional.empty(), ablage.lies(drei.kasse()), "Verfall");
    }

    @Test
    @DisplayName("31ua-20 - Anschluss: das Plugin haengt den Wappen-Haken an das Freistadtbuch,"
            + " merkt die Ablage und gibt dem Stadtmenue das Wappenbuch")
    void anschluss() {
        String p = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        assertEquals(1, Quellen.zaehle(p, "freistadtbuch.gibWappenEnde(this::stadtwappenWeg);"));
        assertEquals(1, Quellen.zaehle(p, "stadtwappenAblage = ablage;"));
        assertEquals(1, Quellen.zaehle(p, "stadtmenue.gibWappen(wappenbuch,"));
        assertEquals(1, Quellen.zaehle(p, "ablage.nimmZurueck(kasse, java.util.Optional.empty());"));
    }
}
