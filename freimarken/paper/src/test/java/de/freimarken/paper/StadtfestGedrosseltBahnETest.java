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
 * Der Hinweis an den Bucher NUR bei echter Drosselung [10.12.2026, E29, Pruefer 27]: das
 * Merkmal {@link Festdrossel#gedrosselt} ist die einzige Frage. Wirft der Ansage-Teil vor der
 * Drossel, hoert der Bucher nichts (die Protokollzeile im Plugin bleibt).
 */
@DisplayName("Stadtfest - Hinweis nur bei echter Drosselung (Bahn E29)")
class StadtfestGedrosseltBahnETest {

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
    private Festwerte werte;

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
                Logger.getLogger("StadtfestGedrosseltBahnETest"));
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
        werte = new Festwerte(true, 30, 90, 60, pakete, 48, 6);
        feste = new Festbuch(new SpeicherFeste(), () -> werte, stadtkasse, new Speicherzug());
        // Wie richteFestTaktEin: Ankuendigung nur durch die Drossel, Absage vergisst.
        Festansage ansage = new Festansage(Sprachprobe.spracheAusDemJar());
        drossel = new Festdrossel(() -> uhr[0]);
        // [E31] Der Haken des Plugins: Festansage.kuendige (angesagt erst nach dem Senden).
        feste.gibNachBuchung(fest -> ansage.kuendige(fest, feste.werte(), drossel,
                Instant::toString, protokoll::add, zeilen -> zeilen.forEach(z -> an.add(text(z)))));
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

    /** Das echte Stadtmenue mit Festbuch, Uhr und - wenn verlangt - DERSELBEN Drossel. */
    private Stadtmenue menue(boolean mitDrossel) {
        Stadtmenue menue = new Stadtmenue(() -> befehle, Sprachprobe.spracheAusDemJar());
        menue.gibFest(() -> feste, () -> uhr[0], Instant::toString);
        if (mitDrossel) {
            menue.gibFestDrossel(drossel::gedrosselt);
        }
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

    /** Annas Chat nach einer Buchung: der Buchungssatz zuerst, dann vergessen. */
    private List<String> chat() {
        List<String> chat = anna.chatBild();
        anna.vergessen();
        return chat;
    }

    @Test
    @DisplayName("31ua-136 - der Ansage-Teil wirft vor der Drossel (und: ganz ohne Haken): gross"
            + " gebucht, KEIN Hinweis an den Bucher")
    void wurfVorDerDrosselOhneHinweis() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatz(eins);
        // Der Haken wirft, bevor er die Drossel fragt - das Festbuch faengt den Wurf.
        int[] wuerfe = {0};
        feste = new Festbuch(new SpeicherFeste(), () -> werte, stadtkasse, new Speicherzug());
        feste.gibNachBuchung(fest -> {
            wuerfe[0]++;
            throw new IllegalStateException("Ansage faellt aus");
        });
        Stadtmenue menue = menue(true);
        Festablage.Fest gross = buche(menue, f, eins, "gross", 30);
        assertEquals(1, wuerfe[0], "der Haken lief und warf");
        // Der Zustand, in dem die alte Bedingung (kuendigtAn und nicht angesagt) griff:
        assertTrue(Festansage.kuendigtAn(gross, werte), "gross hat eine Ankuendigung");
        assertFalse(drossel.angesagt(gross.id()), "nicht angesagt");
        assertFalse(drossel.gedrosselt(gross.id()), "nicht gedrosselt");
        List<String> chat = chat();
        assertEquals(1, chat.size(), "nur der Buchungssatz: " + chat);
        assertTrue(chat.get(0).contains("Das Stadtfest gross in eins ist gebucht"), chat.get(0));
        assertFalse(String.join("", chat).contains("Ansage an alle"), String.join("", chat));
        // Ganz ohne Haken (nie gefragt): ebenso kein Hinweis.
        sageAb(eins, gross);
        anna.vergessen();
        feste = new Festbuch(new SpeicherFeste(), () -> werte, stadtkasse, new Speicherzug());
        menue = menue(true);
        Festablage.Fest ohne = buche(menue, f, eins, "gross", 31);
        assertFalse(drossel.gedrosselt(ohne.id()));
        List<String> zwei = chat();
        assertEquals(1, zwei.size(), "nur der Buchungssatz: " + zwei);
        assertTrue(zwei.get(0).contains("Das Stadtfest gross in eins ist gebucht"), zwei.get(0));
        assertTrue(an.isEmpty(), "niemand hoerte etwas: " + an);
    }

    @Test
    @DisplayName("31ua-137 - echte Drosselung: Hinweis genau einmal, ohne '{'; danach klein ohne;"
            + " Absage und Ende des Fests nehmen das Merkmal; ohne gibFestDrossel kein Hinweis")
    void echteDrosselung() throws CommandSyntaxException {
        Parzelle eins = gruende("eins", anna);
        Figurenliste.Figur f = festplatz(eins);
        Stadtmenue menue = menue(true);
        Festablage.Fest erstes = buche(menue, f, eins, "gross", 30);
        assertEquals(1, an.size(), "die erste Buchung hoeren alle: " + an);
        assertEquals(1, chat().size(), "die erste Buchung: kein Hinweis");
        sageAb(eins, erstes);
        uhr[0] = JETZT.plus(Duration.ofMinutes(10));
        Festablage.Fest zweites = buche(menue, f, eins, "gross", 31);
        assertTrue(drossel.gedrosselt(zweites.id()), "gedrosselt");
        assertEquals(1, an.size(), "die zweite Ansage ging nicht hinaus: " + an);
        List<String> chat = chat();
        assertEquals(2, chat.size(), "Buchungssatz plus EINE Zeile: " + chat);
        assertEquals("&#e3c57e" + HINWEIS, chat.get(1));
        assertEquals(1, String.join("\n", chat).split("Ansage an alle", -1).length - 1,
                "genau einmal");
        assertFalse(String.join("", chat).contains("{"), String.join("", chat));
        // Absage nimmt das Merkmal.
        sageAb(eins, zweites);
        assertFalse(drossel.gedrosselt(zweites.id()), "nach der Absage vergessen");
        // klein danach: kein Hinweis (die Drossel wird nie gefragt).
        uhr[0] = JETZT.plus(Duration.ofMinutes(20));
        Festablage.Fest klein = buche(menue, f, eins, "klein", 2);
        assertFalse(drossel.gedrosselt(klein.id()));
        List<String> kleinChat = chat();
        assertEquals(1, kleinChat.size(), "nur der Buchungssatz: " + kleinChat);
        sageAb(eins, klein);
        // Ohne gibFestDrossel: dieselbe echte Drosselung, kein Hinweis.
        uhr[0] = JETZT.plus(Duration.ofMinutes(30));
        Festablage.Fest drittes = buche(menue(false), f, eins, "gross", 32);
        assertTrue(drossel.gedrosselt(drittes.id()), "der Zustand, in dem der Hinweis kaeme");
        List<String> ohne = chat();
        assertEquals(1, ohne.size(), "ohne Drossel-Frage nur der Buchungssatz: " + ohne);
        // Ende des Fests: der Erinnerungslauf sieht es nicht mehr offen - Merkmal weg.
        drossel.erinnerungen(List.of(), werte, protokoll::add);
        assertFalse(drossel.gedrosselt(drittes.id()), "nach dem Ende vergessen");
        assertEquals(List.of(), bert.chatBild(), "nur der Bucher");
    }

    @Test
    @DisplayName("31ua-138 - Quelltext: Hinweis-Satz einmal im Stadtmenue, Bedingung ohne"
            + " kuendigtAn, Merkmal einmal gesetzt, Anschluss im Plugin einmal")
    void quelltext() {
        String m = quelle("Stadtmenue.java");
        assertEquals(1, Quellen.zaehle(m, "StadtmenueSatz.FEST_ANSAGE_GEDROSSELT"));
        assertEquals(1, Quellen.zaehle(m, "festGedrosselt.test("));
        assertEquals(0, Quellen.zaehle(m, "kuendigtAn"));
        assertEquals(0, Quellen.zaehle(m, ".angesagt"));
        assertEquals(1, Quellen.zaehle(m, "private java.util.function.LongPredicate"
                + " festGedrosselt = id -> false;"));
        String p = quelle("FreimarkenPlugin.java");
        assertEquals(1, Quellen.zaehle(p, "gibFestDrossel(drossel::gedrosselt);"));
        assertEquals(1, Quellen.zaehle(p, "gibFestDrossel("));
        // Die Reihenfolge im Haken: erst die Ansage, dann die Drossel - [E31] in kuendige.
        String k = quelle("Festansage.java");
        int ansage = k.indexOf("List<Component> zeilen = buchung(fest, werte, uhrzeit);");
        int drossel = k.indexOf("drossel.buchung(fest,");
        assertTrue(ansage > 0 && drossel > ansage, "Ansage vor Drossel im Haken");
        String d = quelle("Festdrossel.java");
        assertEquals(1, Quellen.zaehle(d, "gedrosselt.add("));
        assertEquals(1, Quellen.zaehle(d, "gedrosselt.retainAll(offen);"));
        assertEquals(2, Quellen.zaehle(d, "gedrosselt.remove(fest.id());"),
                "Erfolgszweig und Absage");
    }

    private static String quelle(String datei) {
        return Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals(datei))
                .findFirst().orElseThrow());
    }
}
