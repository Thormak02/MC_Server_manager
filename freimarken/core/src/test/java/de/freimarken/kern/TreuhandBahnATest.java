package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Treuhand - Konto, Gruende und Ausnahme im Bericht (Bahn A, A8)")
class TreuhandBahnATest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final LocalDate SONNTAG = LocalDate.of(2026, 12, 13);
    private static final UUID ANNA = new UUID(0L, 1L);

    private static Instant am(int tag, int stunde) {
        return LocalDateTime.of(2026, 12, 1, 0, 0).plusDays(tag - 1L).plusHours(stunde)
                .atZone(BERLIN).toInstant();
    }

    @Test
    @DisplayName("31ka-65 - Treuhand nur auf einer Kasse ohne Startguthaben; ihr Stand ist genau"
            + " das Eingezahlte")
    void ohneStartguthaben() {
        var fehler = assertThrows(IllegalArgumentException.class,
                () -> new Treuhand(new SpeicherKasse(50_000L)));
        assertTrue(fehler.getMessage().contains("50000"), fehler.getMessage());

        SpeicherKasse kasse = new SpeicherKasse(0L);
        Treuhand treuhand = new Treuhand(kasse);
        assertEquals(0L, treuhand.stand());
        treuhand.einzahlen(300L, Buchungsgrund.TREUHAND_EINGANG);
        assertEquals(300L, treuhand.stand());
        assertTrue(treuhand.abbuchen(100L, Buchungsgrund.TREUHAND_AUSGANG));
        assertFalse(treuhand.abbuchen(201L, Buchungsgrund.TREUHAND_AUSGANG));
        assertEquals(200L, treuhand.stand());
        assertEquals(200L, kasse.guthaben(Treuhand.KONTO));
        assertEquals(Buchungsgrund.TREUHAND_AUSGANG, treuhand.verlauf(1).getFirst().grund());
    }

    @Test
    @DisplayName("31ka-66 - auf dem Treuhandkonto nur Treuhandgruende; ein fremder Grund bucht"
            + " nichts")
    void nurTreuhandgruende() {
        Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
        treuhand.einzahlen(50L, Buchungsgrund.TREUHAND_EINGANG);
        assertThrows(IllegalArgumentException.class,
                () -> treuhand.einzahlen(10L, Buchungsgrund.AUFTRAG_BELOHNUNG));
        assertThrows(IllegalArgumentException.class,
                () -> treuhand.abbuchen(10L, Buchungsgrund.AUFTRAG_HINTERLEGT));
        assertThrows(IllegalArgumentException.class, () -> treuhand.einzahlen(10L, null));
        assertEquals(50L, treuhand.stand());
        assertEquals(1, treuhand.verlauf(10).stream()
                .filter(b -> b.grund() != Buchungsgrund.EROEFFNUNG).count());
    }

    @Test
    @DisplayName("31ka-67 - die sechs Auftragsgruende: Markbuch, Richtung, Gruppe, Schluessel")
    void sechsGruende() {
        Map<Buchungsgrund, String> erwartet = Map.of(
                Buchungsgrund.AUFTRAG_HINTERLEGT, "auftrag_hinterlegt AUSGABE umlauf",
                Buchungsgrund.AUFTRAG_BELOHNUNG, "auftrag_belohnung EINNAHME umlauf",
                Buchungsgrund.AUFTRAG_ERSTATTET, "auftrag_erstattet EINNAHME umlauf",
                Buchungsgrund.AUFTRAG_GEBUEHR, "auftrag_gebuehr AUSGABE handel",
                Buchungsgrund.TREUHAND_EINGANG, "treuhand_eingang EINNAHME treuhand",
                Buchungsgrund.TREUHAND_AUSGANG, "treuhand_ausgang AUSGABE treuhand");
        erwartet.forEach((grund, zeile) -> {
            assertEquals(zeile, grund.schluessel() + " " + grund.richtung() + " "
                    + grund.gruppe().schluessel());
            assertEquals(Buchungsgrund.Buch.MARK, grund.buch(), grund.toString());
            assertEquals(grund, Buchungsgrund.ausSchluessel(grund.schluessel()));
        });
        assertFalse(Wirtschaftsgruppe.TREUHAND.schuetzt());
    }

    @Test
    @DisplayName("31ka-68 - die Geldmenge kennt das Treuhandkonto nicht: weder seinen Stand noch"
            + " seine spaeteren Buchungen")
    void geldmengeOhneTreuhand() {
        SpeicherBericht bericht = new SpeicherBericht();
        long id = bericht.buche(ANNA, am(7, 1), "eroeffnung", 1_000L);
        // NACH id: der Gruppenfilter muss die Treuhandzeile aus "seither" nehmen.
        bericht.buche(ANNA, am(7, 2), "auftrag_hinterlegt", -300L);
        bericht.buche(Treuhand.KONTO, am(7, 2), "treuhand_eingang", 300L);

        assertEquals(1_000L, bericht.geldmengeNach(id));
        assertEquals(700L, bericht.geldmengeNach(Long.MAX_VALUE));
    }

    @Test
    @DisplayName("31ka-69 - der Wochenabschluss hat keine Gruppe treuhand und nichts ungebucht")
    void wocheOhneTreuhand() {
        SpeicherBericht bericht = new SpeicherBericht();
        List<Berichtsbuch.Abschluss> gemeldet = new ArrayList<>();
        Berichtsbuch buch = new Berichtsbuch(bericht, gemeldet::add);
        bericht.buche(ANNA, am(7, 1), "eroeffnung", 1_000L);
        buch.takt(am(7, 9), BERLIN, 3);
        assertEquals(List.of(), gemeldet);

        // Drei Geber, und drei mit Lohn: Ohne eine schuetzende Gruppe mit genug Konten bliebe
        // die Woche offen (der Rest unter SONSTIGES verriete sonst ein Konto).
        for (long geber = 1L; geber <= 3L; geber++) {
            bericht.buche(new UUID(0L, geber), am(8, 1), "auftrag_hinterlegt", -100L);
            bericht.buche(Treuhand.KONTO, am(8, 1), "treuhand_eingang", 100L);
            bericht.buche(new UUID(0L, geber), am(8, 2), "beruf_verdienst", geber * 100L);
        }
        buch.takt(am(14, 1), BERLIN, 3);

        Berichtsbuch.Abschluss abschluss = Optional.ofNullable(
                gemeldet.isEmpty() ? null : gemeldet.getFirst()).orElseThrow();
        assertEquals(0L, abschluss.ungebucht(), () -> bericht.gruppen(SONNTAG).toString());
        assertFalse(bericht.gruppen(SONNTAG).containsKey(Wirtschaftsgruppe.TREUHAND),
                () -> bericht.gruppen(SONNTAG).toString());
    }
}
