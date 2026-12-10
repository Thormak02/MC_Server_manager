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
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [09.12.2026, D21, Gutachten 12] Die Statue mauert keinen Begleiter ein: Pferd und Haustier im
 * Kasten zaehlen wie Spieler, gehen VOR dem Versetzen heim (BEFEHL), der Besitzer hoert es einmal.
 * Dazu: "Deine Gedenktafel steht jetzt" erst, wenn die Tafel gezeichnet ist.
 */
class GedenkBahnDBegleiterTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long PREIS = 640_000L;
    private static final long TAFELPREIS = 70_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Gedenkliste.Sockelort S1 = new Gedenkliste.Sockelort(8, -51, -79, 180,
            new Rennstrecke.Punkt(8, -52, -77, 0.0F));

    /** Ein Wesen am Kasten: Spieler (Standort drin?) oder markierter Begleiter. */
    private record Wesen(String name, boolean spieler, boolean drin, boolean begleiter,
                         boolean aktiv, boolean tier, UUID besitzer) {

        static Wesen spieler(String name) {
            return new Wesen(name, true, true, false, false, false, null);
        }

        static Wesen pferd(String name, UUID besitzer) {
            return new Wesen(name, false, false, true, true, false, besitzer);
        }

        static Wesen tier(String name, UUID besitzer) {
            return new Wesen(name, false, false, true, true, true, besitzer);
        }

        static Wesen fremd(String name) {
            return new Wesen(name, false, false, true, false, false, ANNA);
        }
    }

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    /** Wirft gelesen (vermerkeGelesen) - Block 2. */
    private boolean gelesenWirft;
    private Spielerprobe anna;
    private final Map<UUID, Player> da = new HashMap<>();
    /** EINE Mitschrift fuer Welt und Haken - die Reihenfolge ist die Zusage. */
    private final List<String> naht = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    private final List<Wesen> amKasten = new ArrayList<>();
    private boolean standDa;
    /** Was die Tafel-Attrappe meldet: gezeichnet? */
    private boolean gezeichnet;

    private final Statuenbau.Kastenhaken<Wesen> haken = new Statuenbau.Kastenhaken<>() {
        @Override
        public boolean istBegleiter(Wesen w) {
            return w.begleiter();
        }

        @Override
        public boolean istAktiv(Wesen w) {
            return w.aktiv();
        }

        @Override
        public boolean istTier(Wesen w) {
            return w.tier();
        }

        @Override
        public Optional<UUID> besitzer(Wesen w) {
            return Optional.ofNullable(w.besitzer());
        }

        @Override
        public void heim(UUID b, Begleiterwache.Grund grund) {
            naht.add("heim " + name(b) + " " + grund);
        }

        @Override
        public void heimTier(UUID b, Begleiterwache.Grund grund) {
            naht.add("heimTier " + name(b) + " " + grund);
        }

        @Override
        public void entferne(Wesen w) {
            naht.add("entferne " + w.name());
        }

        @Override
        public void teleportiere(Wesen w) {
            naht.add("teleportiere " + w.name());
        }

        @Override
        public void melde(UUID b) {
            naht.add("melde " + name(b));
        }
    };

    private static String name(UUID b) {
        return ANNA.equals(b) ? "Anna" : BERT.equals(b) ? "Bert" : String.valueOf(b);
    }

    /** Die Welt der Attrappe: Kastenliste und Raeumen ueber DIESELBEN Helfer wie das Plugin. */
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
        public void versetze(String platz, int x0, int y0, int z0, int x1, int y1, int z1,
                             int sx, int sy, int sz) {
            naht.add("versetze " + platz);
            Statuenbau.raeumeKasten(liste(), haken);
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
            return !liste().isEmpty();
        }
    };

    private List<Wesen> liste() {
        return Statuenbau.imKasten(amKasten, w -> w.spieler() && w.drin(), Wesen::begleiter);
    }

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        SpeicherGedenken echt = new SpeicherGedenken();
        Gedenkablage ablage = (Gedenkablage) Proxy.newProxyInstance(
                GedenkBahnDBegleiterTest.class.getClassLoader(),
                new Class<?>[] {Gedenkablage.class}, (selbst, m, a) -> {
                    if (gelesenWirft && m.getName().equals("vermerkeStill")) {
                        throw new IllegalStateException("Leitung weg");
                    }
                    try {
                        return m.invoke(echt, a);
                    } catch (InvocationTargetException innen) {
                        throw innen.getCause();
                    }
                });
        buch = new Gedenkbuch(ablage, () -> new Gedenkwerte(true, TAFELPREIS, true, true,
                List.of("t1", "t2"), PREIS, List.of("s1"), List.of("wilhelm", "johann")), kasse,
                new Speicherzug());
        anna = new Spielerprobe("Anna", ANNA);
        da.clear();
        naht.clear();
        protokoll.clear();
        amKasten.clear();
        standDa = true;
        gezeichnet = true;
        gelesenWirft = false;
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

    private Gedenkseiten seiten() {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true,
                () -> {
                    naht.add("zeichne");
                    return gezeichnet;
                }, wer -> "Anna", () -> T0, da::get);
        g.gibStatuen(new Statuenbau(v, Map.of("s1", S1), welt, mitschreiber()));
        return g;
    }

    private long statue() {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifteStatue(ANNA, "wilhelm", "", PREIS, T0).eintrag().orElseThrow().id();
    }

    private long tafel() {
        kasse.gutschreiben(ANNA, TAFELPREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifte(ANNA, "Von Anna", TAFELPREIS, T0).eintrag().orElseThrow().id();
    }

    private boolean ungelesen(long nr) {
        return buch.antrag(nr).orElseThrow().stifterUngelesen();
    }

    private List<String> chat() {
        return anna.chatBild().stream().map(z -> z.replaceAll("&#[0-9a-f]{6}|&.", "")).toList();
    }

    @Test
    @DisplayName("31na-92 - Nur ein reiterloses Pferd im Kasten, kein Zielplatz: STAND, nichts"
            + " gesetzt, das Pferd bleibt; leerer Kasten ohne Zielplatz wird gesetzt")
    void pferdOhneZielplatz() {
        Gedenkseiten g = seiten();
        long nr = statue();
        standDa = false;
        amKasten.add(Wesen.pferd("Pferd", ANNA));
        assertEquals(GedenkSatz.STATUE_FREIGEGEBEN_KEIN_STAND,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertEquals(List.of("zeichne"), naht);
        // Gegenbild: niemand am Kasten -> gesetzt (die Liste, nicht ein fester Wert).
        naht.clear();
        amKasten.clear();
        assertEquals(GedenkSatz.NEU_GESETZT,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
        assertEquals(List.of("setze"), naht);
        // Ein Spieler AUSSERHALB (Standort nicht drin) zaehlt nicht.
        assertTrue(Statuenbau.imKasten(List.of(new Wesen("Bert", true, false, false, false,
                false, null)), w -> w.spieler() && w.drin(), Wesen::begleiter).isEmpty());
    }

    @Test
    @DisplayName("31na-93 - Mit Zielplatz: das Pferd geht heim (BEFEHL), der Besitzer hoert es"
            + " einmal, dann gesetzt; Reiter: heim VOR teleport")
    void pferdUndReiter() {
        Gedenkseiten g = seiten();
        long nr = statue();
        amKasten.add(Wesen.spieler("Bert"));
        amKasten.add(Wesen.pferd("Pferd", BERT));
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertEquals(List.of("versetze s1", "heim Bert BEFEHL", "teleportiere Bert",
                "melde Bert", "setze", "zeichne"), naht);
    }

    @Test
    @DisplayName("31na-94 - Haustier heimTier, fremdes markiertes Wesen entfernt (kein Satz);"
            + " Pferd und Haustier desselben Besitzers: EIN Satz")
    void tierUndFremd() {
        List<Wesen> drin = List.of(Wesen.tier("Katze", ANNA), Wesen.fremd("Altpferd"),
                Wesen.pferd("Pferd", ANNA), Wesen.spieler("Bert"));
        Statuenbau.raeumeKasten(drin, haken);
        assertEquals(List.of("heimTier Anna BEFEHL", "entferne Altpferd", "heim Anna BEFEHL",
                "teleportiere Bert", "melde Anna"), naht);
        // Ein aktives Wesen mit kaputter Marke (kein Besitzer) geht ebenfalls weg.
        naht.clear();
        Statuenbau.raeumeKasten(List.of(new Wesen("Kaputt", false, false, true, true, false,
                null)), haken);
        assertEquals(List.of("entferne Kaputt"), naht);
    }

    @Test
    @DisplayName("31na-95 - Satz an den Besitzer: online genau eine Zeile mit dem Sockel,"
            + " offline nichts")
    void satzAnDenBesitzer() {
        da.put(ANNA, anna.spieler());
        Gedenkseiten.meldeBegleiterHeim(SPRACHE, da::get, ANNA, "s1");
        assertEquals(List.of("Dein Begleiter ging heim - am Sockel s1 wird eine Statue"
                + " gesetzt."), chat());
        anna.vergessen();
        Gedenkseiten.meldeBegleiterHeim(SPRACHE, da::get, BERT, "s1");
        assertEquals(List.of(), anna.chatBild());
    }

    @Test
    @DisplayName("31na-96 - Quelltext: das Plugin fragt EINE Kastenliste mit Begleitern, raeumt"
            + " ueber raeumeKasten, Statuenbau reicht den Sockel weiter")
    void verdrahtet() throws java.io.IOException {
        String plugin = java.nio.file.Files.readString(
                Path.of("src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertTrue(plugin.contains("Statuenbau.raeumeKasten(imKasten(x0, y0, z0, x1, y1, z1),"),
                "versetze ueber die Kastenregel");
        assertTrue(plugin.contains("return Statuenbau.imKasten(welt.getNearbyEntities(kasten),"),
                "Kastenliste ueber den Helfer");
        assertTrue(plugin.contains("                        Begleiterwache::istBegleiter);"),
                "Begleiter in der Kastenliste");
        assertTrue(plugin.contains("public void heim(java.util.UUID b,"
                + " Begleiterwache.Grund grund) {\n"
                + "                                wache.heim(b, grund);"), "heim");
        assertTrue(plugin.contains("public void heimTier(java.util.UUID b,"
                + " Begleiterwache.Grund grund) {\n"
                + "                                wache.heimTier(b, grund);"), "heimTier");
        assertTrue(plugin.contains("Gedenkseiten.meldeBegleiterHeim(sprache,"
                + " getServer()::getPlayer,"),
                "Satz an den Besitzer");
        assertFalse(plugin.contains("for (org.bukkit.entity.Player p : imKasten("),
                "alte Spielerschleife weg");
        String bau = java.nio.file.Files.readString(
                Path.of("src/main/java/de/freimarken/paper/Statuenbau.java"));
        assertTrue(bau.contains("setzer.versetze(e.platz(), k[0], k[1], k[2], k[3], k[4], k[5],"),
                "der Bau reicht den Sockel");
    }

    @Test
    @DisplayName("31na-97 - Tafel nicht gezeichnet: Stifter still, Merke bleibt, eigener"
            + " Team-Satz; gezeichnet: genau einmal 'steht jetzt'")
    void tafelErstNachZeichnen() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = tafel();
        gezeichnet = false;
        var a = g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null);
        assertEquals(GedenkSatz.TAFEL_FREIGEGEBEN_NICHT_GEZEICHNET, a.satz());
        assertEquals("Antrag " + nr + " ist freigegeben (Platz t1), die Tafel aber noch nicht"
                + " gezeichnet. Sie erscheint beim naechsten Zeichnen; mehr im Server-Protokoll.",
                Sprachprobe.bild(SPRACHE.bau(a.satz(), 1L, a.einsatz()))
                        .replaceAll("&#[0-9a-f]{6}|&.", ""));
        assertEquals(List.of(), anna.chatBild());
        assertTrue(ungelesen(nr), "Merke bleibt");
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand());
        // Gezeichnet: wie heute.
        long zwei = tafel();
        gezeichnet = true;
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, zwei, null).satz());
        assertEquals(List.of("Deine Gedenktafel steht jetzt - Platz t2: Von Anna"), chat());
        assertFalse(ungelesen(zwei));
    }

    @Test
    @DisplayName("31na-98 - Block 2: gelesen wirft beim stillen Vermerk -> genau eine"
            + " Warnzeile, Team-Satz unveraendert, kein Stifter-Satz")
    void stillesGelesenWirft() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = statue();
        standDa = false;
        amKasten.add(Wesen.spieler("Bert"));
        gelesenWirft = true;
        assertEquals(GedenkSatz.STATUE_FREIGEGEBEN_KEIN_STAND,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertEquals(List.of(), anna.chatBild());
        assertEquals(List.of("Statue Nr. " + nr + ": Merke des Stifters nicht vermerkt"
                + " (IllegalStateException) - der Beitritt meldet vielleicht zu frueh, sie"
                + " stehe."), protokoll.stream().filter(z -> z.contains("Merke")).toList());
        assertTrue(ungelesen(nr), "nicht vermerkt");
    }
}
