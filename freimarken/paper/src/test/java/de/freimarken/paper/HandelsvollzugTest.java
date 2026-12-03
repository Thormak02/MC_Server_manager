package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Handelskasse;
import de.freimarken.kern.Handelsrechnung;
import de.freimarken.kern.Handelsrechnung.Stapel;
import de.freimarken.kern.Kassenattrappe;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Spielerhandel;
import de.freimarken.kern.Spielerhandel.Posten;
import de.freimarken.kern.Spielerhandel.Zustand;
import de.freimarken.kern.Zug;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Abfolge der Uebergabe. Mitgeschrieben wird VOR jedem Schritt, sonst waere einer, der
 * wirft, unsichtbar. Den ganzen Handel mit Gegenstaenden spielt {@link HandelTest}.
 */
@DisplayName("Die Uebergabe eines besiegelten Handels")
class HandelsvollzugTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BEN = new UUID(0L, 2L);
    private static final long SPERRE = 10L;

    private static final String ANNA_NEU = "Anna bekommt [Stapel[muster=Holz, menge=3]]";
    private static final String BEN_NEU =
            "Ben bekommt [Stapel[muster=Gold, menge=5], Stapel[muster=Holz, menge=5]]";
    private static final String ANNA_ALT = "Anna bekommt [Stapel[muster=Gold, menge=5]]";
    private static final String BEN_ALT = "Ben bekommt [Stapel[muster=Holz, menge=8]]";

    private final List<String> mitschrift = new ArrayList<>();
    private final List<LogRecord> protokollzeilen = new ArrayList<>();
    private final Map<UUID, SortedMap<Integer, Stapel<String>>> rucksack = new HashMap<>();
    private Kassenattrappe kasse;
    private Optional<HandelSatz> hindernis = Optional.empty();
    /** Die Schritte, die werfen - so, wie sie in der Mitschrift stehen. */
    private List<String> werfen = List.of();
    /** Ein Baufehler: So viele Stueck liegen je Platz mehr da, als gerechnet sind. */
    private int zuviel;
    /** Beim Festschreiben reisst die Verbindung ab, und danach schweigt die Datenbank. */
    private boolean verbindungReisst;
    private boolean merkt = true;
    private long uhr;

    private Spielerhandel<String> handel;
    private Handelsvollzug<String> vollzug;

    private void schritt(String was) {
        mitschrift.add(was);
        if (werfen.contains(was)) {
            throw new IllegalStateException(was);
        }
    }

    private static String wer(UUID kennung) {
        return kennung.equals(ANNA) ? "Anna" : "Ben";
    }

    private final class Gepaeck implements Handelsvollzug.Gepaeck<String> {

        @Override
        public Optional<HandelSatz> hindernis(UUID a, UUID b) {
            return hindernis;
        }

        @Override
        public SortedMap<Integer, Stapel<String>> inhalt(UUID wer) {
            return new TreeMap<>(rucksack.get(wer));
        }

        @Override
        public Handelsrechnung<String> rechnung(UUID wer) {
            return new Handelsrechnung<>(2, String::equals, ware -> 64);
        }

        @Override
        public Handelsvollzug.Ladung<String> baue(UUID wer,
                                                  SortedMap<Integer, Stapel<String>> inhalt) {
            SortedMap<Integer, Stapel<String>> gebaut = new TreeMap<>(inhalt);
            gebaut.replaceAll((platz, stapel) ->
                    new Stapel<>(stapel.muster(), stapel.menge() + zuviel));
            return new Handelsvollzug.Ladung<>() {
                @Override
                public SortedMap<Integer, Stapel<String>> inhalt() {
                    return gebaut;
                }

                @Override
                public void setze() {
                    schritt(wer(wer) + " bekommt " + gebaut.values());
                    rucksack.put(wer, gebaut);
                }
            };
        }

        @Override
        public String beschreibe(Posten<String> posten) {
            return posten.menge() + "x " + posten.ware();
        }

        @Override
        public void speichere(UUID wer) {
            schritt("speichere " + wer(wer));
        }
    }

    private final class Tisch implements Handelsvollzug.Tisch<String> {

        @Override
        public void beende(Spielerhandel<String> welcher, HandelSatz satz) {
            welcher.schliesse();
            schritt("ENDE " + satz);
        }

        @Override
        public void sage(Spielerhandel<String> welcher, HandelSatz satz, UUID wen) {
            schritt(satz + " " + wer(wen));
        }
    }

    @BeforeEach
    void aufbau() {
        mitschrift.clear();
        rucksack.put(ANNA, new TreeMap<>(Map.of(0, new Stapel<>("Gold", 5))));
        rucksack.put(BEN, new TreeMap<>(Map.of(1, new Stapel<>("Holz", 8))));
        kasse = new Kassenattrappe(1_000L) {
            @Override
            public boolean eroeffne(UUID spieler) {
                if (verbindungReisst) {
                    throw new IllegalStateException("Verbindung weg");
                }
                return super.eroeffne(spieler);
            }
        };
        kasse.eroeffne(ANNA);
        kasse.eroeffne(BEN);
        Speicherzug echter = new Speicherzug();
        Handelskasse handelskasse = new Handelskasse(kasse, new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                mitschrift.add("Geld");
                T ergebnis = echter.fuehreAus(tat);
                if (verbindungReisst) {
                    throw new Ungewiss(new IllegalStateException("Verbindung weg"));
                }
                return ergebnis;
            }
        }, Handelsprobe.merker(merkt), Optional.empty());
        protokollzeilen.clear();
        Logger protokoll = Handelsprobe.schreibtIn(protokollzeilen);
        vollzug = new Handelsvollzug<>(new Gepaeck(), handelskasse,
                new Handelsklaerung(handelskasse, kennung -> {
                    schritt("geklaert");
                    return wer(kennung);
                }, String::valueOf, protokoll),
                new Tisch(), HandelsvollzugTest::wer, String::valueOf, () -> uhr, protokoll);
        handel = new Spielerhandel<>(ANNA, BEN,
                Optional.of(new Spielerhandel.Geldstand(1_000L, 1_000L)), 10, SPERRE, uhr);
    }

    /** Anna gibt 5 Gold und 100, Ben 3 von 8 Holz. */
    private void besiegelt() {
        handel.lege(ANNA, 0, "Gold", 5, true, uhr);
        handel.mark(ANNA, 100L, uhr);
        for (int i = 0; i < 3; i++) {
            handel.lege(BEN, 1, "Holz", 8, false, uhr);
        }
        uhr += SPERRE;
        handel.bestaetige(ANNA, uhr);
        handel.bestaetige(BEN, uhr);
        assertEquals(Zustand.BESIEGELT, handel.zustand());
    }

    private List<String> vollziehe() {
        vollzug.vollziehe(handel);
        return mitschrift;
    }

    private void nichtsGewechselt() {
        wareGeblieben();
        assertEquals(List.of(1_000L, 1_000L),
                List.of(kasse.guthaben(ANNA), kasse.guthaben(BEN)));
    }

    private void wareGeblieben() {
        assertEquals(List.of(new Stapel<>("Gold", 5)), List.copyOf(rucksack.get(ANNA).values()));
        assertEquals(List.of(new Stapel<>("Holz", 8)), List.copyOf(rucksack.get(BEN).values()));
    }

    @Test
    @DisplayName("Erst das Geld, dann die Ware, dann ist er zu - und beide werden gespeichert")
    void gelungen() {
        besiegelt();

        assertEquals(List.of("Geld", ANNA_NEU, BEN_NEU, "ENDE VOLLZOGEN", "speichere Anna",
                "speichere Ben"), vollziehe());
        assertEquals(List.of(900L, 1_090L), List.of(kasse.guthaben(ANNA), kasse.guthaben(BEN)));
        assertEquals(Zustand.ZU, handel.zustand());
    }

    @Test
    @DisplayName("Was nach der Uebergabe wirft, haelt nichts mehr auf und nimmt nichts zurueck")
    void wurfDanach() {
        for (String schritt : List.of("ENDE VOLLZOGEN", "speichere Anna", "speichere Ben")) {
            aufbau();
            besiegelt();
            werfen = List.of(schritt);

            assertEquals(List.of("Geld", ANNA_NEU, BEN_NEU, "ENDE VOLLZOGEN", "speichere Anna",
                    "speichere Ben"), vollziehe(), schritt);
            assertEquals(Zustand.ZU, handel.zustand());
        }
    }

    @Test
    @DisplayName("Laesst sich ein Rucksack nicht setzen, liegt in BEIDEN wieder das Alte")
    void setzenWirft() {
        besiegelt();
        werfen = List.of(BEN_NEU);

        assertEquals(List.of("Geld", ANNA_NEU, BEN_NEU, ANNA_ALT, BEN_ALT, "Geld",
                "ENDE GESTOERT"), vollziehe());
        nichtsGewechselt();
    }

    @Test
    @DisplayName("Scheitert der Rueckweg des einen, bekommt der andere seinen trotzdem")
    void rueckwegWirft() {
        besiegelt();
        werfen = List.of(BEN_NEU, ANNA_ALT);

        assertEquals(List.of("Geld", ANNA_NEU, BEN_NEU, ANNA_ALT, BEN_ALT, "Geld",
                "ENDE GESTOERT"), vollziehe());
    }

    @Test
    @DisplayName("Sind sie nicht mehr beisammen, ist er zu, und nichts wurde angefasst")
    void hindernis() {
        for (HandelSatz satz : List.of(HandelSatz.AUSEINANDER, HandelSatz.GESCHLOSSEN)) {
            aufbau();
            besiegelt();
            hindernis = Optional.of(satz);

            assertEquals(List.of("ENDE " + satz), vollziehe());
            nichtsGewechselt();
        }
    }

    @Test
    @DisplayName("Fehlt Ware, faellt GENAU dieser Posten heraus, und es geht weiter")
    void wareFehlt() {
        rucksack.get(BEN).put(0, new Stapel<>("Stein", 2));
        handel.lege(BEN, 0, "Stein", 2, true, uhr);
        besiegelt();
        rucksack.get(BEN).put(1, new Stapel<>("Holz", 2));

        assertEquals(List.of("WARE_FEHLT Ben"), vollziehe());
        assertEquals(Zustand.OFFEN, handel.zustand());
        assertEquals(List.of(new Posten<>(0, 2, "Stein")), handel.posten(BEN));
        assertEquals(List.of(new Posten<>(0, 5, "Gold")), handel.posten(ANNA));
        assertTrue(handel.gesperrt(uhr), "beide sollen es sich neu ansehen");
    }

    @Test
    @DisplayName("Passt es bei einem nicht hinein, ist noch kein Geld bewegt")
    void keinPlatz() {
        rucksack.get(BEN).put(0, new Stapel<>("Stein", 64));
        besiegelt();

        assertEquals(List.of("KEIN_PLATZ Ben"), vollziehe());
        assertEquals(Zustand.OFFEN, handel.zustand());
    }

    @Test
    @DisplayName("Weicht das Gebaute von den Rucksaecken ab, wird nichts uebergeben")
    void summeFalsch() {
        for (int fehler : List.of(1, -1)) {
            aufbau();
            besiegelt();
            zuviel = fehler;

            assertEquals(List.of("ENDE GESTOERT"), vollziehe(), "Stueck zu viel: " + fehler);
            nichtsGewechselt();
        }
    }

    @Test
    @DisplayName("Reicht das Guthaben nicht mehr, bleibt die Ware, und es geht weiter")
    void nichtGedeckt() {
        besiegelt();
        kasse.abbuchen(ANNA, 950L, Buchungsgrund.SHOP_GEKAUFT);

        assertEquals(List.of("Geld", "ZU_WENIG_MARK Anna"), vollziehe());
        assertEquals(Zustand.OFFEN, handel.zustand());
        wareGeblieben();
    }

    @Test
    @DisplayName("Ist die Zahlung ungewiss, bleibt die Ware")
    void ungewiss() {
        besiegelt();
        verbindungReisst = true;

        assertEquals(List.of("Geld", "ENDE UNGEWISS"), vollziehe());
        wareGeblieben();

        // Der naechste Handel klaert ihn zuerst. Das steht im Protokoll, und selbst wenn die
        // Zeile scheitert, ist der neue Handel vollzogen.
        for (List<String> wurf : List.of(List.<String>of(), List.of("geklaert"))) {
            verbindungReisst = false;
            aufbau();
            verbindungReisst = true;
            besiegelt();
            vollziehe();
            verbindungReisst = false;
            werfen = wurf;
            handel = new Spielerhandel<>(ANNA, BEN,
                    Optional.of(new Spielerhandel.Geldstand(900L, 1_000L)), 10, SPERRE, uhr);
            besiegelt();

            assertTrue(vollziehe().contains("geklaert"));
            assertTrue(vollziehe().contains("ENDE VOLLZOGEN"));
            assertEquals(List.of(900L, 1_090L),
                    List.of(kasse.guthaben(ANNA), kasse.guthaben(BEN)));
            assertEquals(wurf.isEmpty(), protokollzeilen.stream().anyMatch(zeile ->
                    zeile.getMessage().startsWith("Der ungewisse Handel ist geklaert")));
        }
    }

    @Test
    @DisplayName("Das Protokoll sagt, ob der ungewisse Handel einen Neustart uebersteht - und kein Wurf dabei meldet ihn anders")
    void ungewissGemerkt() {
        besiegelt();
        verbindungReisst = true;
        vollziehe();
        assertTrue(protokollzeilen.getLast().getMessage().contains("auch nach einem Neustart"));

        merkt = false;
        for (List<String> wurf : List.of(List.<String>of(), List.of("geklaert"))) {
            verbindungReisst = false;
            werfen = wurf;
            aufbau();
            besiegelt();
            verbindungReisst = true;

            assertEquals("ENDE UNGEWISS", vollziehe().getLast());
            assertEquals(1, protokollzeilen.size());
            assertEquals(wurf.isEmpty(),
                    protokollzeilen.getLast().getMessage().contains("mit id ueber"));
        }
    }

    @Test
    @DisplayName("Wer nach dem Besiegeln noch abbricht, behaelt alles")
    void abgebrochen() {
        besiegelt();
        handel.schliesse();

        assertEquals(List.of(), vollziehe());
        nichtsGewechselt();
    }
}
