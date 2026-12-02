package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gutscheincode;
import de.freimarken.kern.Gutscheinwerte;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Kein Gutscheincode im Chat und in keinem Befehl, der an viele sendet - durch den echten
 * Ereigniszweig (Punkt 33 der Shop-Sichtung; Gutachten g4, Funde 1 und 2; Gutachten r3,
 * Fund 1).
 *
 * <p>Beide Ereignisse lassen sich ohne Server bauen: {@code AsyncChatEvent} (gemessen am
 * 25.11.2026) und {@code PlayerCommandPreprocessEvent} in der DREISTELLIGEN Form mit einer
 * Empfaengermenge - nur die zweistellige fragt den Spieler nach seinem Server, und
 * {@code MesswacheTest} baut die dreistellige seit dem 07.11.2026. Jede Probe laeuft darum
 * durch {@link Gutscheinwache#beimSprechen} oder {@link Gutscheinwache#beimBefehl} und
 * liest, was danach am Ereignis und in der Mitschrift steht: Ein Zweig, der stumm leer
 * wird oder seine Bedingung umdreht, faellt hier um, und keine Probe liest den Quelltext.
 * Ob Konsole und {@code latest.log} nach dem Abbruch wirklich leer bleiben, sagt erst der
 * Probeserver.
 */
@DisplayName("Die Gutscheinwache im Chat")
class GutscheinwacheTest {

    private final List<Component> gesendet = new ArrayList<>();
    private final Gutscheinwerte[] werte = {Gutscheinwerte.VORGABE};
    private Gutscheinwache wache;
    private Spielerprobe cara;

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void frisch() {
        gesendet.clear();
        werte[0] = Gutscheinwerte.VORGABE;
        wache = new Gutscheinwache(Sprachprobe.spracheAusDemJar(), () -> werte[0]);
        cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(1802)).schreibtNach(gesendet);
    }

    private AsyncChatEvent zeile(String getippt, String gesendetWuerde) {
        return new AsyncChatEvent(true, cara.spieler(), new HashSet<>(),
                ChatRenderer.defaultRenderer(), Component.text(gesendetWuerde),
                Component.text(getippt), null);
    }

    private AsyncChatEvent zeile(String text) {
        return zeile(text, text);
    }

    /**
     * Ein getippter Befehl - in der DREISTELLIGEN Form: Die zweistellige holt sich die
     * Empfaenger ueber den Server des Spielers, und den gibt es in einer Probe nicht.
     */
    private PlayerCommandPreprocessEvent befehl(String getippt) {
        return new PlayerCommandPreprocessEvent(cara.spieler(), getippt, new HashSet<>());
    }

    private static String klartext(Component nachricht) {
        return PlainTextComponentSerializer.plainText().serialize(nachricht);
    }

    private String bild() {
        return String.join("\n", cara.chatBild());
    }

    @Test
    @DisplayName("1 - eine Zeile mit Code: abgebrochen, geschwaerzt, und der Spieler liest den Weg ueber /gutschein")
    void mitCode() {
        AsyncChatEvent ereignis = zeile("mein code ist ABCD-EFGH-JKLM-NPQR, viel spass");

        wache.beimSprechen(ereignis);

        assertTrue(ereignis.isCancelled(), "die Zeile darf nicht hinausgehen");
        assertEquals("****", klartext(ereignis.message()),
                "wer sie danach doch liest oder freigibt, liest keinen Code");
        assertTrue(bild().contains("nicht gesendet") && bild().contains("/gutschein <code>"),
                bild());
        // Neutral gefasst (Gutachten g4, Fund 2): Auch ein harmloser Satz kann die Form
        // haben - der Satz behauptet nicht, es SEI ein Code.
        assertTrue(bild().contains("aussieht wie ein Gutscheincode"), bild());
        assertFalse(bild().contains("EFGH"), "der Satz nennt den Code nicht: " + bild());
    }

    @Test
    @DisplayName("2 - eine Zeile ohne Code geht unberuehrt durch, und niemand liest etwas")
    void ohneCode() {
        // DIE GEGENRICHTUNG: Ohne sie waere Probe 1 auch gruen, wenn die Wache JEDE
        // Zeile abbraeche.
        AsyncChatEvent ereignis = zeile("hallo zusammen, wer kommt mit zum Markt?");
        Component vorher = ereignis.message();

        wache.beimSprechen(ereignis);

        assertFalse(ereignis.isCancelled());
        assertSame(vorher, ereignis.message());
        assertEquals(List.of(), gesendet);
    }

    @Test
    @DisplayName("3 - auch ein schon abgebrochenes Ereignis wird geschwaerzt")
    void schonAbgebrochen() {
        // Den Abbruch eines anderen Plugins kann ein drittes wieder aufheben - dann ginge
        // die Zeile roh hinaus. Eine Wache, die abgebrochene Ereignisse ueberspringt,
        // liesse genau das zu.
        AsyncChatEvent ereignis = zeile("ABCD-EFGH-JKLM-NPQR");
        ereignis.setCancelled(true);

        wache.beimSprechen(ereignis);

        assertTrue(ereignis.isCancelled());
        assertEquals("****", klartext(ereignis.message()));
        assertTrue(bild().contains("nicht gesendet"), bild());
    }

    @Test
    @DisplayName("4 - der Code nur in der getippten ODER nur in der verzierten Nachricht")
    void beideNachrichten() {
        // Ein Plugin, das die Zeile vorher verziert hat, darf den Code nicht verstecken -
        // und eine Verzierung, die ihn hineinbringt, auch nicht. Der Code steht MITTEN in
        // der Zeile (Gutachten r3, Fund 1): Eine Erkennung, die nur eine Zeile aus nichts
        // als einem Code erkennt, finge den nackten Code und liesse jeden verzierten durch.
        AsyncChatEvent getippt = zeile("mein code ABCD-EFGH-JKLM-NPQR, viel spass",
                "[verziert]");
        wache.beimSprechen(getippt);
        assertTrue(getippt.isCancelled(), "der Code stand in der GETIPPTEN Nachricht");

        AsyncChatEvent verziert = zeile("[getippt]", "<Cara> ABCD-EFGH-JKLM-NPQR");
        wache.beimSprechen(verziert);
        assertTrue(verziert.isCancelled(), "der Code stand in der VERZIERTEN Nachricht");
    }

    @Test
    @DisplayName("5 - beide Zweige hoeren auf LOWEST und auch auf abgebrochene Ereignisse")
    void prioritaet() throws NoSuchMethodException {
        // So frueh, dass kein anderes Plugin die Zeile vorher liest - und auf MONITOR
        // waere sie schon unterwegs.
        for (var griff : new EventHandler[] {
                Gutscheinwache.class.getMethod("beimSprechen", AsyncChatEvent.class)
                        .getAnnotation(EventHandler.class),
                Gutscheinwache.class.getMethod("beimBefehl",
                        PlayerCommandPreprocessEvent.class).getAnnotation(EventHandler.class)}) {
            assertEquals(EventPriority.LOWEST, griff.priority());
            assertFalse(griff.ignoreCancelled());
        }
    }

    @Test
    @DisplayName("6 - jede Form, die /gutschein annimmt, ist im Chat ein Treffer")
    void jedeAngenommeneForm() {
        // DIESELBE RECHNUNG: /gutschein prueft mit Befehlszeile.CODEBLOCK, die Wache mit
        // Befehlszeile.enthaeltCode (Fenster-Vereinigung, ohne UUID). Nimmt /gutschein eine
        // Form an, die die Wache nicht faengt, stuende ein gueltiger Code im Chat.
        List<String> formen = List.of("ABCD-EFGH-JKLM-NPQR", "abcd efgh jklm npqr",
                "23456789WXYZ2345", "ABCD - EFGH - JKLM - NPQR", "abcd-EFGH jklm-NPQR",
                "  ABCD-EFGH-JKLM-NPQR  ");
        for (String form : formen) {
            assertTrue(Gutscheincode.normalisiere(form).isPresent(),
                    "/gutschein nimmt " + form + " nicht an - dann gehoert sie nicht hierher");
            for (String text : new String[] {form, "mein code: " + form + " - danke!",
                    "<Anna> " + form}) {
                AsyncChatEvent ereignis = zeile(text);
                wache.beimSprechen(ereignis);
                assertTrue(ereignis.isCancelled(), text);
            }
        }
        // Wortgleich mit der Chatzeile in den Proben des Managers (test_log_maske.py).
        AsyncChatEvent chat = zeile("mein gutschein ist abcd efgh jklm npqr danke");
        wache.beimSprechen(chat);
        assertTrue(chat.isCancelled());
    }

    @Test
    @DisplayName("7 - was /gutschein nicht annimmt, bleibt ein Satz")
    void keinCode() {
        // Gutachten g4, Fund 2: Vorher trennte jedes Zeichen ausser Buchstabe und Ziffer,
        // und "ganz egal, auch wenn du willst" wurde verschluckt - eine Form, die
        // /gutschein nie annahm. Jetzt trennen nur Leerzeichen und Strich.
        for (String text : new String[] {"hallo zusammen", "/gutschein", "ABCD-EFGH-JKLM",
                "ABCDEFGHJKLMNPQRS", "ABCD-EFGH-JKLM-NPQ0", "ich habe 1000 Goldmark",
                "ABCD-EFGH-JKLM-NPQRX", "ganz egal, auch wenn du willst",
                "ganz kurz: wann kann ich kommen", "ABCD.EFGH.JKLM.NPQR",
                "meine UUID ist 2345abcd-6789-abcd-ef23-456789abcdef", ""}) {
            assertTrue(Gutscheincode.normalisiere(text).isEmpty(), text);
            AsyncChatEvent ereignis = zeile(text);
            wache.beimSprechen(ereignis);
            assertFalse(ereignis.isCancelled(), text);
        }
        assertEquals(List.of(), gesendet);
    }

    @Test
    @DisplayName("8 - ein Befehl, der an viele sendet, mit Code: abgebrochen, geschwaerzt, und der Spieler liest den Weg")
    void befehlAnViele() {
        // Gutachten g4, Fund 1: /me CODE loest kein Chatereignis aus, und Vanilla sendet
        // die Zeile an alle. Durch den echten Zweig (Gutachten r3, Fund 1), und
        // ausgeschrieben, was danach in der Nachricht steht - das erste Wort wie getippt
        // und die Sternchen: Hebt ein drittes Plugin den Abbruch auf, sendet es nur sie.
        String[][] faelle = {
            {"/me ABCD-EFGH-JKLM-NPQR", "/me ****"},
            {"/say mein code: abcd efgh jklm npqr", "/say ****"},
            {"/teammsg 23456789WXYZ2345 fuer euch", "/teammsg ****"},
            {"/tm ABCD - EFGH - JKLM - NPQR", "/tm ****"},
            {"/minecraft:me ABCD-EFGH-JKLM-NPQR", "/minecraft:me ****"},
            {"/ME ABCD-EFGH-JKLM-NPQR", "/ME ****"},
        };
        for (String[] fall : faelle) {
            gesendet.clear();
            cara.vergessen();
            PlayerCommandPreprocessEvent ereignis = befehl(fall[0]);

            wache.beimBefehl(ereignis);

            assertTrue(ereignis.isCancelled(), fall[0] + " darf nicht hinausgehen");
            assertEquals(fall[1], ereignis.getMessage(), fall[0]);
            // EIN Satz an den Sprecher, und er nennt den Code nicht.
            assertEquals(1, gesendet.size(), fall[0] + ": " + bild());
            assertTrue(bild().contains("nicht gesendet") && bild().contains("/gutschein <code>"),
                    fall[0] + ": " + bild());
            assertFalse(bild().toUpperCase().contains("EFGH") || bild().contains("WXYZ"),
                    "der Satz nennt den Code nicht: " + bild());
            // Eingeloest ist nichts: Die Wache tippt fuer ihn keinen Befehl.
            assertEquals(List.of(), cara.gefuehrt(), fall[0]);
        }
    }

    @Test
    @DisplayName("9 - /msg an EINEN Empfaenger bleibt frei, und ein Befehl ohne Code auch")
    void freieBefehle() {
        // Entscheidung des Betreibers: Einen Code privat weiterzugeben ist erlaubt; die
        // Befehlszeile im Protokoll schwaerzt der Befehlsfilter. DIE GEGENRICHTUNG zu
        // Probe 8: Ohne sie waere jene auch gruen, wenn die Wache JEDEN Befehl abbraeche.
        for (String getippt : new String[] {"/msg Bob ABCD-EFGH-JKLM-NPQR",
                "/tell Bob ABCD-EFGH-JKLM-NPQR", "/w Bob ABCD-EFGH-JKLM-NPQR",
                "/gutschein ABCD-EFGH-JKLM-NPQR", "/me hallo", "/me winkt", "/me",
                "/say ganz egal, auch", "/me ABCD.EFGH.JKLM.NPQR", "", null}) {
            PlayerCommandPreprocessEvent ereignis = befehl(getippt);

            wache.beimBefehl(ereignis);

            assertFalse(ereignis.isCancelled(), String.valueOf(getippt));
            assertSame(getippt, ereignis.getMessage(), "unberuehrt: " + getippt);
        }
        assertEquals(List.of(), gesendet, "kein Satz an den Sprecher");
        assertEquals(List.of(), cara.gefuehrt());
    }

    @Test
    @DisplayName("10 - die Liste kommt aus den Werten, gilt in jeder Schreibung und nach dem Neuladen")
    void listeAusDenWerten() {
        // Die Wache fragt die Werte bei JEDEM Befehl - ein nachgetragener Rundruf wirkt
        // mit dem Neuladen, und ein weggenommener Name wird frei. Der Eintrag steht in
        // ANDERER Schreibung als das Getippte: Beide Seiten gehen durch Befehlsname, mit
        // und ohne Schraegstrich, Namensraum und Grossbuchstaben.
        werte[0] = Gutscheinwerte.VORGABE.mitWacheBefehle(List.of("/RundRuf"));
        for (String[] fall : new String[][] {
                {"/rundruf ABCD-EFGH-JKLM-NPQR", "/rundruf ****"},
                {"/RUNDRUF ABCD-EFGH-JKLM-NPQR", "/RUNDRUF ****"},
                {"/kanal:Rundruf ABCD-EFGH-JKLM-NPQR", "/kanal:Rundruf ****"}}) {
            PlayerCommandPreprocessEvent ereignis = befehl(fall[0]);
            wache.beimBefehl(ereignis);
            assertTrue(ereignis.isCancelled(), fall[0]);
            assertEquals(fall[1], ereignis.getMessage(), fall[0]);
        }
        PlayerCommandPreprocessEvent me = befehl("/me ABCD-EFGH-JKLM-NPQR");
        wache.beimBefehl(me);
        assertFalse(me.isCancelled(), "me steht nicht mehr in der Liste");

        werte[0] = Gutscheinwerte.VORGABE.mitWacheBefehle(List.of());
        PlayerCommandPreprocessEvent leer = befehl("/me ABCD-EFGH-JKLM-NPQR");
        wache.beimBefehl(leer);
        assertFalse(leer.isCancelled(), "eine leere Liste bewacht keinen Befehl");
        // Der Chat bleibt bewacht - dafuer gibt es keinen Schalter.
        AsyncChatEvent ereignis = zeile("ABCD-EFGH-JKLM-NPQR");
        wache.beimSprechen(ereignis);
        assertTrue(ereignis.isCancelled());

        assertThrows(IllegalArgumentException.class,
                () -> new Gutscheinwache(Sprachprobe.spracheAusDemJar(), null));
    }
}
