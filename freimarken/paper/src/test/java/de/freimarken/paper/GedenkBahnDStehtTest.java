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
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [09.12.2026, D20] Der Stifter hoert "Deine Statue steht jetzt" nur, wenn sie wirklich gesetzt
 * ist - nach der Freigabe oder nach [neu setzen]; misslungen erfaehrt es nur das Team.
 */
class GedenkBahnDStehtTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID TEAM = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T07:00:00Z");
    /** Bewusst NICHT die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe). */
    private static final long PREIS = 640_000L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final Gedenkliste.Sockelort S1 = new Gedenkliste.Sockelort(8, -51, -79, 180,
            new Rennstrecke.Punkt(8, -52, -77, 0.0F));

    private SpeicherKasse kasse;
    private Gedenkbuch buch;
    private Spielerprobe anna;
    /** Wer gerade da ist - die Naht spielerVon. */
    private final Map<UUID, Player> da = new HashMap<>();
    private final List<String> naht = new ArrayList<>();
    /** Die Welt der Attrappe: Stand da? Jemand im Kasten? Wirft das Setzen? */
    private boolean standDa;
    private boolean jemandDrin;
    private boolean wirf;
    /** Der Zug der Attrappe: fuehrt aus und meldet danach Ungewiss, wenn gesetzt. */
    private boolean ungewiss;

    private final Statuenbau.Setzer welt = new Statuenbau.Setzer() {
        @Override
        public void setze(Path datei, Statuenbau.Setzung s) {
            naht.add("setze");
            if (wirf) {
                throw new IllegalStateException("Vorlage kaputt");
            }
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
            return jemandDrin;
        }
    };

    private final Zug zug = new Zug() {
        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            T t = tat.get();
            if (ungewiss) {
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
            return t;
        }
    };

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        buch = new Gedenkbuch(new SpeicherGedenken(), () -> new Gedenkwerte(true, 50_000L, true,
                true, List.of("t1"), PREIS, List.of("s1"), List.of("wilhelm", "johann")), kasse,
                zug);
        anna = new Spielerprobe("Anna", ANNA);
        da.clear();
        naht.clear();
        standDa = true;
        jemandDrin = false;
        wirf = false;
        ungewiss = false;
    }

    private Gedenkseiten seiten() {
        Map<String, Statuenbau.Vorlage> v = new LinkedHashMap<>();
        v.put("wilhelm", new Statuenbau.Vorlage("wilhelm", "Wilhelm der Seefahrer",
                Path.of("statue_wilhelm.nbt")));
        Gedenkseiten g = new Gedenkseiten(buch, SPRACHE, null, null, null, () -> true, () -> true,
                wer -> "Anna", () -> T0, da::get);
        Logger still = Logger.getAnonymousLogger();
        still.setUseParentHandlers(false);
        g.gibStatuen(new Statuenbau(v, Map.of("s1", S1), welt, still));
        return g;
    }

    private long beantragt() {
        kasse.gutschreiben(ANNA, PREIS, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        return buch.stifteStatue(ANNA, "wilhelm", "", PREIS, T0).eintrag().orElseThrow().id();
    }

    private List<String> chat() {
        return anna.chatBild().stream().map(z -> z.replaceAll("&#[0-9a-f]{6}|&.", "")).toList();
    }

    private boolean ungelesen(long nr) {
        return buch.antrag(nr).orElseThrow().stifterUngelesen();
    }

    private static final String STEHT = "Deine Statue (Wilhelm der Seefahrer) steht jetzt"
            + " - Sockel s1.";

    @Test
    @DisplayName("31na-87 - Freigabe ohne Stand, Stifter online: er hoert nichts, das Team"
            + " KEIN_STAND, Merke gelesen, der Beitritt bleibt still; Geld gleich")
    void standOnline() {
        Gedenkseiten g = seiten();
        long nr = beantragt();
        long vorher = kasse.guthaben(ANNA);
        da.put(ANNA, anna.spieler());
        standDa = false;
        jemandDrin = true;
        assertEquals(GedenkSatz.STATUE_FREIGEGEBEN_KEIN_STAND,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        assertEquals(List.of(), anna.chatBild());
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand());
        assertFalse(ungelesen(nr), "Merke still gelesen");
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "Beitritt still");
        assertEquals(vorher, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31na-88 - Freigabe mit Wurf: Team freigegeben-nicht-gesetzt mit Grund, Stifter"
            + " nichts; [neu setzen] gelungen: online genau einmal 'steht jetzt'")
    void wurfDannNeuOnline() {
        Gedenkseiten g = seiten();
        long nr = beantragt();
        long vorher = kasse.guthaben(ANNA);
        da.put(ANNA, anna.spieler());
        wirf = true;
        var a = g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null);
        assertEquals(GedenkSatz.STATUE_FREIGEGEBEN_NICHT_GESETZT, a.satz());
        assertEquals("Antrag " + nr + " ist freigegeben (Sockel s1), die Statue aber nicht"
                + " gesetzt (IllegalStateException: Vorlage kaputt). Spaeter mit [neu setzen]"
                + " setzen; mehr im Server-Protokoll.", Sprachprobe.bild(SPRACHE.bau(a.satz(), 1L,
                a.einsatz())).replaceAll("&#[0-9a-f]{6}|&.", ""));
        assertEquals(List.of(), anna.chatBild());
        assertFalse(ungelesen(nr));
        wirf = false;
        assertEquals(GedenkSatz.NEU_GESETZT,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
        assertEquals(List.of(STEHT), chat());
        assertFalse(ungelesen(nr), "live heisst gelesen");
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein Doppel beim Beitritt");
        assertEquals(vorher, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31na-89 - Offline: misslungene Freigabe und misslungenes [neu setzen] bringen"
            + " nichts; gelungenes [neu setzen] genau eine Zeile beim Beitritt")
    void neuOffline() {
        Gedenkseiten g = seiten();
        long nr = beantragt();
        long vorher = kasse.guthaben(ANNA);
        wirf = true;
        assertEquals(GedenkSatz.STATUE_FREIGEGEBEN_NICHT_GESETZT,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "kein 'steht' ueber leerem Sockel");
        assertEquals(GedenkSatz.NEU_GESCHEITERT,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
        assertFalse(ungelesen(nr), "misslungen: nichts gemerkt");
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild());
        wirf = false;
        assertEquals(GedenkSatz.NEU_GESETZT,
                g.teamTat(TEAM, true, Gedenkseiten.NEU_TU, nr, null).satz());
        assertTrue(ungelesen(nr), "gelungen: gemerkt");
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(STEHT), chat());
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild(), "ein zweiter Beitritt bleibt still");
        assertEquals(vorher, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31na-90 - Freigabe gelungen wie heute: online genau einmal, offline genau"
            + " einmal beim Beitritt")
    void gelungenWieHeute() {
        Gedenkseiten g = seiten();
        long live = beantragt();
        da.put(ANNA, anna.spieler());
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, live, null).satz());
        assertEquals(List.of(STEHT), chat());
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild());
        // Offline: zweiter Antrag, Sockel frei nach Entfernen.
        assertEquals(GedenkSatz.STATUE_TEAM_ENTFERNT, g.teamTat(TEAM, true,
                Gedenkseiten.ENTFERNEN, live, "weg").satz());
        da.clear();
        long spaet = beantragt();
        assertEquals(GedenkSatz.FREIGEGEBEN,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, spaet, null).satz());
        assertTrue(ungelesen(spaet));
        anna.vergessen();
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(STEHT), chat(), "die entfernte kam live und ist gelesen");
    }

    @Test
    @DisplayName("31na-91 - Ungewiss und kein Stand [Pruefer 19]: das Team bekommt KEIN_STAND"
            + " statt TEAM_UNGEWISS, der Stifter nichts, Merke gelesen")
    void ungewissOhneStand() {
        Gedenkseiten g = seiten();
        long nr = beantragt();
        long vorher = kasse.guthaben(ANNA);
        da.put(ANNA, anna.spieler());
        standDa = false;
        jemandDrin = true;
        ungewiss = true;
        assertEquals(GedenkSatz.STATUE_FREIGEGEBEN_KEIN_STAND,
                g.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, nr, null).satz());
        ungewiss = false;
        assertEquals(Gedenkablage.STEHT, buch.antrag(nr).orElseThrow().zustand());
        assertFalse(ungelesen(nr));
        assertEquals(List.of(), anna.chatBild());
        g.liefereHinweise(anna.spieler());
        assertEquals(List.of(), anna.chatBild());
        assertEquals(vorher, kasse.guthaben(ANNA));
        // Ungewiss und gelungen: wie heute TEAM_UNGEWISS, der Beitritt meldet sie.
        Gedenkseiten h = seiten();
        assertEquals(GedenkSatz.STATUE_TEAM_ENTFERNT, h.teamTat(TEAM, true,
                Gedenkseiten.ENTFERNEN, nr, "weg").satz());
        g.liefereHinweise(anna.spieler());
        anna.vergessen();
        da.clear();
        long zwei = beantragt();
        standDa = true;
        jemandDrin = false;
        ungewiss = true;
        assertEquals(GedenkSatz.TEAM_UNGEWISS,
                h.teamTat(TEAM, true, Gedenkseiten.FREIGEBEN, zwei, null).satz());
        ungewiss = false;
        assertTrue(ungelesen(zwei));
    }
}
