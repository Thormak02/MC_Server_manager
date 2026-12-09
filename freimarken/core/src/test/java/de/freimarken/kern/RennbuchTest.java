package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Die Rennen - Strecke, Lauf, Bestzeiten, Wochenbester und die geplanten Bootsrennen.
 *
 * <p>Die teuerste Zusage: <b>Das erste Ziel zahlt genau einmal, der Wochenpreis genau einmal
 * je Woche und Strecke, und ein Topf genau einmal.</b> Die Probenumgebung setzt ihre Betraege
 * selbst und haengt nicht an der Vorgabe.
 */
@DisplayName("Die Rennen")
class RennbuchTest {

    /** Ein Samstag. */
    private static final Instant MITTAGS = Instant.parse("2026-12-05T12:00:00Z");
    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);
    private static final UUID CARL = new UUID(0L, 3L);
    private static final ZoneId UTC = ZoneOffset.UTC;

    /** Die Betraege dieser Proben - eigene, nicht die Vorgabe. */
    private static final Rennwerte WERTE = new Rennwerte(Map.of(
            Rennstrecke.Art.BOOT, new Rennwerte.Paar(new Rennwerte.Belohnung(11L),
                    new Rennwerte.Belohnung(100L, Optional.of("titel-wanderer"))),
            Rennstrecke.Art.LAUF, new Rennwerte.Paar(new Rennwerte.Belohnung(22L),
                    new Rennwerte.Belohnung(0L)),
            Rennstrecke.Art.PFERD, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.PFERD),
            Rennstrecke.Art.FLUG, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.FLUG),
            Rennstrecke.Art.SCHIESSEN, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.SCHIESSEN)),
            Map.of(), Rennwerte.VORGABE_LIMIT);

    private static Quader q(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new Quader(x1, y1, z1, x2, y2, z2);
    }

    /** Eine Bootsstrecke: Start = Ziel bei x 0..4, zwei Tore nach Osten. */
    static Rennstrecke regatta() {
        return new Rennstrecke("regatta", Rennstrecke.Art.BOOT, "Regatta im Hafen",
                q(0, -60, 0, 4, -58, 4),
                List.of(new Rennstrecke.Punkt(1, -59, 1, 270f),
                        new Rennstrecke.Punkt(3, -59, 1, 270f)),
                List.of(Rennstrecke.Tor.boot(q(10, -60, 0, 10, -58, 4)),
                        Rennstrecke.Tor.boot(q(20, -60, 0, 20, -58, 4))),
                q(0, -60, 0, 4, -58, 4), OptionalInt.empty());
    }

    /** Ein Lauf mit zwei Kontrollpunkten in zwei Abschnitten. */
    static Rennstrecke turm() {
        return new Rennstrecke("turm", Rennstrecke.Art.LAUF, "Gauklerturm",
                q(0, -60, 0, 2, -58, 2), List.of(),
                List.of(Rennstrecke.Tor.lauf(q(10, -55, 0, 11, -53, 2),
                                new Rennstrecke.Punkt(10, -55, 1, 90f), 1),
                        Rennstrecke.Tor.lauf(q(20, -50, 0, 21, -48, 2),
                                new Rennstrecke.Punkt(20, -50, 1, 90f), 2)),
                q(30, -45, 0, 31, -43, 2), OptionalInt.of(-61));
    }

    @Nested
    @DisplayName("die Ablage haelt den Vertrag")
    class AblageHaeltDenVertrag extends RennVertrag {

        @Override
        protected Rennablage ablage() {
            return new SpeicherRennen();
        }
    }

    @Nested
    @DisplayName("die Strecke")
    class Strecke {

        @Test
        @DisplayName("S1 - eine Strecke ohne Tor wird abgewiesen")
        void ohneTor() {
            assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("leer",
                    Rennstrecke.Art.BOOT, "Leer", q(0, 0, 0, 1, 1, 1),
                    List.of(new Rennstrecke.Punkt(0, 0, 0, 0f)), List.of(),
                    q(0, 0, 0, 1, 1, 1), OptionalInt.empty()));
        }

        @Test
        @DisplayName("S2 - ein Lauf braucht je Tor einen zurueck-Punkt und Abschnitt 1 bis 3")
        void laufTore() {
            assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("lauf",
                    Rennstrecke.Art.LAUF, "Lauf", q(0, 0, 0, 1, 1, 1), List.of(),
                    List.of(new Rennstrecke.Tor(q(5, 0, 0, 5, 1, 1), Optional.empty(), 1)),
                    q(9, 0, 0, 9, 1, 1), OptionalInt.empty()));
            assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("lauf",
                    Rennstrecke.Art.LAUF, "Lauf", q(0, 0, 0, 1, 1, 1), List.of(),
                    List.of(Rennstrecke.Tor.lauf(q(5, 0, 0, 5, 1, 1),
                            new Rennstrecke.Punkt(5, 0, 0, 0f), 4)),
                    q(9, 0, 0, 9, 1, 1), OptionalInt.empty()));
        }

        @Test
        @DisplayName("S3 - ein Boot braucht einen Liegeplatz und hat keine Absturzhoehe")
        void bootRegeln() {
            assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("boot",
                    Rennstrecke.Art.BOOT, "Boot", q(0, 0, 0, 1, 1, 1), List.of(),
                    List.of(Rennstrecke.Tor.boot(q(5, 0, 0, 5, 1, 1))),
                    q(0, 0, 0, 1, 1, 1), OptionalInt.empty()));
            assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("boot",
                    Rennstrecke.Art.BOOT, "Boot", q(0, 0, 0, 1, 1, 1),
                    List.of(new Rennstrecke.Punkt(0, 0, 0, 0f)),
                    List.of(Rennstrecke.Tor.boot(q(5, 0, 0, 5, 1, 1))),
                    q(0, 0, 0, 1, 1, 1), OptionalInt.of(-50)));
        }

        @Test
        @DisplayName("S4 - Name, Titel und Groesse haben Grenzen")
        void grenzen() {
            assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("9regatta",
                    Rennstrecke.Art.BOOT, "R", q(0, 0, 0, 1, 1, 1),
                    List.of(new Rennstrecke.Punkt(0, 0, 0, 0f)),
                    List.of(Rennstrecke.Tor.boot(q(5, 0, 0, 5, 1, 1))),
                    q(0, 0, 0, 1, 1, 1), OptionalInt.empty()));
            assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("regatta",
                    Rennstrecke.Art.BOOT, "x".repeat(31), q(0, 0, 0, 1, 1, 1),
                    List.of(new Rennstrecke.Punkt(0, 0, 0, 0f)),
                    List.of(Rennstrecke.Tor.boot(q(5, 0, 0, 5, 1, 1))),
                    q(0, 0, 0, 1, 1, 1), OptionalInt.empty()));
            assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("regatta",
                    Rennstrecke.Art.BOOT, "R", q(0, 0, 0, 1, 1, 1),
                    List.of(new Rennstrecke.Punkt(0, 0, 0, 0f)),
                    List.of(Rennstrecke.Tor.boot(q(0, 0, 0, 64, 64, 64))),
                    q(0, 0, 0, 1, 1, 1), OptionalInt.empty()),
                    "65 x 65 x 65 Bloecke sind mehr als 64 x 64 x 64");
        }
    }

    @Nested
    @DisplayName("der Lauf")
    class Lauf {

        @Test
        @DisplayName("L1 - im Start laeuft keine Zeit; sie beginnt beim Verlassen")
        void startBeimVerlassen() {
            Rennlauf lauf = Rennlauf.zeitfahren(regatta());

            assertEquals(Rennlauf.Ereignis.NICHTS, lauf.schritt(1.5, -59, 1.5, 2.5, -59, 1.5,
                    1_000L));
            assertEquals(0L, lauf.zeit(5_000L));
            assertEquals(Rennlauf.Ereignis.GESTARTET, lauf.schritt(4.5, -59, 1.5, 5.2, -59,
                    1.5, 6_000L));
            assertEquals(Rennlauf.Phase.LAEUFT, lauf.phase());
            assertEquals(4_000L, lauf.zeit(10_000L), "ab dem Verlassen, nicht ab dem Start");
        }

        @Test
        @DisplayName("L2 - Tore zaehlen nur in Reihenfolge, das Ziel nur nach dem letzten")
        void reihenfolge() {
            Rennlauf lauf = Rennlauf.zeitfahren(regatta());
            lauf.schritt(4.5, -59, 1.5, 5.5, -59, 1.5, 0L);

            assertEquals(Rennlauf.Ereignis.NICHTS, lauf.schritt(19.5, -59, 1.5, 20.5, -59, 1.5,
                    1_000L), "Tor 2 vor Tor 1 zaehlt nicht");
            assertEquals(0, lauf.toreGeschafft());
            assertEquals(Rennlauf.Ereignis.NICHTS, lauf.schritt(5.5, -59, 1.5, 3.5, -59, 1.5,
                    2_000L), "das Ziel vor dem letzten Tor zaehlt nicht");
            assertEquals(Rennlauf.Ereignis.TOR, lauf.schritt(9.5, -59, 1.5, 10.5, -59, 1.5,
                    3_000L));
            assertEquals(Rennlauf.Ereignis.TOR, lauf.schritt(19.5, -59, 1.5, 20.5, -59, 1.5,
                    4_000L));
            assertEquals(Rennlauf.Ereignis.ZIEL, lauf.schritt(5.5, -59, 1.5, 4.5, -59, 1.5,
                    9_000L), "Start und Ziel duerfen derselbe Quader sein");
            assertEquals(9_000L, lauf.zeit(99_000L), "die Zeit steht im Ziel");
            assertEquals(Rennlauf.Ereignis.NICHTS, lauf.schritt(4.5, -59, 1.5, 3.5, -59, 1.5,
                    10_000L));
        }

        @Test
        @DisplayName("L3 - ein Schritt UEBER ein duennes Tor hinweg zaehlt; mehrere Tore auch")
        void ueberspringen() {
            Rennlauf lauf = Rennlauf.zeitfahren(regatta());
            lauf.schritt(4.5, -59, 1.5, 5.5, -59, 1.5, 0L);

            assertEquals(Rennlauf.Ereignis.TOR, lauf.schritt(9.2, -59, 1.5, 10.9, -59, 1.5,
                    1_000L));
            assertEquals(Rennlauf.Ereignis.TOR, lauf.schritt(19.0, -59, 1.5, 21.4, -59, 1.5,
                    2_000L), "kein Ende in x 20, und doch durchfahren");
            assertEquals(2, lauf.toreGeschafft());
        }

        @Test
        @DisplayName("L4 - ein Schritt NEBEN dem Tor zaehlt nicht")
        void daneben() {
            Rennlauf lauf = Rennlauf.zeitfahren(regatta());
            lauf.schritt(4.5, -59, 1.5, 5.5, -59, 1.5, 0L);

            assertEquals(Rennlauf.Ereignis.NICHTS, lauf.schritt(9.5, -59, 6.5, 10.5, -59, 6.5,
                    1_000L), "z 6 liegt neben der Gasse");
            assertEquals(Rennlauf.Ereignis.NICHTS, lauf.schritt(9.5, -54.0, 1.5, 10.5, -54.0,
                    1.5, 1_000L), "darueber hinweg");
        }

        @Test
        @DisplayName("L5 - Kontrollpunkt und Abschnitt: wohin ein Absturz fuehrt")
        void kontrollpunkte() {
            Rennlauf lauf = Rennlauf.zeitfahren(turm());
            lauf.schritt(1.5, -59, 1.5, 3.5, -59, 1.5, 1_000L);

            assertEquals(Rennlauf.Phase.LAEUFT, lauf.phase());
            assertEquals(4_000L, lauf.zeit(5_000L));
            assertEquals(Optional.empty(), lauf.zurueck(), "vor dem ersten Tor: an den Start");
            assertEquals(1, lauf.abschnitt());
            lauf.schritt(9.5, -54, 1.5, 10.5, -54, 1.5, 6_000L);
            assertEquals(Optional.of(new Rennstrecke.Punkt(10, -55, 1, 90f)), lauf.zurueck());
            assertEquals(2, lauf.abschnitt());
        }
    }

    @Nested
    @DisplayName("das Rennbuch")
    class Buch {

        private SpeicherRennen ablage;
        private SpeicherKasse kasse;
        private SpeicherKosmetik kosmetik;

        @BeforeEach
        void anlegen() {
            ablage = new SpeicherRennen();
            kasse = new SpeicherKasse(0L);
            kosmetik = new SpeicherKosmetik();
        }

        private Rennbuch buch(Zug zug, Rennwerte werte, Instant jetzt, ZoneId zone) {
            return new Rennbuch(ablage, Rennverzeichnis.ausStrecken(List.of(regatta(),
                    turm())), werte, kasse, kosmetik, () -> Kosmetikwerte.VORGABE, zug,
                    () -> zone, Clock.fixed(jetzt, UTC));
        }

        private Rennbuch buch(Instant jetzt) {
            return buch(new Speicherzug(), WERTE, jetzt, UTC);
        }

        @Test
        @DisplayName("B1 - das erste Ziel zahlt die Mark seiner Art, ein zweites nichts")
        void erstesZielEinmal() {
            Rennbuch buch = buch(MITTAGS);

            Rennbuch.Zieleinlauf erster = buch.ziel(ANNA, regatta(), 60_000L);

            assertEquals(Rennbuch.Bescheid.EINGETRAGEN, erster.bescheid());
            assertTrue(erster.erstesZiel());
            assertTrue(erster.bestzeit(), "die erste Zeit ist eine Bestzeit");
            assertEquals(11L, erster.mark());
            assertEquals(1, erster.platz());
            assertEquals(11L, kasse.summeSeit(ANNA, Instant.EPOCH,
                    Buchungsgrund.RENNEN_BELOHNUNG), "unter dem eigenen Grund");

            Rennbuch.Zieleinlauf zweiter = buch.ziel(ANNA, regatta(), 55_000L);

            assertFalse(zweiter.erstesZiel());
            assertEquals(0L, zweiter.mark());
            assertTrue(zweiter.bestzeit(), "schneller - eine neue Bestzeit");
            assertEquals(Optional.of(60_000L), zweiter.vorher());
            assertEquals(11L, kasse.guthaben(ANNA), "eine neue Bestzeit bringt nichts extra");
            assertFalse(buch.ziel(ANNA, regatta(), 70_000L).bestzeit());

            assertEquals(22L, buch.ziel(ANNA, turm(), 90_000L).mark(),
                    "die andere Strecke hat ihr eigenes erstes Ziel");
        }

        @Test
        @DisplayName("B2 - eine Strecke unter je-strecke zahlt ihre eigene Belohnung")
        void jeStrecke() {
            Rennbuch buch = buch(new Speicherzug(), WERTE.mitStrecken(Map.of("regatta",
                    new Rennwerte.Paar(new Rennwerte.Belohnung(77L),
                            new Rennwerte.Belohnung(0L)))), MITTAGS, UTC);

            assertEquals(77L, buch.ziel(ANNA, regatta(), 60_000L).mark());
            assertEquals(22L, buch.ziel(ANNA, turm(), 60_000L).mark(), "turm bleibt bei der Art");
        }

        @Test
        @DisplayName("B20 - ein Wertungslauf bucht sein Startgeld genau einmal, unter eigenem Grund")
        void startgeldEinmal() {
            kasse.gutschreiben(ANNA, 250L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
            Rennbuch buch = buch(new Speicherzug(), WERTE.mitStartgeld(100L,
                    Map.of("turm", 40L)), MITTAGS, UTC);

            assertEquals(100L, buch.startgeld(regatta()));
            assertEquals(40L, buch.startgeld(turm()), "je Strecke ueberschrieben");
            assertEquals(Rennbuch.Zahlung.BEZAHLT, buch.zahleStartgeld(ANNA, regatta()));
            assertEquals(150L, kasse.guthaben(ANNA));
            assertEquals(-100L, kasse.summeSeit(ANNA, Instant.EPOCH,
                    Buchungsgrund.RENNEN_WERTUNG));
            assertEquals(0L, kasse.summeSeit(ANNA, Instant.EPOCH, Buchungsgrund.RENNEN_START),
                    "nicht der Topf-Grund des Bootsrennens");
            assertEquals(Rennbuch.Zahlung.BEZAHLT, buch.zahleStartgeld(ANNA, turm()));
            assertEquals(110L, kasse.guthaben(ANNA));
        }

        @Test
        @DisplayName("B21 - zu wenig Mark: Absage ohne Buchung; Startgeld 0: gratis ohne Buchung")
        void startgeldAbsageUndGratis() {
            kasse.gutschreiben(ANNA, 99L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
            Rennbuch buch = buch(new Speicherzug(), WERTE.mitStartgeld(100L,
                    Map.of("turm", 0L)), MITTAGS, UTC);

            assertEquals(Rennbuch.Zahlung.ZU_WENIG, buch.zahleStartgeld(ANNA, regatta()));
            assertEquals(99L, kasse.guthaben(ANNA));
            assertEquals(0L, kasse.summeSeit(ANNA, Instant.EPOCH,
                    Buchungsgrund.RENNEN_WERTUNG), "keine Buchung");
            assertEquals(Rennbuch.Zahlung.GRATIS, buch.zahleStartgeld(ANNA, turm()));
            assertEquals(99L, kasse.guthaben(ANNA));
        }

        @Test
        @DisplayName("B22 - die Erstattung gibt genau den Betrag zurueck, unter eigenem Grund")
        void startgeldErstattet() {
            kasse.gutschreiben(ANNA, 100L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
            Rennbuch buch = buch(new Speicherzug(), WERTE.mitStartgeld(100L, Map.of()),
                    MITTAGS, UTC);
            assertEquals(Rennbuch.Zahlung.BEZAHLT, buch.zahleStartgeld(ANNA, regatta()));

            assertTrue(buch.erstatteStartgeld(ANNA, 100L));

            assertEquals(100L, kasse.guthaben(ANNA));
            assertEquals(100L, kasse.summeSeit(ANNA, Instant.EPOCH,
                    Buchungsgrund.RENNEN_WERTUNG_ERSTATTET));
        }

        @Test
        @DisplayName("B23 - ein Startgeld ausserhalb 0 bis Hoechstbetrag wird abgewiesen")
        void startgeldGrenzen() {
            assertThrows(IllegalArgumentException.class, () -> WERTE.mitStartgeld(-1L,
                    Map.of()));
            assertThrows(IllegalArgumentException.class, () -> WERTE.mitStartgeld(0L,
                    Map.of("turm", Rennwerte.HOECHSTER_BETRAG + 1L)));
            assertEquals(0L, WERTE.startgeld(), "ohne Angabe gratis");
            assertEquals(Rennwerte.VORGABE_STARTGELD, Rennwerte.VORGABE.startgeld());
        }

        @Test
        @DisplayName("B3 - im Zug zuerst Zeit und Marke, dann das Geld")
        void reihenfolgeImZug() {
            Zugattrappe zug = new Zugattrappe(new Speicherzug());
            Rennablage beobachtet = zug.um(Rennablage.class, "rennen", ablage);
            Kasse kasseBeobachtet = zug.um(Kasse.class, "kasse", kasse);
            Rennbuch buch = new Rennbuch(beobachtet, Rennverzeichnis.ausStrecken(
                    List.of(regatta())), WERTE, kasseBeobachtet, kosmetik,
                    () -> Kosmetikwerte.VORGABE, zug, () -> UTC, Clock.fixed(MITTAGS, UTC));
            zug.neu();

            buch.ziel(ANNA, regatta(), 60_000L);

            assertEquals(List.of(Zugattrappe.BEGINN, "rennen.merkeZeit",
                    "rennen.merkeErstesZiel", "kasse.gutschreiben", Zugattrappe.ENDE),
                    zug.mitschrift());
        }

        @Test
        @DisplayName("B4 - wirft die Kasse, ist es GESTOERT - und gezahlt wird nie doppelt")
        void gestoert() {
            Zugattrappe zug = new Zugattrappe(new Speicherzug());
            Rennablage beobachtet = zug.um(Rennablage.class, "rennen", ablage);
            Rennbuch buch = new Rennbuch(beobachtet, Rennverzeichnis.ausStrecken(
                    List.of(regatta())), WERTE, kasse, kosmetik, () -> Kosmetikwerte.VORGABE,
                    zug, () -> UTC, Clock.fixed(MITTAGS, UTC));
            zug.neu();
            IllegalStateException kaputt = new IllegalStateException("Ablage weg");
            zug.wirftNach(2, kaputt);

            Rennbuch.Zieleinlauf einlauf = buch.ziel(ANNA, regatta(), 60_000L);

            assertEquals(Rennbuch.Bescheid.GESTOERT, einlauf.bescheid());
            assertSame(kaputt, einlauf.stoerung().orElseThrow());
            assertEquals(0L, kasse.guthaben(ANNA));
            // Die Speicherfassung nimmt die Marke nicht zurueck - der naechste Einlauf zahlt
            // dann nicht, und das ist die sichere Richtung.
            assertFalse(buch.ziel(ANNA, regatta(), 60_000L).erstesZiel());
            assertEquals(0L, kasse.guthaben(ANNA));
        }

        @Test
        @DisplayName("B5 - der Wochenbeste bekommt Preis und Kosmetik, einmal je Woche")
        void wochenbester() {
            // Montag, 30.11.: Anna 50 s, Bert 40 s. Dann Montag, 07.12.: abschliessen.
            Instant montag = Instant.parse("2026-11-30T10:00:00Z");
            buch(montag).ziel(ANNA, regatta(), 50_000L);
            buch(montag).ziel(BERT, regatta(), 40_000L);
            buch(montag).ziel(ANNA, turm(), 30_000L);
            Instant naechsterMontag = Instant.parse("2026-12-07T00:05:00Z");
            long vorher = kasse.guthaben(BERT);

            Rennbuch.Wochenabschluss abschluss = buch(naechsterMontag)
                    .schliesseWochen(naechsterMontag);

            assertEquals(List.of(), abschluss.stoerungen());
            assertEquals(2, abschluss.preise().size(), "regatta und turm");
            Rennbuch.Wochenpreis regatta = abschluss.preise().stream()
                    .filter(preis -> preis.strecke().schluessel().equals("regatta"))
                    .findFirst().orElseThrow();
            assertEquals(BERT, regatta.spieler());
            assertEquals(LocalDate.of(2026, 11, 30), regatta.woche());
            assertEquals(100L, kasse.guthaben(BERT) - vorher);
            assertEquals(Optional.of("titel-wanderer"), regatta.kosmetik());
            assertEquals("titel-wanderer", kosmetik.besitz(BERT).getFirst().posten());

            assertEquals(List.of(), buch(naechsterMontag).schliesseWochen(naechsterMontag)
                    .preise(), "der zweite Abschluss zahlt nichts");
            assertEquals(100L, kasse.guthaben(BERT) - vorher);
        }

        @Test
        @DisplayName("B6 - die laufende Woche zahlt nicht; eine verpasste wird nachgeholt")
        void nachholen() {
            buch(MITTAGS).ziel(ANNA, regatta(), 50_000L);

            assertEquals(List.of(), buch(MITTAGS).schliesseWochen(MITTAGS).preise(),
                    "die Woche laeuft noch");
            Instant spaeter = MITTAGS.plusSeconds(17L * 24L * 3600L);

            assertEquals(1, buch(spaeter).schliesseWochen(spaeter).preise().size(),
                    "zwei Wochen spaeter wird die Woche nachgeholt");
        }

        @Test
        @DisplayName("B7 - die Woche haengt an der eingestellten Zone")
        void zone() {
            // Sonntag 23:30 UTC ist in Berlin schon Montag.
            Instant sonntagnacht = Instant.parse("2026-12-06T23:30:00Z");

            assertEquals(LocalDate.of(2026, 11, 30), buch(new Speicherzug(), WERTE,
                    sonntagnacht, UTC).wocheVon(sonntagnacht));
            assertEquals(LocalDate.of(2026, 12, 7), buch(new Speicherzug(), WERTE,
                    sonntagnacht, ZoneId.of("Europe/Berlin")).wocheVon(sonntagnacht));
        }

        @Test
        @DisplayName("B8 - zuruecksetzen laesst das erste Ziel erneut zahlen")
        void zuruecksetzen() {
            Rennbuch buch = buch(MITTAGS);
            buch.ziel(ANNA, regatta(), 60_000L);

            assertEquals(3, buch.setzeZurueck(ANNA, regatta()));

            assertEquals(Optional.empty(), buch.bestzeit(ANNA, regatta()));
            assertEquals(11L, buch.ziel(ANNA, regatta(), 60_000L).mark());
            assertEquals(22L, kasse.guthaben(ANNA));
        }
    }

    @Nested
    @DisplayName("die geplanten Bootsrennen")
    class Regatten {

        /** Samstags 18:00 UTC, Anmeldung 30 Minuten vorher, eigene Zahlen. */
        private final Rennplan plan = new Rennplan(true, "regatta",
                Set.of(DayOfWeek.SATURDAY), LocalTime.of(18, 0), 30, 100L, 50L,
                List.of(60, 40), 2, 5, 10, 0);

        private final Instant anmeldung = Instant.parse("2026-12-05T17:40:00Z");

        private SpeicherRennen ablage;
        private SpeicherKasse kasse;

        @BeforeEach
        void anlegen() {
            ablage = new SpeicherRennen();
            kasse = new SpeicherKasse(0L);
            for (UUID wer : List.of(ANNA, BERT, CARL)) {
                kasse.gutschreiben(wer, 1_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
            }
        }

        private Regattabuch buch(Rennplan welcher, Instant jetzt, Rennstrecke... strecken) {
            return new Regattabuch(ablage, Rennverzeichnis.ausStrecken(List.of(strecken)),
                    welcher, kasse, new Speicherzug(), () -> UTC, Clock.fixed(jetzt, UTC));
        }

        private Regattabuch buch(Instant jetzt) {
            return buch(plan, jetzt, regatta());
        }

        @Test
        @DisplayName("P1 - ein Startsignal um 00:10 oeffnet die Anmeldung am Vortag")
        void ueberMitternacht() {
            Rennplan frueh = new Rennplan(true, "regatta", Set.of(DayOfWeek.SUNDAY),
                    LocalTime.of(0, 10), 30, 0L, 0L, List.of(100), 1, 5, 10, 0);
            Instant samstagnacht = Instant.parse("2026-12-05T23:45:00Z");

            Rennplan.Regatta regatta = frueh.aktuell(samstagnacht, UTC).orElseThrow();

            assertEquals(LocalDate.of(2026, 12, 6), regatta.tag());
            assertTrue(regatta.anmeldungOffen(samstagnacht));
            assertEquals("regatta@2026-12-06T00:10:00Z", regatta.schluessel());
        }

        @Test
        @DisplayName("P2 - anmelden nur im Fenster, einmal, mit Startgeld, bis die Plaetze voll sind")
        void anmelden() {
            assertEquals(Regattabuch.Bescheid.GESCHLOSSEN,
                    buch(MITTAGS).meldeAn(ANNA).bescheid(), "vor dem Fenster");

            Regattabuch.Entscheid anna = buch(anmeldung).meldeAn(ANNA);

            assertEquals(Regattabuch.Bescheid.ANGEMELDET, anna.bescheid());
            assertEquals(150L, anna.topf(), "Startgeld plus Zuschuss");
            assertEquals(900L, kasse.guthaben(ANNA));
            assertEquals(100L, kasse.summeSeit(ANNA, Instant.EPOCH, Buchungsgrund.RENNEN_START)
                    * -1L, "unter dem eigenen Grund");
            assertEquals(Regattabuch.Bescheid.SCHON_DABEI,
                    buch(anmeldung).meldeAn(ANNA).bescheid());
            assertEquals(900L, kasse.guthaben(ANNA), "zweimal dabei kostet einmal");
            assertEquals(Regattabuch.Bescheid.ANGEMELDET,
                    buch(anmeldung).meldeAn(BERT).bescheid());
            assertEquals(Regattabuch.Bescheid.VOLL, buch(anmeldung).meldeAn(CARL).bescheid(),
                    "die Strecke hat zwei Liegeplaetze");
            assertEquals(Regattabuch.Bescheid.GESCHLOSSEN,
                    buch(Instant.parse("2026-12-05T18:00:00Z")).meldeAn(CARL).bescheid(),
                    "ab dem Startsignal meldet sich niemand mehr an");
        }

        @Test
        @DisplayName("P3 - zu wenig Mark und keine Bootsstrecke: nichts geschieht")
        void absagen() {
            UUID arm = new UUID(0L, 9L);
            Regattabuch.Entscheid entscheid = buch(anmeldung).meldeAn(arm);

            assertEquals(Regattabuch.Bescheid.ZU_WENIG_MARK, entscheid.bescheid());
            assertEquals(100L, entscheid.startgeld());
            assertEquals(Regattabuch.Bescheid.AUS,
                    buch(plan, anmeldung, turm()).meldeAn(ANNA).bescheid(),
                    "regatta gibt es nicht - der Lauf ist keine Bootsstrecke");
            assertEquals(1_000L, kasse.guthaben(ANNA));
        }

        @Test
        @DisplayName("P4 - die Abrechnung verteilt den Topf nach der Zielreihenfolge, einmal")
        void abrechnen() {
            buch(anmeldung).meldeAn(ANNA);
            buch(anmeldung).meldeAn(BERT);
            Rennplan.Regatta regatta = plan.aktuell(anmeldung, UTC).orElseThrow();
            Instant danach = Instant.parse("2026-12-05T18:07:00Z");

            Regattabuch.Entscheid entscheid = buch(danach).rechneAb(regatta,
                    List.of(BERT, CARL, ANNA));

            assertEquals(Regattabuch.Bescheid.ABGERECHNET, entscheid.bescheid());
            assertEquals(250L, entscheid.topf(), "zwei Startgelder plus Zuschuss");
            assertEquals(List.of(new Regattabuch.Gewinner(BERT, 1, 150L),
                    new Regattabuch.Gewinner(ANNA, 2, 100L)), entscheid.gewinner(),
                    "Carl war nicht angemeldet und bekommt keinen Platz");
            assertEquals(1_050L, kasse.guthaben(BERT));
            assertEquals(1_000L, kasse.guthaben(ANNA));
            assertEquals(Regattabuch.Bescheid.SCHON_ABGERECHNET,
                    buch(danach).rechneAb(regatta, List.of(BERT)).bescheid());
            assertEquals(1_050L, kasse.guthaben(BERT), "der zweite Takt zahlt nicht");
        }

        @Test
        @DisplayName("P5 - niemand im Ziel: das Rennen faellt aus, jedes Startgeld geht zurueck")
        void niemandImZiel() {
            buch(anmeldung).meldeAn(ANNA);
            buch(anmeldung).meldeAn(BERT);
            Rennplan.Regatta regatta = plan.aktuell(anmeldung, UTC).orElseThrow();

            Regattabuch.Entscheid entscheid = buch(anmeldung).rechneAb(regatta, List.of(CARL));

            assertEquals(Regattabuch.Bescheid.ERSTATTET, entscheid.bescheid());
            assertEquals(List.of(ANNA, BERT), List.copyOf(entscheid.erstattet().keySet()));
            assertEquals(List.of(100L, 100L), List.copyOf(entscheid.erstattet().values()));
            assertEquals(1_000L, kasse.guthaben(ANNA));
            assertEquals(1_000L, kasse.guthaben(BERT), "der Zuschuss wird nicht gezahlt");
            assertTrue(ablage.istAbgerechnet(regatta.schluessel()));
        }

        @Test
        @DisplayName("P7 - wer kein Boot bekam, bekommt sein Startgeld zurueck und zaehlt nicht")
        void keinBoot() {
            buch(anmeldung).meldeAn(ANNA);
            buch(anmeldung).meldeAn(BERT);
            Rennplan.Regatta regatta = plan.aktuell(anmeldung, UTC).orElseThrow();

            Regattabuch.Entscheid zurueck = buch(anmeldung).gibZurueck(regatta, BERT);

            assertEquals(Regattabuch.Bescheid.ERSTATTET, zurueck.bescheid());
            assertEquals(Map.of(BERT, 100L), zurueck.erstattet());
            assertEquals(1_000L, kasse.guthaben(BERT));
            assertEquals(Regattabuch.Bescheid.NIEMAND_DABEI,
                    buch(anmeldung).gibZurueck(regatta, BERT).bescheid(), "nie doppelt");
            Regattabuch.Entscheid abrechnung = buch(anmeldung).rechneAb(regatta,
                    List.of(BERT, ANNA));
            assertEquals(150L, abrechnung.topf(), "Berts Startgeld liegt nicht mehr im Topf");
            assertEquals(List.of(new Regattabuch.Gewinner(ANNA, 1, 90L)),
                    abrechnung.gewinner(), "Bert hat keinen Platz mehr");
        }

        @Test
        @DisplayName("P6 - die Nachlese erstattet ein Rennen, das nie lief - nicht das laufende")
        void nachlese() {
            buch(anmeldung).meldeAn(ANNA);
            Rennplan.Regatta regatta = plan.aktuell(anmeldung, UTC).orElseThrow();
            Instant tagDanach = Instant.parse("2026-12-06T12:00:00Z");

            assertEquals(List.of(), buch(tagDanach).raeumeAuf(
                    Optional.of(regatta.schluessel())), "das laufende bleibt");
            List<Regattabuch.Entscheid> erledigt = buch(tagDanach).raeumeAuf(Optional.empty());

            assertEquals(1, erledigt.size());
            assertEquals(Regattabuch.Bescheid.ERSTATTET, erledigt.getFirst().bescheid());
            assertEquals(1_000L, kasse.guthaben(ANNA));
            assertEquals(List.of(), buch(tagDanach).raeumeAuf(Optional.empty()),
                    "einmal erstattet ist erledigt");
        }
    }
}
