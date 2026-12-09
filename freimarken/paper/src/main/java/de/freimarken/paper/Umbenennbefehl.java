package de.freimarken.paper;

import de.freimarken.kern.Stadtname;
import de.freimarken.kern.Umbenennung;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Der gemeinsame Ablauf von /werder name, /laden name und /freistadt umbenennen [J7].
 *
 * <p>EINE Stelle fuer Angebot, Bestaetigung und Antwort - die drei Befehle bauen nur das
 * Ziel (Besitz geprueft, alter Name gelesen) und den Schreibweg ihrer Ablage.
 */
final class Umbenennbefehl {

    /** Das Wort fuer die Bestaetigung - wie bei der Werbung. */
    static final String BESTAETIGEN = "bestaetigen";

    private final Umbenennung umbenennung;
    private final Sprache sprache;

    Umbenennbefehl(Umbenennung umbenennung, Sprache sprache) {
        this.umbenennung = umbenennung;
        this.sprache = sprache;
    }

    /**
     * Fragen oder bestaetigen und antworten.
     *
     * @param befehl     der Befehl ohne Namen, z. B. "/werder name" - fuer die Zeile
     *                   "Bestaetigen: ..."
     * @param danach     was nach einem UMBENANNT nachzuziehen ist (Verzeichnis, Karte)
     */
    void fuehreAus(Player spieler, Umbenennung.Ziel ziel, String roh, boolean bestaetigt,
                   String befehl, Predicate<String> reserviert,
                   Umbenennung.Schreiber schreiber, Consumer<String> danach) {
        Umbenennung.Entscheid e = bestaetigt
                ? umbenennung.bestaetige(spieler.getUniqueId(), ziel, roh, reserviert,
                        schreiber)
                : umbenennung.biete(spieler.getUniqueId(), ziel, roh, reserviert);
        if (e.bescheid() == Umbenennung.Bescheid.UMBENANNT && danach != null) {
            try {
                danach.accept(e.name());
            } catch (RuntimeException fehler) {
                // Der Name steht und ist bezahlt; das Nachziehen holt der naechste Start.
            }
        }
        sende(spieler, zeilen(sprache, e, befehl,
                umbenennung.namensregelHoechstens()));
    }

    /** Die Absage "hier ist nichts, das dir gehoert". */
    void keinBesitz(Player spieler) {
        sende(spieler, sprache.bau(MarkSatz.UMBENENNEN_KEIN_BESITZ, 1L, Einsatz.keine()));
    }

    /** Die Zeilen zu einem Entscheid - ohne Server pruefbar. */
    static List<Component> zeilen(Sprache sprache, Umbenennung.Entscheid e, String befehl,
                                  int hoechstens) {
        String bestaetigen = befehl + " " + e.name() + " " + BESTAETIGEN;
        return switch (e.bescheid()) {
            case ANGEBOT -> e.preis() == 0L
                    ? sprache.bau(MarkSatz.UMBENENNEN_FREI, 1L,
                            Einsatz.von("name", e.name()).mit("befehl", bestaetigen))
                    : sprache.bau(MarkSatz.UMBENENNEN_ANGEBOT, 1L,
                            Einsatz.von("name", e.name())
                                    .mit("preis", sprache.betrag(e.preis()))
                                    .mit("befehl", bestaetigen));
            case NEUES_ANGEBOT -> sprache.bau(MarkSatz.UMBENENNEN_NEUES_ANGEBOT, 1L,
                    Einsatz.von("name", e.name()).mit("preis", sprache.betrag(e.preis()))
                            .mit("befehl", bestaetigen));
            case UMBENANNT -> sprache.bau(MarkSatz.UMBENENNEN_FERTIG, 1L,
                    Einsatz.von("name", e.name()).mit("preis", sprache.betrag(e.preis())));
            case NAME_LAENGE -> sprache.bau(MarkSatz.UMBENENNEN_LAENGE, 1L,
                    Einsatz.von("von", Stadtname.MINDESTENS_ZEICHEN).mit("bis", hoechstens));
            case NAME_ZEICHEN -> sprache.bau(MarkSatz.UMBENENNEN_ZEICHEN, 1L,
                    Einsatz.keine());
            case NAME_RESERVIERT -> sprache.bau(MarkSatz.UMBENENNEN_RESERVIERT, 1L,
                    Einsatz.von("name", e.name()));
            case NAME_VERGEBEN -> sprache.bau(MarkSatz.UMBENENNEN_VERGEBEN, 1L,
                    Einsatz.von("name", e.name()));
            case SCHON_SO -> sprache.bau(MarkSatz.UMBENENNEN_SCHON_SO, 1L,
                    Einsatz.von("name", e.name()));
            case KEIN_ANGEBOT -> sprache.bau(MarkSatz.UMBENENNEN_KEIN_ANGEBOT, 1L,
                    Einsatz.keine());
            case STEUERSCHULD -> Steuerwache.kaufZeilen(sprache);
            case ZU_WENIG_MARK -> sprache.bau(MarkSatz.UMBENENNEN_ZU_WENIG, 1L,
                    Einsatz.von("preis", sprache.betrag(e.preis())));
            case UNGEWISS -> sprache.bau(MarkSatz.UMBENENNEN_UNGEWISS, 1L, Einsatz.keine());
            case GESTOERT -> sprache.bau(MarkSatz.UMBENENNEN_GESTOERT, 1L, Einsatz.keine());
        };
    }

    private static void sende(Player wer, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            wer.sendMessage(zeile);
        }
    }
}
