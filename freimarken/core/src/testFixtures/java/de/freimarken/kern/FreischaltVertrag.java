package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was jede Ablage der Freischaltungen und Gutscheine einhalten muss - im Speicher wie in
 * MariaDB.
 *
 * <p>Gleiche Bauart wie {@link VerknuepfVertrag}. Hier stehen alle fuenf Zusagen aus dem
 * Klassenkopf von {@link Freischaltablage}.
 *
 * <p><b>Die teuerste ist die dritte</b>: Stoesst ein neuer Gutschein auf einen
 * vorhandenen Hash, steht danach WEDER der Beleg noch ein neuer Gutschein da. In MariaDB
 * ist das der einzige Fall, in dem das Belegen MITTEN in seiner Transaktion scheitert
 * (der Beleg ist schon geschrieben, der Gutschein nicht) - er prueft also das
 * {@code rollback}.
 */
public abstract class FreischaltVertrag {

    /** Ein fester Zeitpunkt - eine Ablage hat keine eigene Uhr. */
    protected static final Instant MITTAGS = Instant.parse("2026-11-29T12:00:00Z");

    /** Eine Stunde spaeter - wann eingeloest wird. */
    protected static final Instant SPAETER = MITTAGS.plusSeconds(3600L);

    /**
     * Die zwei Beispiele der Absprache mit dem Manager (Vertrag 10) - die Hashes
     * abgeschrieben und NICHT aus {@link Gutscheincode#hash} geholt.
     */
    protected static final String ERSTER =
            "7cf629bb82226bfb6356859edb341b8f36a74d8997c4fe385dbef6dc85c5c4bb";

    protected static final String ZWEITER =
            "126082509f913e5891bce20838ad9d6d63f254ed236684f2a8df02e8a932eb5f";

    /** Zwei Bestellnummern in der Form der Spielerseite. */
    protected static final String BESTELLUNG = "FM-ABCD2345";

    protected static final String ANDERE = "FM-WXYZ6789";

    /** Eine frische, leere Ablage. */
    protected abstract Freischaltablage ablage();

    @Test
    @DisplayName("Ohne Beleg und ohne Gutschein ist nichts da - und das ist kein Fehler")
    void leerIstLeer() {
        Freischaltablage ablage = ablage();

        assertEquals(Optional.empty(), ablage.beleg(BESTELLUNG));
        assertEquals(Optional.empty(), ablage.gutschein(ERSTER));
        assertFalse(ablage.beanspruche(ERSTER, UUID.randomUUID(), MITTAGS),
                "einen Gutschein, den es nicht gibt, loest niemand ein");
    }

    @Test
    @DisplayName("Ein Goldbeleg ist unter seiner Bestellung zu finden - und legt keinen Gutschein an")
    void goldbelegIstZuFinden() {
        Freischaltablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        Freischaltbeleg beleg = Freischaltbeleg.gold(BESTELLUNG, anna, 55L, MITTAGS);

        assertTrue(ablage.belege(beleg));

        assertEquals(Optional.of(beleg), ablage.beleg(BESTELLUNG));
        assertEquals(Optional.empty(), ablage.beleg(ANDERE));
    }

    @Test
    @DisplayName("Dieselbe Bestellung ein zweites Mal: false, und NICHTS aendert sich")
    void zweitesMalAendertNichts() {
        // DIE ERSTE ZUSAGE - der Riegel gegen doppeltes Gold. Der Manager wiederholt
        // einen Befehl, wenn er die Antwort nicht gesehen hat; der zweite muss am Beleg
        // abprallen, auch wenn er andere Angaben traegt.
        Freischaltablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        Freischaltbeleg erster = Freischaltbeleg.gold(BESTELLUNG, anna, 55L, MITTAGS);
        assertTrue(ablage.belege(erster));

        assertFalse(ablage.belege(Freischaltbeleg.gold(BESTELLUNG, UUID.randomUUID(),
                110L, SPAETER)), "ein zweiter Goldbeleg derselben Bestellung");
        assertFalse(ablage.belege(Freischaltbeleg.gutschein(BESTELLUNG, ERSTER, 25L,
                SPAETER)), "auch ein Gutschein unter derselben Nummer");

        assertEquals(Optional.of(erster), ablage.beleg(BESTELLUNG),
                "der erste Beleg steht unveraendert");
        assertEquals(Optional.empty(), ablage.gutschein(ERSTER),
                "und der abgewiesene Gutschein ist nicht doch angelegt");
    }

    @Test
    @DisplayName("Ein Gutschein kommt MIT seinem Beleg - offen, mit Betrag und Bestellung")
    void gutscheinMitBeleg() {
        // DIE ZWEITE ZUSAGE: beide Zeilen in einem Zug.
        Freischaltablage ablage = ablage();
        Freischaltbeleg beleg = Freischaltbeleg.gutschein(BESTELLUNG, ERSTER, 25L,
                MITTAGS);

        assertTrue(ablage.belege(beleg));

        assertEquals(Optional.of(beleg), ablage.beleg(BESTELLUNG));
        assertEquals(Optional.of(new Gutschein(ERSTER, 25L, BESTELLUNG, MITTAGS, null,
                null)), ablage.gutschein(ERSTER));
    }

    @Test
    @DisplayName("Ein Hash, der schon einem Gutschein gehoert: Wurf, und weder Beleg noch Gutschein")
    void fremderHashAendertNichts() {
        // DIE DRITTE ZUSAGE, und in MariaDB die einzige Stelle, an der das Belegen
        // mitten in seiner Transaktion scheitert: Der Beleg der zweiten Bestellung ist
        // geschrieben, ihr Gutschein stoesst auf den Hash der ersten. Ohne rollback
        // stuende danach ein Beleg OHNE Gutschein da - die Bestellung gaelte als
        // erledigt, und ihr Code liesse sich nirgends einloesen.
        Freischaltablage ablage = ablage();
        assertTrue(ablage.belege(Freischaltbeleg.gutschein(BESTELLUNG, ERSTER, 25L,
                MITTAGS)));

        assertThrows(IllegalStateException.class, () -> ablage.belege(
                Freischaltbeleg.gutschein(ANDERE, ERSTER, 55L, SPAETER)));

        assertEquals(Optional.empty(), ablage.beleg(ANDERE),
                "der Beleg der zweiten Bestellung darf nicht stehen - das ist das"
                        + " rollback");
        assertEquals(BESTELLUNG, ablage.gutschein(ERSTER).orElseThrow().bestellung(),
                "der vorhandene Gutschein gehoert weiter der ersten Bestellung");
        assertEquals(25L, ablage.gutschein(ERSTER).orElseThrow().goldmark());
        // Und danach geht es weiter: Dieselbe zweite Bestellung mit einem eigenen Hash
        // laesst sich belegen - der gescheiterte Versuch hat nichts verklemmt.
        assertTrue(ablage.belege(Freischaltbeleg.gutschein(ANDERE, ZWEITER, 55L,
                SPAETER)));
    }

    @Test
    @DisplayName("Eingeloest wird GENAU einmal - der zweite Griff bekommt false")
    void einmalEinloesen() {
        // DIE VIERTE ZUSAGE. Zwei Spieler mit demselben Code: nur einer bekommt true,
        // und nur bei true wird gebucht. Der Zweite darf den Einloeser nicht
        // ueberschreiben - sonst stuende in der Zeile der Falsche.
        Freischaltablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        ablage.belege(Freischaltbeleg.gutschein(BESTELLUNG, ERSTER, 25L, MITTAGS));

        assertTrue(ablage.beanspruche(ERSTER, anna, SPAETER));
        assertFalse(ablage.beanspruche(ERSTER, bert, SPAETER.plusSeconds(1L)));
        assertFalse(ablage.beanspruche(ERSTER, anna, SPAETER.plusSeconds(2L)),
                "auch derselbe Spieler kein zweites Mal");

        Gutschein danach = ablage.gutschein(ERSTER).orElseThrow();
        assertEquals(anna, danach.eingeloestVon());
        assertEquals(SPAETER, danach.eingeloestAm());
        assertEquals(25L, danach.goldmark(), "der Betrag bleibt stehen");
    }

    @Test
    @DisplayName("Zwei Gutscheine stehen einander nicht im Weg")
    void zweiGutscheineGetrennt() {
        Freischaltablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        ablage.belege(Freischaltbeleg.gutschein(BESTELLUNG, ERSTER, 25L, MITTAGS));
        ablage.belege(Freischaltbeleg.gutschein(ANDERE, ZWEITER, 55L, MITTAGS));

        assertTrue(ablage.beanspruche(ERSTER, anna, SPAETER));

        assertFalse(ablage.gutschein(ZWEITER).orElseThrow().eingeloest(),
                "das Einloesen des ersten darf den zweiten nicht mitnehmen");
        assertTrue(ablage.beanspruche(ZWEITER, anna, SPAETER));
    }

    @Test
    @DisplayName("Ohne Beleg, Hash, Spieler oder Zeitpunkt wird abgewiesen - und kein Klartext kommt hinein")
    void pflichtenWerdenGeprueft() {
        Freischaltablage ablage = ablage();
        UUID anna = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class, () -> ablage.belege(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.beleg(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.gutschein(null));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.beanspruche(null, anna, SPAETER));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.beanspruche(ERSTER, null, SPAETER));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.beanspruche(ERSTER, anna, null));
        // DER KLARTEXT KANN GAR NICHT HINEIN: sechzehn Zeichen sind kein Hash.
        assertThrows(IllegalArgumentException.class,
                () -> ablage.beanspruche("ABCDEFGHJKLMNPQR", anna, SPAETER));
        assertThrows(IllegalArgumentException.class, () -> Freischaltbeleg.gutschein(
                BESTELLUNG, "ABCDEFGHJKLMNPQR", 25L, MITTAGS));
        assertThrows(IllegalArgumentException.class, () -> Freischaltbeleg.gutschein(
                BESTELLUNG, ERSTER.toUpperCase(java.util.Locale.ROOT), 25L, MITTAGS));
    }
}
