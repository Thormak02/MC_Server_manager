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
 * [10.12.2026, D25] Ungewisse Freigabe, und danach ist auch das frische Lesen gestoert: Der
 * Bau lief nie. Der Stifter hoert "steht" genau dann, wenn es steht - die Statue erst nach
 * einem gelungenen [neu setzen] (genau eine Zeile), die Tafel erst nach dem Zeichnen. Bis
 * dahin bleibt die Merke ungelesen.
 */
class GedenkBahnDUngewissTest {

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
    private static final String TAFEL_STEHT = "Deine Gedenktafel steht jetzt - Platz t1:"
            + " Von Anna";

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Spielerprobe anna;
    private final Map<UUID, Player> da = new HashMap<>();
    private final List<String> naht = new ArrayList<>();
    /** Der Zug meldet nach dem Festschreiben Ungewiss - und danach ist die Leitung weg. */
    private boolean ungewiss;
    /** Leitung weg: das Lesen eines Eintrags wirft. */
    private boolean liesWirft;
    /** [D27] Nur der Merker "nie gebaut": Lesen bzw. Loeschen wirft. */
    private boolean merkerLesenWirft;
    private boolean merkerLoeschenWirft;
    /** Die Tafel-Attrappen: gezeichnet? steht die Tafel am Ort? */
    private boolean gezeichnet;
    private boolean tafelSteht;

    private final Statuenbau.Setzer welt = new Statuenbau.Setzer() {
        @Override
        public void setze(Path datei, Statuenbau.Setzung s) {
            naht.add("setze");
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
            T t = tat.get();
            if (ungewiss) {
                liesWirft = true;
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
            return t;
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
            if (merkerLoeschenWirft) {
                throw new IllegalStateException("Merker nicht loeschbar");
            }
            return innen.gebaut(id);
        }

        @Override
        public boolean nieGebaut(long id) {
            leitung();
            if (merkerLesenWirft) {
                throw new IllegalStateException("Merker nicht lesbar");
            }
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
        merkerLesenWirft = false;
        merkerLoeschenWirft = false;
        gezeichnet = true;
        tafelSteht = false;
    }

    private Gedenkseiten seiten() {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true, () -> {
            naht.add("zeichne");
            return gezeichnet;
        }, wer -> "Anna", () -> T0, da::get);
        Logger still = Logger.getAnonymousLogger();
        still.setUseParentHandlers(false);
        g.gibStatuen(new Statuenbau(v, Map.of("s1", S1), welt, still));
        g.gibTafelfrage(e -> tafelSteht);
        return g;
    }

    private long statueBeantragt() {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifteStatue(ANNA, "wilhelm", "", PREIS, T0).eintrag().orElseThrow().id();
    }

    private long tafelBeantragt() {
        kasse.gutschreiben(ANNA, TAFELPREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifte(ANNA, "Von Anna", TAFELPREIS, T0).eintrag().orElseThrow().id();
    }

    /** Freigabe: festgeschrieben, Ungewiss gemeldet, frisches Lesen wirft; danach Leitung da. */
    private void ungewissFreigegeben(Gedenkseiten g, long nr) {
        ungewiss = true;
        assertEquals(GedenkSatz.TEAM_UNGEWISS,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertTrue(liesWirft, "das frische Lesen war gestoert");
        ungewiss = false;
        liesWirft = false;
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand(),
                "festgeschrieben");
    }

    private boolean ungelesen(long nr) {
        return buch.antrag(nr).orElseThrow().stifterUngelesen();
    }

    private void neuGesetzt(Gedenkseiten g, long nr) {
        assertEquals(GedenkSatz.NEU_GESETZT,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
    }

    private List<String> chat() {
        return anna.chatBild().stream().map(z -> z.replaceAll("&#[0-9a-f]{6}|&.", "")).toList();
    }

    @Test
    @DisplayName("31na-117 - Statue, ungewisse Freigabe und Lesefehler: nie gebaut, der"
            + " Beitritt still, die Merke ungelesen; nach [neu setzen] beim Beitritt genau EINE"
            + " Zeile")
    void statueNieGebautFort() {
        Gedenkseiten g = seiten();
        long nr = statueBeantragt();
        ungewissFreigegeben(g, nr);
        assertFalse(naht.contains("setze"), "nichts gebaut");
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein 'steht' ueber leerem Sockel");
        assertTrue(ungelesen(nr), "die Merke bleibt, bis sie steht");
        neuGesetzt(g, nr);
        assertTrue(naht.contains("setze"));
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
    @DisplayName("31na-118 - Statue, ungewisse Freigabe und Lesefehler, Stifter DA: still bis"
            + " [neu setzen], dann sofort genau EINE Zeile; Beitritt danach still")
    void statueNieGebautDa() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = statueBeantragt();
        ungewissFreigegeben(g, nr);
        assertEquals(List.of(), anna.chatBild());
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein 'steht' ueber leerem Sockel");
        assertTrue(ungelesen(nr));
        neuGesetzt(g, nr);
        assertEquals(List.of(STATUE_STEHT), chat(), "sofort, genau einmal");
        assertFalse(ungelesen(nr));
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel beim Beitritt");
    }

    @Test
    @DisplayName("31na-133 - D27 Neustart: ungewisse Freigabe, danach wirft JEDER Ablage-Aufruf;"
            + " nach dem Neustart sagt der Beitritt kein 'steht' ueber leerem Sockel; erst"
            + " [neu setzen] bringt genau EINE Zeile und loescht den Merker")
    void neustartNieGebaut() {
        Gedenkseiten g = seiten();
        long nr = statueBeantragt();
        ungewissFreigegeben(g, nr);
        assertFalse(naht.contains("setze"), "nichts gebaut");
        assertTrue(buch.nieGebaut(nr), "gesetzt im selben Schreiben wie steht");
        Gedenkseiten neu = seiten();
        neu.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein 'steht' ueber leerem Sockel");
        assertTrue(ungelesen(nr), "die Merke bleibt, bis sie steht");
        neuGesetzt(neu, nr);
        assertFalse(buch.nieGebaut(nr), "der gelungene Bau loescht den Merker");
        assertEquals(List.of(), anna.chatBild(), "Anna ist fort");
        neu.liefereHinweise(anna.spieler());
        assertEquals(List.of(STATUE_STEHT), chat(), "genau eine Zeile");
        anna.vergessen();
        seiten().liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel, auch nach einem Neustart");
    }

    @Test
    @DisplayName("31na-134 - D27: eine gewoehnliche Freigabe mit gelungenem Bau loescht den"
            + " Merker sofort; der Beitritt nach einem Neustart sagt 'steht' genau einmal")
    void gewoehnlichGebaut() {
        Gedenkseiten g = seiten();
        long nr = statueBeantragt();
        assertTrue(g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null) != null);
        assertTrue(naht.contains("setze"));
        assertFalse(buch.nieGebaut(nr));
        seiten().liefereHinweise(anna.spieler());
        assertEquals(List.of(STATUE_STEHT), chat(), "genau eine Zeile");
        anna.vergessen();
        seiten().liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild());
    }

    @Test
    @DisplayName("31na-135 - D27: der Merker ist nicht lesbar - der Beitritt bleibt still (eher"
            + " nichts als Falsches), die Merke ungelesen; lesbar: genau EINE Zeile")
    void merkerNichtLesbar() {
        Gedenkseiten g = seiten();
        long nr = statueBeantragt();
        assertTrue(g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null) != null);
        assertFalse(buch.nieGebaut(nr), "gebaut");
        merkerLesenWirft = true;
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "nicht lesbar: still");
        assertTrue(ungelesen(nr));
        merkerLesenWirft = false;
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(STATUE_STEHT), chat(), "genau eine Zeile");
    }

    @Test
    @DisplayName("31na-136 - D27: gesetzt, aber der Merker laesst sich nicht loeschen - der"
            + " anwesende Stifter hoert nichts (eine Klage); [neu setzen] bringt genau EINE Zeile")
    void merkerNichtLoeschbar() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = statueBeantragt();
        merkerLoeschenWirft = true;
        assertTrue(g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null) != null);
        assertTrue(naht.contains("setze"), "gebaut");
        assertTrue(buch.nieGebaut(nr), "nicht geloescht");
        assertEquals(List.of(), anna.chatBild(), "kein 'steht' ohne geloeschten Merker");
        assertTrue(ungelesen(nr));
        merkerLoeschenWirft = false;
        neuGesetzt(g, nr);
        assertEquals(List.of(STATUE_STEHT), chat(), "genau eine Zeile");
        assertFalse(ungelesen(nr));
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel");
    }

    @Test
    @DisplayName("31na-119 - Tafel, ungewisse Freigabe und Lesefehler: der Beitritt still, bis"
            + " die Tafel steht, dann genau EINE Zeile")
    void tafelNichtGezeichnet() {
        Gedenkseiten g = seiten();
        long nr = tafelBeantragt();
        gezeichnet = false;
        ungewissFreigegeben(g, nr);
        assertTrue(naht.contains("zeichne"));
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "nicht gezeichnet: still");
        assertTrue(ungelesen(nr));
        tafelSteht = true;
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(TAFEL_STEHT), chat(), "genau eine Zeile");
        assertFalse(ungelesen(nr));
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild());
    }
}
