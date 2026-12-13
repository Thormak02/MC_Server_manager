package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Vertrag jeder {@link Shopmeldeablage} [13.12.2026, K44 Nacharbeit, Schema 119] -
 * Speicher und MariaDB fahren dieselben Proben.
 */
public abstract class ShopmeldungVertrag {

    protected static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000a4401");
    protected static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-0000000b4402");

    protected abstract Shopmeldeablage ablage();

    @Test
    @DisplayName("44k-n6 Art: nie gesetzt leer, gesetzt genau so, ersetzen; Bert unberuehrt")
    void art() {
        assertEquals(Optional.empty(), ablage().art(ANNA));
        ablage().setzeArt(ANNA, Shopmeldeart.SOFORT);
        assertEquals(Optional.of(Shopmeldeart.SOFORT), ablage().art(ANNA));
        ablage().setzeArt(ANNA, Shopmeldeart.AUS);
        assertEquals(Optional.of(Shopmeldeart.AUS), ablage().art(ANNA));
        assertEquals(Optional.empty(), ablage().art(BERT));
    }

    @Test
    @DisplayName("44k-n7 addiere zaehlt auf, nimm liefert und leert; Art bleibt dabei stehen")
    void addiereUndNimm() {
        assertEquals(Shopumsatz.LEER, ablage().nimm(ANNA));
        ablage().setzeArt(ANNA, Shopmeldeart.SOFORT);
        ablage().addiere(Map.of(ANNA, Shopumsatz.verkauft(16, 95),
                BERT, Shopumsatz.angekauft(3, 9)));
        ablage().addiere(Map.of(ANNA, new Shopumsatz(4, 5, 64, 10)));
        assertEquals(new Shopumsatz(20, 100, 64, 10), ablage().nimm(ANNA));
        assertEquals(Shopumsatz.LEER, ablage().nimm(ANNA));
        assertEquals(Optional.of(Shopmeldeart.SOFORT), ablage().art(ANNA),
                "nimm laesst die Einstellung stehen");
        ablage().addiere(Map.of());
        assertEquals(Shopumsatz.angekauft(3, 9), ablage().nimm(BERT));
    }
}
