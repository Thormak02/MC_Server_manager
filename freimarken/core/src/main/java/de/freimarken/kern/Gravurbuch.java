package de.freimarken.kern;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Die Gravur beim Schmied [07.12.2026, E5]: ein farbiger Name und die Zeile "Geschmiedet von
 * ..." auf einem Stueck mit Haltbarkeit - zum GENANNTEN Preis wie {@link Schmiedebuch}.
 *
 * <p><b>Der Text ist aufgezaehlt, nicht verboten</b> (wie {@link Stadtname}): Buchstaben
 * samt Umlauten, Ziffern, Leerzeichen und {@code - ' . ! ?}. Eine spitze Klammer kommt so
 * gar nicht erst an; eingesetzt wird der Text trotzdem nur als Klartext, nie in MiniMessage.
 * Ein Wortfilter gibt es im Plugin nicht - der Text steht im Protokoll, das Team kann ihn
 * abnehmen.
 *
 * <p><b>Nur Stuecke mit Haltbarkeit</b>: Die stapeln nicht, eine Gebuehr graviert also nie
 * 64 Stueck. Leihgaben und Spezialwerkzeuge bleiben, wie sie sind, und ein Stueck mit
 * fremder Beschreibung (Lore) auch - die Gravur ersetzt die Beschreibung, und beim Entfernen
 * waere sonst nicht zu sagen, welche Zeile ihre war.
 *
 * <p><b>Neu gravieren</b> kostet wieder die volle Gebuehr.
 */
public final class Gravurbuch {

    /** Die erlaubten Zeichen - aufgezaehlt. */
    private static final Pattern ZEICHEN = Pattern.compile(
            "[A-Za-z0-9\u00e4\u00f6\u00fc\u00c4\u00d6\u00dc\u00df '.!?-]+");

    /** Was der Schmied tut. */
    public enum Tat {
        GRAVIEREN, ENTFERNEN
    }

    /** Was dabei herauskam. */
    public enum Bescheid {
        GUT,
        /** Grundsteuerschuld - Gravur ist ein Kauf beim Bund [08.12.2026]. */
        STEUERSCHULD,
        KEIN_GEGENSTAND,
        LEIHGABE,
        SPEZIALWERKZEUG,
        /** Ohne Haltbarkeit - Bloecke, Essen, Stapelware. */
        NICHT_GRAVIERBAR,
        /** Eine Beschreibung, die nicht die Gravur ist. */
        FREMDE_BESCHREIBUNG,
        UNGRAVIERT,
        UNBEKANNTE_FARBE,
        OHNE_TEXT,
        ZU_LANG,
        FALSCHE_ZEICHEN,
        NEUES_ANGEBOT,
        ZU_WENIG_GELD
    }

    /**
     * Der Gegenstand in der Haupthand, wie die Gravur ihn sieht.
     *
     * @param art                der Gegenstandsname ohne Namensraum; {@code null} = leer
     * @param hoechst            die volle Haltbarkeit; 0 = keine
     * @param leihgabe           eine Leihgabe des Plugins
     * @param werkzeug           ein markiertes Spezialwerkzeug
     * @param fremdeBeschreibung eine Beschreibung, die nicht von der Gravur stammt
     * @param graviert           ob er die Gravurmarke traegt
     * @param platz              der Platz in der Schnellleiste
     */
    public record Stueck(String art, int hoechst, boolean leihgabe, boolean werkzeug,
                         boolean fremdeBeschreibung, boolean graviert, int platz) {

        /** Die leere Hand. */
        public static Stueck leer(int platz) {
            return new Stueck(null, 0, false, false, false, false, platz);
        }
    }

    /** Ein genanntes Angebot - Farbe und Text nur beim Gravieren. */
    public record Angebot(Tat tat, Stueck stueck, String farbe, String text, long preis) {
    }

    /** Ein Bescheid mit dem Preis, der galt. */
    public record Ergebnis(Bescheid bescheid, long preis) {
    }

    private final Kasse kasse;
    private final Supplier<Gravurwerte> werte;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start [08.12.2026, Gesamtgutachten E3]. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    public Gravurbuch(Kasse kasse, Supplier<Gravurwerte> werte) {
        if (kasse == null || werte == null) {
            throw new IllegalArgumentException("Die Gravur braucht Kasse und Werte");
        }
        this.kasse = kasse;
        this.werte = werte;
    }

    public Gravurwerte werte() {
        return werte.get();
    }

    /** Der Text, wie er graviert wuerde: aussen ohne Leerzeichen, innen je eines. */
    public static String genormt(String roh) {
        return roh == null ? "" : roh.trim().replaceAll(" +", " ");
    }

    /** Prueft einen (genormten) Text - {@link Bescheid#GUT} oder der Grund. */
    public static Bescheid pruefeText(String text, int hoechstlaenge) {
        if (text == null || text.isEmpty()) {
            return Bescheid.OHNE_TEXT;
        }
        if (text.length() > hoechstlaenge) {
            return Bescheid.ZU_LANG;
        }
        return ZEICHEN.matcher(text).matches() ? Bescheid.GUT : Bescheid.FALSCHE_ZEICHEN;
    }

    /** Nennt den Preis des Gravierens - ohne zu buchen. Der Text kommt genormt herein. */
    public Ergebnis bieteGravieren(Stueck stueck, String farbe, String text) {
        Gravurwerte w = werte.get();
        Bescheid absage = pruefeStueck(stueck);
        if (absage == Bescheid.GUT && stueck.fremdeBeschreibung() && !stueck.graviert()) {
            absage = Bescheid.FREMDE_BESCHREIBUNG;
        }
        if (absage == Bescheid.GUT && w.gravierPreis(farbe) < 0L) {
            absage = Bescheid.UNBEKANNTE_FARBE;
        }
        if (absage == Bescheid.GUT) {
            absage = pruefeText(text, w.hoechstlaenge());
        }
        return absage == Bescheid.GUT ? new Ergebnis(Bescheid.GUT, w.gravierPreis(farbe))
                : new Ergebnis(absage, 0L);
    }

    /** Nennt den Preis des Entfernens - nur ein graviertes Stueck. */
    public Ergebnis bieteEntfernen(Stueck stueck) {
        Bescheid absage = pruefeStueck(stueck);
        if (absage == Bescheid.GUT && !stueck.graviert()) {
            absage = Bescheid.UNGRAVIERT;
        }
        return absage == Bescheid.GUT ? new Ergebnis(Bescheid.GUT, werte.get().entfernenPreis())
                : new Ergebnis(absage, 0L);
    }

    /**
     * Bezahlt zum GENANNTEN Preis mit {@link Buchungsgrund#SCHMIED_GRAVUR}. Der Aufrufer
     * graviert erst bei {@link Bescheid#GUT}, im selben Tick.
     *
     * @param jetzt der Gegenstand, wie er JETZT in der Hand liegt
     */
    public Ergebnis bezahle(UUID spieler, Angebot angebot, Stueck jetzt) {
        Ergebnis neu = angebot.tat() == Tat.GRAVIEREN
                ? bieteGravieren(jetzt, angebot.farbe(), angebot.text())
                : bieteEntfernen(jetzt);
        if (neu.bescheid() != Bescheid.GUT) {
            return neu;
        }
        if (!angebot.stueck().equals(jetzt) || neu.preis() != angebot.preis()) {
            return new Ergebnis(Bescheid.NEUES_ANGEBOT, neu.preis());
        }
        if (angebot.preis() > 0L && steuersperre.bundkaufGesperrt(spieler)) {
            return new Ergebnis(Bescheid.STEUERSCHULD, angebot.preis());
        }
        if (angebot.preis() > 0L
                && !kasse.abbuchen(spieler, angebot.preis(), Buchungsgrund.SCHMIED_GRAVUR)) {
            return new Ergebnis(Bescheid.ZU_WENIG_GELD, angebot.preis());
        }
        return new Ergebnis(Bescheid.GUT, angebot.preis());
    }

    private static Bescheid pruefeStueck(Stueck s) {
        if (s == null || s.art() == null) {
            return Bescheid.KEIN_GEGENSTAND;
        }
        if (s.leihgabe()) {
            return Bescheid.LEIHGABE;
        }
        if (s.werkzeug()) {
            return Bescheid.SPEZIALWERKZEUG;
        }
        return s.hoechst() > 0 ? Bescheid.GUT : Bescheid.NICHT_GRAVIERBAR;
    }
}
