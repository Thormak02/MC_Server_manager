package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Gedenkbuch;
import de.freimarken.kern.Gedenkwerte;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.SpeicherGedenken;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Zug;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [09.12.2026, D22, Pruefer 20] "Deine Statue steht jetzt" hoert der Stifter nach [neu setzen]
 * nur, wenn er es nie gehoert hat (Freigabe ohne Bau); die Reparatur einer gemeldeten Statue
 * bleibt still.
 */
class GedenkBahnDEinmalTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long PREIS = 640_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Gedenkliste.Sockelort S1 = new Gedenkliste.Sockelort(8, -51, -79, 180,
            new Rennstrecke.Punkt(8, -52, -77, 0.0F));

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Spielerprobe anna;
    /** Wer gerade da ist - die Naht spielerVon. */
    private final Map<UUID, Player> da = new HashMap<>();
    private final List<String> naht = new ArrayList<>();
    /** Die Welt der Attrappe: Stand da? Jemand im Kasten? Wirft das Setzen? */
    private boolean standDa;
    private boolean jemandDrin;
    private boolean wirf;
    /** Der Zug der Attrappe: fuehrt aus und meldet danach Ungewiss, wenn gesetzt. */
    private boolean ungewiss;

    private final Statuenbau.Setzer welt = new Statuenbau.Setzer() {
        @Override
        public void setze(Path datei, Statuenbau.Setzung s) {
            naht.add("setze");
            if (wirf) {
                throw new IllegalStateException("Vorlage kaputt");
            }
        }

        @Override
        public void leere(int x0, int y0, int z0, int x1, int y1, int z1) {
            naht.add("leere");
        }

        @Override
        public void versetze(int x0, int y0, int z0, int x1, int y1, int z1, int sx, int sy,
                             int sz) {
            naht.add("versetze");
        }

        @Override
        public boolean standFrei(int x, int y, int z) {
            return standDa;
        }

        @Override
        public OptionalInt ueberHoechstem(int x, int y, int z) {
            return OptionalInt.empty();
        }

        @Override
        public boolean spielerImKasten(int x0, int y0, int z0, int x1, int y1, int z1) {
            return jemandDrin;
        }
    };

    private final Zug zug = new Zug() {
        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            T t = tat.get();
            if (ungewiss) {
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
            return t;
        }
    };

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        buch = new Gedenkbuch(new SpeicherGedenken(), () -> new Gedenkwerte(true, 50_000L, true,
                true, List.of("t1"), PREIS, List.of("s1"), List.of("wilhelm", "johann")), kasse,
                zug);
        anna = new Spielerprobe("Anna", ANNA);
        da.clear();
        naht.clear();
        standDa = true;
        jemandDrin = false;
        wirf = false;
        ungewiss = false;
    }

    private Gedenkseiten seiten() {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true, () -> true,
                wer -> "Anna", () -> T0, da::get);
        Logger still = Logger.getAnonymousLogger();
        still.setUseParentHandlers(false);
        g.gibStatuen(new Statuenbau(v, Map.of("s1", S1), welt, still));
        return g;
    }

    private long beantragt() {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifteStatue(ANNA, "wilhelm", "", PREIS, T0).eintrag().orElseThrow().id();
    }

    private List<String> chat() {
        return anna.chatBild().stream().map(z -> z.replaceAll("&#[0-9a-f]{6}|&.", "")).toList();
    }

    private boolean ungelesen(long nr) {
        return buch.antrag(nr).orElseThrow().stifterUngelesen();
    }

    private static final String STEHT = "Deine Statue (Wilhelm der Seefahrer) steht jetzt"
            + " - Sockel s1.";

    /** Freigabe mit Wurf: freigegeben, nicht gesetzt, Merke still gelesen (nie gemeldet). */
    private long freigegebenNichtGesetzt(Gedenkseiten g) {
        long nr = beantragt();
        wirf = true;
        assertEquals(GedenkSatz.STATUE_FREIGEGEBEN_NICHT_GESETZT,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        wirf = false;
        assertFalse(ungelesen(nr));
        return nr;
    }

    private void neuGesetzt(Gedenkseiten g, long nr) {
        assertEquals(GedenkSatz.NEU_GESETZT,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
    }

    @Test
    @DisplayName("31na-103 - Nie gemeldet, online: [neu setzen] meldet genau einmal 'steht"
            + " jetzt'; ein zweites [neu setzen] bleibt still, die Merke FALSE")
    void nieGemeldetOnline() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = freigegebenNichtGesetzt(g);
        assertEquals(List.of(), anna.chatBild());
        neuGesetzt(g, nr);
        assertEquals(List.of(STEHT), chat());
        assertFalse(ungelesen(nr), "live heisst gelesen");
        anna.vergessen();
        neuGesetzt(g, nr);
        assertEquals(List.of(), anna.chatBild(), "gemeldet: die Reparatur bleibt still");
        assertFalse(ungelesen(nr));
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel beim Beitritt");
    }

    @Test
    @DisplayName("31na-104 - Nie gemeldet, offline: zwei [neu setzen] -> genau EINE Zeile beim"
            + " Beitritt; ein drittes [neu setzen] danach merkt nichts")
    void nieGemeldetOffline() {
        Gedenkseiten g = seiten();
        long nr = freigegebenNichtGesetzt(g);
        neuGesetzt(g, nr);
        assertTrue(ungelesen(nr), "gemerkt");
        neuGesetzt(g, nr);
        assertTrue(ungelesen(nr));
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(STEHT), chat());
        assertFalse(ungelesen(nr));
        anna.vergessen();
        neuGesetzt(g, nr);
        assertFalse(ungelesen(nr), "beim Beitritt gemeldet: still");
        da.put(ANNA, anna.spieler());
        neuGesetzt(g, nr);
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "weder live noch beim Beitritt");
    }

    @Test
    @DisplayName("31na-105 - Normal gesetzt und gemeldet (live oder beim Beitritt): [neu setzen]"
            + " repariert still - kein Satz, Merke bleibt FALSE")
    void gemeldetBleibtStill() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long live = beantragt();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, live, null).satz());
        assertEquals(List.of(STEHT), chat());
        anna.vergessen();
        neuGesetzt(g, live);
        assertEquals(List.of(), anna.chatBild(), "online: still");
        assertFalse(ungelesen(live));
        da.clear();
        neuGesetzt(g, live);
        assertFalse(ungelesen(live), "offline: nichts gemerkt");
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild());
        // Offline freigegeben, beim Beitritt gemeldet: ebenso still.
        assertEquals(GedenkSatz.STATUE_TEAM_ENTFERNT, g.teamTat(TEAM, true,
                Gedenkseiten.ENTFERNEN, live, "weg").satz());
        g.liefereHinweise(anna.spieler());
        anna.vergessen();
        long spaet = beantragt();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, spaet, null).satz());
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(STEHT), chat());
        anna.vergessen();
        neuGesetzt(g, spaet);
        assertFalse(ungelesen(spaet));
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild());
    }

    @Test
    @DisplayName("31na-106 - Ungewisse Freigabe, gelungen und noch ungelesen: [neu setzen]"
            + " merkt nichts dazu, der Beitritt bringt genau eine Zeile")
    void ungewissUngelesen() {
        Gedenkseiten g = seiten();
        long nr = beantragt();
        ungewiss = true;
        assertEquals(GedenkSatz.TEAM_UNGEWISS,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        ungewiss = false;
        assertTrue(ungelesen(nr));
        neuGesetzt(g, nr);
        assertTrue(ungelesen(nr));
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(STEHT), chat());
        anna.vergessen();
        neuGesetzt(g, nr);
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild());
    }

    @Test
    @DisplayName("31na-113 - [D24, Pruefer 22] Ungewisse Freigabe, gelungen, Marke ungelesen,"
            + " Stifter DA: [neu setzen] meldet sofort genau EINE Zeile, gelesen; Beitritt still")
    void ungewissUngelesenDa() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = beantragt();
        ungewiss = true;
        assertEquals(GedenkSatz.TEAM_UNGEWISS,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        ungewiss = false;
        assertEquals(List.of(), anna.chatBild(), "die ungewisse Freigabe sagt nichts");
        assertTrue(ungelesen(nr), "festgeschrieben, nicht gehoert");
        neuGesetzt(g, nr);
        assertEquals(List.of(STEHT), chat(), "sofort, genau einmal");
        assertFalse(ungelesen(nr), "live heisst gelesen");
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel beim Beitritt");
        neuGesetzt(g, nr);
        assertEquals(List.of(), anna.chatBild(), "nun gemeldet: die Reparatur bleibt still");
        assertFalse(ungelesen(nr));
    }
}
