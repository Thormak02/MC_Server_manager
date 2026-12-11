package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Gedenktafeln [09.12.2026, D2, J10/D11] - ein Spieler stiftet eine Tafel mit eigenem
 * Text, das Team gibt sie frei (naechster freier Platz) oder lehnt ab. Alles in Mark.
 *
 * <p><b>Stiften</b>: Vorkasse {@link Buchungsgrund#GEDENKEN} und Antrag {@code beantragt}
 * in EINEM Zug. Riegel in dieser Reihenfolge (Lehre kauf-platz-vor-geld): an, Text gueltig,
 * Steuerschuld (Bundkauf), freier Platz (belegt + beantragt unter der Zahl der Plaetze),
 * Preis gegen das Angebot, Guthaben. {@link Zug.Ungewiss} wird {@link Bescheid#UNGEWISS}
 * mit dem FRISCH gelesenen Antrag - vielleicht gebucht, nie "nichts".
 *
 * <p><b>Freigeben</b> setzt den ersten freien Platz per {@code UPDATE ... AND platz IS NULL}
 * (zweimal freigeben -> einmal). <b>Ablehnen</b> und <b>Entfernen</b> erstatten nach
 * Einstellung ({@link Buchungsgrund#GEDENKEN_ERSTATTET}); beides sperrt die Steuerschuld nie.
 */
public final class Gedenkbuch {

    /** Hoechstens so viele Zeilen hat eine Tafel. */
    public static final int ZEILEN = 4;

    /** Hoechstens so viele Zeichen hat eine Zeile. */
    public static final int ZEICHEN_JE_ZEILE = 24;

    /** Trennt die Zeilen im Text. */
    public static final char TRENNER = '|';

    public enum Bescheid {
        /** Nur bei {@code biete}: so viel kostet es. */
        ANGEBOT,
        /** Die Tat ist gebucht. */
        ERLEDIGT,
        AUS, UNGUELTIG, STEUERSCHULD,
        /** Alle Plaetze belegt oder schon vergeben - nichts gebucht. */
        KEINE_PLAETZE,
        NEUES_ANGEBOT, ZU_WENIG_GELD,
        /** Statue: keine solche Vorlage (oder keine waehlbar) - nichts gebucht [D13]. */
        VORLAGE_UNBEKANNT,
        /** Keine solche Nummer. */
        UNBEKANNT,
        /** Der Antrag steht nicht mehr im erwarteten Zustand. */
        SCHON_ENTSCHIEDEN,
        /** Ob die Tat ankam, ist offen - vielleicht gebucht. */
        UNGEWISS
    }

    /** Die Antwort: Bescheid, Preis (soweit bekannt) und der Antrag danach (wenn bekannt). */
    public record Antwort(Bescheid bescheid, long preis, Optional<Gedenkablage.Eintrag> eintrag) {

        static Antwort nur(Bescheid bescheid) {
            return new Antwort(bescheid, 0L, Optional.empty());
        }
    }

    private final Gedenkablage ablage;
    private final Supplier<Gedenkwerte> werte;
    private final Kasse kasse;
    private final Zug zug;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    public Gedenkbuch(Gedenkablage ablage, Supplier<Gedenkwerte> werte, Kasse kasse, Zug zug) {
        if (ablage == null || werte == null || kasse == null || zug == null) {
            throw new IllegalArgumentException("Das Gedenkbuch braucht Ablage, Werte, Kasse"
                    + " und Zug");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.kasse = kasse;
        this.zug = zug;
    }

    /** Die echte Sperre hereingeben - einmal beim Start. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /**
     * Der Text einer Tafel, geprueft: hoechstens {@link #ZEILEN} Zeilen (getrennt durch
     * {@link #TRENNER}) zu je hoechstens {@link #ZEICHEN_JE_ZEILE} Zeichen, jede Zeile
     * getrimmt, nicht alles leer, nichts Unsichtbares, kein Paragraphzeichen. Eine spitze
     * Klammer ist erlaubt - sie wird beim Zeigen maskiert, nie hier. Leer heisst ungueltig.
     */
    public static Optional<String> pruefeText(String roh) {
        if (roh == null) {
            return Optional.empty();
        }
        String[] zeilen = roh.split("\\|", -1);
        if (zeilen.length > ZEILEN) {
            return Optional.empty();
        }
        StringBuilder text = new StringBuilder();
        boolean etwas = false;
        for (int i = 0; i < zeilen.length; i++) {
            String zeile = zeilen[i].strip();
            if (zeile.length() > ZEICHEN_JE_ZEILE) {
                return Optional.empty();
            }
            // [D13, Gutachten 4 Befund 0] Unsichtbares (Steuer-, Format-, Bidi-Zeichen) fragt
            // die EINE Stelle in Klartext; Paragraphzeichen und Surrogate faengt sie nicht.
            if (!Klartext.nurSichtbares(zeile) || zeile.indexOf('\u00a7') >= 0
                    || zeile.chars().anyMatch(c -> Character.isSurrogate((char) c))) {
                return Optional.empty();
            }
            etwas |= Klartext.hatSichtbares(zeile);
            if (i > 0) {
                text.append(TRENNER);
            }
            text.append(zeile);
        }
        return etwas ? Optional.of(text.toString()) : Optional.empty();
    }

    /** Die offenen Antraege beider Arten (Tafeln, dann Statuen) - fuer das Team [D15]. */
    public List<Gedenkablage.Eintrag> antraege() {
        List<Gedenkablage.Eintrag> alle = new java.util.ArrayList<>(
                ablage.beantragte(Gedenkwerte.TAFEL));
        alle.addAll(ablage.beantragte(Gedenkwerte.STATUE));
        return List.copyOf(alle);
    }

    /**
     * Die stehenden Eintraege beider Arten - fuer die Team-Seite [D12, D15]. Die Tafel am Ort
     * fragt je Art ({@link #stehende(String)}).
     */
    public List<Gedenkablage.Eintrag> stehende() {
        List<Gedenkablage.Eintrag> alle = new java.util.ArrayList<>(
                ablage.stehende(Gedenkwerte.TAFEL));
        alle.addAll(ablage.stehende(Gedenkwerte.STATUE));
        return List.copyOf(alle);
    }

    /** Die Werte, wie sie jetzt gelten - fuer die Seiten [D12]. */
    public Gedenkwerte werte() {
        return werte.get();
    }

    /** Ein Antrag nach Nummer. */
    public Optional<Gedenkablage.Eintrag> antrag(long nr) {
        return ablage.lies(nr);
    }

    /**
     * Die Entscheidungen, die der Stifter noch nicht gelesen hat [D13] - fuer den Hinweis
     * beim Beitritt. Freigeben, Ablehnen und Entfernen setzen die Marke im Zug.
     */
    public List<Gedenkablage.Eintrag> ungelesene(UUID stifter) {
        return stifter == null ? List.of() : ablage.ungeleseneVon(stifter);
    }

    /**
     * Vermerkt einen Hinweis als gelesen - nur, solange der Antrag noch im gelesenen Zustand
     * ist; eine spaetere Entscheidung bleibt ungelesen.
     */
    public boolean gelesen(Gedenkablage.Eintrag e) {
        return e != null && ablage.vermerkeGelesen(e.id(), e.zustand());
    }

    /**
     * Vermerkt einen Hinweis STILL als gelesen [D22]: der Stifter hat "steht" nicht gehoert
     * (Freigabe gegeben, Statue nicht gesetzt) - {@link #stehtWieder} meldet es spaeter.
     */
    public boolean stillGelesen(Gedenkablage.Eintrag e) {
        return e != null && ablage.vermerkeStill(e.id(), e.zustand());
    }

    /**
     * Die Statue steht wieder [D20, nach gelungenem neu setzen]: die Marke fuer den Stifter
     * neu setzen - nur im Zustand steht, kein Geld, und [D22] nur, wenn er es nie gehoert
     * hat. {@code true}: gemerkt, der Stifter soll es hoeren.
     */
    public boolean stehtWieder(Gedenkablage.Eintrag e) {
        return e != null && ablage.merkeNeu(e.id());
    }

    /** Die Statue ist gesetzt [D27]: der Merker "nie gebaut" faellt. Ein Fehler geht hinaus. */
    public boolean gebaut(long nr) {
        return ablage.gebaut(nr);
    }

    /** Ist die freigegebene Statue nie gesetzt worden [D27]? Ein Lesefehler geht hinaus. */
    public boolean nieGebaut(long nr) {
        return ablage.nieGebaut(nr);
    }

    // --- Stiften -----------------------------------------------------------------------

    /** Dieselben Riegel wie {@link #stifte} ohne Geld - nennt den Preis. */
    public Antwort biete(UUID spieler, String text) {
        return biete(Gedenkwerte.TAFEL, null, spieler, text);
    }

    /**
     * Dieselben Riegel wie {@link #stifteStatue} ohne Geld [D13, Kern - noch ohne Seite].
     * Der Text darf bei einer Statue leer sein.
     */
    public Antwort bieteStatue(UUID spieler, String vorlage, String text) {
        return biete(Gedenkwerte.STATUE, vorlage, spieler, text);
    }

    private Antwort biete(String art, String vorlage, UUID spieler, String text) {
        Gedenkwerte w = werte.get();
        Antwort riegel = vorRiegel(art, vorlage, spieler, w, text);
        if (riegel != null) {
            return riegel;
        }
        return new Antwort(Bescheid.ANGEBOT, w.preis(art), Optional.empty());
    }

    /**
     * Stiftet eine Tafel: Vorkasse und Antrag in einem Zug. {@code angebot} ist der Preis,
     * den der Spieler gesehen hat ({@code -1} = ohne Bestaetigung, nur Proben und Konsole);
     * weicht er ab, kommt {@link Bescheid#NEUES_ANGEBOT} und nichts wird gebucht.
     */
    public Antwort stifte(UUID spieler, String text, long angebot, Instant jetzt) {
        return stifte(Gedenkwerte.TAFEL, null, spieler, text, angebot, jetzt);
    }

    /**
     * Stiftet eine Statue nach einer Vorlage [D13, Kern - noch ohne Seite und ohne Leser]:
     * dieselben Riegel wie die Tafel, dazu die Vorlage (unbekannt ->
     * {@link Bescheid#VORLAGE_UNBEKANNT} vor dem Geld); der Text darf leer sein.
     */
    public Antwort stifteStatue(UUID spieler, String vorlage, String text, long angebot,
                                Instant jetzt) {
        return stifte(Gedenkwerte.STATUE, vorlage, spieler, text, angebot, jetzt);
    }

    private Antwort stifte(String art, String vorlage, UUID spieler, String text,
                           long angebot, Instant jetzt) {
        Gedenkwerte w = werte.get();
        Antwort riegel = vorRiegel(art, vorlage, spieler, w, text);
        if (riegel != null) {
            return riegel;
        }
        Antwort geld = geldRiegel(spieler, w.preis(art), angebot);
        if (geld != null) {
            return geld;
        }
        String sauber = sauber(art, text).orElseThrow();
        try {
            return zug.fuehreAus(() -> {
                // Im Zug FRISCH gelesen: ein Neuladen oder ein zweiter Antrag dazwischen gilt.
                Gedenkwerte frisch = werte.get();
                Antwort nochmal = vorRiegel(art, vorlage, spieler, frisch, text);
                if (nochmal == null) {
                    nochmal = geldRiegel(spieler, frisch.preis(art),
                            angebot >= 0L ? angebot : w.preis(art));
                }
                if (nochmal != null) {
                    return nochmal;
                }
                long preis = frisch.preis(art);
                long nr = ablage.beantrage(art, spieler, vorlage, sauber, preis, jetzt);
                if (preis > 0L && !kasse.abbuchen(spieler, preis, Buchungsgrund.GEDENKEN)) {
                    // Wirft, damit der Zug den Antrag zuruecknimmt.
                    throw new IllegalStateException("Gedenken nicht gedeckt trotz Pruefung: "
                            + spieler);
                }
                return new Antwort(Bescheid.ERLEDIGT, preis, ablage.lies(nr));
            });
        } catch (Zug.Ungewiss ungewiss) {
            return new Antwort(Bescheid.UNGEWISS, w.preis(art), frischerAntrag(art, spieler,
                    sauber));
        }
    }

    /** Der gepruefte Text: bei einer Statue darf er leer sein (dann ""), sonst pruefeText. */
    private static Optional<String> sauber(String art, String text) {
        if (Gedenkwerte.STATUE.equals(art) && (text == null || text.isBlank())) {
            return Optional.of("");
        }
        return pruefeText(text);
    }

    /** Nach einem ungewissen Zug: der neueste offene Antrag mit diesem Text, frisch gelesen. */
    private Optional<Gedenkablage.Eintrag> frischerAntrag(String art, UUID spieler,
                                                          String text) {
        try {
            return ablage.vonStifter(spieler).stream()
                    .filter(e -> Gedenkablage.BEANTRAGT.equals(e.zustand())
                            && art.equals(e.art()) && e.text().equals(text))
                    .findFirst();
        } catch (RuntimeException lesen) {
            return Optional.empty();
        }
    }

    private Antwort vorRiegel(String art, String vorlage, UUID spieler, Gedenkwerte w,
                              String text) {
        if (!w.an()) {
            return Antwort.nur(Bescheid.AUS);
        }
        if (Gedenkwerte.STATUE.equals(art)
                && (vorlage == null || !w.vorlagen().contains(vorlage))) {
            return Antwort.nur(Bescheid.VORLAGE_UNBEKANNT);
        }
        if (spieler == null || sauber(art, text).isEmpty()) {
            return Antwort.nur(Bescheid.UNGUELTIG);
        }
        if (steuersperre.bundkaufGesperrt(spieler)) {
            return Antwort.nur(Bescheid.STEUERSCHULD);
        }
        if (freiePlaetze(w, art) <= 0) {
            return Antwort.nur(Bescheid.KEINE_PLAETZE);
        }
        return null;
    }

    /** Preis gegen Angebot, dann das Geld - {@code null} heisst alles gut. */
    private Antwort geldRiegel(UUID spieler, long preis, long angebot) {
        if (angebot >= 0L && preis != angebot) {
            return new Antwort(Bescheid.NEUES_ANGEBOT, preis, Optional.empty());
        }
        if (kasse.guthaben(spieler) < preis) {
            return new Antwort(Bescheid.ZU_WENIG_GELD, preis, Optional.empty());
        }
        return null;
    }

    /**
     * Die freien Plaetze einer Art, nie unter 0 - fuer die Seiten [D14]: dieselbe Rechnung
     * wie der Riegel vor dem Geld, ein Eintrag auf einem verschwundenen Platz zaehlt nicht.
     */
    public int frei(String art) {
        return Math.max(0, freiePlaetze(werte.get(), art));
    }

    /** Die stehenden Eintraege einer Art - fuer die Startpruefung der Bauseite [D14]. */
    public List<Gedenkablage.Eintrag> stehende(String art) {
        return ablage.stehende(art);
    }

    /** Plaetze einer Art, die weder belegt noch durch einen offenen Antrag vergeben sind. */
    private int freiePlaetze(Gedenkwerte w, String art) {
        Set<String> belegt = ablage.belegtePlaetze(art);
        long frei = w.plaetze(art).stream().filter(p -> !belegt.contains(p)).count();
        return (int) frei - ablage.beantragte(art).size();
    }

    // --- Entscheiden (Team) ------------------------------------------------------------

    /** Gibt einen Antrag frei: der erste freie Platz in der Reihenfolge der Bauseite. */
    public Antwort freigeben(long nr, UUID team, Instant jetzt) {
        return imZug(() -> {
            Optional<Gedenkablage.Eintrag> e = ablage.lies(nr);
            if (e.isEmpty()) {
                return Antwort.nur(Bescheid.UNBEKANNT);
            }
            if (!Gedenkablage.BEANTRAGT.equals(e.get().zustand())) {
                return Antwort.nur(Bescheid.SCHON_ENTSCHIEDEN);
            }
            Set<String> belegt = ablage.belegtePlaetze(e.get().art());
            Optional<String> platz = werte.get().plaetze(e.get().art()).stream()
                    .filter(p -> !belegt.contains(p)).findFirst();
            if (platz.isEmpty()) {
                return Antwort.nur(Bescheid.KEINE_PLAETZE);
            }
            if (!ablage.setzePlatz(nr, platz.get(), team, jetzt)) {
                return Antwort.nur(Bescheid.SCHON_ENTSCHIEDEN);
            }
            return new Antwort(Bescheid.ERLEDIGT, 0L, ablage.lies(nr));
        });
    }

    /** Lehnt einen offenen Antrag ab; erstattet nach {@code erstatten-bei-ablehnung}. */
    public Antwort ablehnen(long nr, UUID team, Instant jetzt) {
        return ablehnen(nr, team, jetzt, null);
    }

    /**
     * Wie oben, mit dem Grund des Teams [D16]: gespeichert (hoechstens
     * {@link Gedenkablage#GRUND_ZEICHEN} Zeichen), damit ein abwesender Stifter ihn beim
     * Beitritt liest; leer heisst kein Grund.
     */
    public Antwort ablehnen(long nr, UUID team, Instant jetzt, String grund) {
        return entscheide(nr, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, team, jetzt,
                werte.get().erstattenBeiAblehnung(), grund);
    }

    /** Entfernt eine stehende Tafel (der Platz wird frei); erstattet nach Einstellung. */
    public Antwort entfernen(long nr, UUID team, Instant jetzt) {
        return entfernen(nr, team, jetzt, null);
    }

    /** Wie oben, mit dem Grund des Teams [D16] (gespeichert wie beim Ablehnen). */
    public Antwort entfernen(long nr, UUID team, Instant jetzt, String grund) {
        return entscheide(nr, Gedenkablage.STEHT, Gedenkablage.ENTFERNT, team, jetzt,
                werte.get().erstattenBeiEntfernung(), grund);
    }

    private Antwort entscheide(long nr, String von, String nach, UUID team, Instant jetzt,
                               boolean erstatten, String grund) {
        // [Pruefer 28] Ein Grund, der nichts zeigt (nur Leerraum oder Fueller) oder etwas
        // Unsichtbares traegt, ist kein Grund - dasselbe wie leer; das Fenster weist ihn ab.
        // [F31, Pruefer 29] Dieselbe Regel wie jede Eingabe, die ein anderer liest
        // (Klartext.eingabeBrauchbar): auch ein Abschnittszeichen faerbt dem Stifter die
        // Zeile um. Erst gedeckelt (GRUND_ZEICHEN Codepunkte), dann geprueft - die Grenze
        // in UTF-16-Einheiten ist dafuer doppelt so weit.
        String gedeckelt = grund == null ? null : Gedenkablage.gedeckelt(grund.strip());
        String gespeichert = gedeckelt != null && Klartext.eingabeBrauchbar(gedeckelt, 1,
                2 * Gedenkablage.GRUND_ZEICHEN) ? gedeckelt : null;
        return imZug(() -> {
            Optional<Gedenkablage.Eintrag> e = ablage.lies(nr);
            if (e.isEmpty()) {
                return Antwort.nur(Bescheid.UNBEKANNT);
            }
            if (!ablage.entscheide(nr, von, nach, team, jetzt, gespeichert)) {
                return Antwort.nur(Bescheid.SCHON_ENTSCHIEDEN);
            }
            long zurueck = erstatten ? e.get().preis() : 0L;
            if (zurueck > 0L) {
                kasse.gutschreiben(e.get().stifter(), zurueck, Buchungsgrund.GEDENKEN_ERSTATTET);
            }
            return new Antwort(Bescheid.ERLEDIGT, zurueck, ablage.lies(nr));
        });
    }

    /** Eine Team-Tat im Zug; ein ungewisser Zug wird {@link Bescheid#UNGEWISS}. */
    private Antwort imZug(Supplier<Antwort> tat) {
        try {
            return zug.fuehreAus(tat);
        } catch (Zug.Ungewiss ungewiss) {
            return Antwort.nur(Bescheid.UNGEWISS);
        }
    }
}
