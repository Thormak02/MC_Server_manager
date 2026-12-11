package de.freimarken.paper;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.Festwerte;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Der Hinweis an den Stadtbesitzer [10.12.2026, Abschluss 34, Nutzer]: hielt die Drossel die
 * Erinnerung an sein Fest an ({@link Festdrossel#gibErinnerungGedrosselt}), liest er es -
 * sofort, wenn er online ist, sonst beim naechsten Beitritt.
 *
 * <p>Ein ZUSTAND in der Ablage (Spalte {@code besitzer_hinweis}), keine Zeile an einen
 * Abwesenden (Lehre antwort-als-zustand): {@link #gedrosselt} merkt ihn - die Ablage nur beim
 * ersten Mal, das ist der EINE Riegel fuer "je Fest hoechstens ein Hinweis" -, und
 * {@link #liefere} ist der EINE Sendeweg fuer beide Faelle: lesen, senden, DANACH vermerken.
 * Bricht das Vermerken ab, kommt der Hinweis beim naechsten Beitritt wieder.
 *
 * <p>Der Schalter {@code stadtfest.besitzer-hinweis} wird nur beim Merken gefragt: Aus heisst,
 * es entsteht kein Hinweis. Ein schon gemerkter kommt noch an.
 */
final class Festhinweis {

    private final Festablage ablage;
    private final Sprache sprache;
    private final Supplier<Festwerte> werte;
    private final Function<UUID, Optional<UUID>> besitzer;
    private final Function<UUID, Player> online;
    private final Function<Instant, String> uhrzeit;

    /**
     * @param besitzer zur Stadtkasse der Besitzer der Stadt (leer: keine Stadt mehr)
     * @param online   der Spieler, wenn er online ist, sonst {@code null}
     * @param uhrzeit  ein Zeitpunkt als Uhrzeit (Stadtmenue.festZeit in zeit.zone)
     */
    Festhinweis(Festablage ablage, Sprache sprache, Supplier<Festwerte> werte,
                Function<UUID, Optional<UUID>> besitzer, Function<UUID, Player> online,
                Function<Instant, String> uhrzeit) {
        if (ablage == null || sprache == null || werte == null || besitzer == null
                || online == null || uhrzeit == null) {
            throw new IllegalArgumentException("Der Festhinweis braucht Ablage, Sprache, Werte,"
                    + " Besitzer, Spielerliste und Uhrzeit");
        }
        this.ablage = ablage;
        this.sprache = sprache;
        this.werte = werte;
        this.besitzer = besitzer;
        this.online = online;
        this.uhrzeit = uhrzeit;
    }

    /**
     * Die Drossel hielt die Erinnerung an dieses Fest an: mit Schalter an merken - nur beim
     * ersten Mal - und ist der Besitzer online, gleich {@link #liefere}.
     */
    void gedrosselt(Festablage.Fest fest) {
        if (!werte.get().besitzerHinweis() || !ablage.merkeBesitzerhinweis(fest.id())) {
            return;
        }
        Optional<UUID> wer = besitzer.apply(fest.kasse());
        Player da = wer.map(online).orElse(null);
        if (da != null) {
            liefere(da);
        }
    }

    /**
     * DER EINE Sendeweg [Abschluss 34]: jeder wartende Hinweis zu einer Stadt dieses Spielers -
     * lesen, senden, DANACH vermerken (mit Nummer und Kasse). Wirft das Senden, bleibt er
     * wartend.
     *
     * @return wie viele Hinweise vermerkt wurden
     */
    int liefere(Player wer) {
        UUID kennung = wer.getUniqueId();
        int vermerkt = 0;
        for (Festablage.Fest fest : ablage.besitzerhinweise()) {
            if (!besitzer.apply(fest.kasse()).map(kennung::equals).orElse(false)) {
                continue;
            }
            zeilen(fest).forEach(wer::sendMessage);
            if (ablage.besitzerhinweisGelesen(fest.id(), fest.kasse())) {
                vermerkt++;
            }
        }
        return vermerkt;
    }

    /** Die Zeilen des Hinweises - Stadt, Paket und Beginn aus dem Fest. */
    List<Component> zeilen(Festablage.Fest fest) {
        return sprache.bau(StadtmenueSatz.FEST_ERINNERUNG_GEDROSSELT, 1L, Einsatz.von("stadt",
                fest.stadt()).mit("paket", fest.paket()).mit("beginn",
                uhrzeit.apply(fest.beginn())));
    }
}
