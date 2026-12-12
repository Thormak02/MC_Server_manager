package de.freimarken.paper;

import java.util.Set;

/** Die Saetze der Grenzen je Chunk [F40]. */
enum ChunkgrenzeSatz implements Satz {

    /** Das Setzen ist abgebrochen - {gruppe} Anzeigename, {hoechstens} die Grenze. */
    ZU_VIELE("chunkgrenze.zu-viele", Art.SATZ, "gruppe", "hoechstens");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    ChunkgrenzeSatz(String pfad, Art art, String... platzhalter) {
        this.pfad = pfad;
        this.art = art;
        this.platzhalter = Set.of(platzhalter);
    }

    @Override
    public String pfad() {
        return pfad;
    }

    @Override
    public Art art() {
        return art;
    }

    @Override
    public Set<String> platzhalter() {
        return platzhalter;
    }

    @Override
    public boolean darfLeerSein() {
        return false;
    }
}
