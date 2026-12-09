package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/** Die Bankfaecher im Arbeitsspeicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherBankfaecher implements Bankfachablage {

    private final TreeMap<Long, Bankfach> zeilen = new TreeMap<>();
    private long naechste = 1L;
    private final java.util.Map<UUID, Long> restschulden = new java.util.HashMap<>();

    @Override
    public synchronized List<Bankfach> aktive() {
        List<Bankfach> l = new ArrayList<>();
        for (Bankfach f : zeilen.values()) {
            if (f.aktiv()) {
                l.add(f);
            }
        }
        return List.copyOf(l);
    }

    @Override
    public synchronized List<Bankfach> vonSpieler(UUID spieler) {
        List<Bankfach> l = new ArrayList<>();
        for (Bankfach f : zeilen.values()) {
            if (f.spieler().equals(spieler)) {
                l.add(f);
            }
        }
        l.sort(Comparator.comparingInt(Bankfach::nr));
        return List.copyOf(l);
    }

    @Override
    public synchronized Optional<Bankfach> lege(Bankfach neu) {
        for (Bankfach f : zeilen.values()) {
            if (f.spieler().equals(neu.spieler()) && f.nr() == neu.nr()) {
                return Optional.empty();
            }
        }
        Bankfach mitId = new Bankfach(naechste++, neu.spieler(), neu.nr(), neu.groesse(),
                neu.plaetze(), neu.miete(), neu.bezahltBis(), neu.ausfaelle(), neu.inhalt(),
                0L, neu.gemietetAm(), null);
        zeilen.put(mitId.id(), mitId);
        return Optional.of(mitId);
    }

    @Override
    public synchronized boolean setzeMiete(Bankfach alt, LocalDate bezahltBis, int ausfaelle) {
        Bankfach f = zeilen.get(alt.id());
        if (f == null || !f.aktiv() || !f.spieler().equals(alt.spieler())
                || !f.bezahltBis().equals(alt.bezahltBis()) || f.ausfaelle() != alt.ausfaelle()) {
            return false;
        }
        zeilen.put(f.id(), new Bankfach(f.id(), f.spieler(), f.nr(), f.groesse(), f.plaetze(),
                f.miete(), bezahltBis, ausfaelle, f.inhalt(), f.version(), f.gemietetAm(),
                null));
        return true;
    }

    @Override
    public synchronized boolean raeume(Bankfach alt, Instant am) {
        Bankfach f = zeilen.get(alt.id());
        if (!gleich(f, alt)) {
            return false;
        }
        zeilen.put(f.id(), new Bankfach(f.id(), f.spieler(), f.nr(), f.groesse(), f.plaetze(),
                f.miete(), f.bezahltBis(), f.ausfaelle(), "", f.version() + 1L,
                f.gemietetAm(), am));
        return true;
    }

    @Override
    public synchronized boolean loesche(Bankfach alt) {
        if (!gleich(zeilen.get(alt.id()), alt)) {
            return false;
        }
        zeilen.remove(alt.id());
        return true;
    }

    @Override
    public synchronized boolean vergiss(Bankfach geraeumt) {
        Bankfach f = zeilen.get(geraeumt.id());
        if (f == null || f.aktiv() || !f.spieler().equals(geraeumt.spieler())) {
            return false;
        }
        zeilen.remove(f.id());
        return true;
    }

    @Override
    public synchronized Optional<Bankfach> schreibeInhalt(Bankfach alt, String inhalt) {
        Bankfach f = zeilen.get(alt.id());
        if (!gleich(f, alt)) {
            return Optional.empty();
        }
        Bankfach neu = new Bankfach(f.id(), f.spieler(), f.nr(), f.groesse(), f.plaetze(),
                f.miete(), f.bezahltBis(), f.ausfaelle(), inhalt, f.version() + 1L,
                f.gemietetAm(), null);
        zeilen.put(f.id(), neu);
        return Optional.of(neu);
    }

    @Override
    public synchronized long restschuld(UUID spieler) {
        return restschulden.getOrDefault(spieler, 0L);
    }

    @Override
    public synchronized void mehreRestschuld(UUID spieler, long betrag) {
        if (betrag < 0L) {
            throw new IllegalArgumentException("Restschuld nie negativ: " + betrag);
        }
        if (betrag > 0L) {
            restschulden.merge(spieler, betrag, Math::addExact);
        }
    }

    @Override
    public synchronized boolean tilgeRestschuld(UUID spieler, long gelesen) {
        if (gelesen <= 0L || restschuld(spieler) != gelesen) {
            return false;
        }
        restschulden.remove(spieler);
        return true;
    }

    /** Fuer Proben (J5): setzt den Inhalt, zaehlt die Version hoch. */
    public synchronized void setzeInhalt(long id, String inhalt) {
        Bankfach f = zeilen.get(id);
        zeilen.put(id, new Bankfach(f.id(), f.spieler(), f.nr(), f.groesse(), f.plaetze(),
                f.miete(), f.bezahltBis(), f.ausfaelle(), inhalt, f.version() + 1L,
                f.gemietetAm(), f.geraeumtAm()));
    }

    private static boolean gleich(Bankfach f, Bankfach alt) {
        return f != null && f.aktiv() && f.spieler().equals(alt.spieler())
                && f.version() == alt.version();
    }
}
