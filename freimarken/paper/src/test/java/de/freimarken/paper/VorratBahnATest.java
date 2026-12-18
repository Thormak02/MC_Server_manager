package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherVorrat;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Vorratsart;
import de.freimarken.kern.Vorratsbuch;
import de.freimarken.kern.Vorratskauf;
import de.freimarken.kern.Vorratswerte;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Verbrauchsware im Plugin [10.12.2026, A31, A7 Stufe 2, 31kd-10..]: Leser, /vorrat,
 * Feuerwerkskiste, Menue und die Verdrahtung (Lehre regel-ohne-anschluss).
 */
@DisplayName("Vorrat der Bahn A")
class VorratBahnATest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final Instant T0 = Instant.parse("2026-12-10T12:00:00Z");
    private static final Logger LOG = Logger.getLogger(VorratBahnATest.class.getName());

    private final Sprache sprache = Sprachprobe.spracheAusDemJar();
    private final Goldkasse gold = new Goldkasse(new SpeicherKasse(0L));
    private final Vorratsbuch buch = new Vorratsbuch(new SpeicherVorrat(), () -> T0);
    private final Vorratskauf kauf = new Vorratskauf(buch, gold, new Speicherzug(),
            () -> Vorratswerte.VORGABE, () -> true);
    private final VorratBefehle befehle = new VorratBefehle(() -> kauf, sprache, LOG,
            Set::of, () -> null, () -> T0, wer -> List.of());

    /** Die Vorgabe mit Konfetti AUS - fuer die Zweige einer Ware, die nicht verkauft wird. */
    private static Vorratswerte werteOhneKonfetti() {
        java.util.Map<Vorratsart, Vorratswerte.Ware> waren =
                new java.util.EnumMap<>(Vorratsart.class);
        for (Vorratsart art : Vorratsart.values()) {
            waren.put(art, Vorratswerte.VORGABE.ware(art));
        }
        Vorratswerte.Ware k = waren.get(Vorratsart.KONFETTI);
        waren.put(Vorratsart.KONFETTI, new Vorratswerte.Ware(false, k.preis(), k.ladungen(),
                k.hoechstvorrat()));
        return new Vorratswerte(waren, Vorratswerte.VORGABE.kiste(),
                Vorratswerte.VORGABE.ausruf());
    }

    private Vorratskauf kaufOhneKonfetti() {
        return new Vorratskauf(buch, gold, new Speicherzug(), VorratBahnATest::werteOhneKonfetti,
                () -> true);
    }

    private VorratBefehle befehleOhneKonfetti() {
        return new VorratBefehle(this::kaufOhneKonfetti, sprache, LOG, Set::of, () -> null,
                () -> T0, wer -> List.of());
    }

    private static String text(List<Component> zeilen) {
        StringBuilder b = new StringBuilder();
        zeilen.forEach(z -> b.append(Sprachprobe.nurText(z)).append('\n'));
        return b.toString();
    }

    private static Vorratsliste.Ergebnis lies(String yaml) {
        return Vorratsliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                new StringReader(yaml)));
    }

    @Test
    @DisplayName("31kd-10 Leser: Werte je Art aus der Datei; alle Arten gebaut, Konfetti an gilt"
            + " [A33]; falsche Form klagt; Neuladen nennt jede Aenderung")
    void leser() {
        var e = lies("""
                vorrat:
                  feuerwerkskiste: {an: true, preis: 9, ladungen: 4, hoechstvorrat: 0,
                                    form: star, farben: ["#112233"]}
                  ausruf: {an: true, preis: 2, ladungen: 1, hoechstvorrat: 3}
                  konfetti: {an: true, preis: 1, ladungen: 2, hoechstvorrat: 1}
                """);
        Vorratswerte w = e.werte();
        assertEquals(new Vorratswerte.Ware(true, 9L, 4, 0), w.ware(Vorratsart.FEUERWERKSKISTE));
        // Der Ausruf ist gebaut [A32]: sein an gilt.
        assertEquals(new Vorratswerte.Ware(true, 2L, 1, 3), w.ware(Vorratsart.AUSRUF));
        // Konfetti ist gebaut [A33]: sein an gilt. hoechstvorrat kleiner als eine Packung:
        // Klage, es gilt eine Packung.
        assertEquals(new Vorratswerte.Ware(true, 1L, 2, 2), w.ware(Vorratsart.KONFETTI));
        assertEquals(java.util.EnumSet.allOf(Vorratsart.class), Vorratsliste.GEBAUT);
        assertEquals("star", w.kiste().form());
        assertEquals(List.of("#112233"), w.kiste().farben());
        assertEquals(1, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).startsWith("vorrat.konfetti.hoechstvorrat ist 1"));
        // Ab Werk ist Konfetti an, und ein false in der Datei gilt ohne Klage.
        assertTrue(Vorratswerte.VORGABE.ware(Vorratsart.KONFETTI).an());
        var aus = lies("vorrat:\n  konfetti: {an: false}\n");
        assertFalse(aus.werte().ware(Vorratsart.KONFETTI).an());
        assertEquals(List.of(), aus.klagen());
        var falsch = lies("vorrat:\n  feuerwerkskiste: {form: kugel, preis: -1}\n");
        assertEquals("burst", falsch.werte().kiste().form());
        assertEquals(5L, falsch.werte().ware(Vorratsart.FEUERWERKSKISTE).preis());
        assertEquals(2, falsch.klagen().size(), falsch.klagen().toString());
        List<String> zeilen = Vorratsliste.neuladezeilen(Vorratswerte.VORGABE, w);
        assertTrue(zeilen.contains("vorrat.feuerwerkskiste.preis: 5 -> 9"), zeilen.toString());
        assertTrue(zeilen.contains("vorrat.feuerwerkskiste.hoechstvorrat: 50 -> 0"));
        assertTrue(zeilen.contains("vorrat.feuerwerkskiste.form: burst -> star"));
        assertEquals(List.of(), Vorratsliste.neuladezeilen(w, w));
        // Ohne Abschnitt die Vorgabe.
        assertEquals(Vorratswerte.VORGABE, lies("anderes: 1\n").werte());
    }

    @Test
    @DisplayName("31kd-11 die ausgelieferte config.yml: ohne Klage, Kiste und Ausruf an")
    void ausgeliefert() throws Exception {
        var e = Vorratsliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                Files.newBufferedReader(Path.of("src/main/resources/config.yml"))));
        assertEquals(List.of(), e.klagen());
        assertEquals(Vorratswerte.VORGABE, e.werte());
    }

    @Test
    @DisplayName("31kd-12 Feuerwerk: Ladung 0 -> nichts gezuendet; gesperrter Ort -> Ladung"
            + " bleibt; sonst genau eine Ladung und genau ein Feuerwerk")
    void feuerwerk() {
        List<Kosmetikposten.Feuerwerk> gezuendet = new ArrayList<>();
        String leer = text(befehle.feuerwerk(ANNA, true, gezuendet::add));
        assertTrue(leer.contains("Deine Feuerwerkskiste ist leer"), leer);
        assertEquals(0, gezuendet.size());
        buch.fuegeHinzu(ANNA, Vorratsart.FEUERWERKSKISTE, 2);
        String hier = text(befehle.feuerwerk(ANNA, false, gezuendet::add));
        assertTrue(hier.contains("Hier zuendet kein Feuerwerk"), hier);
        assertEquals(2, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertEquals(0, gezuendet.size());
        String gut = text(befehle.feuerwerk(ANNA, true, gezuendet::add));
        assertTrue(gut.contains("Die Rakete steigt!"), gut);
        assertEquals(1, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertEquals(List.of(Vorratswerte.VORGABE.kiste()), gezuendet);
        // Die Rakete versagt: die Ladung ist verbraucht, eigener Satz.
        String versagt = text(befehle.feuerwerk(ANNA, true, k -> {
            throw new IllegalStateException("Welt weg");
        }));
        assertTrue(versagt.contains("Die Rakete wollte nicht steigen"), versagt);
        assertEquals(0, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
    }

    @Test
    @DisplayName("31kd-13 zwei gleichzeitige Zuendungen bei einer Ladung: genau eine zuendet")
    void zweiGleichzeitig() throws Exception {
        for (int runde = 0; runde < 20; runde++) {
            Vorratsbuch b = new Vorratsbuch(new SpeicherVorrat(), () -> T0);
            b.fuegeHinzu(ANNA, Vorratsart.FEUERWERKSKISTE, 1);
            Vorratskauf k = new Vorratskauf(b, gold, new Speicherzug(),
                    () -> Vorratswerte.VORGABE, () -> true);
            VorratBefehle v = new VorratBefehle(() -> k, sprache, LOG, Set::of, () -> null,
                    () -> T0, wer -> List.of());
            AtomicInteger zuendungen = new AtomicInteger();
            CountDownLatch los = new CountDownLatch(1);
            List<Thread> faeden = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                Thread t = new Thread(() -> {
                    try {
                        los.await();
                    } catch (InterruptedException e) {
                        return;
                    }
                    v.feuerwerk(ANNA, true, kiste -> zuendungen.incrementAndGet());
                });
                faeden.add(t);
                t.start();
            }
            los.countDown();
            for (Thread t : faeden) {
                t.join();
            }
            assertEquals(1, zuendungen.get(), "Runde " + runde);
            assertEquals(0, b.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        }
    }

    @Test
    @DisplayName("31kd-14 /vorrat kaufen: Angebot, Kauf, Hoechstvorrat und Steuerschuld als"
            + " Satz; unbekannte Ware")
    void kaufen() {
        gold.gutschreiben(ANNA, 100L, Buchungsgrund.GOLDKAUF);
        String angebot = text(befehle.frage(ANNA, "feuerwerkskiste"));
        assertTrue(angebot.contains("10 Ladungen fuer")
                && angebot.contains("/vorrat kaufen feuerwerkskiste bestaetigen"), angebot);
        assertEquals(0, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        String gekauft = text(befehle.kaufe(ANNA, "feuerwerkskiste", 5L, -1));
        assertTrue(gekauft.contains("Gekauft: Feuerwerkskiste") && gekauft.contains(
                "Dein Vorrat: 10."), gekauft);
        buch.fuegeHinzu(ANNA, Vorratsart.FEUERWERKSKISTE, 31);
        String voll = text(befehle.kaufe(ANNA, "feuerwerkskiste", 5L, -1));
        assertTrue(voll.contains("du hast 41, hoechstens 50"), voll);
        assertEquals(95L, gold.guthaben(ANNA));
        String neu = text(befehle.kaufe(ANNA, "feuerwerkskiste", 4L, -1));
        assertTrue(neu.contains("hat sich geaendert"), neu);
        String fremd = text(befehle.kaufe(ANNA, "kanone", -1L, -1));
        assertTrue(fremd.contains("Eine Ware namens kanone"), fremd);
        String aus = text(befehleOhneKonfetti().kaufe(ANNA, "konfetti", -1L, -1));
        assertTrue(aus.contains("Konfetti wird gerade nicht verkauft"), aus);
        kauf.gibSteuersperre(new de.freimarken.kern.Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return true;
            }

            @Override
            public boolean stadtGesperrt(de.freimarken.kern.Parzelle stadt) {
                return false;
            }
        });
        String schuld = text(befehle.kaufe(ANNA, "feuerwerkskiste", 5L, -1));
        assertTrue(schuld.contains("Grundsteuerschuld"), schuld);
        assertEquals(95L, gold.guthaben(ANNA));
        assertEquals(41, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertFalse(text(befehle.stand(ANNA)).contains("{"));
    }

    @Test
    @DisplayName("48k-6 Menue: mit Kosmetikseite hat die Startseite den Knopf Meine Kosmetik,"
            + " ohne sie nicht")
    void menueMitKosmetikknopf() {
        Kosmetikmenue meine = new Kosmetikmenue(() -> KosmetikmenueK48Test.haus(
                new de.freimarken.kern.Kosmetikattrappe(), java.util.List.of()), sprache);
        Menuetafel mit = new Vorratmenue(this::kaufOhneKonfetti, sprache, meine,
                wer -> java.util.Optional.empty()).seite(ANNA, Vorratmenue.START)
                .orElseThrow();
        Menuetafel.Eintrag knopf = mit.eintraege().get(mit.eintraege().size() - 1);
        assertEquals(Vorratmenue.FACH_KOSMETIK, knopf.fach());
        assertEquals(new Menuetafel.Ziel.Seite("km:0"), knopf.ziel());
        assertEquals(6, new Vorratmenue(this::kaufOhneKonfetti, sprache)
                .seite(ANNA, Vorratmenue.START).orElseThrow().eintraege().size());
        assertEquals(7, mit.eintraege().size());
    }

    @Test
    @DisplayName("50c-2 Menue: Kosmetikseite ohne Haus - der Knopf fehlt (kein toter Knopf)")
    void menueOhneKosmetikhausKeinKnopf() {
        Kosmetikmenue ohneHaus = new Kosmetikmenue(() -> null, sprache);
        Menuetafel t = new Vorratmenue(this::kaufOhneKonfetti, sprache, ohneHaus,
                wer -> java.util.Optional.empty()).seite(ANNA, Vorratmenue.START)
                .orElseThrow();
        assertEquals(6, t.eintraege().size());
        assertTrue(t.eintraege().stream().noneMatch(e -> e.fach() == Vorratmenue.FACH_KOSMETIK));
    }

    @Test
    @DisplayName("31kd-15 Menue: Startseite je Ware, Ja-Knopf tippt /vorrat mit Preis, Ware aus"
            + " ohne Klick; Feuerwerksknopf tippt /vorrat feuerwerk")
    void menue() {
        Vorratmenue m = new Vorratmenue(this::kaufOhneKonfetti, sprache);
        Menuetafel start = m.seite(ANNA, Vorratmenue.START).orElseThrow();
        assertEquals(6, start.eintraege().size());
        assertEquals(new Menuetafel.Ziel.Seite("vk:feuerwerkskiste"),
                start.eintraege().get(0).ziel());
        assertEquals(new Menuetafel.Ziel.Seite("vk:ausruf"), start.eintraege().get(1).ziel());
        assertEquals(new Menuetafel.Ziel.Nichts(), start.eintraege().get(2).ziel());
        // Ab Werk ist Konfetti im Verkauf [A33].
        assertEquals(new Menuetafel.Ziel.Seite("vk:konfetti"), new Vorratmenue(() -> kauf,
                sprache).seite(ANNA, Vorratmenue.START).orElseThrow().eintraege().get(2).ziel());
        assertEquals("vorrat feuerwerk", start.eintraege().get(3).befehl());
        // Der Ausrufknopf [A32] tippt /vorrat ausruf - der Befehl oeffnet das Fenster.
        assertEquals("vorrat ausruf", start.eintraege().get(4).befehl());
        assertEquals(VorratBefehle.RECHT, start.eintraege().get(4).recht());
        Menuetafel ja = m.seite(ANNA, "vk:feuerwerkskiste").orElseThrow();
        assertEquals("vorrat kaufen feuerwerkskiste bestaetigen 5 10",
                ja.eintraege().get(0).befehl());
        assertEquals(VorratBefehle.RECHT, ja.eintraege().get(0).recht());
        // Eine Ware, die nicht verkauft wird, zeichnet die Startseite.
        assertEquals(VorratSatz.MENUE_WARE_NAME,
                m.seite(ANNA, "vk:konfetti").orElseThrow().eintraege().get(0).name());
        assertTrue(new Vorratmenue(() -> null, sprache).seite(ANNA, "start").isEmpty());
    }

    @Test
    @DisplayName("31kd-16 Quelltext: richteBahnAEin baut den Vorrat, Maria/Speicher, Steuer,"
            + " Menue gemeldet, /vorrat angemeldet; der Ort vor dem Verbrauch")
    void verdrahtung() throws Exception {
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int a = plugin.indexOf("private void richteBahnAEin() {");
        int b = plugin.indexOf("\n    }\n", a);
        assertTrue(plugin.substring(a, b).contains("richteVorratEin();"));
        assertEquals(1, Quellen.zaehle(plugin, "richteVorratEin();"));
        assertEquals(1, Quellen.zaehle(plugin, "new de.freimarken.daten.MariaVorrat(datenbank)"));
        assertEquals(1, Quellen.zaehle(plugin, "new de.freimarken.kern.SpeicherVorrat()"));
        assertEquals(1, Quellen.zaehle(plugin, "vorratskaufNeu.gibSteuersperre(steuerweiche);"));
        assertEquals(1, Quellen.zaehle(plugin, "vorratskauf = vorratskaufNeu;"));
        assertEquals(1, Quellen.zaehle(plugin, "ortsmenues.melde(\"vorrat\", new Vorratmenue("
                + "() -> vorratskauf, sprache,"));
        // K48: die Kosmetikseite hinter demselben Menue, der Standort ueber die EINE Stelle.
        assertEquals(1, Quellen.zaehle(plugin, "new Kosmetikmenue(() -> kosmetikhausFuerAusbau,"
                + " sprache), this::stadtAn)"));
        assertEquals(2, Quellen.zaehle(plugin, "this::stadtAn"));
        assertEquals(1, Quellen.zaehle(plugin, "new VorratBefehle(() -> vorratskauf, sprache,"
                + " getLogger(),"));
        assertEquals(1, Quellen.zaehle(plugin,
                "this::feuerwerkswelten, () -> spurhand, uhr::instant,"));
        // Der Ausruf [A32]: die Strafwache beim Aufruf gelesen, das Fenster gegeben.
        assertEquals(1, Quellen.zaehle(plugin, "wer -> strafwache == null ? List.of()\n"
                + "                                    : strafwache.absageFuerChat(wer,"
                + " Spielername.von(wer)),\n"
                + "                            this::drosselzeiten)\n"
                + "                            .gibFenster(new Dialogeingabe(sprache,"
                + " vorratSpaeter, getLogger()).mitSperre(this::adresssperre),\n"
                + "                                    vorratSpaeter).vorrat(),"));
        assertEquals(1, Quellen.zaehle(plugin,
                "zeilen.addAll(Vorratsliste.neuladezeilen(vorratswerte, vorrat.werte()));"));
        assertEquals(1, Quellen.zaehle(plugin, "vorratswerte = vorrat.werte();"));
        // Kosmetik-Feuerwerk und Kiste fragen DIESELBEN Welten.
        assertEquals(1, Quellen.zaehle(plugin,
                "wirtschaft.werte().muenzhaus().kosmetik().feuerwerk().welten());"));
        String befehl = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/VorratBefehle.java"));
        int ort = befehl.indexOf("if (!erlaubt) {");
        int verbrauch = befehl.indexOf("k.buch().verbrauche(wer, Vorratsart.FEUERWERKSKISTE)");
        assertTrue(ort > 0 && verbrauch > ort, "der Ort muss VOR dem Verbrauch gefragt werden");
        assertEquals(1, Quellen.zaehle(befehl,
                "Effekthand.lage(spieler).erlaubtIn(welten.get())"));
    }

    // --- Der Ausruf [A32] ---------------------------------------------------------------

    private static final UUID BERT = UUID.randomUUID();

    /** Ein /vorrat mit stellbarer Uhr und Stummfrage. */
    private VorratBefehle ausrufer(AtomicReference<Instant> uhr,
                                   java.util.function.Function<UUID, List<Component>> stumm) {
        return new VorratBefehle(() -> kauf, sprache, LOG, Set::of, () -> null, uhr::get,
                stumm);
    }

    @Test
    @DisplayName("31kd-17 Ausruf: genau eine Ladung, eine Zeile an alle mit dem Namen; der"
            + " Text bleibt Klartext")
    void ausrufGut() {
        buch.fuegeHinzu(ANNA, Vorratsart.AUSRUF, 3);
        List<String> anAlle = new ArrayList<>();
        VorratBefehle v = ausrufer(new AtomicReference<>(T0), wer -> List.of());
        String antwort = text(v.ausruf(ANNA, "Anna", "  Frische  <red>Fische</red> ",
                z -> anAlle.add(text(z))));
        assertTrue(antwort.contains("Dein Ausruf ist verkuendet."), antwort);
        assertEquals(List.of("Marktschreier Anna: Frische <red>Fische</red>\n"), anAlle);
        assertEquals(2, buch.ladungen(ANNA, Vorratsart.AUSRUF));
    }

    @Test
    @DisplayName("31kd-18 Ausruf-Abstand serverweit: zu frueh nennt die Restzeit, ohne"
            + " Ladungsverlust; genau an der Grenze geht er")
    void ausrufAbstand() {
        buch.fuegeHinzu(ANNA, Vorratsart.AUSRUF, 3);
        buch.fuegeHinzu(BERT, Vorratsart.AUSRUF, 3);
        AtomicReference<Instant> uhr = new AtomicReference<>(T0);
        List<String> anAlle = new ArrayList<>();
        VorratBefehle v = ausrufer(uhr, wer -> List.of());
        v.ausruf(ANNA, "Anna", "Eins", z -> anAlle.add(text(z)));
        uhr.set(T0.plusSeconds(60));
        String frueh = text(v.ausruf(BERT, "Bert", "Zwei", z -> anAlle.add(text(z))));
        assertTrue(frueh.contains("in 60 Sek."), frueh);
        assertEquals(3, buch.ladungen(BERT, Vorratsart.AUSRUF));
        uhr.set(T0.plusMillis(119_500L));
        String knapp = text(v.ausruf(BERT, "Bert", "Zwei", z -> anAlle.add(text(z))));
        assertTrue(knapp.contains("in 1 Sek."), knapp);
        assertEquals(1, anAlle.size());
        uhr.set(T0.plus(Vorratswerte.VORGABE.ausruf().abstand()));
        String grenze = text(v.ausruf(BERT, "Bert", "Zwei", z -> anAlle.add(text(z))));
        assertTrue(grenze.contains("verkuendet"), grenze);
        assertEquals(2, anAlle.size());
        assertEquals(2, buch.ladungen(BERT, Vorratsart.AUSRUF));
        assertEquals(1L, VorratBefehle.sekundenAufgerundet(Duration.ofMillis(1L)));
        assertEquals(120L, VorratBefehle.sekundenAufgerundet(Duration.ofSeconds(120L)));
    }

    @Test
    @DisplayName("31kd-19 Ausruf stumm: die Absage der Strafwache, keine Ladung weg, nichts an"
            + " alle, und der Abstand bleibt frei")
    void ausrufStumm() {
        buch.fuegeHinzu(ANNA, Vorratsart.AUSRUF, 3);
        buch.fuegeHinzu(BERT, Vorratsart.AUSRUF, 1);
        List<String> anAlle = new ArrayList<>();
        Component absage = Component.text("Du bist stumm geschaltet.");
        VorratBefehle v = ausrufer(new AtomicReference<>(T0),
                wer -> wer.equals(ANNA) ? List.of(absage) : List.of());
        assertEquals(List.of(absage), v.ausruf(ANNA, "Anna", "Hallo",
                z -> anAlle.add(text(z))));
        assertEquals(3, buch.ladungen(ANNA, Vorratsart.AUSRUF));
        assertEquals(List.of(), anAlle);
        // Der Abgewiesene hat den Abstand nicht gesetzt: Bert ruft im selben Augenblick.
        assertTrue(text(v.ausruf(BERT, "Bert", "Hallo", z -> anAlle.add(text(z))))
                .contains("verkuendet"));
        assertEquals(1, anAlle.size());
    }

    @Test
    @DisplayName("31kd-23 Ausruf mit unbrauchbarem Text oder ohne Ladung: keine Ladung weg,"
            + " nichts an alle, Abstand frei")
    void ausrufUnbrauchbar() {
        buch.fuegeHinzu(ANNA, Vorratsart.AUSRUF, 3);
        List<String> anAlle = new ArrayList<>();
        VorratBefehle v = ausrufer(new AtomicReference<>(T0), wer -> List.of());
        for (String falsch : List.of("", "   ", "\u00a0\u00a0", "x".repeat(81),
                "\u00a7cRot", "a\u202eb")) {
            String antwort = text(v.ausruf(ANNA, "Anna", falsch, z -> anAlle.add(text(z))));
            assertTrue(antwort.contains("hoechstens 80 Zeichen - deine Ladung bleibt"),
                    falsch + " -> " + antwort);
        }
        assertEquals(3, buch.ladungen(ANNA, Vorratsart.AUSRUF));
        String leer = text(v.ausruf(BERT, "Bert", "Hallo", z -> anAlle.add(text(z))));
        assertTrue(leer.contains("keinen Ausruf im Vorrat"), leer);
        assertEquals(List.of(), anAlle);
        // Genau 80 Zeichen gehen - und erst jetzt zaehlt der Abstand.
        assertTrue(text(v.ausruf(ANNA, "Anna", "x".repeat(80), z -> anAlle.add(text(z))))
                .contains("verkuendet"));
        assertEquals(2, buch.ladungen(ANNA, Vorratsart.AUSRUF));
    }

    @Test
    @DisplayName("31kd-24 Leser Ausruf: laenge und abstand aus der Datei, Klage ausserhalb des"
            + " Bereichs, Neuladezeilen; das Fenster nimmt dieselbe Laenge")
    void ausrufLeser() {
        var e = lies("vorrat:\n  ausruf: {laenge: 40, abstand: 0}\n");
        assertEquals(new Vorratswerte.Ausruf(40, Duration.ZERO), e.werte().ausruf());
        assertEquals(List.of(), e.klagen());
        assertEquals(List.of("vorrat.ausruf.laenge: 80 -> 40", "vorrat.ausruf.abstand: 120 -> 0"),
                Vorratsliste.neuladezeilen(Vorratswerte.VORGABE, e.werte()));
        var falsch = lies("vorrat:\n  ausruf: {laenge: 0, abstand: 86401}\n");
        assertEquals(Vorratswerte.Ausruf.VORGABE, falsch.werte().ausruf());
        assertEquals(2, falsch.klagen().size(), falsch.klagen().toString());
        Texteingabe fenster = VorratBefehle.ausrufeingabe(40);
        assertEquals(40, fenster.hoechstlaenge());
        assertEquals(Texteingabe.Bescheid.GUT, fenster.pruefe("Hallo Markt").bescheid());
        assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN,
                fenster.pruefe("\u00a7cRot").bescheid());
    }

    @Test
    @DisplayName("31kd-22 Quelltext Ausruf: Text, Strafwache, Abstand, dann die Ladung, dann"
            + " erst der Abstand neu")
    void ausrufReihenfolge() throws Exception {
        String befehl = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/VorratBefehle.java"));
        int a = befehl.indexOf("List<Component> ausruf(UUID wer");
        int text = befehl.indexOf("Klartext.eingabeBrauchbar(text, 1, werte.laenge())", a);
        int stumm = befehl.indexOf("stumm.apply(wer)", a);
        // [A37] Der Abstand fragt Speicher UND Ablage, die Ablage merkt nach der Ladung.
        int lies = befehl.indexOf("ablage.lies(Drosselablage.AUSRUF,", a);
        int abstand = befehl.indexOf("if (letzter != null) {", a);
        int verbrauch = befehl.indexOf("k.buch().verbrauche(wer, Vorratsart.AUSRUF)", a);
        int setzen = befehl.indexOf("letzterAusruf = jetzt;", a);
        int merken = befehl.indexOf("ablage.merke(Drosselablage.AUSRUF, Drosselablage.SERVER,"
                + " jetzt);", a);
        assertTrue(a > 0 && text > a && stumm > text && lies > stumm && abstand > lies
                && verbrauch > abstand && setzen > verbrauch && merken > setzen,
                "Reihenfolge im Ausruf");
        assertEquals(1, Quellen.zaehle(befehl, "ablage.merke("));
        assertEquals(1, Quellen.zaehle(befehl, "ablage.lies("));
        assertEquals(1, Quellen.zaehle(befehl, "letzterAusruf = jetzt;"));
        assertEquals(1, Quellen.zaehle(befehl, "verbrauche(wer, Vorratsart.AUSRUF)"));
    }

    /** Faengt die Warnzeilen von {@link #LOG} - im finally wieder abnehmen. */
    private static java.util.logging.Handler warnfaenger(List<String> warnungen) {
        return new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord r) {
                if (r.getLevel() == java.util.logging.Level.WARNING) {
                    warnungen.add(r.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
    }

    /** Das Chatbild eines Probe-Spielers ohne Farbcodes, eine Zeile je Sendung. */
    private static String chat(Spielerprobe wer) {
        return String.join("\n", wer.chatBild()).replaceAll("&(#[0-9a-f]{6}|[0-9a-fk-or])", "");
    }

    @Test
    @DisplayName("31kd-32 Ausruf ueber den echten Befehl an alle: ein werfender Empfaenger"
            + " zwischen zweien nimmt dem dritten nichts; Warnzeile mit Namen, verkuendet an"
            + " den Rufer, genau eine Ladung")
    void ausrufWerfenderEmpfaenger() throws Exception {
        Serverprobe.einmalSetzen();
        Serverprobe.niemandMehrDa();
        List<String> warnungen = new ArrayList<>();
        java.util.logging.Handler faenger = warnfaenger(warnungen);
        LOG.addHandler(faenger);
        try {
            Spielerprobe anna = new Spielerprobe("Rufa", Spielerprobe.kennungAus(93201),
                    VorratBefehle.RECHT);
            int[] bertVersuche = {0};
            Spielerprobe bert = new Spielerprobe("Wurfbert", Spielerprobe.kennungAus(93202))
                    .mitAntworten(java.util.Map.<String,
                            java.util.function.Function<Object[], Object>>of("sendMessage",
                            w -> {
                                bertVersuche[0]++;
                                throw new IllegalStateException("Verbindung weg");
                            }));
            Spielerprobe dora = new Spielerprobe("Hoerdora", Spielerprobe.kennungAus(93203));
            // Eigene Namen und Kennungen: Serverprobe.nenne bleibt ueber die Probe hinaus
            // stehen, und ein "Anna" hier gaebe anderen Proben eine fremde Kennung.
            // Die Reihenfolge der Anwesenden: der Werfende steht ZWISCHEN den beiden.
            Serverprobe.anmelden(anna, "Rufa");
            Serverprobe.anmelden(bert, "Wurfbert");
            Serverprobe.anmelden(dora, "Hoerdora");
            buch.fuegeHinzu(anna.kennung(), Vorratsart.AUSRUF, 3);
            VorratBefehle v = ausrufer(new AtomicReference<>(T0), wer -> List.of());
            new Befehlsprobe(List.of(v.vorrat())).tippe("vorrat ausruf Frische Fische", anna);
            assertEquals(1, bertVersuche[0], "Bert wurde gefragt");
            assertTrue(chat(dora).contains("Marktschreier Rufa: Frische Fische"), chat(dora));
            String beiAnna = chat(anna);
            assertTrue(beiAnna.contains("Marktschreier Rufa: Frische Fische"), beiAnna);
            assertTrue(beiAnna.contains("Dein Ausruf ist verkuendet."), beiAnna);
            assertEquals(2, buch.ladungen(anna.kennung(), Vorratsart.AUSRUF));
            assertEquals(List.of("Vorrat: Ausruf von Rufa an 2 von 3 Spielern - nicht an Wurfbert"
                    + " (IllegalStateException: Verbindung weg). Er gilt als verkuendet."),
                    warnungen);
        } finally {
            LOG.removeHandler(faenger);
            Serverprobe.niemandMehrDa();
        }
    }

    @Test
    @DisplayName("31kd-33 Ausruf, der niemanden erreicht: eigener Satz, Ladung und Abstand"
            + " verbraucht, Warnzeile mit dem Fehlertyp")
    void ausrufErreichtNiemanden() {
        buch.fuegeHinzu(ANNA, Vorratsart.AUSRUF, 3);
        buch.fuegeHinzu(BERT, Vorratsart.AUSRUF, 3);
        List<String> warnungen = new ArrayList<>();
        java.util.logging.Handler faenger = warnfaenger(warnungen);
        LOG.addHandler(faenger);
        try {
            AtomicReference<Instant> uhr = new AtomicReference<>(T0);
            VorratBefehle v = ausrufer(uhr, wer -> List.of());
            String antwort = text(v.ausruf(ANNA, "Anna", "Hallo", z -> {
                throw new IllegalStateException("alle weg");
            }));
            assertEquals("Dein Ausruf hat niemanden erreicht - die Ladung ist verbraucht, das"
                    + " Team sieht im Protokoll nach.\n", antwort);
            assertEquals(2, buch.ladungen(ANNA, Vorratsart.AUSRUF));
            assertEquals(1, warnungen.size(), warnungen.toString());
            assertTrue(warnungen.get(0).startsWith("Vorrat: Ausruf von Anna (" + ANNA
                    + ") erreichte niemanden - IllegalStateException: alle weg."),
                    warnungen.get(0));
            // Der Abstand zaehlt: Bert ist im selben Augenblick zu frueh und behaelt alles.
            uhr.set(T0.plusSeconds(1));
            assertTrue(text(v.ausruf(BERT, "Bert", "Hallo", z -> { }))
                    .contains("in 119 Sek."));
            assertEquals(3, buch.ladungen(BERT, Vorratsart.AUSRUF));
        } finally {
            LOG.removeHandler(faenger);
        }
    }

    // --- Ladungsbindung und Konfetti [A33] ----------------------------------------------

    /** Die Vorgabe mit einer anderen Ware fuer eine Art. */
    private static Vorratswerte mit(Vorratsart art, Vorratswerte.Ware ware) {
        java.util.Map<Vorratsart, Vorratswerte.Ware> waren =
                new java.util.EnumMap<>(Vorratsart.class);
        for (Vorratsart a : Vorratsart.values()) {
            waren.put(a, a == art ? ware : Vorratswerte.VORGABE.ware(a));
        }
        return new Vorratswerte(waren, Vorratswerte.VORGABE.kiste(),
                Vorratswerte.VORGABE.ausruf());
    }

    @Test
    @DisplayName("31kd-30 Ja-Knopf bindet Preis UND Ladungen: andere Ladungen bei gleichem Preis"
            + " -> neues Angebot, nichts gebucht; ohne Ladungsangabe gelten die Werte")
    void ladungsbindung() {
        gold.gutschreiben(ANNA, 100L, Buchungsgrund.GOLDKAUF);
        AtomicReference<Vorratswerte> werte = new AtomicReference<>(Vorratswerte.VORGABE);
        Vorratskauf k = new Vorratskauf(buch, gold, new Speicherzug(), werte::get, () -> true);
        VorratBefehle v = new VorratBefehle(() -> k, sprache, LOG, Set::of, () -> null,
                () -> T0, wer -> List.of());
        // Gesehen: 10 Ladungen fuer 5. Der Knopf tippt beides.
        Menuetafel ja = new Vorratmenue(() -> k, sprache).seite(ANNA, "vk:feuerwerkskiste")
                .orElseThrow();
        assertEquals("vorrat kaufen feuerwerkskiste bestaetigen 5 10",
                ja.eintraege().get(0).befehl());
        // Neuladen: gleicher Preis, nur 2 Ladungen je Packung.
        werte.set(mit(Vorratsart.FEUERWERKSKISTE, new Vorratswerte.Ware(true, 5L, 2, 50)));
        String neu = text(v.kaufe(ANNA, "feuerwerkskiste", 5L, 10));
        assertTrue(neu.contains("hat sich geaendert, jetzt 2 Ladungen fuer")
                && neu.contains("nichts gebucht"), neu);
        assertEquals(100L, gold.guthaben(ANNA));
        assertEquals(0, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertEquals(Vorratskauf.Bescheid.NEUES_ANGEBOT,
                k.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, 5L, 10).bescheid());
        // Anderer Preis bei gleichen Ladungen: ebenso.
        assertEquals(Vorratskauf.Bescheid.NEUES_ANGEBOT,
                k.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, 4L, 2).bescheid());
        assertEquals(100L, gold.guthaben(ANNA));
        // Das neue Angebot gesehen: es gilt.
        String gut = text(v.kaufe(ANNA, "feuerwerkskiste", 5L, 2));
        assertTrue(gut.contains("Gekauft: Feuerwerkskiste, 2 Ladungen"), gut);
        assertEquals(95L, gold.guthaben(ANNA));
        assertEquals(2, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        // Ohne Ladungsangabe (getippt mit Preis, oder ganz ohne): die geltenden Werte.
        assertEquals(Vorratskauf.Bescheid.GEKAUFT,
                k.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, 5L).bescheid());
        assertEquals(Vorratskauf.Bescheid.GEKAUFT,
                k.kaufe(ANNA, Vorratsart.FEUERWERKSKISTE, -1L, -1).bescheid());
        assertEquals(6, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertEquals(85L, gold.guthaben(ANNA));
    }

    @Test
    @DisplayName("31kd-25 Konfetti: Ladung 0 -> nichts; Schalter aus -> nichts, keine Ladung; Ort"
            + " verboten -> keine Ladung; sonst genau eine Ladung und ein Bild")
    void konfettiWurf() {
        List<String> gezeigt = new ArrayList<>();
        Konfettiwurf wurf = new Konfettiwurf(() -> kauf, Set::of, LOG);
        assertFalse(wurf.wirf(ANNA, true, () -> gezeigt.add("x")), "Ladung 0");
        assertEquals(List.of(), gezeigt);
        assertEquals(0, buch.ladungen(ANNA, Vorratsart.KONFETTI));
        buch.fuegeHinzu(ANNA, Vorratsart.KONFETTI, 3);
        buch.schalte(ANNA, Vorratsart.KONFETTI, false);
        assertFalse(wurf.wirf(ANNA, true, () -> gezeigt.add("x")), "Schalter aus");
        assertEquals(List.of(), gezeigt);
        assertEquals(3, buch.ladungen(ANNA, Vorratsart.KONFETTI));
        buch.schalte(ANNA, Vorratsart.KONFETTI, true);
        assertFalse(wurf.wirf(ANNA, false, () -> gezeigt.add("x")), "Ort verboten");
        assertEquals(List.of(), gezeigt);
        assertEquals(3, buch.ladungen(ANNA, Vorratsart.KONFETTI));
        assertTrue(wurf.wirf(ANNA, true, () -> gezeigt.add("x")));
        assertEquals(List.of("x"), gezeigt);
        assertEquals(2, buch.ladungen(ANNA, Vorratsart.KONFETTI));
        // Das Bild wirft: die Ladung ist verbraucht, nichts geht hinaus.
        assertTrue(wurf.wirf(ANNA, true, () -> {
            throw new IllegalStateException("Welt weg");
        }));
        assertEquals(1, buch.ladungen(ANNA, Vorratsart.KONFETTI));
        // Andere Arten bleiben unberuehrt; ohne Kauf nichts.
        assertEquals(0, buch.ladungen(ANNA, Vorratsart.FEUERWERKSKISTE));
        assertFalse(new Konfettiwurf(() -> null, Set::of, LOG).wirf(ANNA, true,
                () -> gezeigt.add("y")));
        // Der Vorrat wirft: gefangen, nichts gezeigt.
        Vorratsbuch kaputt = new Vorratsbuch(new de.freimarken.kern.Vorratsablage() {
            @Override
            public int gib(UUID traeger, Vorratsart art) {
                throw new IllegalStateException("weg");
            }

            @Override
            public int fuegeHinzu(UUID traeger, Vorratsart art, int l, Instant jetzt) {
                throw new IllegalStateException("weg");
            }

            @Override
            public java.util.OptionalInt fuegeHinzuHoechstens(UUID traeger, Vorratsart art,
                                                              int l, int hoechst,
                                                              Instant jetzt) {
                throw new IllegalStateException("weg");
            }

            @Override
            public boolean verbrauche(UUID traeger, Vorratsart art, Instant jetzt) {
                throw new IllegalStateException("weg");
            }

            @Override
            public boolean schalterAn(UUID traeger, Vorratsart art) {
                throw new IllegalStateException("weg");
            }

            @Override
            public void schalte(UUID traeger, Vorratsart art, boolean an) {
                throw new IllegalStateException("weg");
            }
        }, () -> T0);
        Vorratskauf kk = new Vorratskauf(kaputt, gold, new Speicherzug(),
                () -> Vorratswerte.VORGABE, () -> true);
        assertFalse(new Konfettiwurf(() -> kk, Set::of, LOG).wirf(ANNA, true,
                () -> gezeigt.add("z")));
        assertEquals(List.of("x"), gezeigt);
    }

    @Test
    @DisplayName("31kd-26 /vorrat konfetti an|aus und der Menueknopf: Stand, Schalten, keine"
            + " Ladung beruehrt; der Knopf tippt je nach Stand aus oder an")
    void konfettiSchalter() {
        buch.fuegeHinzu(ANNA, Vorratsart.KONFETTI, 4);
        String stand = text(befehle.konfetti(ANNA, null));
        assertTrue(stand.startsWith("Dein Konfetti ist an:"), stand);
        Vorratmenue m = new Vorratmenue(() -> kauf, sprache);
        Menuetafel.Eintrag knopf = m.seite(ANNA, Vorratmenue.START).orElseThrow()
                .eintraege().get(5);
        assertEquals("vorrat konfetti aus", knopf.befehl());
        assertEquals(VorratBefehle.RECHT, knopf.recht());
        assertEquals(VorratSatz.MENUE_KONFETTI_AN_NAME, knopf.name());
        String aus = text(befehle.konfetti(ANNA, false));
        assertTrue(aus.startsWith("Dein Konfetti ist aus - deine Ladungen bleiben liegen."),
                aus);
        assertFalse(buch.schalterAn(ANNA, Vorratsart.KONFETTI));
        assertTrue(text(befehle.konfetti(ANNA, null)).startsWith("Dein Konfetti ist aus"));
        knopf = m.seite(ANNA, Vorratmenue.START).orElseThrow().eintraege().get(5);
        assertEquals("vorrat konfetti an", knopf.befehl());
        assertEquals(VorratSatz.MENUE_KONFETTI_AUS_NAME, knopf.name());
        assertEquals(4, buch.ladungen(ANNA, Vorratsart.KONFETTI));
        assertTrue(text(befehle.konfetti(ANNA, true)).startsWith("Dein Konfetti ist an:"));
        assertTrue(buch.schalterAn(ANNA, Vorratsart.KONFETTI));
        assertEquals(4, buch.ladungen(ANNA, Vorratsart.KONFETTI));
        assertTrue(text(new VorratBefehle(() -> null, sprache, LOG, Set::of, () -> null,
                () -> T0, wer -> List.of()).konfetti(ANNA, false))
                .contains("nicht erreichbar"));
    }

    @Test
    @DisplayName("31kd-27 Quelltext Konfetti: beide Haken an EINER Stelle verdrahtet; Ort vor"
            + " Schalter vor Verbrauch; die Ortsregel des Feuerwerks")
    void konfettiVerdrahtung() throws Exception {
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        // [A34, Pruefer 33] Die Richtung: im Ziel fuer alle, am Ende der Jagd nur fuer ihn.
        assertEquals(1, Quellen.zaehle(plugin,
                "rennleitung.gibZielhaken(wer -> wirfKonfetti(wer, false));"));
        assertEquals(1, Quellen.zaehle(plugin,
                "jagdwache.gibGeschafftHaken(wer -> wirfKonfetti(wer, true));"));
        assertEquals(1, Quellen.zaehle(plugin, "gibZielhaken("));
        assertEquals(1, Quellen.zaehle(plugin, "gibGeschafftHaken("));
        assertEquals(1, Quellen.zaehle(plugin, "new Konfettiwurf(() -> vorratskauf,"
                + " this::feuerwerkswelten, getLogger()).amZiel(wer,"));
        String wurf = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Konfettiwurf.java"));
        int a = wurf.indexOf("boolean wirf(UUID wer, boolean erlaubt, Runnable zeige) {");
        int ort = wurf.indexOf("if (k == null || !erlaubt) {", a);
        int schalter = wurf.indexOf("k.buch().schalterAn(wer, Vorratsart.KONFETTI)", a);
        int verbrauch = wurf.indexOf("k.buch().verbrauche(wer, Vorratsart.KONFETTI)", a);
        int zeige = wurf.indexOf("zeige.run();", a);
        assertTrue(a > 0 && ort > a && schalter > ort && verbrauch > schalter
                && zeige > verbrauch, "Reihenfolge im Konfetti");
        assertEquals(1, Quellen.zaehle(wurf, "Effekthand.lage(wer).erlaubtIn(welten.get())"));
        assertEquals(1, Quellen.zaehle(wurf, "verbrauche(wer, Vorratsart.KONFETTI)"));
    }

    /**
     * Echter Dispatch (39f): jeder Zweig von /vorrat, den bisher keine Probe durch den
     * Baum getippt hatte, wird getippt - und es wird der Pfad geprueft, den Brigadier
     * gewaehlt hat. Zugesichert ist nur: Zweig erreichbar und wirft nicht.
     */
    @Test
    @DisplayName("39f-vorrat - /vorrat, kaufen, feuerwerk, konfetti, ausruf")
    void zweige39fvorrat() throws Exception {
        Serverprobe.einmalSetzen();
        Serverprobe.niemandMehrDa();
        Spielerprobe anna = new Spielerprobe("Vorrata", Spielerprobe.kennungAus(93291),
                VorratBefehle.RECHT);
        org.bukkit.World welt = Serverprobe.welt("freimarken:altfurt");
        anna.inWelt(welt);
        anna.anOrt(new org.bukkit.Location(welt, 0.5, -60, 0.5));
        VorratBefehle v = ausrufer(new AtomicReference<>(T0), wer -> List.of());
        Befehlsprobe baum = new Befehlsprobe(List.of(v.vorrat()));
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, anna),
                "vorrat", "vorrat",
                "vorrat kaufen", "vorrat kaufen",
                "vorrat kaufen <ware>", "vorrat kaufen ausruf",
                "vorrat kaufen <ware> bestaetigen", "vorrat kaufen ausruf bestaetigen",
                "vorrat kaufen <ware> bestaetigen <preis>",
                "vorrat kaufen ausruf bestaetigen 100",
                "vorrat kaufen <ware> bestaetigen <preis> <ladungen>",
                "vorrat kaufen ausruf bestaetigen 100 1",
                "vorrat feuerwerk", "vorrat feuerwerk",
                "vorrat konfetti", "vorrat konfetti",
                "vorrat konfetti an", "vorrat konfetti an",
                "vorrat konfetti aus", "vorrat konfetti aus",
                "vorrat ausruf", "vorrat ausruf");
    }
}
