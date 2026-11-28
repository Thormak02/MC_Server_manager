package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Regel hinter {@code /verknuepfen} - Code ziehen, Hash ablegen, Frist rechnen.
 *
 * <p>Zufall und Uhr sind Naehte: Der Code und die Frist jeder Probe stehen vorher fest.
 */
@DisplayName("Die Verknuepfung")
class VerknuepfungTest {

    private static final Instant MITTAGS = Instant.parse("2026-11-28T12:00:00Z");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000a001");

    /** sha256("ABCD2345"), mit hashlib gerechnet - siehe VerknuepfcodeTest. */
    private static final String HASH_ABCD2345 =
            "a00d76646eba91b057841554d5c8334f498dc592ed744bce404f21fe271cd36e";

    /** Ein Zufall, der immer ABCD2345 ergibt - und danach wieder von vorn. */
    private static Verknuepfcode.Zufall abcd2345() {
        int[] folge = {8, 9, 10, 11, 0, 1, 2, 3};
        AtomicInteger i = new AtomicInteger();
        return grenze -> folge[i.getAndIncrement() % folge.length];
    }

    @Test
    @DisplayName("1 - ausgestellt wird der Klartext, abgelegt NUR der Hash")
    void nurDerHashWirdAbgelegt() {
        var ablage = new SpeicherVerknuepfungen();
        var regel = new Verknuepfung(ablage, () -> Verknuepfwerte.VORGABE, abcd2345());

        Verknuepfung.Ausstellung aus = regel.stelleAus(ANNA, MITTAGS);

        assertEquals("ABCD2345", aus.code());
        assertEquals("ABCD-2345", aus.anzeige());
        Verknuepfeintrag abgelegt = ablage.vonSpieler(ANNA).orElseThrow();
        assertEquals(HASH_ABCD2345, abgelegt.codeHash(),
                "abgelegt ist der Hash aus der Absprache");
        assertFalse(abgelegt.toString().contains("ABCD2345"),
                "der Klartext darf in der Ablage nirgends stehen: " + abgelegt);
    }

    @Test
    @DisplayName("2 - die Frist kommt aus den Werten und rechnet ab dem hereingegebenen Zeitpunkt")
    void fristAusDenWerten() {
        var ablage = new SpeicherVerknuepfungen();
        var regel = new Verknuepfung(ablage, () -> Verknuepfwerte.VORGABE.mitFrist(3),
                abcd2345());

        Verknuepfung.Ausstellung aus = regel.stelleAus(ANNA, MITTAGS);

        assertEquals(MITTAGS.plusSeconds(180L), aus.giltBis());
        assertEquals(3, aus.fristMinuten());
        Verknuepfeintrag abgelegt = ablage.vonSpieler(ANNA).orElseThrow();
        assertEquals(MITTAGS, abgelegt.ausgestelltAm());
        assertEquals(MITTAGS.plusSeconds(180L), abgelegt.giltBis(),
                "abgelegt ist dieselbe Frist, die der Spieler liest");
    }

    @Test
    @DisplayName("3 - ein Neuladen wirkt beim naechsten Ausstellen")
    void neuladenWirkt() {
        // Die Werte werden beim GEBRAUCH gefragt und nicht beim Bauen festgeschrieben -
        // sonst wirkte eine enger gezogene Frist erst nach einem Neustart.
        Verknuepfwerte[] jetzt = {Verknuepfwerte.VORGABE};
        var regel = new Verknuepfung(new SpeicherVerknuepfungen(), () -> jetzt[0],
                abcd2345());
        assertEquals(10, regel.stelleAus(ANNA, MITTAGS).fristMinuten());

        jetzt[0] = Verknuepfwerte.VORGABE.mitFrist(2).mitAdresse("https://anders.test/v");
        Verknuepfung.Ausstellung aus = regel.stelleAus(ANNA, MITTAGS);

        assertEquals(2, aus.fristMinuten());
        assertEquals("https://anders.test/v", aus.adresse());
    }

    @Test
    @DisplayName("4 - ein zweites Ausstellen ersetzt den ersten Code")
    void zweitesErsetzt() {
        var ablage = new SpeicherVerknuepfungen();
        int[] zaehler = {0};
        // Erst lauter 2, dann lauter 3 - zwei verschiedene Codes.
        var regel = new Verknuepfung(ablage, () -> Verknuepfwerte.VORGABE,
                grenze -> zaehler[0]++ < Verknuepfcode.LAENGE ? 0 : 1);

        String erster = regel.stelleAus(ANNA, MITTAGS).code();
        String zweiter = regel.stelleAus(ANNA, MITTAGS.plusSeconds(30L)).code();

        assertEquals("22222222", erster);
        assertEquals("33333333", zweiter);
        assertEquals(Optional.empty(), ablage.zuHash(Verknuepfcode.hash(erster)),
                "der erste Code gilt nicht mehr");
        assertTrue(ablage.zuHash(Verknuepfcode.hash(zweiter)).isPresent());
    }

    @Test
    @DisplayName("5 - die Ausstellung nennt den Code NICHT in ihrer Textform")
    void textformOhneCode() {
        // Eine Protokollzeile, die die Ausstellung arglos ausgibt, verraet so den Code
        // nicht. Die erzeugte toString eines Records nennte jedes Feld.
        var regel = new Verknuepfung(new SpeicherVerknuepfungen(),
                () -> Verknuepfwerte.VORGABE, abcd2345());

        String text = regel.stelleAus(ANNA, MITTAGS).toString();

        assertFalse(text.contains("ABCD"), text);
        assertFalse(text.contains("2345"), text);
        assertTrue(text.contains("giltBis"), "die uebrigen Felder stehen drin: " + text);
    }

    @Test
    @DisplayName("6 - Raeumen geht an die Ablage, mit dem hereingegebenen Zeitpunkt")
    void raeumenGehtDurch() {
        var ablage = new SpeicherVerknuepfungen();
        var regel = new Verknuepfung(ablage, () -> Verknuepfwerte.VORGABE, abcd2345());
        regel.stelleAus(ANNA, MITTAGS);

        assertEquals(0, regel.raeumeAb(MITTAGS.plusSeconds(599L)), "noch nicht abgelaufen");
        assertEquals(1, regel.raeumeAb(MITTAGS.plusSeconds(600L)), "jetzt abgelaufen");
        assertTrue(ablage.vonSpieler(ANNA).isEmpty());
    }

    @Test
    @DisplayName("7 - eine gestoerte Ablage wirft durch, und es gibt keine Ausstellung")
    void stoerungWirftDurch() {
        // Der Befehl braucht den Wurf, um "gestoert" zu sagen - eine Ausstellung,
        // deren Hash nie abgelegt wurde, waere ein Code, der auf der Seite nicht geht.
        Verknuepfablage kaputt = new Verknuepfablage() {
            @Override
            public void ersetze(Verknuepfeintrag eintrag) {
                throw new IllegalStateException("Datenbankfehler beim Ersetzen");
            }

            @Override
            public Optional<Verknuepfeintrag> vonSpieler(UUID spieler) {
                return Optional.empty();
            }

            @Override
            public Optional<Verknuepfeintrag> zuHash(String codeHash) {
                return Optional.empty();
            }

            @Override
            public int raeumeAb(Instant jetzt) {
                return 0;
            }
        };
        var regel = new Verknuepfung(kaputt, () -> Verknuepfwerte.VORGABE, abcd2345());

        assertThrows(IllegalStateException.class, () -> regel.stelleAus(ANNA, MITTAGS));
    }

    @Test
    @DisplayName("8 - ohne Bauteile, Spieler oder Zeitpunkt wird abgewiesen")
    void pflichten() {
        var ablage = new SpeicherVerknuepfungen();
        assertThrows(IllegalArgumentException.class,
                () -> new Verknuepfung(null, () -> Verknuepfwerte.VORGABE, abcd2345()));
        assertThrows(IllegalArgumentException.class,
                () -> new Verknuepfung(ablage, null, abcd2345()));
        assertThrows(IllegalArgumentException.class,
                () -> new Verknuepfung(ablage, () -> Verknuepfwerte.VORGABE, null));
        var regel = new Verknuepfung(ablage, () -> Verknuepfwerte.VORGABE, abcd2345());
        assertThrows(IllegalArgumentException.class, () -> regel.stelleAus(null, MITTAGS));
        assertThrows(IllegalArgumentException.class, () -> regel.stelleAus(ANNA, null));
    }
}
