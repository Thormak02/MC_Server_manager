package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Liest das Markbuch fortlaufend mit und schliesst jede Woche einmal ab.
 *
 * <p>Was zwischen zwei Abschluessen gelesen ist, steht nur im Arbeitsspeicher. Nach einem
 * Neustart und nach JEDEM Wurf gilt die letzte geschriebene Woche, und ab dort wird neu gelesen.
 */
public final class Berichtsbuch {

    /** So viele Buchungen liest ein Takt hoechstens. */
    public static final int JE_TAKT = 5_000;

    /**
     * Was beim Abschluss ins Protokoll gehoert.
     *
     * @param ungebucht  siehe {@link Berichtsregel#ungebucht}
     * @param unbekannte Gruende, die niemand kennt; sie zaehlen zum Umlauf
     */
    public record Abschluss(Wirtschaftswoche woche, long ungebucht, Set<String> unbekannte) {
    }

    /** Was seit der vorigen Woche gelesen ist. */
    private static final class Zeitraum {

        private final Wirtschaftswoche vorige;
        private final Map<Wirtschaftsgruppe, Map<UUID, Long>> jeGruppe =
                new EnumMap<>(Wirtschaftsgruppe.class);
        private final Set<String> unbekannte = new TreeSet<>();
        private LocalDate bis;
        private long bisId;

        private Zeitraum(Wirtschaftswoche vorige) {
            this.vorige = vorige;
            this.bis = Berichtsregel.wochenende(von());
            this.bisId = vorige.bisId();
        }

        private LocalDate von() {
            return vorige.bis().plusDays(1);
        }

        private void zaehle(Berichtsablage.Zeile zeile) {
            bisId = zeile.id();
            Wirtschaftsgruppe gruppe = Berichtsregel.gruppe(zeile.grund()).orElseGet(() -> {
                unbekannte.add(zeile.grund());
                // Er kann eine Umbuchung sein und verdeckt darum niemanden.
                return Wirtschaftsgruppe.UMLAUF;
            });
            if (gruppe != Wirtschaftsgruppe.STADTKASSEN && gruppe != Wirtschaftsgruppe.TREUHAND) {
                Berichtsregel.zaehle(jeGruppe.computeIfAbsent(gruppe, neu -> new HashMap<>()),
                        zeile.spieler(), zeile.betrag());
            }
        }
    }

    private final Berichtsablage ablage;
    private final Consumer<Abschluss> melde;
    private Zeitraum laufend;

    /**
     * @param melde bekommt jeden Abschluss, BEVOR er geschrieben wird. Danach waere er nach einem
     *              {@link Zug.Ungewiss} verloren; so kommt er schlimmstenfalls zweimal
     */
    public Berichtsbuch(Berichtsablage ablage, Consumer<Abschluss> melde) {
        this.ablage = ablage;
        this.melde = melde;
    }

    /**
     * Liest ein Stueck weiter und schliesst den Zeitraum ab, wenn er vorbei ist.
     *
     * @param mindestens {@link Berichtswerte#mindestensKonten}
     */
    public void takt(Instant jetzt, ZoneId zone, int mindestens) {
        Zeitraum zeitraum = laufend;
        // Erst am Ende wieder gesetzt: So wirft jeder Wurf die Summen weg.
        laufend = null;
        if (zeitraum == null) {
            Optional<Wirtschaftswoche> letzte = ablage.letzteWoche();
            if (letzte.isEmpty()) {
                beginne(jetzt, zone);
                return;
            }
            zeitraum = new Zeitraum(letzte.get());
        }
        if (!liesWeiter(zeitraum, jetzt, zone) || !schliesseAb(zeitraum, mindestens)) {
            laufend = zeitraum;
        }
    }

    /** Eine Zeile ohne Gruppen, nur als Anfang fuer die erste Woche. */
    private void beginne(Instant jetzt, ZoneId zone) {
        LocalDate gestern = Tagesgrenze.tagVon(jetzt, zone).minusDays(1);
        long id = ablage.letzteBuchungBis(jetzt.minus(Berichtsregel.RUHE));
        ablage.schliesseAb(new Wirtschaftswoche(gestern, gestern, ablage.geldmengeNach(id),
                ablage.aktive(gestern, gestern), id), Map.of());
    }

    /** @return ob der Zeitraum vorbei und ganz gelesen ist */
    private boolean liesWeiter(Zeitraum zeitraum, Instant jetzt, ZoneId zone) {
        Instant ende = Tagesgrenze.tagesbeginn(zeitraum.bis.plusDays(1), zone);
        List<Berichtsablage.Zeile> lesbare = Berichtsregel.lesbare(
                ablage.buchungenNach(zeitraum.bisId, JE_TAKT), jetzt, ende);
        lesbare.forEach(zeitraum::zaehle);
        return lesbare.size() < JE_TAKT && !jetzt.isBefore(ende.plus(Berichtsregel.RUHE));
    }

    /** @return {@code false}, wenn der Zeitraum eine Woche weiterlaeuft */
    private boolean schliesseAb(Zeitraum zeitraum, int mindestens) {
        Map<Wirtschaftsgruppe, Long> netto =
                Berichtsregel.legeZusammen(zeitraum.jeGruppe, mindestens);
        if (netto.isEmpty()) {
            zeitraum.bis = zeitraum.bis.plusWeeks(1);
            return false;
        }
        Wirtschaftswoche woche = new Wirtschaftswoche(zeitraum.von(), zeitraum.bis,
                ablage.geldmengeNach(zeitraum.bisId),
                ablage.aktive(zeitraum.von(), zeitraum.bis), zeitraum.bisId);
        melde.accept(new Abschluss(woche, Berichtsregel.ungebucht(
                zeitraum.vorige.geldmenge(), netto, woche.geldmenge()), zeitraum.unbekannte));
        ablage.schliesseAb(woche, netto);
        return true;
    }
}
