package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Gedenkbuch;
import de.freimarken.kern.Gedenkwerte;
import de.freimarken.kern.SpeicherGedenken;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der gespeicherte Ablehnungsgrund beim Beitritt [09.12.2026, D16]: DERSELBE Satz wie live
 * (ABGELEHNT_AN_STIFTER), mit dem Grund aus der Ablage - ohne Grund "-".
 */
class GedenkBahnDBeitrittTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long PREIS = 40_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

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
                true, List.of("t1", "t2")), kasse, new Speicherzug());
        da.clear();
        seiten = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true, () -> true,
                wer -> "Anna", () -> T0, da::get);
        anna = new Spielerprobe("Anna", ANNA);
    }

    private long beantragt(String text) {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifte(ANNA, text, PREIS, T0).eintrag().orElseThrow().id();
    }

    private List<String> chat() {
        return anna.chatBild().stream().map(z -> z.replaceAll("&.", "")).toList();
    }

    private static int vorkommen(String in, String was) {
        return in.split(java.util.regex.Pattern.quote(was), -1).length - 1;
    }

    @Test
    @DisplayName("31na-64 - Beitritt nach Ablehnung: Tafel und Grund wie live, ohne Betrag (/mark verlauf); ohne Grund \"-\"")
    void beitrittNenntGrund() {
        // Live (Anna da): Tafeltext, Grund UND Betrag.
        long live = beantragt("Gleich");
        da.put(ANNA, anna.spieler());
        seiten.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, live, "zu grell");
        List<String> liveZeilen = chat();
        assertEquals(1, liveZeilen.size(), liveZeilen.toString());
        assertTrue(liveZeilen.get(0).contains(SPRACHE.betrag(PREIS)), liveZeilen.get(0));
        // Abwesend: der Beitritt nennt Tafel und gespeicherten Grund - den Betrag nicht, denn
        // die tatsaechliche Erstattung ist nicht gespeichert [D17, Pruefer 16].
        da.clear();
        anna.vergessen();
        long fort = beantragt("Gleich");
        seiten.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, fort, "zu grell");
        assertEquals(List.of(), anna.chatBild(), "abwesend: nichts live");
        seiten.liefereHinweise(anna.spieler());
        List<String> beitritt = chat();
        assertEquals(1, beitritt.size(), beitritt.toString());
        assertEquals(1, vorkommen(beitritt.get(0), "zu grell"), beitritt.get(0));
        assertEquals(1, vorkommen(beitritt.get(0), "'Gleich'"), beitritt.get(0));
        assertFalse(beitritt.get(0).contains(SPRACHE.betrag(PREIS)), beitritt.get(0));
        assertTrue(beitritt.get(0).contains("/mark verlauf"), beitritt.get(0));
        // Bis zum Betrag gleich: derselbe Anfang wie live.
        String anfang = liveZeilen.get(0).substring(0, liveZeilen.get(0).indexOf("Zurueck"));
        assertTrue(beitritt.get(0).startsWith(anfang), beitritt + " / " + liveZeilen);
        // Ohne Grund: "-" - live wie beim Beitritt.
        anna.vergessen();
        long ohne = beantragt("Ohne");
        seiten.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, ohne, null);
        seiten.liefereHinweise(anna.spieler());
        List<String> ohneGrund = chat();
        assertEquals(1, ohneGrund.size(), ohneGrund.toString());
        assertTrue(ohneGrund.get(0).contains("abgelehnt: -"), ohneGrund.get(0));
        // Ein zweiter Beitritt bleibt still.
        anna.vergessen();
        seiten.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild());
    }
}
