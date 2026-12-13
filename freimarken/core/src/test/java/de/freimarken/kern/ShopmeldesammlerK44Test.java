package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Shopbesitzer-Meldung ohne Server [13.12.2026, K44 Nacharbeit]. */
class ShopmeldesammlerK44Test {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000a144");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000b244");

    @Test
    @DisplayName("44k-n1 ab Werk SAMMEL: offline wie online wird gesammelt, nicht gesendet")
    void abWerkSammeln() {
        SpeicherShopmeldungen ablage = new SpeicherShopmeldungen();
        Shopmeldesammler s = new Shopmeldesammler(ablage);
        assertEquals(Shopmeldeart.SAMMEL, s.art(ANNA));
        assertEquals(Shopmeldesammler.Weg.GESAMMELT,
                s.vermerke(ANNA, true, Shopumsatz.verkauft(16, 95)));
        assertEquals(Shopmeldesammler.Weg.GESAMMELT,
                s.vermerke(ANNA, false, Shopumsatz.angekauft(64, 10)));
        assertEquals(new Shopumsatz(16, 95, 64, 10), s.nimmFuerMeldung(ANNA));
        assertEquals(Shopumsatz.LEER, s.nimmFuerMeldung(ANNA), "genommen ist genommen");
    }

    @Test
    @DisplayName("44k-n2 SOFORT: online sofort (nichts gesammelt), offline gesammelt")
    void sofort() {
        SpeicherShopmeldungen ablage = new SpeicherShopmeldungen();
        ablage.setzeArt(ANNA, Shopmeldeart.SOFORT);
        Shopmeldesammler s = new Shopmeldesammler(ablage);
        assertEquals(Shopmeldeart.SOFORT, s.lade(ANNA));
        assertEquals(Shopmeldesammler.Weg.SOFORT,
                s.vermerke(ANNA, true, Shopumsatz.verkauft(1, 5)));
        assertEquals(Shopmeldesammler.Weg.GESAMMELT,
                s.vermerke(ANNA, false, Shopumsatz.verkauft(2, 7)));
        assertEquals(Shopumsatz.verkauft(2, 7), s.nimmFuerMeldung(ANNA));
    }

    @Test
    @DisplayName("44k-n3 AUS: nichts gesammelt; offline Gesammeltes wird beim Beitritt verworfen")
    void aus() {
        SpeicherShopmeldungen ablage = new SpeicherShopmeldungen();
        Shopmeldesammler s = new Shopmeldesammler(ablage);
        // offline, Art noch unbekannt -> gesammelt
        s.vermerke(ANNA, false, Shopumsatz.verkauft(3, 30));
        ablage.setzeArt(ANNA, Shopmeldeart.AUS);
        assertEquals(Shopmeldeart.AUS, s.lade(ANNA));
        assertEquals(Shopumsatz.LEER, s.nimmFuerMeldung(ANNA));
        assertEquals(Shopumsatz.LEER, ablage.nimm(ANNA), "verworfen, nicht liegen gelassen");
        assertEquals(Shopmeldesammler.Weg.NICHTS,
                s.vermerke(ANNA, true, Shopumsatz.verkauft(1, 1)));
    }

    @Test
    @DisplayName("44k-n4 gebuendelt: EIN addiere je schreibe; Wurf legt alles zurueck")
    void gebuendeltUndZurueck() {
        int[] aufrufe = {0};
        boolean[] wirf = {true};
        SpeicherShopmeldungen echt = new SpeicherShopmeldungen();
        Shopmeldeablage ablage = new Shopmeldeablage() {
            @Override public Optional<Shopmeldeart> art(UUID spieler) { return echt.art(spieler); }
            @Override public void setzeArt(UUID spieler, Shopmeldeart art) { echt.setzeArt(spieler, art); }
            @Override public void addiere(Map<UUID, Shopumsatz> umsaetze) {
                aufrufe[0]++;
                if (wirf[0]) {
                    throw new IllegalStateException("Probe: Datenbank weg");
                }
                echt.addiere(umsaetze);
            }
            @Override public Shopumsatz nimm(UUID spieler) { return echt.nimm(spieler); }
        };
        Shopmeldesammler s = new Shopmeldesammler(ablage);
        s.vermerke(ANNA, false, Shopumsatz.verkauft(1, 10));
        s.vermerke(ANNA, false, Shopumsatz.verkauft(2, 20));
        s.vermerke(BERT, false, Shopumsatz.angekauft(5, 50));
        assertThrows(IllegalStateException.class, s::schreibe);
        assertEquals(1, aufrufe[0]);
        wirf[0] = false;
        assertEquals(2, s.schreibe(), "beide Besitzer in EINEM Aufruf");
        assertEquals(2, aufrufe[0]);
        assertEquals(0, s.schreibe(), "leer -> kein Aufruf");
        assertEquals(2, aufrufe[0]);
        assertEquals(Shopumsatz.verkauft(3, 30), echt.nimm(ANNA), "nichts verloren");
        assertEquals(Shopumsatz.angekauft(5, 50), echt.nimm(BERT));
    }

    @Test
    @DisplayName("44k-n5 Wort und Umsatz: drei Woerter, unbekanntes leer; negativ wirft")
    void woerter() {
        assertEquals(Optional.of(Shopmeldeart.SOFORT), Shopmeldeart.ausWort(" Sofort "));
        assertEquals(Optional.of(Shopmeldeart.AUS), Shopmeldeart.ausWort("aus"));
        assertEquals(Optional.empty(), Shopmeldeart.ausWort("immer"));
        assertEquals(Optional.empty(), Shopmeldeart.ausWort(null));
        assertThrows(IllegalArgumentException.class, () -> new Shopumsatz(-1, 0, 0, 0));
        Shopmeldesammler s = new Shopmeldesammler(new SpeicherShopmeldungen());
        s.zurueck(ANNA, Shopumsatz.verkauft(4, 8));
        assertEquals(Shopumsatz.verkauft(4, 8), s.nimmFuerMeldung(ANNA),
                "zurueckgelegt kommt beim naechsten Mal");
    }
}
