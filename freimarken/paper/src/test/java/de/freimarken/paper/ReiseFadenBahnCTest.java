package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Reisekasse;
import de.freimarken.kern.Reisekostenwerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * F14 Befund 1 [09.12.2026]: Der Rueckruf von teleportAsync kann auf einem fremden Faden
 * kommen; die Erstattung schreibt in die Datenbank. Sie laeuft darum nur im Hauptfaden.
 */
class ReiseFadenBahnCTest {

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    /** Eine Attrappe: nie im Hauptfaden, sammelt die eingereihten Auftraege. */
    private static final class FremderFaden implements Reise.Faden {
        final List<Runnable> eingereiht = new ArrayList<>();

        @Override
        public boolean imHauptfaden() {
            return false;
        }

        @Override
        public void reiheEin(Runnable auftrag) {
            eingereiht.add(auftrag);
        }
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError("nicht gefunden: " + name);
    }

    @Test
    @DisplayName("31qu-13 Faden: Rueckruf auf fremdem Faden erstattet erst im eingereihten"
            + " Hauptfaden-Auftrag; im Hauptfaden sofort")
    void erstattungImHauptfaden() {
        SpeicherKasse kasse = new SpeicherKasse(1_000L);
        Reisekasse reisekasse = new Reisekasse(kasse, new Speicherzug());
        Reisekostenwerte werte = new Reisekostenwerte(210L, 220L, 230L, 240L, 250L,
                java.util.Map.of(), 160L);
        Reise reise = new Reise(Logger.getLogger("ReiseFadenBahnCTest"), new Rueckweg(),
                new Aufwaermzeit(null, Sprachprobe.spracheAusDemJar()),
                Sprachprobe.spracheAusDemJar(), (wer, welt) -> java.util.Optional.empty(),
                reisekasse, () -> werte, "altfurt");
        FremderFaden faden = new FremderFaden();
        reise.mitFaden(faden);
        Spielerprobe dora = new Spielerprobe("Dora", Spielerprobe.kennungAus(31));
        List<Reise.Anteil> anteile = List.of(new Reise.Anteil(dora.spieler(), 250L));
        assertTrue(reisekasse.bezahle(List.of(new Reisekasse.Posten(dora.kennung(), 250L))));
        assertEquals(750L, kasse.guthaben(dora.kennung()));

        reise.werteAus(CompletableFuture.failedFuture(new IllegalStateException("Chunk")),
                dora.spieler(), "Kornmark", "minecraft:kornmark", anteile);

        // Im fremden Faden: nichts erstattet, nichts gesendet, genau ein Auftrag eingereiht.
        assertEquals(750L, kasse.guthaben(dora.kennung()));
        assertEquals(0, dora.chatBild().size(), dora.chatBild().toString());
        assertEquals(1, faden.eingereiht.size());

        faden.eingereiht.get(0).run();
        assertEquals(1_000L, kasse.guthaben(dora.kennung()));
        assertTrue(dora.chatBild().get(0).contains("nicht geklappt"),
                dora.chatBild().toString());

        // Im Hauptfaden (die Serverprobe sagt ja): sofort, nichts eingereiht.
        Reise direkt = new Reise(Logger.getLogger("ReiseFadenBahnCTest2"), new Rueckweg(),
                new Aufwaermzeit(null, Sprachprobe.spracheAusDemJar()),
                Sprachprobe.spracheAusDemJar(), (wer, welt) -> java.util.Optional.empty(),
                reisekasse, () -> werte, "altfurt");
        assertTrue(reisekasse.bezahle(List.of(new Reisekasse.Posten(dora.kennung(), 250L))));
        direkt.werteAus(CompletableFuture.completedFuture(Boolean.FALSE), dora.spieler(),
                "Kornmark", "minecraft:kornmark", anteile);
        assertEquals(1_000L, kasse.guthaben(dora.kennung()));
    }

    @Test
    @DisplayName("31qu-14 Tafel: whenComplete -> isPrimaryThread oder runTask; der echte Faden"
            + " ist der Bukkit-Faden")
    void tafelFaden() {
        String reise = quelle("Reise.java");
        assertTrue(reise.contains("return org.bukkit.Bukkit.isPrimaryThread();"), reise);
        assertTrue(reise.contains("org.bukkit.Bukkit.getScheduler().runTask("));
        assertTrue(reise.contains("private Faden faden = BUKKIT_FADEN;"));
        int rueckruf = reise.indexOf("sprung.whenComplete(");
        int frage = reise.indexOf("if (faden.imHauptfaden()) {", rueckruf);
        int einreihen = reise.indexOf("faden.reiheEin(auswertung);", rueckruf);
        assertTrue(rueckruf > 0 && frage > rueckruf && einreihen > frage,
                "werteAus fragt den Faden nicht im Rueckruf");
        // Nur Proben setzen den Faden um: kein Aufruf im Hauptquelltext ausser der Methode.
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString();
            if (!name.equals("Reise.java")) {
                assertTrue(!Quellen.text(datei).contains(".mitFaden("), name);
            }
        }
    }
}
