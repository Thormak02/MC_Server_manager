package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Statue-Kern im Gedenkbuch [09.12.2026, D13] - ohne Leser, Seite und Bau. */
class GedenkBahnDStatueTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long STATUE = 600_000L;
    private static final long TAFEL = 50_000L;

    private SpeicherKasse kasse;
    private SpeicherGedenken ablage;
    private Gedenkbuch buch;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        kasse.eroeffne(BERT);
        ablage = new SpeicherGedenken();
        Gedenkwerte w = new Gedenkwerte(true, TAFEL, true, false, List.of("t1"), STATUE,
                List.of("s1", "s2"), List.of("wilhelm", "johann"));
        buch = new Gedenkbuch(ablage, () -> w, kasse, new Speicherzug());
    }

    private void gib(UUID wer, long betrag) {
        kasse.gutschreiben(wer, betrag, Buchungsgrund.BETREIBER_GUTSCHRIFT);
    }

    private long statue(UUID wer, String vorlage) {
        gib(wer, STATUE);
        Gedenkbuch.Antwort a = buch.stifteStatue(wer, vorlage, "", STATUE, T0);
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, a.bescheid());
        return a.eintrag().orElseThrow().id();
    }

    @Test
    @DisplayName("31na-39 - Statue: fremde Vorlage -> eigener Bescheid, nichts gebucht")
    void fremdeVorlage() {
        gib(ANNA, STATUE);
        assertEquals(Gedenkbuch.Bescheid.VORLAGE_UNBEKANNT,
                buch.stifteStatue(ANNA, "konrad", "", STATUE, T0).bescheid());
        assertEquals(Gedenkbuch.Bescheid.VORLAGE_UNBEKANNT,
                buch.stifteStatue(ANNA, null, "", STATUE, T0).bescheid());
        assertEquals(Gedenkbuch.Bescheid.VORLAGE_UNBEKANNT,
                buch.bieteStatue(ANNA, "konrad", "").bescheid());
        assertEquals(STATUE, kasse.guthaben(ANNA));
        assertTrue(ablage.vonStifter(ANNA).isEmpty());
    }

    @Test
    @DisplayName("31na-40 - Statue: voller Sockel -> Absage VOR dem Geld (arm wie reich), nichts gebucht")
    void vollerSockel() {
        statue(BERT, "wilhelm");
        statue(BERT, "johann");
        // Arm: die Platzabsage kommt vor der Geldabsage.
        gib(ANNA, 1_000L);
        assertEquals(Gedenkbuch.Bescheid.KEINE_PLAETZE,
                buch.stifteStatue(ANNA, "wilhelm", "", STATUE, T0).bescheid());
        // Reich: nichts abgebucht, kein Antrag.
        gib(ANNA, STATUE);
        assertEquals(Gedenkbuch.Bescheid.KEINE_PLAETZE,
                buch.stifteStatue(ANNA, "wilhelm", "", STATUE, T0).bescheid());
        assertEquals(STATUE + 1_000L, kasse.guthaben(ANNA));
        assertTrue(ablage.vonStifter(ANNA).isEmpty());
        // Die Tafel hat ihre eigenen Plaetze.
        gib(ANNA, TAFEL);
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT,
                buch.stifte(ANNA, "Tafel", TAFEL, T0).bescheid());
    }

    @Test
    @DisplayName("31na-41 - Statue: Vorlage und Preis im Antrag, Text leer nur fuer Statue, zweimal freigeben -> ein Sockel")
    void freigebenEinSockel() {
        gib(ANNA, TAFEL);
        assertEquals(Gedenkbuch.Bescheid.UNGUELTIG, buch.stifte(ANNA, "", TAFEL, T0).bescheid());
        long nr = statue(ANNA, "johann");
        Gedenkablage.Eintrag e = ablage.lies(nr).orElseThrow();
        assertEquals(Gedenkwerte.STATUE, e.art());
        assertEquals("johann", e.vorlage());
        assertEquals("", e.text());
        assertEquals(STATUE, e.preis());
        assertEquals(TAFEL, kasse.guthaben(ANNA));
        assertEquals(Gedenkbuch.Bescheid.ERLEDIGT, buch.freigeben(nr, TEAM, T0).bescheid());
        assertEquals(Gedenkbuch.Bescheid.SCHON_ENTSCHIEDEN,
                buch.freigeben(nr, TEAM, T0).bescheid());
        assertEquals("s1", ablage.lies(nr).orElseThrow().platz());
        assertEquals(java.util.Set.of("s1"), ablage.belegtePlaetze(Gedenkwerte.STATUE));
        assertEquals(java.util.Set.of(), ablage.belegtePlaetze(Gedenkwerte.TAFEL));
        long zwei = statue(BERT, "wilhelm");
        buch.freigeben(zwei, TEAM, T0);
        assertEquals("s2", ablage.lies(zwei).orElseThrow().platz());
        // D15: die Team-Seite zeigt beide Arten; die Tafel am Ort fragt je Art.
        assertTrue(buch.antraege().isEmpty() && buch.stehende(Gedenkwerte.TAFEL).isEmpty(),
                "die Tafel am Ort zeigt keine Statue");
        assertEquals(2, buch.stehende().size(), "die Team-Seite zeigt beide Statuen");
    }
}
