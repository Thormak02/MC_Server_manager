package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Mitgliedseinstellung;
import de.freimarken.kern.Mitgliedsrecht;
import de.freimarken.kern.SpeicherMitgliedseinstellungen;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Stiftertafel - Auswahl, Reihenfolge, Stufenliste (Bahn A, A23)")
class StiftertafelBahnATest {

    private static final Instant BIS = Instant.parse("2027-01-01T00:00:00Z");
    // Die Kennungen laufen GEGEN die Namen: 01 heisst Zora, 05 heisst anton.
    private static final UUID ZORA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);
    private static final UUID CARL = new UUID(0L, 3L);
    private static final UUID DORA = new UUID(0L, 4L);
    private static final UUID ANTON = new UUID(0L, 5L);
    private static final Map<UUID, String> NAMEN = Map.of(ZORA, "Zora", BERT, "Bert",
            CARL, "Carl", DORA, "Dora", ANTON, "anton");

    private final SpeicherMitgliedseinstellungen einstellungen =
            new SpeicherMitgliedseinstellungen();
    private final Map<UUID, List<Mitgliedsrecht>> gueltig = new HashMap<>();

    private void stufe(UUID wer, String stufe) {
        gueltig.computeIfAbsent(wer, w -> new ArrayList<>()).add(new Mitgliedsrecht(wer,
                Mitgliedsfrage.VORSILBE + stufe, BIS, "beleg", BIS.minusSeconds(60)));
    }

    private void tafel(UUID wer, boolean an) {
        einstellungen.setze(new Mitgliedseinstellung(wer, true, an, Optional.empty()));
    }

    private List<String> namen(List<String> stufen) {
        return Stiftertafel.namen(einstellungen.mitTafel(),
                wer -> gueltig.getOrDefault(wer, List.of()), stufen, NAMEN::get);
    }

    @Test
    @DisplayName("31kc-67 - drauf nur mit Zustimmung UND gueltiger gelisteter Stufe; nach Name"
            + " (anton vor Zora, obwohl die Kennung umgekehrt laeuft)")
    void auswahlUndReihenfolge() {
        stufe(ZORA, "stifter");
        tafel(ZORA, true);
        stufe(ANTON, "stifter");
        tafel(ANTON, true);
        stufe(BERT, "stifter");
        tafel(BERT, false);
        stufe(CARL, "foerderer");
        tafel(CARL, true);
        // Dora: Zustimmung, aber ihre Stufe ist abgelaufen - gueltige liefert nichts.
        tafel(DORA, true);
        assertEquals(List.of("anton", "Zora"), namen(List.of("stifter")));
        assertEquals(List.of("anton", "Carl", "Zora"), namen(List.of("foerderer", "stifter")));
        assertEquals(List.of(), namen(List.of()), "leere Liste = niemand");
        tafel(ANTON, false);
        assertEquals(List.of("Zora"), namen(List.of("stifter")), "Zustimmung zurueck");
    }

    @Test
    @DisplayName("31kc-68 - die Zeilen: Kopf und je Name eine Zeile; ohne Namen die Leerzeile")
    void zeilen() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        List<String> voll = Stiftertafel.zeilen(sprache, List.of("anton", "Zora")).stream()
                .map(PlainTextComponentSerializer.plainText()::serialize).toList();
        assertEquals(List.of("Die Stifter von Altfurt", "anton", "Zora"), voll);
        List<String> leer = Stiftertafel.zeilen(sprache, List.of()).stream()
                .map(PlainTextComponentSerializer.plainText()::serialize).toList();
        assertEquals(List.of("Die Stifter von Altfurt", "Noch steht hier niemand - Stifter"
                + " kommen mit /mitglied tafel an auf die Tafel."), leer);
    }

    @Test
    @DisplayName("31kc-69 - mitgliedschaft.stiftertafel-stufen: fehlt -> [stifter], leer ->"
            + " niemand, ungueltig mit Klage weg, doppelt still; Neuladezeile nur bei Aenderung")
    void stufenliste() throws Exception {
        List<String> klagen = new ArrayList<>();
        assertEquals(List.of("stifter"), Stiftertafel.stufen(yaml("andere: 1"), klagen));
        assertEquals(List.of(), Stiftertafel.stufen(yaml("mitgliedschaft:"
                + System.lineSeparator() + "  stiftertafel-stufen: []"), klagen));
        assertEquals(List.of(), klagen);
        assertEquals(List.of("foerderer", "stifter"), Stiftertafel.stufen(yaml(
                "mitgliedschaft:" + System.lineSeparator()
                        + "  stiftertafel-stufen: [foerderer, Gold, stifter, foerderer]"),
                klagen));
        assertEquals(List.of("mitgliedschaft.stiftertafel-stufen: 'Gold' ist kein Stufenname"
                + " - faellt weg."), klagen);
        assertEquals(List.of(), Stiftertafel.neuladezeilen(List.of("stifter"),
                List.of("stifter")));
        assertEquals(List.of("mitgliedschaft.stiftertafel-stufen: [stifter] -> [foerderer,"
                + " stifter]"), Stiftertafel.neuladezeilen(List.of("stifter"),
                List.of("foerderer", "stifter")));
    }

    private static YamlConfiguration yaml(String text) throws Exception {
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString(text);
        return datei;
    }
}
