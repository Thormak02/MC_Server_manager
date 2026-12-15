package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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

    /**
     * Besiegte Minibosse [Y47]: je Kampf im Stand SIEG eine Zeile, aber hoechstens
     * {@code chronik.je-tag} je Gegnerart, Welt und Tag (der Tag des Beginns), dazu
     * hoechstens {@code chronik.je-tag-gesamt} je Tag ueber alle Gegner und Welten (0 = ohne
     * diese Grenze) - die fruehesten zuerst. Was schon in der Chronik steht - auch
     * verborgen -, belegt seinen Platz in beiden; ein Kampf ohne Anteil (der Bezwinger wurde
     * geloescht) wird uebergangen und belegt keinen.
     *
     * @param siege       {@link Gegnerablage#siegeSeit}
     * @param anteile     {@link Gegnerablage#anteile}, gefragt nur fuer neue Zeilen
     * @param weltanzeige Weltname (wie in gegner.yml) -> Anzeigename
     */
    public List<Chronikzeile> gegnerSiege(List<Gegnerablage.Kampf> siege,
                                          Function<UUID, List<Gegnertopf.Anteil>> anteile,
                                          Gegnerwerte werte,
                                          Function<String, String> weltanzeige, ZoneId zone) {
        int jeTag = werte.chronik().jeTag();
        int gesamt = werte.chronik().jeTagGesamt();
        if (jeTag <= 0 || siege.isEmpty()) {
            return List.of();
        }
        List<Gegnerablage.Kampf> sortiert = siege.stream()
                .filter(k -> k.stand().istSieg())
                .sorted(Comparator.comparing(Gegnerablage.Kampf::begonnen)
                        .thenComparing(k -> k.id().toString()))
                .toList();
        Map<String, Integer> belegt = new HashMap<>();
        Map<LocalDate, Integer> amTag = new HashMap<>();
        for (Gegnerablage.Kampf k : sortiert) {
            if (!fehlt(Chronikart.GEGNER_SIEG, k.id().toString())) {
                belegt.merge(gruppe(k, zone), 1, Integer::sum);
                amTag.merge(Tagesgrenze.tagVon(k.begonnen(), zone), 1, Integer::sum);
            }
        }
        List<Chronikzeile> neue = new ArrayList<>();
        for (Gegnerablage.Kampf k : sortiert) {
            String bezug = k.id().toString();
            String gruppe = gruppe(k, zone);
            LocalDate tag = Tagesgrenze.tagVon(k.begonnen(), zone);
            if (!fehlt(Chronikart.GEGNER_SIEG, bezug) || belegt.getOrDefault(gruppe, 0) >= jeTag
                    || (gesamt > 0 && amTag.getOrDefault(tag, 0) >= gesamt)) {
                continue;
            }
            UUID bezwinger = bezwinger(anteile.apply(k.id()));
            if (bezwinger == null) {
                continue;
            }
            neue.add(new Chronikzeile(Chronikzeile.KEINE_NUMMER, Chronikart.GEGNER_SIEG, bezug,
                    k.begonnen(), siegname(k, werte, weltanzeige), k.welt(), bezwinger, null,
                    false));
            belegt.merge(gruppe, 1, Integer::sum);
            amTag.merge(tag, 1, Integer::sum);
        }
        return neue;
    }

    /** Wer die meisten Punkte hat; bei Gleichstand die kleinere Kennung - oder null. */
    static UUID bezwinger(List<Gegnertopf.Anteil> anteile) {
        return anteile.stream()
                .max(Comparator.comparingLong(Gegnertopf.Anteil::punkte)
                        .thenComparing(a -> a.spieler().toString(), Comparator.reverseOrder()))
                .map(Gegnertopf.Anteil::spieler).orElse(null);
    }

    /** Der Text der Zeile aus {@code chronik.name}, auf die Spalte gekuerzt. */
    public static String siegname(Gegnerablage.Kampf k, Gegnerwerte werte,
                           Function<String, String> weltanzeige) {
        Gegnerwerte.Art art = werte.arten().get(k.art());
        // [R49 A] Ein Ueberfall ist keine Art unter arten: - er traegt ueberfall.anzeige.
        String gegner = art != null && !art.anzeige().isBlank() ? art.anzeige()
                : k.art().equals(werte.ueberfall().art()) ? werte.ueberfall().anzeige()
                : k.art();
        String welt = weltanzeige.apply(k.welt());
        String text = werte.chronik().name().replace("{gegner}", gegner)
                .replace("{welt}", welt == null || welt.isBlank() ? k.welt() : welt).trim();
        if (text.length() > Chronikzeile.NAME_HOECHSTENS) {
            text = text.substring(0, Chronikzeile.NAME_HOECHSTENS).trim();
        }
        if (Klartext.brauchbar(text, 1, Chronikzeile.NAME_HOECHSTENS)) {
            return text;
        }
        String ersatz = k.art().length() > Chronikzeile.NAME_HOECHSTENS
                ? k.art().substring(0, Chronikzeile.NAME_HOECHSTENS) : k.art();
        return Klartext.brauchbar(ersatz, 1, Chronikzeile.NAME_HOECHSTENS) ? ersatz : "?";
    }

    private static String gruppe(Gegnerablage.Kampf k, ZoneId zone) {
        return k.welt() + "|" + k.art() + "|" + Tagesgrenze.tagVon(k.begonnen(), zone);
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
