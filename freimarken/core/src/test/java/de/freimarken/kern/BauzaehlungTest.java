package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** "Eigene Parzelle bebaut" [K44] - gezaehlt wird nur auf EIGENEN Parzellen. */
class BauzaehlungTest {

    private static final String WELT = "freimarken:markstadt";

    private static final Instant WANN = Instant.parse("2026-12-12T15:00:00Z");

    /**
     * 64er Parzellen, Weg 7 - ueber den Aufbau, den es im quadratischen UND im
     * rechteckigen Rasterplan gibt [K44 Behebung, Merge mit D43].
     */
    private final Rasterplan plan = new Rasterplan(64, 7);

    private Blockzeile gesetzt(UUID wer, int x, int z) {
        return Blockzeile.neu(WANN, wer, new Blockort(WELT, x, -60, z), Blocktat.SETZEN,
                true, "minecraft:stone");
    }

    @Test
    @DisplayName("44k-3 - Bloecke auf der eigenen Parzelle zaehlen, auf fremder und auf dem Weg nicht")
    void nurEigeneParzelle() {
        SpeicherLager lager = new SpeicherLager();
        SpeicherBlockbuch buch = new SpeicherBlockbuch();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        lager.anlegen(WELT, 0, 0, anna, 0L);
        lager.anlegen(WELT, 1, 0, bert, 0L);
        int ax = plan.ursprungX(0);
        int az = plan.ursprungZ(0);
        int bx = plan.ursprungX(1);
        List<Blockzeile> zeilen = new ArrayList<>();
        zeilen.add(gesetzt(anna, ax, az));
        zeilen.add(gesetzt(anna, ax + 63, az + 63));
        // Auf Berts Parzelle - zaehlt fuer Anna nicht.
        zeilen.add(gesetzt(anna, bx, az));
        // Auf dem Weg zwischen den Parzellen - zaehlt nicht.
        zeilen.add(gesetzt(anna, ax + 64, az));
        zeilen.add(gesetzt(anna, ax, az + 64));
        buch.schreibe(zeilen);

        assertEquals(2L, Bauzaehlung.gesetztAufEigenen(buch, lager, plan, WELT, anna, 100));
        assertEquals(0L, Bauzaehlung.gesetztAufEigenen(buch, lager, plan, WELT, bert, 100));
        // Die Grenze deckelt die Summe.
        assertEquals(1L, Bauzaehlung.gesetztAufEigenen(buch, lager, plan, WELT, anna, 1));
    }

    @Test
    @DisplayName("44k-4 - ohne eigene Parzelle ist die Zahl 0, eine Grenze unter 1 wird abgewiesen")
    void ohneParzelleNull() {
        SpeicherLager lager = new SpeicherLager();
        SpeicherBlockbuch buch = new SpeicherBlockbuch();
        UUID anna = UUID.randomUUID();
        buch.schreibe(List.of(gesetzt(anna, plan.ursprungX(0), plan.ursprungZ(0))));
        assertEquals(0L, Bauzaehlung.gesetztAufEigenen(buch, lager, plan, WELT, anna, 100));
        assertThrows(IllegalArgumentException.class,
                () -> Bauzaehlung.gesetztAufEigenen(buch, lager, plan, WELT, anna, 0));
    }

    @Test
    @DisplayName("44k-16 - Kasten je Achse: rechteckige Parzelle (24 x 32) zaehlt die Z-Kante 24..31 mit")
    void rechteckigeParzelle() throws Exception {
        // Den rechteckigen Plan gibt es erst nach dem Zusammenfuehren mit D43 - bis dahin
        // wird die Probe uebersprungen, danach laeuft sie von selbst.
        java.lang.reflect.Constructor<Rasterplan> bau;
        try {
            bau = Rasterplan.class.getConstructor(int.class, int.class, int.class);
        } catch (NoSuchMethodException fehlt) {
            Assumptions.abort("Rasterplan kennt noch keine Breite x Tiefe");
            return;
        }
        Rasterplan eckig = bau.newInstance(24, 32, 7);
        assertEquals(new Quader(0, Bauzaehlung.TIEFSTE_Y, 0, 23, Bauzaehlung.HOECHSTE_Y, 31),
                Bauzaehlung.grundflaeche(eckig, 0, 0));
        SpeicherLager lager = new SpeicherLager();
        SpeicherBlockbuch buch = new SpeicherBlockbuch();
        UUID anna = UUID.randomUUID();
        lager.anlegen(WELT, 0, 0, anna, 0L);
        buch.schreibe(List.of(gesetzt(anna, 0, 24), gesetzt(anna, 0, 31),
                gesetzt(anna, 23, 0), gesetzt(anna, 24, 0), gesetzt(anna, 0, 32)));
        assertEquals(3L, Bauzaehlung.gesetztAufEigenen(buch, lager, eckig, WELT, anna, 100));
    }

    @Test
    @DisplayName("44k-16b - der Kasten der quadratischen Parzelle: letzte Reihe vor dem Weg, auch bei Nummer -1")
    void kastenQuadratisch() {
        assertEquals(new Quader(0, Bauzaehlung.TIEFSTE_Y, 0, 63, Bauzaehlung.HOECHSTE_Y, 63),
                Bauzaehlung.grundflaeche(plan, 0, 0));
        assertEquals(new Quader(-71, Bauzaehlung.TIEFSTE_Y, 71, -8, Bauzaehlung.HOECHSTE_Y,
                134), Bauzaehlung.grundflaeche(plan, -1, 1));
    }

    @Test
    @DisplayName("44k-17 - Quelltext: Bauzaehlung und ihre Probe brauchen keine Methode des quadratischen Plans")
    void keinQuadratImQuelltext() throws Exception {
        // Die Woerter zusammengesetzt, damit diese Datei sich nicht selbst trifft.
        String kante = "parzellen" + "Kante(";
        String alterPlan = "Rasterplan." + "markstadt(";
        for (String datei : List.of("src/main/java/de/freimarken/kern/Bauzaehlung.java",
                "src/test/java/de/freimarken/kern/BauzaehlungTest.java")) {
            String text = Files.readString(Path.of(datei));
            assertEquals(false, text.contains(kante), datei + " nutzt " + kante);
            assertEquals(false, text.contains(alterPlan), datei + " nutzt " + alterPlan);
        }
    }

    @Test
    @DisplayName("44k-18 - der Deckel ist die hoechste VERLANGTE Zahl, nicht die Obergrenze der Bedingungsart")
    void deckelAusDenWerten() {
        long leiterHoechst = 0L;
        for (Rangwerte.Stufe stufe : Rangwerte.VORGABE.leiter()) {
            Long wert = stufe.bedingungen().get(Bedingungsart.PARZELLE_BEBAUT);
            if (wert != null && wert > leiterHoechst) {
                leiterHoechst = wert;
            }
        }
        assertTrue(leiterHoechst > 0, "die Vorgabeleiter verlangt das Bauen");
        assertTrue(leiterHoechst < Bedingungsart.PARZELLE_BEBAUT.hoechsterWert());
        Wirtschaftswerte werte = Wirtschaftswerte.VORGABE.mitRaengen(Rangwerte.VORGABE);
        assertEquals(leiterHoechst, Bauzaehlung.deckel(werte));

        // Ein Kosmetikposten verlangt mehr - dann zaehlt sein Wert.
        List<Kosmetikposten> posten = new ArrayList<>();
        for (Kosmetikposten p : werte.muenzhaus().kosmetik().posten()) {
            posten.add(p.schluessel().equals("titel-baumeister")
                    ? new Kosmetikposten(p.schluessel(), p.art(), p.preis(),
                            Map.of(Bedingungsart.PARZELLE_BEBAUT, leiterHoechst + 700L),
                            p.merkmal(), p.nurBelohnung(), p.monate(), p.nurMitglied())
                    : p);
        }
        Wirtschaftswerte mehr = werte.mitMuenzhaus(werte.muenzhaus().mitKosmetik(
                werte.muenzhaus().kosmetik().mitPosten(posten)));
        assertEquals(leiterHoechst + 700L, Bauzaehlung.deckel(mehr));

        // Niemand verlangt es - Deckel 0.
        List<Rangwerte.Stufe> ohne = new ArrayList<>();
        for (Rangwerte.Stufe stufe : Rangwerte.VORGABE.leiter()) {
            Map<Bedingungsart, Long> rest = new java.util.EnumMap<>(Bedingungsart.class);
            rest.putAll(stufe.bedingungen());
            rest.remove(Bedingungsart.PARZELLE_BEBAUT);
            ohne.add(new Rangwerte.Stufe(stufe.schluessel(), rest, stufe.zahlen(),
                    stufe.rechte()));
        }
        assertEquals(0, Bauzaehlung.deckel(werte.mitRaengen(new Rangwerte(true, ohne))));
    }

    @Test
    @DisplayName("44k-19 - der Merker zaehlt je Spieler hoechstens einmal je Dauer, neu bei anderem Deckel")
    void merkerZaehltSelten() {
        Instant[] jetzt = {WANN};
        Clock uhr = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return jetzt[0];
            }
        };
        Bauzaehlung.Merker merker = new Bauzaehlung.Merker(uhr);
        UUID anna = UUID.randomUUID();
        AtomicInteger abfragen = new AtomicInteger();
        Duration dauer = Duration.ofMinutes(10);
        assertEquals(7L, merker.lies(anna, 500, dauer, () -> {
            abfragen.incrementAndGet();
            return 7L;
        }));
        // Neun Minuten spaeter: gemerkt, keine Abfrage.
        jetzt[0] = WANN.plus(Duration.ofMinutes(9));
        assertEquals(7L, merker.lies(anna, 500, dauer, () -> {
            abfragen.incrementAndGet();
            return 8L;
        }));
        assertEquals(1, abfragen.get());
        // Anderer Deckel (Neuladen): frisch gezaehlt.
        assertEquals(8L, merker.lies(anna, 600, dauer, () -> {
            abfragen.incrementAndGet();
            return 8L;
        }));
        assertEquals(2, abfragen.get());
        // Nach Ablauf: frisch gezaehlt.
        jetzt[0] = WANN.plus(Duration.ofMinutes(30));
        assertEquals(9L, merker.lies(anna, 600, dauer, () -> {
            abfragen.incrementAndGet();
            return 9L;
        }));
        assertEquals(3, abfragen.get());
        // Deckel 0 fragt nie; Dauer 0 merkt nichts.
        assertEquals(0L, merker.lies(anna, 0, dauer, () -> {
            abfragen.incrementAndGet();
            return 5L;
        }));
        assertEquals(3, abfragen.get());
        merker.lies(anna, 600, Duration.ZERO, () -> {
            abfragen.incrementAndGet();
            return 5L;
        });
        merker.lies(anna, 600, Duration.ZERO, () -> {
            abfragen.incrementAndGet();
            return 5L;
        });
        assertEquals(5, abfragen.get());
    }
}
