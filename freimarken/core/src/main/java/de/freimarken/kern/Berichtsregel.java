package de.freimarken.kern;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Rechnung des Wirtschaftsberichts.
 *
 * <p><b>Aus keiner Zahl darf sich ein einzelnes Konto ablesen lassen</b>, auch nicht aus der
 * Datenbank: Was hier zusammengelegt ist, steht nirgends feiner. Weggelassen wird dabei nichts -
 * sonst ergaebe die Geldmenge minus die sichtbaren Gruppen die fehlende.
 */
public final class Berichtsregel {

    /**
     * So alt muss eine Buchung sein, bevor sie zaehlt. Ihre Nummer entsteht VOR dem
     * Festschreiben: Wer ueber eine noch offene springt, verliert sie fuer immer.
     */
    public static final Duration RUHE = Duration.ofMinutes(10);

    private Berichtsregel() {
    }

    /** Der Sonntag der Woche, in der dieser Tag liegt. */
    public static LocalDate wochenende(LocalDate tag) {
        return tag.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
    }

    /**
     * Die Zeilen bis zur ersten, die noch zu jung ist oder nicht mehr in den Zeitraum gehoert.
     *
     * @param ende der erste Augenblick nach dem Zeitraum
     */
    public static List<Berichtsablage.Zeile> lesbare(List<Berichtsablage.Zeile> zeilen,
                                                     Instant jetzt, Instant ende) {
        Instant ruhig = jetzt.minus(RUHE);
        return zeilen.stream().takeWhile(zeile -> !zeile.zeitpunkt().isAfter(ruhig)
                && zeile.zeitpunkt().isBefore(ende)).toList();
    }

    /** Die Gruppe zu einem Grund aus dem Markbuch; leer, wenn ihn dort niemand kennt. */
    public static Optional<Wirtschaftsgruppe> gruppe(String grund) {
        for (Buchungsgrund einer : Buchungsgrund.values()) {
            if (einer.schluessel().equals(grund) && einer.gehoertIn(Buchungsgrund.Buch.MARK)) {
                return Optional.of(einer.gruppe());
            }
        }
        return Optional.empty();
    }

    /**
     * Zaehlt einen Betrag zu seinem Konto. Ein Konto mit der Summe 0 steht nicht in der Liste:
     * Wer zahlt und alles zurueckbekommt, aendert die Gruppe nicht und verdeckt dort niemanden.
     */
    public static void zaehle(Map<UUID, Long> konten, UUID konto, long betrag) {
        long summe = konten.getOrDefault(konto, 0L) + betrag;
        if (summe == 0L) {
            konten.remove(konto);
        } else {
            konten.put(konto, summe);
        }
    }

    /**
     * Die Summen, wie sie im Bericht stehen. Was fuer sich ein einzelnes Konto verriete, geht in
     * {@link Wirtschaftsgruppe#SONSTIGES}. Verdecken sich die Konten dort nicht gegenseitig,
     * kommt die jeweils kleinste Gruppe dazu, die {@link Wirtschaftsgruppe#schuetzt}.
     *
     * @param jeGruppe   je Gruppe die Summe jedes Kontos, aus {@link #zaehle}
     * @param mindestens {@link Berichtswerte#mindestensKonten}
     * @return leer, wenn auch alles zusammen nicht reicht - dann laeuft der Zeitraum weiter
     */
    public static Map<Wirtschaftsgruppe, Long> legeZusammen(
            Map<Wirtschaftsgruppe, Map<UUID, Long>> jeGruppe, int mindestens) {
        Map<Wirtschaftsgruppe, Long> netto = new EnumMap<>(Wirtschaftsgruppe.class);
        Map<UUID, Long> verdeckt = new HashMap<>();
        Map<Wirtschaftsgruppe, Map<UUID, Long>> einzeln = new EnumMap<>(Wirtschaftsgruppe.class);
        jeGruppe.forEach((gruppe, konten) -> {
            if (gruppe != Wirtschaftsgruppe.UMLAUF && istVerdeckt(konten, mindestens)) {
                einzeln.put(gruppe, konten);
            } else if (summe(konten) != 0L) {
                lege(gruppe, konten, netto, verdeckt);
            }
        });
        while (!netto.isEmpty() && !istVerdeckt(verdeckt, mindestens)) {
            Optional<Wirtschaftsgruppe> kleinste = einzeln.keySet().stream()
                    .filter(Wirtschaftsgruppe::schuetzt)
                    .min(Comparator.comparingInt(gruppe -> einzeln.get(gruppe).size()));
            if (kleinste.isEmpty()) {
                return Map.of();
            }
            lege(kleinste.get(), einzeln.remove(kleinste.get()), netto, verdeckt);
        }
        einzeln.forEach((gruppe, konten) -> netto.put(gruppe, summe(konten)));
        return netto;
    }

    /** Legt eine Gruppe zu {@link Wirtschaftsgruppe#SONSTIGES}. */
    private static void lege(Wirtschaftsgruppe gruppe, Map<UUID, Long> konten,
                             Map<Wirtschaftsgruppe, Long> netto, Map<UUID, Long> verdeckt) {
        netto.merge(Wirtschaftsgruppe.SONSTIGES, summe(konten), Long::sum);
        if (gruppe.schuetzt()) {
            konten.forEach((konto, betrag) -> zaehle(verdeckt, konto, betrag));
        }
    }

    /**
     * Ob die Summe dieser Konten keines verraet. Genug Konten allein genuegen nicht: Bucht der
     * Betreiber Geld von A auf B, heben sich beide auf, und die Summe waere genau der Betrag
     * von C.
     */
    private static boolean istVerdeckt(Map<UUID, Long> konten, int mindestens) {
        return konten.size() >= mindestens && !konten.containsValue(summe(konten));
    }

    private static long summe(Map<UUID, Long> konten) {
        return konten.values().stream().mapToLong(Long::longValue).sum();
    }

    /**
     * Die Gegenrechnung: was sich an der Geldmenge geaendert hat, ohne dass es gebucht ist.
     * Alles ausser 0 ist Geld am Buch vorbei.
     */
    public static long ungebucht(long vorher, Map<Wirtschaftsgruppe, Long> netto, long nachher) {
        return nachher - vorher - netto.values().stream().mapToLong(Long::longValue).sum();
    }
}
