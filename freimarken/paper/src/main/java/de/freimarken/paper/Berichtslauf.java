package de.freimarken.paper;

import de.freimarken.kern.Berichtsablage;
import de.freimarken.kern.Berichtsbuch;
import de.freimarken.kern.Berichtswerte;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Tagesgrenze;
import de.freimarken.kern.Warenpreis;
import de.freimarken.kern.Warenprobe;
import de.freimarken.kern.Wirtschaftsstand;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

/** Fuehrt den Wirtschaftsbericht im Spielzeittakt und schreibt einmal am Tag den Warenkorb. */
final class Berichtslauf {

    private final Berichtsbuch buch;
    private final Berichtsablage ablage;
    private final Supplier<? extends Collection<Kistenshop>> shops;
    private final Function<Warenprobe, Optional<String>> gegenstand;
    private final Wirtschaftsstand wirtschaft;
    private final InstantSource uhr;
    private final Logger protokoll;

    private LocalDate preistag;

    /** @param gegenstand wie bei {@link Warenpreis#aus} */
    Berichtslauf(Berichtsablage ablage, Supplier<? extends Collection<Kistenshop>> shops,
                 Function<Warenprobe, Optional<String>> gegenstand, Wirtschaftsstand wirtschaft,
                 InstantSource uhr, Logger protokoll) {
        this.buch = new Berichtsbuch(ablage, this::melde);
        this.ablage = ablage;
        this.shops = shops;
        this.gegenstand = gegenstand;
        this.wirtschaft = wirtschaft;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    void imTakt() {
        Instant jetzt = uhr.instant();
        ZoneId zone = wirtschaft.werte().zeit().zone();
        Berichtswerte werte = wirtschaft.werte().bericht();
        Mitfahrer.versuche(protokoll, "Der Wirtschaftsbericht",
                () -> buch.takt(jetzt, zone, werte.mindestensKonten()));
        LocalDate heute = Tagesgrenze.tagVon(jetzt, zone);
        if (!heute.equals(preistag)) {
            Mitfahrer.versuche(protokoll, "Der Warenkorb", () -> {
                ablage.schreibePreise(heute, Warenpreis.aus(shops.get(), gegenstand, werte));
                preistag = heute;
            });
        }
    }

    private void melde(Berichtsbuch.Abschluss abschluss) {
        String woche = "Wirtschaftsbericht bis " + abschluss.woche().bis() + ": ";
        protokoll.info(woche + "abgeschlossen.");
        if (abschluss.ungebucht() != 0L) {
            protokoll.warning(woche + Sprache.deutscheZahl(abschluss.ungebucht()) + " Mark ohne"
                    + " Buchung - jemand hat Kontostaende an der Kasse vorbei geaendert.");
        }
        abschluss.unbekannte().forEach(grund -> protokoll.warning(woche
                + "den Buchungsgrund \"" + grund + "\" kennt dieses Plugin nicht."));
    }
}
