package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Gedenkablage;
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

/** Der Stifterhinweis (live oder beim Beitritt) und das Vergessen beim Gehen [D13]. */
class GedenkBahnDHinweisTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    private static final long PREIS = 50_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Gedenkseiten seiten;
    /** Wer gerade da ist - die Naht spielerVon. */
    private final Map<UUID, Player> da = new HashMap<>();
    private Spielerprobe anna;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        buch = new Gedenkbuch(new SpeicherGedenken(), () -> new Gedenkwerte(true, PREIS, true,
                true, List.of("t1", "t2")), kasse, new Speicherzug());
        da.clear();
        seiten = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true, () -> { },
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

    @Test
    @DisplayName("31na-36 - Offline: Beitritt bringt je Entscheidung eine Zeile, dann gelesen")
    void offlineBeimBeitritt() {
        long steht = beantragt("Zum Gedenken|an Anna");
        seiten.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, steht, null);
        long weg = beantragt("Weg");
        seiten.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, weg, null);
        seiten.teamTat(TEAM, true, Gedenkseiten.ENTFERNEN, weg, null);
        long abgelehnt = beantragt("Nein");
        seiten.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, abgelehnt, "unpassend");
        assertEquals(3, buch.ungelesene(ANNA).size());
        seiten.liefereHinweise(anna.spieler());
        List<String> chat = chat();
        assertEquals(3, chat.size(), chat.toString());
        assertTrue(chat.get(0).contains("Platz t1") && chat.get(0).contains(
                "Zum Gedenken / an Anna"), chat.get(0));
        assertTrue(chat.get(1).contains("entfernt") && chat.get(1).contains("Weg"),
                chat.get(1));
        assertTrue(chat.get(2).contains("abgelehnt") && chat.get(2).contains("Nein"),
                chat.get(2));
        assertFalse(chat.get(2).contains("unpassend"), "der Grund ist nicht gespeichert");
        assertTrue(buch.ungelesene(ANNA).isEmpty());
        anna.vergessen();
        seiten.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "ein zweiter Beitritt bleibt still");
    }

    @Test
    @DisplayName("31na-37 - Online: Zeile live und sofort gelesen, der Beitritt bleibt still")
    void onlineLive() {
        long nr = beantragt("Live");
        long nein = beantragt("Nein");
        da.put(ANNA, anna.spieler());
        seiten.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null);
        seiten.teamTat(TEAM, true, Gedenkseiten.ABLEHNEN, nein, "zu lang");
        List<String> chat = chat();
        assertEquals(2, chat.size(), chat.toString());
        assertTrue(chat.get(0).contains("Platz t1") && chat.get(0).contains("Live"),
                chat.get(0));
        assertTrue(chat.get(1).contains("zu lang"), "live mit Grund: " + chat.get(1));
        assertTrue(buch.ungelesene(ANNA).isEmpty(), "live heisst gelesen");
        anna.vergessen();
        seiten.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel beim Beitritt");
        assertFalse(buch.antrag(nr).orElseThrow().stifterUngelesen());
        assertEquals(Gedenkablage.ABGELEHNT, buch.antrag(nein).orElseThrow().zustand());
    }

    @Test
    @DisplayName("31na-38 - Beim Gehen faellt das gemerkte Angebot [Pruefer 12]")
    void vergissBeimGehen() {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        assertEquals(null, seiten.merke(ANNA, "Text"));
        assertTrue(seiten.gemerkt(ANNA).isPresent());
        seiten.vergiss(ANNA);
        assertTrue(seiten.gemerkt(ANNA).isEmpty());
        assertEquals(null, seiten.bestaetige(ANNA), "nach dem Gehen bucht kein Ja");
        assertEquals(PREIS, kasse.guthaben(ANNA));
    }
}
