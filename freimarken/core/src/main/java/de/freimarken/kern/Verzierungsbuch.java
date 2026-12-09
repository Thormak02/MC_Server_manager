package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Verzierungen des Schmieds [07.12.2026, E4]: Muster freischalten, eine Verzierung
 * anbringen und entfernen - jeweils zum GENANNTEN Preis, wie {@link Schmiedebuch}.
 *
 * <p><b>Freischalten</b> geschieht genau einmal je Spieler und Muster. Erst wird das
 * Guthaben gefragt (die tragende Zeile, denn {@link SpeicherKasse} mit {@code Speicherzug}
 * rollt nichts zurueck), dann im {@link Zug} die Zeile eingetragen - schon da heisst schon
 * frei, gebucht wird nichts - und danach abgebucht: Mark mit {@link
 * Buchungsgrund#SCHMIED_MUSTER}, Goldmark mit {@link Buchungsgrund#MUENZHAUS_KAUF} ueber die
 * {@link Goldkasse}. Scheitert das Abbuchen, wirft der Zug und nimmt die Zeile zurueck.
 *
 * <p><b>Anbringen</b> kostet die Gebuehr plus den Aufpreis des Materials, und ein Stueck des
 * Materials aus dem Inventar. Das Angebot bindet Muster, Material und die Ruestung mit ihrem
 * Platz und ihrer bisherigen Verzierung; beim Bestaetigen wird alles neu gefragt - auch die
 * Mitgliedschaft und der Vorrat. Der Aufrufer nimmt Material und setzt die Verzierung erst
 * bei {@link Bescheid#GUT}, im selben Tick.
 */
public final class Verzierungsbuch {

    /** Was der Schmied mit einer Ruestung tut. */
    public enum Tat {
        VERZIEREN, ENTFERNEN
    }

    /** Was dabei herauskam. */
    public enum Bescheid {
        GUT,
        /** Grundsteuerschuld - Muster und Verzierung sind Kaeufe beim Bund [08.12.2026]. */
        STEUERSCHULD,
        UNBEKANNTES_MUSTER,
        UNBEKANNTES_MATERIAL,
        /** Ein Mitgliedsmuster ohne Mitgliedschaft. */
        NUR_MITGLIED,
        /** Freischalten eines Mitgliedsmusters - die Mitgliedschaft schaltet es frei. */
        MITGLIEDSMUSTER,
        SCHON_FREI,
        NICHT_FREI,
        KEIN_GEGENSTAND,
        KEINE_RUESTUNG,
        LEIHGABE,
        /** Die Ruestung traegt genau diese Verzierung schon. */
        SCHON_SO,
        /** Entfernen ohne Verzierung. */
        UNVERZIERT,
        KEIN_MATERIAL,
        NEUES_ANGEBOT,
        ZU_WENIG_GELD,
        ZU_WENIG_GOLDMARK
    }

    /**
     * Die Ruestung in der Haupthand, wie der Schmied sie sieht.
     *
     * @param art      der Gegenstandsname; {@code null} = leere Hand
     * @param ruestung ob sie eine Verzierung tragen kann
     * @param muster   die bisherige Verzierung, {@code null} = keine
     * @param material das Material der bisherigen Verzierung, {@code null} = keine
     * @param platz    der Platz in der Schnellleiste
     */
    public record Stueck(String art, boolean ruestung, boolean leihgabe, String muster,
                         String material, int platz) {

        public static Stueck leer(int platz) {
            return new Stueck(null, false, false, null, null, platz);
        }
    }

    /** Ein genanntes Angebot fuer eine Ruestung. */
    public record Angebot(Tat tat, Stueck stueck, String muster, String material, long preis) {
    }

    /** Ein genanntes Freischaltangebot. */
    public record Freiangebot(String muster, Verzierungswerte.Waehrung waehrung, long preis) {
    }

    /** Ein Bescheid mit Preis und Waehrung, die galten. */
    public record Ergebnis(Bescheid bescheid, long preis, Verzierungswerte.Waehrung waehrung) {

        static Ergebnis nur(Bescheid bescheid) {
            return new Ergebnis(bescheid, 0L, Verzierungswerte.Waehrung.MARK);
        }
    }

    private final Verzierungsablage ablage;
    private final Kasse kasse;
    private final Goldkasse gold;
    private final Zug zug;
    private final Supplier<Verzierungswerte> werte;
    private final Supplier<Instant> uhr;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start [08.12.2026, Gesamtgutachten E3]. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    public Verzierungsbuch(Verzierungsablage ablage, Kasse kasse, Goldkasse gold, Zug zug,
                           Supplier<Verzierungswerte> werte, Supplier<Instant> uhr) {
        if (ablage == null || kasse == null || gold == null || zug == null || werte == null
                || uhr == null) {
            throw new IllegalArgumentException("Die Verzierung braucht Ablage, beide Kassen,"
                    + " Zug, Werte und Uhr");
        }
        this.ablage = ablage;
        this.kasse = kasse;
        this.gold = gold;
        this.zug = zug;
        this.werte = werte;
        this.uhr = uhr;
    }

    public Verzierungswerte werte() {
        return werte.get();
    }

    /** Ob der Spieler das Muster anbringen darf, ohne Mitgliedsmuster: frei oder gekauft. */
    public boolean istFrei(UUID spieler, Verzierungswerte.Muster muster) {
        return muster.frei() || (!muster.nurMitglied() && ablage.istFrei(spieler, muster.name()));
    }

    // --- Freischalten ----------------------------------------------------------------

    /** Nennt den Preis der Freischaltung - ohne zu buchen. */
    public Ergebnis bieteFreischalten(UUID spieler, String name) {
        Verzierungswerte.Muster m = werte.get().muster().get(name);
        if (m == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNTES_MUSTER);
        }
        if (m.nurMitglied()) {
            return Ergebnis.nur(Bescheid.MITGLIEDSMUSTER);
        }
        if (m.frei() || ablage.istFrei(spieler, name)) {
            return Ergebnis.nur(Bescheid.SCHON_FREI);
        }
        return new Ergebnis(Bescheid.GUT, m.preis(), m.waehrung());
    }

    /** Schaltet zum GENANNTEN Preis frei - genau einmal. */
    public Ergebnis schalteFrei(UUID spieler, Freiangebot angebot) {
        Ergebnis neu = bieteFreischalten(spieler, angebot.muster());
        if (neu.bescheid() != Bescheid.GUT) {
            return neu;
        }
        if (neu.preis() != angebot.preis() || neu.waehrung() != angebot.waehrung()) {
            return new Ergebnis(Bescheid.NEUES_ANGEBOT, neu.preis(), neu.waehrung());
        }
        boolean inGold = angebot.waehrung() == Verzierungswerte.Waehrung.GOLDMARK;
        Kasse zahler = inGold ? gold : kasse;
        Buchungsgrund grund = inGold ? Buchungsgrund.MUENZHAUS_KAUF
                : Buchungsgrund.SCHMIED_MUSTER;
        Bescheid zuWenig = inGold ? Bescheid.ZU_WENIG_GOLDMARK : Bescheid.ZU_WENIG_GELD;
        if (angebot.preis() > 0L && steuersperre.bundkaufGesperrt(spieler)) {
            return new Ergebnis(Bescheid.STEUERSCHULD, angebot.preis(), angebot.waehrung());
        }
        // Die tragende Zeile: Speicherzug rollt nichts zurueck.
        if (zahler.guthaben(spieler) < angebot.preis()) {
            return new Ergebnis(zuWenig, angebot.preis(), angebot.waehrung());
        }
        return zug.fuehreAus(() -> {
            if (!ablage.schalteFrei(new Verzierungsablage.Freischaltung(spieler,
                    angebot.muster(), angebot.waehrung(), angebot.preis(), uhr.get()))) {
                return new Ergebnis(Bescheid.SCHON_FREI, angebot.preis(), angebot.waehrung());
            }
            if (!zahler.abbuchen(spieler, angebot.preis(), grund)) {
                // Wirft, damit der Zug die Zeile zuruecknimmt.
                throw new IllegalStateException("Freischaltung nicht gedeckt trotz Pruefung: "
                        + spieler);
            }
            return new Ergebnis(Bescheid.GUT, angebot.preis(), angebot.waehrung());
        });
    }

    // --- Anbringen und Entfernen -------------------------------------------------------

    /**
     * Nennt den Preis des Anbringens - ohne zu buchen.
     *
     * @param mitglied ob der Spieler JETZT Mitglied ist
     * @param vorrat   wie viele Stuecke des Materials er JETZT bei sich hat
     */
    public Ergebnis bieteVerzieren(UUID spieler, Stueck stueck, String muster, String material,
                                   boolean mitglied, int vorrat) {
        Bescheid absage = ruestung(stueck);
        if (absage != null) {
            return Ergebnis.nur(absage);
        }
        Verzierungswerte w = werte.get();
        Verzierungswerte.Muster m = w.muster().get(muster);
        if (m == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNTES_MUSTER);
        }
        long preis = w.anwendenPreis(material);
        if (preis < 0L) {
            return Ergebnis.nur(Bescheid.UNBEKANNTES_MATERIAL);
        }
        if (m.nurMitglied()) {
            if (!mitglied) {
                return Ergebnis.nur(Bescheid.NUR_MITGLIED);
            }
        } else if (!istFrei(spieler, m)) {
            return Ergebnis.nur(Bescheid.NICHT_FREI);
        }
        if (muster.equals(stueck.muster()) && material.equals(stueck.material())) {
            return Ergebnis.nur(Bescheid.SCHON_SO);
        }
        if (vorrat < 1) {
            return Ergebnis.nur(Bescheid.KEIN_MATERIAL);
        }
        return new Ergebnis(Bescheid.GUT, preis, Verzierungswerte.Waehrung.MARK);
    }

    /** Nennt den Preis des Entfernens - ohne zu buchen. */
    public Ergebnis bieteEntfernen(Stueck stueck) {
        Bescheid absage = ruestung(stueck);
        if (absage != null) {
            return Ergebnis.nur(absage);
        }
        if (stueck.muster() == null) {
            return Ergebnis.nur(Bescheid.UNVERZIERT);
        }
        return new Ergebnis(Bescheid.GUT, werte.get().entfernenGebuehr(),
                Verzierungswerte.Waehrung.MARK);
    }

    /**
     * Bezahlt zum GENANNTEN Preis. Alles wird neu gefragt; ist die Ruestung eine andere
     * oder der Preis ein anderer, wird nichts gebucht.
     *
     * @param jetzt    die Ruestung, wie sie JETZT in der Hand liegt
     * @param mitglied ob der Spieler JETZT Mitglied ist
     * @param vorrat   der Vorrat des Materials JETZT (beim Entfernen ohne Belang)
     */
    public Ergebnis bezahle(UUID spieler, Angebot angebot, Stueck jetzt, boolean mitglied,
                            int vorrat) {
        Ergebnis neu = angebot.tat() == Tat.VERZIEREN
                ? bieteVerzieren(spieler, jetzt, angebot.muster(), angebot.material(),
                        mitglied, vorrat)
                : bieteEntfernen(jetzt);
        if (neu.bescheid() != Bescheid.GUT) {
            return neu;
        }
        if (!angebot.stueck().equals(jetzt) || neu.preis() != angebot.preis()) {
            return new Ergebnis(Bescheid.NEUES_ANGEBOT, neu.preis(), neu.waehrung());
        }
        if (angebot.preis() > 0L && steuersperre.bundkaufGesperrt(spieler)) {
            return new Ergebnis(Bescheid.STEUERSCHULD, angebot.preis(), neu.waehrung());
        }
        if (angebot.preis() > 0L
                && !kasse.abbuchen(spieler, angebot.preis(), Buchungsgrund.SCHMIED_ZIER)) {
            return new Ergebnis(Bescheid.ZU_WENIG_GELD, angebot.preis(), neu.waehrung());
        }
        return neu;
    }

    private static Bescheid ruestung(Stueck s) {
        if (s == null || s.art() == null) {
            return Bescheid.KEIN_GEGENSTAND;
        }
        if (s.leihgabe()) {
            return Bescheid.LEIHGABE;
        }
        return s.ruestung() ? null : Bescheid.KEINE_RUESTUNG;
    }
}
