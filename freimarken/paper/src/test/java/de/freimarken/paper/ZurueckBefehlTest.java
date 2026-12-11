package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /zurueck} GETIPPT - der kuerzeste Befehl des Projekts, mit zwei Lagen.
 *
 * <p>Eine Sendestelle, ein Satz, und trotzdem drei Dinge, die eine Tafel nicht sieht: das
 * doppelte {@code requires} (Spieler UND {@code freimarken.zurueck}), die Weiche zwischen
 * "kein Ort gemerkt" und der Reise, und dass der gemerkte Ort ueberhaupt gelesen wird.
 *
 * <p><b>Die Reise bleibt aussen vor, und hier faellt die Grenze mit dem Zweig zusammen:</b>
 * Mit einem gemerkten Ort geht es sofort in {@code Reise.fuehre(Player, Location, String)},
 * und das fragt als ERSTES die Aufwaermzeit. Die braucht eine {@code JavaPlugin}-Instanz.
 * Geprueft ist darum die Absage - und, als Gegenstueck, dass mit einem gemerkten Ort eben
 * NICHT die Absage kommt. Zwei Lagen, eine davon bis zum Ende, die andere bis zur Schwelle.
 */
class ZurueckBefehlTest {

    /**
     * Eine Zutrittsfrage, die JEDE Welt offenlaesst.
     *
     * <p>Hereingegeben und nicht weggelassen: Diese Proben tippen Warpziele und
     * Rueckwege an. Stuende hier die ECHTE Regel, pruefte eine rote Zeile kuenftig
     * den Zutritt statt des Warps - und niemand saehe, welche der zwei Sachen
     * kaputt ist. Dass der Riegel GREIFT, haelt {@code ZutrittsregelTest} und
     * {@code ReiseZutrittTest}.
     */
    private static final Reise.Zutritt ALLES_OFFEN =
            (wer, welt) -> java.util.Optional.empty();

    private static final String WELT = "minecraft:marktstadt";

    private World welt;
    private Rueckweg rueckweg;
    /** Die Zutrittsfrage dieser Probe - je Probe neu ALLES_OFFEN [35j-5]. */
    private Reise.Zutritt zutritt;
    private Befehlsprobe baum;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        welt = Serverprobe.welt(WELT);
        rueckweg = new Rueckweg();
        zutritt = ALLES_OFFEN;
        // [35j-5] Eine echte Aufwaermzeit: null nimmt die Reise nicht mehr an.
        Reise reise = new Reise(Logger.getLogger("ZurueckBefehlTest"), rueckweg,
                new Aufwaermzeit(null, Sprachprobe.spracheAusDemJar()),
                Sprachprobe.spracheAusDemJar(), (wer, w) -> zutritt.absage(wer, w));
        RueckwegBefehle befehle = new RueckwegBefehle(rueckweg, reise,
                Sprachprobe.spracheAusDemJar());
        baum = new Befehlsprobe(List.of(befehle.zurueck()));
    }

    private Spielerprobe heimkehrer(int zahl) {
        return new Spielerprobe("Cara", Spielerprobe.kennungAus(zahl),
                RueckwegBefehle.RECHT_ZURUECK).inWelt(welt);
    }

    @Test
    @DisplayName("42 - ohne gemerkten Ort sagt /zurueck es dem Spieler")
    void ohneGemerktenOrtKommtDieAbsage() throws CommandSyntaxException {
        Spielerprobe spieler = heimkehrer(91);

        assertEquals(1, baum.tippe("zurueck", spieler));

        // Aus dem ROTEN Lauf, und gegengelesen gegen die Tafel von BildGleichTest,
        // die denselben Satz ueber den Schluessel holt statt ueber den Befehl.
        assertEquals(List.of("&#a5b4bfEs ist kein Ort gemerkt - du bist noch nirgends"
                + " gewesen, wohin es zurueckgeht."), spieler.chatBild());
    }

    @Test
    @DisplayName("42b - mit gemerktem Ort kommt die Absage NICHT, sondern die Reise")
    void mitGemerktemOrtGehtEsInDieReise() {
        Spielerprobe spieler = heimkehrer(92);
        rueckweg.merken(spieler.kennung(), new Location(welt, 10, 70, 20));

        // Das Gegenstueck zu 42, und es ist die haertere Haelfte: Liest der Zweig den
        // gemerkten Ort NICHT, kaeme hier wieder die Absage - und keine Zahltafel saehe
        // es, weil die eine Sendestelle unveraendert dasteht.
        //
        // Beobachtet wird der Weg an seiner Schwelle: Reise.fuehre fragt nach der
        // Aufwaermzeit die Zutrittsfrage, und die wirft hier mit Absicht [35j-5, vorher
        // eine fehlende Aufwaermzeit]. Der Wurf IST der Beleg, dass der Zweig in die
        // Reise gegangen ist statt abzusagen.
        zutritt = (wer, w) -> {
            throw new IllegalStateException("in der Reise");
        };
        IllegalStateException wurf = assertThrows(IllegalStateException.class,
                () -> baum.tippe("zurueck", spieler));
        assertEquals("in der Reise", wurf.getMessage());
        assertEquals(List.of(), spieler.chatBild(),
                "und zwar OHNE dem Spieler vorher abzusagen");
    }

    @Test
    @DisplayName("42c - ohne freimarken.zurueck gibt es den Befehl nicht")
    void ohneRechtGibtEsDenBefehlNicht() {
        Spielerprobe ohneRecht = new Spielerprobe("Dora", Spielerprobe.kennungAus(93))
                .inWelt(welt);

        assertThrows(CommandSyntaxException.class, () -> baum.tippe("zurueck", ohneRecht));
        assertEquals(List.of(), ohneRecht.chatBild());
    }

    @Test
    @DisplayName("42d - die Konsole hat keinen Ort, an den sie zurueckkehren koennte")
    void dieKonsoleKehrtNichtZurueck() {
        assertThrows(CommandSyntaxException.class,
                () -> baum.tippeAufDerKonsole("zurueck"));
    }

    @Test
    @DisplayName("35j-5 - ohne Aufwaermzeit nimmt die Reise schon den Bau nicht an")
    void ohneAufwaermzeitKeineReise() {
        // Vorher: angenommen, und jeder reisende Zweig warf erst in fuehre.
        assertThrows(IllegalArgumentException.class, () -> new Reise(
                Logger.getLogger("ZurueckBefehlTest"), new Rueckweg(), null,
                Sprachprobe.spracheAusDemJar(), ALLES_OFFEN));
    }
}
