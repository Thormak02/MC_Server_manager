package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * [09.12.2026, D19, Pruefer 18] Ablehnen/Entfernen ohne Dialogeingabe grau mit Grund; kein Bau
 * ohne sicheren Stand, wenn Spieler im Kasten stehen - Freigabe UND [neu setzen].
 */
class GedenkBahnDKeinStandTest {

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
    private final List<String> taten = new ArrayList<>();
    /** Die Welt der Attrappe: ein sicherer Stand neben dem Sockel? Jemand im Kasten? */
    private boolean standDa;
    private boolean jemandDrin;

    private final Spaeter spaeter = (ticks, was) -> {
        taten.add("spaeter " + ticks);
        return () -> { };
    };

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
            return standDa;
        }

        @Override
        public OptionalInt ueberHoechstem(int x, int y, int z) {
            return OptionalInt.empty();
        }

        @Override
        public boolean spielerImKasten(int x0, int y0, int z0, int x1, int y1, int z1) {
            naht.add("kasten " + x0 + "," + y0 + "," + z0 + "," + x1 + "," + y1 + "," + z1);
            return jemandDrin;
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
        taten.clear();
        standDa = true;
        jemandDrin = false;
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

    private Gedenkseiten seiten(boolean mitEingabe) {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE,
                mitEingabe ? new Dialogeingabe(SPRACHE, spaeter, Logger.getAnonymousLogger())
                        : null,
                spaeter, (wer, figur, seite) -> taten.add("oeffne " + seite), () -> true,
                () -> true, wer -> "Anna", () -> T0, null);
        g.gibStatuen(new Statuenbau(v, Map.of("s1", S1), welt, mitschreiber()));
        return g;
    }

    private Player team() {
        return (Player) Proxy.newProxyInstance(GedenkBahnDKeinStandTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "hasPermission", "isOnline" -> true;
                    case "getUniqueId" -> TEAM;
                    case "getName" -> "Team";
                    case "closeInventory" -> {
                        taten.add("zu");
                        yield null;
                    }
                    case "equals" -> selbst == a[0];
                    case "hashCode" -> System.identityHashCode(selbst);
                    default -> m.getReturnType() == boolean.class ? false : null;
                });
    }

    private long beantragt() {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifteStatue(ANNA, "wilhelm", "", PREIS, T0).eintrag().orElseThrow().id();
    }

    private static Menuetafel.Eintrag knopf(Menuetafel t, Satz name) {
        return t.eintraege().stream().filter(e -> e.name() == name).findFirst().orElseThrow();
    }

    private static Menuetafel.Eintrag fach(Menuetafel t, int fach) {
        return t.eintraege().stream().filter(e -> e.fach() == fach).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("31na-81 - Ohne Dialogeingabe: Ablehnen und Entfernen grau mit dem Satz, ohne"
            + " Ziel; der Klick tut nichts")
    void ohneEingabeGrau() {
        Gedenkseiten g = seiten(false);
        long nr = beantragt();
        Menuetafel.Eintrag ab = fach(g.eintragSeite("Verwalter", nr), 13);
        assertSame(GedenkSatz.ABLEHNEN_NAME, ab.name());
        assertSame(GedenkSatz.TEAM_OHNE_EINGABE, ab.erklaerung());
        assertEquals("gray_concrete", ab.gegenstand());
        assertInstanceOf(Menuetafel.Ziel.Nichts.class, ab.ziel());
        Menuetafel start = g.teamSeite("Verwalter");
        assertSame(start, g.seite(team(), VERWALTER, Gedenkseiten.ABLEHNEN + nr, () -> start));
        assertEquals(List.of(), taten);
        assertEquals(Gedenkablage.BEANTRAGT, buch.antrag(nr).orElseThrow().zustand());
        // Die stehende Statue: Entfernen ebenso grau.
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        Menuetafel.Eintrag weg = fach(g.eintragSeite("Verwalter", nr), 13);
        assertSame(GedenkSatz.ENTFERNEN_NAME, weg.name());
        assertSame(GedenkSatz.TEAM_OHNE_EINGABE, weg.erklaerung());
        assertEquals("gray_concrete", weg.gegenstand());
        assertInstanceOf(Menuetafel.Ziel.Nichts.class, weg.ziel());
        assertSame(start, g.seite(team(), VERWALTER, Gedenkseiten.ENTFERNEN + nr, () -> start));
        assertEquals(List.of(), taten);
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand());
    }

    @Test
    @DisplayName("31na-82 - Mit Dialogeingabe: Ablehnen wie heute (rot, Seite), der Klick oeffnet"
            + " den Dialog genau einmal")
    void mitEingabeWieHeute() {
        Gedenkseiten g = seiten(true);
        long nr = beantragt();
        Menuetafel.Eintrag ab = knopf(g.eintragSeite("Verwalter", nr), GedenkSatz.ABLEHNEN_NAME);
        assertSame(GedenkSatz.ABLEHNEN_ERKLAERUNG, ab.erklaerung());
        assertEquals("red_concrete", ab.gegenstand());
        assertEquals(new Menuetafel.Ziel.Seite(Gedenkseiten.ABLEHNEN + nr), ab.ziel());
        assertNull(g.seite(team(), VERWALTER, Gedenkseiten.ABLEHNEN + nr, () -> null));
        assertEquals(List.of("zu", "spaeter 1"), taten);
        assertEquals(Gedenkablage.BEANTRAGT, buch.antrag(nr).orElseThrow().zustand());
    }

    @Test
    @DisplayName("31na-83 - Freigabe ohne sicheren Stand, Spieler im Kasten: nichts versetzt,"
            + " nichts gesetzt, Satz ans Team; Eintrag steht, Geld gleich")
    void freigabeOhneStand() {
        Gedenkseiten g = seiten(false);
        long nr = beantragt();
        long vorher = kasse.guthaben(ANNA);
        standDa = false;
        jemandDrin = true;
        var a = g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null);
        assertEquals(GedenkSatz.STATUE_FREIGEGEBEN_KEIN_STAND, a.satz());
        assertEquals(List.of("kasten 5,-51,-82,11,-40,-76"), naht);
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand());
        assertEquals(vorher, kasse.guthaben(ANNA));
        assertTrue(protokoll.contains("Statue Nr. " + nr + " [Freigabe]: kein sicherer Stand"
                + " neben dem Sockel und kein fester Boden oben, Spieler oder Begleiter im Kasten"
                + " - Statue nicht gesetzt."), protokoll.toString());
    }

    @Test
    @DisplayName("31na-84 - [neu setzen] ohne sicheren Stand, Spieler im Kasten: nichts gesetzt,"
            + " Satz ans Team; ohne Spieler gesetzt, mit Stand wie heute [versetze, setze]")
    void neuSetzenOhneStand() {
        Gedenkseiten g = seiten(false);
        long nr = beantragt();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertEquals(List.of("versetze", "setze"), naht);
        long vorher = kasse.guthaben(ANNA);
        naht.clear();
        standDa = false;
        jemandDrin = true;
        assertEquals(GedenkSatz.NEU_KEIN_STAND,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
        assertFalse(naht.contains("setze") || naht.contains("versetze"), naht.toString());
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand());
        assertEquals(vorher, kasse.guthaben(ANNA));
        // Niemand im Kasten: gesetzt, ohne zu versetzen.
        naht.clear();
        jemandDrin = false;
        assertEquals(GedenkSatz.NEU_GESETZT,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
        assertEquals(List.of("kasten 5,-51,-82,11,-40,-76", "setze"), naht);
        assertEquals(vorher, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31na-85 - Bodenliste [Pruefer 18]: Magma, Kaktus und Lagerfeuer sind nie ein"
            + " Stand; das Plugin fragt Stand und Rueckfall ueber dieselbe Bodenfrage")
    void bodenliste() throws java.io.IOException {
        assertEquals(java.util.Set.of("MAGMA_BLOCK", "CACTUS", "CAMPFIRE", "SOUL_CAMPFIRE"),
                Statuenbau.BODEN_GEFAHR);
        assertTrue(Statuenbau.standSicher(true, "AIR", true, "AIR", true, "STONE"));
        assertTrue(Statuenbau.bodenSicher(true, "STONE"));
        for (String b : Statuenbau.BODEN_GEFAHR) {
            assertFalse(Statuenbau.standSicher(true, "AIR", true, "AIR", true, b), "Boden " + b);
            assertFalse(Statuenbau.bodenSicher(true, b), "Rueckfall " + b);
        }
        assertFalse(Statuenbau.bodenSicher(false, "STONE"));
        String plugin = java.nio.file.Files.readString(
                Path.of("src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertTrue(plugin.contains("kopf.getType().name(), boden.getType().isSolid(),\n"
                + "                        boden.getType().name());"), "Stand mit Bodennamen");
        assertTrue(plugin.contains("return Statuenbau.bodenSicher(oben.getType().isSolid(),"
                + " oben.getType().name())"), "Rueckfall mit Bodenliste");
        assertTrue(plugin.contains("return !imKasten(x0, y0, z0, x1, y1, z1).isEmpty();"),
                "spielerImKasten ueber denselben Kasten wie versetze");
    }
}
