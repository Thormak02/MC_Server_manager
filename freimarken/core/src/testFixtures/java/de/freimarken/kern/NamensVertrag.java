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
 * Was jede Namensablage einhalten muss - egal ob im Speicher oder in MariaDB.
 *
 * <p>Gleiche Bauart wie {@link AnmeldeVertrag}: Die Umsetzung bringt ihre eigene
 * Testklasse mit und erbt diese Pruefungen. Hier stehen alle drei Zusagen aus dem
 * Klassenkopf von {@link Namensablage}.
 *
 * <p>Dass in MariaDB wirklich nur EINE Zeile je Spieler steht, prueft
 * {@code MariaSpielernamenTest} mit rohem SQL - das kann ein umsetzungsfreier Vertrag
 * nicht. Hier wird es an der WIRKUNG geprueft: Nach einem Namenswechsel ist der alte
 * Name nicht mehr zu lesen.
 */
public abstract class NamensVertrag {

    /** Ein fester Zeitpunkt - eine Ablage hat keine eigene Uhr. */
    protected static final Instant MITTAGS = Instant.parse("2026-11-28T12:00:00Z");

    /** Eine Stunde spaeter - der zweite Beitritt. */
    protected static final Instant SPAETER = MITTAGS.plusSeconds(3600L);

    /** Eine frische, leere Ablage. */
    protected abstract Namensablage ablage();

    @Test
    @DisplayName("Ein nie gesehener Spieler hat keinen Namen - und das ist kein Fehler")
    void unbekannterHatKeinenNamen() {
        assertEquals(Optional.empty(), ablage().lies(UUID.randomUUID()),
                "kein erfundener Name und kein Wurf - die Seite zeigt dann die Kennung");
    }

    @Test
    @DisplayName("Ein Beitritt steht danach in der Ablage - mit Namen und Zeitpunkt")
    void eintragStehtDrin() {
        Namensablage ablage = ablage();
        UUID anna = UUID.randomUUID();

        ablage.schreibe(new Namenseintrag(anna, "Anna_01", MITTAGS));

        Namenseintrag gelesen = ablage.lies(anna).orElseThrow();
        assertEquals(anna, gelesen.spieler());
        assertEquals("Anna_01", gelesen.name(),
                "der Name wird nicht kleingeschrieben - er wird angezeigt");
        assertEquals(MITTAGS, gelesen.zuletzt(),
                "der Zeitpunkt muss der sein, der hereingegeben wurde");
    }

    @Test
    @DisplayName("Ein NAMENSWECHSEL ueberschreibt den alten Namen")
    void namenswechselUeberschreibt() {
        // DIE ERSTE ZUSAGE an ihrer Wirkung: eine Zeile je Spieler, der letzte
        // Beitritt gewinnt. Bliebe der alte Name stehen, stuende ein Spieler auf der
        // Seite unter dem Namen, den er abgelegt hat - und den vielleicht schon ein
        // anderer traegt.
        Namensablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        ablage.schreibe(new Namenseintrag(anna, "Anna", MITTAGS));

        ablage.schreibe(new Namenseintrag(anna, "Annabell", SPAETER));

        Namenseintrag gelesen = ablage.lies(anna).orElseThrow();
        assertEquals("Annabell", gelesen.name());
        assertEquals(SPAETER, gelesen.zuletzt());
    }

    @Test
    @DisplayName("Derselbe Name ein zweites Mal schreibt den Zeitpunkt fort")
    void derselbeNameSchreibtZeitFort() {
        // Anders als bei der Anmeldung, wo die ERSTE Zustimmung stehen bleibt: Hier
        // ist der Zeitpunkt "zuletzt gesehen", und der soll der juengste sein - nach
        // ihm waehlt die Seite, wenn zwei Zeilen denselben Namen tragen.
        Namensablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        ablage.schreibe(new Namenseintrag(anna, "Anna", MITTAGS));

        ablage.schreibe(new Namenseintrag(anna, "Anna", SPAETER));

        assertEquals(SPAETER, ablage.lies(anna).orElseThrow().zuletzt());
    }

    @Test
    @DisplayName("Zwei Spieler stehen einander nicht im Weg - auch mit demselben Namen")
    void zweiSpielerGetrennt() {
        // Derselbe Name an zwei Kennungen ist ERLAUBT: Wer seinen Namen abgibt,
        // dessen Zeile nennt ihn weiter, bis er wiederkommt. Ein eindeutiger Name
        // liesse den Beitritt des neuen Traegers scheitern.
        Namensablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();

        ablage.schreibe(new Namenseintrag(anna, "Anna", MITTAGS));
        ablage.schreibe(new Namenseintrag(bert, "Anna", SPAETER));

        assertEquals(MITTAGS, ablage.lies(anna).orElseThrow().zuletzt(),
                "Annas Zeile darf von Berts Beitritt nichts wissen");
        assertEquals(bert, ablage.lies(bert).orElseThrow().spieler());
        assertEquals("Anna", ablage.lies(bert).orElseThrow().name());
    }

    @Test
    @DisplayName("Genau sechzehn Zeichen gehen durch, siebzehn nicht")
    void laengeAnDerGrenze() {
        // BEIDE RICHTUNGEN: Ohne die erste Haelfte waere auch eine Ablage gruen, die
        // jeden Namen abweist.
        Namensablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        String genau = "x".repeat(Namenseintrag.HOECHSTE_NAMENSLAENGE);

        ablage.schreibe(new Namenseintrag(anna, genau, MITTAGS));

        assertEquals(genau, ablage.lies(anna).orElseThrow().name());
        assertThrows(IllegalArgumentException.class, () -> new Namenseintrag(anna,
                genau + "x", MITTAGS));
    }

    @Test
    @DisplayName("Ohne Spieler, Namen oder Zeitpunkt wird abgewiesen")
    void pflichtenWerdenGeprueft() {
        Namensablage ablage = ablage();
        UUID anna = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class, () -> ablage.lies(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.schreibe(null));
        assertThrows(IllegalArgumentException.class,
                () -> new Namenseintrag(null, "Anna", MITTAGS));
        assertThrows(IllegalArgumentException.class,
                () -> new Namenseintrag(anna, "Anna", null));
        assertThrows(IllegalArgumentException.class,
                () -> new Namenseintrag(anna, " ", MITTAGS));
        assertThrows(IllegalArgumentException.class,
                () -> new Namenseintrag(anna, "An" + (char) 7 + "na", MITTAGS));
        assertTrue(ablage.lies(anna).isEmpty(), "und nichts davon steht danach drin");
    }

    // --- Das Nachtragen beim Start (schreibeWennNeu) -----------------------------

    @Test
    @DisplayName("Nachtragen fuellt eine LEERE Stelle - mit Namen und Zeitpunkt")
    void nachtragenFuelltLeereStelle() {
        Namensablage ablage = ablage();
        UUID anna = UUID.randomUUID();

        assertTrue(ablage.schreibeWennNeu(new Namenseintrag(anna, "Anna_01", MITTAGS)),
                "ohne vorhandene Zeile wird eingetragen - und das wird gemeldet");

        Namenseintrag gelesen = ablage.lies(anna).orElseThrow(
                () -> new AssertionError("das Nachtragen hat nichts eingetragen"));
        assertEquals("Anna_01", gelesen.name());
        assertEquals(MITTAGS, gelesen.zuletzt());
    }

    @Test
    @DisplayName("Nachtragen ueberschreibt eine vorhandene Zeile NIE - in beiden Zeitrichtungen")
    void nachtragenUeberschreibtNicht() {
        // BEIDE RICHTUNGEN: Eine Ablage, die "nur wenn juenger" ueberschreibt, waere
        // mit der ersten Haelfte allein gruen. Der Beitritt kennt den HEUTIGEN Namen;
        // was der Server ueber einen alten Besuch weiss, darf ihn nie verdraengen -
        // auch dann nicht, wenn sein Zeitpunkt spaeter aussieht.
        Namensablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        ablage.schreibe(new Namenseintrag(anna, "Annabell", SPAETER));
        ablage.schreibe(new Namenseintrag(bert, "Bert", MITTAGS));

        assertFalse(ablage.schreibeWennNeu(new Namenseintrag(anna, "Anna", MITTAGS)),
                "es stand schon eine Zeile - gemeldet wird, dass NICHT eingetragen wurde");
        assertFalse(ablage.schreibeWennNeu(new Namenseintrag(bert, "Bertram", SPAETER)));

        assertEquals("Annabell", ablage.lies(anna).orElseThrow().name());
        assertEquals(SPAETER, ablage.lies(anna).orElseThrow().zuletzt());
        assertEquals("Bert", ablage.lies(bert).orElseThrow().name(),
                "auch ein spaeterer Zeitpunkt verdraengt die vorhandene Zeile nicht");
        assertEquals(MITTAGS, ablage.lies(bert).orElseThrow().zuletzt());
    }

    @Test
    @DisplayName("Nachtragen bei dem einen steht dem anderen nicht im Weg")
    void nachtragenJeSpieler() {
        // Derselbe Name an einer zweiten Kennung ist erlaubt (siehe zweiSpielerGetrennt);
        // die Ablage darf ihn beim Nachtragen nicht fuer "schon da" halten.
        Namensablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        ablage.schreibe(new Namenseintrag(anna, "Anna", MITTAGS));

        assertTrue(ablage.schreibeWennNeu(new Namenseintrag(bert, "Anna", SPAETER)));

        assertEquals(bert, ablage.lies(bert).orElseThrow().spieler());
        assertEquals(MITTAGS, ablage.lies(anna).orElseThrow().zuletzt(),
                "Annas Zeile darf vom Nachtragen bei Bert nichts wissen");
    }

    @Test
    @DisplayName("Nachtragen ohne Eintrag wird abgewiesen")
    void nachtragenPrueftPflichten() {
        Namensablage ablage = ablage();

        assertThrows(IllegalArgumentException.class, () -> ablage.schreibeWennNeu(null));
    }
}
