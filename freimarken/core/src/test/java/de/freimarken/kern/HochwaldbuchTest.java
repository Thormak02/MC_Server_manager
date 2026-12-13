package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Hochwaldbuch [13.12.2026, V45] - Kauf, Freibau, Aufgeben. */
class HochwaldbuchTest {

    private static final String WELT = "freimarken:hochwald";
    // Probenwerte, NICHT die Vorgabe: Preis 7.000, hoechstens 2, Feld 16, Ankunft 20.
    private static final Hochwaldwerte WERTE = new Hochwaldwerte(true, 7_000L, 2, 16, 20);
    // Ankunft weit weg, damit nur die Ankunftsprobe sie trifft.
    private static final int AX = 10_000;
    private static final int AZ = 10_000;

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();
    private Kassenattrappe kasse;
    private SpeicherSicherungen ablage;
    private Hochwaldwerte werte;
    private Hochwaldbuch buch;

    @BeforeEach
    void aufbauen() {
        kasse = new Kassenattrappe(20_000L);
        kasse.eroeffne(anna);
        kasse.eroeffne(bert);
        ablage = new SpeicherSicherungen();
        werte = WERTE;
        buch = new Hochwaldbuch(ablage, kasse, new Speicherzug(), () -> werte, 16);
        buch.lade();
    }

    @Test
    @DisplayName("45v-1: Kauf bucht den Preis genau einmal unter HOCHWALD_SICHERUNG und legt das Feld an")
    void kaufBuchtEinmal() {
        Hochwaldbuch.Entscheid e = buch.sichern(WELT, anna, 35, -3, AX, AZ);
        assertEquals(Hochwaldbuch.Bescheid.ERTEILT, e.bescheid());
        assertEquals(7_000L, e.kosten());
        assertEquals(13_000L, kasse.guthaben(anna));
        Sicherung s = e.sicherung().orElseThrow();
        // 35 liegt in Feld 2 (32..47), -3 in Feld -1 (-16..-1).
        assertEquals(2, s.zelleX());
        assertEquals(-1, s.zelleZ());
        assertEquals(1, ablage.alle().size());
        List<Buchung> verlauf = kasse.verlauf(anna, 10);
        assertEquals(1, verlauf.stream()
                .filter(b -> b.grund() == Buchungsgrund.HOCHWALD_SICHERUNG).count());
        // Zweiter Kauf am selben Feld: kein Geld, Bescheid EIGENE.
        assertEquals(Hochwaldbuch.Bescheid.EIGENE,
                buch.sichern(WELT, anna, 40, -10, AX, AZ).bescheid());
        assertEquals(13_000L, kasse.guthaben(anna));
    }

    @Test
    @DisplayName("45v-2: Freibau ausserhalb, Schutz innerhalb - an der Feldkante gemessen")
    void freibauUndSchutz() {
        buch.sichern(WELT, anna, 0, 0, AX, AZ);
        assertTrue(buch.darfBauen(WELT, anna, 15, 15));
        assertFalse(buch.darfBauen(WELT, bert, 15, 15));
        assertFalse(buch.darfBauen(WELT, bert, 0, 0));
        // Ein Block weiter ist das naechste Feld - Freibau.
        assertTrue(buch.darfBauen(WELT, bert, 16, 0));
        assertTrue(buch.darfBauen(WELT, bert, -1, 0));
        // Dasselbe Feld in einer anderen Welt ist nicht gesichert.
        assertTrue(buch.darfBauen("freimarken:kornmark", bert, 0, 0));
    }

    @Test
    @DisplayName("45v-3: fremdes Feld, Hoechstzahl, zu wenig Mark, Schalter aus - je ohne Abbuchung")
    void absagen() {
        buch.sichern(WELT, anna, 0, 0, AX, AZ);
        assertEquals(Hochwaldbuch.Bescheid.SCHON_VERGEBEN,
                buch.sichern(WELT, bert, 1, 1, AX, AZ).bescheid());
        assertEquals(20_000L, kasse.guthaben(bert));
        buch.sichern(WELT, anna, 100, 0, AX, AZ);
        assertEquals(Hochwaldbuch.Bescheid.GRENZE_ERREICHT,
                buch.sichern(WELT, anna, 200, 0, AX, AZ).bescheid());
        assertEquals(6_000L, kasse.guthaben(anna));
        werte = new Hochwaldwerte(true, 30_000L, 0, 16, 20);
        assertEquals(Hochwaldbuch.Bescheid.ZU_WENIG_MARK,
                buch.sichern(WELT, bert, 300, 0, AX, AZ).bescheid());
        assertEquals(20_000L, kasse.guthaben(bert));
        werte = new Hochwaldwerte(false, 1L, 0, 16, 20);
        assertEquals(Hochwaldbuch.Bescheid.AUS,
                buch.sichern(WELT, bert, 300, 0, AX, AZ).bescheid());
        assertEquals(2, ablage.alle().size());
    }

    @Test
    @DisplayName("45v-4: kein Feld, das den Ankunftsbereich beruehrt; Abstand 0 sperrt nichts")
    void ankunft() {
        // Ankunft bei 0/0, Abstand 20: Feld 1 (16..31) beruehrt, Feld 2 (32..47) nicht.
        assertEquals(Hochwaldbuch.Bescheid.ANKUNFT,
                buch.sichern(WELT, anna, 31, 0, 0, 0).bescheid());
        assertEquals(Hochwaldbuch.Bescheid.ERTEILT,
                buch.sichern(WELT, anna, 32, 0, 0, 0).bescheid());
        werte = new Hochwaldwerte(true, 7_000L, 0, 16, 0);
        assertEquals(Hochwaldbuch.Bescheid.ERTEILT,
                buch.sichern(WELT, anna, 0, 0, 0, 0).bescheid());
    }

    @Test
    @DisplayName("45v-5: Steuerschuld sperrt den Kauf vor dem Geld")
    void steuersperre() {
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return anna.equals(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        assertEquals(Hochwaldbuch.Bescheid.STEUERSCHULD,
                buch.sichern(WELT, anna, 0, 0, AX, AZ).bescheid());
        assertEquals(20_000L, kasse.guthaben(anna));
        assertTrue(ablage.alle().isEmpty());
    }

    @Test
    @DisplayName("45v-6: Aufgeben nur durch den Eigentuemer, ohne Erstattung; danach Freibau")
    void aufgeben() {
        buch.sichern(WELT, anna, 0, 0, AX, AZ);
        assertEquals(Hochwaldbuch.Aufgabe.FREMD, buch.aufgeben(WELT, bert, 5, 5));
        assertEquals(Hochwaldbuch.Aufgabe.KEINE, buch.aufgeben(WELT, anna, 50, 5));
        assertEquals(Hochwaldbuch.Aufgabe.AUFGEGEBEN, buch.aufgeben(WELT, anna, 5, 5));
        assertEquals(13_000L, kasse.guthaben(anna));
        assertTrue(buch.darfBauen(WELT, bert, 5, 5));
        assertTrue(ablage.alle().isEmpty());
    }

    @Test
    @DisplayName("45v-7: ungewisses Festschreiben - ein Blick in die Ablage entscheidet; der Neustart liest alles")
    void ungewissUndNeustart() {
        Zugattrappe zug = new Zugattrappe(new Speicherzug());
        zug.wirdUngewiss();
        Hochwaldbuch mitZug = new Hochwaldbuch(ablage, kasse, zug, () -> werte, 16);
        mitZug.lade();
        assertEquals(Hochwaldbuch.Bescheid.ERTEILT,
                mitZug.sichern(WELT, anna, 0, 0, AX, AZ).bescheid());
        Hochwaldbuch neu = new Hochwaldbuch(ablage, kasse, new Speicherzug(), () -> werte, 16);
        assertTrue(neu.darfBauen(WELT, bert, 0, 0), "vor dem Laden weiss das Buch nichts");
        neu.lade();
        assertFalse(neu.darfBauen(WELT, bert, 0, 0));
        assertEquals(1, neu.vonSpieler(WELT, anna).size());
    }

    // --- V45-Nacharbeit: Kaufsperre ueber fremdem Bau ---------------------------------

    private static final java.time.Instant JETZT = java.time.Instant.parse("2026-12-13T12:00:00Z");

    private Blockzeile zeile(UUID wer, int x, int y, int z, Blocktat tat, boolean gelungen,
                             int vorTagen) {
        return Blockzeile.neu(JETZT.minus(java.time.Duration.ofDays(vorTagen)), wer,
                new Blockort(WELT, x, y, z), tat, gelungen, "chest");
    }

    private Hochwaldbuch.Bescheid kaufMitBuch(UUID kaeufer, int x, int z, int tage,
                                               Blockzeile... zeilen) {
        SpeicherBlockbuch blockbuch = new SpeicherBlockbuch();
        blockbuch.schreibe(List.of(zeilen));
        buch.gibFremdbau(Fremdbau.ausBlockbuch(blockbuch, () -> JETZT, () -> tage, () -> 100));
        return buch.sichern(WELT, kaeufer, x, z, AX, AZ).bescheid();
    }

    @Test
    @DisplayName("45v-8: fremder Bau im Feld sperrt den Kauf vor dem Geld - der Erbauer bleibt drin")
    void fremderBauSperrt() {
        // Anna hat in Feld (2,-1) = 32..47 / -16..-1 eine Kiste gesetzt; Bert will sichern.
        assertEquals(Hochwaldbuch.Bescheid.FREMDER_BAU, kaufMitBuch(bert, 40, -10, 30,
                zeile(anna, 47, 64, -16, Blocktat.SETZEN, true, 3)));
        assertEquals(20_000L, kasse.guthaben(bert));
        assertTrue(ablage.alle().isEmpty());
        assertTrue(buch.darfBauen(WELT, anna, 47, -16));
        // Anna selbst darf ihr eigenes Feld sichern.
        assertEquals(Hochwaldbuch.Bescheid.ERTEILT,
                buch.sichern(WELT, anna, 40, -10, AX, AZ).bescheid());
        // Buch nicht lesbar: kein Geld, GESTOERT.
        buch.gibFremdbau((w, f, k) -> {
            throw new IllegalStateException("weg");
        });
        assertEquals(Hochwaldbuch.Bescheid.GESTOERT,
                buch.sichern(WELT, bert, 100, 100, AX, AZ).bescheid());
        assertEquals(20_000L, kasse.guthaben(bert));
    }

    @Test
    @DisplayName("45v-9: was nicht mehr steht, nicht gelang, ausserhalb liegt oder zu alt ist, sperrt nicht")
    void fremderBauGegenfaelle() {
        // Gesetzt und danach abgebaut: steht nicht mehr - ein Erdblock sperrt kein Feld.
        assertEquals(Hochwaldbuch.Bescheid.ERTEILT, kaufMitBuch(bert, 40, -10, 30,
                zeile(anna, 33, 70, -2, Blocktat.SETZEN, true, 5),
                zeile(bert, 33, 70, -2, Blocktat.ABBAUEN, true, 4),
                // abgewiesenes Setzen und fremdes Abbauen zaehlen nicht
                zeile(anna, 34, 70, -2, Blocktat.SETZEN, false, 2),
                zeile(anna, 35, 70, -2, Blocktat.ABBAUEN, true, 2),
                // knapp jenseits der Kante (48 und 0 liegen in den Nachbarfeldern)
                zeile(anna, 48, 70, -2, Blocktat.SETZEN, true, 1),
                zeile(anna, 40, 70, 0, Blocktat.SETZEN, true, 1),
                // aelter als die Frist
                zeile(anna, 36, 70, -2, Blocktat.SETZEN, true, 40),
                // eigene Bloecke und taeterlose Zeilen
                zeile(bert, 37, 70, -2, Blocktat.SETZEN, true, 1),
                zeile(Blockzeile.NIEMAND, 38, 70, -2, Blocktat.SETZEN, true, 1)));
        // Frist 0 schaltet die Pruefung ab.
        assertEquals(Hochwaldbuch.Bescheid.ERTEILT, kaufMitBuch(bert, 0, 0, 0,
                zeile(anna, 1, 70, 1, Blocktat.SETZEN, true, 1)));
        // Mehr Zeilen als die Grenze: sichere Richtung, kein Verkauf.
        SpeicherBlockbuch voll = new SpeicherBlockbuch();
        List<Blockzeile> viele = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            viele.add(zeile(anna, 200 + i, 70, 200, Blocktat.ABBAUEN, true, 1));
        }
        voll.schreibe(viele);
        buch.gibFremdbau(Fremdbau.ausBlockbuch(voll, () -> JETZT, () -> 30, () -> 5));
        assertEquals(Hochwaldbuch.Bescheid.FREMDER_BAU,
                buch.sichern(WELT, anna, 200, 200, AX, AZ).bescheid());
    }
}
