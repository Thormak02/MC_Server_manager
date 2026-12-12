package de.freimarken.paper;

import de.freimarken.kern.Werbebremswerte;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.meta.BookMeta;

/**
 * Die Werbebremse im Spiel [D40] - JEDER Weg, auf dem ein Spieler Text schreibt, den
 * andere lesen.
 *
 * <p><b>Die Wege</b> (gesucht 11.12.2026 ueber alle Ereignisse und Textargumente):
 * <ul>
 *   <li>Chat ({@link AsyncChatEvent}) - und damit auch der umgeschaltete Buendnis-Chat,
 *       denn der hoert spaeter und ohne abgebrochene Zeilen.</li>
 *   <li>JEDER Befehl ausser {@code moderation.werbebremse.freie-befehle}: /msg, /tell, /r,
 *       /me, /buendnis chat, /vorrat ausruf, /werbung, /termin, /auftrag, die Gravur, die
 *       Spende - auch kuenftige, ohne Liste.</li>
 *   <li>Schilder ({@link SignChangeEvent}), Buecher ({@link PlayerEditBookEvent}, Seiten und
 *       Titel), Amboss-Umbenennung ({@link PrepareAnvilEvent}).</li>
 *   <li>Alle Textfenster ({@code Dialogeingabe}) - dort ueber {@link #sperrt}.</li>
 * </ul>
 *
 * <p><b>Keine Strafe von selbst.</b> Die Zeile geht nicht hinaus, der Sprecher liest warum,
 * und wer gerade mit {@link MeldungBefehle#RECHT} im Spiel ist, liest einen Hinweis; das
 * Serverprotokoll haelt ihn fest. Ob gestraft wird, entscheidet ein Mensch mit /strafe.
 *
 * <p>LOWEST und {@code ignoreCancelled = false}, wie die Gutscheinwache: Die Zeile soll
 * durch kein anderes Plugin laufen. Der Amboss auf HIGHEST: Werkstattwache und
 * Werkzeugschutz setzen ihr Ergebnis davor, diese Wache nimmt es danach weg.
 */
final class Adresswache implements Listener {

    private final Supplier<Werbebremswerte> werte;
    private final Sprache sprache;
    private final Logger protokoll;
    private final Consumer<Runnable> hauptfaden;
    private final Supplier<Collection<? extends Player>> online;
    private final LongSupplier millis;
    private final Map<UUID, Long> ambossGesagt = new ConcurrentHashMap<>();

    Adresswache(Supplier<Werbebremswerte> werte, Sprache sprache, Logger protokoll,
                Consumer<Runnable> hauptfaden, Supplier<Collection<? extends Player>> online,
                LongSupplier millis) {
        if (werte == null || sprache == null || protokoll == null || hauptfaden == null
                || online == null || millis == null) {
            throw new IllegalArgumentException("Die Adresswache braucht Werte, Sprache,"
                    + " Protokoll, Hauptfaden, die Spielerliste und eine Uhr");
        }
        this.werte = werte;
        this.sprache = sprache;
        this.protokoll = protokoll;
        this.hauptfaden = hauptfaden;
        this.online = online;
        this.millis = millis;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimSprechen(AsyncChatEvent ereignis) {
        if (ereignis.isCancelled()) {
            return;
        }
        Optional<String> adresse = werte.get().treffer(klartext(ereignis.originalMessage()))
                .or(() -> werte.get().treffer(klartext(ereignis.message())));
        if (adresse.isEmpty()) {
            return;
        }
        ereignis.setCancelled(true);
        weise(ereignis.getPlayer(), adresse.get(), SchutzSatz.WEG_CHAT);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimBefehl(PlayerCommandPreprocessEvent ereignis) {
        if (ereignis.isCancelled()) {
            return;
        }
        Optional<String> adresse = imBefehl(ereignis.getMessage());
        if (adresse.isEmpty()) {
            return;
        }
        ereignis.setCancelled(true);
        weise(ereignis.getPlayer(), adresse.get(), SchutzSatz.WEG_BEFEHL);
    }

    /** Die Adresse in den Argumenten eines getippten Befehls - oder leer. */
    Optional<String> imBefehl(String getippt) {
        Werbebremswerte gilt = werte.get();
        if (getippt == null || !gilt.prueftBefehl(getippt)) {
            return Optional.empty();
        }
        String rein = getippt.strip();
        int leer = rein.indexOf(' ');
        return leer < 0 ? Optional.empty() : gilt.treffer(rein.substring(leer + 1));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimSchild(SignChangeEvent ereignis) {
        if (ereignis.isCancelled()) {
            return;
        }
        // Zeile fuer Zeile an die Bremse: "beispiel" / ".de" und "beispiel." / "de" ueber
        // zwei Zeilen erkennt sie dort (trefferInZeilen), nicht hier.
        Optional<String> adresse = werte.get().trefferInZeilen(klartexte(ereignis.lines()));
        if (adresse.isEmpty()) {
            return;
        }
        ereignis.setCancelled(true);
        weise(ereignis.getPlayer(), adresse.get(), SchutzSatz.WEG_SCHILD);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimBuch(PlayerEditBookEvent ereignis) {
        if (ereignis.isCancelled()) {
            return;
        }
        BookMeta neu = ereignis.getNewBookMeta();
        List<Component> teile = new ArrayList<>(neu.pages());
        if (neu.hasTitle()) {
            teile.add(Component.text(neu.getTitle()));
        }
        Optional<String> adresse = werte.get().trefferInZeilen(klartexte(teile));
        if (adresse.isEmpty()) {
            return;
        }
        ereignis.setCancelled(true);
        weise(ereignis.getPlayer(), adresse.get(), SchutzSatz.WEG_BUCH);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimAmboss(PrepareAnvilEvent ereignis) {
        String name = ereignis.getView().getRenameText();
        Optional<String> adresse = werte.get().treffer(name);
        if (adresse.isEmpty()) {
            return;
        }
        ereignis.setResult(null);
        if (ereignis.getView().getPlayer() instanceof Player spieler
                && ambossDarfSagen(spieler.getUniqueId())) {
            weise(spieler, adresse.get(), SchutzSatz.WEG_AMBOSS);
        }
    }

    /**
     * Ob am Amboss wieder ein Satz kommen darf - hoechstens einer je
     * {@code moderation.werbebremse.amboss-ruhe-sekunden}.
     */
    boolean ambossDarfSagen(UUID wer) {
        long jetzt = millis.getAsLong();
        long ruhe = werte.get().ambossRuheSekunden() * 1_000L;
        Long zuletzt = ambossGesagt.get(wer);
        if (zuletzt != null && jetzt - zuletzt < ruhe) {
            return false;
        }
        ambossGesagt.put(wer, jetzt);
        return true;
    }

    /** Wer geht, verliert seinen Amboss-Zeitstempel - die Karte waechst sonst je Spieler. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        vergiss(ereignis.getPlayer().getUniqueId());
    }

    void vergiss(UUID wer) {
        ambossGesagt.remove(wer);
    }

    /** Wie viele Spieler gerade einen Amboss-Zeitstempel haben - fuer die Probe. */
    int ambossGemerkt() {
        return ambossGesagt.size();
    }

    /**
     * Fuer die Textfenster: die Zeilen an den Spieler, wenn sein Text eine Adresse traegt -
     * sonst leer. Der Hinweis ans Team geht dabei mit.
     */
    List<Component> sperrt(Player wer, String text) {
        Optional<String> adresse = werte.get().treffer(text);
        if (adresse.isEmpty()) {
            return List.of();
        }
        hinweis(wer.getName(), adresse.get(), SchutzSatz.WEG_FENSTER);
        return sprache.bau(SchutzSatz.WERBUNG_ABGEWIESEN, 1L,
                Einsatz.von("adresse", adresse.get()));
    }

    /** Abweisen: der Satz an IHN, der Hinweis ans Team. */
    private void weise(Player spieler, String adresse, SchutzSatz weg) {
        sende(spieler, sprache.bau(SchutzSatz.WERBUNG_ABGEWIESEN, 1L,
                Einsatz.von("adresse", adresse)));
        hinweis(spieler.getName(), adresse, weg);
    }

    /** Protokoll sofort, das Team im Hauptfaden (der Chat kommt nebenlaeufig). */
    void hinweis(String name, String adresse, SchutzSatz weg) {
        String wo = sprache.wort(weg, Einsatz.keine());
        protokoll.info("Werbebremse: " + name + " schrieb die Adresse " + adresse + " ("
                + wo + ") - nicht gesendet.");
        List<Component> zeilen = sprache.bau(SchutzSatz.WERBUNG_HINWEIS, 1L,
                Einsatz.von("spieler", name).mit("adresse", adresse).mit("weg", wo));
        hauptfaden.accept(() -> {
            for (Player team : online.get()) {
                if (team.hasPermission(MeldungBefehle.RECHT)) {
                    sende(team, zeilen);
                }
            }
        });
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Player an, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            an.sendMessage(zeile);
        }
    }

    private static List<String> klartexte(List<Component> teile) {
        List<String> texte = new ArrayList<>();
        for (Component teil : teile) {
            if (teil != null) {
                texte.add(klartext(teil));
            }
        }
        return texte;
    }

    private static String klartext(Component nachricht) {
        return nachricht == null ? null
                : PlainTextComponentSerializer.plainText().serialize(nachricht);
    }
}
