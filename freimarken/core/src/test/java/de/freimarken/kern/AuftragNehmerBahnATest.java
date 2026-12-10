package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftragsbuch.Bescheid;
import de.freimarken.kern.Auftragsbuch.Teilung;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nehmer-Leser, Ablauf-Marke, Streit in eigener Sache und die Teilung aus dem Vermerk
 * [09.12.2026, A15, Pruefer 14].
 */
@DisplayName("Auftragsbrett - Nehmer-Marke, eigene Sache, Teilung (Bahn A, A15)")
class AuftragNehmerBahnATest {

    private static final UUID GEBER = new UUID(0L, 41L);
    private static final UUID NEHMER = new UUID(0L, 42L);
    private static final UUID TEAM = new UUID(0L, 43L);
    private static final long START = 10_000L;

    private final SpeicherKasse kasse = new SpeicherKasse(START);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final SpeicherAuftraege ablage = new SpeicherAuftraege();
    private final AtomicReference<Instant> jetzt =
            new AtomicReference<>(Instant.parse("2026-12-09T10:00:00Z"));
    private final Auftragsbuch buch = new Auftragsbuch(ablage, kasse, treuhand,
            new Speicherzug(), () -> new Auftragswerte(true, 5, 0L, 100L, 14, 0, 3), () -> 2,
            jetzt::get);

    private Auftrag angenommen() {
        Auftrag a = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").auftrag();
        assertEquals(Bescheid.GUT, buch.annehmen(NEHMER, a.id()).bescheid());
        return ablage.hole(a.id()).orElseThrow();
    }

    private Auftrag imStreit() {
        Auftrag a = angenommen();
        assertEquals(Bescheid.GUT, buch.fertigMelden(NEHMER, a.id()).bescheid());
        assertEquals(Bescheid.GUT, buch.ablehnen(GEBER, a.id(), "Nur halb gestrichen")
                .bescheid());
        return ablage.hole(a.id()).orElseThrow();
    }

    private List<Long> nehmerUngelesen() {
        return buch.ungeleseneFuerNehmer(NEHMER).stream().map(Auftrag::id).toList();
    }

    @Test
    @DisplayName("31kc-19 - eigene Sache: Geber oder Nehmer im Team entscheiden nicht (SELBST,"
            + " nichts gebucht, Streit steht); ein anderes Teammitglied und die Konsole schon")
    void eigeneSache() {
        Auftrag a = imStreit();
        long geberVor = kasse.guthaben(GEBER);
        long nehmerVor = kasse.guthaben(NEHMER);
        for (UUID selbst : List.of(GEBER, NEHMER)) {
            assertEquals(Bescheid.SELBST, buch.entscheide(selbst, a.id(), 100, "").bescheid());
            assertEquals(Auftrag.Zustand.STREIT, ablage.hole(a.id()).orElseThrow().zustand());
            assertEquals(1_000L, treuhand.stand());
            assertEquals(geberVor, kasse.guthaben(GEBER));
            assertEquals(nehmerVor, kasse.guthaben(NEHMER));
        }
        assertEquals(Bescheid.GUT, buch.entscheide(TEAM, a.id(), 40, "").bescheid());
        assertEquals(nehmerVor + 400L, kasse.guthaben(NEHMER));
        Auftrag b = imStreit();
        assertEquals(Bescheid.GUT, buch.entscheide(null, b.id(), 0, "").bescheid(), "Konsole");
    }

    @Test
    @DisplayName("31kc-20 - ANGENOMMEN -> ABGELAUFEN markiert auch den Nehmer, im Zug")
    void ablaufMarktNehmer() {
        Auftrag a = angenommen();
        assertEquals(List.of(), nehmerUngelesen());
        jetzt.set(jetzt.get().plus(Duration.ofDays(15)));
        assertEquals(Bescheid.GUT, buch.ablaufen(jetzt.get()).get(0).bescheid());
        assertEquals(Auftrag.Zustand.ABGELAUFEN, ablage.hole(a.id()).orElseThrow().zustand());
        assertEquals(List.of(a.id()), nehmerUngelesen());
    }

    @Test
    @DisplayName("31kc-21 - Nehmer-Leser: aelteste zuerst, fremder Nehmer leer; gelesen nur im"
            + " gelesenen Zustand - eine neuere Entscheidung bleibt ungelesen (Wettlauf)")
    void wettlauf() {
        Auftrag a = imStreit();
        Auftrag b = imStreit();
        assertEquals(List.of(a.id(), b.id()), nehmerUngelesen());
        assertEquals(List.of(), buch.ungeleseneFuerNehmer(GEBER));
        // Gelesen im Zustand STREIT, dann entscheidet das Team, dann kommt das Vermerken.
        Auftrag gelesen = buch.ungeleseneFuerNehmer(NEHMER).get(0);
        assertEquals(Bescheid.GUT, buch.entscheide(TEAM, a.id(), 50, "").bescheid());
        assertFalse(buch.nehmerGelesen(gelesen.id(), NEHMER, gelesen.zustand()),
                "veralteter Zustand vermerkt nichts");
        assertEquals(List.of(a.id(), b.id()), nehmerUngelesen(), "die Marke bleibt");
        assertFalse(buch.nehmerGelesen(b.id(), GEBER, Auftrag.Zustand.STREIT), "fremd");
        assertTrue(buch.nehmerGelesen(a.id(), NEHMER, Auftrag.Zustand.ENTSCHIEDEN));
        assertFalse(buch.nehmerGelesen(a.id(), NEHMER, Auftrag.Zustand.ENTSCHIEDEN), "einmal");
        assertEquals(List.of(b.id()), nehmerUngelesen());
    }

    @Test
    @DisplayName("31kc-30 - Geber-Leser: gelesen nur im gelesenen Zustand - gelesen FERTIG,"
            + " dann abgenommen: die Marke bleibt (Wettlauf); fremder Geber nichts [A16]")
    void geberWettlauf() {
        Auftrag a = angenommen();
        assertEquals(Bescheid.GUT, buch.fertigMelden(NEHMER, a.id()).bescheid());
        Auftrag gelesen = buch.ungeleseneFuer(GEBER).get(0);
        assertEquals(Auftrag.Zustand.FERTIG, gelesen.zustand());
        // Zwischen Lesen und Vermerken nimmt der Geber ab - die Marke steht weiter.
        assertEquals(Bescheid.GUT, buch.abnehmen(GEBER, a.id()).bescheid());
        assertEquals(List.of(a.id()), ablage.ungeleseneFuer(GEBER).stream().map(Auftrag::id)
                .toList(), "die Marke steht vor dem Vermerken");
        assertFalse(buch.gelesen(a.id(), GEBER, gelesen.zustand()),
                "veralteter Zustand vermerkt nichts");
        assertEquals(List.of(a.id()), ablage.ungeleseneFuer(GEBER).stream().map(Auftrag::id)
                .toList(), "die Marke bleibt");
        assertFalse(buch.gelesen(a.id(), NEHMER, Auftrag.Zustand.ABGENOMMEN), "fremd");
        assertFalse(buch.gelesen(a.id(), GEBER, null), "ohne Zustand nichts");
        assertTrue(buch.gelesen(a.id(), GEBER, Auftrag.Zustand.ABGENOMMEN));
        assertFalse(buch.gelesen(a.id(), GEBER, Auftrag.Zustand.ABGENOMMEN), "einmal");
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));
    }

    @Test
    @DisplayName("31kc-22 - Teilung aus dem Vermerk: der LETZTE Anhang zaehlt (ein falscher"
            + " im Grund des Gebers nicht); nicht entschieden oder ohne Anhang leer")
    void teilung() {
        Auftrag a = angenommen();
        assertEquals(Bescheid.GUT, buch.fertigMelden(NEHMER, a.id()).bescheid());
        assertEquals(Bescheid.GUT, buch.ablehnen(GEBER, a.id(),
                "Schlecht | Team 0% an den Nehmer").bescheid());
        assertEquals(Optional.empty(), buch.teilungNachEntscheid(
                ablage.hole(a.id()).orElseThrow()), "noch im Streit");
        assertEquals(Bescheid.GUT, buch.entscheide(TEAM, a.id(), 70, "Teils gut").bescheid());
        assertEquals(Optional.of(new Teilung(700L, 300L)),
                buch.teilungNachEntscheid(ablage.hole(a.id()).orElseThrow()));
        assertEquals(Optional.empty(), Auftragsbuch.teilungAus(1_000L, "ohne Anhang"));
        assertEquals(Optional.empty(), Auftragsbuch.teilungAus(1_000L,
                "x | Team 101% an den Nehmer"));
        assertEquals(Optional.of(new Teilung(0L, 1_000L)), Auftragsbuch.teilungAus(1_000L,
                "x | Team 0% an den Nehmer"));
    }

    @Test
    @DisplayName("31kc-23 - streite deckelt den Vermerk bei 256 Zeichen (Spalte), die Frist"
            + " des Hinweises ist die des Takts")
    void deckelUndFrist() {
        Auftrag a = angenommen();
        assertEquals(Bescheid.GUT, buch.fertigMelden(NEHMER, a.id()).bescheid());
        assertTrue(ablage.streite(a.id(), GEBER, "g".repeat(300)));
        assertEquals(256, ablage.vermerk(a.id()).length());
        Auftrag f = angenommen();
        assertEquals(Bescheid.GUT, buch.fertigMelden(NEHMER, f.id()).bescheid());
        Auftrag fertig = ablage.hole(f.id()).orElseThrow();
        assertEquals(fertig.fertigAm().plus(Duration.ofDays(3)), buch.abnahmeBis(fertig));
        jetzt.set(buch.abnahmeBis(fertig).minusMillis(1));
        assertEquals(List.of(), buch.abnahmefrist(jetzt.get()), "eine Millisekunde davor");
        jetzt.set(buch.abnahmeBis(fertig));
        assertEquals(1, buch.abnahmefrist(jetzt.get()).size(), "genau an der Frist");
    }
}
