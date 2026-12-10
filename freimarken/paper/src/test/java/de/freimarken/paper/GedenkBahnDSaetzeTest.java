package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Saetze an den Stifter und das Team [09.12.2026, D17]: Ablehnen und Entfernen nennen
 * WAS (Tafeltext oder Figur) und WARUM (Grund, "-" ohne); die Art waehlt an EINER Stelle
 * (Eintrag.art) Satz und {text}. Dazu der Zielplatz fuer Spieler aus dem Statuenkasten
 * [Pruefer 16].
 */
class GedenkBahnDSaetzeTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long PREIS = 40_000L;
    private static final long STATUE = 700_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Gedenkliste.Sockelort S1 = new Gedenkliste.Sockelort(8, -51, -79, 180,
            new Rennstrecke.Punkt(8, -52, -77, 0.0F));

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Gedenkseiten seiten;
    private final Map<UUID, Player> da = new HashMap<>();
    private Spielerprobe anna;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        buch = new Gedenkbuch(new SpeicherGedenken(), () -> new Gedenkwerte(true, PREIS, true,
                true, List.of("t1", "t2", "t3"), STATUE, List.of("s1"), List.of("wilhelm")),
                kasse, new Speicherzug());
        da.clear();
        seiten = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true, () -> true,
                wer -> "Anna", () -> T0, da::get);
        Map<String, Statuenbau.Vorlage> v = new HashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        seiten.gibStatuen(new Statuenbau(v, Map.of("s1", S1), new Statuenbau.Setzer() {
            @Override
            public void setze(Path datei, Statuenbau.Setzung s) {
            }

            @Override
            public void leere(int x0, int y0, int z0, int x1, int y1, int z1) {
            }
        }, null));
        anna = new Spielerprobe("Anna", ANNA);
    }

    private long tafel(String text) {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifte(ANNA, text, PREIS, T0).eintrag().orElseThrow().id();
    }

    private long statue() {
        kasse.gutschreiben(ANNA, STATUE, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertNull(seiten.merkeStatue(ANNA, "wilhelm"));
        return seiten.bestaetige(ANNA) == null ? -1L
                : buch.antraege().get(0).id();
    }

    private List<String> chat() {
        return anna.chatBild().stream().map(z -> z.replaceAll("&#[0-9a-fA-F]{6}", "")
                .replaceAll("&.", "")).toList();
    }

    private static int vorkommen(String in, String was) {
        return in.split(java.util.regex.Pattern.quote(was), -1).length - 1;
    }

    private static String bild(Satz satz, Einsatz werte) {
        return SPRACHE.bau(satz, 1L, werte).stream().map(Sprachprobe::nurText)
                .collect(Collectors.joining("\n"));
    }

    @Test
    @DisplayName("31na-69 - Ablehnung Tafel: Tafeltext und Grund je genau einmal, live wie Beitritt;"
            + " zwei Ablehnungen sind zwei unterscheidbare Zeilen")
    void ablehnungNenntTafel() {
        long live = tafel("Zum Gedenken|an Otto");
        da.put(ANNA, anna.spieler());
        seiten.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, live, "zu grell");
        List<String> l = chat();
        assertEquals(1, l.size(), l.toString());
        assertEquals(1, vorkommen(l.get(0), "Zum Gedenken / an Otto"), l.get(0));
        assertEquals(1, vorkommen(l.get(0), "zu grell"), l.get(0));
        // Abwesend: zwei Ablehnungen, beim Beitritt zwei verschiedene Zeilen.
        da.clear();
        anna.vergessen();
        long a = tafel("Zum Gedenken|an Otto");
        long b = tafel("Fuer Berta");
        seiten.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, a, "zu grell");
        seiten.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, b, "zu grell");
        seiten.liefereHinweise(anna.spieler());
        List<String> beitritt = chat();
        assertEquals(2, beitritt.size(), beitritt.toString());
        assertNotEquals(beitritt.get(0), beitritt.get(1));
        assertEquals(1, beitritt.stream().filter(z -> z.contains("'Zum Gedenken / an Otto'"))
                .count(), beitritt.toString());
        assertEquals(1, beitritt.stream().filter(z -> z.contains("'Fuer Berta'")).count(),
                beitritt.toString());
        for (String z : beitritt) {
            assertEquals(1, vorkommen(z, "zu grell"), z);
            assertTrue(z.startsWith("Deine Gedenktafel '"), z);
        }
        // Bis zum Betrag gleich: live und Beitritt derselbe Satzanfang.
        String anfang = l.get(0).substring(0, l.get(0).indexOf("Zurueck"));
        assertTrue(beitritt.stream().anyMatch(z -> z.startsWith(anfang)), beitritt + " / " + l);
    }

    @Test
    @DisplayName("31na-70 - Ablehnung Statue: die Figur statt des Textes, nie leer oder \"null\";"
            + " live und Beitritt")
    void ablehnungNenntFigur() {
        long live = statue();
        da.put(ANNA, anna.spieler());
        seiten.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, live, "kein Platz");
        List<String> l = chat();
        assertEquals(1, l.size(), l.toString());
        assertEquals(1, vorkommen(l.get(0), "Deine Statue (Wilhelm der Seefahrer) wurde"
                + " abgelehnt: kein Platz"), l.get(0));
        assertFalse(l.get(0).contains("null") || l.get(0).contains("()")
                || l.get(0).contains("Gedenktafel"), l.get(0));
        da.clear();
        anna.vergessen();
        long fort = statue();
        seiten.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, fort, null);
        seiten.liefereHinweise(anna.spieler());
        List<String> beitritt = chat();
        assertEquals(List.of("Deine Statue (Wilhelm der Seefahrer) wurde abgelehnt: - Ob etwas"
                + " erstattet wurde, zeigt /mark verlauf."), beitritt);
    }

    @Test
    @DisplayName("31na-71 - Entfernen mit Grund nennt ihn (Tafel und Statue), ohne Grund \"-\";"
            + " der Beitritt bringt dieselbe Zeile einmal")
    void entfernenMitGrund() {
        long t = tafel("Fuer Otto");
        seiten.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, t, null);
        da.put(ANNA, anna.spieler());
        anna.vergessen();
        seiten.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, t, "veraltet");
        List<String> live = chat();
        assertEquals(List.of("Deine Gedenktafel 'Fuer Otto' wurde entfernt: veraltet Ob etwas"
                + " erstattet wurde, zeigt /mark verlauf."), live);
        // Abwesend, ohne Grund: "-" - und beim Beitritt genau einmal.
        da.clear();
        anna.vergessen();
        long ohne = tafel("Fuer Otto");
        seiten.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, ohne, null);
        seiten.liefereHinweise(anna.spieler());
        anna.vergessen();
        seiten.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, ohne, null);
        seiten.liefereHinweise(anna.spieler());
        assertEquals(List.of("Deine Gedenktafel 'Fuer Otto' wurde entfernt: - Ob etwas"
                + " erstattet wurde, zeigt /mark verlauf."), chat());
        anna.vergessen();
        seiten.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "ein zweiter Beitritt bleibt still");
        // Abwesend, mit Grund: dieselbe Zeile wie live.
        long mit = tafel("Fuer Otto");
        seiten.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, mit, null);
        seiten.liefereHinweise(anna.spieler());
        anna.vergessen();
        seiten.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, mit, "veraltet");
        seiten.liefereHinweise(anna.spieler());
        assertEquals(live, chat());
        // Die Statue: Figur und Grund; das Team liest Statue und Figur.
        anna.vergessen();
        long s = statue();
        seiten.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, s, null);
        seiten.liefereHinweise(anna.spieler());
        anna.vergessen();
        Gedenkseiten.Antwort team = seiten.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, s,
                "baufaellig");
        assertTrue(bild(team.satz(), team.einsatz()).startsWith("Statue " + s
                + " (Wilhelm der Seefahrer) ist entfernt - zurueck "), team.toString());
        seiten.liefereHinweise(anna.spieler());
        assertEquals(List.of("Deine Statue (Wilhelm der Seefahrer) wurde entfernt: baufaellig"
                + " Ob etwas erstattet wurde, zeigt /mark verlauf."), chat());
    }

    @Test
    @DisplayName("31na-72 - Ja-Seite und Team-Knopf: die Statue nennt Statue und Figur, die Tafel"
            + " bleibt \"Deine Gedenktafel\" / \"Tafel {nr}\"")
    void jaSeiteUndTeamKnopf() {
        kasse.gutschreiben(ANNA, STATUE, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertNull(seiten.merkeStatue(ANNA, "wilhelm"));
        Menuetafel.Eintrag ja = seiten.jaSeite("Verwalter", ANNA).eintraege().get(0);
        assertEquals("Deine Statue (Wilhelm der Seefahrer)", bild(ja.name(), ja.einsatz()));
        assertEquals(GedenkSatz.BEANTRAGT, seiten.bestaetige(ANNA).satz());
        long s = buch.antraege().get(0).id();
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertNull(seiten.merke(ANNA, "Fuer Otto"));
        Menuetafel.Eintrag jaTafel = seiten.jaSeite("Verwalter", ANNA).eintraege().get(0);
        assertEquals("Deine Gedenktafel", bild(jaTafel.name(), jaTafel.einsatz()));
        assertEquals(GedenkSatz.BEANTRAGT, seiten.bestaetige(ANNA).satz());
        long t = buch.antraege().get(0).id(); // die neueste zuerst
        seiten.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, s, null);
        seiten.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, t, null);
        Set<String> knoepfe = seiten.teamSeite("Verwalter").eintraege().stream()
                .filter(e -> e.name() == GedenkSatz.STEHT_NAME
                        || e.name() == GedenkSatz.STATUE_STEHT_NAME)
                .map(e -> bild(e.name(), e.einsatz())).collect(Collectors.toSet());
        assertEquals(Set.of("Statue " + s + " (Wilhelm der Seefahrer) auf s1",
                "Tafel " + t + " auf t1"), knoepfe);
        Menuetafel.Eintrag kopf = seiten.eintragSeite("Verwalter", s).eintraege().get(0);
        assertEquals("Statue " + s + " (Wilhelm der Seefahrer) auf s1",
                bild(kopf.name(), kopf.einsatz()));
    }

    /** Die Attrappe der Welt: frei sind nur die genannten Staende; hoechster Block y 20. */
    private static Statuenbau.Setzer welt(Set<List<Integer>> frei, List<String> mitschrift) {
        return new Statuenbau.Setzer() {
            @Override
            public void setze(Path datei, Statuenbau.Setzung s) {
                mitschrift.add("setze");
            }

            @Override
            public void leere(int x0, int y0, int z0, int x1, int y1, int z1) {
            }

            @Override
            public void versetze(int x0, int y0, int z0, int x1, int y1, int z1, int sx,
                                 int sy, int sz) {
                mitschrift.add("versetze " + sx + "," + sy + "," + sz);
            }

            @Override
            public boolean standFrei(int x, int y, int z) {
                return frei.contains(List.of(x, y, z));
            }

            @Override
            public java.util.OptionalInt ueberHoechstem(int x, int y, int z) {
                return java.util.OptionalInt.of(20);
            }
        };
    }

    @Test
    @DisplayName("31na-73 - Zielplatz aus dem Kasten: erst die Blickseite, dann die anderen drei,"
            + " zuletzt ueber dem hoechsten Block an der ersten Seite; baue versetzt dorthin")
    void zielplatz() {
        List<String> m = new ArrayList<>();
        // Drehung 180: Blickseite (8, -51, -74), dann 270 (3, -51, -79), 0 (8, -51, -84).
        assertArrayEquals(new int[] {8, -51, -74}, Statuenbau.zielplatz(8, -51, -79, 180,
                welt(Set.of(List.of(8, -51, -74), List.of(3, -51, -79)), m)));
        assertArrayEquals(new int[] {3, -51, -79}, Statuenbau.zielplatz(8, -51, -79, 180,
                welt(Set.of(List.of(3, -51, -79), List.of(8, -51, -84)), m)));
        assertArrayEquals(new int[] {8, -51, -84}, Statuenbau.zielplatz(8, -51, -79, 180,
                welt(Set.of(List.of(8, -51, -84)), m)));
        assertArrayEquals(new int[] {13, -51, -79}, Statuenbau.zielplatz(8, -51, -79, 180,
                welt(Set.of(List.of(13, -51, -79)), m)));
        assertArrayEquals(new int[] {8, 20, -74}, Statuenbau.zielplatz(8, -51, -79, 180,
                welt(Set.of(), m)));
        // Der Bau nimmt genau diesen Platz - versetzt VOR dem Setzen.
        Map<String, Statuenbau.Vorlage> v = Map.of("wilhelm", new Statuenbau.Vorlage("wilhelm",
                "Wilhelm der Seefahrer", Path.of("statue_wilhelm.nbt")));
        Statuenbau bau = new Statuenbau(v, Map.of("s1", S1),
                welt(Set.of(List.of(3, -51, -79)), m), null);
        m.clear();
        assertNull(bau.baue(new Gedenkablage.Eintrag(1L, Gedenkwerte.STATUE,
                ANNA, "wilhelm", "", STATUE, "s1", Gedenkablage.STEHT, false, T0,
                T0, TEAM), "Freigabe"));
        assertEquals(List.of("versetze 3,-51,-79", "setze"), m);
    }
}
