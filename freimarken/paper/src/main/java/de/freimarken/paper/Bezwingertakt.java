package de.freimarken.paper;

import de.freimarken.kern.Bezwingerwoche;
import de.freimarken.kern.Gegnerwerte;
import java.time.InstantSource;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Der WOCHENBESTE BEZWINGER im Spielzeittakt [13.12.2026, B48] - ein Mitfahrer wie der
 * {@link Renntakt}: Hat eine neue Woche begonnen, zahlt die {@link Bezwingerwoche} die
 * vergangenen aus (einmal je Woche, der Riegel liegt in der Datenbank). Hier steht nur,
 * welche Woche zuletzt GANZ abgeschlossen ist - fluechtig: Nach einem Neustart fragt der
 * erste Takt erneut, und der Riegel sagt nein. Wirft nie nach aussen ({@link Mitfahrer}).
 */
final class Bezwingertakt {

    private final Bezwingerwoche woche;
    private final Supplier<Gegnerwerte> werte;
    private final Supplier<ZoneId> zone;
    private final BiFunction<UUID, List<String>, List<String>> verleihe;
    private final Predicate<String> istPosten;
    private final Supplier<Sprache> sprache;
    private final InstantSource uhr;
    private final Supplier<? extends Collection<? extends Player>> alle;
    private final Function<UUID, Player> spieler;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;

    /** Fluechtig, siehe den Klassenkopf. */
    private LocalDate abgeschlossen;

    Bezwingertakt(Bezwingerwoche woche, Supplier<Gegnerwerte> werte, Supplier<ZoneId> zone,
                  BiFunction<UUID, List<String>, List<String>> verleihe,
                  Predicate<String> istPosten, Supplier<Sprache> sprache, InstantSource uhr,
                  Supplier<? extends Collection<? extends Player>> alle,
                  Function<UUID, Player> spieler, Blocktext.Namensgeber namen,
                  Logger protokoll) {
        if (woche == null || werte == null || zone == null || verleihe == null
                || istPosten == null || sprache == null || uhr == null || alle == null
                || spieler == null || namen == null || protokoll == null) {
            throw new IllegalArgumentException("Der Bezwingertakt braucht alle Naehte");
        }
        this.woche = woche;
        this.werte = werte;
        this.zone = zone;
        this.verleihe = verleihe;
        this.istPosten = istPosten;
        this.sprache = sprache;
        this.uhr = uhr;
        this.alle = alle;
        this.spieler = spieler;
        this.namen = namen;
        this.protokoll = protokoll;
    }

    /** Ein Schlag des Spielzeittakts. */
    void imTakt() {
        Instant jetzt = uhr.instant();
        ZoneId z = zone.get();
        LocalDate diese = Bezwingerwoche.wocheVon(jetzt, z);
        if (diese.equals(abgeschlossen)) {
            return;
        }
        Gegnerwerte.Wochenbester preis = werte.get().titel().wochenbester();
        Bezwingerwoche.Abschluss abschluss = woche.schliesseWochen(jetzt, z, preis, verleihe,
                istPosten);
        for (RuntimeException fehler : abschluss.stoerungen()) {
            protokoll.warning("Wochenbester Bezwinger gestoert ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ") - der naechste Takt versucht es erneut.");
        }
        if (abschluss.fertig()) {
            abgeschlossen = diese;
        }
        for (Bezwingerwoche.Preis p : abschluss.preise()) {
            melde(p);
        }
    }

    private void melde(Bezwingerwoche.Preis p) {
        protokoll.info("Wochenbester Bezwinger " + p.woche() + ": " + p.spieler() + " ("
                + p.siege() + " Siege) - " + p.mark() + " Mark"
                + p.kosmetik().map(posten -> " + " + posten).orElse(""));
        if (!p.nichtVergeben().isEmpty()) {
            protokoll.warning("Wochenbester Bezwinger: Der Titel " + p.nichtVergeben()
                    + " steht in gegner.yml titel.wochenbester, aber nicht als Spielerkosmetik"
                    + " unter muenzhaus.kosmetik.posten - nicht vergeben.");
        }
        Sprache s = sprache.get();
        if (s == null) {
            return;
        }
        List<Component> ansage = s.bau(GegnerSatz.WOCHENBESTER, 1L,
                Einsatz.von("name", namen.von(p.spieler())).mit("siege", (long) p.siege()));
        for (Player wer : alle.get()) {
            sende(wer, ansage);
        }
        Player sieger = spieler.apply(p.spieler());
        if (sieger != null) {
            sende(sieger, new ArrayList<>(s.bau(GegnerSatz.WOCHENBESTER_DU, 1L,
                    Einsatz.von("siege", (long) p.siege()).mit("betrag", s.betrag(p.mark())))));
        }
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Player wer, List<Component> zeilen) {
        zeilen.forEach(wer::sendMessage);
    }
}
