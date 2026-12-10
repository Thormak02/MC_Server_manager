package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Riegel beim Entfernen sitzt in der Ablage-Bedingung: offen mit dem gelesenen Stand
 * [09.12.2026, A21] oder ein angenommener Dienst DIESES Nehmers [A22].
 */
@DisplayName("Auftragsbrett - entferne: Riegel in der Ablage (Bahn A, A21/A22)")
class AuftragEntfernenBahnATest {

    private static final UUID GEBER = new UUID(0L, 61L);
    private static final UUID NEHMER = new UUID(0L, 62L);
    private static final UUID TEAM = new UUID(0L, 63L);

    private final Instant jetzt = Instant.parse("2026-12-09T20:00:00Z");
    private final SpeicherAuftraege ablage = new SpeicherAuftraege();
    private final SpeicherKasse kasse = new SpeicherKasse(100_000L);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final Auftragsbuch buch = new Auftragsbuch(ablage, kasse, treuhand,
            new Speicherzug(), () -> new Auftragswerte(true, 5, 0L, 100L, 14, 0, 3), () -> 0,
            () -> jetzt);

    @Test
    @DisplayName("31kc-56 - Ablage: ein ANGENOMMENER Dienst nur mit SEINEM Nehmer (fremder"
            + " oder kein Nehmer: nicht geschlossen, kein Vermerk), ein inzwischen belieferter"
            + " Auftrag nicht; ein offener schon [A21, A22]")
    void riegelInDerAblage() {
        Auftrag dienst = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").auftrag();
        assertTrue(ablage.nimmAn(dienst.id(), NEHMER));
        assertFalse(ablage.entferne(dienst.id(), 0, TEAM, TEAM, "weg"), "fremder Nehmer");
        assertFalse(ablage.entferne(dienst.id(), 0, null, TEAM, "weg"), "kein Nehmer");
        Auftrag nach = ablage.hole(dienst.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.ANGENOMMEN, nach.zustand());
        assertEquals(1_000L, nach.rest());
        assertEquals("", ablage.vermerk(dienst.id()));
        assertEquals(Optional.empty(), ablage.entschiedenVon(dienst.id()));
        assertTrue(ablage.entferne(dienst.id(), 0, NEHMER, TEAM, "Dienst weg"));
        Auftrag weg = ablage.hole(dienst.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.ZURUECK, weg.zustand());
        assertEquals(0L, weg.rest());
        assertEquals(NEHMER, weg.nehmer());
        assertEquals("Dienst weg", ablage.vermerk(dienst.id()));

        Auftrag liefer = buch.einstellen(GEBER, "muster-weizen", 5, 1_000L, "").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.liefern(NEHMER, liefer.id(), "muster-weizen", 2).bescheid());
        assertFalse(ablage.entferne(liefer.id(), 0, null, TEAM, "veraltet"));
        assertEquals(Auftrag.Zustand.OFFEN, ablage.hole(liefer.id()).orElseThrow().zustand());
        assertTrue(ablage.entferne(liefer.id(), 2, null, TEAM, "Spam"));
        assertEquals(Auftrag.Zustand.ZURUECK, ablage.hole(liefer.id()).orElseThrow().zustand());
        assertEquals("Spam", ablage.vermerk(liefer.id()));
        assertEquals(Optional.of(TEAM), ablage.entschiedenVon(liefer.id()));
    }

    @Test
    @DisplayName("31kc-57 - Buch: entferne geht ueber dieselbe Schliessung (Rest einmal an den"
            + " Geber, Marke im Zug); ANGENOMMENER Dienst -> GUT mit Nehmer-Marke [A22], FERTIG"
            + " -> NICHT_OFFEN, nichts gebucht; Grund ueber 200 Zeichen -> UNGUELTIG")
    void buch() {
        Auftrag dienst = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").auftrag();
        long vorher = kasse.guthaben(GEBER);
        assertEquals(Auftragsbuch.Bescheid.UNGUELTIG,
                buch.entferne(TEAM, dienst.id(), "x".repeat(201)).bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.entferne(TEAM, dienst.id(), "x".repeat(200)).bescheid());
        assertEquals(vorher + 1_000L, kasse.guthaben(GEBER));
        assertEquals(1, buch.ungeleseneFuer(GEBER).size());

        Auftrag zwei = buch.einstellenDienst(GEBER, 500L, "Holz hacken").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(NEHMER, zwei.id()).bescheid());
        long danach = kasse.guthaben(GEBER);
        Auftragsbuch.Ergebnis e = buch.entferne(TEAM, zwei.id(), "weg");
        assertEquals(Auftragsbuch.Bescheid.GUT, e.bescheid());
        assertEquals(Auftrag.Zustand.ZURUECK, e.auftrag().zustand());
        assertEquals(500L, e.betrag());
        assertEquals(danach + 500L, kasse.guthaben(GEBER));
        assertEquals(0L, treuhand.stand());
        assertEquals(java.util.Set.of(zwei.id()), ablage.nehmerUngelesen());
        assertEquals(2, buch.ungeleseneFuer(GEBER).size());

        Auftrag drei = buch.einstellenDienst(GEBER, 300L, "Brunnen putzen").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(NEHMER, drei.id()).bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(NEHMER, drei.id()).bescheid());
        long vorFertig = kasse.guthaben(GEBER);
        Auftragsbuch.Ergebnis f = buch.entferne(TEAM, drei.id(), "weg");
        assertEquals(Auftragsbuch.Bescheid.NICHT_OFFEN, f.bescheid());
        assertEquals(Auftrag.Zustand.FERTIG, f.auftrag().zustand());
        assertEquals(vorFertig, kasse.guthaben(GEBER));
        assertEquals(300L, treuhand.stand());
    }

    @Test
    @DisplayName("31kc-63 - angenommener Dienst in eigener Sache: Team = Geber oder Nehmer ->"
            + " SELBST, nichts gebucht, keine Marke, Zustand bleibt; die Konsole darf [A22]")
    void eigeneSache() {
        Auftrag dienst = buch.einstellenDienst(GEBER, 700L, "Zaun streichen").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(NEHMER, dienst.id()).bescheid());
        long vorher = kasse.guthaben(GEBER);
        assertEquals(Auftragsbuch.Bescheid.SELBST,
                buch.entferne(GEBER, dienst.id(), "meins").bescheid(), "Geber");
        assertEquals(Auftragsbuch.Bescheid.SELBST,
                buch.entferne(NEHMER, dienst.id(), "meins").bescheid(), "Nehmer");
        assertEquals(Auftrag.Zustand.ANGENOMMEN, ablage.hole(dienst.id()).orElseThrow().zustand());
        assertEquals(vorher, kasse.guthaben(GEBER));
        assertEquals(700L, treuhand.stand());
        assertEquals(java.util.Set.of(), ablage.nehmerUngelesen());
        assertEquals(List.of(), buch.ungeleseneFuer(GEBER));
        assertEquals("", ablage.vermerk(dienst.id()));
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.entferne(null, dienst.id(), "Konsole").bescheid());
        assertEquals(vorher + 700L, kasse.guthaben(GEBER));
    }

    @Test
    @DisplayName("31kc-59 - Wettlauf: meldet der Nehmer fertig, nachdem das Buch ANGENOMMEN"
            + " gelesen hat, greift der Ablage-Riegel - VERALTET, nichts gebucht, keine Marke,"
            + " der Dienst bleibt fertig [A22]")
    void wettlaufMeldeFertig() {
        Auftragsablage wettlauf = (Auftragsablage) java.lang.reflect.Proxy.newProxyInstance(
                Auftragsablage.class.getClassLoader(), new Class<?>[] {Auftragsablage.class},
                (p, m, args) -> {
                    if ("entferne".equals(m.getName())) {
                        // Genau zwischen Lesen und Schreiben meldet der Nehmer fertig.
                        assertTrue(ablage.meldeFertig((Long) args[0], NEHMER, jetzt));
                    }
                    try {
                        return m.invoke(ablage, args);
                    } catch (java.lang.reflect.InvocationTargetException x) {
                        throw x.getCause();
                    }
                });
        Auftragsbuch rennt = new Auftragsbuch(wettlauf, kasse, treuhand, new Speicherzug(),
                () -> new Auftragswerte(true, 5, 0L, 100L, 14, 0, 3), () -> 0, () -> jetzt);
        Auftrag dienst = rennt.einstellenDienst(GEBER, 800L, "Zaun streichen").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT, rennt.annehmen(NEHMER, dienst.id()).bescheid());
        long vorher = kasse.guthaben(GEBER);
        assertEquals(Auftragsbuch.Bescheid.VERALTET,
                rennt.entferne(TEAM, dienst.id(), "weg").bescheid());
        assertEquals(Auftrag.Zustand.FERTIG, ablage.hole(dienst.id()).orElseThrow().zustand());
        assertEquals(vorher, kasse.guthaben(GEBER));
        assertEquals(800L, treuhand.stand());
        assertEquals(java.util.Set.of(), ablage.nehmerUngelesen());
        assertEquals(List.of(), rennt.ungeleseneFuer(GEBER));
        assertEquals("", ablage.vermerk(dienst.id()));
    }
}
