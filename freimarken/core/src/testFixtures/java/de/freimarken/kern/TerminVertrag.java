package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Was jede {@link Terminablage} einhalten muss, im Speicher wie in MariaDB. */
public abstract class TerminVertrag {

    protected static final Instant JETZT = Instant.parse("2026-12-03T18:00:00Z");
    protected static final UUID LEITER = new UUID(0L, 1L);
    protected static final UUID ANNA = new UUID(0L, 2L);
    protected static final UUID BEN = new UUID(0L, 3L);

    private Terminablage ablage;

    /** Eine frische, leere Ablage. */
    protected abstract Terminablage ablage();

    @BeforeEach
    void frisch() {
        ablage = ablage();
    }

    private static Instant in(long minuten) {
        return JETZT.plusSeconds(minuten * 60L);
    }

    private Termin lege(String titel, long beginn, long ende) {
        return ablage.lege(titel, "", in(beginn), in(ende), LEITER, JETZT);
    }

    private static List<String> titel(List<Termin> termine) {
        return termine.stream().map(Termin::titel).toList();
    }

    @Test
    @DisplayName("Ein gelegter Termin steht unter seiner Nummer, wie er hineinging")
    void gelegt() {
        Termin erster = lege("Adventsbauen", 60, 120);
        Termin zweiter = ablage.lege("Konsole", "Text", in(5), in(6), null, JETZT);

        assertTrue(erster.nummer() > 0L && zweiter.nummer() > erster.nummer());
        assertEquals(new Termin(erster.nummer(), null, "Adventsbauen", "", in(60), in(120),
                null, LEITER, JETZT), erster);
        assertEquals(Optional.of(erster), ablage.hole(erster.nummer()));
        assertEquals(Optional.of(zweiter), ablage.hole(zweiter.nummer()));
        assertEquals(Optional.empty(), ablage.hole(zweiter.nummer() + 1L));
    }

    @Test
    @DisplayName("Umlaute, Emoji und die volle Laenge passen hinein")
    void volleLaenge() {
        String titel = Character.toString(0xE4) + Character.toString(0x1F384)
                + "x".repeat(Termin.LAENGSTER_TITEL - 3);
        String text = Character.toString(0xDF).repeat(Termin.LAENGSTE_BESCHREIBUNG);

        Termin termin = ablage.lege(titel, text, in(1), in(2), LEITER, JETZT);

        assertEquals(Optional.of(termin), ablage.hole(termin.nummer()));
        assertEquals(titel, termin.titel());
        assertEquals(text, termin.beschreibung());

        // Der Rand zaehlt nicht mit, also darf er auch die Spalte nicht sprengen.
        ablage.setzeFest("angeln", "  " + titel, " " + text, in(3), in(4), JETZT);
        assertEquals(titel, ablage.kommende(JETZT).getLast().titel());
    }

    private void abgewiesen(String titel, String text, Instant ende) {
        assertThrows(IllegalArgumentException.class,
                () -> ablage.lege(titel, text, in(10), ende, LEITER, JETZT));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.setzeFest("angeln", titel, text, in(10), ende, JETZT));
    }

    @Test
    @DisplayName("Was kein Termin waere, kommt nicht hinein, und alles bleibt lesbar")
    void unbrauchbar() {
        ablage.setzeFest("angeln", "Angeln", "alt", in(10), in(20), JETZT);
        List<Termin> vorher = ablage.kommende(JETZT);

        abgewiesen("Angeln", "eins" + (char) 10 + "zwei", in(20));
        abgewiesen("x".repeat(Termin.LAENGSTER_TITEL + 1), "", in(20));
        abgewiesen("Angeln", "", in(9));

        assertEquals(1, vorher.size());
        assertEquals(vorher, ablage.kommende(JETZT));
    }

    @Test
    @DisplayName("Beschreibung, Zeiten und Absage lassen sich aendern, nur an DIESEM Termin")
    void geaendert() {
        Termin einer = lege("einer", 60, 120);
        Termin anderer = lege("anderer", 60, 120);

        Termin neu = einer.mitBeschreibung("Treffpunkt Altfurt").mitZeit(in(90), in(91));
        ablage.aendere(neu);
        assertEquals(Optional.of(neu), ablage.hole(einer.nummer()));

        ablage.aendere(neu.abgesagt(in(7)));
        assertEquals(Optional.of(neu.abgesagt(in(7))), ablage.hole(einer.nummer()));
        assertEquals(Optional.of(anderer), ablage.hole(anderer.nummer()));
    }

    @Test
    @DisplayName("Kommend ist, was noch nicht zu Ende ist - nach Beginn, dann nach Nummer")
    void kommende() {
        Termin spaet = lege("spaet", 50, 60);
        lege("gleich A", 10, 20);
        lege("gleich B", 10, 15);
        lege("laeuft", -10, 1);
        lege("eben vorbei", -10, 0);
        ablage.aendere(spaet.abgesagt(JETZT));

        assertEquals(List.of("laeuft", "gleich A", "gleich B", "spaet"),
                titel(ablage.kommende(JETZT)));
    }

    @Test
    @DisplayName("Beendete: alle von Hand angelegten, nicht abgesagten, fruehstes Ende zuerst")
    void beendete() {
        lege("endet jetzt", -30, 0);
        lege("endete vorher", -20, -5);
        lege("vor Jahren", -2_000_000, -1_999_999);
        lege("laeuft", -5, 1);
        ablage.aendere(lege("abgesagt", -9, -4).abgesagt(in(-20)));
        ablage.setzeFest("wettbewerb", "fest", "", in(-9), in(-3), JETZT);

        assertEquals(List.of("vor Jahren", "endete vorher", "endet jetzt"),
                titel(ablage.beendete(JETZT)));
    }

    @Test
    @DisplayName("Zu einem Schluessel gibt es EINE Zeile, und sie behaelt ihre Nummer")
    void fest() {
        Termin vonHand = lege("von Hand", 5, 6);
        ablage.setzeFest("angeln", "Angeln", "alt", in(10), in(20), JETZT);
        ablage.setzeFest("bauen", "Bauen", "", in(30), in(40), JETZT);
        Termin angeln = ablage.kommende(JETZT).get(1);

        ablage.setzeFest("angeln", "Neu", "neu", in(12), in(22), in(1));

        assertEquals(List.of("von Hand", "Neu", "Bauen"), titel(ablage.kommende(JETZT)));
        assertEquals(Optional.of(new Termin(angeln.nummer(), "angeln", "Neu", "neu", in(12),
                in(22), null, null, JETZT)), ablage.hole(angeln.nummer()));
        assertEquals(Optional.of(vonHand), ablage.hole(vonHand.nummer()));

        ablage.setzeFest("angeln", "Neu", "neu", in(2), in(2), in(2));
        assertEquals(List.of("von Hand", "Bauen"), titel(ablage.kommende(in(2))));
    }

    @Test
    @DisplayName("Anmelden zaehlt je Spieler und Termin einmal, abmelden nimmt es zurueck")
    void anmeldungen() {
        long einer = lege("einer", 5, 6).nummer();
        long anderer = lege("anderer", 5, 6).nummer();

        assertTrue(ablage.meldeAn(einer, ANNA, JETZT));
        assertFalse(ablage.meldeAn(einer, ANNA, in(1)));
        assertTrue(ablage.meldeAn(einer, BEN, JETZT));
        assertTrue(ablage.meldeAn(anderer, ANNA, JETZT));
        assertEquals(2, ablage.anmeldungen(einer));

        ablage.meldeAb(einer, ANNA);
        ablage.meldeAb(einer, ANNA);
        assertEquals(1, ablage.anmeldungen(einer));
        assertEquals(1, ablage.anmeldungen(anderer));
        assertTrue(ablage.meldeAn(einer, ANNA, JETZT));
    }

    @Test
    @DisplayName("Geraeumt werden nur die Anmeldungen beendeter Termine")
    void geraeumt() {
        long vorbei = lege("vorbei", -5, 0).nummer();
        long laeuft = lege("laeuft", -5, 1).nummer();
        ablage.meldeAn(vorbei, ANNA, JETZT);
        ablage.meldeAn(laeuft, ANNA, JETZT);

        ablage.raeumeAnmeldungen(JETZT);

        assertEquals(0, ablage.anmeldungen(vorbei));
        assertEquals(1, ablage.anmeldungen(laeuft));
    }

    @Test
    @DisplayName("Preise stehen je Termin in ihrer Reihenfolge, die Summe geht ueber alle")
    void preise() {
        long einer = lege("einer", -5, 6).nummer();
        long anderer = lege("anderer", -5, 6).nummer();
        assertEquals(0L, ablage.preisSumme(JETZT));

        ablage.merkePreis(einer, BEN, 500L, LEITER, in(-1));
        ablage.merkePreis(einer, ANNA, 20L, null, JETZT);
        ablage.merkePreis(einer, BEN, 1L, LEITER, JETZT);
        ablage.merkePreis(anderer, ANNA, 4L, LEITER, in(1));

        assertEquals(List.of(new Terminablage.Preis(BEN, 500L),
                new Terminablage.Preis(ANNA, 20L), new Terminablage.Preis(BEN, 1L)),
                ablage.preise(einer));
        assertEquals(25L, ablage.preisSumme(JETZT));
        assertEquals(525L, ablage.preisSumme(in(-1)));
    }

    @Test
    @DisplayName("Verborgen ist er ueberall weg, nur in der Preissumme nicht")
    void verborgen() {
        Termin weg = lege("Beleidigung", -5, 6);
        Termin bleibt = lege("bleibt", -5, 6);
        for (Termin termin : List.of(weg, bleibt)) {
            ablage.meldeAn(termin.nummer(), ANNA, JETZT);
            ablage.merkePreis(termin.nummer(), ANNA, 10L, LEITER, JETZT);
        }

        assertTrue(ablage.verbirg(weg.nummer()));
        ablage.aendere(weg);

        assertEquals(Optional.empty(), ablage.hole(weg.nummer()));
        assertEquals(List.of(bleibt), ablage.kommende(JETZT));
        assertEquals(List.of(bleibt), ablage.beendete(in(6)));
        assertEquals(0, ablage.anmeldungen(weg.nummer()));
        assertEquals(List.of(), ablage.preise(weg.nummer()));
        assertEquals(20L, ablage.preisSumme(JETZT));
        assertEquals(1, ablage.anmeldungen(bleibt.nummer()));
        assertEquals(List.of(new Terminablage.Preis(ANNA, 10L)),
                ablage.preise(bleibt.nummer()));
        ablage.raeumeAnmeldungen(in(6));
    }

    @Test
    @DisplayName("Verbergen geht beliebig oft, aber nicht bei einer Nummer, die es nie gab")
    void nochmalVerborgen() {
        long nummer = lege("weg", 5, 6).nummer();

        assertFalse(ablage.verbirg(nummer + 1L));
        assertTrue(ablage.verbirg(nummer));
        assertTrue(ablage.verbirg(nummer));
        assertTrue(lege("neu", 5, 6).nummer() > nummer, "die Nummer kommt nicht wieder");
    }
}
