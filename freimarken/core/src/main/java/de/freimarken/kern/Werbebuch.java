package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Die Marktwerbung [07.12.2026, C4]: Hervorhebung eines eigenen Kistenshops in {@code /markt}
 * (je Tag) und eine Zeile am Aushang im Kontor (je Woche). Vorkasse: EINE Buchung
 * ({@link Buchungsgrund#WERBUNG}) je Bestellung oder Verlaengerung, ueber Anzahl mal Preis,
 * im selben Zug wie die Zeile. Keine Erstattung beim Ablauf; abgelaufene Zeilen zeigt niemand
 * mehr, der Ablauf-Lauf ({@link #raeumeAb}) loescht sie spaeter nur.
 *
 * <p>Fragen und Bestaetigen sind zwei Schritte: {@code biete*} nennt den Preis ohne zu buchen,
 * die Bestaetigung bringt ihn wieder mit. Hat er sich inzwischen geaendert, kommt
 * {@link Bescheid#NEUES_ANGEBOT} und nichts wird gebucht.
 *
 * <p>Ohne Mitgliedsrabatt und ohne Rangvorteil (Mojang-Regel, Entwurf 1.6).
 */
public final class Werbebuch {

    public static final String MARKT = "markt";
    public static final String AUSHANG = "aushang";
    /** So lange bleiben abgelaufene Zeilen stehen, bevor der Ablauf-Lauf sie loescht. */
    public static final Duration AUFBEWAHRUNG = Duration.ofDays(30);

    /** Was herauskam. */
    public enum Bescheid {
        GUT, AUS, UNGUELTIGE_DAUER, NICHT_DEIN_SHOP, TAFEL_VOLL, OHNE_TEXT, ZU_LANG,
        FALSCHE_ZEICHEN, KEINE_WERBUNG, NEUES_ANGEBOT, STEUERSCHULD, ZU_WENIG_GELD, VERALTET, UNGEWISS,
        /** Der Spieler hat schon {@code aushang.je-spieler} laufende Aushangzeilen. */
        ZU_VIELE
    }

    /**
     * @param preis    der Preis (GUT, NEUES_ANGEBOT, ZU_WENIG_GELD)
     * @param bis      das neue Ende; bei TAFEL_VOLL der naechste freie Platz
     * @param werbung  die betroffene Zeile, sonst {@code null}
     */
    public record Ergebnis(Bescheid bescheid, long preis, Instant bis, Werbung werbung) {
        static Ergebnis nur(Bescheid b) {
            return new Ergebnis(b, 0L, null, null);
        }
    }

    /** Eine Schildstelle - der Kistenshop, der hervorgehoben wird. */
    public record Stelle(String welt, int x, int y, int z) {
    }

    private final Werbeablage ablage;
    private final Kasse kasse;
    private final Zug zug;
    private final Supplier<Werbewerte> werte;
    private final Supplier<Instant> uhr;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start [08.12.2026, Gesamtgutachten E3]. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    public Werbebuch(Werbeablage ablage, Kasse kasse, Zug zug, Supplier<Werbewerte> werte,
                     Supplier<Instant> uhr) {
        this.ablage = ablage;
        this.kasse = kasse;
        this.zug = zug;
        this.werte = werte;
        this.uhr = uhr;
    }

    public Werbewerte werte() {
        return werte.get();
    }

    // --- Hervorhebung in /markt ----------------------------------------------------------

    /**
     * Nennt den Preis fuer {@code tage} Tage Hervorhebung - ohne zu buchen. Laeuft fuer den
     * Shop schon eine eigene Werbung, ist es eine Verlaengerung (ab ihrem Ende gerechnet).
     *
     * @param eigener ob der Spieler den Shop besitzt - die Naht fragt die Shopablage
     */
    public Ergebnis bieteMarkt(UUID spieler, Stelle shop, boolean eigener, int tage) {
        Werbewerte w = werte.get();
        if (!w.an()) {
            return Ergebnis.nur(Bescheid.AUS);
        }
        // Schon beim Fragen [08.12.2026, F3]; das Buchen fragt hier erneut, weil es zuerst
        // dieses Angebot neu rechnet.
        if (steuersperre.bundkaufGesperrt(spieler)) {
            return Ergebnis.nur(Bescheid.STEUERSCHULD);
        }
        if (!eigener) {
            return Ergebnis.nur(Bescheid.NICHT_DEIN_SHOP);
        }
        Werbung laufend = laufendeAn(spieler, shop);
        Instant jetzt = uhr.get();
        Instant ab = laufend == null ? jetzt : laufend.bis();
        Instant bis = ab.plus(Duration.ofDays(tage));
        if (tage < 1 || bis.isAfter(jetzt.plus(Duration.ofDays(w.marktTage())))) {
            return Ergebnis.nur(Bescheid.UNGUELTIGE_DAUER);
        }
        return new Ergebnis(Bescheid.GUT, Math.multiplyExact(w.marktJeTag(), (long) tage), bis,
                laufend);
    }

    /** Bucht die Hervorhebung - genau EINE Buchung, im Zug mit der Zeile. */
    public Ergebnis werbeMarkt(UUID spieler, Stelle shop, boolean eigener, int tage,
                               long angebot) {
        Ergebnis frage = bieteMarkt(spieler, shop, eigener, tage);
        if (frage.bescheid() != Bescheid.GUT) {
            return frage;
        }
        Werbung neu = new Werbung(0L, MARKT, spieler, shop.welt(), shop.x(), shop.y(),
                shop.z(), null, uhr.get(), frage.bis(), frage.preis(), null);
        return bezahle(spieler, frage, angebot, neu);
    }

    /**
     * Die Haendler-Tipps fuer {@code /markt}: hoechstens {@code markt-zeilen}; bei mehr
     * wechselnd - je Minute rueckt das Fenster um eine Zeile weiter (deterministisch aus der
     * Uhr).
     *
     * <p>ERST filtern, DANN rotieren: {@code steht} sagt, ob der beworbene Shop noch steht
     * und dem gehoert, der bezahlt hat. Laege das Fenster ueber der ungefilterten Liste,
     * belegte eine tote Zeile einen Platz, und eine lebende bezahlte wartete dahinter.
     *
     * @param steht die Regel der Naht (Shop am Schild, Besitzer = Zahler, kein Bundstand)
     */
    public List<Werbung> tipps(Predicate<Werbung> steht) {
        Instant jetzt = uhr.get();
        List<Werbung> alle = ablage.laufende(MARKT, jetzt).stream().filter(steht).toList();
        int zeilen = Math.max(0, werte.get().marktZeilen());
        if (alle.size() <= zeilen) {
            return alle;
        }
        int start = (int) Math.floorMod(jetzt.getEpochSecond() / 60L, (long) alle.size());
        List<Werbung> l = new ArrayList<>(zeilen);
        for (int i = 0; i < zeilen; i++) {
            l.add(alle.get((start + i) % alle.size()));
        }
        return List.copyOf(l);
    }

    // --- Aushang im Kontor ---------------------------------------------------------------

    /** Der Aushangtext, wie er stehen wuerde - Regel wie bei der Gravur. */
    public static String genormt(String roh) {
        return Gravurbuch.genormt(roh);
    }

    /**
     * Nennt den Preis fuer eine Aushangzeile - ohne zu buchen. Der Text ist genormt und auf
     * Laenge und aufgezaehlte Zeichen geprueft: keine spitze Klammer, also kein Farbtag.
     */
    public Ergebnis bieteAushang(UUID spieler, String text, int wochen) {
        Werbewerte w = werte.get();
        if (!w.an()) {
            return Ergebnis.nur(Bescheid.AUS);
        }
        // Schon beim Fragen [08.12.2026, F3]; das Buchen fragt hier erneut, weil es zuerst
        // dieses Angebot neu rechnet.
        if (steuersperre.bundkaufGesperrt(spieler)) {
            return Ergebnis.nur(Bescheid.STEUERSCHULD);
        }
        switch (Gravurbuch.pruefeText(text, w.textlaenge())) {
            case OHNE_TEXT:
                return Ergebnis.nur(Bescheid.OHNE_TEXT);
            case ZU_LANG:
                return Ergebnis.nur(Bescheid.ZU_LANG);
            case GUT:
                break;
            default:
                return Ergebnis.nur(Bescheid.FALSCHE_ZEICHEN);
        }
        if (wochen < 1 || wochen > w.aushangWochen()) {
            return Ergebnis.nur(Bescheid.UNGUELTIGE_DAUER);
        }
        Instant jetzt = uhr.get();
        List<Werbung> stehen = ablage.laufende(AUSHANG, jetzt);
        // Der Deckel je Spieler VOR der vollen Tafel: Wer schon genug haengen hat, wartet
        // nicht auf einen freien Platz, er bekommt keinen. Verlaengern zaehlt nicht mit.
        if (w.aushangJeSpieler() > 0 && stehen.stream()
                .filter(x -> x.spieler().equals(spieler)).count() >= w.aushangJeSpieler()) {
            return Ergebnis.nur(Bescheid.ZU_VIELE);
        }
        if (stehen.size() >= w.aushangZeilen()) {
            Instant frei = stehen.stream().map(Werbung::bis).min(Comparator.naturalOrder())
                    .orElse(jetzt);
            return new Ergebnis(Bescheid.TAFEL_VOLL, 0L, frei, null);
        }
        return new Ergebnis(Bescheid.GUT, Math.multiplyExact(w.aushangJeWoche(), (long) wochen),
                jetzt.plus(Duration.ofDays(7L * wochen)), null);
    }

    /** Haengt die Zeile aus - genau EINE Buchung, im Zug mit der Zeile. */
    public Ergebnis haengeAus(UUID spieler, String text, int wochen, long angebot) {
        Ergebnis frage = bieteAushang(spieler, text, wochen);
        if (frage.bescheid() != Bescheid.GUT) {
            return frage;
        }
        Werbung neu = new Werbung(0L, AUSHANG, spieler, null, 0, 0, 0, text, uhr.get(),
                frage.bis(), frage.preis(), null);
        return bezahle(spieler, frage, angebot, neu);
    }

    /** Nennt den Preis, eine eigene laufende Aushangzeile um {@code wochen} zu verlaengern. */
    public Ergebnis bieteVerlaengern(UUID spieler, long id, int wochen) {
        Werbewerte w = werte.get();
        if (!w.an()) {
            return Ergebnis.nur(Bescheid.AUS);
        }
        // Schon beim Fragen [08.12.2026, F3]; das Buchen fragt hier erneut, weil es zuerst
        // dieses Angebot neu rechnet.
        if (steuersperre.bundkaufGesperrt(spieler)) {
            return Ergebnis.nur(Bescheid.STEUERSCHULD);
        }
        Instant jetzt = uhr.get();
        Werbung alt = ablage.laufende(AUSHANG, jetzt).stream()
                .filter(x -> x.id() == id && x.spieler().equals(spieler)).findFirst()
                .orElse(null);
        if (alt == null) {
            return Ergebnis.nur(Bescheid.KEINE_WERBUNG);
        }
        Instant bis = alt.bis().plus(Duration.ofDays(7L * wochen));
        if (wochen < 1 || bis.isAfter(jetzt.plus(Duration.ofDays(7L * w.aushangWochen())))) {
            return Ergebnis.nur(Bescheid.UNGUELTIGE_DAUER);
        }
        return new Ergebnis(Bescheid.GUT, Math.multiplyExact(w.aushangJeWoche(), (long) wochen),
                bis, alt);
    }

    /** Verlaengert die Aushangzeile - genau EINE Buchung. */
    public Ergebnis verlaengere(UUID spieler, long id, int wochen, long angebot) {
        Ergebnis frage = bieteVerlaengern(spieler, id, wochen);
        if (frage.bescheid() != Bescheid.GUT) {
            return frage;
        }
        return bezahle(spieler, frage, angebot, null);
    }

    /** Die laufenden Werbungen eines Spielers - Hervorhebungen zuerst, dann der Aushang. */
    public List<Werbung> eigene(UUID spieler) {
        Instant jetzt = uhr.get();
        List<Werbung> l = new ArrayList<>();
        for (String art : List.of(MARKT, AUSHANG)) {
            for (Werbung w : ablage.laufende(art, jetzt)) {
                if (w.spieler().equals(spieler)) {
                    l.add(w);
                }
            }
        }
        return List.copyOf(l);
    }

    /** Die Zeilen am Aushang, aelteste zuerst - hoechstens {@code aushang-zeilen}. */
    public List<Werbung> aushang() {
        List<Werbung> alle = ablage.laufende(AUSHANG, uhr.get());
        int zeilen = Math.max(0, werte.get().aushangZeilen());
        return alle.size() <= zeilen ? alle : List.copyOf(alle.subList(0, zeilen));
    }

    /**
     * Entfernt eine anstoessige AUSHANGZEILE (Team) - keine Erstattung: Regelverstoss. Eine
     * Markt-Hervorhebung traegt keinen Text und ist hierueber nicht abnehmbar: Die Ablage
     * fragt die Art in derselben Bedingung.
     */
    public boolean entferne(long id, UUID team) {
        if (team == null) {
            throw new IllegalArgumentException("Entfernen nennt immer das Teammitglied");
        }
        return ablage.entferne(id, AUSHANG, team);
    }

    /** Der Ablauf-Lauf: loescht Zeilen, die laenger als {@link #AUFBEWAHRUNG} abgelaufen sind. */
    public int raeumeAb() {
        return ablage.raeumeAb(uhr.get().minus(AUFBEWAHRUNG));
    }

    // --- Die Buchung ---------------------------------------------------------------------

    private Werbung laufendeAn(UUID spieler, Stelle shop) {
        for (Werbung w : ablage.laufende(MARKT, uhr.get())) {
            if (w.spieler().equals(spieler) && w.an(shop.welt(), shop.x(), shop.y(), shop.z())) {
                return w;
            }
        }
        return null;
    }

    /**
     * Zeile und Buchung in EINEM Zug: Verlaengerung (bedingt auf das gelesene Ende) oder neue
     * Zeile, dann genau eine Abbuchung. Geld wird vorher geprueft; fehlt es im Zug doch, wirft
     * er und nichts bleibt stehen.
     */
    private Ergebnis bezahle(UUID spieler, Ergebnis frage, long angebot, Werbung neu) {
        if (frage.preis() != angebot) {
            return new Ergebnis(Bescheid.NEUES_ANGEBOT, frage.preis(), frage.bis(),
                    frage.werbung());
        }
        if (kasse.guthaben(spieler) < frage.preis()) {
            return new Ergebnis(Bescheid.ZU_WENIG_GELD, frage.preis(), frage.bis(),
                    frage.werbung());
        }
        Werbung alt = frage.werbung();
        try {
            Werbung ergebnis = zug.fuehreAus(() -> {
                Werbung w;
                if (alt != null) {
                    if (!ablage.verlaengere(alt, frage.bis(),
                            Math.addExact(alt.bezahlt(), frage.preis()))) {
                        return null;
                    }
                    w = alt;
                } else {
                    w = ablage.lege(neu);
                }
                if (frage.preis() > 0L
                        && !kasse.abbuchen(spieler, frage.preis(), Buchungsgrund.WERBUNG)) {
                    throw new IllegalStateException("Werbung nicht gedeckt trotz Pruefung: "
                            + spieler);
                }
                return w;
            });
            if (ergebnis == null) {
                return new Ergebnis(Bescheid.VERALTET, 0L, null, alt);
            }
            return new Ergebnis(Bescheid.GUT, frage.preis(), frage.bis(), ergebnis);
        } catch (Zug.Ungewiss u) {
            return new Ergebnis(Bescheid.UNGEWISS, frage.preis(), frage.bis(), alt);
        }
    }
}
