package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Die Schnitzeljagd - Ziehung, Reihenfolge, Stempel, Zahlung und Wochenwechsel.
 *
 * <p>Die Probenumgebung setzt ihre Betraege selbst (geschafft 11, Wochenbester 22) und haengt
 * nicht an der Vorgabe.
 */
@DisplayName("Die Schnitzeljagd")
class JagdbuchTest {

    /** Ein Samstag, 12 Uhr UTC. */
    private static final Instant SAMSTAG = Instant.parse("2026-12-05T12:00:00Z");
    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);
    private static final ZoneId UTC = ZoneOffset.UTC;

    private static final Jagdwerte WERTE = new Jagdwerte(true, 3, 1, 5, 0,
            new Fundwerte.Belohnung(11L),
            new Fundwerte.Belohnung(22L, Optional.of("titel-wanderer")), 220);

    static Jagdstation station(String name, Fundstelle.Bereich bereich, int x) {
        return new Jagdstation(name, "Ort " + name, bereich, x, -60, 0,
                List.of("Zeile eins von " + name, "Zeile zwei"), "Tipp " + name);
    }

    static List<Jagdstation> vorrat() {
        return List.of(station("a", Fundstelle.Bereich.STADT, 1),
                station("b", Fundstelle.Bereich.STADT, 2),
                station("c", Fundstelle.Bereich.STADT, 3),
                station("d", Fundstelle.Bereich.STADT, 4),
                station("u", Fundstelle.Bereich.UMLAND, 5),
                station("v", Fundstelle.Bereich.UMLAND, 6));
    }

    /** Eine Uhr, die die Probe stellt. */
    static final class Stelluhr extends Clock {
        Instant jetzt;

        Stelluhr(Instant jetzt) {
            this.jetzt = jetzt;
        }

        @Override
        public ZoneId getZone() {
            return UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }

        void minuten(long minuten) {
            jetzt = jetzt.plusSeconds(minuten * 60L);
        }
    }

    @Nested
    @DisplayName("die Ablage haelt den Vertrag")
    class AblageHaeltDenVertrag extends JagdVertrag {

        @Override
        protected Jagdablage ablage() {
            return new SpeicherJagd();
        }
    }

    @Nested
    @DisplayName("die Ziehung")
    class Ziehung {

        @Test
        @DisplayName("Z1 - so viele wie verlangt, keine doppelt, mindestens so viele aus dem Umland")
        void umlandMindestens() {
            for (int saat = 0; saat < 50; saat++) {
                List<Jagdstation> gezogen = Jagdplan.ziehe(vorrat(), 5, 2, new Random(saat));
                assertEquals(5, gezogen.size());
                assertEquals(5, new HashSet<>(gezogen).size(), "keine doppelt");
                assertEquals(2, gezogen.stream()
                        .filter(s -> s.bereich() == Fundstelle.Bereich.UMLAND).count(),
                        "beide Umland-Stationen, Saat " + saat);
            }
        }

        @Test
        @DisplayName("Z2 - reicht der Vorrat nicht, sind es weniger: alle, keine doppelt")
        void kleinerVorrat() {
            List<Jagdstation> klein = List.of(station("a", Fundstelle.Bereich.STADT, 1),
                    station("u", Fundstelle.Bereich.UMLAND, 2));
            List<Jagdstation> gezogen = Jagdplan.ziehe(klein, 5, 3, new Random(1));
            assertEquals(Set.copyOf(klein), Set.copyOf(gezogen));
            assertEquals(List.of(), Jagdplan.ziehe(List.of(), 5, 2, new Random(1)));
        }

        @Test
        @DisplayName("Z3 - verschiedener Zufall gibt verschiedene Ziehungen - nichts haengt an der Woche")
        void zufaellig() {
            Set<List<String>> gesehen = new HashSet<>();
            for (int saat = 0; saat < 30; saat++) {
                List<String> namen = new ArrayList<>();
                Jagdplan.ziehe(vorrat(), 3, 1, new Random(saat))
                        .forEach(s -> namen.add(s.schluessel()));
                gesehen.add(namen);
            }
            assertTrue(gesehen.size() > 5, "nur " + gesehen.size() + " verschiedene");
        }

        @Test
        @DisplayName("Z4 - die gespeicherte Ziehung gilt die ganze Woche, auch mit anderem Zufall")
        void gespeichertGilt() {
            SpeicherJagd ablage = new SpeicherJagd();
            Stelluhr uhr = new Stelluhr(SAMSTAG);
            List<Jagdstation> erste = buch(ablage, uhr, new Random(1)).dieseWoche();
            for (int saat = 2; saat < 12; saat++) {
                assertEquals(erste, buch(ablage, uhr, new Random(saat)).dieseWoche());
            }
            uhr.minuten(3 * 24 * 60);
            List<Jagdstation> naechste = buch(ablage, uhr, new Random(99)).dieseWoche();
            assertEquals(3, naechste.size());
            assertTrue(ablage.ziehung(LocalDate.of(2026, 12, 7)).isPresent(),
                    "die neue Woche hat ihre eigene Zeile");
        }

        @Test
        @DisplayName("Z5 - eine Station mit Grossbuchstaben oder zu vielen Zeilen wird abgewiesen")
        void stationspruefung() {
            assertEquals("glocke", new Jagdstation("Glocke", "Ort", Fundstelle.Bereich.STADT,
                    0, 0, 0, List.of("x"), "t").schluessel());
            assertThrows(IllegalArgumentException.class, () -> new Jagdstation("a b", "Ort",
                    Fundstelle.Bereich.STADT, 0, 0, 0, List.of("x"), "t"));
            assertThrows(IllegalArgumentException.class, () -> new Jagdstation("a", "Ort",
                    Fundstelle.Bereich.STADT, 0, 0, 0, List.of("1", "2", "3", "4", "5"), "t"));
            assertEquals(List.of("Eins", "Zwei"), Jagdstation.zeilen(" Eins | |Zwei "));
        }
    }

    private SpeicherKasse kasse;
    private SpeicherKosmetik kosmetik;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kosmetik = new SpeicherKosmetik();
    }

    private Jagdbuch buch(Jagdablage ablage, Clock uhr, Random zufall) {
        return new Jagdbuch(ablage, Jagdplan.ausStationen(vorrat()), WERTE,
                kasse == null ? new SpeicherKasse(0L) : kasse,
                kosmetik == null ? new SpeicherKosmetik() : kosmetik,
                () -> Kosmetikwerte.VORGABE, new Speicherzug(), () -> UTC, uhr, zufall);
    }

    /** Klickt die Station an - wie die Wache es tut. */
    private static Jagdbuch.Antwort klick(Jagdbuch buch, UUID wer, Jagdstation station) {
        return buch.klick(wer, station.x(), station.y(), station.z());
    }

    @Nested
    @DisplayName("der Lauf")
    class Lauf {

        private SpeicherJagd ablage;
        private Stelluhr uhr;
        private Jagdbuch buch;

        @BeforeEach
        void neu() {
            ablage = new SpeicherJagd();
            uhr = new Stelluhr(SAMSTAG);
            buch = buch(ablage, uhr, new Random(7));
        }

        @Test
        @DisplayName("L1 - ohne Start schweigt jeder Stationsklick; ein Block ohne Station ist null")
        void ohneStart() {
            Jagdstation erste = buch.dieseWoche().get(0);
            assertEquals(Jagdbuch.Bescheid.STILL, klick(buch, ANNA, erste).bescheid());
            assertNull(buch.klick(ANNA, 999, 0, 0));
            assertEquals(Jagdbuch.Bescheid.KEIN_LAUF, buch.stand(ANNA).bescheid());
        }

        @Test
        @DisplayName("L2 - Reihenfolge: nur die aktuelle Station stempelt, jede andere schweigt")
        void reihenfolge() {
            List<Jagdstation> woche = buch.dieseWoche();
            Jagdbuch.Antwort start = buch.starte(ANNA);
            assertEquals(Jagdbuch.Bescheid.GESTARTET, start.bescheid());
            assertEquals(Optional.of(woche.get(0)), start.naechste());
            assertEquals(Jagdbuch.Bescheid.STILL, klick(buch, ANNA, woche.get(1)).bescheid());
            Jagdstation fremd = vorrat().stream().filter(s -> !woche.contains(s))
                    .findFirst().orElseThrow();
            assertEquals(Jagdbuch.Bescheid.STILL, klick(buch, ANNA, fremd).bescheid());
            Jagdbuch.Antwort eins = klick(buch, ANNA, woche.get(0));
            assertEquals(Jagdbuch.Bescheid.GESTEMPELT, eins.bescheid());
            assertEquals(1, eins.stempel());
            assertEquals(3, eins.von());
            assertEquals(Optional.of(woche.get(1)), eins.naechste());
            assertEquals(Jagdbuch.Bescheid.STILL, klick(buch, ANNA, woche.get(0)).bescheid(),
                    "dieselbe Station zweimal stempelt nicht zweimal");
            assertEquals(1, buch.stand(ANNA).stempel());
        }

        @Test
        @DisplayName("L3 - geschafft zahlt einmal je Woche - auch nach Zuruecksetzen und /jagd neu nicht wieder")
        void einmalZahlen() {
            List<Jagdstation> woche = buch.dieseWoche();
            buch.starte(ANNA);
            uhr.minuten(7);
            klick(buch, ANNA, woche.get(0));
            klick(buch, ANNA, woche.get(1));
            Jagdbuch.Antwort fertig = klick(buch, ANNA, woche.get(2));
            assertEquals(Jagdbuch.Bescheid.GESCHAFFT, fertig.bescheid());
            assertEquals(7 * 60_000L, fertig.zeitMs(), "die Zeit laeuft ab dem Startknopf");
            assertEquals(11L, fertig.mark());
            assertEquals(11L, kasse.guthaben(ANNA));
            assertEquals(Jagdbuch.Bescheid.SCHON_FERTIG, buch.starte(ANNA).bescheid(),
                    "ein Lauf je Woche");
            assertEquals(new Jagdbuch.Ruecksetzung(1, true), buch.setzeZurueck(ANNA));
            Jagdbuch.Antwort zweiter = buch.starte(ANNA);
            assertEquals(OptionalLong.of(0L), zweiter.zweitlauf(),
                    "ein Zweitlauf, und geschafft ist schon bezahlt - kein Betrag im Hinweis");
            assertEquals(OptionalLong.of(0L), buch.stand(ANNA).zweitlauf());
            for (Jagdstation station : woche) {
                klick(buch, ANNA, station);
            }
            assertEquals(11L, kasse.guthaben(ANNA), "nach dem Zuruecksetzen kein zweites Geld");
            Jagdbuch.Neuziehung neu = buch.neu();
            assertEquals(1, neu.verfallen());
            buch.starte(ANNA);
            Jagdbuch.Antwort letzte = null;
            for (Jagdstation station : neu.stationen()) {
                letzte = klick(buch, ANNA, station);
            }
            assertEquals(Jagdbuch.Bescheid.GESCHAFFT, letzte.bescheid());
            assertEquals(0L, letzte.mark());
            assertEquals(11L, kasse.guthaben(ANNA), "nach /jagd neu kein zweites Geld");
        }

        @Test
        @DisplayName("L4 - Wochenwechsel: der Lauf vom Sonntag zaehlt am Montag nicht mehr")
        void wochenwechsel() {
            uhr.jetzt = Instant.parse("2026-12-06T23:55:00Z");
            List<Jagdstation> sonntag = buch.dieseWoche();
            buch.starte(ANNA);
            uhr.minuten(10);
            assertEquals(Jagdbuch.Bescheid.STILL, klick(buch, ANNA, sonntag.get(0)).bescheid());
            assertEquals(Jagdbuch.Bescheid.KEIN_LAUF, buch.stand(ANNA).bescheid());
            assertEquals(Jagdbuch.Bescheid.GESTARTET, buch.starte(ANNA).bescheid());
        }

        @Test
        @DisplayName("L5 - der Tipp kommt erst nach tipp-nach-minuten ab Start und ab letztem Stempel")
        void tippZeit() {
            assertEquals(Jagdbuch.Bescheid.KEIN_LAUF, buch.tipp(ANNA).bescheid());
            List<Jagdstation> woche = buch.dieseWoche();
            buch.starte(ANNA);
            uhr.minuten(4);
            Jagdbuch.Antwort frueh = buch.tipp(ANNA);
            assertEquals(Jagdbuch.Bescheid.TIPP_NOCH_NICHT, frueh.bescheid());
            assertEquals(1, frueh.minuten());
            uhr.minuten(1);
            Jagdbuch.Antwort tipp = buch.tipp(ANNA);
            assertEquals(Jagdbuch.Bescheid.TIPP, tipp.bescheid());
            assertEquals(Optional.of(woche.get(0)), tipp.naechste());
            klick(buch, ANNA, woche.get(0));
            assertEquals(Jagdbuch.Bescheid.TIPP_NOCH_NICHT, buch.tipp(ANNA).bescheid(),
                    "die Uhr des Tipps beginnt mit dem Stempel neu");
            assertEquals(5, buch.tipp(ANNA).minuten());
        }

        @Test
        @DisplayName("L6 - mit Zeitlimit: abgelaufen schweigt die Station nicht, der Startknopf beginnt neu")
        void zeitlimit() {
            Jagdbuch knapp = new Jagdbuch(ablage, Jagdplan.ausStationen(vorrat()),
                    new Jagdwerte(true, 3, 1, 5, 30, WERTE.geschafft(), WERTE.wochenbester(),
                            220), kasse, kosmetik, () -> Kosmetikwerte.VORGABE,
                    new Speicherzug(), () -> UTC, uhr, new Random(7));
            List<Jagdstation> woche = knapp.dieseWoche();
            knapp.starte(ANNA);
            uhr.minuten(31);
            assertEquals(Jagdbuch.Bescheid.ABGELAUFEN, klick(knapp, ANNA, woche.get(0))
                    .bescheid());
            assertEquals(Jagdbuch.Bescheid.NEU_BEGONNEN, knapp.starte(ANNA).bescheid());
            assertEquals(Jagdbuch.Bescheid.GESTEMPELT, klick(knapp, ANNA, woche.get(0))
                    .bescheid());
        }

        @Test
        @DisplayName("L7 - der Wochenbeste wird einmal bezahlt, beim ersten Abschluss der neuen Woche")
        void wochenbester() {
            List<Jagdstation> woche = buch.dieseWoche();
            buch.starte(ANNA);
            buch.starte(BERT);
            uhr.minuten(3);
            woche.forEach(station -> klick(buch, BERT, station));
            uhr.minuten(3);
            woche.forEach(station -> klick(buch, ANNA, station));
            assertEquals(2, buch.fertige());
            assertEquals(Optional.of(new Jagdablage.Zeitzeile(BERT, 3 * 60_000L)),
                    buch.wochenbester());
            assertEquals(List.of(), buch.schliesseWochen(uhr.instant()).preise(),
                    "mitten in der Woche nichts");
            uhr.minuten(3 * 24 * 60);
            Jagdbuch.Wochenabschluss abschluss = buch.schliesseWochen(uhr.instant());
            assertEquals(1, abschluss.preise().size());
            assertEquals(BERT, abschluss.preise().get(0).spieler());
            assertEquals(11L + 22L, kasse.guthaben(BERT));
            assertEquals(Optional.of("titel-wanderer"), abschluss.preise().get(0).kosmetik());
            assertEquals(List.of(), buch.schliesseWochen(uhr.instant()).preise(),
                    "der zweite Abschluss zahlt nichts");
            assertEquals(11L + 22L, kasse.guthaben(BERT));
            assertNotEquals(kasse.guthaben(ANNA), kasse.guthaben(BERT));
        }

        @Test
        @DisplayName("L8 - aus: keine Jagd, kein Klick")
        void aus() {
            Jagdbuch ruhig = new Jagdbuch(ablage, Jagdplan.ausStationen(vorrat()),
                    new Jagdwerte(false, 3, 1, 5, 0, WERTE.geschafft(), WERTE.wochenbester(),
                            220), kasse, kosmetik, () -> Kosmetikwerte.VORGABE,
                    new Speicherzug(), () -> UTC, uhr, new Random(7));
            assertEquals(Jagdbuch.Bescheid.KEINE_JAGD, ruhig.starte(ANNA).bescheid());
            assertNull(klick(ruhig, ANNA, vorrat().get(0)));
        }

        @Test
        @DisplayName("L9 - ein Neustart nach Ablauf zaehlt nicht fuer den Wochenbesten - die"
                + " Stationen waren schon bekannt")
        void neustartNachAblaufNichtGewertet() {
            Jagdbuch knapp = new Jagdbuch(ablage, Jagdplan.ausStationen(vorrat()),
                    new Jagdwerte(true, 3, 1, 5, 30, WERTE.geschafft(), WERTE.wochenbester(),
                            220), kasse, kosmetik, () -> Kosmetikwerte.VORGABE,
                    new Speicherzug(), () -> UTC, uhr, new Random(7));
            List<Jagdstation> woche = knapp.dieseWoche();
            knapp.starte(ANNA);
            klick(knapp, ANNA, woche.get(0));
            klick(knapp, ANNA, woche.get(1));
            uhr.minuten(31);
            Jagdbuch.Antwort neu = knapp.starte(ANNA);
            assertEquals(Jagdbuch.Bescheid.NEU_BEGONNEN, neu.bescheid());
            assertEquals(OptionalLong.of(11L), neu.zweitlauf(),
                    "der Hinweis beim Neubeginn - geschafft zahlt noch");
            knapp.starte(BERT);
            uhr.minuten(1);
            woche.forEach(station -> klick(knapp, ANNA, station));
            uhr.minuten(9);
            woche.forEach(station -> klick(knapp, BERT, station));
            assertEquals(2, knapp.fertige());
            assertEquals(Optional.of(new Jagdablage.Zeitzeile(BERT, 10 * 60_000L)),
                    knapp.wochenbester(), "Anna war in einer Minute durch - im Zweitlauf");
            uhr.minuten(3 * 24 * 60);
            Jagdbuch.Wochenabschluss abschluss = knapp.schliesseWochen(uhr.instant());
            assertEquals(1, abschluss.preise().size());
            assertEquals(BERT, abschluss.preise().get(0).spieler());
            assertEquals(11L, kasse.guthaben(ANNA), "geschafft zahlt trotzdem");
        }

        @Test
        @DisplayName("L10 - nach /jagd zuruecksetzen zaehlt der neue Lauf nicht fuer den"
                + " Wochenbesten")
        void zuruecksetzenNichtGewertet() {
            List<Jagdstation> woche = buch.dieseWoche();
            buch.starte(ANNA);
            buch.starte(BERT);
            uhr.minuten(5);
            klick(buch, ANNA, woche.get(0));
            assertEquals(new Jagdbuch.Ruecksetzung(1, true), buch.setzeZurueck(ANNA));
            Jagdbuch.Antwort neu = buch.starte(ANNA);
            assertEquals(Jagdbuch.Bescheid.GESTARTET, neu.bescheid());
            assertEquals(OptionalLong.of(11L), neu.zweitlauf());
            uhr.minuten(1);
            woche.forEach(station -> klick(buch, ANNA, station));
            uhr.minuten(9);
            woche.forEach(station -> klick(buch, BERT, station));
            assertEquals(Optional.of(new Jagdablage.Zeitzeile(BERT, 15 * 60_000L)),
                    buch.wochenbester());
        }

        @Test
        @DisplayName("L12 - Zuruecksetzen OHNE Stempel: kein Zweitlauf, der neue Lauf zaehlt fuer"
                + " den Wochenbesten (Gegenstueck zu L10, nur ohne den Stempel)")
        void zuruecksetzenOhneStempelGewertet() {
            List<Jagdstation> woche = buch.dieseWoche();
            buch.starte(ANNA);
            buch.starte(BERT);
            uhr.minuten(5);
            assertEquals(new Jagdbuch.Ruecksetzung(1, false), buch.setzeZurueck(ANNA));
            assertFalse(ablage.zahlungVergeben(buch.wocheVon(uhr.instant()),
                    Jagdablage.markeZweitlauf(ANNA)), "keine Marke");
            Jagdbuch.Antwort neu = buch.starte(ANNA);
            assertEquals(Jagdbuch.Bescheid.GESTARTET, neu.bescheid());
            assertEquals(OptionalLong.empty(), neu.zweitlauf());
            uhr.minuten(1);
            woche.forEach(station -> klick(buch, ANNA, station));
            uhr.minuten(9);
            woche.forEach(station -> klick(buch, BERT, station));
            assertEquals(Optional.of(new Jagdablage.Zeitzeile(ANNA, 60_000L)),
                    buch.wochenbester());
        }

        @Test
        @DisplayName("L13 - Neustart nach Ablauf OHNE Stempel: kein Zweitlauf (Gegenstueck zu L9)")
        void neustartOhneStempelGewertet() {
            Jagdbuch knapp = new Jagdbuch(ablage, Jagdplan.ausStationen(vorrat()),
                    new Jagdwerte(true, 3, 1, 5, 30, WERTE.geschafft(), WERTE.wochenbester(),
                            220), kasse, kosmetik, () -> Kosmetikwerte.VORGABE,
                    new Speicherzug(), () -> UTC, uhr, new Random(7));
            List<Jagdstation> woche = knapp.dieseWoche();
            knapp.starte(ANNA);
            uhr.minuten(31);
            Jagdbuch.Antwort neu = knapp.starte(ANNA);
            assertEquals(Jagdbuch.Bescheid.NEU_BEGONNEN, neu.bescheid());
            assertEquals(OptionalLong.empty(), neu.zweitlauf());
            assertEquals(OptionalLong.empty(), knapp.stand(ANNA).zweitlauf());
            knapp.starte(BERT);
            uhr.minuten(1);
            woche.forEach(station -> klick(knapp, ANNA, station));
            uhr.minuten(9);
            woche.forEach(station -> klick(knapp, BERT, station));
            assertEquals(Optional.of(new Jagdablage.Zeitzeile(ANNA, 60_000L)),
                    knapp.wochenbester(), "Anna zaehlt - sie kannte keine Station");
        }

        @Test
        @DisplayName("L14 - eine stehende Zweitlauf-Marke bleibt: ein spaeteres Zuruecksetzen"
                + " ohne Stempel macht den Lauf nicht wieder wertbar")
        void markeBleibt() {
            List<Jagdstation> woche = buch.dieseWoche();
            buch.starte(ANNA);
            klick(buch, ANNA, woche.get(0));
            assertEquals(new Jagdbuch.Ruecksetzung(1, true), buch.setzeZurueck(ANNA));
            buch.starte(ANNA);
            assertEquals(new Jagdbuch.Ruecksetzung(1, true), buch.setzeZurueck(ANNA));
            assertEquals(OptionalLong.of(11L), buch.starte(ANNA).zweitlauf());
            assertEquals(OptionalLong.of(11L), buch.stand(ANNA).zweitlauf());
            assertEquals(0, buch.setzeZurueck(BERT).weg(), "Bert jagt nicht");
        }

        @Test
        @DisplayName("L11 - wirft die Ablage beim Lesen, schweigt jeder Stationsklick (STILL mit"
                + " Stoerung) - eine Stoerungsmeldung verriete den Vorrat")
        void stoerungVerraetKeinenVorrat() {
            boolean[] kaputt = {false};
            Jagdablage werfend = (Jagdablage) java.lang.reflect.Proxy.newProxyInstance(
                    Jagdablage.class.getClassLoader(), new Class<?>[] {Jagdablage.class},
                    (selbst, methode, argumente) -> {
                        if (kaputt[0] && methode.getName().equals("lauf")) {
                            throw new IllegalStateException("Datenbank weg");
                        }
                        try {
                            return methode.invoke(ablage, argumente);
                        } catch (java.lang.reflect.InvocationTargetException fehler) {
                            throw fehler.getCause();
                        }
                    });
            Jagdbuch wackelig = buch(werfend, uhr, new Random(7));
            List<Jagdstation> woche = wackelig.dieseWoche();
            wackelig.starte(ANNA);
            Jagdstation fremd = vorrat().stream().filter(s -> !woche.contains(s))
                    .findFirst().orElseThrow();
            kaputt[0] = true;

            Jagdbuch.Antwort amFremden = klick(wackelig, ANNA, fremd);
            assertEquals(Jagdbuch.Bescheid.STILL, amFremden.bescheid());
            assertTrue(amFremden.stoerung().isPresent(), "fuer das Protokoll der Wache");
            assertEquals(Jagdbuch.Bescheid.STILL, klick(wackelig, ANNA, woche.get(0))
                    .bescheid(), "ohne Lauf steht nicht fest, welche die aktuelle ist");
            assertEquals(Jagdbuch.Bescheid.STILL, klick(wackelig, BERT, woche.get(1))
                    .bescheid(), "auch fuer einen ohne Lauf");
            assertNull(wackelig.klick(ANNA, 999, 0, 0));

            kaputt[0] = false;
            assertEquals(Jagdbuch.Bescheid.GESTEMPELT, klick(wackelig, ANNA, woche.get(0))
                    .bescheid());
        }
    }
}
