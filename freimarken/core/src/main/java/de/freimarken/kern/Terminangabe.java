package de.freimarken.kern;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code <tag> <uhrzeit> [rest]} aus EINEM Text - als eigenes Argument nimmt Brigadier eine
 * Uhrzeit nicht, ihr Doppelpunkt ist in {@code word()} verboten.
 *
 * @param beginn steht bei {@link Ergebnis#OK} und {@link Ergebnis#OHNE_TITEL}, sonst
 *               {@code null}
 * @param titel  der Rest; leer, wenn keiner dasteht
 */
public record Terminangabe(Ergebnis ergebnis, Instant beginn, String titel) {

    public enum Ergebnis { OK, TAG, UHRZEIT, VERGANGEN, ZU_WEIT, OHNE_TITEL }

    /** So viele Tage im Voraus geht ein Termin hoechstens. */
    public static final int WEITESTE_TAGE = 366;

    /** Liegt ein Tag ohne Jahr weiter zurueck, ist der im naechsten Jahr gemeint. */
    private static final int RUECKBLICK_TAGE = 180;

    private static final Pattern TAG =
            Pattern.compile("([0-9]{1,2})[.]([0-9]{1,2})[.]([0-9]{4})?");
    private static final Pattern UHRZEIT = Pattern.compile("([0-9]{1,2}):([0-9]{2})");

    public Terminangabe {
        boolean gelesen = ergebnis == Ergebnis.OK || ergebnis == Ergebnis.OHNE_TITEL;
        if (gelesen != (beginn != null)) {
            throw new IllegalArgumentException(ergebnis + " mit Beginn " + beginn);
        }
    }

    public static Terminangabe lies(String text, Instant jetzt, ZoneId zone) {
        String[] teile = text.strip().split(" +", 3);
        LocalDate heute = Tagesgrenze.tagVon(jetzt, zone);
        Optional<LocalDate> tag = tag(teile[0], heute);
        if (tag.isEmpty()) {
            return ohne(Ergebnis.TAG);
        }
        Optional<LocalTime> uhrzeit = teile.length < 2 ? Optional.empty() : uhrzeit(teile[1]);
        if (uhrzeit.isEmpty()) {
            return ohne(Ergebnis.UHRZEIT);
        }
        // atZone entscheidet die Umstellungsnaechte wie beim Wettbewerb: Was es nicht gibt,
        // rueckt nach vorn, und von zwei gleichen Stunden gilt die erste.
        Instant beginn = tag.get().atTime(uhrzeit.get()).atZone(zone).toInstant();
        if (!beginn.isAfter(jetzt)) {
            return ohne(Ergebnis.VERGANGEN);
        }
        if (tag.get().isAfter(heute.plusDays(WEITESTE_TAGE))) {
            return ohne(Ergebnis.ZU_WEIT);
        }
        return teile.length < 3 ? new Terminangabe(Ergebnis.OHNE_TITEL, beginn, "")
                : new Terminangabe(Ergebnis.OK, beginn, teile[2]);
    }

    private static Optional<LocalDate> tag(String wort, LocalDate heute) {
        if (wort.equalsIgnoreCase("heute")) {
            return Optional.of(heute);
        }
        if (wort.equalsIgnoreCase("morgen")) {
            return Optional.of(heute.plusDays(1));
        }
        Matcher teile = TAG.matcher(wort);
        if (!teile.matches()) {
            return Optional.empty();
        }
        try {
            MonthDay tag = MonthDay.of(zahl(teile, 2), zahl(teile, 1));
            int jahr = teile.group(3) == null ? jahrFuer(tag, heute) : zahl(teile, 3);
            // atYear machte aus dem 29.2. sonst stumm den 28.
            return tag.isValidYear(jahr) ? Optional.of(tag.atYear(jahr)) : Optional.empty();
        } catch (DateTimeException keinTag) {
            return Optional.empty();
        }
    }

    private static int jahrFuer(MonthDay tag, LocalDate heute) {
        int jahr = heute.getYear();
        return tag.atYear(jahr).isBefore(heute.minusDays(RUECKBLICK_TAGE)) ? jahr + 1 : jahr;
    }

    private static Optional<LocalTime> uhrzeit(String wort) {
        Matcher teile = UHRZEIT.matcher(wort);
        try {
            return teile.matches() ? Optional.of(LocalTime.of(zahl(teile, 1), zahl(teile, 2)))
                    : Optional.empty();
        } catch (DateTimeException keineUhrzeit) {
            return Optional.empty();
        }
    }

    private static int zahl(Matcher teile, int gruppe) {
        return Integer.parseInt(teile.group(gruppe));
    }

    private static Terminangabe ohne(Ergebnis ergebnis) {
        return new Terminangabe(ergebnis, null, "");
    }
}
