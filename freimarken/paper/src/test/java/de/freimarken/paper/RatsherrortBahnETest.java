package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import de.freimarken.kern.Ratsherrablage;
import de.freimarken.kern.Ratsherrorte;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.SpeicherRatsherr;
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
import de.freimarken.kern.Zug;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Bahn E15 [09.12.2026]: der Ratsherr je Stadt und die Nachtraege zum Stadtwappen. */
@DisplayName("Ratsherr je Stadt und Stadtwappen-Nachtraege (Bahn E15)")
class RatsherrortBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final String WELTNAME = "freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T12:00:00Z");
    private static final Ratsherrliste.Werte W = Ratsherrliste.Werte.VORGABE;

    private SpeicherLager lager;
    private Freistadtbuch buch;
    private FreistadtBefehle befehle;
    private Spielerprobe anna;
    private Spielerprobe bert;
    private SpeicherRatsherr ablage;
    private Ratsherrorte orte;
    private Goldkasse gold;
    private SpeicherWappen wappenablage;
    private Wappenbuch wappenbuch;
    /** 0 normal; 1 festgeschrieben, dann UNGEWISS; 2 UNGEWISS ohne Tat. */
    private final AtomicInteger zugArt = new AtomicInteger();

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Serverprobe.niemandMehrDa();
        SpeicherKasse kasse = new SpeicherKasse(1_000_000L);
        Stadtkasse stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
        lager = new SpeicherLager();
        SpeicherGrundstuecke grundstuecke = new SpeicherGrundstuecke();
        Wirtschaftsstand stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE);
        Speicherzug speicherzug = new Speicherzug();
        Zug zug = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                int art = zugArt.getAndSet(0);
                if (art == 2) {
                    throw new Zug.Ungewiss(new IllegalStateException("probe"));
                }
                T ergebnis = speicherzug.fuehreAus(tat);
                if (art == 1) {
                    throw new Zug.Ungewiss(new IllegalStateException("probe"));
                }
                return ergebnis;
            }
        };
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
                Logger.getLogger("RatsherrortBahnETest"));
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                FreistadtBefehle.RECHT_AUFGEBEN, FreistadtBefehle.RECHT_KASSE)
                .inWelt(Serverprobe.welt(WELT));
        bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(2),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN)
                .inWelt(Serverprobe.welt(WELT));
        ablage = new SpeicherRatsherr();
        orte = new Ratsherrorte(ablage);
        orte.lade();
        gold = new Goldkasse(new SpeicherKasse(0L));
        wappenablage = new SpeicherWappen();
        Wappenwerte werte = new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L);
        wappenbuch = new Wappenbuch(wappenablage, gold, () -> werte, () -> JETZT);
        buch.gibWappenEnde(k -> wappenablage.nimmZurueck(k, Optional.empty()));
    }

    private Parzelle gruende(String name) throws CommandSyntaxException {
        return gruende(name, anna);
    }

    private Parzelle gruende(String name, Spielerprobe wer) throws CommandSyntaxException {
        new Befehlsprobe(List.of(befehle.freistadt())).tippe(
                "freistadt gruenden " + name + " bestaetigen", wer);
        return lager.besitzIn(WELT, Art.FREISTADT).stream()
                .filter(s -> s.name().equals(name)).findFirst().orElseThrow(
                        () -> new AssertionError("nicht gegruendet: " + wer.chatBild()));
    }

    private UUID wer() {
        return anna.kennung();
    }

    private int mitte(int feld) {
        return buch.plan().feldMitte(feld);
    }

    private List<Figurenliste.Figur> ratsherren() {
        return Stadtmenue.alle(buch.staedte(WELT), buch.plan(), WELTNAME, W, orte);
    }

    private Optional<Figurenliste.Figur> von(Parzelle s) {
        return ratsherren().stream().filter(f -> f.id().equals(Stadtmenue.kennung(s)))
                .findFirst();
    }

    @Test
    @DisplayName("31ua-21 - hierher im eigenen Feld: Figur dort, Menue findet dieselbe Stadt,"
            + " nur diese Stadt neu gestellt")
    void hierherImEigenenFeld() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Parzelle zwei = gruende("zwei", bert);
        List<Figurenliste.Figur> vorher = ratsherren();
        int x = mitte(eins.x()) - 3;
        int z = mitte(eins.z()) + 2;
        assertEquals(Optional.empty(), Stadtmenue.versetze(orte, befehle, eins, wer(), WELT, x,
                Feldboden.BODEN + 1, z, true));
        assertEquals(new Ratsherrablage.Ratsherrort(true, x, Feldboden.BODEN + 1, z, false),
                ablage.lies(eins.id()), "in der Ablage");
        Figurenliste.Figur f = von(eins).orElseThrow();
        assertEquals(List.of(x, Feldboden.BODEN + 1, z), List.of(f.x(), f.y(), f.z()));
        assertEquals(eins.id(), buch.stadtAn(WELT, f.x(), f.z()).orElseThrow().id(),
                "das Menue findet dieselbe Stadt");
        assertEquals(f, Stadtmenue.figurZu(Stadtmenue.kennung(eins), buch.staedte(WELT),
                buch.plan(), WELTNAME, W, orte));
        assertEquals(List.of(Stadtmenue.kennung(eins)),
                Ortsfiguren.wegzunehmen(vorher, ratsherren()), "nur diese Stadt neu");
        assertEquals(vorher.stream().filter(g -> g.id().equals(Stadtmenue.kennung(zwei)))
                .toList(), List.of(von(zwei).orElseThrow()));
    }

    @Test
    @DisplayName("31ua-22 - fremdes Feld, andere Welt, Landepunkt, belegt, Fremder: Absage mit"
            + " Grund, nichts geschrieben")
    void hierherAbsagen() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Parzelle zwei = gruende("zwei", bert);
        int y = Feldboden.BODEN + 1;
        assertEquals(Optional.of(StadtmenueSatz.RATSHERR_FREMD), Stadtmenue.versetze(orte,
                befehle, eins, wer(), WELT, mitte(zwei.x()) + 2, y, mitte(zwei.z()), true));
        assertEquals(Optional.of(StadtmenueSatz.RATSHERR_FREMD), Stadtmenue.versetze(orte,
                befehle, eins, wer(), "minecraft:overworld", mitte(eins.x()) + 2, y,
                mitte(eins.z()), true));
        assertEquals(Optional.of(StadtmenueSatz.RATSHERR_LANDEPUNKT), Stadtmenue.versetze(
                orte, befehle, eins, wer(), WELT, mitte(eins.x()), y, mitte(eins.z()), true));
        assertEquals(Optional.of(StadtmenueSatz.RATSHERR_BELEGT), Stadtmenue.versetze(orte,
                befehle, eins, wer(), WELT, mitte(eins.x()) + 2, y, mitte(eins.z()), false));
        assertEquals(Optional.of(StadtmenueSatz.NUR_BESITZER), Stadtmenue.versetze(orte,
                befehle, eins, Spielerprobe.kennungAus(3), WELT, mitte(eins.x()) + 2, y,
                mitte(eins.z()), true));
        assertEquals(Optional.of(StadtmenueSatz.NUR_BESITZER), Stadtmenue.schalte(orte, eins,
                Spielerprobe.kennungAus(3), true));
        assertEquals(Ratsherrablage.Ratsherrort.VORGABE, ablage.lies(eins.id()));
        assertEquals(Ratsherrablage.Ratsherrort.VORGABE, orte.von(eins.id()));
        assertEquals(Stadtmenue.figur(eins, buch.plan(), WELTNAME, W,
                Ratsherrablage.Ratsherrort.VORGABE), von(eins));
    }

    @Test
    @DisplayName("31ua-23 - abschalten: keine Figur, /freistadt oeffnet weiter (Kennung bleibt"
            + " aufloesbar); zeigen stellt ihn wieder")
    void abschalten() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Parzelle zwei = gruende("zwei", bert);
        assertEquals(Optional.empty(), Stadtmenue.schalte(orte, eins, wer(), true));
        assertTrue(ablage.lies(eins.id()).aus());
        assertEquals(Optional.empty(), von(eins), "keine Figur");
        assertTrue(von(zwei).isPresent(), "die andere Stadt behaelt ihre");
        Figurenliste.Figur menue = Stadtmenue.menuefigur(eins, buch.plan(), WELTNAME, W, orte);
        assertNotNull(menue);
        assertEquals(menue, Stadtmenue.figurZu(Stadtmenue.kennung(eins), buch.staedte(WELT),
                buch.plan(), WELTNAME, W, orte), "die Kennung bleibt fuer die Seitenwechsel"
                + " aufloesbar");
        assertEquals(eins.id(), buch.stadtAn(WELT, menue.x(), menue.z()).orElseThrow().id(),
                "/freistadt oeffnet das Menue dieser Stadt");
        assertEquals(Optional.empty(), Stadtmenue.schalte(orte, eins, wer(), false));
        assertEquals(Stadtmenue.figur(eins, buch.plan(), WELTNAME, W,
                Ratsherrablage.Ratsherrort.VORGABE), von(eins));
    }

    @Test
    @DisplayName("31ua-24 - Verfall behaelt den versetzten Ratsherrn")
    void verfallBehaeltRatsherrn() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        int x = mitte(eins.x()) + 4;
        int z = mitte(eins.z()) - 1;
        assertEquals(Optional.empty(), Stadtmenue.versetze(orte, befehle, eins, wer(), WELT, x,
                Feldboden.BODEN + 1, z, true));
        assertTrue(buch.lasseVerfallen(eins).geschrieben());
        Figurenliste.Figur f = von(eins).orElseThrow(() -> new AssertionError("verfallen"));
        assertEquals(List.of(x, z), List.of(f.x(), f.z()));
    }

    @Test
    @DisplayName("31ua-25 - belegter Ort: keine Figur, EINE Klage je Stadt; andere Figuren"
            + " fragt es nicht")
    void belegterOrt() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Figurenliste.Figur f = von(eins).orElseThrow();
        List<String> klagen = new ArrayList<>();
        HashSet<String> geklagt = new HashSet<>();
        assertFalse(Ortsfiguren.darfStellen(f, () -> false, geklagt, klagen::add));
        assertFalse(Ortsfiguren.darfStellen(f, () -> false, geklagt, klagen::add));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).contains("belegt - nicht gestellt"), klagen.get(0));
        assertTrue(Ortsfiguren.darfStellen(f, () -> true, geklagt, klagen::add));
        Figurenliste.Figur schmied = new Figurenliste.Figur("schmied-1", "w", 1, 2, 3, 0F,
                "weaponsmith", "plains", "S", "schmied", List.of());
        assertTrue(Ortsfiguren.darfStellen(schmied, () -> {
            throw new AssertionError("gefragt");
        }, geklagt, klagen::add));
        String quelle = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("Ortsfiguren.java"))
                .findFirst().orElseThrow());
        assertEquals(1, Quellen.zaehle(quelle,
                "if (!darfStellen(f, () -> Stadtmenue.frei(welt, f.x(), f.y(), f.z()), geklagt,"));
    }

    @Test
    @DisplayName("31ua-26 - Speicher statt Datenbank je Chunk: die Ablage wird einmal gelesen")
    void speicherStattFrage() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        assertEquals(1, ablage.gelesen());
        for (int i = 0; i < 50; i++) {
            ratsherren();
            Stadtmenue.figurZu(Stadtmenue.kennung(eins), buch.staedte(WELT), buch.plan(),
                    WELTNAME, W, orte);
        }
        Stadtmenue.schalte(orte, eins, wer(), true);
        assertEquals(1, ablage.gelesen(), "nie je Chunk oder Klick gefragt");
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        assertEquals(1, Quellen.zaehle(plugin, "orte.lade();"));
        assertEquals(1, Quellen.zaehle(plugin, "stadtmenue.gibRatsherr(orte, this::stadtfigurenNeu);"));
        assertEquals(1, Quellen.zaehle(plugin, "ratsherrwerte, orte);"));
        assertEquals(1, Quellen.zaehle(plugin, "Stadtmenue.menuefigur("));
        String menue = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("Stadtmenue.java"))
                .findFirst().orElseThrow());
        assertEquals(2, Quellen.zaehle(menue, "neuStellen.run();"));
        assertEquals(1, Quellen.zaehle(menue, "Optional<Satz> absage = versetze(orte, b, s,"));
        assertEquals(1, Quellen.zaehle(menue, "Optional<Satz> absage = schalte(orte, s,"));
    }

    private void eintragen(Parzelle stadt, String grund) {
        wappenbuch.verwerfen(wer());
        assertEquals(Wappenbuch.Bescheid.ENTWURF, wappenbuch.grund(wer(), grund));
        Wappenbuch.Entscheid frage = Stadtmenue.wappenTat(wappenbuch, wer(), true, false,
                true, stadt.kasse(), -1L).orElseThrow();
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, Stadtmenue.wappenTat(wappenbuch, wer(),
                true, false, true, stadt.kasse(), frage.preis()).orElseThrow().bescheid());
    }

    @Test
    @DisplayName("31ua-27 - Stadtwappen fragt VERFALLEN wie der Stadtschmuck: grau mit dem"
            + " Kosmetik-Satz, die Tat verweigert, nichts gebucht")
    void wappenVerfallen() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        gold.gutschreiben(wer(), 1_000L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        assertTrue(buch.lasseVerfallen(eins).geschrieben());
        Parzelle verfallen = lager.besitzIn(WELT, Art.FREISTADT).get(0);
        assertTrue(Stadtmenue.verfallen(verfallen));
        assertFalse(Stadtmenue.verfallen(eins));
        assertEquals(Optional.of(KosmetikSatz.STADT_VERFALLEN),
                Stadtmenue.wappenGrau(true, true, true, true));
        assertEquals(Optional.of(StadtmenueSatz.NUR_BESITZER),
                Stadtmenue.wappenGrau(false, true, true, true));
        wappenbuch.verwerfen(wer());
        assertEquals(Wappenbuch.Bescheid.ENTWURF, wappenbuch.grund(wer(), "red"));
        long preis = wappenbuch.trageEinFuerStadt(wer(), eins.kasse(), -1L).preis();
        assertEquals(Optional.empty(), Stadtmenue.wappenTat(wappenbuch, wer(), true,
                Stadtmenue.verfallen(verfallen), true, eins.kasse(), preis));
        assertEquals(1_000L, gold.guthaben(wer()));
        assertEquals(Optional.empty(), wappenablage.lies(eins.kasse()));
    }

    @Test
    @DisplayName("31ua-28 - Stadtende UNGEWISS: ist die Stadt frisch gelesen weg, endet das"
            + " Wappen trotzdem; steht sie noch, bleibt es")
    void ungewissesEnde() throws CommandSyntaxException {
        gold.gutschreiben(wer(), 10_000L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        Parzelle eins = gruende("eins");
        eintragen(eins, "red");
        zugArt.set(2);
        assertEquals(Freistadtbuch.Endebescheid.UNGEWISS, buch.raeume(WELT, "eins").bescheid());
        assertEquals(1, lager.besitzIn(WELT, Art.FREISTADT).size(), "die Stadt steht noch");
        assertTrue(wappenablage.lies(eins.kasse()).isPresent(), "ihr Wappen bleibt");
        zugArt.set(1);
        assertEquals(Freistadtbuch.Endebescheid.UNGEWISS, buch.raeume(WELT, "eins").bescheid());
        assertEquals(List.of(), lager.besitzIn(WELT, Art.FREISTADT));
        assertEquals(Optional.empty(), wappenablage.lies(eins.kasse()), "Wappen weg");
        assertEquals(Optional.empty(), wappenablage.traegerVon(Wappen.nurGrund("red")
                .fingerabdruck()), "Bild frei");
    }

    @Test
    @DisplayName("31ua-37 - Ratsherr abgeschaltet: hierher sagt 'erst zeigen', die Tat prueft es"
            + " erneut und schreibt nichts; nach dem Zeigen geht es")
    void hierherErstZeigen() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        int x = mitte(eins.x()) - 3;
        int y = Feldboden.BODEN + 1;
        int z = mitte(eins.z()) + 2;
        assertEquals(Optional.empty(), Stadtmenue.schalte(orte, eins, wer(), true));
        Ratsherrablage.Ratsherrort aus = ablage.lies(eins.id());
        assertTrue(aus.aus());

        assertEquals(Optional.of(StadtmenueSatz.RATSHERR_ERST_ZEIGEN), Stadtmenue.versetze(orte,
                befehle, eins, wer(), WELT, x, y, z, true), "die Tat fragt den Speicher");
        assertEquals(aus, ablage.lies(eins.id()), "nichts geschrieben");
        assertEquals(aus, orte.von(eins.id()));
        assertEquals(Optional.of(StadtmenueSatz.RATSHERR_ERST_ZEIGEN), Stadtmenue.hierherAbsage(
                befehle, eins, wer(), true, WELT, x, z, true), "der Knopf ist grau");
        assertEquals(Optional.of(StadtmenueSatz.NUR_BESITZER), Stadtmenue.versetze(orte,
                befehle, eins, Spielerprobe.kennungAus(3), WELT, x, y, z, true),
                "Besitz zuerst");

        assertEquals(Optional.empty(), Stadtmenue.schalte(orte, eins, wer(), false));
        assertEquals(Optional.empty(), Stadtmenue.versetze(orte, befehle, eins, wer(), WELT, x,
                y, z, true), "nach dem Zeigen geht es");
    }
}
