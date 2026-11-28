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
 * Was jede Ablage der Verknuepfungscodes einhalten muss - im Speicher wie in MariaDB.
 *
 * <p>Gleiche Bauart wie {@link AnmeldeVertrag}. Hier stehen alle vier Zusagen aus dem
 * Klassenkopf von {@link Verknuepfablage}.
 *
 * <p><b>Die teuerste ist die dritte</b>: Stoesst ein neuer Code auf den Hash eines
 * ANDEREN Spielers, aendert sich nichts - weder dessen Code noch der alte des
 * Ausstellenden. Dieser Fall ist der einzige, in dem das Ersetzen MITTEN in seiner
 * Arbeit scheitert (der alte Code ist schon weg, der neue laesst sich nicht schreiben).
 * In MariaDB prueft er darum das {@code rollback}: Ohne es schriebe das
 * {@code setAutoCommit(true)} im {@code finally} das halbe Ersetzen fest, und der
 * Spieler staende ohne Code da.
 */
public abstract class VerknuepfVertrag {

    /** Ein fester Zeitpunkt - eine Ablage hat keine eigene Uhr. */
    protected static final Instant MITTAGS = Instant.parse("2026-11-28T12:00:00Z");

    /** Zehn Minuten spaeter - das Ende der ausgelieferten Frist. */
    protected static final Instant ABLAUF = MITTAGS.plusSeconds(600L);

    /** Zwei feste Codes und ihre Hashes - unabhaengig von der Frage, wer sie zieht. */
    protected static final String ERSTER = Verknuepfcode.hash("ABCD2345");

    protected static final String ZWEITER = Verknuepfcode.hash("WXYZ6789");

    /** Eine frische, leere Ablage. */
    protected abstract Verknuepfablage ablage();

    private static Verknuepfeintrag eintrag(String hash, UUID spieler, Instant ab,
                                            Instant bis) {
        return new Verknuepfeintrag(hash, spieler, ab, bis);
    }

    @Test
    @DisplayName("Ein Spieler ohne Code hat keinen - und das ist kein Fehler")
    void ohneCodeLeer() {
        Verknuepfablage ablage = ablage();

        assertEquals(Optional.empty(), ablage.vonSpieler(UUID.randomUUID()));
        assertEquals(Optional.empty(), ablage.zuHash(ERSTER));
    }

    @Test
    @DisplayName("Ein abgelegter Code ist unter Spieler UND Hash zu finden")
    void abgelegtIstZuFinden() {
        Verknuepfablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        Verknuepfeintrag neu = eintrag(ERSTER, anna, MITTAGS, ABLAUF);

        ablage.ersetze(neu);

        assertEquals(Optional.of(neu), ablage.vonSpieler(anna));
        assertEquals(Optional.of(neu), ablage.zuHash(ERSTER),
                "die Frage der Seite: zu welchem Spieler gehoert dieser Hash");
    }

    @Test
    @DisplayName("Ein NEUER Code ersetzt den alten - der alte ist danach nicht mehr da")
    void neuerErsetztAlten() {
        // DIE ZWEITE ZUSAGE. Bliebe der alte stehen, gaelte er weiter - ein Spieler,
        // der einen neuen Code holt, weil er den alten jemandem gezeigt hat, waere
        // nicht geschuetzt.
        Verknuepfablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        ablage.ersetze(eintrag(ERSTER, anna, MITTAGS, ABLAUF));

        Verknuepfeintrag zweiter = eintrag(ZWEITER, anna, MITTAGS.plusSeconds(60L),
                ABLAUF.plusSeconds(60L));
        ablage.ersetze(zweiter);

        assertEquals(Optional.empty(), ablage.zuHash(ERSTER),
                "der erste Code darf nicht mehr einzuloesen sein");
        assertEquals(Optional.of(zweiter), ablage.zuHash(ZWEITER));
        assertEquals(Optional.of(zweiter), ablage.vonSpieler(anna));
    }

    @Test
    @DisplayName("Derselbe Hash fuer denselben Spieler noch einmal geht durch")
    void derselbeHashNochEinmal() {
        // Kein Zusammenstoss: Der Hash gehoert ihm schon. Das Ersetzen nimmt den
        // alten weg und legt denselben neu ab - mit der neuen Frist.
        Verknuepfablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        ablage.ersetze(eintrag(ERSTER, anna, MITTAGS, ABLAUF));

        Verknuepfeintrag spaeter = eintrag(ERSTER, anna, ABLAUF, ABLAUF.plusSeconds(600L));
        ablage.ersetze(spaeter);

        assertEquals(Optional.of(spaeter), ablage.zuHash(ERSTER));
    }

    @Test
    @DisplayName("Ein Hash eines ANDEREN wird abgewiesen - und NICHTS aendert sich")
    void fremderHashAendertNichts() {
        // DIE DRITTE ZUSAGE, und die einzige Stelle, an der das Ersetzen mitten in
        // seiner Arbeit scheitert: Berts alter Code ist schon weg, Annas Hash laesst
        // sich fuer ihn nicht schreiben. Ohne rollback stuende Bert danach OHNE Code
        // da - und mit REPLACE oder ON DUPLICATE KEY UPDATE haette er sogar Annas Zeile
        // ueberschrieben.
        Verknuepfablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        Verknuepfeintrag annas = eintrag(ERSTER, anna, MITTAGS, ABLAUF);
        Verknuepfeintrag berts = eintrag(ZWEITER, bert, MITTAGS, ABLAUF);
        ablage.ersetze(annas);
        ablage.ersetze(berts);

        assertThrows(IllegalStateException.class, () -> ablage.ersetze(
                eintrag(ERSTER, bert, MITTAGS.plusSeconds(1L), ABLAUF.plusSeconds(1L))));

        assertEquals(Optional.of(annas), ablage.zuHash(ERSTER),
                "Annas Code gehoert weiter Anna");
        assertEquals(Optional.of(berts), ablage.vonSpieler(bert),
                "Berts alter Code muss stehen geblieben sein - das ist das rollback");
        assertEquals(Optional.of(berts), ablage.zuHash(ZWEITER));
    }

    @Test
    @DisplayName("Zwei Spieler stehen einander nicht im Weg")
    void zweiSpielerGetrennt() {
        Verknuepfablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();

        ablage.ersetze(eintrag(ERSTER, anna, MITTAGS, ABLAUF));
        ablage.ersetze(eintrag(ZWEITER, bert, MITTAGS, ABLAUF));

        assertEquals(anna, ablage.zuHash(ERSTER).orElseThrow().spieler());
        assertEquals(bert, ablage.zuHash(ZWEITER).orElseThrow().spieler(),
                "Berts Code darf Annas nicht ersetzt haben");
    }

    @Test
    @DisplayName("Lesen gibt auch einen ABGELAUFENEN Code zurueck - die Ablage hat keine Uhr")
    void lesenKenntKeineUhr() {
        // DIE VIERTE ZUSAGE: Ob er noch gilt, fragt der Leser mit SEINER Uhr. Eine
        // Ablage, die beim Lesen selbst die Zeit fragte, waere nur in einem Fenster
        // am Tag pruefbar.
        Verknuepfablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        ablage.ersetze(eintrag(ERSTER, anna, MITTAGS, ABLAUF));

        Verknuepfeintrag gelesen = ablage.zuHash(ERSTER).orElseThrow();

        assertTrue(gelesen.giltNoch(ABLAUF.minusMillis(1L)));
        assertFalse(gelesen.giltNoch(ABLAUF),
                "giltBis ist AUSSCHLIESSLICH - dieselbe Grenze wie auf der Seite");
    }

    @Test
    @DisplayName("Raeumen nimmt GENAU die abgelaufenen - an der Grenze eingeschlossen")
    void raeumenAnDerGrenze() {
        // BEIDE RICHTUNGEN: Annas Code laeuft genau zum Raeumzeitpunkt ab und geht
        // weg; Berts gilt eine Millisekunde laenger und bleibt. Ohne die zweite Haelfte
        // waere auch eine Ablage gruen, die beim Raeumen alles loescht.
        Verknuepfablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        ablage.ersetze(eintrag(ERSTER, anna, MITTAGS, ABLAUF));
        ablage.ersetze(eintrag(ZWEITER, bert, MITTAGS, ABLAUF.plusMillis(1L)));

        assertEquals(1, ablage.raeumeAb(ABLAUF), "genau einer ist abgelaufen");

        assertEquals(Optional.empty(), ablage.vonSpieler(anna));
        assertEquals(Optional.empty(), ablage.zuHash(ERSTER),
                "auch unter seinem Hash nicht mehr");
        assertTrue(ablage.vonSpieler(bert).isPresent(), "Berts Code gilt noch");
        assertEquals(0, ablage.raeumeAb(ABLAUF), "ein zweites Raeumen findet nichts");
    }

    @Test
    @DisplayName("Ohne Eintrag, Spieler, Hash oder Zeitpunkt wird abgewiesen")
    void pflichtenWerdenGeprueft() {
        Verknuepfablage ablage = ablage();
        UUID anna = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class, () -> ablage.ersetze(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.vonSpieler(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.zuHash(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.raeumeAb(null));
        // DER KLARTEXT KANN GAR NICHT HINEIN: Ein Eintrag traegt einen Hash, und acht
        // Zeichen sind keiner.
        assertThrows(IllegalArgumentException.class,
                () -> eintrag("ABCD2345", anna, MITTAGS, ABLAUF));
        assertThrows(IllegalArgumentException.class,
                () -> eintrag(ERSTER.toUpperCase(java.util.Locale.ROOT), anna, MITTAGS,
                        ABLAUF));
        assertThrows(IllegalArgumentException.class,
                () -> eintrag(ERSTER, null, MITTAGS, ABLAUF));
        assertThrows(IllegalArgumentException.class,
                () -> eintrag(ERSTER, anna, MITTAGS, MITTAGS));
    }
}
