package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Festablage;
import de.freimarken.kern.Festbuch;
import de.freimarken.kern.Festwerte;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherFeste;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Drossel der Fest-Ansagen [10.12.2026, E25, Pruefer 23]: das Festbuch mit denselben zwei
 * Haken wie im Plugin (Zeilen, Drossel, Sendestelle) - die Sendestelle ist hier die Liste.
 */
@DisplayName("Stadtfest - Drossel der Ansagen (Bahn E25)")
class StadtfestDrosselBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final String UHRZEIT = "10.12. 21:00";

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();
    private final Instant[] uhr = {JETZT};
    private final List<String> an = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    private Freistadtbuch freistaedte;
    private Stadtkasse stadtkasse;
    private SpeicherFeste feste;
    private Festwerte werte;
    private Festbuch buch;
    private Festansage ansage;
    private Festdrossel drossel;

    @BeforeEach
    void aufbauen() {
        stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
        freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(), new SpeicherLager(),
                new SpeicherKasse(10_000_000L), stadtkasse,
                Warpverzeichnis.ausWelten(List.of("kornmark", "freistaedte")),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new SpeicherKosmetik(),
                new Speicherzug());
        feste = new SpeicherFeste();
        werte = werte(6);
        buch = new Festbuch(feste, () -> werte, stadtkasse, new Speicherzug());
        verdrahte();
    }

    /** Werte von der Probe gesetzt: gross 24 Std. Mindestvorlauf und Erinnerung, klein 0. */
    private static Festwerte werte(int abstand) {
        return werte(abstand, 24);
    }

    private static Festwerte werte(int abstand, int grossMindest) {
        Map<String, Festwerte.Paket> pakete = new LinkedHashMap<>();
        pakete.put("klein", new Festwerte.Paket(25_000L, 5, 0, 0));
        pakete.put("gross", new Festwerte.Paket(100_000L, 15, grossMindest, 24));
        return new Festwerte(true, 30, 90, 60, pakete, 48, abstand);
    }

    /** Ein Lauf des Fest-Takts um {@code t}: die Erinnerungen wie im Plugin in {@code an}. */
    private void lauf(Instant t) {
        uhr[0] = t;
        // [E31] Wie das Plugin: Festansage.erinnere (erst nachholen, dann erinnern).
        ansage.erinnere(buch.offene(), buch.werte(), drossel, zeit -> UHRZEIT, protokoll::add,
                protokoll::add,
                zeilen -> zeilen.forEach(z -> an.add(text(z))));
    }

    private static String erinnert(String stadt) {
        return "Erinnerung: In " + stadt + " beginnt am " + UHRZEIT + " ein Stadtfest (gross).";
    }

    /** Wie richteFestTaktEin: eine NEUE Drossel (ein Neustart) fuer beide Haken. */
    private void verdrahte() {
        Festansage ansage = new Festansage(Sprachprobe.spracheAusDemJar());
        Festdrossel drossel = new Festdrossel(() -> uhr[0]);
        this.ansage = ansage;
        this.drossel = drossel;
        // [E31] Der Haken des Plugins: Festansage.kuendige (angesagt erst nach dem Senden).
        buch.gibNachBuchung(fest -> ansage.kuendige(fest, buch.werte(), drossel,
                zeit -> UHRZEIT, protokoll::add, zeilen -> zeilen.forEach(z -> an.add(text(z)))));
        buch.gibNachAbsage(fest -> {
            if (drossel.absage(fest)) {
                ansage.absage(fest, zeit -> UHRZEIT).forEach(z -> an.add(text(z)));
            }
        });
    }

    private static String text(net.kyori.adventure.text.Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    private Parzelle stadt(UUID wer, String name) {
        freistaedte.gruende(WELT, wer, name, 99);
        Parzelle stadt = freistaedte.staedte(WELT).stream()
                .filter(s -> s.gehoert(wer)).findFirst().orElseThrow();
        stadtkasse.einzahlen(stadt, 2_000_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        return stadt;
    }

    /** Bucht 30 Std. (plus Versatz) voraus zur Uhrzeit der Probe; muss gelingen. */
    private Festablage.Fest buche(Parzelle stadt, UUID wer, String paket, int versatzStunden) {
        Festbuch.Antwort a = buch.buche(stadt, wer, paket, WELT, 1, 64, 1,
                uhr[0].plus(Duration.ofHours(30 + versatzStunden)),
                werte.pakete().get(paket).preis(), uhr[0]);
        assertEquals(Festbuch.Bescheid.GEBUCHT, a.bescheid(), String.valueOf(a));
        return a.fest().orElseThrow();
    }

    private void sageAb(Parzelle stadt, UUID wer, Festablage.Fest fest) {
        assertEquals(Festbuch.Bescheid.ABGESAGT, buch.sageAb(stadt, wer, fest.id(), uhr[0])
                .bescheid());
    }

    private static String angekuendigt(String stadt) {
        return "In " + stadt + " ist ein Stadtfest (gross) angekuendigt - Beginn " + UHRZEIT
                + ".";
    }

    private static String abgesagt(String stadt) {
        return "Das Stadtfest (gross) in " + stadt + " am " + UHRZEIT + " faellt aus - es wurde"
                + " abgesagt.";
    }

    @Test
    @DisplayName("31ua-98 - Kreislauf: gross buchen 1 Ansage, absagen 1 Absage-Ansage, sofort neu"
            + " buchen 0 Ansagen und genau 1 Protokollzeile, dieses absagen 0; 1 s vor dem"
            + " Abstand noch still, genau nach 6 Std. wieder 1 [E25]")
    void kreislauf() {
        Parzelle eins = stadt(anna, "annastadt");
        Festablage.Fest erst = buche(eins, anna, "gross", 0);
        assertEquals(List.of(angekuendigt("annastadt")), an);
        sageAb(eins, anna, erst);
        assertEquals(List.of(angekuendigt("annastadt"), abgesagt("annastadt")), an);
        an.clear();
        Festablage.Fest zweit = buche(eins, anna, "gross", 0);
        assertEquals(List.of(), an, "gedrosselt: keine Ansage");
        assertEquals(List.of("Stadtfest-Ansage gedrosselt: annastadt, Fest " + zweit.id()
                + " (gross) - letzte Ansage der Stadt " + JETZT + ", Abstand 6 Std."
                + " (stadtfest.ansage-abstand-stunden). Das Fest bleibt gebucht, nur still."),
                protokoll);
        assertEquals(zweit, buch.naechstes(eins).orElseThrow(), "das Fest bleibt gebucht");
        sageAb(eins, anna, zweit);
        assertEquals(List.of(), an, "nie angesagt - keine Absage-Ansage");
        uhr[0] = JETZT.plus(Duration.ofHours(6)).minusSeconds(1L);
        Festablage.Fest dritt = buche(eins, anna, "gross", 0);
        assertEquals(List.of(), an, "1 s vor dem Abstand: still");
        assertEquals(2, protokoll.size(), String.join(" | ", protokoll));
        sageAb(eins, anna, dritt);
        uhr[0] = JETZT.plus(Duration.ofHours(6));
        buche(eins, anna, "gross", 0);
        assertEquals(List.of(angekuendigt("annastadt")), an, "genau nach dem Abstand: 1");
        assertEquals(2, protokoll.size(), String.join(" | ", protokoll));
    }

    @Test
    @DisplayName("31ua-99 - ansage-abstand-stunden 0: keine Drossel - buchen, absagen, buchen"
            + " gibt zwei Ansagen und eine Absage, keine Protokollzeile [E25]")
    void ohneDrossel() {
        werte = werte(0);
        Parzelle eins = stadt(anna, "annastadt");
        sageAb(eins, anna, buche(eins, anna, "gross", 0));
        buche(eins, anna, "gross", 0);
        assertEquals(List.of(angekuendigt("annastadt"), abgesagt("annastadt"),
                angekuendigt("annastadt")), an);
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31ua-100 - zwei Staedte unabhaengig: die Ansage der einen drosselt die andere"
            + " nicht [E25]")
    void zweiStaedte() {
        Parzelle eins = stadt(anna, "annastadt");
        Parzelle zwei = stadt(bert, "bertstadt");
        buche(eins, anna, "gross", 0);
        buche(zwei, bert, "gross", 2);
        assertEquals(List.of(angekuendigt("annastadt"), angekuendigt("bertstadt")), an);
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31ua-101 - Neustart (neue Drossel): die Absage eines vorher angesagten Fests"
            + " bleibt still, die erste Buchung danach wird angesagt [E25]")
    void neustart() {
        Parzelle eins = stadt(anna, "annastadt");
        Festablage.Fest alt = buche(eins, anna, "gross", 0);
        an.clear();
        verdrahte();
        sageAb(eins, anna, alt);
        assertEquals(List.of(), an, "die neue Drossel kennt das alte Fest nicht");
        buche(eins, anna, "gross", 0);
        assertEquals(List.of(angekuendigt("annastadt")), an);
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31ua-102 - klein bleibt still: keine Ansage, keine Protokollzeile, und die"
            + " Drossel ist danach frei fuer gross [E25]")
    void kleinStill() {
        Parzelle eins = stadt(anna, "annastadt");
        Festablage.Fest klein = buche(eins, anna, "klein", 0);
        sageAb(eins, anna, klein);
        assertEquals(List.of(), an);
        assertEquals(List.of(), protokoll);
        buche(eins, anna, "gross", 0);
        assertEquals(List.of(angekuendigt("annastadt")), an);
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31ua-103 - Festliste: ansage-abstand-stunden gelesen, ohne Schluessel 6, ueber"
            + " 168 Klage und Vorgabe; je Aenderung eine Neuladezeile [E25]")
    void festliste() throws InvalidConfigurationException {
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString("stadtfest:\n  ansage-abstand-stunden: 0\n");
        assertEquals(0, Festliste.ausKonfiguration(datei).werte().ansageAbstandStunden());
        YamlConfiguration ohne = new YamlConfiguration();
        ohne.loadFromString("stadtfest:\n  an: true\n");
        Festliste.Ergebnis o = Festliste.ausKonfiguration(ohne);
        assertEquals(6, o.werte().ansageAbstandStunden());
        assertEquals(6, Festwerte.VORGABE.ansageAbstandStunden());
        assertTrue(o.bericht().stream().anyMatch(z -> z.contains(
                ", Ansagen je Stadt hoechstens alle 6 Std., ")), String.join(" | ", o.bericht()));
        YamlConfiguration zuviel = new YamlConfiguration();
        zuviel.loadFromString("stadtfest:\n  ansage-abstand-stunden: 169\n");
        Festliste.Ergebnis z = Festliste.ausKonfiguration(zuviel);
        assertEquals(6, z.werte().ansageAbstandStunden());
        assertTrue(z.klagen().stream().anyMatch(k -> k.contains(
                "stadtfest.ansage-abstand-stunden")), String.join(" | ", z.klagen()));
        assertEquals(List.of("stadtfest.ansage-abstand-stunden: 6 -> 0"),
                Festliste.neuladezeilen(Festwerte.VORGABE,
                        Festliste.ausKonfiguration(datei).werte()));
    }
    // --- Block 2: die Erinnerung erinnerung-stunden vor Beginn [E25] ---------------------------

    @Test
    @DisplayName("31ua-104 - gross 31 Std. voraus: genau EINE Erinnerung beim Ueberschreiten von 24"
            + " Std. (Bild woertlich), 1 s vorher keine, danach keine mehr; nach der Erinnerung"
            + " absagen gibt die Absage-Ansage [E25]")
    void erinnerung() {
        Parzelle eins = stadt(anna, "annastadt");
        lauf(JETZT);
        Festablage.Fest fest = buche(eins, anna, "gross", 1);
        lauf(JETZT.plusSeconds(5L));
        lauf(JETZT.plus(Duration.ofHours(7)).minusSeconds(1L));
        assertEquals(List.of(angekuendigt("annastadt")), an, "noch keine Erinnerung");
        lauf(JETZT.plus(Duration.ofHours(7)));
        lauf(JETZT.plus(Duration.ofHours(7)).plusSeconds(5L));
        lauf(JETZT.plus(Duration.ofHours(20)));
        assertEquals(List.of(angekuendigt("annastadt"), erinnert("annastadt")), an);
        sageAb(eins, anna, fest);
        assertEquals(List.of(angekuendigt("annastadt"), erinnert("annastadt"),
                abgesagt("annastadt")), an);
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31ua-105 - 20 Std. voraus gebucht (gross ohne Mindestvorlauf): keine Erinnerung,"
            + " auch wenn der vorherige Lauf vor der Erinnerungszeit lag [E25]")
    void zwanzigStunden() {
        werte = werte(6, 0);
        Parzelle eins = stadt(anna, "annastadt");
        lauf(JETZT.minus(Duration.ofHours(5)));
        uhr[0] = JETZT;
        buche(eins, anna, "gross", -10);
        lauf(JETZT);
        lauf(JETZT.plusSeconds(5L));
        assertEquals(List.of(), an, "das Fest war im vorherigen Lauf nicht offen");
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31ua-106 - Neustart: nach der Erinnerung keine zweite; ein Neustart kurz vor"
            + " der Erinnerungszeit holt sie genau einmal [E25]")
    void neustartImFenster() {
        Parzelle eins = stadt(anna, "annastadt");
        lauf(JETZT);
        buche(eins, anna, "gross", 1);
        lauf(JETZT.plusSeconds(5L));
        lauf(JETZT.plus(Duration.ofHours(7)));
        verdrahte();
        lauf(JETZT.plus(Duration.ofHours(7)).plusSeconds(2L));
        lauf(JETZT.plus(Duration.ofHours(7)).plusSeconds(7L));
        assertEquals(List.of(angekuendigt("annastadt"), erinnert("annastadt")), an);
        Parzelle zwei = stadt(bert, "bertstadt");
        an.clear();
        uhr[0] = JETZT.plus(Duration.ofHours(8));
        buche(zwei, bert, "gross", 3);
        verdrahte();
        lauf(JETZT.plus(Duration.ofHours(17)).minusSeconds(3L));
        lauf(JETZT.plus(Duration.ofHours(17)).plusSeconds(2L));
        lauf(JETZT.plus(Duration.ofHours(17)).plusSeconds(7L));
        assertEquals(List.of(angekuendigt("bertstadt"), erinnert("bertstadt")), an);
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31ua-107 - klein (erinnerung-stunden 0): keine Erinnerung; Festliste liest"
            + " erinnerung-stunden, ohne Schluessel gross 24/klein 0, ueber 168 Klage [E25]")
    void kleinOhneErinnerung() throws InvalidConfigurationException {
        Parzelle eins = stadt(anna, "annastadt");
        lauf(JETZT);
        buche(eins, anna, "klein", 0);
        lauf(JETZT.plusSeconds(5L));
        lauf(JETZT.plus(Duration.ofHours(6)));
        lauf(JETZT.plus(Duration.ofHours(7)));
        assertEquals(List.of(), an);
        YamlConfiguration ohne = new YamlConfiguration();
        ohne.loadFromString("stadtfest:\n  pakete:\n    klein:\n      preis: 25000\n"
                + "      minuten: 5\n    gross:\n      preis: 100000\n      minuten: 15\n");
        Festwerte o = Festliste.ausKonfiguration(ohne).werte();
        assertEquals(0, o.pakete().get("klein").erinnerungStunden());
        assertEquals(24, o.pakete().get("gross").erinnerungStunden());
        YamlConfiguration zuviel = new YamlConfiguration();
        zuviel.loadFromString("stadtfest:\n  pakete:\n    gross:\n      preis: 100000\n"
                + "      minuten: 15\n      erinnerung-stunden: 169\n");
        Festliste.Ergebnis z = Festliste.ausKonfiguration(zuviel);
        assertEquals(24, z.werte().pakete().get("gross").erinnerungStunden());
        assertTrue(z.klagen().stream().anyMatch(k -> k.contains(
                "stadtfest.pakete.gross.erinnerung-stunden")), String.join(" | ", z.klagen()));
    }

    @Test
    @DisplayName("31ua-108 - die Erinnerung geht durch die Drossel: gedrosselt still gebucht knapp"
            + " ueber 24 Std. - keine Erinnerung, eine Protokollzeile, Absage still [E25]")
    void erinnerungGedrosselt() {
        Parzelle eins = stadt(anna, "annastadt");
        lauf(JETZT.minusSeconds(5L));
        sageAb(eins, anna, buche(eins, anna, "gross", 0));
        an.clear();
        uhr[0] = JETZT.plusSeconds(1L);
        Festablage.Fest still = buch.buche(eins, anna, "gross", WELT, 1, 64, 1,
                JETZT.plus(Duration.ofHours(24)).plusSeconds(8L), 100_000L, uhr[0]).fest()
                .orElseThrow();
        assertEquals(1, protokoll.size(), "die Buchung ist gedrosselt");
        lauf(JETZT.plusSeconds(2L));
        lauf(JETZT.plusSeconds(9L));
        assertEquals(List.of(), an, "keine Erinnerung an einem gedrosselten Fest");
        assertEquals(2, protokoll.size(), String.join(" | ", protokoll));
        assertTrue(protokoll.get(1).startsWith("Stadtfest-Ansage gedrosselt: annastadt, Fest "
                + still.id() + " (gross)"), protokoll.get(1));
        sageAb(eins, anna, still);
        assertEquals(List.of(), an);
    }

    @Test
    @DisplayName("31ua-109 - Anschluss Erinnerung: im Lauf des Fest-Takts, mit eigenem Fang und"
            + " Typnamen, ueber die eine Sendestelle; dieselbe Drossel wie die Haken [E25]")
    void erinnerungAnschluss() {
        String p = Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        // [E31] Der Lauf steht in Festansage.erinnere; das Plugin ruft ihn im Takt.
        String aufruf = "ansage.erinnere(buch.offene(), buch.werte(), drossel,";
        assertEquals(1, Quellen.zaehle(p, aufruf));
        assertEquals(0, Quellen.zaehle(p, "drossel.erinnerungen("));
        int takt = p.indexOf("festTaktLauf = getServer()");
        int a = p.indexOf(aufruf);
        int fang = p.indexOf("Stadtfest-Erinnerung gestoert", a);
        assertTrue(takt > 0 && a > takt, "im Lauf des Fest-Takts");
        assertTrue(p.indexOf("zeilen -> Festansage.sende(getServer().getOnlinePlayers(), zeilen,",
                a) > a, "ueber die eine Sendestelle");
        assertTrue(fang > a && p.indexOf("getSimpleName()", fang) > fang
                && fang < p.indexOf("kalender.abgleich(", a), "eigener Fang vor dem Kalender");
        assertTrue(p.indexOf("Festdrossel drossel = new") < takt);
    }
}
