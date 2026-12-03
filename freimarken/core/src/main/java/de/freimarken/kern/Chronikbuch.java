package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Der Abgleich der Chronik: Was steht in den Quellen und noch nicht in ihr?
 *
 * <p>Nur Rechnung. Je Durchgang neu gebaut aus {@link Chronikablage#alle}; was die Methoden
 * zurueckgeben, schreibt der Aufrufer in dieser Reihenfolge mit {@link Chronikablage#merke}.
 */
public final class Chronikbuch {

    /** Jeder neue Lauf kostet eine Abfrage; der Rest kommt beim naechsten Durchgang. */
    static final int LAEUFE_JE_DURCHGANG = 50;

    private final Map<Chronikart, Map<String, Chronikzeile>> bekannte =
            new EnumMap<>(Chronikart.class);

    /** @param alle auch die verborgenen Zeilen */
    public Chronikbuch(List<Chronikzeile> alle) {
        for (Chronikart art : Chronikart.values()) {
            bekannte.put(art, new LinkedHashMap<>());
        }
        for (Chronikzeile zeile : alle) {
            bekannte.get(zeile.art()).put(zeile.bezug(), zeile);
        }
    }

    /**
     * Gegruendete und aufgeloeste Staedte.
     *
     * <p>Als aufgeloest gilt nur, was in DIESER Welt gegruendet wurde und fehlt: Sonst saehe
     * eine umbenannte Welt aus wie das Ende aller Staedte.
     *
     * @param welt     wie in {@link Parzelle#welt}, mit Namensraum
     * @param stehende jede Freistadt dieser Welt, auch die verfallenen
     */
    public List<Chronikzeile> staedte(String welt, List<Parzelle> stehende, Instant jetzt) {
        List<Chronikzeile> neue = new ArrayList<>();
        Set<String> kassen = new HashSet<>();
        for (Parzelle stadt : stehende) {
            String kasse = stadt.kasse().toString();
            kassen.add(kasse);
            if (fehlt(Chronikart.STADT_GEGRUENDET, kasse)) {
                neue.add(Chronikzeile.mitName(Chronikart.STADT_GEGRUENDET, kasse,
                        stadt.erworbenAm(), stadt.name(), welt));
            }
        }
        for (Chronikzeile gruendung : zeilen(Chronikart.STADT_GEGRUENDET)) {
            String kasse = gruendung.bezug();
            if (welt.equals(gruendung.welt()) && !gruendung.verborgen()
                    && !kassen.contains(kasse) && fehlt(Chronikart.STADT_AUFGELOEST, kasse)) {
                neue.add(Chronikzeile.mitName(Chronikart.STADT_AUFGELOEST, kasse, jetzt,
                        gruendung.name(), welt));
            }
        }
        return neue;
    }

    /**
     * Gelaufene Termine - unter dem Tag ihres Beginns.
     *
     * @param beendete {@link Terminablage#beendete}
     */
    public List<Chronikzeile> termine(List<Termin> beendete) {
        List<Chronikzeile> neue = new ArrayList<>();
        for (Termin termin : beendete) {
            String nummer = Long.toString(termin.nummer());
            if (fehlt(Chronikart.TERMIN, nummer)) {
                neue.add(Chronikzeile.mitName(Chronikart.TERMIN, nummer, termin.beginn(),
                        termin.titel(), null));
            }
        }
        return neue;
    }

    /**
     * Sieger und Rekorde des Angelwettbewerbs.
     *
     * @param laeufe  {@link Wettbewerbsablage#abgerechneteLaeufe}
     * @param punkte  {@link Wettbewerbsablage#zeilen}, gefragt nur fuer neue Laeufe
     */
    public List<Chronikzeile> angeln(Set<LocalDate> laeufe,
                                     Function<LocalDate, List<Punktzeile>> punkte, ZoneId zone) {
        long rekord = zeilen(Chronikart.ANGELSIEGER).stream()
                .mapToLong(Chronikzeile::wert).max().orElse(0L);
        List<LocalDate> offene = laeufe.stream()
                .filter(lauf -> fehlt(Chronikart.ANGELSIEGER, lauf.toString()))
                .sorted().limit(LAEUFE_JE_DURCHGANG).toList();
        List<Chronikzeile> neue = new ArrayList<>();
        for (LocalDate lauf : offene) {
            Punktzeile sieger = Wettbewerbsregel.rangliste(punkte.apply(lauf)).getFirst();
            // Der Rekord VOR dem Sieger: Reisst das Schreiben dazwischen ab, gilt der Lauf
            // weiter als offen, und der naechste Durchgang holt beide nach.
            if (rekord > 0L && sieger.punkte() > rekord) {
                neue.add(leistung(Chronikart.ANGELREKORD, sieger, zone));
            }
            neue.add(leistung(Chronikart.ANGELSIEGER, sieger, zone));
            rekord = Math.max(rekord, sieger.punkte());
        }
        return neue;
    }

    /**
     * Die Insel an der Spitze, wenn sie es zum ersten Mal ist.
     *
     * @param rangliste {@link Punktebuch#rangliste}, der erste Platz genuegt
     */
    public List<Chronikzeile> inselspitze(List<Punktebuch.Platz> rangliste, Instant jetzt) {
        if (rangliste.isEmpty() || rangliste.getFirst().punkte() <= 0L) {
            return List.of();
        }
        Punktebuch.Platz erster = rangliste.getFirst();
        Parzelle insel = erster.insel();
        // Mit der Erwerbszeit, weil die Datenbank eine Nummer nach dem Loeschen wieder
        // vergeben kann - in Millisekunden, denn mehr haelt ihre Spalte nicht.
        String bezug = insel.id() + "-" + insel.erworbenAm().toEpochMilli();
        return fehlt(Chronikart.INSELSPITZE, bezug)
                ? List.of(Chronikzeile.mitPerson(Chronikart.INSELSPITZE, bezug, jetzt,
                        insel.eigentuemer(), erster.punkte()))
                : List.of();
    }

    /** Was der Betreiber durchblaettert und entfernen kann - das Neueste zuerst. */
    public List<Chronikzeile> sichtbare() {
        return bekannte.values().stream().flatMap(zeilen -> zeilen.values().stream())
                .filter(zeile -> !zeile.verborgen())
                .sorted(Comparator.comparing(Chronikzeile::am)
                        .thenComparingLong(Chronikzeile::nummer).reversed())
                .toList();
    }

    private static Chronikzeile leistung(Chronikart art, Punktzeile sieger, ZoneId zone) {
        return Chronikzeile.mitPerson(art, sieger.lauf().toString(),
                Tagesgrenze.tagesbeginn(sieger.lauf(), zone), sieger.spieler(), sieger.punkte());
    }

    private boolean fehlt(Chronikart art, String bezug) {
        return !bekannte.get(art).containsKey(bezug);
    }

    private Collection<Chronikzeile> zeilen(Chronikart art) {
        return bekannte.get(art).values();
    }
}
