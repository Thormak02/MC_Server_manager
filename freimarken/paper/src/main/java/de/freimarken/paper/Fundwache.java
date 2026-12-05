package de.freimarken.paper;

import de.freimarken.kern.Fundbuch;
import de.freimarken.kern.Fundstelle;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Wer ein Fundstueck findet, liest es - der Klick auf einen Block und der Schritt in einen
 * Raum [05.12.2026].
 *
 * <p><b>Der Klick: {@link EventPriority#LOWEST}, und das Ereignis wird ABGEBROCHEN.</b> Eine
 * Kerze soll beim Fund nicht ausgehen, ein Notenblock nicht klingen, ein Schildkroetenei
 * nicht zertreten werden. Abgebrochen wird darum fuer BEIDE Haende und auch beim
 * Drauftreten ({@link Action#PHYSICAL}) - gezaehlt wird nur der Rechtsklick der
 * Haupthand, sonst kaeme jeder Fund zweimal an. So frueh, damit kein Schutz danach eine
 * Absage in den Handbalken schreibt, waehrend der Spieler seinen Fund liest: Die Wachen
 * dieses Plugins uebergehen ein abgebrochenes Ereignis. {@code ignoreCancelled = false},
 * denn ein Schutz, der VORHER abgebrochen hat, verhindert den Fund nicht - Altfurt ist
 * geschuetzt, und gefunden wird trotzdem.
 *
 * <p><b>Der Schritt: dieselbe Bauart wie {@link Rundgangswache}</b> - nur bei einem
 * Blockwechsel, nur in der Welt der Fundstuecke, und nur beim BETRETEN eines Raumes. Wer auf
 * der Turmspitze steht, fragt die Ablage nicht bei jedem Schritt.
 *
 * <p><b>Angemeldet wird sie nur, wenn es Stellen gibt</b> - ab Werk keine, und dann kostet
 * kein Klick und kein Schritt etwas.
 *
 * <p>Die Entscheidung liegt in {@link #stelleZumKlick} und {@link Fundbuch#finde}, nicht in
 * den Ereignissen: Beide laufen ohne Server.
 */
final class Fundwache implements Listener {

    private final Fundbuch buch;
    private final World welt;
    private final Sprache sprache;
    private final BiConsumer<Player, Fundbuch.Fund> effekt;
    private final Logger protokoll;

    /**
     * @param welt   die Welt der Fundstuecke - darf {@code null} sein, dann wird diese Wache
     *               nicht angemeldet
     * @param effekt Klang und Funken eines neuen Fundes - eine Naht, denn die Klaenge des
     *               Spiels lassen sich ohne Server nicht nennen ({@link #spieleEffekt})
     */
    Fundwache(Fundbuch buch, World welt, Sprache sprache,
              BiConsumer<Player, Fundbuch.Fund> effekt, Logger protokoll) {
        if (buch == null || sprache == null || effekt == null || protokoll == null) {
            throw new IllegalArgumentException("Die Fundwache braucht Fundbuch, Sprache,"
                    + " Effekt und Protokoll");
        }
        this.buch = buch;
        this.welt = welt;
        this.sprache = sprache;
        this.effekt = effekt;
        this.protokoll = protokoll;
    }

    /** Ob es ueberhaupt eine Stelle gibt - sonst braucht sich der Zuhoerer nicht anzumelden. */
    boolean hatStellen() {
        return welt != null && !buch.verzeichnis().leer();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimKlicken(PlayerInteractEvent ereignis) {
        Fundstelle stelle = stelleZumKlick(ereignis);
        if (stelle == null) {
            return;
        }
        // DIE INTERAKTION SELBST: abgebrochen fuer beide Haende und beim Drauftreten.
        ereignis.setCancelled(true);
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK
                || ereignis.getHand() != EquipmentSlot.HAND) {
            return;
        }
        melde(ereignis.getPlayer(), stelle, true);
    }

    @EventHandler(ignoreCancelled = true)
    public void beimSchritt(PlayerMoveEvent ereignis) {
        if (!ereignis.hasExplicitlyChangedBlock()) {
            return;
        }
        Location zu = ereignis.getTo();
        if (welt == null || !welt.equals(zu.getWorld())) {
            return;
        }
        Location von = ereignis.getFrom();
        Fundstelle stelle = buch.verzeichnis().betreten(von.getBlockX(), von.getBlockY(),
                von.getBlockZ(), zu.getBlockX(), zu.getBlockY(), zu.getBlockZ());
        if (stelle == null) {
            return;
        }
        melde(ereignis.getPlayer(), stelle, false);
    }

    /**
     * Die Klickstelle, die dieses Ereignis trifft - oder {@code null}.
     *
     * <p>Nur ein Rechtsklick auf einen Block und das Drauftreten zaehlen; ein Linksklick
     * gehoert dem Schutz und dem Abbauen. Erst die Art, dann die Welt, dann EIN Griff in
     * die Tabelle - der haeufigste Fall (kein Fundstueck) kostet fast nichts.
     */
    Fundstelle stelleZumKlick(PlayerInteractEvent ereignis) {
        Action art = ereignis.getAction();
        if (art != Action.RIGHT_CLICK_BLOCK && art != Action.PHYSICAL) {
            return null;
        }
        Block block = ereignis.getClickedBlock();
        if (block == null || welt == null || !welt.equals(block.getWorld())) {
            return null;
        }
        return buch.verzeichnis().klickAm(block.getX(), block.getY(), block.getZ());
    }

    /** Traegt den Fund ein und sendet, was daraus wurde. */
    private void melde(Player wer, Fundstelle stelle, boolean klick) {
        Fundbuch.Fund fund = buch.finde(wer.getUniqueId(), stelle.schluessel());
        protokolliere(wer.getName(), wer.getUniqueId(), fund);
        if (fund.bescheid() == Fundbuch.Bescheid.NEU) {
            try {
                effekt.accept(wer, fund);
            } catch (RuntimeException fehler) {
                // Ein Klang, der nicht spielt, ist kein Grund, den Fund zu verschweigen.
                protokoll.warning("Fundstueck " + stelle.schluessel() + ": Klang und Funken"
                        + " gingen nicht (" + fehler.getClass().getSimpleName() + ")");
            }
        }
        sende(wer, zeilen(fund, klick));
    }

    /**
     * Was ein Spieler nach einem Fund liest - paketweit sichtbar, damit die Probe sie ohne
     * Server bauen kann.
     *
     * <p>Ein betretener Ort, den er schon hat, sagt NICHTS: Wer ueber denselben Platz geht,
     * liest sonst bei jedem Betreten dieselbe Zeile. Ein Klick darauf sagt es kurz - der
     * Block hat ja auch nichts getan.
     */
    List<Component> zeilen(Fundbuch.Fund fund, boolean klick) {
        List<Component> zeilen = new ArrayList<>();
        switch (fund.bescheid()) {
            case NEU -> {
                zeilen.addAll(sprache.bau(FundSatz.GEFUNDEN, 1L,
                        Einsatz.von("titel", fund.stelle().titel())
                                .mit("stufe", FundBefehle.stufenwort(sprache,
                                        fund.stelle().stufe()))
                                .mit("gefunden", fund.gefunden())
                                .mit("alle", fund.alle())));
                belohnung(zeilen, fund.mark(), fund.kosmetik().orElse(null));
                if (fund.alleBelohnt()) {
                    zeilen.addAll(sprache.bau(FundSatz.ALLE_GEFUNDEN, 1L,
                            Einsatz.von("alle", fund.alle())));
                    belohnung(zeilen, fund.markAlle(), fund.kosmetikAlle().orElse(null));
                }
            }
            case SCHON_GEFUNDEN -> {
                if (klick) {
                    zeilen.addAll(sprache.bau(FundSatz.SCHON_GEFUNDEN, 1L, Einsatz.keine()));
                }
            }
            case GESTOERT -> zeilen.addAll(sprache.bau(FundSatz.GESTOERT, 1L,
                    Einsatz.keine()));
        }
        return List.copyOf(zeilen);
    }

    /** Mark und Kosmetik einer Belohnung - jede Zeile nur, wenn es etwas gab. */
    private void belohnung(List<Component> zeilen, long mark, String kosmetik) {
        if (mark > 0L) {
            zeilen.addAll(sprache.bau(FundSatz.BELOHNUNG, 1L,
                    Einsatz.von("betrag", sprache.betrag(mark))));
        }
        if (kosmetik != null) {
            zeilen.addAll(sprache.bau(FundSatz.FREIGESCHALTET, 1L,
                    Einsatz.von("name", sprache.wort(new Muenzname(kosmetik),
                            Einsatz.keine())).mit("posten", kosmetik)));
        }
    }

    /** Was das Team im Protokoll liest - der Fund, und was nicht vergeben werden konnte. */
    private void protokolliere(String name, UUID kennung, Fundbuch.Fund fund) {
        String stelle = fund.stelle().schluessel();
        switch (fund.bescheid()) {
            case NEU -> protokoll.info(name + " hat das Fundstueck " + stelle + " gefunden ("
                    + fund.stelle().stufe().schluessel() + ", " + fund.gefunden() + " von "
                    + fund.alle() + "): " + fund.mark() + " Mark"
                    + fund.kosmetik().map(posten -> " + " + posten).orElse("")
                    + (fund.alleBelohnt() ? " - ALLE gefunden: " + fund.markAlle() + " Mark"
                            + fund.kosmetikAlle().map(posten -> " + " + posten).orElse("")
                            : ""));
            case GESTOERT -> protokoll.warning("Fundstueck " + stelle + " fuer " + name
                    + " (" + kennung + ") nicht eingetragen: " + fund.stoerung()
                    .map(fehler -> fehler.getClass().getSimpleName() + ": "
                            + fehler.getMessage()).orElse("?") + " - der naechste Versuch"
                    + " zahlt nie doppelt.");
            case SCHON_GEFUNDEN -> {
                // Der haeufigste Fall - nichts zu protokollieren.
            }
        }
        if (!fund.nichtVergeben().isEmpty()) {
            protokoll.warning("Fundstueck " + stelle + " fuer " + name + ": Die Kosmetik "
                    + fund.nichtVergeben() + " steht in fundstuecke, aber nicht (mehr) in"
                    + " muenzhaus.kosmetik.posten oder gehoert einer Freistadt - nicht"
                    + " vergeben.");
        }
    }

    /**
     * Klang und Funken eines neuen Fundes - NUR fuer den Finder: {@code Player.playSound}
     * und {@code Player.spawnParticle} erreichen niemanden sonst, und so verraet der Fund
     * keinem Zuschauer die Stelle.
     *
     * <p>Statisch und nur im Betrieb gerufen: {@link Sound} und {@link Particle} lassen sich
     * ohne Server nicht nennen.
     */
    static void spieleEffekt(Player wer, Fundbuch.Fund fund) {
        Location bei = wer.getLocation().add(0.0, 1.0, 0.0);
        if (fund.stelle().art() == Fundstelle.Art.KLICK) {
            var ort = fund.stelle().ort();
            bei = new Location(wer.getWorld(), ort.vonX() + 0.5, ort.vonY() + 0.5,
                    ort.vonZ() + 0.5);
        }
        float hoehe = switch (fund.stelle().stufe()) {
            case LEICHT -> 1.0f;
            case MITTEL -> 1.3f;
            case SCHWER -> 1.6f;
        };
        wer.playSound(wer.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, hoehe);
        wer.spawnParticle(Particle.HAPPY_VILLAGER, bei, 14, 0.4, 0.4, 0.4);
        if (fund.alleBelohnt()) {
            wer.playSound(wer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        }
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Player wer, List<Component> zeilen) {
        zeilen.forEach(wer::sendMessage);
    }
}
