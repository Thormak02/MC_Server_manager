package de.freimarken.kern;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Rennen in Altfurt - die EINE Stelle, die einen Zieleinlauf eintraegt und belohnt, und
 * die den Wochenbesten auszahlt.
 *
 * <p><b>Ein Zieleinlauf ist ein {@link Zug}, ganz oder gar nicht</b>, wie jeder andere
 * Geldweg: Zeit, Marke "erstes Ziel", Mark und Kosmetik gehen zusammen durch oder gar nicht.
 * Die Reihenfolge darin ist der Riegel gegen die zweite Belohnung: Gezahlt wird nur, wenn
 * {@link Rennablage#merkeErstesZiel} "neu" sagt. Zeitfahren und geplantes Rennen gehen durch
 * DIESELBE Methode {@link #ziel} - jeder Zieleinlauf zaehlt fuer Bestzeit, Woche und erstes
 * Ziel, egal wie er begann.
 *
 * <p><b>Eine neue persoenliche Bestzeit bringt nichts extra</b> (Entscheidung vom
 * 05.12.2026) - sie wird eingetragen und gemeldet, mehr nicht.
 *
 * <p><b>Der Wochenbeste</b>: Montag bis Sonntag in der eingestellten Zone ({@code zeit.zone},
 * beim Gebrauch geholt). Gezahlt wird beim ersten Takt der neuen Woche, mit einer eigenen
 * Marke je Woche und Strecke als Riegel. War der Server am Montag aus, holt der naechste
 * Takt es nach - bis zu {@link #NACHHOLWOCHEN} Wochen zurueck.
 *
 * <p><b>Die Kosmetik wird freigeschaltet, nicht angelegt</b> - dieselbe Regel wie bei den
 * Fundstuecken ({@link Fundbuch}).
 */
public final class Rennbuch {

    /** So viele Wochen holt der Wochenabschluss hoechstens nach. */
    public static final int NACHHOLWOCHEN = 4;

    /** Wie ein Zieleinlauf ausging. */
    public enum Bescheid {

        /** Eingetragen - und, beim ersten Mal, belohnt. */
        EINGETRAGEN,

        /**
         * Die Ablage, die Kasse oder die Kosmetik hat geworfen. Eingetragen ist nichts - oder,
         * bei einem ungewissen Festschreiben, alles; zweimal zahlt es nie.
         */
        GESTOERT
    }

    /**
     * Was ein Zieleinlauf ergab.
     *
     * @param bescheid      siehe {@link Bescheid}
     * @param strecke       welche Strecke
     * @param zeitMs        die gefahrene Zeit
     * @param vorher        die Bestzeit davor - leer beim ersten Zieleinlauf
     * @param erstesZiel    ob es der erste Zieleinlauf auf dieser Strecke war
     * @param mark          wie viel Mark das erste Ziel gebracht hat
     * @param kosmetik      welche Kosmetik NEU freigeschaltet ist
     * @param platz         der Platz auf der Bestenliste danach - 0, wenn nicht lesbar
     * @param fahrer        wie viele auf der Bestenliste stehen
     * @param nichtVergeben Kosmetik, die eingetragen ist, aber nicht vergeben werden konnte
     * @param stoerung      was geworfen hat, bei {@link Bescheid#GESTOERT}
     */
    public record Zieleinlauf(Bescheid bescheid, Rennstrecke strecke, long zeitMs,
                              Optional<Long> vorher, boolean erstesZiel, long mark,
                              Optional<String> kosmetik, int platz, int fahrer,
                              List<String> nichtVergeben, Optional<RuntimeException> stoerung) {

        public Zieleinlauf {
            nichtVergeben = List.copyOf(nichtVergeben);
        }

        /** Ob es eine neue persoenliche Bestzeit ist - auch die erste ist eine. */
        public boolean bestzeit() {
            return bescheid == Bescheid.EINGETRAGEN
                    && (vorher.isEmpty() || zeitMs < vorher.get());
        }

        Zieleinlauf mitPlatz(int neuerPlatz, int alleFahrer) {
            return new Zieleinlauf(bescheid, strecke, zeitMs, vorher, erstesZiel, mark,
                    kosmetik, neuerPlatz, alleFahrer, nichtVergeben, stoerung);
        }
    }

    /**
     * Ein ausgezahlter Wochenpreis.
     *
     * @param woche    der Montag der Woche
     * @param strecke  welche Strecke
     * @param spieler  der Wochenbeste
     * @param zeitMs   seine Zeit
     * @param mark     was er bekam
     * @param kosmetik welche Kosmetik NEU freigeschaltet ist
     * @param nichtVergeben Kosmetik, die eingetragen ist, aber nicht vergeben werden konnte
     */
    public record Wochenpreis(LocalDate woche, Rennstrecke strecke, UUID spieler, long zeitMs,
                              long mark, Optional<String> kosmetik,
                              List<String> nichtVergeben) {

        public Wochenpreis {
            nichtVergeben = List.copyOf(nichtVergeben);
        }
    }

    /**
     * Was ein Wochenabschluss ergab.
     *
     * @param preise     was ausgezahlt wurde
     * @param stoerungen je Strecke, die nicht abgeschlossen werden konnte, der Fehler - der
     *                   naechste Takt versucht es erneut
     */
    public record Wochenabschluss(List<Wochenpreis> preise, List<RuntimeException> stoerungen) {

        public Wochenabschluss {
            preise = List.copyOf(preise);
            stoerungen = List.copyOf(stoerungen);
        }
    }

    private final Rennablage ablage;
    private final Rennverzeichnis verzeichnis;
    private final Rennwerte werte;
    private final Kasse kasse;
    private final Kosmetikablage kosmetik;
    private final Supplier<Kosmetikwerte> kosmetikwerte;
    private final Zug zug;
    private final Supplier<ZoneId> zone;
    private final Clock uhr;

    /**
     * @param werte         die Belohnungen - nur beim Start gelesen, wie die Strecken
     * @param kosmetikwerte die Posten der Kosmetik - beim GEBRAUCH gefragt, denn sie sind
     *                      neuladbar
     * @param zone          die eingestellte Zone - beim Gebrauch geholt, nie gemerkt
     */
    public Rennbuch(Rennablage ablage, Rennverzeichnis verzeichnis, Rennwerte werte,
                    Kasse kasse, Kosmetikablage kosmetik,
                    Supplier<Kosmetikwerte> kosmetikwerte, Zug zug, Supplier<ZoneId> zone,
                    Clock uhr) {
        if (ablage == null || verzeichnis == null || werte == null || kasse == null
                || kosmetik == null || kosmetikwerte == null || zug == null || zone == null
                || uhr == null) {
            throw new IllegalArgumentException("Das Rennbuch braucht Ablage, Verzeichnis,"
                    + " Werte, Kasse, Kosmetik, Zug, Zone und Uhr");
        }
        this.ablage = ablage;
        this.verzeichnis = verzeichnis;
        this.werte = werte;
        this.kasse = kasse;
        this.kosmetik = kosmetik;
        this.kosmetikwerte = kosmetikwerte;
        this.zug = zug;
        this.zone = zone;
        this.uhr = uhr;
    }

    public Rennverzeichnis verzeichnis() {
        return verzeichnis;
    }

    public Rennwerte werte() {
        return werte;
    }

    /** Die eingestellte Zone - fuer Anzeigen, die eine Ortszeit nennen. */
    public ZoneId zone() {
        return zone.get();
    }

    /** Der Montag der Woche, zu der dieser Augenblick gehoert - in der eingestellten Zone. */
    public LocalDate wocheVon(Instant jetzt) {
        return Tagesgrenze.tagVon(jetzt, zone.get())
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /**
     * Ein Spieler ist im Ziel - eintragen und, beim ersten Mal, belohnen.
     *
     * <p>Wirft nie bei einer Stoerung: Das ist {@link Bescheid#GESTOERT}. Gerufen wird aus
     * einem Bewegungsereignis, und ein Wurf dort waere ein Fehler mitten im Spiel.
     */
    public Zieleinlauf ziel(UUID spieler, Rennstrecke strecke, long zeitMs) {
        return ziel(spieler, strecke, zeitMs, null);
    }

    /**
     * Wie oben, mit der Tempostufe des eigenen Pferdes [C10] - sie steht an der Zeit.
     *
     * @param pferdStufe {@code null} ausser beim Pferderennen
     */
    public Zieleinlauf ziel(UUID spieler, Rennstrecke strecke, long zeitMs,
                            Integer pferdStufe) {
        if (spieler == null || strecke == null || zeitMs < 0L) {
            throw new IllegalArgumentException("Ein Zieleinlauf braucht Spieler, Strecke und"
                    + " eine Zeit ab 0");
        }
        Instant jetzt = uhr.instant();
        LocalDate woche;
        Zieleinlauf einlauf;
        try {
            woche = wocheVon(jetzt);
            einlauf = zug.fuehreAus(() -> trageEin(spieler, strecke, zeitMs, woche, jetzt,
                    pferdStufe));
        } catch (RuntimeException fehler) {
            return new Zieleinlauf(Bescheid.GESTOERT, strecke, zeitMs, Optional.empty(),
                    false, 0L, Optional.empty(), 0, 0, List.of(), Optional.of(fehler));
        }
        try {
            return einlauf.mitPlatz(ablage.platz(spieler, strecke.schluessel()),
                    ablage.fahrer(strecke.schluessel()));
        } catch (RuntimeException fehler) {
            // Eingetragen ist; nur der Platz fehlt in der Meldung.
            return einlauf;
        }
    }

    /** Der Inhalt des Zuges - ERST die Zeit und die Marke, dann das Geld. */
    private Zieleinlauf trageEin(UUID spieler, Rennstrecke strecke, long zeitMs,
                                 LocalDate woche, Instant jetzt, Integer pferdStufe) {
        Optional<Long> vorher = ablage.merkeZeit(spieler, strecke.schluessel(), woche, zeitMs,
                jetzt, pferdStufe);
        boolean erstes = ablage.merkeErstesZiel(spieler, strecke.schluessel(), jetzt);
        List<String> nichtVergeben = new ArrayList<>();
        long mark = 0L;
        Optional<String> freigeschaltet = Optional.empty();
        if (erstes) {
            Rennwerte.Belohnung belohnung = werte.fuer(strecke).erstesZiel();
            mark = belohnung.mark();
            if (mark > 0L) {
                kasse.gutschreiben(spieler, mark, Buchungsgrund.RENNEN_BELOHNUNG);
            }
            freigeschaltet = schalteFrei(spieler, belohnung.kosmetik(), jetzt, nichtVergeben);
        }
        return new Zieleinlauf(Bescheid.EINGETRAGEN, strecke, zeitMs, vorher, erstes, mark,
                freigeschaltet, 0, 0, nichtVergeben, Optional.empty());
    }

    /**
     * Zahlt die Wochenbesten der vergangenen Wochen aus - jede Woche und Strecke einmal.
     *
     * <p>Je Strecke ein eigener Zug: Wirft einer, versucht es der naechste Takt erneut, und die
     * uebrigen Strecken sind trotzdem ausgezahlt. Danach werden die Wochenzeiten weggeraeumt,
     * die aelter sind als das Nachholfenster.
     */
    public Wochenabschluss schliesseWochen(Instant jetzt) {
        if (jetzt == null) {
            throw new IllegalArgumentException("Ohne Zeitpunkt gibt es keine Woche");
        }
        List<Wochenpreis> preise = new ArrayList<>();
        List<RuntimeException> stoerungen = new ArrayList<>();
        LocalDate diese = wocheVon(jetzt);
        for (int zurueck = NACHHOLWOCHEN; zurueck >= 1; zurueck--) {
            LocalDate woche = diese.minusWeeks(zurueck);
            for (Rennstrecke strecke : verzeichnis.alle()) {
                try {
                    zahleWoche(woche, strecke, jetzt).ifPresent(preise::add);
                } catch (RuntimeException fehler) {
                    stoerungen.add(fehler);
                }
            }
        }
        if (stoerungen.isEmpty()) {
            try {
                ablage.raeumeWochen(diese.minusWeeks(NACHHOLWOCHEN));
            } catch (RuntimeException fehler) {
                stoerungen.add(fehler);
            }
        }
        return new Wochenabschluss(preise, stoerungen);
    }

    private Optional<Wochenpreis> zahleWoche(LocalDate woche, Rennstrecke strecke,
                                             Instant jetzt) {
        String name = strecke.schluessel();
        if (ablage.wochenpreisVergeben(woche, name)) {
            return Optional.empty();
        }
        Optional<Rennablage.Zeitzeile> bester = ablage.wochenbester(name, woche);
        if (bester.isEmpty()) {
            return Optional.empty();
        }
        Rennablage.Zeitzeile zeile = bester.get();
        return Optional.ofNullable(zug.fuehreAus(() -> {
            if (!ablage.merkeWochenpreis(woche, name, zeile.spieler(), zeile.zeitMs(),
                    jetzt)) {
                return null;
            }
            Rennwerte.Belohnung belohnung = werte.fuer(strecke).wochenbester();
            if (belohnung.mark() > 0L) {
                kasse.gutschreiben(zeile.spieler(), belohnung.mark(),
                        Buchungsgrund.RENNEN_BELOHNUNG);
            }
            List<String> nichtVergeben = new ArrayList<>();
            Optional<String> frei = schalteFrei(zeile.spieler(), belohnung.kosmetik(), jetzt,
                    nichtVergeben);
            return new Wochenpreis(woche, strecke, zeile.spieler(), zeile.zeitMs(),
                    belohnung.mark(), frei, nichtVergeben);
        }));
    }

    /**
     * Schaltet einen Kosmetikposten frei - leer, wenn keiner eingetragen ist, der Spieler ihn
     * schon hat oder er nicht vergeben werden kann. Dieselbe Regel wie im {@link Fundbuch}.
     */
    private Optional<String> schalteFrei(UUID spieler, Optional<String> schluessel,
                                         Instant jetzt, List<String> nichtVergeben) {
        if (schluessel.isEmpty()) {
            return Optional.empty();
        }
        Optional<Kosmetikposten> posten = kosmetikwerte.get().posten(schluessel.get());
        if (posten.isEmpty()
                || posten.get().art().traeger() != Kosmetikart.Traeger.SPIELER) {
            nichtVergeben.add(schluessel.get());
            return Optional.empty();
        }
        Kosmetikposten ware = posten.get();
        boolean neu = kosmetik.erwirb(new Kosmetikstueck(spieler, ware.art(),
                ware.schluessel(), spieler, 0L, jetzt));
        return neu ? Optional.of(ware.schluessel()) : Optional.empty();
    }

    /** Wie das Startgeld eines Wertungslaufs ausging [07.12.2026, B4]. */
    public enum Zahlung {

        /** Abgebucht - der Lauf zaehlt. */
        BEZAHLT,

        /** Das Startgeld ist 0 - nichts gebucht, der Lauf zaehlt trotzdem. */
        GRATIS,

        /** Das Guthaben reicht nicht - nichts gebucht. */
        ZU_WENIG,

        /** Die Kasse hat geworfen - nichts gebucht oder ungewiss; der Lauf beginnt nicht. */
        GESTOERT
    }

    /** Was ein Wertungslauf auf dieser Strecke kostet - 0 heisst gratis. */
    public long startgeld(Rennstrecke strecke) {
        return werte.startgeldFuer(strecke);
    }

    /**
     * Bucht das Startgeld eines Wertungslaufs ab - die EINE Stelle dafuer. Gerufen erst,
     * wenn alle Pruefungen des Starts bestanden sind; scheitert danach ein technischer
     * Schritt, gibt {@link #erstatteStartgeld} es zurueck.
     */
    public Zahlung zahleStartgeld(UUID spieler, Rennstrecke strecke) {
        long betrag = startgeld(strecke);
        if (betrag <= 0L) {
            return Zahlung.GRATIS;
        }
        try {
            return kasse.abbuchen(spieler, betrag, Buchungsgrund.RENNEN_WERTUNG)
                    ? Zahlung.BEZAHLT : Zahlung.ZU_WENIG;
        } catch (RuntimeException fehler) {
            return Zahlung.GESTOERT;
        }
    }

    /**
     * Das Startgeld zurueck, weil der Lauf technisch nicht beginnen konnte. Nie bei einem
     * Abbruch durch den Fahrer, einen Absturz oder das Zeitlimit.
     *
     * @return ob die Gutschrift durchging
     */
    public boolean erstatteStartgeld(UUID spieler, long betrag) {
        if (betrag <= 0L) {
            return true;
        }
        try {
            kasse.gutschreiben(spieler, betrag, Buchungsgrund.RENNEN_WERTUNG_ERSTATTET);
            return true;
        } catch (RuntimeException fehler) {
            return false;
        }
    }

    /** Die Bestzeit eines Spielers - wirft, wenn die Ablage wirft. */
    public Optional<Rennablage.Zeitzeile> bestzeit(UUID spieler, Rennstrecke strecke) {
        return ablage.bestzeit(spieler, strecke.schluessel());
    }

    /** Die besten Zeiten - wirft, wenn die Ablage wirft. */
    public List<Rennablage.Zeitzeile> bestzeiten(Rennstrecke strecke, int hoechstens) {
        return ablage.bestzeiten(strecke.schluessel(), hoechstens);
    }

    /** Der eigene Platz - 0 ohne Zeit. Wirft, wenn die Ablage wirft. */
    public int platz(UUID spieler, Rennstrecke strecke) {
        return ablage.platz(spieler, strecke.schluessel());
    }

    /** Wie viele eine Zeit haben. Wirft, wenn die Ablage wirft. */
    public int fahrer(Rennstrecke strecke) {
        return ablage.fahrer(strecke.schluessel());
    }

    /** Die Besten dieser Woche, der Beste zuerst - wirft, wenn die Ablage wirft. */
    public List<Rennablage.Zeitzeile> wochenbeste(Rennstrecke strecke, Instant jetzt,
                                                  int hoechstens) {
        return ablage.wochenbeste(strecke.schluessel(), wocheVon(jetzt), hoechstens);
    }

    /** Der bisher Beste dieser Woche - wirft, wenn die Ablage wirft. */
    public Optional<Rennablage.Zeitzeile> wochenbester(Rennstrecke strecke, Instant jetzt) {
        return ablage.wochenbester(strecke.schluessel(), wocheVon(jetzt));
    }

    /**
     * Setzt die Zeiten eines Spielers zurueck - Bestzeiten, Wochenzeiten und die Marke
     * "erstes Ziel". Danach zahlt das erste Ziel erneut; das ist die Sache des Teams, und
     * sein Befehl sagt es. Freigeschaltete Kosmetik und ausgezahlte Wochenpreise bleiben.
     *
     * @param strecke nur diese - {@code null} heisst alle
     * @return wie viele Zeilen es waren. Wirft, wenn die Ablage wirft
     */
    public int setzeZurueck(UUID spieler, Rennstrecke strecke) {
        return ablage.vergiss(spieler, strecke == null ? null : strecke.schluessel());
    }
}
