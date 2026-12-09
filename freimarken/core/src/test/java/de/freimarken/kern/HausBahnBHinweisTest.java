package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Beitrittshinweise im Hausbuch [09.12.2026, B8 Block 2]: EINE Regel legt beim Ereignis
 * einen ungelesenen Hinweis an (Sperre, Raeumung, Ende); eine Sperre wegen Steuerschuld nicht.
 */
class HausBahnBHinweisTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final LocalDate TAG0 = LocalDate.of(2026, 12, 7);

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final SpeicherHaushinweise hinweise = new SpeicherHaushinweise();
    private final Set<UUID> steuerschuldner = new HashSet<>();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "hof", "Am Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 0, 0, 5, 5, 5)), null, null, 0)),
            List.of("hof"), List.of()).verzeichnis();
    private int raeumungNach = 1;
    private final Hausbuch buch = buch();

    private Hausbuch buch() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("hof", 1_000L);
        // Die Raeumungsschranke liest der Lauf bei jedem Aufruf - eine Probe kann sie heben.
        Supplier<Hauswerte> werte = () -> new Hauswerte(true, raeumungNach, 1, 1, 8, stufen, 15);
        Hausbuch b = new Hausbuch(ablage, kasse, new Speicherzug(), werte,
                () -> verzeichnis, () -> TAG0.atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
        b.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return steuerschuldner.contains(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        b.gibHinweise(hinweise);
        return b;
    }

    private void mieten() {
        kasse.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(ANNA, "anker", 2_000L).bescheid());
    }

    private List<String> arten(UUID wer) {
        return hinweise.ungelesen(wer).stream()
                .map(h -> h.haus() + ":" + h.art().wort()).toList();
    }

    @Test
    @DisplayName("31nv - Lauf: Sperre (nur beim Uebergang, nicht jede Woche), dann Raeumung - je Ereignis genau ein Hinweis, nur an den Mieter")
    void sperreUndRaeumung() {
        // Drei Wochen Sperre bis zur Raeumung (wie die Vorgabe): der Lauf meldet dreimal
        // GESPERRT, der Abwesende liest die Sperre EINMAL.
        raeumungNach = 3;
        mieten();
        for (int woche = 1; woche <= 3; woche++) {
            assertEquals(Hausbuch.Ausgang.GESPERRT,
                    buch.laufe(TAG0.plusDays(7L * woche)).get(0).ausgang(), "Woche " + woche);
            assertEquals(List.of("anker:sperre"), arten(ANNA), "Woche " + woche);
        }
        assertEquals(Hausbuch.Ausgang.GERAEUMT,
                buch.laufe(TAG0.plusDays(28)).get(0).ausgang());
        assertEquals(List.of("anker:sperre", "anker:raeumung"), arten(ANNA));
        assertEquals(List.of(), arten(BERT));
        assertEquals(List.of(), buch.laufe(TAG0.plusDays(35)), "kein Vertrag, kein Posten");
        assertEquals(2, arten(ANNA).size(), "nichts doppelt");
    }

    @Test
    @DisplayName("31nw - Kuendigungsende und Team-Raeumung legen je einen Hinweis an; bezahlte Miete keinen")
    void endeUndTeam() {
        mieten();
        kasse.gutschreiben(ANNA, 1_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Ausgang.BEZAHLT,
                buch.laufe(TAG0.plusDays(7)).get(0).ausgang());
        assertEquals(List.of(), arten(ANNA));
        Instant gemietet = ablage.vonHaus("anker").orElseThrow().gemietetAm();
        assertEquals(Hausbuch.Bescheid.GUT, buch.kuendige(ANNA, "anker", gemietet).bescheid());
        assertEquals(Hausbuch.Ausgang.BEENDET,
                buch.laufe(TAG0.plusDays(14)).get(0).ausgang());
        assertEquals(List.of("anker:ende"), arten(ANNA));

        mieten();
        assertEquals(Hausbuch.Bescheid.GUT, buch.raeume("anker", "Probe").bescheid());
        assertEquals(List.of("anker:ende", "anker:raeumung"), arten(ANNA));
    }

    @Test
    @DisplayName("31nx - Sperre wegen STEUERschuld: kein Haus-Hinweis (die Steuerwache sagt es beim Beitritt)")
    void steuerschuldOhneHinweis() {
        mieten();
        kasse.gutschreiben(ANNA, 5_000L, Buchungsgrund.TAGESBONUS);
        steuerschuldner.add(ANNA);
        Hausbuch.Posten p = buch.laufe(TAG0.plusDays(7)).get(0);
        assertEquals(Hausbuch.Ausgang.GESPERRT, p.ausgang());
        assertEquals(Hausbuch.GRUND_STEUERSCHULD, p.grund());
        assertNull(Hausbuch.hinweisArt(p));
        assertEquals(List.of(), arten(ANNA));
    }

    @Test
    @DisplayName("31ny - Vermerken: nur die eigenen, nur ungelesene; je Ereignis (Haus und Art) fuer den Anwesenden")
    void vermerken() {
        mieten();
        buch.laufe(TAG0.plusDays(7));
        buch.laufe(TAG0.plusDays(14));
        List<Haushinweis> annas = buch.hinweise(ANNA);
        assertEquals(2, annas.size());
        assertEquals(0, buch.vermerkeHinweise(BERT, List.of(annas.get(0).id())), "fremde Nummer");
        assertEquals(1, buch.vermerkeHinweis(ANNA, "anker", Haushinweis.Art.RAEUMUNG));
        assertEquals(List.of("anker:sperre"), arten(ANNA));
        assertEquals(1, buch.vermerkeHinweise(ANNA, List.of(annas.get(0).id(),
                annas.get(1).id())), "der schon gelesene zaehlt nicht");
        assertEquals(List.of(), arten(ANNA));
        assertThrows(IllegalArgumentException.class, () -> Haushinweis.Art.ausWort("weg"));
        assertEquals(Haushinweis.Art.ENDE, Haushinweis.Art.ausWort("ende"));
    }
}
