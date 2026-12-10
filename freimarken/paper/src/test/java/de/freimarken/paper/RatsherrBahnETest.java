package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Absteckbuch;
import de.freimarken.kern.Art;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Grundstuecksbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Steuersperre;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Ratsherr je Freistadt [09.12.2026, E13] - mit ECHTEM Freistadtbuch auf den
 * Speicherablagen, getipptem {@code /freistadt} und dem echten Stadtmenue: eine Figur je
 * Stadt, Kennung aus der Kasse, Ort = Landepunkt + Versatz, weg nach dem Aufgeben; dazu die
 * drei Verhaltensproben, die E12 nur als Quelltext-Tafel hatte.
 */
@DisplayName("Ratsherr je Freistadt (Bahn E13)")
class RatsherrBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final String WELTNAME = "freistaedte";

    private SpeicherKasse kasse;
    private SpeicherKasse staedtekasse;
    private Stadtkasse stadtkasse;
    private SpeicherLager lager;
    private Freistadtbuch buch;
    private FreistadtBefehle befehle;
    private Spielerprobe anna;
    private final AtomicInteger neuGestellt = new AtomicInteger();
    private final AtomicBoolean schuld = new AtomicBoolean();

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Serverprobe.niemandMehrDa();
        kasse = new SpeicherKasse(1_000_000L);
        staedtekasse = new SpeicherKasse(0L);
        stadtkasse = new Stadtkasse(staedtekasse);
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
                return schuld.get();
            }
        });
        befehle = new FreistadtBefehle(buch, kasse, Sprachprobe.spracheAusDemJar(), WELT,
                () -> stand.werte().freistaedte().hoechstzahl(),
                () -> stand.werte().rangWerbung(),
                grundbuch(lager, grundstuecke, stand, zug, ausbau),
                new Absteckbuch(), () -> java.time.ZoneId.of("Europe/Berlin"),
                Logger.getLogger("RatsherrBahnETest"))
                .mitStadtfiguren(neuGestellt::incrementAndGet);
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                FreistadtBefehle.RECHT_AUFGEBEN, FreistadtBefehle.RECHT_KASSE)
                .inWelt(Serverprobe.welt(WELT));
    }

    private Grundstuecksbuch grundbuch(SpeicherLager l, SpeicherGrundstuecke g,
            Wirtschaftsstand stand, Speicherzug zug, de.freimarken.kern.Stadtausbau ausbau) {
        Grundstuecksbuch gb = new Grundstuecksbuch(Feldgrenze.freistaedte(), l, g, kasse,
                stadtkasse, stand, zug);
        gb.gibAusbau(ausbau);
        return gb;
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

    private List<Figurenliste.Figur> ratsherren(Ratsherrliste.Werte w) {
        return Stadtmenue.alle(buch.staedte(WELT), buch.plan(), WELTNAME, w,
                de.freimarken.kern.Ratsherrorte.leer());
    }

    private static YamlConfiguration jarConfig() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                RatsherrBahnETest.class.getResourceAsStream("/config.yml"),
                StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("31ua-09 - eine Figur je Stadt, Kennung aus der Kasse, Ort = Landepunkt +"
            + " Versatz, Name aus ratsherr.name; Gruenden ruft stadtfigurenNeu")
    void eineFigurJeStadt() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        assertEquals(1, neuGestellt.get(), "Gruenden stellt die Ratsherren neu");
        Ratsherrliste.Werte w = new Ratsherrliste.Werte(true, "Ratsherr Reinhold", "cleric",
                "taiga", 3, -2, 90.0F);
        List<Figurenliste.Figur> figuren = ratsherren(w);
        assertEquals(1, figuren.size());
        Figurenliste.Figur f = figuren.get(0);
        assertEquals("ratsherr-" + eins.kasse(), f.id());
        assertNotEquals("ratsherr-" + eins.id(), f.id());
        assertEquals(buch.plan().feldMitte(eins.x()) + 3, f.x());
        assertEquals(buch.plan().feldMitte(eins.z()) - 2, f.z());
        assertEquals(Feldboden.BODEN + 1, f.y());
        assertEquals("Ratsherr Reinhold", f.name());
        assertEquals("cleric", f.beruf());
        assertEquals("taiga", f.typ());
        assertEquals(90.0F, f.blick());
        assertEquals(WELTNAME, f.welt());
        assertEquals(Stadtmenue.MENUE, f.menue());
        // Aus: keine Figur, aber die Rechnung fuer /freistadt bleibt.
        assertEquals(List.of(), ratsherren(new Ratsherrliste.Werte(false, "A", "none",
                "plains", 1, 1, 0.0F)));
    }

    @Test
    @DisplayName("31ua-10 - Rundweg: Kennung -> Figur -> Stadt; zwei Staedte, zwei Figuren,"
            + " jede oeffnet ihre eigene")
    void rundweg() throws CommandSyntaxException {
        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(2),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN)
                .inWelt(Serverprobe.welt(WELT));
        Parzelle eins = gruende("eins");
        new Befehlsprobe(List.of(befehle.freistadt()))
                .tippe("freistadt gruenden zwei bestaetigen", bert);
        Parzelle zwei = lager.besitzIn(WELT, Art.FREISTADT).stream()
                .filter(s -> s.name().equals("zwei")).findFirst().orElseThrow();
        Ratsherrliste.Werte w = Ratsherrliste.Werte.VORGABE;
        assertEquals(2, ratsherren(w).size());
        for (Parzelle stadt : List.of(eins, zwei)) {
            Figurenliste.Figur f = Stadtmenue.figurZu(Stadtmenue.kennung(stadt),
                    buch.staedte(WELT), buch.plan(), WELTNAME, w, de.freimarken.kern.Ratsherrorte.leer());
            assertEquals(Stadtmenue.figur(stadt, buch.plan(), WELTNAME, w,
                    de.freimarken.kern.Ratsherrablage.Ratsherrort.VORGABE).orElseThrow(), f);
            assertEquals(stadt.id(), buch.stadtAn(WELT, f.x(), f.z()).orElseThrow().id(),
                    "die Figur steht in IHRER Stadt");
            assertFalse(f.x() == buch.plan().feldMitte(stadt.x())
                    && f.z() == buch.plan().feldMitte(stadt.z()), "nie auf dem Landepunkt");
        }
        // Der groesste Versatz bleibt in der Stadt.
        Ratsherrliste.Werte weit = new Ratsherrliste.Werte(true, "R", "none", "plains",
                Ratsherrliste.HOECHSTER_VERSATZ, -Ratsherrliste.HOECHSTER_VERSATZ, 0.0F);
        Figurenliste.Figur f = Stadtmenue.figur(eins, buch.plan(), WELTNAME, weit,
                de.freimarken.kern.Ratsherrablage.Ratsherrort.VORGABE).orElseThrow();
        assertEquals(eins.id(), buch.stadtAn(WELT, f.x(), f.z()).orElseThrow().id());
    }

    @Test
    @DisplayName("31ua-11 - nach dem Aufgeben ist der Ratsherr weg, und Aufgeben ruft"
            + " stadtfigurenNeu")
    void aufgebenNimmtFigur() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT),
                buch.plan().feldMitte(eins.x()), Feldboden.BODEN + 1,
                buch.plan().feldMitte(eins.z())));
        assertEquals(1, ratsherren(Ratsherrliste.Werte.VORGABE).size());
        int vorher = neuGestellt.get();
        tippe("freistadt aufgeben bestaetigen");
        assertEquals(List.of(), lager.besitzIn(WELT, Art.FREISTADT), anna.chatBild()
                .toString());
        assertEquals(List.of(), ratsherren(Ratsherrliste.Werte.VORGABE));
        assertEquals(vorher + 1, neuGestellt.get(), "Aufgeben stellt die Ratsherren neu");
    }

    @Test
    @DisplayName("31ua-12 - Ausbau-Ja im ECHTEN Stadtmenue zweimal: eine Stufe, einmal"
            + " bezahlt")
    void ausbauJaZweimal() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        stadtkasse.einzahlen(eins, 5_000_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        Stadtmenue menue = new Stadtmenue(() -> befehle, Sprachprobe.spracheAusDemJar());
        Figurenliste.Figur f = Stadtmenue.figur(eins, buch.plan(), WELTNAME,
                Ratsherrliste.Werte.VORGABE, de.freimarken.kern.Ratsherrablage.Ratsherrort.VORGABE).orElseThrow();
        Freistadtbuch.Ausbauentscheid vorher = befehle.ausbau(anna.spieler(), f.x(), f.z(), 0);
        assertEquals(Freistadtbuch.Ausbaubescheid.STAND, vorher.bescheid(),
                anna.chatBild().toString());
        int ziel = vorher.stufe() + 1;
        long stand = stadtkasse.stand(eins);
        menue.seite(anna.spieler(), f, Stadtmenue.TU_AUSBAU + ziel);
        long nachEins = stadtkasse.stand(eins);
        assertTrue(nachEins < stand, "das erste Ja baut aus: " + anna.chatBild());
        menue.seite(anna.spieler(), f, Stadtmenue.TU_AUSBAU + ziel);
        assertEquals(nachEins, stadtkasse.stand(eins), "das zweite Ja bucht nichts: "
                + anna.chatBild());
        assertEquals(ziel, befehle.ausbau(anna.spieler(), f.x(), f.z(), 0).stufe());
    }

    @Test
    @DisplayName("31ua-13 - Abheben bei Steuerschuld der Stadt abgewiesen, ohne Schuld geht"
            + " es (gleiche Kasse, gleicher Betrag)")
    void abhebenBeiSchuld() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        stadtkasse.einzahlen(eins, 10_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        int x = buch.plan().feldMitte(eins.x());
        int z = buch.plan().feldMitte(eins.z());
        long konto = kasse.guthaben(anna.kennung());
        schuld.set(true);
        befehle.hebeAb(anna.spieler(), x, z, 1_000L);
        assertEquals(10_000L, stadtkasse.stand(eins), anna.chatBild().toString());
        assertEquals(konto, kasse.guthaben(anna.kennung()));
        schuld.set(false);
        befehle.hebeAb(anna.spieler(), x, z, 1_000L);
        assertEquals(9_000L, stadtkasse.stand(eins), anna.chatBild().toString());
        assertEquals(konto + 1_000L, kasse.guthaben(anna.kennung()));
    }

    @Test
    @DisplayName("31ua-14 - ratsherr: Jar-Vorgabe gleich VORGABE; Friedrich, [0, 0], zu weit"
            + " und fremder Beruf klagen, es gilt die Vorgabe; Neuladen nennt Aenderungen")
    void leser() {
        Ratsherrliste.Ergebnis jar = Ratsherrliste.ausKonfiguration(jarConfig());
        assertEquals(List.of(), jar.klagen());
        assertEquals(Ratsherrliste.Werte.VORGABE, jar.werte());
        YamlConfiguration d = jarConfig();
        d.set(Ratsherrliste.PFAD_NAME, "Ratsherr Friedrich");
        d.set(Ratsherrliste.PFAD_VERSATZ, List.of(0, 0));
        d.set(Ratsherrliste.PFAD_BERUF, "koch");
        d.set(Ratsherrliste.PFAD_BLICK, 500);
        Ratsherrliste.Ergebnis e = Ratsherrliste.ausKonfiguration(d);
        assertEquals(4, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).contains("friedrich tragen die Statuen"), e.klagen()
                .toString());
        assertEquals(Ratsherrliste.Werte.VORGABE, e.werte());
        d.set(Ratsherrliste.PFAD_VERSATZ, List.of(Ratsherrliste.HOECHSTER_VERSATZ + 1, 0));
        d.set(Ratsherrliste.PFAD_NAME, "Wilhelm");
        assertEquals(Ratsherrliste.Werte.VORGABE, Ratsherrliste.ausKonfiguration(d).werte());
        YamlConfiguration gut = jarConfig();
        gut.set(Ratsherrliste.PFAD_NAME, "Ratsherr Konrad");
        gut.set(Ratsherrliste.PFAD_VERSATZ, List.of(-4, 3));
        Ratsherrliste.Werte neu = Ratsherrliste.ausKonfiguration(gut).werte();
        assertEquals("Ratsherr Konrad", neu.name());
        assertEquals(-4, neu.versatzX());
        assertEquals(3, neu.versatzZ());
        assertEquals(List.of("ratsherr.name: Ratsherr Reinhold -> Ratsherr Konrad",
                "ratsherr.versatz: [2, 2] -> [-4, 3]"),
                Ratsherrliste.neuladezeilen(Ratsherrliste.Werte.VORGABE, neu));
    }

    private static String datei(String name) {
        return Quellen.text(Quellen.alle().stream()
                .filter(p -> p.getFileName().toString().equals(name))
                .findFirst().orElseThrow());
    }

    @Test
    @DisplayName("31ua-15 - Anschluss: jede Gruendung/jedes Ende ruft stadtfigurenNeu, das"
            + " Plugin reicht die EINE Stelle an Befehle, Verfall und Neuladen")
    void anschluss() {
        String b = datei("FreistadtBefehle.java");
        int taten = Quellen.zaehle(b, "buch.gruende(") + Quellen.zaehle(b, "buch.gibAuf(")
                + Quellen.zaehle(b, "buch.raeume(");
        assertEquals(3, taten);
        assertEquals(taten, Quellen.zaehle(b, "        stadtfigurenNeu();\n"));
        String p = datei("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(p, ".mitStadtfiguren(this::stadtfigurenNeu)"));
        assertEquals(1, Quellen.zaehle(p, "verfallslauf.nachVerfall(this::stadtfigurenNeu);"));
        assertEquals(1, Quellen.zaehle(p, "figuren.stelleStadtfiguren(neu);"));
        int neuladen = p.indexOf("private List<String> uebernimmBahnE(");
        assertTrue(p.substring(neuladen, p.indexOf("\n    }\n", neuladen))
                .contains("stadtfigurenNeu();"));
        assertEquals(1, Quellen.zaehle(datei("Verfallslauf.java"), "nachVerfall.run();"));
        String o = datei("Ortsfiguren.java");
        assertTrue(o.contains("for (Figurenliste.Figur f : alle()) {"), "beimLaden stellt"
                + " auch die Ratsherren");
        assertEquals(1, Quellen.zaehle(datei("Stadtmenue.java"), "new Figurenliste.Figur("));
        // Der Klick: Ortsmenues.oeffne fragt das Register (melde "ratsherr" mit
        // FreistadtBefehle.RECHT) VOR Figurenliste.recht, das "ratsherr" nicht kennt -
        // sonst waere jeder Ratsherr stumm.
        String om = datei("Ortsmenues.java");
        assertEquals(1, Quellen.zaehle(om, "switch (antwort(figur, wer::hasPermission)) {"));
        int frage = om.indexOf("Figurenliste.Antwort antwort(Figurenliste.Figur figur,");
        String rumpf = om.substring(frage, om.indexOf("\n    }\n", frage));
        assertTrue(rumpf.indexOf("register.get(figur.menue())")
                < rumpf.indexOf("Figurenliste.antwort(figur, darf)"), rumpf);
        assertEquals(1, Quellen.zaehle(p, "ortsmenues.melde(Stadtmenue.MENUE, stadtmenue,"
                + " FreistadtBefehle.RECHT);"));
        // Der Landepunkt: dieselbe Rechnung wie der Warp in die Stadt (Blockmitte + 0.5).
        assertEquals(1, Quellen.zaehle(datei("WarpBefehle.java"),
                "plan.feldMitte(stadt.x()) + 0.5, Feldboden.BODEN + 1,\n"
                        + "                        plan.feldMitte(stadt.z()) + 0.5),"));
        // [E15] Vorgabeort ohne eigenen Ort: dieselbe Rechnung, je Achse eine Zeile.
        assertEquals(1, Quellen.zaehle(datei("Stadtmenue.java"),
                "int x = eigen ? ort.x() : plan.feldMitte(stadt.x()) + w.versatzX();\n"
                        + "        int y = eigen ? ort.y() : Feldboden.BODEN + 1;\n"
                        + "        int z = eigen ? ort.z() : plan.feldMitte(stadt.z()) + w.versatzZ();"));
    }
}
