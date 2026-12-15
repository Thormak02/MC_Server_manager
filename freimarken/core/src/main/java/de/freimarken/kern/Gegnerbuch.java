package de.freimarken.kern;

import de.freimarken.kern.Gegnerablage.Kampf;
import de.freimarken.kern.Gegnerablage.Stand;
import de.freimarken.kern.Gegnerablage.Weg;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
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
    /** Die belegten Plaetze [R49 A] - nur im Speicher: ein Neustart schliesst jeden Kampf. */
    private final Map<UUID, Belegung> belegt = new ConcurrentHashMap<>();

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

    // ------------------------------------------------------------- Platz [R49 A]

    /**
     * Wie der Platz einer Art in einer Welt steht [R49 A]. FREI: ein Kampf bekaeme ihn.
     * BELEGT: ein laufender Kampf haelt ihn (bei toepfe-je-tag: alle uebrigen Toepfe des
     * Tages). VERBRAUCHT: der Takt laeuft (Abklingzeit, Tagestoepfe, Termin schon besiegt).
     * AUSSERHALB: Form termin, und kein Fenster ist offen - dort zaehlt ein Kampf GAR NICHT.
     */
    public enum Platzstand { FREI, BELEGT, VERBRAUCHT, AUSSERHALB }

    /**
     * Ein belegter Platz: der Kampf haelt ihn bis {@code bis} (Beginn plus
     * kampf-hoechstens-minuten, beim Termin hoechstens das Fensterende) - danach ist er
     * VERFALLEN: Der Kampf laeuft weiter, aber ohne Topf, und der Platz ist wieder frei.
     */
    private record Belegung(String welt, String art, Gegnerwerte.Takt takt, Instant bis) {
    }

    /** Der Stand des Platzes dieser Art in dieser Welt [R49 A]. */
    public Platzstand platz(Gegnerwerte.Auftritt a, Instant jetzt, ZoneId zone) {
        raeumeAuf(jetzt);
        Gegnerwerte.Takt takt = a.takt();
        long belegtHier = belegt.values().stream()
                .filter(b -> b.welt().equals(a.welt()) && b.art().equals(a.art())).count();
        return switch (takt.form()) {
            case ABKLINGZEIT -> !frei(a.welt(), a.art(), jetzt) ? Platzstand.VERBRAUCHT
                    : belegtHier > 0 ? Platzstand.BELEGT : Platzstand.FREI;
            case TOEPFE_JE_TAG -> {
                int verbraucht = verbrauchteToepfe(a.welt(), a.art(), takt.toepfeJeTag(), jetzt);
                if (verbraucht >= takt.toepfeJeTag()) {
                    yield Platzstand.VERBRAUCHT;
                }
                yield verbraucht + belegtHier >= takt.toepfeJeTag() ? Platzstand.BELEGT
                        : Platzstand.FREI;
            }
            case TERMIN -> {
                if (takt.termin().fenster(jetzt, zone, a.kampfHoechstensMinuten()) == null) {
                    yield Platzstand.AUSSERHALB;
                }
                yield !frei(a.welt(), a.art(), jetzt) ? Platzstand.VERBRAUCHT
                        : belegtHier > 0 ? Platzstand.BELEGT : Platzstand.FREI;
            }
        };
    }

    /**
     * Belegt den Platz fuer diesen Kampf [R49 A] - true nur, wenn er FREI war. Ohne Platz
     * laeuft der Kampf ohne Topf (Sieg: {@link Gegnerablage.Stand#SIEG_OHNE_PLATZ} mit 0
     * Mark). Mit Platz vor dem Sieg {@link #verbrauchePlatz} - sonst wirft der SIEG.
     */
    public synchronized boolean belege(UUID kampf, Gegnerwerte.Auftritt a, Instant jetzt,
                                       ZoneId zone) {
        if (kampf == null || belegt.containsKey(kampf)
                || platz(a, jetzt, zone) != Platzstand.FREI) {
            return false;
        }
        Instant bis = jetzt.plus(Duration.ofMinutes(a.kampfHoechstensMinuten()));
        if (a.takt().form() == Gegnerwerte.Taktform.TERMIN) {
            Gegnerwerte.Fenster f = a.takt().termin().fenster(jetzt, zone,
                    a.kampfHoechstensMinuten());
            bis = f.ende().isBefore(bis) ? f.ende() : bis;
        }
        belegt.put(kampf, new Belegung(a.welt(), a.art(), a.takt(), bis));
        return true;
    }

    /** Ob dieser Kampf jetzt (noch) einen Platz haelt [R49 A] - nach der Hoechstdauer nicht. */
    public boolean haeltPlatz(UUID kampf, Instant jetzt) {
        raeumeAuf(jetzt);
        return kampf != null && belegt.containsKey(kampf);
    }

    /**
     * Der Sieg verbraucht den Platz [R49 A]: true, wenn der Kampf ihn (noch) hielt - dann
     * laeuft der Takt (Abklingzeit ab jetzt, ein Tagestopf bis Mitternacht Ortszeit, der
     * Termin bis zum Fensterende - auch ueber einen Neustart). Sonst false: Sieg ohne Platz.
     */
    public synchronized boolean verbrauchePlatz(UUID kampf, Instant jetzt, ZoneId zone) {
        raeumeAuf(jetzt);
        Belegung b = kampf == null ? null : belegt.remove(kampf);
        if (b == null) {
            return false;
        }
        Gegnerwerte.Takt takt = b.takt();
        switch (takt.form()) {
            case ABKLINGZEIT -> verbrauche(b.welt(), b.art(), jetzt, takt.minuten());
            case TOEPFE_JE_TAG -> {
                Instant mitternacht = jetzt.atZone(zone).toLocalDate().plusDays(1)
                        .atStartOfDay(zone).toInstant();
                for (int i = 1; i <= takt.toepfeJeTag(); i++) {
                    String topf = topfSchluessel(b.art(), i);
                    if (frei(b.welt(), topf, jetzt)) {
                        setze(b.welt(), topf, mitternacht);
                        break;
                    }
                }
            }
            // Beim Termin endet die Belegung genau mit dem Fenster (belege): bis dahin ist der
            // Termin verbraucht - ein Neustart im Fenster zahlt keinen zweiten Topf.
            case TERMIN -> setze(b.welt(), b.art(), b.bis());
        }
        return true;
    }

    /** Rueckzug, Niederlage, Ende ohne Sieg [R49 A]: der Platz ist wieder frei. */
    public void gibPlatzFrei(UUID kampf) {
        if (kampf != null) {
            belegt.remove(kampf);
        }
    }

    /** Wie viele Toepfe des heutigen Ortstages schon verbraucht sind [R49 A]. */
    private int verbrauchteToepfe(String welt, String art, int toepfe, Instant jetzt) {
        int n = 0;
        for (int i = 1; i <= toepfe; i++) {
            if (!frei(welt, topfSchluessel(art, i), jetzt)) {
                n++;
            }
        }
        return n;
    }

    /**
     * Der Schluessel eines Tagestopfes in gegner_abklingzeit [R49 A]: {@code art#n} - kein
     * Schemaschritt, die Zeile traegt Mitternacht Ortszeit als Ende.
     */
    static String topfSchluessel(String art, int nummer) {
        return art + "#" + nummer;
    }

    private void setze(String welt, String art, Instant bis) {
        abkling.put(Gegnerablage.schluessel(welt, art), bis);
        ablage.setzeAbklingzeit(welt, art, bis);
    }

    /** Verfallene Belegungen fallen weg (Hoechstdauer, Fensterende). */
    private void raeumeAuf(Instant jetzt) {
        belegt.values().removeIf(b -> !jetzt.isBefore(b.bis()));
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
        return sieg(kampf, anteile, verfallen ? Stand.VERFALLEN : Stand.SIEG);
    }

    /**
     * Wie {@link #sieg(UUID, List)} mit dem Endstand [R49 A]: SIEG, VERFALLEN oder
     * SIEG_OHNE_PLATZ. Ablauf mit Platz: erst {@link #verbrauchePlatz} - true heisst SIEG mit
     * Topf, false heisst SIEG_OHNE_PLATZ mit 0 Mark. Zwei Riegel, vor jeder Buchung: SIEG,
     * waehrend der Kampf seinen Platz noch haelt (ohne verbrauchePlatz - der Topf kaeme ohne
     * Takt), wirft IllegalStateException; SIEG_OHNE_PLATZ mit Mark wirft
     * IllegalArgumentException. Dann bleiben Kampf, Platz und Kasse unberuehrt.
     */
    public boolean sieg(UUID kampf, List<Gegnertopf.Anteil> anteile, Stand ende) {
        if (ende == null || ende == Stand.OFFEN || !(ende.istSieg() || ende == Stand.VERFALLEN)) {
            throw new IllegalArgumentException("Ein Sieg endet als SIEG, SIEG_OHNE_PLATZ oder"
                    + " VERFALLEN");
        }
        if (ende == Stand.SIEG && kampf != null && belegt.containsKey(kampf)) {
            throw new IllegalStateException("Der Kampf haelt noch seinen Platz - erst"
                    + " verbrauchePlatz, dann SIEG oder SIEG_OHNE_PLATZ");
        }
        if (ende == Stand.SIEG_OHNE_PLATZ && anteile.stream().anyMatch(a -> a.mark() > 0L)) {
            throw new IllegalArgumentException("Ein Sieg ohne Platz zahlt keinen Topf");
        }
        gibPlatzFrei(kampf);
        return zug.fuehreAus(() -> {
            if (!ablage.schliesse(kampf, ende)) {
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

    /** Rueckzug ohne Auszahlung - die Abklingzeit bleibt verbraucht, der Platz wird frei. */
    public boolean rueckzug(UUID kampf) {
        gibPlatzFrei(kampf);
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
