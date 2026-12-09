package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Quader;
import de.freimarken.kern.Rundgang;
import de.freimarken.kern.Rundgangsablage;
import de.freimarken.kern.Rundgangsstation;
import de.freimarken.kern.Rundgangsverzeichnis;
import de.freimarken.kern.Rundgangsweg;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Was die Proben des gefuehrten Rundgangs teilen [05.12.2026]: drei Stationen an einer
 * geraden Strasse, ihre Sprachzeilen und eine Hand, die mitschreibt, statt zu zeichnen.
 *
 * <p>Die Stationen liegen auf z=0 bei x=10, 30 und 50 (je 3x3 Bloecke, y -60 bis -58).
 * Der Weg zum Buergeramt laeuft von x=0 bis x=10 in Zweierschritten - so steht jede
 * Restweg-Erwartung im Kopf nachrechenbar da.
 */
final class Rundgangsprobe {

    static final Clock UHR = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"),
            ZoneOffset.UTC);

    private Rundgangsprobe() {
    }

    static Rundgangsstation station(String name, int x) {
        return new Rundgangsstation(name, new Quader(x, -60, -1, x + 2, -58, 1));
    }

    /** Buergeramt, Muenzhaus, Osttor - in dieser Reihenfolge. */
    static Rundgang rundgang(Rundgangsablage ablage) {
        return new Rundgang(ablage, Rundgangsverzeichnis.ausStationen(List.of(
                station("buergeramt", 10), station("muenzhaus", 30),
                station("osttor", 50))), UHR);
    }

    /** Der Weg zum Buergeramt: x=0 bis x=10, je zwei Bloecke. Die anderen haben keinen. */
    static Map<String, Rundgangsweg> wege() {
        List<Rundgangsweg.Punkt> punkte = new ArrayList<>();
        for (int x = 0; x <= 10; x += 2) {
            punkte.add(new Rundgangsweg.Punkt(x, -60, 0));
        }
        return Map.of("buergeramt", new Rundgangsweg(punkte));
    }

    /**
     * Die Sprache mit den drei Stationsnamen - ueber den ECHTEN Weg einer Betreiberdatei,
     * wie in {@code RundgangswacheTest}: Die Zeilen stehen nicht in der Vorlage.
     */
    static Sprache sprache() {
        var gelesen = Sprachliste.ausQuelle("""
                rundgang:
                  station:
                    buergeramt:
                      name: "Das Buergeramt"
                      text: "<fliesstext>Hier bekommst du deine erste Parzelle.</fliesstext>"
                    muenzhaus:
                      name: "Das Muenzhaus"
                      text: "<fliesstext>Hier gibt es Ware fuer Goldmark.</fliesstext>"
                    osttor:
                      name: "Das Osttor"
                      text: "<fliesstext>Hier geht es in den Nether und ins Ende.</fliesstext>"
                """, Sprachprobe.ausDemJar());
        assertEquals(List.of(), gelesen.klagen(), gelesen.klagen().toString());
        return new Sprache(new Sprachstand(gelesen.buch()));
    }

    /** Eine Hand, die mitschreibt - Spur, Anzeige und Profil je Spieler. */
    static final class Hand implements Rundgangsfuehrung.Hand {

        final Map<UUID, List<Rundgangsweg.Ort>> spuren = new HashMap<>();
        final Map<UUID, Component> balken = new HashMap<>();
        final Map<UUID, Float> anteile = new HashMap<>();
        final List<UUID> weggenommen = new ArrayList<>();
        final Set<UUID> aus = new HashSet<>();
        final Map<UUID, Set<String>> runden = new HashMap<>();
        final Set<UUID> vorAbschluss = new HashSet<>();

        @Override
        public boolean rundeVorAbschluss(Player wer) {
            return vorAbschluss.contains(wer.getUniqueId());
        }

        @Override
        public void merkeRundeVorAbschluss(Player wer, boolean ja) {
            if (ja) {
                vorAbschluss.add(wer.getUniqueId());
            } else {
                vorAbschluss.remove(wer.getUniqueId());
            }
        }

        @Override
        public void spur(Player wer, List<Rundgangsweg.Ort> orte) {
            spuren.put(wer.getUniqueId(), List.copyOf(orte));
        }

        final Map<UUID, String> farben = new HashMap<>();

        @Override
        public void farbspur(Player wer, List<Rundgangsweg.Ort> orte, String farbe) {
            spuren.put(wer.getUniqueId(), List.copyOf(orte));
            farben.put(wer.getUniqueId(), farbe);
        }

        @Override
        public void balken(Player wer, Component titel, float anteil) {
            balken.put(wer.getUniqueId(), titel);
            anteile.put(wer.getUniqueId(), anteil);
            balkenfarben.remove(wer.getUniqueId());
        }

        /** Die Farbe der Anzeige je Spieler - fehlt sie, ist es die des Rundgangs. */
        final Map<UUID, String> balkenfarben = new HashMap<>();

        @Override
        public void farbbalken(Player wer, Component titel, float anteil, String farbe) {
            balken(wer, titel, anteil);
            balkenfarben.put(wer.getUniqueId(), farbe);
        }

        @Override
        public void balkenWeg(Player wer) {
            balken.remove(wer.getUniqueId());
            weggenommen.add(wer.getUniqueId());
        }

        @Override
        public boolean aus(Player wer) {
            return aus.contains(wer.getUniqueId());
        }

        @Override
        public void merkeAus(Player wer, boolean ja) {
            if (ja) {
                aus.add(wer.getUniqueId());
            } else {
                aus.remove(wer.getUniqueId());
            }
        }

        @Override
        public Set<String> runde(Player wer) {
            Set<String> runde = runden.get(wer.getUniqueId());
            return runde == null ? null : new HashSet<>(runde);
        }

        @Override
        public void merkeRunde(Player wer, Set<String> runde) {
            if (runde == null) {
                runden.remove(wer.getUniqueId());
            } else {
                runden.put(wer.getUniqueId(), Set.copyOf(runde));
            }
        }

        /** Was in seiner Anzeige steht - als Bild, oder {@code null}. */
        String balkenBild(UUID wer) {
            Component titel = balken.get(wer);
            return titel == null ? null : Sprachprobe.bild(titel);
        }
    }
}
