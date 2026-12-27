package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Der Riegel "der Markt zahlt nie mehr als die Arbeit" - die EINE Stelle dieser Regel.
 *
 * <p>Plan 7, gebaut 11.12.2026. Bis zum 10.11.2026 hielt eine Probe gegen die Tafel
 * {@code bundesmarkt.ankauf} diese Zusage; mit der Tafel fiel sie, und seither konnte ein
 * Bundschild jeden Ankaufpreis tragen. Zahlt der Bund fuer ein Stueck mehr, als seine
 * Gewinnung an Lohn einbringt, ist jeder abgebaute Block zweimal Geld - und der Preis
 * des Schildes bestimmt die Geldmenge statt der Arbeit.
 *
 * <p><b>Was verglichen wird:</b> der Ankaufpreis JE STUECK eines Bundschildes gegen den
 * hoechsten Lohn, den irgendein Beruf fuer die GEWINNUNG dieses Gegenstandes bekommt
 * (Abbauen, Ernten, Fischen), mal {@link Marktwerte#lohnProzent}. Der Gegenstand selbst
 * und seine Quellen aus {@link Marktwerte#herkunft} zaehlen; der hoechste Satz gilt,
 * dieselbe freundliche Lesart wie in {@link Lohntafel}.
 *
 * <p><b>DIE PREISLISTE GEHT VOR [Nutzer 26.12.2026]:</b> Steht der Gegenstand in
 * {@link Marktwerte#grundpreise}, gilt allein sie, und der Lohn wird nicht gefragt - ein
 * Diamant bringt 100 Mark, obwohl sein Erz 24 Lohn zahlt. Der Lohnvergleich bleibt fuer
 * alles, was nicht auf der Liste steht.
 *
 * <p><b>Was NICHT verglichen werden kann</b>, sagt der Ausgang
 * {@link Ausgang#NICHT_VERGLEICHBAR}: eine Ware mit Besonderheit (Name, Verzauberung) oder
 * ein Gegenstand, fuer dessen Gewinnung kein Lohn steht. <b>Seit dem 12.12.2026 (B40) ist er
 * abgewiesen</b>: Vorher liess der blinde Riegel jede Karotte, jeden Barren und jede
 * umbenannte Ware zu jedem Preis durch. Erlaubt ist er nur, wenn der Gegenstand in
 * {@link Marktwerte#PFAD_OHNE_LOHN} steht ({@link Ausgang#FREIGEGEBEN}); der Startbericht
 * nennt beide Arten einzeln.
 *
 * <p>Gerufen beim Anlegen eines Bundschildes (Absage) und im Start- und Neuladebericht
 * (Verstoesse der stehenden Schilder). Eine zweite Rechnung daneben gibt es nicht.
 */
public final class Arbeitsriegel {

    /** Die Taetigkeiten, die einen Gegenstand GEWINNEN - Setzen und Zuechten nicht. */
    public static final Set<Taetigkeit> GEWINNUNG =
            Set.of(Taetigkeit.ABBAUEN, Taetigkeit.ERNTEN, Taetigkeit.FISCHEN);

    private Arbeitsriegel() {
    }

    /** Wie ein Schild vor dem Riegel steht. */
    public enum Ausgang {
        /** Kein Ankauf des Bundes, oder der Riegel ist aus. */
        NICHT_BETROFFEN,
        /** Verglichen und im Rahmen. */
        ERLAUBT,
        /** Verglichen und darueber - ein Geldloch. */
        ZU_TEUER,
        /** Kein Lohn zum Vergleichen und nicht freigegeben - abgewiesen [B40]. */
        NICHT_VERGLEICHBAR,
        /** Kein Lohn zum Vergleichen, aber ausdruecklich freigegeben - erlaubt. */
        FREIGEGEBEN
    }

    /**
     * Das Urteil.
     *
     * @param ausgang        wie es steht
     * @param hoechsterPreis was das Schild fuer seine Menge hoechstens zahlen duerfte, in
     *                       ganzen Mark - nur bei ERLAUBT und ZU_TEUER sinnvoll, sonst 0
     * @param lohnJeStueck   der verglichene Lohn in Pfennigen, sonst 0 - auch, wenn die
     *                       Preisliste entschieden hat
     */
    public record Urteil(Ausgang ausgang, long hoechsterPreis, long lohnJeStueck) {

        /** Ob das Schild so stehen darf. */
        public boolean erlaubt() {
            return ausgang != Ausgang.ZU_TEUER && ausgang != Ausgang.NICHT_VERGLEICHBAR;
        }
    }

    /**
     * Der hoechste Lohn fuer die Gewinnung dieses Gegenstandes, in Pfennigen je Stueck.
     *
     * @param gegenstand der Name wie in {@code /give}, ohne {@code minecraft:}
     * @return 0, wenn kein Beruf fuer seine Gewinnung etwas bekommt
     */
    public static long lohnJeStueck(String gegenstand, Marktwerte markt, Lohntafel loehne) {
        if (gegenstand == null || gegenstand.isBlank() || markt == null || loehne == null) {
            return 0L;
        }
        String name = gegenstand.trim().toLowerCase(Locale.ROOT);
        List<String> quellen = new ArrayList<>();
        quellen.add(name);
        quellen.addAll(markt.herkunft().getOrDefault(name, List.of()));
        long beste = 0L;
        for (String quelle : quellen) {
            for (Taetigkeit taetigkeit : GEWINNUNG) {
                beste = Math.max(beste, loehne.hoechsterLohnJedesBerufs(taetigkeit, quelle));
            }
        }
        return beste;
    }

    /**
     * Prueft ein Schild.
     *
     * @param demBund      ob es ein Stand des Bundes ist - nur dort zahlt Geld aus dem Nichts
     * @param gegenstand   der Gegenstand, oder {@code null}, wenn die Ware eine
     *                     Besonderheit hat und darum keinen Lohnsatz trifft
     * @param menge        wie viele Stueck ein Handel umfasst
     * @param verkaufpreis was der Bund fuer die Menge zahlt; 0 heisst: kauft nicht an
     */
    public static Urteil pruefe(boolean demBund, String gegenstand, int menge,
            long verkaufpreis, Marktwerte markt, Lohntafel loehne) {
        if (markt == null || loehne == null) {
            throw new IllegalArgumentException("Ohne Marktwerte und Lohntafel gibt es"
                    + " keinen Vergleich mit der Arbeit");
        }
        if (!demBund || verkaufpreis <= 0L || !markt.lohnGeriegelt()) {
            return new Urteil(Ausgang.NICHT_BETROFFEN, 0L, 0L);
        }
        if (menge < 1) {
            throw new IllegalArgumentException("Ein Schild mit " + menge + " Stueck");
        }
        long liste = markt.listenpreis(gegenstand, menge);
        if (liste >= 0L) {
            return new Urteil(verkaufpreis <= liste ? Ausgang.ERLAUBT : Ausgang.ZU_TEUER,
                    liste, 0L);
        }
        long lohn = lohnJeStueck(gegenstand, markt, loehne);
        if (lohn == 0L) {
            return new Urteil(markt.ohneLohnFreigegeben(gegenstand) ? Ausgang.FREIGEGEBEN
                    : Ausgang.NICHT_VERGLEICHBAR, 0L, 0L);
        }
        // Pfennige mal Prozent, dann durch 100 (Prozent) und 100 (Pfennig je Mark) -
        // abgerundet: Der Riegel laesst nie einen Bruchteil einer Mark zu viel durch.
        long hoechst = Math.multiplyExact(Math.multiplyExact((long) menge, lohn),
                (long) markt.lohnProzent()) / 10_000L;
        return new Urteil(verkaufpreis <= hoechst ? Ausgang.ERLAUBT : Ausgang.ZU_TEUER,
                hoechst, lohn);
    }

    /**
     * Der Startbericht ueber alle stehenden Schilder - Zahl der verglichenen, der nicht
     * vergleichbaren und je Verstoss eine Zeile.
     *
     * @param zeilen je Schild sein Name fuer den Bericht und sein Urteil
     */
    public static List<String> bericht(List<Benannt> zeilen, Marktwerte markt) {
        List<String> bericht = new ArrayList<>();
        if (!markt.lohnGeriegelt()) {
            bericht.add("Bundesmarkt: Lohnriegel AUS (" + Marktwerte.PFAD_LOHN_PROZENT
                    + " ist 0) - ein Bundschild darf jeden Ankaufpreis tragen.");
            return bericht;
        }
        int verglichen = 0;
        int blind = 0;
        int frei = 0;
        List<String> verstoesse = new ArrayList<>();
        List<String> blinde = new ArrayList<>();
        for (Benannt zeile : zeilen) {
            switch (zeile.urteil().ausgang()) {
                case ERLAUBT -> verglichen++;
                case ZU_TEUER -> {
                    verglichen++;
                    verstoesse.add(zeile.name() + (zeile.urteil().lohnJeStueck() == 0L
                            ? " zahlt mehr als die Preisliste: hoechstens "
                                    + zeile.urteil().hoechsterPreis()
                                    + " Mark fuer diese Menge ("
                                    + Marktwerte.PFAD_GRUNDPREISE + ")"
                            : " zahlt mehr als die Arbeit: hoechstens "
                                    + zeile.urteil().hoechsterPreis()
                                    + " Mark fuer diese Menge ("
                                    + zeile.urteil().lohnJeStueck()
                                    + " Pfennige Lohn je Stueck, " + markt.lohnProzent()
                                    + " Prozent)"));
                }
                case NICHT_VERGLEICHBAR -> {
                    // Einzeln genannt [B40]: eine Zahl allein sagt nicht, WELCHES Schild
                    // ohne Vergleich ankauft.
                    blind++;
                    blinde.add(zeile.name() + " hat keinen Lohn zum Vergleichen (Ware"
                            + " mit Besonderheit oder ohne Eintrag in "
                            + Marktwerte.PFAD_HERKUNFT + ") und steht nicht in "
                            + Marktwerte.PFAD_OHNE_LOHN);
                }
                case FREIGEGEBEN -> frei++;
                case NICHT_BETROFFEN -> { }
            }
        }
        bericht.add("Bundesmarkt: Lohnriegel " + markt.lohnProzent() + " Prozent - "
                + verglichen + " Ankaufschilder verglichen, " + verstoesse.size()
                + " darueber, " + blind + " ohne Lohn zum Vergleichen (Ware mit"
                + " Besonderheit oder ohne Eintrag in " + Marktwerte.PFAD_HERKUNFT + "), "
                + frei + " freigegeben ohne Lohn (" + Marktwerte.PFAD_OHNE_LOHN + ").");
        bericht.addAll(verstoesse);
        bericht.addAll(blinde);
        return bericht;
    }

    /** Ein Urteil mit dem Namen, unter dem der Bericht das Schild nennt. */
    public record Benannt(String name, Urteil urteil) {
    }
}
