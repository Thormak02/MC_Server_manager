package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import de.freimarken.kern.Zug;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Stadtende sagt ein angesagtes Fest allen ab [10.12.2026, E26, Nutzer]: das Festbuch und
 * das Freistadtbuch mit denselben Haken wie im Plugin (Drossel, Festende, Sendestelle); der
 * Planer ist hier eine Liste, {@link #tick} fuehrt sie aus wie der naechste Servertick.
 */
@DisplayName("Stadtfest - Absage beim Stadtende (Bahn E26)")
class StadtfestStadtendeBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final String UHRZEIT = "10.12. 21:00";

    private final UUID anna = UUID.randomUUID();
    private final Instant[] uhr = {JETZT};
    private final List<String> an = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    private final List<Runnable> geplant = new ArrayList<>();
    /** Die Ablage-Attrappe: wirft NACH der Tat und rollt die Festzustaende zurueck. */
    private boolean zugWirft;
    private Freistadtbuch freistaedte;
    private Stadtkasse stadtkasse;
    private SpeicherFeste feste;
    private Festwerte werte;
    private Festbuch buch;
    private Festansage ansage;
    private Festdrossel drossel;
    private Festende festende;

    @BeforeEach
    void aufbauen() {
        stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
        feste = new SpeicherFeste();
        freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(), new SpeicherLager(),
                new SpeicherKasse(10_000_000L), stadtkasse,
                Warpverzeichnis.ausWelten(List.of("kornmark", "freistaedte")),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new SpeicherKosmetik(),
                zugMitRueckroll());
        werte = werte(6);
        buch = new Festbuch(feste, () -> werte, stadtkasse, new Speicherzug());
        verdrahte();
        // Wie richteBahnEEin: derselbe Haken fuer alle drei Wege.
        freistaedte.gibStadtende(stadt -> buch.beendeStadt(stadt));
    }

    /** Ein Zug, der auf Wunsch NACH der Tat wirft und die Feste zuruecksetzt (wie die DB). */
    private Zug zugMitRueckroll() {
        Speicherzug echt = new Speicherzug();
        return new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                Map<Long, String> vorher = new HashMap<>();
                feste.offene().forEach(f -> vorher.put(f.id(), f.zustand()));
                T ergebnis = echt.fuehreAus(tat);
                if (zugWirft) {
                    vorher.forEach((id, zustand) -> {
                        String nun = feste.lies(id).orElseThrow().zustand();
                        if (!nun.equals(zustand)) {
                            feste.setzeZustand(id, nun, zustand);
                        }
                    });
                    throw new IllegalStateException("Ablage-Attrappe: Zug zurueckgerollt");
                }
                return ergebnis;
            }
        };
    }

    private static Festwerte werte(int abstand) {
        Map<String, Festwerte.Paket> pakete = new LinkedHashMap<>();
        pakete.put("klein", new Festwerte.Paket(25_000L, 5, 0, 0));
        pakete.put("gross", new Festwerte.Paket(100_000L, 15, 24, 24));
        return new Festwerte(true, 30, 90, 60, pakete, 48, abstand);
    }

    /** Wie richteFestTaktEin: EINE (neue) Drossel fuer alle Haken - ein Neustart. */
    private void verdrahte() {
        Festansage ansage = new Festansage(Sprachprobe.spracheAusDemJar());
        Festdrossel drossel = new Festdrossel(() -> uhr[0]);
        this.ansage = ansage;
        this.drossel = drossel;
        buch.gibNachBuchung(fest -> {
            List<net.kyori.adventure.text.Component> zeilen = ansage.buchung(fest,
                    buch.werte(), zeit -> UHRZEIT);
            if (!zeilen.isEmpty() && drossel.buchung(fest,
                    buch.werte().ansageAbstandStunden(), protokoll::add)) {
                zeilen.forEach(z -> an.add(text(z)));
            }
        });
        buch.gibNachAbsage(fest -> {
            if (drossel.absage(fest)) {
                ansage.absage(fest, zeit -> UHRZEIT).forEach(z -> an.add(text(z)));
            }
        });
        festende = new Festende(drossel, geplant::add, buch::lies,
                fest -> ansage.absage(fest, zeit -> UHRZEIT).forEach(z -> an.add(text(z))),
                protokoll::add);
        buch.gibBeimStadtende(festende::merke);
    }

    /** Der naechste Servertick: was geplant ist, laeuft einmal. */
    private void tick() {
        List<Runnable> jetzt = List.copyOf(geplant);
        geplant.clear();
        jetzt.forEach(Runnable::run);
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

    private Festablage.Fest buche(Parzelle stadt, String paket) {
        Festbuch.Antwort a = buch.buche(stadt, anna, paket, WELT, 1, 64, 1,
                uhr[0].plus(Duration.ofHours(30)), werte.pakete().get(paket).preis(), uhr[0]);
        assertEquals(Festbuch.Bescheid.GEBUCHT, a.bescheid(), String.valueOf(a));
        return a.fest().orElseThrow();
    }

    private String zustand(Festablage.Fest fest) {
        return feste.lies(fest.id()).orElseThrow().zustand();
    }

    private Freistadtbuch.Endebescheid gibAuf(Parzelle stadt) {
        return freistaedte.gibAuf(WELT, anna, freistaedte.plan().feldMitte(stadt.x()),
                freistaedte.plan().feldMitte(stadt.z())).bescheid();
    }

    private static String angekuendigt(String paket) {
        return "In annastadt ist ein Stadtfest (" + paket + ") angekuendigt - Beginn " + UHRZEIT
                + ".";
    }

    private static String abgesagt(String paket) {
        return "Das Stadtfest (" + paket + ") in annastadt am " + UHRZEIT + " faellt aus - es"
                + " wurde abgesagt.";
    }

    @Test
    @DisplayName("31ua-110 - Aufgeben: ein angesagtes gross-Fest - im Zug nichts gesendet, nach"
            + " dem Tick genau EINE Absage-Ansage woertlich; die Drossel ist aufgeraeumt [E26]")
    void aufgeben() {
        Parzelle eins = stadt(anna, "annastadt");
        Festablage.Fest fest = buche(eins, "gross");
        assertEquals(List.of(angekuendigt("gross")), an);
        an.clear();
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, gibAuf(eins));
        assertEquals(Festablage.ABGESAGT, zustand(fest));
        assertEquals(List.of(), an, "im Zug wird nie gesendet");
        assertEquals(1, geplant.size(), "genau EIN Nachlauf");
        tick();
        assertEquals(List.of(abgesagt("gross")), an);
        assertEquals(0, festende.gemerkt(), "der Merker ist leer");
        assertFalse(drossel.angesagt(fest.id()), "aus dem Kassenbuch der Drossel");
        tick();
        assertEquals(1, an.size(), "kein zweites Mal");
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31ua-111 - Raeumung durch das Team: genau EINE Absage-Ansage nach dem Tick"
            + " [E26]")
    void raeumung() {
        Parzelle eins = stadt(anna, "annastadt");
        buche(eins, "gross");
        an.clear();
        assertEquals(Freistadtbuch.Endebescheid.BEENDET,
                freistaedte.raeume(WELT, "annastadt").bescheid());
        assertEquals(List.of(), an);
        tick();
        assertEquals(List.of(abgesagt("gross")), an);
    }

    @Test
    @DisplayName("31ua-112 - Verfall: genau EINE Absage-Ansage; ein Erinnerungslauf zwischen Zug"
            + " und Tick vergisst das Fest in der Drossel - der GEMERKTE Stand entscheidet [E26]")
    void verfall() {
        Parzelle eins = stadt(anna, "annastadt");
        Festablage.Fest fest = buche(eins, "gross");
        an.clear();
        assertTrue(freistaedte.lasseVerfallen(eins).geschrieben());
        drossel.erinnerungen(buch.offene(), buch.werte(), protokoll::add);
        assertFalse(drossel.angesagt(fest.id()), "der Lauf hat es schon beschnitten");
        tick();
        assertEquals(List.of(abgesagt("gross")), an);
    }

    @Test
    @DisplayName("31ua-113 - nicht angesagt bleibt still: klein (ohne Mindestvorlauf) und ein"
            + " gedrosseltes gross-Fest - keine Absage-Ansage beim Stadtende [E26]")
    void nichtAngesagt() {
        Parzelle eins = stadt(anna, "annastadt");
        buche(eins, "klein");
        assertEquals(List.of(), an);
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, gibAuf(eins));
        tick();
        assertEquals(List.of(), an, "klein: still");
        Parzelle zwei = stadt(anna, "annastadt");
        Festablage.Fest erst = buche(zwei, "gross");
        assertEquals(Festbuch.Bescheid.ABGESAGT, buch.sageAb(zwei, anna, erst.id(), uhr[0])
                .bescheid());
        an.clear();
        Festablage.Fest still = buche(zwei, "gross");
        assertEquals(List.of(), an, "gedrosselt");
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, gibAuf(zwei));
        tick();
        assertEquals(Festablage.ABGESAGT, zustand(still));
        assertEquals(List.of(), an, "gedrosselt: still");
        assertEquals(1, protokoll.size(), "nur die Drosselzeile: " + protokoll);
    }

    @Test
    @DisplayName("31ua-114 - der Zug wirft (Ablage-Attrappe rollt zurueck): das Fest bleibt"
            + " GEPLANT, nach dem Tick keine Ansage, der Merker leer, die Drossel kennt es noch"
            + " [E26]")
    void zugWirft() {
        Parzelle eins = stadt(anna, "annastadt");
        Festablage.Fest fest = buche(eins, "gross");
        an.clear();
        zugWirft = true;
        assertEquals(Freistadtbuch.Endebescheid.GESTOERT, gibAuf(eins));
        assertEquals(Festablage.GEPLANT, zustand(fest));
        assertEquals(1, festende.gemerkt(), "im Zug gemerkt (angesagt)");
        assertEquals(1, geplant.size());
        tick();
        assertEquals(List.of(), an, "zurueckgerollt: still");
        assertEquals(0, festende.gemerkt());
        assertTrue(drossel.angesagt(fest.id()), "weiter angesagt - die echte Absage kommt");
    }

    @Test
    @DisplayName("31ua-115 - ein laufendes Fest endet beim Stadtende still: nichts gemerkt,"
            + " nichts geplant [E26]")
    void laufend() {
        Parzelle eins = stadt(anna, "annastadt");
        Festablage.Fest fest = buche(eins, "gross");
        an.clear();
        assertEquals(1, buch.takt(fest.beginn()).size());
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, gibAuf(eins));
        assertEquals(Festablage.VORBEI, zustand(fest));
        assertEquals(List.of(), geplant);
        tick();
        assertEquals(List.of(), an);
    }

    @Test
    @DisplayName("31ua-116 - Neustart zwischen Zug und Tick: der Nachlauf ist verworfen, die neue"
            + " Drossel weiss nichts - keine Ansage [E26]")
    void neustart() {
        Parzelle eins = stadt(anna, "annastadt");
        buche(eins, "gross");
        an.clear();
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, gibAuf(eins));
        geplant.clear();
        verdrahte();
        tick();
        festende.nachlese();
        assertEquals(List.of(), an);
    }

    @Test
    @DisplayName("31ua-117 - zwei angesagte Feste derselben Stadt: je EINE Absage-Ansage, EIN"
            + " Nachlauf [E26]")
    void zweiFeste() {
        Parzelle eins = stadt(anna, "annastadt");
        Festablage.Fest erst = buche(eins, "gross");
        long id = feste.lege(erst.kasse(), erst.stadt(), "klein", 25_000L, WELT, 1, 64, 1,
                erst.ende().plus(Duration.ofHours(2)), erst.ende().plus(Duration.ofHours(3)));
        assertTrue(drossel.buchung(feste.lies(id).orElseThrow(), 0, protokoll::add));
        an.clear();
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, gibAuf(eins));
        assertEquals(1, geplant.size());
        tick();
        assertEquals(List.of(abgesagt("gross"), abgesagt("klein")), an);
    }

    @Test
    @DisplayName("31ua-118 - Wurf beim Nachlesen: EINE Protokollzeile mit Typnamen, nichts"
            + " gesendet, der Merker leer [E26]")
    void wurfBeimNachlesen() {
        Parzelle eins = stadt(anna, "annastadt");
        Festablage.Fest fest = buche(eins, "gross");
        an.clear();
        Festende kaputt = new Festende(drossel, geplant::add, id -> {
            throw new IllegalStateException("Ablage weg");
        }, f -> an.add("gesendet"), protokoll::add);
        buch.gibBeimStadtende(kaputt::merke);
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, gibAuf(eins));
        tick();
        assertEquals(List.of(), an);
        assertEquals(List.of("Stadtende: die Absage-Ansage des Stadtfests " + fest.id()
                + " fiel aus (IllegalStateException: Ablage weg) - nichts gesendet."), protokoll);
        assertEquals(0, kaputt.gemerkt());
        assertEquals(Optional.of(Festablage.ABGESAGT), buch.lies(fest.id())
                .map(Festablage.Fest::zustand));
    }

    @Test
    @DisplayName("31ua-119 - Anschluss: der Haken merkt nur (kein sende, keine Absage im Zug),"
            + " das Plugin haengt Festende mit derselben Drossel und runTask an [E26]")
    void anschluss() {
        String quelle = Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals("Festende.java"))
                .findFirst().orElseThrow());
        int a = quelle.indexOf("    void merke(");
        int b = quelle.indexOf("\n    }\n", a);
        assertTrue(a > 0 && b > a, "merke gefunden");
        String merke = quelle.substring(a, b);
        assertFalse(merke.contains("sende"), merke);
        assertFalse(merke.contains("absage("), merke);
        assertTrue(merke.contains("drossel.angesagt(fest.id())"), merke);
        String p = Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        assertEquals(1, Quellen.zaehle(p, "buch.gibBeimStadtende(festende::merke);"));
        assertEquals(1, Quellen.zaehle(p, "new Festende(drossel,"));
        assertEquals(1, Quellen.zaehle(p,
                "aufgabe -> getServer().getScheduler().runTask(this, aufgabe), buch::lies,"));
        assertEquals(1, Quellen.zaehle(p,
                "freistadtbuch.gibStadtende(stadt -> feste.beendeStadt(stadt));"));
        assertTrue(p.indexOf("Festdrossel drossel = new") < p.indexOf("new Festende(drossel,"));
    }

    @Test
    @DisplayName("31ua-120 - UNGEWISS der Absage: eigener Satz 'vielleicht abgesagt' woertlich, die"
            + " Buchung behaelt 'vielleicht gebucht'; die anderen Bescheide wie bisher [E26]")
    void absageUngewiss() {
        assertEquals(StadtmenueSatz.FEST_ABSAGE_UNGEWISS,
                Stadtmenue.festAbsageSatz(Festbuch.Bescheid.UNGEWISS));
        assertEquals(StadtmenueSatz.FEST_UNGEWISS, Stadtmenue.festSatz(Festbuch.Bescheid.UNGEWISS));
        for (Festbuch.Bescheid b : Festbuch.Bescheid.values()) {
            if (b != Festbuch.Bescheid.UNGEWISS) {
                assertEquals(Stadtmenue.festSatz(b), Stadtmenue.festAbsageSatz(b), b.name());
            }
        }
        List<String> zeilen = new ArrayList<>();
        Sprachprobe.spracheAusDemJar().bau(StadtmenueSatz.FEST_ABSAGE_UNGEWISS, 1L,
                Einsatz.keine()).forEach(z -> zeilen.add(text(z)));
        assertEquals(List.of("Unklar, ob die Absage angekommen ist - vielleicht abgesagt. Bitte"
                + " im Stadtmenue oder unter /termine nachsehen, bevor du es noch einmal"
                + " versuchst."), zeilen);
        assertFalse(String.join("", zeilen).contains("{"), "kein Platzhalter uebrig");
    }

    @Test
    @DisplayName("31ua-121 - Anschluss: die Absage-Tat fragt festAbsageSatz, die Buchung weiter"
            + " festSatz [E26]")
    void absageUngewissAnschluss() {
        String m = Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals("Stadtmenue.java"))
                .findFirst().orElseThrow());
        int tat = m.indexOf("private Menuetafel festAbsageTat(");
        int satz = m.indexOf("Satz satz = festAbsageSatz(a.bescheid());", tat);
        assertTrue(tat > 0 && satz > tat, "in der Absage-Tat");
        assertEquals(1, Quellen.zaehle(m, "festAbsageSatz(a.bescheid())"));
        assertEquals(2, Quellen.zaehle(m, "Satz satz = festSatz(a.bescheid());"),
                "Angebot und Buchung bleiben beim allgemeinen Satz");
    }
}
