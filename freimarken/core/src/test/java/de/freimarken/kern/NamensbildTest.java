package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Namensbild - was ein Spieler sichtbar traegt.
 *
 * <p>Die Erwartungen stehen als Schluessel und Farbwoerter da und kommen nicht aus der
 * geprueften Rechnung: Ein vertauschter Teil (der Titel landet als Farbe) faellt nur auf,
 * wenn die Probe jeden Teil EINZELN beim Namen nennt.
 */
@DisplayName("Das Namensbild")
class NamensbildTest {

    private static Map<Kosmetikart, String> auswahl(Object... paare) {
        Map<Kosmetikart, String> karte = new EnumMap<>(Kosmetikart.class);
        for (int i = 0; i < paare.length; i += 2) {
            karte.put((Kosmetikart) paare[i], (String) paare[i + 1]);
        }
        return karte;
    }

    private static String schluessel(Optional<Kosmetikposten> teil) {
        return teil.map(Kosmetikposten::schluessel).orElse("-");
    }

    @Test
    @DisplayName("1 - jede Spielerart kommt an ihren Platz, mit ihrer Farbe")
    void jedeArtAnIhremPlatz() {
        Namensbild bild = Namensbild.aus(auswahl(
                Kosmetikart.TITEL, "titel-wanderer",
                Kosmetikart.NAMENSFARBE, "namensfarbe-gold",
                Kosmetikart.CHATFARBE, "chatfarbe-himmel"), Kosmetikwerte.VORGABE);

        assertEquals("titel-wanderer", schluessel(bild.titel()));
        assertEquals("namensfarbe-gold", schluessel(bild.namensfarbe()));
        assertEquals("chatfarbe-himmel", schluessel(bild.chatfarbe()));
        assertEquals("-", schluessel(bild.laufspur()));
        assertEquals("-", schluessel(bild.feuerwerk()));
        assertEquals(Optional.of("gold"), bild.farbeDesNamens());
        assertEquals(Optional.of("#9fd3ff"), bild.farbeDesChats());
        assertFalse(bild.leer());
    }

    @Test
    @DisplayName("2 - ein Posten, den die Datei nicht mehr kennt, wird nicht gezeigt")
    void unbekannterPostenWirdNichtGezeigt() {
        // titel-ritter steht nicht in der Vorgabe - er ist gekauft und angelegt, aber
        // die Datei kennt ihn nicht mehr. Daneben ein bekannter: Das Bild verliert nur
        // den einen, nicht alles.
        Namensbild bild = Namensbild.aus(auswahl(
                Kosmetikart.TITEL, "titel-ritter",
                Kosmetikart.NAMENSFARBE, "namensfarbe-aqua"), Kosmetikwerte.VORGABE);

        assertEquals("-", schluessel(bild.titel()), "ein Posten ohne Zeile in der Datei"
                + " stuende als Pfad am Namen - oder als Titel, den niemand mehr verkauft");
        assertEquals("namensfarbe-aqua", schluessel(bild.namensfarbe()));
        assertEquals(Optional.of("aqua"), bild.farbeDesNamens());

        // DIE GEGENRICHTUNG: Steht er wieder in der Datei, ist er wieder da.
        Kosmetikwerte mitRitter = Kosmetikwerte.VORGABE.mitPosten(List.of(
                new Kosmetikposten("titel-ritter", Kosmetikart.TITEL, 3L, Map.of(),
                        new Kosmetikposten.Titel())));
        assertEquals("titel-ritter", schluessel(Namensbild.aus(
                auswahl(Kosmetikart.TITEL, "titel-ritter"), mitRitter).titel()));
    }

    @Test
    @DisplayName("3 - ein Posten, dessen Art die Datei geaendert hat, wird nicht gezeigt")
    void geaenderteArtWirdNichtGezeigt() {
        // Gekauft als Titel, die Datei fuehrt "glanz" heute als Namensfarbe. Ohne die
        // Frage nach der Art stuende ein Farbposten als Titel am Namen.
        Kosmetikwerte heute = Kosmetikwerte.VORGABE.mitPosten(List.of(
                new Kosmetikposten("glanz", Kosmetikart.NAMENSFARBE, 4L, Map.of(),
                        new Kosmetikposten.Namensfarbe("gold"))));

        Namensbild alsTitel = Namensbild.aus(auswahl(Kosmetikart.TITEL, "glanz"), heute);
        assertEquals("-", schluessel(alsTitel.titel()));
        assertTrue(alsTitel.leer(), "auch an keiner anderen Stelle");

        // DIE GEGENRICHTUNG: Unter der Art, die die Datei nennt, ist er sichtbar.
        Namensbild alsFarbe = Namensbild.aus(auswahl(Kosmetikart.NAMENSFARBE, "glanz"),
                heute);
        assertEquals("glanz", schluessel(alsFarbe.namensfarbe()));
        assertEquals(Optional.of("gold"), alsFarbe.farbeDesNamens());

        // Und dieselbe Frage fuer den Bericht ueber verwaiste Auswahlen.
        assertEquals(Optional.empty(), Namensbild.gezeigt(Kosmetikart.TITEL, "glanz", heute));
        assertEquals("glanz", schluessel(Namensbild.gezeigt(Kosmetikart.NAMENSFARBE,
                "glanz", heute)));
    }

    @Test
    @DisplayName("4 - ohne Auswahl ist das Bild leer, und Stadtarten kommen nicht vor")
    void ohneAuswahlLeer() {
        assertEquals(Namensbild.NICHTS, Namensbild.aus(auswahl(), Kosmetikwerte.VORGABE));
        assertTrue(Namensbild.NICHTS.leer());
        assertEquals(Optional.empty(), Namensbild.NICHTS.farbeDesNamens());
        assertEquals(Optional.empty(), Namensbild.NICHTS.farbeDesChats());
        // Eine Kartenfarbe gehoert einer Kasse; am Namen eines Spielers hat sie nichts
        // zu suchen, auch wenn die Ablage sie unter seiner Kennung fuehrte.
        Kosmetikwerte mitKarte = Kosmetikwerte.VORGABE.mitPosten(List.of(
                new Kosmetikposten("kartenfarbe-forst", Kosmetikart.KARTENFARBE, 4L,
                        Map.of(), new Kosmetikposten.Kartenfarbe("#395948"))));
        assertTrue(Namensbild.aus(auswahl(Kosmetikart.KARTENFARBE, "kartenfarbe-forst"),
                mitKarte).leer());
        assertEquals(Optional.empty(), Namensbild.gezeigt(Kosmetikart.TITEL, null,
                Kosmetikwerte.VORGABE));
    }

    @Test
    @DisplayName("5 - ohne Auswahl, Werte oder Teil gibt es kein Bild")
    void ohneTeileKeinBild() {
        assertThrows(IllegalArgumentException.class,
                () -> Namensbild.aus(null, Kosmetikwerte.VORGABE));
        assertThrows(IllegalArgumentException.class, () -> Namensbild.aus(auswahl(), null));
        assertThrows(IllegalArgumentException.class, () -> new Namensbild(null,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()));
    }

    @Test
    @DisplayName("6 - Laufspur und Feuerwerk kommen mit ihrem Merkmal an, jedes an seinem Platz")
    void spurUndFeuerwerk() {
        // [K6] Das Merkmal ist, was die Wachen zeichnen. Die Erwartung steht als Literal da
        // und nicht aus den Werten geholt - ein vertauschter Teil (die Spur landet als
        // Feuerwerk) faellt nur so auf.
        Namensbild bild = Namensbild.aus(auswahl(
                Kosmetikart.LAUFSPUR, "laufspur-glut",
                Kosmetikart.FEUERWERK, "feuerwerk-goldstern"), Kosmetikwerte.VORGABE);

        assertEquals(Optional.of(new Kosmetikposten.Laufspur("dust", Optional.of("#ff7a1a"))),
                bild.merkmalDerSpur());
        assertEquals(Optional.of(new Kosmetikposten.Feuerwerk("star", List.of("#c6a15b"),
                List.of("#ffffff"), true, false)), bild.merkmalDesFeuerwerks());
        assertEquals("-", schluessel(bild.titel()));
        assertFalse(bild.leer(), "wer nur eine Spur traegt, traegt etwas");

        // DIE GEGENRICHTUNG: ohne Spur und Feuerwerk ist beides leer.
        Namensbild ohne = Namensbild.aus(auswahl(Kosmetikart.TITEL, "titel-wanderer"),
                Kosmetikwerte.VORGABE);
        assertEquals(Optional.empty(), ohne.merkmalDerSpur());
        assertEquals(Optional.empty(), ohne.merkmalDesFeuerwerks());
    }
}
