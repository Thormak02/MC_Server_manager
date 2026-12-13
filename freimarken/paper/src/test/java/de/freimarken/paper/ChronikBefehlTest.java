package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Chronikablage;
import de.freimarken.kern.Chronikart;
import de.freimarken.kern.Chronikzeile;
import de.freimarken.kern.SpeicherChronik;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Terminwerte;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zugattrappe;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("/freimarken chronik getippt")
class ChronikBefehlTest {

    /** In Berlin schon der 4.12. */
    private static final Instant NACHTS = Instant.parse("2026-12-03T23:30:00Z");

    private final Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(921));
    private final Spielerprobe team = new Spielerprobe("Tea", Spielerprobe.kennungAus(922),
            "freimarken.verwalten");
    private final SpeicherChronik ablage = new SpeicherChronik();
    private final Zugattrappe stoerung = new Zugattrappe(new Speicherzug());
    private final Befehlsprobe befehl;

    ChronikBefehlTest() {
        Logger stumm = Logger.getAnonymousLogger();
        stumm.setUseParentHandlers(false);
        befehl = new Befehlsprobe(List.of(new ChronikBefehle(
                stoerung.um(Chronikablage.class, "chronik", ablage), new Wirtschaftsstand(
                        Wirtschaftswerte.VORGABE.mitKalender(
                                new Terminwerte(List.of(), 60, 50, 2, 0L))),
                Sprachprobe.spracheAusDemJar(), wer -> "Anna", stumm).chronik().build()));
    }

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    private void merke(Chronikart art, String bezug, int stunden, String name, UUID spieler) {
        ablage.merke(new Chronikzeile(Chronikzeile.KEINE_NUMMER, art, bezug,
                NACHTS.plusSeconds(stunden * 3_600L), name, null, spieler,
                spieler == null ? null : 70L, false));
    }

    private void dreiZeilen() {
        merke(Chronikart.STADT_GEGRUENDET, "k", 0, "lindau", null);
        merke(Chronikart.ANGELSIEGER, "2026-12-03", 1, "", anna.kennung());
        merke(Chronikart.STADT_AUFGELOEST, "k", 24, "lindau", null);
    }

    private List<String> tippe(String text) throws CommandSyntaxException {
        team.vergessen();
        befehl.tippe(text, team);
        return team.chatBild().stream().map(zeile -> zeile.replaceAll("&#[0-9a-f]{6}", ""))
                .toList();
    }

    @Test
    @DisplayName("Das Neueste zuerst, seitenweise, mit dem Tag in zeit.zone")
    void liste() throws CommandSyntaxException {
        assertEquals(List.of("In der Chronik steht noch nichts."), tippe("chronik"));
        dreiZeilen();

        String fuss = "Blaettern mit /freimarken chronik 2 - eine Zeile entfernen mit"
                + " /freimarken chronik entfernen ";
        List<String> erste = List.of("Chronik Seite 1 von 2",
                "  05.12.2026  Stadt aufgeloest: lindau  (Nr. 3)",
                "  04.12.2026  Sieger im Angeln: Anna  (Nr. 2)", fuss + "3");
        assertEquals(erste, tippe("chronik"));
        assertEquals(erste, tippe("chronik entfernen"));
        List<String> letzte = List.of("Chronik Seite 2 von 2",
                "  04.12.2026  Stadt gegruendet: lindau  (Nr. 1)", fuss + "1");
        assertEquals(letzte, tippe("chronik 2"));
        assertEquals(letzte, tippe("chronik 99"));
    }

    @Test
    @DisplayName("47y Ein besiegter Gegner: der Gegner im Wort, der Bezwinger als Name, ohne Kennung kein Gegner als Name")
    void gegnerSieg() throws CommandSyntaxException {
        ablage.merke(new Chronikzeile(Chronikzeile.KEINE_NUMMER, Chronikart.GEGNER_SIEG, "k1",
                NACHTS, "Hirschkoenig (Hochwald)", "hochwald", anna.kennung(), null, false));
        ablage.merke(new Chronikzeile(Chronikzeile.KEINE_NUMMER, Chronikart.GEGNER_SIEG, "k2",
                NACHTS, "Vogt (Vogtei)", "vogtei", null, null, false));
        List<String> bild = tippe("chronik");
        assertTrue(bild.contains("  04.12.2026  Hirschkoenig (Hochwald) bezwungen: Anna  (Nr. 1)"),
                bild.toString());
        assertTrue(bild.contains("  04.12.2026  Vogt (Vogtei) bezwungen:   (Nr. 2)"),
                bild.toString());
    }

    @Test
    @DisplayName("Entfernen nimmt den Namen ueberall weg, auch aus der Schwesterzeile")
    void entfernen() throws CommandSyntaxException {
        dreiZeilen();

        assertEquals(List.of("Zeile Nr. 3 ist aus der Chronik entfernt."),
                tippe("chronik entfernen 3"));
        assertEquals(List.of("", "", ""),
                ablage.alle().stream().map(Chronikzeile::name).toList());
        assertEquals(List.of(true, false, true),
                ablage.alle().stream().map(Chronikzeile::verborgen).toList());
        assertEquals(List.of("Eine Zeile Nr. 9 gibt es in der Chronik nicht."),
                tippe("chronik entfernen 9"));
    }

    @Test
    @DisplayName("Ohne das Recht zu verwalten gibt es den Zweig nicht")
    void ohneRecht() {
        dreiZeilen();

        Assertions.assertThrows(CommandSyntaxException.class,
                () -> befehl.tippe("chronik entfernen 3", anna));
        assertTrue(ablage.alle().stream().noneMatch(Chronikzeile::verborgen));
    }

    @Test
    @DisplayName("Schweigt die Datenbank, sagt der Befehl es")
    void gestoert() throws CommandSyntaxException {
        dreiZeilen();
        stoerung.neu();
        stoerung.wirftNach(1, new IllegalStateException("keine Verbindung"));

        assertEquals(List.of("Die Chronik antwortet gerade nicht - versuch es gleich noch"
                + " einmal."), tippe("chronik entfernen 3"));
    }
}
