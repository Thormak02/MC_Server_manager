package de.freimarken.paper;

import de.freimarken.kern.Berufsstufenwerte;
import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitsregel;
import de.freimarken.kern.Faehigkeitswerte;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Die Berufsfaehigkeiten [08.12.2026, E2, J2]: {@link #aktiviere} ist der EINE Weg - die
 * Geste ({@link Faehigkeitswache}) und {@code /beruf faehigkeit <name>} rufen beide ihn.
 * Entschieden wird in {@link Faehigkeitsregel}; hier wird nur gesammelt, gemerkt, gesagt.
 *
 * <p>Abklingzeit im Spieler-PDC (ueberlebt Neustart, keine Datenbank); was gerade WIRKT,
 * ist fluechtig und endet bei Tod, Weltwechsel und Abmelden ({@link #beendeAlle}).
 */
final class Faehigkeiten {

    /** Die Bukkit-Seite: Merker im Spieler, Ort, Wirkungen, Zeitgeber. */
    interface Hand {
        /** Ab wann die Art wieder bereit ist - {@code null}, wenn nichts gemerkt ist. */
        Instant bereitAb(Player wer, Faehigkeitsart art);

        void merkeBereitAb(Player wer, Faehigkeitsart art, Instant ab);

        /** Wo er steht: Arbeitswelt, Stadtfrieden, Zutritt. */
        Faehigkeitsregel.Lage lage(Player wer);

        /** Die Wirkung beginnt. */
        void starte(Player wer, Faehigkeitsart art, Faehigkeitswerte.Einstellung e);

        /**
         * Der Ende-Haken je Wirkung: Sie endet - auch, wenn sie nie begann. Der Grund sagt,
         * warum (eine Wirkung mit Leihgabe oder offener Ansicht raeumt bei jedem auf).
         */
        void beende(Player wer, Faehigkeitsart art, Endgrund grund);

        /** Fuehrt {@code was} nach so vielen Ticks aus. */
        void spaeter(Runnable was, long ticks);

        /**
         * Ob von der Art noch etwas am Spieler haengt, auch ohne Eintrag in der Liste
         * dessen, was wirkt (nach einem Neuladen des Plugins ist sie leer).
         */
        default boolean haengtNoch(Player wer, Faehigkeitsart art) {
            return false;
        }

        /**
         * Die Frage der Wirkung VOR dem Start [J4b, Lockruf]: Steht er auf fremdem Grund,
         * schaut er auf kein Tier, kommt keines - dann der Satz der Absage (mit {name}),
         * und es wird weder gemerkt noch gestartet: die Abklingzeit bleibt frei.
         * {@code null} = es geht.
         */
        default BerufSatz vorab(Player wer, Faehigkeitsart art, Faehigkeitswerte.Einstellung e) {
            return null;
        }

        /** Die Wahl einer wirkenden Art [J4b, Feldwerkbank: welche Oberflaeche]. */
        default void waehle(Player wer, Faehigkeitsart art, String wahl) {
        }
    }

    /** Warum eine Wirkung endet. */
    enum Endgrund {
        /** Die Dauer ist um. */
        ABLAUF,
        /** Er ist gestorben. */
        TOD,
        /** Er hat die Welt gewechselt. */
        WELTWECHSEL,
        /** Er hat sich abgemeldet. */
        ABMELDEN,
        /** Beim Beitritt: Reste aus der Zeit vor einem Absturz. */
        BEITRITT,
        /** Am Ort der Wirkung abgebrochen (Angelwettbewerb beim Auswerfen oder Anmelden). */
        ABBRUCH,
        /** Er hat einen Beruf abgelegt - die Wirkungen gehoerten zum alten Stand. */
        BERUFSWECHSEL
    }

    private final Supplier<Berufsstufenwerte> werte;
    private final Function<UUID, Set<String>> berufe;
    private final Function<UUID, Map<String, Integer>> stufen;
    private final BiPredicate<UUID, Instant> imWettbewerb;
    private final Clock uhr;
    private final Sprache sprache;
    private final Hand hand;
    /** Was gerade wirkt: je Spieler je Art das Ende. */
    private final Map<UUID, Map<Faehigkeitsart, Instant>> aktiv = new ConcurrentHashMap<>();

    /**
     * [P44, C3] Der Abklingnachlass in Promille je (Spieler, Grundberuf) - aus der
     * Fertigkeitsstufe; ohne Fertigkeiten (Proben, kein Verdienst) 0.
     */
    private volatile java.util.function.ToIntBiFunction<UUID, String> abklingNachlass =
            (wer, beruf) -> 0;

    /** Setzt den Abklingnachlass [P44] - einmal beim Start; null = keiner. */
    void setzeAbklingNachlass(java.util.function.ToIntBiFunction<UUID, String> nachlass) {
        this.abklingNachlass = nachlass == null ? (wer, beruf) -> 0 : nachlass;
    }

    /**
     * @param berufe       die gehaltenen Berufe - wirft, wenn die Ablage schweigt
     * @param stufen       die Stufe je Grundberuf
     * @param imWettbewerb ob er gerade in einem offenen Angelwettbewerb mitmacht
     */
    Faehigkeiten(Supplier<Berufsstufenwerte> werte, Function<UUID, Set<String>> berufe,
                 Function<UUID, Map<String, Integer>> stufen,
                 BiPredicate<UUID, Instant> imWettbewerb, Clock uhr, Sprache sprache,
                 Hand hand) {
        if (werte == null || berufe == null || stufen == null || imWettbewerb == null
                || uhr == null || sprache == null || hand == null) {
            throw new IllegalArgumentException("Die Faehigkeiten brauchen alle Naehte");
        }
        this.werte = werte;
        this.berufe = berufe;
        this.stufen = stufen;
        this.imWettbewerb = imWettbewerb;
        this.uhr = uhr;
        this.sprache = sprache;
        this.hand = hand;
    }

    Faehigkeitswerte faehigkeiten() {
        return werte.get().faehigkeiten();
    }

    /** Der Befehl: jede Absage wird gesagt. */
    Faehigkeitsregel.Urteil aktiviere(Player wer, Faehigkeitsart art) {
        return aktiviere(wer, art, false);
    }

    /**
     * Ob eine Absage bei der GESTE stumm bleibt [J2-Nachzug]: Stufe fehlt und noch nicht
     * gebaut. Sonst redete jeder Schleich-Klick eines Bergmanns ohne Meisterbrief mit ihm;
     * Abklingzeit, Welt und Frieden bleiben hoerbar - die sagen etwas, das er wissen muss.
     */
    static boolean stummBeiGeste(Faehigkeitsregel.Grund grund) {
        return grund == Faehigkeitsregel.Grund.STUFE_FEHLT
                || grund == Faehigkeitsregel.Grund.NICHT_GEBAUT;
    }

    /** Der Nachlass fuer diese Stelle - wirft nie (ein Fehler kostet nur den Nachlass). */
    private int nachlass(UUID wer, Faehigkeitswerte.Stelle stelle) {
        try {
            return stelle == null ? 0 : abklingNachlass.applyAsInt(wer, stelle.beruf());
        } catch (RuntimeException fehler) {
            return 0;
        }
    }

    /**
     * Der EINE Weg zur Wirkung. Sagt dem Spieler das Ergebnis und gibt das Urteil zurueck -
     * {@code null}, wenn die Ablage schweigt (dann ist es NICHT gut).
     *
     * @param ausGeste ob die Geste ausloest - dann bleiben {@link #stummBeiGeste} stumm
     */
    Faehigkeitsregel.Urteil aktiviere(Player wer, Faehigkeitsart art, boolean ausGeste) {
        UUID id = wer.getUniqueId();
        Instant jetzt = uhr.instant();
        Faehigkeitswerte w = faehigkeiten();
        Set<String> gehalten;
        Map<String, Integer> je;
        try {
            gehalten = berufe.apply(id);
            je = stufen.apply(id);
        } catch (RuntimeException fehler) {
            sende(wer, BerufeBefehle.nichtLesbarZeilen(sprache));
            return null;
        }
        Faehigkeitsregel.Urteil u = Faehigkeitsregel.pruefe(w, art, gehalten, je,
                hand.lage(wer), hand.bereitAb(wer, art), wirkt(id, art, jetzt), jetzt,
                () -> imWettbewerb.test(id, jetzt));
        if (u.grund() == Faehigkeitsregel.Grund.LAEUFT && art.oeffnetErneut()) {
            // Feldwerkbank: waehrend der Dauer oeffnet die Geste erneut - ohne neue
            // Abklingzeit und ohne neues Ende. Alle Riegel davor (Ort, Welt) galten.
            hand.starte(wer, art, w.einstellung(art));
            return new Faehigkeitsregel.Urteil(Faehigkeitsregel.Grund.GUT, u.stelle(), 0L);
        }
        if (!u.gut()) {
            if (!(ausGeste && stummBeiGeste(u.grund()))) {
                sende(wer, absage(u, art));
            }
            return u;
        }
        Faehigkeitswerte.Einstellung e = w.einstellung(art);
        BerufSatz nein = hand.vorab(wer, art, e);
        if (nein != null) {
            // Die Wirkung sagt am Ort ab - keine Abklingzeit, kein Start.
            sende(wer, sprache.bau(nein, 1L, Einsatz.von("name", name(art, u.stelle()))));
            return null;
        }
        // Die Abklingzeit sinkt mit der Fertigkeitsstufe des Berufs, dem die Faehigkeit
        // gehoert [P44, C3] - EINE Rechnung (Fertigkeitswerte.abklingNachlass).
        hand.merkeBereitAb(wer, art, Faehigkeitsregel.bereitAb(w, art, jetzt,
                nachlass(id, u.stelle())));
        if (e.dauer() == 0) {
            // Sofort (Giesskanne, Erntesegen): kein Eintrag, kein Ablauf, kein "vorbei".
            hand.starte(wer, art, e);
            sende(wer, sprache.bau(BerufSatz.FAEHIGKEIT_GUT_SOFORT, 1L,
                    Einsatz.von("name", name(art, u.stelle()))));
            return u;
        }
        Instant ende = jetzt.plusSeconds(e.dauer());
        aktiv.computeIfAbsent(id, k -> new EnumMap<>(Faehigkeitsart.class)).put(art, ende);
        hand.starte(wer, art, e);
        hand.spaeter(() -> laufAus(wer, art, ende), e.dauer() * 20L);
        sende(wer, sprache.bau(BerufSatz.FAEHIGKEIT_GUT, 1L,
                Einsatz.von("name", name(art, u.stelle())).mit("dauer", e.dauer())));
        return u;
    }

    /**
     * {@code /beruf faehigkeit <name> <wahl>} [J4b, Feldwerkbank]: Wirkt die Art, gilt die
     * Wahl sofort; sonst erst durch {@link #aktiviere} - derselbe Riegel, dieselbe
     * Abklingzeit. Eine Wahl, die nicht in der Liste der Art steht, sagt ab.
     */
    Faehigkeitsregel.Urteil waehle(Player wer, Faehigkeitsart art, String wahl) {
        String klein = wahl == null ? "" : wahl.trim().toLowerCase(java.util.Locale.ROOT);
        if (!art.oeffnetErneut() || !faehigkeiten().einstellung(art).liste().contains(klein)) {
            sende(wer, sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_UNBEKANNT, 1L,
                    Einsatz.von("eingabe", art.schluessel() + " " + wahl)));
            return null;
        }
        Faehigkeitsregel.Urteil u;
        if (wirkt(wer.getUniqueId(), art)) {
            u = new Faehigkeitsregel.Urteil(Faehigkeitsregel.Grund.GUT,
                    faehigkeiten().stelle(art).orElse(null), 0L);
        } else {
            u = aktiviere(wer, art, false);
        }
        if (u != null && u.gut()) {
            hand.waehle(wer, art, klein);
        }
        return u;
    }

    /** Das Ende nach der Dauer - nur, wenn es noch DIESE Aktivierung ist. */
    private void laufAus(Player wer, Faehigkeitsart art, Instant ende) {
        Map<Faehigkeitsart, Instant> je = aktiv.get(wer.getUniqueId());
        if (je == null || !ende.equals(je.get(art))) {
            return;
        }
        je.remove(art);
        hand.beende(wer, art, Endgrund.ABLAUF);
        if (wer.isOnline()) {
            sende(wer, sprache.bau(BerufSatz.FAEHIGKEIT_ENDE, 1L,
                    Einsatz.von("name", name(art, faehigkeiten().stelle(art).orElse(null)))));
        }
    }

    /** Ob die Art bei ihm gerade wirkt. */
    boolean wirkt(UUID wer, Faehigkeitsart art, Instant jetzt) {
        Map<Faehigkeitsart, Instant> je = aktiv.get(wer);
        Instant ende = je == null ? null : je.get(art);
        return ende != null && jetzt.isBefore(ende);
    }

    /** Ob die Art bei ihm gerade wirkt - jetzt. */
    boolean wirkt(UUID wer, Faehigkeitsart art) {
        return wirkt(wer, art, uhr.instant());
    }

    /** Ob er im Wettbewerb ist und die Art dort ruht - am Ort der Wirkung gefragt. */
    boolean ruhtImWettbewerb(UUID wer, Faehigkeitsart art) {
        Instant jetzt = uhr.instant();
        return Faehigkeitsregel.sperrtWettbewerb(faehigkeiten(), art,
                () -> imWettbewerb.test(wer, jetzt));
    }

    /** Sagt ihm einen Satz einer Wirkung (Messband) - ueber denselben Sendeweg. */
    void sage(Player wer, BerufSatz satz, Einsatz e) {
        sende(wer, sprache.bau(satz, 1L, e));
    }

    /** Sagt, dass die Art im Wettbewerb ruht. */
    void sageWettbewerb(Player wer, Faehigkeitsart art) {
        sende(wer, sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_WETTBEWERB, 1L,
                Einsatz.von("name", name(art, faehigkeiten().stelle(art).orElse(null)))));
    }

    /**
     * Beendet eine Art vor der Zeit (Wettbewerb beim Auswerfen) - auch, wenn nur noch etwas
     * an ihm haengt ({@link Hand#haengtNoch}, nach einem Neuladen ohne Eintrag).
     */
    void beende(Player wer, Faehigkeitsart art, Endgrund grund) {
        Map<Faehigkeitsart, Instant> je = aktiv.get(wer.getUniqueId());
        boolean lief = je != null && je.remove(art) != null;
        if (lief || hand.haengtNoch(wer, art)) {
            hand.beende(wer, art, grund);
        }
    }

    /** Ob die Art wirkt ODER noch an ihm haengt - der Riegel am Ort der Wirkung. */
    boolean wirktOderHaengt(Player wer, Faehigkeitsart art) {
        return wirkt(wer.getUniqueId(), art) || hand.haengtNoch(wer, art);
    }

    /**
     * Er hat sich zum Angelwettbewerb angemeldet: Die Angel-Arten, die dort ruhen, enden
     * JETZT - nicht erst beim naechsten Auswerfen (ein Schwimmer im Wasser fing sonst mit
     * verkuerztem Warten). Gibt zurueck, ob etwas endete.
     */
    boolean beimAnmelden(Player wer) {
        boolean eine = false;
        for (Faehigkeitsart art : Faehigkeitsart.values()) {
            if (art.gebaut() && art.angelt() && !faehigkeiten().einstellung(art).imWettbewerb()
                    && wirktOderHaengt(wer, art)) {
                beende(wer, art, Endgrund.ABBRUCH);
                sageWettbewerb(wer, art);
                eine = true;
            }
        }
        return eine;
    }

    /** Tod, Weltwechsel, Abmelden, Beitritt: alles endet, die Abklingzeit bleibt. */
    void beendeAlle(Player wer, Endgrund grund) {
        Map<Faehigkeitsart, Instant> je = aktiv.remove(wer.getUniqueId());
        // Auch ohne Eintrag: Ein Glueck aus der Zeit vor einem Neustart haengt sonst fest.
        for (Faehigkeitsart art : Faehigkeitsart.values()) {
            if (art.gebaut() && (je == null || je.containsKey(art) || art.angelt())) {
                hand.beende(wer, art, grund);
            }
        }
    }

    /** {@code /beruf faehigkeit}: je gehaltenem Grundberuf seine Faehigkeiten mit Stand. */
    List<Component> uebersicht(Player wer) {
        UUID id = wer.getUniqueId();
        Set<String> gehalten;
        Map<String, Integer> je;
        try {
            gehalten = berufe.apply(id);
            je = stufen.apply(id);
        } catch (RuntimeException fehler) {
            return BerufeBefehle.nichtLesbarZeilen(sprache);
        }
        Instant jetzt = uhr.instant();
        List<Component> z = new ArrayList<>(sprache.bau(BerufSatz.FAEHIGKEIT_KOPF, 1L,
                Einsatz.keine()));
        boolean eine = false;
        for (Map.Entry<String, Map<Integer, Faehigkeitsart>> b
                : faehigkeiten().zuordnung().entrySet()) {
            if (!gehalten.contains(b.getKey())) {
                continue;
            }
            for (Map.Entry<Integer, Faehigkeitsart> s : b.getValue().entrySet()) {
                eine = true;
                Faehigkeitsart art = s.getValue();
                Faehigkeitswerte.Stelle stelle = new Faehigkeitswerte.Stelle(b.getKey(),
                        s.getKey());
                Einsatz e = Einsatz.von("name", name(art, stelle));
                Instant ab = hand.bereitAb(wer, art);
                if (!art.gebaut()) {
                    z.addAll(sprache.bau(BerufSatz.FAEHIGKEIT_ZEILE_BALD, 1L, e));
                } else if (je.getOrDefault(b.getKey(), 0) < s.getKey()) {
                    z.addAll(sprache.bau(BerufSatz.FAEHIGKEIT_ZEILE_STUFE, 1L,
                            e.mit("stufe", stufenwort(s.getKey()))));
                } else if (ab != null && jetzt.isBefore(ab)) {
                    long rest = Math.max(1L, (java.time.Duration.between(jetzt, ab).toMillis()
                            + 999L) / 1000L);
                    z.addAll(sprache.bau(BerufSatz.FAEHIGKEIT_ZEILE_ABKLINGEN, 1L,
                            e.mit("sekunden", rest)));
                } else {
                    z.addAll(sprache.bau(BerufSatz.FAEHIGKEIT_ZEILE_BEREIT, 1L,
                            e.mit("schluessel", art.schluessel())));
                }
            }
        }
        if (!eine) {
            return sprache.bau(BerufSatz.FAEHIGKEIT_KEINE, 1L, Einsatz.keine());
        }
        return z;
    }

    private List<Component> absage(Faehigkeitsregel.Urteil u, Faehigkeitsart art) {
        Faehigkeitswerte.Stelle s = u.stelle();
        Einsatz e = Einsatz.von("name", name(art, s));
        return switch (u.grund()) {
            case NICHT_ZUGEORDNET -> sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_UNBEKANNT, 1L,
                    Einsatz.von("eingabe", art.schluessel()));
            case NICHT_GEBAUT -> sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_BALD, 1L, e);
            case KEIN_BERUF -> sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_BERUF, 1L,
                    e.mit("beruf", Beruftext.name(sprache, s.beruf())));
            case STUFE_FEHLT -> sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_STUFE, 1L,
                    e.mit("beruf", Beruftext.name(sprache, s.beruf()))
                            .mit("stufe", stufenwort(s.stufe())));
            case FRIEDEN -> sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_FRIEDEN, 1L, e);
            case WELT -> sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_WELT, 1L, e);
            case LAEUFT -> sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_LAEUFT, 1L, e);
            case ABKLINGEN -> sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_ABKLINGEN, 1L,
                    e.mit("sekunden", u.rest()));
            case WETTBEWERB -> sprache.bau(BerufSatz.FAEHIGKEIT_ABSAGE_WETTBEWERB, 1L, e);
            case GUT -> List.of();
        };
    }

    /** Das Wort einer Stufe - die Zeile der Sprachdatei, sonst ihre Nummer. */
    private String stufenwort(int nummer) {
        Berufsstufenwerte.Stufe s = werte.get().stufe(nummer);
        return s == null ? String.valueOf(nummer) : BerufeBefehle.stufenwort(sprache, s);
    }

    /**
     * Der Name einer Faehigkeit: der Teil VOR dem Doppelpunkt ihrer Zeile im Meisterbuch
     * ({@code beruf.faehigkeit.<beruf>.<n>}); ohne Zeile ihr Schluessel.
     */
    String name(Faehigkeitsart art, Faehigkeitswerte.Stelle stelle) {
        if (stelle != null) {
            String text = BerufeBefehle.faehigkeit(sprache, stelle.beruf(), stelle.stufe());
            if (text != null && !text.isBlank()) {
                int doppel = text.indexOf(':');
                return (doppel > 0 ? text.substring(0, doppel) : text).trim();
            }
        }
        return art.schluessel();
    }

    private static void sende(Player wer, List<Component> zeilen) {
        zeilen.forEach(wer::sendMessage);
    }
}
