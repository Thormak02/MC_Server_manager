package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Zugattrappe;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Freischaltablage;
import de.freimarken.kern.Freischaltbeleg;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Gutschein;
import de.freimarken.kern.SpeicherFreischaltungen;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.time.Instant;
import java.util.List;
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
        Gutscheinregel.Ergebnis ergebnis = Gutscheinregel.loeseEin(ablage, kasse, new Speicherzug(), ANNA,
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
                kasse, new Speicherzug(), ANNA, "abcd efgh jklm npqr", MITTAGS).ausgang());
    }

    @Test
    @DisplayName("3 - ein zweites Mal: SCHON_EINGELOEST, fuer niemanden ein zweites Gold")
    void zweitesMal() {
        Gutscheinregel.loeseEin(ablage, kasse, new Speicherzug(), ANNA, "ABCDEFGHJKLMNPQR", MITTAGS);

        assertEquals(Gutscheinregel.Ausgang.SCHON_EINGELOEST, Gutscheinregel.loeseEin(
                ablage, kasse, new Speicherzug(), BERT, "ABCDEFGHJKLMNPQR", MITTAGS).ausgang());
        assertEquals(Gutscheinregel.Ausgang.SCHON_EINGELOEST, Gutscheinregel.loeseEin(
                ablage, kasse, new Speicherzug(), ANNA, "ABCDEFGHJKLMNPQR", MITTAGS).ausgang());
        assertEquals(0L, kasse.guthaben(BERT));
        assertEquals(25L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("4 - unbekannt und ungueltig sind zwei Antworten, und keine bucht")
    void unbekanntUndUngueltig() {
        assertEquals(Gutscheinregel.Ausgang.UNBEKANNT, Gutscheinregel.loeseEin(ablage,
                kasse, new Speicherzug(), ANNA, "23456789WXYZ2345", MITTAGS).ausgang());
        assertEquals(Gutscheinregel.Ausgang.UNGUELTIG, Gutscheinregel.loeseEin(ablage,
                kasse, new Speicherzug(), ANNA, "ABCD-EFGH-JKLM-NPQ0", MITTAGS).ausgang());
        assertEquals(Gutscheinregel.Ausgang.UNGUELTIG, Gutscheinregel.loeseEin(ablage,
                kasse, new Speicherzug(), ANNA, "ABCD-2345", MITTAGS).ausgang(),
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

        Gutscheinregel.Ergebnis ergebnis = Gutscheinregel.loeseEin(verliert, kasse, new Speicherzug(), ANNA,
                "ABCDEFGHJKLMNPQR", MITTAGS);

        assertEquals(Gutscheinregel.Ausgang.SCHON_EINGELOEST, ergebnis.ausgang());
        assertEquals(0L, kasse.guthaben(ANNA));
        assertEquals(BERT, ablage.gutschein(HASH).orElseThrow().eingeloestVon());
    }

    @Test
    @DisplayName("6 - Griff und Gold liegen in EINEM Zug, und ein Wurf darin geht weiter")
    void griffUndGoldInEinemZug() {
        Zugattrappe zug = new Zugattrappe(new Speicherzug());
        Freischaltablage imZug = zug.um(Freischaltablage.class, "ablage", ablage);
        Goldkasse gold = new Goldkasse(zug.um(Kasse.class, "gold", new SpeicherKasse(0L)));
        zug.neu();
        zug.wirftNach(2, new IllegalStateException("Probe"));

        assertThrows(IllegalStateException.class, () -> Gutscheinregel.loeseEin(imZug, gold, zug,
                ANNA, "ABCDEFGHJKLMNPQR", MITTAGS));
        assertEquals(List.of(Zugattrappe.BEGINN, "ablage.beanspruche", "gold.gutschreiben"),
                zug.mitschrift());
    }

    @Test
    @DisplayName("7 - das Ergebnis traegt den Code nicht")
    void ohneCode() {
        String bild = Gutscheinregel.loeseEin(ablage, kasse, new Speicherzug(), ANNA, "ABCDEFGHJKLMNPQR",
                MITTAGS).toString();

        assertTrue(!bild.contains("EFGH") && !bild.contains(HASH.substring(0, 12)), bild);
    }

    // ------------------------------------------------ [S48] das gemeinsame Geheimnis

    /** Das Testgeheimnis der Absprache - dasselbe wie in tests/test_code_geheimnis.py. */
    private static final String TESTGEHEIMNIS =
            "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff";

    /** HMAC-SHA256(TESTGEHEIMNIS, "ABCDEFGHJKLMNPQR") - so schickt der Manager ihn. */
    private static final String HMAC =
            "9cf698be3ccfc5b167671fac48c49ccaf3bdd1a8ab9fba350d27a8aeeaef22e5";

    @Test
    @DisplayName("48s-7 - Ende-zu-Ende: Manager-Gutschein als HMAC, das Plugin loest mit Geheimnis ein")
    void hmacGutscheinMitGeheimnis() {
        ablage.belege(Freischaltbeleg.gutschein("FM-ABCD2345", HMAC, 40L, MITTAGS));

        Gutscheinregel.Ergebnis ergebnis = Gutscheinregel.loeseEin(ablage, kasse,
                new Speicherzug(), BERT, "abcd efgh jklm npqr", MITTAGS,
                de.freimarken.kern.Codegeheimnis.aus(TESTGEHEIMNIS));

        assertEquals(Gutscheinregel.Ausgang.EINGELOEST, ergebnis.ausgang());
        assertEquals("FM-ABCD2345", ergebnis.bestellung());
        assertEquals(40L, kasse.guthaben(BERT));
        assertEquals(BERT, ablage.gutschein(HMAC).orElseThrow().eingeloestVon());
        assertTrue(ablage.gutschein(HASH).orElseThrow().eingeloestVon() == null,
                "die alte Form desselben Codes bleibt unberuehrt - beansprucht wird die gefundene");
    }

    @Test
    @DisplayName("48s-8 - Uebergang: ein alter SHA-256-Gutschein bleibt mit Geheimnis einloesbar, einmal")
    void alterGutscheinMitGeheimnis() {
        var g = de.freimarken.kern.Codegeheimnis.aus(TESTGEHEIMNIS);

        assertEquals(Gutscheinregel.Ausgang.EINGELOEST, Gutscheinregel.loeseEin(ablage, kasse,
                new Speicherzug(), ANNA, "ABCD-EFGH-JKLM-NPQR", MITTAGS, g).ausgang());
        assertEquals(Gutscheinregel.Ausgang.SCHON_EINGELOEST, Gutscheinregel.loeseEin(ablage,
                kasse, new Speicherzug(), BERT, "ABCD-EFGH-JKLM-NPQR", MITTAGS, g).ausgang());
        assertEquals(25L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("48s-9 - ohne Geheimnis findet /gutschein einen HMAC-Gutschein nicht: der Manager schickt HMAC nur, wo das Plugin es hat")
    void hmacOhneGeheimnis() {
        var leer = new SpeicherFreischaltungen();
        leer.belege(Freischaltbeleg.gutschein("FM-ABCD2345", HMAC, 40L, MITTAGS));

        assertEquals(Gutscheinregel.Ausgang.UNBEKANNT, Gutscheinregel.loeseEin(leer, kasse,
                new Speicherzug(), ANNA, "ABCD-EFGH-JKLM-NPQR", MITTAGS).ausgang());
    }
}
