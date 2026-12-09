package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Gedenkbuch im Speicher [09.12.2026, D2, D11]. */
class GedenkBahnDTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    private static final long PREIS = 50_000L;

    private SpeicherKasse kasse;
    private SpeicherGedenken ablage;
    private AtomicReference<Gedenkwerte> werte;
    private Gedenkbuch buch;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        kasse.eroeffne(BERT);
        ablage = new SpeicherGedenken();
        werte = new AtomicReference<>(new Gedenkwerte(true, PREIS, true, false,
                List.of("t1", "t2")));
        buch = new Gedenkbuch(ablage, werte::get, kasse, new Speicherzug());
    }

    private void gib(UUID wer, long betrag) {
        kasse.gutschreiben(wer, betrag, Buchungsgrund.BETREIBER_GUTSCHRIFT);
    }

    private long gebucht(UUID wer, Buchungsgrund grund) {
        return kasse.verlauf(wer, 100).stream().filter(b -> b.grund() == grund).count();
    }

    private long gestiftet(UUID wer, String text) {
        gib(wer, PREIS);
        Gedenkbuch.Antwort a = buch.stifte(wer, text, PREIS, T0);
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, a.bescheid());
        return a.eintrag().orElseThrow().id();
    }

    @Test
    @DisplayName("31na-10 - Stiften: Angebot, dann Vorkasse und Antrag 'beantragt' in einem Zug")
    void vorkasseUndAntrag() {
        gib(ANNA, 60_000L);
        Gedenkbuch.Antwort angebot = buch.biete(ANNA, "Zum Gedenken|an Anna");
        assertEquals(Gedenkbuch.Bescheid.ANGEBOT, angebot.bescheid());
        assertEquals(PREIS, angebot.preis());
        Gedenkbuch.Antwort a = buch.stifte(ANNA, "Zum Gedenken|an Anna", PREIS, T0);
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, a.bescheid());
        assertEquals(10_000L, kasse.guthaben(ANNA));
        assertEquals(1L, gebucht(ANNA, Buchungsgrund.GEDENKEN));
        Gedenkablage.Eintrag e = a.eintrag().orElseThrow();
        assertEquals(Gedenkablage.BEANTRAGT, e.zustand());
        assertEquals("Zum Gedenken|an Anna", e.text());
        assertEquals(PREIS, e.preis());
        assertEquals(List.of(e), buch.antraege());
    }

    @Test
    @DisplayName("31na-11 - Freigabe zweimal -> einmal: ein Platz, der zweite Ruf sagt SCHON_ENTSCHIEDEN")
    void freigabeZweimal() {
        long nr = gestiftet(ANNA, "Eins");
        Gedenkbuch.Antwort erst = buch.freigeben(nr, TEAM, T0);
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, erst.bescheid());
        assertEquals("t1", erst.eintrag().orElseThrow().platz());
        assertEquals(Gedenkbuch.Bescheid.SCHON_ENTSCHIEDEN,
                buch.freigeben(nr, TEAM, T0).bescheid());
        assertEquals(java.util.Set.of("t1"), ablage.belegtePlaetze(Gedenkwerte.TAFEL));
        // Der naechste Antrag bekommt den naechsten freien Platz in der Reihenfolge.
        long zwei = gestiftet(BERT, "Zwei");
        assertEquals("t2", buch.freigeben(zwei, TEAM, T0).eintrag().orElseThrow().platz());
        assertEquals(Gedenkbuch.Bescheid.UNBEKANNT, buch.freigeben(999L, TEAM, T0).bescheid());
    }

    @Test
    @DisplayName("31na-12 - Alle Plaetze belegt oder vergeben -> Absage VOR der Buchung, nichts abgebucht")
    void vollKeineBuchung() {
        long eins = gestiftet(ANNA, "Eins");
        buch.freigeben(eins, TEAM, T0);
        gestiftet(BERT, "Zwei");
        // t1 steht, t2 ist durch Berts offenen Antrag vergeben.
        gib(ANNA, PREIS);
        long vorher = kasse.guthaben(ANNA);
        Gedenkbuch.Antwort absage = buch.stifte(ANNA, "Drei", PREIS, T0);
        assertEquals(vorher, kasse.guthaben(ANNA), "nichts abgebucht");
        assertEquals(1L, gebucht(ANNA, Buchungsgrund.GEDENKEN), "keine zweite Buchung");
        assertEquals(Gedenkbuch.Bescheid.KEINE_PLAETZE, absage.bescheid());
        assertEquals(1, buch.antraege().size());
        assertEquals(Gedenkbuch.Bescheid.KEINE_PLAETZE, buch.biete(ANNA, "Drei").bescheid());
        // Ohne Bauseite gibt es gar keine Plaetze.
        werte.set(Gedenkwerte.VORGABE);
        assertEquals(Gedenkbuch.Bescheid.KEINE_PLAETZE,
                buch.stifte(BERT, "Vier", PREIS, T0).bescheid());
    }

    @Test
    @DisplayName("31na-13 - Ablehnung erstattet nach Einstellung, genau einmal")
    void ablehnungErstattet() {
        long nr = gestiftet(ANNA, "Eins");
        assertEquals(0L, kasse.guthaben(ANNA));
        Gedenkbuch.Antwort a = buch.ablehnen(nr, TEAM, T0);
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, a.bescheid());
        assertEquals(PREIS, a.preis());
        assertEquals(PREIS, kasse.guthaben(ANNA));
        assertEquals(Gedenkbuch.Bescheid.SCHON_ENTSCHIEDEN, buch.ablehnen(nr, TEAM, T0).bescheid());
        assertEquals(1L, gebucht(ANNA, Buchungsgrund.GEDENKEN_ERSTATTET));
        assertEquals(Gedenkablage.ABGELEHNT, ablage.lies(nr).orElseThrow().zustand());
        // Ohne Erstattung: abgelehnt, aber kein Geld.
        werte.set(new Gedenkwerte(true, PREIS, false, false, List.of("t1", "t2")));
        long zwei = gestiftet(BERT, "Zwei");
        assertEquals(0L, buch.ablehnen(zwei, TEAM, T0).preis());
        assertEquals(0L, kasse.guthaben(BERT));
        assertEquals(0L, gebucht(BERT, Buchungsgrund.GEDENKEN_ERSTATTET));
    }

    @Test
    @DisplayName("31na-14 - Entfernen: Platz frei; erstattet nur mit erstatten-bei-entfernung")
    void entfernenNachEinstellung() {
        long nr = gestiftet(ANNA, "Eins");
        assertEquals(Gedenkbuch.Bescheid.SCHON_ENTSCHIEDEN, buch.entfernen(nr, TEAM, T0).bescheid());
        buch.freigeben(nr, TEAM, T0);
        Gedenkbuch.Antwort a = buch.entfernen(nr, TEAM, T0);
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, a.bescheid());
        assertEquals(0L, a.preis());
        assertEquals(0L, kasse.guthaben(ANNA));
        assertEquals(java.util.Set.of(), ablage.belegtePlaetze(Gedenkwerte.TAFEL));
        werte.set(new Gedenkwerte(true, PREIS, true, true, List.of("t1", "t2")));
        long zwei = gestiftet(BERT, "Zwei");
        buch.freigeben(zwei, TEAM, T0);
        assertEquals(PREIS, buch.entfernen(zwei, TEAM, T0).preis());
        assertEquals(PREIS, kasse.guthaben(BERT));
        assertEquals(1L, gebucht(BERT, Buchungsgrund.GEDENKEN_ERSTATTET));
    }

    @Test
    @DisplayName("31na-15 - Textregel: 4 Zeilen je 24 Zeichen, spitze Klammer bleibt woertlich")
    void textregel() {
        assertEquals(Optional.of("Zum <b>Gedenken</b>|x"),
                Gedenkbuch.pruefeText("  Zum <b>Gedenken</b> | x "));
        assertEquals(Optional.of("a|b|c|d"), Gedenkbuch.pruefeText("a|b|c|d"));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("a|b|c|d|e"));
        assertEquals(Optional.of("x".repeat(24)), Gedenkbuch.pruefeText("x".repeat(24)));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("x".repeat(25)));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("Gold \u00a7c rot"));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("Zeile\neins"));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText(" | "));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText(null));
        gib(ANNA, PREIS);
        assertEquals(Gedenkbuch.Bescheid.UNGUELTIG,
                buch.stifte(ANNA, "x".repeat(25), PREIS, T0).bescheid());
        assertEquals(PREIS, kasse.guthaben(ANNA));
        Gedenkbuch.Antwort a = buch.stifte(ANNA, "an <red>Anna", PREIS, T0);
        assertEquals("an <red>Anna", a.eintrag().orElseThrow().text());
    }

    @Test
    @DisplayName("31na-16 - Ungewiss: UNGEWISS mit dem FRISCH gelesenen Antrag, nie ein stilles Nichts")
    void ungewissLiestFrisch() {
        gib(ANNA, PREIS);
        Zug kamAn = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
        };
        Gedenkbuch.Antwort a = new Gedenkbuch(ablage, werte::get, kasse, kamAn)
                .stifte(ANNA, "Eins", PREIS, T0);
        assertEquals(Gedenkbuch.Bescheid.UNGEWISS, a.bescheid());
        assertEquals(PREIS, a.preis());
        assertEquals("Eins", a.eintrag().orElseThrow().text());
        Zug kamNichtAn = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
        };
        gib(BERT, PREIS);
        Gedenkbuch.Antwort b = new Gedenkbuch(ablage, werte::get, kasse, kamNichtAn)
                .stifte(BERT, "Zwei", PREIS, T0);
        assertEquals(Gedenkbuch.Bescheid.UNGEWISS, b.bescheid());
        assertTrue(b.eintrag().isEmpty());
        assertEquals(Gedenkbuch.Bescheid.UNGEWISS, new Gedenkbuch(ablage, werte::get, kasse,
                kamNichtAn).freigeben(1L, TEAM, T0).bescheid());
    }

    @Test
    @DisplayName("31na-17 - Steuerschuld sperrt nur das Stiften; Freigeben und Erstatten gehen")
    void steuerschuldNurStiften() {
        long nr = gestiftet(ANNA, "Eins");
        long zwei = gestiftet(ANNA, "Zwei");
        buch.gibSteuersperre(new NurBundkaufGesperrt(ANNA));
        gib(ANNA, PREIS);
        assertEquals(Gedenkbuch.Bescheid.STEUERSCHULD, buch.biete(ANNA, "Drei").bescheid());
        assertEquals(Gedenkbuch.Bescheid.STEUERSCHULD,
                buch.stifte(ANNA, "Drei", PREIS, T0).bescheid());
        assertEquals(PREIS, kasse.guthaben(ANNA));
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, buch.freigeben(nr, TEAM, T0).bescheid());
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, buch.ablehnen(zwei, TEAM, T0).bescheid());
        assertEquals(2 * PREIS, kasse.guthaben(ANNA));
        // Bert ist nicht gesperrt.
        gib(BERT, PREIS);
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, buch.stifte(BERT, "Vier", PREIS, T0).bescheid());
    }

    @Test
    @DisplayName("31na-18 - Anderer Preis -> NEUES_ANGEBOT, zu wenig Geld, aus: nichts gebucht")
    void angebotUndGeld() {
        gib(ANNA, PREIS - 1L);
        assertEquals(Gedenkbuch.Bescheid.ZU_WENIG_GELD,
                buch.stifte(ANNA, "Eins", PREIS, T0).bescheid());
        gib(ANNA, 1L);
        Gedenkbuch.Antwort neu = buch.stifte(ANNA, "Eins", 40_000L, T0);
        assertEquals(Gedenkbuch.Bescheid.NEUES_ANGEBOT, neu.bescheid());
        assertEquals(PREIS, neu.preis());
        werte.set(new Gedenkwerte(false, PREIS, true, false, List.of("t1")));
        assertEquals(Gedenkbuch.Bescheid.AUS, buch.stifte(ANNA, "Eins", PREIS, T0).bescheid());
        assertEquals(PREIS, kasse.guthaben(ANNA));
        assertEquals(0L, gebucht(ANNA, Buchungsgrund.GEDENKEN));
        assertTrue(buch.antraege().isEmpty());
    }
}
