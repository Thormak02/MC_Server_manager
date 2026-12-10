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
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [10.12.2026, D28] "haengt noch" nur auf einem Platz MIT Ort: Die Weiche fragt den Platz des
 * Eintrags (Gedenktafel.hatOrt, dieselbe Quelle wie tafelDa). Ein verwaister Platz - nach dem
 * Start nicht mehr in der Bauseite - trug nie eine Tafel: gewoehnlicher Entfernt-Satz.
 */
class GedenkOrtBahnDTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-10T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long TAFELPREIS = 70_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final String AN_BERT = "Deine Gedenktafel 'Von Bert' wurde entfernt: weg"
            + " Ob etwas erstattet wurde, zeigt /mark verlauf.";

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Spielerprobe bert;
    private final Map<UUID, Player> da = new HashMap<>();
    private final List<String> naht = new ArrayList<>();
    /** Was die Tafel-Attrappe meldet: gezeichnet? */
    private boolean gezeichnet;
    /** tafelDa: Welt und irgendwelche Orte da. */
    private boolean tafelDa;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        kasse.eroeffne(BERT);
        // Beide Plaetze sind vergeben worden; den Ort hat beim Start nur noch t1 (t2 verwaist).
        buch = new Gedenkbuch(new SpeicherGedenken(), () -> new Gedenkwerte(true, TAFELPREIS,
                true, true, List.of("t1", "t2"), 640_000L, List.of("s1"),
                List.of("wilhelm")), kasse, new Speicherzug());
        bert = new Spielerprobe("Bert", BERT);
        da.clear();
        naht.clear();
        gezeichnet = true;
        tafelDa = true;
    }

    /** Die echte Tafel mit Ort nur fuer t1 (und einer Inschrift fuer Sockel s1); ohne Welt. */
    private static Gedenktafel tafelNurT1() {
        return new Gedenktafel(null, null, Map.of("t1", new Rennstrecke.Punkt(1, 2, 3, 0f)),
                Map.of("s1", new Rennstrecke.Punkt(4, 5, 6, 0f)), null, SPRACHE,
                wer -> "Anna", null, java.time.ZoneOffset.UTC);
    }

    private Gedenkseiten seiten() {
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> tafelDa,
                () -> {
                    naht.add("zeichne");
                    return gezeichnet;
                }, wer -> "Anna", () -> T0, da::get);
        g.gibOrtfrage(tafelNurT1()::hatOrt);
        return g;
    }

    /** Stiftet und gibt frei; der erste freie Platz ist t1, dann t2. */
    private long stehendeTafel(Gedenkseiten g, UUID wer, String text) {
        kasse.gutschreiben(wer, TAFELPREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        long nr = buch.stifte(wer, text, TAFELPREIS, T0).eintrag().orElseThrow().id();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        naht.clear();
        return nr;
    }

    private static String bild(Gedenkseiten.Antwort a) {
        String b = Sprachprobe.bild(SPRACHE.bau(a.satz(), 1L, a.einsatz()));
        assertFalse(b.contains("{"), "kein Platzhalter uebrig: " + b);
        return b.replaceAll("&#[0-9a-f]{6}|&.", "");
    }

    @Test
    @DisplayName("31na-137 - [D28] Entfernen auf Platz OHNE Ort (t2 verwaist), Zeichnen"
            + " misslingt: gewoehnlicher ENTFERNT-Satz, kein \"haengt noch\"; Erstattung einmal")
    void ohneOrtEntfernt() {
        Gedenkseiten g = seiten();
        stehendeTafel(g, ANNA, "Von Anna");
        long nr = stehendeTafel(g, BERT, "Von Bert");
        assertEquals("t2", buch.antrag(nr).orElseThrow().platz());
        da.put(BERT, bert.spieler());
        bert.vergessen();
        long vorher = kasse.guthaben(BERT);
        gezeichnet = false;
        Gedenkseiten.Antwort a = g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, nr, "weg");
        assertEquals(List.of("zeichne"), naht, "das Zeichnen wurde versucht und misslang");
        assertEquals(GedenkSatz.ENTFERNT, a.satz());
        assertEquals("Tafel " + nr + " ist entfernt - zurueck 70.000 Mark.", bild(a));
        assertEquals(List.of(AN_BERT), bert.chatBild().stream()
                .map(z -> z.replaceAll("&#[0-9a-f]{6}|&.", "")).toList());
        assertEquals(vorher + TAFELPREIS, kasse.guthaben(BERT), "erstattet");
        assertEquals(Gedenkablage.ENTFERNT, buch.antrag(nr).orElseThrow().zustand());
        assertEquals(GedenkSatz.SCHON_ENTSCHIEDEN,
                g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, nr, "weg").satz());
        assertEquals(vorher + TAFELPREIS, kasse.guthaben(BERT), "genau einmal");
    }

    @Test
    @DisplayName("31na-138 - [D28] Entfernen auf Platz MIT Ort (t1), Zeichnen misslingt:"
            + " \"haengt noch auf Platz t1\" wie heute")
    void mitOrtHaengtNoch() {
        Gedenkseiten g = seiten();
        long nr = stehendeTafel(g, ANNA, "Von Anna");
        stehendeTafel(g, BERT, "Von Bert");
        assertEquals("t1", buch.antrag(nr).orElseThrow().platz());
        gezeichnet = false;
        Gedenkseiten.Antwort a = g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, nr, "weg");
        assertEquals(List.of("zeichne"), naht);
        assertEquals(GedenkSatz.TAFEL_ENTFERNT_NICHT_GEZEICHNET, a.satz());
        assertEquals("Tafel " + nr + " ist entfernt - zurueck 70.000 Mark, haengt aber noch auf"
                + " Platz t1. Sie verschwindet beim naechsten Zeichnen; mehr im"
                + " Server-Protokoll.", bild(a));
    }

    @Test
    @DisplayName("31na-139 - [D28] Ohne Welt (tafelDa false) auf Platz MIT Ort: ENTFERNT wie"
            + " 31na-116; mit gelungenem Zeichnen auf t2: ENTFERNT")
    void ohneWeltUndGezeichnet() {
        Gedenkseiten g = seiten();
        long eins = stehendeTafel(g, ANNA, "Von Anna");
        long zwei = stehendeTafel(g, BERT, "Von Bert");
        tafelDa = false;
        gezeichnet = false;
        assertEquals(GedenkSatz.ENTFERNT,
                g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, eins, "weg").satz());
        tafelDa = true;
        gezeichnet = true;
        assertEquals(GedenkSatz.ENTFERNT,
                g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, zwei, "weg").satz());
    }

    @Test
    @DisplayName("31na-140 - [D28] Gedenktafel.hatOrt: Tafelplatz aus der Bauseite ja (auch"
            + " ohne Welt), verwaister Platz, null und Inschrift nein")
    void hatOrtDerTafel() {
        Gedenktafel t = tafelNurT1();
        assertTrue(t.hatOrt("t1"));
        assertFalse(t.hatOrt("t2"));
        assertFalse(t.hatOrt(null));
        assertFalse(t.hatOrt("s1"));
        assertFalse(t.hatOrt(Gedenktafel.STATUE + "s1"), "eine Inschrift ist kein Tafelplatz");
        assertFalse(t.hatTafel(), "ohne Welt keine Tafel - das fragt tafelDa, nicht hatOrt");
    }

    @Test
    @DisplayName("31na-141 - [D28] Quelltext: hatOrt einmal verdrahtet, aus DERSELBEN Tafel wie"
            + " tafelDa; haengtNoch fragt es mit dem Platz VOR dem Entfernen")
    void quelltext() {
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertEquals(1, anzahl(plugin, "gibOrtfrage("), "genau eine Verdrahtung");
        assertEquals(1, anzahl(plugin, "gedenkseiten.gibOrtfrage(tafel::hatOrt);"));
        assertEquals(1, anzahl(plugin, "gedenkmenues::oeffneSeite, tafel::hatTafel,"
                + " tafel::zeichne,"), "tafelDa aus derselben Tafel");
        String seiten = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Gedenkseiten.java"));
        assertEquals(1, anzahl(seiten, "haengtNoch(gezeichnet, vorher)"), "Aufruf");
        assertEquals(1, anzahl(seiten, "&& vorher.map(e -> hatOrt.test(e.platz())).orElse(true);"),
                "die Weiche fragt den Platz");
        assertEquals(1, anzahl(seiten, "hatOrt.test("), "nur dort gefragt");
    }

    private static int anzahl(String text, String teil) {
        int n = 0;
        for (int i = text.indexOf(teil); i >= 0; i = text.indexOf(teil, i + 1)) {
            n++;
        }
        return n;
    }
}
