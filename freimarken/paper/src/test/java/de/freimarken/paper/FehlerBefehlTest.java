package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.FehlerNutzlast;
import de.freimarken.kern.Fehlerbericht;
import de.freimarken.kern.Fehlerbuch;
import de.freimarken.kern.Fehlerstand;
import de.freimarken.kern.Meldewerte;
import de.freimarken.kern.SpeicherFehlerberichte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** {@code /bugreport} getippt, und der Rueckweg der Antwort [27.12.2026]. */
@DisplayName("/bugreport und seine Antwort")
class FehlerBefehlTest {

    private static final UUID ANNA = Spielerprobe.kennungAus(12901);

    private final SpeicherFehlerberichte ablage = new SpeicherFehlerberichte();
    private final Logger stumm = Logger.getAnonymousLogger();
    private Instant jetzt = Instant.parse("2026-12-27T12:00:00Z");
    private Sprache sprache = Sprachprobe.spracheAusDemJar();
    private final Spielerprobe anna = new Spielerprobe("Anna", ANNA, FehlerBefehle.RECHT);
    private final Spielerprobe chef = new Spielerprobe("Chef", Spielerprobe.kennungAus(12902),
            MeldungBefehle.RECHT);
    private boolean annaDa = true;

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    private void tippe(String eingabe) throws CommandSyntaxException {
        new Befehlsprobe(List.of(new FehlerBefehle(
                new Fehlerbuch(ablage, () -> Meldewerte.VORGABE), sprache,
                spieler -> new MeldeBefehle.Ort("altfurt", 10, -60, -20),
                spieler -> "Freimarken 1, Modus survival",
                () -> List.of(chef.spieler()), () -> jetzt, stumm).bugreport()))
                .tippe(eingabe, anna);
    }

    private Fehlerbote bote() {
        return new Fehlerbote(ablage, sprache,
                wer -> annaDa && ANNA.equals(wer) ? anna.spieler() : null, () -> jetzt, stumm);
    }

    private String konsole(long nummer, String spieler, String nutzlast) {
        List<String> zeilen = new ArrayList<>();
        bote().nimm(new Audience() {
            @Override
            public void sendMessage(Component zeile) {
                zeilen.add(PlainTextComponentSerializer.plainText().serialize(zeile));
            }
        }, nummer, spieler, nutzlast);
        assertEquals(1, zeilen.size(), zeilen.toString());
        return zeilen.get(0);
    }

    private static String nutzlast(Fehlerstand stand, String antwort) {
        return new FehlerNutzlast(stand, antwort).schreibe();
    }

    @Test
    @DisplayName("1 - der Bericht haelt Text, Ort und Umgebung fest; das Team liest eine Ansage")
    void anlegen() throws CommandSyntaxException {
        tippe("bugreport Der Shop am Tor nimmt kein Eisen");

        Fehlerbericht einer = ablage.vonSpieler(ANNA, 1).get(0);
        assertEquals("Der Shop am Tor nimmt kein Eisen", einer.text());
        assertEquals("altfurt 10/-60/-20", einer.welt() + " " + einer.x() + "/" + einer.y()
                + "/" + einer.z());
        assertEquals("Freimarken 1, Modus survival", einer.umgebung());
        assertTrue(anna.chatBild().get(0).contains("Nummer 1"), anna.chatBild().toString());
        assertEquals(1, chef.chatBild().size());
        assertTrue(chef.chatBild().get(0).contains("kein Eisen"), chef.chatBild().toString());
    }

    @Test
    @DisplayName("2 - ein leerer Ansagesatz schweigt, der Bericht entsteht trotzdem")
    void leereAnsage() throws CommandSyntaxException {
        sprache = Sprachprobe.mitZeilen(Map.of(FehlerSatz.ANSAGE.pfad(), ""));
        tippe("bugreport Der Shop am Tor klemmt");

        assertEquals(List.of(), chef.chatBild());
        assertEquals(1, ablage.offeneVon(ANNA));
    }

    @Test
    @DisplayName("3 - Absagen legen nichts an; ohne Text steht die eigene Liste da")
    void absagenUndListe() throws CommandSyntaxException {
        tippe("bugreport kaputt");
        assertEquals(0, ablage.offeneVon(ANNA));
        assertTrue(anna.chatBild().get(0).contains("10 bis 256"), anna.chatBild().toString());

        tippe("bugreport Der Shop am Tor klemmt");
        tippe("bugreport Der Shop am Tor klemmt");
        assertEquals(1, ablage.offeneVon(ANNA));
        assertTrue(anna.chatBild().getLast().contains("60 Sekunden"),
                anna.chatBild().toString());

        ablage.setze(1L, ANNA, Fehlerstand.IN_ARBEIT, "", true, jetzt);
        tippe("bugreport");
        assertTrue(anna.chatBild().getLast().contains("1 - in Arbeit"),
                anna.chatBild().toString());
    }

    @Test
    @DisplayName("4 - die Antwort kommt sofort und genau einmal")
    void sofort() throws CommandSyntaxException {
        tippe("bugreport Der Shop am Tor klemmt");
        int vorher = anna.chatBild().size();

        assertEquals("bugreport 1: gesetzt auf BEHOBEN.",
                konsole(1L, ANNA.toString(), nutzlast(Fehlerstand.BEHOBEN, "Tor <red>neu")));
        List<String> neu = anna.chatBild().subList(vorher, anna.chatBild().size());
        assertEquals(2, neu.size(), neu.toString());
        assertTrue(neu.get(0).contains("behoben"), neu.toString());
        // Der Text des Teams ist Text und kein Farbtag.
        assertTrue(neu.get(1).contains("Tor <red>neu"), neu.toString());

        assertEquals("bugreport 1: schon da - nichts geaendert.",
                konsole(1L, ANNA.toString(), nutzlast(Fehlerstand.BEHOBEN, "Tor <red>neu")));
        bote().liefere(anna.spieler());
        assertEquals(vorher + 2, anna.chatBild().size());
    }

    @Test
    @DisplayName("5 - wer nicht da ist, liest sie beim Betreten; nur \"in Arbeit\" schweigt")
    void beimBetreten() throws CommandSyntaxException {
        tippe("bugreport Der Shop am Tor klemmt");
        int vorher = anna.chatBild().size();
        annaDa = false;
        konsole(1L, ANNA.toString(), nutzlast(Fehlerstand.IN_ARBEIT, ""));
        bote().liefere(anna.spieler());
        assertEquals(vorher, anna.chatBild().size());

        konsole(1L, ANNA.toString(), nutzlast(Fehlerstand.KEIN_FEHLER, ""));
        assertEquals(vorher, anna.chatBild().size());
        bote().liefere(anna.spieler());
        assertEquals(vorher + 1, anna.chatBild().size());
        assertTrue(anna.chatBild().getLast().contains("kein Fehler"),
                anna.chatBild().toString());
    }

    @Test
    @DisplayName("6 - Unfug an der Konsole aendert nichts")
    void unfug() throws CommandSyntaxException {
        tippe("bugreport Der Shop am Tor klemmt");
        String heil = nutzlast(Fehlerstand.BEHOBEN, "");

        assertTrue(konsole(1L, "Anna", heil).contains("abgewiesen"));
        assertTrue(konsole(1L, ANNA.toString(), "###").contains("abgewiesen"));
        assertTrue(konsole(9L, ANNA.toString(), heil).contains("gibt es fuer diesen"));
        assertTrue(konsole(1L, Spielerprobe.kennungAus(5).toString(), heil)
                .contains("gibt es fuer diesen"));
        assertEquals(Fehlerstand.OFFEN, ablage.vonSpieler(ANNA, 1).get(0).stand());
    }
}
