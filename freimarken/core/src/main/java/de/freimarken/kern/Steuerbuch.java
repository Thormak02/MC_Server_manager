package de.freimarken.kern;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/**
 * Die Grundsteuer - die EINE Stelle, die erhebt, Schuld fuehrt und die Neukaufsperre
 * beantwortet [06.12.2026, Entscheidung des Nutzers B1].
 *
 * <p><b>Die Woche</b>: Montag bis Sonntag in der eingestellten Zone, wie bei Rennen und Jagd.
 * Erhoben wird beim ersten Takt der neuen Woche fuer die vergangene, verpasste Wochen bis zu
 * {@link Steuerwerte#nachholwochen} zurueck. NIE vor der ersten Woche, die der Lauf gesehen
 * hat: Sonst belastete der erste Takt einer frischen Datenbank jeden Besitzer rueckwirkend.
 * Besteuert wird, was VOR Beginn der Woche erworben war - die Kaufwoche ist frei.
 *
 * <p><b>Nichtzahlung</b>: Reicht das Guthaben nicht, wird genommen, was da ist, und der Rest
 * laeuft als Schuld auf. Solange Schuld besteht, gilt die Neukaufsperre ({@link #gesperrt}).
 * Keine Enteignung. Die Schuld wird bei der naechsten Erhebung zuerst beglichen oder mit
 * {@link #zahle}.
 *
 * <p><b>Ein Zug je Konto und Woche</b>: Riegel ({@link Steuerablage#merkeWoche}), Buchung und
 * Schuld gehen zusammen durch oder gar nicht. Ein Konto, das wirft, haelt die anderen nicht auf.
 */
public final class Steuerbuch implements Steuersperre {

    /**
     * Die Auskunft fuer {@code /steuer}: was der Spieler JE ART besitzt, die Saetze dazu,
     * seine Schuld, die naechste Erhebung und die Freistaedte, die ihm gehoeren.
     */
    public record Stand(int felder, int inseln, int wolken, Steuerwerte werte, long schuld,
                        LocalDate faellig, List<Stadtstand> staedte) {

        public Stand {
            staedte = List.copyOf(staedte);
        }

        /** Parzellen und Felder - das erste ist frei. */
        public long satzFelder() {
            return werte.spielersatz(felder, 0, 0);
        }

        public long satzInseln() {
            return werte.spielersatz(0, inseln, 0);
        }

        public long satzWolken() {
            return werte.spielersatz(0, 0, wolken);
        }

        /** Was der jetzige Besitz je Woche kostet. */
        public long satz() {
            return werte.spielersatz(felder, inseln, wolken);
        }
    }

    /** Eine eigene Freistadt in {@link Stand}: belegte Zellen, Satz je Woche, Schuld. */
    public record Stadtstand(Parzelle stadt, int zellen, long satz, long schuld) {
    }

    /** Was {@link #begleiche} bei einer eigenen Stadt aus ihrer Kasse nahm. */
    public record Stadtzahlung(Parzelle stadt, long gezahlt, long rest) {
    }

    /** Was {@link #begleiche} ergab: die eigene Schuld und die der eigenen Staedte. */
    public record Begleichung(Zahlung eigene, List<Stadtzahlung> staedte) {

        public Begleichung {
            staedte = List.copyOf(staedte);
        }

        /** Ob es ueberhaupt etwas zu begleichen gab. */
        public boolean nichtsOffen() {
            return eigene.gezahlt() == 0L && eigene.rest() == 0L && staedte.isEmpty();
        }
    }

    /** Was {@link #zahle} ergab. */
    public record Zahlung(long gezahlt, long rest) {
    }

    /** Was eine Erhebung ergab. */
    public record Abschluss(int konten, long erhoben, long neueSchuld,
                            List<RuntimeException> stoerungen) {

        public Abschluss {
            stoerungen = List.copyOf(stoerungen);
        }
    }

    private final Steuerablage ablage;
    private final Supplier<Steuerwerte> werte;
    private final Kasse kasse;
    private final Stadtkasse stadtkasse;
    private final Supplier<List<Parzelle>> bestand;
    private final ToIntFunction<Parzelle> belegteZellen;
    private final Zug zug;
    private final Supplier<ZoneId> zone;
    private final Clock uhr;

    /**
     * @param bestand       alle Parzellen, Inseln, Wolken und Freistaedte - quer ueber die Welten
     * @param belegteZellen wie viele Zellen einer Freistadt belegt sind
     */
    public Steuerbuch(Steuerablage ablage, Supplier<Steuerwerte> werte, Kasse kasse,
                      Stadtkasse stadtkasse, Supplier<List<Parzelle>> bestand,
                      ToIntFunction<Parzelle> belegteZellen, Zug zug, Supplier<ZoneId> zone,
                      Clock uhr) {
        if (ablage == null || werte == null || kasse == null || stadtkasse == null
                || bestand == null || belegteZellen == null || zug == null || zone == null
                || uhr == null) {
            throw new IllegalArgumentException("Das Steuerbuch braucht Ablage, Werte, Kassen,"
                    + " Bestand, Zellen, Zug, Zone und Uhr");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.kasse = kasse;
        this.stadtkasse = stadtkasse;
        this.bestand = bestand;
        this.belegteZellen = belegteZellen;
        this.zug = zug;
        this.zone = zone;
        this.uhr = uhr;
    }

    /** Der Montag der Woche, zu der dieser Augenblick gehoert. */
    public LocalDate wocheVon(Instant jetzt) {
        return Tagesgrenze.tagVon(jetzt, zone.get())
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** Die Schuld eines Spielers. */
    public long schuld(UUID spieler) {
        return spieler == null ? 0L : ablage.schuld(spieler);
    }

    /**
     * DIE Pruefstelle der Neukaufsperre fuer Spieler: Parzellen, Felder, Inseln, Wolken,
     * Freistadt-Gruendung, Grundstueckskauf und Zusammenlegen fragen hier.
     */
    @Override
    public boolean gesperrt(UUID spieler) {
        return schuld(spieler) > 0L;
    }

    /** Die Pruefstelle fuer eine Stadt: Stadtrecht und Grundstuecksverkauf der Stadt. */
    @Override
    public boolean stadtGesperrt(Parzelle stadt) {
        return stadt != null && stadt.istFreistadt()
                && ablage.schuld(schuldkonto(stadt)) > 0L;
    }

    /**
     * Besitz je Art, Schuld und naechste Faelligkeit eines Spielers - und jede Freistadt,
     * die ihm gehoert, mit Satz und Schuld. Der Satz gilt fuer den JETZIGEN Besitz; was in
     * dieser Woche erworben wurde, ist bei der naechsten Erhebung noch frei.
     */
    public Stand stand(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler kein Stand");
        }
        Instant jetzt = uhr.instant();
        LocalDate diese = wocheVon(jetzt);
        Steuerwerte satz = werte.get();
        int[] zahl = zaehle(spieler, null);
        List<Stadtstand> staedte = new ArrayList<>();
        for (Parzelle stadt : eigeneStaedte(spieler)) {
            int zellen = steuerbar(stadt) ? belegteZellen.applyAsInt(stadt) : 0;
            staedte.add(new Stadtstand(stadt, zellen, satz.stadtsatz(zellen),
                    ablage.schuld(schuldkonto(stadt))));
        }
        return new Stand(zahl[0], zahl[1], zahl[2], satz, schuld(spieler), diese.plusWeeks(1),
                staedte);
    }

    /**
     * {@code /steuer zahlen}: begleicht in EINEM Zug die eigene Schuld aus dem Guthaben und
     * die Schuld jeder eigenen Freistadt aus deren Stadtkasse - je soweit das Geld reicht.
     * Danach fallen Neukauf-, Abhebe- und Stadtrechtsperre sofort, nicht erst bei der
     * naechsten Erhebung. Eine Stadt ohne Schuld taucht im Ergebnis nicht auf.
     */
    public Begleichung begleiche(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Zahlung");
        }
        Instant jetzt = uhr.instant();
        List<Parzelle> staedte = eigeneStaedte(spieler);
        return zug.fuehreAus(() -> {
            long schuld = ablage.schuld(spieler);
            long zahl = Math.min(schuld, Math.max(0L, kasse.guthaben(spieler)));
            if (zahl > 0L && !kasse.abbuchen(spieler, zahl, Buchungsgrund.GRUNDSTEUER)) {
                throw new IllegalStateException("Steuer nicht abbuchbar, obwohl gedeckt");
            }
            if (zahl > 0L) {
                ablage.setzeSchuld(spieler, schuld - zahl, jetzt);
            }
            List<Stadtzahlung> bezahlt = new ArrayList<>();
            for (Parzelle stadt : staedte) {
                UUID konto = schuldkonto(stadt);
                long stadtschuld = ablage.schuld(konto);
                if (stadtschuld <= 0L) {
                    continue;
                }
                long stadtzahl = Math.min(stadtschuld, Math.max(0L, stadtkasse.stand(stadt)));
                if (stadtzahl > 0L) {
                    if (!stadtkasse.abbuchen(stadt, stadtzahl,
                            Buchungsgrund.STADTKASSE_GRUNDSTEUER)) {
                        throw new IllegalStateException("Stadtsteuer nicht abbuchbar, obwohl"
                                + " gedeckt: " + stadt.id());
                    }
                    ablage.setzeSchuld(konto, stadtschuld - stadtzahl, jetzt);
                }
                bezahlt.add(new Stadtzahlung(stadt, stadtzahl, stadtschuld - stadtzahl));
            }
            return new Begleichung(new Zahlung(zahl, schuld - zahl), bezahlt);
        });
    }

    /** Die Freistaedte, die diesem Spieler gehoeren - auch verfallene, denn Schuld bleibt. */
    private List<Parzelle> eigeneStaedte(UUID spieler) {
        List<Parzelle> staedte = new ArrayList<>();
        for (Parzelle p : bestand.get()) {
            if (p.istFreistadt() && spieler.equals(p.eigentuemer())) {
                staedte.add(p);
            }
        }
        return staedte;
    }

    /** Begleicht die Schuld, soweit das Guthaben reicht. */
    public Zahlung zahle(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Zahlung");
        }
        Instant jetzt = uhr.instant();
        return zug.fuehreAus(() -> {
            long schuld = ablage.schuld(spieler);
            long zahl = Math.min(schuld, Math.max(0L, kasse.guthaben(spieler)));
            if (zahl > 0L && !kasse.abbuchen(spieler, zahl, Buchungsgrund.GRUNDSTEUER)) {
                throw new IllegalStateException("Steuer nicht abbuchbar, obwohl gedeckt");
            }
            ablage.setzeSchuld(spieler, schuld - zahl, jetzt);
            return new Zahlung(zahl, schuld - zahl);
        });
    }

    /** Erhebt die vergangenen Wochen - jede Woche und jedes Konto einmal. */
    public Abschluss schliesseWochen(Instant jetzt) {
        if (jetzt == null) {
            throw new IllegalArgumentException("Ohne Zeitpunkt gibt es keine Woche");
        }
        LocalDate diese = wocheVon(jetzt);
        List<RuntimeException> stoerungen = new ArrayList<>();
        int konten = 0;
        long erhoben = 0L;
        long neueSchuld = 0L;
        Optional<LocalDate> erste = ablage.ersteLaufwoche();
        if (erste.isEmpty()) {
            // Der erste Lauf ueberhaupt: Er merkt nur seinen Anfang - die Vorwoche gilt als
            // erledigt, und die laufende Woche wird am naechsten Montag erhoben.
            ablage.merkeWoche(diese.minusWeeks(1), Steuerablage.LAUF, 0L, jetzt);
            return new Abschluss(0, 0L, 0L, stoerungen);
        }
        Steuerwerte satz = werte.get();
        for (int zurueck = satz.nachholwochen(); zurueck >= 1; zurueck--) {
            LocalDate woche = diese.minusWeeks(zurueck);
            if (woche.isBefore(erste.get())
                    || ablage.wocheErhoben(woche, Steuerablage.LAUF)) {
                continue;
            }
            List<RuntimeException> dieseStoerungen = new ArrayList<>();
            if (satz.an()) {
                Instant beginn = woche.atStartOfDay(zone.get()).toInstant();
                List<Parzelle> alles = new ArrayList<>();
                for (Parzelle p : bestand.get()) {
                    if (steuerbar(p)
                            && (p.erworbenAm() == null || p.erworbenAm().isBefore(beginn))) {
                        alles.add(p);
                    }
                }
                Map<UUID, int[]> spieler = new LinkedHashMap<>();
                for (Parzelle p : alles) {
                    if (p.art() == Art.PARZELLE || p.art() == Art.WERDER
                            || p.art() == Art.WOLKE) {
                        spieler.computeIfAbsent(p.eigentuemer(), k -> new int[3]);
                        zaehleEine(spieler.get(p.eigentuemer()), p);
                    }
                }
                for (Map.Entry<UUID, int[]> e : spieler.entrySet()) {
                    long betrag = satz.spielersatz(e.getValue()[0], e.getValue()[1],
                            e.getValue()[2]);
                    try {
                        long[] r = erhebe(woche, e.getKey(), betrag, jetzt, null);
                        if (r != null) {
                            konten++;
                            erhoben += r[0];
                            neueSchuld += r[1];
                        }
                    } catch (RuntimeException fehler) {
                        dieseStoerungen.add(fehler);
                    }
                }
                for (Parzelle stadt : alles) {
                    if (stadt.art() != Art.FREISTADT) {
                        continue;
                    }
                    try {
                        long betrag = satz.stadtsatz(belegteZellen.applyAsInt(stadt));
                        long[] r = erhebe(woche, schuldkonto(stadt), betrag, jetzt, stadt);
                        if (r != null) {
                            konten++;
                            erhoben += r[0];
                            neueSchuld += r[1];
                        }
                    } catch (RuntimeException fehler) {
                        dieseStoerungen.add(fehler);
                    }
                }
            }
            if (dieseStoerungen.isEmpty()) {
                ablage.merkeWoche(woche, Steuerablage.LAUF, 0L, jetzt);
            }
            stoerungen.addAll(dieseStoerungen);
        }
        // RAEUMEN wie bei Jagd und Rennen - nur nach einem Lauf ohne Stoerung. Die Kontozeilen
        // vor dem Nachholfenster liest niemand mehr; die Zeilen des Laufs bleiben (siehe dort).
        if (stoerungen.isEmpty()) {
            try {
                ablage.raeumeWochen(diese.minusWeeks(satz.nachholwochen()));
            } catch (RuntimeException fehler) {
                stoerungen.add(fehler);
            }
        }
        return new Abschluss(konten, erhoben, neueSchuld, stoerungen);
    }

    /** Ein Konto, eine Woche - {@code null}, wenn schon erhoben oder nichts faellig. */
    private long[] erhebe(LocalDate woche, UUID konto, long betrag, Instant jetzt,
                          Parzelle stadt) {
        if (betrag <= 0L) {
            return null;
        }
        return zug.fuehreAus(() -> {
            if (!ablage.merkeWoche(woche, konto, betrag, jetzt)) {
                return null;
            }
            long faellig = ablage.schuld(konto) + betrag;
            long guthaben = stadt == null ? kasse.guthaben(konto) : stadtkasse.stand(stadt);
            long zahl = Math.min(faellig, Math.max(0L, guthaben));
            if (zahl > 0L) {
                boolean ok = stadt == null
                        ? kasse.abbuchen(konto, zahl, Buchungsgrund.GRUNDSTEUER)
                        : stadtkasse.abbuchen(stadt, zahl, Buchungsgrund.STADTKASSE_GRUNDSTEUER);
                if (!ok) {
                    throw new IllegalStateException("Steuer nicht abbuchbar, obwohl gedeckt: "
                            + konto);
                }
            }
            ablage.setzeSchuld(konto, faellig - zahl, jetzt);
            return new long[] {zahl, faellig - zahl};
        });
    }

    /**
     * Der Schluessel der Stadtschuld in der Steuerablage - die Kassennummer der Stadt. Nur
     * ein Schluessel, keine Buchung: Gebucht wird allein ueber die {@link Stadtkasse}.
     */
    @Override
    public Uebertrag uebertrageStadtschuld(Parzelle stadt) {
        if (stadt == null || !stadt.istFreistadt()) {
            return Uebertrag.NICHTS;
        }
        UUID konto = schuldkonto(stadt);
        long stadtschuld = ablage.schuld(konto);
        if (stadtschuld <= 0L) {
            return Uebertrag.NICHTS;
        }
        Instant jetzt = uhr.instant();
        long getilgt = Math.min(stadtschuld, Math.max(0L, stadtkasse.stand(stadt)));
        if (getilgt > 0L && !stadtkasse.abbuchen(stadt, getilgt,
                Buchungsgrund.STADTKASSE_GRUNDSTEUER)) {
            throw new IllegalStateException("Stadtsteuer nicht abbuchbar, obwohl gedeckt: "
                    + stadt.id());
        }
        long rest = stadtschuld - getilgt;
        ablage.setzeSchuld(konto, 0L, jetzt);
        if (rest > 0L) {
            UUID besitzer = stadt.eigentuemer();
            ablage.setzeSchuld(besitzer, ablage.schuld(besitzer) + rest, jetzt);
        }
        return new Uebertrag(getilgt, rest);
    }

    private static UUID schuldkonto(Parzelle stadt) {
        return stadt.kasse();
    }

    private int[] zaehle(UUID spieler, Instant vor) {
        int[] zahl = new int[3];
        for (Parzelle p : bestand.get()) {
            if (spieler.equals(p.eigentuemer()) && steuerbar(p)
                    && (vor == null || p.erworbenAm() == null || p.erworbenAm().isBefore(vor))) {
                zaehleEine(zahl, p);
            }
        }
        return zahl;
    }

    /**
     * DIE Stelle, die entscheidet, ob ein Besitz zaehlt: Verfallener Besitz wird nicht
     * besteuert [06.12.2026, Nutzer]. Gekuendigter laeuft noch und zaehlt.
     */
    static boolean steuerbar(Parzelle p) {
        return p.zustand() != Zustand.VERFALLEN;
    }

    private static void zaehleEine(int[] zahl, Parzelle p) {
        switch (p.art()) {
            case PARZELLE -> zahl[0]++;
            case WERDER -> zahl[1]++;
            case WOLKE -> zahl[2]++;
            default -> { }
        }
    }
}
