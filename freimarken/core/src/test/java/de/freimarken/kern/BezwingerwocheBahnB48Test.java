package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerablage.Kampf;
import de.freimarken.kern.Gegnerablage.Stand;
import de.freimarken.kern.Gegnerablage.Weg;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Wochenbeste Bezwinger [13.12.2026, B48] - Abschluss, Riegel, Nachholen, Warten. */
@DisplayName("48b Wochenbester Bezwinger")
class BezwingerwocheBahnB48Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000048001");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000048002");
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** Montag, 7.12.2026, 0 Uhr in Berlin. */
    private static final LocalDate WOCHE = LocalDate.of(2026, 12, 7);
    private static final Instant MONTAG = WOCHE.atStartOfDay(ZONE).toInstant();
    private static final Instant NAECHSTER_MONTAG = MONTAG.plusSeconds(7L * 86_400L);
    private static final Gegnerwerte.Wochenbester PREIS =
            new Gegnerwerte.Wochenbester(1500L, "titel-bezwinger-der-woche");

    private final SpeicherGegner ablage = new SpeicherGegner();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Map<UUID, List<String>> titel = new LinkedHashMap<>();
    private final BiFunction<UUID, List<String>, List<String>> verleihe = (wer, posten) -> {
        List<String> hat = titel.computeIfAbsent(wer, w -> new ArrayList<>());
        List<String> neu = new ArrayList<>();
        for (String p : posten) {
            if (!hat.contains(p)) {
                hat.add(p);
                neu.add(p);
            }
        }
        return neu;
    };

    private Bezwingerwoche woche() {
        return new Bezwingerwoche(ablage, kasse, new Speicherzug());
    }

    private Bezwingerwoche.Abschluss schliesse(Instant jetzt) {
        return woche().schliesseWochen(jetzt, ZONE, PREIS, verleihe, p -> true);
    }

    private UUID sieg(Instant beginn, Stand stand, UUID... wer) {
        UUID id = UUID.randomUUID();
        ablage.beginne(new Kampf(id, "kornmark", "borstenvater", Weg.WILD, null, 0L, beginn,
                Stand.OFFEN));
        for (UUID s : wer) {
            ablage.legeAnteil(id, new Gegnertopf.Anteil(s, 10L, 500, 0L));
        }
        if (stand != Stand.OFFEN) {
            assertTrue(ablage.schliesse(id, stand));
        }
        return id;
    }

    @Test
    @DisplayName("48b-1 Die meisten Siege der Woche: 1.500 Mark und der Titel - GENAU EINMAL,"
            + " auch nach einem Neustart")
    void zahltEinmal() {
        sieg(MONTAG.plusSeconds(3600L), Stand.SIEG, ANNA, BERT);
        sieg(MONTAG.plusSeconds(7200L), Stand.SIEG, ANNA);
        sieg(MONTAG.plusSeconds(9000L), Stand.VERFALLEN, BERT);
        sieg(MONTAG.plusSeconds(9100L), Stand.VERFALLEN, BERT);

        Bezwingerwoche.Abschluss a = schliesse(NAECHSTER_MONTAG.plusSeconds(60L));

        assertTrue(a.fertig());
        assertEquals(1, a.preise().size());
        Bezwingerwoche.Preis p = a.preise().getFirst();
        assertEquals(WOCHE, p.woche());
        assertEquals(ANNA, p.spieler());
        assertEquals(2, p.siege());
        assertEquals(Optional.of("titel-bezwinger-der-woche"), p.kosmetik());
        assertEquals(1500L, kasse.guthaben(ANNA));
        assertEquals(Buchungsgrund.GEGNER_WOCHENBESTER,
                kasse.verlauf(ANNA, 5).getFirst().grund());
        assertEquals(List.of("titel-bezwinger-der-woche"), titel.get(ANNA));
        // Der zweite Takt und ein Neustart (neue Instanz, dieselbe Ablage) zahlen nichts.
        assertEquals(List.of(), schliesse(NAECHSTER_MONTAG.plusSeconds(120L)).preise());
        assertEquals(1500L, kasse.guthaben(ANNA));
        assertEquals(0L, kasse.guthaben(BERT));
    }

    @Test
    @DisplayName("48b-2 Gleichstand: wer seine Zahl ZUERST erreichte; die laufende Woche zahlt"
            + " nie")
    void gleichstandUndLaufendeWoche() {
        sieg(MONTAG.plusSeconds(100L), Stand.SIEG, ANNA);
        sieg(MONTAG.plusSeconds(200L), Stand.SIEG, BERT);
        sieg(MONTAG.plusSeconds(300L), Stand.SIEG, BERT);
        sieg(MONTAG.plusSeconds(400L), Stand.SIEG, ANNA);
        assertEquals(List.of(), schliesse(MONTAG.plusSeconds(86_400L)).preise(),
                "die eigene Woche ist nicht vorbei");

        Bezwingerwoche.Abschluss a = schliesse(NAECHSTER_MONTAG);

        assertEquals(BERT, a.preise().getFirst().spieler(), "Bert hatte die 2 zuerst");
    }

    @Test
    @DisplayName("48b-3 Server aus: der naechste Takt holt bis zu 4 Wochen nach, die fuenfte"
            + " nicht")
    void holtNach() {
        sieg(MONTAG.plusSeconds(100L), Stand.SIEG, ANNA);
        sieg(MONTAG.plusSeconds(8L * 86_400L), Stand.SIEG, BERT);
        sieg(MONTAG.minusSeconds(29L * 86_400L), Stand.SIEG, BERT);

        Bezwingerwoche.Abschluss a = schliesse(NAECHSTER_MONTAG.plusSeconds(15L * 86_400L));

        assertEquals(List.of(WOCHE, WOCHE.plusWeeks(1)), a.preise().stream()
                .map(Bezwingerwoche.Preis::woche).toList());
        assertEquals(1500L, kasse.guthaben(ANNA));
        assertEquals(1500L, kasse.guthaben(BERT), "die Woche vor fuenf Wochen ist vorbei");
    }

    @Test
    @DisplayName("48b-4 Ein Kampf ueber die Wochengrenze: der Abschluss wartet, hoechstens"
            + " sechs Stunden")
    void wartetAufOffeneKaempfe() {
        sieg(MONTAG.plusSeconds(100L), Stand.SIEG, ANNA);
        UUID spaet = sieg(NAECHSTER_MONTAG.minusSeconds(60L), Stand.OFFEN, BERT);
        sieg(NAECHSTER_MONTAG.minusSeconds(30L), Stand.SIEG, BERT);

        Bezwingerwoche.Abschluss frueh = schliesse(NAECHSTER_MONTAG.plusSeconds(30L));
        assertFalse(frueh.fertig());
        assertEquals(List.of(), frueh.preise());
        assertTrue(ablage.schliesse(spaet, Stand.SIEG));

        Bezwingerwoche.Abschluss danach = schliesse(NAECHSTER_MONTAG.plusSeconds(90L));

        assertTrue(danach.fertig());
        assertEquals(BERT, danach.preise().getFirst().spieler(), "sein Sieg ueber Mitternacht"
                + " zaehlt");
        // Haengt ein Kampf (Absturz bis zum naechsten Start), wartet sie nur sechs Stunden.
        sieg(NAECHSTER_MONTAG.plusSeconds(100L), Stand.SIEG, ANNA);
        sieg(NAECHSTER_MONTAG.plusSeconds(200L), Stand.OFFEN, BERT);
        Instant dritter = NAECHSTER_MONTAG.plusSeconds(7L * 86_400L);
        assertFalse(schliesse(dritter.plusSeconds(3600L)).fertig());
        Bezwingerwoche.Abschluss spaeter = schliesse(dritter.plus(
                Bezwingerwoche.HOECHSTENS_WARTEN));
        assertTrue(spaeter.fertig());
        assertEquals(ANNA, spaeter.preise().getFirst().spieler());
    }

    @Test
    @DisplayName("48b-5 Ohne Preis kein Abschluss; ein Titel ohne Spielerposten wird nicht"
            + " vergeben, das Geld schon")
    void ohnePreisUndOhnePosten() {
        sieg(MONTAG.plusSeconds(100L), Stand.SIEG, ANNA);
        Bezwingerwoche.Abschluss nichts = woche().schliesseWochen(NAECHSTER_MONTAG, ZONE,
                Gegnerwerte.Wochenbester.KEINER, verleihe, p -> true);
        assertTrue(nichts.fertig());
        assertEquals(List.of(), nichts.preise());
        assertFalse(ablage.wochenpreisVergeben(WOCHE));

        Bezwingerwoche.Abschluss a = woche().schliesseWochen(NAECHSTER_MONTAG, ZONE, PREIS,
                verleihe, p -> false);

        assertEquals(List.of("titel-bezwinger-der-woche"), a.preise().getFirst()
                .nichtVergeben());
        assertEquals(Optional.empty(), a.preise().getFirst().kosmetik());
        assertEquals(1500L, kasse.guthaben(ANNA));
        assertEquals(null, titel.get(ANNA));
    }

    @Test
    @DisplayName("48b-6 gegner.yml titel.wochenbester: gelesen, begrenzt, im Startbericht")
    void leserUndBericht() {
        Gegnerwerte.Titelwerte t = new Gegnerwerte.Titelwerte(Map.of(),
                Map.of("hochwald", List.of(new Gegnerwerte.Titelstufe(1, "a"),
                        new Gegnerwerte.Titelstufe(10, "b"), new Gegnerwerte.Titelstufe(50, "c"))),
                PREIS);
        assertEquals(List.of("Gegner: Titelstufen (Siege je Welt): hochwald 1/10/50.",
                "Gegner: Wochenbester Bezwinger - hoechstens 1500 Mark neues Geld je Woche und"
                        + " der Titel titel-bezwinger-der-woche."),
                Gegnerleser.titelbericht(t));
        assertEquals("Gegner: kein Wochenbester Bezwinger (titel.wochenbester fehlt).",
                Gegnerleser.titelbericht(Gegnerwerte.Titelwerte.LEER).getFirst());
    }
}
