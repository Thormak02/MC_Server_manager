package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Ausbaustufen der Freistaedte [07.12.2026, C1]: Flaeche, Kauf, Vorteile. */
class AusbauTest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Wirtschaftsstand VORGABE =
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE);
    private static final Warpverzeichnis WARPS =
            Warpverzeichnis.ausWelten(List.of("kornmark", "altfurt", "freistaedte"));

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();

    private SpeicherLager lager;
    private Stadtkasse stadtkasse;
    private SpeicherAusbau ablage;
    private Freistadtbuch buch;
    private Grundstuecksbuch grundbuch;

    @BeforeEach
    void aufbauen() {
        lager = new SpeicherLager();
        Kasse kasse = new SpeicherKasse(10_000_000L);
        stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
        buch = new Freistadtbuch(Feldgrenze.freistaedte(), lager, kasse, stadtkasse,
                WARPS, VORGABE, new Kosmetikattrappe(), new Speicherzug());
        SpeicherGrundstuecke grund = new SpeicherGrundstuecke();
        buch.gibGrundstuecke(grund);
        grundbuch = new Grundstuecksbuch(Feldgrenze.freistaedte(), lager, grund, kasse,
                stadtkasse, VORGABE, new Speicherzug());
        ablage = new SpeicherAusbau();
        Stadtausbau ausbau = new Stadtausbau(ablage, buch.plan(), VORGABE);
        buch.gibAusbau(ausbau);
        grundbuch.gibAusbau(ausbau);
    }

    private Parzelle gegruendet() {
        buch.gruende(WELT, anna, "annastadt", 99);
        return buch.staedte(WELT).get(0);
    }

    private int mitteX(Parzelle stadt) {
        return buch.plan().feldMitte(stadt.x());
    }

    private int mitteZ(Parzelle stadt) {
        return buch.plan().feldMitte(stadt.z());
    }

    /** Der ERSTE Block der feldrelativen Zelle {@code rel} auf der X-Achse. */
    private int blockX(Parzelle stadt, int rel) {
        return buch.plan().zellenAnfang(buch.plan().ersteZelle(stadt.x()) + rel);
    }

    private int blockZ(Parzelle stadt, int rel) {
        return buch.plan().zellenAnfang(buch.plan().ersteZelle(stadt.z()) + rel);
    }

    private long ausgebucht(Parzelle stadt) {
        return Math.abs(stadtkasse.summeSeit(stadt, Instant.EPOCH,
                Buchungsgrund.FREISTADT_AUSBAU));
    }

    // --------------------------------------------------------------- Flaeche

    @Test
    @DisplayName("Flaeche: Rand innen und aussen je Kante, ungerader Rest nach +X/+Z")
    void randJeKante() {
        // kante 10: Zellen 3..12 nutzbar
        assertFalse(Ausbauwerte.nutzbar(10, 16, 2, 5));
        assertTrue(Ausbauwerte.nutzbar(10, 16, 3, 5));
        assertTrue(Ausbauwerte.nutzbar(10, 16, 12, 5));
        assertFalse(Ausbauwerte.nutzbar(10, 16, 13, 5));
        assertFalse(Ausbauwerte.nutzbar(10, 16, 5, 2));
        assertFalse(Ausbauwerte.nutzbar(10, 16, 5, 13));
        // kante 12: 2..13
        assertFalse(Ausbauwerte.nutzbar(12, 16, 1, 5));
        assertTrue(Ausbauwerte.nutzbar(12, 16, 2, 13));
        assertFalse(Ausbauwerte.nutzbar(12, 16, 14, 5));
        // kante 13: 1..13 - der breitere Rand liegt im Osten/Sueden
        assertFalse(Ausbauwerte.nutzbar(13, 16, 0, 5));
        assertTrue(Ausbauwerte.nutzbar(13, 16, 1, 1));
        assertTrue(Ausbauwerte.nutzbar(13, 16, 13, 13));
        assertFalse(Ausbauwerte.nutzbar(13, 16, 14, 5));
        assertFalse(Ausbauwerte.nutzbar(13, 16, 5, 14));
        // kante 14: 1..14
        assertTrue(Ausbauwerte.nutzbar(14, 16, 14, 14));
        assertFalse(Ausbauwerte.nutzbar(14, 16, 15, 5));
        // kante 16: alles
        assertTrue(Ausbauwerte.nutzbar(16, 16, 0, 0));
        assertTrue(Ausbauwerte.nutzbar(16, 16, 15, 15));
    }

    @Test
    @DisplayName("Stadtschmuck je Stufe: Stadtbanner ab 2, Kartenfarbe ab 3; Ausbau aus - keine Schranke")
    void schmuckJeStufe() {
        Ausbauwerte w = Ausbauwerte.VORGABE;
        assertFalse(w.schmuckErlaubt(Kosmetikart.STADTBANNER, 1));
        assertTrue(w.schmuckErlaubt(Kosmetikart.STADTBANNER, 2));
        assertFalse(w.schmuckErlaubt(Kosmetikart.KARTENFARBE, 2));
        assertTrue(w.schmuckErlaubt(Kosmetikart.KARTENFARBE, 3));
        assertTrue(Ausbauwerte.AUS.schmuckErlaubt(Kosmetikart.KARTENFARBE, 1));
        assertEquals("stadtbanner ab 2, kartenfarbe ab 3", w.schmuckText());
        assertThrows(IllegalArgumentException.class, () -> new Ausbauwerte(w.stufen(),
                java.util.Map.of(Kosmetikart.TITEL, 2)), "Spielerschmuck hat keine Stufe");
    }

    @Test
    @DisplayName("Flaeche: jede hoehere Stufe enthaelt die niedrigere - nichts geht verloren")
    void flaecheWaechstNur() {
        List<Ausbauwerte.Stufe> stufen = Ausbauwerte.VORGABE.stufen();
        for (int i = 1; i < stufen.size(); i++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    if (Ausbauwerte.nutzbar(stufen.get(i - 1).kante(), 16, x, z)) {
                        assertTrue(Ausbauwerte.nutzbar(stufen.get(i).kante(), 16, x, z),
                                "Stufe " + (i + 1) + " verliert Zelle " + x + "/" + z);
                    }
                }
            }
        }
        assertThrows(IllegalArgumentException.class, () -> new Ausbauwerte(List.of(
                new Ausbauwerte.Stufe(0L, 12, 0), new Ausbauwerte.Stufe(5L, 10, 0))),
                "eine fallende Kante naehme Flaeche weg");
        assertThrows(IllegalArgumentException.class, () -> new Ausbauwerte(List.of(
                new Ausbauwerte.Stufe(5L, 10, 0))), "Stufe 1 kostet nichts");
    }

    @Test
    @DisplayName("Flaeche: erster und letzter Block einer Zelle, auch im negativen Feld")
    void blockeImNegativenFeld() {
        Stadtfeldplan plan = buch.plan();
        Stadtausbau ausbau = buch.ausbau().orElseThrow();
        Parzelle stadt = new Parzelle(77L, WELT, -3, -2, anna, Set.of(), 1L,
                Instant.parse("2026-01-01T00:00:00Z"), Art.FREISTADT,
                Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV, "minusstadt",
                Parzelle.KEINE_RECHTE, UUID.randomUUID(), Parzelle.KEINE_REGELN,
                Parzelle.NIE_BESUCHT);
        int ersteX = plan.ersteZelle(-3);
        int ersteZ = plan.ersteZelle(-2);
        int innenZ = plan.zellenAnfang(ersteZ + 5);
        // Zelle 2 (letzter Block) draussen, Zelle 3 (erster Block) drin
        assertFalse(ausbau.nutzbarerBlock(stadt, plan.zellenEnde(ersteX + 2), innenZ));
        assertTrue(ausbau.nutzbarerBlock(stadt, plan.zellenAnfang(ersteX + 3), innenZ));
        assertTrue(ausbau.nutzbarerBlock(stadt, plan.zellenEnde(ersteX + 12), innenZ));
        assertFalse(ausbau.nutzbarerBlock(stadt, plan.zellenAnfang(ersteX + 13), innenZ));
        assertTrue(plan.zellenAnfang(ersteX) < 0, "das Feld liegt wirklich im Negativen");
    }

    @Test
    @DisplayName("Bauwache: Aussenring sperrt auch den Besitzer; Tuer und Ausbau oeffnen")
    void bauwacheAmRing() {
        Parzelle stadt = gegruendet();
        int innen = blockZ(stadt, 5);
        assertEquals(Freistadtbuch.Bauurteil.AUSSERHALB_AUSBAU,
                buch.darfBauen(WELT, anna, Tat.BAUEN, blockX(stadt, 0), innen));
        assertEquals(Freistadtbuch.Bauurteil.ERLAUBT,
                buch.darfBauen(WELT, anna, Tat.BAUEN, blockX(stadt, 3), innen));
        assertEquals(Freistadtbuch.Bauurteil.ERLAUBT,
                buch.darfBauen(WELT, anna, Tat.BENUTZEN, blockX(stadt, 0), innen),
                "Tueren und Behaelter im Aussenring bleiben benutzbar");
        stadtkasse.einzahlen(stadt, 2_000_000L, Buchungsgrund.STADTKASSE_ZURUECK);
        for (int ziel = 2; ziel <= 5; ziel++) {
            assertEquals(Freistadtbuch.Ausbaubescheid.AUSGEBAUT, buch.baueAus(WELT, anna,
                    mitteX(stadt), mitteZ(stadt), ziel).bescheid());
        }
        assertEquals(Freistadtbuch.Bauurteil.ERLAUBT,
                buch.darfBauen(WELT, anna, Tat.BAUEN, blockX(stadt, 0), innen),
                "auf Stufe 5 ist das ganze Feld nutzbar");
    }

    @Test
    @DisplayName("Grundstueck: Zuschnitt im Aussenring abgesagt, innen erteilt")
    void zuschnittNurInnen() {
        Parzelle stadt = gegruendet();
        int z = blockZ(stadt, 5);
        assertEquals(Grundstuecksbuch.Bescheid.AUSSERHALB_AUSBAU, grundbuch.schneideZu(WELT,
                anna, new Blockecke(blockX(stadt, 2), z),
                new Blockecke(blockX(stadt, 4), z)).bescheid());
        assertEquals(Grundstuecksbuch.Bescheid.ERTEILT, grundbuch.schneideZu(WELT,
                anna, new Blockecke(blockX(stadt, 3), z),
                new Blockecke(blockX(stadt, 4), z)).bescheid());
    }

    // --------------------------------------------------------------- Kauf

    @Test
    @DisplayName("Kauf: genau einmal gebucht, die Stufe steigt um eins")
    void kaufGenauEinmal() {
        Parzelle stadt = gegruendet();
        stadtkasse.einzahlen(stadt, 150_000L, Buchungsgrund.STADTKASSE_ZURUECK);

        Freistadtbuch.Ausbauentscheid stand = buch.baueAus(WELT, anna, mitteX(stadt),
                mitteZ(stadt), 0);
        assertEquals(Freistadtbuch.Ausbaubescheid.STAND, stand.bescheid());
        assertEquals(1, stand.stufe());
        assertEquals(100_000L, stand.preis());
        assertEquals(0L, ausgebucht(stadt), "Ansehen bucht nichts");

        Freistadtbuch.Ausbauentscheid kauf = buch.baueAus(WELT, anna, mitteX(stadt),
                mitteZ(stadt), 2);
        assertEquals(Freistadtbuch.Ausbaubescheid.AUSGEBAUT, kauf.bescheid());
        assertEquals(2, kauf.stufe());
        assertEquals(50_000L, kauf.stand());
        assertEquals(50_000L, stadtkasse.stand(stadt));
        assertEquals(100_000L, ausgebucht(stadt));
        assertEquals(2, ablage.stufe(stadt.id()));
        assertEquals(12, buch.ausbau().orElseThrow().kante(stadt));
    }

    @Test
    @DisplayName("Gleichzeitigkeit: zweimal bestaetigen kauft EINE Stufe")
    void zweimalBestaetigen() {
        Parzelle stadt = gegruendet();
        stadtkasse.einzahlen(stadt, 2_000_000L, Buchungsgrund.STADTKASSE_ZURUECK);
        assertEquals(Freistadtbuch.Ausbaubescheid.AUSGEBAUT, buch.baueAus(WELT, anna,
                mitteX(stadt), mitteZ(stadt), 2).bescheid());
        Freistadtbuch.Ausbauentscheid zweiter = buch.baueAus(WELT, anna, mitteX(stadt),
                mitteZ(stadt), 2);
        assertEquals(Freistadtbuch.Ausbaubescheid.STUFE_VERALTET, zweiter.bescheid());
        assertEquals(100_000L, ausgebucht(stadt), "nur EINE Buchung");
        assertEquals(2, ablage.stufe(stadt.id()));
    }

    @Test
    @DisplayName("Gleichzeitigkeit: Stufe in der Ablage schon weiter - Zug bucht nichts")
    void ablageSchonWeiter() {
        Parzelle stadt = gegruendet();
        stadtkasse.einzahlen(stadt, 2_000_000L, Buchungsgrund.STADTKASSE_ZURUECK);
        // Ein anderer Weg hat gehoben, der Zwischenspeicher weiss es noch nicht.
        assertTrue(ablage.erhoehe(stadt.id(), 1));
        Freistadtbuch.Ausbauentscheid kauf = buch.baueAus(WELT, anna, mitteX(stadt),
                mitteZ(stadt), 2);
        assertEquals(Freistadtbuch.Ausbaubescheid.STUFE_VERALTET, kauf.bescheid());
        assertEquals(0L, ausgebucht(stadt));
        assertEquals(2, ablage.stufe(stadt.id()), "nur hochgesetzt, wenn noch alt");
        // Der Zwischenspeicher ist nachgezogen: Der naechste Kauf ist Stufe 3.
        assertEquals(2, buch.ausbau().orElseThrow().stufe(stadt));
        assertEquals(Freistadtbuch.Ausbaubescheid.AUSGEBAUT, buch.baueAus(WELT, anna,
                mitteX(stadt), mitteZ(stadt), 3).bescheid());
        assertEquals(250_000L, ausgebucht(stadt));
    }

    @Test
    @DisplayName("Absagen ohne Buchung: fremd, keine Stadt, zu wenig, Steuerschuld, Hoechststufe")
    void absagenOhneBuchung() {
        Parzelle stadt = gegruendet();
        stadtkasse.einzahlen(stadt, 50_000L, Buchungsgrund.STADTKASSE_ZURUECK);

        assertEquals(Freistadtbuch.Ausbaubescheid.FREMDE_STADT, buch.baueAus(WELT, bert,
                mitteX(stadt), mitteZ(stadt), 2).bescheid());
        int leer = buch.plan().feldMitte(stadt.x() + 3);
        assertEquals(Freistadtbuch.Ausbaubescheid.KEINE_STADT, buch.baueAus(WELT, anna,
                leer, leer, 2).bescheid());
        Freistadtbuch.Ausbauentscheid arm = buch.baueAus(WELT, anna, mitteX(stadt),
                mitteZ(stadt), 2);
        assertEquals(Freistadtbuch.Ausbaubescheid.ZU_WENIG, arm.bescheid());
        assertEquals(100_000L, arm.preis());
        assertEquals(50_000L, arm.stand());
        assertEquals(0L, ausgebucht(stadt));
        assertEquals(50_000L, stadtkasse.stand(stadt));

        stadtkasse.einzahlen(stadt, 100_000L, Buchungsgrund.STADTKASSE_ZURUECK);
        buch.gibSteuersperre(GesperrteSteuer.stadt(stadt));
        assertEquals(Freistadtbuch.Ausbaubescheid.STEUERSCHULD, buch.baueAus(WELT, anna,
                mitteX(stadt), mitteZ(stadt), 2).bescheid());
        assertEquals(0L, ausgebucht(stadt));
        assertEquals(1, ablage.stufe(stadt.id()));

        buch.gibSteuersperre(Steuersperre.NIE);
        for (int bisher = 1; bisher < 5; bisher++) {
            assertTrue(ablage.erhoehe(stadt.id(), bisher));
        }
        // Wie nach einem Neustart: Der Stadtausbau liest die Stufen frisch.
        buch.gibAusbau(new Stadtausbau(ablage, buch.plan(), VORGABE));
        Freistadtbuch.Ausbauentscheid oben = buch.baueAus(WELT, anna, mitteX(stadt),
                mitteZ(stadt), 6);
        assertEquals(Freistadtbuch.Ausbaubescheid.HOECHSTSTUFE, oben.bescheid());
        assertEquals(0L, ausgebucht(stadt));
    }

    @Test
    @DisplayName("Aus: leere Stufenliste - ganzes Feld nutzbar, nichts zu kaufen")
    void ausbauAus() {
        Wirtschaftsstand aus = new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitFreistaedten(
                Freistadtwerte.VORGABE.mitAusbau(Ausbauwerte.AUS)));
        Stadtausbau ohne = new Stadtausbau(ablage, buch.plan(), aus);
        buch.gibAusbau(ohne);
        Parzelle stadt = gegruendet();
        assertEquals(Freistadtbuch.Bauurteil.ERLAUBT, buch.darfBauen(WELT, anna, Tat.BAUEN,
                blockX(stadt, 0), blockZ(stadt, 0)));
        assertEquals(Freistadtbuch.Ausbaubescheid.AUS, buch.baueAus(WELT, anna,
                mitteX(stadt), mitteZ(stadt), 2).bescheid());
    }

    // --------------------------------------------------------------- Vorteile

    @Test
    @DisplayName("Gebuehr: die Klemme - Grundwert ohne Wert, sonst Grundwert bis Hoechstgebuehr")
    void gebuehrKlemme() {
        Ausbauwerte w = Ausbauwerte.VORGABE;
        assertEquals(List.of(5, 8, 10, 12, 15), w.stufen().stream()
                .map(Ausbauwerte.Stufe::gebuehrHoechst).toList());
        assertEquals(0, w.gebuehrProzent(0, 1, null), "nichts gesetzt - der Grundwert");
        assertEquals(3, w.gebuehrProzent(3, 5, null));
        assertEquals(4, w.gebuehrProzent(0, 1, 4));
        assertEquals(5, w.gebuehrProzent(0, 1, 9), "ueber der Hoechstgebuehr der Stufe");
        assertEquals(9, w.gebuehrProzent(0, 3, 9));
        assertEquals(3, w.gebuehrProzent(3, 1, 1), "nie unter dem Grundwert");
        assertEquals(2, Ausbauwerte.AUS.gebuehrProzent(2, 1, 9), "Ausbau aus - Grundwert");
        assertEquals(7, w.gebuehrObergrenze(7, 1), "Grundwert ueber der Hoechstgebuehr");
        assertThrows(IllegalArgumentException.class,
                () -> new Ausbauwerte.Stufe(0L, 10, 51), "ueber 50 wuerfe jeder Kauf");
        assertEquals(List.of(10, 12, 13, 14, 16), w.stufen().stream()
                .map(Ausbauwerte.Stufe::kante).toList());
        assertEquals(List.of(0L, 100_000L, 250_000L, 500_000L, 1_000_000L), w.stufen()
                .stream().map(Ausbauwerte.Stufe::preis).toList());
    }

    @Test
    @DisplayName("Gebuehr: nur der Besitzer setzt, nur im Bereich; der Kauf bucht den Satz")
    void gebuehrSetzenUndKaufen() {
        Parzelle stadt = gegruendet();
        int z = blockZ(stadt, 5);
        assertEquals(Freistadtbuch.Gebuehrbescheid.FREMDE_STADT, buch.setzeGebuehr(WELT,
                bert, mitteX(stadt), mitteZ(stadt), 4).bescheid());
        Freistadtbuch.Gebuehrentscheid zuHoch = buch.setzeGebuehr(WELT, anna,
                mitteX(stadt), mitteZ(stadt), 6);
        assertEquals(Freistadtbuch.Gebuehrbescheid.AUSSER_BEREICH, zuHoch.bescheid());
        assertEquals(5, zuHoch.hoechst());
        assertEquals(0, zuHoch.wirksam(), "nichts gesetzt");
        Freistadtbuch.Gebuehrentscheid gesetzt = buch.setzeGebuehr(WELT, anna,
                mitteX(stadt), mitteZ(stadt), 5);
        assertEquals(Freistadtbuch.Gebuehrbescheid.GESETZT, gesetzt.bescheid());
        assertEquals(5, gesetzt.wirksam());
        assertEquals(5, buch.setzeGebuehr(WELT, anna, mitteX(stadt), mitteZ(stadt), null)
                .wirksam());

        assertEquals(Grundstuecksbuch.Bescheid.ERTEILT, grundbuch.schneideZu(WELT, anna,
                new Blockecke(blockX(stadt, 3), z), new Blockecke(blockX(stadt, 4), z))
                .bescheid());
        Grundstuecksbuch.Entscheid angebot = grundbuch.biete(WELT, anna, blockX(stadt, 3),
                z, 1_000L);
        assertEquals(Grundstuecksbuch.Bescheid.ANGEBOTEN, angebot.bescheid());
        assertEquals(5, angebot.prozent(), "das Angebot nennt den wirksamen Satz");
        Grundstuecksbuch.Entscheid kauf = grundbuch.kaufe(WELT, bert, blockX(stadt, 3), z);
        assertEquals(Grundstuecksbuch.Bescheid.GEKAUFT, kauf.bescheid());
        assertEquals(5, kauf.prozent());
        assertEquals(50L, kauf.gebuehr());
        assertEquals(50L, stadtkasse.stand(stadt), "die Gebuehr fliesst in die Stadtkasse");

        // Die Zeile mit Gebuehr steht auf Stufe 1 - der Ausbau hebt sie trotzdem.
        stadtkasse.einzahlen(stadt, 200_000L, Buchungsgrund.STADTKASSE_ZURUECK);
        assertEquals(Freistadtbuch.Ausbaubescheid.AUSGEBAUT, buch.baueAus(WELT, anna,
                mitteX(stadt), mitteZ(stadt), 2).bescheid());
        assertEquals(2, ablage.stufe(stadt.id()));
        assertEquals(8, buch.setzeGebuehr(WELT, anna, mitteX(stadt), mitteZ(stadt), null)
                .hoechst());
    }

    @Test
    @DisplayName("Gebuehr: sinkt die Hoechstgebuehr beim Neuladen, gilt die neue Grenze")
    void gebuehrNachNeuladen() {
        Parzelle stadt = gegruendet();
        assertEquals(Freistadtbuch.Gebuehrbescheid.GESETZT, buch.setzeGebuehr(WELT, anna,
                mitteX(stadt), mitteZ(stadt), 5).bescheid());
        List<Ausbauwerte.Stufe> kleiner = new java.util.ArrayList<>(
                Ausbauwerte.VORGABE.stufen());
        kleiner.set(0, new Ausbauwerte.Stufe(0L, 10, 3));
        Wirtschaftsstand neu = new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitFreistaedten(
                Freistadtwerte.VORGABE.mitAusbau(new Ausbauwerte(kleiner))));
        Stadtausbau neugeladen = new Stadtausbau(ablage, buch.plan(), neu);
        assertEquals(3, neugeladen.gebuehrProzent(stadt, 0));
        assertEquals(5, neugeladen.gesetzteGebuehr(stadt), "die Zeile bleibt unberuehrt");
        Stadtausbau aus = new Stadtausbau(ablage, buch.plan(), new Wirtschaftsstand(
                Wirtschaftswerte.VORGABE.mitFreistaedten(
                        Freistadtwerte.VORGABE.mitAusbau(Ausbauwerte.AUS))));
        buch.gibAusbau(aus);
        assertEquals(Freistadtbuch.Gebuehrbescheid.AUS, buch.setzeGebuehr(WELT, anna,
                mitteX(stadt), mitteZ(stadt), 2).bescheid());
        assertEquals(0, aus.gebuehrProzent(stadt, 0));
    }

    @Test
    @DisplayName("Gebuehr: 'mehr mit hoeherer Stufe' nur, wenn eine hoehere Stufe mehr erlaubt;"
            + " -1 und 101 sind ausser Bereich")
    void gebuehrMehrMitAusbau() {
        Parzelle stadt = gegruendet();
        Freistadtbuch.Gebuehrentscheid eins = buch.setzeGebuehr(WELT, anna, mitteX(stadt),
                mitteZ(stadt), null);
        assertEquals(Freistadtbuch.Gebuehrbescheid.STAND, eins.bescheid());
        assertTrue(eins.mehrMitAusbau(), "Stufe 1 von 5 - Stufe 2 erlaubt 8");
        for (int falsch : new int[] {-1, 101}) {
            assertEquals(Freistadtbuch.Gebuehrbescheid.AUSSER_BEREICH, buch.setzeGebuehr(WELT,
                    anna, mitteX(stadt), mitteZ(stadt), falsch).bescheid(), "" + falsch);
        }
        for (int bisher = 1; bisher < 5; bisher++) {
            assertTrue(ablage.erhoehe(stadt.id(), bisher));
        }
        // Wie nach einem Neustart: Der Stadtausbau liest die Stufen frisch.
        buch.gibAusbau(new Stadtausbau(ablage, buch.plan(), VORGABE));
        Freistadtbuch.Gebuehrentscheid oben = buch.setzeGebuehr(WELT, anna, mitteX(stadt),
                mitteZ(stadt), null);
        assertEquals(15, oben.hoechst());
        assertFalse(oben.mehrMitAusbau(), "Hoechststufe");

        // Gleiche Grenze auf allen hoeheren Stufen: auch dann nicht "mehr".
        Ausbauwerte flach = new Ausbauwerte(List.of(new Ausbauwerte.Stufe(0L, 10, 15),
                new Ausbauwerte.Stufe(100_000L, 12, 15),
                new Ausbauwerte.Stufe(250_000L, 13, 15),
                new Ausbauwerte.Stufe(500_000L, 14, 15),
                new Ausbauwerte.Stufe(1_000_000L, 16, 15),
                new Ausbauwerte.Stufe(2_000_000L, 16, 15)));
        Stadtausbau gleich = new Stadtausbau(ablage, buch.plan(), new Wirtschaftsstand(
                Wirtschaftswerte.VORGABE.mitFreistaedten(
                        Freistadtwerte.VORGABE.mitAusbau(flach))));
        assertFalse(gleich.mehrMitAusbau(stadt, 0), "Stufe 5 von 6, beide 15");
        Ausbauwerte steigend = new Ausbauwerte(List.of(new Ausbauwerte.Stufe(0L, 10, 15),
                new Ausbauwerte.Stufe(100_000L, 12, 15),
                new Ausbauwerte.Stufe(250_000L, 13, 15),
                new Ausbauwerte.Stufe(500_000L, 14, 15),
                new Ausbauwerte.Stufe(1_000_000L, 16, 15),
                new Ausbauwerte.Stufe(2_000_000L, 16, 20)));
        assertTrue(new Stadtausbau(ablage, buch.plan(), new Wirtschaftsstand(
                Wirtschaftswerte.VORGABE.mitFreistaedten(Freistadtwerte.VORGABE.mitAusbau(
                        steigend)))).mehrMitAusbau(stadt, 0), "Stufe 6 erlaubt 20");
    }

    // --------------------------------------------------------------- Gutachten

    @Test
    @DisplayName("Weltwache: Aussenring ist eine eigene Einheit - Kolben und Fluessigkeit halten an")
    void aussenringIstEigeneEinheit() {
        Parzelle stadt = gegruendet();
        int z = blockZ(stadt, 5);
        var innen = buch.zustaendigeEinheit(WELT, blockX(stadt, 3), z).orElseThrow();
        var ring = buch.zustaendigeEinheit(WELT, blockX(stadt, 2), z).orElseThrow();
        assertFalse(innen.equals(ring), "Rand innen und Aussenring sind verschieden");
        assertEquals(stadt.id(), ring.nummer());
        assertEquals(ring, buch.zustaendigeEinheit(WELT, blockX(stadt, 0), z).orElseThrow(),
                "der Ring selbst ist eine Einheit");
        stadtkasse.einzahlen(stadt, 2_000_000L, Buchungsgrund.STADTKASSE_ZURUECK);
        for (int ziel = 2; ziel <= 5; ziel++) {
            buch.baueAus(WELT, anna, mitteX(stadt), mitteZ(stadt), ziel);
        }
        assertEquals(innen, buch.zustaendigeEinheit(WELT, blockX(stadt, 0), z).orElseThrow(),
                "auf Stufe 5 ist das ganze Feld eine Einheit");
    }

    @Test
    @DisplayName("Kauf: altes Angebot des Besitzers im Aussenring abgesagt, Buerger darf weiter")
    void altesAngebotImRing() {
        Stadtausbau ohne = new Stadtausbau(ablage, buch.plan(), new Wirtschaftsstand(
                Wirtschaftswerte.VORGABE.mitFreistaedten(
                        Freistadtwerte.VORGABE.mitAusbau(Ausbauwerte.AUS))));
        Stadtausbau mit = buch.ausbau().orElseThrow();
        buch.gibAusbau(ohne);
        grundbuch.gibAusbau(ohne);
        Parzelle stadt = gegruendet();
        int z = blockZ(stadt, 5);
        int z2 = blockZ(stadt, 7);
        // Zwei Ring-Grundstuecke, angelegt und angeboten, bevor es Stufen gab.
        grundbuch.schneideZu(WELT, anna, new Blockecke(blockX(stadt, 0), z),
                new Blockecke(blockX(stadt, 1), z));
        grundbuch.schneideZu(WELT, anna, new Blockecke(blockX(stadt, 0), z2),
                new Blockecke(blockX(stadt, 1), z2));
        assertEquals(Grundstuecksbuch.Bescheid.ANGEBOTEN,
                grundbuch.biete(WELT, anna, blockX(stadt, 0), z, 100L).bescheid());
        assertEquals(Grundstuecksbuch.Bescheid.ANGEBOTEN,
                grundbuch.biete(WELT, anna, blockX(stadt, 0), z2, 100L).bescheid());
        UUID carl = UUID.randomUUID();
        assertEquals(Grundstuecksbuch.Bescheid.GEKAUFT,
                grundbuch.kaufe(WELT, bert, blockX(stadt, 0), z2).bescheid());
        assertEquals(Grundstuecksbuch.Bescheid.ANGEBOTEN,
                grundbuch.biete(WELT, bert, blockX(stadt, 0), z2, 200L).bescheid());

        buch.gibAusbau(mit);
        grundbuch.gibAusbau(mit);
        long vorher = grundbuch.angebote(WELT).size();
        Grundstuecksbuch.Entscheid besitzer = grundbuch.kaufe(WELT, carl, blockX(stadt, 0),
                z);
        assertEquals(Grundstuecksbuch.Bescheid.AUSSERHALB_AUSBAU, besitzer.bescheid());
        assertEquals(vorher, grundbuch.angebote(WELT).size(), "nichts gekauft");
        assertEquals(Grundstuecksbuch.Bescheid.GEKAUFT,
                grundbuch.kaufe(WELT, carl, blockX(stadt, 0), z2).bescheid(),
                "der Buerger hat bezahlt und darf weiterverkaufen");
    }

    @Test
    @DisplayName("Ungewisser Zug und stumme Ablage: UNGEWISS statt eines rohen Fehlers")
    void ungewissOhneDatenbank() {
        Parzelle stadt = gegruendet();
        stadtkasse.einzahlen(stadt, 200_000L, Buchungsgrund.STADTKASSE_ZURUECK);
        boolean[] stumm = {false};
        Ausbauablage stoerung = new Ausbauablage() {
            @Override
            public int stufe(long stadtId) {
                if (stumm[0]) {
                    throw new IllegalStateException("Probe: Datenbank antwortet nicht");
                }
                return ablage.stufe(stadtId);
            }

            @Override
            public java.util.Map<Long, Integer> alle() {
                return ablage.alle();
            }

            @Override
            public boolean erhoehe(long stadtId, int bisher) {
                return ablage.erhoehe(stadtId, bisher);
            }

            @Override
            public java.util.Map<Long, Integer> gebuehren() {
                return ablage.gebuehren();
            }

            @Override
            public void setzeGebuehr(long stadtId, int prozent) {
                ablage.setzeGebuehr(stadtId, prozent);
            }
        };
        Zug ungewiss = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                stumm[0] = true;
                throw new Zug.Ungewiss(new IllegalStateException("Probe"));
            }
        };
        Freistadtbuch zweites = new Freistadtbuch(Feldgrenze.freistaedte(), lager,
                new SpeicherKasse(0L), stadtkasse, WARPS, VORGABE, new Kosmetikattrappe(),
                ungewiss);
        zweites.gibAusbau(new Stadtausbau(stoerung, zweites.plan(), VORGABE));
        assertEquals(Freistadtbuch.Ausbaubescheid.UNGEWISS, zweites.baueAus(WELT, anna,
                mitteX(stadt), mitteZ(stadt), 2).bescheid());
    }
}
