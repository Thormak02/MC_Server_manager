package de.freimarken.kern;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die geplanten Bootsrennen - anmelden, abrechnen, erstatten. Dieselbe Bauart wie das
 * {@link Wettbewerbsbuch}, mit denselben zwei Riegeln in der Ablage:
 *
 * <ul>
 *   <li>Die ANMELDUNG sagt {@code false}, wenn der Spieler schon dabei ist. Erst danach wird
 *       abgebucht - zwei Klicks kosten einmal Startgeld.</li>
 *   <li>Die ABRECHNUNG sagt {@code false}, wenn das Rennen schon abgerechnet ist. Ohne sie
 *       zahlte jeder weitere Takt denselben Topf erneut aus.</li>
 * </ul>
 *
 * <p><b>Gerannt wird nicht hier</b>, sondern in der Rennleitung des Plugins: Sie setzt die
 * Boote, zaehlt herunter und merkt sich die Zielreihenfolge. Hier wird nur entschieden, wer
 * wie viel bekommt - und das ohne Bukkit.
 *
 * <p><b>Faellt ein Rennen aus, geht jedes Startgeld zurueck</b>: zu wenige Starter beim
 * Startsignal, niemand im Ziel, oder es lief nie (der Server war beim Startsignal aus). Der
 * Zuschuss wird dann nicht gezahlt. Wer angemeldet war und beim Start fehlt, verliert sein
 * Startgeld an den Topf - so steht es in der Anmeldezeile.
 */
public final class Regattabuch {

    /** Wie eine Tat ausging. */
    public enum Bescheid {

        /** Angemeldet und bezahlt. */
        ANGEMELDET,

        /** Er war schon dabei - nichts geschehen. */
        SCHON_DABEI,

        /** Die Anmeldung ist gerade nicht offen. */
        GESCHLOSSEN,

        /** Alle Liegeplaetze sind vergeben. */
        VOLL,

        /** Das Startgeld reicht nicht. */
        ZU_WENIG_MARK,

        /** Es gibt keine geplanten Rennen (aus, keine Tage oder keine Bootsstrecke). */
        AUS,

        /** Abgerechnet und ausgezahlt. */
        ABGERECHNET,

        /** Ausgefallen - jedes Startgeld ist zurueck. */
        ERSTATTET,

        /** Dieses Rennen war schon abgerechnet - der Riegel hat gehalten. */
        SCHON_ABGERECHNET,

        /** Niemand war angemeldet - nichts zu tun. */
        NIEMAND_DABEI,

        /** Eine Ablage oder die Kasse hat geworfen. */
        GESTOERT,

        /** Ob die Tat gilt, weiss niemand; doppelt kostet oder zahlt es nie. */
        UNGEWISS
    }

    /** Ein Platz mit seinem Preis. */
    public record Gewinner(UUID spieler, int platz, long preis) {

        public Gewinner {
            if (spieler == null || platz < 1 || preis < 0L) {
                throw new IllegalArgumentException("Ein Gewinner braucht Spieler, Platz ab 1"
                        + " und einen Preis ab 0");
            }
        }
    }

    /**
     * Wie eine Tat ausging, mit allem, was die Meldung braucht.
     *
     * @param bescheid   der Ausgang
     * @param regatta    welches Rennen - leer, wenn keines dran ist
     * @param startgeld  was gezahlt wurde oder gekostet haette
     * @param guthaben   was der Spieler hat - fuer die Absage "zu wenig"
     * @param topf       was verteilt oder erstattet wurde
     * @param gewinner   wer was bekam - nur bei der Abrechnung
     * @param erstattet  wer wie viel zurueckbekam, in der Reihenfolge der Anmeldung - nur
     *                   beim Ausfall
     */
    public record Entscheid(Bescheid bescheid, Optional<Rennplan.Regatta> regatta,
                            long startgeld, long guthaben, long topf, List<Gewinner> gewinner,
                            Map<UUID, Long> erstattet) {

        public Entscheid {
            if (bescheid == null || regatta == null) {
                throw new IllegalArgumentException("Ohne Bescheid ist nichts entschieden");
            }
            gewinner = List.copyOf(gewinner);
            erstattet = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(erstattet));
        }

        static Entscheid nur(Bescheid bescheid, Optional<Rennplan.Regatta> regatta) {
            return new Entscheid(bescheid, regatta, 0L, 0L, 0L, List.of(), Map.of());
        }
    }

    private final Rennablage ablage;
    private final Rennverzeichnis verzeichnis;
    private final Rennplan plan;
    private final Kasse kasse;
    private final Zug zug;
    private final Supplier<ZoneId> zone;
    private final Clock uhr;

    /**
     * @param plan die geplanten Rennen - nur beim Start gelesen, wie die Strecken
     * @param zone die eingestellte Zone - beim Gebrauch geholt
     */
    public Regattabuch(Rennablage ablage, Rennverzeichnis verzeichnis, Rennplan plan,
                       Kasse kasse, Zug zug, Supplier<ZoneId> zone, Clock uhr) {
        if (ablage == null || verzeichnis == null || plan == null || kasse == null
                || zug == null || zone == null || uhr == null) {
            throw new IllegalArgumentException("Das Regattabuch braucht Ablage, Verzeichnis,"
                    + " Plan, Kasse, Zug, Zone und Uhr");
        }
        this.ablage = ablage;
        this.verzeichnis = verzeichnis;
        this.plan = plan;
        this.kasse = kasse;
        this.zug = zug;
        this.zone = zone;
        this.uhr = uhr;
    }

    public Rennplan plan() {
        return plan;
    }

    public ZoneId zone() {
        return zone.get();
    }

    /** Die Strecke der Rennen - leer, wenn es sie nicht gibt oder sie keine Bootsstrecke ist. */
    public Optional<Rennstrecke> strecke() {
        Rennstrecke strecke = verzeichnis.mitNamen(plan.strecke());
        if (strecke == null || strecke.art() != Rennstrecke.Art.BOOT) {
            return Optional.empty();
        }
        return Optional.of(strecke);
    }

    /** Ob ueberhaupt Rennen stattfinden. */
    public boolean greift() {
        return plan.greift() && strecke().isPresent();
    }

    /** Wie viele Boote ein Rennen hoechstens hat - so viele Liegeplaetze hat die Strecke. */
    public int plaetze() {
        return strecke().map(strecke -> strecke.boote().size()).orElse(0);
    }

    /** Das Rennen, das gerade dran ist - Anmeldung offen oder unterwegs. */
    public Optional<Rennplan.Regatta> aktuell(Instant jetzt) {
        return greift() ? plan.aktuell(jetzt, zone.get()) : Optional.empty();
    }

    /** Das naechste Rennen, das noch nicht vorbei ist. */
    public Optional<Rennplan.Regatta> naechste(Instant jetzt) {
        return greift() ? plan.naechste(jetzt, zone.get()) : Optional.empty();
    }

    /** Ob dieses Rennen schon abgerechnet ist - wirft mit der Ablage. */
    public boolean abgerechnet(Rennplan.Regatta regatta) {
        return ablage.istAbgerechnet(regatta.schluessel());
    }

    /** Die Anmeldungen eines Rennens, die frueheste zuerst. Wirft mit der Ablage. */
    public List<Rennablage.Anmeldung> anmeldungen(Rennplan.Regatta regatta) {
        return ablage.anmeldungen(regatta.schluessel());
    }

    /**
     * Meldet einen Spieler zum Rennen an, dessen Anmeldung gerade offen ist.
     *
     * <p>Bei {@link Bescheid#ANGEMELDET} ist gezahlt und die Zeile steht; bei jedem anderen
     * Bescheid ist nichts geschehen.
     */
    public Entscheid meldeAn(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es keine Anmeldung");
        }
        Instant jetzt = uhr.instant();
        if (!greift()) {
            return Entscheid.nur(Bescheid.AUS, Optional.empty());
        }
        Optional<Rennplan.Regatta> regatta = aktuell(jetzt)
                .filter(dieses -> dieses.anmeldungOffen(jetzt));
        if (regatta.isEmpty()) {
            return Entscheid.nur(Bescheid.GESCHLOSSEN, naechste(jetzt));
        }
        String lauf = regatta.get().schluessel();
        long startgeld = plan.startgeld();
        try {
            List<Rennablage.Anmeldung> dabei = ablage.anmeldungen(lauf);
            if (dabei.stream().anyMatch(zeile -> zeile.spieler().equals(spieler))) {
                return Entscheid.nur(Bescheid.SCHON_DABEI, regatta);
            }
            if (dabei.size() >= plaetze()) {
                return Entscheid.nur(Bescheid.VOLL, regatta);
            }
            long guthaben = kasse.guthaben(spieler);
            if (guthaben < startgeld) {
                return new Entscheid(Bescheid.ZU_WENIG_MARK, regatta, startgeld, guthaben, 0L,
                        List.of(), Map.of());
            }
        } catch (RuntimeException fehler) {
            return Entscheid.nur(Bescheid.GESTOERT, regatta);
        }
        try {
            return zug.fuehreAus(() -> {
                if (!ablage.meldeAn(lauf, regatta.get().beginn(), spieler, startgeld, jetzt)) {
                    return Entscheid.nur(Bescheid.SCHON_DABEI, regatta);
                }
                if (startgeld > 0L
                        && !kasse.abbuchen(spieler, startgeld, Buchungsgrund.RENNEN_START)) {
                    throw new IllegalStateException("Nicht gedeckt trotz Pruefung");
                }
                return new Entscheid(Bescheid.ANGEMELDET, regatta, startgeld, 0L,
                        topf(ablage.anmeldungen(lauf)), List.of(), Map.of());
            });
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.nur(Bescheid.UNGEWISS, regatta);
        } catch (RuntimeException fehler) {
            return Entscheid.nur(Bescheid.GESTOERT, regatta);
        }
    }

    /** Was im Topf liegt: alle Startgelder plus der Zuschuss - laeuft bei MAX an. */
    long topf(List<Rennablage.Anmeldung> anmeldungen) {
        long summe = plan.zuschuss();
        for (Rennablage.Anmeldung zeile : anmeldungen) {
            if (summe > Long.MAX_VALUE - zeile.eingezahlt()) {
                return Long.MAX_VALUE;
            }
            summe += zeile.eingezahlt();
        }
        return summe;
    }

    /**
     * Rechnet ein gelaufenes Rennen ab - Preise aus dem Topf nach der Zielreihenfolge.
     *
     * <p>Nur wer ANGEMELDET war, bekommt einen Platz; ein Name in der Zielreihenfolge, der
     * nicht in der Ablage steht, wird uebergangen. Ist niemand im Ziel, faellt das Rennen aus
     * ({@link #erstatte}).
     *
     * <p><b>Merken und Auszahlen sind EIN {@link Zug}</b>, und das Merken steht zuerst: Ein
     * zweiter Aufruf zahlt nie.
     *
     * @param zielreihenfolge wer ins Ziel kam, der Erste zuerst
     */
    public Entscheid rechneAb(Rennplan.Regatta regatta, List<UUID> zielreihenfolge) {
        if (regatta == null || zielreihenfolge == null) {
            throw new IllegalArgumentException("Ohne Rennen und Zielreihenfolge gibt es"
                    + " nichts abzurechnen");
        }
        Instant jetzt = uhr.instant();
        String lauf = regatta.schluessel();
        List<Rennablage.Anmeldung> dabei;
        try {
            if (ablage.istAbgerechnet(lauf)) {
                return Entscheid.nur(Bescheid.SCHON_ABGERECHNET, Optional.of(regatta));
            }
            dabei = ablage.anmeldungen(lauf);
        } catch (RuntimeException fehler) {
            return Entscheid.nur(Bescheid.GESTOERT, Optional.of(regatta));
        }
        Set<UUID> angemeldet = new LinkedHashSet<>();
        dabei.forEach(zeile -> angemeldet.add(zeile.spieler()));
        List<UUID> plaetze = new ArrayList<>();
        for (UUID spieler : zielreihenfolge) {
            if (spieler != null && angemeldet.contains(spieler) && !plaetze.contains(spieler)) {
                plaetze.add(spieler);
            }
        }
        if (plaetze.isEmpty()) {
            return erstatte(lauf, Optional.of(regatta));
        }
        // Der Abschlag vor der Verteilung - dieselbe Rechnung wie beim Angelwettbewerb.
        // Die Erstattung eines abgesagten Rennens bleibt voll: Sie rechnet nicht hier.
        long topf = Wettbewerbsregel.nachAbschlag(topf(dabei), plan.abschlagProzent());
        List<Gewinner> gewinner = new ArrayList<>();
        try {
            boolean neu = zug.fuehreAus(() -> {
                if (!ablage.merkeAbgerechnet(lauf, jetzt)) {
                    return false;
                }
                List<Integer> anteile = plan.verteilungProzent();
                for (int platz = 0; platz < plaetze.size(); platz++) {
                    long preis = 0L;
                    if (platz < anteile.size()) {
                        long anteil = anteile.get(platz);
                        // Erst teilen, dann malnehmen - wie beim Angelwettbewerb: Ein
                        // nacktes topf * anteil liefe bei einem grossen Topf ueber.
                        preis = topf / 100L * anteil + topf % 100L * anteil / 100L;
                    }
                    if (preis > 0L) {
                        kasse.gutschreiben(plaetze.get(platz), preis,
                                Buchungsgrund.RENNEN_PREIS);
                    }
                    gewinner.add(new Gewinner(plaetze.get(platz), platz + 1, preis));
                }
                return true;
            });
            if (!neu) {
                return Entscheid.nur(Bescheid.SCHON_ABGERECHNET, Optional.of(regatta));
            }
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.nur(Bescheid.UNGEWISS, Optional.of(regatta));
        } catch (RuntimeException fehler) {
            return Entscheid.nur(Bescheid.GESTOERT, Optional.of(regatta));
        }
        return new Entscheid(Bescheid.ABGERECHNET, Optional.of(regatta), 0L, 0L, topf,
                gewinner, Map.of());
    }

    /**
     * Einer bekam beim Startsignal kein Boot: Seine Anmeldung wird gestrichen und sein
     * Startgeld geht zurueck - in EINEM Zug, das Streichen zuerst. Danach zaehlt er weder
     * zum Topf noch zu den Plaetzen.
     *
     * @return {@link Bescheid#ERSTATTET} mit seinem Betrag; {@link Bescheid#NIEMAND_DABEI},
     *         wenn er nicht (mehr) angemeldet war
     */
    public Entscheid gibZurueck(Rennplan.Regatta regatta, UUID spieler) {
        String lauf = regatta.schluessel();
        try {
            if (ablage.istAbgerechnet(lauf)) {
                return Entscheid.nur(Bescheid.SCHON_ABGERECHNET, Optional.of(regatta));
            }
            Optional<Long> betrag = zug.fuehreAus(() -> {
                Optional<Long> eingezahlt = ablage.streiche(lauf, spieler);
                if (eingezahlt.isPresent() && eingezahlt.get() > 0L) {
                    kasse.gutschreiben(spieler, eingezahlt.get(),
                            Buchungsgrund.RENNEN_ERSTATTET);
                }
                return eingezahlt;
            });
            if (betrag.isEmpty()) {
                return Entscheid.nur(Bescheid.NIEMAND_DABEI, Optional.of(regatta));
            }
            return new Entscheid(Bescheid.ERSTATTET, Optional.of(regatta), 0L, 0L,
                    betrag.get(), List.of(), Map.of(spieler, betrag.get()));
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.nur(Bescheid.UNGEWISS, Optional.of(regatta));
        } catch (RuntimeException fehler) {
            return Entscheid.nur(Bescheid.GESTOERT, Optional.of(regatta));
        }
    }

    /**
     * Ein Rennen faellt aus - jedes Startgeld geht zurueck, der Zuschuss wird nicht gezahlt.
     * Merken und Erstatten sind EIN Zug.
     */
    public Entscheid erstatte(Rennplan.Regatta regatta) {
        return erstatte(regatta.schluessel(), Optional.of(regatta));
    }

    private Entscheid erstatte(String lauf, Optional<Rennplan.Regatta> regatta) {
        Instant jetzt = uhr.instant();
        List<Rennablage.Anmeldung> dabei;
        try {
            if (ablage.istAbgerechnet(lauf)) {
                return Entscheid.nur(Bescheid.SCHON_ABGERECHNET, regatta);
            }
            dabei = ablage.anmeldungen(lauf);
        } catch (RuntimeException fehler) {
            return Entscheid.nur(Bescheid.GESTOERT, regatta);
        }
        if (dabei.isEmpty()) {
            return Entscheid.nur(Bescheid.NIEMAND_DABEI, regatta);
        }
        Map<UUID, Long> erstattet = new LinkedHashMap<>();
        long summe;
        try {
            Long gezahlt = zug.fuehreAus(() -> {
                if (!ablage.merkeAbgerechnet(lauf, jetzt)) {
                    return null;
                }
                long zurueck = 0L;
                for (Rennablage.Anmeldung zeile : dabei) {
                    if (zeile.eingezahlt() > 0L) {
                        kasse.gutschreiben(zeile.spieler(), zeile.eingezahlt(),
                                Buchungsgrund.RENNEN_ERSTATTET);
                        zurueck += zeile.eingezahlt();
                    }
                    erstattet.put(zeile.spieler(), zeile.eingezahlt());
                }
                return zurueck;
            });
            if (gezahlt == null) {
                return Entscheid.nur(Bescheid.SCHON_ABGERECHNET, regatta);
            }
            summe = gezahlt;
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.nur(Bescheid.UNGEWISS, regatta);
        } catch (RuntimeException fehler) {
            return Entscheid.nur(Bescheid.GESTOERT, regatta);
        }
        return new Entscheid(Bescheid.ERSTATTET, regatta, 0L, 0L, summe, List.of(), erstattet);
    }

    /**
     * Die Nachlese: Rennen mit Anmeldungen, die nie abgerechnet wurden und laengst vorbei
     * sind, fallen aus - jedes Startgeld geht zurueck. Das ist der Fall eines Neustarts
     * waehrend der Anmeldung oder des Rennens.
     *
     * @param laufend das Rennen, das die Rennleitung gerade fuehrt - es bleibt unberuehrt
     * @return je ausgefallenem Rennen der Entscheid
     */
    public List<Entscheid> raeumeAuf(Optional<String> laufend) {
        Instant jetzt = uhr.instant();
        // Laenger als das laengste erlaubte Rennen plus eine Gnadenfrist: Was dann noch
        // offen ist, laeuft sicher nicht mehr - auch nicht nach einer Aenderung der Datei.
        Instant vor = jetzt.minus(Duration.ofMinutes(Rennplan.LAENGSTES_RENNEN + 5L));
        List<Entscheid> erledigt = new ArrayList<>();
        for (String lauf : ablage.offeneLaeufe(vor)) {
            if (laufend.isPresent() && laufend.get().equals(lauf)) {
                continue;
            }
            erledigt.add(erstatte(lauf, Optional.empty()));
        }
        return erledigt;
    }
}
