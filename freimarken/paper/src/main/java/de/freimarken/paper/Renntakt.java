package de.freimarken.paper;

import de.freimarken.kern.Regattabuch;
import de.freimarken.kern.Rennbuch;
import de.freimarken.kern.Rennplan;
import de.freimarken.kern.Terminablage;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Die Minutenarbeit der Rennen - ein Mitfahrer im Spielzeittakt (Plan 8.8: KEIN eigener
 * Zeitgeber fuer Minutenarbeit) [05.12.2026].
 *
 * <p>Vier Dinge je Takt, jedes ein billiger Vortest:
 *
 * <ol>
 *   <li><b>Der Wochenwechsel</b>: Hat eine neue Woche begonnen, zahlt das {@link Rennbuch} die
 *       Wochenbesten der vergangenen aus - einmal je Woche und Strecke, der Riegel liegt in
 *       der Ablage. Hier steht nur, welche Woche zuletzt GANZ abgeschlossen ist (fluechtig:
 *       nach einem Neustart fragt der erste Takt erneut, und der Riegel sagt nein).</li>
 *   <li><b>Das geplante Bootsrennen</b>: Geht die Anmeldung auf, wird es angesagt, und die
 *       {@link Rennleitung} uebernimmt es - sie zaehlt herunter und startet.</li>
 *   <li><b>Die Nachlese</b>: Ein Rennen mit Anmeldungen, das nie lief, faellt aus - jedes
 *       Startgeld geht zurueck.</li>
 *   <li><b>Der Kalender</b>: das naechste Bootsrennen als Zeile {@code bootsrennen}, wie der
 *       Angelwettbewerb - geschrieben nur, wenn sie sich geaendert hat.</li>
 * </ol>
 *
 * <p>Nichts davon wirft nach aussen: Der Spielzeittakt laeuft weiter ({@link Mitfahrer}).
 */
final class Renntakt {

    /** Die Zeile, die das Plugin im Kalender fuehrt. */
    static final String KALENDER = "bootsrennen";

    /** Was im Kalender steht; leeres Rennen = keines geplant. */
    private record Kalenderzeile(Optional<Rennplan.Regatta> regatta, String titel,
                                 String text) {
    }

    private final Rennbuch buch;
    private final Regattabuch regatten;
    private final Rennleitung leitung;
    private final Terminablage termine;
    private final Sprache sprache;
    private final Clock uhr;
    private final Supplier<? extends Collection<? extends Player>> alle;
    private final Function<UUID, Player> spieler;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;

    /** Fluechtig, siehe den Klassenkopf. */
    private LocalDate abgeschlossen;
    private String angesagt;
    private Kalenderzeile geschrieben;

    Renntakt(Rennbuch buch, Regattabuch regatten, Rennleitung leitung, Terminablage termine,
             Sprache sprache, Clock uhr, Supplier<? extends Collection<? extends Player>> alle,
             Function<UUID, Player> spieler, Blocktext.Namensgeber namen, Logger protokoll) {
        if (buch == null || regatten == null || leitung == null || termine == null
                || sprache == null || uhr == null || alle == null || spieler == null
                || namen == null || protokoll == null) {
            throw new IllegalArgumentException("Der Renntakt braucht Buch, Regatten, Leitung,"
                    + " Kalender, Sprache, Uhr, Spielernaehte, Namen und Protokoll");
        }
        this.buch = buch;
        this.regatten = regatten;
        this.leitung = leitung;
        this.termine = termine;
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
        Mitfahrer.versuche(protokoll, "Der Wochenabschluss der Rennen",
                () -> schliesseWoche(jetzt));
        Mitfahrer.versuche(protokoll, "Das geplante Bootsrennen", () -> fuehreRegatta(jetzt));
        Mitfahrer.versuche(protokoll, "Die Nachlese der Bootsrennen", this::raeumeAuf);
        Mitfahrer.versuche(protokoll, "Das Bootsrennen im Kalender",
                () -> fuehreKalender(jetzt));
    }

    private void schliesseWoche(Instant jetzt) {
        LocalDate woche = buch.wocheVon(jetzt);
        if (woche.equals(abgeschlossen) || buch.verzeichnis().leer()) {
            return;
        }
        Rennbuch.Wochenabschluss abschluss = buch.schliesseWochen(jetzt);
        for (RuntimeException fehler : abschluss.stoerungen()) {
            protokoll.warning("Wochenabschluss der Rennen gestoert ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ") - der naechste Takt versucht es erneut.");
        }
        if (abschluss.stoerungen().isEmpty()) {
            abgeschlossen = woche;
        }
        for (Rennbuch.Wochenpreis preis : abschluss.preise()) {
            protokoll.info("Wochenbester " + preis.woche() + " auf "
                    + preis.strecke().schluessel() + ": " + preis.spieler() + " ("
                    + Rennzeit.text(preis.zeitMs()) + ") - " + preis.mark() + " Mark"
                    + preis.kosmetik().map(posten -> " + " + posten).orElse(""));
            if (!preis.nichtVergeben().isEmpty()) {
                protokoll.warning("Wochenbester auf " + preis.strecke().schluessel()
                        + ": Die Kosmetik " + preis.nichtVergeben() + " steht in"
                        + " rennen.belohnung, aber nicht (mehr) in muenzhaus.kosmetik.posten"
                        + " - nicht vergeben.");
            }
            sendeAnAlle(zeilen(RennSatz.WOCHENBESTER, Einsatz.von("titel",
                    preis.strecke().titel()).mit("name", namen.von(preis.spieler()))
                    .mit("zeit", Rennzeit.text(preis.zeitMs()))));
            Player sieger = spieler.apply(preis.spieler());
            if (sieger != null) {
                List<Component> eigene = new ArrayList<>(zeilen(RennSatz.WOCHENBESTER_DU,
                        Einsatz.von("titel", preis.strecke().titel())
                                .mit("zeit", Rennzeit.text(preis.zeitMs()))
                                .mit("betrag", sprache.betrag(preis.mark()))));
                preis.kosmetik().ifPresent(posten -> eigene.addAll(
                        leitung.freigeschaltet(posten)));
                sende(sieger, eigene);
            }
        }
    }

    private void fuehreRegatta(Instant jetzt) {
        Optional<Rennplan.Regatta> aktuell = regatten.aktuell(jetzt);
        if (aktuell.isEmpty()) {
            return;
        }
        Rennplan.Regatta regatta = aktuell.get();
        if (regatta.anmeldungOffen(jetzt) && !regatta.schluessel().equals(angesagt)) {
            angesagt = regatta.schluessel();
            sendeAnAlle(zeilen(RennSatz.ANSAGE_ANMELDUNG, Einsatz.von("titel",
                    regatten.strecke().map(strecke -> strecke.titel()).orElse(""))
                    .mit("wann", wann(regatta.beginn()))
                    .mit("startgeld", sprache.betrag(regatten.plan().startgeld()))));
        }
        leitung.bereite(regatta);
    }

    private void raeumeAuf() {
        for (Regattabuch.Entscheid entscheid : regatten.raeumeAuf(leitung.laufendeRegatta())) {
            protokoll.info("Bootsrennen-Nachlese: ein Rennen lief nie - " + entscheid.bescheid()
                    + ", erstattet " + entscheid.topf() + " Mark an "
                    + entscheid.erstattet().size() + " Spieler.");
            leitung.meldeErstattung(entscheid);
        }
    }

    private void fuehreKalender(Instant jetzt) {
        Kalenderzeile zeile = new Kalenderzeile(regatten.naechste(jetzt),
                sprache.wort(RennSatz.KALENDER_TITEL, Einsatz.keine()),
                sprache.wort(RennSatz.KALENDER_TEXT, Einsatz.von("startgeld",
                        sprache.betrag(regatten.plan().startgeld()))));
        if (zeile.equals(geschrieben)) {
            return;
        }
        try {
            termine.setzeFest(KALENDER, zeile.titel(), zeile.text(),
                    zeile.regatta().map(Rennplan.Regatta::beginn).orElse(jetzt),
                    zeile.regatta().map(Rennplan.Regatta::ende).orElse(jetzt), jetzt);
        } catch (IllegalArgumentException unbrauchbar) {
            protokoll.warning("Das Bootsrennen fehlt im Kalender: " + unbrauchbar.getMessage()
                    + ". Kuerze " + RennSatz.KALENDER_TITEL.pfad() + " oder "
                    + RennSatz.KALENDER_TEXT.pfad() + " in der sprache.yml.");
        }
        geschrieben = zeile;
    }

    /** Tag und Uhrzeit eines Rennens - in der eingestellten Zone. */
    String wann(Instant wann) {
        return sprache.muster(RennSatz.WANN_MUSTER).format(wann.atZone(regatten.zone()));
    }

    private List<Component> zeilen(RennSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
    }

    private void sendeAnAlle(List<Component> zeilen) {
        for (Player wer : alle.get()) {
            sende(wer, zeilen);
        }
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Player wer, List<Component> zeilen) {
        zeilen.forEach(wer::sendMessage);
    }
}
