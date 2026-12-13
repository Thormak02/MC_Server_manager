package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Der Shop geht mit dem Grund [Nutzerentscheid 12.12.2026] - die EINE Stelle, an der ein
 * Mietende oder der Wegfall des Grundes die Kistenshops darauf abbaut.
 *
 * <p>Gegenstueck zu {@link Shopumschreibung}: Wechselt der Grund den Besitzer, folgt der
 * Shop. Endet dagegen die Miete (Ablauf, Raeumung, Kuendigung) oder faellt der Grund weg,
 * wird der Shop ABGEBAUT: Eintrag geloescht, Schild entfernt, und der Kisteninhalt geht
 * wie beim Mietende ins Abholfach - an den Besitzer DES SHOPS. Das ist bei einem eigenen
 * Shop der bisherige Mieter und bei einem Shop eines Dritten (Mitbauer, Freigabe) eben
 * dieser Dritte: dieselbe Regel, kein zweiter Fall.
 *
 * <p><b>Die Reihenfolge ist die aus {@code Mietlauf.beenden}</b> und aus demselben Grund
 * Pflicht: Kiste LESEN, dann in EINEM {@link Zug} Inhalt ins Fach und Eintraege loeschen,
 * erst danach die gelesenen Plaetze leeren und das Schild entfernen. Scheitert der Zug,
 * bleibt alles stehen (Eintrag, Kiste voll) - nichts ist verloren, nichts doppelt.
 *
 * <p><b>Je KISTE einmal, nicht je Schild.</b> An einer Kiste koennen mehrere Schilder
 * haengen; der Inhalt geht einmal ins Fach, alle Eintraege dieser Kiste fallen im selben
 * Zug. Die zwei Haelften einer Doppelkiste teilen ein Inventar: Die zweite Haelfte ist
 * nach dem Leeren der ersten leer und gibt nichts mehr her. Geleert werden nur die
 * gelesenen Plaetze ({@link Kiste#leere}) - ein Stapel, den die Naht nicht fassen
 * konnte, bleibt liegen statt zu verschwinden.
 *
 * <p><b>Eine nicht erreichbare Kiste ist nicht "leer".</b> Ist die Welt nicht geladen
 * oder steht dort kein Behaelter mehr, bleiben die Eintraege dieser Kiste stehen und
 * zaehlen in {@link Ergebnis#stehen}; der Aufrufer protokolliert. Sonst loeschte der
 * Abbau einen Shop, dessen Ware noch irgendwo liegt.
 *
 * <p><b>Bundshops bleiben unberuehrt</b> - sie gehoeren niemandem, ihr Inhalt hat keinen
 * Empfaenger (offene Nutzerfrage).
 *
 * <p>Ein Shop zaehlt zum Grund, wenn sein Schild ODER seine Kiste darin liegt: Ein Shop,
 * dessen Kiste auf dem weggefallenen Grund steht, haette sonst ein Schild ohne Kiste.
 *
 * <p>Wer ruft: {@code Ladenshops} fuer {@code Mietlauf.beenden} und
 * {@code Mietbuch.kuendigen}, und ueber {@link Anschluss} die Buecher, auf deren Wegen
 * ein Grund wegfaellt [I42 Nacharbeit]: {@code Freistadtbuch} (Stadt aufgegeben oder
 * geraeumt), {@code Grundstuecksbuch.loeseAuf} und {@code Besitzbuch.aufgeben} (auch
 * betreiberFreigeben). Die Tafel {@code ShopabbauTafelTest} haelt die Aufrufe.
 */
public final class Shopabbau {

    /** Ob diese Stelle (Block, mit Hoehe) zum weggefallenen Grund gehoert. */
    @FunctionalInterface
    public interface Raum {
        boolean enthaelt(String welt, int x, int y, int z);
    }

    /**
     * Der Anschluss eines Buches, auf dessen Weg ein Grund wegfaellt [I42 Nacharbeit].
     *
     * <p>Das Buch ruft ihn mit dem Raum VOR der Tat, nach seinen Pruefungen und VOR dem
     * Loeschen - dasselbe Muster wie {@code Ladenshops} bei der Miete. Nur bei
     * {@code true} (frei von Spielershops) darf die Tat laufen; sonst bleibt der Grund
     * stehen, und der naechste Versuch baut erneut ab. Ein Inhalt geht so genau einmal
     * ins Fach, an den jeweiligen Shopbesitzer.
     */
    @FunctionalInterface
    public interface Anschluss {

        /** Ohne Anschluss (Proben, Start ohne Shops): nichts abzubauen. */
        Anschluss KEINER = (raum, herkunft) -> true;

        /** @return ob der Raum frei von Spielershops ist */
        boolean raeume(Raum raum, String herkunft);

        /**
         * Die Spielershops, die im Raum noch stehen [B43 Nacharbeit] - nach einem
         * {@link #raeume} mit {@code false} fuer die Meldung an den Spieler, WELCHE und
         * WO. Nur lesen; leer, wenn nichts steht oder die Ablage nicht lesbar ist (dann
         * bleibt die allgemeine Stoerungsmeldung). Ab Werk (ohne Anschluss) leer.
         */
        default List<Kistenshop> stehend(Raum raum) {
            return List.of();
        }
    }

    /** Eine gelesene Kiste: ihr Inhalt und das Leeren GENAU dieser Plaetze. */
    public interface Kiste {

        /** Was gelesen wurde - ohne etwas zu veraendern. */
        List<Abholgut> inhalt();

        /** Leert nur die gelesenen Plaetze. Wirft nicht. */
        void leere();
    }

    /** Die Naht zum Spiel - Bukkit, im Hauptfaden. */
    public interface Welt {

        /** Die Kiste an dieser Stelle, oder {@code null}, wenn sie nicht erreichbar ist. */
        Kiste kiste(String welt, int x, int y, int z);

        /** Entfernt das Schild an dieser Stelle. Wirft nicht. */
        void schildWeg(String welt, int x, int y, int z);
    }

    /**
     * Was der Abbau getan hat.
     *
     * @param abgebaut  wie viele Shops (Eintraege) abgebaut sind
     * @param stapel    wie viele Stapel ins Abholfach gingen
     * @param stehen    wie viele Shops stehen blieben (Kiste nicht erreichbar, Zug
     *                  gescheitert) - der Aufrufer protokolliert sie
     */
    public record Ergebnis(int abgebaut, int stapel, int stehen) {

        /** Nichts zu tun. */
        public static final Ergebnis NICHTS = new Ergebnis(0, 0, 0);
    }

    private Shopabbau() {
    }

    /**
     * Baut alle Spielershops auf dem Raum ab.
     *
     * @param herkunft was im Abholfach als Herkunft steht (z. B. "Laden A1")
     */
    public static Ergebnis baueAb(Shopablage ablage, Abholablage fach, Zug zug, Welt welt,
                                  Raum raum, String herkunft, Instant wann) {
        return baueAb(ablage, fach, zug, welt, raum, herkunft, wann, Set.of());
    }

    /**
     * Wie oben, aber die Shops dieser Besitzer bleiben - fuer den Besitzwechsel, wo nur
     * die Shops DRITTER abgehen ({@link Shopumschreibung.Folge#dritte}).
     */
    public static Ergebnis baueAb(Shopablage ablage, Abholablage fach, Zug zug, Welt welt,
                                  Raum raum, String herkunft, Instant wann,
                                  Set<UUID> ausser) {
        if (ablage == null || fach == null || zug == null || welt == null || raum == null
                || ausser == null) {
            throw new IllegalArgumentException("Ohne Ablage, Fach, Zug, Welt und Raum"
                    + " gibt es nichts abzubauen");
        }
        // Je Kiste gesammelt, in der Reihenfolge der Ablage.
        Map<String, List<Kistenshop>> jeKiste = new LinkedHashMap<>();
        for (Kistenshop s : betroffen(ablage, raum, ausser)) {
            jeKiste.computeIfAbsent(Kistenshop.schluesselVon(s.schildWelt(), s.kisteX(),
                    s.kisteY(), s.kisteZ()), k -> new ArrayList<>()).add(s);
        }
        // Im Zug wird NUR die Wahrheit (Datenbank) geschrieben und gefragt; die Karte
        // davor zieht erst nach dem Erfolg nach [Prueferbefund I42]. Sonst vergaesse
        // sie den Shop schon im Zug, und nach einem Zurueckrollen (oder bei Ungewiss)
        // hielte der Abbau ihn fuer weg und leerte die Kiste - Ware verloren.
        ZwischenspeicherShops karte = ablage instanceof ZwischenspeicherShops k ? k : null;
        Shopablage schreib = karte != null ? karte.wahrheit() : ablage;
        int abgebaut = 0;
        int stapel = 0;
        int stehen = 0;
        for (List<Kistenshop> shops : jeKiste.values()) {
            Kistenshop erster = shops.get(0);
            Kiste kiste = welt.kiste(erster.schildWelt(), erster.kisteX(), erster.kisteY(),
                    erster.kisteZ());
            if (kiste == null) {
                stehen += shops.size();
                continue;
            }
            List<Abholgut> inhalt = kiste.inhalt();
            try {
                zug.fuehreAus(() -> {
                    if (!inhalt.isEmpty()) {
                        fach.lege(erster.besitzer(), herkunft, wann, inhalt);
                    }
                    for (Kistenshop s : shops) {
                        schreib.loesche(s.schildWelt(), s.schildX(), s.schildY(),
                                s.schildZ());
                    }
                    return shops.size();
                });
            } catch (Zug.Ungewiss ungewiss) {
                // Vielleicht angekommen: die Ablage frisch fragen. Ist der Eintrag weg,
                // liegt der Inhalt im Fach - dann MUSS die Kiste leer werden, sonst ist
                // die Ware doppelt. Steht er noch, bleibt alles, wie es war.
                if (noch(schreib, erster)) {
                    stehen += shops.size();
                    continue;
                }
            } catch (RuntimeException fehler) {
                stehen += shops.size();
                continue;
            }
            // Festgeschrieben: erst JETZT vergisst die Karte die Shops.
            if (karte != null) {
                for (Kistenshop s : shops) {
                    karte.vergissGeloescht(s.schildWelt(), s.schildX(), s.schildY(),
                            s.schildZ());
                }
            }
            // Jetzt liegt der Inhalt im Fach - erst JETZT leeren, und das Schild weg.
            kiste.leere();
            for (Kistenshop s : shops) {
                welt.schildWeg(s.schildWelt(), s.schildX(), s.schildY(), s.schildZ());
            }
            abgebaut += shops.size();
            stapel += inhalt.size();
        }
        return new Ergebnis(abgebaut, stapel, stehen);
    }

    /**
     * Die Shops, die ein Abbau in diesem Raum treffen wuerde [B43] - die EINE Auswahl:
     * Spielershops (keine Bundshops, keine aus {@code ausser}), deren Schild ODER Kiste
     * im Raum liegt, in der Reihenfolge der Ablage. Nur lesen. Nach einem Abbau mit
     * {@code stehen > 0} nennt sie die Shops, die noch stehen - fuer die Meldung, WELCHE
     * und WO. Wirft bei einer Stoerung der Ablage.
     */
    public static List<Kistenshop> betroffen(Shopablage ablage, Raum raum, Set<UUID> ausser) {
        List<Kistenshop> treffer = new ArrayList<>();
        for (Kistenshop s : ablage.alle()) {
            if (s.demBund() || ausser.contains(s.besitzer())) {
                continue;
            }
            if (!raum.enthaelt(s.schildWelt(), s.schildX(), s.schildY(), s.schildZ())
                    && !raum.enthaelt(s.schildWelt(), s.kisteX(), s.kisteY(), s.kisteZ())) {
                continue;
            }
            treffer.add(s);
        }
        return List.copyOf(treffer);
    }

    /**
     * Was {@link #loese} getan hat [B43 Nacharbeit].
     *
     * @param abgebaut wie viele Shops regulaer abgebaut sind (Kiste erreichbar, Inhalt im
     *                 Abholfach des Besitzers)
     * @param geloest  wie viele Eintraege OHNE Kiste geloescht sind - ein Inhalt ist nicht
     *                 nachweisbar ({@link Kistenshop} fuehrt keinen Bestand), also geht
     *                 nichts ins Fach
     * @param stehen   wie viele stehen blieben (Zug gescheitert oder ungewiss)
     * @param shops    die Shops, die die Stelle betraf - fuer Protokoll und Meldung
     */
    public record Loesung(int abgebaut, int geloest, int stehen, List<Kistenshop> shops) {

        public Loesung {
            shops = List.copyOf(shops);
        }
    }

    /**
     * Die Spielershops an dieser Stelle [B43 Nacharbeit]: deren Schild ODER Kiste hier
     * steht - und dazu alle anderen Shops derselben Kisten, denn eine Kiste geht nur
     * ganz ab. Nur lesen; wirft bei einer Stoerung der Ablage.
     */
    public static List<Kistenshop> anDerStelle(Shopablage ablage, String welt, int x, int y,
                                               int z) {
        Set<String> kisten = new HashSet<>();
        for (Kistenshop s : betroffen(ablage, (w, a, b, c) -> welt.equals(w) && a == x
                && b == y && c == z, Set.of())) {
            kisten.add(Kistenshop.schluesselVon(s.schildWelt(), s.kisteX(), s.kisteY(),
                    s.kisteZ()));
        }
        if (kisten.isEmpty()) {
            return List.of();
        }
        return betroffen(ablage, kistenraum(kisten), Set.of());
    }

    private static Raum kistenraum(Set<String> kisten) {
        return (w, a, b, c) -> kisten.contains(Kistenshop.schluesselVon(w, a, b, c));
    }

    /**
     * Der Team-Weg fuer eine Shopkiste, die nicht mehr erreichbar ist [B43 Nacharbeit] -
     * {@code /shop loesen}. ERST der regulaere {@link #baueAb} fuer genau diese Kisten:
     * Eine erreichbare Kiste verliert so nie Ware, ihr Inhalt geht wie beim Mietende an
     * den Besitzer. Nur wo die Kiste danach NICHT erreichbar ist, gehen die Eintraege
     * ohne Inhalt (nicht nachweisbar) - Schild weg. Scheitert dagegen der Zug bei einer
     * erreichbaren Kiste, bleibt alles stehen.
     */
    public static Loesung loese(Shopablage ablage, Abholablage fach, Zug zug, Welt welt,
                                String w, int x, int y, int z, String herkunft,
                                Instant wann) {
        List<Kistenshop> shops = anDerStelle(ablage, w, x, y, z);
        if (shops.isEmpty()) {
            return new Loesung(0, 0, 0, List.of());
        }
        Set<String> kisten = new HashSet<>();
        for (Kistenshop s : shops) {
            kisten.add(Kistenshop.schluesselVon(s.schildWelt(), s.kisteX(), s.kisteY(),
                    s.kisteZ()));
        }
        Raum raum = kistenraum(kisten);
        Ergebnis regulaer = baueAb(ablage, fach, zug, welt, raum, herkunft, wann);
        Map<String, List<Kistenshop>> jeKiste = new LinkedHashMap<>();
        for (Kistenshop s : betroffen(ablage, raum, Set.of())) {
            jeKiste.computeIfAbsent(Kistenshop.schluesselVon(s.schildWelt(), s.kisteX(),
                    s.kisteY(), s.kisteZ()), k -> new ArrayList<>()).add(s);
        }
        ZwischenspeicherShops karte = ablage instanceof ZwischenspeicherShops k ? k : null;
        Shopablage schreib = karte != null ? karte.wahrheit() : ablage;
        int geloest = 0;
        int stehen = 0;
        for (List<Kistenshop> rest : jeKiste.values()) {
            Kistenshop erster = rest.get(0);
            if (welt.kiste(erster.schildWelt(), erster.kisteX(), erster.kisteY(),
                    erster.kisteZ()) != null) {
                // Die Kiste ist da - gescheitert ist der Zug. Nichts ohne Inhalt loeschen.
                stehen += rest.size();
                continue;
            }
            try {
                zug.fuehreAus(() -> {
                    for (Kistenshop s : rest) {
                        schreib.loesche(s.schildWelt(), s.schildX(), s.schildY(),
                                s.schildZ());
                    }
                    return rest.size();
                });
            } catch (Zug.Ungewiss ungewiss) {
                if (noch(schreib, erster)) {
                    stehen += rest.size();
                    continue;
                }
            } catch (RuntimeException fehler) {
                stehen += rest.size();
                continue;
            }
            if (karte != null) {
                for (Kistenshop s : rest) {
                    karte.vergissGeloescht(s.schildWelt(), s.schildX(), s.schildY(),
                            s.schildZ());
                }
            }
            for (Kistenshop s : rest) {
                welt.schildWeg(s.schildWelt(), s.schildX(), s.schildY(), s.schildZ());
            }
            geloest += rest.size();
        }
        return new Loesung(regulaer.abgebaut(), geloest, stehen, shops);
    }

    /** Ob der Eintrag in der WAHRHEIT noch steht - im Zweifel (Ablage stumm) ja. */
    private static boolean noch(Shopablage ablage, Kistenshop s) {
        try {
            return ablage.anDemSchild(s.schildWelt(), s.schildX(), s.schildY(),
                    s.schildZ()) != null;
        } catch (RuntimeException fehler) {
            return true;
        }
    }
}
