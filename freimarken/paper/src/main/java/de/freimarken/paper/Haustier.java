package de.freimarken.paper;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Mitgliedswerte;
import de.freimarken.kern.Namensbild;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Breedable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

/**
 * Das Haustier [09.12.2026, C15, Teil 7/8]: ein Jungtier, das dem Spieler folgt. Kosmetik -
 * es kaempft nicht, vermehrt sich nicht und laesst nichts fallen; Rufen kostet nichts.
 *
 * <p>Diese Klasse liest nur, WELCHES Tier angelegt ist ({@link #aus}), und ist die Naht zur
 * Welt ({@link #erscheineNeben}). Erscheinen, Riegel und Verschwinden stehen allein in der
 * {@link Begleiterwache} (dieselbe Marke wie das Pferd, eigene Art-Kennung).
 */
final class Haustier {

    private Haustier() {
    }

    /**
     * Das angelegte Tier (Name im Spiel, etwa {@code pig}) - dieselbe Regel wie am Namen:
     * Besitz vor Leihe, nur-mitglied nur mit Stufe; leer ohne.
     */
    static Optional<String> aus(Map<Kosmetikart, String> auswahl, Kosmetikwerte werte,
                                Optional<Mitgliedswerte.Stufe> stufe) {
        return Namensbild.getragen(auswahl, werte, stufe, Kosmetikart.HAUSTIER)
                .flatMap(posten -> posten.merkmal() instanceof Kosmetikposten.Haustierart t
                        ? Optional.of(t.tier()) : Optional.empty());
    }

    /** Die Art im Spiel zu einem Tiernamen - leer, wenn es kein zuechtbares Tier ist. */
    static Optional<EntityType> typ(String tier) {
        if (tier == null || !Kosmetikposten.HAUSTIERE.contains(tier)) {
            return Optional.empty();
        }
        EntityType typ = EntityType.fromName(tier);
        if (typ == null || typ.getEntityClass() == null
                || !Breedable.class.isAssignableFrom(typ.getEntityClass())) {
            return Optional.empty();
        }
        return Optional.of(typ);
    }

    /**
     * Das echte Erscheinen: am freien Stand neben dem Spieler, ausgestattet BEVOR es in der
     * Welt ist; danach die Ziele leeren (sonst jagt der Fuchs Huehner und das Lamm frisst
     * Gras). {@code null}, wenn kein Stand frei oder das Tier unbekannt ist.
     */
    static Entity erscheineNeben(Player spieler, String tier, Consumer<Entity> ausstattung) {
        Optional<EntityType> typ = typ(tier);
        Location ort = Begleiterwache.freierStand(spieler.getLocation());
        if (typ.isEmpty() || ort == null || ort.getWorld() == null) {
            return null;
        }
        return beruhigt(spawne(ort.getWorld(), ort, typ.get().getEntityClass(), ausstattung),
                mob -> Bukkit.getMobGoals().removeAllGoals(mob));
    }

    /**
     * Nach dem Spawn die Ziele leeren [C21]. Wirft das, geht das frische Wesen sofort wieder
     * (remove) und der Wurf weiter an den Fang in rufeTier - sonst stuende ein markiertes Tier
     * ohne Karteneintrag in der Welt, bis sein Chunk neu laedt. Die Ausstattung ruft Paper vor
     * dem Hinzufuegen zur Welt (ohne Server nicht gemessen) - ihr Wurf laesst kein Wesen da.
     */
    static Entity beruhigt(Entity wesen, Consumer<Mob> zieleLeeren) {
        if (wesen instanceof Mob mob) {
            try {
                zieleLeeren.accept(mob);
            } catch (RuntimeException | LinkageError fehler) {
                wesen.remove();
                throw fehler;
            }
        }
        return wesen;
    }

    private static <T extends Entity> T spawne(World welt, Location ort, Class<T> klasse,
                                               Consumer<Entity> ausstattung) {
        return welt.spawn(ort, klasse, ausstattung::accept);
    }
}
