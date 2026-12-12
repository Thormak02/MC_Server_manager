package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Was jede {@link Berichtsablage} einhalten muss - egal ob im Speicher oder in MariaDB. */
public abstract class BerichtVertrag {

    /** Mit Millisekunden: So genau ist die Spalte. */
    protected static final Instant MITTAGS = Instant.parse("2026-12-07T11:00:00.123Z");

    protected static final LocalDate SONNTAG = LocalDate.of(2026, 12, 13);

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);
    private static final UUID STADT = new UUID(0L, 3L);
    private static final UUID BUND = new UUID(0L, 4L);

    /** Die Ablage dieser Probe - bei jedem Aufruf dieselbe, am Anfang leer. */
    protected abstract Berichtsablage ablage();

    /**
     * Bucht auf das Konto, Stand und Zeile. Der Grund ist Text, weil es auch einen geben muss,
     * den diese Fassung nicht kennt.
     *
     * @return die Nummer der Buchung
     */
    protected abstract long buche(UUID konto, Instant zeitpunkt, String grund, long betrag);

    /** Aendert nur den Stand eines Kontos, das es schon gibt. */
    protected abstract void aendereOhneBuchung(UUID konto, long betrag);

    /** Ab jetzt gehoert dieses Konto einer lebenden Freistadt. */
    protected abstract void gruendeStadt(UUID kasse);

    /** Die Stadt ist weg, ihr Konto bleibt stehen. */
    protected abstract void loeseStadtAuf(UUID kasse);

    /** Die Stadt mit dieser Kasse ist Mitglied des Buendnisses mit diesem Konto [C40]. */
    protected abstract void gruendeBuendnis(UUID buendnis, UUID stadtkasse);

    /** Eine Zeile Spielzeit; ohne {@code taetig} war der Spieler nur anwesend. */
    protected abstract void spielt(UUID spieler, LocalDate tag, boolean taetig);

    /** Was zu dieser Woche geschrieben steht: Schluessel auf Summe. */
    protected abstract Map<String, Long> gruppen(LocalDate bis);

    protected abstract Set<Warenpreis> preise(LocalDate tag);

    private static Wirtschaftswoche woche(LocalDate bis) {
        return new Wirtschaftswoche(bis.minusDays(6), bis, 1234L, 5, 99L);
    }

    @Test
    @DisplayName("Die letzte Woche ist die mit dem spaetesten Tag, nicht die zuletzt geschriebene")
    void letzteWoche() {
        assertTrue(ablage().letzteWoche().isEmpty());

        ablage().schliesseAb(woche(SONNTAG), Map.of());
        ablage().schliesseAb(woche(SONNTAG.minusWeeks(1)), Map.of());

        assertEquals(woche(SONNTAG), ablage().letzteWoche().orElseThrow());
    }

    @Test
    @DisplayName("Eine Woche steht mit ihren Gruppen da, und nur mit ihren")
    void wocheMitGruppen() {
        ablage().schliesseAb(woche(SONNTAG),
                Map.of(Wirtschaftsgruppe.BODEN, -400_000L, Wirtschaftsgruppe.ARBEIT, 12L));
        ablage().schliesseAb(woche(SONNTAG.plusWeeks(1)),
                Map.of(Wirtschaftsgruppe.SONSTIGES, 0L));

        assertEquals(Map.of("boden", -400_000L, "arbeit", 12L), gruppen(SONNTAG));
        assertEquals(Map.of("sonstiges", 0L), gruppen(SONNTAG.plusWeeks(1)));
    }

    @Test
    @DisplayName("Dieselbe Woche geht kein zweites Mal hinein, auch keine ihrer Gruppen")
    void wocheNurEinmal() {
        ablage().schliesseAb(woche(SONNTAG), Map.of(Wirtschaftsgruppe.BODEN, 1L));

        Wirtschaftswoche andere = new Wirtschaftswoche(SONNTAG, SONNTAG, 7L, 7, 7L);
        for (Map<Wirtschaftsgruppe, Long> neue : List.of(Map.of(Wirtschaftsgruppe.ARBEIT, 3L),
                Map.of(Wirtschaftsgruppe.BODEN, 2L, Wirtschaftsgruppe.ARBEIT, 3L))) {
            assertThrows(IllegalStateException.class, () -> ablage().schliesseAb(andere, neue));
        }

        assertEquals(woche(SONNTAG), ablage().letzteWoche().orElseThrow());
        assertEquals(Map.of("boden", 1L), gruppen(SONNTAG));
    }

    @Test
    @DisplayName("Buchungen kommen nach Nummer, erst NACH der genannten und hoechstens so viele")
    void buchungenNach() {
        long erste = buche(ANNA, MITTAGS, "tagesbonus", 10L);
        long zweite = buche(BERT, MITTAGS.minusSeconds(5L), "gibt_es_noch_nicht", 10L);
        long dritte = buche(ANNA, MITTAGS.plusMillis(1L), "laden_miete", -3L);
        buche(ANNA, MITTAGS, "tagesbonus", 4L);

        assertEquals(List.of(
                        new Berichtsablage.Zeile(zweite, BERT, MITTAGS.minusSeconds(5L),
                                "gibt_es_noch_nicht", 10L),
                        new Berichtsablage.Zeile(dritte, ANNA, MITTAGS.plusMillis(1L),
                                "laden_miete", -3L)),
                ablage().buchungenNach(erste, 2));
    }

    @Test
    @DisplayName("Die letzte Buchung bis zu einem Zeitpunkt - er selbst zaehlt mit")
    void letzteBuchungBis() {
        assertEquals(0L, ablage().letzteBuchungBis(MITTAGS));
        buche(ANNA, MITTAGS.minusSeconds(60L), "tagesbonus", 1L);
        long genau = buche(ANNA, MITTAGS, "tagesbonus", 1L);
        buche(ANNA, MITTAGS.plusMillis(1L), "tagesbonus", 1L);

        assertEquals(genau, ablage().letzteBuchungBis(MITTAGS));
        assertEquals(0L, ablage().letzteBuchungBis(MITTAGS.minusSeconds(61L)));
    }

    @Test
    @DisplayName("Die Geldmenge kennt keine Stadtkasse und nichts, was spaeter gebucht ist")
    void geldmengeOhneStadt() {
        gruendeStadt(STADT);
        buche(STADT, MITTAGS, "stadtkasse_gebuehr", 700L);
        long id = buche(ANNA, MITTAGS, "eroeffnung", 1_000L);
        buche(BERT, MITTAGS, "eroeffnung", 1_000L);
        buche(STADT, MITTAGS, "stadtkasse_gebuehr", 70L);
        buche(ANNA, MITTAGS, "gibt_es_noch_nicht", 5L);

        assertEquals(1_000L, ablage().geldmengeNach(id));
        assertEquals(2_005L, ablage().geldmengeNach(Long.MAX_VALUE));
    }

    @Test
    @DisplayName("Eine Stadt, die erst danach endet, aendert die Geldmenge davor nicht")
    void geldmengeMitAufgeloesterStadt() {
        gruendeStadt(STADT);
        buche(STADT, MITTAGS, "stadtkasse_gebuehr", 700L);
        long id = buche(ANNA, MITTAGS, "eroeffnung", 1_000L);
        buche(STADT, MITTAGS, "stadtkasse_abgehoben", -700L);
        buche(ANNA, MITTAGS, "stadtkasse_ausgezahlt", 700L);
        loeseStadtAuf(STADT);

        assertEquals(1_000L, ablage().geldmengeNach(id));
    }

    @Test
    @DisplayName("40c-17 Buendniskasse: Einzahlen, Spenden, Auszahlen sind nie Mark ohne Buchung")
    void buendniskasseIstKeinSpielergeld() {
        gruendeStadt(STADT);
        gruendeBuendnis(BUND, STADT);
        buche(STADT, MITTAGS, "stadtkasse_gebuehr", 700L);
        long id = buche(ANNA, MITTAGS, "eroeffnung", 1_000L);
        long vorher = ablage().geldmengeNach(id);
        // /buendnis einzahlen 100 (aus der Stadtkasse)
        buche(STADT, MITTAGS, "stadtkasse_an_buendnis", -100L);
        buche(BUND, MITTAGS, "buendniskasse_eingang", 100L);
        // /buendnis spenden 40 (privat)
        buche(ANNA, MITTAGS, "buendnis_spende", -40L);
        buche(BUND, MITTAGS, "buendniskasse_eingang", 40L);
        // /buendnis auszahlen STADT 30
        buche(BUND, MITTAGS, "buendniskasse_ausgang", -30L);
        buche(STADT, MITTAGS, "stadtkasse_von_buendnis", 30L);

        // Das Netto so, wie das Berichtsbuch es zaehlt: ohne STADTKASSEN und TREUHAND.
        Map<Wirtschaftsgruppe, Long> netto = new java.util.EnumMap<>(Wirtschaftsgruppe.class);
        for (Berichtsablage.Zeile zeile : ablage().buchungenNach(id, 100)) {
            Wirtschaftsgruppe gruppe = Berichtsregel.gruppe(zeile.grund()).orElseThrow();
            if (gruppe != Wirtschaftsgruppe.STADTKASSEN && gruppe != Wirtschaftsgruppe.TREUHAND) {
                netto.merge(gruppe, zeile.betrag(), Long::sum);
            }
        }
        assertEquals(Map.of(Wirtschaftsgruppe.UMLAUF, -40L), netto);
        assertEquals(960L, ablage().geldmengeNach(Long.MAX_VALUE));
        assertEquals(0L, Berichtsregel.ungebucht(vorher, netto,
                ablage().geldmengeNach(Long.MAX_VALUE)));
    }

    @Test
    @DisplayName("Gemessen wird an den Kontostaenden: Geld ohne Buchung faellt auf")
    void geldmengeVomKontostand() {
        long id = buche(ANNA, MITTAGS, "eroeffnung", 1_000L);
        aendereOhneBuchung(ANNA, 50L);

        assertEquals(1_050L, ablage().geldmengeNach(id));
    }

    @Test
    @DisplayName("Aktiv ist, wer an einem der Tage taetig war, und jeder zaehlt einmal")
    void aktive() {
        LocalDate montag = SONNTAG.minusDays(6);
        spielt(ANNA, montag, true);
        spielt(ANNA, SONNTAG, true);
        spielt(BERT, SONNTAG, true);
        spielt(STADT, SONNTAG, false);
        spielt(new UUID(0L, 4L), montag.minusDays(1), true);
        spielt(new UUID(0L, 5L), SONNTAG.plusDays(1), true);

        assertEquals(2, ablage().aktive(montag, SONNTAG));
        assertEquals(1, ablage().aktive(montag, montag));
    }

    @Test
    @DisplayName("Ein zweiter Preislauf am selben Tag ersetzt die Ware und laesst die anderen")
    void preiseErsetzen() {
        Warenpreis stein = new Warenpreis("Stein", 150L, 3);
        ablage().schreibePreise(SONNTAG, List.of(stein, new Warenpreis("Diamant", 1L, 3)));
        ablage().schreibePreise(SONNTAG, List.of(new Warenpreis("Diamant", 90_000L, 4)));
        ablage().schreibePreise(SONNTAG.plusDays(1), List.of(new Warenpreis("Stein", 9L, 9)));

        assertEquals(Set.of(stein, new Warenpreis("Diamant", 90_000L, 4)), preise(SONNTAG));
    }
}
