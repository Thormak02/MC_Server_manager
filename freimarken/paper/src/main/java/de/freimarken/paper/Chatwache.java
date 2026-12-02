package de.freimarken.paper;

import de.freimarken.kern.Kosmetikwerte;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Titel, Namensfarbe und Chatfarbe in der Chatzeile (Plan 15 Zeile 18a).
 *
 * <p><b>Sie setzt NUR den Renderer.</b> Kein Abbruch, keine geaenderte Nachricht, kein
 * Blick in die Ablage: Ob eine Zeile gesendet wird, entscheiden die Wachen davor - die
 * Strafwache und die Gutscheinwache hoeren auf LOWEST, diese auf HIGH und nur fuer Zeilen,
 * die keine abgesagt hat. Gelesen wird ausschliesslich der {@link Kosmetikstand}; diese
 * Wache laeuft im Chatfaden, und die eine Datenbankverbindung gehoert dem Hauptfaden.
 *
 * <p><b>Wer nichts traegt, bekommt keinen Renderer</b> - seine Zeile ist die, die sie
 * ohne dieses Plugin waere. Mit {@code anzeige.chat: false} gilt das fuer alle; ein
 * eigenes Chat-Plugin hat dann den Chat fuer sich, und die Namensfarbe kommt ueber den
 * Anzeigenamen trotzdem an.
 *
 * <p><b>Niemand scheitert am Chatten, nur weil eine Sprachzeile kaputt ist.</b> Wirft der
 * Bau der Zeile, gilt das Bild ohne Schmuck ({@code <Name> Text}), und EINE Zeile im
 * Protokoll sagt es - nicht eine je Nachricht.
 */
final class Chatwache implements Listener {

    private final Kosmetikstand stand;
    private final Supplier<Kosmetikwerte.Anzeige> anzeige;
    private final Sprache sprache;
    private final Logger protokoll;
    private final AtomicBoolean gemeldet = new AtomicBoolean();

    /**
     * @param anzeige wo Titel und Farben erscheinen - beim Gebrauch gefragt, damit ein
     *                Neuladen sofort wirkt
     */
    Chatwache(Kosmetikstand stand, Supplier<Kosmetikwerte.Anzeige> anzeige, Sprache sprache,
              Logger protokoll) {
        if (stand == null || anzeige == null || sprache == null || protokoll == null) {
            throw new IllegalArgumentException("Die Chatwache braucht Stand, Anzeige,"
                    + " Sprache und Protokoll");
        }
        this.stand = stand;
        this.anzeige = anzeige;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimChat(AsyncChatEvent ereignis) {
        Optional<Kosmetikstand.Schnappschuss> bild =
                stand.bild(ereignis.getPlayer().getUniqueId());
        if (bild.isEmpty() || !bild.get().imChat() || !anzeige.get().chat()) {
            return;
        }
        Kosmetikstand.Schnappschuss geschmueckt = bild.get();
        ereignis.renderer(ChatRenderer.viewerUnaware((quelle, anzeigename, nachricht)
                -> zeile(geschmueckt, anzeigename, nachricht)));
    }

    /**
     * Die Chatzeile eines geschmueckten Spielers - oder, wenn sie sich nicht bauen laesst,
     * die ohne Schmuck.
     */
    Component zeile(Kosmetikstand.Schnappschuss bild, Component anzeigename,
                    Component nachricht) {
        try {
            Component gefaerbt = bild.chatfarbe()
                    .map(stil -> nachricht.colorIfAbsent(stil.color()))
                    .orElse(nachricht);
            return sprache.zeileMitTeilen(KosmetikSatz.ANZEIGE_CHAT, Map.of(
                    "titel", bild.titel(), "name", bild.name(), "nachricht", gefaerbt));
        } catch (RuntimeException fehler) {
            if (gemeldet.compareAndSet(false, true)) {
                protokoll.severe("Die Chatzeile mit Titel und Farben liess sich nicht"
                        + " bauen (" + KosmetikSatz.ANZEIGE_CHAT.pfad() + ") - "
                        + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                        + ". Geschmueckte Spieler chatten weiter, aber ohne Schmuck. Diese"
                        + " Zeile kommt bis zum naechsten Start nur einmal.");
            }
            return Component.translatable("chat.type.text", anzeigename, nachricht);
        }
    }
}
