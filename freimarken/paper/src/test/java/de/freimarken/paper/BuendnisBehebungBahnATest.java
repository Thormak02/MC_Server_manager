package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buendnisablage;
import de.freimarken.kern.Buendnisbuch;
import de.freimarken.kern.Buendniswerte;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherBuendnisse;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Behebungen der Pruefer-Befunde zu A39 - gegen ein ECHTES Freistadtbuch und ein echtes
 * Buendnisbuch, die Ablage mit einem Stoerschalter.
 */
@DisplayName("Buendnisse - Behebung der Pruefer-Befunde (Bahn A, A39)")
class BuendnisBehebungBahnATest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final UUID ANNA = new UUID(0L, 0xA1L);
    private static final UUID BERT = new UUID(0L, 0xB1L);
    private static final Instant JETZT = Instant.parse("2026-12-11T12:00:00Z");
    private static final long KONTO = 10_000_000L;

    private final AtomicBoolean kaputt = new AtomicBoolean();
    private final SpeicherBuendnisse lager = new SpeicherBuendnisse();
    /** Die Ablage mit Stoerschalter: an, wirft jeder Aufruf - wie eine weggebrochene Verbindung. */
    private final Buendnisablage ablage = (Buendnisablage) Proxy.newProxyInstance(
            Buendnisablage.class.getClassLoader(), new Class<?>[] {Buendnisablage.class},
            (eigen, m, a) -> {
                if (kaputt.get()) {
                    throw new IllegalStateException("Verbindung weg");
                }
                try {
                    return m.invoke(lager, a);
                } catch (InvocationTargetException wurf) {
                    throw wurf.getCause();
                }
            });
    private final SpeicherKasse kasse = new SpeicherKasse(KONTO);
    private final Speicherzug zug = new Speicherzug();
    private final Freistadtbuch freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(),
            new SpeicherLager(), kasse, new Stadtkasse(new SpeicherKasse(0L)),
            Warpverzeichnis.ausWelten(List.of("kornmark", "altfurt", "freistaedte")),
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Kosmetikattrappe(), zug);
    private final Buendnisbuch buch = new Buendnisbuch(ablage, kasse, zug,
            () -> new Buendniswerte(true, 5_000L, 1_000L, 3, 24, 3, 30), () -> JETZT);
    private final List<String> protokoll = new ArrayList<>();
    private final List<UUID> gesprochen = new ArrayList<>();
    private final List<Component> annaLiest = new ArrayList<>();
    private final List<Component> bertLiest = new ArrayList<>();

    private final Parzelle annastadt = stadt(ANNA, "annastadt");
    private final Parzelle bertstadt = stadt(BERT, "bertstadt");
    private final Spielerprobe anna = new Spielerprobe("Anna", ANNA, BuendnisBefehle.RECHT)
            .anOrt(mitte(annastadt)).schreibtNach(annaLiest);
    private final Spielerprobe bert = new Spielerprobe("Bert", BERT, BuendnisBefehle.RECHT)
            .anOrt(mitte(bertstadt)).schreibtNach(bertLiest);
    private final BuendnisBefehle befehle = new BuendnisBefehle(() -> buch, () -> freistaedte,
            () -> WELT, SPRACHE, wer -> List.of(), Runnable::run,
            () -> List.of(anna.spieler(), bert.spieler()), logger(), gesprochen::add);

    private Parzelle stadt(UUID wer, String name) {
        freistaedte.gruende(WELT, wer, name, 99);
        return freistaedte.staedte(WELT).stream().filter(s -> s.gehoert(wer)).findFirst()
                .orElseThrow();
    }

    private Location mitte(Parzelle stadt) {
        return new Location(null, freistaedte.plan().feldMitte(stadt.x()), 64,
                freistaedte.plan().feldMitte(stadt.z()));
    }

    private Logger logger() {
        Logger l = Logger.getAnonymousLogger();
        l.setUseParentHandlers(false);
        l.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokoll.add(satz.getMessage());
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

    private static List<String> bild(List<Component> zeilen) {
        return zeilen.stream().map(Sprachprobe::bild).toList();
    }

    private static String letzte(List<Component> zeilen) {
        return Sprachprobe.bild(zeilen.get(zeilen.size() - 1));
    }

    private static String bild(BuendnisSatz satz, Einsatz einsatz) {
        return Sprachprobe.bild(SPRACHE.bau(satz, 1L, einsatz).get(0));
    }

    private Befehlsprobe probe() {
        return new Befehlsprobe(List.of(befehle.buendnis()));
    }

    @Test
    @DisplayName("39a-15 Rueckfrage: gruenden, umbenennen, aufloesen und austreten nennen erst"
            + " Gebuehr oder Folgen; erst mit bestaetigen bucht und schreibt das Buch")
    void rueckfrage() throws Exception {
        Befehlsprobe p = probe();
        long konto = kasse.guthaben(ANNA);
        p.tippe("buendnis gruenden Hanse", anna);
        assertEquals(bild(BuendnisSatz.FRAGE_GRUENDEN, Einsatz.von("buendnis", "Hanse")
                .mit("kosten", SPRACHE.betrag(5_000L))), letzte(annaLiest));
        assertEquals(konto, kasse.guthaben(ANNA), "die Rueckfrage bucht nichts");
        assertTrue(buch.vonStadt(annastadt.kasse()).isEmpty(), "und gruendet nichts");
        p.tippe("buendnis gruenden Hanse bestaetigen", anna);
        assertEquals(konto - 5_000L, kasse.guthaben(ANNA));
        assertEquals("Hanse", buch.vonStadt(annastadt.kasse()).orElseThrow().name());

        p.tippe("buendnis umbenennen Bund", anna);
        assertEquals(bild(BuendnisSatz.FRAGE_UMBENENNEN, Einsatz.von("buendnis", "Bund")
                .mit("kosten", SPRACHE.betrag(1_000L))), letzte(annaLiest));
        assertEquals("Hanse", buch.vonStadt(annastadt.kasse()).orElseThrow().name());
        p.tippe("buendnis umbenennen Bund bestaetigen", anna);
        assertEquals("Bund", buch.vonStadt(annastadt.kasse()).orElseThrow().name());
        assertEquals(konto - 6_000L, kasse.guthaben(ANNA));

        p.tippe("buendnis austreten", anna);
        assertEquals(bild(BuendnisSatz.FRAGE_AUSTRETEN, Einsatz.keine()), letzte(annaLiest));
        p.tippe("buendnis aufloesen", anna);
        assertEquals(bild(BuendnisSatz.FRAGE_AUFLOESEN, Einsatz.keine()), letzte(annaLiest));
        assertTrue(buch.vonStadt(annastadt.kasse()).isPresent(), "ohne bestaetigen: besteht");
        p.tippe("buendnis aufloesen bestaetigen", anna);
        assertTrue(buch.vonStadt(annastadt.kasse()).isEmpty());
        // Austreten mit bestaetigen: die letzte Stadt loest auf.
        buch.gruende(annastadt, ANNA, "Hanse");
        p.tippe("buendnis austreten bestaetigen", anna);
        assertTrue(buch.vonStadt(annastadt.kasse()).isEmpty());
    }

    @Test
    @DisplayName("39a-16 Stoerung im Buendnis-Chat: Umschalter bleibt an, der Spieler liest"
            + " GESTOERT, nichts geht hinaus und nichts steht als Chatzeile im Protokoll")
    void stoerungHaeltDenUmschalter() {
        buch.gruende(annastadt, ANNA, "Hanse");
        befehle.schalte(anna.spieler());
        assertTrue(befehle.umgeschaltet(ANNA), "Zustand hergestellt: Umschalter an");
        kaputt.set(true);
        befehle.sprich(anna.spieler(), "vertraulich");
        assertTrue(befehle.umgeschaltet(ANNA), "eine Stoerung ist nicht 'kein Buendnis'");
        assertEquals(bild(BuendnisSatz.GESTOERT, Einsatz.keine()), letzte(annaLiest));
        assertFalse(bild(annaLiest).stream().anyMatch(z -> z.contains("vertraulich")));
        assertFalse(protokoll.stream().anyMatch(z -> z.startsWith("[Buendnis ")));
        // Gegenrichtung: wirklich kein Buendnis - dann geht der Umschalter aus.
        kaputt.set(false);
        lager.trageAus(annastadt.kasse());
        befehle.sprich(anna.spieler(), "noch da?");
        assertFalse(befehle.umgeschaltet(ANNA));
        assertEquals(bild(BuendnisSatz.CHAT_KEIN_BUENDNIS, Einsatz.keine()),
                letzte(annaLiest));
    }

    @Test
    @DisplayName("39a-17 Abmelden vergisst den Umschalter")
    void abmeldenVergisst() {
        buch.gruende(annastadt, ANNA, "Hanse");
        befehle.schalte(anna.spieler());
        assertTrue(befehle.umgeschaltet(ANNA));
        LeihrennenTest.zustellen(new PlayerQuitEvent(anna.spieler(), Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED), befehle);
        assertFalse(befehle.umgeschaltet(ANNA));
    }

    @Test
    @DisplayName("39a-18 Buendnis-Chat steht im Protokoll; der Umschalter-Weg meldet SPRECHEN,"
            + " der Befehlsweg nicht doppelt")
    void protokollUndMessung() {
        buch.gruende(annastadt, ANNA, "Hanse");
        befehle.sprich(anna.spieler(), "hallo zusammen");
        assertEquals(List.of("[Buendnis Hanse] Anna: hallo zusammen"), protokoll);
        assertEquals(List.of(), gesprochen, "Befehlsweg: zaehlt schon ueber die Messwache");
        befehle.schalte(anna.spieler());
        AsyncChatEvent zeile = new AsyncChatEvent(true, anna.spieler(), new HashSet<>(),
                ChatRenderer.defaultRenderer(), Component.text("umgeschaltet"),
                Component.text("umgeschaltet"), null);
        LeihrennenTest.zustellen(zeile, befehle);
        assertTrue(zeile.isCancelled());
        assertEquals(List.of(ANNA), gesprochen);
        assertEquals("[Buendnis Hanse] Anna: umgeschaltet", protokoll.get(1));
    }

    @Test
    @DisplayName("39a-19 ZU_WENIG_GELD nennt den Betrag DIESER Tat - Umbenennen nicht die"
            + " Gruendung")
    void zuWenigGeldBetrag() {
        Buendniswerte w = new Buendniswerte(true, 50_000L, 10_000L, 3, 24, 5, 30);
        List<String> zeilen = bild(BuendnisBefehle.antwortZeilen(SPRACHE,
                new Buendnisbuch.Entscheid(Buendnisbuch.Bescheid.ZU_WENIG_GELD,
                        Optional.empty(), 10_000L, Optional.empty()), w));
        assertEquals(List.of(bild(BuendnisSatz.ZU_WENIG_GELD,
                Einsatz.von("kosten", SPRACHE.betrag(10_000L)))), zeilen);
        assertFalse(zeilen.get(0).contains(SPRACHE.betrag(50_000L)));
    }

    @Test
    @DisplayName("39a-20 Vervollstaendigung: annehmen und ablehnen schlagen die Einladungen an"
            + " die eigene Stadt vor - aus dem Speicher, auch nach einer Umbenennung")
    void vervollstaendigung() {
        buch.gruende(annastadt, ANNA, "Hanse");
        assertEquals(Buendnisbuch.Bescheid.EINGELADEN,
                buch.ladeEin(annastadt, ANNA, bertstadt).bescheid());
        Befehlsprobe p = probe();
        assertEquals(List.of("Hanse"), p.vorschlaege("buendnis annehmen ", bert));
        assertEquals(List.of("Hanse"), p.vorschlaege("buendnis ablehnen H", bert));
        assertEquals(List.of(), p.vorschlaege("buendnis annehmen ", anna), "nicht eingeladen");
        kaputt.set(true);
        assertEquals(List.of("Hanse"), p.vorschlaege("buendnis annehmen ", bert),
                "ohne Ablage");
        kaputt.set(false);
        buch.benenne(annastadt, ANNA, "Bund");
        assertEquals(List.of("Bund"), p.vorschlaege("buendnis annehmen ", bert));
    }
}
