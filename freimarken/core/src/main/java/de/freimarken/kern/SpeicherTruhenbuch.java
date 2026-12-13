package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Das Truhenbuch im Arbeitsspeicher - fuer den Betrieb ohne Datenbank und fuer Proben. */
public final class SpeicherTruhenbuch implements Truhenbuchablage {

    private final List<Truhenzeile> zeilen = new ArrayList<>();
    private final Set<Long> zurueckgenommen = new HashSet<>();
    private long naechste = 1L;

    @Override
    public synchronized int schreibe(List<Truhenzeile> neue) {
        if (neue == null) {
            throw new IllegalArgumentException("Nichts ist keine Liste von Zeilen");
        }
        for (Truhenzeile zeile : neue) {
            if (zeile == null) {
                throw new IllegalArgumentException("Eine Zeile, die nichts ist");
            }
        }
        for (Truhenzeile zeile : neue) {
            zeilen.add(zeile.mitNummer(naechste++));
        }
        return neue.size();
    }

    @Override
    public synchronized List<Truhenzeile> amOrt(Blockort ort, int hoechstens) {
        if (ort == null) {
            throw new IllegalArgumentException("Ohne Ort keine Frage an das Truhenbuch");
        }
        pruefeGrenze(hoechstens);
        return neuesteZuerst(zeile -> zeile.ort().equals(ort), hoechstens);
    }

    @Override
    public synchronized List<Truhenzeile> amOrt(Blockort ort, int hoechstens,
                                                boolean ohneTaeter) {
        if (ort == null) {
            throw new IllegalArgumentException("Ohne Ort keine Frage an das Truhenbuch");
        }
        pruefeGrenze(hoechstens);
        return neuesteZuerst(zeile -> zeile.ort().equals(ort)
                && zeile.spieler().equals(Blockzeile.NIEMAND) == ohneTaeter, hoechstens);
    }

    @Override
    public synchronized List<Truhenzeile> vonSpieler(UUID spieler, int hoechstens) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Frage an das"
                    + " Truhenbuch");
        }
        pruefeGrenze(hoechstens);
        return neuesteZuerst(zeile -> zeile.spieler().equals(spieler), hoechstens);
    }

    @Override
    public synchronized int raeumeAuf(Instant aelterAls, int hoechstens) {
        if (aelterAls == null) {
            throw new IllegalArgumentException("Ohne Grenze wuerde alles geloescht");
        }
        pruefeGrenze(hoechstens);
        int weg = 0;
        Iterator<Truhenzeile> lauf = zeilen.iterator();
        while (lauf.hasNext() && weg < hoechstens) {
            Truhenzeile zeile = lauf.next();
            if (zeile.zeitpunkt().isBefore(aelterAls)) {
                lauf.remove();
                zurueckgenommen.remove(zeile.id());
                weg++;
            }
        }
        return weg;
    }

    @Override
    public synchronized List<Truhenzeile> offene(String welt, Quader kasten, Instant von,
                                                 Instant bis, UUID spieler,
                                                 int hoechstens) {
        if (welt == null || welt.isBlank() || kasten == null) {
            throw new IllegalArgumentException("Ohne Welt und Kasten kein Bereich");
        }
        if (von == null || bis == null || bis.isBefore(von)) {
            throw new IllegalArgumentException("Das Fenster fehlt oder liegt verkehrt");
        }
        pruefeGrenze(hoechstens);
        List<Truhenzeile> gefunden = new ArrayList<>();
        for (Truhenzeile zeile : zeilen) {
            if (zurueckgenommen.contains(zeile.id())
                    || !zeile.ort().welt().equals(welt)
                    || !kasten.enthaelt(zeile.ort().x(), zeile.ort().y(), zeile.ort().z())
                    || zeile.zeitpunkt().isBefore(von) || zeile.zeitpunkt().isAfter(bis)
                    || (spieler != null && !spieler.equals(zeile.spieler()))) {
                continue;
            }
            gefunden.add(zeile);
        }
        gefunden.sort(Comparator.comparing(Truhenzeile::zeitpunkt)
                .thenComparingLong(Truhenzeile::id));
        return List.copyOf(gefunden.subList(0, Math.min(hoechstens, gefunden.size())));
    }

    @Override
    public synchronized List<Long> merkeZurueckgenommen(List<Long> nummern) {
        if (nummern == null) {
            throw new IllegalArgumentException("Nichts ist keine Liste von Nummern");
        }
        List<Long> umgestellt = new ArrayList<>();
        for (Long nummer : nummern) {
            if (nummer == null || zurueckgenommen.contains(nummer)) {
                continue;
            }
            boolean da = false;
            for (Truhenzeile zeile : zeilen) {
                if (zeile.id() == nummer) {
                    da = true;
                    break;
                }
            }
            if (da) {
                zurueckgenommen.add(nummer);
                umgestellt.add(nummer);
            }
        }
        return List.copyOf(umgestellt);
    }

    @Override
    public synchronized void gibFrei(List<Long> nummern) {
        if (nummern == null) {
            throw new IllegalArgumentException("Nichts ist keine Liste von Nummern");
        }
        zurueckgenommen.removeAll(nummern);
    }

    private List<Truhenzeile> neuesteZuerst(java.util.function.Predicate<Truhenzeile> passt,
                                            int hoechstens) {
        List<Truhenzeile> gefunden = new ArrayList<>();
        for (Truhenzeile zeile : zeilen) {
            if (passt.test(zeile)) {
                gefunden.add(zeile);
            }
        }
        gefunden.sort(Comparator.comparing(Truhenzeile::zeitpunkt)
                .thenComparingLong(Truhenzeile::id).reversed());
        return List.copyOf(gefunden.subList(0, Math.min(hoechstens, gefunden.size())));
    }

    private static void pruefeGrenze(int hoechstens) {
        if (hoechstens < 1) {
            throw new IllegalArgumentException("Die Grenze ist Pflicht und mindestens 1: "
                    + hoechstens);
        }
    }
}
