package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die einfache Auktion: Geld genau einmal, Ware ins Abholfach [12.12.2026, H44]. */
@DisplayName("Auktionshaus (Bahn H44)")
class AuktionshausBahnH44Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000044101");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000044102");
    private static final UUID CARL = UUID.fromString("00000000-0000-0000-0000-000000044103");
    private static final Instant T0 = Instant.parse("2026-12-12T12:00:00Z");
    private static final Abholgut WARE = new Abholgut("16x Diamant", "{\"diamond\":16}");

    private SpeicherAuktionen ablage;
    private SpeicherKasse kasse;
    private Treuhand treuhand;
    private SpeicherAbholfach fach;
    private Zugattrappe zug;
    private Auktionshaus haus;

    @BeforeEach
    void bauen() {
        ablage = new SpeicherAuktionen();
        kasse = new SpeicherKasse(1_000L);
        treuhand = new Treuhand(new SpeicherKasse(0L));
        fach = new SpeicherAbholfach();
        zug = new Zugattrappe(new Speicherzug());
        haus = new Auktionshaus(ablage, kasse, treuhand, fach, zug);
        // Eigene Zahlen, nicht die Vorgabe: Gebuehr 10, Schritt 10 % oder 5 Mark, 2 je Spieler.
        haus.gibWerte(new Auktionswerte(true, 10L, 5L, List.of(24, 12), 10, 5L, 2, true,
                Set.of(" Bedrock ")), 5);
    }

    private UUID stelle(long start, long sofort) {
        UUID k = UUID.randomUUID();
        assertEquals(Auktionshaus.Einstellung.EINGESTELLT,
                haus.stelleEin(k, ANNA, WARE, "diamond", start, sofort, 24, T0));
        return k;
    }

    @Test
    @DisplayName("44h-1 Einstellen: Gebuehr als Senke, Zeile steht, Grenzen je Riegel")
    void einstellen() {
        UUID k = stelle(100L, 0L);
        assertEquals(990L, kasse.guthaben(ANNA));
        assertEquals(T0.plusSeconds(24 * 3600L), ablage.lies(k).orElseThrow().ende());
        UUID x = UUID.randomUUID();
        assertEquals(Auktionshaus.Einstellung.VERBOTEN,
                haus.stelleEin(x, ANNA, WARE, "BEDROCK", 100L, 0L, 24, T0));
        assertEquals(Auktionshaus.Einstellung.LAUFZEIT,
                haus.stelleEin(x, ANNA, WARE, "dirt", 100L, 0L, 48, T0));
        assertEquals(Auktionshaus.Einstellung.STARTGEBOT,
                haus.stelleEin(x, ANNA, WARE, "dirt", 4L, 0L, 24, T0));
        assertEquals(Auktionshaus.Einstellung.SOFORTKAUF,
                haus.stelleEin(x, ANNA, WARE, "dirt", 100L, 100L, 24, T0));
        stelle(100L, 0L);
        assertEquals(Auktionshaus.Einstellung.ZU_VIELE,
                haus.stelleEin(x, ANNA, WARE, "dirt", 100L, 0L, 12, T0));
        assertEquals(980L, kasse.guthaben(ANNA));
        assertTrue(Auktionshaus.Einstellung.ZU_VIELE.gibZurueck());
        assertFalse(Auktionshaus.Einstellung.UNGEWISS.gibZurueck());
        // Eine Auktion, die sich nicht bauen laesst (Art zu lang), wirft nicht - GESTOERT.
        assertEquals(Auktionshaus.Einstellung.GESTOERT, new Auktionshaus(new SpeicherAuktionen(),
                kasse, treuhand, fach, zug).stelleEin(x, BERT, WARE, "a".repeat(65), 100L, 0L,
                Auktionswerte.VORGABE.laufzeitenStunden().getFirst(), T0));
    }

    @Test
    @DisplayName("44h-2 Einstellen ohne Deckung: keine Zeile, kein Abzug")
    void einstellenOhneDeckung() {
        SpeicherKasse arm = new SpeicherKasse(9L);
        Auktionshaus h = new Auktionshaus(ablage, arm, treuhand, fach, zug);
        h.gibWerte(new Auktionswerte(true, 10L, 5L, List.of(24), 10, 5L, 2, true, Set.of()), 5);
        UUID k = UUID.randomUUID();
        assertEquals(Auktionshaus.Einstellung.NICHT_GEDECKT,
                h.stelleEin(k, ANNA, WARE, "dirt", 100L, 0L, 24, T0));
        assertTrue(ablage.lies(k).isEmpty());
        assertEquals(9L, arm.guthaben(ANNA));
    }

    @Test
    @DisplayName("44h-3 Ueberbieten: der Vorbieter bekommt sein Gebot genau einmal zurueck,"
            + " die Treuhand haelt nur das Hoechstgebot")
    void ueberbieten() {
        UUID k = stelle(100L, 0L);
        assertEquals(Auktionshaus.Gebot.GEBOTEN, haus.biete(BERT, k, 100L, T0).gebot());
        assertEquals(900L, kasse.guthaben(BERT));
        assertEquals(100L, treuhand.stand());
        Auktionshaus.Bescheid zuNiedrig = haus.biete(CARL, k, 109L, T0);
        assertEquals(Auktionshaus.Gebot.ZU_NIEDRIG, zuNiedrig.gebot());
        assertEquals(110L, zuNiedrig.mindestens());
        assertEquals(Auktionshaus.Gebot.GEBOTEN, haus.biete(CARL, k, 110L, T0).gebot());
        assertEquals(1_000L, kasse.guthaben(BERT));
        assertEquals(890L, kasse.guthaben(CARL));
        assertEquals(110L, treuhand.stand());
        assertEquals(Auktionshaus.Gebot.SCHON_HOECHSTER, haus.biete(CARL, k, 200L, T0).gebot());
        assertEquals(Auktionshaus.Gebot.EIGENE, haus.biete(ANNA, k, 200L, T0).gebot());
        assertEquals(1L, kasse.verlauf(BERT, 10).stream()
                .filter(b -> b.grund() == Buchungsgrund.AUKTION_UEBERBOTEN).count());
    }

    @Test
    @DisplayName("44h-4 Zweitkonto und fehlende Deckung: nichts bewegt sich")
    void riegel() {
        UUID k = stelle(100L, 0L);
        haus.gibZweitkonten((einsteller, bieter) -> einsteller.equals(ANNA)
                && bieter.equals(CARL));
        assertEquals(Auktionshaus.Gebot.ZWEITKONTO, haus.biete(CARL, k, 100L, T0).gebot());
        assertEquals(Auktionshaus.Gebot.NICHT_GEDECKT, haus.biete(BERT, k, 1_001L, T0).gebot());
        assertEquals(1_000L, kasse.guthaben(BERT));
        assertEquals(0L, treuhand.stand());
        assertTrue(ablage.lies(k).orElseThrow().hoechstbietender().isEmpty());
        assertEquals(Auktionshaus.Gebot.VORBEI,
                haus.biete(BERT, k, 100L, T0.plusSeconds(24 * 3600L)).gebot());
    }

    @Test
    @DisplayName("44h-5 Ende mit Gebot: Erloes minus 5 % an den Einsteller, Ware ins Abholfach"
            + " des Gewinners, Treuhand leer, zweiter Lauf tut nichts")
    void endeVerkauft() {
        UUID k = stelle(100L, 0L);
        haus.biete(BERT, k, 200L, T0);
        Instant spaeter = T0.plusSeconds(24 * 3600L);
        List<Auktionshaus.Abschluss> ab = haus.rechneAb(spaeter);
        assertEquals(1, ab.size());
        assertEquals(Auktionshaus.Ende.VERKAUFT, ab.getFirst().ende());
        assertEquals(10L, ab.getFirst().gebuehr());
        assertEquals(990L + 200L - 10L, kasse.guthaben(ANNA));
        assertEquals(800L, kasse.guthaben(BERT));
        assertEquals(0L, treuhand.stand());
        assertEquals(WARE, fach.fuerSpieler(BERT).getFirst().gut());
        assertEquals(Auktionshaus.HERKUNFT_GEWONNEN, fach.fuerSpieler(BERT).getFirst().herkunft());
        assertTrue(ablage.lies(k).isEmpty());
        assertEquals(List.of(), haus.rechneAb(spaeter.plusSeconds(60)));
        assertEquals(990L + 200L - 10L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("44h-6 Ende ohne Gebot: Ware zurueck ins Abholfach des Einstellers, kein Geld")
    void endeOhneGebot() {
        UUID k = stelle(100L, 0L);
        List<Auktionshaus.Abschluss> ab = haus.rechneAb(T0.plusSeconds(24 * 3600L));
        assertEquals(Auktionshaus.Ende.ZURUECK, ab.getFirst().ende());
        assertEquals(990L, kasse.guthaben(ANNA));
        assertEquals(WARE, fach.fuerSpieler(ANNA).getFirst().gut());
        assertTrue(ablage.lies(k).isEmpty());
        assertEquals(List.of(), haus.rechneAb(T0.plusSeconds(25 * 3600L)));
    }

    @Test
    @DisplayName("44h-7 Sofortkauf: Vorbieter zurueck, Kaeufer zahlt den Sofortpreis, Auktion"
            + " sofort zu Ende")
    void sofortkauf() {
        UUID k = stelle(100L, 300L);
        haus.biete(BERT, k, 100L, T0);
        assertEquals(Auktionshaus.Gebot.SOFORT_GEKAUFT, haus.biete(CARL, k, 999L, T0).gebot());
        assertEquals(1_000L, kasse.guthaben(BERT));
        assertEquals(700L, kasse.guthaben(CARL));
        assertEquals(990L + 300L - 15L, kasse.guthaben(ANNA));
        assertEquals(0L, treuhand.stand());
        assertEquals(WARE, fach.fuerSpieler(CARL).getFirst().gut());
        assertTrue(ablage.lies(k).isEmpty());
    }

    @Test
    @DisplayName("44h-11 Ungewiss beim Einstellen, commit kommt spaet: nicht sperrend gelesen"
            + " fehlt die Zeile, gesperrt steht sie - EINGESTELLT, der Stapel geht NICHT zurueck")
    void ungewissCommitSpaet() {
        SpeicherAuktionen echt = new SpeicherAuktionen();
        // MVCC: Das nicht sperrende lies() sieht die noch offene Zeile nicht; liesGesperrt
        // wartet auf das commit und sieht sie.
        Auktionsablage spaet = (Auktionsablage) Proxy.newProxyInstance(
                Auktionsablage.class.getClassLoader(), new Class<?>[] {Auktionsablage.class},
                (p, m, w) -> m.getName().equals("lies") ? Optional.empty() : m.invoke(echt, w));
        zug.wirdUngewiss();
        Auktionshaus h = new Auktionshaus(spaet, kasse, treuhand, fach, zug);
        h.gibWerte(haus.werte(), 5);
        UUID k = UUID.randomUUID();
        Auktionshaus.Einstellung e = h.stelleEin(k, ANNA, WARE, "dirt", 100L, 0L, 24, T0);
        assertEquals(Auktionshaus.Einstellung.EINGESTELLT, e);
        assertFalse(e.gibZurueck());
        assertTrue(echt.lies(k).isPresent());
        assertEquals(List.of(), fach.fuerSpieler(ANNA));
    }

    @Test
    @DisplayName("44h-12 Ungewiss beim Einstellen, commit kam nie an: Ware ins Abholfach des"
            + " Einstellers (ABGELEGT), nicht in die Hand, keine Gebuehr")
    void ungewissCommitNieAngekommen() {
        Speicherzug echt = new Speicherzug();
        int[] zuege = {0};
        Zug ersterUngewiss = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                if (zuege[0]++ == 0) {
                    // Zurueckgerollt: nichts geschah, aber das weiss niemand.
                    throw new Zug.Ungewiss(new IllegalStateException("44h-12"));
                }
                return echt.fuehreAus(tat);
            }
        };
        Auktionshaus h = new Auktionshaus(ablage, kasse, treuhand, fach, ersterUngewiss);
        h.gibWerte(haus.werte(), 5);
        UUID k = UUID.randomUUID();
        Auktionshaus.Einstellung e = h.stelleEin(k, ANNA, WARE, "dirt", 100L, 0L, 24, T0);
        assertEquals(Auktionshaus.Einstellung.ABGELEGT, e);
        assertFalse(e.gibZurueck());
        assertTrue(ablage.lies(k).isEmpty());
        assertEquals(1_000L, kasse.guthaben(ANNA));
        assertEquals(WARE, fach.fuerSpieler(ANNA).getFirst().gut());
        assertEquals(Auktionshaus.HERKUNFT_NICHT_EINGESTELLT,
                fach.fuerSpieler(ANNA).getFirst().herkunft());
    }

    @Test
    @DisplayName("44h-8 Ungewiss: frisch gelesen - steht das Gebot, heisst es GEBOTEN, steht die"
            + " Auktion, heisst es EINGESTELLT")
    void ungewiss() {
        zug.wirdUngewiss();
        UUID k = UUID.randomUUID();
        assertEquals(Auktionshaus.Einstellung.EINGESTELLT,
                haus.stelleEin(k, ANNA, WARE, "dirt", 100L, 0L, 24, T0));
        assertEquals(Auktionshaus.Gebot.GEBOTEN, haus.biete(BERT, k, 100L, T0).gebot());
        assertEquals(100L, treuhand.stand());
    }

    @Test
    @DisplayName("44h-9 Zurueckziehen: nur ohne Gebot, nur der Einsteller, Ware ins Abholfach")
    void zurueckziehen() {
        UUID k = stelle(100L, 0L);
        assertEquals(Auktionshaus.Rueckzug.FREMD, haus.ziehZurueck(BERT, k, T0));
        haus.biete(BERT, k, 100L, T0);
        assertEquals(Auktionshaus.Rueckzug.HAT_GEBOT, haus.ziehZurueck(ANNA, k, T0));
        UUID k2 = stelle(100L, 0L);
        assertEquals(Auktionshaus.Rueckzug.ZURUECKGEZOGEN, haus.ziehZurueck(ANNA, k2, T0));
        assertEquals(WARE, fach.fuerSpieler(ANNA).getFirst().gut());
        assertEquals(Auktionshaus.Rueckzug.UNBEKANNT, haus.ziehZurueck(ANNA, k2, T0));
    }

    @Test
    @DisplayName("44h-10 Mindestschritt: der groessere aus Prozent (aufgerundet) und Mark")
    void schritt() {
        Auktionswerte w = new Auktionswerte(true, 0L, 1L, List.of(24), 5, 3L, 5, true, Set.of());
        Auktion ohne = new Auktion(UUID.randomUUID(), ANNA, WARE, "dirt", 40L, 0L, T0,
                T0.plusSeconds(60), null, 0L);
        assertEquals(40L, w.naechstesGebot(ohne));
        assertEquals(43L, w.naechstesGebot(ohne.mitGebot(BERT, 40L)));
        assertEquals(1_050L, w.naechstesGebot(ohne.mitGebot(BERT, 1_000L)));
        assertEquals(1_052L, w.naechstesGebot(ohne.mitGebot(BERT, 1_001L)));
        assertEquals(List.of(12, 24, 72), new Auktionswerte(true, 0L, 1L, List.of(72, 12, 24, 12),
                5, 1L, 5, true, Set.of()).laufzeitenStunden());
    }
}
