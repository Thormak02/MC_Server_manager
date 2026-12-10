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
import de.freimarken.kern.Zug;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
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
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [10.12.2026, D26] [raeumen]: Eine entfernte Statue, deren Bloecke ein gestoertes Entfernen
 * stehen liess (ungewiss, das frische Lesen warf - der Raeumweg lief nie), bekommt einen
 * Team-Weg. Der Eintrag kennt seinen Sockel danach nicht mehr (platz = NULL); darum zeigt die
 * Team-Seite den SOCKEL ohne stehende Statue, in dessen Kasten noch Bloecke stehen. Die Tat
 * geht ueber DENSELBEN Raeumweg wie das Entfernen; kein Buch, kein Geld, der Stifter hoert
 * nichts.
 */
class GedenkBahnDRaeumenTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-10T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long PREIS = 610_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Gedenkliste.Sockelort S1 = new Gedenkliste.Sockelort(8, -51, -79, 180,
            new Rennstrecke.Punkt(8, -52, -77, 0.0F));
    private static final Gedenkliste.Sockelort S2 = new Gedenkliste.Sockelort(20, -51, -79, 180,
            new Rennstrecke.Punkt(20, -52, -77, 0.0F));
    private static final Figurenliste.Figur VERWALTER = new Figurenliste.Figur("spenden",
            "altfurt", 0, 0, 0, 0.0F, "librarian", "plains", "Verwalter", "spenden", List.of());

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Spielerprobe anna;
    private final Map<UUID, Player> da = new HashMap<>();
    private final List<String> naht = new ArrayList<>();
    private final List<String> klagen = new ArrayList<>();
    /** Stehen Bloecke im Kasten (je Sockel nach seiner x-Mitte)? Die Attrappe der Welt. */
    private final Map<Integer, Boolean> bloecke = new HashMap<>();
    private boolean leereWirft;
    private boolean ungewiss;
    private boolean liesWirft;
    private boolean stehendeWirft;

    private final Statuenbau.Setzer welt = new Statuenbau.Setzer() {
        @Override
        public void setze(Path datei, Statuenbau.Setzung s) {
            naht.add("setze");
            bloecke.put(s.x() + 3, true);
        }

        @Override
        public void leere(int x0, int y0, int z0, int x1, int y1, int z1) {
            // Mitschrift VOR dem Wurf (Lehre mitschrift-sieht-keinen-wurf).
            naht.add("leere " + (x0 + 3));
            if (leereWirft) {
                throw new IllegalStateException("Chunk kaputt");
            }
            bloecke.put(x0 + 3, false);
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
        public boolean stehtEtwas(int x0, int y0, int z0, int x1, int y1, int z1) {
            assertEquals(List.of(y0, y1, z1 - z0, x1 - x0), List.of(-51, -40, 6, 6),
                    "genau der Kasten, den das Raeumen leert");
            return bloecke.getOrDefault(x0 + 3, false);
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

    /** SpeicherGedenken, nur {@code lies} und {@code stehende} werfen bei Leitung weg. */
    private Gedenkablage ablage() {
        SpeicherGedenken innen = new SpeicherGedenken();
        return (Gedenkablage) Proxy.newProxyInstance(Gedenkablage.class.getClassLoader(),
                new Class<?>[] {Gedenkablage.class}, (p, m, args) -> {
                    if (("lies".equals(m.getName()) && liesWirft)
                            || ("stehende".equals(m.getName()) && stehendeWirft)) {
                        throw new IllegalStateException("Leitung weg");
                    }
                    try {
                        return m.invoke(innen, args);
                    } catch (InvocationTargetException w) {
                        throw w.getCause();
                    }
                });
    }

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        buch = new Gedenkbuch(ablage(), () -> new Gedenkwerte(true, 50_000L, true, true,
                List.of("t1"), PREIS, List.of("s1", "s2"), List.of("wilhelm")), kasse, zug);
        anna = new Spielerprobe("Anna", ANNA);
        da.clear();
        naht.clear();
        klagen.clear();
        bloecke.clear();
        leereWirft = false;
        ungewiss = false;
        liesWirft = false;
        stehendeWirft = false;
    }

    private Gedenkseiten seiten(boolean mitWelt) {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true,
                () -> true, wer -> "Anna", () -> T0, da::get);
        Logger protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                if (r.getLevel().intValue() >= java.util.logging.Level.WARNING.intValue()) {
                    klagen.add(r.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        g.gibStatuen(new Statuenbau(v, Map.of("s1", S1, "s2", S2), mitWelt ? welt : null,
                protokoll));
        return g;
    }

    /** Eine Statue steht auf s1 (gesetzt, Bloecke da). */
    private long stehendeStatue(Gedenkseiten g) {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        long nr = buch.stifteStatue(ANNA, "wilhelm", "", PREIS, T0).eintrag().orElseThrow()
                .id();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertTrue(bloecke.get(8), "gesetzt");
        anna.vergessen();
        naht.clear();
        klagen.clear();
        return nr;
    }

    /**
     * Der D25-Fall: Entfernen festgeschrieben, Ungewiss gemeldet, das frische Lesen wirft - der
     * Raeumweg lief nie. Buch ENTFERNT, die Bloecke stehen.
     */
    private long gestoertEntfernt(Gedenkseiten g) {
        long nr = stehendeStatue(g);
        ungewiss = true;
        assertEquals(GedenkSatz.TEAM_UNGEWISS,
                g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, nr, "weg").satz());
        ungewiss = false;
        liesWirft = false;
        assertEquals(Gedenkablage.ENTFERNT, buch.antrag(nr).orElseThrow().zustand());
        assertFalse(naht.stream().anyMatch(z -> z.startsWith("leere")), "nie geraeumt");
        assertTrue(bloecke.get(8), "die Bloecke stehen");
        anna.vergessen();
        naht.clear();
        klagen.clear();
        return nr;
    }

    private static List<String> raeumenKnoepfe(Gedenkseiten g) {
        return g.teamSeite("Verwalter").eintraege().stream()
                .filter(e -> e.ziel() instanceof Menuetafel.Ziel.Seite s
                        && s.name().startsWith(Gedenkseiten.RAEUMEN))
                .map(e -> ((Menuetafel.Ziel.Seite) e.ziel()).name()).toList();
    }

    private static String bild(Gedenkseiten.Antwort a) {
        String b = Sprachprobe.bild(SPRACHE.bau(a.satz(), 1L, a.einsatz()))
                .replaceAll("&#[0-9a-f]{6}|&.", "");
        assertFalse(b.contains("{"), "kein Platzhalter uebrig: " + b);
        return b;
    }

    @Test
    @DisplayName("31na-120 - Entfernte Statue, Bloecke stehen: [raeumen] auf der Team-Seite, die"
            + " Tat raeumt genau einmal, der zweite Klick sagt \"nichts zu raeumen\"; Zustand,"
            + " Kasse und Stifter unberuehrt")
    void raeumtGenauEinmal() {
        Gedenkseiten g = seiten(true);
        da.put(ANNA, anna.spieler());
        long nr = gestoertEntfernt(g);
        long guthaben = kasse.guthaben(ANNA);
        boolean merke = buch.antrag(nr).orElseThrow().stifterUngelesen();
        assertEquals(List.of(Gedenkseiten.RAEUMEN + "s1"), raeumenKnoepfe(g));
        Gedenkseiten.Antwort a = g.raeumen(true, "s1");
        assertEquals(GedenkSatz.RAEUMEN_GERAEUMT, a.satz());
        assertEquals("Sockel s1 ist geraeumt.", bild(a));
        assertEquals(List.of("leere 8"), naht);
        assertEquals(List.of(), raeumenKnoepfe(g), "danach kein Knopf");
        Gedenkseiten.Antwort zwei = g.raeumen(true, "s1");
        assertEquals(GedenkSatz.RAEUMEN_NICHTS, zwei.satz());
        assertEquals("Auf Sockel s1 ist nichts zu raeumen.", bild(zwei));
        assertEquals(List.of("leere 8"), naht, "genau einmal geraeumt");
        assertEquals(Gedenkablage.ENTFERNT, buch.antrag(nr).orElseThrow().zustand());
        assertEquals(guthaben, kasse.guthaben(ANNA), "kein Geld");
        assertEquals(merke, buch.antrag(nr).orElseThrow().stifterUngelesen(), "Merke gleich");
        assertEquals(List.of(), anna.chatBild(), "der Stifter hoert nichts");
        assertEquals(List.of(), klagen);
    }

    @Test
    @DisplayName("31na-121 - Ohne Bloecke kein Knopf: gewoehnlich entfernt (geraeumt) und ein"
            + " nie bebauter Sockel; die Tat sagt \"nichts zu raeumen\" und leert nichts")
    void ohneBloeckeKeinKnopf() {
        Gedenkseiten g = seiten(true);
        long nr = stehendeStatue(g);
        assertEquals(GedenkSatz.STATUE_TEAM_ENTFERNT,
                g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, nr, "weg").satz());
        assertEquals(List.of("leere 8"), naht);
        naht.clear();
        assertEquals(List.of(), raeumenKnoepfe(g));
        assertEquals(GedenkSatz.RAEUMEN_NICHTS, g.raeumen(true, "s2").satz());
        assertEquals(GedenkSatz.RAEUMEN_NICHTS, g.raeumen(true, "s1").satz());
        assertEquals(List.of(), naht);
    }

    @Test
    @DisplayName("31na-122 - Eine STEHENDE Statue ist nie Rest: kein Knopf, und auch ein"
            + " gezielter Klick leert ihren Sockel nicht (frisch gelesen)")
    void stehendeStatueBleibt() {
        Gedenkseiten g = seiten(true);
        stehendeStatue(g);
        assertEquals(List.of(), raeumenKnoepfe(g));
        assertEquals(GedenkSatz.RAEUMEN_NICHTS, g.raeumen(true, "s1").satz());
        assertEquals(List.of(), naht);
        assertTrue(bloecke.get(8), "sie steht");
    }

    @Test
    @DisplayName("31na-123 - Welt fehlt: kein Knopf, die Tat sagt es; ohne Statuenbau ebenso")
    void weltFehlt() {
        Gedenkseiten g = seiten(false);
        bloecke.put(8, true);
        assertEquals(List.of(), raeumenKnoepfe(g));
        Gedenkseiten.Antwort a = g.raeumen(true, "s1");
        assertEquals(GedenkSatz.RAEUMEN_WELT, a.satz());
        assertEquals("Sockel s1 nicht geraeumt: die Gedenkwelt ist nicht geladen.", bild(a));
        Gedenkseiten ohne = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true,
                () -> true, wer -> "Anna", () -> T0, da::get);
        assertEquals(GedenkSatz.RAEUMEN_WELT, ohne.raeumen(true, "s1").satz());
        assertEquals(List.of(), naht);
    }

    @Test
    @DisplayName("31na-124 - Das Leeren wirft: eigener Satz und genau EINE Klage mit Typname;"
            + " Zustand und Kasse unveraendert, der Knopf bleibt")
    void leerenWirft() {
        Gedenkseiten g = seiten(true);
        long nr = gestoertEntfernt(g);
        long guthaben = kasse.guthaben(ANNA);
        leereWirft = true;
        Gedenkseiten.Antwort a = g.raeumen(true, "s1");
        assertEquals(GedenkSatz.RAEUMEN_WURF, a.satz());
        assertEquals("Sockel s1 liess sich nicht raeumen. Mehr im Server-Protokoll.", bild(a));
        assertEquals(List.of("leere 8"), naht);
        assertEquals(List.of("Sockel s1 [raeumen] nicht geleert (IllegalStateException:"
                + " Chunk kaputt)."), klagen);
        assertEquals(Gedenkablage.ENTFERNT, buch.antrag(nr).orElseThrow().zustand());
        assertEquals(guthaben, kasse.guthaben(ANNA));
        assertEquals(List.of(Gedenkseiten.RAEUMEN + "s1"), raeumenKnoepfe(g));
    }

    @Test
    @DisplayName("31na-125 - Das Buch ist nicht lesbar: nichts geleert, eigener Satz; ohne Recht"
            + " keine Tat, die Seite fuehrt zum Start")
    void unlesbarUndOhneRecht() {
        Gedenkseiten g = seiten(true);
        gestoertEntfernt(g);
        stehendeWirft = true;
        Gedenkseiten.Antwort a = g.raeumen(true, "s1");
        assertEquals(GedenkSatz.RAEUMEN_UNLESBAR, a.satz());
        assertEquals("Sockel s1 nicht geraeumt: das Gedenkbuch ist gerade nicht lesbar. Spaeter"
                + " noch einmal versuchen.", bild(a));
        stehendeWirft = false;
        assertNull(g.raeumen(false, "s1"));
        Menuetafel start = new Menuetafel(MenueSatz.FG_TITEL, 1, List.of(), Einsatz.keine());
        assertSame(start, g.seite(anna.spieler(), VERWALTER, Gedenkseiten.RAEUMEN + "s1",
                () -> start));
        assertEquals(GedenkSatz.RAEUMEN_NICHTS, g.raeumen(true, "S1!").satz());
        assertEquals(List.of(), naht);
        // Mit Recht derselbe Klick: geraeumt, zurueck auf die Team-Seite.
        Spielerprobe team = new Spielerprobe("Team", TEAM, Gedenkseiten.RECHT);
        g.seite(team.spieler(), VERWALTER, Gedenkseiten.RAEUMEN + "s1", () -> start);
        assertEquals(List.of("leere 8"), naht);
        assertEquals(List.of("Sockel s1 ist geraeumt."), team.chatBild().stream()
                .map(z -> z.replaceAll("&#[0-9a-f]{6}|&.", "")).toList());
    }

    @Test
    @DisplayName("31na-126 - Knopf und Erklaerung rendern ohne Platzhalter")
    void knopfBild() {
        assertEquals("Sockel s1: Reste raeumen", bild(Gedenkseiten.Antwort.satz(
                GedenkSatz.RAEUMEN_NAME, Einsatz.von("platz", "s1"))));
        assertEquals("Hier steht keine Statue mehr, aber noch Bloecke im Kasten. Ein Klick"
                + " leert ihn - kostenlos.", bild(Gedenkseiten.Antwort.satz(
                GedenkSatz.RAEUMEN_ERKLAERUNG, Einsatz.keine())));
    }
}
