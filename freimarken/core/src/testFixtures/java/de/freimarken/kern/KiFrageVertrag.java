package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was JEDE {@link Kifrageablage} halten muss [19.12.2026, R56 Bahn J56] - SpeicherKiFragen
 * und MariaKiFragen erben diese Proben.
 */
public abstract class KiFrageVertrag {

    public static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000056001");
    public static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000056002");
    private static final Instant T0 = Instant.parse("2026-12-19T10:00:00Z");

    /** Eine frische, leere Ablage. */
    protected abstract Kifrageablage ablage();

    private static KiNutzlast antwort(String text, String seite) {
        return new KiNutzlast(KiZustand.BEANTWORTET, seite, text);
    }

    @Test
    @DisplayName("56j-v1 Hinweis: vermerkt einmal, gilt nur fuer den Spieler")
    void hinweis() {
        Kifrageablage a = ablage();
        assertFalse(a.hatHinweis(ANNA));
        assertTrue(a.vermerkeHinweis(ANNA, T0));
        assertFalse(a.vermerkeHinweis(ANNA, T0.plusSeconds(5)), "zweimal aendert nichts");
        assertTrue(a.hatHinweis(ANNA));
        assertFalse(a.hatHinweis(BERT));
    }

    @Test
    @DisplayName("56j-v2 Nur eine OFFENE Frage nimmt eine Antwort an - doppelt und fremd"
            + " aendern nichts")
    void nurOffeneNimmtAn() {
        Kifrageablage a = ablage();
        long nr = a.lege(ANNA, "Wie kaufe ich eine Parzelle?", T0);
        Optional<Kifrage> erste = a.beantworte(nr, antwort("Mit /parzelle nehmen.",
                "grundstuecke"), T0.plusSeconds(4));
        assertTrue(erste.isPresent());
        assertEquals(ANNA, erste.get().spieler());
        assertEquals(KiZustand.BEANTWORTET, erste.get().zustand());
        assertEquals("Mit /parzelle nehmen.", erste.get().antwort());
        assertEquals("grundstuecke", erste.get().seite());
        // Doppelt gesendet: nichts, und die erste Antwort bleibt.
        assertTrue(a.beantworte(nr, antwort("Ganz anders.", ""), T0.plusSeconds(9))
                .isEmpty());
        // Fremde Nummer: nichts.
        assertTrue(a.beantworte(nr + 1000, antwort("x", ""), T0).isEmpty());
        List<Kifrage> offen = a.unzugestellt(ANNA, T0);
        assertEquals(1, offen.size());
        assertEquals("Mit /parzelle nehmen.", offen.get(0).antwort());
    }

    @Test
    @DisplayName("56j-v3 Zaehlen: zaehlende Zustaende und offen, im Zeitraum, je Spieler")
    void zaehlen() {
        Kifrageablage a = ablage();
        long beantwortet = a.lege(ANNA, "eins", T0);
        a.beantworte(beantwortet, antwort("ja", ""), T0);
        long fremd = a.lege(ANNA, "zwei", T0.plusSeconds(60));
        a.beantworte(fremd, new KiNutzlast(KiZustand.FREMD, "", ""), T0);
        long stoerung = a.lege(ANNA, "drei", T0.plusSeconds(120));
        a.beantworte(stoerung, new KiNutzlast(KiZustand.STOERUNG, "", ""), T0);
        long grenze = a.lege(ANNA, "vier", T0.plusSeconds(180));
        a.beantworte(grenze, new KiNutzlast(KiZustand.TAGESGRENZE, "", ""), T0);
        a.lege(ANNA, "fuenf (offen)", T0.plusSeconds(240));
        a.lege(ANNA, "gestern", T0.minus(Duration.ofDays(1)));
        a.lege(BERT, "fremder Spieler", T0);
        // beantwortet, fremd, offen - nicht stoerung, nicht tagesgrenze, nicht gestern.
        assertEquals(3, a.zaehle(ANNA, T0, T0.plus(Duration.ofDays(1))));
        assertEquals(1, a.zaehle(BERT, T0, T0.plus(Duration.ofDays(1))));
        // Die obere Grenze gehoert nicht dazu.
        assertEquals(0, a.zaehle(ANNA, T0.minusSeconds(10), T0));
    }

    @Test
    @DisplayName("56j-v4 Zustellung: einmal vermerkt, danach nicht mehr unzugestellt")
    void zustellung() {
        Kifrageablage a = ablage();
        long nr = a.lege(ANNA, "Frage", T0);
        assertFalse(a.vermerkeZugestellt(nr, T0), "eine offene Frage wird nicht zugestellt");
        a.beantworte(nr, antwort("Antwort", ""), T0.plusSeconds(3));
        assertTrue(a.vermerkeZugestellt(nr, T0.plusSeconds(5)));
        assertFalse(a.vermerkeZugestellt(nr, T0.plusSeconds(6)), "nur einmal");
        assertTrue(a.unzugestellt(ANNA, T0).isEmpty());
    }

    @Test
    @DisplayName("56j-v5 Verfall: offene beim Start, unzugestellte nach der Frist")
    void verfall() {
        Kifrageablage a = ablage();
        long offen = a.lege(ANNA, "offen", T0);
        long alt = a.lege(ANNA, "alt", T0);
        a.beantworte(alt, antwort("alte Antwort", ""), T0);
        long neu = a.lege(ANNA, "neu", T0);
        a.beantworte(neu, antwort("neue Antwort", ""), T0.plus(Duration.ofHours(23)));
        assertEquals(1, a.verfalleOffene());
        assertTrue(a.beantworte(offen, antwort("zu spaet", ""), T0.plusSeconds(1)).isEmpty(),
                "eine verfallene Frage nimmt keine Antwort mehr an");
        Instant jetzt = T0.plus(Duration.ofHours(25));
        Instant frist = jetzt.minus(Duration.ofHours(24));
        // Lesen haelt die Frist schon ein, bevor der Verfall laeuft.
        assertEquals(List.of(neu), a.unzugestellt(ANNA, frist).stream()
                .map(Kifrage::nummer).toList());
        assertEquals(1, a.verfalleUnzugestellt(frist));
        assertEquals(0, a.verfalleUnzugestellt(frist), "zweimal aendert nichts");
        assertFalse(a.vermerkeZugestellt(alt, jetzt), "verfallen wird nicht mehr zugestellt");
        // Verfallene zaehlen nicht mehr.
        assertEquals(1, a.zaehle(ANNA, T0, jetzt));
    }

    @Test
    @DisplayName("56j-v6 Aufraeumen: nur aeltere Zeilen, hoechstens so viele wie verlangt")
    void aufraeumen() {
        Kifrageablage a = ablage();
        Instant jetzt = T0.plus(Duration.ofDays(40));
        a.lege(ANNA, "alt eins", T0);
        a.lege(ANNA, "alt zwei", T0.plusSeconds(1));
        a.lege(ANNA, "alt drei", T0.plusSeconds(2));
        a.lege(ANNA, "neu", jetzt.minus(Duration.ofDays(1)));
        a.vermerkeHinweis(ANNA, T0);
        Instant grenze = jetzt.minus(Duration.ofDays(30));
        assertEquals(2, a.raeumeAuf(grenze, 2));
        assertEquals(1, a.raeumeAuf(grenze, 100));
        assertEquals(0, a.raeumeAuf(grenze, 100));
        assertEquals(1, a.zaehle(ANNA, T0, jetzt.plusSeconds(1)), "die neue Frage bleibt");
        assertTrue(a.hatHinweis(ANNA), "der Hinweisvermerk wird nicht geraeumt");
    }
}
