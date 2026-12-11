package de.freimarken.kern;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Das Fertigkeitsbuch [11.12.2026, C39]: die Erfahrung je Spieler und Grundberuf im
 * Speicher, der Zuwachs als offener Betrag bis zum naechsten Schreibzug.
 *
 * <p><b>Im Ereignis kein Schreibzug:</b> {@link #erfahre} zaehlt nur im Speicher; die
 * Ablage liest es hoechstens EINMAL je Spieler (beim ersten Zuwachs oder beim Ansehen).
 * Geschrieben wird im Takt ({@link #schreibe}), beim Abgang und beim Abschalten - die
 * Ablage zaehlt hinzu, darum ist ein Zuwachs nach dem Schreiben weg und nie doppelt.
 *
 * <p>Liest die Ablage nicht, ist der Stand UNBEKANNT: Der Zuwachs wird trotzdem gesammelt,
 * aber es gibt keine Stufe, keinen Aufstieg und keinen Wurf (die sichere Richtung); ein
 * neuer Leseversuch erst nach {@link #LESEPAUSE_MS}.
 */
public final class Fertigkeitsbuch {

    /** So lange nach einem Lesefehler kein neuer Versuch. */
    public static final long LESEPAUSE_MS = 60_000L;

    /** Ein Aufstieg: Beruf, alte und neue Stufe. */
    public record Aufstieg(String beruf, int von, int auf) {
    }

    private final Fertigkeitsablage ablage;
    private final Supplier<Fertigkeitswerte> werte;
    private final LongSupplier uhrMs;
    private final Map<UUID, Map<String, Long>> geladen = new HashMap<>();
    private final Map<UUID, Map<String, Long>> offen = new HashMap<>();
    private final Map<UUID, Long> lesesperre = new HashMap<>();

    public Fertigkeitsbuch(Fertigkeitsablage ablage, Supplier<Fertigkeitswerte> werte,
                           LongSupplier uhrMs) {
        if (ablage == null || werte == null || uhrMs == null) {
            throw new IllegalArgumentException("Ablage, Werte und Uhr sind Pflicht");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.uhrMs = uhrMs;
    }

    /** Der gespeicherte Stand - leer, wenn die Ablage nicht liest. */
    private Optional<Map<String, Long>> basis(UUID wer) {
        Map<String, Long> b = geladen.get(wer);
        if (b != null) {
            return Optional.of(b);
        }
        Long gesperrt = lesesperre.get(wer);
        long jetzt = uhrMs.getAsLong();
        if (gesperrt != null && jetzt < gesperrt) {
            return Optional.empty();
        }
        try {
            b = new HashMap<>(ablage.lies(wer));
        } catch (RuntimeException fehler) {
            lesesperre.put(wer, jetzt + LESEPAUSE_MS);
            return Optional.empty();
        }
        lesesperre.remove(wer);
        geladen.put(wer, b);
        return Optional.of(b);
    }

    /**
     * Die Erfahrung je Grundberuf (gespeichert + offen) - leer, wenn der Stand unbekannt ist.
     */
    public synchronized Optional<Map<String, Long>> stand(UUID wer) {
        Optional<Map<String, Long>> b = basis(wer);
        if (b.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Long> summe = new HashMap<>(b.get());
        offen.getOrDefault(wer, Map.of()).forEach((k, v) -> summe.merge(k, v, Long::sum));
        return Optional.of(Map.copyOf(summe));
    }

    /** Die Erfahrung in einem Beruf - -1, wenn der Stand unbekannt ist. */
    public synchronized long erfahrung(UUID wer, String beruf) {
        Optional<Map<String, Long>> s = stand(wer);
        return s.isEmpty() ? -1L : s.get().getOrDefault(beruf, 0L);
    }

    /** Die Stufe in einem Beruf - -1, wenn der Stand unbekannt ist. */
    public synchronized int stufe(UUID wer, String beruf) {
        long e = erfahrung(wer, beruf);
        return e < 0L ? -1 : werte.get().stufe(e);
    }

    /**
     * Zaehlt Erfahrung hinzu - nur im Speicher. Ein Aufstieg nur bei bekanntem Stand.
     */
    public synchronized Optional<Aufstieg> erfahre(UUID wer, String beruf, long menge) {
        Fertigkeitsablage.pruefe(wer, beruf, menge);
        long vorher = erfahrung(wer, beruf);
        offen.computeIfAbsent(wer, k -> new HashMap<>()).merge(beruf, menge, Long::sum);
        if (vorher < 0L) {
            return Optional.empty();
        }
        Fertigkeitswerte w = werte.get();
        int von = w.stufe(vorher);
        int auf = w.stufe(vorher + menge);
        return auf > von ? Optional.of(new Aufstieg(beruf, von, auf)) : Optional.empty();
    }

    /**
     * Schreibt den offenen Zuwachs ALLER Spieler. Was nicht geschrieben werden kann, bleibt
     * offen fuer den naechsten Versuch.
     *
     * @return wie viele Eintraege nicht geschrieben werden konnten
     */
    public synchronized int schreibe() {
        int fehler = 0;
        for (UUID wer : new ArrayList<>(offen.keySet())) {
            fehler += schreibe(wer);
        }
        return fehler;
    }

    private int schreibe(UUID wer) {
        Map<String, Long> je = offen.get(wer);
        if (je == null) {
            return 0;
        }
        int fehler = 0;
        List<String> berufe = new ArrayList<>(je.keySet());
        for (String beruf : berufe) {
            long menge = je.get(beruf);
            try {
                ablage.addiere(wer, beruf, menge);
            } catch (RuntimeException f) {
                fehler++;
                continue;
            }
            je.remove(beruf);
            Map<String, Long> b = geladen.get(wer);
            if (b != null) {
                b.merge(beruf, menge, Long::sum);
            }
        }
        if (je.isEmpty()) {
            offen.remove(wer);
        }
        return fehler;
    }

    /**
     * Ein Abgang: schreiben und den gespeicherten Stand vergessen (der naechste Beitritt
     * liest frisch). Was nicht geschrieben werden konnte, bleibt offen.
     *
     * @return wie viele Eintraege nicht geschrieben werden konnten
     */
    public synchronized int abgang(UUID wer) {
        int fehler = schreibe(wer);
        geladen.remove(wer);
        lesesperre.remove(wer);
        return fehler;
    }
}
