package de.freimarken.paper;

import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkwerte;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * Die Statuen auf den Sockeln [09.12.2026, D2, D15]. Die Vorlagen sind 7x12x7 grosse
 * Strukturdateien, die nach SUEDEN (+Z) blicken; der Ursprung liegt unten im Nordwesten, die
 * Mitte ist Ursprung + (3, 0, 3) = {@code sockel.ort}.
 *
 * <p>Gesetzt wird hinter der Naht {@link Setzer} (StructureManager im Plugin, Attrappe in
 * den Proben): bei der Freigabe die Bloecke, beim Entfernen der Quader um den Sockel auf
 * Luft. Die Inschrift zeichnet die {@link Gedenktafel} (dieselbe Zeichenstelle); die Figur
 * zeigt NIE den Spieler.
 */
final class Statuenbau {

    static final int BREITE = 7;
    static final int HOEHE = 12;
    static final int TIEFE = 7;

    /**
     * Die EINE Liste der Bloecke, in denen niemand abgesetzt wird [D18, Pruefer 17]: passierbar,
     * aber gefaehrlich oder hemmend (Material-Namen).
     */
    static final Set<String> GEFAHR = Set.of("LAVA", "FIRE", "SOUL_FIRE", "COBWEB", "WATER",
            "POWDER_SNOW", "SWEET_BERRY_BUSH", "WITHER_ROSE", "BUBBLE_COLUMN");

    /**
     * Die EINE Liste der Boeden, auf denen niemand abgesetzt wird [D19, Pruefer 18]: fest, aber
     * schaedlich (Material-Namen) - fuer den Stand UND den Rueckfall ueber dem hoechsten Block.
     */
    static final Set<String> BODEN_GEFAHR = Set.of("MAGMA_BLOCK", "CACTUS", "CAMPFIRE",
            "SOUL_CAMPFIRE");

    /** Eine gepruefte Vorlage: Schluessel, Figur ("Wilhelm der Seefahrer") und Datei. */
    record Vorlage(String schluessel, String figur, Path datei) {
    }

    /**
     * Wohin die Datei gesetzt wird: der Setzpunkt (Ursprung nach der Drehung) und die Drehung
     * als Name von {@code StructureRotation} (NONE, CLOCKWISE_90, CLOCKWISE_180,
     * COUNTERCLOCKWISE_90).
     */
    record Setzung(int x, int y, int z, String drehung) {
    }

    /** Die Naht zur Welt. */
    interface Setzer {
        /** Setzt die Datei ohne Wesen, Mirror NONE, integrity 1. */
        void setze(Path datei, Setzung setzung);

        /** Setzt den Quader (beide Ecken eingeschlossen) auf Luft. */
        void leere(int x0, int y0, int z0, int x1, int y1, int z1);

        /**
         * Versetzt Spieler im Quader (beide Ecken eingeschlossen) auf den Stand
         * {@code (sx, sy, sz)} ausserhalb [D16, Pruefer 15] - VOR dem Setzen; ohne Welt nichts.
         */
        default void versetze(int x0, int y0, int z0, int x1, int y1, int z1, int sx, int sy,
                              int sz) {
        }

        /**
         * Wie {@link #versetze(int, int, int, int, int, int, int, int, int)}, mit dem Sockel
         * {@code platz} fuer den Satz an den Besitzer eines Begleiters [D21]. Das Plugin
         * raeumt hier ueber {@link #raeumeKasten}; ohne eigene Fassung die alte.
         */
        default void versetze(String platz, int x0, int y0, int z0, int x1, int y1, int z1,
                              int sx, int sy, int sz) {
            versetze(x0, y0, z0, x1, y1, z1, sx, sy, sz);
        }

        /**
         * Ist der Stand {@code (x, y, z)} frei [D17, Pruefer 16]: die Welt liefert die Bloecke,
         * entschieden wird in {@link #standSicher} [D18]. Ohne Welt: ja.
         */
        default boolean standFrei(int x, int y, int z) {
            return true;
        }

        /**
         * Die erste Hoehe ueber dem hoechsten Block an {@code (x, z)} - der letzte Rueckfall;
         * leer, wenn dieser Block nicht fest ist [D18, Pruefer 17]: dann versetzt niemand.
         */
        default OptionalInt ueberHoechstem(int x, int y, int z) {
            return OptionalInt.of(y);
        }

        /**
         * Steht ein Spieler ODER ein Begleiter im Quader (beide Ecken eingeschlossen) [D19,
         * Pruefer 18, D21]? Gefragt nur, wenn es keinen Zielplatz gibt - dann wird nicht
         * gesetzt. Dieselbe Liste wie beim Versetzen ({@link #imKasten}). Ohne Welt: niemand.
         */
        default boolean spielerImKasten(int x0, int y0, int z0, int x1, int y1, int z1) {
            return false;
        }

        /**
         * Steht im Quader (beide Ecken eingeschlossen) ein Block, der keine Luft ist [D26]? Die
         * Frage laedt nie: Ist ein Teil des Quaders nicht geladen, heisst es nein. Ohne Welt:
         * nein.
         */
        default boolean stehtEtwas(int x0, int y0, int z0, int x1, int y1, int z1) {
            return false;
        }
    }

    /** Was das Raeumen eines Sockels ergab [D26] - je Ausgang ein Team-Satz. */
    enum Raeumung {
        /** Der Kasten ist geleert. */
        GERAEUMT,
        /** Im Kasten stand nichts (oder der Sockel ist unbekannt) - nichts geleert. */
        NICHTS,
        /** Die Gedenkwelt ist nicht geladen. */
        WELT,
        /** Das Leeren warf - die Klage mit dem Fehlertyp steht im Protokoll. */
        WURF
    }

    /**
     * Warum eine Statue nicht baubar ist [D16, Pruefer 15] - die EINE Frage fuer den
     * Freigeben-Knopf und die Tat ({@link #hindernis}); je Fall ein eigener Satz.
     */
    enum Hindernis {
        /** Die Gedenkwelt ist nicht geladen (kein Setzer). */
        WELT,
        /** Die Vorlage fehlt oder war beim Start ungueltig. */
        VORLAGE,
        /** Kein Sockel auf der Bauseite. */
        SOCKEL
    }

    private final Map<String, Vorlage> vorlagen;
    private final Map<String, Gedenkliste.Sockelort> sockel;
    private final Setzer setzer;
    private final Logger protokoll;

    /** @param setzer {@code null}, wenn die Welt nicht geladen ist - dann keine Statue */
    Statuenbau(Map<String, Vorlage> vorlagen, Map<String, Gedenkliste.Sockelort> sockel,
               Setzer setzer, Logger protokoll) {
        this.vorlagen = vorlagen == null ? Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(vorlagen));
        this.sockel = sockel == null ? Map.of() : Map.copyOf(sockel);
        this.setzer = setzer;
        this.protokoll = protokoll;
    }

    /** DIE Weiche der Statue: Welt, Sockel und mindestens eine gueltige Vorlage. */
    boolean offen() {
        return setzer != null && !sockel.isEmpty() && !vorlagen.isEmpty();
    }

    /** Die gueltigen Vorlagen in ihrer Reihenfolge. */
    List<Vorlage> vorlagen() {
        return List.copyOf(vorlagen.values());
    }

    /** Die Figur einer Vorlage - oder der Schluessel, wenn es sie nicht (mehr) gibt. */
    String figur(String vorlage) {
        Vorlage v = vorlage == null ? null : vorlagen.get(vorlage);
        return v == null ? String.valueOf(vorlage) : v.figur();
    }

    /**
     * Die EINE Drehrechnung: Die Datei blickt nach Sueden, also ist die Wirkdrehung
     * {@code drehung + 180} (mod 360). Der Setzpunkt liegt so, dass die Mitte der Datei auf
     * {@code ort} faellt.
     */
    static Setzung setzung(int x, int y, int z, int drehung) {
        int wirk = Math.floorMod(drehung + 180, 360);
        return switch (wirk) {
            case 0 -> new Setzung(x - 3, y, z - 3, "NONE");
            case 90 -> new Setzung(x + 3, y, z - 3, "CLOCKWISE_90");
            case 180 -> new Setzung(x + 3, y, z + 3, "CLOCKWISE_180");
            case 270 -> new Setzung(x - 3, y, z + 3, "COUNTERCLOCKWISE_90");
            default -> throw new IllegalArgumentException("Keine Drehung: " + drehung);
        };
    }

    /**
     * DIE Frage vor der Freigabe [D16, Pruefer 15]: {@code null}, wenn eine Statue nach
     * {@code vorlage} gebaut werden kann (Welt, gueltige Vorlage, Sockel) - sonst das
     * Hindernis. Die Sockel der Bauseite und {@code Gedenkwerte.sockel()} kommen aus
     * derselben Lesung (Gedenkliste.sockel), also genuegt "mindestens einer".
     */
    Hindernis hindernis(String vorlage) {
        if (setzer == null) {
            return Hindernis.WELT;
        }
        if (vorlage == null || !vorlagen.containsKey(vorlage)) {
            return Hindernis.VORLAGE;
        }
        return sockel.isEmpty() ? Hindernis.SOCKEL : null;
    }

    /**
     * Ein Platz zum Leben? [D18, Pruefer 17] Fuss- und Kopfblock passierbar und nicht in
     * {@link #GEFAHR}, der Boden darunter sicher ({@link #bodenSicher}). Die Welt gibt nur die
     * Bloecke herein.
     */
    static boolean standSicher(boolean fussPassierbar, String fuss, boolean kopfPassierbar,
                               String kopf, boolean bodenFest, String boden) {
        return fussPassierbar && kopfPassierbar && bodenSicher(bodenFest, boden)
                && !GEFAHR.contains(fuss) && !GEFAHR.contains(kopf);
    }

    /** Ein Boden zum Stehen [D19, Pruefer 18]: fest und nicht in {@link #BODEN_GEFAHR}. */
    static boolean bodenSicher(boolean fest, String boden) {
        return fest && !BODEN_GEFAHR.contains(boden);
    }

    /** Der Quader um den Sockel: {x0, y0, z0, x1, y1, z1} (beide Ecken eingeschlossen). */
    static int[] kasten(int x, int y, int z) {
        return new int[] {x - 3, y, z - 3, x + 3, y + HOEHE - 1, z + 3};
    }

    /**
     * Der freie Stand fuer Spieler aus dem Kasten [D16]: zwei Bloecke vor der Kastenkante in
     * Blickrichtung der Figur (die Datei blickt nach Sueden, gedreht um {@code drehung}), auf
     * der Hoehe des Sockels.
     */
    static int[] stand(int x, int y, int z, int drehung) {
        return switch (Math.floorMod(drehung, 360)) {
            case 0 -> new int[] {x, y, z - 5};
            case 90 -> new int[] {x + 5, y, z};
            case 180 -> new int[] {x, y, z + 5};
            case 270 -> new int[] {x - 5, y, z};
            default -> throw new IllegalArgumentException("Keine Drehung: " + drehung);
        };
    }

    /**
     * Der Zielplatz fuer Spieler aus dem Kasten [D17, Pruefer 16]: zuerst der {@link #stand}
     * in Blickrichtung, dann die anderen drei Seiten (je 90 Grad weiter) - der erste, den
     * {@code welt} frei nennt (Fuss, Kopf, Boden). Ist keiner frei, die erste Seite auf der
     * Hoehe ueber dem hoechsten Block - aber nur auf festem Grund [D18]; sonst {@code null}.
     */
    static int[] zielplatz(int x, int y, int z, int drehung, Setzer welt) {
        int[] erste = stand(x, y, z, drehung);
        for (int schritt = 0; schritt < 4; schritt++) {
            int[] p = stand(x, y, z, Math.floorMod(drehung + 90 * schritt, 360));
            if (welt.standFrei(p[0], p[1], p[2])) {
                return p;
            }
        }
        OptionalInt oben = welt.ueberHoechstem(erste[0], erste[1], erste[2]);
        return oben.isPresent() ? new int[] {erste[0], oben.getAsInt(), erste[2]} : null;
    }

    /**
     * Ein misslungener Bau [D18]: die Art und der Grund fuer das Team (bei {@link
     * Fehlschlag#WURF} Fehlertyp und Meldung, sonst leer). {@code null} aus {@link #baue}
     * heisst: gesetzt.
     */
    record Misslungen(Fehlschlag art, String grund) {
    }

    /** Warum ein Bau nicht gelang [D18]. */
    enum Fehlschlag {
        /** Keine Statue (Art) oder kein Eintrag. */
        KEINE,
        /** Die Gedenkwelt ist nicht geladen. */
        WELT,
        /** Die Vorlage fehlt. */
        VORLAGE,
        /** Der Sockel des Eintrags fehlt. */
        SOCKEL,
        /** Das Setzen warf - der Grund steht im Protokoll. */
        WURF,
        /** Spieler oder Begleiter im Kasten, kein sicherer Stand daneben [D19, D22]. */
        STAND
    }

    /**
     * Baut die Statue eines stehenden Eintrags - DER Bau fuer die Freigabe und [neu setzen]
     * [D18]; {@code anlass} steht in jeder Protokollzeile. {@code null} heisst gesetzt, sonst
     * {@link Misslungen} (mit Protokollzeile).
     */
    Misslungen baue(Gedenkablage.Eintrag e, String anlass) {
        if (e == null || !Gedenkwerte.STATUE.equals(e.art())) {
            return new Misslungen(Fehlschlag.KEINE, "");
        }
        String wer = "Statue Nr. " + e.id() + " [" + anlass + "]";
        if (setzer == null) {
            melde(wer + ": Gedenkwelt nicht geladen - nichts gesetzt.");
            return new Misslungen(Fehlschlag.WELT, "");
        }
        Vorlage v = vorlagen.get(e.vorlage());
        Gedenkliste.Sockelort s = e.platz() == null ? null : sockel.get(e.platz());
        if (v == null || s == null) {
            melde(wer + ": Vorlage " + e.vorlage() + " oder Sockel " + e.platz()
                    + " fehlt - nichts gesetzt.");
            return new Misslungen(v == null ? Fehlschlag.VORLAGE : Fehlschlag.SOCKEL, "");
        }
        try {
            int[] k = kasten(s.x(), s.y(), s.z());
            int[] hin = zielplatz(s.x(), s.y(), s.z(), s.drehung(), setzer);
            if (hin == null) {
                // [D19, Pruefer 18] Ohne Zielplatz nur bauen, wenn niemand im Kasten steht -
                // sonst wird er eingeschlossen. Das Team setzt spaeter mit [neu setzen].
                if (setzer.spielerImKasten(k[0], k[1], k[2], k[3], k[4], k[5])) {
                    // [D22] Seit D21 zaehlen auch Begleiter im Kasten - der Wortlaut nennt sie.
                    melde(wer + ": kein sicherer Stand neben dem Sockel und kein fester Boden"
                            + " oben, Spieler oder Begleiter im Kasten - Statue nicht gesetzt.");
                    return new Misslungen(Fehlschlag.STAND, "");
                }
                melde(wer + ": kein sicherer Stand neben dem Sockel und kein fester Boden oben"
                        + " - niemand im Kasten, gesetzt ohne Versetzen.");
            } else {
                setzer.versetze(e.platz(), k[0], k[1], k[2], k[3], k[4], k[5], hin[0], hin[1],
                        hin[2]);
            }
            setzer.setze(v.datei(), setzung(s.x(), s.y(), s.z(), s.drehung()));
            if (protokoll != null) {
                protokoll.info(wer + ": gesetzt auf " + e.platz() + ".");
            }
            return null;
        } catch (RuntimeException fehler) {
            String grund = fehler.getClass().getSimpleName() + ": " + fehler.getMessage();
            melde(wer + " nicht gesetzt (" + grund + ") - die Statue steht im Buch, der Sockel"
                    + " ist leer; Vorlage und Welt pruefen.");
            return new Misslungen(Fehlschlag.WURF, grund);
        }
    }

    /** Leert den Quader 7x12x7 um den Sockel eines Eintrags. */
    boolean raeume(Gedenkablage.Eintrag e) {
        if (e == null || !Gedenkwerte.STATUE.equals(e.art())) {
            return false;
        }
        return leereSockel(e.platz(), "Statue Nr. " + e.id()) == Raeumung.GERAEUMT;
    }

    /** Die Sockel der Bauseite, alphabetisch [D26] - fuer die Reste auf der Team-Seite. */
    List<String> sockelnamen() {
        return sockel.keySet().stream().sorted().toList();
    }

    /**
     * DIE Frage "steht auf dem Sockel noch etwas?" [D26]: Welt da, Sockel bekannt, und im
     * Kasten ({@link #kasten}, genau der Quader, den das Raeumen leert) steht ein Block - ohne
     * zu laden ({@link Setzer#stehtEtwas}). Wirft die Frage: eine Klage, und nein.
     */
    boolean stehtEtwas(String platz) {
        Gedenkliste.Sockelort s = platz == null ? null : sockel.get(platz);
        if (setzer == null || s == null) {
            return false;
        }
        int[] k = kasten(s.x(), s.y(), s.z());
        try {
            return setzer.stehtEtwas(k[0], k[1], k[2], k[3], k[4], k[5]);
        } catch (RuntimeException fehler) {
            melde("Sockel " + platz + ": Kasten nicht lesbar (" + fehler.getClass()
                    .getSimpleName() + ": " + fehler.getMessage() + ").");
            return false;
        }
    }

    /**
     * Raeumt die Reste auf einem Sockel ohne stehende Statue [D26] - ueber DENSELBEN Weg wie
     * das Entfernen ({@link #leereSockel}); kein Buch, kein Geld. Ob der Sockel frei ist,
     * entscheidet der Aufrufer aus dem frisch gelesenen Buch.
     */
    Raeumung raeumeReste(String platz) {
        if (setzer == null) {
            return Raeumung.WELT;
        }
        if (!stehtEtwas(platz)) {
            return Raeumung.NICHTS;
        }
        return leereSockel(platz, "Sockel " + platz + " [raeumen]");
    }

    /**
     * DIE Stelle, die den Kasten eines Sockels leert [D15, D26] - fuer das Entfernen und fuer
     * [raeumen]. {@code wer} steht in jeder Protokollzeile; ein Wurf gibt genau eine Klage
     * mit dem Fehlertyp.
     */
    private Raeumung leereSockel(String platz, String wer) {
        if (setzer == null) {
            melde(wer + ": Gedenkwelt nicht geladen - nichts geleert.");
            return Raeumung.WELT;
        }
        Gedenkliste.Sockelort s = platz == null ? null : sockel.get(platz);
        if (s == null) {
            melde(wer + ": Sockel " + platz + " fehlt - nichts geleert.");
            return Raeumung.NICHTS;
        }
        try {
            int[] k = kasten(s.x(), s.y(), s.z());
            setzer.leere(k[0], k[1], k[2], k[3], k[4], k[5]);
            return Raeumung.GERAEUMT;
        } catch (RuntimeException fehler) {
            melde(wer + " nicht geleert (" + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ").");
            return Raeumung.WURF;
        }
    }

    /**
     * Die Haken der Kastenregel [D21, Gutachten 12] - im Plugin die Begleiterwache und Bukkit,
     * in den Proben eine Attrappe. Die Signaturen folgen der Begleiterwache.
     */
    interface Kastenhaken<W> {
        /** Ist das Wesen ein Begleiter (markiert)? */
        boolean istBegleiter(W w);

        /** Ist es der aktive Begleiter seines Besitzers? */
        boolean istAktiv(W w);

        /** Ist es ein Haustier (nach der Marke)? */
        boolean istTier(W w);

        /** Der Besitzer aus der Marke - leer bei einem kaputten Wert. */
        Optional<UUID> besitzer(W w);

        /** Das Pferd des Besitzers heim (Begleiterwache.heim). */
        void heim(UUID besitzer, Begleiterwache.Grund grund);

        /** Das Haustier des Besitzers heim (Begleiterwache.heimTier). */
        void heimTier(UUID besitzer, Begleiterwache.Grund grund);

        /** Ein markiertes, nicht aktives Wesen weg. */
        void entferne(W w);

        /** Einen Spieler auf den Stand ausserhalb. */
        void teleportiere(W w);

        /** Der Satz an den Besitzer (online) - je Besitzer einmal. */
        void melde(UUID besitzer);
    }

    /**
     * DIE Kastenliste [D21, Gutachten 12]: aus den Wesen am Quader die Spieler, deren Standort
     * drin liegt ({@code spielerDrin}), UND jeder Begleiter ({@code istBegleiter}; das Plugin
     * reicht dafuer die Wesen, deren Umriss den Quader schneidet). Versetzen und
     * spielerImKasten fragen beide diese Liste.
     */
    static <W> List<W> imKasten(Collection<? extends W> nahe, Predicate<W> spielerDrin,
                                Predicate<W> istBegleiter) {
        List<W> drin = new ArrayList<>();
        for (W w : nahe) {
            if (spielerDrin.test(w) || istBegleiter.test(w)) {
                drin.add(w);
            }
        }
        return drin;
    }

    /**
     * DIE Kastenregel [D21, Gutachten 12]: ERST jeder Begleiter heim, DANN jeder andere
     * (Spieler) auf den Stand - sonst steigt der Reiter ab und das Pferd bleibt im Kasten. Das
     * aktive Wesen geht ueber seinen Besitzer heim (Haustier heimTier, sonst heim; Grund
     * BEFEHL: ohne Abklingzeit, ohne Verletzung), ein fremdes markiertes wird entfernt. Jeder
     * Besitzer hoert es EINMAL ({@code melde}).
     */
    static <W> void raeumeKasten(List<W> drin, Kastenhaken<W> h) {
        Set<UUID> besitzer = new LinkedHashSet<>();
        for (W w : drin) {
            if (!h.istBegleiter(w)) {
                continue;
            }
            Optional<UUID> wer = h.istAktiv(w) ? h.besitzer(w) : Optional.empty();
            if (wer.isEmpty()) {
                h.entferne(w);
            } else if (h.istTier(w)) {
                h.heimTier(wer.get(), Begleiterwache.Grund.BEFEHL);
                besitzer.add(wer.get());
            } else {
                h.heim(wer.get(), Begleiterwache.Grund.BEFEHL);
                besitzer.add(wer.get());
            }
        }
        for (W w : drin) {
            if (!h.istBegleiter(w)) {
                h.teleportiere(w);
            }
        }
        besitzer.forEach(h::melde);
    }

    /** Eine Warnzeile ins Protokoll - auch fuer die Merke des Stifters [D20]. */
    void melde(String zeile) {
        if (protokoll != null) {
            protokoll.warning(zeile);
        }
    }
}
