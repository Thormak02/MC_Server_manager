package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Auktion;
import de.freimarken.kern.Auktionshaus;
import de.freimarken.kern.Auktionswerte;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuktionen;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Steuersperre;
import de.freimarken.kern.Treuhand;
import de.freimarken.kern.Zug;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Paper-Seite der Auktion [12.12.2026, H44b]: Leser, Einstellen mit der Hand (Rueckgabe
 * NUR bei gibZurueck), Riegel vor dem Nehmen, Bieten mit Ansage, Menue-Seiten.
 */
class AuktionBahnH44nTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000440a1");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-0000000440b2");
    private static final Instant T0 = Instant.parse("2026-12-12T12:00:00Z");
    private static final Logger LOG = Logger.getLogger(AuktionBahnH44nTest.class.getName());
    private static final Abholgut WARE = new Abholgut("16x Diamant", "{\"diamond\":16}");

    private final Sprache sprache = Sprachprobe.spracheAusDemJar();
    private SpeicherAuktionen ablage;
    private SpeicherKasse kasse;
    private SpeicherAbholfach fach;
    private Auktionshaus haus;
    private boolean gesperrt;
    private final List<String> ansagen = new ArrayList<>();
    private AuktionBefehle befehle;

    /** Eine Hand mit Mitschrift - schreibt VOR der Tat (Lehre mitschrift-sieht-keinen-wurf). */
    private static final class Hand implements AuktionBefehle.Stapelhand {
        final List<String> taten = new ArrayList<>();
        AuktionBefehle.Handstapel stapel;

        Hand(AuktionBefehle.Handstapel stapel) {
            this.stapel = stapel;
        }

        @Override
        public AuktionBefehle.Handstapel sieh() {
            taten.add("sieh");
            return stapel;
        }

        @Override
        public void nimm() {
            taten.add("nimm");
        }

        @Override
        public void gibZurueck() {
            taten.add("zurueck");
        }
    }

    private static Hand diamanten() {
        return new Hand(new AuktionBefehle.Handstapel("diamond", WARE, true));
    }

    @BeforeEach
    void bauen() {
        ablage = new SpeicherAuktionen();
        kasse = new SpeicherKasse(1_000L);
        fach = new SpeicherAbholfach();
        haus = baue(new Speicherzug());
        befehle = new AuktionBefehle(() -> haus, sprache, LOG, () -> T0, sperre())
                .gibAnsage((wer, zeilen) -> ansagen.add(wer + ": " + text(zeilen)));
    }

    private Auktionshaus baue(Zug zug) {
        Auktionshaus h = new Auktionshaus(ablage, kasse, new Treuhand(new SpeicherKasse(0L)),
                fach, zug);
        // Eigene Zahlen, nicht die Vorgabe (Lehre probe-haengt-nicht-an-der-vorgabe).
        h.gibWerte(new Auktionswerte(true, 7L, 5L, List.of(24, 6), 10, 3L, 3, true,
                Set.of("bedrock")), 5);
        return h;
    }

    private Steuersperre sperre() {
        return new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return gesperrt;
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        };
    }

    private static String text(List<Component> zeilen) {
        StringBuilder b = new StringBuilder();
        zeilen.forEach(z -> b.append(Sprachprobe.nurText(z)).append('\n'));
        return b.toString();
    }

    private static Auktionsliste.Ergebnis lies(String yaml) {
        YamlConfiguration c = new YamlConfiguration();
        try {
            c.load(new StringReader(yaml));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return Auktionsliste.ausKonfiguration(c);
    }

    @Test
    @DisplayName("44h-n-1 Leser: auktionen: wird gelesen, Fehler klagen und lassen die Vorgabe,"
            + " Neuladen nennt jede Aenderung")
    void leser() {
        Auktionsliste.Ergebnis gut = lies("""
                auktionen:
                  an: false
                  einstellgebuehr: 25
                  mindest-startgebot: 3
                  laufzeiten-stunden: [48, 6, 6]
                  mindestschritt-prozent: 7
                  mindestschritt-mark: 2
                  hoechstens-je-spieler: 9
                  sofortkauf: false
                  verbotene-gegenstaende: [Bedrock, "minecraft:command_block"]
                """);
        assertEquals(List.of(), gut.klagen());
        assertEquals(new Auktionswerte(false, 25L, 3L, List.of(6, 48), 7, 2L, 9, false,
                Set.of("bedrock", "command_block")), gut.werte());
        Auktionsliste.Ergebnis schlecht = lies("""
                auktionen:
                  einstellgebuehr: -1
                  laufzeiten-stunden: [0, 24]
                  hoechstens-je-spieler: 101
                  verbotene-gegenstaende: [bedrock, 5]
                """);
        assertEquals(4, schlecht.klagen().size(), schlecht.klagen().toString());
        Auktionswerte v = Auktionswerte.VORGABE;
        assertEquals(v.einstellgebuehr(), schlecht.werte().einstellgebuehr());
        assertEquals(v.laufzeitenStunden(), schlecht.werte().laufzeitenStunden());
        assertEquals(v.hoechstensJeSpieler(), schlecht.werte().hoechstensJeSpieler());
        assertEquals(Set.of("bedrock"), schlecht.werte().verboten());
        assertEquals(v, lies("andere: 1\n").werte());
        assertEquals(List.of("auktionen.an: true -> false", "auktionen.einstellgebuehr: 10 -> 25",
                "auktionen.mindest-startgebot: 1 -> 3",
                "auktionen.laufzeiten-stunden: [12, 24, 48, 72] -> [6, 48]",
                "auktionen.mindestschritt-prozent: 5 -> 7",
                "auktionen.mindestschritt-mark: 1 -> 2",
                "auktionen.hoechstens-je-spieler: 5 -> 9", "auktionen.sofortkauf: true -> false",
                "auktionen.verbotene-gegenstaende: [] -> [bedrock, command_block]"),
                Auktionsliste.neuladezeilen(v, gut.werte()));
        assertEquals(List.of(), Auktionsliste.neuladezeilen(v, v));
    }

    @Test
    @DisplayName("44h-n-2 Einstellen: EINGESTELLT nimmt den Stapel und gibt ihn NICHT zurueck;"
            + " eine Absage des Hauses (Laufzeit) gibt ihn zurueck")
    void einstellenRueckgabe() {
        Hand hand = diamanten();
        String t = text(befehle.stelleEin(ANNA, hand, 24, 10L, 0L));
        assertEquals(List.of("sieh", "nimm"), hand.taten);
        assertTrue(t.contains("Eingestellt als"), t);
        assertEquals(1, ablage.alle().size());
        assertEquals(993L, kasse.guthaben(ANNA));
        Hand falsch = diamanten();
        String l = text(befehle.stelleEin(ANNA, falsch, 12, 10L, 0L));
        assertEquals(List.of("sieh", "nimm", "zurueck"), falsch.taten);
        assertTrue(l.contains("6, 24"), l);
        Hand zuBillig = diamanten();
        befehle.stelleEin(ANNA, zuBillig, 24, 4L, 0L);
        assertEquals(List.of("sieh", "nimm", "zurueck"), zuBillig.taten);
        assertEquals(1, ablage.alle().size());
    }

    @Test
    @DisplayName("44h-n-3 Einstellen: Steuerschuld, leere Hand, Leihgabe und Verbotsliste"
            + " riegeln VOR dem Nehmen")
    void riegelVorDemNehmen() {
        gesperrt = true;
        Hand h1 = diamanten();
        assertTrue(text(befehle.stelleEin(ANNA, h1, 24, 10L, 0L)).contains("Grundsteuerschuld"));
        assertEquals(List.of(), h1.taten);
        gesperrt = false;
        Hand leer = new Hand(null);
        assertTrue(text(befehle.stelleEin(ANNA, leer, 24, 10L, 0L)).contains("in die Hand"));
        assertEquals(List.of("sieh"), leer.taten);
        Hand leihe = new Hand(new AuktionBefehle.Handstapel("diamond", WARE, false));
        assertTrue(text(befehle.stelleEin(ANNA, leihe, 24, 10L, 0L)).contains("Leihgaben"));
        assertEquals(List.of("sieh"), leihe.taten);
        Hand fels = new Hand(new AuktionBefehle.Handstapel("bedrock",
                new Abholgut("1x Grundgestein", "{\"bedrock\":1}"), true));
        assertTrue(text(befehle.stelleEin(ANNA, fels, 24, 10L, 0L)).contains("nicht versteigert"));
        assertEquals(List.of("sieh"), fels.taten);
        assertEquals(List.of(), ablage.alle());
        assertEquals(1_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("44h-n-4 Einstellen nach Ungewiss: ABGELEGT und UNGEWISS geben den Stapel NICHT"
            + " zurueck, jeder mit eigenem Satz")
    void ungewissKeineRueckgabe() {
        Speicherzug echt = new Speicherzug();
        int[] zuege = {0};
        // Erster Zug ungewiss (nichts geschah), Klaerzug echt: ABGELEGT.
        haus = baue(new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                if (zuege[0]++ == 0) {
                    throw new Zug.Ungewiss(new IllegalStateException("44h-n-4"));
                }
                return echt.fuehreAus(tat);
            }
        });
        Hand h = diamanten();
        String t = text(befehle.stelleEin(ANNA, h, 24, 10L, 0L));
        assertEquals(List.of("sieh", "nimm"), h.taten);
        assertTrue(t.contains("Abholfach"), t);
        assertEquals(1, fach.fuerSpieler(ANNA).size());
        // Jeder Zug ungewiss: UNGEWISS, Ware beim Haus.
        haus = baue(new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                throw new Zug.Ungewiss(new IllegalStateException("44h-n-4b"));
            }
        });
        Hand u = diamanten();
        String ut = text(befehle.stelleEin(ANNA, u, 24, 10L, 0L));
        assertEquals(List.of("sieh", "nimm"), u.taten);
        assertTrue(ut.contains("liess sich nicht feststellen"), ut);
    }

    @Test
    @DisplayName("44h-n-5 Bieten: kurze Nummer, Ueberbieten sagt es dem Vorbieter, Steuerschuld"
            + " sperrt, Sofortkauf zum Sofortpreis")
    void bieten() {
        befehle.stelleEin(ANNA, diamanten(), 24, 10L, 50L);
        Auktion a = ablage.alle().getFirst();
        String nr = AuktionBefehle.nr(a.kennung());
        assertTrue(text(befehle.biete(BERT, nr, 10L)).contains("steht"));
        UUID carl = UUID.fromString("00000000-0000-0000-0000-0000000440c3");
        assertTrue(text(befehle.biete(carl, nr, 11L)).contains("mindestens 13"));
        assertTrue(text(befehle.biete(carl, nr, 13L)).contains("steht"));
        assertEquals(1, ansagen.size());
        assertTrue(ansagen.getFirst().startsWith(BERT + ": Du bist ueberboten"), ansagen.toString());
        assertEquals(1_000L, kasse.guthaben(BERT));
        gesperrt = true;
        assertTrue(text(befehle.biete(BERT, nr, 20L)).contains("Grundsteuerschuld"));
        gesperrt = false;
        assertTrue(text(befehle.biete(BERT, "ffffffff", 20L)).contains("gibt es nicht"));
        String sofort = text(befehle.biete(BERT, a.kennung().toString(), 999L));
        assertTrue(sofort.contains("Sofort gekauft"), sofort);
        assertEquals(950L, kasse.guthaben(BERT));
        // Sofortkauf: der Ueberbotene (carl) UND der Einsteller (Anna) bekommen eine Ansage.
        assertEquals(3, ansagen.size(), ansagen.toString());
        assertTrue(ansagen.get(2).startsWith(ANNA + ": Versteigert"), ansagen.toString());
        assertEquals(1_000L - 7L + 50L - 3L, kasse.guthaben(ANNA));
        assertEquals(List.of(), ablage.alle());
        assertEquals(1, fach.fuerSpieler(BERT).size());
    }

    @Test
    @DisplayName("44h-n-6 Menue: Liste mit Koepfen, Einstellknopf je Laufzeit, Blaettern ab 37,"
            + " Auktionsseite tippt bieten bzw. zurueckziehen")
    void menue() {
        Auktionmenue m = new Auktionmenue(() -> haus, sprache, () -> T0);
        Menuetafel leer = m.seite(ANNA, Auktionmenue.START).orElseThrow();
        assertEquals(List.of("auktion einstellen 6", "auktion einstellen 24",
                "laden abholfach"), leer.eintraege().stream()
                .filter(e -> e.ziel() instanceof Menuetafel.Ziel.Befehl)
                .map(e -> ((Menuetafel.Ziel.Befehl) e.ziel()).text()).toList());
        haus.gibWerte(new Auktionswerte(true, 0L, 1L, List.of(24), 10, 1L, 100, true, Set.of()),
                5);
        for (int i = 0; i < 37; i++) {
            befehle.stelleEin(ANNA, diamanten(), 24, 10L, 0L);
        }
        Menuetafel erste = m.seite(BERT, "l:0").orElseThrow();
        assertTrue(erste.eintraege().stream().anyMatch(e -> e.fach() == 53));
        Menuetafel zweite = m.seite(BERT, "l:1").orElseThrow();
        assertEquals(1, zweite.eintraege().stream().filter(e -> e.fach() < 36).count());
        assertFalse(zweite.eintraege().stream().anyMatch(e -> e.fach() == 53));
        Auktion a = ablage.alle().getFirst();
        List<String> fremd = befehle(m.seite(BERT, "a:" + a.kennung()).orElseThrow());
        assertEquals(List.of("auktion bieten " + a.kennung() + " 10"), fremd);
        List<String> eigen = befehle(m.seite(ANNA, "a:" + a.kennung()).orElseThrow());
        assertEquals(List.of("auktion zurueckziehen " + a.kennung()), eigen);
        assertEquals(36, m.seite(ANNA, "e:0").orElseThrow().eintraege().stream()
                .filter(e -> e.fach() < 36).count());
        assertEquals(0, m.seite(BERT, "g:0").orElseThrow().eintraege().stream()
                .filter(e -> e.fach() < 36 && e.ziel() instanceof Menuetafel.Ziel.Seite).count());
    }

    private static List<String> befehle(Menuetafel t) {
        return t.eintraege().stream().filter(e -> e.ziel() instanceof Menuetafel.Ziel.Befehl)
                .map(e -> ((Menuetafel.Ziel.Befehl) e.ziel()).text()).toList();
    }

    /**
     * Ein Spielerobjekt mit Mitschrift (schreibt VOR der Antwort). Es nennt sich immer
     * angemeldet - so, wie ein altes Objekt nach Ab- und Anmelden antworten kann, wenn die
     * Frage ueber die Kennung geht. Die Hand ist leer, denn ohne Server gibt es keinen
     * Gegenstand; beobachtet wird, OB die Hand erreicht wird.
     */
    private static Player spielerObjekt(List<String> mitschrift) {
        PlayerInventory inventar = (PlayerInventory) Proxy.newProxyInstance(
                AuktionBahnH44nTest.class.getClassLoader(),
                new Class<?>[] {PlayerInventory.class}, (eigen, m, a) -> {
                    mitschrift.add(m.getName());
                    return switch (m.getName()) {
                        case "getItemInMainHand" -> null;
                        case "hashCode" -> System.identityHashCode(eigen);
                        case "equals" -> eigen == a[0];
                        default -> throw new UnsupportedOperationException(
                                "PlayerInventory." + m.getName());
                    };
                });
        return (Player) Proxy.newProxyInstance(AuktionBahnH44nTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (eigen, m, a) -> {
                    mitschrift.add(m.getName());
                    return switch (m.getName()) {
                        case "getUniqueId" -> ANNA;
                        case "isOnline" -> true;
                        case "getInventory" -> inventar;
                        case "hashCode" -> System.identityHashCode(eigen);
                        case "equals" -> eigen == a[0];
                        default -> throw new UnsupportedOperationException(
                                "Player." + m.getName());
                    };
                });
    }

    @Test
    @DisplayName("44h-n-8 Eingabefenster: Antwortet ein altes Spielerobjekt (ab- und wieder"
            + " angemeldet), wird die Hand nicht erreicht und nichts eingestellt - auch wenn"
            + " es sich angemeldet nennt; dasselbe Objekt erreicht sie")
    void altesSpielerobjekt() {
        List<String> alt = new ArrayList<>();
        Player vorher = spielerObjekt(alt);
        Player nachher = spielerObjekt(new ArrayList<>());
        befehle.gibAnwesend(wer -> ANNA.equals(wer) ? nachher : null);
        assertEquals(List.of(), befehle.beantwortePreis(vorher, 24, "10"));
        assertFalse(alt.contains("getInventory"), alt.toString());
        befehle.gibAnwesend(wer -> null);
        assertEquals(List.of(), befehle.beantwortePreis(vorher, 24, "10"));
        assertFalse(alt.contains("getInventory"), alt.toString());
        assertEquals(0, ablage.alle().size());
        assertEquals(1_000L, kasse.guthaben(ANNA));
        // Gegenbeispiel kommt an: Ist es noch dasselbe Objekt, wird die Hand gelesen.
        befehle.gibAnwesend(wer -> ANNA.equals(wer) ? vorher : null);
        String t = text(befehle.beantwortePreis(vorher, 24, "10"));
        assertTrue(alt.contains("getItemInMainHand"), alt.toString());
        assertEquals(text(sprache.bau(AuktionSatz.LEERE_HAND, 1L, Einsatz.keine())), t);
    }
}
