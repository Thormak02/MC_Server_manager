package de.freimarken.kern;

import de.freimarken.kern.Gegnerablage.Kampf;
import de.freimarken.kern.Gegnerablage.Stand;
import de.freimarken.kern.Gegnerablage.Weg;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * DER GELDWEG DER GEGNER [12.12.2026, Q45] - Geld GENAU EINMAL.
 *
 * <p>Jede Bewegung ist EIN {@link Zug}, und die Erlaubnis ist der bedingte Wechsel der
 * Kampfzeile von OFFEN: Sieg (Anteile + {@link Buchungsgrund#GEGNER_BEUTE}), Rueckzug
 * (nichts), Neustart-Erstattung (nur Lockmittel: {@link Buchungsgrund#GEGNER_ERSTATTET} an
 * den Beschwoerer, wilde Kaempfe gehen ohne Geld auf RUECKZUG). Ein zweiter Aufruf fuer
 * denselben Kampf findet die Zeile nicht mehr OFFEN und bucht nichts.
 *
 * <p>Die Abklingzeiten liegen im Speicher (fuer das heisse Spawn-Ereignis, nie eine
 * Datenbankfrage je Spawn) und werden in die Ablage DURCHGESCHRIEBEN - ein Neustart
 * verkuerzt nichts.
 */
public final class Gegnerbuch {

    private final Gegnerablage ablage;
    private final Kasse kasse;
    private final Zug zug;
    private final Map<String, Instant> abkling = new ConcurrentHashMap<>();

    public Gegnerbuch(Gegnerablage ablage, Kasse kasse, Zug zug) {
        if (ablage == null || kasse == null || zug == null) {
            throw new IllegalArgumentException("Das Gegnerbuch braucht Ablage, Kasse und Zug");
        }
        this.ablage = ablage;
        this.kasse = kasse;
        this.zug = zug;
        abkling.putAll(ablage.abklingzeiten());
    }

    /** Ob diese Art in dieser Welt jetzt wild (oder als Truhenwache) erscheinen darf. */
    public boolean frei(String welt, String art, Instant jetzt) {
        Instant bis = abkling.get(Gegnerablage.schluessel(welt, art));
        return bis == null || !jetzt.isBefore(bis);
    }

    /** Verbraucht die Abklingzeit - im Speicher UND in der Ablage. */
    public void verbrauche(String welt, String art, Instant jetzt, int minuten) {
        Instant bis = jetzt.plus(Duration.ofMinutes(Math.max(1, minuten)));
        abkling.put(Gegnerablage.schluessel(welt, art), bis);
        ablage.setzeAbklingzeit(welt, art, bis);
    }

    /**
     * Die Welten, die seit dem letzten Start NEU angelegt wurden [Q45 G4, Weltreset]: Die
     * Kennung (uid.dat) einer Welt wechselt nur, wenn sie neu entsteht. Eine Welt, die nie
     * gemerkt war, ist nicht "neu" (erster Start) - sie wird nur gemerkt.
     *
     * @param gemerkt Welt -> Kennung beim letzten Start
     * @param jetzt   Welt -> Kennung jetzt (nur geladene Welten)
     */
    public static List<String> neueWelten(Map<String, String> gemerkt,
                                          Map<String, String> jetzt) {
        List<String> neu = new ArrayList<>();
        jetzt.forEach((welt, kennung) -> {
            String alt = gemerkt.get(welt);
            if (alt != null && !alt.equals(kennung)) {
                neu.add(welt);
            }
        });
        return neu;
    }

    /** Leert die Abklingzeiten einer Welt (Weltreset). */
    public int leereWelt(String welt) {
        abkling.keySet().removeIf(k -> k.startsWith(welt + "|"));
        return ablage.leereAbklingzeiten(welt);
    }

    /** Legt einen Kampf an. */
    public UUID beginne(String welt, String art, Weg weg, UUID beschwoerer, long preis,
                        Instant jetzt) {
        UUID id = UUID.randomUUID();
        ablage.beginne(new Kampf(id, welt, art, weg, beschwoerer, Math.max(0L, preis), jetzt,
                Stand.OFFEN));
        return id;
    }

    /**
     * Zahlt einen Sieg aus - in EINEM Zug: Kampfzeile OFFEN -> SIEG, je Anteil eine Zeile
     * und (bei Mark > 0) eine Buchung GEGNER_BEUTE.
     *
     * @return false, wenn der Kampf nicht mehr offen war (dann ist nichts gebucht)
     */
    public boolean sieg(UUID kampf, List<Gegnertopf.Anteil> anteile) {
        return sieg(kampf, anteile, false);
    }

    /**
     * Wie {@link #sieg(UUID, List)}; {@code verfallen} [Q45 G3] schliesst die Zeile als
     * VERFALLEN - die Beute kommt, Titel und Rangliste zaehlen ihn nicht.
     */
    public boolean sieg(UUID kampf, List<Gegnertopf.Anteil> anteile, boolean verfallen) {
        return zug.fuehreAus(() -> {
            if (!ablage.schliesse(kampf, verfallen ? Stand.VERFALLEN : Stand.SIEG)) {
                return false;
            }
            for (Gegnertopf.Anteil a : anteile) {
                ablage.legeAnteil(kampf, a);
                if (a.mark() > 0L) {
                    kasse.gutschreiben(a.spieler(), a.mark(), Buchungsgrund.GEGNER_BEUTE);
                }
            }
            return true;
        });
    }

    /** Rueckzug ohne Auszahlung - die Abklingzeit bleibt verbraucht. */
    public boolean rueckzug(UUID kampf) {
        return zug.fuehreAus(() -> ablage.schliesse(kampf, Stand.RUECKZUG));
    }

    /**
     * Beim Start: Jeder noch OFFENE Kampf endete mit dem Server (Neustart, Absturz). Ein
     * Lockmittel-Kampf bekommt den Preis zurueck (GEGNER_ERSTATTET), ein wilder geht ohne
     * Geld auf RUECKZUG. Flucht oder Tod der Spieler schliessen den Kampf schon vorher -
     * die bekommen nichts.
     *
     * @return die erstatteten Kaempfe
     */
    public List<Kampf> erstatteNachNeustart() {
        List<Kampf> erstattet = new ArrayList<>();
        for (Kampf k : ablage.offene()) {
            boolean geld = k.weg() == Weg.LOCKMITTEL && k.beschwoerer() != null
                    && k.preis() > 0L;
            boolean getan = zug.fuehreAus(() -> {
                if (!ablage.schliesse(k.id(), geld ? Stand.ERSTATTET : Stand.RUECKZUG)) {
                    return false;
                }
                if (geld) {
                    kasse.gutschreiben(k.beschwoerer(), k.preis(),
                            Buchungsgrund.GEGNER_ERSTATTET);
                }
                return true;
            });
            if (getan && geld) {
                erstattet.add(k);
            }
        }
        return erstattet;
    }

    /**
     * Ein Lockmittel kaufen - die Senke [G3: der Haendler-NPC ruft das]. Preis wie der Topf.
     *
     * @return false bei zu wenig Geld (nichts gebucht)
     */
    public boolean kaufeLockmittel(UUID spieler, long preis) {
        if (preis <= 0L) {
            throw new IllegalArgumentException("Ein Lockmittel ohne Preis gibt es nicht");
        }
        return zug.fuehreAus(() -> kasse.abbuchen(spieler, preis,
                Buchungsgrund.GEGNER_LOCKMITTEL));
    }

    public Gegnerablage ablage() {
        return ablage;
    }
}
