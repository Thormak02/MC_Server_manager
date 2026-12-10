package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkbuch;
import de.freimarken.kern.Gedenkwerte;
import de.freimarken.kern.SpeicherGedenken;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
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
 * [10.12.2026, D23] Entfernen einer TAFEL, die sich danach nicht neu zeichnen laesst: Das Team
 * hoert, dass sie noch haengt; der Stifter hoert die Entfernung wie sonst, die Erstattung ist
 * genau einmal gebucht.
 */
class GedenkBahnDEntfernenTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-10T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long TAFELPREIS = 70_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final String AN_STIFTER = "Deine Gedenktafel 'Von Anna' wurde entfernt: weg"
            + " Ob etwas erstattet wurde, zeigt /mark verlauf.";

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Spielerprobe anna;
    private final Map<UUID, Player> da = new HashMap<>();
    private final List<String> naht = new ArrayList<>();
    /** Was die Tafel-Attrappe meldet: gezeichnet? */
    private boolean gezeichnet;
    /** Gibt es Tafelorte (tafelDa: Welt und Orte da)? [D25] */
    private boolean orte;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        buch = new Gedenkbuch(new SpeicherGedenken(), () -> new Gedenkwerte(true, TAFELPREIS,
                true, true, List.of("t1", "t2"), 640_000L, List.of("s1"),
                List.of("wilhelm")), kasse, new Speicherzug());
        anna = new Spielerprobe("Anna", ANNA);
        da.clear();
        naht.clear();
        gezeichnet = true;
        orte = true;
    }

    private Gedenkseiten seiten() {
        return new Gedenkseiten(buch, SPRACHE, null, null, null, () -> orte, () -> {
            naht.add("zeichne");
            return gezeichnet;
        }, wer -> "Anna", () -> T0, da::get);
    }

    private long stehendeTafel(Gedenkseiten g) {
        kasse.gutschreiben(ANNA, TAFELPREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        long nr = buch.stifte(ANNA, "Von Anna", TAFELPREIS, T0).eintrag().orElseThrow().id();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        anna.vergessen();
        naht.clear();
        return nr;
    }

    private static String bild(Gedenkseiten.Antwort a) {
        return Sprachprobe.bild(SPRACHE.bau(a.satz(), 1L, a.einsatz()))
                .replaceAll("&#[0-9a-f]{6}|&.", "");
    }

    private List<String> chat() {
        return anna.chatBild().stream().map(z -> z.replaceAll("&#[0-9a-f]{6}|&.", "")).toList();
    }

    @Test
    @DisplayName("31na-111 - Entfernen, Zeichnen misslingt: eigener Team-Satz mit Platz, der"
            + " Stifter hoert die Entfernung wie sonst, Erstattung genau einmal")
    void entferntNichtGezeichnet() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = stehendeTafel(g);
        long vorher = kasse.guthaben(ANNA);
        gezeichnet = false;
        Gedenkseiten.Antwort a = g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, nr, "weg");
        assertEquals(List.of("zeichne"), naht);
        assertEquals(GedenkSatz.TAFEL_ENTFERNT_NICHT_GEZEICHNET, a.satz());
        assertEquals("Tafel " + nr + " ist entfernt - zurueck 70.000 Mark, haengt aber noch auf"
                + " Platz t1. Sie verschwindet beim naechsten Zeichnen; mehr im"
                + " Server-Protokoll.", bild(a));
        assertEquals(List.of(AN_STIFTER), chat());
        assertEquals(vorher + TAFELPREIS, kasse.guthaben(ANNA), "erstattet");
        assertEquals(Gedenkablage.ENTFERNT, buch.antrag(nr).orElseThrow().zustand());
        assertFalse(buch.antrag(nr).orElseThrow().stifterUngelesen(), "live gelesen");
        // Ein zweites Entfernen bucht nichts mehr.
        assertEquals(GedenkSatz.SCHON_ENTSCHIEDEN,
                g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, nr, "weg").satz());
        assertEquals(vorher + TAFELPREIS, kasse.guthaben(ANNA), "genau einmal");
    }

    @Test
    @DisplayName("31na-112 - Entfernen, Zeichnen gelingt: wie heute ENTFERNT, Stifter-Satz,"
            + " Erstattung einmal")
    void entferntGezeichnet() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = stehendeTafel(g);
        long vorher = kasse.guthaben(ANNA);
        Gedenkseiten.Antwort a = g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, nr, "weg");
        assertEquals(GedenkSatz.ENTFERNT, a.satz());
        assertEquals(List.of(AN_STIFTER), chat());
        assertEquals(vorher + TAFELPREIS, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31na-116 - [D25, Pruefer 23] Entfernen ohne Tafelorte (zeichne liefert false,"
            + " es hing nie etwas): gewoehnlicher ENTFERNT-Satz, nicht \"haengt noch\"")
    void entferntOhneOrte() {
        Gedenkseiten g = seiten();
        da.put(ANNA, anna.spieler());
        long nr = stehendeTafel(g);
        long vorher = kasse.guthaben(ANNA);
        // Wie in echt: ohne Welt oder Orte liefert zeichne() false.
        orte = false;
        gezeichnet = false;
        Gedenkseiten.Antwort a = g.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, nr, "weg");
        assertEquals(List.of("zeichne"), naht);
        assertEquals(GedenkSatz.ENTFERNT, a.satz());
        assertEquals("Tafel " + nr + " ist entfernt - zurueck 70.000 Mark.", bild(a));
        assertEquals(List.of(AN_STIFTER), chat());
        assertEquals(vorher + TAFELPREIS, kasse.guthaben(ANNA), "erstattet");
        assertEquals(Gedenkablage.ENTFERNT, buch.antrag(nr).orElseThrow().zustand());
    }
}
