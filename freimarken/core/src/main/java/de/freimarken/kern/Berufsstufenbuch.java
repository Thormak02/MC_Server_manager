package de.freimarken.kern;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Der Kauf der Berufsstufen [08.12.2026, E2, J1] und die Frage, welchen Lohnzuschlag ein
 * Spieler je Beruf hat. Gekauft wird NUR der Reihe nach, NUR fuer einen gehaltenen
 * GRUNDBERUF; die Spezialisierung erbt die Stufe ihres Grundberufs. Stufe und Abbuchung
 * stehen in EINEM Zug, die Stufe bedingt auf die gelesene - ein Doppelklick zahlt einmal.
 */
public final class Berufsstufenbuch {

    /** Wie lange ein gelesener Stand gilt - wie beim Berufsspeicher. */
    private static final long VERFALL_MS = ZwischenspeicherBerufe.VERFALL.toMillis();
    private static final int HOECHSTZAHL = 1_000;

    /** Was ein Angebot oder ein Kauf ergab. */
    public enum Bescheid {
        GUT, AUS, KEIN_GRUNDBERUF, NICHT_GEHALTEN, HOECHSTE_STUFE, STEUERSCHULD, ZU_WENIG_GELD,
        NEUES_ANGEBOT, VERALTET, UNGEWISS
    }

    /**
     * Ein Angebot: Beruf, die Stufe, die er hat, die naechste (oder {@code null}) und ihr
     * Preis.
     */
    public record Angebot(Bescheid bescheid, String beruf, int bisher,
                          Berufsstufenwerte.Stufe naechste, long preis) {
        public boolean gut() {
            return bescheid == Bescheid.GUT;
        }
    }

    private record Eintrag(Map<String, Integer> stufen, long bis) {
    }

    private final Berufsstufenablage ablage;
    private final Kasse kasse;
    private final Zug zug;
    private final Supplier<Berufsstufenwerte> werte;
    private final Supplier<Instant> uhr;
    private final Map<UUID, Eintrag> speicher = new ConcurrentHashMap<>();

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start [08.12.2026, Gesamtgutachten E3]. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    public Berufsstufenbuch(Berufsstufenablage ablage, Kasse kasse, Zug zug,
                            Supplier<Berufsstufenwerte> werte, Supplier<Instant> uhr) {
        if (ablage == null || kasse == null || zug == null || werte == null || uhr == null) {
            throw new IllegalArgumentException("Ablage, Kasse, Zug, Werte und Uhr sind Pflicht");
        }
        this.ablage = ablage;
        this.kasse = kasse;
        this.zug = zug;
        this.werte = werte;
        this.uhr = uhr;
    }

    public Berufsstufenwerte werte() {
        return werte.get();
    }

    /** Die Stufen eines Spielers je Grundberuf - aus dem Zwischenspeicher (30 s). */
    public Map<String, Integer> stufen(UUID spieler) {
        long jetzt = System.currentTimeMillis();
        Eintrag e = speicher.get(spieler);
        if (e != null && jetzt < e.bis()) {
            return e.stufen();
        }
        if (speicher.size() >= HOECHSTZAHL) {
            speicher.values().removeIf(x -> x.bis() <= jetzt);
        }
        Map<String, Integer> frisch = Map.copyOf(ablage.stufen(spieler));
        speicher.put(spieler, new Eintrag(frisch, jetzt + VERFALL_MS));
        return frisch;
    }

    /** Die Stufe eines Berufs - eine Spezialisierung hat die ihres Grundberufs. */
    public static int stufeVon(Map<String, Integer> stufen, Berufsverzeichnis verzeichnis,
                               String beruf) {
        String grund = verzeichnis == null ? beruf
                : verzeichnis.grundberufVon(beruf).orElse(beruf);
        return stufen.getOrDefault(grund, 0);
    }

    /**
     * Der Lohnzuschlag je gehaltenem Beruf in Prozent - nur Berufe mit Zuschlag ueber 0. Das
     * ist, was {@link Verdienstregel#pfennige} als Stufenteil bekommt.
     */
    public static Map<String, Integer> zuschlaege(Berufsstufenwerte werte,
                                                  Map<String, Integer> stufen,
                                                  Berufsverzeichnis verzeichnis,
                                                  Set<String> berufe) {
        if (stufen.isEmpty()) {
            return Map.of();
        }
        Map<String, Integer> aus = new HashMap<>();
        for (String beruf : berufe) {
            int p = werte.lohnProzent(stufeVon(stufen, verzeichnis, beruf));
            if (p > 0) {
                aus.put(beruf, p);
            }
        }
        return Map.copyOf(aus);
    }

    /** Leert den Zwischenspeicher - nach jedem Kauf, auch einem ungewissen. */
    public void leeren() {
        speicher.clear();
    }

    /**
     * Das Angebot fuer die naechste Stufe dieses Berufs.
     *
     * @param gehalten die Berufe, die der Spieler jetzt AKTIV haelt
     */
    public Angebot biete(UUID spieler, String beruf, Set<String> gehalten,
                         Berufsverzeichnis verzeichnis) {
        Berufsstufenwerte w = werte.get();
        if (!w.an()) {
            return new Angebot(Bescheid.AUS, beruf, 0, null, 0L);
        }
        if (verzeichnis == null || !verzeichnis.istGrundberuf(beruf)) {
            return new Angebot(Bescheid.KEIN_GRUNDBERUF, beruf, 0, null, 0L);
        }
        int bisher = ablage.stufen(spieler).getOrDefault(beruf, 0);
        Berufsstufenwerte.Stufe naechste = w.stufe(bisher + 1);
        if (!gehalten.contains(beruf)) {
            return new Angebot(Bescheid.NICHT_GEHALTEN, beruf, bisher, naechste,
                    naechste == null ? 0L : naechste.preis());
        }
        if (naechste == null) {
            return new Angebot(Bescheid.HOECHSTE_STUFE, beruf, bisher, null, 0L);
        }
        if (steuersperre.bundkaufGesperrt(spieler)) {
            return new Angebot(Bescheid.STEUERSCHULD, beruf, bisher, naechste,
                    naechste.preis());
        }
        if (kasse.guthaben(spieler) < naechste.preis()) {
            return new Angebot(Bescheid.ZU_WENIG_GELD, beruf, bisher, naechste,
                    naechste.preis());
        }
        return new Angebot(Bescheid.GUT, beruf, bisher, naechste, naechste.preis());
    }

    /**
     * Kauft die naechste Stufe zum gemerkten Angebot. Hat sich Preis oder Stufe seither
     * geaendert, kommt das neue Angebot zurueck und nichts ist gebucht.
     */
    public Angebot kaufe(UUID spieler, String beruf, Set<String> gehalten,
                         Berufsverzeichnis verzeichnis, Angebot gemerkt) {
        Angebot jetzt = biete(spieler, beruf, gehalten, verzeichnis);
        if (!jetzt.gut()) {
            return jetzt;
        }
        if (gemerkt == null || !gemerkt.gut() || gemerkt.bisher() != jetzt.bisher()
                || gemerkt.preis() != jetzt.preis() || !beruf.equals(gemerkt.beruf())) {
            return new Angebot(Bescheid.NEUES_ANGEBOT, beruf, jetzt.bisher(), jetzt.naechste(),
                    jetzt.preis());
        }
        try {
            boolean gehoben = zug.fuehreAus(() -> {
                if (!ablage.hebe(spieler, beruf, jetzt.bisher(), uhr.get())) {
                    return false;
                }
                if (jetzt.preis() > 0L && !kasse.abbuchen(spieler, jetzt.preis(),
                        Buchungsgrund.BERUFSSTUFE)) {
                    throw new IllegalStateException("Berufsstufe nicht gedeckt trotz Pruefung: "
                            + spieler);
                }
                return true;
            });
            return gehoben ? jetzt : new Angebot(Bescheid.VERALTET, beruf, jetzt.bisher(),
                    jetzt.naechste(), jetzt.preis());
        } catch (Zug.Ungewiss u) {
            return new Angebot(Bescheid.UNGEWISS, beruf, jetzt.bisher(), jetzt.naechste(),
                    jetzt.preis());
        } finally {
            leeren();
        }
    }
}
