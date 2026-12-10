package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Beginn-Knoepfe aus {@code stadtfest.beginn-stunden} [10.12.2026, E27]: Leser, Klagen,
 * Startbericht, Neuladezeile und die Beginn-Seite des echten Stadtmenues.
 */
@DisplayName("Stadtfest - Beginn-Knoepfe aus der config (Bahn E27)")
class StadtfestBeginnBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final String ES_GILT = " - es gilt 0, 1, 2, 3, 6, 12, 24, 36, 48.";

    private SpeicherLager lager;
    private Freistadtbuch buch;
    private FreistadtBefehle befehle;
    private Stadtkasse stadtkasse;
    private Spielerprobe anna;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Serverprobe.niemandMehrDa();
        SpeicherKasse kasse = new SpeicherKasse(1_000_000L);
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
                Logger.getLogger("StadtfestBeginnBahnETest"));
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN)
                .inWelt(Serverprobe.welt(WELT));
    }

    private static Festliste.Ergebnis lies(String yaml) throws InvalidConfigurationException {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString(yaml);
        return Festliste.ausKonfiguration(c);
    }

    /** Die Stunden der Beginn-Knoepfe einer Seite, aus den Seitennamen der Knoepfe. */
    private static List<Integer> knoepfe(Menuetafel t, String paket) {
        assertTrue(t != null, "Seite offen");
        String vorn = Stadtmenue.FEST_JA + paket + ":";
        return t.eintraege().stream()
                .filter(e -> e.ziel() instanceof Menuetafel.Ziel.Seite s
                        && s.name().startsWith(vorn))
                .map(e -> Integer.valueOf(((Menuetafel.Ziel.Seite) e.ziel()).name()
                        .substring(vorn.length()))).toList();
    }

    @Test
    @DisplayName("31ua-128 - [8, 1, 4] gelesen als 1, 4, 8: genau diese Knoepfe (klein), bei gross"
            + " nur der Mindestvorlauf-Einschub 24; Startbericht nennt sie")
    void listeWirdGelesen() throws InvalidConfigurationException, CommandSyntaxException {
        Festliste.Ergebnis e = lies("stadtfest:\n  beginn-stunden: [8, 1, 4]\n");
        assertEquals(List.of(), e.klagen());
        assertEquals(List.of(1, 4, 8), e.werte().beginnStunden());
        assertTrue(e.bericht().stream().anyMatch(z -> z.endsWith(", Beginn-Knoepfe 1, 4, 8"
                + " Std.")), String.join(" | ", e.bericht()));
        Festwerte[] werte = {e.werte()};
        Stadtmenue menue = menue(werte);
        Figurenliste.Figur f = festplatz();
        assertEquals(List.of(1, 4, 8), knoepfe(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_PAKET + "klein"), "klein"));
        assertEquals(List.of(24), knoepfe(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_PAKET + "gross"), "gross"));
        // Mit einem Knopf ueber dem Mindestvorlauf: Einschub vorn, dann die Liste.
        assertEquals(List.of(24, 30), Stadtmenue.beginnKnoepfe(List.of(1, 4, 30), 24, 48));
    }

    @Test
    @DisplayName("31ua-129 - Klagen woertlich: leer, negativ, doppelt, ueber 168, Bruch, keine Liste,"
            + " zehn Eintraege, kein Eintrag bis zum Vorlauf - jedes Mal gilt die ganze Vorgabe")
    void klagen() throws InvalidConfigurationException {
        String p = "stadtfest.beginn-stunden";
        List<List<String>> faelle = List.of(
                List.of("[]", p + " ist leer - ohne Knopf liesse sich kein Fest buchen" + ES_GILT),
                List.of("[1, -2]", p + " enthaelt -2 - erlaubt sind ganze Stunden von 0 bis 168"
                        + ES_GILT),
                List.of("[1, 4, 1]", p + " enthaelt 1 doppelt" + ES_GILT),
                List.of("[169]", p + " enthaelt 169 - erlaubt sind ganze Stunden von 0 bis 168"
                        + ES_GILT),
                List.of("[1.5]", p + " enthaelt 1.5 - erlaubt sind ganze Stunden von 0 bis 168"
                        + ES_GILT),
                List.of("sofort", p + " ist \"sofort\", keine Liste" + ES_GILT),
                List.of("[0, 1, 2, 3, 4, 5, 6, 7, 8, 9]", p + " hat 10 Eintraege - das"
                        + " Stadtmenue zeigt hoechstens 9 Knoepfe" + ES_GILT));
        for (List<String> fall : faelle) {
            Festliste.Ergebnis e = lies("stadtfest:\n  beginn-stunden: " + fall.get(0) + "\n");
            assertEquals(List.of(fall.get(1)), e.klagen(), fall.get(0));
            assertEquals(Festwerte.BEGINN_STUNDEN_VORGABE, e.werte().beginnStunden(),
                    fall.get(0));
        }
        // [E28] Kein Eintrag bis zum Vorlauf: klein haette keinen Knopf.
        Festliste.Ergebnis luecke = lies("stadtfest:\n  vorlauf-stunden: 2\n"
                + "  beginn-stunden: [3, 6]\n");
        assertEquals(List.of(StadtfestVorlaufBahnETest.KLAGE_GROSS,
                StadtfestVorlaufBahnETest.KLAGE_LUECKE), luecke.klagen());
        assertEquals(Festwerte.BEGINN_STUNDEN_VORGABE, luecke.werte().beginnStunden());
        // Fehlt die Zeile: Vorgabe, eine Berichtzeile, keine Klage.
        Festliste.Ergebnis ohne = lies("stadtfest:\n  an: true\n");
        assertEquals(List.of(), ohne.klagen());
        assertEquals(Festwerte.BEGINN_STUNDEN_VORGABE, ohne.werte().beginnStunden());
        assertTrue(ohne.bericht().stream().anyMatch(z -> z.startsWith(p + " steht nicht in"
                + " deiner config.yml")), String.join(" | ", ohne.bericht()));
    }

    @Test
    @DisplayName("31ua-130 - Neuladen: Neuladezeile nennt alt und neu; die Beginn-Seite zeigt die"
            + " neue Liste ohne Neustart")
    void neuladen() throws InvalidConfigurationException, CommandSyntaxException {
        Festwerte alt = lies("stadtfest:\n  an: true\n").werte();
        Festwerte neu = lies("stadtfest:\n  beginn-stunden: [1, 4, 8]\n").werte();
        assertEquals(List.of("stadtfest.beginn-stunden: 0, 1, 2, 3, 6, 12, 24, 36, 48 -> 1, 4,"
                + " 8"), Festliste.neuladezeilen(alt, neu));
        Festwerte[] werte = {alt};
        Stadtmenue menue = menue(werte);
        Figurenliste.Figur f = festplatz();
        assertEquals(List.of(0, 1, 2, 3, 6, 12, 24, 36, 48), knoepfe(menue.seite(anna.spieler(),
                f, Stadtmenue.FEST_PAKET + "klein"), "klein"));
        werte[0] = neu;
        assertEquals(List.of(1, 4, 8), knoepfe(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_PAKET + "klein"), "klein"));
    }

    @Test
    @DisplayName("31ua-131 - die ausgelieferte config.yml traegt die Vorgabe: gelesen ohne Klage"
            + " gleich BEGINN_STUNDEN_VORGABE")
    void ausgeliefert() {
        YamlConfiguration c = YamlConfiguration.loadConfiguration(new InputStreamReader(
                StadtfestBeginnBahnETest.class.getResourceAsStream("/config.yml"),
                StandardCharsets.UTF_8));
        Festliste.Ergebnis e = Festliste.ausKonfiguration(c);
        assertTrue(e.klagen().stream().noneMatch(k -> k.contains("beginn-stunden")),
                String.valueOf(e.klagen()));
        assertEquals(List.of(0, 1, 2, 3, 6, 12, 24, 36, 48), e.werte().beginnStunden());
    }

    /** Das echte Stadtmenue; das Festbuch liest die Werte bei jeder Frage (wie nach Neuladen). */
    private Stadtmenue menue(Festwerte[] werte) {
        Festbuch feste = new Festbuch(new SpeicherFeste(), () -> werte[0], stadtkasse,
                new Speicherzug());
        Stadtmenue menue = new Stadtmenue(() -> befehle, Sprachprobe.spracheAusDemJar());
        menue.gibFest(() -> feste, () -> JETZT, Instant::toString);
        return menue;
    }

    private Figurenliste.Figur festplatz() throws CommandSyntaxException {
        new Befehlsprobe(List.of(befehle.freistadt())).tippe(
                "freistadt gruenden eins bestaetigen", anna);
        Parzelle eins = lager.besitzIn(WELT, Art.FREISTADT).stream()
                .filter(s -> s.name().equals("eins")).findFirst().orElseThrow(
                        () -> new AssertionError("nicht gegruendet: " + anna.chatBild()));
        stadtkasse.einzahlen(eins, 1_000_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT),
                buch.plan().feldMitte(eins.x()) + 2, 64, buch.plan().feldMitte(eins.z())));
        anna.vergessen();
        return Stadtmenue.figur(eins, buch.plan(), "freistaedte", Ratsherrliste.Werte.VORGABE,
                de.freimarken.kern.Ratsherrablage.Ratsherrort.VORGABE).orElseThrow();
    }
}
