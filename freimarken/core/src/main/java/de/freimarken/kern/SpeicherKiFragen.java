package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Fragen an die Auskunft im Arbeitsspeicher [19.12.2026, R56] - fuer Proben. Im Plugin
 * gibt es die Auskunft nur MIT Datenbank: Der Manager liest die Fragen aus dem Spielschema,
 * und eine Frage im Speicher sieht er nie.
 */
public final class SpeicherKiFragen implements Kifrageablage {

    /** Eine Zeile von {@code ki_fragen}. */
    private static final class Zeile {
        private final long nummer;
        private final UUID spieler;
        private final Instant gestelltAm;
        private KiZustand zustand = KiZustand.OFFEN;
        private String antwort;
        private String seite;
        private Instant beantwortetAm;
        private Instant zugestelltAm;

        private Zeile(long nummer, UUID spieler, Instant gestelltAm) {
            this.nummer = nummer;
            this.spieler = spieler;
            this.gestelltAm = gestelltAm;
        }

        private Kifrage alsFrage() {
            return new Kifrage(nummer, spieler, zustand, antwort, seite, beantwortetAm);
        }
    }

    private final Map<Long, Zeile> fragen = new LinkedHashMap<>();
    private final Map<UUID, Instant> hinweise = new HashMap<>();
    private long naechste = 1L;

    @Override
    public synchronized boolean hatHinweis(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler kein Hinweis");
        }
        return hinweise.containsKey(spieler);
    }

    @Override
    public synchronized boolean vermerkeHinweis(UUID spieler, Instant am) {
        if (spieler == null || am == null) {
            throw new IllegalArgumentException("Ein Hinweisvermerk braucht Spieler und Zeit");
        }
        return hinweise.putIfAbsent(spieler, am) == null;
    }

    @Override
    public synchronized int zaehle(UUID spieler, Instant von, Instant bis) {
        if (spieler == null || von == null || bis == null) {
            throw new IllegalArgumentException("Zaehlen braucht Spieler und Zeitraum");
        }
        int anzahl = 0;
        for (Zeile z : fragen.values()) {
            if (z.spieler.equals(spieler) && z.zustand.zaehlt()
                    && !z.gestelltAm.isBefore(von) && z.gestelltAm.isBefore(bis)) {
                anzahl++;
            }
        }
        return anzahl;
    }

    @Override
    public synchronized long lege(UUID spieler, String text, Instant am) {
        if (spieler == null || text == null || text.isBlank() || am == null) {
            throw new IllegalArgumentException("Eine Frage braucht Spieler, Text und Zeit");
        }
        Zeile neu = new Zeile(naechste++, spieler, am);
        fragen.put(neu.nummer, neu);
        return neu.nummer;
    }

    @Override
    public synchronized Optional<Kifrage> beantworte(long nummer, KiNutzlast antwort,
                                                     Instant am) {
        if (antwort == null || am == null) {
            throw new IllegalArgumentException("Eine Antwort braucht Inhalt und Zeit");
        }
        Zeile z = fragen.get(nummer);
        if (z == null || z.zustand != KiZustand.OFFEN) {
            return Optional.empty();
        }
        z.zustand = antwort.zustand();
        z.antwort = antwort.zustand() == KiZustand.BEANTWORTET ? antwort.antwort() : null;
        z.seite = antwort.seite().isEmpty() ? null : antwort.seite();
        z.beantwortetAm = am;
        return Optional.of(z.alsFrage());
    }

    @Override
    public synchronized List<Kifrage> unzugestellt(UUID spieler, Instant seit) {
        if (spieler == null || seit == null) {
            throw new IllegalArgumentException("Ohne Spieler und Frist nichts zu lesen");
        }
        List<Kifrage> liste = new ArrayList<>();
        for (Zeile z : fragen.values()) {
            if (z.spieler.equals(spieler) && z.zustand.zustellbar() && z.zugestelltAm == null
                    && z.beantwortetAm != null && !z.beantwortetAm.isBefore(seit)) {
                liste.add(z.alsFrage());
            }
        }
        return List.copyOf(liste);
    }

    @Override
    public synchronized boolean vermerkeZugestellt(long nummer, Instant am) {
        if (am == null) {
            throw new IllegalArgumentException("Ohne Zeit kein Vermerk");
        }
        Zeile z = fragen.get(nummer);
        if (z == null || !z.zustand.zustellbar() || z.zugestelltAm != null) {
            return false;
        }
        z.zugestelltAm = am;
        return true;
    }

    @Override
    public synchronized int verfalleOffene() {
        int anzahl = 0;
        for (Zeile z : fragen.values()) {
            if (z.zustand == KiZustand.OFFEN) {
                z.zustand = KiZustand.VERFALLEN;
                anzahl++;
            }
        }
        return anzahl;
    }

    @Override
    public synchronized int verfalleUnzugestellt(Instant grenze) {
        if (grenze == null) {
            throw new IllegalArgumentException("Ohne Grenze kein Verfall");
        }
        int anzahl = 0;
        for (Zeile z : fragen.values()) {
            if (z.zustand.zustellbar() && z.zugestelltAm == null && z.beantwortetAm != null
                    && z.beantwortetAm.isBefore(grenze)) {
                z.zustand = KiZustand.VERFALLEN;
                anzahl++;
            }
        }
        return anzahl;
    }

    @Override
    public synchronized int raeumeAuf(Instant grenze, int hoechstens) {
        if (grenze == null) {
            throw new IllegalArgumentException("Ohne Grenze nichts aufzuraeumen");
        }
        int anzahl = 0;
        Iterator<Zeile> lauf = fragen.values().iterator();
        while (lauf.hasNext() && anzahl < hoechstens) {
            if (lauf.next().gestelltAm.isBefore(grenze)) {
                lauf.remove();
                anzahl++;
            }
        }
        return anzahl;
    }
}
