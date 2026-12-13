package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsangabe;
import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Berufswerte;
import de.freimarken.kern.SpeicherBerufe;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Proben der Bahn P44 [12.12.2026]: die eigene Wurzel {@code /fertigkeiten} und der
 * Anzeigename bei {@code /wolke heim}.
 */
class FertigkeitenBefehlP44Test {

    private static final Instant MITTAGS = Instant.parse("2026-12-12T12:00:00Z");

    private static final Berufsverzeichnis VERZEICHNIS = Berufsverzeichnis.ausAngaben(
            List.of(new Berufsangabe("bergmann", null),
                    new Berufsangabe("bauer", null)));

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @Test
    @DisplayName("44p-1 - /fertigkeiten antwortet wie /beruf fertigkeiten, am selben Exemplar")
    void fertigkeitenWieBeruf() throws Exception {
        BerufeBefehle b = new BerufeBefehle(new SpeicherBerufe(), VERZEICHNIS,
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE
                        .mitStartguthaben(1_000L).mitBerufen(Berufswerte.VORGABE)),
                new SpeicherKasse(1_000L), Clock.fixed(MITTAGS, ZoneOffset.UTC),
                Logger.getLogger(FertigkeitenBefehlP44Test.class.getName()),
                Sprachprobe.spracheAusDemJar(), new Speicherzug());
        Befehlsprobe baum = new Befehlsprobe(List.of(b.beruf(), b.fertigkeiten()));

        Spielerprobe lang = new Spielerprobe("Cara", Spielerprobe.kennungAus(441),
                BerufeBefehle.RECHT);
        assertEquals(1, baum.tippe("beruf fertigkeiten", lang));
        Spielerprobe kurz = new Spielerprobe("Cara", Spielerprobe.kennungAus(441),
                BerufeBefehle.RECHT);
        assertEquals(1, baum.tippe("fertigkeiten", kurz));

        assertFalse(lang.chatBild().isEmpty(), "der lange Weg sagt etwas");
        assertEquals(lang.chatBild(), kurz.chatBild(),
                "dieselbe Methode, dieselben Zeilen - kein zweiter Weg");
    }

    @Test
    @DisplayName("44p-2 - /wolke heim: Anzeigename in den Saetzen, Befehlswort als Preisziel")
    void wolkeNenntAnzeigenamen() {
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(p -> p.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        String gesucht = "(wer, ziel, bezahlt) -> reise.fuehre(wer, ziel,\n"
                + "                                    WolkeBefehle.ARGUMENT,\n"
                + "                                    reise.weltname(ziel.getWorld(),"
                + " WolkeBefehle.ARGUMENT),";
        assertTrue(plugin.contains(gesucht), "Preisziel und Anzeigename getrennt");
    }
}
