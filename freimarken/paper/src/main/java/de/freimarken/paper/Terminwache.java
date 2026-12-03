package de.freimarken.paper;

import de.freimarken.kern.Tagesgrenze;
import de.freimarken.kern.Termin;
import de.freimarken.kern.Terminablage;
import de.freimarken.kern.Terminbuch;
import de.freimarken.kern.Wettbewerbsbuch;
import de.freimarken.kern.Wettbewerbswerte;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Sagt Termine an, beim Beitritt und vor ihrem Beginn, und fuehrt den Angelwettbewerb im
 * Kalender. Nichts hiervon wirft nach aussen: Der Spielzeittakt und der Beitritt laufen weiter.
 */
final class Terminwache implements Listener {

    /** Die eine Zeile, die das Plugin selbst fuehrt. */
    private static final String WETTBEWERB = "angelwettbewerb";

    /** Was im Kalender steht; leerer Lauf = der Wettbewerb ist aus. */
    private record Wettbewerbszeile(Optional<Wettbewerbswerte.Lauf> lauf, String titel,
                                    String text) { }

    private final Terminbuch buch;
    private final Terminablage ablage;
    private final Wettbewerbsbuch wettbewerb;
    private final Sprache sprache;
    private final InstantSource uhr;
    private final Supplier<? extends Collection<? extends Player>> alle;
    private final Logger protokoll;

    /** Nur im Arbeitsspeicher: Ein Neustart wiederholt so keine Ansage. */
    private Instant letzterTakt;
    private LocalDate geraeumt;
    private Wettbewerbszeile geschrieben;

    Terminwache(Terminbuch buch, Terminablage ablage, Wettbewerbsbuch wettbewerb,
                Sprache sprache, InstantSource uhr,
                Supplier<? extends Collection<? extends Player>> alle, Logger protokoll) {
        this.buch = buch;
        this.ablage = ablage;
        this.wettbewerb = wettbewerb;
        this.sprache = sprache;
        this.uhr = uhr;
        this.alle = alle;
        this.protokoll = protokoll;
        this.letzterTakt = uhr.instant();
    }

    void imTakt() {
        Instant jetzt = uhr.instant();
        Instant vorher = letzterTakt;
        // Auch nach einem Wurf: Eine nachgeholte Ansage nennte eine Restzeit, die nicht stimmt.
        letzterTakt = jetzt;
        versuche("Die Ansage der Termine", () -> sageAn(vorher, jetzt));
        versuche("Der Angelwettbewerb im Kalender", () -> fuehreWettbewerb(jetzt));
        versuche("Das Aufraeumen alter Anmeldungen", () -> raeume(jetzt));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        versuche("Der Termin beim Beitritt", () -> begruesse(ereignis.getPlayer()));
    }

    void begruesse(Player spieler) {
        if (!sprache.leerGelassen(TerminSatz.BEITRITT)) {
            buch.demnaechst(uhr.instant()).ifPresent(termin -> sende(List.of(spieler),
                    sprache.bau(TerminSatz.BEITRITT, 1L,
                            Termintext.werte(sprache, termin, buch.zone()))));
        }
    }

    private void sageAn(Instant von, Instant bis) {
        for (Terminbuch.Ansage ansage : buch.faelligeAnsagen(von, bis)) {
            Termin termin = ansage.termin();
            Einsatz werte = Termintext.werte(sprache, termin, buch.zone());
            sende(alle.get(), ansage.minuten() == 0
                    ? sprache.bau(TerminSatz.ANSAGE_BEGINN, 1L, werte)
                    : sprache.bau(TerminSatz.ANSAGE, ansage.minuten(),
                            werte.mit("minuten", ansage.minuten())));
        }
    }

    private void fuehreWettbewerb(Instant jetzt) {
        Wettbewerbszeile zeile = new Wettbewerbszeile(wettbewerb.naechsterLauf(jetzt),
                sprache.wort(TerminSatz.WETTBEWERB_TITEL, Einsatz.keine()),
                sprache.wort(TerminSatz.WETTBEWERB_TEXT, Einsatz.keine()));
        if (zeile.equals(geschrieben)) {
            return;
        }
        try {
            ablage.setzeFest(WETTBEWERB, zeile.titel(), zeile.text(),
                    zeile.lauf().map(Wettbewerbswerte.Lauf::beginn).orElse(jetzt),
                    zeile.lauf().map(Wettbewerbswerte.Lauf::ende).orElse(jetzt), jetzt);
        } catch (IllegalArgumentException unbrauchbar) {
            // Gemerkt wird sie trotzdem, sonst stuende das in jedem Takt im Protokoll.
            protokoll.warning("Der Angelwettbewerb fehlt im Kalender: "
                    + unbrauchbar.getMessage() + ". Kuerze " + TerminSatz.WETTBEWERB_TITEL.pfad()
                    + " oder " + TerminSatz.WETTBEWERB_TEXT.pfad() + " in der sprache.yml.");
        }
        geschrieben = zeile;
    }

    private void raeume(Instant jetzt) {
        LocalDate heute = Tagesgrenze.tagVon(jetzt, buch.zone());
        if (!heute.equals(geraeumt)) {
            ablage.raeumeAnmeldungen(jetzt);
            geraeumt = heute;
        }
    }

    private void versuche(String was, Runnable tat) {
        Mitfahrer.versuche(protokoll, was, tat);
    }

    private static void sende(Collection<? extends Player> an, List<Component> zeilen) {
        an.forEach(einer -> zeilen.forEach(einer::sendMessage));
    }
}
