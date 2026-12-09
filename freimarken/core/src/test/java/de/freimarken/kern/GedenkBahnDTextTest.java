package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Textpruefung der Gedenktafel ueber Klartext [09.12.2026, D13, Gutachten 4 Befund 0]. */
class GedenkBahnDTextTest {

    @Test
    @DisplayName("31na-35 - Unsichtbares (U+200B, Bidi U+202E) und isolierte Surrogate abgewiesen")
    void unsichtbaresAbgewiesen() {
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("\u200b"));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("a\u202eb"));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("Anna|\u200b"));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("a\ud800b"));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("a\udc00"));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("Gold \u00a7c rot"));
        assertEquals(Optional.empty(), Gedenkbuch.pruefeText("Zeile\teins"));
        // Gegenbeispiel: sichtbare Umlaute und eine spitze Klammer bleiben erlaubt.
        assertEquals(Optional.of("Gr\u00fc\u00dfe <an> Anna|x"),
                Gedenkbuch.pruefeText(" Gr\u00fc\u00dfe <an> Anna | x "));
    }
}
