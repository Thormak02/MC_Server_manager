package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BundesprojektbuchTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    private static final Instant T0 = Instant.parse("2026-12-07T10:00:00Z");

    // Eigene Zahlen statt der Vorgabe: Die Probe haengt nicht an den Werkswerten.
    private final Bundesprojektwerte werte = new Bundesprojektwerte(true, 100L, 10_000L,
            1_000L, 1_000_000L, 2, List.of(25, 50, 75), 0L,
            List.of(new Bundesprojektwerte.Titelstufe(50_000L, "titel-goenner")), 240, 5);
    private final SpeicherBundesprojekte ablage = new SpeicherBundesprojekte();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final SpeicherKosmetik kosmetik = new SpeicherKosmetik();
    private final Bundesprojektbuch buch = new Bundesprojektbuch(ablage, () -> werte, kasse,
            kosmetik, () -> Kosmetikwerte.VORGABE, new Speicherzug());

    BundesprojektbuchTest() {
        kasse.gutschreiben(ANNA, 1_000_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        kasse.gutschreiben(BERT, 1_000_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
    }

    private Bundesprojektbuch.Spende spende(UUID wer, long betrag) {
        return buch.spende(wer, betrag, "turm", T0);
    }

    @Test
    @DisplayName("Ueber das Ziel hinaus weiter spendbar, erreicht genau EINMAL gemeldet")
    void nachObenOffen() {
        assertEquals(Bundesprojektbuch.Neubescheid.ANGELEGT, buch.neu("turm", 1_000L,
                "Leuchtturm", T0));
        Bundesprojektbuch.Spende erste = spende(ANNA, 600L);
        assertFalse(erste.erreicht());
        Bundesprojektbuch.Spende zweite = spende(BERT, 600L);
        assertTrue(zweite.erreicht(), "die Spende, die das Ziel erreicht, meldet es");
        assertEquals(Bundesprojekt.Zustand.ERREICHT, zweite.projekt().orElseThrow().zustand());
        // Kein Deckel: die volle Spende zaehlt, und das Projekt nimmt weiter.
        assertEquals(1_200L, zweite.projekt().orElseThrow().stand());
        Bundesprojektbuch.Spende dritte = spende(ANNA, 500L);
        assertEquals(Bundesprojektbuch.Spendenbescheid.GESPENDET, dritte.bescheid());
        assertFalse(dritte.erreicht(), "erreicht wird nicht ein zweites Mal gemeldet");
        Bundesprojektbuch.Spende vierte = spende(BERT, 100L);
        assertFalse(vierte.erreicht(), "auch nicht beim vierten Mal");
        assertEquals(0, vierte.meilenstein());
        assertEquals(1_800L, vierte.projekt().orElseThrow().stand());
        assertEquals(180L, vierte.projekt().orElseThrow().prozent());
        assertEquals(1_100L, dritte.summeProjekt());
        assertEquals(1_000_000L - 1_100L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Meilenstein 24 -> 51 meldet 50, nicht 25; unter dem Mindestbetrag nichts")
    void meilensteinUndMindest() {
        buch.neu("turm", 1_000L, "Leuchtturm", T0);
        assertEquals(Bundesprojektbuch.Spendenbescheid.UNTER_MINDEST, spende(ANNA, 99L)
                .bescheid());
        assertEquals(1_000_000L, kasse.guthaben(ANNA));
        assertEquals(0, spende(ANNA, 240L).meilenstein());
        assertEquals(50, spende(ANNA, 270L).meilenstein());
        assertEquals(0, spende(ANNA, 100L).meilenstein(), "61 % ueberschreitet keinen");
    }

    @Test
    @DisplayName("Schliessen erstattet JEDEM seine ganze Summe - einmal, auch bei zwei Aufrufen")
    void schliessenErstattet() {
        buch.neu("turm", 1_000L, "Leuchtturm", T0);
        spende(ANNA, 300L);
        spende(ANNA, 900L);
        spende(BERT, 100L);
        Bundesprojektbuch.Abschluss zu = buch.schliesse("turm", T0);
        assertEquals(Bundesprojektbuch.Abschlussbescheid.ERLEDIGT, zu.bescheid());
        assertEquals(2, zu.erstattet().size());
        assertEquals(1_000_000L, kasse.guthaben(ANNA), "auch der Ueberschuss kommt zurueck");
        assertEquals(1_000_000L, kasse.guthaben(BERT));
        assertEquals(Bundesprojektbuch.Abschlussbescheid.FALSCHER_ZUSTAND,
                buch.schliesse("turm", T0).bescheid());
        assertEquals(1_000_000L, kasse.guthaben(ANNA), "nie zweimal erstattet");
        assertEquals(Bundesprojektbuch.Spendenbescheid.NIMMT_NICHTS,
                spende(ANNA, 500L).bescheid());
        assertEquals(1_000_000L, kasse.guthaben(ANNA));
        List<Bundesprojektablage.Erstattung> gemeldet = buch.meldeErstattungen(ANNA);
        assertEquals(List.of(new Bundesprojektablage.Erstattung(1L, "Leuchtturm", 1_200L)),
                gemeldet);
        assertEquals(List.of(), buch.meldeErstattungen(ANNA), "nie zweimal gemeldet");
        assertEquals(1, buch.meldeErstattungen(BERT).size());
    }

    @Test
    @DisplayName("Titel bei genau 50.000 - er bleibt nach dem Schliessen, die Summe zaehlt nicht mehr")
    void titelBeiGenau() {
        buch.neu("turm", 100_000L, "Leuchtturm", T0);
        Bundesprojektbuch.Spende knapp = spende(ANNA, 49_900L);
        assertEquals(List.of(), knapp.neueTitel());
        Bundesprojektbuch.Spende genau = spende(ANNA, 100L);
        assertEquals(50_000L, genau.summeGesamt());
        assertEquals(List.of("titel-goenner"), genau.neueTitel());
        assertEquals(List.of(), spende(ANNA, 100L).neueTitel(), "nur einmal neu");
        buch.schliesse("turm", T0);
        assertEquals(1, kosmetik.besitz(ANNA).size(), "vergebene Titel bleiben");
        buch.neu("hafen", 100_000L, "Hafen", T0);
        Bundesprojektbuch.Spende danach = buch.spende(ANNA, 100L, "hafen", T0);
        assertEquals(100L, danach.summeGesamt(), "die erstattete Summe zaehlt nicht mehr");
    }

    @Test
    @DisplayName("Gebaut nur aus erreicht; ohne Projektnamen nur, wenn genau eines nimmt")
    void gebautUndWahl() {
        assertEquals(Bundesprojektbuch.Spendenbescheid.KEINES,
                buch.spende(ANNA, 500L, null, T0).bescheid());
        buch.neu("turm", 1_000L, "Leuchtturm", T0);
        assertEquals(Bundesprojektbuch.Spendenbescheid.GESPENDET,
                buch.spende(ANNA, 500L, null, T0).bescheid());
        assertEquals(Bundesprojektbuch.Abschlussbescheid.FALSCHER_ZUSTAND,
                buch.gebaut("turm", T0).bescheid());
        buch.neu("hafen", 1_000L, "Hafen", T0.plusSeconds(1));
        assertEquals(Bundesprojektbuch.Spendenbescheid.MEHRERE,
                buch.spende(ANNA, 500L, null, T0).bescheid());
        assertEquals(Bundesprojektbuch.Neubescheid.ZU_VIELE,
                buch.neu("markt", 1_000L, "Markt", T0));
        spende(BERT, 500L);
        assertEquals(Bundesprojektbuch.Abschlussbescheid.ERLEDIGT,
                buch.gebaut("turm", T0).bescheid());
        assertEquals(Bundesprojektbuch.Spendenbescheid.NIMMT_NICHTS,
                spende(ANNA, 500L).bescheid());
        assertEquals(Bundesprojektbuch.Spendenbescheid.GESPENDET,
                buch.spende(ANNA, 500L, null, T0).bescheid(), "nur noch der Hafen nimmt");
    }

    @Test
    @DisplayName("Neu: Schluessel, Name und Ziel werden geprueft, bestaetigen ist kein Schluessel")
    void neuPrueft() {
        assertEquals(Bundesprojektbuch.Neubescheid.SCHLUESSEL_UNGUELTIG,
                buch.neu("bestaetigen", 1_000L, "X", T0));
        assertEquals(Bundesprojektbuch.Neubescheid.SCHLUESSEL_UNGUELTIG,
                buch.neu("leucht turm", 1_000L, "X", T0));
        assertEquals(Bundesprojektbuch.Neubescheid.ZIEL_AUSSERHALB,
                buch.neu("turm", 999L, "X", T0));
        assertEquals(Bundesprojektbuch.Neubescheid.NAME_UNGUELTIG,
                buch.neu("turm", 1_000L, " ", T0));
        assertEquals(Bundesprojektbuch.Neubescheid.ANGELEGT, buch.neu("Turm", 1_000L, "X", T0));
        assertEquals(Bundesprojektbuch.Neubescheid.SCHLUESSEL_VERGEBEN,
                buch.neu("turm", 1_000L, "Y", T0));
    }

    @Test
    @DisplayName("SPENDE geht ab, SPENDE_ERSTATTET kommt herein - beide im Markbuch")
    void richtung() {
        assertEquals(Buchungsgrund.Richtung.AUSGABE, Buchungsgrund.SPENDE.richtung());
        assertEquals(Buchungsgrund.Richtung.EINNAHME, Buchungsgrund.SPENDE_ERSTATTET.richtung());
        assertEquals(Buchungsgrund.Buch.MARK, Buchungsgrund.SPENDE.buch());
        assertEquals(Buchungsgrund.Buch.MARK, Buchungsgrund.SPENDE_ERSTATTET.buch());
    }
}
