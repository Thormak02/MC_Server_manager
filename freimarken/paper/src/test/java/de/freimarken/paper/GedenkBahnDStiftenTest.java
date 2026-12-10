package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkbuch;
import de.freimarken.kern.Gedenkwerte;
import de.freimarken.kern.SpeicherGedenken;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Zug;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Seiten "Stiften" und "Antraege" und die Tafel am Ort [09.12.2026, D12]. */
class GedenkBahnDStiftenTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    private static final long PREIS = 50_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private SpeicherKasse kasse;
    private SpeicherGedenken ablage;
    private AtomicReference<Gedenkwerte> werte;
    private Gedenkbuch buch;
    private Gedenkseiten seiten;
    /** Was die Tafel am Ort zeigt: Platz -> Text (gezeichnet ueber den Haken zeichne). */
    private final Map<String, String> tafel = new LinkedHashMap<>();

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        kasse.eroeffne(BERT);
        ablage = new SpeicherGedenken();
        werte = new AtomicReference<>(new Gedenkwerte(true, PREIS, true, false,
                List.of("t1", "t2")));
        buch = new Gedenkbuch(ablage, werte::get, kasse, new Speicherzug());
        seiten = seiten(buch);
        tafel.clear();
    }

    private Gedenkseiten seiten(Gedenkbuch b) {
        return new Gedenkseiten(b, SPRACHE, null, null, null, () -> true, this::zeichne,
                wer -> wer.equals(ANNA) ? "Anna" : "Bert", () -> T0, null);
    }

    private boolean zeichne() {
        tafel.clear();
        for (Gedenkablage.Eintrag e : buch.stehende()) {
            tafel.put(e.platz(), Gedenktafel.zeilen(SPRACHE, e, "Anna", ZoneOffset.UTC)
                    .stream().map(Sprachprobe::nurText).collect(Collectors.joining("\n")));
        }
        return true;
    }

    private void gib(UUID wer, long betrag) {
        kasse.gutschreiben(wer, betrag, Buchungsgrund.BETREIBER_GUTSCHRIFT);
    }

    private long beantragt(UUID wer) {
        gib(wer, PREIS);
        return buch.stifte(wer, wer.equals(ANNA) ? "Von Anna" : "Von Bert", PREIS, T0).eintrag().orElseThrow().id();
    }

    @Test
    @DisplayName("31na-26 - Stiften-Seite: Text gemerkt, Ja bucht Vorkasse und Antrag einmal")
    void stiftenFuehrtZuBeantragt() {
        gib(ANNA, 60_000L);
        assertNull(seiten.merke(ANNA, " Zum Gedenken | an Anna "));
        assertEquals(new Gedenkseiten.Angebot("Zum Gedenken|an Anna", PREIS),
                seiten.gemerkt(ANNA).orElseThrow());
        assertEquals(60_000L, kasse.guthaben(ANNA), "das Merken bucht nichts");
        Gedenkseiten.Antwort a = seiten.bestaetige(ANNA);
        assertEquals(GedenkSatz.BEANTRAGT, a.satz());
        assertEquals(10_000L, kasse.guthaben(ANNA));
        assertEquals(1, buch.antraege().size());
        assertEquals("Zum Gedenken|an Anna", buch.antraege().get(0).text());
        assertTrue(seiten.gemerkt(ANNA).isEmpty(), "das Angebot ist verbraucht");
        assertNull(seiten.bestaetige(ANNA), "ein zweites Ja bucht nicht");
        assertEquals(1, buch.antraege().size());
        assertEquals(10_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31na-27 - Preisabweichung: neue Ja-Seite, nichts gebucht, dann der neue Preis")
    void preisabweichung() {
        gib(ANNA, 100_000L);
        assertNull(seiten.merke(ANNA, "Text"));
        werte.set(new Gedenkwerte(true, 60_000L, true, false, List.of("t1", "t2")));
        Gedenkseiten.Antwort a = seiten.bestaetige(ANNA);
        assertTrue(a.neueSeite());
        assertEquals(100_000L, kasse.guthaben(ANNA));
        assertTrue(buch.antraege().isEmpty());
        assertEquals(60_000L, seiten.gemerkt(ANNA).orElseThrow().preis());
        assertNotNull(seiten.jaSeite("Albrecht", ANNA));
        assertEquals(GedenkSatz.BEANTRAGT, seiten.bestaetige(ANNA).satz());
        assertEquals(40_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31na-28 - Voll: Absage vor dem Geld, nichts abgebucht, das Angebot bleibt")
    void vollNichtsAbgebucht() {
        werte.set(new Gedenkwerte(true, PREIS, true, false, List.of("t1")));
        gib(ANNA, PREIS);
        assertNull(seiten.merke(ANNA, "Text"));
        beantragt(BERT);
        Gedenkseiten.Antwort a = seiten.bestaetige(ANNA);
        assertEquals(GedenkSatz.KEINE_PLAETZE, a.satz());
        assertEquals(PREIS, kasse.guthaben(ANNA), "nichts abgebucht");
        assertEquals(0L, kasse.verlauf(ANNA, 10).stream()
                .filter(b -> b.grund() == Buchungsgrund.GEDENKEN).count());
        assertTrue(seiten.gemerkt(ANNA).isPresent(), "ein Riegel verbraucht das Angebot nicht");
        assertEquals(GedenkSatz.KEINE_PLAETZE, seiten.merke(ANNA, "Noch einmal").satz());
    }

    @Test
    @DisplayName("31na-29 - Team-Knopf ohne Recht unsichtbar, die Tat ohne Recht abgewiesen")
    void teamOhneRecht() {
        long nr = beantragt(BERT);
        assertFalse(seiten.knoepfe(false).stream()
                .anyMatch(e -> e.fach() == Gedenkseiten.FACH_TEAM));
        assertTrue(seiten.knoepfe(true).stream()
                .anyMatch(e -> e.fach() == Gedenkseiten.FACH_TEAM));
        assertNull(seiten.teamTat(BERT, false, Gedenkseiten.FREIGEBEN, nr, null));
        assertNull(seiten.teamTat(BERT, false, Gedenkseiten.ABLEHNEN, nr, "nein"));
        assertEquals(Gedenkablage.BEANTRAGT, buch.antrag(nr).orElseThrow().zustand());
        assertTrue(tafel.isEmpty());
    }

    @Test
    @DisplayName("31na-30 - Freigeben zweimal -> einmal; Tafel nach Freigeben gezeichnet, nach Entfernen weg")
    void freigebenZeichnetEntfernenLeert() {
        long nr = beantragt(BERT);
        Gedenkseiten.Antwort a = seiten.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null);
        assertEquals(GedenkSatz.FREIGEGEBEN, a.satz());
        assertEquals(Map.of("t1", "Von Bert\ngestiftet von Anna, Dezember 2026"), tafel);
        assertEquals(GedenkSatz.SCHON_ENTSCHIEDEN, seiten.teamTat(TEAM, true,
                Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertEquals(1, buch.stehende().size());
        assertEquals(GedenkSatz.ENTFERNT, seiten.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN,
                nr, null).satz());
        assertTrue(tafel.isEmpty(), "nach dem Entfernen ist die Tafel weg");
        assertTrue(buch.stehende().isEmpty());
    }

    @Test
    @DisplayName("31na-31 - Tafeltext mit <red> und Backslash erscheint woertlich (Platzhalter)")
    void spitzeKlammerWoertlich() {
        String text = "\\<red>Hallo|<red>Welt</red>";
        Gedenkablage.Eintrag e = new Gedenkablage.Eintrag(7L, Gedenkwerte.TAFEL, ANNA, null,
                text, PREIS, "t1", Gedenkablage.STEHT, false, T0, T0, TEAM);
        List<String> zeilen = Gedenktafel.zeilen(SPRACHE, e, "Anna", ZoneOffset.UTC).stream()
                .map(Sprachprobe::nurText).toList();
        assertEquals(List.of("\\<red>Hallo", "<red>Welt</red>",
                "gestiftet von Anna, Dezember 2026"), zeilen);
    }

    @Test
    @DisplayName("31na-32 - Ungewiss beim Ja: vielleicht gebucht, das Angebot ist weg")
    void ungewissVielleichtGebucht() {
        gib(ANNA, PREIS);
        Zug wackelt = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
        };
        Gedenkseiten s = seiten(new Gedenkbuch(ablage, werte::get, kasse, wackelt));
        assertNull(s.merke(ANNA, "Text"));
        assertEquals(GedenkSatz.UNGEWISS, s.bestaetige(ANNA).satz());
        assertTrue(s.gemerkt(ANNA).isEmpty());
        assertNull(s.bestaetige(ANNA), "kein zweites Ja nach Ungewiss");
    }

    @Test
    @DisplayName("31na-33 - Jeder GedenkSatz baut aus der Vorlage ohne offene Klammer")
    void saetzeBauen() {
        for (GedenkSatz satz : GedenkSatz.values()) {
            Einsatz einsatz = Einsatz.keine();
            for (String name : satz.platzhalter()) {
                einsatz = einsatz.mit(name, "x");
            }
            String text = SPRACHE.bau(satz, 1L, einsatz).stream().map(Sprachprobe::nurText)
                    .collect(Collectors.joining("\n"));
            assertFalse(text.isBlank() || text.contains("{"), satz + ": " + text);
        }
    }
}
