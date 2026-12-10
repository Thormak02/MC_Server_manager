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
import java.time.ZoneId;
import java.util.ArrayList;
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
 * [10.12.2026, D23] Der Beitritt meldet "Deine Gedenktafel steht jetzt" erst, wenn die Tafel
 * gezeichnet ist - dieselbe Regel wie live [D21]. Die Tafel ist echt (Gedenktafel mit einer
 * Welt-Attrappe ohne geladenen Chunk); das Zeichnen misslingt, wenn das Lesen wirft.
 */
class GedenkBahnDZeichnenTest {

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

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Spielerprobe anna;
    private final Map<UUID, Player> da = new HashMap<>();
    /** Wirft das Lesen der stehenden Eintraege? Dann misslingt das Zeichnen. */
    private boolean lesenWirft;

    private final World welt = (World) Proxy.newProxyInstance(
            GedenkBahnDZeichnenTest.class.getClassLoader(), new Class<?>[] {World.class},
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
        SpeicherGedenken echt = new SpeicherGedenken();
        Gedenkablage ablage = (Gedenkablage) Proxy.newProxyInstance(
                GedenkBahnDZeichnenTest.class.getClassLoader(),
                new Class<?>[] {Gedenkablage.class}, (selbst, m, a) -> {
                    if (lesenWirft && m.getName().equals("stehende")) {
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
        lesenWirft = false;
    }

    private static Logger still() {
        Logger l = Logger.getAnonymousLogger();
        l.setUseParentHandlers(false);
        return l;
    }

    private Gedenktafel tafel() {
        Map<String, Rennstrecke.Punkt> orte = new LinkedHashMap<>();
        orte.put("t1", new Rennstrecke.Punkt(0, -60, 0, 0.0F));
        orte.put("t2", new Rennstrecke.Punkt(2, -60, 0, 0.0F));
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
    @DisplayName("31na-107 - Freigabe offline, Tafel nicht gezeichnet: Beitritt still, Merke"
            + " bleibt; nach dem Zeichnen genau EINE Zeile, dann gelesen und still")
    void beitrittErstNachZeichnen() {
        Gedenktafel t = tafel();
        Gedenkseiten g = seiten(t);
        assertTrue(t.zeichne(), "Startzeichnen gelingt");
        long nr = stifteTafel();
        lesenWirft = true;
        assertEquals(GedenkSatz.TAFEL_FREIGEGEBEN_NICHT_GEZEICHNET,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        lesenWirft = false;
        assertFalse(t.steht(buch.antrag(nr).orElseThrow()));
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein 'steht' vor dem Zeichnen");
        assertTrue(ungelesen(nr), "Merke bleibt");
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "auch beim zweiten Beitritt still");
        assertTrue(ungelesen(nr));
        // Das naechste Zeichnen (Start, naechste Tat) gelingt: genau eine Zeile.
        assertTrue(t.zeichne());
        assertTrue(t.steht(buch.antrag(nr).orElseThrow()));
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(STEHT_T1), chat());
        assertFalse(ungelesen(nr), "gelesen");
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "ein weiterer Beitritt bleibt still");
    }

    @Test
    @DisplayName("31na-108 - Gefragt wird nach der id: haengt nach misslungenem Entfernen der"
            + " alte Text auf t1, steht die neue Tafel auf t1 noch nicht")
    void nachIdNichtNachPlatz() {
        Gedenktafel t = tafel();
        Gedenkseiten g = seiten(t);
        long alt = stifteTafel();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, alt, null).satz());
        assertTrue(t.steht(buch.antrag(alt).orElseThrow()));
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(STEHT_T1), chat());
        anna.vergessen();
        lesenWirft = true;
        g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, alt, "weg");
        long neu = stifteTafel();
        g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, neu, null);
        lesenWirft = false;
        assertEquals("t1", buch.antrag(neu).orElseThrow().platz(), "derselbe Platz");
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of("Deine Gedenktafel 'Von Anna' wurde entfernt: weg Ob etwas"
                + " erstattet wurde, zeigt /mark verlauf."), chat(),
                "die Entfernung kommt, das 'steht' der neuen nicht");
        assertTrue(ungelesen(neu));
        anna.vergessen();
        assertTrue(t.zeichne());
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(STEHT_T1), chat());
        assertFalse(ungelesen(neu));
    }

    @Test
    @DisplayName("31na-109 - Nur die stehende TAFEL wartet: Statue offline und Ablehnung"
            + " kommen beim Beitritt wie heute, auch wenn nichts gezeichnet ist")
    void statueUndAblehnungWieHeute() {
        Gedenktafel t = tafel();
        Gedenkseiten g = seiten(t);
        long statue = stifteStatue();
        long tafel = stifteTafel();
        lesenWirft = true;
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, statue, null).satz());
        assertEquals(GedenkSatz.ABGELEHNT,
                g.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, tafel, "zu lang").satz());
        lesenWirft = false;
        g.liefereHinweise(anna.spieler());
        List<String> bild = chat();
        assertEquals(2, bild.size(), bild.toString());
        assertTrue(bild.contains("Deine Statue (Wilhelm der Seefahrer) steht jetzt"
                + " - Sockel s1."), bild.toString());
        assertTrue(bild.stream().anyMatch(z -> z.startsWith("Deine Gedenktafel 'Von Anna'")
                && z.contains("zu lang")), bild.toString());
        assertFalse(ungelesen(statue));
        assertFalse(ungelesen(tafel));
    }

    @Test
    @DisplayName("31na-110 - Quelltext: richteBahnDEin gibt den Seiten die Tafelfrage der"
            + " Tafel, der Beitritt fragt sie")
    void verdrahtet() throws java.io.IOException {
        String plugin = java.nio.file.Files.readString(
                Path.of("src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertEquals(1, plugin.split("gedenkseiten\\.gibTafelfrage\\(tafel::steht\\);", -1)
                .length - 1, "genau eine Verdrahtung");
        String seiten = java.nio.file.Files.readString(
                Path.of("src/main/java/de/freimarken/paper/Gedenkseiten.java"));
        assertTrue(seiten.contains("if (wartet(e)) {\n                continue;"),
                "die Weiche im Beitritt");
        // [D24] Live fragt dieselbe Weiche, und nur sie fragt die Tafel.
        assertTrue(seiten.contains("a.eintrag().filter(e -> !wartet(e))"), "live");
        assertEquals(1, seiten.split("tafelSteht\\.test\\(", -1).length - 1,
                "eine Stelle fragt die Tafel");
    }
}
