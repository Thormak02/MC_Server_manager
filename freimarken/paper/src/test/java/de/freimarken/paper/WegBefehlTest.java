package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Rundgang;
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

/** {@code /weg} - Liste, Ziel, aus - ueber den echten Befehlsbaum [06.12.2026]. */
@DisplayName("Der Befehl /weg")
class WegBefehlTest {

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private World altfurt;
    private final List<Player> anwesend = new ArrayList<>();
    private final List<Component> annaLas = new ArrayList<>();
    private Spielerprobe anna;
    private Wegfuehrung weg;
    private Befehlsprobe probe;

    @BeforeEach
    void aufbauen() {
        altfurt = Serverprobe.welt("freimarken:altfurt");
        Rundgang rundgang = Rundgangsprobe.rundgang(new SpeicherRundgang());
        var hand = new Rundgangsprobe.Hand();
        anwesend.clear();
        annaLas.clear();
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1), WegBefehle.RECHT)
                .inWelt(altfurt).anOrt(new Location(altfurt, 2.5, -60, 0.5))
                .schreibtNach(annaLas);
        anwesend.add(anna.spieler());
        var rundgangsfuehrung = new Rundgangsfuehrung(rundgang, Rundgangsprobe.wege(),
                Fuehrungswerte.VORGABE, () -> anwesend, Rundgangsprobe.sprache(), hand,
                Logger.getLogger("WegBefehlTest"));
        weg = new Wegfuehrung(WegProbe.ziele(), Fuehrungswerte.VORGABE, () -> anwesend,
                WegProbe.sprache(), hand, rundgangsfuehrung, Logger.getLogger("WegBefehlTest"));
        probe = new Befehlsprobe(List.of(new WegBefehle(weg, WegProbe.sprache()).weg()));
    }

    private List<String> gelesen() {
        List<String> text = annaLas.stream().map(Sprachprobe::nurText).toList();
        annaLas.clear();
        return text;
    }

    @Test
    @DisplayName("1 - /weg listet die Ziele mit ihrem Schluessel")
    void liste() throws CommandSyntaxException {
        assertEquals(1, probe.tippe("weg", anna));

        assertEquals(List.of("Wohin willst du?",
                "  /weg kornmark - Kornmark",
                "  /weg markt - Markt",
                "Eine Spur zeigt dir den Weg, nur dir. Beenden: /weg aus"), gelesen());
    }

    @Test
    @DisplayName("2 - /weg ziel startet die Spur, /weg aus beendet sie")
    void startUndAus() throws CommandSyntaxException {
        probe.tippe("weg kornmark", anna);
        assertEquals(List.of("Die Spur zu Kornmark beginnt. Beenden: /weg aus"), gelesen());
        assertTrue(weg.geht(anna.spieler()));

        probe.tippe("weg aus", anna);
        assertEquals(List.of("Die Spur ist aus."), gelesen());

        probe.tippe("weg aus", anna);
        assertEquals(List.of("Gerade zeigt dir keine Spur den Weg."), gelesen());
    }

    @Test
    @DisplayName("3 - ein unbekanntes Ziel, und eine andere Welt")
    void absagen() throws CommandSyntaxException {
        probe.tippe("weg mond", anna);
        assertEquals(List.of("Dieses Ziel kenne ich nicht: mond. Alle Ziele zeigt /weg."),
                gelesen());

        anwesend.clear();
        probe.tippe("weg markt", anna);
        assertEquals(List.of("Die Spur gibt es nur in Altfurt."), gelesen());
    }

    @Test
    @DisplayName("4 - Tab-Ergaenzung: die Ziele und aus, nach dem Anfang gefiltert")
    void vorschlaege() {
        assertEquals(List.of("aus", "kornmark", "markt"),
                probe.vorschlaege("weg ", anna).stream().sorted().toList());
        assertEquals(List.of("kornmark"), probe.vorschlaege("weg ko", anna));
    }

    @Test
    @DisplayName("5 - ohne Recht ist der Befehl verborgen, die Konsole hat keine Spur")
    void recht() throws CommandSyntaxException {
        var ohne = new Spielerprobe("Ben", Spielerprobe.kennungAus(2)).inWelt(altfurt);
        org.junit.jupiter.api.Assertions.assertThrows(CommandSyntaxException.class,
                () -> probe.tippe("weg", ohne));

        probe.tippeAufDerKonsole("weg");
        assertTrue(probe.konsoleBild().get(0).endsWith("/weg zeigt die Spur eines Spielers"
                + " - auf der Konsole gibt es keine."), probe.konsoleBild().toString());
    }
}
