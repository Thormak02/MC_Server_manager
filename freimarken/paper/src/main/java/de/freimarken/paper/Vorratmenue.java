package de.freimarken.paper;

import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Vorratsart;
import de.freimarken.kern.Vorratskauf;
import de.freimarken.kern.Vorratswerte;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/**
 * Das Menue des Vorratshaendlers im Muenzhaus [10.12.2026, A31, A7 Stufe 2] - die Figur mit
 * {@code menue: vorrat}. Die Startseite zeigt je Ware Preis und Bestand, ein Klick fuehrt
 * zur Ja-Seite; der Ja-Knopf und der Feuerwerksknopf TIPPEN {@code /vorrat} - gebucht und
 * verbraucht wird nur dort ({@link Menuetafel}: "ein Klick fuehrt einen Befehl aus"). Der
 * Ja-Knopf gibt den gesehenen Preis mit; hat ein Neuladen ihn geaendert, bucht der Befehl
 * nicht; seit A33 gibt er auch die Ladungen je Packung mit. Der Ausrufknopf [A32] tippt
 * {@code /vorrat ausruf}; der Befehl oeffnet das Eingabefenster. Der Konfettiknopf [A33]
 * tippt {@code /vorrat konfetti aus} oder {@code an} - je nach Stand des Schalters.
 */
final class Vorratmenue {

    static final String START = Figurmenue.START;
    /** Die Ja-Seite einer Ware: {@code vk:<posten>}. */
    static final String KAUF = "vk:";

    /** Das Fach des Knopfes "Meine Kosmetik" auf der Startseite [K48]. */
    static final int FACH_KOSMETIK = 18;

    private final Supplier<Vorratskauf> kauf;
    private final Sprache sprache;
    /** Die Seite "Meine Kosmetik" [K48]; null = ohne Kosmetikseite (die Proben vor K48). */
    private final Kosmetikmenue kosmetik;
    private final Function<Player, Optional<Parzelle>> stadtHier;

    Vorratmenue(Supplier<Vorratskauf> kauf, Sprache sprache) {
        this(kauf, sprache, null, null);
    }

    Vorratmenue(Supplier<Vorratskauf> kauf, Sprache sprache, Kosmetikmenue kosmetik,
                Function<Player, Optional<Parzelle>> stadtHier) {
        if (kauf == null || sprache == null) {
            throw new IllegalArgumentException("Das Vorratsmenue braucht Kauf und Sprache");
        }
        this.kauf = kauf;
        this.sprache = sprache;
        this.kosmetik = kosmetik;
        this.stadtHier = stadtHier == null ? wer -> Optional.empty() : stadtHier;
    }

    /** Die Naht zum Ortsmenue: Zeichnen oder - bei Stoerung - eine Zeile im Chat. */
    Ortsmenues.Ortsseite alsOrtsseite() {
        return (wer, figur, seite) -> {
            if (kosmetik != null && Kosmetikmenue.istSeite(seite)) {
                Optional<Menuetafel> meine = kosmetik.seite(wer.getUniqueId(),
                        stadtHier.apply(wer), seite);
                if (meine.isEmpty()) {
                    Kosmetiktext.gestoertZeilen(sprache).forEach(wer::sendMessage);
                    return null;
                }
                return meine.get();
            }
            Optional<Menuetafel> tafel = seite(wer.getUniqueId(), seite);
            if (tafel.isEmpty()) {
                sprache.bau(VorratSatz.GESTOERT, 1L, Einsatz.keine()).forEach(wer::sendMessage);
                return null;
            }
            return tafel.get();
        };
    }

    /**
     * Eine Seite fuer diesen Spieler - leer bei einer Stoerung. Ein unbekannter Seitenname
     * oder eine Ware, die gerade nicht verkauft wird, zeichnet die Startseite.
     */
    Optional<Menuetafel> seite(UUID wer, String seite) {
        Vorratskauf k = kauf.get();
        if (k == null) {
            return Optional.empty();
        }
        try {
            Vorratswerte werte = k.werte();
            if (seite != null && seite.startsWith(KAUF)) {
                Optional<Vorratsart> art = Vorratsart.von(seite.substring(KAUF.length()));
                if (art.isPresent() && werte.ware(art.get()).an()) {
                    return Optional.of(ja(art.get(), werte.ware(art.get())));
                }
            }
            return Optional.of(start(wer, k, werte));
        } catch (RuntimeException fehler) {
            return Optional.empty();
        }
    }

    private Menuetafel start(UUID wer, Vorratskauf k, Vorratswerte werte) {
        List<Menuetafel.Eintrag> eintraege = new ArrayList<>();
        int fach = 11;
        for (Vorratsart art : Vorratsart.values()) {
            Vorratswerte.Ware ware = werte.ware(art);
            int bestand = k.buch().ladungen(wer, art);
            Einsatz einsatz = Einsatz.von("ware", wort(art))
                    .mit("ladungen", ware.ladungen())
                    .mit("preis", sprache.goldmark(ware.preis()))
                    .mit("bestand", bestand);
            eintraege.add(new Menuetafel.Eintrag(fach, VorratSatz.MENUE_WARE_NAME,
                    ware.an() ? VorratSatz.MENUE_WARE_ERKLAERUNG
                            : VorratSatz.MENUE_WARE_AUS_ERKLAERUNG,
                    gegenstand(art), ware.an()
                    ? new Menuetafel.Ziel.Seite(KAUF + art.posten())
                    : new Menuetafel.Ziel.Nichts(), einsatz));
            fach += 2;
        }
        eintraege.add(new Menuetafel.Eintrag(22, VorratSatz.MENUE_FEUERWERK_NAME,
                VorratSatz.MENUE_FEUERWERK_ERKLAERUNG, "firework_star",
                new Menuetafel.Ziel.Befehl("vorrat feuerwerk"),
                Einsatz.von("bestand", k.buch().ladungen(wer, Vorratsart.FEUERWERKSKISTE))));
        // Der Ausruf [A32]: der Knopf tippt /vorrat ausruf - der Befehl oeffnet das Fenster.
        eintraege.add(new Menuetafel.Eintrag(24, VorratSatz.MENUE_AUSRUF_NAME,
                VorratSatz.MENUE_AUSRUF_ERKLAERUNG, "bell",
                new Menuetafel.Ziel.Befehl("vorrat ausruf"),
                Einsatz.von("bestand", k.buch().ladungen(wer, Vorratsart.AUSRUF))));
        // Der Konfetti-Schalter [A33]: der Knopf tippt /vorrat konfetti aus bzw. an.
        boolean konfettiAn = k.buch().schalterAn(wer, Vorratsart.KONFETTI);
        eintraege.add(new Menuetafel.Eintrag(20,
                konfettiAn ? VorratSatz.MENUE_KONFETTI_AN_NAME : VorratSatz.MENUE_KONFETTI_AUS_NAME,
                konfettiAn ? VorratSatz.MENUE_KONFETTI_AN_ERKLAERUNG
                        : VorratSatz.MENUE_KONFETTI_AUS_ERKLAERUNG,
                konfettiAn ? "pink_dye" : "gray_dye",
                new Menuetafel.Ziel.Befehl(konfettiAn ? "vorrat konfetti aus"
                        : "vorrat konfetti an"),
                Einsatz.von("bestand", k.buch().ladungen(wer, Vorratsart.KONFETTI))));
        if (kosmetik != null && kosmetik.wirkt()) {
            eintraege.add(Kosmetikmenue.knopf(FACH_KOSMETIK));
        }
        return new Menuetafel(VorratSatz.MENUE_TITEL, 3, eintraege);
    }

    private Menuetafel ja(Vorratsart art, Vorratswerte.Ware ware) {
        Einsatz einsatz = Einsatz.von("ware", wort(art))
                .mit("preis", sprache.goldmark(ware.preis()))
                .mit("ladungen", ware.ladungen());
        return new Menuetafel(VorratSatz.MENUE_TITEL, 3, List.of(
                new Menuetafel.Eintrag(11, VorratSatz.MENUE_JA_NAME,
                        VorratSatz.MENUE_JA_ERKLAERUNG, "lime_concrete",
                        new Menuetafel.Ziel.Befehl("vorrat kaufen " + art.posten()
                                + " bestaetigen " + ware.preis() + " " + ware.ladungen()),
                                einsatz),
                new Menuetafel.Eintrag(15, VorratSatz.MENUE_ZURUECK_NAME,
                        VorratSatz.MENUE_ZURUECK_ERKLAERUNG, "arrow",
                        new Menuetafel.Ziel.Seite(START), Einsatz.keine())));
    }

    private String wort(Vorratsart art) {
        return sprache.wort(VorratBefehle.name(art), Einsatz.keine());
    }

    /** Das Bild einer Ware im Menue - eine Eigenschaft der Art, keine Einstellung. */
    static String gegenstand(Vorratsart art) {
        return switch (art) {
            case FEUERWERKSKISTE -> "firework_rocket";
            case AUSRUF -> "goat_horn";
            case KONFETTI -> "pink_dye";
        };
    }
}
