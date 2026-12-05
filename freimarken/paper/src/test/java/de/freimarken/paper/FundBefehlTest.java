package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Fundbuch;
import de.freimarken.kern.Fundstelle;
import de.freimarken.kern.Fundverzeichnis;
import de.freimarken.kern.Fundwerte;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherFunde;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.Speicherzug;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /funde} durch den echten Befehlsbaum - der eigene Stand, die Liste und das
 * Zuruecksetzen.
 *
 * <p>Die teuerste Zusage: <b>Der eigene Stand verraet keinen Ort und keinen Titel.</b> Die
 * Liste tut es - und darum gehoert sie nur dem, der {@code freimarken.funde.verwalten}
 * hat.
 */
@DisplayName("/funde")
class FundBefehlTest {

    private static final Clock UHR = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"),
            ZoneOffset.UTC);

    private static final Fundstelle EI = new Fundstelle("brunnenei", Fundstelle.Art.KLICK,
            Fundstelle.Stufe.LEICHT, Fundstelle.Bereich.STADT,
            new Quader(23, -57, 0, 23, -57, 0), "Ein Ei im Brunnen");

    private static final Fundstelle GLOCKE = new Fundstelle("glocke", Fundstelle.Art.KLICK,
            Fundstelle.Stufe.MITTEL, Fundstelle.Bereich.UMLAND,
            new Quader(-100, -40, 200, -100, -40, 200), "Die stille Glocke");

    private static final Fundstelle TURM = new Fundstelle("kirchturm", Fundstelle.Art.ORT,
            Fundstelle.Stufe.SCHWER, Fundstelle.Bereich.STADT,
            new Quader(55, 60, -60, 61, 66, -54), "Ueber den Daechern");

    private static final UUID BERT = Spielerprobe.kennungAus(2);

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private Fundbuch buch;
    private Spielerprobe anna;
    private Spielerprobe teamler;
    private Befehlsprobe probe;
    private final List<Component> annaLas = new ArrayList<>();
    private final List<Component> teamlerLas = new ArrayList<>();

    @BeforeEach
    void aufbauen() {
        buch = new Fundbuch(new SpeicherFunde(), Fundverzeichnis.ausStellen(
                List.of(EI, GLOCKE, TURM)), Fundwerte.VORGABE, new SpeicherKasse(0L),
                new SpeicherKosmetik(), () -> Kosmetikwerte.VORGABE, new Speicherzug(), UHR);
        annaLas.clear();
        teamlerLas.clear();
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1), FundBefehle.RECHT)
                .schreibtNach(annaLas);
        teamler = new Spielerprobe("Tea", Spielerprobe.kennungAus(3), FundBefehle.RECHT,
                FundBefehle.RECHT_VERWALTEN).schreibtNach(teamlerLas);
        probe = befehle(buch);
    }

    private Befehlsprobe befehle(Fundbuch welches) {
        return new Befehlsprobe(List.of(new FundBefehle(welches,
                Sprachprobe.spracheAusDemJar(),
                name -> name.equalsIgnoreCase("Bert") ? BERT : null,
                Logger.getLogger("FundBefehlTest")).funde()));
    }

    private static List<String> text(List<Component> zeilen) {
        return zeilen.stream().map(Sprachprobe::nurText).toList();
    }

    @Test
    @DisplayName("1 - der eigene Stand: Zahlen je Stufe und Bereich, kein Ort und kein Titel")
    void eigenerStand() throws CommandSyntaxException {
        buch.finde(anna.kennung(), "brunnenei");
        buch.finde(anna.kennung(), "kirchturm");

        assertEquals(1, probe.tippe("funde", anna));

        assertEquals(List.of(
                "Deine Fundstuecke - 2 von 3 gefunden",
                "  leicht: 1 von 1",
                "  mittel: 0 von 1",
                "  schwer: 1 von 1",
                "  Stadt: 2 von 2",
                "  Umland: 0 von 1",
                "Wo sie liegen, verraet hier niemand - halte in Altfurt die Augen offen."),
                text(annaLas));
    }

    @Test
    @DisplayName("2 - ohne Stellen sagt /funde es, auf der Konsole gibt es keinen Stand")
    void keineUndKonsole() throws CommandSyntaxException {
        Befehlsprobe leer = befehle(new Fundbuch(new SpeicherFunde(),
                Fundverzeichnis.ohneStellen(), Fundwerte.VORGABE, new SpeicherKasse(0L),
                new SpeicherKosmetik(), () -> Kosmetikwerte.VORGABE, new Speicherzug(), UHR));

        leer.tippe("funde", anna);
        probe.tippeAufDerKonsole("funde");

        assertEquals(List.of("In Altfurt ist noch kein Fundstueck versteckt."), text(annaLas));
        assertEquals(1, probe.konsoleBild().size(), probe.konsoleBild().toString());
        assertEquals(true, probe.konsoleBild().getFirst().contains("/funde liste"),
                probe.konsoleBild().toString());
    }

    @Test
    @DisplayName("3 - Liste und Zuruecksetzen sind ohne das Recht nicht einmal da")
    void ohneRechtVerborgen() {
        assertThrows(CommandSyntaxException.class, () -> probe.tippe("funde liste", anna));
        assertThrows(CommandSyntaxException.class,
                () -> probe.tippe("funde zuruecksetzen Bert", anna));
        assertEquals(List.of(), text(annaLas));
    }

    @Test
    @DisplayName("4 - die Liste nennt jede Stelle mit Ort, und ob der Fragende sie hat")
    void liste() throws CommandSyntaxException {
        buch.finde(teamler.kennung(), "glocke");

        probe.tippe("funde liste", teamler);

        assertEquals(List.of(
                "Alle Fundstuecke (3)",
                "  brunnenei Ein Ei im Brunnen - Klick, leicht, Stadt - 23 -57 0 - offen",
                "  glocke Die stille Glocke - Klick, mittel, Umland - -100 -40 200 - gefunden",
                "  kirchturm Ueber den Daechern - Ort, schwer, Stadt - 55/60/-60 bis 61/66/-54"
                        + " - offen"), text(teamlerLas));
    }

    @Test
    @DisplayName("5 - auf der Konsole steht die Liste ohne gefunden oder offen")
    void listeAufDerKonsole() throws CommandSyntaxException {
        probe.tippeAufDerKonsole("funde liste");

        assertEquals(4, probe.konsoleBild().size(), probe.konsoleBild().toString());
        assertEquals(false, String.join("\n", probe.konsoleBild()).contains("offen"),
                probe.konsoleBild().toString());
    }

    @Test
    @DisplayName("6 - zuruecksetzen: ohne Namen, unbekannt, nichts da und erledigt")
    void zuruecksetzen() throws CommandSyntaxException {
        buch.finde(BERT, "brunnenei");
        buch.finde(BERT, "glocke");

        probe.tippe("funde zuruecksetzen", teamler);
        probe.tippe("funde zuruecksetzen Niemand", teamler);
        probe.tippe("funde zuruecksetzen Bert", teamler);
        probe.tippe("funde zuruecksetzen Bert", teamler);

        assertEquals(List.of(
                "Wessen Fundstuecke? Hinter /funde zuruecksetzen gehoert der Name des Spielers.",
                "Einen Spieler Niemand kennt dieser Server nicht.",
                "Die Fundstuecke von Bert sind zurueckgesetzt (2 Eintraege).",
                "Findet er sie wieder, gibt es die Belohnung erneut - Kosmetik, die er schon"
                        + " hat, bleibt.",
                "Bert hat noch kein Fundstueck gefunden - es gibt nichts zurueckzusetzen."),
                text(teamlerLas));
        assertEquals(Fundbuch.Bescheid.NEU, buch.finde(BERT, "brunnenei").bescheid(),
                "nach dem Zuruecksetzen ist ein Fund wieder neu");
    }
}
