package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Buendniskasse [11.12.2026, C40]: einzahlen aus der Stadtkasse oder privat, auszahlen nur
 * durch die Fuehrung in eine Mitgliedsstadtkasse, Verteilung bei der Aufloesung.
 */
@DisplayName("Buendniskasse (Bahn C, C40)")
class BuendniskasseBahnCTest {

    static final UUID ANNA = new UUID(4L, 1L);
    static final UUID BERT = new UUID(4L, 2L);
    static final UUID CARL = new UUID(4L, 3L);
    static final UUID FREMD = new UUID(4L, 9L);
    static final Instant START = Instant.parse("2026-12-11T12:00:00Z");

    static Parzelle stadt(long id, UUID besitzer, String name) {
        return new Parzelle(id, "freistadt", (int) id * 3, 0, besitzer, Set.of(), 0L, START,
                Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV, name,
                Parzelle.KEINE_RECHTE, new UUID(8L, id), Parzelle.KEINE_REGELN,
                Parzelle.NIE_BESUCHT);
    }

    final Parzelle nord = stadt(1L, ANNA, "Nordheim");
    final Parzelle sued = stadt(2L, BERT, "Suedheim");
    final Parzelle ost = stadt(3L, CARL, "Osthafen");

    final SpeicherBuendnisse ablage = new SpeicherBuendnisse();
    final SpeicherKasse kasse = new SpeicherKasse(100_000L);
    final Stadtkasse stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
    final Buendniskasse buendniskasse = new Buendniskasse(stadtkasse,
            konto -> java.util.stream.Stream.of(nord, sued, ost)
                    .filter(s -> s.kasse().equals(konto)).findFirst());
    final AtomicLong tick = new AtomicLong();
    /** Laeuft VOR der Tat im Zug - so laesst sich "zwischen Lesen und Zug" herstellen. */
    final AtomicReference<Runnable> imZugVorher = new AtomicReference<>(() -> { });
    final Speicherzug speicherzug = new Speicherzug();
    final Zug zug = new Zug() {
        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            return speicherzug.fuehreAus(() -> {
                imZugVorher.getAndSet(() -> { }).run();
                return tat.get();
            });
        }
    };
    final Buendnisbuch buch = new Buendnisbuch(ablage, kasse, zug,
            () -> new Buendniswerte(true, 5_000L, 1_000L, 3, 24, 5, 30),
            () -> START.plusMillis(tick.incrementAndGet()));

    {
        buch.gibKasse(buendniskasse);
    }

    private UUID hanse() {
        assertEquals(Buendnisbuch.Bescheid.GEGRUENDET,
                buch.gruende(nord, ANNA, "Hanse").bescheid());
        for (Parzelle neue : List.of(sued, ost)) {
            assertEquals(Buendnisbuch.Bescheid.EINGELADEN,
                    buch.ladeEin(nord, ANNA, neue).bescheid());
            assertEquals(Buendnisbuch.Bescheid.BEIGETRETEN,
                    buch.nimmAn(neue, neue.eigentuemer(), null).bescheid());
        }
        return ablage.vonStadt(nord.kasse()).orElseThrow().buendnis();
    }

    private void fuelle(Parzelle stadt, long betrag) {
        stadtkasse.einzahlen(stadt, betrag, Buchungsgrund.STADTKASSE_GEBUEHR);
    }

    private Buendnisbuch.Bescheid ein(Parzelle stadt, UUID wer, long betrag, boolean ausKasse) {
        return buch.zahleEin(stadt, wer, betrag, ausKasse).bescheid();
    }

    private long eingezahlt(Parzelle stadt) {
        return ablage.vonStadt(stadt.kasse()).orElseThrow().eingezahlt();
    }

    private static Steuersperre sperre(boolean spieler, boolean stadt) {
        return new Steuersperre() {
            @Override
            public boolean gesperrt(UUID wer) {
                return spieler;
            }

            @Override
            public boolean stadtGesperrt(Parzelle s) {
                return stadt;
            }
        };
    }

    @Test
    @DisplayName("40c-1 Einzahlen aus der Stadtkasse: nur der Besitzer, zwei Buchungszeilen,"
            + " zaehlt als Einzahlung der Stadt; reicht nicht, kein Buendnis: nichts gebucht")
    void ausStadtkasse() {
        assertEquals(Buendnisbuch.Bescheid.KEIN_BUENDNIS, ein(nord, ANNA, 10L, true));
        UUID kennung = hanse();
        fuelle(sued, 3_000L);
        assertEquals(Buendnisbuch.Bescheid.NICHT_BESITZER, ein(sued, ANNA, 1_000L, true));
        assertEquals(Buendnisbuch.Bescheid.BETRAG_UNGUELTIG, ein(sued, BERT, 0L, true));
        assertEquals(Buendnisbuch.Bescheid.KASSE_REICHT_NICHT, ein(sued, BERT, 3_001L, true));
        assertEquals(3_000L, stadtkasse.stand(sued));
        assertEquals(0L, buch.kassenstand(kennung));
        assertEquals(0L, eingezahlt(sued));

        Buendnisbuch.Entscheid e = buch.zahleEin(sued, BERT, 1_200L, true);
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, e.bescheid());
        assertEquals(1_200L, e.kosten());
        assertEquals(1_800L, stadtkasse.stand(sued));
        assertEquals(1_200L, buch.kassenstand(kennung));
        assertEquals(1_200L, eingezahlt(sued));
        assertEquals(100_000L, kasse.guthaben(BERT), "das Konto des Besitzers bleibt");
        assertEquals(Buchungsgrund.STADTKASSE_AN_BUENDNIS,
                stadtkasse.verlauf(sued, 1).get(0).grund());
        assertEquals(Buchungsgrund.BUENDNISKASSE_EINGANG,
                buendniskasseVerlauf(kennung).grund());
    }

    private Buchung buendniskasseVerlauf(UUID kennung) {
        return stadtkasse.kasseFuerBuendnis().verlauf(kennung, 1).get(0);
    }

    @Test
    @DisplayName("40c-2 Privat einzahlen: jeder, der dort steht; ZU_WENIG_GELD bucht nichts;"
            + " zaehlt fuer die Stadt, in der er steht")
    void privat() {
        UUID kennung = hanse();
        assertEquals(Buendnisbuch.Bescheid.ZU_WENIG_GELD, ein(ost, FREMD, 100_001L, false));
        assertEquals(100_000L, kasse.guthaben(FREMD));
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, ein(ost, FREMD, 700L, false));
        assertEquals(99_300L, kasse.guthaben(FREMD));
        assertEquals(700L, buch.kassenstand(kennung));
        assertEquals(700L, eingezahlt(ost));
        assertEquals(0L, stadtkasse.stand(ost));
        assertEquals(Buchungsgrund.BUENDNIS_SPENDE, kasse.verlauf(FREMD, 1).get(0).grund());
    }

    @Test
    @DisplayName("40c-3 Steuersperre: aus der Stadtkasse sperrt die Schuld der STADT, privat die"
            + " des SPIELERS - je nur diese")
    void steuersperre() {
        UUID kennung = hanse();
        fuelle(nord, 5_000L);
        buch.gibSteuersperre(sperre(false, true));
        assertEquals(Buendnisbuch.Bescheid.STEUERSPERRE, ein(nord, ANNA, 100L, true));
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, ein(nord, ANNA, 100L, false));
        buch.gibSteuersperre(sperre(true, false));
        assertEquals(Buendnisbuch.Bescheid.STEUERSPERRE, ein(nord, ANNA, 100L, false));
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, ein(nord, ANNA, 100L, true));
        assertEquals(200L, buch.kassenstand(kennung));
        assertEquals(4_900L, stadtkasse.stand(nord));
        assertEquals(100_000L - 5_000L - 100L, kasse.guthaben(ANNA), "Gruendung + privat");
    }

    @Test
    @DisplayName("40c-4 Auszahlen: nur die Fuehrung, nur in eine Mitgliedsstadtkasse, nie mehr"
            + " als da ist; zweimal derselbe Betrag geht nur einmal")
    void auszahlen() {
        UUID kennung = hanse();
        Parzelle draussen = stadt(7L, FREMD, "Draussen");
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, ein(nord, ANNA, 1_000L, false));
        assertEquals(Buendnisbuch.Bescheid.NICHT_FUEHRUNG,
                buch.zahleAus(sued, BERT, sued, 100L).bescheid());
        assertEquals(Buendnisbuch.Bescheid.NICHT_BESITZER,
                buch.zahleAus(nord, BERT, sued, 100L).bescheid());
        assertEquals(Buendnisbuch.Bescheid.NICHT_MITGLIED,
                buch.zahleAus(nord, ANNA, draussen, 100L).bescheid());
        assertEquals(Buendnisbuch.Bescheid.KASSE_REICHT_NICHT,
                buch.zahleAus(nord, ANNA, sued, 1_001L).bescheid());
        assertEquals(1_000L, buch.kassenstand(kennung));
        assertEquals(Buendnisbuch.Bescheid.AUSGEZAHLT,
                buch.zahleAus(nord, ANNA, sued, 1_000L).bescheid());
        assertEquals(Buendnisbuch.Bescheid.KASSE_REICHT_NICHT,
                buch.zahleAus(nord, ANNA, sued, 1_000L).bescheid());
        assertEquals(1_000L, stadtkasse.stand(sued));
        assertEquals(0L, buch.kassenstand(kennung));
        assertEquals(100_000L, kasse.guthaben(BERT), "nie auf ein Spielerkonto");
        assertEquals(Buchungsgrund.STADTKASSE_VON_BUENDNIS,
                stadtkasse.verlauf(sued, 1).get(0).grund());
        assertEquals(Buchungsgrund.BUENDNISKASSE_AUSGANG, buendniskasseVerlauf(kennung).grund());
    }

    @Test
    @DisplayName("40c-5 Im Zug noch einmal gefragt: Austritt bzw. Fuehrungswechsel zwischen Lesen"
            + " und Zug buchen nichts")
    void imZugGeprueft() {
        UUID kennung = hanse();
        fuelle(ost, 500L);
        imZugVorher.set(() -> ablage.trageAus(ost.kasse()));
        assertEquals(Buendnisbuch.Bescheid.KEIN_BUENDNIS, ein(ost, CARL, 500L, true));
        assertEquals(500L, stadtkasse.stand(ost));
        assertEquals(0L, buch.kassenstand(kennung));

        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, ein(nord, ANNA, 300L, false));
        imZugVorher.set(() -> ablage.setzeFuehrung(kennung, sued.kasse()));
        assertEquals(Buendnisbuch.Bescheid.NICHT_FUEHRUNG,
                buch.zahleAus(nord, ANNA, nord, 300L).bescheid());
        assertEquals(300L, buch.kassenstand(kennung));
    }

    @Test
    @DisplayName("40c-6 Die Regel der Verteilung: anteilig nach Einzahlung, abgerundet, Rest an"
            + " die Fuehrung; ohne Einzahlung zu gleichen Teilen; Summe genau der Stand")
    void anteile() {
        UUID b = new UUID(5L, 5L);
        UUID x = new UUID(6L, 1L);
        UUID y = new UUID(6L, 2L);
        UUID z = new UUID(6L, 3L);
        List<Buendnisablage.Mitglied> m = List.of(
                new Buendnisablage.Mitglied(x, b, "H", false, 1L, START),
                new Buendnisablage.Mitglied(y, b, "H", true, 1L, START),
                new Buendnisablage.Mitglied(z, b, "H", false, 2L, START));
        assertEquals(Map.of(x, 25L, y, 26L, z, 50L), Buendniskasse.anteile(101L, m));
        List<Buendnisablage.Mitglied> leer = List.of(
                new Buendnisablage.Mitglied(x, b, "H", false, 0L, START),
                new Buendnisablage.Mitglied(y, b, "H", true, 0L, START),
                new Buendnisablage.Mitglied(z, b, "H", false, 0L, START));
        assertEquals(Map.of(x, 33L, y, 34L, z, 33L), Buendniskasse.anteile(100L, leer));
        assertEquals(Map.of(), Buendniskasse.anteile(0L, m));
        // Grosse Zahlen laufen nicht ueber.
        List<Buendnisablage.Mitglied> gross = List.of(
                new Buendnisablage.Mitglied(x, b, "H", true, Long.MAX_VALUE / 2, START),
                new Buendnisablage.Mitglied(y, b, "H", false, Long.MAX_VALUE / 2, START));
        long stand = Long.MAX_VALUE / 2;
        assertEquals(stand, Buendniskasse.anteile(stand, gross).values().stream()
                .mapToLong(Long::longValue).sum());
    }

    @Test
    @DisplayName("40c-7 Aufloesen verteilt die Kasse an die Stadtkassen; wer vorher austritt,"
            + " nimmt nichts mit und bekommt nichts")
    void aufloesen() {
        UUID kennung = hanse();
        fuelle(nord, 1_000L);
        fuelle(sued, 1_000L);
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, ein(nord, ANNA, 300L, true));
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, ein(sued, BERT, 100L, true));
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, ein(ost, CARL, 600L, false));
        assertEquals(1_000L, buch.kassenstand(kennung));
        assertEquals(Buendnisbuch.Bescheid.AUSGETRETEN, buch.tritAus(ost, CARL).bescheid());
        assertEquals(0L, stadtkasse.stand(ost), "Austritt nimmt nichts mit");
        assertEquals(1_000L, buch.kassenstand(kennung));
        assertEquals(Buendnisbuch.Bescheid.AUFGELOEST, buch.loeseAuf(nord, ANNA).bescheid());
        assertEquals(0L, buch.kassenstand(kennung));
        assertEquals(700L + 750L, stadtkasse.stand(nord));
        assertEquals(900L + 250L, stadtkasse.stand(sued));
        assertEquals(0L, stadtkasse.stand(ost));
        assertEquals(99_400L, kasse.guthaben(CARL));
    }

    @Test
    @DisplayName("40c-8 Die Buendniskasse braucht eine Kasse ohne Startguthaben: das erste Geld"
            + " schenkt nichts")
    void ohneStartguthaben() {
        assertThrows(IllegalArgumentException.class,
                () -> new Buendniskasse(new Stadtkasse(new SpeicherKasse(50_000L)),
                        konto -> java.util.Optional.empty()));
        UUID kennung = hanse();
        assertEquals(0L, buch.kassenstand(kennung));
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, ein(nord, ANNA, 1L, false));
        assertEquals(1L, buch.kassenstand(kennung));
    }

    @Test
    @DisplayName("40c-9 Ohne gegebene Kasse: GESTOERT und nichts gebucht")
    void ohneKasse() {
        Buendnisbuch ohne = new Buendnisbuch(ablage, kasse, zug,
                () -> new Buendniswerte(true, 5_000L, 1_000L, 3, 24, 5, 30),
                () -> START.plusMillis(tick.incrementAndGet()));
        assertEquals(Buendnisbuch.Bescheid.GEGRUENDET,
                ohne.gruende(nord, ANNA, "Hanse").bescheid());
        assertEquals(Buendnisbuch.Bescheid.GESTOERT,
                ohne.zahleEin(nord, ANNA, 10L, false).bescheid());
        assertEquals(95_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("40c-16 Eine Mitgliedsstadt ohne Stadtzeile: die Verteilung wirft, statt Geld"
            + " stumm zu verlieren - die Aufloesung bleibt aus")
    void ohneStadtzeileWirft() {
        UUID kennung = hanse();
        assertEquals(Buendnisbuch.Bescheid.EINGEZAHLT, ein(nord, ANNA, 900L, false));
        Buendniskasse blind = new Buendniskasse(stadtkasse, konto -> java.util.Optional.empty());
        assertThrows(IllegalStateException.class,
                () -> blind.verteileImZug(kennung, ablage.mitglieder(kennung)));
        assertEquals(900L, buch.kassenstand(kennung));
        buch.gibKasse(blind);
        assertEquals(Buendnisbuch.Bescheid.GESTOERT, buch.loeseAuf(nord, ANNA).bescheid());
        assertEquals(900L, buch.kassenstand(kennung));
    }
}
