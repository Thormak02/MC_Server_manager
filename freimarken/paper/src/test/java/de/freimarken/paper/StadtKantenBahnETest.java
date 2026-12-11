package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Absteckbuch;
import de.freimarken.kern.Art;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Festablage;
import de.freimarken.kern.Festbuch;
import de.freimarken.kern.Festwerte;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Grundstuecksbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherFeste;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.SpeicherWappen;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Wappenbuch;
import de.freimarken.kern.Wappenwerte;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Kanten bei Stadtfest und Stadtwappen [10.12.2026, E31]: (1) ein Wurf beim Senden einer
 * Fest-Ansage markiert nichts als angesagt, der naechste Takt holt sie genau einmal nach;
 * (2) das ungewisse Stadtwappen setzt die Wartesperre der Wappenrolle (Wappensperre, A20);
 * (3) der Text, wenn kein Paket gilt. Die Haken sind die des Plugins (Festansage.kuendige
 * und erinnere), die Sendestelle an alle ist die Liste {@code an} - oder sie wirft.
 * [E32] Dazu der Teilversand (die echte Sendestelle mit Probe-Spielern, einer wirft), der
 * Deckel der Nachholversuche und die Wartezeile des Ratsherrn.
 */
@DisplayName("Stadtfest und Stadtwappen - Kanten (Bahn E31)")
class StadtKantenBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final String ANGEKUENDIGT = "In eins ist ein Stadtfest (gross) angekuendigt"
            + " - Beginn ";
    /** [E32] Die Wartezeile beim Ratsherrn, woertlich als Bild (nicht der Wappenmeister). */
    private static final String RATSHERR_WARTET = "&#d9564dDer Ratsherr prueft noch deine"
            + " letzte Zahlung.&#6e7a82 Versuch es in 1 Sek. wieder - und sieh vorher mit"
            + " /mark muenzhaus verlauf nach.";

    private SpeicherLager lager;
    private Freistadtbuch buch;
    private FreistadtBefehle befehle;
    private Stadtkasse stadtkasse;
    private Spielerprobe anna;
    private final Instant[] uhr = {JETZT};
    private final List<String> an = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    private Festbuch feste;
    private Festwerte werte;
    private Festdrossel drossel;
    private Festansage ansage;
    /** Wirft die Sendestelle an alle? */
    private boolean sendeWirft;
    private int sendeVersuche;
    /** [E32] Gesetzt: die Sendestelle ist die ECHTE (Festansage.sende) an diese Spieler. */
    private List<org.bukkit.entity.Player> empfaenger;
    /** [E32] Die Warnzeilen (Teilversand und aufgegebene Nachholung). */
    private final List<String> klage = new ArrayList<>();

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
                Logger.getLogger("StadtKantenBahnETest"));
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN)
                .inWelt(Serverprobe.welt(WELT));
        // Werte von der Probe gesetzt: gross 24 Std. Mindestvorlauf, 2 Std. Erinnerung,
        // klein ohne beides, Drossel 6 Std.
        Map<String, Festwerte.Paket> pakete = new LinkedHashMap<>();
        pakete.put("klein", new Festwerte.Paket(25_000L, 5, 0, 0));
        pakete.put("gross", new Festwerte.Paket(100_000L, 15, 24, 2));
        werte = new Festwerte(true, 30, 90, 60, pakete, 48, 6);
        feste = new Festbuch(new SpeicherFeste(), () -> werte, stadtkasse, new Speicherzug());
        ansage = new Festansage(Sprachprobe.spracheAusDemJar());
        drossel = new Festdrossel(() -> uhr[0]);
        // Der Haken des Plugins (richteFestTaktEin), nur die Sendestelle ist die Probe.
        feste.gibNachBuchung(fest -> ansage.kuendige(fest, feste.werte(), drossel,
                Instant::toString, protokoll::add, this::sende));
        feste.gibNachAbsage(fest -> {
            if (drossel.absage(fest)) {
                ansage.absage(fest, Instant::toString).forEach(z -> an.add(text(z)));
            }
        });
    }

    /** Die Sendestelle an alle - wirft, wenn die Probe es sagt (zaehlt VOR dem Wurf). */
    private void sende(List<Component> zeilen) {
        sendeVersuche++;
        if (sendeWirft) {
            throw new IllegalStateException("Sendestelle kaputt");
        }
        if (empfaenger != null) {
            Festansage.sende(empfaenger, zeilen, klage::add);
            return;
        }
        zeilen.forEach(z -> an.add(text(z)));
    }

    /** Ein Lauf des Fest-Takts um {@code t}, wie im Plugin. */
    private void takt(Instant t) {
        uhr[0] = t;
        ansage.erinnere(feste.offene(), feste.werte(), drossel, Instant::toString,
                protokoll::add, klage::add, this::sende);
    }

    /** [E32] Ein Probe-Spieler, dessen sendMessage wirft - gezaehlt VOR dem Wurf. */
    private static Spielerprobe werfend(String name, int nr, int[] versuche) {
        return new Spielerprobe(name, Spielerprobe.kennungAus(nr)).mitAntworten(
                Map.<String, java.util.function.Function<Object[], Object>>of("sendMessage",
                        w -> {
                            versuche[0]++;
                            throw new IllegalStateException("Verbindung weg");
                        }));
    }

    /** [E32] Dieselben Werte wie die Probe, nur mit diesem Nachhol-Deckel. */
    private void deckel(int versuche) {
        werte = new Festwerte(true, 30, 90, 60, werte.pakete(), 48, 6,
                Festwerte.BEGINN_STUNDEN_VORGABE, versuche);
    }

    private static String text(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    private Parzelle gruende(String name) throws CommandSyntaxException {
        new Befehlsprobe(List.of(befehle.freistadt())).tippe(
                "freistadt gruenden " + name + " bestaetigen", anna);
        return lager.besitzIn(WELT, Art.FREISTADT).stream()
                .filter(s -> s.name().equals(name)).findFirst().orElseThrow(
                        () -> new AssertionError("nicht gegruendet: " + anna.chatBild()));
    }

    /** Anna auf dem Festplatz, Kasse 1.000.000, dazu die Menuefigur. */
    private Figurenliste.Figur platz(Parzelle eins) {
        stadtkasse.einzahlen(eins, 1_000_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        int x = buch.plan().feldMitte(eins.x()) + 2;
        int z = buch.plan().feldMitte(eins.z());
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT), x, 64, z));
        anna.vergessen();
        return Stadtmenue.figur(eins, buch.plan(), "freistaedte", Ratsherrliste.Werte.VORGABE,
                de.freimarken.kern.Ratsherrablage.Ratsherrort.VORGABE).orElseThrow();
    }

    /** Anna bucht ueber die Tat-Seite des echten Stadtmenues; muss gelingen. */
    private Festablage.Fest buche(Stadtmenue menue, Figurenliste.Figur f, Parzelle s,
                                  String paket, int stunden) {
        long preis = feste.werte().pakete().get(paket).preis();
        long beginn = uhr[0].plus(Duration.ofHours(stunden)).toEpochMilli();
        assertNull(menue.seite(anna.spieler(), f, Stadtmenue.TU_FEST + paket + ":" + beginn
                + ":" + preis), "die Tat schliesst das Menue");
        return feste.naechstes(s).orElseThrow(
                () -> new AssertionError("nicht gebucht: " + anna.chatBild()));
    }

    private Stadtmenue festmenue() {
        Stadtmenue menue = new Stadtmenue(() -> befehle, Sprachprobe.spracheAusDemJar());
        menue.gibFest(() -> feste, () -> uhr[0], Instant::toString);
        menue.gibFestDrossel(drossel::gedrosselt);
        return menue;
    }

    @Test
    @DisplayName("31ua-142 - die Ankuendigung wirft beim Senden: nicht angesagt, kein Hinweis,"
            + " der naechste Takt holt sie GENAU EINMAL nach; danach hoeren alle die Absage")
    void ankuendigungWirft() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Figurenliste.Figur f = platz(eins);
        Stadtmenue menue = festmenue();
        sendeWirft = true;
        Festablage.Fest fest = buche(menue, f, eins, "gross", 30);
        assertEquals(1, sendeVersuche, "die Sendestelle wurde gefragt (und warf)");
        assertEquals(List.of(), an);
        assertFalse(drossel.angesagt(fest.id()), "der Wurf markiert NICHT als angesagt");
        assertFalse(drossel.gedrosselt(fest.id()), "und nicht als gedrosselt");
        List<String> chat = anna.chatBild();
        assertEquals(1, chat.size(), "nur der Buchungssatz, kein Hinweis: " + chat);
        sendeWirft = false;
        takt(JETZT.plus(Duration.ofSeconds(5)));
        assertEquals(List.of(ANGEKUENDIGT + fest.beginn() + "."), an, "genau einmal nachgeholt");
        assertTrue(drossel.angesagt(fest.id()), "jetzt angesagt");
        takt(JETZT.plus(Duration.ofSeconds(10)));
        takt(JETZT.plus(Duration.ofSeconds(15)));
        assertEquals(1, an.size(), "keine Doppelansage: " + an);
        assertEquals(List.of(), protokoll, "keine Drosselzeile - die Freigabe galt");
        an.clear();
        assertEquals(Festbuch.Bescheid.ABGESAGT, feste.sageAb(eins, anna.kennung(), fest.id(),
                uhr[0]).bescheid());
        assertEquals(1, an.size(), "die Absage hoeren alle: " + an);
    }

    @Test
    @DisplayName("31ua-143 - Gegenrichtung: ohne Wurf genau EINE Ansage, nichts nachzuholen;"
            + " wirft es und wird abgesagt, bleibt die Absage still und nichts kommt nach")
    void ohneWurfUndAbgesagt() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Figurenliste.Figur f = platz(eins);
        Stadtmenue menue = festmenue();
        Festablage.Fest erstes = buche(menue, f, eins, "gross", 30);
        assertEquals(List.of(ANGEKUENDIGT + erstes.beginn() + "."), an);
        assertTrue(drossel.angesagt(erstes.id()));
        takt(JETZT.plus(Duration.ofSeconds(5)));
        assertEquals(1, an.size(), "nichts nachzuholen: " + an);
        assertEquals(Festbuch.Bescheid.ABGESAGT, feste.sageAb(eins, anna.kennung(),
                erstes.id(), uhr[0]).bescheid());
        an.clear();
        // Die Drossel ist danach belegt (6 Std.): ein zweites gross waere gedrosselt - also
        // eine neue Probe-Drossel ohne Vorgeschichte, derselbe Haken.
        drossel = new Festdrossel(() -> uhr[0]);
        sendeWirft = true;
        Festablage.Fest zweites = buche(menue, f, eins, "gross", 31);
        assertEquals(List.of(), an);
        assertEquals(Festbuch.Bescheid.ABGESAGT, feste.sageAb(eins, anna.kennung(),
                zweites.id(), uhr[0]).bescheid());
        assertEquals(List.of(), an, "nie angesagt - die Absage bleibt still");
        sendeWirft = false;
        takt(JETZT.plus(Duration.ofSeconds(10)));
        assertEquals(List.of(), an, "abgesagt: nichts nachzuholen");
    }

    @Test
    @DisplayName("31ua-144 - die Erinnerung wirft beim Senden: nicht verloren, der naechste"
            + " Takt sendet die ERINNERUNG genau einmal")
    void erinnerungWirft() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Figurenliste.Figur f = platz(eins);
        Festablage.Fest fest = buche(festmenue(), f, eins, "gross", 30);
        assertEquals(1, an.size(), "die Ankuendigung ging hinaus");
        an.clear();
        takt(JETZT.plus(Duration.ofMinutes(1)));
        assertEquals(List.of(), an, "der erste Lauf merkt nur");
        Instant zeitpunkt = fest.beginn().minus(Duration.ofHours(2));
        sendeWirft = true;
        assertThrows(IllegalStateException.class, () -> takt(zeitpunkt.plusSeconds(1)),
                "der Wurf geht an den Fang des Plugins");
        assertEquals(List.of(), an);
        sendeWirft = false;
        takt(zeitpunkt.plusSeconds(6));
        assertEquals(List.of("Erinnerung: In eins beginnt am " + fest.beginn()
                + " ein Stadtfest (gross)."), an, "die Erinnerung, nicht die Ankuendigung");
        takt(zeitpunkt.plusSeconds(11));
        takt(zeitpunkt.plusSeconds(16));
        assertEquals(1, an.size(), "keine Doppelansage: " + an);
    }

    @Test
    @DisplayName("31ua-145 - Quelltext: angesagt nur in gesendet, kuendige sendet VOR gesendet,"
            + " erinnere holt VOR den Erinnerungen nach")
    void quelltext() {
        String d = quelle("Festdrossel.java");
        assertEquals(1, Quellen.zaehle(d, "angesagt.add("), "eine Stelle macht angesagt");
        assertEquals(1, Quellen.zaehle(d, "angesagt.add(id);"));
        assertTrue(d.indexOf("synchronized void gesendet(long id)") < d.indexOf("angesagt.add("));
        String a = quelle("Festansage.java");
        int k = a.indexOf("void kuendige(");
        int e = a.indexOf("void erinnere(");
        assertTrue(k > 0 && e > k);
        assertTrue(a.indexOf("sende.accept(zeilen);", k) < a.indexOf("drossel.gesendet(", k),
                "erst senden, dann gesendet");
        assertTrue(a.indexOf("drossel.nachzuholen(", e) < a.indexOf("drossel.erinnerungen(", e),
                "erst nachholen, dann erinnern");
        assertEquals(3, Quellen.zaehle(a, "drossel.gesendet("));
    }

    // --- (3) Kein Paket ---------------------------------------------------------------

    @Test
    @DisplayName("31ua-146 - kein Paket gilt: 'es gilt kein Paket - so ist kein Stadtfest"
            + " buchbar', im Fehlt-Bericht wie in der Abschnitt-Klage; nie 'keine Pakete'")
    void keinPaket() {
        assertEquals("kein Paket - so ist kein Stadtfest buchbar", Festliste.namen(Map.of()));
        assertEquals("klein", Festliste.namen(Map.of("klein", werte.pakete().get("klein"))));
        assertEquals("klein und gross", Festliste.namen(werte.pakete()));
        assertTrue(Wirtschaftsliste.fehltText(Festliste.PFAD_PAKETE, Festliste.namen(Map.of()))
                .startsWith("stadtfest.pakete steht nicht in deiner config.yml - es gilt kein"
                        + " Paket - so ist kein Stadtfest buchbar. Eine vorhandene Datei"));
        String l = quelle("Festliste.java");
        assertEquals(0, Quellen.zaehle(l, "keine Pakete"));
        assertEquals(1, Quellen.zaehle(l, "(vorgabe.size() > 1 ? \"gelten \" : \"gilt \")"),
                "null und ein Paket: gilt");
    }

    // --- (2) Stadtwappen: Wartesperre nach ungewisser Zahlung ---------------------------

    @Test
    @DisplayName("31ua-147 - Stadtwappen ungewiss: EINE Protokollzeile der Wappensperre, dann"
            + " WARTE vor Ja-Seite und Tat, keine zweite Abbuchung; nach Ablauf wieder kaufbar")
    void stadtwappenUngewiss() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Figurenliste.Figur f = platz(eins);
        boolean[] goldWirft = {false};
        List<String> versuche = new ArrayList<>();
        Goldkasse gold = new Goldkasse(SchmiedWappenBahnATest.kasse(new SpeicherKasse(0L),
                () -> goldWirft[0], versuche));
        gold.gutschreiben(anna.kennung(), 1_000L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        SpeicherWappen ablage = new SpeicherWappen();
        Wappenwerte ww = new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L);
        Wappenbuch rolle = new Wappenbuch(ablage, gold, () -> ww, () -> JETZT);
        long[] ms = {0L};
        List<String> klagen = new ArrayList<>();
        Stadtmenue menue = new Stadtmenue(() -> befehle, Sprachprobe.spracheAusDemJar());
        menue.gibWappen(rolle, wert -> wert + " GM", kasse -> { }, klagen::add,
                new Wappensperre(() -> ms[0], klagen::add));
        assertEquals(Wappenbuch.Bescheid.ENTWURF, rolle.grund(anna.kennung(), "red"));
        assertNotNull(menue.seite(anna.spieler(), f, Stadtmenue.WAPPEN), "die Ja-Seite");
        long preis = rolle.trageEinFuerStadt(anna.kennung(), eins.kasse(), -1L).preis();
        assertTrue(preis > 0L);
        goldWirft[0] = true;
        anna.vergessen();
        assertNull(menue.seite(anna.spieler(), f, Stadtmenue.TU_WAPPEN + preis));
        assertEquals(1, versuche.size(), "ein Abbuchversuch");
        assertTrue(String.join("", anna.chatBild()).contains("vielleicht gebucht"),
                String.join(" | ", anna.chatBild()));
        assertEquals(List.of("Wappenrolle: Stadtwappen eins (Kasse " + eins.kasse() + ", "
                + preis + " Goldmark, WAPPEN) - das Bild liegt bei der Stadt, fuer "
                + anna.kennung() + " - ungewiss, ob abgebucht ist (Ungewiss); 60 s gesperrt"),
                klagen, "EINE Zeile, von der Wappensperre");
        goldWirft[0] = false;
        // Ein ANDERER Entwurf waere ein neuer Kauf - auch der wartet.
        assertEquals(Wappenbuch.Bescheid.ENTWURF, rolle.grund(anna.kennung(), "blue"));
        long neu = rolle.trageEinFuerStadt(anna.kennung(), eins.kasse(), -1L).preis();
        ms[0] = 59_001L;
        anna.vergessen();
        assertNull(menue.seite(anna.spieler(), f, Stadtmenue.WAPPEN), "keine Ja-Seite");
        assertTrue(String.join("", anna.chatBild()).contains(RATSHERR_WARTET),
                String.join(" | ", anna.chatBild()));
        anna.vergessen();
        assertNull(menue.seite(anna.spieler(), f, Stadtmenue.TU_WAPPEN + neu),
                "eine alte Ja-Seite");
        assertTrue(String.join("", anna.chatBild()).contains(RATSHERR_WARTET),
                String.join(" | ", anna.chatBild()));
        assertEquals(1, versuche.size(), "keine zweite Abbuchung waehrend der Sperre");
        ms[0] = 60_000L;
        assertNotNull(menue.seite(anna.spieler(), f, Stadtmenue.WAPPEN), "frei: die Ja-Seite");
        anna.vergessen();
        assertNull(menue.seite(anna.spieler(), f, Stadtmenue.TU_WAPPEN + neu));
        assertEquals(2, versuche.size(), "nach Ablauf genau eine Buchung: " + versuche);
        assertEquals(1, klagen.size(), "keine weitere Protokollzeile: " + klagen);
    }

    @Test
    @DisplayName("31ua-148 - Anschluss Stadtwappen: das Plugin gibt dem Stadtmenue eine"
            + " Wappensperre, das Menue fragt sie vor Ja-Seite und Tat; keine eigene Klage mehr")
    void stadtwappenAnschluss() {
        String p = quelle("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(p, "getLogger()::warning, new Wappensperre(uhr::millis,"
                + " getLogger()::warning));"));
        String m = quelle("Stadtmenue.java");
        assertEquals(2, Quellen.zaehle(m, "if (wappenWartet(wer)) {"));
        assertEquals(1, Quellen.zaehle(m, "wappensperre.ungewiss("));
        assertEquals(1, Quellen.zaehle(m, "wappensperre.rest("));
        assertEquals(0, Quellen.zaehle(m, "\"): Zahlung von \""), "die alte eigene Klage");
    }

    // --- [E32] (a) Teilversand, (b) Deckel der Nachholversuche --------------------------

    @Test
    @DisplayName("31ua-150 - Teilversand: wirft es bei EINEM Spieler, hoeren die anderen die"
            + " Ankuendigung genau einmal, sie gilt als gesendet, EINE Warnzeile, nichts nachgeholt")
    void teilversand() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Figurenliste.Figur f = platz(eins);
        int[] bertVersuche = {0};
        Spielerprobe hanna = new Spielerprobe("Hanna", Spielerprobe.kennungAus(11));
        Spielerprobe bert = werfend("Bert", 12, bertVersuche);
        Spielerprobe carl = new Spielerprobe("Carl", Spielerprobe.kennungAus(13));
        empfaenger = List.of(hanna.spieler(), bert.spieler(), carl.spieler());
        Festablage.Fest fest = buche(festmenue(), f, eins, "gross", 30);
        assertEquals(1, bertVersuche[0], "Bert wurde versucht (und warf)");
        assertEquals(1, hanna.chatBild().size(), "Hanna: " + hanna.chatBild());
        assertEquals(1, carl.chatBild().size(), "Carl hinter dem Wurf: " + carl.chatBild());
        assertTrue(carl.chatBild().get(0).contains("angekuendigt"), carl.chatBild().get(0));
        assertTrue(drossel.angesagt(fest.id()), "einer bekam sie: gesendet");
        assertEquals(List.of("Stadtfest-Ansage an 2 von 3 Spielern - nicht an Bert"
                + " (IllegalStateException: Verbindung weg). Sie gilt als gesendet und wird"
                + " nicht nachgeholt."), klage);
        takt(JETZT.plus(Duration.ofSeconds(5)));
        takt(JETZT.plus(Duration.ofSeconds(10)));
        assertEquals(1, hanna.chatBild().size(), "kein Doppel bei Hanna");
        assertEquals(1, carl.chatBild().size(), "kein Doppel bei Carl");
        assertEquals(1, bertVersuche[0], "nichts nachgeholt");
        assertEquals(1, klage.size(), "keine weitere Warnzeile: " + klage);
    }

    @Test
    @DisplayName("31ua-151 - Gegenrichtungen: niemand online = gesendet; werfen ALLE, ist sie"
            + " nicht gesendet, ohne Warnzeile, und der naechste Takt holt sie nach")
    void alleWerfenOderLeer() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Figurenliste.Figur f = platz(eins);
        Stadtmenue menue = festmenue();
        empfaenger = List.of();
        Festablage.Fest erstes = buche(menue, f, eins, "gross", 30);
        assertTrue(drossel.angesagt(erstes.id()), "niemand online: erledigt wie bisher");
        assertEquals(Festbuch.Bescheid.ABGESAGT, feste.sageAb(eins, anna.kennung(),
                erstes.id(), uhr[0]).bescheid());
        drossel = new Festdrossel(() -> uhr[0]);
        int[] bertVersuche = {0};
        int[] doraVersuche = {0};
        empfaenger = List.of(werfend("Bert", 12, bertVersuche).spieler(),
                werfend("Dora", 14, doraVersuche).spieler());
        Festablage.Fest zweites = buche(menue, f, eins, "gross", 31);
        assertEquals(1, bertVersuche[0]);
        assertEquals(1, doraVersuche[0], "auch nach dem ersten Wurf versucht");
        assertFalse(drossel.angesagt(zweites.id()), "niemand bekam sie");
        assertEquals(List.of(), klage, "der Wurf geht weiter, keine Teilzeile");
        Spielerprobe hanna = new Spielerprobe("Hanna", Spielerprobe.kennungAus(11));
        empfaenger = List.of(hanna.spieler());
        takt(JETZT.plus(Duration.ofSeconds(5)));
        assertEquals(1, hanna.chatBild().size(), "nachgeholt: " + hanna.chatBild());
        assertTrue(drossel.angesagt(zweites.id()));
    }

    @Test
    @DisplayName("31ua-152 - Deckel 2: nach dem 1. Fehlversuch weiter, beim 2. EINE Warnzeile"
            + " und kein Wurf; danach kein Versuch und keine Zeile mehr")
    void deckelZwei() throws CommandSyntaxException {
        deckel(2);
        Parzelle eins = gruende("eins");
        Figurenliste.Figur f = platz(eins);
        sendeWirft = true;
        Festablage.Fest fest = buche(festmenue(), f, eins, "gross", 30);
        assertEquals(1, sendeVersuche);
        assertThrows(IllegalStateException.class,
                () -> takt(JETZT.plus(Duration.ofSeconds(5))), "1. Nachholversuch: Wurf");
        assertEquals(2, sendeVersuche);
        assertEquals(List.of(), klage, "unter dem Deckel noch keine Aufgabe");
        takt(JETZT.plus(Duration.ofSeconds(10)));
        assertEquals(3, sendeVersuche);
        assertEquals(List.of("Stadtfest-Ansage aufgegeben: eins, Fest " + fest.id()
                + " (gross) - 2 Nachholversuche warfen, zuletzt IllegalStateException:"
                + " Sendestelle kaputt (stadtfest.nachhol-versuche 2). Das Fest bleibt"
                + " gebucht, nur still."), klage);
        for (int s = 15; s <= 30; s += 5) {
            takt(JETZT.plus(Duration.ofSeconds(s)));
        }
        assertEquals(3, sendeVersuche, "kein Versuch mehr");
        assertEquals(1, klage.size(), "EINE Zeile statt alle 5 s: " + klage);
        sendeWirft = false;
        takt(JETZT.plus(Duration.ofSeconds(35)));
        assertEquals(List.of(), an, "aufgegeben bleibt aufgegeben");
        assertFalse(drossel.angesagt(fest.id()));
    }

    @Test
    @DisplayName("31ua-153 - Deckel 0: kein Deckel - fuenf Takte, fuenf Versuche, keine Aufgabe;"
            + " dann genau einmal gesendet")
    void deckelNull() throws CommandSyntaxException {
        deckel(0);
        Parzelle eins = gruende("eins");
        Figurenliste.Figur f = platz(eins);
        sendeWirft = true;
        Festablage.Fest fest = buche(festmenue(), f, eins, "gross", 30);
        for (int s = 5; s <= 25; s += 5) {
            Instant t = JETZT.plus(Duration.ofSeconds(s));
            assertThrows(IllegalStateException.class, () -> takt(t));
        }
        assertEquals(6, sendeVersuche);
        assertEquals(List.of(), klage);
        sendeWirft = false;
        takt(JETZT.plus(Duration.ofSeconds(30)));
        assertEquals(List.of(ANGEKUENDIGT + fest.beginn() + "."), an);
    }

    @Test
    @DisplayName("31ua-154 - [E33] zwei ausstehende Feste: JEDES hat seinen Fang - der Wurf beim"
            + " ersten nimmt dem zweiten den Takt nicht; je Fest gezaehlt, am Deckel heraus")
    void zweiAusstehende() {
        deckel(2);
        Instant beginn = JETZT.plus(Duration.ofHours(30));
        Festablage.Fest a = new Festablage.Fest(1L, Spielerprobe.kennungAus(21), "aach",
                "gross", 1L, WELT, 0, 64, 0, beginn, beginn.plusSeconds(900), "geplant");
        Festablage.Fest b = new Festablage.Fest(2L, Spielerprobe.kennungAus(22), "bonn",
                "gross", 1L, WELT, 0, 64, 0, beginn, beginn.plusSeconds(900), "geplant");
        assertTrue(drossel.buchung(a, 0, protokoll::add));
        assertTrue(drossel.buchung(b, 0, protokoll::add));
        List<String> versucht = new ArrayList<>();
        boolean[] bWirft = {true};
        java.util.function.Consumer<List<Component>> wirft = zeilen -> {
            boolean istA = text(zeilen.get(0)).contains("aach");
            versucht.add(istA ? "a" : "b");
            if (istA || bWirft[0]) {
                throw new IllegalStateException("kaputt " + (istA ? "a" : "b"));
            }
        };
        List<Festablage.Fest> offen = List.of(a, b);
        IllegalStateException w = assertThrows(IllegalStateException.class,
                () -> ansage.erinnere(offen, werte, drossel, Instant::toString, protokoll::add,
                        klage::add, wirft));
        assertEquals(List.of("a", "b"), versucht, "b auch nach dem Wurf bei a versucht");
        assertEquals("kaputt a", w.getMessage(), "der erste Wurf geht weiter");
        assertEquals(1, w.getSuppressed().length, "der zweite haengt daran");
        bWirft[0] = false;
        ansage.erinnere(offen, werte, drossel, Instant::toString, protokoll::add, klage::add,
                wirft);
        assertEquals(List.of("a", "b", "a", "b"), versucht, "a am Deckel, b heil");
        assertTrue(drossel.angesagt(b.id()), "b gesendet");
        assertFalse(drossel.angesagt(a.id()));
        assertEquals(1, klage.size(), "nur a aufgegeben: " + klage);
        assertTrue(klage.get(0).startsWith("Stadtfest-Ansage aufgegeben: aach, Fest 1 "));
        ansage.erinnere(offen, werte, drossel, Instant::toString, protokoll::add, klage::add,
                wirft);
        assertEquals(4, versucht.size(), "a ist aus ausstehend, b erledigt: " + versucht);
        assertEquals(1, klage.size());
    }

    @Test
    @DisplayName("31ua-156 - [E33] die Erinnerungen laufen IMMER: wirft das Nachholen (ohne"
            + " Deckel), geht die faellige Erinnerung einer anderen Stadt trotzdem hinaus; eine"
            + " werfende Erinnerung nimmt der naechsten nichts")
    void erinnerungTrotzNachholwurf() {
        deckel(0);
        Instant beginn = JETZT.plus(Duration.ofHours(30));
        Festablage.Fest a = new Festablage.Fest(1L, Spielerprobe.kennungAus(21), "aach",
                "gross", 1L, WELT, 0, 64, 0, beginn, beginn.plusSeconds(900), "geplant");
        Instant bald = JETZT.plus(Duration.ofHours(3));
        Festablage.Fest c = new Festablage.Fest(3L, Spielerprobe.kennungAus(23), "coeln",
                "gross", 1L, WELT, 0, 64, 0, bald, bald.plusSeconds(900), "geplant");
        Festablage.Fest b = new Festablage.Fest(2L, Spielerprobe.kennungAus(22), "bonn",
                "gross", 1L, WELT, 0, 64, 0, bald, bald.plusSeconds(900), "geplant");
        assertTrue(drossel.buchung(a, 0, protokoll::add));
        List<String> gesendet = new ArrayList<>();
        java.util.function.Consumer<List<Component>> sendeHier = zeilen -> {
            String t = text(zeilen.get(0));
            if (t.contains("aach") || t.contains("coeln")) {
                throw new IllegalStateException("kaputt");
            }
            gesendet.add(t);
        };
        List<Festablage.Fest> offen = List.of(a, c, b);
        assertThrows(IllegalStateException.class, () -> ansage.erinnere(offen, werte, drossel,
                Instant::toString, protokoll::add, klage::add, sendeHier), "erster Lauf");
        uhr[0] = bald.minus(Duration.ofHours(2)).plusSeconds(1);
        assertThrows(IllegalStateException.class, () -> ansage.erinnere(offen, werte, drossel,
                Instant::toString, protokoll::add, klage::add, sendeHier),
                "der Wurf kommt am Ende beim Plugin an");
        assertEquals(List.of("Erinnerung: In bonn beginnt am " + bald
                + " ein Stadtfest (gross)."), gesendet, "bonn trotz aach und coeln");
        assertTrue(drossel.angesagt(b.id()));
        assertFalse(drossel.angesagt(c.id()), "coeln steht aus");
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31ua-157 - [E33] kein Schwall nach einer Luecke: ein schon laufendes Fest"
            + " bekommt keine Erinnerung (und setzt die Zeit der Kasse nicht), ein noch nicht"
            + " begonnenes schon")
    void keinSchwall() {
        Instant beginnX = JETZT.plus(Duration.ofHours(3));
        Festablage.Fest x = new Festablage.Fest(4L, Spielerprobe.kennungAus(24), "xanten",
                "gross", 1L, WELT, 0, 64, 0, beginnX, beginnX.plus(Duration.ofHours(2)),
                "laeuft");
        Instant beginnY = JETZT.plus(Duration.ofHours(5));
        Festablage.Fest y = new Festablage.Fest(5L, Spielerprobe.kennungAus(25), "ypern",
                "gross", 1L, WELT, 0, 64, 0, beginnY, beginnY.plusSeconds(900), "geplant");
        List<String> gesendet = new ArrayList<>();
        List<Festablage.Fest> offen = List.of(x, y);
        ansage.erinnere(offen, werte, drossel, Instant::toString, protokoll::add, klage::add,
                zeilen -> gesendet.add(text(zeilen.get(0))));
        uhr[0] = JETZT.plus(Duration.ofHours(4));
        ansage.erinnere(offen, werte, drossel, Instant::toString, protokoll::add, klage::add,
                zeilen -> gesendet.add(text(zeilen.get(0))));
        assertEquals(List.of("Erinnerung: In ypern beginnt am " + beginnY
                + " ein Stadtfest (gross)."), gesendet, "nur ypern");
        assertFalse(drossel.angesagt(x.id()));
        assertEquals(List.of(), protokoll, "keine Drosselzeile");
        Festablage.Fest x2 = new Festablage.Fest(6L, x.kasse(), "xanten", "gross", 1L, WELT,
                0, 64, 0, beginnY.plus(Duration.ofHours(30)),
                beginnY.plus(Duration.ofHours(31)), "geplant");
        assertTrue(drossel.buchung(x2, 6, protokoll::add), "xanten ungedrosselt");
    }

    @Test
    @DisplayName("31ua-158 - [E33] in einer Luecke ohne Lauf gebucht (Haken), VOR dem"
            + " Erinnerungszeitpunkt: die Erinnerung kommt genau einmal (Gegenrichtung 31ua-105)")
    void gebuchtInDerLuecke() throws CommandSyntaxException {
        Parzelle eins = gruende("eins");
        Figurenliste.Figur f = platz(eins);
        takt(JETZT);
        takt(JETZT.plusSeconds(5));
        uhr[0] = JETZT.plusSeconds(10);
        Festablage.Fest fest = buche(festmenue(), f, eins, "gross", 30);
        assertEquals(List.of(ANGEKUENDIGT + fest.beginn() + "."), an);
        Instant zeitpunkt = fest.beginn().minus(Duration.ofHours(2));
        takt(zeitpunkt.plusSeconds(1));
        takt(zeitpunkt.plusSeconds(6));
        assertEquals(List.of(ANGEKUENDIGT + fest.beginn() + ".", "Erinnerung: In eins beginnt"
                + " am " + fest.beginn() + " ein Stadtfest (gross)."), an);
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31ua-155 - nachhol-versuche: Vorgabe 12, gelesen, ueber 720 geklagt, Neuladezeile;"
            + " Plugin reicht die Warnstufe, alle Sendestellen mit Klage")
    void nachholWert() throws Exception {
        assertEquals(12, Festwerte.VORGABE.nachholVersuche());
        org.bukkit.configuration.file.YamlConfiguration datei =
                new org.bukkit.configuration.file.YamlConfiguration();
        datei.loadFromString("stadtfest:\n  nachhol-versuche: 0\n");
        Festwerte null0 = Festliste.ausKonfiguration(datei).werte();
        assertEquals(0, null0.nachholVersuche());
        org.bukkit.configuration.file.YamlConfiguration zuviel =
                new org.bukkit.configuration.file.YamlConfiguration();
        zuviel.loadFromString("stadtfest:\n  nachhol-versuche: 721\n");
        Festliste.Ergebnis z = Festliste.ausKonfiguration(zuviel);
        assertEquals(12, z.werte().nachholVersuche());
        assertTrue(z.klagen().stream().anyMatch(k -> k.contains("stadtfest.nachhol-versuche")),
                String.join(" | ", z.klagen()));
        assertEquals(List.of("stadtfest.nachhol-versuche: 12 -> 0"),
                Festliste.neuladezeilen(Festwerte.VORGABE, null0).stream()
                        .filter(s -> s.contains("nachhol")).toList());
        String p = quelle("FreimarkenPlugin.java");
        assertEquals(5, Quellen.zaehle(p, "Festansage.sende(getServer().getOnlinePlayers(),"));
        assertEquals(1, Quellen.zaehle(p, "getLogger()::info, getLogger()::warning,"),
                "erinnere bekommt die Warnstufe fuer die Aufgabe");
        String a = quelle("Festansage.java");
        assertEquals(1, Quellen.zaehle(a, "drossel.fehlversuch("));
        int e = a.indexOf("void erinnere(");
        assertTrue(a.indexOf("drossel.fehlversuch(", e) < a.indexOf("drossel.erinnerungen(", e),
                "gezaehlt nur beim Nachholen");
    }

    private static String quelle(String datei) {
        return Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals(datei))
                .findFirst().orElseThrow());
    }
}
