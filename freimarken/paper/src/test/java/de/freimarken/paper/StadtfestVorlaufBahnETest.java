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
 * Beginn-Knoepfe und Vorlauf [10.12.2026, E28]: liegt jeder Eintrag von
 * {@code stadtfest.beginn-stunden} ueber {@code stadtfest.vorlauf-stunden}, haette ein Paket
 * ohne Mindestvorlauf keinen Knopf - der Leser klagt, und es gilt die ganze Vorgabe.
 */
@DisplayName("Stadtfest - Beginn-Knoepfe gegen den Vorlauf (Bahn E28)")
class StadtfestVorlaufBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final String ES_GILT = " - es gilt 0, 1, 2, 3, 6, 12, 24, 36, 48.";
    /** Die Klage bei vorlauf 2 und [3, 6] mit den ausgelieferten Paketen - woertlich. */
    static final String KLAGE_LUECKE = "stadtfest.beginn-stunden: kein Eintrag bis"
            + " stadtfest.vorlauf-stunden (2) - ohne Knopf liesse sich klein nicht buchen"
            + ES_GILT;
    /**
     * [E29] Die Klage ueber das Vorgabe-Paket gross (24 Std. Mindestvorlauf) bei vorlauf 2 ohne
     * eingetragene Pakete - woertlich; sie kommt vor jeder Beginn-Klage (pakete wird zuerst
     * gelesen).
     */
    static final String KLAGE_GROSS = "stadtfest.pakete.gross.mindest-vorlauf-stunden (Vorgabe)"
            + " ist 24 - mehr als stadtfest.vorlauf-stunden (2), so waere es nie buchbar. Das"
            + " Paket faellt weg.";
    private static final String LUECKE = "stadtfest:\n  vorlauf-stunden: 2\n"
            + "  beginn-stunden: [3, 6]\n";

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
                Logger.getLogger("StadtfestVorlaufBahnETest"));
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
    @DisplayName("31ua-132 - vorlauf 2 und [3, 6]: Klage woertlich, die ganze Vorgabe gilt; klein"
            + " hat auf der Beginn-Seite die Knoepfe 0, 1, 2")
    void lueckeKlagt() throws InvalidConfigurationException, CommandSyntaxException {
        Festliste.Ergebnis e = lies(LUECKE);
        assertEquals(List.of(KLAGE_GROSS, KLAGE_LUECKE), e.klagen());
        assertEquals(Festwerte.BEGINN_STUNDEN_VORGABE, e.werte().beginnStunden());
        assertEquals(2, e.werte().vorlaufStunden());
        Festwerte[] werte = {e.werte()};
        Stadtmenue menue = menue(werte);
        Figurenliste.Figur f = festplatz();
        assertEquals(List.of(0, 1, 2), knoepfe(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_PAKET + "klein"), "klein"));
    }

    @Test
    @DisplayName("31ua-133 - keine Beginn-Klage: vorlauf 0 und [3, 6]; vorlauf 2 und [1, 6] (Knopf 1);"
            + " vorlauf 2 und [2, 6] (die Grenze selbst, Knopf 2)")
    void ohneLueckeKeineKlage() throws InvalidConfigurationException, CommandSyntaxException {
        Festliste.Ergebnis ohneGrenze = lies("stadtfest:\n  vorlauf-stunden: 0\n"
                + "  beginn-stunden: [3, 6]\n");
        assertEquals(List.of(), ohneGrenze.klagen());
        assertEquals(List.of(3, 6), ohneGrenze.werte().beginnStunden());
        Festliste.Ergebnis eins = lies("stadtfest:\n  vorlauf-stunden: 2\n"
                + "  beginn-stunden: [1, 6]\n");
        // [E29] Ohne eingetragene Pakete faellt gross (Vorgabe, 24 Std.) bei vorlauf 2 weg.
        assertEquals(List.of(KLAGE_GROSS), eins.klagen());
        assertEquals(List.of(1, 6), eins.werte().beginnStunden());
        Festliste.Ergebnis grenze = lies("stadtfest:\n  vorlauf-stunden: 2\n"
                + "  beginn-stunden: [2, 6]\n");
        assertEquals(List.of(KLAGE_GROSS), grenze.klagen());
        assertEquals(List.of(2, 6), grenze.werte().beginnStunden());
        Festwerte[] werte = {eins.werte()};
        Stadtmenue menue = menue(werte);
        Figurenliste.Figur f = festplatz();
        assertEquals(List.of(1), knoepfe(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_PAKET + "klein"), "klein"));
        werte[0] = grenze.werte();
        assertEquals(List.of(2), knoepfe(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_PAKET + "klein"), "klein"));
    }

    @Test
    @DisplayName("31ua-134 - Neuladen mit der Luecke: dieselbe Klage, die Neuladezeile nennt nur den"
            + " Vorlauf (die Beginn-Liste bleibt die Vorgabe)")
    void neuladenMitLuecke() throws InvalidConfigurationException {
        Festwerte alt = lies("stadtfest:\n  an: true\n").werte();
        Festliste.Ergebnis neu = lies(LUECKE);
        assertEquals(List.of(KLAGE_GROSS, KLAGE_LUECKE), neu.klagen());
        // [E29] gross (Vorgabe) faellt bei vorlauf 2 weg - darum auch die Paketzeile.
        assertEquals(List.of("stadtfest.vorlauf-stunden: 48 -> 2",
                "stadtfest.pakete: 2 -> 1 Pakete (geaendert)"),
                Festliste.neuladezeilen(alt, neu.werte()));
    }

    @Test
    @DisplayName("31ua-135 - die Klage nennt jedes Paket ohne Mindestvorlauf (gerechnet, auch ein"
            + " neues); haben alle einen, bleibt nur der Mindestvorlauf als Knopf")
    void klageNenntDiePakete() throws InvalidConfigurationException {
        Festliste.Ergebnis zwei = lies(LUECKE + "  pakete:\n    klein:\n      minuten: 30\n"
                + "    gross:\n      mindest-vorlauf-stunden: 2\n"
                + "    abend:\n      minuten: 45\n");
        assertEquals(List.of("stadtfest.beginn-stunden: kein Eintrag bis"
                + " stadtfest.vorlauf-stunden (2) - ohne Knopf liesse sich klein, abend nicht"
                + " buchen" + ES_GILT), zwei.klagen());
        Festliste.Ergebnis keins = lies(LUECKE + "  pakete:\n    gross:\n"
                + "      mindest-vorlauf-stunden: 1\n");
        assertEquals(List.of("stadtfest.beginn-stunden: kein Eintrag bis"
                + " stadtfest.vorlauf-stunden (2) - es bliebe nur der Mindestvorlauf als Knopf"
                + ES_GILT), keins.klagen());
        assertEquals(Festwerte.BEGINN_STUNDEN_VORGABE, keins.werte().beginnStunden());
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
