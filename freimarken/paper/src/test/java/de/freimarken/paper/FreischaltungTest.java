package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchung;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Freischaltablage;
import de.freimarken.kern.Freischaltbeleg;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Gutschein;
import de.freimarken.kern.Kassenattrappe;
import de.freimarken.kern.SpeicherFreischaltungen;
import de.freimarken.kern.SpeicherKasse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Regel hinter {@code /freimarken freischaltung} - ohne Server, ohne Text
 * (Plan 12b.7).
 *
 * <p><b>Die tragende Zusage ist die Reihenfolge: ERST der Beleg, DANN das Gold.</b>
 * Probe 6 haelt die eine Richtung (die Gutschrift wirft nach dem Beleg - kein zweites
 * Gold beim naechsten Versuch), Probe 7 die andere (das Belegen wirft - kein Gold).
 */
@DisplayName("Die Freischaltung des Shops ohne Abo")
class FreischaltungTest {

    private static final Instant MITTAGS = Instant.parse("2026-11-29T12:00:00Z");

    private static final String HASH =
            "7cf629bb82226bfb6356859edb341b8f36a74d8997c4fe385dbef6dc85c5c4bb";

    private static final String BESTELLUNG = "FM-ABCD2345";

    private static final UUID ANNA = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

    private SpeicherFreischaltungen ablage;
    private SpeicherKasse darunter;
    private Goldkasse kasse;

    @BeforeEach
    void frisch() {
        ablage = new SpeicherFreischaltungen();
        darunter = new SpeicherKasse(0L);
        kasse = new Goldkasse(darunter);
    }

    private Freischaltung.Ergebnis gold(String bestellung, String spieler, long goldmark) {
        return Freischaltung.gold(ablage, kasse, wer -> wer.equals(ANNA), bestellung,
                spieler, goldmark, MITTAGS);
    }

    @Test
    @DisplayName("1 - gold: Beleg angelegt, Goldmark gutgeschrieben, unter GOLDKAUF")
    void goldWirdGutgeschrieben() {
        Freischaltung.Ergebnis ergebnis = gold(BESTELLUNG, ANNA.toString(), 55L);

        assertEquals(Freischaltung.Ausgang.FREIGESCHALTET, ergebnis.ausgang());
        assertEquals(55L, kasse.guthaben(ANNA));
        assertEquals(Optional.of(Freischaltbeleg.gold(BESTELLUNG, ANNA, 55L, MITTAGS)),
                ablage.beleg(BESTELLUNG));
        // Der GRUND, nicht nur die Summe: Unter BETREIBER_GOLDGUTSCHRIFT saehe der
        // Bericht die Echtgeldquelle als Korrektur von Hand.
        List<Buchung> verlauf = kasse.verlauf(ANNA, 5);
        assertEquals(Buchungsgrund.GOLDKAUF, verlauf.get(0).grund());
    }

    @Test
    @DisplayName("2 - dieselbe Bestellung ein zweites Mal: SCHON_FREIGESCHALTET, kein zweites Gold")
    void zweitesMalKeinGold() {
        gold(BESTELLUNG, ANNA.toString(), 55L);

        Freischaltung.Ergebnis zweites = gold(BESTELLUNG, ANNA.toString(), 55L);

        assertEquals(Freischaltung.Ausgang.SCHON_FREIGESCHALTET, zweites.ausgang());
        assertEquals(55L, kasse.guthaben(ANNA), "der wiederholte Befehl bucht NICHT");
    }

    @Test
    @DisplayName("3 - keine Bestellnummer der Seite: nichts geschrieben, nichts gebucht")
    void ungueltigeBestellung() {
        for (String falsch : new String[] {"FM-ABCD", "fm-abcd2345", "ABCD2345", ""}) {
            assertEquals(Freischaltung.Ausgang.UNGUELTIGE_BESTELLUNG,
                    gold(falsch, ANNA.toString(), 55L).ausgang(), falsch);
        }
        assertEquals(0L, kasse.guthaben(ANNA));
        assertEquals(Optional.empty(), ablage.beleg(BESTELLUNG));
    }

    @Test
    @DisplayName("4 - keine volle UUID: UNGUELTIGE_ANGABE - auch nicht die verkuerzte Form")
    void ungueltigeKennung() {
        // UUID.fromString nimmt "1-2-3-4-5" an und fuellt mit Nullen auf. Ohne den
        // Vergleich mit der Textform ginge das Gold an eine Kennung, die niemand hat -
        // hier waere es die Pruefung, die sie dann als unbekannt abfaengt; mit einer
        // Pruefung, die alles kennt, waere es ein Geisterkonto.
        for (String falsch : new String[] {"1-2-3-4-5", "Anna", "",
                ANNA.toString().replace("-", "")}) {
            Freischaltung.Ergebnis ergebnis = Freischaltung.gold(ablage, kasse,
                    wer -> true, BESTELLUNG, falsch, 55L, MITTAGS);
            assertEquals(Freischaltung.Ausgang.UNGUELTIGE_ANGABE, ergebnis.ausgang(),
                    falsch);
        }
        assertEquals(Optional.empty(), ablage.beleg(BESTELLUNG));
        // Gross geschrieben ist dieselbe Kennung - der Manager schreibt klein, aber
        // eine andere Schreibweise ist kein anderer Spieler.
        assertEquals(Freischaltung.Ausgang.FREIGESCHALTET,
                gold(BESTELLUNG, ANNA.toString().toUpperCase(java.util.Locale.ROOT), 5L)
                        .ausgang());
    }

    @Test
    @DisplayName("5 - eine Kennung, die nie gespielt hat: UNBEKANNTER_SPIELER, kein Beleg, kein Konto")
    void unbekannterSpieler() {
        UUID fremd = UUID.fromString("11111111-2222-3333-4444-555555555555");

        Freischaltung.Ergebnis ergebnis = gold(BESTELLUNG, fremd.toString(), 55L);

        assertEquals(Freischaltung.Ausgang.UNBEKANNTER_SPIELER, ergebnis.ausgang());
        assertEquals(Optional.empty(), ablage.beleg(BESTELLUNG),
                "ohne Beleg - sonst liesse sich die Bestellung nach der Berichtigung"
                        + " nie mehr freischalten");
        assertEquals(List.of(), darunter.verlauf(fremd, 5),
                "und kein Konto fuer die fremde Kennung - kein Geisterkonto");
    }

    @Test
    @DisplayName("6 - die Gutschrift wirft NACH dem Beleg: BELEG_OHNE_GOLD, und kein zweites Gold danach")
    void gutschriftWirftNachDemBeleg() {
        Goldkasse stumm = new Goldkasse(new Kassenattrappe.StummBeimGutschreiben(0L));

        Freischaltung.Ergebnis ergebnis = Freischaltung.gold(ablage, stumm,
                wer -> true, BESTELLUNG, ANNA.toString(), 55L, MITTAGS);

        assertEquals(Freischaltung.Ausgang.BELEG_OHNE_GOLD, ergebnis.ausgang());
        assertTrue(ergebnis.stoerung() instanceof IllegalStateException,
                "die Ursache geht mit - fuer das Protokoll");
        assertTrue(ablage.beleg(BESTELLUNG).isPresent(), "der Beleg STEHT");
        // Der Manager wiederholt den Befehl - jetzt mit einer Kasse, die antwortet.
        // Er prallt am Beleg ab: lieber einmal von Hand nachbuchen als zweimal Gold.
        assertEquals(Freischaltung.Ausgang.SCHON_FREIGESCHALTET,
                gold(BESTELLUNG, ANNA.toString(), 55L).ausgang());
        assertEquals(0L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("6b - ein LinkageError NACH dem Beleg ist BELEG_OHNE_GOLD und kein Wurf")
    void linkageErrorNachDemBeleg() {
        // Fiele der Error aus der Regel heraus, meldete der Zweig im Plugin "NICHTS
        // freigeschaltet" - und der Beleg stuende, ohne Nachbuchzeile.
        Goldkasse unladbar = new Goldkasse(new Kassenattrappe(0L) {
            @Override
            public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
                throw new NoClassDefFoundError("Probe");
            }
        });

        Freischaltung.Ergebnis ergebnis = Freischaltung.gold(ablage, unladbar,
                wer -> true, BESTELLUNG, ANNA.toString(), 55L, MITTAGS);

        assertEquals(Freischaltung.Ausgang.BELEG_OHNE_GOLD, ergebnis.ausgang());
        assertTrue(ergebnis.stoerung() instanceof NoClassDefFoundError,
                "die Ursache geht mit - fuer das Protokoll");
        assertTrue(ablage.beleg(BESTELLUNG).isPresent(), "der Beleg STEHT");
    }

    @Test
    @DisplayName("7 - das BELEGEN wirft: der Wurf geht weiter, und es ist nichts gebucht")
    void belegenWirft() {
        // DIE ANDERE RICHTUNG DER REIHENFOLGE: Buchte die Regel zuerst und belegte
        // danach, staende hier Gold ohne Beleg - und der naechste Versuch buchte noch
        // einmal.
        Freischaltablage kaputt = new Kaputt();

        assertThrows(IllegalStateException.class, () -> Freischaltung.gold(kaputt, kasse,
                wer -> true, BESTELLUNG, ANNA.toString(), 55L, MITTAGS));

        assertEquals(0L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("8 - gutschein: Beleg UND offener Gutschein, und gebucht wird NICHTS")
    void gutscheinWirdAngelegt() {
        Freischaltung.Ergebnis ergebnis = Freischaltung.gutschein(ablage, BESTELLUNG,
                HASH, 25L, MITTAGS);

        assertEquals(Freischaltung.Ausgang.FREIGESCHALTET, ergebnis.ausgang());
        assertEquals(Optional.of(new Gutschein(HASH, 25L, BESTELLUNG, MITTAGS, null,
                null)), ablage.gutschein(HASH));
        assertEquals(Optional.of(Freischaltbeleg.gutschein(BESTELLUNG, HASH, 25L,
                MITTAGS)), ablage.beleg(BESTELLUNG));

        assertEquals(Freischaltung.Ausgang.SCHON_FREIGESCHALTET, Freischaltung.gutschein(
                ablage, BESTELLUNG, HASH, 25L, MITTAGS).ausgang());
    }

    @Test
    @DisplayName("9 - gutschein ohne Hash in der Form der Tabelle: UNGUELTIGE_ANGABE, nichts angelegt")
    void gutscheinOhneHash() {
        // Der Klartext eines Codes ist KEIN Hash - kaeme er hier an, stuende er sonst in
        // der Tabelle.
        for (String falsch : new String[] {"ABCDEFGHJKLMNPQR",
                HASH.toUpperCase(java.util.Locale.ROOT), HASH.substring(1), ""}) {
            assertEquals(Freischaltung.Ausgang.UNGUELTIGE_ANGABE, Freischaltung.gutschein(
                    ablage, BESTELLUNG, falsch, 25L, MITTAGS).ausgang(), falsch);
        }
        assertEquals(Freischaltung.Ausgang.UNGUELTIGE_BESTELLUNG, Freischaltung.gutschein(
                ablage, "FM-1", HASH, 25L, MITTAGS).ausgang());
        assertEquals(Optional.empty(), ablage.beleg(BESTELLUNG));
        assertEquals(Optional.empty(), ablage.gutschein(HASH));
    }

    /** Eine Ablage, die beim Belegen wirft - wie eine Datenbank, die nicht antwortet. */
    private static final class Kaputt implements Freischaltablage {

        @Override
        public boolean belege(Freischaltbeleg beleg) {
            throw new IllegalStateException("Datenbankfehler beim Belegen");
        }

        @Override
        public Optional<Freischaltbeleg> beleg(String bestellung) {
            return Optional.empty();
        }

        @Override
        public Optional<Gutschein> gutschein(String codeHash) {
            return Optional.empty();
        }

        @Override
        public boolean beanspruche(String codeHash, UUID spieler, Instant am) {
            return false;
        }
    }
}
