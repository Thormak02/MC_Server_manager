package de.freimarken.paper;

import de.freimarken.kern.Gegnerwerte;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * Das Menue des Lockmittel-Haendlers [13.12.2026, Q45 G3] - die Figur mit
 * {@code menue: lockmittel}. Die Startseite zeigt je Art mit Lockmittel Name, Gegner und
 * Preis; ein Klick fuehrt zur Ja-Seite. Der Ja-Knopf TIPPT {@code /lockmittel kaufen <art>
 * <preis>} mit dem gesehenen Preis - gebucht wird nur dort ({@link LockmittelBefehle}).
 * Ort und Figur setzt die Bauseite (config.yml figuren:).
 */
final class Lockmittelmenue {

    static final String START = Figurmenue.START;
    /** Die Ja-Seite einer Art: {@code lm:<art>}. */
    static final String KAUF = "lm:";
    /** Faecher der Startseite - hoechstens so viele Arten zeigt sie. */
    static final int[] FAECHER = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};

    private final Supplier<Gegnerwerte> werte;
    private final LongFunction<String> betrag;

    Lockmittelmenue(Supplier<Gegnerwerte> werte, LongFunction<String> betrag) {
        this.werte = werte;
        this.betrag = betrag;
    }

    /** Die Naht zum Ortsmenue. */
    Ortsmenues.Ortsseite alsOrtsseite() {
        return (wer, figur, seite) -> seite(seite);
    }

    /** Eine Seite - ein unbekannter Name oder eine Art ohne Lockmittel zeichnet den Start. */
    Menuetafel seite(String seite) {
        Gegnerwerte w = werte.get();
        if (seite != null && seite.startsWith(KAUF)) {
            Gegnerwerte.Art art = w.arten().get(seite.substring(KAUF.length()));
            if (art != null && art.hatLockmittel()) {
                return ja(art);
            }
        }
        return start(w);
    }

    private Menuetafel start(Gegnerwerte w) {
        List<Menuetafel.Eintrag> eintraege = new ArrayList<>();
        int i = 0;
        for (Gegnerwerte.Art art : w.arten().values()) {
            if (!art.hatLockmittel() || i >= FAECHER.length) {
                continue;
            }
            eintraege.add(new Menuetafel.Eintrag(FAECHER[i++], GegnerSatz.MENUE_ART_NAME,
                    GegnerSatz.MENUE_ART_ERKLAERUNG, art.lockmittelGegenstand(),
                    new Menuetafel.Ziel.Seite(KAUF + art.name()), einsatz(art)));
        }
        return new Menuetafel(GegnerSatz.MENUE_TITEL, 4, eintraege);
    }

    private Menuetafel ja(Gegnerwerte.Art art) {
        return new Menuetafel(GegnerSatz.MENUE_TITEL, 3, List.of(
                new Menuetafel.Eintrag(11, GegnerSatz.MENUE_JA_NAME,
                        GegnerSatz.MENUE_JA_ERKLAERUNG, "lime_concrete",
                        new Menuetafel.Ziel.Befehl("lockmittel kaufen " + art.name() + " "
                                + art.lockmittelPreis()), einsatz(art)),
                new Menuetafel.Eintrag(15, GegnerSatz.MENUE_ZURUECK_NAME,
                        GegnerSatz.MENUE_ZURUECK_ERKLAERUNG, "arrow",
                        new Menuetafel.Ziel.Seite(START), Einsatz.keine())));
    }

    private Einsatz einsatz(Gegnerwerte.Art art) {
        return Einsatz.von("name", art.lockmittelName()).mit("gegner", art.anzeige())
                .mit("preis", betrag.apply(art.lockmittelPreis()));
    }
}
