package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;

/**
 * Heimatpunkte und eigene Warps - setzen, kaufen, anreisen [06.12.2026, E1].
 *
 * <p><b>Wie viele Plaetze einer hat:</b> {@code frei + gekauft}. {@code frei} kommt aus
 * {@link Heimatwerte} (Heimatpunkte 1, Warps 0). Raenge und Mitgliedschaft SCHENKEN keine
 * Plaetze [Nutzer 07.12.2026], sie heben nur das MAXIMUM der Kaeufe - das reicht der
 * Aufrufer als {@code grenze} herein (Quelle an EINER Stelle im Paper-Teil). Damit ist die
 * Platzzahl ganz aus der Ablage rechenbar, auch fuer einen Besitzer, der nicht online ist.
 *
 * <p><b>Gekaufte Plaetze ueber der Grenze RUHEN</b> [Nutzer 07.12.2026]: Faellt die Grenze
 * des Spielers (Rang- oder Mitgliedsverlust), zaehlen nur {@code frei + min(gekauft,
 * grenze)} Plaetze - die Kaeufe bleiben stehen und wirken wieder, sobald die Grenze reicht.
 * Grenze 0 heisst unbegrenzt.
 *
 * <p><b>Weniger Plaetze als Punkte</b> ({@code frei} gesenkt oder Grenze gefallen): Nichts
 * wird geloescht. Aktiv sind die AELTESTEN Punkte bis zur Zahl der Plaetze; ein inaktiver
 * Punkt laesst sich entfernen, aber nicht anreisen und nicht neu setzen (Plan: "inaktiv,
 * nicht geloescht").
 *
 * <p><b>Kauf in einem Zug:</b> Guthaben pruefen, dann im {@link Zug} den Preis aus dem
 * gespeicherten Zaehler rechnen, den Zaehler per Vergleich erhoehen und abbuchen. Zwei
 * schnelle Kaeufe kaufen so nie zwei Plaetze zum selben Preis.
 */
public final class Heimatbuch {

    /** Erlaubte Namen: klein, Ziffern, Unterstrich, Bindestrich, 1 bis 16 Zeichen. */
    public static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,16}");

    /**
     * Die Woerter, die neben dem Namen eines Heimatpunkts als Unterbefehl stehen - ein
     * Heimatpunkt dieses Namens waere ueber {@code /zuhause <name>} nie erreichbar.
     */
    public static final java.util.Set<String> BEFEHLSWOERTER =
            java.util.Set.of("setzen", "entfernen", "liste", "kaufen");

    public enum Setzbescheid { GESETZT, ERSETZT, KEIN_PLATZ, NAME_UNGUELTIG, NAME_RESERVIERT,
        INAKTIV }

    public enum Kaufbescheid { GEKAUFT, OBERGRENZE, STEUERSCHULD, ZU_WENIG_GELD, PREIS_GEAENDERT,
        /** Ob der Kauf ankam, ist offen [08.12.2026] - vielleicht gebucht, nie "nichts". */
        UNGEWISS }

    public record Kauf(Kaufbescheid bescheid, long preis, int plaetze) {
    }

    public enum Zielbescheid { DA, UNBEKANNT, INAKTIV }

    public record Ziel(Zielbescheid bescheid, Optional<Heimatablage.Punkt> punkt) {
    }

    private final Heimatablage ablage;
    private final Supplier<Heimatwerte> werte;
    private final Kasse kasse;
    private final Zug zug;
    private final Warpverzeichnis reserviert;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start [08.12.2026, Gesamtgutachten E3]. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /**
     * Die Heimatplaetze aus dem Muenzhaus je Spieler [12.12.2026, I44] - ohne Quelle keine.
     * Sie zaehlen UEBER der Grenze der Rangstufe und nur bei {@link Heimatwerte.Art#HEIM}.
     */
    private volatile ToIntFunction<UUID> zusatzplaetze = wer -> 0;

    /** Die Quelle der Goldmark-Heimatplaetze hereingeben - einmal beim Start [I44]. */
    public void gibZusatzplaetze(ToIntFunction<UUID> quelle) {
        if (quelle == null) {
            throw new IllegalArgumentException("Ohne Quelle heisst: keine Zusatzplaetze");
        }
        this.zusatzplaetze = quelle;
    }

    /**
     * @param reserviert die Weltnamen, die kein eigener Warp tragen darf - {@code null}
     *                   heisst keine
     */
    public Heimatbuch(Heimatablage ablage, Supplier<Heimatwerte> werte, Kasse kasse, Zug zug,
                      Warpverzeichnis reserviert) {
        if (ablage == null || werte == null || kasse == null || zug == null) {
            throw new IllegalArgumentException("Das Heimatbuch braucht Ablage, Werte, Kasse"
                    + " und Zug");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.kasse = kasse;
        this.zug = zug;
        this.reserviert = reserviert;
    }

    public static String norm(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }

    /** So viele Plaetze dieser Art hat der Spieler - ohne Grenze (alle Kaeufe zaehlen). */
    public int plaetze(UUID spieler, Heimatwerte.Art art) {
        return plaetze(spieler, art, 0);
    }

    /**
     * So viele Plaetze dieser Art hat der Spieler bei SEINER Grenze: Gekaufte ueber der
     * Grenze ruhen.
     *
     * @param grenze so viele Kaeufe zaehlen hoechstens, 0 heisst unbegrenzt
     */
    public int plaetze(UUID spieler, Heimatwerte.Art art, int grenze) {
        long gekauft = ablage.gekauft(spieler, art);
        if (grenze > 0) {
            gekauft = Math.min(gekauft, grenze);
        }
        long summe = (long) werte.get().frei(art) + gekauft;
        // Die Goldmark-Plaetze [I44]: UEBER der Grenze, nie unter null.
        if (art == Heimatwerte.Art.HEIM) {
            summe += Math.max(0, zusatzplaetze.applyAsInt(spieler));
        }
        return (int) Math.min(summe, Integer.MAX_VALUE);
    }

    /** Alle Punkte, die aeltesten zuerst. */
    public List<Heimatablage.Punkt> punkte(UUID spieler, Heimatwerte.Art art) {
        return ablage.punkte(spieler, art);
    }

    /** Ob der Punkt an dieser Stelle der Liste (0-basiert) aktiv ist - ohne Grenze. */
    public boolean aktiv(UUID spieler, Heimatwerte.Art art, int stelle) {
        return aktiv(spieler, art, stelle, 0);
    }

    /** Ob der Punkt an dieser Stelle aktiv ist; die zuletzt gesetzten ruhen zuerst. */
    public boolean aktiv(UUID spieler, Heimatwerte.Art art, int stelle, int grenze) {
        return stelle < plaetze(spieler, art, grenze);
    }

    /** Setzt oder versetzt einen Punkt - ohne Grenze. */
    public Setzbescheid setze(UUID spieler, Heimatwerte.Art art, String roherName,
                              String welt, double x, double y, double z, float yaw,
                              float pitch, Instant jetzt) {
        return setze(spieler, art, roherName, welt, x, y, z, yaw, pitch, jetzt, 0);
    }

    /** Setzt oder versetzt einen Punkt bei der Grenze des Spielers (0 unbegrenzt). */
    public Setzbescheid setze(UUID spieler, Heimatwerte.Art art, String roherName,
                              String welt, double x, double y, double z, float yaw,
                              float pitch, Instant jetzt, int grenze) {
        String name = norm(roherName);
        if (!NAME.matcher(name).matches()) {
            return Setzbescheid.NAME_UNGUELTIG;
        }
        if (art == Heimatwerte.Art.HEIM && BEFEHLSWOERTER.contains(name)) {
            return Setzbescheid.NAME_RESERVIERT;
        }
        if (art == Heimatwerte.Art.WARP && reserviert != null && reserviert.reserviert(name)) {
            return Setzbescheid.NAME_RESERVIERT;
        }
        List<Heimatablage.Punkt> da = ablage.punkte(spieler, art);
        int plaetze = plaetze(spieler, art, grenze);
        int stelle = -1;
        for (int i = 0; i < da.size(); i++) {
            if (da.get(i).name().equals(name)) {
                stelle = i;
                break;
            }
        }
        if (stelle >= 0 && stelle >= plaetze) {
            return Setzbescheid.INAKTIV;
        }
        if (stelle < 0 && da.size() >= plaetze) {
            return Setzbescheid.KEIN_PLATZ;
        }
        ablage.setze(new Heimatablage.Punkt(spieler, art, name, welt, x, y, z, yaw, pitch,
                jetzt));
        return stelle >= 0 ? Setzbescheid.ERSETZT : Setzbescheid.GESETZT;
    }

    public boolean entferne(UUID spieler, Heimatwerte.Art art, String name) {
        return ablage.entferne(spieler, art, norm(name));
    }

    /**
     * Was der naechste Platz kostet, -1 wenn keiner mehr zu haben ist.
     *
     * @param grenze so viele Kaeufe hoechstens fuer DIESEN Spieler, 0 heisst unbegrenzt
     */
    public long naechsterPreis(UUID spieler, Heimatwerte.Art art, int grenze) {
        return werte.get().naechsterPreis(art, ablage.gekauft(spieler, art), grenze);
    }

    /**
     * Ob Steuerschuld den Kauf sperrt - fuer das ANGEBOT [08.12.2026, F3]. Das Kaufen fragt
     * selbst noch einmal. Wirft wie {@link Steuersperre#bundkaufGesperrt}.
     */
    public boolean bundkaufGesperrt(UUID spieler) {
        return steuersperre.bundkaufGesperrt(spieler);
    }

    /**
     * Kauft einen weiteren Platz - Geld und Platz in einem Zug.
     *
     * @param grenze   so viele Kaeufe hoechstens fuer diesen Spieler, 0 heisst unbegrenzt -
     *                 auch im Zug gefragt, sonst waere die Dateigrenze stumm die wirksame
     * @param erwartet der Preis, den der Spieler gelesen und bestaetigt hat; weicht der
     *                 Preis im Zug ab, wird nichts gekauft. -1 heisst ohne Bestaetigung
     */
    public Kauf kaufe(UUID spieler, Heimatwerte.Art art, int grenze, long erwartet) {
        long vorab = naechsterPreis(spieler, art, grenze);
        if (vorab < 0L) {
            return new Kauf(Kaufbescheid.OBERGRENZE, 0L, plaetze(spieler, art, grenze));
        }
        if (erwartet >= 0L && vorab != erwartet) {
            return new Kauf(Kaufbescheid.PREIS_GEAENDERT, vorab, plaetze(spieler, art, grenze));
        }
        if (steuersperre.bundkaufGesperrt(spieler)) {
            return new Kauf(Kaufbescheid.STEUERSCHULD, vorab, plaetze(spieler, art, grenze));
        }
        // Die Vorpruefung ist die tragende Zeile: Speicherzug rollt nichts zurueck.
        if (kasse.guthaben(spieler) < vorab) {
            return new Kauf(Kaufbescheid.ZU_WENIG_GELD, vorab, plaetze(spieler, art, grenze));
        }
        Kauf kauf;
        try {
            kauf = kaufeImZug(spieler, art, grenze, erwartet);
        } catch (Zug.Ungewiss ungewiss) {
            // Vielleicht gebucht: keine Platzzahl, der Spieler sieht im Verlauf nach.
            return new Kauf(Kaufbescheid.UNGEWISS, vorab, -1);
        }
        return new Kauf(kauf.bescheid(), kauf.preis(), plaetze(spieler, art, grenze));
    }

    private Kauf kaufeImZug(UUID spieler, Heimatwerte.Art art, int grenze, long erwartet) {
        return zug.fuehreAus(() -> {
            int bisher = ablage.gekauft(spieler, art);
            long preis = werte.get().naechsterPreis(art, bisher, grenze);
            if (preis < 0L) {
                return new Kauf(Kaufbescheid.OBERGRENZE, 0L, -1);
            }
            if (erwartet >= 0L && preis != erwartet) {
                return new Kauf(Kaufbescheid.PREIS_GEAENDERT, preis, -1);
            }
            if (kasse.guthaben(spieler) < preis) {
                return new Kauf(Kaufbescheid.ZU_WENIG_GELD, preis, -1);
            }
            if (!ablage.erhoeheGekauft(spieler, art, bisher)) {
                throw new IllegalStateException("Platzzaehler hat sich bewegt: " + spieler);
            }
            if (preis > 0L && !kasse.abbuchen(spieler, preis, art == Heimatwerte.Art.HEIM
                    ? Buchungsgrund.HEIMATPLATZ : Buchungsgrund.WARPPLATZ)) {
                // Wirft, damit der Zug den Zaehler zuruecknimmt.
                throw new IllegalStateException("Platzkauf nicht gedeckt trotz Pruefung: "
                        + spieler);
            }
            return new Kauf(Kaufbescheid.GEKAUFT, preis, -1);
        });
    }

    /** Das Reiseziel - ohne Grenze. */
    public Ziel ziel(UUID besitzer, Heimatwerte.Art art, String roherName) {
        return ziel(besitzer, art, roherName, 0);
    }

    /**
     * Das Reiseziel - nur ein AKTIVER Punkt ist anreisbar; ein ruhender (ueber der Grenze
     * des Besitzers) ist INAKTIV.
     */
    public Ziel ziel(UUID besitzer, Heimatwerte.Art art, String roherName, int grenze) {
        String name = norm(roherName);
        List<Heimatablage.Punkt> da = ablage.punkte(besitzer, art);
        for (int i = 0; i < da.size(); i++) {
            if (da.get(i).name().equals(name)) {
                return i < plaetze(besitzer, art, grenze)
                        ? new Ziel(Zielbescheid.DA, Optional.of(da.get(i)))
                        : new Ziel(Zielbescheid.INAKTIV, Optional.of(da.get(i)));
            }
        }
        return new Ziel(Zielbescheid.UNBEKANNT, Optional.empty());
    }
}
