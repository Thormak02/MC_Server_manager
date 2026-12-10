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
 * Die Vorgabe-Pakete durch dieselbe Vorlauf-Pruefung [10.12.2026, E29]: fehlt
 * {@code stadtfest.pakete} oder ist es kein Abschnitt, faellt ein Vorgabe-Paket mit einem
 * Mindestvorlauf ueber {@code stadtfest.vorlauf-stunden} mit Klage weg, und die Texte nennen
 * die wirklich geltenden Pakete.
 */
@DisplayName("Stadtfest - Vorgabe-Pakete gegen den Vorlauf (Bahn E29)")
class StadtfestVorgabeBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final String KLAGE_GROSS = StadtfestVorlaufBahnETest.KLAGE_GROSS;
    private static final String FEHLT = "stadtfest.pakete steht nicht in deiner config.yml - es"
            + " gilt ";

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
                Logger.getLogger("StadtfestVorgabeBahnETest"));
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

    /** Die Berichtzeile zu stadtfest.pakete - genau eine. */
    private static String fehltZeile(Festliste.Ergebnis e) {
        List<String> z = e.bericht().stream().filter(b -> b.startsWith(FEHLT)).toList();
        assertEquals(1, z.size(), String.join(" | ", e.bericht()));
        return z.get(0);
    }

    @Test
    @DisplayName("31ua-139 - vorlauf 2, pakete fehlt: klein bleibt, gross (Vorgabe) faellt mit"
            + " Klage weg, der fehlt-Text nennt klein")
    void fehltMitKleinemVorlauf() throws InvalidConfigurationException {
        Festliste.Ergebnis e = lies("stadtfest:\n  vorlauf-stunden: 2\n");
        assertEquals(List.of(KLAGE_GROSS), e.klagen());
        assertEquals(List.of("klein"), List.copyOf(e.werte().pakete().keySet()));
        assertEquals(Festwerte.VORGABE.pakete().get("klein"), e.werte().pakete().get("klein"));
        assertTrue(fehltZeile(e).startsWith(FEHLT + "klein. "), fehltZeile(e));
    }

    @Test
    @DisplayName("31ua-140 - vorlauf 2, pakete kein Abschnitt: ebenso, die Klage nennt klein;"
            + " vorlauf 0 und 48: beide bleiben, keine neue Klage")
    void keinAbschnitt() throws InvalidConfigurationException {
        Festliste.Ergebnis e = lies("stadtfest:\n  vorlauf-stunden: 2\n  pakete: x\n");
        assertEquals(List.of("stadtfest.pakete ist \"x\" - erwartet werden Pakete (name:"
                + " {preis, minuten}). Es gilt klein.", KLAGE_GROSS), e.klagen());
        assertEquals(List.of("klein"), List.copyOf(e.werte().pakete().keySet()));
        for (int vorlauf : new int[] {0, 48}) {
            Festliste.Ergebnis fehlt = lies("stadtfest:\n  vorlauf-stunden: " + vorlauf + "\n");
            assertEquals(List.of(), fehlt.klagen(), "vorlauf " + vorlauf);
            assertEquals(Festwerte.VORGABE.pakete(), fehlt.werte().pakete());
            assertTrue(fehltZeile(fehlt).startsWith(FEHLT + "klein und gross. "),
                    fehltZeile(fehlt));
            Festliste.Ergebnis x = lies("stadtfest:\n  vorlauf-stunden: " + vorlauf
                    + "\n  pakete: x\n");
            assertEquals(List.of("stadtfest.pakete ist \"x\" - erwartet werden Pakete (name:"
                    + " {preis, minuten}). Es gelten klein und gross."), x.klagen(),
                    "vorlauf " + vorlauf);
            assertEquals(Festwerte.VORGABE.pakete(), x.werte().pakete());
            assertEquals(List.of(), Festliste.neuladezeilen(Festwerte.VORGABE,
                    fehlt.werte()).stream().filter(z -> z.startsWith("stadtfest.pakete"))
                    .toList(), "keine Paketzeile");
        }
    }

    @Test
    @DisplayName("31ua-141 - Quelltext: die Vorlauf-Pruefung einmal definiert, von allen drei Wegen"
            + " gerufen; Beginn-Seite klein (echtes Stadtmenue) mit 0, 1, 2")
    void quelltextUndSeite() throws InvalidConfigurationException, CommandSyntaxException {
        String q = Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals("Festliste.java"))
                .findFirst().orElseThrow());
        assertEquals(1, Quellen.zaehle(q, "mindest > vorlauf"), "einmal definiert");
        assertEquals(1, Quellen.zaehle(q, "private static boolean nieBuchbar("));
        assertEquals(1, Quellen.zaehle(q, "if (nieBuchbar(pfad, \"\", mindest, vorlauf, klagen))"),
                "die Schleife");
        assertEquals(1, Quellen.zaehle(q, "if (!nieBuchbar(PFAD_PAKETE + \".\" + p.getKey(),"),
                "die Vorgabe-Pakete");
        assertEquals(3, Quellen.zaehle(q, "vorgabePakete("), "definiert plus zwei Rueckfaelle");
        assertEquals(0, Quellen.zaehle(q, "return v.pakete();"), "kein Rueckfall ohne Pruefung");
        assertEquals(0, Quellen.zaehle(q, "klein und gross"), "kein Paketname fest im Text");
        Festliste.Ergebnis e = lies("stadtfest:\n  vorlauf-stunden: 2\n");
        Festwerte[] werte = {e.werte()};
        Stadtmenue menue = menue(werte);
        Figurenliste.Figur f = festplatz();
        assertEquals(List.of(0, 1, 2), knoepfe(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_PAKET + "klein"), "klein"));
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
