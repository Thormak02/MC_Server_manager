package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Wappenrolle - Wappen, Farben, Muster und Buch (Bahn A, J6)")
class WappenBahnATest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Instant JETZT = Instant.parse("2026-12-08T20:00:00Z");

    /** Eine Kasse, deren Zahlung zaehlbar ist. */
    private static final class Lage {
        final Goldkasse gold = new Goldkasse(new SpeicherKasse(0L));
        final SpeicherWappen ablage = new SpeicherWappen();
        final AtomicReference<Wappenwerte> werte = new AtomicReference<>(
                new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L));
        final Wappenbuch buch = new Wappenbuch(ablage, gold, werte::get, () -> JETZT);

        Lage gib(UUID wer, long goldmark) {
            gold.gutschreiben(wer, goldmark, Buchungsgrund.WECHSEL_GOLDMARK_HER);
            return this;
        }

        long gebucht(UUID wer) {
            return gold.verlauf(wer, 50).stream()
                    .filter(b -> b.grund() == Buchungsgrund.WAPPEN).count();
        }
    }

    private static Wappen kreuzRand() {
        return Wappen.nurGrund("red").mitZeichen(Bannerform.KREUZ, "yellow")
                .mitZeichen(Bannerform.RAND, "black");
    }

    private static void entwirf(Wappenbuch buch, UUID wer, Wappen w) {
        buch.verwerfen(wer);
        assertEquals(Wappenbuch.Bescheid.ENTWURF, buch.grund(wer, w.grund()));
        for (Wappen.Zeichen z : w.zeichen()) {
            assertEquals(Wappenbuch.Bescheid.ENTWURF,
                    buch.zeichenDazu(wer, z.form().schluessel(), z.farbe()));
        }
    }

    @Test
    @DisplayName("31ka-38 - Normalform und Fingerabdruck: stabil, Reihenfolge ist ein anderes"
            + " Bild")
    void normalform() {
        Wappen w = kreuzRand();
        assertEquals("red|kreuz:yellow,rand:black", w.normalform());
        assertEquals(64, w.fingerabdruck().length());
        assertEquals(w.fingerabdruck(), kreuzRand().fingerabdruck());
        Wappen umgekehrt = Wappen.nurGrund("red").mitZeichen(Bannerform.RAND, "black")
                .mitZeichen(Bannerform.KREUZ, "yellow");
        assertNotEquals(w.fingerabdruck(), umgekehrt.fingerabdruck());
        assertEquals(Optional.of(w), Wappen.aus("red", "kreuz:yellow,rand:black"));
        assertEquals(Optional.empty(), Wappen.aus("red", "kreuz:gold"));
        assertEquals(Optional.empty(), Wappen.aus("red", "stern:yellow"));
        assertEquals(0, w.prunkEbenen(6));
        assertEquals(1, w.prunkEbenen(1));
        assertTrue(w.png(1).length > 0);
    }

    @Test
    @DisplayName("31ka-39 - Bannerform: jede Form hat ein Muster, keines doppelt; 16 Farben")
    void muster() {
        Set<String> gesehen = new HashSet<>();
        for (Bannerform form : Bannerform.values()) {
            assertTrue(form.muster().matches("[a-z_]+"), form + " ohne Muster");
            assertTrue(gesehen.add(form.muster()), form + " doppelt: " + form.muster());
        }
        assertEquals(19, gesehen.size());
        // Die Schraegen und die Mittelstreifen sind die leichten Vertauschungen.
        assertEquals("stripe_middle", Bannerform.BALKEN.muster());
        assertEquals("stripe_center", Bannerform.PFAHL.muster());
        assertEquals("stripe_downright", Bannerform.SCHRAEG_RECHTS.muster());
        assertEquals("stripe_downleft", Bannerform.SCHRAEG_LINKS.muster());
        assertEquals(16, Wappenfarbe.ALLE.size());
        assertEquals(16, new HashSet<>(Wappenfarbe.namen()).size());
        assertEquals(Optional.empty(), Wappenfarbe.zu("gold"));
        assertEquals("#b02e26", Wappenfarbe.zu(" RED ").orElseThrow().hex());
    }

    @Test
    @DisplayName("31ka-40 - Entwurf: ohne Grund kein Zeichen, hoechstens-zeichen deckelt,"
            + " Unbekanntes wird abgewiesen")
    void entwurf() {
        Lage l = new Lage();
        assertEquals(Wappenbuch.Bescheid.KEIN_ENTWURF, l.buch.zeichenDazu(ANNA, "kreuz", "red"));
        assertEquals(Wappenbuch.Bescheid.UNBEKANNT, l.buch.grund(ANNA, "gold"));
        assertEquals(Wappenbuch.Bescheid.ENTWURF, l.buch.grund(ANNA, "blue"));
        assertEquals(Wappenbuch.Bescheid.UNBEKANNT, l.buch.zeichenDazu(ANNA, "stern", "red"));
        for (int i = 0; i < 4; i++) {
            assertEquals(Wappenbuch.Bescheid.ENTWURF, l.buch.zeichenDazu(ANNA, "kreis", "red"));
        }
        assertEquals(Wappenbuch.Bescheid.ZU_VIELE_ZEICHEN,
                l.buch.zeichenDazu(ANNA, "kreis", "red"));
        assertEquals(Wappenbuch.Bescheid.ENTWURF, l.buch.letztesWeg(ANNA));
        assertEquals(3, l.buch.entwurf(ANNA).orElseThrow().zeichen().size());
        l.buch.verwerfen(ANNA);
        assertEquals(Optional.empty(), l.buch.entwurf(ANNA));
    }

    @Test
    @DisplayName("31ka-41 - dasselbe Bild zweimal: der zweite ist BELEGT, nichts gebucht;"
            + " Aendern gibt das alte Bild frei")
    void belegt() {
        Lage l = new Lage().gib(ANNA, 100L).gib(BERT, 100L);
        entwirf(l.buch, ANNA, kreuzRand());
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, l.buch.bieteEintragen(ANNA).bescheid());
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, l.buch.trageEin(ANNA).bescheid());
        assertEquals(75L, l.gold.guthaben(ANNA));
        entwirf(l.buch, BERT, kreuzRand());
        assertEquals(Wappenbuch.Bescheid.BELEGT, l.buch.bieteEintragen(BERT).bescheid());
        assertEquals(0L, l.gebucht(BERT));
        assertEquals(100L, l.gold.guthaben(BERT));
        // Anna aendert: Aenderungspreis, ihr altes Bild wird frei - Bert bekommt es.
        entwirf(l.buch, ANNA, Wappen.nurGrund("green"));
        Wappenbuch.Entscheid angebot = l.buch.bieteEintragen(ANNA);
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, angebot.bescheid());
        assertTrue(angebot.aenderung());
        assertEquals(10L, angebot.preis());
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, l.buch.trageEin(ANNA).bescheid());
        entwirf(l.buch, BERT, kreuzRand());
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, l.buch.bieteEintragen(BERT).bescheid());
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, l.buch.trageEin(BERT).bescheid());
        assertEquals(Optional.of(BERT), l.ablage.traegerVon(kreuzRand().fingerabdruck()));
        // Das eigene Bild noch einmal: nichts zu tun.
        assertEquals(Wappenbuch.Bescheid.UNVERAENDERT, l.buch.bieteEintragen(BERT).bescheid());
    }

    @Test
    @DisplayName("31ka-42 - der Riegel sitzt in der Ablage: auch nach dem Angebot prallt ein"
            + " gleichzeitiges Bild ab, nichts gebucht")
    void riegelInDerAblage() {
        Lage l = new Lage().gib(ANNA, 100L).gib(BERT, 100L);
        entwirf(l.buch, ANNA, kreuzRand());
        entwirf(l.buch, BERT, kreuzRand());
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, l.buch.bieteEintragen(ANNA).bescheid());
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, l.buch.bieteEintragen(BERT).bescheid());
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, l.buch.trageEin(ANNA).bescheid());
        // Bert bestaetigt danach: vorab sieht den Riegel schon - und die Ablage auch.
        assertEquals(Wappenbuch.Bescheid.BELEGT, l.buch.trageEin(BERT).bescheid());
        assertEquals(Wappenablage.Lage.BELEGT, l.ablage.lege(BERT, Wappenablage.ART_SPIELER,
                kreuzRand(), Optional.empty(), JETZT));
        assertEquals(0L, l.gebucht(BERT));
        assertEquals(Optional.empty(), l.ablage.lies(BERT));
    }

    @Test
    @DisplayName("31ka-43 - Prunk, Preisaenderung -> NEUES_ANGEBOT, Steuerschuld, zu wenig"
            + " Goldmark: nichts gebucht, das Angebot bleibt")
    void riegel() {
        Lage l = new Lage().gib(ANNA, 30L);
        Wappen prunk = kreuzRand().mitZeichen(Bannerform.KREIS, "white");
        entwirf(l.buch, ANNA, prunk);
        Wappenbuch.Entscheid angebot = l.buch.bieteEintragen(ANNA);
        assertEquals(30L, angebot.preis(), "25 + 1 Prunkebene * 5");
        // Preis steigt zwischen Angebot und Bestaetigung.
        l.werte.set(new Wappenwerte(true, 26L, 10L, 2, 4, 5L, 1L, 50L, 25L));
        Wappenbuch.Entscheid neu = l.buch.trageEin(ANNA);
        assertEquals(Wappenbuch.Bescheid.NEUES_ANGEBOT, neu.bescheid());
        assertEquals(31L, neu.preis());
        assertEquals(0L, l.gebucht(ANNA));
        // Zu wenig: nichts gebucht, nichts eingetragen, das Angebot steht noch.
        assertEquals(Wappenbuch.Bescheid.ZU_WENIG_GOLDMARK, l.buch.trageEin(ANNA).bescheid());
        assertEquals(Optional.empty(), l.ablage.lies(ANNA));
        l.gib(ANNA, 1L);
        // Steuerschuld sperrt - auch das Banner.
        l.buch.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Wappenbuch.Bescheid.STEUERSCHULD, l.buch.trageEin(ANNA).bescheid());
        assertEquals(0L, l.gebucht(ANNA));
        l.buch.gibSteuersperre(Steuersperre.NIE);
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, l.buch.trageEin(ANNA).bescheid());
        assertEquals(1L, l.gebucht(ANNA));
        assertEquals(Wappenbuch.Bescheid.KEIN_ANGEBOT, l.buch.trageEin(ANNA).bescheid(),
                "das Angebot ist verbraucht - ein zweites Bestaetigen bucht nicht");
        assertEquals(1L, l.gebucht(ANNA));
        l.buch.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Wappenbuch.Bescheid.STEUERSCHULD, l.buch.bieteBanner(ANNA).bescheid());
    }

    @Test
    @DisplayName("31ka-44 - die Kasse sagt doch nein: das Bild wird zurueckgenommen; Banner"
            + " erst nach dem Platz")
    void zuruecknahmeUndBanner() {
        Lage l = new Lage().gib(ANNA, 100L);
        entwirf(l.buch, ANNA, kreuzRand());
        assertEquals(Wappenbuch.Bescheid.KEIN_WAPPEN, l.buch.bieteBanner(ANNA).bescheid());
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, l.buch.bieteEintragen(ANNA).bescheid());
        // Zwischen Guthabenfrage und Abbuchung verschwindet das Geld.
        Kasse leer = new SpeicherKasse(0L);
        Wappenbuch knapp = new Wappenbuch(l.ablage, new Goldkasse(new Kasse() {
            @Override public long guthaben(UUID s) { return ANNA.equals(s) ? 100L : 0L; }
            @Override public boolean eroeffne(UUID s) { return leer.eroeffne(s); }
            @Override public boolean abbuchen(UUID s, long b, Buchungsgrund g) { return false; }
            @Override public void gutschreiben(UUID s, long b, Buchungsgrund g) {
                leer.gutschreiben(s, b, g); }
            @Override public List<Buchung> verlauf(UUID s, int h) { return leer.verlauf(s, h); }
            @Override public long summeSeit(UUID s, Instant a, Buchungsgrund g) {
                return leer.summeSeit(s, a, g); }
        }), l.werte::get, () -> JETZT);
        entwirf(knapp, ANNA, kreuzRand());
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, knapp.bieteEintragen(ANNA).bescheid());
        assertEquals(Wappenbuch.Bescheid.ZU_WENIG_GOLDMARK, knapp.trageEin(ANNA).bescheid());
        assertEquals(Optional.empty(), l.ablage.lies(ANNA), "das Bild ist zurueckgenommen");
        assertEquals(Optional.empty(), l.ablage.traegerVon(kreuzRand().fingerabdruck()));
        // Banner: erst eingetragen, dann Platz vor Geld.
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, l.buch.trageEin(ANNA).bescheid());
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, l.buch.bieteBanner(ANNA).bescheid());
        long vorher = l.gold.guthaben(ANNA);
        assertEquals(Wappenbuch.Bescheid.KEIN_PLATZ, l.buch.banner(ANNA, false).bescheid());
        assertEquals(vorher, l.gold.guthaben(ANNA));
        assertEquals(Wappenbuch.Bescheid.BANNER_BEZAHLT, l.buch.banner(ANNA, true).bescheid());
        assertEquals(vorher - 1L, l.gold.guthaben(ANNA));
        assertEquals(Wappenbuch.Bescheid.KEIN_ANGEBOT, l.buch.banner(ANNA, true).bescheid());
        assertFalse(l.buch.eingetragen(ANNA).isEmpty());
    }

    @Test
    @DisplayName("31ka-45 - Wappen und Buchungsgrund: WAPPEN ist eine Ausgabe im Goldbuch")
    void grund() {
        assertEquals(Buchungsgrund.Buch.GOLDMARK, Buchungsgrund.WAPPEN.buch());
        assertEquals(Buchungsgrund.Richtung.AUSGABE, Buchungsgrund.WAPPEN.richtung());
    }
}
