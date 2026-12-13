package de.freimarken.paper;

import de.freimarken.kern.Hochwaldbuch;
import de.freimarken.kern.Sicherung;
import de.freimarken.kern.Tat;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * Der Schutz der Hochwald-Sicherungen [13.12.2026, V45] - eine
 * {@link Schutzwache.Ortsregel} und keine eigene Wache: Die fuenfzehn Zugaenge der
 * Schutzwache (Bloecke, Eimer, Feuer, Rahmen, Wesen, Behaelter ...) gelten damit auch
 * hier, an EINER Stelle.
 *
 * <p>Der Hochwald ist Freibau: Ohne Sicherung an der Stelle sagt diese Regel
 * {@code NICHT_ZUSTAENDIG}, und die Schutzwache laesst in einer fremden Welt alles zu. In
 * einem gesicherten Feld baut nur der Eigentuemer.
 *
 * <p>Gefragt wird der SPEICHER des Buches, nie die Datenbank. Konnte das Buch beim Start
 * nicht laden ({@code buch == null}), ist im ganzen Hochwald alles VERBOTEN - die sichere
 * Richtung: Ein stilles Ja liesse jeden in jeder Sicherung abbauen.
 */
final class Hochwaldwache implements Schutzwache.Ortsregel {

    private final Hochwaldbuch buch;
    private final String weltschluessel;
    private final Sprache sprache;

    Hochwaldwache(Hochwaldbuch buch, String weltschluessel, Sprache sprache) {
        if (weltschluessel == null || weltschluessel.isBlank()) {
            throw new IllegalArgumentException("Ohne Welt sucht die Hochwaldwache in JEDER"
                    + " Welt nach Sicherungen");
        }
        this.buch = buch;
        this.weltschluessel = weltschluessel;
        this.sprache = sprache;
    }

    @Override
    public Urteil pruefe(Player spieler, Tat tat, Location ort) {
        if (!zustaendig(ort)) {
            return Urteil.NICHT_ZUSTAENDIG;
        }
        if (buch == null) {
            return Urteil.VERBOTEN;
        }
        Optional<Sicherung> hier = buch.an(weltschluessel, ort.getBlockX(), ort.getBlockZ());
        if (hier.isEmpty()) {
            return Urteil.NICHT_ZUSTAENDIG;
        }
        return spieler != null && hier.get().darfBauen(spieler.getUniqueId())
                ? Urteil.ERLAUBT
                : Urteil.VERBOTEN;
    }

    @Override
    public Component grund(Player spieler, Tat tat, Location ort) {
        if (buch == null) {
            return sprache.eineZeile(WacheSatz.SCHUTZ_HOCHWALD_GESTOERT, Einsatz.keine());
        }
        String wem = zustaendig(ort)
                ? buch.an(weltschluessel, ort.getBlockX(), ort.getBlockZ())
                        .map(s -> Spielername.von(s.eigentuemer())).orElse("-")
                : "-";
        return sprache.eineZeile(WacheSatz.SCHUTZ_HOCHWALD_FREMD,
                Einsatz.von("eigentuemer", wem));
    }

    /** Die WELT entscheidet - ob dort eine Sicherung liegt, sagt erst {@link #pruefe}. */
    @Override
    public boolean zustaendig(Location ort) {
        return ort != null && ort.getWorld() != null
                && weltschluessel.equals(ort.getWorld().key().asString());
    }
}
