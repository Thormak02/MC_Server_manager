package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Kosmetikstueck;
import de.freimarken.kern.Kosmetikwerte;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Chatzeile eines geschmueckten Spielers - gebaut von dem Renderer, den die Wache
 * setzt, und gelesen so, wie der Server ihn ruft.
 *
 * <p>Das Ereignis ist ohne Server baubar (gemessen am 25.11.2026); geprueft wird darum
 * nicht eine Hilfsmethode, sondern der Zweig selbst: Setzt er einen Renderer, und was
 * kommt heraus, wenn man ihn ruft?
 */
@DisplayName("Die Chatwache")
class ChatwacheTest {

    private static final Instant AM = Instant.parse("2026-12-02T10:00:00Z");

    private final List<LogRecord> protokolliert = new ArrayList<>();
    private final Kosmetikattrappe ablage = new Kosmetikattrappe();
    private final Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1701));
    private final Map<UUID, Player> da = new LinkedHashMap<>();
    private final Kosmetikwerte.Anzeige[] anzeige = {new Kosmetikwerte.Anzeige(true, true,
            true)};

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    /**
     * Die Vorgabe - mit einer Laufspur darin [K6]. Eine Spur zeigt nichts im Chat, und
     * genau das braucht die Probe, die einen Schnappschuss ohne Chatwirkung herstellen will.
     */
    private static final Kosmetikwerte MIT_SPUR = Kosmetikwerte.VORGABE;

    private Kosmetikstand stand(Sprache sprache) {
        return new Kosmetikstand(ablage, () -> MIT_SPUR, sprache,
                new Namensschild(new Brettprobe()::brett,
                        NamensschildTest.faenger(new ArrayList<>())),
                da::get, da::values, NamensschildTest.faenger(new ArrayList<>()));
    }

    private void traegt(Kosmetikart art, String posten) {
        ablage.echte().erwirb(new Kosmetikstueck(anna.kennung(), art, posten,
                anna.kennung(), 3L, AM));
        ablage.echte().waehle(anna.kennung(), art, posten);
    }

    private AsyncChatEvent zeile(String getippt) {
        return new AsyncChatEvent(true, anna.spieler(), new HashSet<>(),
                ChatRenderer.defaultRenderer(), Component.text(getippt),
                Component.text(getippt), null);
    }

    /** Laesst die Wache das Ereignis sehen und ruft danach den Renderer, wie der Server. */
    private Component gerendert(Sprache sprache, String getippt) {
        Kosmetikstand stand = stand(sprache);
        stand.erneuere(anna.spieler());
        AsyncChatEvent ereignis = zeile(getippt);
        new Chatwache(stand, () -> anzeige[0], sprache,
                NamensschildTest.faenger(protokolliert)).beimChat(ereignis);
        return ereignis.renderer().render(anna.spieler(), Component.text("Anna"),
                ereignis.message(), Audience.empty());
    }

    @Test
    @DisplayName("1 - Titel, Name in seiner Farbe und Nachricht in der Chatfarbe")
    void geschmueckteZeile() {
        traegt(Kosmetikart.TITEL, "titel-wanderer");
        traegt(Kosmetikart.NAMENSFARBE, "namensfarbe-gold");
        traegt(Kosmetikart.CHATFARBE, "chatfarbe-himmel");

        Component zeile = gerendert(Sprachprobe.spracheAusDemJar(), "Hallo");

        assertEquals("[Wanderer] <Anna> Hallo", Sprachprobe.nurText(zeile));
        assertEquals("&#6e7a82[&#edf1f3Wanderer&#6e7a82] &r<&6Anna&r> &#9fd3ffHallo", Sprachprobe.bild(zeile));
    }

    @Test
    @DisplayName("2 - ein Tag oder eine Marke im Chat bleibt woertlich")
    void spielertextBleibtWoertlich() {
        traegt(Kosmetikart.TITEL, "titel-wanderer");

        Component zeile = gerendert(Sprachprobe.spracheAusDemJar(), "<red>x {name}");

        assertEquals("[Wanderer] <Anna> <red>x {name}", Sprachprobe.nurText(zeile));
    }

    @Test
    @DisplayName("3 - ein kaputter Satz ergibt die Zeile ohne Schmuck, mit EINER Protokollzeile")
    void kaputterSatzErgibtVanilla() {
        traegt(Kosmetikart.TITEL, "titel-wanderer");
        // Eine Umbruchmarke in der Chatzeile - die Ladepruefung weist sie in der Datei des
        // Betreibers ab; hier steht sie im Buch, als waere sie durchgekommen.
        Sprache kaputt = Sprachprobe.mitZeilen(Map.of(KosmetikSatz.ANZEIGE_CHAT.pfad(),
                "{titel}\n\\<{name}> {nachricht}"));

        Component erste = gerendert(kaputt, "Hallo");
        Component zweite = gerendert(kaputt, "Noch einmal");

        assertTrue(erste instanceof TranslatableComponent, "bekommen: " + erste);
        TranslatableComponent vanilla = (TranslatableComponent) erste;
        assertEquals("chat.type.text", vanilla.key());
        assertEquals(List.of("Anna", "Hallo"), vanilla.arguments().stream()
                .map(wert -> Sprachprobe.nurText(wert.asComponent())).toList());
        assertTrue(zweite instanceof TranslatableComponent);
        // Je Wache EINE Zeile - hier sind es zwei Wachen, je eine Nachricht.
        assertEquals(2, protokolliert.stream()
                .filter(satz -> satz.getLevel() == Level.SEVERE).count());
        assertTrue(protokolliert.get(0).getMessage().contains("IllegalStateException"),
                protokolliert.get(0).getMessage());
    }

    @Test
    @DisplayName("3b - dieselbe Wache meldet einen kaputten Satz nur EINMAL")
    void kaputterSatzNurEinmal() {
        traegt(Kosmetikart.TITEL, "titel-wanderer");
        Sprache kaputt = Sprachprobe.mitZeilen(Map.of(KosmetikSatz.ANZEIGE_CHAT.pfad(),
                "{titel}\n\\<{name}> {nachricht}"));
        Kosmetikstand stand = stand(kaputt);
        stand.erneuere(anna.spieler());
        Chatwache wache = new Chatwache(stand, () -> anzeige[0], kaputt,
                NamensschildTest.faenger(protokolliert));
        Kosmetikstand.Schnappschuss bild = stand.bild(anna.kennung()).orElseThrow();

        wache.zeile(bild, Component.text("Anna"), Component.text("eins"));
        wache.zeile(bild, Component.text("Anna"), Component.text("zwei"));
        wache.zeile(bild, Component.text("Anna"), Component.text("drei"));

        assertEquals(1, protokolliert.stream()
                .filter(satz -> satz.getLevel() == Level.SEVERE).count(),
                "eine Zeile je Nachricht fluetete das Protokoll");
    }

    @Test
    @DisplayName("4 - wer nichts traegt oder anzeige.chat aus hat, behaelt seinen Renderer")
    void ohneSchmuckKeinRenderer() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Kosmetikstand stand = stand(sprache);
        stand.erneuere(anna.spieler());
        AsyncChatEvent ohne = zeile("Hallo");
        ChatRenderer vorher = ohne.renderer();
        new Chatwache(stand, () -> anzeige[0], sprache,
                NamensschildTest.faenger(protokolliert)).beimChat(ohne);
        assertSame(vorher, ohne.renderer(), "wer nichts traegt, bekommt keinen Renderer");

        // Nur eine Laufspur: Es GIBT einen Schnappschuss, aber nichts davon steht im Chat.
        // Erst dieser Zustand erreicht die Frage, ob der Schnappschuss den Chat betrifft.
        traegt(Kosmetikart.LAUFSPUR, "laufspur-herzen");
        stand.erneuere(anna.spieler());
        assertTrue(stand.bild(anna.kennung()).isPresent(), "die Vorbereitung");
        AsyncChatEvent nurSpur = zeile("Hallo");
        ChatRenderer spurVorher = nurSpur.renderer();
        new Chatwache(stand, () -> anzeige[0], sprache,
                NamensschildTest.faenger(protokolliert)).beimChat(nurSpur);
        assertSame(spurVorher, nurSpur.renderer(), "eine Laufspur aendert die Chatzeile nicht");

        traegt(Kosmetikart.TITEL, "titel-wanderer");
        stand.erneuere(anna.spieler());
        anzeige[0] = new Kosmetikwerte.Anzeige(false, true, true);
        AsyncChatEvent aus = zeile("Hallo");
        ChatRenderer auchVorher = aus.renderer();
        new Chatwache(stand, () -> anzeige[0], sprache,
                NamensschildTest.faenger(protokolliert)).beimChat(aus);
        assertSame(auchVorher, aus.renderer(), "anzeige.chat: false");

        // DIE GEGENRICHTUNG: Mit eingeschaltetem Chat bekommt er einen.
        anzeige[0] = new Kosmetikwerte.Anzeige(true, true, true);
        AsyncChatEvent an = zeile("Hallo");
        ChatRenderer zuletzt = an.renderer();
        new Chatwache(stand, () -> anzeige[0], sprache,
                NamensschildTest.faenger(protokolliert)).beimChat(an);
        assertTrue(zuletzt != an.renderer(), "mit Schmuck und Chat an gibt es einen Renderer");
    }

    @Test
    @DisplayName("5 - nur eine Chatfarbe: der Rahmen ist der ohne Plugin, nur die Nachricht farbig")
    void nurChatfarbe() {
        traegt(Kosmetikart.CHATFARBE, "chatfarbe-gold");

        Component zeile = gerendert(Sprachprobe.spracheAusDemJar(), "Hallo");

        assertEquals("<Anna> Hallo", Sprachprobe.nurText(zeile),
                "ohne Titel zeichengleich mit dem Bild ohne Plugin");
        assertEquals("<Anna> &6Hallo", Sprachprobe.bild(zeile));
    }
}
