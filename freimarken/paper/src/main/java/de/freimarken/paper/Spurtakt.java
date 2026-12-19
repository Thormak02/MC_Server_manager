package de.freimarken.paper;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Spurregel;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Der Takt der Flug- und Reitspur [08.12.2026, E7] und der Aura [R55 A55] - je Tick einmal
 * gerufen, gezeichnet alle {@code takt-ticks} je Art.
 *
 * <p><b>Ein Takt und keine Bewegungswache:</b> Ob {@code PlayerMoveEvent} beim Gleiten und
 * beim Reiten verlaesslich kommt, ist UNGEMESSEN (auf einem Tier bewegt sich das Tier, nicht
 * der Spieler). Der Takt fragt darum selbst, und nur die TRAEGER aus dem Kosmetikstand -
 * wer keine Spur traegt, kostet nichts. Erst ein Probeserver im Merge misst, ob eine
 * Bewegungswache genuegte.
 *
 * <p><b>Der Vorrang</b> steht in {@link Spurregel#welcheArt}: Wer gleitet, bekommt die
 * Flugspur, wer sitzt, die Reitspur - und die nur auf einem Tier aus {@code reittiere:}.
 * Die Drossel nach dem Weg haelt {@link Spurregel.Wegmerker} je Art getrennt.
 *
 * <p><b>Im Rennen</b> ({@code in-rennen: false}) fragt der Takt die Rennleitung ueber ein
 * Praedikat, das beim AUFRUF liest - eine Rennleitung, die erst spaeter entsteht, gilt so
 * auch.
 *
 * <p><b>Die Aura im Stand</b> [18.12.2026, R55 A55] zeichnet derselbe Takt alle
 * {@code aura.takt-ticks}: ein Kreis um den Rumpf, nur wer {@code stillstand-ms} lang still
 * steht ({@link Spurregel.Stillstandmerker}) und weder gleitet noch sitzt. Gemessen wird nur
 * im Takt und nur fuer Traeger einer Aura - nie je Bewegung. Wer geht, zieht die Laufspur
 * der Spurwache, wer gleitet oder reitet, seine Spur hier; nie beides.
 */
final class Spurtakt implements Runnable, Listener {

    private final Supplier<Kosmetikstand> stand;
    private final Supplier<Kosmetikwerte> werte;
    private final Supplier<Effekthand> hand;
    private final Weltabbild welten;
    private final Function<UUID, Player> spielerVon;
    private final Predicate<UUID> imRennen;
    private final LongSupplier uhrMs;
    private final Logger protokoll;
    private final Spurregel.Wegmerker merker = new Spurregel.Wegmerker();
    private final Spurregel.Stillstandmerker stillstand = new Spurregel.Stillstandmerker();

    private long tick;
    private boolean gemeldet;

    /**
     * @param uhrMs eine stetige Uhr in Millisekunden, die nicht zurueckspringt - fuer den
     *              Stillstand der Aura [R55 A55]
     */
    Spurtakt(Supplier<Kosmetikstand> stand, Supplier<Kosmetikwerte> werte,
             Supplier<Effekthand> hand,
             Function<String, String> weltschluessel, Function<UUID, Player> spielerVon,
             Predicate<UUID> imRennen, LongSupplier uhrMs, Logger protokoll) {
        if (stand == null || werte == null || hand == null || weltschluessel == null
                || spielerVon == null || imRennen == null || uhrMs == null
                || protokoll == null) {
            throw new IllegalArgumentException("Der Spurtakt braucht Stand, Werte, Hand,"
                    + " Weltschluessel, Spieler, Rennfrage, Uhr und Protokoll");
        }
        this.stand = stand;
        this.werte = werte;
        this.hand = hand;
        this.welten = new Weltabbild(weltschluessel);
        this.spielerVon = spielerVon;
        this.imRennen = imRennen;
        this.uhrMs = uhrMs;
        this.protokoll = protokoll;
    }

    @Override
    public void run() {
        tick++;
        Kosmetikstand jetzt = stand.get();
        Effekthand malt = hand.get();
        if (jetzt == null || malt == null) {
            return;
        }
        Kosmetikwerte gilt = werte.get();
        Set<String> erlaubt = welten.schluessel(gilt.spur().welten());
        int sichtweite = gilt.spur().sichtweite();
        Kosmetikwerte.Flugspurwerte flug = gilt.flugspur();
        if (tick % flug.taktTicks() == 0) {
            zeichne(jetzt, malt, Kosmetikart.FLUGSPUR, flug.anzahl(), flug.mindestweg(), sichtweite,
                    erlaubt, gilt.reitspur());
        }
        Kosmetikwerte.Reitspurwerte reit = gilt.reitspur();
        if (tick % reit.taktTicks() == 0) {
            zeichne(jetzt, malt, Kosmetikart.REITSPUR, reit.anzahl(), reit.mindestweg(), sichtweite,
                    erlaubt, reit);
        }
        Kosmetikwerte.Aurawerte aura = gilt.aura();
        if (tick % aura.taktTicks() == 0) {
            zeichneAura(jetzt, malt, aura, sichtweite, erlaubt);
        }
    }

    /**
     * Ob die Reitspur auf diesem Tier erscheint.
     *
     * @param werte die Reitspurwerte, die gelten
     * @param tier  der Name des Tieres, klein und ohne {@code minecraft:}
     * @param faehrt ob der Reiter gerade ein Rennen faehrt
     */
    static boolean reitspurErlaubt(Kosmetikwerte.Reitspurwerte werte, String tier,
                                   boolean faehrt) {
        if (!werte.reittiere().contains(tier)) {
            return false;
        }
        return werte.inRennen() || !faehrt;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        merker.vergiss(ereignis.getPlayer().getUniqueId());
        stillstand.vergiss(ereignis.getPlayer().getUniqueId());
    }

    /** Wie viele Spieler die Drossel kennt - fuer Proben. */
    int gemerkt() {
        return merker.gemerkt();
    }

    /** Wie viele Spieler der Stillstand der Aura kennt - fuer Proben [R55 A55]. */
    int stillGemerkt() {
        return stillstand.gemerkt();
    }

    /**
     * Die Aura [18.12.2026, R55 A55]: je Traeger erst der Stillstand (er merkt sich den Ort
     * auch, wenn danach nichts gezeichnet wird), dann der Vorrang, dann die Lage - und dann
     * {@code anzahl} Partikel im Kreis um den Rumpf, je Takt ein Stueck weitergedreht.
     */
    private void zeichneAura(Kosmetikstand jetzt, Effekthand malt, Kosmetikwerte.Aurawerte aura,
                             int sichtweite, Set<String> erlaubt) {
        long jetztMs = uhrMs.getAsLong();
        long runde = tick / aura.taktTicks();
        for (Map.Entry<UUID, Kosmetikposten.Laufspur> traeger
                : jetzt.traeger(Kosmetikart.AURA).entrySet()) {
            UUID wer = traeger.getKey();
            Player spieler = spielerVon.apply(wer);
            if (spieler == null) {
                continue;
            }
            Location ort = spieler.getLocation();
            boolean still = stillstand.stehtStill(wer, spieler.getWorld().key().asString(),
                    ort.getX(), ort.getY(), ort.getZ(), jetztMs, aura.stillstandMs());
            if (Spurregel.welcheArt(spieler.isGliding(), spieler.getVehicle() != null, still)
                    != Kosmetikart.AURA) {
                continue;
            }
            if (!Effekthand.lage(spieler).erlaubtIn(erlaubt)) {
                continue;
            }
            try {
                for (int nummer = 0; nummer < aura.anzahl(); nummer++) {
                    double[] versatz = Spurregel.auraVersatz(nummer, aura.anzahl(), runde);
                    malt.spur(spieler, ort.clone().add(versatz[0], Spurregel.AURA_HOEHE,
                            versatz[1]), traeger.getValue(), 1, sichtweite);
                }
            } catch (RuntimeException fehler) {
                meldeEinmal(Kosmetikart.AURA, traeger.getValue(), fehler);
            }
        }
    }

    private void zeichne(Kosmetikstand jetzt, Effekthand malt, Kosmetikart art, int anzahl, double mindestweg,
                         int sichtweite, Set<String> erlaubt,
                         Kosmetikwerte.Reitspurwerte reit) {
        for (Map.Entry<UUID, Kosmetikposten.Laufspur> traeger : jetzt.traeger(art).entrySet()) {
            UUID wer = traeger.getKey();
            Player spieler = spielerVon.apply(wer);
            if (spieler == null) {
                continue;
            }
            Entity fahrzeug = spieler.getVehicle();
            if (Spurregel.welcheArt(spieler.isGliding(), fahrzeug != null) != art) {
                continue;
            }
            if (art == Kosmetikart.REITSPUR && !reitspurErlaubt(reit,
                    fahrzeug.getType().name().toLowerCase(Locale.ROOT), imRennen.test(wer))) {
                continue;
            }
            if (!Effekthand.lage(spieler).erlaubtIn(erlaubt)) {
                continue;
            }
            Location ort = spieler.getLocation();
            if (!merker.weiter(wer, art, spieler.getWorld().key().asString(), ort.getX(),
                    ort.getY(), ort.getZ(), mindestweg)) {
                continue;
            }
            try {
                malt.spur(spieler, ort, traeger.getValue(), anzahl, sichtweite);
            } catch (RuntimeException fehler) {
                meldeEinmal(art, traeger.getValue(), fehler);
            }
        }
    }

    /** Wirft Bukkit beim Zeichnen, EINE Zeile im Protokoll bis zum naechsten Start. */
    private void meldeEinmal(Kosmetikart art, Kosmetikposten.Laufspur spur,
                             RuntimeException fehler) {
        if (!gemeldet) {
            gemeldet = true;
            protokoll.severe("Eine " + art.schluessel() + " liess sich nicht zeichnen ("
                    + spur.text() + ") - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ". Diese Zeile kommt bis zum naechsten Start nur"
                    + " einmal.");
        }
    }
}
