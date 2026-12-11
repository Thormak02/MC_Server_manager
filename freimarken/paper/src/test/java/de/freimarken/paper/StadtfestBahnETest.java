package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Absteckbuch;
import de.freimarken.kern.Art;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Festablage;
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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Stadtfest im Stadtmenue [09.12.2026, E18]: Seite, Festplatz, Ansage, Festliste. */
@DisplayName("Stadtfest - Seite im Stadtmenue und Ansagen (Bahn E18)")
class StadtfestBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");

    private SpeicherLager lager;
    private Freistadtbuch buch;
    private FreistadtBefehle befehle;
    private Stadtkasse stadtkasse;
    private SpeicherKasse kasse;
    private Spielerprobe anna;
    private Spielerprobe bert;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Serverprobe.niemandMehrDa();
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
                Logger.getLogger("StadtfestBahnETest"));
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                FreistadtBefehle.RECHT_AUFGEBEN)
                .inWelt(Serverprobe.welt(WELT));
        bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(2),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN)
                .inWelt(Serverprobe.welt(WELT));
    }

    private Parzelle gruende(String name, Spielerprobe wer) throws CommandSyntaxException {
        new Befehlsprobe(List.of(befehle.freistadt())).tippe(
                "freistadt gruenden " + name + " bestaetigen", wer);
        return lager.besitzIn(WELT, Art.FREISTADT).stream()
                .filter(s -> s.name().equals(name)).findFirst().orElseThrow(
                        () -> new AssertionError("nicht gegruendet: " + wer.chatBild()));
    }

    private int mitte(int feld) {
        return buch.plan().feldMitte(feld);
    }

    private static String text(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    /** Die Beginn-Knoepfe zur ausgelieferten Liste [E27: die Liste kommt aus der config]. */
    private static List<Integer> beginn(int mindest, int vorlauf) {
        return Stadtmenue.beginnKnoepfe(Festwerte.BEGINN_STUNDEN_VORGABE, mindest, vorlauf);
    }

    @Test
    @DisplayName("31ua-50 - Nicht-Besitzer: der Knopf ist grau 'nur der Besitzer', und die Tat"
            + " sagt NUR_BESITZER, auch auf dem eigenen Festplatz der Stadt")
    void nichtBesitzer() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        UUID fremder = bert.kennung();
        assertEquals(Optional.of(StadtmenueSatz.NUR_BESITZER), Stadtmenue.festAbsage(befehle,
                eins, fremder, WELT, mitte(eins.x()) + 2, mitte(eins.z())));
        Menuetafel.Eintrag grau = Stadtmenue.tat(35, false, StadtmenueSatz.FEST_NAME,
                StadtmenueSatz.FEST_ERKLAERUNG, "firework_rocket", Stadtmenue.FEST);
        assertEquals(StadtmenueSatz.NUR_BESITZER, grau.erklaerung());
        assertTrue(grau.ziel() instanceof Menuetafel.Ziel.Nichts, "kein Weg zur Seite");
        assertEquals(Optional.empty(), Stadtmenue.festAbsage(befehle, eins, anna.kennung(),
                WELT, mitte(eins.x()) + 2, mitte(eins.z())), "Gegenprobe: der Besitzer darf");
    }

    @Test
    @DisplayName("31ua-51 - Festplatz: Standort in einer fremden Stadt oder Welt sagt FEST_FREMD,"
            + " und das Festbuch bucht nichts")
    void festplatzFremd() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Parzelle zwei = gruende("zwei", bert);
        assertEquals(Optional.of(StadtmenueSatz.FEST_FREMD), Stadtmenue.festAbsage(befehle,
                eins, anna.kennung(), WELT, mitte(zwei.x()) + 2, mitte(zwei.z())));
        assertEquals(Optional.of(StadtmenueSatz.FEST_FREMD), Stadtmenue.festAbsage(befehle,
                eins, anna.kennung(), "minecraft:overworld", mitte(eins.x()) + 2,
                mitte(eins.z())));
        assertTrue(stadtkasse.verlauf(eins, 10).isEmpty(), "nichts gebucht");
    }

    @Test
    @DisplayName("31ua-52 - jeder Bescheid hat einen Satz; Ja-Seite: anderer Preis heisst"
            + " NEUES_ANGEBOT, ungewiss heisst vielleicht gebucht")
    void saetze() {
        for (Festbuch.Bescheid b : Festbuch.Bescheid.values()) {
            assertTrue(Stadtmenue.festSatz(b) != null, b.name());
        }
        assertEquals(StadtmenueSatz.FEST_NEUES_ANGEBOT,
                Stadtmenue.festSatz(Festbuch.Bescheid.NEUES_ANGEBOT));
        assertEquals(StadtmenueSatz.FEST_UNGEWISS, Stadtmenue.festSatz(Festbuch.Bescheid.UNGEWISS));
        assertEquals(StadtmenueSatz.FEST_SCHON_GEPLANT,
                Stadtmenue.festSatz(Festbuch.Bescheid.SCHON_GEPLANT));
        assertEquals(StadtmenueSatz.FEST_ZU_WEIT, Stadtmenue.festSatz(Festbuch.Bescheid.ZU_WEIT));
        assertEquals(StadtmenueSatz.NUR_BESITZER,
                Stadtmenue.festSatz(Festbuch.Bescheid.FREMDE_STADT));
    }

    @Test
    @DisplayName("31ua-53 - [Absagen] ist ein Knopf bis zur Frist, danach und im Lauf grau;"
            + " Beginn-Knoepfe nur bis vorlauf-stunden")
    void absageknopfUndBeginn() {
        Festablage.Fest geplant = new Festablage.Fest(7L, UUID.randomUUID(), "eins", "klein",
                25_000L, WELT, 0, 0, 0, JETZT.plus(Duration.ofHours(2)),
                JETZT.plus(Duration.ofHours(2)).plusSeconds(300L), Festablage.GEPLANT);
        Festwerte w = Festwerte.VORGABE;
        Menuetafel.Eintrag knopf = Stadtmenue.absageknopf(13, w, geplant,
                JETZT.plus(Duration.ofHours(1)));
        assertEquals(new Menuetafel.Ziel.Seite(Stadtmenue.FEST_ABSAGE), knopf.ziel());
        Menuetafel.Eintrag spaet = Stadtmenue.absageknopf(13, w, geplant,
                JETZT.plus(Duration.ofHours(1)).plusSeconds(1L));
        assertEquals(StadtmenueSatz.FEST_ZU_SPAET, spaet.erklaerung());
        Festablage.Fest laeuft = new Festablage.Fest(7L, geplant.kasse(), "eins", "klein",
                25_000L, WELT, 0, 0, 0, geplant.beginn(), geplant.ende(), Festablage.LAEUFT);
        assertEquals(StadtmenueSatz.FEST_ZU_SPAET,
                Stadtmenue.absageknopf(13, w, laeuft, JETZT).erklaerung());
        assertEquals(List.of(0, 1, 2, 3, 6, 12, 24), beginn(0, 24));
        assertEquals(List.of(0, 1, 2, 3), beginn(0, 5));
        assertEquals(List.of(0, 1, 2, 3, 6, 12, 24, 36, 48), beginn(0, 0));
    }

    @Test
    @DisplayName("31ua-54 - Ansage: Beginn und Ende je genau EINE, auch nach zwei Takten;"
            + " Beginn traegt den Klicktext /warp freistadt <name>")
    void ansagen() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        stadtkasse.einzahlen(eins, 100_000L, de.freimarken.kern.Buchungsgrund.STADTKASSE_GEBUEHR);
        SpeicherFeste ablage = new SpeicherFeste();
        Festbuch feste = new Festbuch(ablage, () -> Festwerte.VORGABE, stadtkasse,
                new Speicherzug());
        assertEquals(Festbuch.Bescheid.GEBUCHT, feste.buche(eins, anna.kennung(), "klein", WELT,
                mitte(eins.x()) + 2, 64, mitte(eins.z()), JETZT, 25_000L, JETZT).bescheid());
        Festansage ansage = new Festansage(Sprachprobe.spracheAusDemJar());
        List<Component> gesendet = new ArrayList<>();
        Instant[] takte = {JETZT, JETZT.plusSeconds(5L), JETZT.plusSeconds(301L),
            JETZT.plusSeconds(306L)};
        int beginn = 0;
        int ende = 0;
        for (Instant t : takte) {
            for (Festbuch.Wechsel w : feste.takt(t)) {
                gesendet.addAll(ansage.zeilen(w));
                if (w.begonnen()) {
                    beginn++;
                } else {
                    ende++;
                }
            }
        }
        assertEquals(1, beginn, "Beginn genau einmal");
        assertEquals(1, ende, "Ende genau einmal");
        Component klick = gesendet.stream().filter(c -> c.children().stream()
                .anyMatch(k -> k.clickEvent() != null)).findFirst().orElseThrow();
        ClickEvent<?> e = klick.children().stream().filter(k -> k.clickEvent() != null)
                .findFirst().orElseThrow().clickEvent();
        assertEquals(ClickEvent.Action.RUN_COMMAND, e.action());
        assertEquals("/warp freistadt eins", ((ClickEvent.Payload.Text) e.payload()).value());
        assertTrue(gesendet.stream().map(StadtfestBahnETest::text)
                .anyMatch(s -> s.contains("eins") && s.contains("zu Ende")), "Ende-Ansage");
    }

    @Test
    @DisplayName("31ua-55 - Festliste: falscher Wert klagt und nimmt die Vorgabe; ein Paket ohne"
            + " Vorgabe mit falschem Preis faellt weg; vorlauf-stunden gelesen")
    void festliste() throws InvalidConfigurationException {
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString("stadtfest:\n  an: true\n  abstand-minuten: -3\n"
                + "  absage-erstattung-prozent: 90\n  absage-bis-minuten: 60\n"
                + "  vorlauf-stunden: 12\n  pakete:\n    klein:\n      preis: 25000\n"
                + "      minuten: 5\n    riesig:\n      preis: -1\n      minuten: 30\n");
        Festliste.Ergebnis e = Festliste.ausKonfiguration(datei);
        assertEquals(Festwerte.VORGABE.abstandMinuten(), e.werte().abstandMinuten(),
                "falscher Abstand -> Vorgabe");
        assertTrue(e.klagen().stream().anyMatch(k -> k.contains(Festliste.PFAD_ABSTAND)),
                String.join(" | ", e.klagen()));
        assertEquals(List.of("klein"), List.copyOf(e.werte().pakete().keySet()),
                "riesig ohne Vorgabe mit falschem Preis faellt weg");
        assertTrue(e.klagen().stream().anyMatch(k -> k.contains("riesig")
                && k.contains("faellt weg")), String.join(" | ", e.klagen()));
        assertEquals(12, e.werte().vorlaufStunden());
        assertEquals(List.of(Festliste.PFAD_VORLAUF + ": 24 -> 12"),
                Festliste.neuladezeilen(new Festwerte(true, 30, 90, 60,
                        Festwerte.VORGABE.pakete(), 24), new Festwerte(true, 30, 90, 60,
                        Festwerte.VORGABE.pakete(), 12)));
        YamlConfiguration leer = new YamlConfiguration();
        Festliste.Ergebnis vorgabe = Festliste.ausKonfiguration(leer);
        assertEquals(Festwerte.VORGABE, vorgabe.werte(), "ohne Abschnitt gilt die Vorgabe");
        assertFalse(vorgabe.bericht().isEmpty());
    }

    @Test
    @DisplayName("31ua-62 - fuenf Pakete: der fuenfte bekommt einen Knopf in der naechsten Zeile;"
            + " hoechstens 16, das 17. klagt beim Laden [Pruefer 18]")
    void fuenfPakete() throws InvalidConfigurationException {
        assertEquals(List.of(10, 12, 14, 16), Stadtmenue.paketFaecher(4));
        assertEquals(3, Stadtmenue.paketZeilen(4), "bis vier Pakete wie bisher");
        assertEquals(List.of(10, 12, 14, 16, 19), Stadtmenue.paketFaecher(5));
        assertEquals(4, Stadtmenue.paketZeilen(5));
        assertEquals(Stadtmenue.PAKETE_HOECHSTENS, Stadtmenue.paketFaecher(20).size());
        assertEquals(6, Stadtmenue.paketZeilen(20));
        // Jedes Fach liegt im Menue, und [Zurueck] (letzte Zeile, Spalte 4) trifft keines.
        for (int n = 0; n <= 20; n++) {
            int zeilen = Stadtmenue.paketZeilen(n);
            List<Integer> faecher = Stadtmenue.paketFaecher(n);
            assertEquals(Math.min(n, 16), faecher.size());
            assertEquals(faecher.size(), faecher.stream().distinct().count());
            assertTrue(faecher.stream().allMatch(f -> f >= 9 && f < (zeilen - 1) * 9),
                    "n=" + n + ": " + faecher);
        }
        StringBuilder yml = new StringBuilder("stadtfest:\n  pakete:\n");
        for (int i = 1; i <= 17; i++) {
            yml.append("    p").append(i).append(":\n      preis: 25000\n      minuten: 5\n");
        }
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString(yml.toString());
        Festliste.Ergebnis e = Festliste.ausKonfiguration(datei);
        assertEquals(16, e.werte().pakete().size());
        assertFalse(e.werte().pakete().containsKey("p17"));
        assertTrue(e.klagen().stream().anyMatch(k -> k.contains("p17")
                && k.contains("hoechstens 16")), String.join(" | ", e.klagen()));
    }

    /** Der Text der Datei {@code name} ohne Kommentare - aus allen Modulen. */
    private static String quelle(String name) {
        return Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals(name))
                .findFirst().orElseThrow(() -> new AssertionError("nicht gefunden: " + name)));
    }

    /** Ob {@code mitte} im Text nach {@code ab} zwischen {@code vor} und {@code nach} steht. */
    private static boolean zwischen(String text, String ab, String vor, String mitte,
                                    String nach) {
        int start = text.indexOf(ab);
        int a = start < 0 ? -1 : text.indexOf(vor, start);
        int m = a < 0 ? -1 : text.indexOf(mitte, a);
        int n = m < 0 ? -1 : text.indexOf(nach, start);
        return start >= 0 && a >= 0 && m >= 0 && n > m;
    }

    @Test
    @DisplayName("31ua-61 - Anschluss Stadtende [E19]: das Plugin haengt den Fest-Haken vor dem"
            + " Ortsmenue-Rueckweg an; beendeImZug und Verfall fragen ihn vor der Stadtschuld")
    void stadtendeAnschluss() {
        String p = quelle("FreimarkenPlugin.java");
        String haken = "freistadtbuch.gibStadtende(stadt -> feste.beendeStadt(stadt));";
        assertEquals(1, Quellen.zaehle(p, haken));
        assertTrue(zwischen(p, "private void richteBahnEEin()", "richteFestEin();", haken,
                "if (ortsmenues == null)"), "vor dem Rueckweg ohne Ortsmenues");
        String f = quelle("Freistadtbuch.java");
        String frage = "stadtende.accept(stadt);";
        assertEquals(2, Quellen.zaehle(f, frage), "genau zwei Endwege fragen den Haken");
        assertTrue(zwischen(f, "private Endeentscheid beendeImZug(",
                "fremdesGrundstueckIn(stadt)", frage,
                "steuersperre.uebertrageStadtschuld(stadt);"), "Aufgeben und Raeumung");
        assertTrue(zwischen(f, "public Verfall lasseVerfallen(",
                "lager.zustandSetzen(stadt.id(), Zustand.VERFALLEN);", frage,
                "steuersperre.uebertrageStadtschuld(stadt);"), "Verfall");
    }

    // --- E20: Beginn wie bestaetigt (Gutachten 11), Rueckfrage mit Festerstattung -----------

    /** Das echte Stadtmenue mit Festbuch und verstellbarer Uhr [E20]. */
    private Stadtmenue festmenue(Festbuch feste, Instant[] uhr) {
        Stadtmenue menue = new Stadtmenue(() -> befehle, Sprachprobe.spracheAusDemJar());
        menue.gibFest(() -> feste, () -> uhr[0], Instant::toString);
        return menue;
    }

    /** Eine Stadt mit Kasse 100.000, Anna auf ihrem Festplatz, dazu die Menuefigur. */
    private Figurenliste.Figur festplatzMitAnna(Parzelle eins) {
        stadtkasse.einzahlen(eins, 100_000L, de.freimarken.kern.Buchungsgrund.STADTKASSE_GEBUEHR);
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT), mitte(eins.x()) + 2, 64,
                mitte(eins.z())));
        return Stadtmenue.figur(eins, buch.plan(), "freistaedte", Ratsherrliste.Werte.VORGABE,
                de.freimarken.kern.Ratsherrablage.Ratsherrort.VORGABE).orElseThrow();
    }

    /** Der [Ja]-Knopf einer Ja-Seite: sein Seitenname und sein Beginn-Wert. */
    private static Menuetafel.Eintrag jaKnopf(Menuetafel t) {
        return t.eintraege().stream().filter(e -> e.ziel() instanceof Menuetafel.Ziel.Seite s
                && s.name().startsWith(Stadtmenue.TU_FEST)).findFirst()
                .orElseThrow(() -> new AssertionError("keine Ja-Seite: " + t));
    }

    private static String seite(Menuetafel.Eintrag e) {
        return ((Menuetafel.Ziel.Seite) e.ziel()).name();
    }

    @Test
    @DisplayName("31ua-63 - Ja-Seite um T fuer 'in 3 Std.', Klick um T+20 Min: gebucht ist der"
            + " angezeigte Beginn T+3h; ein anderer Preis zeigt dieselbe Zeit wieder [E20]")
    void beginnWieBestaetigt() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatzMitAnna(eins);
        Festbuch feste = new Festbuch(new SpeicherFeste(), () -> Festwerte.VORGABE, stadtkasse,
                new Speicherzug());
        Instant[] uhr = {JETZT};
        Stadtmenue menue = festmenue(feste, uhr);
        Instant beginn = JETZT.plus(Duration.ofHours(3));
        Menuetafel.Eintrag ja = jaKnopf(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_JA + "klein:3"));
        assertEquals(Stadtmenue.TU_FEST + "klein:" + beginn.toEpochMilli() + ":25000",
                seite(ja), anna.chatBild().toString());
        assertEquals(beginn.toString(), ja.einsatz().werte().get("beginn"));
        uhr[0] = JETZT.plus(Duration.ofMinutes(20));
        // Ein anderer Preis: NEUES_ANGEBOT mit DEMSELBEN Beginn, nichts gebucht.
        Menuetafel.Eintrag neu = jaKnopf(menue.seite(anna.spieler(), f,
                seite(ja).replace(":25000", ":24000")));
        assertEquals(seite(ja), seite(neu), "dieselbe Zeit, nicht neu gerechnet");
        assertEquals(Optional.empty(), feste.naechstes(eins), "nichts gebucht");
        menue.seite(anna.spieler(), f, seite(neu));
        Festablage.Fest fest = feste.naechstes(eins).orElseThrow(
                () -> new AssertionError("nicht gebucht: " + anna.chatBild()));
        assertEquals(beginn, fest.beginn(), "der angezeigte Beginn, nicht T+3h20");
    }

    @Test
    @DisplayName("31ua-64 - sofort: Seitenname traegt 0, Anzeige und Buchung nehmen die Klickzeit;"
            + " sofort + NEUES_ANGEBOT zeigt die aktuelle Uhrzeit, nie 01.01.1970 [E20]")
    void sofortZurKlickzeit() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatzMitAnna(eins);
        Festbuch feste = new Festbuch(new SpeicherFeste(), () -> Festwerte.VORGABE, stadtkasse,
                new Speicherzug());
        Instant[] uhr = {JETZT};
        Stadtmenue menue = festmenue(feste, uhr);
        Menuetafel.Eintrag ja = jaKnopf(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_JA + "klein:0"));
        assertEquals(Stadtmenue.TU_FEST + "klein:0:25000", seite(ja));
        assertEquals(JETZT.toString(), ja.einsatz().werte().get("beginn"));
        uhr[0] = JETZT.plus(Duration.ofMinutes(7));
        Menuetafel.Eintrag neu = jaKnopf(menue.seite(anna.spieler(), f,
                Stadtmenue.TU_FEST + "klein:0:24000"));
        assertEquals(Stadtmenue.TU_FEST + "klein:0:25000", seite(neu));
        assertEquals(uhr[0].toString(), neu.einsatz().werte().get("beginn"), "die Klickzeit");
        uhr[0] = JETZT.plus(Duration.ofMinutes(10));
        menue.seite(anna.spieler(), f, seite(neu));
        assertEquals(uhr[0], feste.naechstes(eins).orElseThrow(
                () -> new AssertionError("nicht gebucht: " + anna.chatBild())).beginn());
    }

    @Test
    @DisplayName("31ua-65 - Seite fuer 'in 1 Std.' erst nach 2 h geklickt: nichts gebucht, Satz"
            + " beginn-vorbei, zurueck auf die Seite [Stadtfest] [E20]")
    void beginnVorbei() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatzMitAnna(eins);
        Festbuch feste = new Festbuch(new SpeicherFeste(), () -> Festwerte.VORGABE, stadtkasse,
                new Speicherzug());
        Instant[] uhr = {JETZT};
        Stadtmenue menue = festmenue(feste, uhr);
        Menuetafel.Eintrag ja = jaKnopf(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_JA + "klein:1"));
        long stand = stadtkasse.stand(eins);
        uhr[0] = JETZT.plus(Duration.ofHours(2));
        Menuetafel zurueck = menue.seite(anna.spieler(), f, seite(ja));
        assertEquals(Optional.empty(), feste.naechstes(eins), "nichts gebucht");
        assertEquals(stand, stadtkasse.stand(eins), "nichts abgebucht");
        String vorbei = JETZT.plus(Duration.ofHours(1)).toString();
        assertTrue(anna.chatBild().stream().anyMatch(z -> z.contains("Der Beginn " + vorbei
                + " ist schon vorbei")), anna.chatBild().toString());
        assertTrue(zurueck != null && zurueck.eintraege().stream().anyMatch(e -> e.ziel()
                instanceof Menuetafel.Ziel.Seite s && s.name().startsWith(Stadtmenue.FEST_PAKET)),
                "zurueck auf der Seite [Stadtfest]");
    }

    @Test
    @DisplayName("31ua-66 - Rueckfrage zu /freistadt aufgeben zaehlt die Festerstattung mit und"
            + " nennt die Absage: Rueckfrage-Zahl == ausgezahlte Zahl [E20, Pruefer 19]")
    void rueckfrageMitFesterstattung() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        stadtkasse.einzahlen(eins, 35_000L, de.freimarken.kern.Buchungsgrund.STADTKASSE_GEBUEHR);
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT), mitte(eins.x()) + 2, 64,
                mitte(eins.z())));
        Festbuch feste = new Festbuch(new SpeicherFeste(), () -> Festwerte.VORGABE, stadtkasse,
                new Speicherzug());
        buch.gibStadtende(feste::beendeStadt);
        buch.gibFesterstattung(feste::festeBeimEnde);
        assertEquals(Festbuch.Bescheid.GEBUCHT, feste.buche(eins, anna.kennung(), "klein", WELT,
                mitte(eins.x()) + 2, 64, mitte(eins.z()), JETZT.plus(Duration.ofHours(2)),
                25_000L, JETZT).bescheid());
        assertEquals(10_000L, stadtkasse.stand(eins));
        assertEquals(22_500L, feste.erstattungBeimEnde(eins), "90 % des geplanten Festes");
        Befehlsprobe probe = new Befehlsprobe(List.of(befehle.freistadt()));
        anna.vergessen();
        probe.tippe("freistadt aufgeben", anna);
        String frage = String.join("\n", anna.chatBild());
        long vorher = kasse.guthaben(anna.kennung());
        probe.tippe("freistadt aufgeben bestaetigen", anna);
        long ausgezahlt = kasse.guthaben(anna.kennung()) - vorher;
        de.freimarken.paper.Sprache sprache = Sprachprobe.spracheAusDemJar();
        assertTrue(ausgezahlt > 32_500L, "Kasse und Festerstattung ausgezahlt: " + ausgezahlt);
        assertTrue(frage.contains(sprache.betrag(ausgezahlt)), "Rueckfrage nennt "
                + sprache.betrag(ausgezahlt) + ": " + frage);
        assertTrue(frage.contains(sprache.betrag(32_500L)), "Kasse samt Fest: " + frage);
        assertTrue(frage.contains("Stadtfest (klein, Beginn ") && frage.contains("wird abgesagt"),
                frage);
    }

    @Test
    @DisplayName("31ua-67 - Anschluss Festerstattung [E20]: das Plugin gibt dem Freistadtbuch"
            + " denselben Festbuch-Wert, den beendeStadt erstattet")
    void festerstattungAnschluss() {
        String p = quelle("FreimarkenPlugin.java");
        String haken = "freistadtbuch.gibFesterstattung(feste::festeBeimEnde);";
        assertEquals(1, Quellen.zaehle(p, haken));
        assertTrue(zwischen(p, "private void richteBahnEEin()", "richteFestEin();", haken,
                "if (ortsmenues == null)"), "vor dem Rueckweg ohne Ortsmenues");
        assertEquals(2, Quellen.zaehle(quelle("FreistadtBefehle.java"),
                "fest = buch.festerstattungBeimEnde(stadt.get());"), "beide Rueckfragen");
    }

    // --- E22: ENDE_FEST mit Paket und Beginn, Riegel der Stadtfest-Seite -------------------

    /** Anna mit Stadt eins, Kasse 35.000, ein Fest "klein" um JETZT+2h; dann die Rueckfrage. */
    private String rueckfrageMitFest(Festwerte werte) throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        stadtkasse.einzahlen(eins, 35_000L, de.freimarken.kern.Buchungsgrund.STADTKASSE_GEBUEHR);
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT), mitte(eins.x()) + 2, 64,
                mitte(eins.z())));
        Festbuch feste = new Festbuch(new SpeicherFeste(), () -> werte, stadtkasse,
                new Speicherzug());
        buch.gibStadtende(feste::beendeStadt);
        buch.gibFesterstattung(feste::festeBeimEnde);
        assertEquals(Festbuch.Bescheid.GEBUCHT, feste.buche(eins, anna.kennung(), "klein", WELT,
                mitte(eins.x()) + 2, 64, mitte(eins.z()), JETZT.plus(Duration.ofHours(2)),
                25_000L, JETZT).bescheid());
        anna.vergessen();
        new Befehlsprobe(List.of(befehle.freistadt())).tippe("freistadt aufgeben", anna);
        return String.join("\n", anna.chatBild());
    }

    @Test
    @DisplayName("31ua-78 - Rueckfrage zum Aufgeben nennt je geplantem Fest Paket, Beginn (zeit.zone,"
            + " wie die Ja-Seite) und Betrag - Bild woertlich [E22]")
    void endeFestMitPaketUndBeginn() throws CommandSyntaxException {
        String frage = rueckfrageMitFest(Festwerte.VORGABE);
        // 20:00 UTC ist 21:00 in Europe/Berlin - die Zone der Befehle, nicht die des Systems.
        assertTrue(frage.contains("&#e3c57eDas geplante Stadtfest (klein, Beginn 09.12. 21:00)"
                + " wird abgesagt - 22.500 Mark davon gehen zurueck in die Stadtkasse und sind"
                + " oben mitgezaehlt."), frage);
        assertEquals(1, Quellen.zaehle(frage, "Das geplante Stadtfest"), "genau eine Zeile");
    }

    @Test
    @DisplayName("31ua-79 - absage-erstattung-prozent 0: die Rueckfrage nennt das Fest trotzdem,"
            + " ohne Betrag und ohne 0 Mark [E22, Pruefer 19]")
    void endeFestOhneErstattung() throws CommandSyntaxException {
        Festwerte ohne = new Festwerte(true, 30, 0, 60, Festwerte.VORGABE.pakete(), 24);
        String frage = rueckfrageMitFest(ohne);
        assertTrue(frage.contains("&#e3c57eDas geplante Stadtfest (klein, Beginn 09.12. 21:00)"
                + " faellt weg - ohne Erstattung."), frage);
        assertFalse(frage.contains("wird abgesagt"), frage);
        assertFalse(frage.contains("0 Mark davon"), frage);
    }

    @Test
    @DisplayName("31ua-80 - Riegel der Stadtfest-Seite: ein Fremder auf dem Festplatz bekommt weder"
            + " Pakete noch Ja-Seite noch [Absagen] - auch bei geplantem Fest; nichts gebucht,"
            + " nichts abgesagt [E22]")
    void stadtfestSeiteNurBesitzer() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatzMitAnna(eins);
        bert.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT), mitte(eins.x()) + 2, 64,
                mitte(eins.z())));
        Festbuch feste = new Festbuch(new SpeicherFeste(), () -> Festwerte.VORGABE, stadtkasse,
                new Speicherzug());
        Stadtmenue menue = festmenue(feste, new Instant[] {JETZT});
        String nurBesitzer = Sprachprobe.bild(Sprachprobe.spracheAusDemJar().bau(
                StadtmenueSatz.NUR_BESITZER, 1L, de.freimarken.paper.Einsatz.keine()).get(0));
        for (String seite : List.of(Stadtmenue.FEST, Stadtmenue.FEST_JA + "klein:0",
                Stadtmenue.TU_FEST + "klein:0:25000")) {
            bert.vergessen();
            assertEquals(null, menue.seite(bert.spieler(), f, seite), seite + " ist zu");
            assertEquals(List.of(nurBesitzer), bert.chatBild(), seite);
        }
        // [E27] Die Beginn-Seite fragt denselben Besitz-Riegel: zu, nur der Satz.
        bert.vergessen();
        assertEquals(null, menue.seite(bert.spieler(), f, Stadtmenue.FEST_PAKET + "klein"),
                "Beginn-Seite ist zu");
        assertEquals(List.of(nurBesitzer), bert.chatBild(), "Beginn-Seite");
        assertEquals(Optional.empty(), feste.naechstes(eins), "nichts gebucht");
        // Mit geplantem Fest: der Zweig, der VOR der Festplatz-Frage liegt.
        assertEquals(Festbuch.Bescheid.GEBUCHT, feste.buche(eins, anna.kennung(), "klein", WELT,
                mitte(eins.x()) + 2, 64, mitte(eins.z()), JETZT.plus(Duration.ofHours(2)),
                25_000L, JETZT).bescheid());
        Festablage.Fest fest = feste.naechstes(eins).orElseThrow();
        for (String seite : List.of(Stadtmenue.FEST, Stadtmenue.FEST_ABSAGE)) {
            bert.vergessen();
            assertEquals(null, menue.seite(bert.spieler(), f, seite), seite + " ist zu");
            assertEquals(List.of(nurBesitzer), bert.chatBild(), seite);
        }
        bert.vergessen();
        menue.seite(bert.spieler(), f, Stadtmenue.TU_FEST_ABSAGE + fest.id());
        assertEquals(Festablage.GEPLANT, feste.naechstes(eins).orElseThrow().zustand(),
                "nicht abgesagt");
        assertEquals(List.of(nurBesitzer), bert.chatBild());
        // Gegenprobe: die Besitzerin sieht [Absagen].
        Menuetafel eigen = menue.seite(anna.spieler(), f, Stadtmenue.FEST);
        assertTrue(eigen != null && eigen.eintraege().stream().anyMatch(e -> e.ziel()
                instanceof Menuetafel.Ziel.Seite z && z.name().equals(Stadtmenue.FEST_ABSAGE)),
                "Besitzerin: " + eigen);
    }

    @Test
    @DisplayName("31ua-81 - Quelltext-Tafel: genau EINE Stelle baut ENDE_FEST und ihren Satz ohne"
            + " Erstattung - in Freistadttext, fuer beide Rueckfragen [E22]")
    void endeFestEineStelle() {
        int ende = 0;
        int ohne = 0;
        for (java.nio.file.Path d : Quellen.alleDateien()) {
            String t = Quellen.text(d);
            ende += Quellen.zaehle(t, "FreistadtSatz.ENDE_FEST,");
            ohne += Quellen.zaehle(t, "FreistadtSatz.FEST_OHNE_ERSTATTUNG,");
        }
        assertEquals(1, ende, "ENDE_FEST");
        assertEquals(1, ohne, "FEST_OHNE_ERSTATTUNG");
        String text = quelle("Freistadttext.java");
        assertEquals(1, Quellen.zaehle(text, "FreistadtSatz.ENDE_FEST,"));
        assertEquals(2, Quellen.zaehle(text, "), feste, zone);"), "beide Rueckfragen");
    }

    // --- E23: Mindestvorlauf je Paket und Ankuendigung an alle ------------------------------

    /** Werte mit gross 24 Std. Mindestvorlauf, Vorlauf 48 - von der Probe gesetzt [E23]. */
    private static Festwerte mitMindest() {
        java.util.Map<String, Festwerte.Paket> pakete = new java.util.LinkedHashMap<>();
        pakete.put("klein", new Festwerte.Paket(25_000L, 5, 0));
        pakete.put("gross", new Festwerte.Paket(100_000L, 15, 24));
        return new Festwerte(true, 30, 90, 60, pakete, 48);
    }

    /** Ein Festbuch wie im Plugin: nach jeder Buchung die Ankuendigung in {@code an}. */
    private Festbuch angesagtesBuch(Festwerte w, List<Component> an) {
        Festbuch feste = new Festbuch(new SpeicherFeste(), () -> w, stadtkasse,
                new Speicherzug());
        Festansage ansage = new Festansage(Sprachprobe.spracheAusDemJar());
        feste.gibNachBuchung(f -> an.addAll(ansage.buchung(f, feste.werte(), Instant::toString)));
        return feste;
    }

    @Test
    @DisplayName("31ua-84 - gross mit Beginn in 1 Std. oder sofort: ZU_FRUEH ueber Ja-Seite UND Tat"
            + " (der Weg von /freistadt), Satz nennt gross und 24 Std.; nichts gebucht [E23]")
    void zuFrueh() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatzMitAnna(eins);
        List<Component> ansagen = new ArrayList<>();
        Festbuch feste = angesagtesBuch(mitMindest(), ansagen);
        Instant[] uhr = {JETZT.plusNanos(123_456L)};
        Stadtmenue menue = festmenue(feste, uhr);
        long stand = stadtkasse.stand(eins);
        menue.seite(anna.spieler(), f, Stadtmenue.FEST_JA + "gross:1");
        String satz = "Das Fest gross braucht mindestens 24 Std. Vorlauf - bitte einen"
                + " spaeteren Beginn waehlen.";
        assertTrue(anna.chatBild().stream().anyMatch(z -> z.contains(satz)),
                anna.chatBild().toString());
        long inEinerStunde = JETZT.plus(Duration.ofHours(1)).toEpochMilli();
        for (String tat : List.of("gross:" + inEinerStunde + ":100000", "gross:0:100000")) {
            int vorher = anna.chatBild().size();
            menue.seite(anna.spieler(), f, Stadtmenue.TU_FEST + tat);
            assertTrue(anna.chatBild().subList(vorher, anna.chatBild().size()).stream()
                    .anyMatch(z -> z.contains(satz)), tat + ": " + anna.chatBild());
        }
        assertEquals(Optional.empty(), feste.naechstes(eins), "nichts gebucht");
        assertEquals(stand, stadtkasse.stand(eins), "nichts abgebucht");
        assertTrue(ansagen.isEmpty(), "keine Ansage");
    }

    @Test
    @DisplayName("31ua-85 - gross in 24 Std.: Ja-Seite um T, Klick um T+30 s gebucht und genau EINE"
            + " Ansage an alle (Bild woertlich); Klick nach der Kulanz ZU_FRUEH [E23]")
    void grossMitAnsage() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatzMitAnna(eins);
        List<Component> ansagen = new ArrayList<>();
        Festbuch feste = angesagtesBuch(mitMindest(), ansagen);
        Instant[] uhr = {JETZT};
        Stadtmenue menue = festmenue(feste, uhr);
        Menuetafel.Eintrag ja = jaKnopf(menue.seite(anna.spieler(), f,
                Stadtmenue.FEST_JA + "gross:24"));
        uhr[0] = JETZT.plus(Festbuch.KULANZ).plusSeconds(1L);
        menue.seite(anna.spieler(), f, seite(ja));
        assertEquals(Optional.empty(), feste.naechstes(eins), "nach der Kulanz nichts gebucht");
        uhr[0] = JETZT.plusSeconds(30L);
        menue.seite(anna.spieler(), f, seite(ja));
        Festablage.Fest fest = feste.naechstes(eins).orElseThrow(
                () -> new AssertionError("nicht gebucht: " + anna.chatBild()));
        assertEquals(JETZT.plus(Duration.ofHours(24)), fest.beginn());
        assertEquals(List.of("In eins ist ein Stadtfest (gross) angekuendigt - Beginn "
                + JETZT.plus(Duration.ofHours(24)) + "."),
                ansagen.stream().map(StadtfestBahnETest::text).toList(), "genau EINE Ansage");
    }

    @Test
    @DisplayName("31ua-86 - klein sofort: gebucht, KEINE Ansage; Knoepfe gross = [24, 36, 48],"
            + " klein bis 48 auf einer Zeile; zwischen zwei Knoepfen steht der Mindestvorlauf vorn"
            + " [E23]")
    void kleinOhneAnsageUndKnoepfe() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatzMitAnna(eins);
        List<Component> ansagen = new ArrayList<>();
        Festbuch feste = angesagtesBuch(mitMindest(), ansagen);
        Instant[] uhr = {JETZT.plusNanos(987_654L)};
        Stadtmenue menue = festmenue(feste, uhr);
        Menuetafel paket = menue.seite(anna.spieler(), f, Stadtmenue.FEST_PAKET + "gross");
        assertEquals(List.of(Stadtmenue.FEST_JA + "gross:24", Stadtmenue.FEST_JA + "gross:36",
                Stadtmenue.FEST_JA + "gross:48"), paket.eintraege().stream()
                .filter(e -> e.ziel() instanceof Menuetafel.Ziel.Seite s
                        && s.name().startsWith(Stadtmenue.FEST_JA)).map(StadtfestBahnETest::seite)
                .toList());
        Menuetafel klein = menue.seite(anna.spieler(), f, Stadtmenue.FEST_PAKET + "klein");
        List<Integer> faecher = klein.eintraege().stream()
                .filter(e -> e.ziel() instanceof Menuetafel.Ziel.Seite s
                        && s.name().startsWith(Stadtmenue.FEST_JA)).map(Menuetafel.Eintrag::fach)
                .toList();
        assertEquals(List.of(9, 10, 11, 12, 13, 14, 15, 16, 17), faecher, "neun auf Zeile 1");
        assertEquals(List.of(30, 36, 48), beginn(30, 48));
        assertEquals(List.of(), beginn(50, 48));
        menue.seite(anna.spieler(), f, Stadtmenue.TU_FEST + "klein:0:25000");
        assertTrue(feste.naechstes(eins).isPresent(), "klein sofort gebucht: "
                + anna.chatBild());
        assertTrue(ansagen.isEmpty(), "klein hat keinen Mindestvorlauf - keine Ansage");
    }

    @Test
    @DisplayName("31ua-87 - Festliste: mindest-vorlauf-stunden gelesen; ueber vorlauf-stunden"
            + " faellt das Paket mit Ladeklage weg; ohne Schluessel gilt die Vorgabe [E23]")
    void festlisteMindest() throws InvalidConfigurationException {
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString("stadtfest:\n  vorlauf-stunden: 12\n  pakete:\n    klein:\n"
                + "      preis: 25000\n      minuten: 5\n      mindest-vorlauf-stunden: 6\n"
                + "    gross:\n      preis: 100000\n      minuten: 15\n");
        Festliste.Ergebnis e = Festliste.ausKonfiguration(datei);
        assertEquals(List.of("klein"), List.copyOf(e.werte().pakete().keySet()),
                "gross (Vorgabe 24) liegt ueber 12 - faellt weg");
        assertEquals(6, e.werte().pakete().get("klein").mindestVorlaufStunden());
        assertTrue(e.klagen().stream().anyMatch(k -> k.startsWith(
                "stadtfest.pakete.gross.mindest-vorlauf-stunden ist 24") && k.contains("weg")),
                String.join(" | ", e.klagen()));
        YamlConfiguration offen = new YamlConfiguration();
        offen.loadFromString("stadtfest:\n  vorlauf-stunden: 0\n  pakete:\n    gross:\n"
                + "      preis: 100000\n      minuten: 15\n      mindest-vorlauf-stunden: 100\n");
        Festliste.Ergebnis o = Festliste.ausKonfiguration(offen);
        assertEquals(100, o.werte().pakete().get("gross").mindestVorlaufStunden(),
                "vorlauf 0 = keine Grenze, das Paket bleibt");
        assertEquals(new Festwerte.Paket(100_000L, 15, 24, 24),
                Festwerte.VORGABE.pakete().get("gross"), "[E25] mit 24 Std. Erinnerung");
        assertEquals(48, Festwerte.VORGABE.vorlaufStunden());
    }

    @Test
    @DisplayName("31ua-88 - Anschluss Ankuendigung [E23]: das Plugin gibt dem Festbuch den Haken"
            + " nach der Buchung, ueber die eine Sendestelle der Festansage; nie im Takt")
    void ankuendigungAnschluss() {
        String p = quelle("FreimarkenPlugin.java");
        // [E24] Der Haken ist ein Block mit Fang - die Sendestelle steht darin.
        String haken = "buch.gibNachBuchung(fest -> {";
        // [E25] Erst die Zeilen, dann die Drossel, dann die Sendestelle - [E31] in
        // Festansage.kuendige, das Plugin ruft sie im Haken mit der einen Sendestelle.
        assertTrue(zwischen(p, haken, "ansage.kuendige(fest, buch.werte(), drossel,",
                "getLogger()::info,",
                "zeilen -> Festansage.sende(getServer().getOnlinePlayers(), zeilen,"),
                "der Haken ruft kuendige mit der Sendestelle");
        assertEquals(1, Quellen.zaehle(p, haken));
        assertEquals(1, Quellen.zaehle(p, "ansage.kuendige("));
        assertEquals(0, Quellen.zaehle(p, "drossel.buchung("));
        String a = quelle("Festansage.java");
        assertTrue(zwischen(a, "void kuendige(", "buchung(fest, werte, uhrzeit);",
                "drossel.buchung(fest, werte.ansageAbstandStunden(),", "sende.accept(zeilen);"),
                "Zeilen, Drossel, Senden");
        assertTrue(zwischen(a, "void kuendige(", "sende.accept(zeilen);",
                "drossel.gesendet(fest.id());", "void erinnere("), "DANN gesendet");
        assertEquals(1, Quellen.zaehle(p, "if (drossel.absage(fest)) {"));
        assertEquals(1, Quellen.zaehle(p,
                "Festdrossel drossel = new Festdrossel(uhr::instant, drosselzeiten(),"));
        assertTrue(p.indexOf("Festdrossel drossel = new") < p.indexOf(haken),
                "eine Drossel fuer beide Haken, vor ihnen gebaut");
        assertTrue(zwischen(p, "private void richteFestTaktEin()", "Festansage ansage = new", haken,
                "festTaktLauf = getServer()"), "im Aufbau des Festtakts, vor dem Lauf");
        String b = quelle("Festbuch.java");
        assertEquals(1, Quellen.zaehle(b, "nachBuchung.accept("), "genau eine Stelle ruft ihn");
    }
}
