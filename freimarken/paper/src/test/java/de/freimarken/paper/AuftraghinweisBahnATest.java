package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import de.freimarken.kern.Zug;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Beitrittshinweis fuer abwesende Geber [09.12.2026, E8, A10, antwort-als-zustand]. */
@DisplayName("Auftragsbrett - Beitrittshinweis fuer abwesende Geber (Bahn A)")
class AuftraghinweisBahnATest {

    private static final UUID GEBER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final String WEIZEN = "muster-weizen";

    private final AtomicReference<Instant> jetzt =
            new AtomicReference<>(Instant.parse("2026-12-09T20:00:00Z"));
    /** 0: echter Zug; 1: die Tat laeuft und steht fest, dann ein Absturz (Ungewiss). */
    private final AtomicInteger zugArt = new AtomicInteger();
    /** 0: Geber da; 1: nicht da; 2: Senden wirft. */
    private final AtomicInteger boteArt = new AtomicInteger();
    private final List<String> folge = new ArrayList<>();
    private final List<String> klagen = new ArrayList<>();
    private SpeicherAuftraege ablage;
    private Auftragsbuch buch;
    private Auftragmenue menue;

    @BeforeEach
    void frisch() {
        ablage = new SpeicherAuftraege();
        Speicherzug speicherzug = new Speicherzug();
        Zug zug = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                if (zugArt.get() == 1) {
                    speicherzug.fuehreAus(tat);
                    throw new Zug.Ungewiss(new IllegalStateException("Absturz"));
                }
                return speicherzug.fuehreAus(tat);
            }
        };
        buch = new Auftragsbuch(ablage, new SpeicherKasse(100_000L),
                new Treuhand(new SpeicherKasse(0L)), zug, () -> Auftragswerte.VORGABE,
                () -> 0, jetzt::get);
        menue = new Auftragmenue(buch, new SpeicherAbholfach(), jetzt::get, b -> b + " M",
                muster -> new Auftragmenue.Bild("Weizen", "wheat"), (wer, satz, e) -> {
                    // Die Mitschrift VOR dem Senden (Lehre mitschrift-sieht-keinen-wurf).
                    folge.add("sende " + satz + " " + e.werte().getOrDefault("nr", "-"));
                    if (boteArt.get() == 2) {
                        throw new IllegalStateException("Verbindung weg");
                    }
                    return boteArt.get() == 0;
                }, klagen::add);
    }

    private Auftrag stelleEin() {
        return buch.einstellen(GEBER, WEIZEN, 10, 1_000L, "").auftrag();
    }

    private List<Long> ungelesen() {
        return ablage.ungeleseneFuer(GEBER).stream().map(Auftrag::id).toList();
    }

    private Auftragmenue.Rucksack sack() {
        return new Auftragmenue.Rucksack() {
            @Override
            public Auftragmenue.Ware nimm(String muster, int hoechstens) {
                return new Auftragmenue.Ware(hoechstens,
                        List.of(new Abholgut(hoechstens + "x WHEAT", "stapel")));
            }

            @Override
            public List<Abholgut> gib(List<Abholgut> stapel) {
                return List.of();
            }
        };
    }

    @Test
    @DisplayName("31ka-95 - Lieferung bei abwesendem Geber: Marke gesetzt; Beitritt: Zeile,"
            + " danach gelesen")
    void abwesendDannBeitritt() {
        Auftrag a = stelleEin();
        boteArt.set(1);
        menue.liefern(BERT, a, sack(), (satz, e) -> { });
        assertEquals(List.of(a.id()), ungelesen(), "nicht gesendet - die Marke bleibt");
        boteArt.set(0);
        folge.clear();
        menue.liefereHinweise(GEBER);
        assertEquals(List.of("sende BEITRITT_GELIEFERT " + a.id()), folge);
        assertEquals(List.of(), ungelesen());
        folge.clear();
        menue.liefereHinweise(GEBER);
        assertEquals(List.of(), folge, "EINMAL");
    }

    @Test
    @DisplayName("31ka-96 - Geber da: die Zeile sofort, danach gelesen; Ablauf setzt die"
            + " Marke ebenso und nennt beim Beitritt den Ablauf")
    void daUndAblauf() {
        Auftrag a = stelleEin();
        menue.liefern(BERT, a, sack(), (satz, e) -> { });
        assertEquals(List.of("sende AN_GEBER_GELIEFERT " + a.id()), folge);
        assertEquals(List.of(), ungelesen());
        Auftrag b = stelleEin();
        jetzt.set(jetzt.get().plus(Duration.ofDays(15)));
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.ablaufen(jetzt.get()).get(0).bescheid());
        assertEquals(List.of(b.id()), ungelesen(), "der Takt hat (noch) nicht gesendet");
        folge.clear();
        menue.liefereHinweise(GEBER);
        assertEquals(List.of("sende BEITRITT_ABGELAUFEN " + b.id()), folge);
        assertEquals(List.of(), ungelesen());
    }

    @Test
    @DisplayName("31ka-97 - Senden scheitert (nicht da oder Wurf): die Marke bleibt, der Wurf"
            + " wird geklagt; gelesen erst NACH dem Senden")
    void sendenScheitert() {
        Auftrag a = stelleEin();
        boteArt.set(1);
        menue.liefern(BERT, a, sack(), (satz, e) -> { });
        menue.liefereHinweise(GEBER);
        assertEquals(List.of(a.id()), ungelesen());
        boteArt.set(2);
        menue.liefereHinweise(GEBER);
        assertEquals(List.of(a.id()), ungelesen(), "geworfen - die Marke bleibt");
        assertTrue(klagen.stream().anyMatch(k -> k.contains("nicht zugestellt"
                + " (IllegalStateException)")), klagen.toString());
    }

    @Test
    @DisplayName("31ka-98 - fremder Geber und fremde Nummer setzen nichts zurueck; ab vier"
            + " eine Sammelzeile")
    void fremdUndSammel() {
        List<Long> nr = new ArrayList<>();
        boteArt.set(1);
        for (int i = 0; i < 4; i++) {
            Auftrag a = stelleEin();
            nr.add(a.id());
            menue.liefern(BERT, a, sack(), (satz, e) -> { });
        }
        assertEquals(nr, ungelesen());
        assertFalse(buch.gelesen(nr.get(0), BERT, Auftrag.Zustand.OFFEN), "fremder Geber");
        assertFalse(buch.gelesen(9_999L, GEBER, Auftrag.Zustand.OFFEN), "fremde Nummer");
        assertFalse(ablage.merkeUngelesen(nr.get(0), BERT), "fremder Geber setzt nichts");
        assertEquals(List.of(), ablage.ungeleseneFuer(BERT));
        assertEquals(nr, ungelesen());
        boteArt.set(0);
        folge.clear();
        menue.liefereHinweise(GEBER);
        assertEquals(List.of("sende BEITRITT_SAMMEL -"), folge);
        assertEquals(List.of(), ungelesen());
    }

    @Test
    @DisplayName("31ka-99 - Absturz nach dem Festschreiben (Ungewiss): die Marke steht, weil sie"
            + " IM Zug der Buchung gesetzt wird - bei Lieferung und Ablauf; Wache verdrahtet")
    void absturz() {
        Auftrag a = stelleEin();
        Auftrag b = stelleEin();
        zugArt.set(1);
        assertEquals(Auftragsbuch.Bescheid.UNGEWISS,
                buch.liefern(BERT, a.id(), WEIZEN, 10).bescheid());
        jetzt.set(jetzt.get().plus(Duration.ofDays(15)));
        assertEquals(Auftragsbuch.Bescheid.UNGEWISS, buch.ablaufen(jetzt.get()).get(0)
                .bescheid());
        assertEquals(List.of(a.id(), b.id()), ungelesen());
        String plugin = String.join(" ", Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow()).split("\\s+"));
        assertTrue(plugin.contains("registerEvents(new Auftragwache(menue), this);"), "Wache");
        int senden = plugin.indexOf("AuftragSatz.AN_GEBER_ABGELAUFEN");
        int gelesen = plugin.indexOf("buch.gelesen(a.id(), a.geber(), a.zustand());", senden);
        assertTrue(senden > 0 && gelesen > senden
                && plugin.indexOf(".forEach(da::sendMessage);", senden) < gelesen,
                "Ablauf im Takt: erst senden, dann gelesen");
    }
}
