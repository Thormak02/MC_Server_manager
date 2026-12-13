package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

@DisplayName("Buendnisse zwischen Freistaedten (Bahn A, A39)")
class BuendnisBahnATest {

    @Nested
    @DisplayName("SpeicherBuendnisse haelt den Buendnisvertrag ein")
    class Vertrag extends BuendnisVertrag {
        @Override
        protected Buendnisablage ablage() {
            return new SpeicherBuendnisse();
        }
    }

    static final UUID ANNA = new UUID(1L, 1L);
    static final UUID BERT = new UUID(1L, 2L);
    static final UUID CARL = new UUID(1L, 3L);
    static final UUID DORA = new UUID(1L, 4L);
    static final Instant START = Instant.parse("2026-12-11T12:00:00Z");

    static Parzelle stadt(long id, UUID besitzer, String name) {
        return new Parzelle(id, "freistadt", (int) id * 3, 0, besitzer, Set.of(), 0L, START,
                Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV, name,
                Parzelle.KEINE_RECHTE, new UUID(9L, id), Parzelle.KEINE_REGELN,
                Parzelle.NIE_BESUCHT);
    }

    final Parzelle nord = stadt(1L, ANNA, "Nordheim");
    final Parzelle sued = stadt(2L, BERT, "Suedheim");
    final Parzelle ost = stadt(3L, CARL, "Osthafen");
    final Parzelle west = stadt(4L, DORA, "Westfurt");

    final SpeicherBuendnisse ablage = new SpeicherBuendnisse();
    final SpeicherKasse kasse = new SpeicherKasse(100_000L);
    final AtomicReference<Instant> jetzt = new AtomicReference<>(START);
    final AtomicReference<Buendniswerte> werte = new AtomicReference<>(
            new Buendniswerte(true, 5_000L, 1_000L, 3, 24, 3, 30));
    final Buendnisbuch buch = new Buendnisbuch(ablage, kasse, new Speicherzug(), werte::get,
            () -> {
                Instant t = jetzt.get();
                jetzt.set(t.plusMillis(1));
                return t;
            });

    private Buendnisbuch.Bescheid gruende(Parzelle stadt, String name) {
        return buch.gruende(stadt, stadt.eigentuemer(), name).bescheid();
    }

    private void mitglied(Parzelle neue) {
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN,
                buch.ladeEin(nord, ANNA, neue).bescheid());
        assertEquals(Buendnisbuch.Bescheid.BEIGETRETEN,
                buch.nimmAn(neue, neue.eigentuemer(), "Hanse").bescheid());
    }

    @Test
    @DisplayName("39a-5 Gruenden: nur der Besitzer, Gebuehr als Senke gebucht, Fuehrung bei"
            + " der Gruenderstadt")
    void gruenden() {
        assertEquals(Buendnisbuch.Bescheid.NICHT_BESITZER,
                buch.gruende(nord, BERT, "Hanse").bescheid());
        assertEquals(100_000L, kasse.guthaben(BERT));
        Buendnisbuch.Entscheid e = buch.gruende(nord, ANNA, "Hanse");
        assertEquals(Buendnisbuch.Bescheid.GEGRUENDET, e.bescheid());
        assertEquals(95_000L, kasse.guthaben(ANNA));
        assertEquals(Buchungsgrund.BUENDNIS_GRUENDUNG, kasse.verlauf(ANNA, 1).get(0).grund());
        assertEquals(nord.kasse(), e.buendnis().orElseThrow().fuehrung());
        assertEquals(Buendnisbuch.Bescheid.SCHON_IM_BUENDNIS, gruende(nord, "Zweite"));
    }

    @Test
    @DisplayName("39a-6 Gruenden: Name nach Klartext, vergeben ohne Gross/Klein, zu wenig Geld"
            + " und Steuersperre buchen nichts")
    void gruendenRiegel() {
        assertEquals(Buendnisbuch.Bescheid.NAME_UNGUELTIG, gruende(nord, "ab"));
        assertEquals(Buendnisbuch.Bescheid.NAME_UNGUELTIG, gruende(nord, "a\u200Bb"));
        assertEquals(Buendnisbuch.Bescheid.GEGRUENDET, gruende(nord, "Hanse"));
        assertEquals(Buendnisbuch.Bescheid.NAME_VERGEBEN, gruende(sued, "hANSE"));
        kasse.abbuchen(BERT, 96_000L, Buchungsgrund.BETREIBER_ABZUG);
        assertEquals(Buendnisbuch.Bescheid.ZU_WENIG_GELD, gruende(sued, "Bund"));
        assertTrue(ablage.vonStadt(sued.kasse()).isEmpty());
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return true;
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        assertEquals(Buendnisbuch.Bescheid.STEUERSPERRE, gruende(ost, "Bund"));
        assertEquals(100_000L, kasse.guthaben(CARL));
    }

    @Test
    @DisplayName("39a-7 Einladen: nur die Fuehrung, annehmen nur der Zielbesitzer, Hoechstzahl,"
            + " ablehnen und Ablauf")
    void einladen() {
        gruende(nord, "Hanse");
        assertEquals(Buendnisbuch.Bescheid.KEINE_EINLADUNG,
                buch.nimmAn(sued, BERT, "Hanse").bescheid());
        mitglied(sued);
        assertEquals(Buendnisbuch.Bescheid.NICHT_FUEHRUNG,
                buch.ladeEin(sued, BERT, ost).bescheid());
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN, buch.ladeEin(nord, ANNA, ost).bescheid());
        assertEquals(Buendnisbuch.Bescheid.NICHT_BESITZER,
                buch.nimmAn(ost, ANNA, "Hanse").bescheid());
        assertEquals(Buendnisbuch.Bescheid.ABGELEHNT, buch.lehneAb(ost, CARL, "Hanse").bescheid());
        assertEquals(Buendnisbuch.Bescheid.KEINE_EINLADUNG,
                buch.nimmAn(ost, CARL, "Hanse").bescheid());
        // Ablauf: nach 30 Tagen ist sie weg [J42: einladung-tage].
        buch.ladeEin(nord, ANNA, ost);
        jetzt.set(jetzt.get().plus(java.time.Duration.ofDays(30)).plusSeconds(60));
        assertEquals(List.of(), buch.einladungenAn(ost.kasse()));
        mitglied(ost);
        assertEquals(Buendnisbuch.Bescheid.VOLL, buch.ladeEin(nord, ANNA, west).bescheid());
    }

    @Test
    @DisplayName("42j-1 Einladung ueberlebt den Neustart: neues Buch auf derselben Ablage nennt"
            + " sie, annehmen loescht die Zeile, eine abgelaufene erscheint nicht")
    void einladungUeberlebtNeustart() {
        gruende(nord, "Hanse");
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN, buch.ladeEin(nord, ANNA, ost).bescheid());
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN, buch.ladeEin(nord, ANNA, sued).bescheid());
        assertEquals(2, ablage.einladungen().size());
        assertEquals(ANNA, ablage.einladungen().get(0).einladender());
        // Neustart: ein ZWEITES Buch auf derselben Ablage.
        Buendnisbuch neu = new Buendnisbuch(ablage, kasse, new Speicherzug(), werte::get,
                () -> jetzt.get());
        assertEquals(List.of(), neu.einladungsnamen(CARL));
        neu.ladeEinladungen();
        assertEquals(List.of("Hanse"), neu.einladungsnamen(CARL));
        assertEquals(List.of("Hanse"), neu.einladungsnamen(BERT));
        assertEquals(List.of(), neu.einladungsnamen(ANNA));
        assertEquals(Buendnisbuch.Bescheid.BEIGETRETEN,
                neu.nimmAn(ost, CARL, "Hanse").bescheid());
        assertEquals(1, ablage.einladungen().size());
        assertEquals(sued.kasse(), ablage.einladungen().get(0).ziel());
        assertEquals(Buendnisbuch.Bescheid.ABGELEHNT, neu.lehneAb(sued, BERT, "Hanse").bescheid());
        assertEquals(List.of(), ablage.einladungen());
        // Abgelaufen: das naechste Buch nennt sie nicht und raeumt die Zeile ab.
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN, neu.ladeEin(nord, ANNA, sued).bescheid());
        jetzt.set(jetzt.get().plus(java.time.Duration.ofDays(30)));
        Buendnisbuch spaeter = new Buendnisbuch(ablage, kasse, new Speicherzug(), werte::get,
                () -> jetzt.get());
        spaeter.ladeEinladungen();
        assertEquals(List.of(), spaeter.einladungsnamen(BERT));
        assertEquals(List.of(), ablage.einladungen());
    }

    @Test
    @DisplayName("43b-1 Abgelaufene im Takt: die Ablage wird erst nach dem Ablauf gefragt, die"
            + " Zeile verschwindet ohne Neustart und ohne neues Einladen")
    void abgelaufeneImTakt() {
        gruende(nord, "Hanse");
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN, buch.ladeEin(nord, ANNA, ost).bescheid());
        assertFalse(buch.raeumeAbgelaufeneAb(), "nichts abgelaufen: kein Gang zur Ablage");
        assertEquals(1, ablage.einladungen().size());
        jetzt.set(jetzt.get().plus(java.time.Duration.ofDays(31)));
        // Ein Leser nimmt sie zuerst aus dem Abbild - der Takt raeumt die Ablage trotzdem.
        assertEquals(List.of(), buch.einladungsnamen(CARL));
        assertEquals(1, ablage.einladungen().size());
        assertTrue(buch.raeumeAbgelaufeneAb());
        assertEquals(List.of(), ablage.einladungen());
        assertFalse(buch.raeumeAbgelaufeneAb(), "einmal abgeraeumt: kein zweiter Gang");
    }

    @Test
    @DisplayName("43b-2 Besitzerwechsel waehrend der Einladung: der JETZIGE Besitzer bekommt"
            + " sie in der Vervollstaendigung, der alte nicht mehr; Ablage unveraendert")
    void besitzerwechselWaehrendEinladung() {
        gruende(nord, "Hanse");
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN, buch.ladeEin(nord, ANNA, ost).bescheid());
        assertEquals(List.of("Hanse"), buch.einladungsnamen(CARL));
        // Osthafen gehoert jetzt Dora; der Beitritt nennt ihre Staedte.
        assertEquals(1, buch.besitzerNachziehen(List.of(ost.kasse()), DORA));
        assertEquals(List.of("Hanse"), buch.einladungsnamen(DORA));
        assertEquals(List.of(), buch.einladungsnamen(CARL));
        assertEquals(0, buch.besitzerNachziehen(List.of(ost.kasse()), DORA), "schon nachgezogen");
        assertEquals(0, buch.besitzerNachziehen(List.of(sued.kasse()), BERT), "keine Einladung");
        assertEquals(CARL, ablage.einladungen().get(0).besitzer(), "nur das Abbild");
        // Die neue Besitzerin nimmt an - geprueft wird die Stadt, wie sie JETZT ist.
        Parzelle ostBeiDora = new Parzelle(ost.id(), ost.welt(), ost.x(), ost.z(), DORA,
                Set.of(), 0L, START, Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV,
                ost.name(), Parzelle.KEINE_RECHTE, ost.kasse(), Parzelle.KEINE_REGELN,
                Parzelle.NIE_BESUCHT);
        assertEquals(Buendnisbuch.Bescheid.BEIGETRETEN,
                buch.nimmAn(ostBeiDora, DORA, "Hanse").bescheid());
    }

    @Test
    @DisplayName("39a-8 Austritt der Fuehrung: die naechstaelteste fuehrt; die letzte loest auf")
    void austrittFuehrung() {
        gruende(nord, "Hanse");
        mitglied(sued);
        mitglied(ost);
        assertEquals(Buendnisbuch.Bescheid.AUSGETRETEN, buch.tritAus(nord, ANNA).bescheid());
        Buendnisbuch.Buendnis b = buch.vonStadt(sued.kasse()).orElseThrow();
        assertEquals(sued.kasse(), b.fuehrung());
        assertEquals(1, b.mitglieder().stream().filter(Buendnisablage.Mitglied::fuehrt).count());
        assertTrue(buch.vonStadt(nord.kasse()).isEmpty());
        assertEquals(Buendnisbuch.Bescheid.AUSGETRETEN, buch.tritAus(ost, CARL).bescheid());
        assertEquals(Buendnisbuch.Bescheid.AUFGELOEST, buch.tritAus(sued, BERT).bescheid());
        assertEquals(List.of(), ablage.alle());
    }

    @Test
    @DisplayName("39a-9 Stadtende: die Stadt verlaesst ihr Buendnis, Fuehrung geht weiter,"
            + " offene Einladungen an sie verfallen")
    void stadtende() {
        gruende(nord, "Hanse");
        mitglied(sued);
        buch.ladeEin(nord, ANNA, ost);
        buch.stadtEndetImZug(nord);
        assertEquals(sued.kasse(), buch.vonStadt(sued.kasse()).orElseThrow().fuehrung());
        buch.stadtEndetImZug(ost);
        assertEquals(List.of(), buch.einladungenAn(ost.kasse()));
        buch.stadtEndetImZug(sued);
        assertEquals(List.of(), buch.alle());
    }

    @Test
    @DisplayName("39a-10 Aufloesen und Uebergeben nur durch die Fuehrung; Umbenennen kostet")
    void fuehrungsrechte() {
        gruende(nord, "Hanse");
        mitglied(sued);
        assertEquals(Buendnisbuch.Bescheid.NICHT_FUEHRUNG, buch.loeseAuf(sued, BERT).bescheid());
        assertEquals(Buendnisbuch.Bescheid.NICHT_MITGLIED,
                buch.uebergib(nord, ANNA, ost).bescheid());
        assertEquals(Buendnisbuch.Bescheid.FUEHRUNG_UEBERGEBEN,
                buch.uebergib(nord, ANNA, sued).bescheid());
        assertEquals(Buendnisbuch.Bescheid.NICHT_FUEHRUNG,
                buch.benenne(nord, ANNA, "Bund").bescheid());
        long vorher = kasse.guthaben(BERT);
        assertEquals(Buendnisbuch.Bescheid.UMBENANNT, buch.benenne(sued, BERT, "Bund").bescheid());
        assertEquals(vorher - 1_000L, kasse.guthaben(BERT));
        assertEquals("Bund", buch.vonStadt(nord.kasse()).orElseThrow().name());
        assertEquals(Buendnisbuch.Bescheid.AUFGELOEST, buch.loeseAuf(sued, BERT).bescheid());
        assertFalse(buch.vonStadt(nord.kasse()).isPresent());
    }

    @Test
    @DisplayName("39a-11 Abgeschaltet: jede Tat sagt AUS und schreibt nichts")
    void abgeschaltet() {
        werte.set(new Buendniswerte(false, 5_000L, 1_000L, 3, 24, 3, 30));
        assertEquals(Buendnisbuch.Bescheid.AUS, gruende(nord, "Hanse"));
        assertEquals(List.of(), ablage.alle());
        assertEquals(100_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("39a-23 ZU_WENIG_GELD traegt den Betrag DIESER Tat: Gruenden 5.000,"
            + " Umbenennen 1.000")
    void zuWenigGeldTraegtDenBetrag() {
        gruende(nord, "Hanse");
        kasse.abbuchen(ANNA, kasse.guthaben(ANNA) - 500L, Buchungsgrund.BETREIBER_ABZUG);
        Buendnisbuch.Entscheid umbenennen = buch.benenne(nord, ANNA, "Bund");
        assertEquals(Buendnisbuch.Bescheid.ZU_WENIG_GELD, umbenennen.bescheid());
        assertEquals(1_000L, umbenennen.kosten());
        kasse.abbuchen(BERT, kasse.guthaben(BERT) - 500L, Buchungsgrund.BETREIBER_ABZUG);
        Buendnisbuch.Entscheid gruenden = buch.gruende(sued, BERT, "Bund");
        assertEquals(Buendnisbuch.Bescheid.ZU_WENIG_GELD, gruenden.bescheid());
        assertEquals(5_000L, gruenden.kosten());
    }
}
