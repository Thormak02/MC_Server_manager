package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkbuch;
import de.freimarken.kern.Gedenkwerte;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.SpeicherGedenken;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Keine Freigabe ohne Bau [09.12.2026, D16, Pruefer 15]: DIESELBE Frage (Gedenkseiten.nichtBaubar)
 * graut den Freigeben-Knopf und haelt die Tat auf - der Antrag bleibt offen, kein Sockel belegt,
 * kein Geld bewegt, die Naht sieht nichts. Dazu: Spieler raus aus dem Kasten VOR dem Setzen.
 */
class GedenkBahnDBaubarTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long PREIS = 640_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Gedenkliste.Sockelort S1 = new Gedenkliste.Sockelort(8, -51, -79, 180,
            new Rennstrecke.Punkt(8, -52, -77, 0.0F));

    private SpeicherKasse kasse;
    private SpeicherGedenken ablage;
    private Gedenkbuch buch;
    private final List<String> naht = new ArrayList<>();

    private final Statuenbau.Setzer attrappe = new Statuenbau.Setzer() {
        @Override
        public void setze(Path datei, Statuenbau.Setzung s) {
            naht.add("setze " + datei.getFileName());
        }

        @Override
        public void leere(int x0, int y0, int z0, int x1, int y1, int z1) {
            naht.add("leere");
        }

        @Override
        public void versetze(int x0, int y0, int z0, int x1, int y1, int z1, int sx, int sy,
                             int sz) {
            naht.add("versetze " + x0 + "," + y0 + "," + z0 + " .. " + x1 + "," + y1 + ","
                    + z1 + " -> " + sx + "," + sy + "," + sz);
        }
    };

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        ablage = new SpeicherGedenken();
        // Die Bauseite kennt wilhelm UND johann; gebaut werden kann nur, was Statuenbau hat.
        buch = new Gedenkbuch(ablage, () -> new Gedenkwerte(true, 50_000L, true, true,
                List.of("t1"), PREIS, List.of("s1"), List.of("wilhelm", "johann")), kasse,
                new Speicherzug());
        naht.clear();
    }

    private Statuenbau bau(Statuenbau.Setzer setzer, Map<String, Gedenkliste.Sockelort> sockel) {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        return new Statuenbau(v, sockel, setzer, null);
    }

    private Gedenkseiten seiten(Statuenbau s) {
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true, () -> true,
                wer -> "Anna", () -> T0, null);
        if (s != null) {
            g.gibStatuen(s);
        }
        return g;
    }

    private long statue(String vorlage) {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifteStatue(ANNA, vorlage, "", PREIS, T0).eintrag().orElseThrow().id();
    }

    private Menuetafel.Eintrag freigebenKnopf(Gedenkseiten g, long nr) {
        return g.eintragSeite("Verwalter", nr).eintraege().stream()
                .filter(e -> e.name() == GedenkSatz.FREIGEBEN_NAME).findFirst().orElseThrow();
    }

    /** Die Tat wird abgewiesen: Antrag offen, kein Platz, Geld und Naht unberuehrt. */
    private void nichtsGeschah(Gedenkseiten g, long nr, GedenkSatz satz) {
        long guthaben = kasse.guthaben(ANNA);
        assertEquals(satz, g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        Gedenkablage.Eintrag e = buch.antrag(nr).orElseThrow();
        assertEquals(Gedenkablage.BEANTRAGT, e.zustand());
        assertNull(e.platz());
        assertTrue(ablage.belegtePlaetze(Gedenkwerte.STATUE).isEmpty());
        assertEquals(guthaben, kasse.guthaben(ANNA));
        assertEquals(List.of(), naht);
        // Derselbe Satz graut den Knopf; der Knopf fuehrt nirgends hin.
        Menuetafel.Eintrag knopf = freigebenKnopf(g, nr);
        assertEquals(satz, knopf.erklaerung());
        assertTrue(knopf.ziel() instanceof Menuetafel.Ziel.Nichts, knopf.ziel().toString());
    }

    @Test
    @DisplayName("31na-65 - Vorlage fehlt/kaputt: nicht freigegeben, Knopf grau mit demselben Satz")
    void vorlageFehlt() {
        long nr = statue("johann");
        nichtsGeschah(seiten(bau(attrappe, Map.of("s1", S1))), nr,
                GedenkSatz.NICHT_BAUBAR_VORLAGE);
    }

    @Test
    @DisplayName("31na-66 - Welt fehlt (kein Setzer) oder keine Statuen: nicht freigegeben")
    void weltFehlt() {
        long nr = statue("wilhelm");
        nichtsGeschah(seiten(bau(null, Map.of("s1", S1))), nr, GedenkSatz.NICHT_BAUBAR_WELT);
        nichtsGeschah(seiten(null), nr, GedenkSatz.NICHT_BAUBAR_WELT);
    }

    @Test
    @DisplayName("31na-67 - Kein Sockel: nicht freigegeben; eine Tafel bleibt freigebbar")
    void keinSockel() {
        long nr = statue("wilhelm");
        Gedenkseiten g = seiten(bau(attrappe, Map.of()));
        nichtsGeschah(g, nr, GedenkSatz.NICHT_BAUBAR_SOCKEL);
        kasse.gutschreiben(ANNA, 50_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        long tafel = buch.stifte(ANNA, "Tafel", 50_000L, T0).eintrag().orElseThrow().id();
        assertEquals(GedenkSatz.FREIGEBEN_ERKLAERUNG, freigebenKnopf(g, tafel).erklaerung());
        assertEquals(GedenkSatz.FREIGEGEBEN, g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN,
                tafel, null).satz());
    }

    @Test
    @DisplayName("31na-68 - Baubar: Knopf gruen; Spieler aus dem Kasten VOR dem Setzen, Stand ausserhalb")
    void versetzenVorDemSetzen() {
        long nr = statue("wilhelm");
        Gedenkseiten g = seiten(bau(attrappe, Map.of("s1", S1)));
        assertEquals(GedenkSatz.FREIGEBEN_ERKLAERUNG, freigebenKnopf(g, nr).erklaerung());
        assertEquals(GedenkSatz.FREIGEGEBEN, g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr,
                null).satz());
        assertEquals(List.of("versetze 5,-51,-82 .. 11,-40,-76 -> 8,-51,-74",
                "setze statue_wilhelm.nbt"), naht);
        // Der Stand liegt in jeder Drehung ausserhalb des Kastens (x/z +-3).
        for (int d : new int[] {0, 90, 180, 270}) {
            int[] k = Statuenbau.kasten(0, 0, 0);
            int[] s = Statuenbau.stand(0, 0, 0, d);
            assertTrue(s[0] < k[0] || s[0] > k[3] || s[2] < k[2] || s[2] > k[5], "Drehung " + d);
        }
        assertArrayEquals(new int[] {0, 0, -5}, Statuenbau.stand(0, 0, 0, 0));
    }
}
