package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * EINE Rennstrecke in Altfurt - die Regatta im Hafen oder das Jump and Run vor dem Osttor
 * (Entscheidung des Bauherrn vom 05.12.2026).
 *
 * <p><b>Was es gibt, steht in der {@code config.yml}</b> unter {@code rennen.strecken},
 * geschrieben von der Bauseite ({@code rennen.json} ueber {@code einmessen.js}). Ab Werk
 * steht dort keine Strecke: Eine Strecke ist ein gebauter Kurs, und ein Kurs auf einem
 * leeren Platz waere einer, den niemand faehrt.
 *
 * <p><b>Der Name ist der Schluessel der Bestzeiten und bleibt fuer immer gleich.</b> Unter
 * ihm stehen die Zeiten jedes Spielers und die Marke "erstes Ziel"; eine umbenannte Strecke
 * waere fuer jeden eine neue - und zahlte das erste Ziel ein zweites Mal.
 *
 * <p><b>Die Tore zaehlen nur in ihrer Reihenfolge</b>, und das Ziel erst nach dem letzten.
 * Darum darf das Ziel derselbe Quader sein wie der Start (eine Runde), und darum braucht
 * jede Strecke MINDESTENS EIN Tor: Ohne Tor laege das Ziel im Start, und der Lauf waere
 * fertig, bevor er begonnen hat.
 *
 * @param schluessel der Name, klein, ohne Umlaute
 * @param art        Boot oder Lauf
 * @param titel      die Ueberschrift in jeder Meldung, hoechstens
 *                   {@link #HOECHSTE_TITELLAENGE} Zeichen
 * @param start      wo man das Rennen beginnt (Boot: der Anleger, Lauf: die Startplattform)
 * @param boote      die Liegeplaetze, an denen das Plugin ein Boot setzt - nur bei Boot,
 *                   dort mindestens einer
 * @param tore       die Kontrollpunkte in ihrer Reihenfolge, mindestens einer
 * @param ziel       das Ziel - zaehlt nur nach dem letzten Tor
 * @param absturz    nur bei Lauf: wer darunter faellt, kommt zum letzten Kontrollpunkt
 * @param ausstieg   nur bei Boot: wo der Fahrer nach Ziel oder Abbruch trocken an Land
 *                   steht - leer heisst: am Startbereich, auf dem ersten festen Block ueber
 *                   dem Wasser
 * @param aufwinde   nur beim Ringflug: die Aufwindzonen [06.12.2026]
 */
public record Rennstrecke(String schluessel, Art art, String titel, Quader start,
                          List<Punkt> boote, List<Tor> tore, Quader ziel,
                          OptionalInt absturz, Optional<Punkt> ausstieg,
                          List<Aufwind> aufwinde) {

    /** So lang darf ein Name sein - so lang ist die Spalte in der Ablage. */
    public static final int HOECHSTE_SCHLUESSELLAENGE = 32;

    /** So lang darf ein Titel sein - er steht in einer Chatzeile mit Zeiten dahinter. */
    public static final int HOECHSTE_TITELLAENGE = 30;

    /** Welche Zeichen ein Name tragen darf - dasselbe Muster wie bei einem Fundstueck. */
    public static final String MUSTER = "[a-z][a-z0-9_-]*";

    /** So viele Tore darf eine Strecke hoechstens haben - eine Schranke gegen eine kaputte Datei. */
    public static final int HOECHSTE_TORE = 64;

    /** So viele Liegeplaetze hoechstens - mehr Boote setzt kein Rennen auf einmal. */
    public static final int HOECHSTE_BOOTE = 16;

    /**
     * So viele Bloecke darf ein Bereich (Start, Tor, Ziel) hoechstens umfassen - 64 x 64 x 64.
     *
     * <p>Ein Tor ist eine Bojengasse, ein Ziel eine Linie, ein Start ein Anleger - kein
     * Stadtteil. Ein vertippter Riesenquader liesse ein Tor ueberall zaehlen; die Grenze
     * macht aus dem Tippfehler eine Klage beim Start.
     */
    public static final long HOECHSTE_BLOECKE = 64L * 64L * 64L;

    /** Die hoechste Abschnittsnummer eines Laufs - der Kurs hat drei: leicht, mittel, schwer. */
    public static final int HOECHSTER_ABSCHNITT = 3;

    /** Der kleinste und der groesste Faktor eines Schubrings im Ringflug [06.12.2026]. */
    public static final double KLEINSTER_SCHUB = 1.0;
    public static final double HOECHSTER_SCHUB = 3.0;

    /** So viele Aufwindzonen hoechstens - eine Schranke gegen eine kaputte Datei. */
    public static final int HOECHSTE_AUFWINDE = 32;

    /** Die groesste Staerke eines Aufwinds - Bloecke je Takt nach oben (siehe config.yml). */
    public static final double HOECHSTER_AUFWIND = 1.5;

    /**
     * Ein Aufwind des Ringflugs [06.12.2026] - ein Quader, in dem ein Gleitender nach oben
     * gedrueckt wird.
     *
     * @param bereich der Quader (eine Saeule darf hoch sein - hoechstens
     *                {@link #HOECHSTE_BLOECKE} Bloecke)
     * @param staerke 0 heisst: der Wert aus {@code rennen.flug.aufwind-staerke}; sonst bis
     *                {@link #HOECHSTER_AUFWIND}
     */
    public record Aufwind(Quader bereich, double staerke) {

        public Aufwind {
            if (bereich == null) {
                throw new IllegalArgumentException("Ein Aufwind braucht einen Bereich");
            }
            if (!(staerke >= 0.0 && staerke <= HOECHSTER_AUFWIND)) {
                throw new IllegalArgumentException("Ein Aufwind hat die Staerke " + staerke
                        + " - erlaubt sind 0 (Vorgabe) bis " + HOECHSTER_AUFWIND + ".");
            }
        }
    }

    /** Boot oder Lauf. */
    public enum Art {

        /** Mit dem Boot durch die Bojentore im Hafen. */
        BOOT("boot"),

        /** Zu Fuss ueber den Kurs - das Jump and Run. */
        LAUF("lauf"),

        /**
         * Auf einem geliehenen Pferd durch die Tore der Koppel [06.12.2026]. Die Plaetze in
         * {@code boote} sind hier die Pferdeplaetze im Startbereich.
         */
        PFERD("pferd"),

        /** Mit einer geliehenen Elytra durch die Ringe am Wolkenturm - reiner Gleitflug. */
        FLUG("flug"),

        /**
         * Der Schiessstand: Die {@code tore} sind hier die Scheiben (je ein Block, beliebige
         * Reihenfolge), ein Ziel gibt es nicht - alle getroffen ist das Ziel.
         */
        SCHIESSEN("schiessen");

        private final String schluessel;

        Art(String schluessel) {
            this.schluessel = schluessel;
        }

        /** Das Wort in der Datei. */
        public String schluessel() {
            return schluessel;
        }

        /** Ob die Strecke Plaetze fuer ein Fahrzeug braucht - Boot oder Pferd. */
        public boolean mitPlaetzen() {
            return this == BOOT || this == PFERD;
        }

        /** Die Art zu diesem Wort - leer, wenn es sie nicht gibt. */
        public static Optional<Art> ausSchluessel(String roh) {
            String wort = roh == null ? "" : roh.trim().toLowerCase(Locale.ROOT);
            for (Art art : values()) {
                if (art.schluessel.equals(wort)) {
                    return Optional.of(art);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * Ein Punkt mit Blickrichtung - ein Liegeplatz oder ein Ruecksetzpunkt.
     *
     * @param blick die Blickrichtung in Grad, wie Minecraft sie zaehlt: 0 Sueden, 90 Westen,
     *              180 Norden, 270 Osten
     */
    public record Punkt(int x, int y, int z, float blick) {

        public Punkt {
            if (!Float.isFinite(blick)) {
                throw new IllegalArgumentException("Eine Blickrichtung ist eine Zahl in Grad,"
                        + " nicht " + blick);
            }
        }
    }

    /**
     * Ein Tor - ein Kontrollpunkt.
     *
     * @param bereich   der Quader, den man durchfahren oder erreichen muss
     * @param zurueck   nur bei Lauf: wohin ein Absturz nach diesem Tor fuehrt
     * @param abschnitt nur bei Lauf: 1 bis {@link #HOECHSTER_ABSCHNITT}; bei Boot 0
     * @param schub     nur beim Ringflug: 0 kein Schub, sonst der Faktor auf die
     *                  Geschwindigkeit beim Durchfliegen (ein Schubring)
     */
    public record Tor(Quader bereich, Optional<Punkt> zurueck, int abschnitt, double schub) {

        /** Ein Tor ohne Schub - Boot, Lauf, Pferd und ein gewoehnlicher Ring. */
        public Tor(Quader bereich, Optional<Punkt> zurueck, int abschnitt) {
            this(bereich, zurueck, abschnitt, 0.0);
        }

        public Tor {
            if (bereich == null || zurueck == null) {
                throw new IllegalArgumentException("Ein Tor braucht einen Bereich; kein"
                        + " Ruecksetzpunkt ist Optional.empty(), nicht null");
            }
            if (!(schub == 0.0 || (schub >= KLEINSTER_SCHUB && schub <= HOECHSTER_SCHUB))) {
                throw new IllegalArgumentException("Ein Schubring hat den Faktor " + schub
                        + " - erlaubt sind " + KLEINSTER_SCHUB + " bis " + HOECHSTER_SCHUB
                        + ", 0 heisst kein Schub.");
            }
        }

        /**
         * Ein Ring des Ringflugs [06.12.2026] - mit Ruecksetzpunkt in freier Luft (leer: der
         * eines frueheren Ringes gilt), Abschnitt (0 bis {@link #HOECHSTER_ABSCHNITT}) und
         * Schub (0 keiner, sonst der Faktor auf die Geschwindigkeit beim Durchfliegen).
         */
        public static Tor flug(Quader bereich, Punkt zurueck, int abschnitt, double schub) {
            return new Tor(bereich, Optional.ofNullable(zurueck), abschnitt, schub);
        }

        /** Ob dieses Tor ein Schubring ist. */
        public boolean schubring() {
            return schub > 0.0;
        }

        /** Ein Tor einer Bootsstrecke - ohne Ruecksetzpunkt und ohne Abschnitt. */
        public static Tor boot(Quader bereich) {
            return new Tor(bereich, Optional.empty(), 0);
        }

        /** Ein Kontrollpunkt eines Laufs. */
        public static Tor lauf(Quader bereich, Punkt zurueck, int abschnitt) {
            return new Tor(bereich, Optional.ofNullable(zurueck), abschnitt);
        }
    }

    /** Eine Strecke ohne eigenen Ausstieg. */
    public Rennstrecke(String schluessel, Art art, String titel, Quader start,
                       List<Punkt> boote, List<Tor> tore, Quader ziel, OptionalInt absturz) {
        this(schluessel, art, titel, start, boote, tore, ziel, absturz, Optional.empty());
    }

    /** Eine Strecke ohne Aufwinde - alles ausser einem Ringflug mit Aufwindzonen. */
    public Rennstrecke(String schluessel, Art art, String titel, Quader start,
                       List<Punkt> boote, List<Tor> tore, Quader ziel, OptionalInt absturz,
                       Optional<Punkt> ausstieg) {
        this(schluessel, art, titel, start, boote, tore, ziel, absturz, ausstieg, List.of());
    }

    public Rennstrecke {
        if (schluessel == null || schluessel.isBlank()) {
            throw new IllegalArgumentException("Eine Strecke ohne Namen - der Name ist ihr"
                    + " Schluessel bei den Bestzeiten");
        }
        schluessel = schluessel.trim().toLowerCase(Locale.ROOT);
        if (!schluessel.matches(MUSTER)) {
            throw new IllegalArgumentException("Der Name \"" + schluessel + "\" taugt nicht:"
                    + " erlaubt sind Kleinbuchstaben, Ziffern, Unterstrich und Bindestrich,"
                    + " und beginnen muss er mit einem Buchstaben.");
        }
        if (schluessel.length() > HOECHSTE_SCHLUESSELLAENGE) {
            throw new IllegalArgumentException("Der Name \"" + schluessel + "\" ist laenger"
                    + " als " + HOECHSTE_SCHLUESSELLAENGE + " Zeichen - so lang ist die"
                    + " Spalte in der Ablage.");
        }
        if (art == null || start == null || ziel == null || boote == null || tore == null
                || absturz == null || ausstieg == null || aufwinde == null) {
            throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" braucht"
                    + " Art, Start, Tore und Ziel.");
        }
        if (titel == null || titel.isBlank()) {
            throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" hat keinen"
                    + " Titel - er steht in jeder Meldung.");
        }
        titel = titel.strip();
        if (titel.codePointCount(0, titel.length()) > HOECHSTE_TITELLAENGE) {
            throw new IllegalArgumentException("Der Titel von \"" + schluessel + "\" ist"
                    + " laenger als " + HOECHSTE_TITELLAENGE + " Zeichen: " + titel);
        }
        if (titel.indexOf('\n') >= 0 || titel.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Der Titel von \"" + schluessel + "\" traegt"
                    + " einen Zeilenumbruch - er steht in EINER Chatzeile.");
        }
        pruefeGroesse(schluessel, "start", start);
        pruefeGroesse(schluessel, "ziel", ziel);
        // Ein Lauf ohne Tor [06.12.2026]: das Labyrinth - Torbogen bis Mittelplatz. Das geht
        // nur, wenn Ziel und Start sich nicht beruehren; sonst waere der Lauf fertig, bevor
        // er begonnen hat.
        if (tore.isEmpty() && (art != Art.LAUF || ziel.schneidet(start))) {
            throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" hat kein"
                    + " Tor. Ohne Tor zaehlte das Ziel sofort - und darf es derselbe Quader"
                    + " sein wie der Start, waere der Lauf fertig, bevor er begonnen hat."
                    + " Ohne Tore geht nur ein Lauf, dessen Ziel den Start nicht beruehrt.");
        }
        if (tore.size() > HOECHSTE_TORE) {
            throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" hat "
                    + tore.size() + " Tore, erlaubt sind hoechstens " + HOECHSTE_TORE + ".");
        }
        List<Tor> geprueft = new ArrayList<>();
        for (int nummer = 0; nummer < tore.size(); nummer++) {
            Tor tor = tore.get(nummer);
            if (tor == null) {
                throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" hat"
                        + " ein leeres Tor an Stelle " + (nummer + 1) + ".");
            }
            pruefeGroesse(schluessel, "tore[" + (nummer + 1) + "]", tor.bereich());
            if (art == Art.LAUF) {
                if (tor.zurueck().isEmpty()) {
                    throw new IllegalArgumentException("Tor " + (nummer + 1) + " der Strecke"
                            + " \"" + schluessel + "\" hat keinen zurueck-Punkt - wer danach"
                            + " faellt, haette keinen Ort, an dem er weitermacht.");
                }
                if (tor.abschnitt() < 1 || tor.abschnitt() > HOECHSTER_ABSCHNITT) {
                    throw new IllegalArgumentException("Tor " + (nummer + 1) + " der Strecke"
                            + " \"" + schluessel + "\" hat den Abschnitt " + tor.abschnitt()
                            + " - erlaubt sind 1 bis " + HOECHSTER_ABSCHNITT + ".");
                }
                // Ein Kontrollpunkt des Laufs hat keinen Schub.
                geprueft.add(new Tor(tor.bereich(), tor.zurueck(), tor.abschnitt()));
            } else if (art == Art.FLUG) {
                // Der Ringflug mit Etappen [06.12.2026]: Ruecksetzpunkt und Abschnitt duerfen
                // fehlen (dann gilt der eines frueheren Ringes), der Schub auch.
                if (tor.abschnitt() < 0 || tor.abschnitt() > HOECHSTER_ABSCHNITT) {
                    throw new IllegalArgumentException("Ring " + (nummer + 1) + " der Strecke"
                            + " \"" + schluessel + "\" hat den Abschnitt " + tor.abschnitt()
                            + " - erlaubt sind 0 bis " + HOECHSTER_ABSCHNITT + ".");
                }
                geprueft.add(tor);
            } else {
                // Ein Boot wird nie zurueckgesetzt: Wer aussteigt, hat aufgegeben.
                geprueft.add(Tor.boot(tor.bereich()));
            }
        }
        tore = List.copyOf(geprueft);
        if (art != Art.FLUG && !aufwinde.isEmpty()) {
            throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" hat"
                    + " Aufwinde - die gibt es nur beim Ringflug.");
        }
        if (aufwinde.size() > HOECHSTE_AUFWINDE) {
            throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" hat "
                    + aufwinde.size() + " Aufwinde, erlaubt sind hoechstens "
                    + HOECHSTE_AUFWINDE + ".");
        }
        for (int nummer = 0; nummer < aufwinde.size(); nummer++) {
            if (aufwinde.get(nummer) == null) {
                throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" hat"
                        + " einen leeren Aufwind an Stelle " + (nummer + 1) + ".");
            }
            pruefeGroesse(schluessel, "aufwinde[" + (nummer + 1) + "]",
                    aufwinde.get(nummer).bereich());
        }
        aufwinde = List.copyOf(aufwinde);
        if (art != Art.LAUF && absturz.isPresent()) {
            throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\""
                    + " hat eine Absturzhoehe - die gibt es nur bei einem Lauf.");
        }
        if (art != Art.BOOT && ausstieg.isPresent()) {
            throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" hat einen"
                    + " Ausstieg - den gibt es nur auf einer Bootsstrecke.");
        }
        if (art == Art.SCHIESSEN) {
            for (Tor scheibe : tore) {
                if (scheibe.bereich().bloecke() != 1L) {
                    throw new IllegalArgumentException("Eine Scheibe des Schiessstands \""
                            + schluessel + "\" ist mehr als ein Block: "
                            + scheibe.bereich().alsText());
                }
            }
        }
        if (art.mitPlaetzen()) {
            if (boote.isEmpty()) {
                throw new IllegalArgumentException("Die Bootsstrecke \"" + schluessel + "\""
                        + " hat keinen Liegeplatz - es gaebe kein Boot.");
            }
            if (boote.size() > HOECHSTE_BOOTE) {
                throw new IllegalArgumentException("Die Bootsstrecke \"" + schluessel + "\""
                        + " hat " + boote.size() + " Liegeplaetze, erlaubt sind hoechstens "
                        + HOECHSTE_BOOTE + ".");
            }
            for (Punkt platz : boote) {
                if (platz == null) {
                    throw new IllegalArgumentException("Die Bootsstrecke \"" + schluessel
                            + "\" hat einen leeren Liegeplatz.");
                }
            }
            boote = List.copyOf(boote);
        } else {
            if (!boote.isEmpty()) {
                throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" hat"
                        + " Liegeplaetze - Plaetze gibt es nur fuer Boot und Pferd.");
            }
            boote = List.of();
        }
    }

    private static void pruefeGroesse(String schluessel, String was, Quader bereich) {
        if (bereich == null) {
            throw new IllegalArgumentException("Die Strecke \"" + schluessel + "\" hat keinen"
                    + " Bereich " + was + ".");
        }
        if (bereich.bloecke() > HOECHSTE_BLOECKE) {
            throw new IllegalArgumentException("Der Bereich " + was + " der Strecke \""
                    + schluessel + "\" hat " + bereich.bloecke() + " Bloecke, erlaubt sind "
                    + HOECHSTE_BLOECKE + ". Ein Tor ist eine Gasse und kein Stadtteil.");
        }
    }

    /** Wie viele Tore die Strecke hat. */
    public int anzahlTore() {
        return tore.size();
    }

    /**
     * Die Nummer der Scheibe an diesem Block (0-basiert) - oder -1. Nur beim Schiessstand;
     * -1 ist hier sicher, denn eine Nummer ist nie negativ.
     */
    public int scheibeAn(int x, int y, int z) {
        if (art != Art.SCHIESSEN) {
            return -1;
        }
        for (int nummer = 0; nummer < tore.size(); nummer++) {
            if (tore.get(nummer).bereich().enthaelt(x, y, z)) {
                return nummer;
            }
        }
        return -1;
    }

    /** Ob dieser Block im Startbereich liegt. */
    public boolean imStart(int x, int y, int z) {
        return start.enthaelt(x, y, z);
    }

    /** Der Aufwind an diesem Block - der erste, der ihn enthaelt, oder leer. */
    public Optional<Aufwind> aufwindAn(int x, int y, int z) {
        for (Aufwind aufwind : aufwinde) {
            if (aufwind.bereich().enthaelt(x, y, z)) {
                return Optional.of(aufwind);
            }
        }
        return Optional.empty();
    }
}
