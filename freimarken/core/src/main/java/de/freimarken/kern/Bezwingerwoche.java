package de.freimarken.kern;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * DER WOCHENBESTE BEZWINGER [13.12.2026, B48, Nutzerentscheid 13.12.] - die EINE Stelle, die
 * ihn auszahlt. Nach dem Muster des Wochenbesten der Rennen ({@link Rennbuch}).
 *
 * <p><b>Wer</b>: die meisten Siege (Stand SIEG, wie Rangliste und Titel) in Kaempfen, die in
 * der Woche BEGANNEN - Montag bis Sonntag in der eingestellten Zone. Gleichstand: wer seine
 * Zahl zuerst erreichte, dann die Kennung (die Ordnung der Rennen).
 *
 * <p><b>Einmal je Woche</b>: Riegel ({@link Gegnerablage#merkeWochenpreis}), Geld
 * ({@link Buchungsgrund#GEGNER_WOCHENBESTER}) und Titel gehen in EINEM {@link Zug} durch oder
 * gar nicht. Gezahlt wird im ersten Takt der neuen Woche; war der Server aus, holt der naechste
 * Takt bis zu {@link #NACHHOLWOCHEN} Wochen nach. Ein Neustart oder Absturz zahlt nie doppelt:
 * Der Riegel liegt in der Datenbank.
 *
 * <p><b>Ein Kampf ueber die Wochengrenze</b>: Solange ein Kampf, der in der Woche begann, noch
 * OFFEN ist, wartet ihr Abschluss - hoechstens {@link #HOECHSTENS_WARTEN} nach ihrem Ende (ein
 * Absturz laesst eine Zeile bis zum naechsten Start offen; der Start schliesst sie).
 *
 * <p><b>Ein geloeschter Spieler</b> (Datenschutz) hat keine Anteile mehr und zaehlt nicht; der
 * Riegel einer vergebenen Woche bleibt (pseudonymisiert), damit sie nie ein zweites Mal zahlt.
 */
public final class Bezwingerwoche {

    /** So viele Wochen holt der Abschluss hoechstens nach - wie bei den Rennen. */
    public static final int NACHHOLWOCHEN = Rennbuch.NACHHOLWOCHEN;

    /** So lange nach Wochenende wartet der Abschluss hoechstens auf offene Kaempfe. */
    public static final Duration HOECHSTENS_WARTEN = Duration.ofHours(6);

    /**
     * Ein ausgezahlter Wochenpreis.
     *
     * @param kosmetik      der NEU freigeschaltete Titel - leer, wenn keiner eingetragen ist
     *                      oder er ihn schon hatte
     * @param nichtVergeben der eingetragene Titel, wenn er kein Spielerposten ist
     */
    public record Preis(LocalDate woche, UUID spieler, int siege, long mark,
                        Optional<String> kosmetik, List<String> nichtVergeben) {
        public Preis {
            nichtVergeben = List.copyOf(nichtVergeben);
        }
    }

    /**
     * Was ein Abschluss ergab.
     *
     * @param fertig false, wenn eine Woche noch auf einen offenen Kampf wartet oder etwas
     *               gestoert war - der naechste Takt fragt erneut
     */
    public record Abschluss(List<Preis> preise, List<RuntimeException> stoerungen,
                            boolean fertig) {
        public Abschluss {
            preise = List.copyOf(preise);
            stoerungen = List.copyOf(stoerungen);
        }
    }

    private final Gegnerablage ablage;
    private final Kasse kasse;
    private final Zug zug;

    public Bezwingerwoche(Gegnerablage ablage, Kasse kasse, Zug zug) {
        if (ablage == null || kasse == null || zug == null) {
            throw new IllegalArgumentException("Der Wochenbeste braucht Ablage, Kasse und Zug");
        }
        this.ablage = ablage;
        this.kasse = kasse;
        this.zug = zug;
    }

    /** Der Montag der Woche dieses Augenblicks in dieser Zone (dieselbe Regel wie Rennen). */
    public static LocalDate wocheVon(Instant jetzt, ZoneId zone) {
        return jetzt.atZone(zone).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** Der Anfang dieser Woche (Montag 0 Uhr in der Zone) als Augenblick. */
    public static Instant anfang(LocalDate woche, ZoneId zone) {
        return woche.atStartOfDay(zone).toInstant();
    }

    /**
     * Zahlt die Wochenbesten der vergangenen Wochen aus - jede Woche einmal.
     *
     * @param preis     was der Wochenbeste bekommt; {@link Gegnerwerte.Wochenbester#an()} false
     *                  heisst: nichts zu tun
     * @param verleihe  schaltet Titel frei (Spieler, Posten) und nennt die NEU freigeschalteten -
     *                  im Zug; wirft er, ist nichts gebucht
     * @param istPosten ob der Titel ein Spielerposten ist (sonst nicht vergeben, im Protokoll)
     */
    public Abschluss schliesseWochen(Instant jetzt, ZoneId zone, Gegnerwerte.Wochenbester preis,
                                     BiFunction<UUID, List<String>, List<String>> verleihe,
                                     java.util.function.Predicate<String> istPosten) {
        if (jetzt == null || zone == null || preis == null || verleihe == null
                || istPosten == null) {
            throw new IllegalArgumentException("Ohne Zeit, Zone und Preis gibt es keine Woche");
        }
        if (!preis.an()) {
            return new Abschluss(List.of(), List.of(), true);
        }
        List<Preis> preise = new ArrayList<>();
        List<RuntimeException> stoerungen = new ArrayList<>();
        boolean fertig = true;
        LocalDate diese = wocheVon(jetzt, zone);
        List<Gegnerablage.Kampf> offen = null;
        for (int zurueck = NACHHOLWOCHEN; zurueck >= 1; zurueck--) {
            LocalDate woche = diese.minusWeeks(zurueck);
            try {
                if (ablage.wochenpreisVergeben(woche)) {
                    continue;
                }
                Instant von = anfang(woche, zone);
                Instant bis = anfang(woche.plusWeeks(1), zone);
                if (offen == null) {
                    offen = ablage.offene();
                }
                boolean wartet = offen.stream().anyMatch(k -> !k.begonnen().isBefore(von)
                        && k.begonnen().isBefore(bis));
                if (wartet && jetzt.isBefore(bis.plus(HOECHSTENS_WARTEN))) {
                    fertig = false;
                    continue;
                }
                zahle(woche, von, bis, jetzt, preis, verleihe, istPosten)
                        .ifPresent(preise::add);
            } catch (RuntimeException fehler) {
                stoerungen.add(fehler);
                fertig = false;
            }
        }
        return new Abschluss(preise, stoerungen, fertig);
    }

    private Optional<Preis> zahle(LocalDate woche, Instant von, Instant bis, Instant jetzt,
                                  Gegnerwerte.Wochenbester preis,
                                  BiFunction<UUID, List<String>, List<String>> verleihe,
                                  java.util.function.Predicate<String> istPosten) {
        List<Gegnerablage.Wochenplatz> beste = ablage.wochenbeste(von, bis, 1);
        if (beste.isEmpty()) {
            return Optional.empty();
        }
        Gegnerablage.Wochenplatz erster = beste.getFirst();
        return Optional.ofNullable(zug.fuehreAus(() -> {
            if (!ablage.merkeWochenpreis(woche, erster.spieler(), erster.siege(), jetzt)) {
                return null;
            }
            if (preis.mark() > 0L) {
                kasse.gutschreiben(erster.spieler(), preis.mark(),
                        Buchungsgrund.GEGNER_WOCHENBESTER);
            }
            List<String> nichtVergeben = new ArrayList<>();
            Optional<String> neu = Optional.empty();
            if (preis.kosmetik() != null) {
                if (istPosten.test(preis.kosmetik())) {
                    neu = verleihe.apply(erster.spieler(), List.of(preis.kosmetik())).stream()
                            .findFirst();
                } else {
                    nichtVergeben.add(preis.kosmetik());
                }
            }
            return new Preis(woche, erster.spieler(), erster.siege(), preis.mark(), neu,
                    nichtVergeben);
        }));
    }
}
