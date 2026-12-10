package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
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
import java.util.OptionalInt;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [neu setzen] [09.12.2026, D18]: Das Team setzt eine stehende Statue ueber DENSELBEN Bau wie
 * die Freigabe neu (Statuenbau.baue) - Recht in teamTat, grau mit dem Hindernis-Satz, kein Geld,
 * kein zweiter Zustand. Dazu der Zielplatz [Pruefer 17]: keine Gefahrenbloecke, Rueckfall nur
 * auf festem Grund.
 */
class GedenkBahnDNeuSetzenTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long PREIS = 640_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Gedenkliste.Sockelort S1 = new Gedenkliste.Sockelort(8, -51, -79, 180,
            new Rennstrecke.Punkt(8, -52, -77, 0.0F));
    private static final Figurenliste.Figur VERWALTER = new Figurenliste.Figur("spenden",
            "altfurt", 0, 0, 0, 0.0F, "librarian", "plains", "Verwalter", "spenden", List.of());

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private final List<String> naht = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    /** Wirft beim naechsten setze (nach der Mitschrift) - der gescheiterte Bau. */
    private boolean wirf;

    private final Statuenbau.Setzer attrappe = new Statuenbau.Setzer() {
        @Override
        public void setze(Path datei, Statuenbau.Setzung s) {
            naht.add("setze " + datei.getFileName());
            if (wirf) {
                wirf = false;
                throw new IllegalStateException("Vorlage beim Start nicht gemessen");
            }
        }

        @Override
        public void leere(int x0, int y0, int z0, int x1, int y1, int z1) {
            naht.add("leere");
        }

        @Override
        public void versetze(int x0, int y0, int z0, int x1, int y1, int z1, int sx, int sy,
                             int sz) {
            naht.add("versetze -> " + sx + "," + sy + "," + sz);
        }
    };

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        buch = new Gedenkbuch(new SpeicherGedenken(), () -> new Gedenkwerte(true, 50_000L, true,
                true, List.of("t1"), PREIS, List.of("s1"), List.of("wilhelm", "johann")), kasse,
                new Speicherzug());
        naht.clear();
        protokoll.clear();
        wirf = false;
    }

    private Logger mitschreiber() {
        Logger l = Logger.getAnonymousLogger();
        l.setUseParentHandlers(false);
        l.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                protokoll.add(r.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return l;
    }

    private Statuenbau bau(Statuenbau.Setzer setzer, Map<String, Gedenkliste.Sockelort> sockel) {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        return new Statuenbau(v, sockel, setzer, mitschreiber());
    }

    private Gedenkseiten seiten(Statuenbau s) {
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true, () -> true,
                wer -> "Anna", () -> T0, null);
        g.gibStatuen(s);
        return g;
    }

    /** Eine Statue, beantragt und freigegeben; der Freigabe-Bau scheitert, wenn {@code wirf}. */
    private long stehendeStatue(Gedenkseiten g) {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        long nr = buch.stifteStatue(ANNA, "wilhelm", "", PREIS, T0).eintrag().orElseThrow().id();
        // [D20] Scheitert der Bau, sagt das Team-Satz "nicht gesetzt" mit Grund.
        assertEquals(wirf ? GedenkSatz.STATUE_FREIGEGEBEN_NICHT_GESETZT : GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand());
        return nr;
    }

    private static Menuetafel.Eintrag knopf(Menuetafel t, Satz name) {
        return t.eintraege().stream().filter(e -> e.name() == name).findFirst().orElseThrow();
    }

    private static boolean hatKnopf(Menuetafel t, Satz name) {
        return t.eintraege().stream().anyMatch(e -> e.name() == name);
    }

    @Test
    @DisplayName("31na-74 - Bau scheitert, [neu setzen] setzt genau einmal: versetzt VOR dem"
            + " Setzen, kein Geld, Zustand und Sockel bleiben; Protokoll nennt [neu setzen]")
    void gescheitertDannNeu() {
        Gedenkseiten g = seiten(bau(attrappe, Map.of("s1", S1)));
        wirf = true;
        long nr = stehendeStatue(g);
        assertEquals(List.of("versetze -> 8,-51,-74", "setze statue_wilhelm.nbt"), naht,
                "die Freigabe hat versucht und ist gescheitert");
        assertTrue(protokoll.stream().anyMatch(z -> z.contains("[Freigabe] nicht gesetzt")),
                protokoll.toString());
        long guthaben = kasse.guthaben(ANNA);
        Gedenkablage.Eintrag vorher = buch.antrag(nr).orElseThrow();
        naht.clear();
        protokoll.clear();
        // Auch [neu setzen] kann scheitern: der Satz nennt den Grund, nichts sonst geschieht.
        wirf = true;
        Gedenkseiten.Antwort fehl = g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null);
        assertEquals(GedenkSatz.NEU_GESCHEITERT, fehl.satz());
        assertEquals("&#d9564dStatue " + nr + ": der Bau ist gescheitert (IllegalStateException:"
                + " Vorlage beim Start nicht gemessen).&#a5b4bf Vorlage und Welt pruefen; mehr im"
                + " Server-Protokoll.", Sprachprobe.bild(SPRACHE.bau(fehl.satz(), 1L,
                        fehl.einsatz())));
        assertEquals(List.of("versetze -> 8,-51,-74", "setze statue_wilhelm.nbt"), naht);
        assertTrue(protokoll.stream().anyMatch(z -> z.contains("[neu setzen] nicht gesetzt")),
                protokoll.toString());
        assertEquals(guthaben, kasse.guthaben(ANNA));
        assertEquals(vorher, buch.antrag(nr).orElseThrow());
        naht.clear();
        protokoll.clear();
        // Der Weg im Menue: Antraege-Seite -> [neu setzen] -> Ja-Seite -> Tat.
        Menuetafel.Eintrag neu = knopf(g.eintragSeite("Verwalter", nr), GedenkSatz.NEU_NAME);
        assertEquals(GedenkSatz.NEU_ERKLAERUNG, neu.erklaerung());
        assertEquals(new Menuetafel.Ziel.Seite(Gedenkseiten.NEU + nr), neu.ziel());
        Menuetafel.Eintrag ja = knopf(g.neuJaSeite("Verwalter", nr), GedenkSatz.NEU_JA_NAME);
        assertEquals(new Menuetafel.Ziel.Seite(Gedenkseiten.NEU_TU + nr), ja.ziel());
        Gedenkseiten.Antwort a = g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null);
        assertEquals(GedenkSatz.NEU_GESETZT, a.satz());
        assertEquals("&#73bf96Statue " + nr + " (Wilhelm der Seefahrer) ist neu gesetzt - Sockel"
                + " s1.", Sprachprobe.bild(SPRACHE.bau(a.satz(), 1L, a.einsatz())));
        assertEquals(List.of("versetze -> 8,-51,-74", "setze statue_wilhelm.nbt"), naht);
        assertEquals(List.of("Statue Nr. " + nr + " [neu setzen]: gesetzt auf s1."), protokoll);
        assertEquals(guthaben, kasse.guthaben(ANNA));
        // [D20] Gelungen: nur die Merke des Stifters ist neu gesetzt - kein zweiter Zustand.
        assertEquals(new Gedenkablage.Eintrag(vorher.id(), vorher.art(), vorher.stifter(),
                vorher.vorlage(), vorher.text(), vorher.preis(), vorher.platz(), vorher.zustand(),
                true, vorher.beantragt(), vorher.entschieden(), vorher.entschiedenVon(),
                vorher.grund()), buch.antrag(nr).orElseThrow(), "kein zweiter Zustand");
    }

    @Test
    @DisplayName("31na-75 - Nicht-Team: die Tat wird verweigert, die Naht sieht nichts; ohne Recht"
            + " fuehrt die Seite nicht zur Ja-Seite und baut nicht")
    void nichtTeam() {
        Gedenkseiten g = seiten(bau(attrappe, Map.of("s1", S1)));
        long nr = stehendeStatue(g);
        naht.clear();
        assertNull(g.teamTat(ANNA, false, Gedenkseiten.NEU_TU, nr, null));
        assertEquals(List.of(), naht);
        Spielerprobe anna = new Spielerprobe("Anna", ANNA);
        Menuetafel start = new Menuetafel(MenueSatz.FG_TITEL, 1, List.of(), Einsatz.keine());
        assertSame(start, g.seite(anna.spieler(), VERWALTER, Gedenkseiten.NEU + nr, () -> start));
        assertSame(start, g.seite(anna.spieler(), VERWALTER, Gedenkseiten.NEU_TU + nr,
                () -> start));
        assertEquals(List.of(), naht);
        // Mit Recht derselbe Klick: gebaut.
        Spielerprobe team = new Spielerprobe("Team", TEAM, Gedenkseiten.RECHT);
        g.seite(team.spieler(), VERWALTER, Gedenkseiten.NEU_TU + nr, () -> start);
        assertEquals(List.of("versetze -> 8,-51,-74", "setze statue_wilhelm.nbt"), naht);
    }

    @Test
    @DisplayName("31na-76 - Hindernis: [neu setzen] grau mit dem Satz (Sockel, Welt), die Tat"
            + " antwortet denselben Satz und baut nicht; kein Geld")
    void grauMitSatz() {
        Gedenkseiten g = seiten(bau(attrappe, Map.of("s1", S1)));
        long nr = stehendeStatue(g);
        long guthaben = kasse.guthaben(ANNA);
        naht.clear();
        g.gibStatuen(bau(attrappe, Map.of()));
        Menuetafel.Eintrag grau = knopf(g.eintragSeite("Verwalter", nr), GedenkSatz.NEU_NAME);
        assertEquals(GedenkSatz.NEU_NICHT_SOCKEL, grau.erklaerung());
        assertTrue(grau.ziel() instanceof Menuetafel.Ziel.Nichts, grau.ziel().toString());
        assertEquals(GedenkSatz.NEU_NICHT_SOCKEL,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
        g.gibStatuen(bau(null, Map.of("s1", S1)));
        assertEquals(GedenkSatz.NEU_NICHT_WELT,
                knopf(g.eintragSeite("Verwalter", nr), GedenkSatz.NEU_NAME).erklaerung());
        assertEquals(GedenkSatz.NEU_NICHT_WELT,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
        assertEquals(List.of(), naht);
        assertEquals(guthaben, kasse.guthaben(ANNA));
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand());
    }

    @Test
    @DisplayName("31na-77 - Tafel und offener Antrag: kein [neu setzen]-Knopf, die Tat sagt"
            + " 'keine stehende Statue' und baut nicht")
    void tafelOhneKnopf() {
        Gedenkseiten g = seiten(bau(attrappe, Map.of("s1", S1)));
        kasse.gutschreiben(ANNA, 2 * PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        long tafel = buch.stifte(ANNA, "Zum Gedenken", 50_000L, T0).eintrag().orElseThrow().id();
        g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, tafel, null);
        assertEquals(Gedenkablage.STEHT, buch.antrag(tafel).orElseThrow().zustand());
        long offen = buch.stifteStatue(ANNA, "wilhelm", "", PREIS, T0).eintrag().orElseThrow()
                .id();
        naht.clear();
        for (long nr : new long[] {tafel, offen}) {
            assertFalse(hatKnopf(g.eintragSeite("Verwalter", nr), GedenkSatz.NEU_NAME),
                    "Nr. " + nr);
            assertEquals(GedenkSatz.NEU_STEHT_NICHT,
                    g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
            assertFalse(hatKnopf(g.neuJaSeite("Verwalter", nr), GedenkSatz.NEU_JA_NAME));
        }
        assertEquals(List.of(), naht);
    }

    @Test
    @DisplayName("31na-78 - Zielplatz [Pruefer 17]: Gefahrenbloecke (eine Liste), Kopf und"
            + " fehlender Boden sind nie ein sicherer Stand")
    void gefahrenliste() {
        // [D19, Pruefer 18] dazu WITHER_ROSE und BUBBLE_COLUMN.
        assertEquals("[BUBBLE_COLUMN, COBWEB, FIRE, LAVA, POWDER_SNOW, SOUL_FIRE,"
                + " SWEET_BERRY_BUSH, WATER, WITHER_ROSE]",
                new TreeSet<>(Statuenbau.GEFAHR).toString());
        assertTrue(Statuenbau.standSicher(true, "AIR", true, "AIR", true, "STONE"));
        assertTrue(Statuenbau.standSicher(true, "SHORT_GRASS", true, "AIR", true, "STONE"));
        for (String g : Statuenbau.GEFAHR) {
            assertFalse(Statuenbau.standSicher(true, g, true, "AIR", true, "STONE"), "Fuss " + g);
            assertFalse(Statuenbau.standSicher(true, "AIR", true, g, true, "STONE"), "Kopf " + g);
        }
        assertFalse(Statuenbau.standSicher(true, "AIR", true, "AIR", false, "AIR"), "kein Boden");
        assertFalse(Statuenbau.standSicher(false, "STONE", true, "AIR", true, "STONE"),
                "Fuss fest");
        assertFalse(Statuenbau.standSicher(true, "AIR", false, "STONE", true, "STONE"),
                "Kopf fest");
    }

    @Test
    @DisplayName("31na-79 - Kein sicherer Stand und kein fester Boden oben [D19]: mit Spielern im"
            + " Kasten weder versetzt noch gesetzt (STAND, Protokoll); ohne Spieler nur gesetzt")
    void rueckfallOhneBoden() {
        List<String> m = new ArrayList<>();
        boolean[] drin = {true};
        Statuenbau.Setzer leere = new Statuenbau.Setzer() {
            @Override
            public void setze(Path datei, Statuenbau.Setzung s) {
                m.add("setze");
            }

            @Override
            public void leere(int x0, int y0, int z0, int x1, int y1, int z1) {
            }

            @Override
            public void versetze(int x0, int y0, int z0, int x1, int y1, int z1, int sx,
                                 int sy, int sz) {
                m.add("versetze");
            }

            @Override
            public boolean standFrei(int x, int y, int z) {
                return false;
            }

            @Override
            public OptionalInt ueberHoechstem(int x, int y, int z) {
                return OptionalInt.empty();
            }

            @Override
            public boolean spielerImKasten(int x0, int y0, int z0, int x1, int y1, int z1) {
                return drin[0];
            }
        };
        assertNull(Statuenbau.zielplatz(8, -51, -79, 180, leere));
        Statuenbau s = bau(leere, Map.of("s1", S1));
        Gedenkablage.Eintrag e = new Gedenkablage.Eintrag(3L, Gedenkwerte.STATUE, ANNA,
                "wilhelm", "", PREIS, "s1", Gedenkablage.STEHT, false, T0, T0, TEAM);
        assertEquals(new Statuenbau.Misslungen(Statuenbau.Fehlschlag.STAND, ""),
                s.baue(e, "neu setzen"));
        assertEquals(List.of(), m);
        assertTrue(protokoll.contains("Statue Nr. 3 [neu setzen]: kein sicherer Stand neben dem"
                + " Sockel und kein fester Boden oben, Spieler oder Begleiter im Kasten - Statue"
                + " nicht gesetzt."),
                protokoll.toString());
        drin[0] = false;
        assertNull(s.baue(e, "neu setzen"));
        assertEquals(List.of("setze"), m);
        assertTrue(protokoll.contains("Statue Nr. 3 [neu setzen]: kein sicherer Stand neben dem"
                + " Sockel und kein fester Boden oben - niemand im Kasten, gesetzt ohne"
                + " Versetzen."), protokoll.toString());
    }

    @Test
    @DisplayName("31na-80 - Der Start setzt keine Bloecke: Statuenbau.baue rufen nur die Freigabe"
            + " und [neu setzen] (Gedenkseiten), das Plugin nie")
    void startBautNicht() throws java.io.IOException {
        Path ort = Path.of("src/main/java/de/freimarken/paper");
        String plugin = java.nio.file.Files.readString(ort.resolve("FreimarkenPlugin.java"));
        String seiten = java.nio.file.Files.readString(ort.resolve("Gedenkseiten.java"));
        assertFalse(plugin.contains("statuenbau.baue(") || plugin.contains(".baue(e"),
                "das Plugin baut keine Statue");
        assertEquals(List.of("s.baue(e, \"neu setzen\")", "s.baue(e.get(), \"Freigabe\")"),
                java.util.regex.Pattern.compile("s\\.baue\\([^;]*\\)").matcher(seiten).results()
                        .map(java.util.regex.MatchResult::group).toList());
    }
}
