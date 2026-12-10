package de.freimarken.paper;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.Parzelle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Die Leiste zum Stadtfest [09.12.2026, E21]: "Stadtfest in Stadt - noch N Min." fuer jeden,
 * der IN einer Stadt mit laufendem Fest steht.
 *
 * <p>KEIN eigener Takt: Der Festtakt ruft {@link #takt} nach {@code Festbuch.takt}. Die Leiste
 * folgt nur dem Zustand - laeuft das Fest der Stadt am Ort nicht mehr (Ende, Stadtende) oder
 * steht der Spieler nicht mehr dort (Verlassen, Abmelden), ist sie im selben Takt weg. Nach
 * einem Neustart kommt sie aus der Datenbank im naechsten Takt wieder.
 */
final class Festleiste {

    private record Eintrag(Player spieler, BossBar leiste) {
    }

    private final Sprache sprache;
    private final Map<UUID, Eintrag> leisten = new HashMap<>();

    Festleiste(Sprache sprache) {
        if (sprache == null) {
            throw new IllegalArgumentException("Die Festleiste braucht die Sprache");
        }
        this.sprache = sprache;
    }

    /**
     * Ein Takt: zeigt, erneuert oder entfernt die Leiste je Spieler.
     *
     * @param online   wer gerade da ist
     * @param stadtAm  die Freistadt am Ort eines Spielers - leer ausserhalb
     * @param laufende die laufenden Feste je Kasse ({@code Festbuch.laufende})
     * @param jetzt    die Uhr
     */
    void takt(Collection<? extends Player> online,
              Function<Player, Optional<Parzelle>> stadtAm,
              Map<UUID, Festablage.Fest> laufende, Instant jetzt) {
        Set<UUID> da = new HashSet<>();
        for (Player spieler : online) {
            UUID kennung = spieler.getUniqueId();
            da.add(kennung);
            Optional<Parzelle> stadt = stadtAm.apply(spieler);
            Festablage.Fest fest = stadt.map(s -> laufende.get(s.kasse())).orElse(null);
            if (fest == null) {
                entferne(kennung);
                continue;
            }
            zeige(spieler, stadt.get().name(), fest, jetzt);
        }
        for (UUID kennung : new ArrayList<>(leisten.keySet())) {
            if (!da.contains(kennung)) {
                entferne(kennung);
            }
        }
    }

    /** Alle Leisten weg - beim Abschalten und wenn das Festbuch nicht lesbar ist. */
    void leere() {
        for (UUID kennung : new ArrayList<>(leisten.keySet())) {
            entferne(kennung);
        }
    }

    /** Wie viele Leisten gerade stehen - fuer die Probe. */
    int anzahl() {
        return leisten.size();
    }

    /** Die Restminuten, aufgerundet: Unter einer Minute steht "noch 1 Min.". */
    static long minuten(Instant jetzt, Instant ende) {
        long sekunden = Math.max(0L, Duration.between(jetzt, ende).getSeconds());
        return Math.max(1L, (sekunden + 59L) / 60L);
    }

    private void zeige(Player spieler, String stadt, Festablage.Fest fest, Instant jetzt) {
        Component text = sprache.eineZeile(StadtmenueSatz.FEST_LEISTE,
                Einsatz.von("stadt", stadt).mit("minuten", minuten(jetzt, fest.ende())));
        long gesamt = Math.max(1L, Duration.between(fest.beginn(), fest.ende()).getSeconds());
        long rest = Math.max(0L, Duration.between(jetzt, fest.ende()).getSeconds());
        float anteil = Math.min(1f, (float) rest / gesamt);
        Eintrag alt = leisten.get(spieler.getUniqueId());
        if (alt != null && alt.spieler() == spieler) {
            alt.leiste().name(text);
            alt.leiste().progress(anteil);
            return;
        }
        if (alt != null) {
            // Neu angemeldet: ein neues Spielerobjekt - die alte Leiste gehoerte dem alten.
            entferne(spieler.getUniqueId());
        }
        BossBar leiste = BossBar.bossBar(text, anteil, BossBar.Color.YELLOW,
                BossBar.Overlay.PROGRESS);
        spieler.showBossBar(leiste);
        leisten.put(spieler.getUniqueId(), new Eintrag(spieler, leiste));
    }

    private void entferne(UUID kennung) {
        Eintrag eintrag = leisten.remove(kennung);
        if (eintrag != null) {
            eintrag.spieler().hideBossBar(eintrag.leiste());
        }
    }
}
