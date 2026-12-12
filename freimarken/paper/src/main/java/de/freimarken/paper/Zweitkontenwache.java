package de.freimarken.paper;

import de.freimarken.kern.Adressablage;
import de.freimarken.kern.Adresshash;
import de.freimarken.kern.Zweitkontenwerte;
import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

/**
 * Zweitkonten erkennen [D40] - ein HINWEIS ans Team, keine Strafe.
 *
 * <p>Beim Anmelden wird die Adresse gesalzen gehasht ({@link Adresshash}) und mit dem
 * Konto gemerkt; teilt sich das Konto eine Adresse mit anderen, liest das Team mit
 * {@link #RECHT} einen Hinweis. Die Adresse selbst wird nie gespeichert, lokale Adressen
 * gar nicht beachtet (hinter einem Proxy ohne Weitergabe haetten sonst alle dieselbe).
 *
 * <p>Gehasht wird im Netzfaden (keine Datenbank), gemerkt und gelesen im Hauptfaden - auf
 * der einen Verbindung, wie die Namenswache.
 */
final class Zweitkontenwache implements Listener {

    /** Wer den Hinweis liest und /zweitkonten nutzen darf. */
    static final String RECHT = "freimarken.zweitkonten";

    /** So viele Zeilen loescht ein Happen der Loeschfrist. */
    static final int HAPPEN = 500;

    private final Supplier<Adressablage> ablage;
    private final Supplier<Zweitkontenwerte> werte;
    private final Supplier<byte[]> salz;
    private final Sprache sprache;
    private final Logger protokoll;
    private final Consumer<Runnable> hauptfaden;
    private final Supplier<Collection<? extends Player>> online;
    private final Function<UUID, String> namen;
    private final Supplier<Instant> uhr;
    private final java.util.concurrent.atomic.AtomicBoolean lokalGemeldet =
            new java.util.concurrent.atomic.AtomicBoolean();

    Zweitkontenwache(Supplier<Adressablage> ablage, Supplier<Zweitkontenwerte> werte,
                     Supplier<byte[]> salz, Sprache sprache, Logger protokoll,
                     Consumer<Runnable> hauptfaden,
                     Supplier<Collection<? extends Player>> online,
                     Function<UUID, String> namen, Supplier<Instant> uhr) {
        if (ablage == null || werte == null || salz == null || sprache == null
                || protokoll == null || hauptfaden == null || online == null || namen == null
                || uhr == null) {
            throw new IllegalArgumentException("Die Zweitkontenwache braucht alle Teile");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.salz = salz;
        this.sprache = sprache;
        this.protokoll = protokoll;
        this.hauptfaden = hauptfaden;
        this.online = online;
        this.namen = namen;
        this.uhr = uhr;
    }

    /**
     * MONITOR: Nur wer wirklich hereinkommt, wird gemerkt. Ein Gebannter (KICK_BANNED)
     * frischt nur einen SCHON VORHANDENEN Eintrag auf [D41] - so ueberdauert sein Hash
     * einen Bann, der laenger ist als die Loeschfrist, solange er es versucht; eine neue
     * Adresse wird von ihm nicht gemerkt (Datensparsamkeit).
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAnmelden(AsyncPlayerPreLoginEvent ereignis) {
        AsyncPlayerPreLoginEvent.Result ergebnis = ereignis.getLoginResult();
        if (ergebnis == AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            angemeldet(ereignis.getUniqueId(), ereignis.getName(), ereignis.getAddress());
        } else if (ergebnis == AsyncPlayerPreLoginEvent.Result.KICK_BANNED) {
            abgewiesen(ereignis.getUniqueId(), ereignis.getName(), ereignis.getAddress());
        }
    }

    /** Ein Gebannter klopft an [D41]: nur auffrischen, nichts anlegen, kein Hinweis. */
    void abgewiesen(UUID wer, String name, InetAddress adresse) {
        String hash = hashOderNichts(name, adresse);
        if (hash == null) {
            return;
        }
        hauptfaden.accept(() -> {
            try {
                ablage.get().frische(hash, wer, uhr.get());
            } catch (RuntimeException fehler) {
                protokoll.warning("Zweitkonten: Eintrag von " + name + " nicht aufgefrischt ("
                        + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                        + ").");
            }
        });
    }

    /** Die Entscheidung ohne Ereignis - im Netzfaden, ohne Datenbank. */
    void angemeldet(UUID wer, String name, InetAddress adresse) {
        String hash = hashOderNichts(name, adresse);
        if (hash == null) {
            return;
        }
        hauptfaden.accept(() -> merkeUndMelde(wer, name, hash));
    }

    /** Aus, lokal oder kein Hash: {@code null}. Im Netzfaden, ohne Datenbank. */
    private String hashOderNichts(String name, InetAddress adresse) {
        if (!werte.get().an()) {
            return null;
        }
        if (Adresshash.lokal(adresse)) {
            // EINMAL je Start: Kommen ALLE lokal an, leitet der Proxy die echte Adresse
            // nicht weiter - dann ist die Erkennung stumm wirkungslos.
            if (lokalGemeldet.compareAndSet(false, true)) {
                protokoll.warning("Zweitkonten: " + name + " kam von einer lokalen Adresse"
                        + " - sie wird nie gemerkt. Kommen alle Spieler so an, gibt der Proxy"
                        + " die echte Adresse nicht weiter, und die Erkennung wirkt nicht."
                        + " Diese Zeile kommt je Start nur einmal.");
            }
            return null;
        }
        try {
            return Adresshash.von(salz.get(), adresse);
        } catch (RuntimeException fehler) {
            protokoll.warning("Zweitkonten: kein Hash fuer " + name + " ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage() + ")");
            return null;
        }
    }

    /** Im Hauptfaden: merken, und bei geteilter Adresse dem Team sagen. */
    void merkeUndMelde(UUID wer, String name, String hash) {
        try {
            Adressablage a = ablage.get();
            a.merke(hash, wer, uhr.get());
            if (!werte.get().hinweisBeimBeitritt()) {
                return;
            }
            List<Adressablage.Eintrag> andere = a.teilen(wer);
            if (andere.isEmpty()) {
                return;
            }
            List<String> liste = new ArrayList<>();
            for (Adressablage.Eintrag e : andere) {
                liste.add(namen.apply(e.spieler()));
            }
            String alle = String.join(", ", liste);
            protokoll.info("Zweitkonten: " + name + " teilt sich eine Adresse mit " + alle
                    + " (Hinweis, keine Strafe).");
            List<Component> zeilen = sprache.bau(SchutzSatz.ZWEITKONTO_HINWEIS, 1L,
                    Einsatz.von("spieler", name).mit("andere", alle));
            for (Player team : online.get()) {
                if (team.hasPermission(RECHT)) {
                    for (Component zeile : zeilen) {
                        team.sendMessage(zeile);
                    }
                }
            }
        } catch (RuntimeException fehler) {
            protokoll.warning("Zweitkonten: Adresse von " + name + " nicht gemerkt ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage() + ").");
        }
    }

    /**
     * Die Loeschfrist: alles, was laenger als {@code aufbewahrung-tage} nicht gesehen wurde,
     * in Happen zu {@link #HAPPEN}, hoechstens zwanzig je Lauf. Auch bei {@code an: false} -
     * abschalten heisst nicht, Altes ewig zu behalten.
     *
     * @return wie viele Zeilen geloescht wurden
     */
    int raeumeAuf() {
        Instant grenze = uhr.get().minus(Duration.ofDays(werte.get().aufbewahrungTage()));
        int summe = 0;
        try {
            for (int i = 0; i < 20; i++) {
                int weg = ablage.get().raeumeAuf(grenze, HAPPEN);
                summe += weg;
                if (weg < HAPPEN) {
                    break;
                }
            }
        } catch (RuntimeException fehler) {
            protokoll.warning("Zweitkonten: Loeschfrist nicht gelaufen ("
                    + fehler.getClass().getSimpleName() + ") - der naechste Lauf versucht es"
                    + " wieder.");
        }
        return summe;
    }
}
