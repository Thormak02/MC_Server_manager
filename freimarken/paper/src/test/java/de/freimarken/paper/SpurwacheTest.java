package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikstueck;
import de.freimarken.kern.Kosmetikwerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Spurwache - der Schritt selbst, mit einer Hand, die mitschreibt.
 *
 * <p>{@code PlayerMoveEvent} ist ohne Server baubar, und seine Frage nach dem neuen Block
 * rechnet nur mit den zwei Orten. Geprueft wird darum der Zweig und nicht eine
 * Hilfsmethode: Was die Wache der Hand gibt - Spur, Anzahl, Sichtweite, Ort -, steht als
 * Literal in der Erwartung.
 */
@DisplayName("Die Spurwache")
class SpurwacheTest {

    private static final Instant AM = Instant.parse("2026-12-02T10:00:00Z");

    private final List<LogRecord> protokolliert = new ArrayList<>();
    private final Kosmetikattrappe ablage = new Kosmetikattrappe();
    private final Map<UUID, Player> da = new LinkedHashMap<>();
    private final Kosmetikstand stand = new Kosmetikstand(ablage, () -> Kosmetikwerte.VORGABE,
            Sprachprobe.spracheAusDemJar(),
            new Namensschild(new Brettprobe()::brett, NamensschildTest.faenger(protokolliert)),
            da::get, da::values, NamensschildTest.faenger(protokolliert));

    /** Die Werte der Laufspur - in der Datei steht der NAME altfurt. */
    private final Kosmetikwerte.Spurwerte[] werte = {
            new Kosmetikwerte.Spurwerte(150, 24, 3, Set.of("altfurt"))};

    private final long[] uhr = {1_000L};

    /** Was die Hand bekam, VOR dem Zeichnen mitgeschrieben. */
    private final List<String> gezeichnet = new ArrayList<>();
    private RuntimeException handWirft;

    private final Effekthand hand = new Effekthand() {
        @Override
        public void spur(Player spieler, Location ort, Kosmetikposten.Laufspur spur,
                         int anzahl, int sichtweite) {
            gezeichnet.add(spieler.getName() + " " + spur.text() + " anzahl=" + anzahl
                    + " sichtweite=" + sichtweite + " bei " + ort.getX() + "/" + ort.getZ());
            if (handWirft != null) {
                throw handWirft;
            }
        }

        @Override
        public void feuerwerk(Player spieler, Kosmetikposten.Feuerwerk feuerwerk) {
            throw new AssertionError("die Spurwache zuendet kein Feuerwerk");
        }
    };

    private final Spurwache wache = new Spurwache(stand, () -> werte[0], hand,
            name -> "freimarken:" + name, () -> uhr[0], NamensschildTest.faenger(protokolliert));

    private Spielerprobe spieler(String name, int zahl, String welt) {
        Spielerprobe probe = new Spielerprobe(name, Spielerprobe.kennungAus(zahl)).inWelt(welt);
        da.put(probe.kennung(), probe.spieler());
        return probe;
    }

    private void traegt(Spielerprobe wer, Kosmetikart art, String posten) {
        ablage.echte().erwirb(new Kosmetikstueck(wer.kennung(), art, posten, wer.kennung(),
                5L, AM));
        ablage.echte().waehle(wer.kennung(), art, posten);
        stand.erneuere(wer.spieler());
    }

    /** Ein Schritt um einen Block nach Osten, von x nach x + 1. */
    private void schritt(Spielerprobe wer, double x) {
        World welt = wer.spieler().getWorld();
        wache.beimSchritt(new PlayerMoveEvent(wer.spieler(), new Location(welt, x, -60, 0.5),
                new Location(welt, x + 1, -60, 0.5)));
    }

    private Spielerprobe annaMitGlut() {
        Spielerprobe anna = spieler("Anna", 1901, "freimarken:altfurt");
        traegt(anna, Kosmetikart.LAUFSPUR, "laufspur-glut");
        return anna;
    }

    @Test
    @DisplayName("1 - ein neuer Block zeichnet, eine Kopfdrehung nicht")
    void neuerBlock() {
        Spielerprobe anna = annaMitGlut();

        schritt(anna, 0.5);
        assertEquals(List.of("Anna partikel: dust, farbe: #ff7a1a anzahl=3 sichtweite=24"
                + " bei 0.5/0.5"), gezeichnet, "die Spur liegt am ALTEN Ort - hinter ihm");

        // DIE GEGENRICHTUNG: derselbe Block, nur der Kopf dreht sich. Die Uhr ist weit
        // genug, dass die Drossel nicht der Grund ist.
        uhr[0] = 9_000L;
        World welt = anna.spieler().getWorld();
        Location hier = new Location(welt, 3.2, -60, 0.5, 0f, 0f);
        Location gedreht = new Location(welt, 3.7, -60, 0.9, 90f, 10f);
        wache.beimSchritt(new PlayerMoveEvent(anna.spieler(), hier, gedreht));
        assertEquals(1, gezeichnet.size(), "eine Kopfdrehung ist kein Schritt: " + gezeichnet);
    }

    @Test
    @DisplayName("2 - ohne Spur im Schnappschuss wird nichts gezeichnet")
    void ohneSpur() {
        Spielerprobe bert = spieler("Bert", 1902, "freimarken:altfurt");
        schritt(bert, 0.5);
        traegt(bert, Kosmetikart.TITEL, "titel-wanderer");
        schritt(bert, 2.5);
        assertEquals(List.of(), gezeichnet, "ohne Schnappschuss und mit einem ohne Spur");

        // DIE GEGENRICHTUNG: mit Spur derselbe Schritt.
        traegt(bert, Kosmetikart.LAUFSPUR, "laufspur-herzen");
        schritt(bert, 4.5);
        assertEquals(List.of("Bert partikel: heart anzahl=3 sichtweite=24 bei 4.5/0.5"),
                gezeichnet);
    }

    @Test
    @DisplayName("3 - nur in den Welten der Datei - umgerechnet zum Schluessel, neu nach dem Neuladen")
    void welten() {
        Spielerprobe anna = annaMitGlut();
        Spielerprobe mia = spieler("Mia", 1903, "freimarken:marktstadt");
        traegt(mia, Kosmetikart.LAUFSPUR, "laufspur-glut");
        Spielerprobe nora = spieler("Nora", 1904, "minecraft:altfurt");
        traegt(nora, Kosmetikart.LAUFSPUR, "laufspur-glut");

        schritt(anna, 0.5);
        schritt(mia, 0.5);
        schritt(nora, 0.5);
        assertEquals(1, gezeichnet.size(), "nur Anna steht in freimarken:altfurt: "
                + gezeichnet);
        assertTrue(gezeichnet.get(0).startsWith("Anna "), gezeichnet.toString());

        // NACH DEM NEULADEN: neue Werte, neue Welten - und die Umrechnung folgt.
        werte[0] = new Kosmetikwerte.Spurwerte(150, 24, 3, Set.of("marktstadt"));
        uhr[0] = 5_000L;
        schritt(anna, 2.5);
        schritt(mia, 2.5);
        assertEquals(2, gezeichnet.size(), gezeichnet.toString());
        assertTrue(gezeichnet.get(1).startsWith("Mia "), gezeichnet.toString());
    }

    @Test
    @DisplayName("4 - kein Zuschauer, nicht unsichtbar, nicht versteckt - die Lage kommt vom Spieler")
    void verborgen() {
        Spielerprobe zoe = spieler("Zoe", 1905, "freimarken:altfurt").imModus(GameMode.SPECTATOR);
        Spielerprobe uwe = spieler("Uwe", 1906, "freimarken:altfurt").unsichtbar();
        Spielerprobe vera = spieler("Vera", 1907, "freimarken:altfurt")
                .mitMetadatum("vanished", true);
        for (Spielerprobe wer : List.of(zoe, uwe, vera)) {
            traegt(wer, Kosmetikart.LAUFSPUR, "laufspur-herzen");
            schritt(wer, 0.5);
        }
        assertEquals(List.of(), gezeichnet);
    }

    @Test
    @DisplayName("5 - die Drossel je Spieler, und wer geht, wird vergessen")
    void drossel() {
        Spielerprobe anna = annaMitGlut();
        Spielerprobe bert = spieler("Bert", 1908, "freimarken:altfurt");
        traegt(bert, Kosmetikart.LAUFSPUR, "laufspur-herzen");

        schritt(anna, 0.5);
        uhr[0] = 1_149L;
        schritt(anna, 1.5);
        schritt(bert, 0.5);
        assertEquals(2, gezeichnet.size(), "149 ms nach Annas Spur keine zweite - Bert hat"
                + " seine eigene Drossel: " + gezeichnet);
        uhr[0] = 1_150L;
        schritt(anna, 2.5);
        assertEquals(3, gezeichnet.size(), "nach 150 ms wieder: " + gezeichnet);

        // WER GEHT, WIRD VERGESSEN: Ohne das Leeren stuende Anna 50 ms nach ihrer letzten
        // Spur wieder in der Drossel.
        assertEquals(2, wache.gemerkt());
        wache.beimVerlassen(new PlayerQuitEvent(anna.spieler(), Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertEquals(1, wache.gemerkt(), "nur Bert ist noch gemerkt");
        uhr[0] = 1_200L;
        schritt(anna, 3.5);
        assertEquals(4, gezeichnet.size(), gezeichnet.toString());
    }

    @Test
    @DisplayName("6 - ein Neuladen wirkt beim naechsten Schritt: Anzahl und Sichtweite")
    void neuladenWirktSofort() {
        Spielerprobe anna = annaMitGlut();
        werte[0] = new Kosmetikwerte.Spurwerte(400, 16, 7, Set.of("altfurt"));

        schritt(anna, 0.5);
        uhr[0] = 1_399L;
        schritt(anna, 1.5);

        assertEquals(List.of("Anna partikel: dust, farbe: #ff7a1a anzahl=7 sichtweite=16"
                + " bei 0.5/0.5"), gezeichnet, "die neuen Zahlen - und der neue Abstand");
    }

    @Test
    @DisplayName("7 - wirft die Hand, laeuft er weiter, und das Protokoll sagt es EINMAL mit Typ")
    void handWirft() {
        Spielerprobe anna = annaMitGlut();
        handWirft = new IllegalStateException("Please set location first");

        schritt(anna, 0.5);
        uhr[0] = 5_000L;
        schritt(anna, 1.5);

        assertEquals(2, gezeichnet.size(), "versucht wird jedes Mal: " + gezeichnet);
        List<LogRecord> schwer = protokolliert.stream()
                .filter(satz -> satz.getLevel() == Level.SEVERE).toList();
        assertEquals(1, schwer.size(), "eine Zeile, nicht eine je Schritt");
        assertTrue(schwer.get(0).getMessage().contains("IllegalStateException: Please set"
                + " location first"), schwer.get(0).getMessage());
    }
}
