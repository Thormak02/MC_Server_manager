package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was JEDE Umsetzung von {@link Gedenkablage} halten muss [09.12.2026, D11] - im
 * Arbeitsspeicher und in MariaDB. Die tragende Zusage: Ein Platz wird nur EINMAL gesetzt
 * (zweimal freigeben -> einmal), und jede Aenderung prueft den Zustand.
 */
public abstract class GedenkVertrag {

    protected static final Instant T0 = Instant.parse("2026-12-09T07:00:00.123Z");

    /** Eine frische, leere Ablage. */
    protected abstract Gedenkablage ablage();

    @Test
    @DisplayName("31na-01 - beantrage legt eine Zeile 'beantragt' ohne Platz an, mit allen Werten")
    void beantrage() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long nr = a.beantrage(Gedenkwerte.TAFEL, anna, "Zum Gedenken|an <Anna>", 50_000L, T0);
        Gedenkablage.Eintrag e = a.lies(nr).orElseThrow();
        assertEquals(nr, e.id());
        assertEquals(Gedenkwerte.TAFEL, e.art());
        assertEquals(anna, e.stifter());
        assertEquals("Zum Gedenken|an <Anna>", e.text());
        assertEquals(50_000L, e.preis());
        assertNull(e.platz());
        assertEquals(Gedenkablage.BEANTRAGT, e.zustand());
        assertFalse(e.stifterUngelesen());
        assertEquals(T0, e.beantragt());
        assertEquals(List.of(e), a.beantragte(Gedenkwerte.TAFEL));
        assertTrue(a.lies(nr + 1000L).isEmpty());
    }

    @Test
    @DisplayName("31na-02 - setzePlatz nur einmal je Antrag und nur auf einen freien Platz")
    void platzNurEinmal() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        UUID team = UUID.randomUUID();
        long eins = a.beantrage(Gedenkwerte.TAFEL, anna, "Eins", 10L, T0);
        long zwei = a.beantrage(Gedenkwerte.TAFEL, anna, "Zwei", 10L, T0);
        assertTrue(a.setzePlatz(eins, "t1", team, T0.plusSeconds(1)));
        // Derselbe Antrag zum zweiten Mal - auch auf einen anderen Platz: nein.
        assertFalse(a.setzePlatz(eins, "t2", team, T0.plusSeconds(2)));
        // Ein anderer Antrag auf den belegten Platz: nein.
        assertFalse(a.setzePlatz(zwei, "t1", team, T0.plusSeconds(2)));
        Gedenkablage.Eintrag e = a.lies(eins).orElseThrow();
        assertEquals("t1", e.platz());
        assertEquals(Gedenkablage.STEHT, e.zustand());
        assertTrue(e.stifterUngelesen());
        assertEquals(team, e.entschiedenVon());
        assertEquals(T0.plusSeconds(1), e.entschieden());
        assertEquals(Set.of("t1"), a.belegtePlaetze(Gedenkwerte.TAFEL));
        assertEquals(Gedenkablage.BEANTRAGT, a.lies(zwei).orElseThrow().zustand());
    }

    @Test
    @DisplayName("31na-03 - entscheide nur aus dem genannten Zustand; Entfernen macht den Platz frei")
    void entscheiden() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long nr = a.beantrage(Gedenkwerte.TAFEL, anna, "Text", 10L, T0);
        assertFalse(a.entscheide(nr, Gedenkablage.STEHT, Gedenkablage.ENTFERNT, null, T0));
        assertTrue(a.setzePlatz(nr, "t1", null, T0));
        assertTrue(a.entscheide(nr, Gedenkablage.STEHT, Gedenkablage.ENTFERNT, null, T0));
        assertFalse(a.entscheide(nr, Gedenkablage.STEHT, Gedenkablage.ENTFERNT, null, T0));
        Gedenkablage.Eintrag e = a.lies(nr).orElseThrow();
        assertEquals(Gedenkablage.ENTFERNT, e.zustand());
        assertNull(e.platz());
        assertNull(e.entschiedenVon());
        assertEquals(Set.of(), a.belegtePlaetze(Gedenkwerte.TAFEL));
        // Der frei gewordene Platz nimmt einen neuen Antrag.
        long neu = a.beantrage(Gedenkwerte.TAFEL, anna, "Neu", 10L, T0);
        assertTrue(a.setzePlatz(neu, "t1", null, T0));
    }

    @Test
    @DisplayName("31na-04 - vonStifter: neueste zuerst, nur die eigenen; Nummern verschieden")
    void vonStifter() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        long eins = a.beantrage(Gedenkwerte.TAFEL, anna, "Eins", 10L, T0);
        long fremd = a.beantrage(Gedenkwerte.TAFEL, bert, "Fremd", 10L, T0);
        long zwei = a.beantrage(Gedenkwerte.TAFEL, anna, "Zwei", 10L, T0);
        assertNotEquals(eins, zwei);
        assertEquals(List.of(zwei, eins), a.vonStifter(anna).stream()
                .map(Gedenkablage.Eintrag::id).toList());
        assertTrue(a.entscheide(fremd, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, null,
                T0));
        assertEquals(List.of(eins, zwei), a.beantragte(Gedenkwerte.TAFEL).stream()
                .map(Gedenkablage.Eintrag::id).toList());
    }

    @Test
    @DisplayName("31na-05 - stehende: nur Zustand steht und nur diese Art; Entfernen nimmt sie heraus [D12]")
    void stehende() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long offen = a.beantrage(Gedenkwerte.TAFEL, anna, "Offen", 10L, T0);
        long steht = a.beantrage(Gedenkwerte.TAFEL, anna, "Steht", 10L, T0);
        long andere = a.beantrage("statue", anna, "wilhelm", "", 10L, T0);
        assertEquals("wilhelm", a.lies(andere).orElseThrow().vorlage());
        assertEquals("", a.lies(andere).orElseThrow().text());
        assertNull(a.lies(offen).orElseThrow().vorlage());
        assertTrue(a.setzePlatz(steht, "t1", null, T0));
        assertTrue(a.setzePlatz(andere, "s1", null, T0));
        assertEquals(List.of(steht), a.stehende(Gedenkwerte.TAFEL).stream()
                .filter(e -> e.stifter().equals(anna)).map(Gedenkablage.Eintrag::id).toList());
        assertTrue(a.entscheide(steht, Gedenkablage.STEHT, Gedenkablage.ENTFERNT, null, T0));
        assertEquals(List.of(), a.stehende(Gedenkwerte.TAFEL).stream()
                .filter(e -> e.stifter().equals(anna)).map(Gedenkablage.Eintrag::id).toList());
        assertEquals(Gedenkablage.BEANTRAGT, a.lies(offen).orElseThrow().zustand());
    }

    @Test
    @DisplayName("31na-34 - ungelesen: nur entschiedene des Stifters; gelesen nur im gelesenen Zustand [D13]")
    void ungelesen() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        long offen = a.beantrage(Gedenkwerte.TAFEL, anna, "Offen", 10L, T0);
        long steht = a.beantrage(Gedenkwerte.TAFEL, anna, "Steht", 10L, T0);
        long weg = a.beantrage(Gedenkwerte.TAFEL, anna, "Weg", 10L, T0);
        long fremd = a.beantrage(Gedenkwerte.TAFEL, bert, "Fremd", 10L, T0);
        assertTrue(a.setzePlatz(steht, "t1", null, T0));
        assertTrue(a.entscheide(weg, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, null, T0));
        assertTrue(a.entscheide(fremd, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, null,
                T0));
        assertEquals(List.of(steht, weg), a.ungeleseneVon(anna).stream()
                .map(Gedenkablage.Eintrag::id).toList());
        // Falscher Zustand: nichts vermerkt (eine neuere Entscheidung bleibt ungelesen).
        assertFalse(a.vermerkeGelesen(steht, Gedenkablage.ABGELEHNT));
        assertFalse(a.vermerkeGelesen(offen, Gedenkablage.BEANTRAGT));
        assertTrue(a.vermerkeGelesen(steht, Gedenkablage.STEHT));
        assertFalse(a.vermerkeGelesen(steht, Gedenkablage.STEHT), "zweimal -> einmal");
        assertFalse(a.lies(steht).orElseThrow().stifterUngelesen());
        assertEquals(List.of(weg), a.ungeleseneVon(anna).stream()
                .map(Gedenkablage.Eintrag::id).toList());
        // Eine neue Entscheidung (Entfernen) setzt die Marke wieder.
        assertTrue(a.entscheide(steht, Gedenkablage.STEHT, Gedenkablage.ENTFERNT, null, T0));
        assertEquals(List.of(steht, weg), a.ungeleseneVon(anna).stream()
                .map(Gedenkablage.Eintrag::id).toList());
        assertEquals(List.of(fremd), a.ungeleseneVon(bert).stream()
                .map(Gedenkablage.Eintrag::id).toList());
    }

    @Test
    @DisplayName("31na-86 - merkeNeu [D20, D22]: nur ein stehender, still gelesener (nie"
            + " gemeldeter) Antrag wird wieder ungelesen; beantragt, abgelehnt, unbekannt und"
            + " schon ungelesen bleiben")
    void merkeNeu() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long offen = a.beantrage(Gedenkwerte.TAFEL, anna, "Offen", 10L, T0);
        long steht = a.beantrage(Gedenkwerte.TAFEL, anna, "Steht", 10L, T0);
        long weg = a.beantrage(Gedenkwerte.TAFEL, anna, "Weg", 10L, T0);
        assertTrue(a.setzePlatz(steht, "t1", null, T0));
        assertTrue(a.entscheide(weg, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, null, T0));
        assertFalse(a.merkeNeu(steht), "schon ungelesen: nichts zu merken");
        // [D22] Still gelesen (Freigabe ohne Bau) - nur dann merkt merkeNeu neu.
        assertTrue(a.vermerkeStill(steht, Gedenkablage.STEHT));
        assertTrue(a.vermerkeGelesen(weg, Gedenkablage.ABGELEHNT));
        assertFalse(a.merkeNeu(offen));
        assertFalse(a.merkeNeu(weg));
        assertFalse(a.merkeNeu(steht + 1000L));
        assertEquals(List.of(), a.ungeleseneVon(anna));
        assertTrue(a.merkeNeu(steht));
        Gedenkablage.Eintrag e = a.lies(steht).orElseThrow();
        assertTrue(e.stifterUngelesen());
        assertEquals(Gedenkablage.STEHT, e.zustand());
        assertEquals("t1", e.platz());
        assertEquals(List.of(steht), a.ungeleseneVon(anna).stream()
                .map(Gedenkablage.Eintrag::id).toList());
        assertFalse(a.lies(weg).orElseThrow().stifterUngelesen());
        assertFalse(a.lies(offen).orElseThrow().stifterUngelesen());
    }
}
