package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherWappen;
import de.freimarken.kern.Wappen;
import de.freimarken.kern.Wappenablage;
import de.freimarken.kern.Wappenbuch;
import de.freimarken.kern.Wappenwerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Wartesperre nach einem ungewissen Banner [09.12.2026, A20]: der Weg des Spiels ueber
 * {@link Wappenmenue#seite} - Knopf, Ja-Seite und Tat fragen die {@link Wappensperre}.
 */
@DisplayName("Wappenrolle - Wartesperre nach ungewissem Banner (Bahn A)")
class WappenSperreBahnATest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Instant JETZT = Instant.parse("2026-12-09T20:00:00Z");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    /** Eigene Zahlen, nicht die Vorgabe - das Banner kostet 3 Goldmark. */
    private static final Wappenwerte WERTE =
            new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 3L, 50L, 25L, 7L);
    private static final String JA = Wappenmenue.BANNER_JA + "3";

    /** Die Uhr der Wartesperre, in Millisekunden. */
    private long jetzt = 5_000_000L;
    /** Ob die Goldmark-Kasse beim Abbuchen ungewiss wirft. */
    private boolean goldWirft;
    /** Je Abbuchungsversuch eine Zeile - geschrieben VOR dem Aufruf. */
    private final List<String> versuche = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    private final List<String> gesagt = new ArrayList<>();
    private final List<String> texte = new ArrayList<>();
    private final List<Wappen> gegeben = new ArrayList<>();
    private SpeicherWappen ablage;
    private Goldkasse gold;
    private Wappenbuch buch;
    private Wappenmenue menue;

    @BeforeEach
    void frisch() {
        ablage = new SpeicherWappen();
        gold = new Goldkasse(SchmiedWappenBahnATest.kasse(new SpeicherKasse(0L),
                () -> goldWirft, versuche));
        buch = new Wappenbuch(ablage, gold, () -> WERTE, () -> JETZT);
        menue = new Wappenmenue(buch, () -> WERTE, b -> b + " GM", SPRACHE::wort,
                new Wappenbanner<>(k -> k), protokoll::add,
                new Wappensperre(() -> jetzt, protokoll::add));
    }

    private Menuetafel seite(UUID wer, String seite) {
        return menue.seite(wer, "Wappenmeister Hartmut", seite, () -> true, () -> true,
                gegeben::add, (satz, einsatz) -> {
                    gesagt.add(satz.pfad());
                    texte.add(Sprachprobe.nurText(Component.join(JoinConfiguration.newlines(),
                            SPRACHE.bau(satz, 1L, einsatz))));
                });
    }

    /** Ein eingetragenes Wappen (je Spieler ein eigener Grund) und 20 Goldmark. */
    private void traegt(UUID wer) {
        ablage.lege(wer, Wappenablage.ART_SPIELER,
                Wappen.nurGrund(wer.equals(ANNA) ? "red" : "blue")
                        .mitZeichen(Bannerform.KREUZ, "yellow"),
                ablage.lies(wer), JETZT);
        gold.gutschreiben(wer, 20L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
    }

    private long gebucht(UUID wer) {
        return gold.verlauf(wer, 50).stream()
                .filter(b -> b.grund() == Buchungsgrund.WAPPEN).count();
    }

    /** Anna kauft ein Banner, und die Kasse wirft ungewiss. */
    private void ungewissesBanner() {
        traegt(ANNA);
        goldWirft = true;
        assertNotNull(seite(ANNA, Wappenmenue.BANNER), "die Ja-Seite");
        assertNull(seite(ANNA, JA));
        assertEquals(List.of("wappen.absage.zahlung-ungewiss"), gesagt);
        assertTrue(texte.get(0).contains("vielleicht gebucht"), texte.toString());
        assertEquals(1, versuche.size(), versuche.toString());
        goldWirft = false;
        gesagt.clear();
        texte.clear();
    }

    @Test
    @DisplayName("31kc-48 - ungewisses Banner: EINE Protokollzeile; danach sagt der Knopf"
            + " wappen.warte mit Sekunden, kein neues Angebot, keine Abbuchung; Bert frei;"
            + " Entwurfseiten offen; nach Ablauf genau eine Buchung")
    void knopfWartet() {
        ungewissesBanner();
        assertEquals(1, protokoll.size(), protokoll.toString());
        String zeile = protokoll.get(0);
        assertTrue(zeile.contains("Banner 3 GM") && zeile.contains(ANNA.toString())
                && zeile.contains("(Ungewiss)") && zeile.contains("60 s gesperrt"), zeile);

        assertNull(seite(ANNA, Wappenmenue.BANNER));
        assertEquals(List.of("wappen.warte"), gesagt);
        assertTrue(texte.get(0).contains("in 60 Sek.")
                && texte.get(0).contains("/mark muenzhaus verlauf"), texte.toString());
        assertTrue(buch.bannerAngebot(ANNA).isEmpty(), "kein neues Angebot");
        assertEquals(1, versuche.size(), versuche.toString());

        // Aufgerundet: 999 ms Rest sind noch 1 Sekunde.
        jetzt += 59_001L;
        texte.clear();
        assertNull(seite(ANNA, Wappenmenue.BANNER));
        assertTrue(texte.get(0).contains("in 1 Sek."), texte.toString());

        // Die Seiten ohne Zahlung bleiben offen.
        assertNotNull(seite(ANNA, Wappenmenue.START));
        assertNotNull(seite(ANNA, Wappenmenue.GRUND));
        assertNotNull(seite(ANNA, Wappenmenue.GRUND_SETZEN + "blue"));

        // Bert wartet nicht.
        traegt(BERT);
        gesagt.clear();
        assertNotNull(seite(BERT, Wappenmenue.BANNER));
        assertNotNull(seite(BERT, JA), "bezahlt zeichnet die Startseite");
        assertEquals(List.of("wappen.banner-bezahlt"), gesagt);
        assertEquals(1L, gebucht(BERT));

        // Nach Ablauf: genau eine Buchung, ein Banner.
        jetzt += 1_000L;
        gesagt.clear();
        assertNotNull(seite(ANNA, Wappenmenue.BANNER));
        assertNotNull(seite(ANNA, JA), "bezahlt zeichnet die Startseite");
        assertEquals(List.of("wappen.banner-bezahlt"), gesagt);
        assertEquals(1L, gebucht(ANNA));
        assertEquals(2, gegeben.size(), "Bert und Anna je ein Banner");
        assertEquals(1, protokoll.size(), protokoll.toString());
    }

    @Test
    @DisplayName("31kc-49 - die Tat wartet auch: ein noch gemerktes Banner-Angebot bucht"
            + " waehrend der Sperre nicht, sagt wappen.warte und bleibt stehen")
    void tatWartet() {
        ungewissesBanner();
        // DER ZUSTAND, in dem nur der Riegel an der Tat greift: ein gemerktes Angebot
        // (eine Ja-Seite von vorher). Ohne ihn sagte buch.banner nur KEIN_ANGEBOT.
        assertEquals(Wappenbuch.Bescheid.ANGEBOT, buch.bieteBanner(ANNA).bescheid());
        assertNull(seite(ANNA, JA));
        assertEquals(List.of("wappen.warte"), gesagt);
        assertEquals(1, versuche.size(), versuche.toString());
        assertEquals(List.of(), gegeben);
        assertEquals(3L, buch.bannerAngebot(ANNA).orElseThrow(), "das Angebot bleibt");
    }

    @Test
    @DisplayName("31kc-50 - ungewisses Eintragen: der zweite Klick bucht nicht (das Bild liegt"
            + " schon beim Spieler - unveraendert), darum keine Sperre am Eintragen")
    void eintragenZweimal() {
        gold.gutschreiben(ANNA, 100L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        seite(ANNA, Wappenmenue.GRUND_SETZEN + "red");
        Menuetafel ja = seite(ANNA, Wappenmenue.EINTRAGEN);
        String jaSeite = ja.eintraege().stream()
                .map(Menuetafel.Eintrag::ziel)
                .filter(z -> z instanceof Menuetafel.Ziel.Seite s
                        && s.name().startsWith(Wappenmenue.EINTRAGEN_JA))
                .map(z -> ((Menuetafel.Ziel.Seite) z).name())
                .findFirst().orElseThrow();
        goldWirft = true;
        assertNull(seite(ANNA, jaSeite));
        assertEquals(List.of("wappen.absage.zahlung-ungewiss"), gesagt);
        assertEquals(1, versuche.size(), versuche.toString());
        goldWirft = false;
        gesagt.clear();
        assertNull(seite(ANNA, Wappenmenue.EINTRAGEN));
        assertEquals(List.of("wappen.absage.unveraendert"), gesagt);
        assertEquals(1, versuche.size(), versuche.toString());
    }
}
