package de.freimarken.kern;

import de.freimarken.kern.Gegnerwerte.Anteilwerte;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DER FESTE TOPF JE SIEG [12.12.2026, Q45, Entscheidung 3]: ein Betrag, nach Beitrag
 * geteilt. Ein Zweitkonto oder ein zehnter Mitlaeufer bringt KEIN Geld in die Welt, er
 * verschiebt nur Anteile.
 *
 * <p>Punkte je Teilnehmer: {@code schaden*gs + heilung*gh + abgewehrt*ga}, dazu die
 * Anwesenheit (gedeckelt: nur Dabeistehen bringt hoechstens {@code h} Prozent), Jaeger mal
 * {@code jaeger-faktor-prozent}. Konten einer Adressgruppe zaehlen als EIN Teilnehmer (die
 * Auszahlung geht an das Konto mit den meisten eigenen Punkten). Wer unter
 * {@code mindest-prozent} liegt, faellt heraus; der Rest wird auf 100 % hochgerechnet. Mark
 * sind ganze Mark, der Rundungsrest geht an den groessten Anteil: die Summe ist GENAU der
 * Topf. Kommt weniger als {@code spieler-schaden-mindest-prozent} des Schadens von
 * Spielern (Lava, Leere, Golem, Haustier), zahlt der Topf nichts. Brandschaden zaehlt
 * fuer den Spieler, der zuletzt selbst traf, innerhalb einer Frist [G48, {@link #brandVon}].
 */
public final class Gegnertopf {

    private Gegnertopf() {
    }

    /**
     * Ein Beitrag zum Kampf. Schaden von Haustieren und Golems steht NICHT hier - er zaehlt
     * nur in {@code schadenGesamt}. Brandschaden steht beim letzten eigenen Schlag in der
     * Frist ({@link #brandVon}) [G48].
     *
     * @param gruppe die Adressgruppe (sonst die Kennung selbst als Text)
     */
    public record Beitrag(UUID spieler, String gruppe, double schaden, double heilung,
                          double abgewehrt, int anwesendMinuten, boolean jaeger) {
    }

    /** Ein Anteil: Punkte der Gruppe, Promille vom Topf, ganze Mark. */
    public record Anteil(UUID spieler, long punkte, int promille, long mark) {
    }

    /** Die Teilung: Anteile (je Gruppe einer) und ob der Topf verfiel. */
    public record Teilung(List<Anteil> anteile, boolean verfallen) {
        public Teilung {
            anteile = List.copyOf(anteile);
        }

        public long summe() {
            return anteile.stream().mapToLong(Anteil::mark).sum();
        }
    }

    /**
     * Die Adressgruppen der Teilnehmer [Q45 G4]: Wer mit wem eine Adresse teilt (aus der
     * Zweitkonten-Erkennung), wird zu EINER Gruppe zusammengefasst - auch ueber eine Kette
     * (A teilt mit B, B mit C). Nur Teilnehmer zaehlen; der Gruppenname ist die kleinste
     * Kennung der Gruppe als Text. Wer unbekannt ist (Abfrage fehlt), ist seine eigene Gruppe.
     *
     * @param teilen je Teilnehmer die ANDEREN Konten mit gemeinsamer Adresse
     */
    public static Map<UUID, String> gruppen(java.util.Collection<UUID> teilnehmer,
                                            Map<UUID, java.util.Set<UUID>> teilen) {
        Map<UUID, UUID> vater = new LinkedHashMap<>();
        for (UUID u : teilnehmer) {
            vater.put(u, u);
        }
        for (UUID u : teilnehmer) {
            for (UUID v : teilen.getOrDefault(u, java.util.Set.of())) {
                if (vater.containsKey(v)) {
                    UUID a = wurzel(vater, u);
                    UUID b = wurzel(vater, v);
                    if (!a.equals(b)) {
                        if (a.toString().compareTo(b.toString()) < 0) {
                            vater.put(b, a);
                        } else {
                            vater.put(a, b);
                        }
                    }
                }
            }
        }
        Map<UUID, String> aus = new LinkedHashMap<>();
        for (UUID u : teilnehmer) {
            aus.put(u, wurzel(vater, u).toString());
        }
        return aus;
    }

    private static UUID wurzel(Map<UUID, UUID> vater, UUID u) {
        UUID w = u;
        while (!vater.get(w).equals(w)) {
            w = vater.get(w);
        }
        return w;
    }

    /**
     * Teilt den Topf.
     *
     * @param schadenGesamt aller Schaden am Boss, auch der von Lava, Leere und Begleitern
     */
    public static Teilung teile(List<Beitrag> beitraege, double schadenGesamt, long topf,
                                Anteilwerte w) {
        double spielerSchaden = beitraege.stream().mapToDouble(Beitrag::schaden).sum();
        boolean verfallen = schadenGesamt > 0.0
                && spielerSchaden * 100.0 < schadenGesamt * w.spielerSchadenMindestProzent();
        // Taetige Punkte je Spieler.
        Map<UUID, Long> taetig = new LinkedHashMap<>();
        long summeTaetig = 0L;
        for (Beitrag b : beitraege) {
            long p = Math.round(Math.max(0.0, b.schaden()) * w.gewichtSchaden()
                    + Math.max(0.0, b.heilung()) * w.gewichtHeilung()
                    + Math.max(0.0, b.abgewehrt()) * w.gewichtAbgewehrt());
            taetig.merge(b.spieler(), p, Long::sum);
            summeTaetig += p;
        }
        // Anwesenheit, gedeckelt: Wer NUR dabeistand, kommt auf hoechstens h Prozent.
        int h = w.anwesenheitHoechstensProzent();
        long nenner = Math.max(1, 100 - h);
        long deckel = h <= 0 ? 0L : (summeTaetig * h + nenner - 1L) / nenner;
        Map<UUID, Long> eigene = new LinkedHashMap<>();
        Map<UUID, String> gruppeVon = new LinkedHashMap<>();
        Map<UUID, Boolean> jaegerVon = new LinkedHashMap<>();
        for (Beitrag b : beitraege) {
            long anwesend = Math.min(deckel, (long) Math.max(0, b.anwesendMinuten())
                    * w.anwesenheitJeMinute());
            long p = taetig.getOrDefault(b.spieler(), 0L);
            eigene.merge(b.spieler(), p + anwesend, (alt, neu) -> alt + anwesend);
            gruppeVon.put(b.spieler(), b.gruppe() == null ? b.spieler().toString() : b.gruppe());
            jaegerVon.merge(b.spieler(), b.jaeger(), Boolean::logicalOr);
        }
        for (Map.Entry<UUID, Long> e : eigene.entrySet()) {
            if (jaegerVon.getOrDefault(e.getKey(), false)) {
                e.setValue(e.getValue() * w.jaegerFaktorProzent() / 100L);
            }
        }
        // Gruppen: Punkte zusammen, Empfaenger = das Konto mit den meisten eigenen Punkten.
        Map<String, Long> gruppenPunkte = new LinkedHashMap<>();
        Map<String, UUID> empfaenger = new LinkedHashMap<>();
        for (Map.Entry<UUID, Long> e : eigene.entrySet()) {
            String g = gruppeVon.get(e.getKey());
            gruppenPunkte.merge(g, e.getValue(), Long::sum);
            UUID bisher = empfaenger.get(g);
            if (bisher == null || eigene.get(bisher) < e.getValue()) {
                empfaenger.put(g, e.getKey());
            }
        }
        long gesamt = gruppenPunkte.values().stream().mapToLong(Long::longValue).sum();
        if (gesamt <= 0L) {
            return new Teilung(List.of(), verfallen);
        }
        // Mindestanteil: darunter faellt die Gruppe heraus, der Rest wird hochgerechnet.
        Map<String, Long> drin = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : gruppenPunkte.entrySet()) {
            if (e.getValue() * 100L >= gesamt * w.mindestProzent() && e.getValue() > 0L) {
                drin.put(e.getKey(), e.getValue());
            }
        }
        long summe = drin.values().stream().mapToLong(Long::longValue).sum();
        if (summe <= 0L) {
            return new Teilung(List.of(), verfallen);
        }
        long zuTeilen = verfallen ? 0L : Math.max(0L, topf);
        List<Anteil> anteile = new ArrayList<>();
        long verteilt = 0L;
        for (Map.Entry<String, Long> e : drin.entrySet()) {
            long mark = zuTeilen * e.getValue() / summe;
            int promille = (int) (e.getValue() * 1000L / summe);
            anteile.add(new Anteil(empfaenger.get(e.getKey()), e.getValue(), promille, mark));
            verteilt += mark;
        }
        long rest = zuTeilen - verteilt;
        if (rest > 0L) {
            Anteil groesster = anteile.stream()
                    .max(Comparator.comparingLong(Anteil::punkte)).orElseThrow();
            int i = anteile.indexOf(groesster);
            anteile.set(i, new Anteil(groesster.spieler(), groesster.punkte(),
                    groesster.promille(), groesster.mark() + rest));
        }
        return new Teilung(anteile, verfallen);
    }

    /**
     * IST DAS EIN EIGENER SCHLAG [G48]? Nur ein Treffer, der Schaden macht und dessen
     * Ursache in {@code anteil.schlag-ursachen} steht (ab Werk Nahkampf, Rundumschlag,
     * eigenes Geschoss). Dornen-Rueckschaden (thorns) ist Einstecken, ein Schneeball, Ei
     * oder eine Enderperle ohne Schaden kein Schlag - beide uebernaehmen sonst den Brand
     * eines anderen. Nur ein eigener Schlag setzt den Vermerk fuer {@link #brandVon}.
     *
     * @param ursache die Ursache klein (wie {@code immun:})
     * @param schaden der Schaden nach allen Entscheidungen
     */
    public static boolean eigenerSchlag(String ursache, double schaden, Anteilwerte w) {
        return schaden > 0.0 && ursache != null && w.schlagUrsachen().contains(ursache);
    }

    /**
     * WEM GEHOERT DIESER BRANDSCHADEN [13.12.2026, G48, Nutzerentscheid]? Schaden einer
     * Ursache aus {@code anteil.brand-ursachen} (ab Werk nur fire_tick, das Nachbrennen)
     * zaehlt fuer den Spieler, der den Boss ZULETZT SELBST getroffen hat
     * ({@link #eigenerSchlag}) - wenn das hoechstens {@code brand-frist-sekunden} her ist.
     * Sonst fuer niemanden ({@code null}): Feuerblock (fire), Lava, Blitz, Sonne, Umgebung
     * zaehlen wie vor G48 nur in {@code schadenGesamt}. Der Schaden wird nie geteilt und nie
     * verdoppelt - genau EIN Spieler oder keiner; bei gleicher Zeit der zuerst eingetragene.
     *
     * @param ursache        die Ursache klein (wie {@code immun:})
     * @param letzteSchlaege je Spieler die Uhrzeit (ms) seines letzten EIGENEN Schlags -
     *                       nur Spieler, die selbst trafen (nicht: eingesteckt, geheilt)
     * @param nunMs          die Uhr der Wache
     */
    public static UUID brandVon(String ursache, Map<UUID, Long> letzteSchlaege, long nunMs,
                                Anteilwerte w) {
        if (ursache == null || w.brandFristSekunden() <= 0
                || !w.brandUrsachen().contains(ursache)) {
            return null;
        }
        long frist = w.brandFristSekunden() * 1000L;
        UUID wer = null;
        long zuletzt = 0L;
        for (Map.Entry<UUID, Long> e : letzteSchlaege.entrySet()) {
            Long ms = e.getValue();
            if (e.getKey() == null || ms == null || nunMs - ms > frist) {
                continue;
            }
            if (wer == null || ms > zuletzt) {
                wer = e.getKey();
                zuletzt = ms;
            }
        }
        return wer;
    }
}
