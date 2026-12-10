package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
 * Der Hinweis an den Bucher bei gedrosselter Ansage und der Besitz-Riegel der Beginn-Seite
 * [10.12.2026, E27]: das echte Stadtmenue, das Festbuch mit denselben Haken wie im Plugin
 * (Festansage, Festdrossel) - die Sendestelle an alle ist hier die Liste {@code an}.
 */
@DisplayName("Stadtfest - Hinweis an den Bucher und Riegel der Beginn-Seite (Bahn E27)")
class StadtfestBucherBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final String HINWEIS = "Die Ansage an alle faellt aus - deine Stadt hat eben"
            + " erst ein Fest angesagt. Dein Fest bleibt gebucht und steht im Stadtmenue.";

    private SpeicherLager lager;
    private Freistadtbuch buch;
    private FreistadtBefehle befehle;
    private Stadtkasse stadtkasse;
    private Spielerprobe anna;
    private Spielerprobe bert;
    private final Instant[] uhr = {JETZT};
    private final List<String> an = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    private Festbuch feste;
    private Festdrossel drossel;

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
                Logger.getLogger("StadtfestBucherBahnETest"));
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN)
                .inWelt(Serverprobe.welt(WELT));
        bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(2),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN)
                .inWelt(Serverprobe.welt(WELT));
        // Werte von der Probe gesetzt: gross 24 Std. Mindestvorlauf, klein 0, Drossel 6 Std.
        Map<String, Festwerte.Paket> pakete = new LinkedHashMap<>();
        pakete.put("klein", new Festwerte.Paket(25_000L, 5, 0, 0));
        pakete.put("gross", new Festwerte.Paket(100_000L, 15, 24, 0));
        Festwerte werte = new Festwerte(true, 30, 90, 60, pakete, 48, 6);
        feste = new Festbuch(new SpeicherFeste(), () -> werte, stadtkasse, new Speicherzug());
        // Wie richteFestTaktEin: Ankuendigung nur durch die Drossel, Absage vergisst.
        Festansage ansage = new Festansage(Sprachprobe.spracheAusDemJar());
        drossel = new Festdrossel(() -> uhr[0]);
        feste.gibNachBuchung(fest -> {
            List<Component> zeilen = ansage.buchung(fest, feste.werte(), Instant::toString);
            if (!zeilen.isEmpty() && drossel.buchung(fest,
                    feste.werte().ansageAbstandStunden(), protokoll::add)) {
                zeilen.forEach(z -> an.add(text(z)));
            }
        });
        feste.gibNachAbsage(fest -> drossel.absage(fest));
    }

    private static String text(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    private Parzelle gruende(String name, Spielerprobe wer) throws CommandSyntaxException {
        new Befehlsprobe(List.of(befehle.freistadt())).tippe(
                "freistadt gruenden " + name + " bestaetigen", wer);
        return lager.besitzIn(WELT, Art.FREISTADT).stream()
                .filter(s -> s.name().equals(name)).findFirst().orElseThrow(
                        () -> new AssertionError("nicht gegruendet: " + wer.chatBild()));
    }

    /** Anna (und Bert) auf dem Festplatz, Kasse 1.000.000, dazu die Menuefigur. */
    private Figurenliste.Figur festplatz(Parzelle eins) {
        stadtkasse.einzahlen(eins, 1_000_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        int x = buch.plan().feldMitte(eins.x()) + 2;
        int z = buch.plan().feldMitte(eins.z());
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT), x, 64, z));
        bert.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT), x, 64, z));
        anna.vergessen();
        bert.vergessen();
        return Stadtmenue.figur(eins, buch.plan(), "freistaedte", Ratsherrliste.Werte.VORGABE,
                de.freimarken.kern.Ratsherrablage.Ratsherrort.VORGABE).orElseThrow();
    }

    /** Das echte Stadtmenue mit Festbuch, Uhr und DERSELBEN Drossel wie der Haken. */
    private Stadtmenue menue() {
        Stadtmenue menue = new Stadtmenue(() -> befehle, Sprachprobe.spracheAusDemJar());
        menue.gibFest(() -> feste, () -> uhr[0], Instant::toString);
        menue.gibFestDrossel(drossel::gedrosselt);
        return menue;
    }

    /** Anna bucht ueber die Tat-Seite (Beginn absolut, Preis bestaetigt); muss gelingen. */
    private Festablage.Fest buche(Stadtmenue menue, Figurenliste.Figur f, Parzelle s,
                                  String paket, int stunden) {
        long preis = feste.werte().pakete().get(paket).preis();
        long beginn = uhr[0].plus(Duration.ofHours(stunden)).toEpochMilli();
        assertEquals(null, menue.seite(anna.spieler(), f, Stadtmenue.TU_FEST + paket + ":"
                + beginn + ":" + preis), "die Tat schliesst das Menue");
        Festablage.Fest fest = feste.naechstes(s).orElseThrow(
                () -> new AssertionError("nicht gebucht: " + anna.chatBild()));
        assertEquals(Instant.ofEpochMilli(beginn), fest.beginn());
        return fest;
    }

    private void sageAb(Parzelle s, Festablage.Fest fest) {
        assertEquals(Festbuch.Bescheid.ABGESAGT, feste.sageAb(s, anna.kennung(), fest.id(),
                uhr[0]).bescheid());
    }

    @Test
    @DisplayName("31ua-122 - gross gebucht, Ansage gedrosselt: nach dem Buchungssatz GENAU EINE"
            + " Hinweiszeile an den Bucher, woertlich und ohne '{'; sonst hoert niemand etwas")
    void grossGedrosselt() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatz(eins);
        Stadtmenue menue = menue();
        Festablage.Fest erstes = buche(menue, f, eins, "gross", 30);
        assertEquals(1, an.size(), "die erste Buchung hoeren alle: " + an);
        sageAb(eins, erstes);
        anna.vergessen();
        bert.vergessen();
        uhr[0] = JETZT.plus(Duration.ofMinutes(10));
        Festablage.Fest zweites = buche(menue, f, eins, "gross", 31);
        assertFalse(drossel.angesagt(zweites.id()), "der Zustand: nicht angesagt");
        assertTrue(drossel.gedrosselt(zweites.id()), "[E29] das Merkmal: gedrosselt");
        assertEquals(1, an.size(), "die zweite Ansage ging nicht hinaus: " + an);
        assertEquals(1, protokoll.size(), "die Drossel schrieb ihre Zeile: " + protokoll);
        List<String> chat = anna.chatBild();
        assertEquals(2, chat.size(), "Buchungssatz plus EINE Zeile: " + chat);
        assertTrue(chat.get(0).contains("Das Stadtfest gross in eins ist gebucht"), chat.get(0));
        assertEquals("&#e3c57e" + HINWEIS, chat.get(1));
        assertFalse(String.join("", chat).contains("{"), String.join("", chat));
        assertEquals(List.of(), bert.chatBild(), "nur der Bucher");
    }

    @Test
    @DisplayName("31ua-123 - gross ungedrosselt (erste Ansage): nur der Buchungssatz, kein"
            + " Hinweis")
    void grossUngedrosselt() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatz(eins);
        Stadtmenue menue = menue();
        buche(menue, f, eins, "gross", 30);
        assertEquals(1, an.size(), String.valueOf(an));
        List<String> chat = anna.chatBild();
        assertEquals(1, chat.size(), "nur der Buchungssatz: " + chat);
        assertTrue(chat.get(0).contains("Das Stadtfest gross in eins ist gebucht"), chat.get(0));
        assertFalse(chat.get(0).contains("Ansage an alle"), chat.get(0));
    }

    @Test
    @DisplayName("31ua-124 - klein nach einer Ansage derselben Stadt: kein Hinweis (klein hat keine"
            + " Ankuendigung), obwohl die Drossel es nicht als angesagt kennt")
    void kleinOhneHinweis() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatz(eins);
        Stadtmenue menue = menue();
        sageAb(eins, buche(menue, f, eins, "gross", 30));
        anna.vergessen();
        uhr[0] = JETZT.plus(Duration.ofMinutes(10));
        Festablage.Fest klein = buche(menue, f, eins, "klein", 2);
        assertFalse(drossel.angesagt(klein.id()), "nicht angesagt");
        assertFalse(drossel.gedrosselt(klein.id()), "[E29] klein fragt die Drossel nie");
        assertEquals(1, an.size(), String.valueOf(an));
        List<String> chat = anna.chatBild();
        assertEquals(1, chat.size(), "nur der Buchungssatz: " + chat);
        assertTrue(chat.get(0).contains("Das Stadtfest klein in eins ist gebucht"), chat.get(0));
    }

    @Test
    @DisplayName("31ua-125 - Beginn-Seite einer fremden Stadt: Riegel-Satz, keine Knoepfe, nichts"
            + " gebucht; die Besitzerin sieht ihre Knoepfe")
    void beginnSeiteFremd() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatz(eins);
        Stadtmenue menue = menue();
        assertEquals(null, menue.seite(bert.spieler(), f, Stadtmenue.FEST_PAKET + "gross"));
        assertEquals(List.of("&#e3c57enur der Besitzer"), bert.chatBild());
        assertTrue(feste.naechstes(eins).isEmpty(), "nichts gebucht");
        Menuetafel eigen = menue.seite(anna.spieler(), f, Stadtmenue.FEST_PAKET + "gross");
        assertTrue(eigen != null && eigen.eintraege().stream().anyMatch(e -> e.ziel()
                instanceof Menuetafel.Ziel.Seite z && z.name().startsWith(Stadtmenue.FEST_JA)),
                "Besitzerin: " + eigen);
    }

    @Test
    @DisplayName("31ua-126 - Ja-Seiten des Stadtfests (Buchen, Absagen): jeder Eintrag hat seine"
            + " Platzhalter, das Bild kein '{'")
    void jaSeitenVollstaendig() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatz(eins);
        Stadtmenue menue = menue();
        List<Menuetafel> seiten = new ArrayList<>();
        seiten.add(menue.seite(anna.spieler(), f, Stadtmenue.FEST_JA + "gross:30"));
        buche(menue, f, eins, "gross", 30);
        seiten.add(menue.seite(anna.spieler(), f, Stadtmenue.FEST_ABSAGE));
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        for (Menuetafel t : seiten) {
            assertTrue(t != null, "Seite offen: " + anna.chatBild());
            for (Menuetafel.Eintrag e : t.eintraege()) {
                for (Satz satz : List.of(e.name(), e.erklaerung())) {
                    assertTrue(e.einsatz().werte().keySet().containsAll(satz.platzhalter()),
                            satz + " braucht " + satz.platzhalter() + ", hat "
                                    + e.einsatz().werte().keySet());
                    String bild = Sprachprobe.bild(sprache.bau(satz, 1L, e.einsatz()));
                    assertFalse(bild.contains("{"), satz + ": " + bild);
                }
            }
        }
    }

    private static String quelle(String datei) {
        return Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals(datei))
                .findFirst().orElseThrow());
    }

    /** Der Rumpf einer Methode - vom Kopf bis zum ersten Ende auf Methodenebene. */
    private static String rumpf(String quelle, String kopf) {
        int a = quelle.indexOf(kopf);
        int b = quelle.indexOf("\n    }\n", a);
        assertTrue(a > 0 && b > a, kopf);
        return quelle.substring(a, b);
    }

    @Test
    @DisplayName("31ua-127 - Quelltext: Besitz-Riegel der Fest-Seiten EINMAL gebaut, gefragt von"
            + " [Stadtfest], Beginn und Absage; Hinweis an EINER Stelle; Ja ohne Preis; Anschluss")
    void quelltext() {
        // Quellen.text liest ohne Kommentare - der Abschnitt reicht von der Festplatz-Frage
        // bis vor die erste Eingabe.
        String m = quelle("Stadtmenue.java");
        int a = m.indexOf("    static Optional<Satz> festAbsage(FreistadtBefehle");
        int b = m.indexOf("    private Menuetafel umbenennen(");
        assertTrue(a > 0 && b > a, "Abschnitt gefunden");
        String fest = m.substring(a, b);
        assertEquals(1, Quellen.zaehle(fest, "gehoert("), "EINE Besitzfrage im Abschnitt");
        assertEquals(1, Quellen.zaehle(fest, "s.gehoert(wer) ? Optional.empty()"));
        assertEquals(3, Quellen.zaehle(fest, "festBesitz("), "Bau, Seiten-Form, Festplatz");
        assertEquals(4, Quellen.zaehle(fest, "festFremd("), "Bau plus drei Seiten");
        for (String kopf : List.of("    private Menuetafel fest(Player",
                "    private Menuetafel festPaket(Player",
                "    private Menuetafel festAbsage(Player")) {
            assertTrue(rumpf(m, kopf).contains("if (festFremd(wer, s)) {"), kopf);
        }
        assertTrue(rumpf(m, "    static Optional<Satz> festAbsage(FreistadtBefehle")
                .contains("festBesitz(s, wer)"));
        // Der Hinweis: EINE Stelle, nur nach GEBUCHT, ueber die eine Regel.
        assertEquals(1, Quellen.zaehle(m, "StadtmenueSatz.FEST_ANSAGE_GEDROSSELT"));
        // [E29, Pruefer 27] Die Bedingung fragt NUR das Merkmal der Drossel.
        assertEquals(1, Quellen.zaehle(m, "&& festGedrosselt.test(a.fest().get().id())) {"));
        assertEquals(0, Quellen.zaehle(m, "kuendigtAn"));
        assertEquals(1, Quellen.zaehle(quelle("Festansage.java"), "if (!kuendigtAn(fest,"
                + " werte)) {"));
        // Ja ohne Preis: nur die zwei Seiten mit preis tragen ORT_JA_NAME.
        assertEquals(2, Quellen.zaehle(m, "MenueSatz.ORT_JA_NAME"));
        assertEquals(3, Quellen.zaehle(m, "StadtmenueSatz.JA_NAME"));
        // Anschluss im Plugin: dieselbe Drossel, einmal gesetzt, einmal gereicht.
        String p = quelle("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(p, "festdrossel = drossel;"));
        assertEquals(1, Quellen.zaehle(p, "stadtmenue.gibFestDrossel(drossel::gedrosselt);"));
        assertTrue(p.indexOf("richteFestTaktEin();") < p.indexOf("stadtmenue.gibFest(() -> fest,"),
                "der Takt (und mit ihm die Drossel) steht vor dem Stadtmenue");
    }
}
