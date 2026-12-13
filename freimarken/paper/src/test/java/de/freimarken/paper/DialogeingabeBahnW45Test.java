package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Eingabefenster gegen ein altes Spielerobjekt [13.12.2026, W45]: Die Rueckrufe aller
 * Aufrufer von {@link Dialogeingabe#frage} halten das Objekt fest, mit dem gefragt wurde.
 * Nach Ab- und Anmelden kann ein veraenderter Client den gemerkten Knopf aus der neuen Sitzung
 * schicken - dann naehme der Rueckruf beim ALTEN Objekt, und die Ware stuende doppelt da.
 * Das Fenster selbst (Dialog-API) ist ohne Server unerreichbar; geprueft wird die Antwort.
 */
class DialogeingabeBahnW45Test {

    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final UUID ANNA = Spielerprobe.kennungAus(4501);

    private static Logger protokoll(List<String> zeilen) {
        Logger l = Logger.getAnonymousLogger();
        l.setUseParentHandlers(false);
        l.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                zeilen.add(r.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return l;
    }

    @Test
    @DisplayName("45w-1 Eingabefenster: die Antwort gilt nur fuer das gefragte Objekt, solange"
            + " der Server es zur Kennung fuehrt - sonst verworfen, mit Protokollzeile")
    void altesSpielerobjekt() {
        Player vorher = new Spielerprobe("Anna", ANNA).spieler();
        Player nachher = new Spielerprobe("Anna", ANNA).spieler();
        List<String> zeilen = new ArrayList<>();
        Dialogeingabe d = new Dialogeingabe(SPRACHE, (t, r) -> r, protokoll(zeilen));
        List<Player> getan = new ArrayList<>();
        // Der Dupe: nach Ab- und Anmelden klickt das NEUE Objekt den gemerkten Knopf.
        d.gibAnwesend(k -> ANNA.equals(k) ? nachher : null);
        d.nimmAntwort(nachher, vorher, getan::add);
        assertEquals(List.of(), getan);
        // Nur die Klickerbedingung: Der Server fuehrt noch das gefragte, ein anderes klickt.
        d.gibAnwesend(k -> ANNA.equals(k) ? vorher : null);
        d.nimmAntwort(nachher, vorher, getan::add);
        assertEquals(List.of(), getan);
        // Nur die Serverbedingung: Das gefragte klickt, der Server fuehrt ein anderes.
        d.gibAnwesend(k -> ANNA.equals(k) ? nachher : null);
        d.nimmAntwort(vorher, vorher, getan::add);
        assertEquals(List.of(), getan);
        // Abgemeldet: Der Server fuehrt zur Kennung niemanden.
        d.gibAnwesend(k -> null);
        d.nimmAntwort(vorher, vorher, getan::add);
        assertEquals(List.of(), getan);
        assertEquals(4, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.stream().allMatch(z -> z.startsWith("Texteingabe verworfen: ")
                && z.contains(ANNA.toString())), zeilen.toString());
        // Das Gegenbeispiel kommt an: dasselbe Objekt klickt, der Server fuehrt es.
        d.gibAnwesend(k -> ANNA.equals(k) ? vorher : null);
        d.nimmAntwort(vorher, vorher, getan::add);
        assertEquals(1, getan.size());
        assertSame(vorher, getan.get(0));
        assertEquals(4, zeilen.size(), zeilen.toString());
    }

    @Test
    @DisplayName("45w-2 Eingabefenster: beide Knoepfe gehen ueber nimmAntwort mit dem gefragten"
            + " Objekt; kein Rueckruf-Knopf ausserhalb von Dialogeingabe")
    void verdrahtung() throws Exception {
        String q = Files.readString(quelle("Dialogeingabe.java"));
        assertEquals(2, q.split("aufHauptfaden\\(klicker, wer, ", -1).length - 1);
        assertTrue(q.contains("spaeter.in(1L, () -> nimmAntwort(klicker, gefragt, tat));"));
        assertTrue(q.contains("private volatile Function<UUID, Player> anwesend ="
                + " Bukkit::getPlayer;"));
        assertEquals(1, q.split("tat\\.accept\\(", -1).length - 1);
        assertEquals(1, q.split("weiter\\.accept\\(", -1).length - 1);
        assertFalse(q.contains("isOnline"));
        // Jeder Knopf mit eigenem Rueckruf geht durch Dialogeingabe - sonst traegt er das
        // alte Objekt an diesem Riegel vorbei. Befehlsknoepfe (runCommand) laufen als der
        // Spieler der Sitzung und brauchen ihn nicht.
        List<String> mitRueckruf = new ArrayList<>();
        List<String> mitChatRueckruf = new ArrayList<>();
        Path ordner = quelle("Dialogeingabe.java").getParent();
        try (Stream<Path> dateien = Files.list(ordner)) {
            for (Path p : dateien.filter(x -> x.toString().endsWith(".java")).sorted()
                    .toList()) {
                String text = Files.readString(p);
                if (text.contains("customClick(")) {
                    mitRueckruf.add(p.getFileName().toString());
                }
                if (text.contains("ClickEvent.callback(")) {
                    mitChatRueckruf.add(p.getFileName().toString());
                }
            }
        }
        assertEquals(List.of("Dialogeingabe.java"), mitRueckruf);
        assertEquals(List.of(), mitChatRueckruf);
    }

    @Test
    @DisplayName("45w-3 Figurenliste: eine Figur mit menue: auktion wird ohne Klage gelesen")
    void auktionator() {
        YamlConfiguration d = new YamlConfiguration();
        d.set("figuren.auktionator.welt", "altfurt");
        d.set("figuren.auktionator.ort", List.of(10, -60, 20, 90));
        d.set("figuren.auktionator.beruf", "cartographer");
        d.set("figuren.auktionator.name", "Auktionator Hinrich");
        d.set("figuren.auktionator.menue", "auktion");
        var e = Figurenliste.ausKonfiguration(d);
        assertEquals(List.of(), e.klagen());
        assertEquals(List.of("auktion"), e.figuren().stream()
                .map(Figurenliste.Figur::menue).toList());
    }

    private static Path quelle(String datei) {
        Path hier = Path.of("").toAbsolutePath();
        for (Path p = hier; p != null; p = p.getParent()) {
            Path v = p.resolve("src/main/java/de/freimarken/paper").resolve(datei);
            if (Files.isRegularFile(v)) {
                return v;
            }
            Path w = p.resolve("paper/src/main/java/de/freimarken/paper").resolve(datei);
            if (Files.isRegularFile(w)) {
                return w;
            }
        }
        throw new AssertionError(datei + " nicht gefunden ab " + hier);
    }
}
