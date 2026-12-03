package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ChronikbuchTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final Instant JETZT = Instant.parse("2026-12-03T12:00:00Z");
    private static final Instant DAMALS = Instant.parse("2026-10-01T08:30:00Z");
    private static final String WELT = "freimarken:freistaedte";
    private static final LocalDate TAG = LocalDate.of(2026, 12, 1);
    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);
    private static final UUID LINDAU = new UUID(1L, 1L);
    private static final UUID MEERSBURG = new UUID(1L, 2L);

    private final SpeicherChronik ablage = new SpeicherChronik();

    private Chronikbuch buch() {
        return new Chronikbuch(ablage.alle());
    }

    private List<Chronikzeile> schreibe(List<Chronikzeile> neue) {
        for (Chronikzeile zeile : neue) {
            assertTrue(ablage.merke(zeile), () -> "nicht neu: " + zeile);
        }
        return neue;
    }

    private void verbirg(Chronikart art, Object bezug) {
        assertTrue(ablage.verbirg(art, bezug.toString()));
    }

    // --- Staedte ---

    private static Parzelle stadt(UUID kasse, String name) {
        return new Parzelle(5L, WELT, 0, 0, ANNA, Set.of(), 0L, DAMALS, Art.FREISTADT,
                Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV, name, Parzelle.KEINE_RECHTE, kasse,
                Parzelle.KEINE_REGELN, Parzelle.NIE_BESUCHT);
    }

    private static Chronikzeile gruendung(UUID kasse, String name) {
        return Chronikzeile.mitName(Chronikart.STADT_GEGRUENDET, kasse.toString(), DAMALS, name,
                WELT);
    }

    private static Chronikzeile ende(UUID kasse, String name) {
        return Chronikzeile.mitName(Chronikart.STADT_AUFGELOEST, kasse.toString(), JETZT, name,
                WELT);
    }

    private List<Chronikzeile> staedte(String welt, Parzelle... stehende) {
        return buch().staedte(welt, List.of(stehende), JETZT);
    }

    @Test
    @DisplayName("Eine neue Stadt steht einmal in der Chronik - mit dem Tag ihrer Gruendung")
    void gruendungEinmal() {
        Parzelle lindau = stadt(LINDAU, "lindau");

        assertEquals(List.of(gruendung(LINDAU, "lindau")), schreibe(staedte(WELT, lindau)));
        assertEquals(List.of(), staedte(WELT, lindau));
        assertEquals(List.of(gruendung(MEERSBURG, "meersburg")),
                staedte(WELT, lindau, stadt(MEERSBURG, "meersburg")));
    }

    @Test
    @DisplayName("Eine fehlende Stadt ist aufgeloest - auch die letzte, und nur einmal")
    void aufloesungEinmal() {
        Parzelle lindau = stadt(LINDAU, "lindau");
        schreibe(staedte(WELT, lindau, stadt(MEERSBURG, "meersburg")));

        assertEquals(List.of(ende(MEERSBURG, "meersburg")), schreibe(staedte(WELT, lindau)));
        assertEquals(List.of(ende(LINDAU, "lindau")), schreibe(staedte(WELT)));
        assertEquals(List.of(), staedte(WELT));
    }

    @Test
    @DisplayName("Eine andere Welt ist nicht das Ende aller Staedte")
    void andereWelt() {
        schreibe(staedte(WELT, stadt(LINDAU, "lindau")));

        assertEquals(List.of(), staedte("umbenannt"));
    }

    @Test
    @DisplayName("Eine verborgene Gruendung bekommt keine Aufloesung und kommt nicht wieder")
    void verborgeneGruendung() {
        schreibe(staedte(WELT, stadt(LINDAU, "lindau")));
        verbirg(Chronikart.STADT_GEGRUENDET, LINDAU);

        assertEquals(List.of(), staedte(WELT, stadt(LINDAU, "lindau")));
        assertEquals(List.of(), staedte(WELT));
    }

    // --- Termine ---

    private static Termin termin(long nummer) {
        return new Termin(nummer, null, "Adventsbauen", "", DAMALS, DAMALS, null, null, DAMALS);
    }

    @Test
    @DisplayName("Ein gelaufener Termin steht einmal da - auch nach dem Verbergen")
    void termine() {
        List<Termin> beendete = List.of(termin(12L));

        assertEquals(List.of(Chronikzeile.mitName(Chronikart.TERMIN, "12", DAMALS,
                "Adventsbauen", null)), schreibe(buch().termine(beendete)));
        assertEquals(List.of(), buch().termine(beendete));

        verbirg(Chronikart.TERMIN, "12");
        assertEquals(List.of(), buch().termine(beendete));
    }

    // --- Angeln ---

    private final Map<LocalDate, List<Punktzeile>> laeufe = new HashMap<>();
    private final List<LocalDate> gefragt = new ArrayList<>();

    private void lauf(int tag, int anna, int bert) {
        LocalDate lauf = TAG.plusDays(tag);
        laeufe.put(lauf, List.of(new Punktzeile(ANNA, lauf, anna, 0L),
                new Punktzeile(BERT, lauf, bert, 0L)));
    }

    /** Die juengsten zuerst: Die Reihenfolge der Quelle darf nichts entscheiden. */
    private List<Chronikzeile> angeln() {
        Set<LocalDate> verkehrt = new LinkedHashSet<>(laeufe.keySet().stream().sorted().toList()
                .reversed());
        return buch().angeln(verkehrt, lauf -> {
            gefragt.add(lauf);
            return laeufe.get(lauf);
        }, BERLIN);
    }

    private static Chronikzeile leistung(Chronikart art, int tag, UUID spieler, long punkte) {
        LocalDate lauf = TAG.plusDays(tag);
        return Chronikzeile.mitPerson(art, lauf.toString(),
                Instant.parse("2026-11-30T23:00:00Z").plusSeconds(86_400L * tag), spieler, punkte);
    }

    private static Chronikzeile sieger(int tag, UUID spieler, long punkte) {
        return leistung(Chronikart.ANGELSIEGER, tag, spieler, punkte);
    }

    private static Chronikzeile rekord(int tag, UUID spieler, long punkte) {
        return leistung(Chronikart.ANGELREKORD, tag, spieler, punkte);
    }

    @Test
    @DisplayName("Sieger je Lauf, Rekord nur gegen FRUEHERE Laeufe und nie beim ersten")
    void siegerUndRekorde() {
        lauf(0, 5, 10);
        lauf(1, 30, 20);
        lauf(2, 3, 1);
        lauf(3, 30, 2);
        lauf(4, 2, 31);

        // Der Rekord steht vor seinem Sieger: So holt ein abgerissener Durchgang ihn nach.
        assertEquals(List.of(sieger(0, BERT, 10L),
                rekord(1, ANNA, 30L), sieger(1, ANNA, 30L),
                sieger(2, ANNA, 3L),
                sieger(3, ANNA, 30L),
                rekord(4, BERT, 31L), sieger(4, BERT, 31L)), angeln());
    }

    @Test
    @DisplayName("Ein bekannter Lauf wird nicht noch einmal gelesen")
    void bekannterLauf() {
        lauf(0, 5, 10);
        schreibe(angeln());
        lauf(1, 11, 0);
        gefragt.clear();

        assertEquals(List.of(rekord(1, ANNA, 11L), sieger(1, ANNA, 11L)), schreibe(angeln()));
        assertEquals(List.of(), angeln());
        assertEquals(List.of(TAG.plusDays(1)), gefragt);
    }

    @Test
    @DisplayName("Auch ein verborgener Sieger haelt den Rekord")
    void verborgenerSiegerZaehlt() {
        lauf(0, 5, 10);
        lauf(1, 4, 8);
        schreibe(angeln());
        verbirg(Chronikart.ANGELSIEGER, TAG);
        lauf(2, 9, 0);

        assertEquals(List.of(sieger(2, ANNA, 9L)), angeln());
    }

    @Test
    @DisplayName("Ein Altbestand kommt in Schueben, die aeltesten zuerst")
    void hoechstensFuenfzig() {
        for (int tag = 0; tag < Chronikbuch.LAEUFE_JE_DURCHGANG + 2; tag++) {
            lauf(tag, 7, 0);
        }

        List<Chronikzeile> erster = schreibe(angeln());
        assertEquals(50, erster.size());
        assertEquals(TAG.toString(), erster.getFirst().bezug());
        assertEquals(List.of(sieger(50, ANNA, 7L), sieger(51, ANNA, 7L)), schreibe(angeln()));
        assertEquals(List.of(), angeln());
    }

    // --- Inselspitze ---

    private static Punktebuch.Platz platz(long nummer, Instant erworben, long punkte) {
        Parzelle insel = new Parzelle(nummer, "freimarken:wolkenwerder", 0, 0, BERT,
                Set.of(ANNA), 0L, erworben, Art.WOLKE, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV);
        return new Punktebuch.Platz(1, insel, punkte, 1, JETZT);
    }

    private List<Chronikzeile> spitze(Punktebuch.Platz... rangliste) {
        return buch().inselspitze(List.of(rangliste), JETZT);
    }

    @Test
    @DisplayName("Jede Insel steht hoechstens einmal an der Spitze - auch nach dem Verbergen")
    void inselspitze() {
        String bezug = "7-" + DAMALS.toEpochMilli();
        assertEquals(List.of(Chronikzeile.mitPerson(Chronikart.INSELSPITZE, bezug, JETZT, BERT,
                900L)), schreibe(spitze(platz(7L, DAMALS, 900L), platz(8L, DAMALS, 800L))));

        assertEquals(1, schreibe(spitze(platz(8L, DAMALS, 950L))).size());
        assertEquals(List.of(), spitze(platz(7L, DAMALS, 1_000L)));
        verbirg(Chronikart.INSELSPITZE, bezug);
        assertEquals(List.of(), spitze(platz(7L, DAMALS, 1_000L)));
    }

    @Test
    @DisplayName("Ohne Inseln und mit 0 Punkten gibt es keine Spitze")
    void keineSpitze() {
        assertEquals(List.of(), spitze());
        assertEquals(List.of(), spitze(platz(7L, DAMALS, 0L)));
        assertEquals(1, spitze(platz(7L, DAMALS, 1L)).size());
    }

    @Test
    @DisplayName("Eine wiedervergebene Nummer ist eine andere Insel, ein feinerer Zeitpunkt nicht")
    void wiedervergebeneInselnummer() {
        schreibe(spitze(platz(7L, DAMALS, 900L)));

        assertEquals(List.of(), spitze(platz(7L, DAMALS.plusNanos(1_000L), 900L)),
                "die Datenbank haelt nur Millisekunden");
        assertEquals(1, spitze(platz(7L, DAMALS.plusMillis(1L), 900L)).size());
        assertEquals(1, spitze(platz(Long.MAX_VALUE, DAMALS, 900L)).size(),
                "auch die groesste Nummer passt in die Spalte");
    }

    // --- Anzeige fuer den Betreiber ---

    @Test
    @DisplayName("Sichtbar ist, was nicht verborgen ist - das Neueste zuerst, dann die Nummer")
    void sichtbare() {
        schreibe(spitze(platz(7L, DAMALS, 900L)));
        schreibe(staedte(WELT, stadt(LINDAU, "lindau"), stadt(MEERSBURG, "meersburg")));
        schreibe(buch().termine(List.of(termin(12L))));
        verbirg(Chronikart.TERMIN, "12");

        assertEquals(List.of("", "meersburg", "lindau"),
                buch().sichtbare().stream().map(Chronikzeile::name).toList());
    }

    @Test
    @DisplayName("Einmal entfernt, steht eine aufgeloeste Stadt und ein Rekord nirgends mehr")
    void entfernen() {
        schreibe(staedte(WELT, stadt(LINDAU, "lindau")));
        schreibe(staedte(WELT));
        lauf(0, 5, 0);
        lauf(1, 0, 9);
        schreibe(angeln());

        assertEquals(5, buch().sichtbare().size());
        assertTrue(ablage.verbirg(buch().sichtbare().getFirst().nummer()), "die Aufloesung");
        assertEquals(List.of(BERT, BERT, ANNA),
                buch().sichtbare().stream().map(Chronikzeile::spieler).toList());
        assertTrue(ablage.verbirg(buch().sichtbare().getFirst().nummer()), "ein Teil des Rekords");
        assertEquals(List.of(sieger(0, ANNA, 5L).bezug()),
                buch().sichtbare().stream().map(Chronikzeile::bezug).toList());
        assertEquals(List.of(), staedte(WELT));
        assertEquals(List.of(), angeln());
    }
}
