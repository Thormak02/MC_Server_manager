package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buendnisablage;
import de.freimarken.kern.Buendnisbuch;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikstueck;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zellquader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Lauf, der die Freistaedte auf die Karte bringt - ohne Server und ohne BlueMap
 * [Plan 15 Zeile 18a, K7].
 *
 * <p>Das Ziel ist eine Mitschrift; was BlueMap daraus macht, prueft {@code StadtkarteTest}.
 * Hier stehen die Fragen des Laufs: wann er schreibt, was er liest, und dass er nie wirft.
 */
@DisplayName("Der Kartenlauf")
class KartenlaufTest {

    private static final String STADTWELT = "freimarken:freistaedte";
    private static final UUID ANNA = Spielerprobe.kennungAus(1);
    private static final UUID BERT = Spielerprobe.kennungAus(2);
    private static final UUID CARA = Spielerprobe.kennungAus(3);

    /** Die Kartenwerte dieser Probe - eigene, nicht die Vorgabe [R3, K7-Fund 6]. */
    private static final Kosmetikwerte.Kartenwerte KARTE =
            new Kosmetikwerte.Kartenwerte(true, "#123456", 40, 70, 3);

    /**
     * Eigene Werte mit EINEM eigenen Posten [R3, K7-Fund 6]: Wer die ausgelieferte
     * vorgabe-farbe oder eine ausgelieferte Kartenfarbe aendert, aendert nichts an dem, was
     * diese Proben pruefen.
     */
    private static final Kosmetikwerte WERTE = new Kosmetikwerte(List.of(
            new Kosmetikposten("kartenfarbe-probe", Kosmetikart.KARTENFARBE, 4L,
                    java.util.Map.of(), new Kosmetikposten.Kartenfarbe("#2a4b6c"))),
            Kosmetikwerte.VORGABE.anzeige(), Kosmetikwerte.VORGABE.spur(),
            Kosmetikwerte.VORGABE.feuerwerk(), KARTE);

    /**
     * Ein Ziel, das jeden Stand mitschreibt - und auf Wunsch wirft, NACH der Mitschrift.
     * Die Rueckmeldung eines Scheiterns nebenher haelt es fest; die Probe ruft sie selbst
     * [R3].
     */
    private static final class Zielprobe implements Kartenziel {

        private final List<Stand> gezeigt = new ArrayList<>();
        private final List<Runnable> rueckmeldungen = new ArrayList<>();
        private Throwable wirft;

        @Override
        public void zeige(Stand stand, Runnable gescheitert) {
            gezeigt.add(stand);
            rueckmeldungen.add(gescheitert);
            if (wirft instanceof RuntimeException laufzeit) {
                throw laufzeit;
            }
            if (wirft instanceof Error fehler) {
                throw fehler;
            }
        }

        @Override
        public void beende() {
        }

        @Override
        public boolean angemeldet() {
            return true;
        }
    }

    private Wirtschaftsstand wirtschaft;
    private SpeicherLager lager;
    private SpeicherGrundstuecke grundstuecke;
    private Kosmetikattrappe ablage;
    private Freistadtbuch buch;
    private Zielprobe ziel;
    private AtomicReference<Kosmetikwerte> werte;
    private List<LogRecord> protokolliert;
    private Kartenlauf lauf;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        wirtschaft = new Wirtschaftsstand(Wirtschaftswerte.VORGABE);
        lager = new SpeicherLager();
        grundstuecke = new SpeicherGrundstuecke();
        ablage = new Kosmetikattrappe();
        buch = new Freistadtbuch(Feldgrenze.freistaedte(), lager,
                new SpeicherKasse(10_000_000L), new Stadtkasse(new SpeicherKasse(0L)),
                Warpverzeichnis.ausWelten(List.of("altfurt", "freistaedte")),
                wirtschaft, ablage, new Speicherzug());
        buch.gibGrundstuecke(grundstuecke);
        ziel = new Zielprobe();
        werte = new AtomicReference<>(WERTE);
        protokolliert = new ArrayList<>();
        Logger protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokolliert.add(satz);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        lauf = new Kartenlauf(buch, ablage, werte::get, Sprachprobe.spracheAusDemJar(),
                ziel, STADTWELT, protokoll);
    }

    private Parzelle gegruendet(String name, UUID wer) {
        return buch.gruende(STADTWELT, wer, name, 99).stadt().orElseThrow();
    }

    @Test
    @DisplayName("1 - der Stand: je aktive Stadt Flaeche, Farbe, Zahl und Zeile aus der Sprachdatei")
    void derStand() {
        Parzelle anna = gegruendet("annastadt", ANNA);
        // Bert schneidet sich ein Grundstueck - damit hat annastadt EINEN Stadtbuerger.
        grundstuecke.anlegen(STADTWELT, anna.id(), Zellquader.eineZelle(
                buch.plan().ersteZelle(anna.x()), buch.plan().ersteZelle(anna.z())),
                BERT, 5_000L);

        assertTrue(lauf.jetzt(false));

        assertEquals(1, ziel.gezeigt.size());
        Kartenziel.Stand stand = ziel.gezeigt.get(0);
        assertEquals("Freistaedte", stand.ebene());
        assertEquals(new Kosmetikwerte.Kartenwerte(true, "#123456", 40, 70, 3),
                stand.werte(), "die GELTENDEN Kartenwerte");
        assertEquals(1, stand.staedte().size());
        Kartenziel.Stadt stadt = stand.staedte().get(0);
        assertEquals("stadt-" + anna.kasse(), stadt.marke().id());
        assertEquals("annastadt", stadt.marke().name());
        assertEquals("#123456", stadt.marke().flaeche(), "ohne Kauf die Vorgabefarbe");
        assertEquals(1, stadt.marke().buerger());
        assertEquals(List.of("annastadt - 1 Stadtbuerger"), stadt.detail(),
                "die Zeile als KLARTEXT aus kosmetik.karte.detail, Einzahl");
        // Gefragt werden nur die Arten der STADT, in EINER Abfrage.
        assertEquals(List.of("auswahlAller [STADTBANNER, KARTENFARBE]"), ablage.mitschrift());
    }

    @Test
    @DisplayName("2 - bei gleicher Liste wird nicht geschrieben, erzwungen schon")
    void gleichUndErzwungen() {
        gegruendet("annastadt", ANNA);

        assertTrue(lauf.jetzt(false), "das erste Mal");
        assertFalse(lauf.imTakt(), "derselbe Stand im Takt");
        assertFalse(lauf.jetzt(false), "derselbe Stand ohne Zwang");
        assertEquals(1, ziel.gezeigt.size());

        assertTrue(lauf.jetzt(true), "erzwungen");
        assertEquals(2, ziel.gezeigt.size());
        assertEquals(ziel.gezeigt.get(0), ziel.gezeigt.get(1));
    }

    @Test
    @DisplayName("3 - eine angelegte Kartenfarbe, eine neue Stadt und eine verfallene aendern den Stand")
    void aenderungenSchreiben() {
        Parzelle anna = gegruendet("annastadt", ANNA);
        assertTrue(lauf.jetzt(false));

        assertTrue(ablage.echte().erwirb(new Kosmetikstueck(anna.kasse(),
                Kosmetikart.KARTENFARBE, "kartenfarbe-probe", ANNA, 4L, Instant.EPOCH)));
        assertTrue(ablage.echte().waehle(anna.kasse(), Kosmetikart.KARTENFARBE,
                "kartenfarbe-probe"));
        assertTrue(lauf.imTakt(), "die Kartenfarbe ist neu");
        assertEquals("#2a4b6c", ziel.gezeigt.get(1).staedte().get(0).marke().flaeche());

        Parzelle bert = gegruendet("bertstadt", BERT);
        assertTrue(lauf.imTakt(), "eine neue Stadt");
        assertEquals(List.of("annastadt", "bertstadt"), ziel.gezeigt.get(2).staedte()
                .stream().map(stadt -> stadt.marke().name()).toList());

        assertTrue(buch.lasseVerfallen(bert).geschrieben());
        assertTrue(lauf.imTakt(), "eine verfallene Stadt verschwindet im naechsten Takt");
        assertEquals(List.of("annastadt"), ziel.gezeigt.get(3).staedte().stream()
                .map(stadt -> stadt.marke().name()).toList());
    }

    @Test
    @DisplayName("4 - ein Neuladen mit karte.an false: keine Stadt, und die Ablage wird nicht gefragt")
    void karteAus() {
        gegruendet("annastadt", ANNA);
        assertTrue(lauf.jetzt(false));
        int gelesen = ablage.mitschrift().size();

        Kosmetikwerte vorher = werte.get();
        werte.set(new Kosmetikwerte(vorher.posten(), vorher.anzeige(), vorher.spur(),
                vorher.feuerwerk(), new Kosmetikwerte.Kartenwerte(false, "#123456", 40, 70,
                3)));
        assertTrue(lauf.jetzt(true));

        Kartenziel.Stand stand = ziel.gezeigt.get(1);
        assertFalse(stand.werte().an());
        assertEquals(List.of(), stand.staedte());
        assertEquals(gelesen, ablage.mitschrift().size(), "aus heisst: nicht lesen - "
                + ablage.mitschrift());
    }

    @Test
    @DisplayName("5 - wirft das Ziel oder die Ablage, wirft der Lauf nicht - eine Klage, dann Ruhe")
    void ohneZielKeinWurf() {
        gegruendet("annastadt", ANNA);
        ziel.wirft = new IllegalStateException("BlueMap schlaeft");

        assertFalse(lauf.jetzt(false));
        ziel.wirft = new NoClassDefFoundError("de/bluecolored/bluemap/api/BlueMapAPI");
        assertFalse(lauf.imTakt(), "auch ein LinkageError geht nicht in den Takt");

        List<String> klagen = stufe(Level.WARNING);
        assertEquals(1, klagen.size(), "EINE Klage fuer zwei Fehler: " + klagen);
        assertTrue(klagen.get(0).contains("IllegalStateException: BlueMap schlaeft"),
                "mit dem Typ: " + klagen.get(0));

        // Es geht wieder: geschrieben wird, obwohl sich nichts geaendert hat - das Ziel hat
        // den Stand nie sicher bekommen. Und eine Zeile sagt, dass es wieder geht.
        ziel.wirft = null;
        int vorher = ziel.gezeigt.size();
        assertTrue(lauf.imTakt());
        assertEquals(vorher + 1, ziel.gezeigt.size());
        assertEquals(1, stufe(Level.INFO).size(), stufe(Level.INFO).toString());
        assertTrue(stufe(Level.INFO).get(0).contains("wieder"), stufe(Level.INFO).toString());
        assertFalse(lauf.imTakt(), "danach wieder nur bei Aenderung");
    }

    @Test
    @DisplayName("6 - nach einem Fehler beim Zeigen schreibt der naechste Takt denselben Stand neu")
    void nachFehlerNeu() {
        gegruendet("annastadt", ANNA);
        assertTrue(lauf.jetzt(false));
        ziel.wirft = new IllegalStateException("einmal");
        assertFalse(lauf.jetzt(true));
        ziel.wirft = null;

        // Ohne Aenderung - und trotzdem geschrieben: Was beim Fehler hinausging, ist
        // ungewiss.
        assertTrue(lauf.imTakt());
        assertEquals(3, ziel.gezeigt.size());
    }

    @Test
    @DisplayName("7 - schweigt die Ablage, wirft der Lauf nicht und zeigt nichts - mit dem Typ in der Klage")
    void ablageSchweigt() {
        gegruendet("annastadt", ANNA);
        ablage.wirft(Kosmetikattrappe.Methode.AUSWAHL_ALLER,
                new IllegalStateException("die Datenbank antwortet nicht"));

        assertFalse(lauf.jetzt(true));
        assertFalse(lauf.imTakt());

        assertEquals(List.of(), ziel.gezeigt, "keine halbe Karte");
        List<String> klagen = stufe(Level.WARNING);
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).contains(
                "IllegalStateException: die Datenbank antwortet nicht"), klagen.get(0));
    }

    @Test
    @DisplayName("8 - die Zaehlform der Zeile folgt der Buergerzahl - mit einer Betreiberzeile, deren Formen sich unterscheiden")
    void zaehlformFolgtDerZahl() {
        // [Gegenprobe KL9] Die ausgelieferte Einzahl "{stadt} - 1 Stadtbuerger" und die
        // Mehrzahl mit {anzahl} = 1 sehen gleich aus - eine falsche Zahl in der Wahl der Form
        // waere mit ihnen unsichtbar. Darum hier zwei Formen, die sich im WORTLAUT
        // unterscheiden, wie ein Betreiber sie schreiben darf.
        Sprache eigen = Sprachprobe.mitZeilen(java.util.Map.of(
                "kosmetik.karte.detail.eins", "{stadt}: einer allein",
                "kosmetik.karte.detail.viele", "{stadt}: {anzahl} Leute"));
        Kartenlauf eigenerLauf = new Kartenlauf(buch, ablage, werte::get, eigen, ziel,
                STADTWELT, Logger.getAnonymousLogger());
        Parzelle anna = gegruendet("annastadt", ANNA);
        grundstuecke.anlegen(STADTWELT, anna.id(), Zellquader.eineZelle(
                buch.plan().ersteZelle(anna.x()), buch.plan().ersteZelle(anna.z())),
                BERT, 5_000L);
        gegruendet("bertstadt", BERT);

        assertTrue(eigenerLauf.jetzt(false));

        assertEquals(List.of(List.of("annastadt: einer allein"), List.of("bertstadt: 0 Leute")),
                ziel.gezeigt.get(0).staedte().stream().map(Kartenziel.Stadt::detail).toList(),
                "1 Stadtbuerger: die Einzahl; 0: die Mehrzahl mit der Zahl");
    }

    @Test
    @DisplayName("9 - meldet das Ziel ein Scheitern nebenher, schreibt der naechste Takt denselben Stand neu")
    void scheiternNebenherSchreibtNeu() {
        // [R3, K7-Fund 2] Das Ziel schreibt ausserhalb des Hauptfadens; der Lauf hat den
        // Stand da schon gemerkt. Ohne die Rueckmeldung schriebe er ihn bei gleichem Stand
        // nie wieder - und eine aufgegebene Stadt bliebe auf der Karte.
        gegruendet("annastadt", ANNA);
        assertTrue(lauf.jetzt(false));
        assertFalse(lauf.imTakt(), "die Vorbereitung: derselbe Stand, nichts geschrieben");

        ziel.rueckmeldungen.get(0).run();
        assertTrue(lauf.imTakt(), "das Scheitern verwirft den gemerkten Stand");
        assertEquals(2, ziel.gezeigt.size());
        assertEquals(ziel.gezeigt.get(0), ziel.gezeigt.get(1), "derselbe Stand, neu");
        assertFalse(lauf.imTakt(), "danach wieder nur bei Aenderung");

        // DIE GEGENRICHTUNG: Das Scheitern eines ALTEN Standes, auf den schon ein neuer
        // folgte, verwirft den neuen nicht - der meldet sich selbst.
        gegruendet("bertstadt", BERT);
        assertTrue(lauf.imTakt(), "eine neue Stadt");
        ziel.rueckmeldungen.get(1).run();
        assertFalse(lauf.imTakt(), "das Scheitern eines aelteren Standes schreibt nichts neu");
        assertEquals(3, ziel.gezeigt.size());
    }

    @Test
    @DisplayName("10 - drei Staedte, EINE Abfrage der Grundstuecke je Takt - keine je Stadt")
    void eineAbfrageJeTakt() {
        // [R3, K7-Fund 3] Bis R3 ging je Stadt eine Abfrage an die Datenbank, jede Minute,
        // im Hauptfaden. Die Mitschrift entsteht VOR dem Aufruf (Notiz
        // mitschrift-sieht-keinen-wurf).
        List<String> gefragt = new ArrayList<>();
        de.freimarken.kern.Grundstuecksattrappe beobachtet =
                new de.freimarken.kern.Grundstuecksattrappe() {
                    @Override
                    public List<de.freimarken.kern.Grundstueck> alle(String welt) {
                        gefragt.add("alle " + welt);
                        return super.alle(welt);
                    }

                    @Override
                    public List<de.freimarken.kern.Grundstueck> inStadt(long stadtId) {
                        gefragt.add("inStadt " + stadtId);
                        return super.inStadt(stadtId);
                    }
                };
        buch.gibGrundstuecke(beobachtet);
        Parzelle anna = gegruendet("annastadt", ANNA);
        gegruendet("bertstadt", BERT);
        gegruendet("carastadt", CARA);
        beobachtet.anlegen(STADTWELT, anna.id(), Zellquader.eineZelle(
                buch.plan().ersteZelle(anna.x()), buch.plan().ersteZelle(anna.z())),
                BERT, 5_000L);
        gefragt.clear();

        assertTrue(lauf.jetzt(false));
        assertEquals(List.of("alle " + STADTWELT), gefragt, "ein Takt, eine Abfrage");
        assertEquals(List.of(1, 0, 0), ziel.gezeigt.get(0).staedte().stream()
                .map(stadt -> stadt.marke().buerger()).toList(),
                "und die Zahlen stimmen trotzdem");
        assertFalse(lauf.imTakt());
        assertEquals(List.of("alle " + STADTWELT, "alle " + STADTWELT), gefragt,
                "der naechste Takt: wieder genau eine");
    }

    private static Buendnisbuch.Buendnis buendnis(String name, UUID... staedte) {
        UUID kennung = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        List<Buendnisablage.Mitglied> mitglieder = new ArrayList<>();
        for (int i = 0; i < staedte.length; i++) {
            mitglieder.add(new Buendnisablage.Mitglied(staedte[i], kennung, name, i == 0, 0L,
                    Instant.EPOCH));
        }
        return new Buendnisbuch.Buendnis(kennung, name, mitglieder);
    }

    private static List<String> detailVon(Kartenziel.Stand stand, String name) {
        return stand.staedte().stream().filter(s -> s.marke().name().equals(name))
                .findFirst().orElseThrow().detail();
    }

    @Test
    @DisplayName("41c-1 - der Buendnisname steht als eigene Zeile unter jeder Mitgliedsstadt,"
            + " ein neuer Name im naechsten Takt, ein Lesefehler laesst den letzten Stand")
    void buendnisAufDerKarte() {
        Parzelle anna = gegruendet("annastadt", ANNA);
        gegruendet("bertstadt", BERT);
        UUID fremd = Spielerprobe.kennungAus(77);
        AtomicReference<java.util.function.Supplier<List<Buendnisbuch.Buendnis>>> quelle =
                new AtomicReference<>(() -> List.of(buendnis("Hanse", fremd, anna.kasse())));
        List<String> gefragt = new ArrayList<>();
        lauf.gibBuendnisse(() -> {
            gefragt.add("alle");
            return quelle.get().get();
        });

        assertTrue(lauf.jetzt(false));
        Kartenziel.Stand stand = ziel.gezeigt.get(0);
        assertEquals(List.of("annastadt - 0 Stadtbuerger", "Buendnis Hanse"),
                detailVon(stand, "annastadt"), "die Zeile aus kosmetik.karte.buendnis darunter");
        assertEquals(List.of("bertstadt - 0 Stadtbuerger"), detailVon(stand, "bertstadt"),
                "ohne Buendnis keine zweite Zeile");
        assertEquals(List.of("alle"), gefragt, "EINE Frage je Stand, nicht je Stadt");

        quelle.set(() -> List.of(buendnis("Liga", anna.kasse())));
        assertTrue(lauf.imTakt(), "ein neuer Name aendert den Stand");
        assertEquals(List.of("annastadt - 0 Stadtbuerger", "Buendnis Liga"),
                detailVon(ziel.gezeigt.get(1), "annastadt"));

        quelle.set(() -> {
            throw new IllegalStateException("Verbindung weg");
        });
        assertFalse(lauf.imTakt(), "der letzte Stand bleibt - nichts zu schreiben");
        assertFalse(lauf.imTakt());
        assertEquals(2, ziel.gezeigt.size());
        List<String> warnungen = stufe(Level.WARNING);
        assertEquals(1, warnungen.size(), "die Klage kommt einmal");
        assertTrue(warnungen.get(0).contains("IllegalStateException"), warnungen.get(0));

        quelle.set(List::of);
        assertTrue(lauf.imTakt(), "aufgeloest: die Zeile geht weg");
        assertEquals(List.of("annastadt - 0 Stadtbuerger"),
                detailVon(ziel.gezeigt.get(2), "annastadt"));
        assertTrue(stufe(Level.INFO).contains("Karte: die Buendnisse lassen sich wieder lesen."));
    }

    private List<String> stufe(Level stufe) {
        return protokolliert.stream().filter(satz -> satz.getLevel() == stufe)
                .map(LogRecord::getMessage).toList();
    }
}
