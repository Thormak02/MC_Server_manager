package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftragswerte;
import java.io.StringReader;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Dienstauftraege: config auftraege.abnahme-tage und der Takt [09.12.2026, A12]. */
@DisplayName("Auftragsbrett - Dienst: abnahme-tage und Takt (Bahn A, A12)")
class AuftragDienstBahnATest {

    private static Auftragsliste.Ergebnis lies(String wert) {
        return Auftragsliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                new StringReader("auftraege:\n  abnahme-tage: " + wert + "\n")), 5);
    }

    @Test
    @DisplayName("31kb-14 - abnahme-tage 0, -1, 61 und x klagen, es gilt die Vorgabe 3; 1 und"
            + " 60 gelten ohne Klage")
    void abnahmeTage() {
        for (String falsch : List.of("0", "-1", "61", "x")) {
            Auftragsliste.Ergebnis e = lies(falsch);
            assertEquals(3, e.werte().abnahmeTage(), falsch);
            List<String> eigene = e.klagen().stream()
                    .filter(k -> k.startsWith("auftraege.abnahme-tage ist ")).toList();
            assertEquals(1, eigene.size(), falsch + ": " + e.klagen());
            assertTrue(eigene.get(0).endsWith(" - erwartet wird eine ganze Zahl von 1 bis 60."
                    + " Es gilt 3."), eigene.get(0));
        }
        for (int gut : new int[] {1, 60}) {
            Auftragsliste.Ergebnis e = lies(String.valueOf(gut));
            assertEquals(gut, e.werte().abnahmeTage());
            assertFalse(e.klagen().stream().anyMatch(k -> k.contains("abnahme-tage")),
                    e.klagen().toString());
        }
        assertEquals(3, Auftragswerte.VORGABE.abnahmeTage());
    }

    @Test
    @DisplayName("31kb-15 - Neuladezeile fuer abnahme-tage; gleich -> keine Zeile")
    void neuladezeile() {
        Auftragswerte v = Auftragswerte.VORGABE;
        Auftragswerte neu = new Auftragswerte(v.an(), v.gebuehrProzent(), v.gebuehrMindestens(),
                v.belohnungMindestens(), v.laufzeitTage(), v.hoechstensOffenJeSpieler(), 7,
                v.hoechstensAngenommenJeSpieler(), v.fertigFristTage());
        assertEquals(List.of("auftraege.abnahme-tage: 3 -> 7"),
                Auftragsliste.neuladezeilen(v, neu));
        assertEquals(List.of(), Auftragsliste.neuladezeilen(v, v));
    }

    @Test
    @DisplayName("31kb-16 - Quelltext-Tafel: der Takt ruft abnahmefrist, und abnahmefrist zahlt"
            + " nur ueber abnehmen (eine Stelle)")
    void eineStelle() {
        String buch = Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals("Auftragsbuch.java"))
                .findFirst().orElseThrow());
        String frist = koerper(buch, "public List<Ergebnis> abnahmefrist(Instant jetzt) {");
        assertTrue(frist.contains("erledigt.add(abnehmen(a.geber(), a.id(), true));"), frist);
        for (String eigen : List.of("treuhand.", "kasse.", "ablage.nimmAb", "zug.")) {
            assertFalse(frist.contains(eigen), eigen + " in " + frist);
        }
        assertEquals(1, buch.split("ablage\\.nimmAb\\(", -1).length - 1,
                "nimmAb steht genau einmal im Buch (abnehmen)");
        String abnehmen = koerper(buch,
                "private Ergebnis abnehmen(UUID geber, long nr, boolean geberMarke) {");
        assertTrue(abnehmen.contains("if (!ablage.nimmAb(a.id(), geber)) {"), abnehmen);

        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        String takt = koerper(plugin, "private void auftragTakt() {");
        assertTrue(takt.contains("buch.abnahmefrist(uhr.instant())"), takt);
    }

    private static String koerper(String roh, String kopf) {
        int anfang = roh.indexOf(kopf);
        assertTrue(anfang >= 0, kopf);
        int ende = roh.indexOf("\n    }\n", anfang);
        return String.join(" ", roh.substring(anfang, ende).split("\\s+"));
    }
}
