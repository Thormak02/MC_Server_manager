package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Rundgang;
import de.freimarken.kern.Rundgangsablage;
import de.freimarken.kern.Rundgangsweg;
import de.freimarken.kern.SpeicherRundgang;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Fuehrung des Rundgangs - wer eine Spur bekommt, was in der Anzeige steht, und was
 * {@code aus}, {@code an} und {@code neu} bewirken [05.12.2026].
 *
 * <p>Geprueft wird ueber den echten Takt ({@code imTakt}) mit Spielerstellvertretern; nur
 * das Zeichnen selbst geht durch eine mitschreibende Hand. Die Rechnung der Spur haelt
 * {@code RundgangswegTest} im Kern.
 */
@DisplayName("Die Fuehrung des Rundgangs")
class RundgangsfuehrungTest {

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private World altfurt;
    private Rundgangsablage ablage;
    private Rundgang rundgang;
    private Rundgangsprobe.Hand hand;
    private final List<Player> anwesend = new ArrayList<>();
    private Spielerprobe anna;
    private Player annaSpieler;

    @BeforeEach
    void aufbauen() {
        altfurt = Serverprobe.welt("freimarken:altfurt");
        ablage = new SpeicherRundgang();
        rundgang = Rundgangsprobe.rundgang(ablage);
        hand = new Rundgangsprobe.Hand();
        anwesend.clear();
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1)).inWelt(altfurt)
                .anOrt(new Location(altfurt, 2.5, -60, 0.5));
        annaSpieler = anna.spieler();
    }

    private Rundgangsfuehrung fuehrung(Fuehrungswerte werte) {
        return new Rundgangsfuehrung(rundgang, Rundgangsprobe.wege(), werte, () -> anwesend,
                Rundgangsprobe.sprache(), hand, Logger.getLogger("RundgangsfuehrungTest"));
    }

    private Rundgangsfuehrung fuehrung() {
        return fuehrung(Fuehrungswerte.VORGABE);
    }

    @Test
    @DisplayName("1 - ein Neuling in Altfurt bekommt Spur und Anzeige zur ersten Station")
    void neulingBekommtSpur() {
        var fuehrung = fuehrung();
        anwesend.add(annaSpieler);

        fuehrung.imTakt();

        // Er steht auf dem Punkt x=2 - die Spur beginnt dort, 0.3 ueber der Fusshoehe,
        // und reicht bis zum Ende des Weges (fuenf Punkte, weniger als die acht verlangten).
        assertEquals(List.of(new Rundgangsweg.Ort(2.5, -59.7, 0.5),
                        new Rundgangsweg.Ort(4.5, -59.7, 0.5),
                        new Rundgangsweg.Ort(6.5, -59.7, 0.5),
                        new Rundgangsweg.Ort(8.5, -59.7, 0.5),
                        new Rundgangsweg.Ort(10.5, -59.7, 0.5)),
                hand.spuren.get(anna.kennung()));
        assertEquals("&#c6a15bRundgang 1/3&#6e7a82 - &#edf1f3Das Buergeramt&#6e7a82 - noch 8 m",
                hand.balkenBild(anna.kennung()));
        assertEquals(0f, hand.anteile.get(anna.kennung()));
    }

    @Test
    @DisplayName("2 - nach der Station zeigt die Spur zur naechsten, ohne die Ablage zu fragen")
    void nachDerStationZurNaechsten() {
        var fuehrung = fuehrung();
        anwesend.add(annaSpieler);
        fuehrung.imTakt();

        // DIE WACHE traegt ein und meldet es der Fuehrung - genau wie im Spiel.
        rundgang.betreten(anna.kennung(), "buergeramt");
        assertFalse(fuehrung.betreten(annaSpieler,
                rundgang.verzeichnis().mitNamen("buergeramt")),
                "ohne neue Runde erzaehlt die Station nichts zweimal");
        fuehrung.imTakt();

        // Das Muenzhaus hat keinen Weg: Luftlinie zur Mitte (31.5 / 0.5), 29 Bloecke.
        assertEquals("&#c6a15bRundgang 2/3&#6e7a82 - &#edf1f3Das Muenzhaus&#6e7a82 - noch 29 m",
                hand.balkenBild(anna.kennung()));
        assertEquals(1f / 3f, hand.anteile.get(anna.kennung()));
        assertEquals(new Rundgangsweg.Ort(4.5, -59.7, 0.5),
                hand.spuren.get(anna.kennung()).get(0));
    }

    @Test
    @DisplayName("3 - wer alles gesehen hat, bekommt nichts, und seine Anzeige verschwindet")
    void fertigBekommtNichts() {
        var fuehrung = fuehrung();
        anwesend.add(annaSpieler);
        fuehrung.imTakt();
        for (String station : List.of("buergeramt", "muenzhaus", "osttor")) {
            rundgang.betreten(anna.kennung(), station);
            fuehrung.betreten(annaSpieler, rundgang.verzeichnis().mitNamen(station));
        }
        hand.spuren.clear();

        fuehrung.imTakt();

        assertNull(hand.balkenBild(anna.kennung()));
        assertEquals(List.of(anna.kennung()), hand.weggenommen);
        assertFalse(hand.spuren.containsKey(anna.kennung()));
        assertNull(fuehrung.naechste(annaSpieler));
    }

    @Test
    @DisplayName("4 - die Ablage wird EINMAL je Spieler gelesen, nicht je Takt")
    void ablageEinmalGelesen() {
        int[] gelesen = {0};
        ablage = new Rundgangsablage() {
            private final SpeicherRundgang innen = new SpeicherRundgang();

            @Override
            public Set<String> gesehen(UUID spieler) {
                gelesen[0]++;
                return innen.gesehen(spieler);
            }

            @Override
            public boolean merke(UUID spieler, String station, Instant jetzt) {
                return innen.merke(spieler, station, jetzt);
            }
        };
        rundgang = Rundgangsprobe.rundgang(ablage);
        var fuehrung = fuehrung();
        anwesend.add(annaSpieler);

        for (int takt = 0; takt < 5; takt++) {
            fuehrung.imTakt();
        }

        assertEquals(1, gelesen[0], "eine Datenbankabfrage je Takt und Spieler waere die"
                + " teuerste Zeile des Plugins");

        // Nach dem Verlassen wird er vergessen - beim naechsten Mal neu geholt.
        fuehrung.vergiss(annaSpieler);
        fuehrung.imTakt();
        assertEquals(2, gelesen[0]);
    }

    @Test
    @DisplayName("5 - wer nicht in Altfurt ist, bekommt keine Spur und verliert die Anzeige")
    void ausserhalbNichts() {
        var fuehrung = fuehrung();
        anwesend.add(annaSpieler);
        fuehrung.imTakt();
        assertTrue(hand.balken.containsKey(anna.kennung()));

        anwesend.clear();
        hand.spuren.clear();
        fuehrung.imTakt();

        assertFalse(hand.balken.containsKey(anna.kennung()));
        assertFalse(hand.spuren.containsKey(anna.kennung()));
        assertTrue(fuehrung.restweg(annaSpieler).isEmpty(),
                "ausserhalb Altfurts gibt es keinen Restweg");
    }

    @Test
    @DisplayName("6 - aus haelt Spur und Anzeige an, an bringt sie zurueck - gemerkt")
    void ausUndAn() {
        var fuehrung = fuehrung();
        anwesend.add(annaSpieler);
        fuehrung.imTakt();

        fuehrung.schalte(annaSpieler, false);
        hand.spuren.clear();
        fuehrung.imTakt();

        assertTrue(hand.aus.contains(anna.kennung()), "aus muss im Profil stehen");
        assertFalse(hand.balken.containsKey(anna.kennung()));
        assertFalse(hand.spuren.containsKey(anna.kennung()));

        // NACH DEM NEUSTART (vergessen und neu geholt) bleibt es aus - das Profil merkt es.
        fuehrung.vergiss(annaSpieler);
        fuehrung.imTakt();
        assertFalse(hand.spuren.containsKey(anna.kennung()));
        assertTrue(fuehrung.istAus(annaSpieler));

        fuehrung.schalte(annaSpieler, true);
        fuehrung.imTakt();
        assertFalse(hand.aus.contains(anna.kennung()));
        assertTrue(hand.spuren.containsKey(anna.kennung()));
    }

    @Test
    @DisplayName("7 - neu: eine Runde von vorn, ohne dass die Ablage etwas vergisst")
    void neueRunde() {
        var fuehrung = fuehrung();
        anwesend.add(annaSpieler);
        for (String station : List.of("buergeramt", "muenzhaus", "osttor")) {
            rundgang.betreten(anna.kennung(), station);
        }
        fuehrung.schalte(annaSpieler, false);

        assertEquals("buergeramt", fuehrung.neu(annaSpieler).schluessel());

        // DER RANG BLEIBT: Die Ablage kennt kein Loeschen, und neu nimmt nichts zurueck.
        assertTrue(rundgang.abgeschlossen(anna.kennung()));
        assertFalse(fuehrung.istAus(annaSpieler), "neu schaltet die Fuehrung wieder ein");
        assertEquals(Set.of(), hand.runden.get(anna.kennung()));
        fuehrung.imTakt();
        assertTrue(hand.balkenBild(anna.kennung()).contains("Rundgang 1/3"),
                hand.balkenBild(anna.kennung()));

        // Jede Station der Runde erzaehlt noch einmal - aber nur beim ersten Betreten.
        var buergeramt = rundgang.verzeichnis().mitNamen("buergeramt");
        assertTrue(fuehrung.betreten(annaSpieler, buergeramt));
        assertFalse(fuehrung.betreten(annaSpieler, buergeramt));
        assertEquals(Set.of("buergeramt"), hand.runden.get(anna.kennung()));

        // DIE RUNDE UEBERSTEHT DEN NEUSTART - sie steht im Profil.
        fuehrung.vergiss(annaSpieler);
        assertEquals("muenzhaus", fuehrung.naechste(annaSpieler).schluessel());

        fuehrung.betreten(annaSpieler, rundgang.verzeichnis().mitNamen("muenzhaus"));
        assertTrue(fuehrung.betreten(annaSpieler, rundgang.verzeichnis().mitNamen("osttor")));
        assertNull(hand.runden.get(anna.kennung()), "die Runde ist durch und endet");
        assertNull(fuehrung.naechste(annaSpieler));
    }

    @Test
    @DisplayName("8 - an: false stellt keinen Takt, und imTakt tut dann nichts")
    void abgeschaltet() {
        var werte = new Fuehrungswerte(false, Fuehrungswerte.VORGABE.spur(), 10, 8, 0.3, 24);
        var fuehrung = fuehrung(werte);
        anwesend.add(annaSpieler);

        fuehrung.imTakt();

        assertFalse(fuehrung.laeuft());
        assertTrue(fuehrung.hatStationen());
        assertTrue(hand.spuren.isEmpty());
        assertTrue(hand.balken.isEmpty());
    }

    @Test
    @DisplayName("9 - ohne Welt und ohne Stationen laeuft nichts")
    void ohneWeltOderStationen() {
        var ohneWelt = new Rundgangsfuehrung(rundgang, Rundgangsprobe.wege(),
                Fuehrungswerte.VORGABE, null, Rundgangsprobe.sprache(), hand,
                Logger.getLogger("RundgangsfuehrungTest"));
        assertFalse(ohneWelt.hatStationen());
        assertFalse(ohneWelt.laeuft());
        ohneWelt.imTakt();

        var ohneStationen = new Rundgangsfuehrung(new Rundgang(new SpeicherRundgang(),
                de.freimarken.kern.Rundgangsverzeichnis.ohneStationen(), Rundgangsprobe.UHR),
                java.util.Map.of(), Fuehrungswerte.VORGABE, () -> anwesend,
                Rundgangsprobe.sprache(), hand, Logger.getLogger("RundgangsfuehrungTest"));
        assertFalse(ohneStationen.laeuft());
        assertThrows(IllegalArgumentException.class, () -> new Rundgangsfuehrung(null,
                java.util.Map.of(), Fuehrungswerte.VORGABE, () -> anwesend,
                Rundgangsprobe.sprache(), hand, Logger.getLogger("x")));
    }

    @Test
    @DisplayName("10 - eine Stoerung haelt den Takt nicht an, und der naechste Spieler kommt dran")
    void stoerungHaeltNichtAn() {
        ablage = new Rundgangsablage() {
            @Override
            public Set<String> gesehen(UUID spieler) {
                if (spieler.equals(Spielerprobe.kennungAus(1))) {
                    throw new IllegalStateException("Datenbank weg");
                }
                return Set.of();
            }

            @Override
            public boolean merke(UUID spieler, String station, Instant jetzt) {
                return true;
            }
        };
        rundgang = Rundgangsprobe.rundgang(ablage);
        var fuehrung = fuehrung();
        var bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(2)).inWelt(altfurt)
                .anOrt(new Location(altfurt, 2.5, -60, 0.5));
        anwesend.add(annaSpieler);
        anwesend.add(bert.spieler());

        fuehrung.imTakt();

        assertFalse(hand.spuren.containsKey(anna.kennung()));
        assertTrue(hand.spuren.containsKey(bert.kennung()),
                "Annas Stoerung darf Bert nicht die Spur kosten");
    }

    @Test
    @DisplayName("11 - die Vorgabe ist goldener Staub, und ein Partikel ohne Farbe geht auch")
    void vorgabe() {
        assertEquals(new Kosmetikposten.Laufspur("dust", Optional.of("#c6a15b")),
                Fuehrungswerte.VORGABE.spur());
        assertTrue(Fuehrungswerte.VORGABE.an());
        assertEquals(10, Fuehrungswerte.VORGABE.taktTicks());
        assertEquals(8, Fuehrungswerte.VORGABE.vorschauPunkte());
        assertEquals(24, Fuehrungswerte.VORGABE.abweichung());
        assertThrows(IllegalArgumentException.class, () -> new Fuehrungswerte(true,
                Fuehrungswerte.VORGABE.spur(), 1, 8, 0.3, 24));
        assertThrows(IllegalArgumentException.class, () -> new Fuehrungswerte(true,
                Fuehrungswerte.VORGABE.spur(), 10, 8, 3.5, 24));
    }

    /** Ein Protokoll, das mitschreibt - nur seine Warnungen. */
    private static Logger protokollNach(List<java.util.logging.LogRecord> zeilen) {
        Logger eigener = Logger.getLogger("RundgangsfuehrungProbe-" + UUID.randomUUID());
        eigener.setUseParentHandlers(false);
        eigener.addHandler(new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord satz) {
                zeilen.add(satz);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return eigener;
    }

    /** Eine Ablage, die zaehlt und auf Zuruf wirft - fuer Anna, oder fuer alle. */
    private static final class Wackelablage implements Rundgangsablage {

        private final SpeicherRundgang innen = new SpeicherRundgang();
        int gelesen;
        boolean weg = true;
        UUID nurFuer;

        @Override
        public Set<String> gesehen(UUID spieler) {
            if (nurFuer == null || nurFuer.equals(spieler)) {
                gelesen++;
                if (weg) {
                    throw new IllegalStateException("Datenbank weg");
                }
            }
            return innen.gesehen(spieler);
        }

        @Override
        public boolean merke(UUID spieler, String station, Instant jetzt) {
            return innen.merke(spieler, station, jetzt);
        }
    }

    @Test
    @DisplayName("12 - faellt die Ablage aus, fragt der Takt erst nach der Sperrfrist neu,"
            + " und gemeldet wird einmal")
    void sperrfristNachFehlschlag() {
        var wackel = new Wackelablage();
        wackel.weg = false;
        wackel.merke(anna.kennung(), "buergeramt", Rundgangsprobe.UHR.instant());
        wackel.weg = true;
        wackel.gelesen = 0;
        rundgang = Rundgangsprobe.rundgang(wackel);
        long[] jetzt = {1_000L};
        List<java.util.logging.LogRecord> protokoll = new ArrayList<>();
        var fuehrung = new Rundgangsfuehrung(rundgang, Rundgangsprobe.wege(),
                Fuehrungswerte.VORGABE, () -> anwesend, Rundgangsprobe.sprache(), hand,
                protokollNach(protokoll), () -> jetzt[0]);
        anwesend.add(annaSpieler);

        for (int takt = 0; takt < 5; takt++) {
            fuehrung.imTakt();
            jetzt[0] += 500_000_000L;
        }
        assertEquals(1, wackel.gelesen, "im Takt je Sperrfrist hoechstens EIN Versuch -"
                + " jeder haengt im Hauptfaden bis zur Zeitgrenze der Verbindung");
        assertFalse(hand.spuren.containsKey(anna.kennung()));

        // Knapp vor dem Ende der Frist: noch nichts. Danach genau ein Versuch mehr.
        jetzt[0] = 1_000L + Rundgangsfuehrung.SPERRFRIST_NANOS - 1;
        fuehrung.imTakt();
        assertEquals(1, wackel.gelesen);
        jetzt[0] += 1;
        fuehrung.imTakt();
        fuehrung.imTakt();
        assertEquals(2, wackel.gelesen);
        assertEquals(1, protokoll.size(), "eine Stoerung, eine Warnung: " + protokoll.size());

        // Die Ablage ist zurueck: Nach der Frist kommt der ECHTE Stand - kein leerer, der
        // sie wieder zum Buergeramt schickte.
        wackel.weg = false;
        jetzt[0] += Rundgangsfuehrung.SPERRFRIST_NANOS;
        fuehrung.imTakt();
        fuehrung.imTakt();
        assertEquals(3, wackel.gelesen, "geladen wird einmal, dann haelt der Speicher");
        assertTrue(hand.balkenBild(anna.kennung()).contains("Rundgang 2/3"),
                hand.balkenBild(anna.kennung()));
    }

    @Test
    @DisplayName("13 - ein gestoerter Spieler neben einem gesunden: die Warnung EINMAL")
    void warnungEinmalNebenGesundem() {
        var wackel = new Wackelablage();
        wackel.nurFuer = anna.kennung();
        rundgang = Rundgangsprobe.rundgang(wackel);
        long[] jetzt = {0L};
        List<java.util.logging.LogRecord> protokoll = new ArrayList<>();
        var fuehrung = new Rundgangsfuehrung(rundgang, Rundgangsprobe.wege(),
                Fuehrungswerte.VORGABE, () -> anwesend, Rundgangsprobe.sprache(), hand,
                protokollNach(protokoll), () -> jetzt[0]);
        var bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(2)).inWelt(altfurt)
                .anOrt(new Location(altfurt, 2.5, -60, 0.5));
        // Bert vor UND nach Anna - die Reihenfolge darf nichts aendern.
        anwesend.add(bert.spieler());
        anwesend.add(annaSpieler);
        anwesend.add(bert.spieler());

        for (int takt = 0; takt < 6; takt++) {
            fuehrung.imTakt();
            // Jeder Takt nach der Frist - so wirft Anna wirklich in jedem.
            jetzt[0] += Rundgangsfuehrung.SPERRFRIST_NANOS;
        }

        assertEquals(6, wackel.gelesen, "Anna wurde je Frist einmal versucht");
        assertEquals(1, protokoll.size(), "die Warnung stuende sonst in jedem Takt da");
        assertTrue(hand.spuren.containsKey(bert.kennung()));
    }

    @Test
    @DisplayName("14 - auch ohne geladene Welt vergisst die Fuehrung beim Verlassen")
    void vergisstOhneWelt() {
        int[] gelesen = {0};
        rundgang = Rundgangsprobe.rundgang(new Rundgangsablage() {
            @Override
            public Set<String> gesehen(UUID spieler) {
                gelesen[0]++;
                return Set.of();
            }

            @Override
            public boolean merke(UUID spieler, String station, Instant jetzt) {
                return true;
            }
        });
        var ohneWelt = new Rundgangsfuehrung(rundgang, Rundgangsprobe.wege(),
                Fuehrungswerte.VORGABE, null, Rundgangsprobe.sprache(), hand,
                Logger.getLogger("RundgangsfuehrungTest"));
        assertFalse(ohneWelt.hatStationen());

        // /rundgang legt auch ohne Welt einen Stand an ...
        assertEquals("buergeramt", ohneWelt.naechste(annaSpieler).schluessel());
        assertEquals(1, gelesen[0]);
        // ... und das Verlassen raeumt ihn weg (angemeldet wird sie immer, Tafel 31dk).
        ohneWelt.beimVerlassen(new org.bukkit.event.player.PlayerQuitEvent(annaSpieler,
                net.kyori.adventure.text.Component.empty(),
                org.bukkit.event.player.PlayerQuitEvent.QuitReason.DISCONNECTED));
        ohneWelt.naechste(annaSpieler);
        assertEquals(2, gelesen[0], "der Stand blieb liegen - bis zum Neustart");
    }
}
