package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was von den Freistaedten auf der Karte steht - reine Rechnung [Plan 15 Zeile 18a, K7].
 *
 * <p>Die Koordinaten stehen als Zahlen da, gerechnet von Hand aus dem Plan der Freistaedte:
 * Feld 256, Leere 32, also eine Rasterweite von 288. Feld 3 beginnt bei 864, Feld 4 bei
 * 1152; die Mitte eines Feldes ist der kleinere der zwei mittleren Bloecke (+127).
 */
@DisplayName("Das Kartenbild")
class KartenbildTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID KASSE_A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID KASSE_B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID KASSE_C = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private static final Stadtfeldplan PLAN = Stadtfeldplan.freistaedte();

    /** Ein Banner dieser Probe - mit Farben, die die ausgelieferte Datei nicht traegt. */
    private static final Kosmetikposten.Stadtbanner STERN = new Kosmetikposten.Stadtbanner(
            "#112233", List.of(new Kosmetikposten.Zeichen(Bannerform.KREIS, "#445566")));

    /** Die Kartenwerte dieser Probe - eigene, nicht die Vorgabe [R3, K7-Fund 6]. */
    private static final Kosmetikwerte.Kartenwerte KARTE =
            new Kosmetikwerte.Kartenwerte(true, "#123456", 40, 70, 3);

    /**
     * Eigene Posten und eigene Kartenwerte [R3, K7-Fund 6]: Wer die ausgelieferte
     * vorgabe-farbe oder die Farbe eines ausgelieferten Postens aendert, aendert nichts an
     * dem, was diese Proben pruefen - also darf es sie auch nicht rot machen.
     */
    private static final Kosmetikwerte WERTE = new Kosmetikwerte(List.of(
            new Kosmetikposten("kartenfarbe-probe", Kosmetikart.KARTENFARBE, 4L, Map.of(),
                    new Kosmetikposten.Kartenfarbe("#2a4b6c")),
            new Kosmetikposten("stadtbanner-probe", Kosmetikart.STADTBANNER, 5L, Map.of(),
                    STERN)),
            Kosmetikwerte.VORGABE.anzeige(), Kosmetikwerte.VORGABE.spur(),
            Kosmetikwerte.VORGABE.feuerwerk(), KARTE);

    private static Parzelle stadt(long id, int x, int z, String name, UUID kasse,
                                  Zustand zustand) {
        return new Parzelle(id, "freimarken:freistaedte", x, z, ANNA, Set.of(), 400_000L,
                Instant.EPOCH, Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, zustand, name,
                Parzelle.KEINE_RECHTE, kasse, Parzelle.KEINE_REGELN, Parzelle.NIE_BESUCHT);
    }

    private static List<Stadtmarke> marken(List<Parzelle> staedte,
                                           Map<UUID, Map<Kosmetikart, String>> auswahl) {
        return Kartenbild.marken(staedte, auswahl, stadt -> 0, WERTE, PLAN);
    }

    @Test
    @DisplayName("1 - das Rechteck endet an der FELDKANTE und nicht an der Wand der Nachbarin")
    void rechteckEndetAnDerFeldkante() {
        List<Stadtmarke> marken = marken(List.of(
                stadt(7L, 3, 4, "carastadt", KASSE_A, Zustand.AKTIV),
                stadt(8L, -1, -2, "dorfheim", KASSE_B, Zustand.AKTIV)), Map.of());

        Stadtmarke cara = marken.get(0);
        assertEquals(List.of(864, 1152, 1120, 1408, 991, 1279), List.of(cara.x1(), cara.z1(),
                cara.x2(), cara.z2(), cara.mitteX(), cara.mitteZ()),
                "Feld 3/4: 864 + 256 = 1120 und nicht 1152, der Anfang von Feld 4");
        Stadtmarke dorf = marken.get(1);
        assertEquals(List.of(-288, -576, -32, -320, -161, -449), List.of(dorf.x1(),
                dorf.z1(), dorf.x2(), dorf.z2(), dorf.mitteX(), dorf.mitteZ()),
                "auch auf der negativen Seite: -288 + 256 = -32");
    }

    @Test
    @DisplayName("2 - nur AKTIVE Staedte, und nur sie werden nach Buergern gefragt")
    void nurAktive() {
        List<String> gefragt = new ArrayList<>();
        List<Stadtmarke> marken = Kartenbild.marken(List.of(
                        stadt(7L, 1, 1, "aktivstadt", KASSE_A, Zustand.AKTIV),
                        stadt(8L, 2, 1, "kuendigstadt", KASSE_B, Zustand.GEKUENDIGT),
                        stadt(9L, 3, 1, "verfallstadt", KASSE_C, Zustand.VERFALLEN)),
                Map.of(), stadt -> {
                    gefragt.add(stadt.name());
                    return 3;
                }, WERTE, PLAN);

        assertEquals(List.of("aktivstadt"), marken.stream().map(Stadtmarke::name).toList());
        assertEquals(List.of("aktivstadt"), gefragt);
        assertEquals(3, marken.get(0).buerger());
    }

    @Test
    @DisplayName("3 - Vorgabefarbe ohne Kauf, Kaufsfarbe mit - und ein unbekannter Posten zeigt nichts")
    void vorgabeGegenKaufsfarbe() {
        Kosmetikwerte andereVorgabe = new Kosmetikwerte(WERTE.posten(), WERTE.anzeige(),
                WERTE.spur(), WERTE.feuerwerk(),
                new Kosmetikwerte.Kartenwerte(true, "#654321", 40, 70, 3));
        List<Parzelle> staedte = List.of(
                stadt(1L, 1, 1, "ohnekauf", KASSE_A, Zustand.AKTIV),
                stadt(2L, 2, 1, "probestadt", KASSE_B, Zustand.AKTIV),
                stadt(3L, 3, 1, "weggestadt", KASSE_C, Zustand.AKTIV));
        Map<UUID, Map<Kosmetikart, String>> auswahl = Map.of(
                KASSE_B, Map.of(Kosmetikart.KARTENFARBE, "kartenfarbe-probe"),
                // Ein Posten, den die Datei nicht mehr kennt, wird nicht gezeigt - die
                // Stadt hat ihn weiter, die Flaeche traegt die Vorgabe.
                KASSE_C, Map.of(Kosmetikart.KARTENFARBE, "kartenfarbe-weg"),
                // Die Auswahl haengt an der KASSE, nicht an der Besitzerin.
                ANNA, Map.of(Kosmetikart.KARTENFARBE, "kartenfarbe-probe"));

        assertEquals(List.of("#123456", "#2a4b6c", "#123456"), Kartenbild.marken(staedte,
                        auswahl, stadt -> 0, WERTE, PLAN).stream()
                .map(Stadtmarke::flaeche).toList());
        assertEquals(List.of("#654321", "#2a4b6c", "#654321"), Kartenbild.marken(staedte,
                        auswahl, stadt -> 0, andereVorgabe, PLAN).stream()
                .map(Stadtmarke::flaeche).toList(), "die vorgabe-farbe kommt aus den Werten");
    }

    @Test
    @DisplayName("4 - ein Posten unter einer ANDEREN Art zeigt weder Farbe noch Banner")
    void andereArtZeigtNichts() {
        // Dieselbe Regel wie am Namen (Namensbild.gezeigt): Steht der Name in der Datei
        // jetzt unter einer anderen Art, ist er nicht zu sehen.
        Kosmetikwerte umgestellt = WERTE.mitPosten(List.of(
                new Kosmetikposten("kartenfarbe-probe", Kosmetikart.STADTBANNER, 4L, Map.of(),
                        new Kosmetikposten.Stadtbanner("#2a4b6c", List.of(
                                new Kosmetikposten.Zeichen(Bannerform.RAND, "#000000"))))));
        Stadtmarke marke = Kartenbild.marken(
                List.of(stadt(1L, 1, 1, "probestadt", KASSE_A, Zustand.AKTIV)),
                Map.of(KASSE_A, Map.of(Kosmetikart.KARTENFARBE, "kartenfarbe-probe")),
                stadt -> 0, umgestellt, PLAN).get(0);

        assertEquals("#123456", marke.flaeche(), "die vorgabe-farbe DIESER Werte");
        assertEquals(Optional.empty(), marke.banner());
    }

    @Test
    @DisplayName("5 - das Banner kommt aus der Auswahl der Kasse")
    void bannerAusDerAuswahl() {
        List<Stadtmarke> marken = marken(List.of(
                        stadt(1L, 1, 1, "sternstadt", KASSE_A, Zustand.AKTIV),
                        stadt(2L, 2, 1, "leerstadt", KASSE_B, Zustand.AKTIV)),
                Map.of(KASSE_A, Map.of(Kosmetikart.STADTBANNER, "stadtbanner-probe",
                        Kosmetikart.KARTENFARBE, "kartenfarbe-probe")));

        assertEquals(Optional.of(new Kosmetikposten.Stadtbanner("#112233", List.of(
                        new Kosmetikposten.Zeichen(Bannerform.KREIS, "#445566")))),
                marken.get(0).banner());
        assertEquals("#2a4b6c", marken.get(0).flaeche());
        assertEquals(Optional.empty(), marken.get(1).banner());
    }

    @Test
    @DisplayName("6 - die Kennung kommt aus der KASSE, nicht aus der Nummer der Parzelle")
    void kennungAusDerKasse() {
        List<Stadtmarke> marken = marken(List.of(
                stadt(7L, 1, 1, "carastadt", KASSE_A, Zustand.AKTIV),
                stadt(7L, 2, 1, "caraheim", KASSE_B, Zustand.AKTIV)), Map.of());

        assertEquals("stadt-00000000-0000-0000-0000-00000000000a", marken.get(0).id());
        assertEquals("banner-00000000-0000-0000-0000-00000000000a", marken.get(0).bannerId());
        assertEquals("stadt-00000000-0000-0000-0000-00000000000b", marken.get(1).id(),
                "dieselbe Parzellennummer, eine andere Kasse - eine andere Marke");
    }

    @Test
    @DisplayName("7 - eine Marke ohne Kasse oder mit einer Farbe, die keine ist, kommt nicht zustande")
    void stadtmarkeRiegel() {
        assertThrows(IllegalArgumentException.class, () -> new Stadtmarke(null, "x", 0, 0,
                256, 256, 127, 127, "#395948", Optional.empty(), 0));
        assertThrows(IllegalArgumentException.class, () -> new Stadtmarke(KASSE_A, "x", 0,
                0, 256, 256, 127, 127, "gruen", Optional.empty(), 0));
        Stadtmarke marke = new Stadtmarke(KASSE_A, "x", 0, 0, 256, 256, 127, 127,
                " #39594F ", Optional.empty(), 0);
        assertEquals("#39594f", marke.flaeche(), "klein und ohne Rand abgelegt");
        assertEquals(0x39594f, marke.farbwert());
    }
}
