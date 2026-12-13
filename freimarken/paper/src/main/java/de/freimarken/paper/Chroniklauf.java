package de.freimarken.paper;

import de.freimarken.kern.Art;
import de.freimarken.kern.BesitzLager;
import de.freimarken.kern.Chronikablage;
import de.freimarken.kern.Chronikbuch;
import de.freimarken.kern.Chronikzeile;
import de.freimarken.kern.Gegnerablage;
import de.freimarken.kern.Gegnerwerte;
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
import java.util.function.Function;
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

    /**
     * So viele Tage zurueck liest die Chronik die Siege ueber Gegner [Y47] - heute
     * eingeschlossen. Ein Server, der laenger aus war, verliert aeltere Siege fuer die
     * Chronik (das Geld ist laengst gebucht).
     */
    static final int GEGNER_TAGE = 7;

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

    /** Die Gegner [Y47] - gesetzt von {@link #gibGegner}, sonst keine Quelle. */
    private Supplier<Gegnerablage> gegner = () -> null;
    private Supplier<Gegnerwerte> gegnerwerte = () -> Gegnerwerte.AUS;
    private Function<String, String> weltanzeige = welt -> welt;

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

    /**
     * Die Siege ueber Gegner als Quelle [Y47]. Spaet gefragt: Die Gegner entstehen beim
     * Start erst nach der Chronik.
     *
     * @param ablage      null, solange es keine Gegner gibt
     * @param weltanzeige Weltname (wie in gegner.yml) -> Anzeigename der config.yml
     */
    void gibGegner(Supplier<Gegnerablage> ablage, Supplier<Gegnerwerte> werte,
                   Function<String, String> weltanzeige) {
        this.gegner = ablage;
        this.gegnerwerte = werte;
        this.weltanzeige = weltanzeige;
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
        Gegnerablage ablage = gegner.get();
        if (ablage != null) {
            Instant seit = Tagesgrenze.tagesbeginn(heute.minusDays(GEGNER_TAGE - 1L), zone);
            quelle("Gegner", () -> buch.gegnerSiege(ablage.siegeSeit(seit), ablage::anteile,
                    gegnerwerte.get(), weltanzeige, zone));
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
