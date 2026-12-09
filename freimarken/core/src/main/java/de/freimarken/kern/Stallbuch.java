package de.freimarken.kern;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Der Stall [08.12.2026, Teil 7 D5, C3] - ein Pferd kaufen, aufwerten, ruesten, benennen.
 * Alles in Mark.
 *
 * <p><b>Riegel in dieser Reihenfolge</b> (Brief C3): Stall an, Eingabe gueltig,
 * Steuerschuld (sperrt jeden Bundkauf), schon ein Pferd / noch keins, Stufe am Ende, dann der
 * Preis gegen das Angebot und das Geld. Jede {@code biete*}-Methode geht dieselben Riegel
 * ohne Geld und nennt den Preis; die Tat bekommt diesen Preis als {@code angebot} zurueck -
 * weicht der Preis ab, kommt {@link Bescheid#NEUES_ANGEBOT} und nichts wird gebucht.
 * {@code angebot -1} heisst ohne Bestaetigung (nur fuer Proben und die Konsole).
 *
 * <p><b>Im Zug</b> wird alles frisch gelesen und noch einmal geprueft; der Stand wird per
 * Vergleich geschrieben ({@link Pferdeablage}), erst dann abgebucht. {@link Zug.Ungewiss}
 * wird {@link Bescheid#UNGEWISS} - vielleicht gebucht, nie "nichts".
 */
public final class Stallbuch {

    public enum Bescheid {
        /** Nur bei {@code biete*}: so viel kostet es. */
        ANGEBOT,
        /** Die Tat ist gebucht. */
        ERLEDIGT,
        AUS, UNGUELTIG, STEUERSCHULD, SCHON_PFERD, KEIN_PFERD, STUFE_MAX,
        /** Der Tierarzt behandelt nur ein verletztes Pferd [C9]. */
        NICHT_VERLETZT,
        /** Ruestung oder Name sind schon genau so. */
        GLEICH,
        NEUES_ANGEBOT, ZU_WENIG_GELD,
        /** Ob die Tat ankam, ist offen - vielleicht gebucht. */
        UNGEWISS
    }

    /** Die Antwort: Bescheid, Preis (soweit bekannt) und der Stand danach (wenn gebucht). */
    public record Antwort(Bescheid bescheid, long preis, Optional<Pferdestand> stand) {

        static Antwort nur(Bescheid bescheid) {
            return new Antwort(bescheid, 0L, Optional.empty());
        }
    }

    /** Was eine Tat aus dem gelesenen Stand macht: ein Fehler ODER Preis und neuer Stand. */
    private record Plan(Bescheid fehler, long preis, Pferdestand alt, Pferdestand neu) {

        static Plan fehler(Bescheid bescheid) {
            return new Plan(bescheid, 0L, null, null);
        }
    }

    @FunctionalInterface
    private interface Planer {
        Plan plane(Pferdewerte werte, Optional<Pferdestand> stand);
    }

    private final Pferdeablage ablage;
    private final Supplier<Pferdewerte> werte;
    private final Kasse kasse;
    private final Zug zug;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    public Stallbuch(Pferdeablage ablage, Supplier<Pferdewerte> werte, Kasse kasse, Zug zug) {
        if (ablage == null || werte == null || kasse == null || zug == null) {
            throw new IllegalArgumentException("Das Stallbuch braucht Ablage, Werte, Kasse"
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

    /** Das Pferd des Spielers. */
    public Optional<Pferdestand> stand(UUID spieler) {
        return ablage.stand(spieler);
    }

    // --- Kaufen ------------------------------------------------------------------------

    public Antwort bieteKauf(UUID spieler, String fell, String abzeichen) {
        return biete(spieler, kaufEingabe(fell, abzeichen),
                kaufPlaner(spieler, fell, abzeichen, Instant.EPOCH));
    }

    public Antwort kaufe(UUID spieler, String fell, String abzeichen, long angebot,
                         Instant jetzt) {
        return fuehre(spieler, angebot, kaufEingabe(fell, abzeichen),
                kaufPlaner(spieler, fell, abzeichen, jetzt), Buchungsgrund.PFERD_KAUF);
    }

    /**
     * Fell und Abzeichen in den Listen [C5]. Die Null-Wache steht VOR contains: Eine
     * List.copyOf-Liste wirft bei contains(null) - ein fehlendes Wort ist UNGUELTIG.
     */
    private static java.util.function.Predicate<Pferdewerte> kaufEingabe(String fell,
                                                                         String abzeichen) {
        return w -> fell != null && abzeichen != null && w.felle().contains(fell)
                && w.abzeichen().contains(abzeichen);
    }

    private static Planer kaufPlaner(UUID spieler, String fell, String abzeichen,
                                     Instant jetzt) {
        return (w, stand) -> stand.isPresent() ? Plan.fehler(Bescheid.SCHON_PFERD)
                : new Plan(null, w.kaufpreis(), null,
                        Pferdestand.neu(spieler, fell, abzeichen, jetzt));
    }

    // --- Aufwerten ---------------------------------------------------------------------

    public Antwort bieteStufe(UUID spieler, Pferdestand.Eigenschaft eigenschaft) {
        return biete(spieler, w -> eigenschaft != null, stufenPlaner(eigenschaft,
                Instant.EPOCH));
    }

    public Antwort stufe(UUID spieler, Pferdestand.Eigenschaft eigenschaft, long angebot,
                         Instant jetzt) {
        return fuehre(spieler, angebot, w -> eigenschaft != null,
                stufenPlaner(eigenschaft, jetzt), Buchungsgrund.PFERD_STUFE);
    }

    private static Planer stufenPlaner(Pferdestand.Eigenschaft eigenschaft, Instant jetzt) {
        return (w, stand) -> {
            if (stand.isEmpty()) {
                return Plan.fehler(Bescheid.KEIN_PFERD);
            }
            int k = stand.get().stufe(eigenschaft) + 1;
            long preis = w.stufenpreis(eigenschaft, k);
            if (preis < 0L) {
                return Plan.fehler(Bescheid.STUFE_MAX);
            }
            return new Plan(null, preis, stand.get(), stand.get().mitStufe(eigenschaft, jetzt));
        };
    }

    // --- Ruestung ----------------------------------------------------------------------

    public Antwort bieteRuestung(UUID spieler, String art) {
        return biete(spieler, w -> w.ruestungspreis(art) >= 0L, ruestungsPlaner(art,
                Instant.EPOCH));
    }

    public Antwort ruestung(UUID spieler, String art, long angebot, Instant jetzt) {
        return fuehre(spieler, angebot, w -> w.ruestungspreis(art) >= 0L,
                ruestungsPlaner(art, jetzt), Buchungsgrund.PFERD_RUESTUNG);
    }

    private static Planer ruestungsPlaner(String art, Instant jetzt) {
        return (w, stand) -> {
            if (stand.isEmpty()) {
                return Plan.fehler(Bescheid.KEIN_PFERD);
            }
            if (art.equals(stand.get().ruestung())) {
                return Plan.fehler(Bescheid.GLEICH);
            }
            return new Plan(null, w.ruestungspreis(art), stand.get(),
                    stand.get().mitRuestung(art, jetzt));
        };
    }

    // --- Name --------------------------------------------------------------------------

    /** Ob ein Pferdename brauchbar ist - dieselbe Regel wie fuer Stadtnamen. */
    public static boolean nameBrauchbar(String roh) {
        return Stadtname.brauchbareLaenge(roh) && Stadtname.brauchbareZeichen(roh);
    }

    public Antwort bieteName(UUID spieler, String roh) {
        return biete(spieler, w -> nameBrauchbar(roh), namensPlaner(roh, Instant.EPOCH));
    }

    public Antwort benenne(UUID spieler, String roh, long angebot, Instant jetzt) {
        return fuehre(spieler, angebot, w -> nameBrauchbar(roh), namensPlaner(roh, jetzt),
                Buchungsgrund.PFERD_NAME);
    }

    private static Planer namensPlaner(String roh, Instant jetzt) {
        return (w, stand) -> {
            if (stand.isEmpty()) {
                return Plan.fehler(Bescheid.KEIN_PFERD);
            }
            String name = Stadtname.genormt(roh);
            if (name.equals(stand.get().name())) {
                return Plan.fehler(Bescheid.GLEICH);
            }
            return new Plan(null, w.namenspreis(stand.get()), stand.get(),
                    stand.get().mitName(name, jetzt));
        };
    }

    // --- Tierarzt [09.12.2026, C9] --------------------------------------------------------

    /**
     * Der Tod in der Welt: gesund -> verletzt, per Vergleich ({@link Pferdeablage#ersetze}).
     * Kein Geld. {@code false}, wenn der Spieler kein Pferd hat, es schon verletzt ist oder
     * ein anderer Zug schneller war.
     */
    public boolean verletze(UUID spieler, Instant jetzt) {
        Optional<Pferdestand> stand = ablage.stand(spieler);
        if (stand.isEmpty() || stand.get().istVerletzt()) {
            return false;
        }
        return ablage.ersetze(stand.get(), stand.get().mitVerletzung(jetzt));
    }

    /** Was der Tierarzt kostet - nur fuer ein verletztes Pferd. Keine Steuersperre. */
    public Antwort bieteTierarzt(UUID spieler) {
        return biete(spieler, w -> true, tierarztPlaner(Instant.EPOCH), false);
    }

    /**
     * Behandelt: verletzt -> gesund per Vergleich, dann {@link Buchungsgrund#PFERD_TIERARZT}
     * im selben Zug. Bei {@link Bescheid#UNGEWISS} wird der Stand FRISCH gelesen und in der
     * Antwort mitgegeben - ist er gesund, kam der Zug an (Stand und Buchung gehen zusammen).
     */
    public Antwort tierarzt(UUID spieler, long angebot, Instant jetzt) {
        Antwort a = fuehre(spieler, angebot, w -> true, tierarztPlaner(jetzt),
                Buchungsgrund.PFERD_TIERARZT, false);
        if (a.bescheid() != Bescheid.UNGEWISS) {
            return a;
        }
        Optional<Pferdestand> frisch;
        try {
            frisch = ablage.stand(spieler);
        } catch (RuntimeException lesen) {
            frisch = Optional.empty();
        }
        return new Antwort(Bescheid.UNGEWISS, a.preis(), frisch);
    }

    private static Planer tierarztPlaner(Instant jetzt) {
        return (w, stand) -> {
            if (stand.isEmpty()) {
                return Plan.fehler(Bescheid.KEIN_PFERD);
            }
            if (!stand.get().istVerletzt()) {
                return Plan.fehler(Bescheid.NICHT_VERLETZT);
            }
            return new Plan(null, w.tierarzt(stand.get()), stand.get(),
                    stand.get().geheilt(jetzt));
        };
    }

    // --- Der gemeinsame Weg ------------------------------------------------------------

    private Antwort biete(UUID spieler, java.util.function.Predicate<Pferdewerte> eingabe,
                          Planer planer) {
        return biete(spieler, eingabe, planer, true);
    }

    private Antwort biete(UUID spieler, java.util.function.Predicate<Pferdewerte> eingabe,
                          Planer planer, boolean steuerSperrt) {
        Pferdewerte w = werte.get();
        Antwort riegel = vorRiegel(spieler, w, eingabe, steuerSperrt);
        if (riegel != null) {
            return riegel;
        }
        Plan plan = planer.plane(w, ablage.stand(spieler));
        if (plan.fehler() != null) {
            return Antwort.nur(plan.fehler());
        }
        return new Antwort(Bescheid.ANGEBOT, plan.preis(), Optional.empty());
    }

    private Antwort vorRiegel(UUID spieler, Pferdewerte w,
                              java.util.function.Predicate<Pferdewerte> eingabe,
                              boolean steuerSperrt) {
        if (!w.an()) {
            return Antwort.nur(Bescheid.AUS);
        }
        if (!eingabe.test(w)) {
            return Antwort.nur(Bescheid.UNGUELTIG);
        }
        if (steuerSperrt && steuersperre.bundkaufGesperrt(spieler)) {
            return Antwort.nur(Bescheid.STEUERSCHULD);
        }
        return null;
    }

    private Antwort fuehre(UUID spieler, long angebot,
                           java.util.function.Predicate<Pferdewerte> eingabe, Planer planer,
                           Buchungsgrund grund) {
        return fuehre(spieler, angebot, eingabe, planer, grund, true);
    }

    private Antwort fuehre(UUID spieler, long angebot,
                           java.util.function.Predicate<Pferdewerte> eingabe, Planer planer,
                           Buchungsgrund grund, boolean steuerSperrt) {
        Pferdewerte w = werte.get();
        Antwort riegel = vorRiegel(spieler, w, eingabe, steuerSperrt);
        if (riegel != null) {
            return riegel;
        }
        Plan vorab = planer.plane(w, ablage.stand(spieler));
        Antwort pruefung = pruefe(spieler, vorab, angebot);
        if (pruefung != null) {
            return pruefung;
        }
        try {
            return zug.fuehreAus(() -> {
                // Im Zug gegen die FRISCH gelesenen Werte [C5]: Ein Neuladen zwischen der
                // Pruefung oben und hier gilt - ein gestrichenes Fell ist dann UNGUELTIG.
                Pferdewerte frisch = werte.get();
                if (!frisch.an()) {
                    return Antwort.nur(Bescheid.AUS);
                }
                if (!eingabe.test(frisch)) {
                    return Antwort.nur(Bescheid.UNGUELTIG);
                }
                Plan plan = planer.plane(frisch, ablage.stand(spieler));
                Antwort nochmal = pruefe(spieler, plan, angebot >= 0L ? angebot : vorab.preis());
                if (nochmal != null) {
                    return nochmal;
                }
                boolean geschrieben = plan.alt() == null ? ablage.lege(plan.neu())
                        : ablage.ersetze(plan.alt(), plan.neu());
                if (!geschrieben) {
                    // Ein anderer Zug war schneller: nichts geschrieben, nichts gebucht.
                    return new Antwort(Bescheid.NEUES_ANGEBOT, plan.preis(), Optional.empty());
                }
                if (plan.preis() > 0L && !kasse.abbuchen(spieler, plan.preis(), grund)) {
                    // Wirft, damit der Zug den Stand zuruecknimmt.
                    throw new IllegalStateException("Stall nicht gedeckt trotz Pruefung: "
                            + spieler);
                }
                return new Antwort(Bescheid.ERLEDIGT, plan.preis(), Optional.of(plan.neu()));
            });
        } catch (Zug.Ungewiss ungewiss) {
            return new Antwort(Bescheid.UNGEWISS, vorab.preis(), Optional.empty());
        }
    }

    /** Plan-Fehler, Preis gegen Angebot, Geld - {@code null} heisst alles gut. */
    private Antwort pruefe(UUID spieler, Plan plan, long angebot) {
        if (plan.fehler() != null) {
            return Antwort.nur(plan.fehler());
        }
        if (angebot >= 0L && plan.preis() != angebot) {
            return new Antwort(Bescheid.NEUES_ANGEBOT, plan.preis(), Optional.empty());
        }
        if (kasse.guthaben(spieler) < plan.preis()) {
            return new Antwort(Bescheid.ZU_WENIG_GELD, plan.preis(), Optional.empty());
        }
        return null;
    }
}
