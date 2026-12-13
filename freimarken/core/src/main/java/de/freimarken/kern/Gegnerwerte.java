package de.freimarken.kern;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DIE GEGNER [12.12.2026, Q45, Entwurf Minibosse]: alles, was {@code gegner.yml} sagt -
 * fertig gelesen und geprueft vom {@link Gegnerleser}.
 *
 * <p>Drei Ebenen: {@link #arten} (WAS ein Gegner ist), {@link #welten} (WO und WIE er
 * erscheint) und {@link #beute} (benannte Tabellen). Das Programm kennt keinen
 * Gegnernamen: Jeder Boss, jeder besondere Mob und jedes Glueckstier ist eine Zeile der
 * Datei, seine Faehigkeiten sind {@link Baustein}e aus einer festen Tafel.
 *
 * <p><b>Goldmark ist hier nicht ausdrueckbar</b>: Es gibt keinen Schluessel dafuer, der
 * Leser klagt ueber jeden Schluessel, der mit {@code gold} beginnt, und Beute ist nur ein
 * Vanilla-Gegenstand - nie ein Los, ein Gutschein oder ein Lockmittel.
 */
public record Gegnerwerte(boolean an, int taktTicks, int hoechstensGleichzeitig,
                          int ankuendigungRadius, int leine, int rueckzugSekunden,
                          int gruppenzuschlagProzent, int gruppenzuschlagBis,
                          int netzHoechstens, int netzSchaden, Set<String> netzWelten,
                          int vorlaufSekunden,
                          Anteilwerte anteil, Map<String, Art> arten,
                          Map<String, Map<String, Auftritt>> welten,
                          Map<String, Beutetabelle> beute, Titelwerte titel,
                          Chronikwerte chronik) {

    /** Ohne Datei: aus, nichts erscheint. */
    public static final Gegnerwerte AUS = new Gegnerwerte(false, 10, 8, 160, 24, 60, 25, 4,
            3, 2, Set.of(), 10, Anteilwerte.VORGABE, Map.of(), Map.of(), Map.of(),
            Titelwerte.LEER, Chronikwerte.VORGABE);

    /**
     * Die Chronik der Siege [Y47]: hoechstens {@code jeTag} Zeilen je Gegnerart und Welt an
     * einem Tag (0 = keine), dazu hoechstens {@code jeTagGesamt} Zeilen an einem Tag ueber
     * alle Gegner und Welten (0 = ohne diese Grenze) - sonst verdraengten die Siege die
     * uebrige Chronik. {@code name} ist der Text der Zeile mit {gegner} und {welt}.
     */
    public record Chronikwerte(int jeTag, int jeTagGesamt, String name) {
        public static final Chronikwerte VORGABE = new Chronikwerte(1, 3, "{gegner} ({welt})");
    }

    /** Eine Titelstufe [Q45 G3]: ab so vielen Siegen dieser Kosmetik-Posten (nur-belohnung). */
    public record Titelstufe(int ab, String kosmetik) {
    }

    /**
     * Die Titelstufen je Welt [Q45 G3]. {@code zaehltAls}: Siege dieser Welt zaehlen fuer
     * jene (Vogtei fuer die Kornmark - es gibt keinen Titel nur fuer Zahlende).
     */
    public record Titelwerte(Map<String, String> zaehltAls,
                             Map<String, List<Titelstufe>> welten) {
        public static final Titelwerte LEER = new Titelwerte(Map.of(), Map.of());

        public Titelwerte {
            zaehltAls = Map.copyOf(zaehltAls);
            Map<String, List<Titelstufe>> w = new LinkedHashMap<>();
            welten.forEach((k, v) -> w.put(k, List.copyOf(v)));
            welten = java.util.Collections.unmodifiableMap(w);
        }

        /** Fuer welche Titelwelt ein Sieg in dieser Welt zaehlt. */
        public String titelwelt(String welt) {
            return zaehltAls.getOrDefault(welt, welt);
        }

        /** Alle Welten, deren Siege fuer diese Titelwelt zaehlen - sie selbst eingeschlossen. */
        public Set<String> weltenFuer(String titelwelt) {
            Set<String> aus = new java.util.TreeSet<>();
            aus.add(titelwelt);
            zaehltAls.forEach((von, nach) -> {
                if (nach.equals(titelwelt)) {
                    aus.add(von);
                }
            });
            return aus;
        }

        /** Die Posten, die bei so vielen Siegen in dieser Titelwelt zustehen. */
        public List<String> zustehend(String titelwelt, int siege) {
            List<String> aus = new java.util.ArrayList<>();
            for (Titelstufe s : welten.getOrDefault(titelwelt, List.of())) {
                if (siege >= s.ab()) {
                    aus.add(s.kosmetik());
                }
            }
            return aus;
        }
    }

    public Gegnerwerte {
        netzWelten = Set.copyOf(netzWelten);
        arten = Map.copyOf(arten);
        Map<String, Map<String, Auftritt>> w = new LinkedHashMap<>();
        welten.forEach((name, liste) -> w.put(name, Map.copyOf(liste)));
        welten = java.util.Collections.unmodifiableMap(w);
        beute = Map.copyOf(beute);
    }

    /** Die Stufe einer Art. Bosse haben Kampf, Topf und Bossleiste; die anderen nicht. */
    public enum Stufe {
        /** Ein besonderer Mob: aufgewertetes natuerliches Wesen, Jaegerlohn mal Faktor. */
        ELITE,
        /** Ein Glueckstier: flieht, verschwindet, gibt nur Werkstoffe. */
        GLUECKSTIER,
        /** Ein Miniboss mit Kampf, Bossleiste, Topf und Beute. */
        MINIBOSS;

        public boolean istBoss() {
            return this == MINIBOSS;
        }
    }

    /** Wo ein Boss stehen darf - siehe {@link Gegnerort}. */
    public enum Ortsregel { OFFEN, MEER, EIGENE_EINHEIT }

    /** Tageszeit-Bedingung fuer das wilde Erscheinen. */
    public enum Tageszeit { EGAL, NACHT, TAG }

    /**
     * Eine Faehigkeit: Typ aus der Bausteintafel, dazu die Werte der Zeile. Gemeinsame
     * Felder (fuer jeden Typ): {@code alle-sekunden}, {@code ab-leben-prozent},
     * {@code einmal}, {@code reichweite}.
     */
    public record Baustein(String name, String typ, Map<String, Object> werte) {
        public Baustein {
            werte = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(werte));
        }

        /** Eine ganze Zahl der Zeile - sonst die Vorgabe. */
        public int zahl(String schluessel, int vorgabe) {
            Object w = werte.get(schluessel);
            return w instanceof Number n ? n.intValue() : vorgabe;
        }

        /** Eine Kommazahl der Zeile - sonst die Vorgabe. */
        public double kommazahl(String schluessel, double vorgabe) {
            Object w = werte.get(schluessel);
            return w instanceof Number n ? n.doubleValue() : vorgabe;
        }

        /** Ein Text der Zeile (klein) - sonst die Vorgabe. */
        public String text(String schluessel, String vorgabe) {
            Object w = werte.get(schluessel);
            return w == null ? vorgabe : String.valueOf(w).trim().toLowerCase(java.util.Locale.ROOT);
        }

        /** Ein Ja/Nein der Zeile - sonst die Vorgabe. */
        public boolean jaNein(String schluessel, boolean vorgabe) {
            Object w = werte.get(schluessel);
            return w instanceof Boolean b ? b : vorgabe;
        }

        public int alleSekunden() {
            return zahl("alle-sekunden", 10);
        }

        public int abLebenProzent() {
            return zahl("ab-leben-prozent", 100);
        }

        public boolean einmal() {
            return jaNein("einmal", false);
        }

        public int reichweite() {
            return zahl("reichweite", 16);
        }
    }

    /**
     * Eine Gegnerart.
     *
     * @param topf            ganze Mark je Sieg, fest, nach Beitrag geteilt (0 = kein Topf)
     * @param lockmittelPreis Mark beim Haendler, 0 = kein Lockmittel; nie unter dem Topf
     * @param lohnFaktor      fuer ELITE: Jaegerlohn der Basis mal diesen Faktor
     * @param lockmittelGegenstand der Vanilla-Gegenstand des Lockmittels [Q45 G3]
     * @param lockmittelName       sein Name im Inventar [Q45 G3]
     */
    public record Art(String name, String anzeige, Stufe stufe, String basis,
                      Map<String, Double> attribute, Map<String, String> ausruestung,
                      Set<String> immun, long topf, long lockmittelPreis, String beute,
                      String partikel, int lebensdauerSekunden, int lohnFaktor,
                      List<Baustein> bausteine, String lockmittelGegenstand,
                      String lockmittelName) {
        public Art {
            attribute = Map.copyOf(attribute);
            ausruestung = Map.copyOf(ausruestung);
            immun = Set.copyOf(immun);
            bausteine = List.copyOf(bausteine);
        }

        /** Das Grundleben vor dem Gruppenzuschlag. */
        public double leben() {
            return attribute.getOrDefault("max_health", 20.0);
        }

        public boolean hatLockmittel() {
            return lockmittelPreis > 0L;
        }
    }

    /** Das wilde Erscheinen: Ersatz eines natuerlichen Spawns. */
    public record Wild(Set<String> ersetzt, int chancePromille, Set<String> biome,
                       int hoeheVon, int hoeheBis, Tageszeit zeit, boolean nurGewitter) {
        public Wild {
            ersetzt = Set.copyOf(ersetzt);
            biome = Set.copyOf(biome);
        }

        /** Ob ein Spawn dieser Art an diesem Ort ueberhaupt in Frage kommt. */
        public boolean passt(String wesen, String biom, int hoehe, boolean nacht,
                             boolean gewitter) {
            if (!ersetzt.contains(wesen)) {
                return false;
            }
            if (!biome.isEmpty() && !biome.contains(biom)) {
                return false;
            }
            if (hoehe < hoeheVon || hoehe > hoeheBis) {
                return false;
            }
            if (nurGewitter && !gewitter) {
                return false;
            }
            return switch (zeit) {
                case EGAL -> true;
                case NACHT -> nacht;
                case TAG -> !nacht;
            };
        }
    }

    /** Die Truhenwache: das erste Fuellen einer Strukturtruhe weckt den Waechter. */
    public record Truhenwache(Set<String> truhen, int prozent) {
        public Truhenwache {
            truhen = Set.copyOf(truhen);
        }
    }

    /**
     * Wie eine Art in EINER Welt erscheint. {@code wild} und {@code truhenwache} duerfen
     * fehlen (null); {@code lockmittel} gilt nur, wenn die Art ein Lockmittel hat.
     */
    public record Auftritt(String welt, String art, Ortsregel ort, int abklingzeitMinuten,
                           Wild wild, boolean lockmittel, Truhenwache truhenwache,
                           int mindestInselstufe) {
    }

    /** Eine Zeile einer Beutetabelle; {@code gegenstand == null} heisst "nichts". */
    public record Beutezeile(String name, String gegenstand, int von, int bis, int gewicht,
                             String anzeige, Map<String, Integer> verzauberungen) {
        public Beutezeile {
            verzauberungen = Map.copyOf(verzauberungen);
        }
    }

    /** Eine benannte Beutetabelle: so viele Wuerfe je berechtigtem Teilnehmer. */
    public record Beutetabelle(String name, int wuerfe, List<Beutezeile> zeilen) {
        public Beutetabelle {
            zeilen = List.copyOf(zeilen);
        }
    }

    /** Die Gewichte der Anteilsrechnung - siehe {@link Gegnertopf}. */
    public record Anteilwerte(int gewichtSchaden, int gewichtHeilung, int gewichtAbgewehrt,
                              int anwesenheitJeMinute, int anwesenheitHoechstensProzent,
                              int mindestProzent, int spielerSchadenMindestProzent,
                              int jaegerFaktorProzent, String jaegerBeruf) {
        /** Der Beruf, der als Jaeger zaehlt [Q45 G4] - ein Schluessel unter berufe:. */
        public static final String JAEGER_VORGABE = "jaeger";
        public static final Anteilwerte VORGABE = new Anteilwerte(100, 80, 40, 15, 15, 5, 70,
                125, JAEGER_VORGABE);
    }

    /** Der Auftritt dieser Art in dieser Welt - oder null. */
    public Auftritt auftritt(String welt, String art) {
        Map<String, Auftritt> liste = welten.get(welt);
        return liste == null ? null : liste.get(art);
    }
}
