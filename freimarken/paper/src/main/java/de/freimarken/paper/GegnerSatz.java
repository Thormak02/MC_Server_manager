package de.freimarken.paper;

import java.util.Set;

/** Die Saetze der Gegner [12.12.2026, Q45] - Bereich {@code gegner} der Sprachdatei. */
enum GegnerSatz implements Satz {
    ANKUENDIGUNG("gegner.ankuendigung", Art.SATZ, "name"),
    SIEG("gegner.sieg", Art.SATZ, "name", "mark"),
    SIEG_OHNE_GELD("gegner.sieg-ohne-geld", Art.SATZ, "name"),
    RUECKZUG("gegner.rueckzug", Art.SATZ, "name"),
    LEINE("gegner.leine", Art.SATZ, "name"),
    NETZ("gegner.netz", Art.SATZ, "rest"),
    NETZ_AUS("gegner.netz-aus", Art.SATZ),
    BEUTE_VOLL("gegner.beute-voll", Art.SATZ),
    BEUTE_BODEN("gegner.beute-boden", Art.SATZ),
    TITEL_NEU("gegner.titel-neu", Art.SATZ, "siege"),
    // Der Wochenbeste Bezwinger [B48]: an alle, und an ihn selbst.
    WOCHENBESTER("gegner.wochenbester-ansage", Art.SATZ, "name", "siege"),
    WOCHENBESTER_DU("gegner.wochenbester-du", Art.SATZ, "siege", "betrag"),
    LOCKMITTEL_VORLAUF("gegner.lockmittel.vorlauf", Art.SATZ, "name", "sekunden"),
    LOCKMITTEL_ORT("gegner.lockmittel.ort", Art.SATZ),
    LOCKMITTEL_WELT("gegner.lockmittel.welt", Art.SATZ),
    LOCKMITTEL_VOLL("gegner.lockmittel.voll", Art.SATZ),
    LOCKMITTEL_INSELSTUFE("gegner.lockmittel.inselstufe", Art.SATZ, "stufe"),
    LOCKMITTEL_STOERUNG("gegner.lockmittel.stoerung", Art.SATZ),
    LOCKMITTEL_LAEUFT("gegner.lockmittel.laeuft", Art.SATZ),
    // Der Lockmittel-Haendler und /lockmittel [Q45 G3].
    HAENDLER_ZEILE("gegner.haendler.zeile", Art.SATZ, "name", "gegner", "art", "preis"),
    HAENDLER_HINWEIS("gegner.haendler.hinweis", Art.SATZ),
    HAENDLER_LEER("gegner.haendler.leer", Art.SATZ),
    HAENDLER_UNBEKANNT("gegner.haendler.unbekannt", Art.SATZ, "art"),
    HAENDLER_PREIS("gegner.haendler.preis", Art.SATZ, "preis"),
    HAENDLER_PLATZ("gegner.haendler.platz", Art.SATZ),
    HAENDLER_GELD("gegner.haendler.geld", Art.SATZ, "preis"),
    HAENDLER_UNGEWISS("gegner.haendler.ungewiss", Art.SATZ),
    HAENDLER_STOERUNG("gegner.haendler.stoerung", Art.SATZ),
    HAENDLER_GEKAUFT("gegner.haendler.gekauft", Art.SATZ, "name", "preis"),
    MENUE_TITEL("gegner.menue.titel", Art.SATZ),
    MENUE_ART_NAME("gegner.menue.art.name", Art.SATZ, "name"),
    MENUE_ART_ERKLAERUNG("gegner.menue.art.erklaerung", Art.SATZ, "gegner", "preis"),
    MENUE_JA_NAME("gegner.menue.ja.name", Art.SATZ, "name"),
    MENUE_JA_ERKLAERUNG("gegner.menue.ja.erklaerung", Art.SATZ, "gegner", "preis"),
    MENUE_ZURUECK_NAME("gegner.menue.zurueck.name", Art.SATZ),
    MENUE_ZURUECK_ERKLAERUNG("gegner.menue.zurueck.erklaerung", Art.SATZ),
    // [R49 F] Vanilla-Bosse und Drachenabend
    VANILLA_OHNE_TOPF("gegner.vanilla.ohne-topf", Art.SATZ, "name"),
    VANILLA_WITHER_ORT("gegner.vanilla.wither-ort", Art.SATZ, "abstand"),
    VANILLA_WITHER_GRENZE("gegner.vanilla.wither-grenze", Art.SATZ, "anzahl"),
    VANILLA_WITHER_KRATER("gegner.vanilla.wither-krater", Art.SATZ, "erbauer"),
    DRACHE_RITUAL("gegner.drache.ritual", Art.SATZ, "termin"),
    DRACHE_VORLAUF("gegner.drache.vorlauf", Art.SATZ, "minuten"),
    DRACHE_ERWACHT("gegner.drache.erwacht", Art.SATZ),
    DRACHE_WARTET("gegner.drache.wartet", Art.SATZ),
    // [R49b F49b] Rand des Drachenabends: Erstdrache, Ei, Explosionen, /termine, Seite
    // der Drachenwartin.
    DRACHE_ERSTDRACHE("gegner.drache.erstdrache", Art.SATZ),
    DRACHE_EI("gegner.drache.ei", Art.SATZ),
    DRACHE_EXPLOSION("gegner.drache.explosion", Art.SATZ),
    DRACHE_TERMINE("gegner.drache.termine", Art.SATZ, "termin"),
    DRACHE_MENUE_TITEL("gegner.drache.menue.titel", Art.SATZ),
    DRACHE_MENUE_KNOPF_NAME("gegner.drache.menue.knopf.name", Art.SATZ),
    DRACHE_MENUE_KNOPF_ERKLAERUNG("gegner.drache.menue.knopf.erklaerung", Art.SATZ, "termin"),
    DRACHE_MENUE_TERMIN_NAME("gegner.drache.menue.termin.name", Art.SATZ),
    DRACHE_MENUE_TERMIN_ERKLAERUNG("gegner.drache.menue.termin.erklaerung", Art.SATZ,
            "termin", "minuten"),
    DRACHE_MENUE_LAEUFT_ERKLAERUNG("gegner.drache.menue.termin.laeuft", Art.SATZ, "bis"),
    DRACHE_MENUE_TOPF_NAME("gegner.drache.menue.topf.name", Art.SATZ),
    DRACHE_MENUE_TOPF_ERKLAERUNG("gegner.drache.menue.topf.erklaerung", Art.SATZ, "topf",
            "mindest"),
    DRACHE_MENUE_REGEL_NAME("gegner.drache.menue.regel.name", Art.SATZ),
    DRACHE_MENUE_REGEL_ERKLAERUNG("gegner.drache.menue.regel.erklaerung", Art.SATZ, "netz"),
    // [R49b F49c] Wither ohne Abstand, Grenze der Welt; die Ansage eines Bausteins
    VANILLA_WITHER_ORT_FREI("gegner.vanilla.wither-ort-frei", Art.SATZ),
    VANILLA_WITHER_GRENZE_WELT("gegner.vanilla.wither-grenze-welt", Art.SATZ, "anzahl"),
    // [R50 B50] Drachenabend nach dem Sieg (heute schon besiegt)
    DRACHE_TERMINE_BESIEGT("gegner.drache.termine-besiegt", Art.SATZ, "termin"),
    DRACHE_MENUE_BESIEGT_ERKLAERUNG("gegner.drache.menue.termin.besiegt", Art.SATZ, "termin"),
    // [R52 B52] Drachenabend nach dem verfallenen Sieg (heute vorbei)
    DRACHE_TERMINE_VORBEI("gegner.drache.termine-vorbei", Art.SATZ, "termin"),
    DRACHE_MENUE_VORBEI_ERKLAERUNG("gegner.drache.menue.termin.vorbei", Art.SATZ, "termin"),
    PHASE("gegner.phase", Art.SATZ, "name", "text");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    GegnerSatz(String pfad, Art art, String... platzhalter) {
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
