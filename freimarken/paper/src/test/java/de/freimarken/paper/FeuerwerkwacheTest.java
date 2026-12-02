package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikstueck;
import de.freimarken.kern.Kosmetikwerte;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Feuerwerkswache - geplant beim Beitritt, entschieden beim Zuenden, und der Schaden
 * einer markierten Rakete.
 *
 * <p>Der Zeitplaner ist eine Naht: Die Probe haelt jede geplante Tat fest und ruft sie, wann
 * SIE will - also auch erst, nachdem der Spieler gegangen ist, die Welt gewechselt oder
 * sein Feuerwerk abgelegt hat. Gefragt wird beim Zuenden, und genau das zeigen diese
 * Faelle.
 *
 * <p>Das Schadensereignis ist ohne Server nicht zu bauen (gemessen am 07.11.2026); seine
 * Frage steht darum in {@link Feuerwerkwache#istKosmetikfeuerwerk}, und die Verdrahtung
 * haelt {@code GrenzeTest} 31eu.
 */
@DisplayName("Die Feuerwerkswache")
class FeuerwerkwacheTest {

    private static final Instant AM = Instant.parse("2026-12-02T10:00:00Z");
    private static final NamespacedKey MARKE =
            new NamespacedKey("freimarken", "kosmetik-feuerwerk");

    private final List<LogRecord> protokolliert = new ArrayList<>();
    private final Kosmetikattrappe ablage = new Kosmetikattrappe();
    private final Map<UUID, Player> da = new LinkedHashMap<>();
    private final Kosmetikstand stand = new Kosmetikstand(ablage, () -> Kosmetikwerte.VORGABE,
            Sprachprobe.spracheAusDemJar(),
            new Namensschild(new Brettprobe()::brett, NamensschildTest.faenger(protokolliert)),
            da::get, da::values, NamensschildTest.faenger(protokolliert));

    /** 40 Ticks, 30 Minuten je Spieler, 5 Sekunden fuer alle - die Datei nennt altfurt. */
    private final Kosmetikwerte.Feuerwerkwerte[] werte = {
            new Kosmetikwerte.Feuerwerkwerte(40, 30, 5, Set.of("altfurt"))};

    private final Instant[] uhr = {AM};

    /** Jede geplante Tat mit ihren Ticks - die Probe ruft sie selbst. */
    private final List<Long> ticks = new ArrayList<>();
    private final List<Runnable> geplant = new ArrayList<>();
    private final List<Integer> abgebrochen = new ArrayList<>();

    private final Spaeter spaeter = (wann, was) -> {
        int nummer = geplant.size();
        ticks.add(wann);
        geplant.add(was);
        return () -> abgebrochen.add(nummer);
    };

    /** Was die Hand bekam, VOR dem Zuenden mitgeschrieben. */
    private final List<String> gezuendet = new ArrayList<>();
    private RuntimeException handWirft;

    private final Effekthand hand = new Effekthand() {
        @Override
        public void spur(Player spieler, Location ort, Kosmetikposten.Laufspur spur,
                         int anzahl, int sichtweite) {
            throw new AssertionError("die Feuerwerkswache zeichnet keine Spur");
        }

        @Override
        public void feuerwerk(Player spieler, Kosmetikposten.Feuerwerk feuerwerk) {
            gezuendet.add(spieler.getName() + " " + feuerwerk.form());
            if (handWirft != null) {
                throw handWirft;
            }
        }
    };

    private final Feuerwerkwache wache = new Feuerwerkwache(stand, () -> werte[0], hand,
            name -> "freimarken:" + name, spaeter, () -> uhr[0], da::get, MARKE,
            NamensschildTest.faenger(protokolliert));

    private Spielerprobe spieler(String name, int zahl, String welt) {
        Spielerprobe probe = new Spielerprobe(name, Spielerprobe.kennungAus(zahl)).inWelt(welt);
        da.put(probe.kennung(), probe.spieler());
        return probe;
    }

    private void traegt(Spielerprobe wer, Kosmetikart art, String posten) {
        ablage.echte().erwirb(new Kosmetikstueck(wer.kennung(), art, posten, wer.kennung(),
                5L, AM));
        ablage.echte().waehle(wer.kennung(), art, posten);
        stand.erneuere(wer.spieler());
    }

    private Spielerprobe mitStern(String name, int zahl) {
        Spielerprobe probe = spieler(name, zahl, "freimarken:altfurt");
        traegt(probe, Kosmetikart.FEUERWERK, "feuerwerk-goldstern");
        return probe;
    }

    private void tritt(Spielerprobe wer) {
        wache.beimBeitritt(new PlayerJoinEvent(wer.spieler(), Component.empty()));
    }

    /** Ruft die zuletzt geplante Tat - so, wie der Zeitplaner es nach den Ticks taete. */
    private void zuende() {
        geplant.get(geplant.size() - 1).run();
    }

    /**
     * Der Spieler meldet sich ab - WIRKLICH [R3, K6-Fund 4]: Er ist nicht mehr da, und das
     * Verlassen geht an JEDEN Zuhoerer der Wache, der es nehmen kann, so wie Bukkit es
     * nach der Anmeldung im Plugin verteilt. Heute hat die Wache keinen; bekommt sie einen,
     * erreicht ihn diese Probe ohne Umbau.
     *
     * @return wie viele Zuhoerer das Verlassen bekamen
     */
    private int geht(Spielerprobe wer) throws ReflectiveOperationException {
        da.remove(wer.kennung());
        PlayerQuitEvent verlassen = new PlayerQuitEvent(wer.spieler(), Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED);
        int erreicht = 0;
        for (Method methode : Feuerwerkwache.class.getDeclaredMethods()) {
            if (methode.getAnnotation(EventHandler.class) == null
                    || methode.getParameterCount() != 1
                    || !methode.getParameterTypes()[0].isAssignableFrom(
                            PlayerQuitEvent.class)) {
                continue;
            }
            methode.setAccessible(true);
            methode.invoke(wache, verlassen);
            erreicht++;
        }
        return erreicht;
    }

    /** Er ist wieder da - und tritt bei. */
    private void kommtWieder(Spielerprobe wer) {
        da.put(wer.kennung(), wer.spieler());
        tritt(wer);
    }

    @Test
    @DisplayName("1 - geplant mit verzoegerung-ticks, gezuendet erst nach den Ticks")
    void geplantNachDerVerzoegerung() {
        Spielerprobe anna = mitStern("Anna", 2001);

        tritt(anna);
        assertEquals(List.of(40L), ticks);
        assertEquals(List.of(), gezuendet, "beim Beitritt selbst zuendet nichts");
        zuende();
        assertEquals(List.of("Anna star"), gezuendet);

        // Die Verzoegerung kommt aus den WERTEN, und ein Neuladen wirkt beim naechsten
        // Beitritt.
        werte[0] = new Kosmetikwerte.Feuerwerkwerte(77, 30, 5, Set.of("altfurt"));
        tritt(spieler("Bert", 2002, "freimarken:altfurt"));
        assertEquals(List.of(40L, 77L), ticks);
    }

    @Test
    @DisplayName("2 - beim Zuenden gefragt: gegangen, abgelegt, in einer anderen Welt")
    void beimZuendenGefragt() {
        Spielerprobe anna = mitStern("Anna", 2003);
        tritt(anna);
        da.remove(anna.kennung());
        zuende();
        assertEquals(List.of(), gezuendet, "wer gegangen ist, bekommt keines");

        da.put(anna.kennung(), anna.spieler());
        tritt(anna);
        ablage.echte().legeAb(anna.kennung(), Kosmetikart.FEUERWERK, "feuerwerk-goldstern");
        stand.erneuere(anna.spieler());
        zuende();
        assertEquals(List.of(), gezuendet, "wer es inzwischen abgelegt hat, bekommt keines");

        Spielerprobe bert = mitStern("Bert", 2004);
        tritt(bert);
        bert.inWelt("freimarken:marktstadt");
        zuende();
        assertEquals(List.of(), gezuendet, "heimgeholt in eine Welt ohne Feuerwerk");

        // DIE GEGENRICHTUNG: zurueck in altfurt, beim naechsten Beitritt.
        bert.inWelt("freimarken:altfurt");
        tritt(bert);
        zuende();
        assertEquals(List.of("Bert star"), gezuendet);
    }

    @Test
    @DisplayName("3 - kein Zuschauer, nicht unsichtbar, nicht versteckt - beim Zuenden")
    void verborgen() {
        Spielerprobe zoe = mitStern("Zoe", 2005).imModus(GameMode.SPECTATOR);
        tritt(zoe);
        zuende();
        Spielerprobe uwe = mitStern("Uwe", 2006).unsichtbar();
        tritt(uwe);
        zuende();
        Spielerprobe vera = mitStern("Vera", 2007).mitMetadatum("vanished", true);
        tritt(vera);
        zuende();
        assertEquals(List.of(), gezuendet);
    }

    @Test
    @DisplayName("4 - die Pause je Spieler: gilt ueber das Abmelden hinweg, an der Grenze")
    void pauseJeSpieler() throws ReflectiveOperationException {
        Spielerprobe anna = mitStern("Anna", 2008);
        tritt(anna);
        zuende();
        // [R3, K6-Fund 4] Abgemeldet - WIRKLICH: nicht mehr da, und das Verlassen an jedem
        // Zuhoerer der Wache - und wieder da, eine Millisekunde vor dem Ende der Pause.
        // Bis R3 blieb Anna die ganze Zeit angemeldet, und ein Zweig, der die Pause beim
        // Verlassen vergisst, waere unbemerkt geblieben.
        geht(anna);
        uhr[0] = AM.plus(Duration.ofMinutes(30)).minusMillis(1);
        kommtWieder(anna);
        zuende();
        assertEquals(List.of("Anna star"), gezuendet, "die Pause ist noch nicht um - auch"
                + " nicht nach dem Abmelden");
        geht(anna);
        uhr[0] = AM.plus(Duration.ofMinutes(30));
        kommtWieder(anna);
        zuende();
        assertEquals(List.of("Anna star", "Anna star"), gezuendet, "genau 30 Minuten");
    }

    @Test
    @DisplayName("5 - der Abstand fuer alle: eine Welle nach dem Neustart wird ausgeduennt")
    void abstandFuerAlle() {
        Spielerprobe anna = mitStern("Anna", 2009);
        Spielerprobe bert = mitStern("Bert", 2010);
        tritt(anna);
        zuende();
        uhr[0] = AM.plusMillis(4_999);
        tritt(bert);
        zuende();
        assertEquals(List.of("Anna star"), gezuendet, "Bert 4,999 s nach Anna - entfaellt");
        uhr[0] = AM.plusSeconds(5);
        tritt(bert);
        zuende();
        assertEquals(List.of("Anna star", "Bert star"), gezuendet);
    }

    @Test
    @DisplayName("6 - gestutzt wird beim Zuenden: was seine Pause hinter sich hat, faellt heraus")
    void gestutzt() {
        Spielerprobe anna = mitStern("Anna", 2011);
        Spielerprobe bert = mitStern("Bert", 2012);
        tritt(anna);
        zuende();
        uhr[0] = AM.plusSeconds(10);
        tritt(bert);
        zuende();
        assertEquals(2, wache.gemerkt(), "die Vorbereitung: zwei in der Pause");

        // Annas Pause ist um, Berts nicht - beim naechsten Zuenden faellt Anna heraus.
        uhr[0] = AM.plus(Duration.ofMinutes(30));
        Spielerprobe cleo = mitStern("Cleo", 2013);
        tritt(cleo);
        zuende();
        assertEquals(2, wache.gemerkt(), "Anna heraus, Cleo dazu, Bert bleibt");
        assertEquals(List.of("Anna star", "Bert star", "Cleo star"), gezuendet);
    }

    @Test
    @DisplayName("7 - ein zweiter Beitritt vor dem Zuenden bricht den ersten ab, beende() alle")
    void abbrechen() {
        Spielerprobe anna = mitStern("Anna", 2014);
        Spielerprobe bert = mitStern("Bert", 2015);
        tritt(anna);
        tritt(anna);
        assertEquals(List.of(0), abgebrochen, "die erste Planung ist abgebrochen");
        tritt(bert);

        assertEquals(2, wache.beende(), "Annas zweite und Berts Planung");
        assertEquals(List.of(0, 1, 2), abgebrochen.stream().sorted().toList(),
                "jede noch geplante Zuendung ist abgebrochen - die Reihenfolge ist keine Zusage");
        assertEquals(0, wache.beende(), "danach ist nichts mehr geplant");
    }

    @Test
    @DisplayName("8 - wirft die Hand, ist der Spieler trotzdem da, und das Protokoll nennt den Typ")
    void handWirft() {
        Spielerprobe anna = mitStern("Anna", 2016);
        handWirft = new IllegalArgumentException("kein Ort");
        tritt(anna);
        zuende();

        assertEquals(List.of("Anna star"), gezuendet, "versucht wurde es");
        List<LogRecord> warnungen = protokolliert.stream()
                .filter(satz -> satz.getLevel() == Level.WARNING).toList();
        assertEquals(1, warnungen.size(), warnungen.toString());
        assertTrue(warnungen.get(0).getMessage().contains("Anna")
                && warnungen.get(0).getMessage().contains("IllegalArgumentException: kein"
                + " Ort"), warnungen.get(0).getMessage());
    }

    @Test
    @DisplayName("9 - der Schaden: nur eine Rakete mit UNSERER Marke ist unsere")
    void istKosmetikfeuerwerk() {
        assertTrue(Feuerwerkwache.istKosmetikfeuerwerk(new Raketenprobe()
                .mitMarke(MARKE, PersistentDataType.BYTE, (byte) 1).rakete(), MARKE));

        assertFalse(Feuerwerkwache.istKosmetikfeuerwerk(new Raketenprobe().rakete(), MARKE),
                "eine Rakete ohne Marke - die eines Spielers, mit Elytra oder Armbrust");
        assertFalse(Feuerwerkwache.istKosmetikfeuerwerk(new Raketenprobe()
                        .mitMarke(new NamespacedKey("anderes", "kosmetik-feuerwerk"),
                                PersistentDataType.BYTE, (byte) 1).rakete(), MARKE),
                "die Marke eines anderen Plugins");
        assertFalse(Feuerwerkwache.istKosmetikfeuerwerk(
                spieler("Anna", 2017, "freimarken:altfurt").spieler(), MARKE),
                "ein Spieler ist keine Rakete");
        assertFalse(Feuerwerkwache.istKosmetikfeuerwerk(null, MARKE), "kein Angreifer");
    }
}
