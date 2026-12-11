package de.freimarken.paper;

import de.freimarken.kern.Jagdbuch;
import de.freimarken.kern.Jagdstation;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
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
import org.bukkit.inventory.EquipmentSlot;

/**
 * Der Startknopf und die Stempel der Schnitzeljagd - und der Wochenabschluss [06.12.2026].
 *
 * <p><b>Der Klick: {@link EventPriority#LOWEST}, und das Ereignis wird ABGEBROCHEN</b> -
 * wie bei der {@link Fundwache}: Der {@link Stadtfrieden} sperrt auf HIGHEST jeden
 * Blockklick ausser Tueren, Zauntoren und Behaeltern, uebergeht aber ein abgebrochenes
 * Ereignis. Ein Stempel kommt also an, und der Spieler liest keine Absage daneben. Das
 * Startschild ist ein Wandschild: Abgebrochen oeffnet sich das Bearbeiten nicht.
 * {@code ignoreCancelled = false}, denn ein Schutz, der VORHER abgebrochen hat, verhindert
 * den Stempel nicht.
 *
 * <p><b>Abgebrochen wird NUR beim Startschild und bei der aktuellen Station</b>. Jede
 * andere Station ist ein gewoehnlicher Block ({@link Jagdbuch.Bescheid#STILL}) - die Wache
 * verraet nichts. Gezaehlt wird nur die Haupthand; die Nebenhand desselben Blocks wird
 * danach mit abgebrochen, sonst laeutete die Glocke beim Stempel doch.
 *
 * <p><b>Der Takt</b> ({@link #imTakt}) zahlt den Wochenbesten der vergangenen Wochen aus -
 * er laeuft unabhaengig vom Aushang und davon, ob es Stationen gibt.
 */
final class Jagdwache implements Listener {

    private final Jagdbuch buch;
    private final World welt;
    private final Jagdliste.Knopf knopf;
    private final Sprache sprache;
    private final BiConsumer<Player, Jagdbuch.Antwort> effekt;
    private final Clock uhr;
    private final Supplier<? extends Collection<? extends Player>> alle;
    private final Function<UUID, Player> spieler;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;
    /** Der zuletzt gestempelte Block je Spieler - fuer die Nebenhand desselben Klicks. */
    private final Map<UUID, Long> letzterStempel = new HashMap<>();
    private LocalDate abgeschlossen;
    /** Der Haken am Ende einer Jagd [A33] - Konfetti aus dem Vorrat; ohne Anschluss nichts. */
    private java.util.function.Consumer<Player> geschafftHaken = wer -> { };

    /**
     * @param welt  die Welt der Jagd - darf {@code null} sein, dann wird die Wache nicht
     *              angemeldet
     * @param knopf das Startschild - darf {@code null} sein
     */
    Jagdwache(Jagdbuch buch, World welt, Jagdliste.Knopf knopf, Sprache sprache,
              BiConsumer<Player, Jagdbuch.Antwort> effekt, Clock uhr,
              Supplier<? extends Collection<? extends Player>> alle,
              Function<UUID, Player> spieler, Blocktext.Namensgeber namen, Logger protokoll) {
        if (buch == null || sprache == null || effekt == null || uhr == null || alle == null
                || spieler == null || namen == null || protokoll == null) {
            throw new IllegalArgumentException("Die Jagdwache braucht Buch, Sprache, Effekt,"
                    + " Uhr, Spielerlisten, Namen und Protokoll");
        }
        this.buch = buch;
        this.welt = welt;
        this.knopf = knopf;
        this.sprache = sprache;
        this.effekt = effekt;
        this.uhr = uhr;
        this.alle = alle;
        this.spieler = spieler;
        this.namen = namen;
        this.protokoll = protokoll;
    }

    /** Wer jeden bekommt, der eine Jagd geschafft hat [A33] - das Konfetti; null: keiner. */
    void gibGeschafftHaken(java.util.function.Consumer<Player> haken) {
        this.geschafftHaken = haken == null ? wer -> { } : haken;
    }

    /** Ob es ueberhaupt etwas anzuklicken gibt. */
    boolean hatStationen() {
        return welt != null && buch.aktiv();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimKlicken(PlayerInteractEvent ereignis) {
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = ereignis.getClickedBlock();
        if (block == null || welt == null || !welt.equals(block.getWorld())) {
            return;
        }
        Player wer = ereignis.getPlayer();
        if (knopf != null && knopf.liegtAuf(block.getX(), block.getY(), block.getZ())) {
            // Das Startschild: fuer BEIDE Haende abgebrochen, sonst oeffnet sich das Schild.
            ereignis.setCancelled(true);
            if (ereignis.getHand() == EquipmentSlot.HAND) {
                sende(wer, starte(wer));
            }
            return;
        }
        long schluessel = schluessel(block.getX(), block.getY(), block.getZ());
        if (ereignis.getHand() != EquipmentSlot.HAND) {
            Long zuletzt = letzterStempel.remove(wer.getUniqueId());
            if (zuletzt != null && zuletzt == schluessel) {
                ereignis.setCancelled(true);
            }
            return;
        }
        Jagdbuch.Antwort antwort = buch.klick(wer.getUniqueId(), block.getX(), block.getY(),
                block.getZ());
        if (antwort == null || antwort.bescheid() == Jagdbuch.Bescheid.STILL) {
            if (antwort != null) {
                // STILL mit Stoerung: nur ins Protokoll - eine Meldung verriete den Vorrat.
                protokolliere(wer, antwort);
            }
            return;
        }
        ereignis.setCancelled(true);
        letzterStempel.put(wer.getUniqueId(), schluessel);
        if (antwort.bescheid() == Jagdbuch.Bescheid.GESTEMPELT
                || antwort.bescheid() == Jagdbuch.Bescheid.GESCHAFFT) {
            try {
                effekt.accept(wer, antwort);
            } catch (RuntimeException fehler) {
                protokoll.warning("Schnitzeljagd: Klang und Funken gingen nicht ("
                        + fehler.getClass().getSimpleName() + ")");
            }
        }
        if (antwort.bescheid() == Jagdbuch.Bescheid.GESCHAFFT) {
            try {
                // Der Haken [A33]: Konfetti. Ein Wurf haelt die Jagd nicht auf.
                geschafftHaken.accept(wer);
            } catch (RuntimeException fehler) {
                protokoll.warning("Schnitzeljagd: Haken am Ende gestoert ("
                        + fehler.getClass().getSimpleName() + ")");
            }
        }
        protokolliere(wer, antwort);
        sende(wer, zeilen(sprache, antwort));
    }

    /**
     * DER EINE Start einer Jagd [07.12.2026, O2] - fuer das Startschild am Aushang und den
     * Jagdmeister. Ein zweiter Start auf einen laufenden Lauf antwortet nur mit dem Stand.
     */
    List<Component> starte(Player wer) {
        Jagdbuch.Antwort antwort = buch.starte(wer.getUniqueId());
        protokolliere(wer, antwort);
        return zeilen(sprache, antwort);
    }

    /** Was der Jagdmeister zeigt [O2]: Stempel, Stationen der Woche, Wochenbester. */
    Figurmenue.Jagdlage lage(Player wer, String figur) {
        Jagdbuch.Antwort stand = buch.stand(wer.getUniqueId());
        java.util.Optional<de.freimarken.kern.Jagdablage.Zeitzeile> bester =
                buch.wochenbester();
        return new Figurmenue.Jagdlage(figur, stand.stempel(), stand.von(),
                bester.map(z -> namen.von(z.spieler())).orElse(null),
                bester.map(z -> Rennzeit.text(z.zeitMs())).orElse(null));
    }

    private static long schluessel(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) y & 0xFFFL);
    }

    /**
     * Was ein Spieler zu einer Antwort des Jagdbuchs liest - fuer Wache und Befehl. Leer bei
     * {@link Jagdbuch.Bescheid#STILL}.
     */
    static List<Component> zeilen(Sprache sprache, Jagdbuch.Antwort antwort) {
        List<Component> zeilen = new ArrayList<>();
        int von = antwort.von();
        switch (antwort.bescheid()) {
            case KEINE_JAGD -> zeilen.addAll(sprache.bau(JagdSatz.KEINE, 1L, Einsatz.keine()));
            case GESTARTET -> {
                zeilen.addAll(sprache.bau(JagdSatz.GESTARTET, 1L, Einsatz.von("von", von)));
                zweitlauf(sprache, zeilen, antwort);
                raetsel(sprache, zeilen, antwort, 1);
            }
            case NEU_BEGONNEN -> {
                zeilen.addAll(sprache.bau(JagdSatz.NEU_BEGONNEN, 1L, Einsatz.von("von", von)));
                zweitlauf(sprache, zeilen, antwort);
                raetsel(sprache, zeilen, antwort, 1);
            }
            case LAEUFT -> {
                zeilen.addAll(pass(sprache, antwort));
                zweitlauf(sprache, zeilen, antwort);
                raetsel(sprache, zeilen, antwort, antwort.stempel() + 1);
            }
            case SCHON_FERTIG -> zeilen.addAll(sprache.bau(JagdSatz.SCHON_FERTIG, 1L,
                    Einsatz.von("zeit", Rennzeit.text(antwort.zeitMs()))));
            case KEIN_LAUF -> zeilen.addAll(sprache.bau(JagdSatz.KEIN_LAUF, 1L,
                    Einsatz.keine()));
            case ABGELAUFEN -> zeilen.addAll(sprache.bau(JagdSatz.ABGELAUFEN, 1L,
                    Einsatz.keine()));
            case STILL -> {
                // Nichts verraten.
            }
            case GESTEMPELT -> {
                zeilen.addAll(gestempelt(sprache, antwort));
                raetsel(sprache, zeilen, antwort, antwort.stempel() + 1);
            }
            case GESCHAFFT -> {
                zeilen.addAll(gestempelt(sprache, antwort));
                zeilen.addAll(sprache.bau(JagdSatz.GESCHAFFT, 1L, Einsatz.von("zeit",
                        Rennzeit.text(antwort.zeitMs())).mit("von", von)));
                if (antwort.mark() > 0L) {
                    zeilen.addAll(sprache.bau(JagdSatz.BELOHNUNG, 1L,
                            Einsatz.von("betrag", sprache.betrag(antwort.mark()))));
                }
                antwort.kosmetik().ifPresent(posten -> zeilen.addAll(
                        freigeschaltet(sprache, posten)));
            }
            case TIPP -> zeilen.addAll(sprache.bau(JagdSatz.TIPP, 1L, Einsatz.von("tipp",
                    antwort.naechste().map(Jagdstation::tipp).orElse("-"))));
            case TIPP_NOCH_NICHT -> zeilen.addAll(sprache.bau(JagdSatz.TIPP_NOCH_NICHT, 1L,
                    Einsatz.von("minuten", antwort.minuten())));
            case GESTOERT -> zeilen.addAll(sprache.bau(JagdSatz.GESTOERT, 1L,
                    Einsatz.keine()));
        }
        return List.copyOf(zeilen);
    }

    private static List<Component> pass(Sprache sprache, Jagdbuch.Antwort antwort) {
        return sprache.bau(JagdSatz.STEMPELPASS, 1L, Einsatz.von("stempel", antwort.stempel())
                .mit("von", antwort.von()));
    }

    private static List<Component> gestempelt(Sprache sprache, Jagdbuch.Antwort antwort) {
        return sprache.bau(JagdSatz.GESTEMPELT, 1L, Einsatz.von("ort",
                antwort.gestempelt().map(Jagdstation::ort).orElse("-"))
                .mit("stempel", antwort.stempel()).mit("von", antwort.von()));
    }

    /**
     * Der Hinweis, dass dieser Lauf nicht fuer den Wochenbesten zaehlt - nur bei einem
     * Zweitlauf. Ohne offene Mark ein eigener Satz: "0 Mark gibt es trotzdem" waere falsch.
     */
    private static void zweitlauf(Sprache sprache, List<Component> zeilen,
            Jagdbuch.Antwort antwort) {
        if (antwort.zweitlauf().isEmpty()) {
            return;
        }
        long offen = antwort.zweitlauf().getAsLong();
        if (offen > 0L) {
            zeilen.addAll(sprache.bau(JagdSatz.ZWEITLAUF, 1L,
                    Einsatz.von("betrag", sprache.betrag(offen))));
        } else {
            zeilen.addAll(sprache.bau(JagdSatz.ZWEITLAUF_OHNE_BELOHNUNG, 1L,
                    Einsatz.keine()));
        }
    }

    /** Das Raetsel der Station, die jetzt gilt - je Zeile ein Satz. */
    private static void raetsel(Sprache sprache, List<Component> zeilen,
            Jagdbuch.Antwort antwort, int nummer) {
        if (antwort.naechste().isEmpty()) {
            return;
        }
        zeilen.addAll(sprache.bau(JagdSatz.RAETSEL_KOPF, 1L, Einsatz.von("nummer", nummer)
                .mit("von", antwort.von())));
        for (String zeile : antwort.naechste().get().raetsel()) {
            zeilen.addAll(sprache.bau(JagdSatz.RAETSEL_ZEILE, 1L, Einsatz.von("zeile",
                    zeile)));
        }
    }

    private static List<Component> freigeschaltet(Sprache sprache, String posten) {
        return sprache.bau(JagdSatz.FREIGESCHALTET, 1L, Einsatz.von("name",
                sprache.wort(new Muenzname(posten), Einsatz.keine())).mit("posten", posten));
    }

    /** Was das Team im Protokoll liest. */
    private void protokolliere(Player wer, Jagdbuch.Antwort antwort) {
        switch (antwort.bescheid()) {
            case GESCHAFFT -> protokoll.info(wer.getName() + " hat die Schnitzeljagd geschafft ("
                    + Rennzeit.text(antwort.zeitMs()) + "): " + antwort.mark() + " Mark"
                    + antwort.kosmetik().map(posten -> " + " + posten).orElse(""));
            case GESTOERT -> protokoll.warning("Schnitzeljagd fuer " + wer.getName() + " ("
                    + wer.getUniqueId() + ") gestoert: " + antwort.stoerung()
                    .map(fehler -> fehler.getClass().getSimpleName() + ": "
                            + fehler.getMessage()).orElse("?") + " - der naechste Versuch"
                    + " zahlt nie doppelt.");
            case STILL -> antwort.stoerung().ifPresent(fehler -> protokoll.warning(
                    "Schnitzeljagd: Klick von " + wer.getName() + " nicht lesbar ("
                            + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                            + ") - die Wache schweigt, damit der Vorrat geheim bleibt."));
            default -> {
                // Nichts zu protokollieren.
            }
        }
        if (!antwort.nichtVergeben().isEmpty()) {
            protokoll.warning("Schnitzeljagd fuer " + wer.getName() + ": Die Kosmetik "
                    + antwort.nichtVergeben() + " steht in jagd.belohnung, aber nicht (mehr)"
                    + " in muenzhaus.kosmetik.posten - nicht vergeben.");
        }
    }

    /**
     * Ein Schlag des Takts: der Wochenbeste der vergangenen Wochen, jede Woche einmal. Wirft
     * nie.
     */
    void imTakt() {
        try {
            Instant jetzt = uhr.instant();
            LocalDate woche = buch.wocheVon(jetzt);
            if (woche.equals(abgeschlossen)) {
                return;
            }
            Jagdbuch.Wochenabschluss abschluss = buch.schliesseWochen(jetzt);
            for (RuntimeException fehler : abschluss.stoerungen()) {
                protokoll.warning("Wochenabschluss der Schnitzeljagd gestoert ("
                        + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                        + ") - der naechste Takt versucht es erneut.");
            }
            if (abschluss.stoerungen().isEmpty()) {
                abgeschlossen = woche;
            }
            for (Jagdbuch.Wochenpreis preis : abschluss.preise()) {
                melde(preis);
            }
        } catch (RuntimeException fehler) {
            protokoll.warning("Wochenabschluss der Schnitzeljagd: "
                    + fehler.getClass().getSimpleName() + " - der naechste Takt versucht es"
                    + " erneut.");
        }
    }

    private void melde(Jagdbuch.Wochenpreis preis) {
        protokoll.info("Wochenbester der Schnitzeljagd " + preis.woche() + ": " + preis.spieler()
                + " (" + Rennzeit.text(preis.zeitMs()) + ") - " + preis.mark() + " Mark"
                + preis.kosmetik().map(posten -> " + " + posten).orElse(""));
        if (!preis.nichtVergeben().isEmpty()) {
            protokoll.warning("Wochenbester der Schnitzeljagd: Die Kosmetik "
                    + preis.nichtVergeben() + " steht in jagd.belohnung, aber nicht (mehr) in"
                    + " muenzhaus.kosmetik.posten - nicht vergeben.");
        }
        List<Component> anAlle = sprache.bau(JagdSatz.WOCHENBESTER, 1L, Einsatz.von("name",
                namen.von(preis.spieler())).mit("zeit", Rennzeit.text(preis.zeitMs())));
        for (Player jeder : alle.get()) {
            sende(jeder, anAlle);
        }
        Player sieger = spieler.apply(preis.spieler());
        if (sieger != null) {
            List<Component> eigene = new ArrayList<>(sprache.bau(JagdSatz.WOCHENBESTER_DU, 1L,
                    Einsatz.von("zeit", Rennzeit.text(preis.zeitMs()))
                            .mit("betrag", sprache.betrag(preis.mark()))));
            preis.kosmetik().ifPresent(posten -> eigene.addAll(freigeschaltet(sprache,
                    posten)));
            sende(sieger, eigene);
        }
    }

    /**
     * Klang und Funken eines Stempels - NUR fuer den Spieler: So verraet der Stempel keinem
     * Zuschauer die Station. Statisch und nur im Betrieb gerufen.
     */
    static void spieleEffekt(Player wer, Jagdbuch.Antwort antwort) {
        Location bei = antwort.gestempelt().map(station -> new Location(wer.getWorld(),
                station.x() + 0.5, station.y() + 0.8, station.z() + 0.5))
                .orElse(wer.getLocation().add(0.0, 1.0, 0.0));
        boolean geschafft = antwort.bescheid() == Jagdbuch.Bescheid.GESCHAFFT;
        wer.playSound(wer.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f,
                geschafft ? 1.6f : 1.2f);
        wer.spawnParticle(Particle.HAPPY_VILLAGER, bei, 12, 0.35, 0.35, 0.35);
        if (geschafft) {
            wer.playSound(wer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        }
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Player wer, List<Component> zeilen) {
        zeilen.forEach(wer::sendMessage);
    }
}
