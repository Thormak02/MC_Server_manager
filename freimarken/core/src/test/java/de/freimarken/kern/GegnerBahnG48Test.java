package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerwerte.Anteilwerte;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Gegner-Rest [13.12.2026, G48]: Brandschaden fuer den, der zuletzt selbst traf
 * (Nutzerentscheid), und die Klagen des Lesers ueber Ursachen, Gefolge-Wesen und Gefolge an
 * besonderen Mobs.
 */
@DisplayName("Gegner-Rest (Bahn G48)")
class GegnerBahnG48Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000048001");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000048002");
    private static final Anteilwerte W = Anteilwerte.VORGABE;
    private static final long T = 1_000_000L;
    private static final Gegnerleser.Weltlage LAGE = new Gegnerleser.Weltlage(
            Map.of("hochwald", "gewoehnlich"), Set.of());
    /** Die Ursachen wie bei Bukkit, klein - ein Ausschnitt. */
    private static final Predicate<String> URSACHEN = u -> Set.of("fall", "fire", "fire_tick",
            "lava", "lightning", "drowning", "suffocation", "campfire", "entity_attack",
            "entity_sweep_attack", "projectile", "thorns").contains(u);

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> aus = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            aus.put((String) kv[i], kv[i + 1]);
        }
        return aus;
    }

    private static Map<UUID, Long> schlaege(Object... kv) {
        Map<UUID, Long> aus = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            aus.put((UUID) kv[i], (Long) kv[i + 1]);
        }
        return aus;
    }

    // ------------------------------------------------------------------ Brand

    @Test
    @DisplayName("48g-k1 Brand zaehlt fuer den, der zuletzt selbst traf - in der Frist, sonst fuer niemanden")
    void brandVonDemLetztenSchlag() {
        assertEquals(10, W.brandFristSekunden());
        // Ab Werk nur das Nachbrennen [G48-Behebung]: fire ist Stehen im Feuerblock -
        // Umgebung wie Lava, kein Schlag (sonst bezahlte eine Feuergrube den Topf).
        assertEquals(Set.of("fire_tick"), W.brandUrsachen());
        Map<UUID, Long> s = schlaege(ANNA, T - 6_000L, BERT, T - 2_000L);
        assertEquals(BERT, Gegnertopf.brandVon("fire_tick", s, T, W), "Bert traf zuletzt");
        // Die Frist: genau 10 s zaehlt, eine Millisekunde mehr nicht.
        assertEquals(ANNA, Gegnertopf.brandVon("fire_tick",
                schlaege(ANNA, T - 10_000L), T, W));
        assertNull(Gegnertopf.brandVon("fire_tick", schlaege(ANNA, T - 10_001L), T, W));
        // Bert ausserhalb der Frist, Anna darin: Anna - auch wenn Bert spaeter eingetragen ist.
        assertEquals(ANNA, Gegnertopf.brandVon("fire_tick",
                schlaege(ANNA, T - 9_000L, BERT, T - 11_000L), T, W));
        // Gleiche Zeit: der zuerst eingetragene - nie beide.
        assertEquals(ANNA, Gegnertopf.brandVon("fire_tick",
                schlaege(ANNA, T - 1_000L, BERT, T - 1_000L), T, W));
        // Umgebung: Feuerblock, Lava, Blitz, Lagerfeuer zaehlen nie - auch mit einem Schlag
        // gerade eben.
        for (String u : List.of("fire", "lava", "lightning", "campfire", "fall",
                "entity_attack")) {
            assertNull(Gegnertopf.brandVon(u, s, T, W), u);
        }
        assertNull(Gegnertopf.brandVon(null, s, T, W));
        assertNull(Gegnertopf.brandVon("fire_tick", Map.of(), T, W), "niemand traf");
        // brand-frist-sekunden 0: wie vor G48.
        Anteilwerte aus = new Anteilwerte(100, 80, 40, 15, 15, 5, 70, 125, "jaeger", 0,
                Set.of("fire", "fire_tick"), Anteilwerte.SCHLAG_VORGABE);
        assertNull(Gegnertopf.brandVon("fire_tick", s, T, aus));
        // Eine leere Liste: kein Brand zaehlt.
        Anteilwerte leer = new Anteilwerte(100, 80, 40, 15, 15, 5, 70, 125, "jaeger", 10,
                Set.of(), Anteilwerte.SCHLAG_VORGABE);
        assertNull(Gegnertopf.brandVon("fire_tick", s, T, leer));
    }

    @Test
    @DisplayName("48g-k2 Feueraspekt rettet den Topf, Lava nicht - der Topf bleibt genau der Topf")
    void topfMitBrand() {
        // Anna schlaegt 30 mit Feueraspekt, der Boss brennt danach 50 - gutgeschrieben.
        // Vor G48: 30 von 80 = 37 % Spieleranteil -> verfallen.
        List<Gegnertopf.Beitrag> vorher = List.of(new Gegnertopf.Beitrag(ANNA, null, 30.0, 0.0,
                0.0, 1, false));
        assertTrue(Gegnertopf.teile(vorher, 80.0, 600L, W).verfallen(), "vor G48");
        List<Gegnertopf.Beitrag> nachher = List.of(new Gegnertopf.Beitrag(ANNA, null, 80.0,
                0.0, 0.0, 1, false));
        Gegnertopf.Teilung t = Gegnertopf.teile(nachher, 80.0, 600L, W);
        assertFalse(t.verfallen());
        assertEquals(600L, t.summe(), "nie mehr als der Topf");
        // Lava-Sieg: 20 Schlag, 10 Brand gutgeschrieben, 70 Lava fuer niemanden -> 30 %.
        List<Gegnertopf.Beitrag> lava = List.of(new Gegnertopf.Beitrag(ANNA, null, 30.0, 0.0,
                0.0, 1, false));
        Gegnertopf.Teilung l = Gegnertopf.teile(lava, 100.0, 600L, W);
        assertTrue(l.verfallen(), "Lava zaehlt fuer niemanden - der Topf verfaellt weiter");
        assertEquals(0L, l.summe());
    }

    // ------------------------------------------------------------------ Leser

    private static Map<String, Object> datei(Map<String, Object> anteil,
                                             Map<String, Object> arten) {
        Map<String, Object> d = m("an", true,
                "arten", arten,
                "welten", m("hochwald", m()));
        if (anteil != null) {
            d.put("anteil", anteil);
        }
        return d;
    }

    private static Gegnerleser.Ergebnis lies(Map<String, Object> d) {
        return Gegnerleser.lies(d, LAGE, Set.of("ruf", "aura"), Set.of("ruf"),
                w -> Set.of("wolf", "zombie", "bat").contains(w),
                g -> !g.isEmpty() && !g.contains(" "), t -> true, URSACHEN);
    }

    @Test
    @DisplayName("48g-k3 Leser: brand-ursachen und brand-frist-sekunden - Vorgabe, Tippfehler klagt, leer heisst kein Brand")
    void leserBrand() {
        Gegnerleser.Ergebnis ohne = lies(datei(null, m()));
        assertEquals(List.of(), ohne.klagen());
        assertEquals(W.brandUrsachen(), ohne.werte().anteil().brandUrsachen());
        assertEquals(10, ohne.werte().anteil().brandFristSekunden());

        Gegnerleser.Ergebnis tipp = lies(datei(m("brand-ursachen",
                List.of("fire", "FIRE_TICK", "feuer"), "brand-frist-sekunden", 12), m()));
        assertEquals(List.of("gegner.yml anteil.brand-ursachen: unbekannte Schadensursache"
                + " feuer - der Eintrag faellt weg."), tipp.klagen());
        assertEquals(Set.of("fire", "fire_tick"), tipp.werte().anteil().brandUrsachen());
        assertEquals(12, tipp.werte().anteil().brandFristSekunden());

        Gegnerleser.Ergebnis leer = lies(datei(m("brand-ursachen", List.of()), m()));
        assertEquals(List.of(), leer.klagen());
        assertEquals(Set.of(), leer.werte().anteil().brandUrsachen());

        Gegnerleser.Ergebnis keineListe = lies(datei(m("brand-ursachen", "fire"), m()));
        assertEquals(List.of("gegner.yml anteil.brand-ursachen: fire ist keine Liste wie"
                + " [fire, fire_tick] - leer."), keineListe.klagen());
        assertEquals(Set.of(), keineListe.werte().anteil().brandUrsachen());

        Gegnerleser.Ergebnis zuLang = lies(datei(m("brand-frist-sekunden", 61), m()));
        assertEquals(1, zuLang.klagen().size(), zuLang.klagen().toString());
        assertEquals(10, zuLang.werte().anteil().brandFristSekunden());
    }

    @Test
    @DisplayName("48g-k5 Eigener Schlag: nur mit Schaden und aus schlag-ursachen - Dornen und Ei nicht; der Leser klagt ueber Tippfehler")
    void eigenerSchlag() {
        assertEquals(Set.of("entity_attack", "entity_sweep_attack", "projectile"),
                W.schlagUrsachen());
        for (String u : List.of("entity_attack", "entity_sweep_attack", "projectile")) {
            assertTrue(Gegnertopf.eigenerSchlag(u, 0.5, W), u);
            assertFalse(Gegnertopf.eigenerSchlag(u, 0.0, W), u + " ohne Schaden (Ei)");
        }
        for (String u : List.of("thorns", "fire_tick", "fire", "magic", "entity_explosion")) {
            assertFalse(Gegnertopf.eigenerSchlag(u, 3.0, W), u);
        }
        assertFalse(Gegnertopf.eigenerSchlag(null, 3.0, W));

        Gegnerleser.Ergebnis ohne = lies(datei(null, m()));
        assertEquals(W.schlagUrsachen(), ohne.werte().anteil().schlagUrsachen());
        Gegnerleser.Ergebnis tipp = lies(datei(m("schlag-ursachen",
                List.of("ENTITY_ATTACK", "thorns", "projektil")), m()));
        assertEquals(List.of("gegner.yml anteil.schlag-ursachen: unbekannte Schadensursache"
                + " projektil - der Eintrag faellt weg."), tipp.klagen());
        assertEquals(Set.of("entity_attack", "thorns"), tipp.werte().anteil().schlagUrsachen(),
                "der Betreiber darf thorns selbst eintragen");
        Gegnerleser.Ergebnis leer = lies(datei(m("schlag-ursachen", List.of()), m()));
        assertEquals(List.of(), leer.klagen());
        assertFalse(Gegnertopf.eigenerSchlag("entity_attack", 5.0, leer.werte().anteil()),
                "leer: kein Schlag - Brand fuer niemanden");
    }

    @Test
    @DisplayName("48g-k4 Leser: Tippfehler in immun und ruf.wesen klagen, ruf an besonderem Mob und Glueckstier klagt")
    void leserKlagen() {
        Map<String, Object> arten = m(
                "rudel", m("stufe", "miniboss", "basis", "wolf",
                        "immun", List.of("fall", "Lava", "fal"),
                        "bausteine", m(
                                "gut", m("typ", "ruf", "wesen", "wolf"),
                                "ohne", m("typ", "ruf"),
                                "tipp", m("typ", "ruf", "wesen", "wolff"))),
                "moos", m("stufe", "elite", "basis", "zombie",
                        "bausteine", m(
                                "helfer", m("typ", "ruf", "wesen", "zombie"),
                                "nebel", m("typ", "aura"))),
                "huhn", m("stufe", "glueckstier", "basis", "zombie",
                        "bausteine", m("helfer", m("typ", "ruf", "wesen", "bat"))));
        Gegnerleser.Ergebnis e = lies(datei(null, arten));
        assertEquals(List.of(
                "gegner.yml arten.rudel.immun: unbekannte Schadensursache fal - der Eintrag"
                        + " faellt weg.",
                "gegner.yml arten.rudel.bausteine.tipp.wesen: unbekanntes Wesen wolff - die"
                        + " Zeile faellt weg.",
                "gegner.yml arten.moos.bausteine.helfer: ruf ruft Gefolge, das gibt es nur bei"
                        + " Minibossen - die Zeile faellt weg.",
                "gegner.yml arten.huhn.bausteine.helfer: ruf ruft Gefolge, das gibt es nur bei"
                        + " Minibossen - die Zeile faellt weg."), e.klagen());
        Gegnerwerte.Art rudel = e.werte().arten().get("rudel");
        assertEquals(Set.of("fall", "lava"), rudel.immun(), "klein, der Tippfehler fehlt");
        assertEquals(List.of("gut", "ohne"), rudel.bausteine().stream()
                .map(Gegnerwerte.Baustein::name).toList(), "ohne wesen: die Vorgabe des Bausteins");
        assertEquals(List.of("nebel"), e.werte().arten().get("moos").bausteine().stream()
                .map(Gegnerwerte.Baustein::name).toList(), "die Art bleibt, nur ruf faellt weg");
        assertEquals(List.of(), e.werte().arten().get("huhn").bausteine());

        // Die alte Form (ohne Fragen) bleibt fuer Proben ohne Server: keine dieser Klagen.
        Gegnerleser.Ergebnis alt = Gegnerleser.lies(datei(null, arten), LAGE,
                Set.of("ruf", "aura"), w -> Set.of("wolf", "zombie", "bat").contains(w),
                g -> true, t -> true);
        assertEquals(List.of(), alt.klagen());
    }
}
