package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import de.freimarken.kern.SpeicherTermine;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Termin;
import de.freimarken.kern.Terminablage;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zug;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Stadtfest im Kalender [10.12.2026, E24]: ein Abgleich im Fest-Takt. */
@DisplayName("Stadtfest im Kalender (Bahn E24)")
class StadtfestKalenderBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final String UHRZEIT = "09.12. 21:00";

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();
    private Freistadtbuch freistaedte;
    private Stadtkasse stadtkasse;
    private SpeicherFeste feste;
    private Festbuch buch;
    private SpeicherTermine echt;
    /** setzeFest-Schluessel, VOR dem Aufruf mitgeschrieben. */
    private final List<String> mitschrift = new ArrayList<>();
    private RuntimeException naechsterWurf;
    private final List<String> warnungen = new ArrayList<>();
    private Festkalender kalender;

    @BeforeEach
    void aufbauen() {
        stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
        freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(), new SpeicherLager(),
                new SpeicherKasse(10_000_000L), stadtkasse,
                Warpverzeichnis.ausWelten(List.of("kornmark", "freistaedte")),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new SpeicherKosmetik(),
                new Speicherzug());
        feste = new SpeicherFeste();
        buch = new Festbuch(feste, () -> Festwerte.VORGABE, stadtkasse, new Speicherzug());
        echt = new SpeicherTermine();
        kalender = neuerKalender();
    }

    private Festkalender neuerKalender() {
        return new Festkalender(ablage(), Sprachprobe.spracheAusDemJar(), zeit -> UHRZEIT,
                warnungen::add);
    }

    private Terminablage ablage() {
        return (Terminablage) Proxy.newProxyInstance(Terminablage.class.getClassLoader(),
                new Class<?>[] {Terminablage.class}, (selbst, methode, argumente) -> {
                    if ("setzeFest".equals(methode.getName())) {
                        mitschrift.add((String) argumente[0]);
                        if (naechsterWurf != null) {
                            RuntimeException wurf = naechsterWurf;
                            naechsterWurf = null;
                            throw wurf;
                        }
                    }
                    try {
                        return methode.invoke(echt, argumente);
                    } catch (InvocationTargetException innen) {
                        throw innen.getCause();
                    }
                });
    }

    private Parzelle stadt(UUID wer, String name) {
        freistaedte.gruende(WELT, wer, name, 99);
        Parzelle stadt = freistaedte.staedte(WELT).stream()
                .filter(s -> s.gehoert(wer)).findFirst().orElseThrow();
        stadtkasse.einzahlen(stadt, 500_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        return stadt;
    }

    private Festablage.Fest buche(Festbuch mit, Parzelle stadt, UUID wer, Instant beginn,
                                  Festbuch.Bescheid erwartet) {
        Festbuch.Antwort a = mit.buche(stadt, wer, "klein", WELT, 1, 64, 1, beginn,
                Festwerte.VORGABE.pakete().get("klein").preis(), JETZT);
        assertEquals(erwartet, a.bescheid());
        return a.fest().orElseThrow();
    }

    private List<Termin> imKalender(Instant jetzt) {
        return echt.kommende(jetzt).stream()
                .filter(t -> t.schluessel() != null && t.schluessel().startsWith("stadtfest-"))
                .toList();
    }

    @Test
    @DisplayName("31ua-89 - gebucht: genau EINE Zeile stadtfest-<id> mit Beginn, Ende und beiden"
            + " Saetzen woertlich; ein zweiter Lauf ohne Aenderung schreibt nicht")
    void gebucht() {
        Parzelle eins = stadt(anna, "annastadt");
        Festablage.Fest fest = buche(buch, eins, anna, JETZT.plus(Duration.ofHours(3)),
                Festbuch.Bescheid.GEBUCHT);
        kalender.abgleich(buch.offene(), JETZT);
        List<Termin> zeilen = imKalender(JETZT);
        assertEquals(1, zeilen.size());
        Termin t = zeilen.get(0);
        assertEquals("stadtfest-" + fest.id(), t.schluessel());
        assertEquals(fest.beginn(), t.beginn());
        assertEquals(fest.ende(), t.ende());
        assertEquals("Stadtfest in annastadt", t.titel());
        assertEquals("Das Stadtfest (klein) in der Freistadt annastadt beginnt 09.12. 21:00."
                + " Hinreisen mit /warp freistadt annastadt.", t.beschreibung());
        assertEquals(List.of("stadtfest-" + fest.id()), mitschrift);
        kalender.abgleich(buch.offene(), JETZT.plusSeconds(5L));
        assertEquals(1, mitschrift.size(), "ohne Aenderung kein zweites Schreiben");
        assertTrue(warnungen.isEmpty(), warnungen.toString());
    }

    @Test
    @DisplayName("31ua-90 - Absage und Stadtende nehmen die Zeile aus dem Kalender: Beginn ="
            + " Ende = jetzt; die Zeile der anderen Stadt bleibt")
    void absageUndStadtende() {
        Parzelle eins = stadt(anna, "annastadt");
        Parzelle zwei = stadt(bert, "bertstadt");
        Festablage.Fest a = buche(buch, eins, anna, JETZT.plus(Duration.ofHours(3)),
                Festbuch.Bescheid.GEBUCHT);
        Festablage.Fest b = buche(buch, zwei, bert, JETZT.plus(Duration.ofHours(6)),
                Festbuch.Bescheid.GEBUCHT);
        kalender.abgleich(buch.offene(), JETZT);
        assertEquals(2, imKalender(JETZT).size());
        long nummerA = imKalender(JETZT).stream()
                .filter(t -> t.schluessel().equals("stadtfest-" + a.id()))
                .findFirst().orElseThrow().nummer();

        assertEquals(Festbuch.Bescheid.ABGESAGT,
                buch.sageAb(eins, anna, a.id(), JETZT).bescheid());
        Instant spaeter = JETZT.plusSeconds(5L);
        kalender.abgleich(buch.offene(), spaeter);
        Termin weg = echt.hole(nummerA).orElseThrow();
        assertEquals(spaeter, weg.beginn());
        assertEquals(spaeter, weg.ende());
        assertEquals(List.of("stadtfest-" + b.id()),
                imKalender(spaeter).stream().map(Termin::schluessel).toList());

        buch.beendeStadt(zwei);
        Instant danach = spaeter.plusSeconds(5L);
        kalender.abgleich(buch.offene(), danach);
        assertTrue(imKalender(danach).isEmpty(), "Stadtende: nichts mehr im Kalender");
        assertEquals(4, mitschrift.size(), "zwei Eintraege, zwei Wegnahmen");
        kalender.abgleich(buch.offene(), danach.plusSeconds(5L));
        assertEquals(4, mitschrift.size(), "eine Wegnahme genau einmal");
    }

    @Test
    @DisplayName("31ua-91 - ungewiss gebucht, aber in der Ablage: die Zeile kommt trotzdem")
    void ungewissAberGebucht() {
        Zug ungewiss = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new IllegalStateException("Festschreiben"));
            }
        };
        Festbuch unklar = new Festbuch(feste, () -> Festwerte.VORGABE, stadtkasse, ungewiss);
        Festablage.Fest fest = buche(unklar, stadt(anna, "annastadt"), anna,
                JETZT.plus(Duration.ofHours(3)), Festbuch.Bescheid.UNGEWISS);
        kalender.abgleich(unklar.offene(), JETZT);
        assertEquals(List.of("stadtfest-" + fest.id()),
                imKalender(JETZT).stream().map(Termin::schluessel).toList());
    }

    @Test
    @DisplayName("31ua-92 - Neustart (leerer Merker): offene Feste neu geschrieben, eine Zeile"
            + " ohne offenes Fest weg; fremde feste Zeilen bleiben")
    void neustart() {
        Festablage.Fest offen = new Festablage.Fest(3L, UUID.randomUUID(), "eins", "klein",
                25_000L, WELT, 0, 64, 0, JETZT.plus(Duration.ofHours(2)),
                JETZT.plus(Duration.ofHours(2)).plus(Duration.ofMinutes(5)), Festablage.GEPLANT);
        echt.setzeFest("stadtfest-7", "Stadtfest in alt", "", JETZT.plus(Duration.ofHours(4)),
                JETZT.plus(Duration.ofHours(5)), JETZT);
        echt.setzeFest("stadtfest-x7", "fremd", "", JETZT.plus(Duration.ofHours(4)),
                JETZT.plus(Duration.ofHours(5)), JETZT);
        echt.setzeFest("bootsrennen", "Bootsrennen", "", JETZT.plus(Duration.ofHours(4)),
                JETZT.plus(Duration.ofHours(5)), JETZT);
        kalender.abgleich(List.of(offen), JETZT);
        assertEquals(List.of("stadtfest-3", "stadtfest-x7"),
                imKalender(JETZT).stream().map(Termin::schluessel).toList(),
                "x7 traegt keine Festnummer - nicht angefasst");
        assertEquals(List.of("stadtfest-3", "stadtfest-7"), mitschrift);
        assertEquals(java.util.Set.of("stadtfest-3", "stadtfest-x7", "bootsrennen"),
                java.util.Set.copyOf(echt.kommende(JETZT).stream().map(Termin::schluessel)
                        .toList()));
        assertEquals(null, Festkalender.festnummer("stadtfest--7"));
        assertEquals(null, Festkalender.festnummer("stadtfest-+7"));
        assertEquals(7L, Festkalender.festnummer("stadtfest-7"));

        // Ein zweiter Neustart mit derselben Zeile schreibt sie wieder - nichts verloren.
        kalender = neuerKalender();
        kalender.abgleich(List.of(offen), JETZT);
        assertEquals(2, imKalender(JETZT).size());
    }

    @Test
    @DisplayName("31ua-93 - zu langer Titel: eine Protokollzeile mit beiden Satzpfaden, kein"
            + " Wurf, keine Wiederholung je Takt; ein Wurf der Ablage laesst den Merker stehen")
    void unbrauchbarUndGestoert() {
        String lang = "x".repeat(40);
        Festablage.Fest fest = new Festablage.Fest(4L, UUID.randomUUID(), lang, "klein",
                25_000L, WELT, 0, 64, 0, JETZT.plus(Duration.ofHours(2)),
                JETZT.plus(Duration.ofHours(3)), Festablage.GEPLANT);
        kalender.abgleich(List.of(fest), JETZT);
        assertEquals(1, warnungen.size());
        assertTrue(warnungen.get(0).startsWith("Das Stadtfest 4 fehlt im Kalender: "),
                warnungen.get(0));
        assertTrue(warnungen.get(0).endsWith(". Kuerze stadtmenue.fest.kalender-titel oder"
                + " stadtmenue.fest.kalender-text in der sprache.yml."), warnungen.get(0));
        kalender.abgleich(List.of(fest), JETZT.plusSeconds(5L));
        assertEquals(1, warnungen.size(), "nicht alle fuenf Sekunden");
        assertTrue(imKalender(JETZT).isEmpty());

        Festablage.Fest kurz = new Festablage.Fest(5L, UUID.randomUUID(), "eins", "klein",
                25_000L, WELT, 0, 64, 0, JETZT.plus(Duration.ofHours(2)),
                JETZT.plus(Duration.ofHours(3)), Festablage.GEPLANT);
        naechsterWurf = new IllegalStateException("Datenbank weg");
        assertThrows(IllegalStateException.class,
                () -> kalender.abgleich(List.of(kurz), JETZT));
        assertTrue(imKalender(JETZT).isEmpty());
        kalender.abgleich(List.of(kurz), JETZT.plusSeconds(5L));
        assertEquals(List.of("stadtfest-5"),
                imKalender(JETZT).stream().map(Termin::schluessel).toList(),
                "der naechste Takt holt es nach");
    }

    @Test
    @DisplayName("31ua-96 - Absage-Ansage: genau EINE Zeile, Bild woertlich - auch fuer ein Paket,"
            + " das nicht mehr unter stadtfest.pakete steht (ob sie hinausgeht, sagt die"
            + " Festdrossel) [E24, E25]")
    void absageAnsage() {
        Festansage ansage = new Festansage(Sprachprobe.spracheAusDemJar());
        Festablage.Fest gross = new Festablage.Fest(8L, UUID.randomUUID(), "eins", "gross",
                100_000L, WELT, 0, 64, 0, JETZT.plus(Duration.ofHours(30)),
                JETZT.plus(Duration.ofHours(31)), Festablage.GEPLANT);
        List<net.kyori.adventure.text.Component> zeilen = ansage.absage(gross, zeit -> UHRZEIT);
        assertEquals(1, zeilen.size());
        assertEquals("Das Stadtfest (gross) in eins am 09.12. 21:00 faellt aus - es wurde"
                + " abgesagt.", net.kyori.adventure.text.serializer.plain
                .PlainTextComponentSerializer.plainText().serialize(zeilen.get(0)));
        Festablage.Fest weg = new Festablage.Fest(10L, gross.kasse(), "eins", "riesig",
                25_000L, WELT, 0, 64, 0, gross.beginn(), gross.ende(), Festablage.GEPLANT);
        assertEquals("Das Stadtfest (riesig) in eins am 09.12. 21:00 faellt aus - es wurde"
                + " abgesagt.", net.kyori.adventure.text.serializer.plain
                .PlainTextComponentSerializer.plainText().serialize(ansage.absage(weg,
                        zeit -> UHRZEIT).get(0)));
    }

    @Test
    @DisplayName("31ua-97 - Nahtprobe Absage: ueber das Festbuch gross (angesagt) absagen gibt"
            + " genau EINE Ansage, klein (nie angesagt) absagen keine [E24, E25]")
    void absageNaht() {
        java.util.Map<String, Festwerte.Paket> pakete = new java.util.LinkedHashMap<>();
        pakete.put("klein", new Festwerte.Paket(25_000L, 5, 0));
        pakete.put("gross", new Festwerte.Paket(100_000L, 15, 24));
        Festwerte w = new Festwerte(true, 30, 90, 60, pakete, 48);
        Festbuch mit = new Festbuch(feste, () -> w, stadtkasse, new Speicherzug());
        Festansage ansage = new Festansage(Sprachprobe.spracheAusDemJar());
        List<net.kyori.adventure.text.Component> an = new ArrayList<>();
        // Wie im Plugin: Buchung ueber Zeilen und Drossel, Absage nur, wenn angesagt.
        // [E31] Derselbe Haken wie im Plugin (Festansage.kuendige); gesendet wird nichts.
        Festdrossel drossel = new Festdrossel(() -> JETZT);
        mit.gibNachBuchung(f -> ansage.kuendige(f, mit.werte(), drossel, zeit -> UHRZEIT,
                warnungen::add, zeilen -> { }));
        mit.gibNachAbsage(f -> {
            if (drossel.absage(f)) {
                an.addAll(ansage.absage(f, zeit -> UHRZEIT));
            }
        });
        Parzelle eins = stadt(anna, "annastadt");
        Parzelle zwei = stadt(bert, "bertstadt");
        Festablage.Fest g = mit.buche(eins, anna, "gross", WELT, 1, 64, 1,
                JETZT.plus(Duration.ofHours(30)), 100_000L, JETZT).fest().orElseThrow();
        Festablage.Fest k = mit.buche(zwei, bert, "klein", WELT, 1, 64, 1,
                JETZT.plus(Duration.ofHours(3)), 25_000L, JETZT).fest().orElseThrow();
        assertEquals(Festbuch.Bescheid.ABGESAGT, mit.sageAb(zwei, bert, k.id(), JETZT)
                .bescheid());
        assertTrue(an.isEmpty(), "klein: keine Ansage");
        assertEquals(Festbuch.Bescheid.ABGESAGT, mit.sageAb(eins, anna, g.id(), JETZT)
                .bescheid());
        assertEquals(1, an.size(), "gross: genau eine Ansage");
        assertTrue(warnungen.isEmpty(), warnungen.toString());
    }

    @Test
    @DisplayName("31ua-94 - Anschluss: der Abgleich laeuft im Fest-Takt mit eigenem Fang; die"
            + " Ankuendigung nach der Buchung protokolliert einen Wurf mit dem Typnamen")
    void anschluss() {
        String p = Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        String aufruf = "kalender.abgleich(buch.offene(), uhr.instant());";
        assertEquals(1, Quellen.zaehle(p, aufruf));
        int takt = p.indexOf("festTaktLauf = getServer()");
        int abgleich = p.indexOf(aufruf);
        assertTrue(takt > 0 && abgleich > takt, "im Lauf des Fest-Takts");
        assertTrue(p.indexOf("Stadtfest-Kalender gestoert", abgleich) > abgleich);
        int haken = p.indexOf("buch.gibNachBuchung(fest -> {");
        int typ = p.indexOf("fehler.getClass().getSimpleName()", haken);
        assertTrue(haken > 0 && typ > haken && typ < p.indexOf("Festkalender kalender", haken),
                "der Typname steht im Haken nach der Buchung");
        // [E24 Block 2] Der Haken nach der Absage: genau einmal, im Aufbau des Fest-Takts.
        String absage = "buch.gibNachAbsage(fest -> {";
        assertEquals(1, Quellen.zaehle(p, absage));
        // [E26] Zwei: der Haken nach der Absage und die Sendestelle des Festendes (Stadtende).
        assertEquals(2, Quellen.zaehle(p, "ansage.absage(fest,"));
        int a = p.indexOf(absage);
        assertTrue(a > p.indexOf("private void richteFestTaktEin()") && a < takt);
        String b = Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals("Festbuch.java"))
                .findFirst().orElseThrow());
        assertEquals(1, Quellen.zaehle(b, "nachAbsage.accept("), "genau eine Stelle ruft ihn");
    }
}
