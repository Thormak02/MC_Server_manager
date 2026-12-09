package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SteuerbuchTest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID BERT = UUID.randomUUID();
    /** Ein Mittwoch. */
    private static final Instant START = Instant.parse("2026-12-02T12:00:00Z");
    private static final Instant DAMALS = Instant.parse("2026-01-01T00:00:00Z");
    private static final Steuerwerte WERTE = new Steuerwerte(1_000L, 1_500L, 0L, 50L, 4);

    private final SpeicherSteuer ablage = new SpeicherSteuer();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Stadtkasse stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
    private final List<Parzelle> bestand = new ArrayList<>();
    private int zellen = 10;
    private long nummer = 1L;

    private Steuerbuch buch(Instant jetzt) {
        return new Steuerbuch(ablage, () -> WERTE, kasse, stadtkasse, () -> bestand,
                stadt -> zellen, new Speicherzug(), () -> ZoneOffset.UTC,
                Clock.fixed(jetzt, ZoneOffset.UTC));
    }

    private void besitz(UUID wer, Art art, Instant erworben) {
        bestand.add(new Parzelle(nummer++, "w", (int) nummer, 0, wer, Set.of(), 0L, erworben,
                art, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV));
    }

    private Parzelle stadt() {
        Parzelle stadt = new Parzelle(nummer++, "s", 0, 0, ANNA, Set.of(), 0L, DAMALS,
                Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV, "Neustadt",
                Parzelle.KEINE_RECHTE, UUID.randomUUID(), Parzelle.KEINE_REGELN,
                Parzelle.NIE_BESUCHT);
        bestand.add(stadt);
        return stadt;
    }

    private void geld(UUID wer, long mark) {
        kasse.eroeffne(wer);
        if (mark > 0L) {
            kasse.gutschreiben(wer, mark, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        }
    }

    @Test
    @DisplayName("Der erste Lauf erhebt nichts rueckwirkend, die Woche danach einmal")
    void ersterLaufUndEinmal() {
        besitz(ANNA, Art.PARZELLE, DAMALS);
        besitz(ANNA, Art.PARZELLE, DAMALS);
        besitz(ANNA, Art.PARZELLE, DAMALS);
        besitz(ANNA, Art.WERDER, DAMALS);
        besitz(ANNA, Art.WOLKE, DAMALS);
        geld(ANNA, 10_000L);
        assertEquals(0, buch(START).schliesseWochen(START).konten());
        assertEquals(10_000L, kasse.guthaben(ANNA));
        Instant montag = Instant.parse("2026-12-07T00:05:00Z");
        Steuerbuch.Abschluss a = buch(montag).schliesseWochen(montag);
        assertEquals(3_500L, a.erhoben(), "2 weitere Felder, eine Insel, Wolke 0");
        assertEquals(6_500L, kasse.guthaben(ANNA));
        assertEquals(0, buch(montag).schliesseWochen(montag).konten(), "nur einmal je Woche");
        assertEquals(6_500L, kasse.guthaben(ANNA));
        assertEquals(3_500L, buch(montag).stand(ANNA).satz());
        assertEquals(LocalDate.parse("2026-12-14"), buch(montag).stand(ANNA).faellig());
    }

    @Test
    @DisplayName("Erste Parzelle frei, Kaufwoche frei")
    void freiheiten() {
        besitz(ANNA, Art.PARZELLE, DAMALS);
        besitz(BERT, Art.PARZELLE, DAMALS);
        besitz(BERT, Art.PARZELLE, Instant.parse("2026-12-03T00:00:00Z"));
        geld(ANNA, 5_000L);
        geld(BERT, 5_000L);
        buch(START).schliesseWochen(START);
        Instant montag = Instant.parse("2026-12-07T00:05:00Z");
        assertEquals(0L, buch(montag).schliesseWochen(montag).erhoben());
        assertEquals(5_000L, kasse.guthaben(ANNA));
        assertEquals(5_000L, kasse.guthaben(BERT));
    }

    @Test
    @DisplayName("Ohne Deckung laeuft Schuld auf, sperrt Neukaeufe und wird beglichen")
    void schuldUndSperre() {
        besitz(BERT, Art.PARZELLE, DAMALS);
        besitz(BERT, Art.WERDER, DAMALS);
        geld(BERT, 400L);
        buch(START).schliesseWochen(START);
        Instant montag = Instant.parse("2026-12-07T00:05:00Z");
        Steuerbuch steuer = buch(montag);
        steuer.schliesseWochen(montag);
        assertEquals(0L, kasse.guthaben(BERT));
        assertEquals(1_100L, steuer.schuld(BERT));
        assertTrue(steuer.gesperrt(BERT));
        assertFalse(steuer.gesperrt(ANNA));
        kasse.gutschreiben(BERT, 5_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        Steuerbuch.Zahlung z = steuer.zahle(BERT);
        assertEquals(1_100L, z.gezahlt());
        assertEquals(0L, z.rest());
        assertFalse(steuer.gesperrt(BERT));
        assertEquals(3_900L, kasse.guthaben(BERT));
    }

    @Test
    @DisplayName("Die Stadt zahlt je belegter Zelle aus der Stadtkasse, sonst Stadtschuld")
    void stadtsteuer() {
        Parzelle stadt = stadt();
        stadtkasse.eroeffne(stadt);
        stadtkasse.einzahlen(stadt, 300L, Buchungsgrund.STADTKASSE_GEBUEHR);
        geld(ANNA, 10_000L);
        buch(START).schliesseWochen(START);
        Instant montag = Instant.parse("2026-12-07T00:05:00Z");
        Steuerbuch steuer = buch(montag);
        steuer.schliesseWochen(montag);
        assertEquals(0L, stadtkasse.stand(stadt));
        assertEquals(10_000L, kasse.guthaben(ANNA), "der Gruender zahlt nicht fuer die Stadt");
        assertTrue(steuer.stadtGesperrt(stadt));
        assertFalse(steuer.gesperrt(ANNA));
    }

    @Test
    @DisplayName("Verpasste Wochen werden nachgeholt, hoechstens nachholwochen")
    void nachholen() {
        besitz(ANNA, Art.PARZELLE, DAMALS);
        besitz(ANNA, Art.PARZELLE, DAMALS);
        geld(ANNA, 100_000L);
        buch(START).schliesseWochen(START);
        Instant spaeter = Instant.parse("2027-02-01T00:05:00Z");
        assertEquals(4_000L, buch(spaeter).schliesseWochen(spaeter).erhoben());
    }

    @Test
    @DisplayName("Verfallener Besitz wird nicht besteuert, derselbe aktive schon")
    void verfallenFrei() {
        besitz(ANNA, Art.PARZELLE, DAMALS);
        besitz(ANNA, Art.WERDER, DAMALS);
        besitz(BERT, Art.PARZELLE, DAMALS);
        Parzelle insel = bestand.get(2 - 1);
        Parzelle verfallen = insel.mitZustand(Zustand.VERFALLEN);
        bestand.add(new Parzelle(nummer++, "w", 99, 0, BERT, Set.of(), 0L, DAMALS,
                Art.WERDER, Parzelle.KEIN_ELTERNTEIL, Zustand.VERFALLEN));
        geld(ANNA, 10_000L);
        geld(BERT, 10_000L);
        buch(START).schliesseWochen(START);
        Instant montag = Instant.parse("2026-12-07T00:05:00Z");
        Steuerbuch steuer = buch(montag);
        steuer.schliesseWochen(montag);
        assertEquals(8_500L, kasse.guthaben(ANNA), "aktive Insel kostet 1500");
        assertEquals(10_000L, kasse.guthaben(BERT), "dieselbe Insel verfallen kostet nichts");
        assertEquals(0L, steuer.stand(BERT).satz());
        assertEquals(1_500L, steuer.stand(ANNA).satz());
        assertTrue(Steuerbuch.steuerbar(insel));
        assertFalse(Steuerbuch.steuerbar(verfallen));
    }

    @Test
    @DisplayName("Der Stand nennt jede Art einzeln und die eigenen Staedte, keine fremden")
    void standJeArt() {
        besitz(ANNA, Art.PARZELLE, DAMALS);
        besitz(ANNA, Art.PARZELLE, DAMALS);
        besitz(ANNA, Art.PARZELLE, DAMALS);
        besitz(ANNA, Art.WERDER, DAMALS);
        besitz(ANNA, Art.WOLKE, DAMALS);
        Parzelle stadt = stadt();
        zellen = 4;
        Steuerbuch.Stand stand = buch(START).stand(ANNA);
        assertEquals(3, stand.felder());
        assertEquals(1, stand.inseln());
        assertEquals(1, stand.wolken());
        assertEquals(2_000L, stand.satzFelder(), "das erste Feld ist frei");
        assertEquals(1_500L, stand.satzInseln());
        assertEquals(0L, stand.satzWolken());
        assertEquals(3_500L, stand.satz());
        assertEquals(LocalDate.parse("2026-12-07"), stand.faellig());
        assertEquals(1, stand.staedte().size());
        assertEquals(stadt, stand.staedte().get(0).stadt());
        assertEquals(4, stand.staedte().get(0).zellen());
        assertEquals(200L, stand.staedte().get(0).satz());
        assertTrue(buch(START).stand(BERT).staedte().isEmpty(), "fremde Stadt");
    }

    @Test
    @DisplayName("/steuer zahlen: eigene Schuld und Stadtschuld in einem Zug, Sperren fallen sofort")
    void begleicheAuchDieStadt() {
        besitz(ANNA, Art.PARZELLE, DAMALS);
        besitz(ANNA, Art.WERDER, DAMALS);
        Parzelle stadt = stadt();
        stadtkasse.eroeffne(stadt);
        geld(ANNA, 0L);
        geld(BERT, 0L);
        buch(START).schliesseWochen(START);
        Instant montag = Instant.parse("2026-12-07T00:05:00Z");
        Steuerbuch steuer = buch(montag);
        steuer.schliesseWochen(montag);
        assertEquals(1_500L, steuer.schuld(ANNA));
        assertTrue(steuer.gesperrt(ANNA));
        assertTrue(steuer.stadtGesperrt(stadt));
        assertEquals(500L, steuer.stand(ANNA).staedte().get(0).schuld());

        kasse.gutschreiben(ANNA, 600L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        stadtkasse.einzahlen(stadt, 500L, Buchungsgrund.STADTKASSE_GEBUEHR);
        Steuerbuch.Begleichung b = steuer.begleiche(ANNA);
        assertEquals(600L, b.eigene().gezahlt());
        assertEquals(900L, b.eigene().rest());
        assertEquals(1, b.staedte().size());
        assertEquals(500L, b.staedte().get(0).gezahlt());
        assertEquals(0L, b.staedte().get(0).rest());
        assertEquals(0L, kasse.guthaben(ANNA));
        assertEquals(0L, stadtkasse.stand(stadt));
        assertTrue(steuer.gesperrt(ANNA), "Rest bleibt, Sperre bleibt");
        assertFalse(steuer.stadtGesperrt(stadt), "die Stadt ist sofort frei");

        Steuerbuch.Begleichung leer = steuer.begleiche(ANNA);
        assertEquals(0L, leer.eigene().gezahlt());
        assertEquals(900L, leer.eigene().rest());
        assertTrue(leer.staedte().isEmpty(), "eine Stadt ohne Schuld taucht nicht auf");

        Steuerbuch.Begleichung bert = steuer.begleiche(BERT);
        assertTrue(bert.nichtsOffen());
        assertTrue(kasse.verlauf(BERT, 10).stream()
                .noneMatch(x -> x.grund() == Buchungsgrund.GRUNDSTEUER), "keine Buchung");
    }

    @Test
    @DisplayName("/steuer zahlen bei leerer Stadtkasse: die Schuld bleibt, die fremde Stadt auch")
    void begleicheLeereStadtkasse() {
        Parzelle stadt = stadt();
        stadtkasse.eroeffne(stadt);
        Parzelle fremd = new Parzelle(nummer++, "s", 5, 0, BERT, Set.of(), 0L, DAMALS,
                Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV, "Bertheim",
                Parzelle.KEINE_RECHTE, UUID.randomUUID(), Parzelle.KEINE_REGELN,
                Parzelle.NIE_BESUCHT);
        bestand.add(fremd);
        stadtkasse.eroeffne(fremd);
        geld(ANNA, 10_000L);
        buch(START).schliesseWochen(START);
        Instant montag = Instant.parse("2026-12-07T00:05:00Z");
        Steuerbuch steuer = buch(montag);
        steuer.schliesseWochen(montag);
        stadtkasse.einzahlen(fremd, 9_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
        Steuerbuch.Begleichung b = steuer.begleiche(ANNA);
        assertEquals(0L, b.eigene().gezahlt());
        assertEquals(1, b.staedte().size());
        assertEquals(0L, b.staedte().get(0).gezahlt());
        assertEquals(500L, b.staedte().get(0).rest());
        assertEquals(10_000L, kasse.guthaben(ANNA), "der Besitzer zahlt nicht fuer die Stadt");
        assertTrue(steuer.stadtGesperrt(stadt));
        assertTrue(steuer.stadtGesperrt(fremd), "fremde Stadt bleibt unberuehrt");
        assertEquals(9_000L, stadtkasse.stand(fremd));
    }

    @Test
    @DisplayName("Raeumen: alte Kontozeilen gehen, die Zeilen des Laufs bleiben")
    void raeumenBehaeltDenLauf() {
        SpeicherSteuer ablage = new SpeicherSteuer();
        java.time.LocalDate alt = java.time.LocalDate.parse("2026-10-05");
        java.time.LocalDate neu = java.time.LocalDate.parse("2026-11-30");
        UUID konto = UUID.randomUUID();
        java.time.Instant jetzt = java.time.Instant.parse("2026-12-01T10:00:00Z");
        ablage.merkeWoche(alt, Steuerablage.LAUF, 0L, jetzt);
        ablage.merkeWoche(alt, konto, 100L, jetzt);
        ablage.merkeWoche(neu, konto, 100L, jetzt);

        assertEquals(1, ablage.raeumeWochen(neu.minusWeeks(4)));

        assertFalse(ablage.wocheErhoben(alt, konto), "die alte Kontozeile ist weg");
        assertTrue(ablage.wocheErhoben(neu, konto), "die neue bleibt");
        assertTrue(ablage.wocheErhoben(alt, Steuerablage.LAUF), "die Laufzeile bleibt");
        assertEquals(java.util.Optional.of(alt), ablage.ersteLaufwoche());
    }
}
