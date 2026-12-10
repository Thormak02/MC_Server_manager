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
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [10.12.2026, D24] Live = Beitritt bei der Tafel: Die Freigabe einer TAFEL meldet "steht
 * jetzt" live nur, wenn die Tafel am Ort steht (Gedenktafel.steht) - dieselbe Frage wie der
 * Beitritt seit D23. Hat ihr Platz keinen Ort, gelingt das Zeichnen trotzdem; dann hoert der
 * Stifter nichts, die Merke bleibt, und der Team-Satz ist wie heute.
 */
class GedenkBahnDLiveTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-10T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long PREIS = 640_000L;
    private static final long TAFELPREIS = 70_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Gedenkliste.Sockelort S1 = new Gedenkliste.Sockelort(8, -51, -79, 180,
            new Rennstrecke.Punkt(8, -52, -77, 0.0F));
    private static final String STEHT_T1 = "Deine Gedenktafel steht jetzt - Platz t1: Von Anna";
    private static final String STATUE_STEHT = "Deine Statue (Wilhelm der Seefahrer) steht"
            + " jetzt - Sockel s1.";

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Spielerprobe anna;
    private final Map<UUID, Player> da = new HashMap<>();

    private final World welt = (World) Proxy.newProxyInstance(
            GedenkBahnDLiveTest.class.getClassLoader(), new Class<?>[] {World.class},
            (selbst, m, a) -> switch (m.getName()) {
                case "isChunkLoaded" -> false;
                case "equals" -> selbst == a[0];
                case "hashCode" -> System.identityHashCode(selbst);
                case "toString" -> "Welt-Attrappe";
                default -> throw new UnsupportedOperationException(m.getName());
            });

    private final Statuenbau.Setzer setzer = new Statuenbau.Setzer() {
        @Override
        public void setze(Path datei, Statuenbau.Setzung s) {
        }

        @Override
        public void leere(int x0, int y0, int z0, int x1, int y1, int z1) {
        }

        @Override
        public void versetze(int x0, int y0, int z0, int x1, int y1, int z1, int sx, int sy,
                             int sz) {
        }

        @Override
        public boolean standFrei(int x, int y, int z) {
            return true;
        }

        @Override
        public OptionalInt ueberHoechstem(int x, int y, int z) {
            return OptionalInt.empty();
        }

        @Override
        public boolean spielerImKasten(int x0, int y0, int z0, int x1, int y1, int z1) {
            return false;
        }
    };

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        buch = new Gedenkbuch(new SpeicherGedenken(), () -> new Gedenkwerte(true, TAFELPREIS,
                true, true, List.of("t1", "t2"), PREIS, List.of("s1"),
                List.of("wilhelm", "johann")), kasse, new Speicherzug());
        anna = new Spielerprobe("Anna", ANNA);
        da.clear();
    }

    private static Logger still() {
        Logger l = Logger.getAnonymousLogger();
        l.setUseParentHandlers(false);
        return l;
    }

    /** Eine Tafel mit den genannten Orten (gedenken.tafeln) - die Plaetze sind t1 und t2. */
    private Gedenktafel tafel(String... plaetze) {
        Map<String, Rennstrecke.Punkt> orte = new LinkedHashMap<>();
        int x = 0;
        for (String p : plaetze) {
            orte.put(p, new Rennstrecke.Punkt(x, -60, 0, 0.0F));
            x += 2;
        }
        return new Gedenktafel(welt, buch, orte, Map.of(), v -> v, SPRACHE, wer -> "Anna",
                still(), ZoneId.of("UTC"));
    }

    /** Die Seiten wie in richteBahnDEin verdrahtet: zeichne UND die Tafelfrage der Tafel. */
    private Gedenkseiten seiten(Gedenktafel t) {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, t::hatTafel,
                t::zeichne, wer -> "Anna", () -> T0, da::get);
        g.gibStatuen(new Statuenbau(v, Map.of("s1", S1), setzer, still()));
        g.gibTafelfrage(t::steht);
        return g;
    }

    private long stifteTafel() {
        kasse.gutschreiben(ANNA, TAFELPREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifte(ANNA, "Von Anna", TAFELPREIS, T0).eintrag().orElseThrow().id();
    }

    private long stifteStatue() {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifteStatue(ANNA, "wilhelm", "", PREIS, T0).eintrag().orElseThrow().id();
    }

    private boolean ungelesen(long nr) {
        return buch.antrag(nr).orElseThrow().stifterUngelesen();
    }

    private List<String> chat() {
        return anna.chatBild().stream().map(z -> z.replaceAll("&#[0-9a-f]{6}|&.", "")).toList();
    }

    @Test
    @DisplayName("31na-114 - Tafel freigegeben, Platz ohne Ort, Stifter da: gezeichnet, aber"
            + " live nichts, Merke bleibt; nach Eintrag des Orts genau EINE Beitrittszeile")
    void platzOhneOrtLiveStill() {
        Gedenktafel ohne = tafel("t2");
        Gedenkseiten g = seiten(ohne);
        da.put(ANNA, anna.spieler());
        long nr = stifteTafel();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz(),
                "der Team-Satz wie heute");
        assertEquals("t1", buch.antrag(nr).orElseThrow().platz(), "der Platz ohne Ort");
        assertTrue(ohne.zeichne(), "das Zeichnen gelingt");
        assertFalse(ohne.steht(buch.antrag(nr).orElseThrow()), "aber die Tafel steht nicht");
        assertEquals(List.of(), anna.chatBild(), "kein 'steht' live");
        assertTrue(ungelesen(nr), "Merke bleibt");
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "auch beim Beitritt still");
        assertTrue(ungelesen(nr));
        // Der Ort wird eingetragen (Neustart): neue Tafel, neue Seiten, Zeichnen beim Start.
        Gedenktafel mit = tafel("t1", "t2");
        Gedenkseiten neu = seiten(mit);
        assertTrue(mit.zeichne());
        neu.liefereHinweise(anna.spieler());
        assertEquals(List.of(STEHT_T1), chat());
        assertFalse(ungelesen(nr), "gelesen");
        anna.vergessen();
        neu.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "genau einmal");
    }

    @Test
    @DisplayName("31na-115 - Tafel MIT Ort und Statue: live wie heute - genau eine Zeile je"
            + " Freigabe, gelesen, der Beitritt bleibt still")
    void mitOrtLiveWieHeute() {
        Gedenktafel t = tafel("t1", "t2");
        Gedenkseiten g = seiten(t);
        da.put(ANNA, anna.spieler());
        long nr = stifteTafel();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertEquals(List.of(STEHT_T1), chat());
        assertFalse(ungelesen(nr), "live heisst gelesen");
        anna.vergessen();
        // Eine Statue wartet nie auf die Tafel (die Tafel kennt nur Tafeln).
        long statue = stifteStatue();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, statue, null).satz());
        assertEquals(List.of(STATUE_STEHT), chat());
        assertFalse(ungelesen(statue));
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel beim Beitritt");
    }
}
