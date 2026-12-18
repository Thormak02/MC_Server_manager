package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Gegner-Kanten [R50 C50]: die Ursachenliste der Schwaeche klagt wie immun und brand-ursachen. */
@DisplayName("Gegner-Kanten (Bahn C50)")
class GegnerBahnC50Test {

    private static final Gegnerleser.Weltlage LAGE = new Gegnerleser.Weltlage(
            Map.of("hochwald", "gewoehnlich"), Set.of());
    private static final Predicate<String> URSACHEN = u -> Set.of("fire", "fire_tick", "lava",
            "fall").contains(u);

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> aus = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            aus.put((String) kv[i], kv[i + 1]);
        }
        return aus;
    }

    private static Gegnerleser.Ergebnis lies(Map<String, Object> arten) {
        Map<String, Object> d = m("an", true, "arten", arten,
                "welten", m("hochwald", m()));
        return Gegnerleser.lies(d, LAGE, Set.of("schwaeche", "aura"), Set.of(),
                w -> true, g -> !g.isEmpty() && !g.contains(" "), t -> true, URSACHEN);
    }

    @Test
    @DisplayName("50c-5 schwaeche.ursachen: unbekannte Ursache klagt und faellt weg, Gutes bleibt klein")
    void schwaecheUrsachenKlagen() {
        Map<String, Object> arten = m("glut", m("stufe", "miniboss", "basis", "zombie",
                "bausteine", m(
                        "brennt", m("typ", "schwaeche", "ursachen", List.of("Fire", "fire_tik",
                                "lava"), "prozent", 150),
                        "kaputt", m("typ", "schwaeche", "ursachen", "fire", "prozent", 150),
                        "ohneliste", m("typ", "schwaeche", "prozent", 150))));
        Gegnerleser.Ergebnis e = lies(arten);
        assertEquals(List.of(
                "gegner.yml arten.glut.bausteine.brennt.ursachen: unbekannte Schadensursache"
                        + " fire_tik - der Eintrag faellt weg.",
                "gegner.yml arten.glut.bausteine.kaputt.ursachen: fire ist keine Liste wie"
                        + " [fire, fire_tick] - leer."), e.klagen());
        Gegnerwerte.Art glut = e.werte().arten().get("glut");
        assertEquals(List.of("fire", "lava"), glut.bausteine().get(0).werte().get("ursachen"));
        assertEquals(List.of(), glut.bausteine().get(1).werte().get("ursachen"));
        assertEquals(null, glut.bausteine().get(2).werte().get("ursachen"),
                "ohne Schluessel bleibt es beim Baustein");
    }
}
