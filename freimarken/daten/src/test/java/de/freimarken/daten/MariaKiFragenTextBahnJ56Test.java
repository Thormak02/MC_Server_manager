package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Zaehlabfrage von MariaKiFragen ohne Datenbank [R56 Bahn J56]. */
@DisplayName("Fragen an die Auskunft - Abfragetext (Bahn J56)")
class MariaKiFragenTextBahnJ56Test {

    @Test
    @DisplayName("56j-m1 Die Zaehlabfrage nennt genau die zaehlenden Zustaende (10.4)")
    void zaehlabfrage() {
        assertEquals("SELECT COUNT(*) FROM ki_fragen WHERE spieler = ? AND gestellt_am >= ?"
                + " AND gestellt_am < ? AND zustand IN ('beantwortet', 'fremd', 'abgelehnt',"
                + " 'offen')", MariaKiFragen.zaehlAbfrage());
    }
}
