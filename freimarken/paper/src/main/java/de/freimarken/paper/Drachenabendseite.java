package de.freimarken.paper;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * DIE SEITE "DRACHENABEND" [14.12.2026, R49b Bahn F49b] an der Drachenwartin - der Figur mit
 * {@code menue: drachenflug} (Altfurt: "Drachenwartin Hilde"). Ihre Startseite bekommt den
 * Knopf ({@link #mitKnopf}, eine Reihe mehr); die Seite zeigt den naechsten Termin (oder
 * dass er laeuft), den Topf und die Regeln - alles aus gegner.yml. Nur lesen: den Drachen
 * weckt der Abend, nicht die Figur.
 */
final class Drachenabendseite {

    /** Die Seiten dieser Tafel beginnen so - alles andere gehoert der Figur. */
    static final String SEITE = "da:";
    static final String START = SEITE + "start";
    /** Die Faecher der Seite (drei Reihen). */
    static final int TERMIN = 11;
    static final int TOPF = 13;
    static final int REGEL = 15;
    static final int ZURUECK = 22;

    private final Supplier<Drachenwache.Abendstand> stand;
    private final Supplier<ZoneId> zone;
    private final LongFunction<String> betrag;

    Drachenabendseite(Supplier<Drachenwache.Abendstand> stand, Supplier<ZoneId> zone,
                      LongFunction<String> betrag) {
        this.stand = stand;
        this.zone = zone;
        this.betrag = betrag;
    }

    /** Die Seite (jede {@code da:}-Seite zeichnet die eine Tafel). */
    Menuetafel seite(String seite) {
        Drachenwache.Abendstand a = stand.get();
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        if (a != null) {
            ZoneId z = zone.get();
            // [R50 B50] Nach dem Sieg im Fenster: "heute schon besiegt" und der naechste.
            e.add(a.besiegt()
                    ? new Menuetafel.Eintrag(TERMIN, GegnerSatz.DRACHE_MENUE_TERMIN_NAME,
                            GegnerSatz.DRACHE_MENUE_BESIEGT_ERKLAERUNG, "dragon_egg",
                            new Menuetafel.Ziel.Nichts(), Einsatz.von("termin",
                            Drachenwache.terminText(a.termin(), z)))
                    // [R52 B52] Gefallen, Topf verfallen: heute kein zweiter Drache.
                    : a.vorbei()
                    ? new Menuetafel.Eintrag(TERMIN, GegnerSatz.DRACHE_MENUE_TERMIN_NAME,
                            GegnerSatz.DRACHE_MENUE_VORBEI_ERKLAERUNG, "skeleton_skull",
                            new Menuetafel.Ziel.Nichts(), Einsatz.von("termin",
                            Drachenwache.terminText(a.termin(), z)))
                    : a.laeuft() != null
                    ? new Menuetafel.Eintrag(TERMIN, GegnerSatz.DRACHE_MENUE_TERMIN_NAME,
                            GegnerSatz.DRACHE_MENUE_LAEUFT_ERKLAERUNG, "dragon_head",
                            new Menuetafel.Ziel.Nichts(), Einsatz.von("bis",
                            Drachenwache.uhrzeit(a.laeuft().ende(), z)))
                    : new Menuetafel.Eintrag(TERMIN, GegnerSatz.DRACHE_MENUE_TERMIN_NAME,
                            GegnerSatz.DRACHE_MENUE_TERMIN_ERKLAERUNG, "clock",
                            new Menuetafel.Ziel.Nichts(), Einsatz.von("termin",
                            Drachenwache.terminText(a.termin(), z)).mit("minuten",
                            a.minuten())));
            e.add(new Menuetafel.Eintrag(TOPF, GegnerSatz.DRACHE_MENUE_TOPF_NAME,
                    GegnerSatz.DRACHE_MENUE_TOPF_ERKLAERUNG, "gold_ingot",
                    new Menuetafel.Ziel.Nichts(), Einsatz.von("topf", betrag.apply(a.topf()))
                    .mit("mindest", a.mindestProzent())));
            e.add(new Menuetafel.Eintrag(REGEL, GegnerSatz.DRACHE_MENUE_REGEL_NAME,
                    GegnerSatz.DRACHE_MENUE_REGEL_ERKLAERUNG, "book",
                    new Menuetafel.Ziel.Nichts(), Einsatz.von("netz", a.netz())));
        }
        e.add(new Menuetafel.Eintrag(ZURUECK, MenueSatz.FG_ZURUECK_NAME,
                MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        return new Menuetafel(GegnerSatz.DRACHE_MENUE_TITEL, 3, e);
    }

    /**
     * Die Startseite der Figur mit dem Knopf "Drachenabend" [R49b F49b]: in einer NEUEN
     * Reihe unten, Mitte (die Seiten der Drachenfluege fuellen ab Fach 0 und haben 1 bis 5
     * Reihen). Bei sechs Reihen nur, wenn das Fach frei ist. Ohne Drachenabend in gegner.yml
     * oder ohne Tafel ({@code null}, Drachenfluege aus): unveraendert.
     */
    Menuetafel mitKnopf(Menuetafel tafel) {
        Drachenwache.Abendstand a = tafel == null ? null : stand.get();
        if (a == null) {
            return tafel;
        }
        int zeilen = Math.min(6, tafel.zeilen() + 1);
        int fach = (zeilen - 1) * 9 + 4;
        if (tafel.eintraege().stream().anyMatch(e -> e.fach() == fach)) {
            return tafel;
        }
        List<Menuetafel.Eintrag> alle = new ArrayList<>(tafel.eintraege());
        alle.add(new Menuetafel.Eintrag(fach, GegnerSatz.DRACHE_MENUE_KNOPF_NAME,
                GegnerSatz.DRACHE_MENUE_KNOPF_ERKLAERUNG, "dragon_head",
                new Menuetafel.Ziel.Seite(START), Einsatz.von("termin",
                Drachenwache.terminText(a.termin(), zone.get()))));
        return new Menuetafel(tafel.titel(), zeilen, alle, tafel.titelwerte());
    }
}
