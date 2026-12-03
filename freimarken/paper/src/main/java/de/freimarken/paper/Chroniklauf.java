package de.freimarken.paper;

import de.freimarken.kern.Art;
import de.freimarken.kern.BesitzLager;
import de.freimarken.kern.Chronikablage;
import de.freimarken.kern.Chronikbuch;
import de.freimarken.kern.Chronikzeile;
import de.freimarken.kern.Punktebuch;
import de.freimarken.kern.Tagesgrenze;
import de.freimarken.kern.Terminablage;
import de.freimarken.kern.Wettbewerbsablage;
import de.freimarken.kern.Wirtschaftsstand;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Fuellt die Chronik durch einen Abgleich, hoechstens einmal je Stunde. Was ausfiel, holt der
 * naechste nach.
 *
 * <p>Im Hauptfaden: Sonst fiele ein {@code /termine entfernen} zwischen Lesen und Schreiben, und
 * der Titel stuende doch in der Chronik.
 */
final class Chroniklauf {

    private static final Duration ABSTAND = Duration.ofHours(1L);

    private final Chronikablage chronik;
    private final BesitzLager lager;
    private final String freistadtwelt;
    private final Terminablage termine;
    private final Wettbewerbsablage wettbewerb;
    private final Supplier<List<Punktebuch.Platz>> inselspitze;
    private final Wirtschaftsstand wirtschaft;
    private final InstantSource uhr;
    private final Logger protokoll;

    private Instant zuletzt;
    private LocalDate spitzentag;

    /**
     * @param freistadtwelt der Weltschluessel mit Namensraum. Der Name aus der config.yml faende
     *                      keine Stadt, und niemand saehe es
     * @param inselspitze   der erste Platz genuegt; leer ohne Wolkenwelt
     */
    Chroniklauf(Chronikablage chronik, BesitzLager lager, String freistadtwelt,
                Terminablage termine, Wettbewerbsablage wettbewerb,
                Supplier<List<Punktebuch.Platz>> inselspitze, Wirtschaftsstand wirtschaft,
                InstantSource uhr, Logger protokoll) {
        this.chronik = chronik;
        this.lager = lager;
        this.freistadtwelt = freistadtwelt;
        this.termine = termine;
        this.wettbewerb = wettbewerb;
        this.inselspitze = inselspitze;
        this.wirtschaft = wirtschaft;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    void imTakt() {
        Instant jetzt = uhr.instant();
        if (zuletzt == null || !jetzt.isBefore(zuletzt.plus(ABSTAND))) {
            zuletzt = jetzt;
            Mitfahrer.versuche(protokoll, "Die Chronik", () -> gleicheAb(jetzt));
        }
    }

    private void gleicheAb(Instant jetzt) {
        Chronikbuch buch = new Chronikbuch(chronik.alle());
        ZoneId zone = wirtschaft.werte().zeit().zone();
        quelle("Staedte", () -> buch.staedte(freistadtwelt,
                lager.besitzIn(freistadtwelt, Art.FREISTADT), jetzt));
        quelle("Termine", () -> buch.termine(termine.beendete(jetzt)));
        quelle("Angelwettbewerb", () -> buch.angeln(wettbewerb.abgerechneteLaeufe(),
                wettbewerb::zeilen, zone));
        LocalDate heute = Tagesgrenze.tagVon(jetzt, zone);
        if (!heute.equals(spitzentag)) {
            quelle("Inseln", () -> {
                List<Chronikzeile> neue = buch.inselspitze(inselspitze.get(), jetzt);
                spitzentag = heute;
                return neue;
            });
        }
    }

    /** Je Quelle ein eigener Versuch, sonst hielte eine gestoerte die anderen auf. */
    private void quelle(String name, Supplier<List<Chronikzeile>> was) {
        Mitfahrer.versuche(protokoll, "Die Chronik (" + name + ")", () -> {
            List<Chronikzeile> neue = was.get();
            neue.forEach(chronik::merke);
            if (!neue.isEmpty()) {
                protokoll.info("Chronik: " + neue.size() + " neu (" + name + ").");
            }
        });
    }
}
