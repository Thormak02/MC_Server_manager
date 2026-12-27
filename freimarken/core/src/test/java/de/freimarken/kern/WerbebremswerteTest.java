package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Werbebremse [D40] - nur Beispieladressen (RFC 2606/5737), keine echten. */
class WerbebremswerteTest {

    private static final Werbebremswerte V = Werbebremswerte.VORGABE;

    @ParameterizedTest(name = "{0} -> {1}")
    @DisplayName("40d-1 Werbebremse: erkannt wird Name+Endung, IPv4 und das Verschleierte")
    @CsvSource(delimiter = '|', value = {
            "komm auf play.example.de|play.example.de",
            "EXAMPLE.COM ist besser|example.com",
            "join 192.0.2.17:25565|192.0.2.17",
            "198.51.100.4 jetzt|198.51.100.4",
            "example punkt de|example.de",
            "example dot net|example.net",
            "example(.)de|example.de",
            "example [punkt] org|example.org",
            "example .de|example.de",
            "203.0.113.9 punkt|203.0.113.9",
            "mc.example-server.gg hier|mc.example-server.gg"})
    void erkannt(String text, String adresse) {
        assertEquals(Optional.of(adresse), V.treffer(text));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("40d-2 Werbebremse: harmlose Saetze bleiben frei")
    @ValueSource(strings = {
            "z.B. heute", "Punkt 3 der Regeln", "Version 1.21.4 ist da", "Komm mit. Es geht los",
            "ich war am see.es war schoen", "1.5 Mark", "999.1.1.1 ist keine Adresse",
            "Treffpunkt de Markt", "hallo", "Abs.3 gilt", "ein...de"})
    void frei(String text) {
        assertEquals(Optional.empty(), V.treffer(text));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @DisplayName("40d-7 Werbebremse: Leerzeichen um den Punkt, unsichtbare Zeichen und fremde"
            + " Punkte")
    @CsvSource(delimiter = '|', value = {
            "komm auf play.example . de|play.example.de",
            "192 . 0 . 2 . 1 jetzt|192.0.2.1",
            "example\u200b.de|example.de",
            "example\u00ad.de|example.de",
            "example\uff0ede|example.de",
            "example\u3002de|example.de",
            "example\uff61de|example.de",
            "example\u00a0.de|example.de",
            "\uff45\uff58\uff41\uff4d\uff50\uff4c\uff45.\uff44\uff45|example.de"})
    void neueFormen(String text, String adresse) {
        assertEquals(Optional.of(adresse), V.treffer(text));
    }

    @Test
    @DisplayName("40d-8 Werbebremse: Zeilen (Schild, Buch) - Naht nach dem Punkt nur zur"
            + " Endung oder Ziffer; harmlose Zeilen bleiben frei")
    void zeilen() {
        assertEquals(Optional.of("play.example.de"),
                V.trefferInZeilen(List.of("play.example.", "de", "", "")));
        assertEquals(Optional.of("play.example.de"),
                V.trefferInZeilen(List.of("play.example.", "de:25565")));
        assertEquals(Optional.of("192.0.2.1"),
                V.trefferInZeilen(List.of("192.0.2.", "1")));
        assertEquals(Optional.of("example.de"), V.trefferInZeilen(List.of("example", ".de")));
        assertEquals(Optional.empty(),
                V.trefferInZeilen(List.of("Geschlossen.", "Online bestellen", "", "")));
        assertEquals(Optional.empty(), V.trefferInZeilen(List.of("Komm mit.", "Es geht")));
        assertEquals(Optional.empty(), V.trefferInZeilen(List.of("Preis 3.", "5 Stueck")));
        assertEquals(Optional.empty(), new Werbebremswerte(false, V.endungen(), List.of(),
                List.of(), 5).trefferInZeilen(List.of("play.example.", "de")));
        assertEquals(Optional.empty(), V.treffer("Komm mit . Es geht los"));
    }

    @Test
    @DisplayName("40d-9 Werbebremse: amboss-ruhe-sekunden 0 bis 300, sonst wirft es")
    void ambossRuhe() {
        assertEquals(5, V.ambossRuheSekunden());
        assertEquals(0, new Werbebremswerte(true, List.of(), List.of(), List.of(), 0)
                .ambossRuheSekunden());
        assertThrows(IllegalArgumentException.class,
                () -> new Werbebremswerte(true, List.of(), List.of(), List.of(), -1));
        assertThrows(IllegalArgumentException.class,
                () -> new Werbebremswerte(true, List.of(), List.of(), List.of(), 301));
    }

    @Test
    @DisplayName("40d-3 Werbebremse: Ausnahme gilt mit Unternamen, nicht fuer Aehnliche")
    void ausnahme() {
        Werbebremswerte w = new Werbebremswerte(true, List.of("de"), List.of("example.de"),
                List.of(), 5);
        assertEquals(Optional.empty(), w.treffer("karte.example.de"));
        assertEquals(Optional.empty(), w.treffer("example.de"));
        assertEquals(Optional.of("badexample.de"), w.treffer("badexample.de"));
        assertEquals(Optional.of("other.de"), w.treffer("example.de und other.de"));
    }

    @Test
    @DisplayName("40d-4 Werbebremse: aus laesst alles durch; nur Endungen aus der Liste")
    void ausUndEndungen() {
        assertEquals(Optional.empty(), new Werbebremswerte(false, V.endungen(), List.of(),
                List.of(), 5).treffer("example.de"));
        Werbebremswerte nurCom = new Werbebremswerte(true, List.of(".COM"), List.of(),
                List.of(), 5);
        assertEquals(List.of("com"), nurCom.endungen());
        assertEquals(Optional.empty(), nurCom.treffer("example.de"));
        assertEquals(Optional.of("example.com"), nurCom.treffer("example.com"));
        assertEquals(Optional.of("192.0.2.1"), nurCom.treffer("192.0.2.1"));
    }

    @Test
    @DisplayName("40d-5 Werbebremse: freie Befehle mit Namensraum und Schraegstrich")
    void freieBefehle() {
        assertFalse(V.prueftBefehl("/melden Hans wirbt fuer example.de"));
        assertFalse(V.prueftBefehl("/MINECRAFT:meldung 3"));
        // [27.12.2026] Fehlerberichte liest nur das Team - frei auch ohne Eintrag in der Datei.
        assertFalse(V.prueftBefehl("/bugreport example.de laedt nicht"));
        assertFalse(V.prueftBefehl("/freimarken:bug example.de laedt nicht"));
        assertTrue(V.prueftBefehl("/msg Hans example.de"));
        assertTrue(V.prueftBefehl("/buendnis chat example.de"));
        assertFalse(V.prueftBefehl("/ban-ip 203.0.113.5"));
        assertFalse(V.prueftBefehl("/lp user Anna permission set plugin.info"));
    }

    @Test
    @DisplayName("40d-6 Werbebremse: leerer Endungseintrag wirft, fehlende Liste auch")
    void kaputt() {
        assertThrows(IllegalArgumentException.class,
                () -> new Werbebremswerte(true, List.of(" "), List.of(), List.of(), 5));
        assertThrows(IllegalArgumentException.class,
                () -> new Werbebremswerte(true, null, List.of(), List.of(), 5));
    }
}
