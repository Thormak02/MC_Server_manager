package de.freimarken.paper;

import java.util.Locale;
import java.util.function.Supplier;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

/**
 * Lenkt {@code /help} auf {@code /hilfe} um [10.12.2026, F32] - abschaltbar mit
 * {@code hilfe.help-umlenken}.
 *
 * <p><b>Warum eine Umlenkung und kein zweiter Name:</b> Den Namen {@code help} hat der
 * Server selbst. Ein zweiter Anbieter landete im Namensraum des Plugins, und wer
 * {@code /help} tippt, bekaeme weiter die alphabetische Wand von Paper (gemessen, siehe
 * die Anmeldung von {@code /hilfe} im Plugin). Umgeschrieben wird darum die getippte
 * Zeile, bevor der Server sie liest.
 *
 * <p><b>Eine eigene kleine Wache:</b> Die drei vorhandenen Zuhoerer an diesem Ereignis
 * ({@link Gutscheinwache}, {@link Strafwache}, {@link Messwache}) haben je genau eine
 * Aufgabe - Codesperre, Stummschaltung, Messung. Keiner ist ein allgemeiner Ort fuer
 * Umschreibungen, und die Umlenkung in einen davon zu haengen, verbaende zwei Dinge, die
 * nichts miteinander zu tun haben.
 *
 * <p><b>{@link EventPriority#LOW}, und ein abgebrochener Befehl bleibt unberuehrt</b>:
 * Die zwei Sperrwachen hoeren auf LOWEST - was sie abgesagt haben, wird nicht mehr
 * umgelenkt. Gesendet wird hier nichts.
 *
 * <p>Nur das erste Wort {@code help}, gleich in welcher Schreibung. {@code /bukkit:help},
 * {@code /minecraft:help} und {@code /helpop} bleiben, wie sie sind.
 */
final class Hilfeumlenkung implements Listener {

    private final Supplier<Hilfewerte> werte;

    Hilfeumlenkung(Supplier<Hilfewerte> werte) {
        if (werte == null) {
            throw new IllegalArgumentException("Die Umlenkung braucht ihre Werte");
        }
        this.werte = werte;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimBefehl(PlayerCommandPreprocessEvent ereignis) {
        if (!werte.get().helpUmlenken()) {
            return;
        }
        String ziel = umgelenkt(ereignis.getMessage());
        if (ziel != null) {
            ereignis.setMessage(ziel);
        }
    }

    /**
     * Die Zeile nach der Umlenkung - oder {@code null}, wenn sie unberuehrt bleibt.
     *
     * <p>Rein und ohne Server: {@code /help} wird {@code /hilfe}, {@code /HELP geld} wird
     * {@code /hilfe geld}; alles andere ist {@code null}.
     */
    static String umgelenkt(String nachricht) {
        if (nachricht == null || !nachricht.startsWith("/")) {
            return null;
        }
        String rest = nachricht.substring(1);
        int leer = rest.indexOf(' ');
        String erstes = leer < 0 ? rest : rest.substring(0, leer);
        if (!erstes.toLowerCase(Locale.ROOT).equals("help")) {
            return null;
        }
        return "/hilfe" + (leer < 0 ? "" : rest.substring(leer));
    }
}
