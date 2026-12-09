package de.freimarken.kern;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Die geplanten Bootsrennen - wann sie stattfinden, was sie kosten und was sie auszahlen
 * (Entscheidung des Bauherrn vom 05.12.2026: "wie der Angelwettbewerb").
 *
 * <p>Dieselben Zeitregeln wie {@link Wettbewerbswerte}: Die Zone kommt von aussen und wird
 * bei jeder Frage neu geholt, ein Termin gehoert zum Tag seines BEGINNS, und die Nacht der
 * Zeitumstellung entscheidet {@link ZonedDateTime}. Neu ist das Fenster VOR dem Start: Die
 * Anmeldung geht {@link #anmeldungMinuten} vorher auf und beim Startsignal zu - darum werden
 * bei jeder Frage drei Tage geprueft (gestern, heute, morgen).
 *
 * <p><b>Der Topf kommt aus den Startgeldern PLUS einem Zuschuss</b>, wie beim Angeln. Ab
 * Werk ist der Zuschuss 0: Dann ist das Rennen eine reine Umverteilung.
 *
 * @param an                ob ueberhaupt Rennen stattfinden
 * @param strecke           auf welcher Strecke - eine Bootsstrecke aus {@code rennen.strecken}
 * @param tage              an welchen Wochentagen; leer heisst "an keinem"
 * @param beginn            das Startsignal, Ortszeit
 * @param anmeldungMinuten  wie viele Minuten vor dem Start die Anmeldung aufgeht
 * @param startgeld         was die Teilnahme kostet, in Mark
 * @param zuschuss          was der Betreiber je Rennen dazugibt, in Mark
 * @param verteilungProzent wie der Topf auf die Plaetze geht - erster Eintrag ist Platz 1
 * @param mindestens        so viele Starter braucht ein Rennen; mit weniger faellt es aus,
 *                          und jedes Startgeld geht zurueck
 * @param countdownSekunden wie lange der Countdown an den Liegeplaetzen dauert
 * @param hoechstensMinuten wie lange das Rennen nach dem Startsignal hoechstens dauert
 * @param abschlagProzent   so viel Prozent des Topfes verschwinden vor der Verteilung
 *                          (0 = kein Abschlag)
 */
public record Rennplan(boolean an, String strecke, Set<DayOfWeek> tage, LocalTime beginn,
                       int anmeldungMinuten, long startgeld, long zuschuss,
                       List<Integer> verteilungProzent, int mindestens,
                       int countdownSekunden, int hoechstensMinuten, int abschlagProzent) {

    /** Der hoechste Geldbetrag - dieselbe Hausgrenze wie beim Angelwettbewerb. */
    public static final long HOECHSTER_BETRAG = Wettbewerbswerte.HOECHSTER_BETRAG;

    /** Die laengste Anmeldezeit - ein halber Tag; laenger ueberlappten sich zwei Rennen. */
    public static final int LAENGSTE_ANMELDUNG = 12 * 60;

    /** Der laengste Countdown - eine Minute. */
    public static final int LAENGSTER_COUNTDOWN = 60;

    /** Das laengste Rennen - eine Stunde. */
    public static final int LAENGSTES_RENNEN = 60;

    /** Die Strecke ab Werk - so heisst die Regatta der Bauseite. */
    public static final String VORGABE_STRECKE = "regatta";

    /** Was ohne Datei gilt - gleich der ausgelieferten {@code config.yml}. */
    public static final Rennplan VORGABE = new Rennplan(true, VORGABE_STRECKE,
            Set.of(DayOfWeek.SATURDAY), LocalTime.of(19, 0), 30, 250L, 0L,
            List.of(50, 30, 20), 2, 10, 15, Wettbewerbswerte.VORGABE_ABSCHLAG);

    public Rennplan {
        if (strecke == null || strecke.isBlank()) {
            throw new IllegalArgumentException("Ein Rennen ohne Strecke");
        }
        strecke = strecke.trim().toLowerCase(java.util.Locale.ROOT);
        if (tage == null || beginn == null) {
            throw new IllegalArgumentException("Ohne Tage und Startzeit gibt es kein Rennen -"
                    + " eine LEERE Menge Tage ist erlaubt und heisst: an keinem");
        }
        tage = Set.copyOf(tage);
        if (anmeldungMinuten < 1 || anmeldungMinuten > LAENGSTE_ANMELDUNG) {
            throw new IllegalArgumentException("Die Anmeldung geht " + anmeldungMinuten
                    + " Minuten vorher auf - erlaubt sind 1 bis " + LAENGSTE_ANMELDUNG + ".");
        }
        if (startgeld < 0L || startgeld > HOECHSTER_BETRAG || zuschuss < 0L
                || zuschuss > HOECHSTER_BETRAG) {
            throw new IllegalArgumentException("Startgeld " + startgeld + " und Zuschuss "
                    + zuschuss + " muessen zwischen 0 und " + HOECHSTER_BETRAG + " liegen.");
        }
        if (verteilungProzent == null || verteilungProzent.isEmpty()) {
            throw new IllegalArgumentException("Ohne Verteilung gibt es keine Preise");
        }
        int summe = 0;
        List<Integer> anteile = new ArrayList<>();
        for (Integer anteil : verteilungProzent) {
            if (anteil == null || anteil < 1 || anteil > 100) {
                throw new IllegalArgumentException("Ein Anteil der Verteilung ist " + anteil
                        + " und liegt nicht zwischen 1 und 100 Prozent.");
            }
            summe += anteil;
            anteile.add(anteil);
        }
        if (summe > 100) {
            throw new IllegalArgumentException("Die Anteile ergeben " + summe + " Prozent"
                    + " und damit mehr als den Topf.");
        }
        verteilungProzent = List.copyOf(anteile);
        if (mindestens < 1 || mindestens > Rennstrecke.HOECHSTE_BOOTE) {
            throw new IllegalArgumentException("Mindestens " + mindestens + " Starter - erlaubt"
                    + " sind 1 bis " + Rennstrecke.HOECHSTE_BOOTE + ".");
        }
        if (countdownSekunden < 3 || countdownSekunden > LAENGSTER_COUNTDOWN) {
            throw new IllegalArgumentException("Ein Countdown von " + countdownSekunden
                    + " Sekunden - erlaubt sind 3 bis " + LAENGSTER_COUNTDOWN + ".");
        }
        if (!Wettbewerbswerte.brauchbarerAbschlag(abschlagProzent)) {
            throw new IllegalArgumentException("Ein Abschlag von " + abschlagProzent
                    + " Prozent - erlaubt sind 0 bis " + Wettbewerbswerte.HOECHSTER_ABSCHLAG
                    + ".");
        }
        if (hoechstensMinuten < 1 || hoechstensMinuten > LAENGSTES_RENNEN) {
            throw new IllegalArgumentException("Ein Rennen von hoechstens " + hoechstensMinuten
                    + " Minuten - erlaubt sind 1 bis " + LAENGSTES_RENNEN + ".");
        }
    }

    /** Derselbe Plan mit anderem Abschlag auf den Topf. */
    public Rennplan mitAbschlag(int anderer) {
        return new Rennplan(an, strecke, tage, beginn, anmeldungMinuten, startgeld, zuschuss,
                verteilungProzent, mindestens, countdownSekunden, hoechstensMinuten, anderer);
    }

    /** Ob dieser Plan ueberhaupt etwas tut - an und an mindestens einem Tag. */
    public boolean greift() {
        return an && !tage.isEmpty();
    }

    /**
     * Ein geplantes Rennen - seine Strecke und seine Zeiten.
     *
     * @param strecke     der Name der Strecke
     * @param tag         der Tag des Startsignals
     * @param anmeldungAb wann die Anmeldung aufgeht
     * @param beginn      das Startsignal - danach meldet sich niemand mehr an
     * @param ende        spaetestens dann ist das Rennen vorbei
     */
    public record Regatta(String strecke, LocalDate tag, Instant anmeldungAb, Instant beginn,
                          Instant ende) {

        public Regatta {
            if (strecke == null || tag == null || anmeldungAb == null || beginn == null
                    || ende == null) {
                throw new IllegalArgumentException("Ein Rennen braucht Strecke, Tag und"
                        + " Zeiten");
            }
            if (anmeldungAb.isAfter(beginn) || !ende.isAfter(beginn)) {
                throw new IllegalArgumentException("Anmeldung vor dem Start, Ende danach -"
                        + " nicht " + anmeldungAb + " / " + beginn + " / " + ende);
            }
        }

        /**
         * Der Schluessel in der Ablage - Strecke und Startsignal in UTC, minutengenau.
         *
         * <p>Aus dem Startsignal und nicht aus dem Tag: Verlegt der Betreiber die Uhrzeit,
         * ist es ein anderes Rennen, und die Anmeldungen des alten gehen zurueck.
         */
        public String schluessel() {
            return strecke + "@" + beginn.truncatedTo(ChronoUnit.MINUTES);
        }

        /** Ob die Anmeldung gerade offen ist - ab {@link #anmeldungAb}, bis zum Startsignal. */
        public boolean anmeldungOffen(Instant jetzt) {
            return !jetzt.isBefore(anmeldungAb) && jetzt.isBefore(beginn);
        }
    }

    /** Das Rennen eines bestimmten Tages - leer, wenn an diesem Wochentag keines ist. */
    public Optional<Regatta> regattaAm(LocalDate tag, ZoneId zone) {
        if (tag == null || zone == null) {
            throw new IllegalArgumentException("Ohne Tag und Zone gibt es kein Rennen");
        }
        if (!greift() || !tage.contains(tag.getDayOfWeek())) {
            return Optional.empty();
        }
        ZonedDateTime start = tag.atTime(beginn).atZone(zone);
        return Optional.of(new Regatta(strecke, tag,
                start.minus(Duration.ofMinutes(anmeldungMinuten)).toInstant(),
                start.toInstant(), start.plus(Duration.ofMinutes(hoechstensMinuten))
                        .toInstant()));
    }

    /**
     * Das Rennen, das gerade dran ist - dessen Anmeldung offen ist oder das laeuft. Leer,
     * wenn keines.
     *
     * <p>Geprueft werden DREI Tage: Ein Start um 00:10 mit 30 Minuten Anmeldung oeffnet am
     * Vortag, und ein Start um 23:50 endet am naechsten.
     */
    public Optional<Regatta> aktuell(Instant jetzt, ZoneId zone) {
        LocalDate heute = Tagesgrenze.tagVon(jetzt, zone);
        for (LocalDate tag : List.of(heute.minusDays(1), heute, heute.plusDays(1))) {
            Optional<Regatta> regatta = regattaAm(tag, zone);
            if (regatta.isPresent() && !jetzt.isBefore(regatta.get().anmeldungAb())
                    && jetzt.isBefore(regatta.get().ende())) {
                return regatta;
            }
        }
        return Optional.empty();
    }

    /** Das naechste Rennen, das noch nicht vorbei ist - fuer den Kalender und /rennen. */
    public Optional<Regatta> naechste(Instant jetzt, ZoneId zone) {
        if (!greift()) {
            return Optional.empty();
        }
        LocalDate heute = Tagesgrenze.tagVon(jetzt, zone);
        return heute.minusDays(1).datesUntil(heute.plusDays(8))
                .flatMap(tag -> regattaAm(tag, zone).stream())
                .filter(regatta -> regatta.ende().isAfter(jetzt))
                .findFirst();
    }
}
