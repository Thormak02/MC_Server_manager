package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Gedenkablage;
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
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [10.12.2026, D27, Pruefer 25] Eine erste Freigabe meldet Ungewiss, ohne festzuschreiben, und
 * das frische Lesen ist gestoert (bis D25 stand dann der fluechtige Merker "nie gebaut", und er
 * verschluckte jeden spaeteren Hinweis). Gibt das Team spaeter erneut
 * frei und der Bau gelingt, hoert der Stifter "steht" genau einmal - live oder beim Beitritt.
 * Misslingt der zweite Bau, bleibt er still wie seit D20.
 */
class GedenkPruefer25BahnDTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-10T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long TAFELPREIS = 50_000L;
    private static final long PREIS = 640_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Gedenkliste.Sockelort S1 = new Gedenkliste.Sockelort(8, -51, -79, 180,
            new Rennstrecke.Punkt(8, -52, -77, 0.0F));
    private static final String STATUE_STEHT = "Deine Statue (Wilhelm der Seefahrer) steht"
            + " jetzt - Sockel s1.";

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Spielerprobe anna;
    private final Map<UUID, Player> da = new HashMap<>();
    private final List<String> naht = new ArrayList<>();
    /** Der Zug meldet Ungewiss, OHNE festzuschreiben - und danach ist die Leitung weg. */
    private boolean ungewiss;
    /** Leitung weg: das Lesen eines Eintrags wirft. */
    private boolean liesWirft;
    /** Das Setzen der Vorlage wirft (der Bau misslingt: WURF). */
    private boolean setzeWirft;

    private final Statuenbau.Setzer welt = new Statuenbau.Setzer() {
        @Override
        public void setze(Path datei, Statuenbau.Setzung s) {
            naht.add("setze");
            if (setzeWirft) {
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

    private final Zug zug = new Zug() {
        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            if (ungewiss) {
                liesWirft = true;
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
            return tat.get();
        }
    };

    /** Die Ablage der Attrappe: SpeicherGedenken, nur {@code lies} wirft bei Leitung weg. */
    private final class Ablage implements Gedenkablage {
        private final SpeicherGedenken innen = new SpeicherGedenken();

        /** [D27] Leitung weg: JEDER Aufruf wirft, Lesen wie Schreiben. */
        private void leitung() {
            if (liesWirft) {
                throw new IllegalStateException("Leitung weg");
            }
        }

        @Override
        public long beantrage(String art, UUID stifter, String vorlage, String text, long preis,
                              Instant am) {
            leitung();
            return innen.beantrage(art, stifter, vorlage, text, preis, am);
        }

        @Override
        public Optional<Eintrag> lies(long id) {
            leitung();
            return innen.lies(id);
        }

        @Override
        public List<Eintrag> beantragte(String art) {
            leitung();
            return innen.beantragte(art);
        }

        @Override
        public List<Eintrag> vonStifter(UUID stifter) {
            leitung();
            return innen.vonStifter(stifter);
        }

        @Override
        public Set<String> belegtePlaetze(String art) {
            leitung();
            return innen.belegtePlaetze(art);
        }

        @Override
        public List<Eintrag> stehende(String art) {
            leitung();
            return innen.stehende(art);
        }

        @Override
        public boolean setzePlatz(long id, String platz, UUID team, Instant am) {
            leitung();
            return innen.setzePlatz(id, platz, team, am);
        }

        @Override
        public boolean entscheide(long id, String von, String nach, UUID team, Instant am,
                                  String grund) {
            leitung();
            return innen.entscheide(id, von, nach, team, am, grund);
        }

        @Override
        public List<Eintrag> ungeleseneVon(UUID stifter) {
            leitung();
            return innen.ungeleseneVon(stifter);
        }

        @Override
        public boolean vermerkeGelesen(long id, String zustand) {
            leitung();
            return innen.vermerkeGelesen(id, zustand);
        }

        @Override
        public boolean vermerkeStill(long id, String zustand) {
            leitung();
            return innen.vermerkeStill(id, zustand);
        }

        @Override
        public boolean merkeNeu(long id) {
            leitung();
            return innen.merkeNeu(id);
        }

        @Override
        public boolean gebaut(long id) {
            leitung();
            return innen.gebaut(id);
        }

        @Override
        public boolean nieGebaut(long id) {
            leitung();
            return innen.nieGebaut(id);
        }
    }

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        buch = new Gedenkbuch(new Ablage(), () -> new Gedenkwerte(true, TAFELPREIS, true,
                true, List.of("t1"), PREIS, List.of("s1"), List.of("wilhelm", "johann")), kasse,
                zug);
        anna = new Spielerprobe("Anna", ANNA);
        da.clear();
        naht.clear();
        ungewiss = false;
        liesWirft = false;
        setzeWirft = false;
    }

    private Gedenkseiten seiten() {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true,
                () -> true, wer -> "Anna", () -> T0, da::get);
        Logger still = Logger.getAnonymousLogger();
        still.setUseParentHandlers(false);
        g.gibStatuen(new Statuenbau(v, Map.of("s1", S1), welt, still));
        g.gibTafelfrage(e -> true);
        return g;
    }

    private long statueBeantragt() {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifteStatue(ANNA, "wilhelm", "", PREIS, T0).eintrag().orElseThrow().id();
    }

    /** Erste Freigabe: Ungewiss ohne Festschreiben, frisches Lesen wirft; danach Leitung da. */
    private void ungewissNichtGeschrieben(Gedenkseiten g, long nr) {
        ungewiss = true;
        assertEquals(GedenkSatz.TEAM_UNGEWISS,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertTrue(liesWirft, "das frische Lesen war gestoert");
        ungewiss = false;
        liesWirft = false;
        assertEquals(Gedenkablage.BEANTRAGT, buch.antrag(nr).orElseThrow().zustand(),
                "nicht festgeschrieben - das Team gibt erneut frei");
        assertFalse(naht.contains("setze"), "nichts gebaut");
    }

    private void zweiteFreigabe(Gedenkseiten g, long nr) {
        assertTrue(g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null) != null);
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand(),
                "die zweite Freigabe ist festgeschrieben");
    }

    private boolean ungelesen(long nr) {
        return buch.antrag(nr).orElseThrow().stifterUngelesen();
    }

    private List<String> chat() {
        return anna.chatBild().stream().map(z -> z.replaceAll("&#[0-9a-f]{6}|&.", "")).toList();
    }

    @Test
    @DisplayName("31na-127 - Pruefer 25: erste Freigabe ungewiss und unlesbar, zweite gelingt,"
            + " Stifter DA: sofort genau EINE Zeile 'steht', der Beitritt danach still")
    void zweiteFreigabeDa() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = statueBeantragt();
        ungewissNichtGeschrieben(g, nr);
        zweiteFreigabe(g, nr);
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand());
        assertTrue(naht.contains("setze"), "gebaut");
        assertEquals(List.of(STATUE_STEHT), chat(), "live genau einmal");
        assertFalse(ungelesen(nr));
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel beim Beitritt");
    }

    @Test
    @DisplayName("31na-128 - Pruefer 25: erste Freigabe ungewiss und unlesbar, zweite gelingt,"
            + " Stifter FORT: der Beitritt bringt genau EINE Zeile 'steht'")
    void zweiteFreigabeFort() {
        Gedenkseiten g = seiten();
        long nr = statueBeantragt();
        ungewissNichtGeschrieben(g, nr);
        zweiteFreigabe(g, nr);
        assertTrue(naht.contains("setze"), "gebaut");
        assertEquals(List.of(), anna.chatBild(), "Anna ist fort");
        assertTrue(ungelesen(nr));
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(STATUE_STEHT), chat(), "genau eine Zeile");
        assertFalse(ungelesen(nr));
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel");
    }

    @Test
    @DisplayName("31na-129 - Pruefer 25: der zweite Bau misslingt - still wie D20 (live und beim"
            + " Beitritt); erst [neu setzen] bringt genau EINE Zeile")
    void zweiterBauMisslingt() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = statueBeantragt();
        ungewissNichtGeschrieben(g, nr);
        setzeWirft = true;
        zweiteFreigabe(g, nr);
        assertTrue(naht.contains("setze"), "versucht");
        assertEquals(List.of(), anna.chatBild(), "kein 'steht' ueber leerem Sockel");
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "auch beim Beitritt still");
        setzeWirft = false;
        assertEquals(GedenkSatz.NEU_GESETZT,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
        assertEquals(List.of(STATUE_STEHT), chat(), "nach [neu setzen] genau einmal");
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel");
    }
}
