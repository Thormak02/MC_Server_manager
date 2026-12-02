package de.freimarken.paper;

import de.freimarken.kern.Befehlszeile;
import de.freimarken.kern.Gutscheinwerte;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

/**
 * Kein Gutscheincode im Chat und in keinem Befehl, der an viele sendet (Plan 12b.7;
 * Punkt 33 der Shop-Sichtung, Entscheidung des Betreibers vom 01.12.2026).
 *
 * <p><b>Warum es das braucht:</b> Tippt ein Spieler seinen Code OHNE Schraegstrich, ist es
 * kein Befehl, sondern eine Chatzeile - und die lesen alle Spieler, die Konsole,
 * {@code latest.log} und der Mitschnitt des Managers. Der {@link Befehlsfilter} sieht sie
 * nicht, er schwaerzt nur Befehlszeilen. Ein Code im Chat ist Geld fuer den, der zuerst
 * {@code /gutschein} tippt.
 *
 * <p><b>Abgebrochen und NICHT eingeloest.</b> Der Spieler liest statt seiner Zeile einen
 * Satz mit dem Weg ueber {@code /gutschein}. Einloesen aus dem Chat hiesse, einen Code
 * fuer den einzuloesen, der ihn gerade nennt - auch wenn er ihn nur weitergeben wollte.
 *
 * <p><b>Erkannt wird mit {@link Befehlszeile#enthaeltCode}</b>, irgendwo in der Zeile:
 * derselben Rechnung, mit der die Schwaerzung einen Code aus einer Befehlszeile nimmt und
 * die der Manager wortgleich auf jede Protokollzeile legt - Vierergruppen, getrennt nur
 * durch Leerzeichen oder Strich, also genau die Formen, die {@code /gutschein} annimmt.
 * Eine UUID ist kein Code. Ab und zu trifft sie einen harmlosen Satz aus vier Woertern mit
 * je vier Buchstaben; den schreibt der Spieler dann anders, und der Satz sagt darum
 * "sieht aus wie".
 *
 * <p><b>Befehle, die an MEHRERE senden</b> ({@code gutschein.wache-befehle}, ab Werk
 * {@code /me}, {@code /say}, {@code /teammsg}, {@code /tm}): {@code /me CODE} loest kein
 * Chatereignis aus, Vanilla sendet die Zeile an alle und schreibt sie roh ins Protokoll -
 * der Weg um diese Wache herum (Gutachten g4, Fund 1). {@code /msg}, {@code /tell} und
 * {@code /w} an EINEN Empfaenger bleiben frei: Einen Code privat weiterzugeben ist erlaubt,
 * und die Befehlszeile im Protokoll schwaerzt der {@link Befehlsfilter}.
 *
 * <p><b>{@link EventPriority#LOWEST}, und ein schon abgebrochenes Ereignis zaehlt mit</b>
 * ({@code ignoreCancelled = false}): Die Zeile soll durch kein anderes Plugin laufen, und
 * den Abbruch eines anderen koennte ein drittes wieder aufheben. Darum steht danach auch
 * nur noch {@link Befehlszeile#GESCHWAERZT} in der Nachricht - wer sie trotzdem liest oder
 * freigibt, liest keinen Code.
 *
 * <p><b>Die Grenze:</b> Was VOR dieser Wache liest, sieht die Zeile roh und kann sie
 * weitergeben, bevor die Wache abbricht - im Chat wie in einem bewachten Befehl. Das sind
 * Plugins auf dem Proxy (Velocity sieht Chat und Befehle, bevor sie hier ankommen, etwa
 * eine Chatbruecke ueber alle Server) und ein frueher geladenes Plugin, das wie diese
 * Wache an {@link EventPriority#LOWEST} hoert. Im Chat kommt jeder Zuhoerer am alten
 * {@code AsyncPlayerChatEvent} dazu: Paper ruft es VOR diesem Ereignis. Messen laesst sich
 * das nur auf dem Probeserver.
 */
final class Gutscheinwache implements Listener {

    private final Sprache sprache;

    private final Supplier<Gutscheinwerte> werte;

    Gutscheinwache(Sprache sprache, Supplier<Gutscheinwerte> werte) {
        if (sprache == null) {
            throw new IllegalArgumentException("Die Gutscheinwache braucht die Sprache");
        }
        if (werte == null) {
            throw new IllegalArgumentException("Die Gutscheinwache braucht ihre Werte -"
                    + " ohne sie kennt sie /me nicht");
        }
        this.sprache = sprache;
        this.werte = werte;
    }

    /**
     * Der Chat - eine Zeile mit einem Code geht nicht hinaus (die Grenze: was vor dieser
     * Wache liest, siehe oben).
     *
     * <p>Gefragt werden die Nachricht, wie sie getippt wurde, UND die, wie sie gesendet
     * wuerde: Ein Plugin, das sie vorher verziert hat, darf den Code nicht verstecken.
     * Dieser Zweig laeuft ausserhalb des Hauptfadens; er liest nur.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimSprechen(AsyncChatEvent ereignis) {
        if (!Befehlszeile.enthaeltCode(klartext(ereignis.originalMessage()))
                && !Befehlszeile.enthaeltCode(klartext(ereignis.message()))) {
            return;
        }
        ereignis.setCancelled(true);
        ereignis.message(Component.text(Befehlszeile.GESCHWAERZT));
        // An IHN und nicht an alle - und der Satz nennt den Code nicht.
        sende(ereignis.getPlayer(),
                sprache.bau(GutscheinSatz.IM_CHAT, 1L, Einsatz.keine()));
    }

    /**
     * Ein Befehl, der an viele sendet - mit einem Code darin geht er nicht hinaus.
     *
     * <p>Die Entscheidung steht in {@link #abgefangen}; hier wird abgebrochen, die
     * Nachricht geschwaerzt und dem Sprecher der Satz gesagt. Geprueft wird das durch das
     * echte Ereignis: {@code PlayerCommandPreprocessEvent} laesst sich in der dreistelligen
     * Form ohne Server bauen (nur die zweistellige fragt den Spieler nach seinem Server),
     * und {@code GutscheinwacheTest} liest danach Abbruch, Nachricht und Mitschrift.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimBefehl(PlayerCommandPreprocessEvent ereignis) {
        Optional<String> stattdessen = abgefangen(ereignis.getMessage());
        if (stattdessen.isEmpty()) {
            return;
        }
        ereignis.setCancelled(true);
        ereignis.setMessage(stattdessen.get());
        sende(ereignis.getPlayer(),
                sprache.bau(GutscheinSatz.IM_CHAT, 1L, Einsatz.keine()));
    }

    /**
     * Der Befehl, wie er nach dem Abbruch in der Nachricht steht - oder leer, wenn er
     * unberuehrt durchgeht.
     *
     * <p>Abgefangen wird nur ein BEWACHTER Befehl mit einem Code in seinen Argumenten.
     * Was danach in der Nachricht steht, ist das erste Wort, wie es getippt wurde, und
     * {@link Befehlszeile#GESCHWAERZT}: Hebt ein drittes Plugin den Abbruch auf, sendet
     * {@code /me} nur Sternchen.
     */
    private Optional<String> abgefangen(String getippt) {
        if (getippt == null || !werte.get().bewachtBefehl(getippt)) {
            return Optional.empty();
        }
        String rein = getippt.strip();
        int leer = rein.indexOf(' ');
        if (leer < 0 || !Befehlszeile.enthaeltCode(rein.substring(leer + 1))) {
            return Optional.empty();
        }
        return Optional.of(rein.substring(0, leer) + " " + Befehlszeile.GESCHWAERZT);
    }

    private static String klartext(Component nachricht) {
        return nachricht == null ? null
                : PlainTextComponentSerializer.plainText().serialize(nachricht);
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Player an, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            an.sendMessage(zeile);
        }
    }
}
