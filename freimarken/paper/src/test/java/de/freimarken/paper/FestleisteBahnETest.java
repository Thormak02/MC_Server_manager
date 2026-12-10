package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Absteckbuch;
import de.freimarken.kern.Art;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Festbuch;
import de.freimarken.kern.Festwerte;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Grundstuecksbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Reisekasse;
import de.freimarken.kern.Reisekostenwerte;
import de.freimarken.kern.SpeicherFeste;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Freifahrt und Leiste zum Stadtfest [09.12.2026, E21, D3]. */
@DisplayName("Stadtfest - Freifahrt und Festleiste (Bahn E21)")
class FestleisteBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    /** Paket klein der Vorgabe: 5 Minuten - das Ende liegt nach 300 Sekunden. */
    private static final Instant NACH_DEM_ENDE = JETZT.plusSeconds(301L);

    private World welt;
    private SpeicherLager lager;
    private Freistadtbuch buch;
    private FreistadtBefehle befehle;
    private Stadtkasse stadtkasse;
    private SpeicherKasse kasse;
    private SpeicherFeste ablage;
    private Festbuch feste;
    private Spielerprobe anna;
    private Spielerprobe bert;
    private final Instant[] uhr = {JETZT};

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Serverprobe.niemandMehrDa();
        // Ein Griff, der nur die Hoehe kennt: Die Reise scheitert an der Welthoehe, der
        // naechsten Wache NACH dem Geld (wie ReisekostenTest).
        welt = Serverprobe.welt(WELT, new Weltgriff() {
            @Override
            public int unten() {
                return -64;
            }

            @Override
            public int oben(int x, int z) {
                throw new UnsupportedOperationException("Diese Probe liest keinen Boden");
            }

            @Override
            public org.bukkit.Material bei(int x, int y, int z) {
                throw new UnsupportedOperationException("Diese Probe liest keinen Boden");
            }

            @Override
            public void setze(int x, int y, int z, org.bukkit.Material block) {
                throw new UnsupportedOperationException("Diese Probe baut nicht");
            }
        });
        kasse = new SpeicherKasse(1_000_000L);
        stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
        lager = new SpeicherLager();
        SpeicherGrundstuecke grundstuecke = new SpeicherGrundstuecke();
        Wirtschaftsstand stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE);
        Speicherzug zug = new Speicherzug();
        buch = new Freistadtbuch(Feldgrenze.freistaedte(), lager, kasse, stadtkasse,
                Warpverzeichnis.ausWelten(List.of("kornmark", "freistaedte")), stand,
                new SpeicherKosmetik(), zug);
        buch.gibGrundstuecke(grundstuecke);
        Grundstuecksbuch gb = new Grundstuecksbuch(Feldgrenze.freistaedte(), lager,
                grundstuecke, kasse, stadtkasse, stand, zug);
        befehle = new FreistadtBefehle(buch, kasse, Sprachprobe.spracheAusDemJar(), WELT,
                () -> stand.werte().freistaedte().hoechstzahl(),
                () -> stand.werte().rangWerbung(), gb, new Absteckbuch(),
                () -> java.time.ZoneId.of("Europe/Berlin"),
                Logger.getLogger("FestleisteBahnETest"));
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                FreistadtBefehle.RECHT_AUFGEBEN, Aufwaermzeit.RECHT_SOFORT).inWelt(welt);
        bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(2),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                Aufwaermzeit.RECHT_SOFORT).inWelt(welt);
        ablage = new SpeicherFeste();
        feste = new Festbuch(ablage, () -> Festwerte.VORGABE, stadtkasse, new Speicherzug());
    }

    private Parzelle gruende(String name, Spielerprobe wer) throws CommandSyntaxException {
        new Befehlsprobe(List.of(befehle.freistadt())).tippe(
                "freistadt gruenden " + name + " bestaetigen", wer);
        return lager.besitzIn(WELT, Art.FREISTADT).stream()
                .filter(s -> s.name().equals(name)).findFirst().orElseThrow(
                        () -> new AssertionError("nicht gegruendet: " + wer.chatBild()));
    }

    /** Ein Fest (Paket klein) dieser Stadt ab {@code beginn}, gebucht um JETZT. */
    private void buche(Parzelle stadt, Instant beginn) {
        stadtkasse.einzahlen(stadt, 100_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        assertEquals(Festbuch.Bescheid.GEBUCHT, feste.buche(stadt, stadt.eigentuemer(), "klein",
                WELT, mitte(stadt.x()), 64, mitte(stadt.z()), beginn, 25_000L, JETZT)
                .bescheid());
    }

    private int mitte(int feld) {
        return buch.plan().feldMitte(feld);
    }

    /** Der Ort, an den /warp freistadt fuehrt - y 100000: dahinter steht die Welthoehe. */
    private Location ziel(Parzelle stadt) {
        return new Location(welt, mitte(stadt.x()) + 0.5, 100_000, mitte(stadt.z()) + 0.5);
    }

    private Location inDerStadt(Parzelle stadt) {
        return new Location(welt, mitte(stadt.x()) + 0.5, 64, mitte(stadt.z()) + 0.5);
    }

    private Optional<Parzelle> stadtAm(Location ort) {
        return buch.stadtAn(WELT, ort.getBlockX(), ort.getBlockZ());
    }

    private Reise reise(Reisekostenwerte werte) {
        Reise reise = new Reise(Logger.getLogger("FestleisteBahnETest"), new Rueckweg(),
                new Aufwaermzeit(null, Sprachprobe.spracheAusDemJar()),
                Sprachprobe.spracheAusDemJar(), (wer, w) -> Optional.empty(),
                new Reisekasse(kasse, new Speicherzug()), () -> werte, "altfurt");
        reise.gibFreifahrt(Festfreifahrt.frage(this::stadtAm, feste, () -> uhr[0]));
        return reise;
    }

    /** Eigene Zahlen, nicht die Vorgabe. */
    private static final Reisekostenwerte WERTE = new Reisekostenwerte(210L, 220L, 230L, 240L,
            250L, Map.of("nether", 500L), 160L);

    private long preis(Reise reise, Player p, Reisekostenwerte.Weg weg, Location ziel) {
        return reise.anteile(List.of(new Reise.Zahler(p, weg)), "eins", ziel).stream()
                .mapToLong(Reise.Anteil::betrag).sum();
    }

    @Test
    @DisplayName("31ua-68 - Freifahrt: /warp freistadt in die Stadt mit laufendem Fest kostet 0;"
            + " vorher, nachher und in eine andere Stadt kostet er")
    void freifahrtNurWaehrendUndNurDorthin() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Parzelle zwei = gruende("zwei", bert);
        buche(eins, JETZT.plusSeconds(60L));
        Reise reise = reise(WERTE);
        Player p = bert.spieler();
        Reisekostenwerte.Weg w = Reisekostenwerte.Weg.WARP_FREISTADT;

        assertEquals(160L, preis(reise, p, w, ziel(eins)), "vorher (geplant): zahlt");
        uhr[0] = JETZT.plusSeconds(60L);
        feste.takt(uhr[0]);
        assertEquals(0L, preis(reise, p, w, ziel(eins)), "waehrend: frei");
        assertEquals(160L, preis(reise, p, w, ziel(zwei)), "andere Stadt: zahlt");
        uhr[0] = JETZT.plusSeconds(361L);
        assertEquals(160L, preis(reise, p, w, ziel(eins)), "nachher (auch vor dem Takt): zahlt");
        feste.takt(uhr[0]);
        assertEquals(160L, preis(reise, p, w, ziel(eins)), "nachher: zahlt");
    }

    @Test
    @DisplayName("31ua-69 - Freifahrt nur fuer WARP_FREISTADT: /tpa, /zurueck, Heimatpunkt in"
            + " die Feststadt zahlen; Zwei-Argument-anteile unveraendert; ohne Haken nie frei")
    void freifahrtNurWarpFreistadt() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        buche(eins, JETZT);
        feste.takt(JETZT);
        Reise reise = reise(WERTE);
        Player p = bert.spieler();
        for (Reisekostenwerte.Weg weg : Reisekostenwerte.Weg.values()) {
            if (weg == Reisekostenwerte.Weg.WARP_FREISTADT) {
                continue;
            }
            long erwartet = WERTE.preis(weg, "eins", "altfurt");
            assertEquals(erwartet, preis(reise, p, weg, ziel(eins)), weg.name());
        }
        assertTrue(WERTE.preis(Reisekostenwerte.Weg.TPA, "eins", "altfurt") > 0L);
        assertEquals(160L, reise.anteile(List.of(new Reise.Zahler(p,
                Reisekostenwerte.Weg.WARP_FREISTADT)), "eins").get(0).betrag(),
                "Zwei-Argument-Form kennt keinen Ort und keine Freifahrt");
        Reise ohneHaken = new Reise(Logger.getLogger("FestleisteBahnETest"), new Rueckweg(),
                new Aufwaermzeit(null, Sprachprobe.spracheAusDemJar()),
                Sprachprobe.spracheAusDemJar(), (wer, w) -> Optional.empty(),
                new Reisekasse(kasse, new Speicherzug()), () -> WERTE, "altfurt");
        assertEquals(160L, preis(ohneHaken, p, Reisekostenwerte.Weg.WARP_FREISTADT,
                ziel(eins)), "Vorgabe: nie frei");
    }

    @Test
    @DisplayName("31ua-70 - Freifahrt an der Reise: fuehre reicht das Ziel durch - ohne Geld"
            + " ans Fest (Welthoehe, kein Preis), ohne Fest die Absage mit Preis")
    void freifahrtAnDerReise() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Reise reise = reise(WERTE);
        kasse.abbuchen(bert.kennung(), kasse.guthaben(bert.kennung()),
                Buchungsgrund.BETREIBER_ABZUG);
        Player p = bert.spieler();
        List<Reise.Zahler> zahler = List.of(new Reise.Zahler(p,
                Reisekostenwerte.Weg.WARP_FREISTADT));

        reise.fuehre(p, ziel(eins), "eins", null, zahler);
        assertEquals(1, bert.chatBild().size(), bert.chatBild().toString());
        assertTrue(bert.chatBild().get(0).contains("kostet dich 160"), bert.chatBild().get(0));

        buche(eins, JETZT);
        feste.takt(JETZT);
        bert.vergessen();
        reise.fuehre(p, ziel(eins), "eins", null, zahler);
        assertEquals(1, bert.chatBild().size(), bert.chatBild().toString());
        assertTrue(bert.chatBild().get(0).contains("Welthoehe"), bert.chatBild().get(0));
        assertEquals(0L, kasse.guthaben(bert.kennung()));
    }

    // --- Die Leiste ------------------------------------------------------------------------

    /** Ein Spieler, dessen Leisten mitgeschrieben werden. */
    private static final class Zuschauer {
        final List<BossBar> gezeigt = new ArrayList<>();
        final List<BossBar> verborgen = new ArrayList<>();

        Spielerprobe an(Spielerprobe probe) {
            return probe.mitAntworten(Map.of(
                    "showBossBar", w -> {
                        gezeigt.add((BossBar) w[0]);
                        return null;
                    },
                    "hideBossBar", w -> {
                        verborgen.add((BossBar) w[0]);
                        return null;
                    }));
        }

        int sichtbar() {
            return gezeigt.size() - verborgen.size();
        }
    }

    private static String text(BossBar leiste) {
        return PlainTextComponentSerializer.plainText().serialize(leiste.name());
    }

    private Function<Player, Optional<Parzelle>> amOrt() {
        return p -> stadtAm(p.getLocation());
    }

    private void takt(Festleiste leiste, List<Player> online, Instant jetzt) {
        feste.takt(jetzt);
        leiste.takt(online, amOrt(), feste.laufende(jetzt), jetzt);
    }

    @Test
    @DisplayName("31ua-71 - Leiste: an fuer den Spieler IN der Feststadt (Text mit Restminuten,"
            + " erneuert statt doppelt), nicht in einer anderen Stadt")
    void leisteAn() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Parzelle zwei = gruende("zwei", bert);
        buche(eins, JETZT);
        Zuschauer a = new Zuschauer();
        Zuschauer b = new Zuschauer();
        a.an(anna).anOrt(inDerStadt(eins));
        b.an(bert).anOrt(inDerStadt(zwei));
        Festleiste leiste = new Festleiste(Sprachprobe.spracheAusDemJar());
        List<Player> online = List.of(anna.spieler(), bert.spieler());

        takt(leiste, online, JETZT);
        assertEquals(1, a.gezeigt.size());
        assertEquals("Stadtfest in eins - noch 5 Min.", text(a.gezeigt.get(0)));
        assertEquals(0, b.gezeigt.size(), "andere Stadt: keine Leiste");
        takt(leiste, online, JETZT.plusSeconds(65L));
        assertEquals(1, a.gezeigt.size(), "erneuert, nicht zweimal gezeigt");
        assertEquals("Stadtfest in eins - noch 4 Min.", text(a.gezeigt.get(0)));
        assertEquals(1, leiste.anzahl());
    }

    @Test
    @DisplayName("31ua-72 - Leiste weg nach dem Ende: im Takt, der das Fest beendet")
    void leisteWegNachEnde() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        buche(eins, JETZT);
        Zuschauer a = new Zuschauer();
        a.an(anna).anOrt(inDerStadt(eins));
        Festleiste leiste = new Festleiste(Sprachprobe.spracheAusDemJar());
        List<Player> online = List.of(anna.spieler());
        takt(leiste, online, JETZT);
        assertEquals(1, a.sichtbar());

        takt(leiste, online, NACH_DEM_ENDE);
        assertEquals(0, a.sichtbar(), "Ende: Leiste weg");
        assertEquals(a.gezeigt.get(0), a.verborgen.get(0));
        assertEquals(0, leiste.anzahl());
    }

    @Test
    @DisplayName("31ua-73 - Leiste weg beim Verlassen der Stadt und beim Abmelden; wieder da"
            + " beim Zurueckkommen und nach neuem Anmelden")
    void leisteWegVerlassenAbmelden() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Parzelle zwei = gruende("zwei", bert);
        buche(eins, JETZT);
        Zuschauer a = new Zuschauer();
        a.an(anna).anOrt(inDerStadt(eins));
        Festleiste leiste = new Festleiste(Sprachprobe.spracheAusDemJar());
        takt(leiste, List.of(anna.spieler()), JETZT);
        assertEquals(1, a.sichtbar());

        anna.anOrt(inDerStadt(zwei));
        takt(leiste, List.of(anna.spieler()), JETZT.plusSeconds(5L));
        assertEquals(0, a.sichtbar(), "verlassen: weg");
        anna.anOrt(inDerStadt(eins));
        takt(leiste, List.of(anna.spieler()), JETZT.plusSeconds(10L));
        assertEquals(1, a.sichtbar(), "zurueck: wieder da");

        takt(leiste, List.of(), JETZT.plusSeconds(15L));
        assertEquals(0, a.sichtbar(), "abgemeldet: weg");
        assertEquals(0, leiste.anzahl());

        // Neu angemeldet: ein NEUES Spielerobjekt mit derselben Kennung bekommt die Leiste.
        Zuschauer neu = new Zuschauer();
        Spielerprobe wieder = neu.an(new Spielerprobe("Anna", anna.kennung()).inWelt(welt))
                .anOrt(inDerStadt(eins));
        takt(leiste, List.of(anna.spieler()), JETZT.plusSeconds(20L));
        takt(leiste, List.of(wieder.spieler()), JETZT.plusSeconds(25L));
        assertEquals(1, neu.sichtbar(), "neues Spielerobjekt: gezeigt");
        assertEquals(0, a.sichtbar(), "die alte Leiste ist vom alten Objekt genommen");
    }

    @Test
    @DisplayName("31ua-74 - Leiste weg beim Stadtende; ein abgesagtes Fest zeigt nie eine")
    void leisteStadtendeUndAbsage() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Parzelle zwei = gruende("zwei", bert);
        buche(eins, JETZT);
        // zwei: geplant in zwei Stunden, rechtzeitig abgesagt.
        stadtkasse.einzahlen(zwei, 100_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        Instant spaeter = JETZT.plusSeconds(7_200L);
        Festbuch.Antwort gebucht = feste.buche(zwei, bert.kennung(), "klein", WELT,
                mitte(zwei.x()), 64, mitte(zwei.z()), spaeter, 25_000L, JETZT);
        assertEquals(Festbuch.Bescheid.GEBUCHT, gebucht.bescheid());
        assertEquals(Festbuch.Bescheid.ABGESAGT, feste.sageAb(zwei, bert.kennung(),
                gebucht.fest().orElseThrow().id(), JETZT).bescheid());
        Zuschauer a = new Zuschauer();
        Zuschauer b = new Zuschauer();
        a.an(anna).anOrt(inDerStadt(eins));
        b.an(bert).anOrt(inDerStadt(zwei));
        Festleiste leiste = new Festleiste(Sprachprobe.spracheAusDemJar());
        List<Player> online = List.of(anna.spieler(), bert.spieler());
        takt(leiste, online, JETZT);
        assertEquals(1, a.sichtbar());

        feste.beendeStadt(eins);
        takt(leiste, online, JETZT.plusSeconds(5L));
        assertEquals(0, a.sichtbar(), "Stadtende: weg");
        takt(leiste, online, spaeter.plusSeconds(5L));
        assertEquals(0, b.gezeigt.size(), "abgesagt: nie gezeigt");
    }

    @Test
    @DisplayName("31ua-75 - Neustart waehrend des Festes: neue Leiste und neues Buch auf derselben"
            + " Ablage zeigen sie im naechsten Takt wieder; kein zweiter Beginn, ein Ende")
    void neustart() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        buche(eins, JETZT);
        assertEquals(1, feste.takt(JETZT).size(), "Beginn");
        Festbuch nachNeustart = new Festbuch(ablage, () -> Festwerte.VORGABE, stadtkasse,
                new Speicherzug());
        Zuschauer a = new Zuschauer();
        a.an(anna).anOrt(inDerStadt(eins));
        Festleiste leiste = new Festleiste(Sprachprobe.spracheAusDemJar());
        Instant t = JETZT.plusSeconds(120L);
        assertEquals(0, nachNeustart.takt(t).size(), "kein zweiter Beginn");
        leiste.takt(List.of(anna.spieler()), amOrt(), nachNeustart.laufende(t), t);
        assertEquals(1, a.sichtbar());
        assertEquals("Stadtfest in eins - noch 3 Min.", text(a.gezeigt.get(0)));
        List<Festbuch.Wechsel> ende = nachNeustart.takt(NACH_DEM_ENDE);
        assertEquals(1, ende.size());
        assertFalse(ende.get(0).begonnen());
        assertEquals(0, nachNeustart.takt(NACH_DEM_ENDE.plusSeconds(5L)).size(), "ein Ende");
    }

    @Test
    @DisplayName("31ua-76 - Abschalten: leere nimmt jede Leiste; beendeBahnE ruft es;"
            + " angeschlossen: richteBahnEEin gibt die Freifahrt, der Festtakt ruft die Leiste")
    void abschaltenLeert() throws Exception {
        Parzelle eins = gruende("eins", anna);
        buche(eins, JETZT);
        Zuschauer a = new Zuschauer();
        Zuschauer b = new Zuschauer();
        a.an(anna).anOrt(inDerStadt(eins));
        b.an(bert).anOrt(inDerStadt(eins));
        Festleiste leiste = new Festleiste(Sprachprobe.spracheAusDemJar());
        takt(leiste, List.of(anna.spieler(), bert.spieler()), JETZT);
        assertEquals(2, leiste.anzahl());

        leiste.leere();
        assertEquals(0, a.sichtbar());
        assertEquals(0, b.sichtbar());
        assertEquals(0, leiste.anzahl());

        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertTrue(rumpf(plugin, "private void beendeBahnE() {").contains("festleiste.leere();"),
                "beendeBahnE leert die Leisten");
        assertTrue(rumpf(plugin, "private void richteBahnEEin() {").contains(
                "reise.gibFreifahrt(Festfreifahrt.frage(this::festStadtAm"),
                "richteBahnEEin gibt der Reise die Freifahrt");
        String takt = rumpf(plugin, "private void richteFestTaktEin() {");
        assertTrue(takt.contains("leiste.takt(") && takt.contains("buch.laufende("),
                "der Festtakt ruft die Leiste mit den laufenden Festen");
    }

    /** Der Rumpf einer Methode - bis zur ersten Zeile mit vier Leerzeichen und Klammer. */
    private static String rumpf(String quelle, String kopf) {
        int beginn = quelle.indexOf(kopf);
        int ende = quelle.indexOf("\n    }\n", beginn);
        assertTrue(beginn > 0 && ende > beginn, kopf + " nicht gefunden");
        return quelle.substring(beginn, ende);
    }
}
