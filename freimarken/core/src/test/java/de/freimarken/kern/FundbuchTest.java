package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Die Fundstuecke - Stelle, Verzeichnis, Ablage und was aus einem Fund wird.
 *
 * <p>Die teuerste Zusage: <b>Ein Fund zahlt genau einmal</b>, und "alle gefunden" auch. Die
 * Probenumgebung setzt ihre Betraege selbst und haengt nicht an der Vorgabe - sonst braeche
 * jede Preisaenderung in der Datei diese Proben.
 */
@DisplayName("Die Fundstuecke")
class FundbuchTest {

    private static final Instant MITTAGS = Instant.parse("2026-12-05T12:00:00Z");
    private static final UUID ANNA = new UUID(0L, 1L);
    private static final Clock UHR = Clock.fixed(MITTAGS, ZoneOffset.UTC);

    /** Die Betraege dieser Proben - eigene, nicht die Vorgabe. */
    private static final Fundwerte WERTE = new Fundwerte(Map.of(
            Fundstelle.Stufe.LEICHT, new Fundwerte.Belohnung(11L),
            Fundstelle.Stufe.MITTEL, new Fundwerte.Belohnung(0L),
            Fundstelle.Stufe.SCHWER, new Fundwerte.Belohnung(33L,
                    Optional.of("titel-wanderer"))),
            new Fundwerte.Belohnung(100L, Optional.of("titel-baumeister")));

    private static Fundstelle klick(String name, Fundstelle.Stufe stufe, int x) {
        return new Fundstelle(name, Fundstelle.Art.KLICK, stufe, Fundstelle.Bereich.STADT,
                new Quader(x, -60, -5, x, -60, -5), "Titel " + name);
    }

    private static Fundstelle ort(String name, Fundstelle.Stufe stufe, int x) {
        return new Fundstelle(name, Fundstelle.Art.ORT, stufe, Fundstelle.Bereich.UMLAND,
                new Quader(x, -60, 0, x + 2, -58, 2), "Titel " + name);
    }

    @Nested
    @DisplayName("die Ablage haelt den Vertrag")
    class AblageHaeltDenVertrag extends FundVertrag {

        @Override
        protected Fundablage ablage() {
            return new SpeicherFunde();
        }
    }

    private SpeicherFunde ablage;
    private SpeicherKasse kasse;
    private SpeicherKosmetik kosmetik;

    @BeforeEach
    void anlegen() {
        ablage = new SpeicherFunde();
        kasse = new SpeicherKasse(0L);
        kosmetik = new SpeicherKosmetik();
    }

    private Fundbuch buch(Zug zug, Fundstelle... stellen) {
        return new Fundbuch(ablage, Fundverzeichnis.ausStellen(List.of(stellen)), WERTE,
                kasse, kosmetik, () -> Kosmetikwerte.VORGABE, zug, UHR);
    }

    private Fundbuch buch(Fundstelle... stellen) {
        return buch(new Speicherzug(), stellen);
    }

    private long guthaben() {
        return kasse.guthaben(ANNA);
    }

    @Test
    @DisplayName("1 - ein neuer Fund zahlt die Mark seiner Stufe, ein zweiter nichts")
    void einmalJeStelle() {
        Fundbuch buch = buch(klick("brunnenei", Fundstelle.Stufe.LEICHT, 1),
                klick("glocke", Fundstelle.Stufe.MITTEL, 2));

        Fundbuch.Fund fund = buch.finde(ANNA, "brunnenei");

        assertEquals(Fundbuch.Bescheid.NEU, fund.bescheid());
        assertEquals(11L, fund.mark());
        assertEquals(1, fund.gefunden());
        assertEquals(2, fund.alle());
        assertEquals(11L, guthaben());
        assertEquals(11L, kasse.summeSeit(ANNA, Instant.EPOCH, Buchungsgrund.FUNDSTUECK),
                "gebucht unter dem eigenen Grund");

        Fundbuch.Fund nochmal = buch.finde(ANNA, "brunnenei");

        assertEquals(Fundbuch.Bescheid.SCHON_GEFUNDEN, nochmal.bescheid());
        assertEquals(0L, nochmal.mark());
        assertEquals(11L, guthaben(), "der zweite Klick zahlt NICHTS");
    }

    @Test
    @DisplayName("2 - eine Stufe ohne Mark bucht nichts, zaehlt aber")
    void stufeOhneMark() {
        Fundbuch buch = buch(klick("glocke", Fundstelle.Stufe.MITTEL, 2),
                klick("ei", Fundstelle.Stufe.LEICHT, 3));

        Fundbuch.Fund fund = buch.finde(ANNA, "glocke");

        assertEquals(Fundbuch.Bescheid.NEU, fund.bescheid());
        assertEquals(0L, fund.mark());
        assertEquals(0L, kasse.summeSeit(ANNA, Instant.EPOCH, Buchungsgrund.FUNDSTUECK),
                "eine Buchung ueber 0 Mark gibt es nicht");
        assertEquals(Set.of("glocke"), ablage.gefunden(ANNA));
    }

    @Test
    @DisplayName("3 - ein schwerer Fund schaltet die Kosmetik frei, ohne sie anzulegen")
    void schwerSchaltetFrei() {
        Fundbuch buch = buch(ort("turm", Fundstelle.Stufe.SCHWER, 10),
                klick("ei", Fundstelle.Stufe.LEICHT, 3));

        Fundbuch.Fund fund = buch.finde(ANNA, "turm");

        assertEquals(33L, fund.mark());
        assertEquals(Optional.of("titel-wanderer"), fund.kosmetik());
        List<Kosmetikstueck> besitz = kosmetik.besitz(ANNA);
        assertEquals(1, besitz.size());
        assertEquals("titel-wanderer", besitz.getFirst().posten());
        assertEquals(Kosmetikart.TITEL, besitz.getFirst().art());
        assertEquals(0L, besitz.getFirst().preis(), "freigeschaltet heisst: ohne Goldmark");
        assertEquals(Map.of(), kosmetik.auswahl(ANNA), "angelegt wird nichts");
    }

    @Test
    @DisplayName("4 - wer die Kosmetik schon besitzt, bekommt Mark und keine Freischaltung")
    void kosmetikSchonImBesitz() {
        kosmetik.erwirb(new Kosmetikstueck(ANNA, Kosmetikart.TITEL, "titel-wanderer", ANNA,
                2L, MITTAGS));
        Fundbuch buch = buch(ort("turm", Fundstelle.Stufe.SCHWER, 10),
                klick("ei", Fundstelle.Stufe.LEICHT, 3));

        Fundbuch.Fund fund = buch.finde(ANNA, "turm");

        assertEquals(Fundbuch.Bescheid.NEU, fund.bescheid());
        assertEquals(33L, fund.mark());
        assertEquals(Optional.empty(), fund.kosmetik(), "nichts NEU freigeschaltet");
        assertEquals(List.of(), fund.nichtVergeben(), "und das ist kein Fehler");
    }

    @Test
    @DisplayName("5 - alle gefunden zahlt einmal, auch wenn spaeter eine Stelle dazukommt")
    void alleEinmal() {
        Fundstelle ei = klick("ei", Fundstelle.Stufe.LEICHT, 3);
        Fundstelle turm = ort("turm", Fundstelle.Stufe.SCHWER, 10);
        Fundbuch zwei = buch(ei, turm);

        assertFalse(zwei.finde(ANNA, "ei").alleBelohnt());
        Fundbuch.Fund letzter = zwei.finde(ANNA, "turm");

        assertTrue(letzter.alleBelohnt());
        assertEquals(100L, letzter.markAlle());
        assertEquals(Optional.of("titel-baumeister"), letzter.kosmetikAlle());
        assertEquals(11L + 33L + 100L, guthaben());

        // DER RIEGEL: Der Betreiber fuegt eine Stelle hinzu, Anna findet auch sie und ist
        // wieder bei "alle". Eine Rechnung ueber den Sprung auf alle zahlte erneut.
        Fundbuch drei = buch(ei, turm, klick("neu", Fundstelle.Stufe.LEICHT, 5));
        Fundbuch.Fund danach = drei.finde(ANNA, "neu");

        assertEquals(Fundbuch.Bescheid.NEU, danach.bescheid());
        assertEquals(3, danach.gefunden());
        assertFalse(danach.alleBelohnt(), "alle gefunden zahlt nur einmal");
        assertEquals(11L + 33L + 100L + 11L, guthaben());
    }

    @Test
    @DisplayName("6 - im Zug zuerst der Eintrag, dann Geld und Kosmetik; alle als eigene Zeile")
    void reihenfolgeImZug() {
        Zugattrappe zug = new Zugattrappe(new Speicherzug());
        Fundablage beobachtet = zug.um(Fundablage.class, "funde", ablage);
        Kasse kasseBeobachtet = zug.um(Kasse.class, "kasse", kasse);
        Kosmetikablage kosmetikBeobachtet = zug.um(Kosmetikablage.class, "kosmetik",
                kosmetik);
        Fundbuch buch = new Fundbuch(beobachtet, Fundverzeichnis.ausStellen(
                List.of(ort("turm", Fundstelle.Stufe.SCHWER, 10))), WERTE, kasseBeobachtet,
                kosmetikBeobachtet, () -> Kosmetikwerte.VORGABE, zug, UHR);
        zug.neu();

        buch.finde(ANNA, "turm");

        assertEquals(List.of(Zugattrappe.BEGINN, "funde.merke", "kasse.gutschreiben",
                "kosmetik.erwirb", "funde.merke", "kasse.gutschreiben", "kosmetik.erwirb",
                Zugattrappe.ENDE), zug.mitschrift());
    }

    @Test
    @DisplayName("7 - ein zweiter Klick auf eine gefundene Stelle beginnt keinen Zug")
    void schonGefundenOhneZug() {
        Zugattrappe zug = new Zugattrappe(new Speicherzug());
        Fundbuch buch = buch(zug, klick("ei", Fundstelle.Stufe.LEICHT, 3),
                klick("glocke", Fundstelle.Stufe.MITTEL, 4));
        buch.finde(ANNA, "ei");
        zug.neu();

        assertEquals(Fundbuch.Bescheid.SCHON_GEFUNDEN, buch.finde(ANNA, "ei").bescheid());

        assertEquals(List.of(), zug.mitschrift(), "der haeufigste Fall ist der billigste");
    }

    @Test
    @DisplayName("8 - wirft die Kasse, ist es GESTOERT - und der naechste Versuch zahlt einmal")
    void gestoertDannEinmal() {
        Zugattrappe zug = new Zugattrappe(new Speicherzug());
        Fundablage beobachtet = zug.um(Fundablage.class, "funde", ablage);
        Kasse kasseBeobachtet = zug.um(Kasse.class, "kasse", kasse);
        Fundbuch buch = new Fundbuch(beobachtet, Fundverzeichnis.ausStellen(List.of(
                klick("ei", Fundstelle.Stufe.LEICHT, 3),
                klick("glocke", Fundstelle.Stufe.MITTEL, 4))), WERTE, kasseBeobachtet,
                kosmetik, () -> Kosmetikwerte.VORGABE, zug, UHR);
        zug.neu();
        IllegalStateException kaputt = new IllegalStateException("Kasse weg");
        // Nach dem ERSTEN Schreibschritt (merke) wirft der Zug. Die Speicherfassung nimmt
        // nichts zurueck - der Eintrag steht, und das ist die sichere Richtung.
        zug.wirftNach(1, kaputt);

        Fundbuch.Fund fund = buch.finde(ANNA, "ei");

        assertEquals(Fundbuch.Bescheid.GESTOERT, fund.bescheid());
        assertSame(kaputt, fund.stoerung().orElseThrow());
        assertEquals(0L, guthaben());

        assertEquals(Fundbuch.Bescheid.SCHON_GEFUNDEN, buch.finde(ANNA, "ei").bescheid(),
                "steht der Eintrag, zahlt der naechste Versuch NICHT - kein Weg zahlt doppelt");
    }

    @Test
    @DisplayName("9 - ungewisses Festschreiben ist GESTOERT; der naechste Versuch zahlt nicht")
    void ungewiss() {
        Zugattrappe zug = new Zugattrappe(new Speicherzug());
        Fundbuch buch = buch(zug, klick("ei", Fundstelle.Stufe.LEICHT, 3),
                klick("glocke", Fundstelle.Stufe.MITTEL, 4));
        zug.wirdUngewiss();

        assertEquals(Fundbuch.Bescheid.GESTOERT, buch.finde(ANNA, "ei").bescheid());
        assertEquals(11L, guthaben(), "festgeschrieben war es doch");
        assertEquals(Fundbuch.Bescheid.SCHON_GEFUNDEN, buch.finde(ANNA, "ei").bescheid());
        assertEquals(11L, guthaben());
    }

    @Test
    @DisplayName("10 - eine unbekannte oder fremde Kosmetik wird nicht vergeben und genannt")
    void kosmetikNichtVergeben() {
        Fundwerte werte = WERTE.mit(Fundstelle.Stufe.LEICHT,
                new Fundwerte.Belohnung(5L, Optional.of("gibt-es-nicht")))
                .mitAlle(new Fundwerte.Belohnung(0L, Optional.of("stadtbanner-kreuz")));
        Fundbuch buch = new Fundbuch(ablage, Fundverzeichnis.ausStellen(List.of(
                klick("ei", Fundstelle.Stufe.LEICHT, 3))), werte, kasse, kosmetik,
                () -> Kosmetikwerte.VORGABE, new Speicherzug(), UHR);

        Fundbuch.Fund fund = buch.finde(ANNA, "ei");

        assertEquals(Fundbuch.Bescheid.NEU, fund.bescheid());
        assertTrue(fund.alleBelohnt());
        assertEquals(List.of("gibt-es-nicht", "stadtbanner-kreuz"), fund.nichtVergeben(),
                "Schmuck einer Freistadt gehoert nie auf die Kennung eines Spielers");
        assertEquals(List.of(), kosmetik.besitz(ANNA));
        assertEquals(5L, guthaben(), "die Mark kommen trotzdem");
    }

    @Test
    @DisplayName("11 - der eigene Stand zaehlt je Stufe und je Bereich, nur heutige Stellen")
    void stand() {
        Fundbuch buch = buch(klick("ei", Fundstelle.Stufe.LEICHT, 3),
                klick("glocke", Fundstelle.Stufe.MITTEL, 4),
                ort("turm", Fundstelle.Stufe.SCHWER, 10));
        buch.finde(ANNA, "ei");
        buch.finde(ANNA, "turm");
        ablage.merke(ANNA, "weggenommen", MITTAGS);

        Fundbuch.Stand stand = buch.stand(ANNA);

        assertEquals(new Fundbuch.Zahl(2, 3), stand.gesamt());
        assertEquals(new Fundbuch.Zahl(1, 1), stand.jeStufe().get(Fundstelle.Stufe.LEICHT));
        assertEquals(new Fundbuch.Zahl(0, 1), stand.jeStufe().get(Fundstelle.Stufe.MITTEL));
        assertEquals(new Fundbuch.Zahl(1, 1), stand.jeStufe().get(Fundstelle.Stufe.SCHWER));
        assertEquals(new Fundbuch.Zahl(1, 2),
                stand.jeBereich().get(Fundstelle.Bereich.STADT));
        assertEquals(new Fundbuch.Zahl(1, 1),
                stand.jeBereich().get(Fundstelle.Bereich.UMLAND));
    }

    @Test
    @DisplayName("12 - zuruecksetzen: danach zahlt jeder Fund erneut, auch alle gefunden")
    void zuruecksetzen() {
        Fundbuch buch = buch(klick("ei", Fundstelle.Stufe.LEICHT, 3));
        assertTrue(buch.finde(ANNA, "ei").alleBelohnt());

        assertEquals(2, buch.setzeZurueck(ANNA), "die Stelle und die Marke");

        Fundbuch.Fund wieder = buch.finde(ANNA, "ei");
        assertEquals(Fundbuch.Bescheid.NEU, wieder.bescheid());
        assertTrue(wieder.alleBelohnt());
        assertEquals(Optional.empty(), wieder.kosmetikAlle(),
                "die Kosmetik bleibt Besitz und wird nicht zweimal freigeschaltet");
        assertEquals(2L * (11L + 100L), guthaben());
    }

    @Test
    @DisplayName("13 - eine Stelle, die es nicht gibt, ist ein Fehler des Aufrufers")
    void unbekannteStelle() {
        Fundbuch buch = buch(klick("ei", Fundstelle.Stufe.LEICHT, 3));

        assertThrows(IllegalArgumentException.class, () -> buch.finde(ANNA, "gibtsnicht"));
        assertThrows(IllegalArgumentException.class, () -> buch.finde(null, "ei"));
    }

    @Nested
    @DisplayName("die Stelle")
    class Stelle {

        @Test
        @DisplayName("ein Klick ist genau EIN Block, ein Ort hoechstens 32x32x32")
        void groesse() {
            assertThrows(IllegalArgumentException.class, () -> new Fundstelle("ei",
                    Fundstelle.Art.KLICK, Fundstelle.Stufe.LEICHT, Fundstelle.Bereich.STADT,
                    new Quader(0, -60, 0, 1, -60, 0), "Ei"));
            assertThrows(IllegalArgumentException.class, () -> new Fundstelle("riese",
                    Fundstelle.Art.ORT, Fundstelle.Stufe.LEICHT, Fundstelle.Bereich.STADT,
                    new Quader(0, -60, 0, 32, -29, 31), "Riese"));
            new Fundstelle("gross", Fundstelle.Art.ORT, Fundstelle.Stufe.LEICHT,
                    Fundstelle.Bereich.STADT, new Quader(0, -60, 0, 31, -29, 31), "Gross");
        }

        @Test
        @DisplayName("der Titel hat hoechstens 30 Zeichen, Umlaute zaehlen als eines")
        void titel() {
            Fundstelle mitUmlaut = new Fundstelle("ei", Fundstelle.Art.KLICK,
                    Fundstelle.Stufe.LEICHT, Fundstelle.Bereich.STADT,
                    new Quader(0, -60, 0, 0, -60, 0), "  \u00dcber den D\u00e4chern \u00c4\u00d6\u00dc\u00e4\u00f6\u00fc\u00df  ");
            assertEquals("\u00dcber den D\u00e4chern \u00c4\u00d6\u00dc\u00e4\u00f6\u00fc\u00df", mitUmlaut.titel());
            assertThrows(IllegalArgumentException.class, () -> new Fundstelle("ei",
                    Fundstelle.Art.KLICK, Fundstelle.Stufe.LEICHT, Fundstelle.Bereich.STADT,
                    new Quader(0, -60, 0, 0, -60, 0), "x".repeat(31)));
            assertThrows(IllegalArgumentException.class, () -> new Fundstelle("ei",
                    Fundstelle.Art.KLICK, Fundstelle.Stufe.LEICHT, Fundstelle.Bereich.STADT,
                    new Quader(0, -60, 0, 0, -60, 0), " "));
        }

        @Test
        @DisplayName("der Name folgt dem Muster - und die Marke fuer alle kann keiner sein")
        void name() {
            assertThrows(IllegalArgumentException.class, () -> klick("Ei Nr 1",
                    Fundstelle.Stufe.LEICHT, 0));
            assertThrows(IllegalArgumentException.class, () -> klick(Fundablage.ALLE_GEFUNDEN,
                    Fundstelle.Stufe.LEICHT, 0));
            assertEquals("brunnenei", klick(" BrunnenEi ", Fundstelle.Stufe.LEICHT, 0)
                    .schluessel());
        }

        @Test
        @DisplayName("Art, Stufe und Bereich kennen genau ihre Woerter")
        void woerter() {
            assertEquals(Optional.of(Fundstelle.Art.ORT), Fundstelle.Art.ausSchluessel(" Ort "));
            assertEquals(Optional.empty(), Fundstelle.Art.ausSchluessel("block"));
            assertEquals(Optional.of(Fundstelle.Stufe.SCHWER),
                    Fundstelle.Stufe.ausSchluessel("schwer"));
            assertEquals(Optional.empty(), Fundstelle.Stufe.ausSchluessel(null));
            assertEquals(Optional.of(Fundstelle.Bereich.UMLAND),
                    Fundstelle.Bereich.ausSchluessel("umland"));
        }
    }

    @Nested
    @DisplayName("das Verzeichnis")
    class Verzeichnis {

        @Test
        @DisplayName("ein Klick findet seinen Block, auch bei negativen Koordinaten")
        void klickAm() {
            Fundstelle ei = new Fundstelle("ei", Fundstelle.Art.KLICK, Fundstelle.Stufe.LEICHT,
                    Fundstelle.Bereich.STADT, new Quader(-1, -61, 0, -1, -61, 0), "Ei");
            Fundverzeichnis verzeichnis = Fundverzeichnis.ausStellen(List.of(ei,
                    ort("turm", Fundstelle.Stufe.SCHWER, 10)));

            assertSame(ei, verzeichnis.klickAm(-1, -61, 0));
            assertNull(verzeichnis.klickAm(-1, -60, 0));
            assertNull(verzeichnis.klickAm(10, -60, 0), "ein Ort ist kein Klick");
            assertTrue(verzeichnis.hatKlicks());
            assertTrue(verzeichnis.hatOrte());
        }

        @Test
        @DisplayName("ein Ort zaehlt beim Betreten, nicht beim Herumgehen darin")
        void betreten() {
            Fundstelle turm = ort("turm", Fundstelle.Stufe.SCHWER, 10);
            Fundverzeichnis verzeichnis = Fundverzeichnis.ausStellen(List.of(turm));

            assertSame(turm, verzeichnis.betreten(9, -60, 0, 10, -60, 0));
            assertNull(verzeichnis.betreten(10, -60, 0, 11, -60, 0), "schon drin");
            assertNull(verzeichnis.betreten(8, -60, 0, 9, -60, 0), "noch draussen");
            assertFalse(Fundverzeichnis.ohneStellen().hatOrte());
        }

        @Test
        @DisplayName("hoechstens hundert Stellen; die Marke fuer alle zaehlt nie mit")
        void grenzenUndZaehlung() {
            Fundverzeichnis verzeichnis = Fundverzeichnis.ausStellen(List.of(
                    klick("ei", Fundstelle.Stufe.LEICHT, 3)));

            assertEquals(1, verzeichnis.davonVorhanden(Set.of("ei", Fundablage.ALLE_GEFUNDEN,
                    "weg")));
            assertThrows(IllegalArgumentException.class, () -> Fundverzeichnis.ausStellen(
                    java.util.Collections.nCopies(Fundverzeichnis.HOECHSTENS + 1,
                            klick("ei", Fundstelle.Stufe.LEICHT, 3))));
        }
    }

    @Test
    @DisplayName("Die Vorgabe der Werte: jede Stufe hat eine Belohnung, die Kosmetik gibt es")
    void vorgabe() {
        for (Fundstelle.Stufe stufe : Fundstelle.Stufe.values()) {
            Fundwerte.Belohnung belohnung = Fundwerte.VORGABE.fuer(stufe);
            belohnung.kosmetik().ifPresent(posten -> assertTrue(
                    Kosmetikwerte.VORGABE.posten(posten).isPresent(), posten));
        }
        Fundwerte.VORGABE.alle().kosmetik().ifPresent(posten -> assertTrue(
                Kosmetikwerte.VORGABE.posten(posten).isPresent(), posten));
        assertThrows(IllegalArgumentException.class, () -> new Fundwerte.Belohnung(-1L));
        assertThrows(IllegalArgumentException.class,
                () -> new Fundwerte.Belohnung(Fundwerte.HOECHSTER_BETRAG + 1L));
        assertThrows(IllegalArgumentException.class, () -> new Fundwerte(
                Map.of(Fundstelle.Stufe.LEICHT, new Fundwerte.Belohnung(1L)),
                new Fundwerte.Belohnung(1L)));
    }
}
