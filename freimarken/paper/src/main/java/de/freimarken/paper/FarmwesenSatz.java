package de.freimarken.paper;

import java.util.Set;

/** Die Saetze des Farmschutzes beim Entstehen der Wesen [13.12.2026, R49 Bahn D]. */
enum FarmwesenSatz implements Satz {

    /** Ein Spawngrund sperrt die Art - {art}. */
    ENTSTEHEN("farmwesen.entstehen", Art.SATZ, "art"),
    /** Auf gebautem Boden entsteht kein Monster. */
    BODEN("farmwesen.boden", Art.SATZ),
    /** Der natuerliche Spawner ist erschoepft. */
    SPAWNER_LEER("farmwesen.spawner-leer", Art.SATZ),
    /** Nach dem Tod eines Waerters ruht die Tiefe - {minuten} bis zum naechsten. */
    KREISCHER("farmwesen.kreischer", Art.SATZ, "minuten"),
    /** Ein Spawner-Wesen gibt keinen Ertrag (Regel spawner-ertrag). */
    SPAWNER_KEIN_ERTRAG("farmwesen.spawner-kein-ertrag", Art.SATZ),
    /** Kein Scheren per Spender. */
    SCHUR("farmwesen.schur", Art.SATZ),
    /** Piglins tauschen nur Gold aus Spielerhand. */
    PIGLIN_HAND("farmwesen.piglin-hand", Art.SATZ),
    /** Der Chunk ist voll (Wesengrenze der Chunkgrenzen) - es entsteht nichts mehr. */
    CHUNK_VOLL("farmwesen.chunk-voll", Art.SATZ),
    /** /freimarken spawner: die Benutzung. */
    BEFEHL_HILFE("farmwesen.befehl.hilfe", Art.SATZ),
    /** Der Spawner ist gesetzt - {wesen} die Art, {gebiet} das Farmgebiet. */
    BEFEHL_GESETZT("farmwesen.befehl.gesetzt", Art.SATZ, "wesen", "gebiet"),
    /** Der Block, auf den der Spieler schaut, liegt in keinem Farmgebiet. */
    BEFEHL_KEIN_GEBIET("farmwesen.befehl.kein-gebiet", Art.SATZ),
    /** Die Wesenart gibt es nicht - {wesen} was der Spieler tippte. */
    BEFEHL_UNBEKANNT("farmwesen.befehl.unbekannt", Art.SATZ, "wesen"),
    /** Kein Block im Blick, oder der Platz ist nicht frei. */
    BEFEHL_KEIN_ORT("farmwesen.befehl.kein-ort", Art.SATZ),
    /** Nur ein Spieler im Spiel kann einen Spawner setzen. */
    BEFEHL_NUR_SPIELER("farmwesen.befehl.nur-spieler", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    FarmwesenSatz(String pfad, Art art, String... platzhalter) {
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
