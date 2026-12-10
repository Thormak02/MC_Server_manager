package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Rueckruf der Wappenrolle [09.12.2026, B18 Block 1]: nach EINGETRAGEN und nach
 * ZAHLUNG_UNGEWISS genau einmal mit dem Traeger, sonst nie; ein Wurf darin laesst die
 * Buchung stehen. Der Abnehmer (Hauswappen) steht in HausBahnBRueckrufTest.
 */
class WappenRueckrufBahnBTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000018a1");
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");

    /** Eine Kasse, deren Abbuchung auf Wunsch wirft (ungewiss, ob gebucht). */
    private static final class Wurfkasse implements Kasse {
        final SpeicherKasse innen = new SpeicherKasse(0L);
        boolean wirft;

        @Override
        public long guthaben(UUID spieler) {
            return innen.guthaben(spieler);
        }

        @Override
        public boolean eroeffne(UUID spieler) {
            return innen.eroeffne(spieler);
        }

        @Override
        public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
            if (wirft) {
                throw new IllegalStateException("Verbindung weg");
            }
            return innen.abbuchen(spieler, betrag, grund);
        }

        @Override
        public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
            innen.gutschreiben(spieler, betrag, grund);
        }

        @Override
        public List<Buchung> verlauf(UUID spieler, int hoechstens) {
            return innen.verlauf(spieler, hoechstens);
        }

        @Override
        public long summeSeit(UUID spieler, Instant ab, Buchungsgrund grund) {
            return innen.summeSeit(spieler, ab, grund);
        }
    }

    private final Wurfkasse kasse = new Wurfkasse();
    private final Goldkasse gold = new Goldkasse(kasse);
    private final SpeicherWappen ablage = new SpeicherWappen();
    private final Wappenbuch buch = new Wappenbuch(ablage, gold,
            () -> new Wappenwerte(true, 25L, 10L, 2, 4, 5L, 1L, 50L, 25L), () -> JETZT);
    /** Die Mitschrift - geschrieben VOR einem moeglichen Wurf. */
    private final List<UUID> gerufen = new ArrayList<>();

    private Wappenbuch.Bescheid entwerfenUndEintragen(String grund) {
        buch.verwerfen(ANNA);
        assertEquals(Wappenbuch.Bescheid.ENTWURF, buch.grund(ANNA, grund));
        Wappenbuch.Bescheid angebot = buch.bieteEintragen(ANNA).bescheid();
        if (angebot != Wappenbuch.Bescheid.ANGEBOT) {
            return angebot;
        }
        return buch.trageEin(ANNA).bescheid();
    }

    @Test
    @DisplayName("31si - Rueckruf: EINGETRAGEN ruft genau einmal mit dem Traeger; Aendern noch"
            + " einmal; zu wenig Goldmark, unveraendert und ohne Angebot rufen nie")
    void gutUndAbgewiesen() {
        buch.gibRueckruf(gerufen::add);
        assertEquals(Wappenbuch.Bescheid.ZU_WENIG_GOLDMARK, entwerfenUndEintragen("red"));
        assertEquals(List.of(), gerufen, "abgewiesen: kein Rueckruf");
        gold.gutschreiben(ANNA, 100L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, entwerfenUndEintragen("red"));
        assertEquals(List.of(ANNA), gerufen, "eingetragen: genau einer");
        assertEquals(Wappenbuch.Bescheid.UNVERAENDERT, entwerfenUndEintragen("red"));
        assertEquals(Wappenbuch.Bescheid.KEIN_ANGEBOT, buch.trageEin(ANNA).bescheid());
        assertEquals(List.of(ANNA), gerufen, "unveraendert/ohne Angebot: keiner");
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, entwerfenUndEintragen("blue"));
        assertEquals(List.of(ANNA, ANNA), gerufen, "geaendert: noch einer");
    }

    @Test
    @DisplayName("31si-2 - Rueckruf: ZAHLUNG_UNGEWISS ruft genau einmal (das Bild liegt beim"
            + " Spieler); ohne gesetzten Rueckruf geht alles wie vorher")
    void ungewiss() {
        gold.gutschreiben(ANNA, 100L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, entwerfenUndEintragen("red"),
                "ab Werk: kein Rueckruf, kein Wurf");
        buch.gibRueckruf(gerufen::add);
        kasse.wirft = true;
        assertEquals(Wappenbuch.Bescheid.ZAHLUNG_UNGEWISS, entwerfenUndEintragen("blue"));
        assertEquals(List.of(ANNA), gerufen);
        assertTrue(buch.eingetragen(ANNA).isPresent());
        assertEquals("blue", buch.eingetragen(ANNA).orElseThrow().wappen().grund());
    }

    @Test
    @DisplayName("31si-3 - Rueckruf wirft: das Ergebnis bleibt EINGETRAGEN, das Angebot ist"
            + " verbraucht, das Geld gebucht")
    void wurfImRueckruf() {
        gold.gutschreiben(ANNA, 100L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        buch.gibRueckruf(wer -> {
            gerufen.add(wer);
            throw new IllegalStateException("Welt weg");
        });
        assertEquals(Wappenbuch.Bescheid.EINGETRAGEN, entwerfenUndEintragen("red"));
        assertEquals(List.of(ANNA), gerufen, "gerufen - und der Wurf blieb im Rueckruf");
        assertEquals(1L, gold.verlauf(ANNA, 50).stream()
                .filter(b -> b.grund() == Buchungsgrund.WAPPEN).count(), "einmal gebucht");
        assertEquals(Wappenbuch.Bescheid.KEIN_ANGEBOT, buch.trageEin(ANNA).bescheid());
    }
}
