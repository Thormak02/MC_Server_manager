package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Verzierungen des Schmieds im Kern [07.12.2026, E4] - gegen die Speicherfassungen. */
class VerzierungsbuchTest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final Instant T0 = Instant.parse("2026-12-07T12:00:00Z");

    /** Eigene Zahlen, nicht die Vorgabe. */
    private static final Verzierungswerte WERTE = new Verzierungswerte(200L, 80L,
            Map.of("iron", 0L, "diamond", 300L),
            Map.of("dune", new Verzierungswerte.Muster("dune", Verzierungswerte.Waehrung.MARK,
                            4_000L, false),
                    "vex", new Verzierungswerte.Muster("vex",
                            Verzierungswerte.Waehrung.GOLDMARK, 9L, false),
                    "sentry", new Verzierungswerte.Muster("sentry",
                            Verzierungswerte.Waehrung.MARK, 0L, false),
                    "eye", new Verzierungswerte.Muster("eye", Verzierungswerte.Waehrung.MARK,
                            0L, true)));

    private final SpeicherKasse mark = new SpeicherKasse(10_000L);
    private final SpeicherKasse goldInnen = new SpeicherKasse(0L);
    private final Goldkasse gold = new Goldkasse(goldInnen);
    private final SpeicherVerzierungen ablage = new SpeicherVerzierungen();
    private final Verzierungsbuch buch = new Verzierungsbuch(ablage, mark, gold,
            new Speicherzug(), () -> WERTE, () -> T0);

    private static Verzierungsbuch.Stueck helm(String muster, String material) {
        return new Verzierungsbuch.Stueck("iron_helmet", true, false, muster, material, 0);
    }

    private List<Buchungsgrund> gruende(Kasse kasse) {
        return kasse.verlauf(ANNA, 20).stream().map(Buchung::grund)
                .filter(g -> g != Buchungsgrund.EROEFFNUNG).toList();
    }

    private Verzierungsbuch.Ergebnis schalteFrei(String muster) {
        Verzierungsbuch.Ergebnis angebot = buch.bieteFreischalten(ANNA, muster);
        return buch.schalteFrei(ANNA, new Verzierungsbuch.Freiangebot(muster,
                angebot.waehrung(), angebot.preis()));
    }

    @Test
    @DisplayName("Freischalten in Mark: genau einmal, SCHMIED_MUSTER; danach schon frei")
    void markEinmal() {
        mark.eroeffne(ANNA);
        assertEquals(Verzierungsbuch.Bescheid.GUT, schalteFrei("dune").bescheid());
        assertEquals(6_000L, mark.guthaben(ANNA));
        Verzierungsbuch.Ergebnis zweites = buch.schalteFrei(ANNA, new Verzierungsbuch
                .Freiangebot("dune", Verzierungswerte.Waehrung.MARK, 4_000L));
        assertEquals(Verzierungsbuch.Bescheid.SCHON_FREI, zweites.bescheid());
        assertEquals(6_000L, mark.guthaben(ANNA));
        assertEquals(List.of(Buchungsgrund.SCHMIED_MUSTER), gruende(mark));
        assertEquals(Set.of("dune"), ablage.freie(ANNA));
    }

    @Test
    @DisplayName("Freischalten in Goldmark: MUENZHAUS_KAUF im Goldbuch, das Markbuch bleibt")
    void goldEinmal() {
        mark.eroeffne(ANNA);
        gold.gutschreiben(ANNA, 20L, Buchungsgrund.GOLDKAUF);
        assertEquals(Verzierungsbuch.Bescheid.GUT, schalteFrei("vex").bescheid());
        assertEquals(11L, gold.guthaben(ANNA));
        assertEquals(10_000L, mark.guthaben(ANNA));
        assertEquals(Verzierungsbuch.Bescheid.SCHON_FREI, schalteFrei("vex").bescheid());
        assertEquals(11L, gold.guthaben(ANNA));
        assertEquals(List.of(Buchungsgrund.MUENZHAUS_KAUF, Buchungsgrund.GOLDKAUF),
                gruende(goldInnen));
        assertEquals(List.of(), gruende(mark));
    }

    @Test
    @DisplayName("Steuerschuld sperrt das Muster - auch in Goldmark, nichts gebucht [E3]")
    void steuerschuldSperrt() {
        gold.gutschreiben(ANNA, 100L, Buchungsgrund.GOLDKAUF);
        buch.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Verzierungsbuch.Bescheid.STEUERSCHULD, schalteFrei("vex").bescheid());
        assertEquals(100L, gold.guthaben(ANNA));
        assertEquals(false, buch.istFrei(ANNA, buch.werte().muster().get("vex")));
    }

    @Test
    @DisplayName("Goldmark zu wenig: keine Buchung UND keine Zeile")
    void goldZuWenig() {
        gold.gutschreiben(ANNA, 8L, Buchungsgrund.GOLDKAUF);
        Verzierungsbuch.Ergebnis e = schalteFrei("vex");
        assertEquals(Verzierungsbuch.Bescheid.ZU_WENIG_GOLDMARK, e.bescheid());
        assertEquals(9L, e.preis());
        assertEquals(8L, gold.guthaben(ANNA));
        assertEquals(Set.of(), ablage.freie(ANNA));
    }

    @Test
    @DisplayName("Schon frei in der Ablage, ohne dass die Vorpruefung es sah: der Zug bucht"
            + " nicht")
    void insertIgnoreIstDerRiegel() {
        Verzierungsablage blind = new Verzierungsablage() {
            @Override
            public boolean schalteFrei(Freischaltung f) {
                return false;
            }

            @Override
            public Set<String> freie(UUID spieler) {
                return Set.of();
            }
        };
        Verzierungsbuch b = new Verzierungsbuch(blind, mark, gold, new Speicherzug(),
                () -> WERTE, () -> T0);
        mark.eroeffne(ANNA);
        assertEquals(Verzierungsbuch.Bescheid.SCHON_FREI, b.schalteFrei(ANNA,
                new Verzierungsbuch.Freiangebot("dune", Verzierungswerte.Waehrung.MARK,
                        4_000L)).bescheid());
        assertEquals(10_000L, mark.guthaben(ANNA));
    }

    @Test
    @DisplayName("Anderes Angebot (Preis oder Waehrung) bucht nicht; Mitgliedsmuster und"
            + " freie Muster werden nicht verkauft")
    void angebotGebunden() {
        mark.eroeffne(ANNA);
        assertEquals(Verzierungsbuch.Bescheid.NEUES_ANGEBOT, buch.schalteFrei(ANNA,
                new Verzierungsbuch.Freiangebot("dune", Verzierungswerte.Waehrung.MARK,
                        3_000L)).bescheid());
        assertEquals(Verzierungsbuch.Bescheid.NEUES_ANGEBOT, buch.schalteFrei(ANNA,
                new Verzierungsbuch.Freiangebot("dune", Verzierungswerte.Waehrung.GOLDMARK,
                        4_000L)).bescheid());
        assertEquals(Verzierungsbuch.Bescheid.MITGLIEDSMUSTER,
                buch.bieteFreischalten(ANNA, "eye").bescheid());
        assertEquals(Verzierungsbuch.Bescheid.SCHON_FREI,
                buch.bieteFreischalten(ANNA, "sentry").bescheid());
        assertEquals(Verzierungsbuch.Bescheid.UNBEKANNTES_MUSTER,
                buch.bieteFreischalten(ANNA, "nix").bescheid());
        assertEquals(10_000L, mark.guthaben(ANNA));
    }

    @Test
    @DisplayName("Anbringen: nur frei, Mitgliedsmuster nur mit Mitgliedschaft, Material Pflicht,"
            + " Preis Gebuehr + Aufpreis, SCHMIED_ZIER")
    void anbringen() {
        mark.eroeffne(ANNA);
        var h = helm(null, null);
        assertEquals(Verzierungsbuch.Bescheid.NICHT_FREI,
                buch.bieteVerzieren(ANNA, h, "dune", "iron", true, 5).bescheid());
        assertEquals(Verzierungsbuch.Bescheid.NUR_MITGLIED,
                buch.bieteVerzieren(ANNA, h, "eye", "iron", false, 5).bescheid());
        assertEquals(Verzierungsbuch.Bescheid.GUT,
                buch.bieteVerzieren(ANNA, h, "eye", "iron", true, 5).bescheid());
        assertEquals(Verzierungsbuch.Bescheid.KEIN_MATERIAL,
                buch.bieteVerzieren(ANNA, h, "sentry", "iron", false, 0).bescheid());
        assertEquals(Verzierungsbuch.Bescheid.UNBEKANNTES_MATERIAL,
                buch.bieteVerzieren(ANNA, h, "sentry", "gold", false, 5).bescheid());
        Verzierungsbuch.Ergebnis e = buch.bieteVerzieren(ANNA, h, "sentry", "diamond", false, 1);
        assertEquals(500L, e.preis());
        var angebot = new Verzierungsbuch.Angebot(Verzierungsbuch.Tat.VERZIEREN, h, "sentry",
                "diamond", 500L);
        // Material inzwischen weg: nichts gebucht.
        assertEquals(Verzierungsbuch.Bescheid.KEIN_MATERIAL,
                buch.bezahle(ANNA, angebot, h, false, 0).bescheid());
        // Andere Ruestung (anderer Platz): nichts gebucht.
        assertEquals(Verzierungsbuch.Bescheid.NEUES_ANGEBOT, buch.bezahle(ANNA, angebot,
                new Verzierungsbuch.Stueck("iron_helmet", true, false, null, null, 3), false,
                1).bescheid());
        assertEquals(List.of(), gruende(mark));
        assertEquals(Verzierungsbuch.Bescheid.GUT,
                buch.bezahle(ANNA, angebot, h, false, 1).bescheid());
        assertEquals(List.of(Buchungsgrund.SCHMIED_ZIER), gruende(mark));
        assertEquals(9_500L, mark.guthaben(ANNA));
        assertEquals(Verzierungsbuch.Bescheid.SCHON_SO, buch.bieteVerzieren(ANNA,
                helm("sentry", "diamond"), "sentry", "diamond", false, 1).bescheid());
    }

    @Test
    @DisplayName("Mitgliedschaft beim Bestaetigen abgelaufen: nichts gebucht")
    void mitgliedschaftAbgelaufen() {
        mark.eroeffne(ANNA);
        var h = helm(null, null);
        var angebot = new Verzierungsbuch.Angebot(Verzierungsbuch.Tat.VERZIEREN, h, "eye",
                "iron", 200L);
        assertEquals(Verzierungsbuch.Bescheid.NUR_MITGLIED,
                buch.bezahle(ANNA, angebot, h, false, 1).bescheid());
        assertEquals(List.of(), gruende(mark));
    }

    @Test
    @DisplayName("Entfernen: nur mit Verzierung, Gebuehr SCHMIED_ZIER; keine Ruestung und"
            + " Leihgabe abgewiesen")
    void entfernen() {
        mark.eroeffne(ANNA);
        assertEquals(Verzierungsbuch.Bescheid.UNVERZIERT,
                buch.bieteEntfernen(helm(null, null)).bescheid());
        assertEquals(Verzierungsbuch.Bescheid.KEINE_RUESTUNG, buch.bieteEntfernen(
                new Verzierungsbuch.Stueck("stick", false, false, null, null, 0)).bescheid());
        assertEquals(Verzierungsbuch.Bescheid.LEIHGABE, buch.bieteEntfernen(
                new Verzierungsbuch.Stueck("iron_helmet", true, true, "dune", "iron", 0))
                .bescheid());
        var h = helm("dune", "iron");
        var angebot = new Verzierungsbuch.Angebot(Verzierungsbuch.Tat.ENTFERNEN, h, null,
                null, 80L);
        assertEquals(Verzierungsbuch.Bescheid.GUT,
                buch.bezahle(ANNA, angebot, h, false, 0).bescheid());
        assertEquals(List.of(Buchungsgrund.SCHMIED_ZIER), gruende(mark));
        assertEquals(9_920L, mark.guthaben(ANNA));
    }

    @Test
    @DisplayName("Richtung, Buch und Gruppe der zwei Gruende")
    void gruendeRichtung() {
        for (Buchungsgrund g : List.of(Buchungsgrund.SCHMIED_MUSTER,
                Buchungsgrund.SCHMIED_ZIER)) {
            assertEquals(Buchungsgrund.Richtung.AUSGABE, g.richtung(), g.name());
            assertEquals(Buchungsgrund.Buch.MARK, g.buch(), g.name());
            assertEquals(Wirtschaftsgruppe.HANDEL, g.gruppe(), g.name());
        }
        assertThrows(IllegalArgumentException.class,
                () -> gold.abbuchen(ANNA, 1L, Buchungsgrund.SCHMIED_MUSTER));
    }
}
