package de.freimarken.paper;

import de.freimarken.kern.Farmschutzwerte;
import de.freimarken.kern.Farmschutzwerte.Farmgebiet;
import java.util.Locale;
import java.util.function.Supplier;
import net.kyori.adventure.audience.Audience;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;

/**
 * {@code /freimarken spawner <wesen>} [13.12.2026, R49 Bahn D]: Das Team setzt in einem
 * Farmgebiet einen Server-Spawner einer Wesenart - auf den Block, auf den es schaut (ein
 * Spawner dort bekommt die neue Art; sonst steht der Spawner auf dem freien Platz davor).
 *
 * <p>Der Befehl ist der RUECKFALL; ein Menue am Ort folgt. Dasselbe Recht wie die anderen
 * Bauwerkzeuge ({@code /freimarken boden}): der Verwalter. Gesetzt wird nur in einem
 * Farmgebiet der Datei - dort erschoepft ein Spawner nie und gibt Ertrag nach der
 * Ertragsregel.
 */
final class Farmspawnerzweig implements BundBefehle.Spawnerzweig {

    /** So weit schaut der Befehl. */
    static final int REICHWEITE = 6;

    private final Supplier<Farmschutzwerte> werte;
    private final Supplier<Sprache> sprache;

    Farmspawnerzweig(Supplier<Farmschutzwerte> werte, Supplier<Sprache> sprache) {
        if (werte == null || sprache == null) {
            throw new IllegalArgumentException("Ohne Werte und Sprache setzt der Befehl nichts");
        }
        this.werte = werte;
        this.sprache = sprache;
    }

    /** Die Wesenart zu einem Namen (klein, ohne Namensraum) - oder {@code null}. */
    static EntityType wesenart(String name) {
        if (name == null) {
            return null;
        }
        String klein = name.trim().toLowerCase(Locale.ROOT);
        if (klein.startsWith("minecraft:")) {
            klein = klein.substring("minecraft:".length());
        }
        if (!klein.matches("[a-z0-9_]+")) {
            return null;
        }
        for (EntityType art : EntityType.values()) {
            if (art != EntityType.UNKNOWN && art.getKey().getKey().equals(klein)) {
                return art.isSpawnable() && art.isAlive() ? art : null;
            }
        }
        return null;
    }

    @Override
    public void tue(Audience empfaenger, String wesen) {
        if (!(empfaenger instanceof Player spieler)) {
            sage(empfaenger, FarmwesenSatz.BEFEHL_NUR_SPIELER, Einsatz.keine());
            return;
        }
        EntityType art = wesenart(wesen);
        if (art == null) {
            sage(spieler, FarmwesenSatz.BEFEHL_UNBEKANNT, Einsatz.von("wesen", wesen));
            return;
        }
        RayTraceResult blick = spieler.rayTraceBlocks(REICHWEITE);
        Block ziel = blick == null ? null : blick.getHitBlock();
        if (ziel == null) {
            sage(spieler, FarmwesenSatz.BEFEHL_KEIN_ORT, Einsatz.keine());
            return;
        }
        if (ziel.getType() != Material.SPAWNER) {
            ziel = ziel.getRelative(blick.getHitBlockFace());
            if (!ziel.getType().isAir()) {
                sage(spieler, FarmwesenSatz.BEFEHL_KEIN_ORT, Einsatz.keine());
                return;
            }
        }
        Farmgebiet gebiet = werte.get().farmgebiet(ziel.getWorld().key().asString(),
                ziel.getX(), ziel.getY(), ziel.getZ());
        if (gebiet == null) {
            sage(spieler, FarmwesenSatz.BEFEHL_KEIN_GEBIET, Einsatz.keine());
            return;
        }
        if (ziel.getType() != Material.SPAWNER) {
            ziel.setType(Material.SPAWNER, false);
        }
        CreatureSpawner spawner = (CreatureSpawner) ziel.getState();
        spawner.setSpawnedType(art);
        spawner.update(true, false);
        sage(spieler, FarmwesenSatz.BEFEHL_GESETZT, Einsatz.von("wesen",
                art.getKey().getKey()).mit("gebiet", gebiet.name()));
    }

    /** Die EINE Sendestelle dieses Zweigs. */
    private void sage(Audience an, Satz satz, Einsatz einsatz) {
        sprache.get().sende(an, satz, einsatz);
    }
}
