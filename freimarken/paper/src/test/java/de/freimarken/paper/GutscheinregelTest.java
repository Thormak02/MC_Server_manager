package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Freischaltablage;
import de.freimarken.kern.Freischaltbeleg;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Gutschein;
import de.freimarken.kern.Kassenattrappe;
import de.freimarken.kern.SpeicherFreischaltungen;
import de.freimarken.kern.SpeicherKasse;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Regel hinter {@code /gutschein} - ohne Server, ohne Text (Plan 12b.7).
 *
 * <p><b>Die tragende Zusage ist die Reihenfolge: ERST der Griff, DANN das Gold.</b>
 * Probe 5 stellt den Zustand her, in dem es darauf ankommt: Das Lesen sagt "offen", der
 * Griff verliert gegen einen schnelleren Spieler. Nur wer am Griff entscheidet, bucht dann
 * nicht.
 */
@DisplayName("Das Einloesen eines Gutscheins")
class GutscheinregelTest {

    private static final Instant MITTAGS = Instant.parse("2026-11-29T12:00:00Z");

    /** sha256("ABCDEFGHJKLMNPQR") - das Beispiel der Absprache, abgeschrieben. */
    private static final String HASH =
            "7cf629bb82226bfb6356859edb341b8f36a74d8997c4fe385dbef6dc85c5c4bb";

    private static final String BESTELLUNG = "FM-WXYZ6789";

    private static final UUID ANNA = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

    private static final UUID BERT = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");

    private SpeicherFreischaltungen ablage;
    private Goldkasse kasse;

    @BeforeEach
    void frisch() {
        ablage = new SpeicherFreischaltungen();
        kasse = new Goldkasse(new SpeicherKasse(0L));
        ablage.belege(Freischaltbeleg.gutschein(BESTELLUNG, HASH, 25L, MITTAGS));
    }

    @Test
    @DisplayName("1 - eingeloest: Gold unter GUTSCHEIN_EINGELOEST, und der Gutschein ist verbraucht")
    void einloesen() {
        Gutscheinregel.Ergebnis ergebnis = Gutscheinregel.loeseEin(ablage, kasse, ANNA,
                "ABCD-EFGH-JKLM-NPQR", MITTAGS);

        assertEquals(Gutscheinregel.Ausgang.EINGELOEST, ergebnis.ausgang());
        assertEquals(25L, ergebnis.goldmark());
        assertEquals(BESTELLUNG, ergebnis.bestellung());
        assertEquals(25L, kasse.guthaben(ANNA));
        assertEquals(Buchungsgrund.GUTSCHEIN_EINGELOEST,
                kasse.verlauf(ANNA, 5).get(0).grund());
        Gutschein danach = ablage.gutschein(HASH).orElseThrow();
        assertEquals(ANNA, danach.eingeloestVon());
        assertEquals(MITTAGS, danach.eingeloestAm());
    }

    @Test
    @DisplayName("2 - klein und mit Leerzeichen getippt ist derselbe Gutschein")
    void eingabeform() {
        assertEquals(Gutscheinregel.Ausgang.EINGELOEST, Gutscheinregel.loeseEin(ablage,
                kasse, ANNA, "abcd efgh jklm npqr", MITTAGS).ausgang());
    }

    @Test
    @DisplayName("3 - ein zweites Mal: SCHON_EINGELOEST, fuer niemanden ein zweites Gold")
    void zweitesMal() {
        Gutscheinregel.loeseEin(ablage, kasse, ANNA, "ABCDEFGHJKLMNPQR", MITTAGS);

        assertEquals(Gutscheinregel.Ausgang.SCHON_EINGELOEST, Gutscheinregel.loeseEin(
                ablage, kasse, BERT, "ABCDEFGHJKLMNPQR", MITTAGS).ausgang());
        assertEquals(Gutscheinregel.Ausgang.SCHON_EINGELOEST, Gutscheinregel.loeseEin(
                ablage, kasse, ANNA, "ABCDEFGHJKLMNPQR", MITTAGS).ausgang());
        assertEquals(0L, kasse.guthaben(BERT));
        assertEquals(25L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("4 - unbekannt und ungueltig sind zwei Antworten, und keine bucht")
    void unbekanntUndUngueltig() {
        assertEquals(Gutscheinregel.Ausgang.UNBEKANNT, Gutscheinregel.loeseEin(ablage,
                kasse, ANNA, "23456789WXYZ2345", MITTAGS).ausgang());
        assertEquals(Gutscheinregel.Ausgang.UNGUELTIG, Gutscheinregel.loeseEin(ablage,
                kasse, ANNA, "ABCD-EFGH-JKLM-NPQ0", MITTAGS).ausgang());
        assertEquals(Gutscheinregel.Ausgang.UNGUELTIG, Gutscheinregel.loeseEin(ablage,
                kasse, ANNA, "ABCD-2345", MITTAGS).ausgang(),
                "ein Verknuepfungscode ist kein Gutschein");
        assertEquals(0L, kasse.guthaben(ANNA));
        assertTrue(!ablage.gutschein(HASH).orElseThrow().eingeloest());
    }

    @Test
    @DisplayName("5 - das Lesen sagt offen, der Griff verliert: SCHON_EINGELOEST und KEIN Gold")
    void griffEntscheidet() {
        // DER ZUSTAND, IN DEM DER RIEGEL GREIFT: Zwischen Lesen und Griff hat ein
        // anderer Spieler denselben Code eingeloest. Wer am Lesen entschiede statt am
        // Griff, buchte hier ein zweites Mal - mit jedem echten Rennen um denselben
        // Code.
        Freischaltablage verliert = new Freischaltablage() {
            @Override
            public boolean belege(Freischaltbeleg beleg) {
                return ablage.belege(beleg);
            }

            @Override
            public Optional<Freischaltbeleg> beleg(String bestellung) {
                return ablage.beleg(bestellung);
            }

            @Override
            public Optional<Gutschein> gutschein(String codeHash) {
                return ablage.gutschein(codeHash);
            }

            @Override
            public boolean beanspruche(String codeHash, UUID spieler, Instant am) {
                ablage.beanspruche(codeHash, BERT, am);
                return ablage.beanspruche(codeHash, spieler, am);
            }
        };

        Gutscheinregel.Ergebnis ergebnis = Gutscheinregel.loeseEin(verliert, kasse, ANNA,
                "ABCDEFGHJKLMNPQR", MITTAGS);

        assertEquals(Gutscheinregel.Ausgang.SCHON_EINGELOEST, ergebnis.ausgang());
        assertEquals(0L, kasse.guthaben(ANNA));
        assertEquals(BERT, ablage.gutschein(HASH).orElseThrow().eingeloestVon());
    }

    @Test
    @DisplayName("6 - die Gutschrift wirft NACH dem Griff: OHNE_GOLD, und der Gutschein bleibt verbraucht")
    void gutschriftWirft() {
        Goldkasse stumm = new Goldkasse(new Kassenattrappe.StummBeimGutschreiben(0L));

        Gutscheinregel.Ergebnis ergebnis = Gutscheinregel.loeseEin(ablage, stumm, ANNA,
                "ABCDEFGHJKLMNPQR", MITTAGS);

        assertEquals(Gutscheinregel.Ausgang.OHNE_GOLD, ergebnis.ausgang());
        assertEquals(25L, ergebnis.goldmark(), "der Betrag fuer das Nachbuchen");
        assertEquals(BESTELLUNG, ergebnis.bestellung(),
                "und die Bestellung - der Betreiber sieht ohne den Code nach");
        assertTrue(ergebnis.stoerung() instanceof IllegalStateException);
        assertTrue(ablage.gutschein(HASH).orElseThrow().eingeloest(),
                "kein Rueckweg: Ein zweiter Versuch buchte sonst womoeglich doppelt");
    }

    @Test
    @DisplayName("7 - das Ergebnis traegt den Code nicht")
    void ohneCode() {
        String bild = Gutscheinregel.loeseEin(ablage, kasse, ANNA, "ABCDEFGHJKLMNPQR",
                MITTAGS).toString();

        assertTrue(!bild.contains("EFGH") && !bild.contains(HASH.substring(0, 12)), bild);
    }
}
