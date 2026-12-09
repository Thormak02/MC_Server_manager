package de.freimarken.kern;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Geschosse, hinter denen gerade eine Pfeilspur gezeichnet wird [08.12.2026, E7].
 *
 * <p><b>Rein und ohne Bukkit:</b> Die Pfeilwache sagt, wer geschossen hat und welche Spur
 * er traegt; diese Liste entscheidet, ob gemerkt wird, und wann ein Eintrag verfaellt. So
 * ist die Regel ohne Server pruefbar.
 *
 * <p><b>Gemerkt wird nur der Schuss eines SPIELERS mit angelegter Pfeilspur.</b> Ein
 * Skelett, ein Werfer oder ein Spieler ohne Spur kommt nicht hinein - die Liste waechst
 * nur mit den Traegern.
 *
 * <p><b>Raeumen an drei Stellen:</b> beim Treffer oder Liegen ({@link #vergiss}), beim
 * Verlassen des Schuetzen ({@link #verlasse}) und nach {@code hoechstens-ticks}
 * ({@link #takt}). Das letzte ist der Riegel gegen ein Geschoss, das nie trifft und nie
 * liegt - ohne ihn waechst die Liste mit jedem Pfeil ins Leere.
 *
 * <p>Nicht threadsicher - nur der Haupttakt ruft.
 */
public final class Pfeilmerkliste {

    /**
     * Ein verfolgtes Geschoss.
     *
     * @param geschoss die UUID des Geschosses
     * @param schuetze die UUID des Spielers
     * @param spur     die Spur, die er beim Schuss trug
     * @param start    der Tick des Abschusses
     */
    public record Eintrag(UUID geschoss, UUID schuetze, Kosmetikposten.Laufspur spur,
                          long start) {
    }

    private final Map<UUID, Eintrag> eintraege = new LinkedHashMap<>();

    /**
     * Merkt einen Abschuss - oder nicht.
     *
     * @param geschoss das Geschoss
     * @param schuetze der Spieler, der schoss - leer bei jedem anderen Schuetzen
     * @param spur     seine angelegte Pfeilspur - leer ohne
     * @param tick     der Tick des Abschusses
     * @return ob gemerkt wurde
     */
    public boolean merke(UUID geschoss, Optional<UUID> schuetze,
                         Optional<Kosmetikposten.Laufspur> spur, long tick) {
        if (geschoss == null || schuetze == null || spur == null || schuetze.isEmpty()
                || spur.isEmpty() || spur.get().art() != Kosmetikart.PFEILSPUR) {
            return false;
        }
        eintraege.put(geschoss, new Eintrag(geschoss, schuetze.get(), spur.get(), tick));
        return true;
    }

    /** Vergisst ein Geschoss - es hat getroffen, liegt oder ist fort. */
    public void vergiss(UUID geschoss) {
        eintraege.remove(geschoss);
    }

    /** Vergisst alle Geschosse eines Schuetzen - er hat den Server verlassen. */
    public void verlasse(UUID schuetze) {
        eintraege.values().removeIf(eintrag -> eintrag.schuetze().equals(schuetze));
    }

    /**
     * Ein Takt: Was laenger als {@code hoechstensTicks} fliegt, faellt heraus; der Rest
     * kommt zurueck, damit die Wache an ihm zeichnet.
     */
    public List<Eintrag> takt(long tick, int hoechstensTicks) {
        eintraege.values().removeIf(eintrag -> tick - eintrag.start() > hoechstensTicks);
        return new ArrayList<>(eintraege.values());
    }

    /** Wie viele Geschosse verfolgt werden. */
    public int groesse() {
        return eintraege.size();
    }
}
