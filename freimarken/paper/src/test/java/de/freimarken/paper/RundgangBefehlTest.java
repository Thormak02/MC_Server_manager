package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Rundgang;
import de.freimarken.kern.Rundgangsverzeichnis;
import de.freimarken.kern.SpeicherRundgang;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /rundgang} - Stand, aus, an, neu - ueber den echten Befehlsbaum [05.12.2026].
 */
@DisplayName("Der Befehl /rundgang")
class RundgangBefehlTest {

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private World altfurt;
    private Rundgang rundgang;
    private Rundgangsprobe.Hand hand;
    private final List<Player> anwesend = new ArrayList<>();
    private final List<Component> annaLas = new ArrayList<>();
    private Spielerprobe anna;
    private Rundgangsfuehrung fuehrung;
    private Befehlsprobe probe;

    @BeforeEach
    void aufbauen() {
        altfurt = Serverprobe.welt("freimarken:altfurt");
        rundgang = Rundgangsprobe.rundgang(new SpeicherRundgang());
        hand = new Rundgangsprobe.Hand();
        anwesend.clear();
        annaLas.clear();
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1), RundgangBefehle.RECHT)
                .inWelt(altfurt).anOrt(new Location(altfurt, 2.5, -60, 0.5))
                .schreibtNach(annaLas);
        fuehrung = fuehrung(Fuehrungswerte.VORGABE);
        probe = befehle(rundgang, fuehrung);
    }

    private Rundgangsfuehrung fuehrung(Fuehrungswerte werte) {
        return new Rundgangsfuehrung(rundgang, Rundgangsprobe.wege(), werte, () -> anwesend,
                Rundgangsprobe.sprache(), hand, Logger.getLogger("RundgangBefehlTest"));
    }

    private static Befehlsprobe befehle(Rundgang welcher, Rundgangsfuehrung mit) {
        return new Befehlsprobe(List.of(new RundgangBefehle(welcher, mit,
                Rundgangsprobe.sprache(), Logger.getLogger("RundgangBefehlTest"))
                .rundgang()));
    }

    private List<String> gelesen() {
        List<String> text = annaLas.stream().map(Sprachprobe::nurText).toList();
        annaLas.clear();
        return text;
    }

    @Test
    @DisplayName("1 - in Altfurt: wie weit, wohin, und wie weit es noch ist")
    void standInAltfurt() throws CommandSyntaxException {
        anwesend.add(anna.spieler());

        assertEquals(1, probe.tippe("rundgang", anna));

        assertEquals(List.of(
                        "Dein Rundgang durch Altfurt - 0 von 3 Stationen",
                        "  Naechstes Ziel: Das Buergeramt (Station 1 von 3)",
                        "  Folge der Spur - noch 8 m."),
                gelesen());
    }

    @Test
    @DisplayName("2 - anderswo: die Spur wartet in Altfurt")
    void standAnderswo() throws CommandSyntaxException {
        rundgang.betreten(anna.kennung(), "buergeramt");

        probe.tippe("rundgang", anna);

        assertEquals(List.of(
                        "Dein Rundgang durch Altfurt - 1 von 3 Stationen",
                        "  Naechstes Ziel: Das Muenzhaus (Station 2 von 3)",
                        "  In Altfurt zeigt dir eine Spur den Weg."),
                gelesen());
    }

    @Test
    @DisplayName("3 - aus und an: gemerkt, und der Stand sagt, wie es wieder angeht")
    void ausUndAn() throws CommandSyntaxException {
        probe.tippe("rundgang aus", anna);
        assertEquals(List.of("Spur und Anzeige des Rundgangs sind aus. Wieder an:"
                + " /rundgang an"), gelesen());
        assertTrue(hand.aus.contains(anna.kennung()));

        probe.tippe("rundgang", anna);
        assertEquals("  Die Spur ist aus - /rundgang an schaltet sie wieder ein.",
                gelesen().get(2));

        probe.tippe("rundgang an", anna);
        assertEquals(List.of("Spur und Anzeige des Rundgangs sind an."), gelesen());
        assertTrue(hand.aus.isEmpty());
    }

    @Test
    @DisplayName("4 - fertig: der Stand sagt es, und neu beginnt von vorn")
    void fertigUndNeu() throws CommandSyntaxException {
        for (String station : List.of("buergeramt", "muenzhaus", "osttor")) {
            rundgang.betreten(anna.kennung(), station);
        }

        probe.tippe("rundgang", anna);
        assertEquals(List.of(
                        "Dein Rundgang durch Altfurt - 3 von 3 Stationen",
                        "  Du kennst Altfurt. Noch einmal mit Spur: /rundgang neu"),
                gelesen());

        probe.tippe("rundgang neu", anna);
        assertEquals(List.of("Der Rundgang beginnt von vorn. Erste Station: Das Buergeramt"
                + " - folge der Spur. Was du schon gesehen hast, bleibt fuer deinen Rang"
                + " gezaehlt."), gelesen());
        assertTrue(rundgang.abgeschlossen(anna.kennung()), "neu nimmt nichts zurueck");

        probe.tippe("rundgang", anna);
        assertEquals("Dein Rundgang durch Altfurt - 0 von 3 Stationen", gelesen().get(0));
    }

    @Test
    @DisplayName("5 - an, wenn alles gesehen ist: der Hinweis auf neu")
    void anOhneZiel() throws CommandSyntaxException {
        for (String station : List.of("buergeramt", "muenzhaus", "osttor")) {
            rundgang.betreten(anna.kennung(), station);
        }

        probe.tippe("rundgang an", anna);

        assertEquals(List.of("Spur und Anzeige des Rundgangs sind an.",
                "  Du kennst Altfurt. Noch einmal mit Spur: /rundgang neu"), gelesen());
    }

    @Test
    @DisplayName("6 - Konsole, kein Rundgang und eine abgeschaltete Spur")
    void sonderfaelle() throws CommandSyntaxException {
        probe.tippeAufDerKonsole("rundgang");
        assertEquals(1, probe.konsoleBild().size());
        assertTrue(probe.konsoleBild().getFirst().contains("auf der Konsole gibt es keinen"),
                probe.konsoleBild().toString());

        var leer = new Rundgang(new SpeicherRundgang(), Rundgangsverzeichnis.ohneStationen(),
                Rundgangsprobe.UHR);
        befehle(leer, new Rundgangsfuehrung(leer, java.util.Map.of(), Fuehrungswerte.VORGABE,
                () -> anwesend, Rundgangsprobe.sprache(), hand, Logger.getLogger("x")))
                .tippe("rundgang", anna);
        assertEquals(List.of("In Altfurt gibt es noch keinen Rundgang."), gelesen());

        var abgeschaltet = befehle(rundgang, fuehrung(new Fuehrungswerte(false,
                Fuehrungswerte.VORGABE.spur(), 10, 8, 0.3, 24)));
        abgeschaltet.tippe("rundgang aus", anna);
        assertEquals(List.of("Die Spur des Rundgangs laeuft gerade nicht. Deinen Stand"
                + " zeigt /rundgang."), gelesen());
        // Der Stand nennt dann nur Fortschritt und Ziel - kein "Folge der Spur".
        abgeschaltet.tippe("rundgang", anna);
        assertEquals(2, gelesen().size());
    }

    @Test
    @DisplayName("8 - neu ohne laufende Spur verspricht keine: an: false und ohne Welt")
    void neuOhneSpur() throws CommandSyntaxException {
        var abgeschaltet = befehle(rundgang, fuehrung(new Fuehrungswerte(false,
                Fuehrungswerte.VORGABE.spur(), 10, 8, 0.3, 24)));
        abgeschaltet.tippe("rundgang neu", anna);
        assertEquals(List.of("Die Spur des Rundgangs laeuft gerade nicht. Deinen Stand"
                + " zeigt /rundgang."), gelesen());
        assertTrue(hand.runden.isEmpty(), "ohne Spur beginnt keine Runde");

        // Die Welt ist nicht geladen - dieselbe Antwort, kein "folge der Spur".
        var ohneWelt = befehle(rundgang, new Rundgangsfuehrung(rundgang,
                Rundgangsprobe.wege(), Fuehrungswerte.VORGABE, null, Rundgangsprobe.sprache(),
                hand, Logger.getLogger("RundgangBefehlTest")));
        ohneWelt.tippe("rundgang neu", anna);
        assertEquals(List.of("Die Spur des Rundgangs laeuft gerade nicht. Deinen Stand"
                + " zeigt /rundgang."), gelesen());
        assertTrue(hand.runden.isEmpty());
    }

    @Test
    @DisplayName("9 - fertig ohne laufende Spur verspricht kein /rundgang neu")
    void fertigOhneSpur() throws CommandSyntaxException {
        for (String station : List.of("buergeramt", "muenzhaus", "osttor")) {
            rundgang.betreten(anna.kennung(), station);
        }
        var abgeschaltet = befehle(rundgang, fuehrung(new Fuehrungswerte(false,
                Fuehrungswerte.VORGABE.spur(), 10, 8, 0.3, 24)));

        abgeschaltet.tippe("rundgang", anna);

        // neu antwortete hier "laeuft gerade nicht" - der Hinweis waere eine leere Zusage.
        assertEquals(List.of(
                        "Dein Rundgang durch Altfurt - 3 von 3 Stationen",
                        "  Du kennst Altfurt."),
                gelesen());

        // Selbst ausgeschaltet bleibt der Hinweis: neu schaltet die Spur wieder an.
        probe.tippe("rundgang aus", anna);
        gelesen();
        probe.tippe("rundgang", anna);
        assertEquals("  Du kennst Altfurt. Noch einmal mit Spur: /rundgang neu",
                gelesen().get(1));
    }

    @Test
    @DisplayName("7 - ohne das Recht ist der Befehl nicht da")
    void ohneRecht() {
        var ohne = new Spielerprobe("Otto", Spielerprobe.kennungAus(9)).inWelt(altfurt);

        assertThrows(CommandSyntaxException.class, () -> probe.tippe("rundgang", ohne));
        assertThrows(CommandSyntaxException.class, () -> probe.tippe("rundgang neu", ohne));
    }
}
