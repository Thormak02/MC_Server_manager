package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Der Zug ohne Datenbank")
class SpeicherzugTest {

    @Test
    @DisplayName("Ein Zug in einem Zug wirft wie in der Datenbank, danach geht wieder einer")
    void geschachtelt() {
        Speicherzug zug = new Speicherzug();

        assertThrows(IllegalStateException.class,
                () -> zug.fuehreAus(() -> zug.fuehreAus(() -> 1)));
        assertEquals(2, zug.fuehreAus(() -> 2));
        assertEquals(3, zug.fuehreAus(() -> 3));
    }
}
