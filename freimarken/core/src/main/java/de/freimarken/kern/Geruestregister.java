package de.freimarken.kern;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Das Abbild des Geruest-Registers der GELADENEN Chunks [08.12.2026, J4g] - ohne Bukkit,
 * also pruefbar. Die Wahrheit liegt im Chunk; dieses Abbild wird beim Laden eines Chunks
 * aus ihm gefuellt und beim Entladen vergessen. Jede Aenderung gibt das neue Zahlenfeld
 * des Chunks zurueck, und die Paper-Seite schreibt es sofort hinein ({@code null} = den
 * Schluessel entfernen).
 *
 * <p>Dazu die EINE Frage des Rueckhalts: Ein Geruest-Gegenstand, der an einem Ort
 * erscheint, an dem eben (in diesem oder dem letzten Tick) ein Leih-Geruest stand oder
 * noch steht, wird nie erzeugt - auch fuer eine Ursache, an die niemand gedacht hat.
 */
public final class Geruestregister {

    /** Ein Chunk: Welt und Chunk-Koordinaten. */
    public record Chunk(UUID welt, int x, int z) {
        /** Der Chunk, in dem ein Block liegt. */
        public static Chunk von(UUID welt, int blockX, int blockZ) {
            return new Chunk(welt, blockX >> 4, blockZ >> 4);
        }
    }

    /** Ein faelliger Eintrag samt seinem Chunk. */
    public record Faellig(Chunk chunk, Geruestliste.Eintrag eintrag) {
    }

    private record Stelle(UUID welt, long ort) {
    }

    private final Map<Chunk, Map<Long, Geruestliste.Eintrag>> geladen = new HashMap<>();
    private final Map<Stelle, Integer> eben = new HashMap<>();

    /** Ein Chunk ist geladen - sein Feld kommt herein (null = keins). */
    public void lade(Chunk c, long[] feld) {
        List<Geruestliste.Eintrag> l = Geruestliste.entpacke(feld);
        if (l.isEmpty()) {
            geladen.remove(c);
            return;
        }
        Map<Long, Geruestliste.Eintrag> m = new HashMap<>();
        l.forEach(e -> m.put(e.ort(), e));
        geladen.put(c, m);
    }

    /** Ein Chunk ist entladen - das Feld steht im Chunk, hier wird nur vergessen. */
    public void entlade(Chunk c) {
        geladen.remove(c);
    }

    /** Der Eintrag an diesem Block - oder {@code null}. */
    public Geruestliste.Eintrag eintrag(UUID welt, int x, int y, int z) {
        Map<Long, Geruestliste.Eintrag> m = geladen.get(Chunk.von(welt, x, z));
        return m == null ? null : m.get(Geruestliste.ort(x, y, z));
    }

    /** Ob an diesem Block ein Leih-Geruest eingetragen ist. */
    public boolean ist(UUID welt, int x, int y, int z) {
        return eintrag(welt, x, y, z) != null;
    }

    /**
     * Traegt einen gesetzten Block ein.
     *
     * @return das neue Feld seines Chunks
     */
    public long[] registriere(UUID welt, int x, int y, int z, long gesetzt, long ablauf,
                              UUID besitzer) {
        Chunk c = Chunk.von(welt, x, z);
        Geruestliste.Eintrag e = new Geruestliste.Eintrag(Geruestliste.ort(x, y, z), gesetzt,
                ablauf, besitzer);
        geladen.computeIfAbsent(c, k -> new HashMap<>()).put(e.ort(), e);
        eben.remove(new Stelle(welt, e.ort()));
        return Geruestliste.packe(geladen.get(c).values());
    }

    /**
     * Streicht einen Block (verschwunden, abgebaut, zerfallen) und merkt den Ort fuer den
     * Rueckhalt.
     *
     * @return das neue Feld seines Chunks - {@code null}, wenn es leer ist
     */
    public long[] vergiss(UUID welt, int x, int y, int z, int tick) {
        Chunk c = Chunk.von(welt, x, z);
        long ort = Geruestliste.ort(x, y, z);
        eben.put(new Stelle(welt, ort), tick);
        Map<Long, Geruestliste.Eintrag> m = geladen.get(c);
        if (m != null) {
            m.remove(ort);
            if (m.isEmpty()) {
                geladen.remove(c);
            }
        }
        return m == null || m.isEmpty() ? null : Geruestliste.packe(m.values());
    }

    /** Alle faelligen Eintraege der geladenen Chunks, je Chunk von oben nach unten. */
    public List<Faellig> faellig(long jetzt) {
        List<Faellig> l = new ArrayList<>();
        for (Map.Entry<Chunk, Map<Long, Geruestliste.Eintrag>> c : geladen.entrySet()) {
            for (Geruestliste.Eintrag e : Geruestliste.faellig(c.getValue().values(), jetzt)) {
                l.add(new Faellig(c.getKey(), e));
            }
        }
        return l;
    }

    /** Die faelligen Eintraege EINES Chunks (beim Laden). */
    public List<Faellig> faellig(Chunk c, long jetzt) {
        Map<Long, Geruestliste.Eintrag> m = geladen.get(c);
        List<Faellig> l = new ArrayList<>();
        if (m != null) {
            for (Geruestliste.Eintrag e : Geruestliste.faellig(m.values(), jetzt)) {
                l.add(new Faellig(c, e));
            }
        }
        return l;
    }

    /**
     * Der Rueckhalt: ob ein Geruest-Gegenstand an diesem Block nicht erscheinen darf -
     * dort steht ein Eintrag, oder dort oder unmittelbar darueber stand einer in diesem
     * oder dem letzten Tick.
     *
     * <p>ENG [08.12.2026, Gutachten]: Ein STEHENDER Eintrag zaehlt nur am Ort selbst. Ueber
     * einem echten Geruest steht oft ein Leih-Geruest (der Leihstapel setzt oben auf eine
     * Saeule) - fragte der Rueckhalt auch dort den stehenden Eintrag, verschwaende das
     * echte Stueck beim Abbau, ebenso Truhen- und Todesbeute unter der Saeule, und das
     * dauerhaft. Die Stelle darueber zaehlt nur mit Tickgrenze.
     */
    public boolean haeltZurueck(UUID welt, int x, int y, int z, int tick) {
        if (ist(welt, x, y, z)) {
            return true;
        }
        for (int dy = 0; dy <= 1; dy++) {
            Integer t = eben.get(new Stelle(welt, Geruestliste.ort(x, y + dy, z)));
            if (t != null && tick - t <= 1) {
                return true;
            }
        }
        return false;
    }

    /**
     * Der Rueckhalt am Erscheinen eines Gegenstands: wie {@link #haeltZurueck}, aber nur
     * fuer einen Stapel der Menge 1 - ein Leih-Block ergaebe nie mehr als ein Stueck,
     * Truhen- und Todesbeute meist mehr.
     */
    public boolean haeltZurueck(UUID welt, int x, int y, int z, int tick, int menge) {
        return menge == 1 && haeltZurueck(welt, x, y, z, tick);
    }

    /**
     * Ob ein Spieler beim Verschwinden eines Blocks Sanften Fall bekommt [08.12.2026]:
     * waagrecht hoechstens {@code umkreis} Bloecke entfernt UND nicht tiefer als
     * {@code umkreis} unter dem Block - darueber zaehlt jede Hoehe (er steht oben auf
     * der Saeule, die gerade ihren Fuss verliert).
     */
    public static boolean betroffen(int bx, int by, int bz, double px, double py, double pz,
                                    int umkreis) {
        return Math.abs(Math.floor(px) - bx) <= umkreis
                && Math.abs(Math.floor(pz) - bz) <= umkreis
                && Math.floor(py) >= by - umkreis;
    }

    /** Vergisst die Rueckhalt-Orte, die aelter als ein Tick sind (im Takt). */
    public void raeumeEben(int tick) {
        eben.values().removeIf(t -> tick - t > 1);
    }

    /** Wie viele Eintraege geladen sind - fuer Proben und den Bericht. */
    public int anzahl() {
        int n = 0;
        for (Map<Long, Geruestliste.Eintrag> m : geladen.values()) {
            n += m.size();
        }
        return n;
    }
}
