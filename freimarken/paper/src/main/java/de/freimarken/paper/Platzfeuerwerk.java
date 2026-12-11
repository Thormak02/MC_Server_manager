package de.freimarken.paper;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Namensbild;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Feuerwerkswellen und Musik am Festplatz waehrend eines Stadtfests [10.12.2026, C25].
 *
 * <p>Ein SELTENER Abtaster (alle {@code abtasten-sekunden}) liest die offenen Feste ueber EINE
 * Naht (den Lieferanten der Feste) in einen Speicher; Wellen und Klang laufen nur aus dem
 * Speicher. Das Festbuch wird nur gelesen, nie geschaltet - die Zustaende und Ansagen
 * gehoeren dem Fest-Takt der Bahn E.
 *
 * <p>Ein Fest laeuft, solange {@code beginn <= jetzt < ende}; eine Absage wirkt ab dem
 * naechsten Abtasten (das Fest fehlt dann in der Liste). Eine Welle steigt nur, wenn der
 * Chunk des Festplatzes geladen ist (nie laden) und mindestens ein Spieler im Umkreis steht.
 * Die Raketen tragen die Marke der Feuerwerkswache - sie richten keinen Schaden an.
 *
 * <p>Die Musik spielt AM FESTPLATZ [C26], nicht an der Stelle des Spielers: Wer weggeht,
 * hoert sie leiser und ausserhalb des Umkreises nicht mehr. Damit sie bis zum Umkreis
 * traegt, ist sie {@link #lautstaerke} laut.
 *
 * <p>STADTFARBEN [C26]: Die Welle eines Fests leuchtet in der angelegten kartenfarbe der
 * feiernden Stadt, sonst im Grund ihres stadtbanners, sonst in {@code farben}. Gelesen wird
 * im selben Abtasten wie die Feste - ueber eine zweite Naht, je Stadtkasse (der Traeger des
 * Stadtschmucks im Kosmetik-Speicher) -, nie je Welle, und nur, wenn ein Fest offen ist [C27].
 *
 * <p>IM NEBENFADEN [C27]: Beide Lesungen laufen als EIN Auftrag ueber den {@link Ausfuehrer}
 * (im Plugin runTaskAsynchronously), das Ergebnis kommt per runTask zurueck. Die Werte, die
 * Farbrechnung und die Speicher gehoeren nur dem Hauptfaden; hoechstens ein Auftrag ist
 * unterwegs, und ein Ergebnis nach {@link #beende} oder bei {@code an: false} verfaellt.
 */
final class Platzfeuerwerk {

    static final String PFAD = "platzfeuerwerk";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_ABTASTEN = PFAD + ".abtasten-sekunden";
    static final String PFAD_WELLE = PFAD + ".welle-sekunden";
    static final String PFAD_RAKETEN = PFAD + ".raketen-je-welle";
    static final String PFAD_FARBEN = PFAD + ".farben";
    static final String PFAD_UMKREIS = PFAD + ".umkreis";
    static final String PFAD_MUSIK_KLANG = PFAD + ".musik.klang";
    static final String PFAD_MUSIK_WIEDERHOLEN = PFAD + ".musik.wiederholen-sekunden";
    static final String PFAD_STADTFARBEN = PFAD + ".stadtfarben";

    /** Die Arten des Stadtschmucks, aus denen eine Welle ihre Farbe nimmt [C26]. */
    static final java.util.Set<Kosmetikart> STADTARTEN =
            java.util.Collections.unmodifiableSet(java.util.EnumSet.of(Kosmetikart.KARTENFARBE,
                    Kosmetikart.STADTBANNER));

    /** Seltener als alle 30 Sekunden: Das Lesen der Feste fragt die Datenbank im Hauptfaden. */
    static final int KUERZESTES_ABTASTEN = 30;
    static final int HOECHSTE_SEKUNDEN = 3600;
    static final int HOECHSTE_RAKETEN = 20;
    static final int HOECHSTER_UMKREIS = 256;
    static final int HOECHSTE_FARBEN = 8;
    private static final String HEX = "#[0-9a-f]{6}";
    /** Ein Klangschluessel wie {@code minecraft:music_disc.cat} - leer heisst keine Musik. */
    private static final String KLANG = "([a-z0-9_.-]+:)?[a-z0-9_./-]+";

    /** Die Werte aus {@code platzfeuerwerk:} - beim Start und bei jedem Neuladen gelesen. */
    record Werte(boolean an, int abtastenSekunden, int welleSekunden, int raketenJeWelle,
                 List<String> farben, int umkreis, String klang, int wiederholenSekunden,
                 boolean stadtfarben) {

        static final Werte VORGABE = new Werte(true, 30, 20, 5,
                List.of("#ff3b30", "#ffd60a", "#0a84ff", "#ffffff"), 64,
                "minecraft:music_disc.cat", 185, true);

        Werte {
            farben = List.copyOf(farben);
        }
    }

    record Ergebnis(Werte werte, List<String> klagen, List<String> bericht) {
    }

    /** Ein Spieler in der Welt des Festplatzes, mit seiner Lage. */
    record Anwesend(UUID kennung, double x, double y, double z) {
    }

    /** Die Naht zu Bukkit - ohne Server in den Proben ersetzt. */
    interface Buehne {

        /** Ob der Chunk an dieser Stelle geladen ist - laedt ihn NIE. */
        boolean geladen(String welt, int x, int z);

        /** Die Spieler in dieser Welt (leer, wenn es sie nicht gibt). */
        List<Anwesend> spielerIn(String welt);

        /** Eine Welle Raketen ueber dem Festplatz. */
        void welle(String welt, int x, int y, int z, int raketen, List<String> farben);

        /**
         * Der Klang fuer einen Spieler, Kategorie RECORDS - gespielt an der Mitte des
         * Festplatzes ({@code x}, {@code y}, {@code z}) in dieser Welt, NIE an der Stelle des
         * Spielers [C26].
         */
        void klang(UUID wer, String welt, double x, double y, double z, String klang,
                   float lautstaerke);

        /** Der Klang endet fuer einen Spieler. */
        void stille(UUID wer, String klang);
    }

    /**
     * Wo das Abtasten laeuft [C27]: im Plugin ueber den Scheduler, in den Proben sofort oder
     * aus einer Liste.
     */
    interface Ausfuehrer {

        /** Der Auftrag im Nebenfaden - er fragt nur die Naehte, nie Bukkit. */
        void nebenher(Runnable auftrag);

        /** Der Rueckweg in den Hauptfaden. */
        void zurueck(Runnable rueckweg);
    }

    /**
     * Die Farbnaht in zwei Teilen [C27]: {@code auswahl} liest im Nebenfaden (je Traeger seine
     * angelegten {@link #STADTARTEN}, {@code null} ohne Kosmetik-Speicher), {@code werte} nur
     * im Hauptfaden ({@code null} ohne Wirtschaft).
     */
    record Farbquelle(Supplier<Map<UUID, Map<Kosmetikart, String>>> auswahl,
                      Supplier<Kosmetikwerte> werte) {

        Farbquelle {
            if (auswahl == null || werte == null) {
                throw new IllegalArgumentException("Die Farbnaht braucht Auswahl und Werte");
            }
        }
    }

    /** Der Ausfuehrer ueber den Scheduler [C27]: Auftrag asynchron, Rueckweg per runTask. */
    static Ausfuehrer nebenfaden(Plugin plugin) {
        if (plugin == null) {
            throw new IllegalArgumentException("Ohne Plugin kein Nebenfaden");
        }
        return new Ausfuehrer() {
            @Override
            public void nebenher(Runnable auftrag) {
                plugin.getServer().getScheduler().runTaskAsynchronously(plugin, auftrag);
            }

            @Override
            public void zurueck(Runnable rueckweg) {
                plugin.getServer().getScheduler().runTask(plugin, rueckweg);
            }
        };
    }

    /** Was ein Auftrag im Nebenfaden las [C27] - nur dort beschrieben, nur danach gelesen. */
    private static final class Lesung {
        List<Festablage.Fest> feste;
        RuntimeException festfehler;
        boolean farbenGefragt;
        Map<UUID, Map<Kosmetikart, String>> auswahl;
        RuntimeException farbfehler;
        boolean fertig;
    }

    /**
     * Wie laut die Musik am Festplatz spielt [C26] - DIE EINE Stelle dieser Rechnung. Das Spiel
     * traegt einen Klang 16 Bloecke je Lautstaerke 1; damit er bis zum Umkreis reicht,
     * {@code umkreis / 16}, mindestens 1 (leiser als 1 waere nur naeher hoerbar).
     */
    static float lautstaerke(int umkreis) {
        return Math.max(1f, umkreis / 16f);
    }

    /** Die Mitte des Festplatzes - von ihr misst der Umkreis, an ihr spielt die Musik. */
    private record Mitte(double x, double y, double z) {

        static Mitte von(Festablage.Fest f) {
            return new Mitte(f.x() + 0.5, f.y(), f.z() + 0.5);
        }
    }

    /** Wer den Klang eines Fests bekommen hat - fuer genau ein stopSound am Ende. */
    private record Hoerer(String klang, Set<UUID> wer) {
    }

    private final Supplier<List<Festablage.Fest>> feste;
    private final Farbquelle farbquelle;
    private final Supplier<Werte> werte;
    private final Supplier<Instant> uhr;
    private final Buehne buehne;
    private final Ausfuehrer ausfuehrer;
    private final Logger protokoll;

    private List<Festablage.Fest> speicher = List.of();
    /** Je Stadtkasse ihre Farbe, aus dem letzten Abtasten [C26]. */
    private Map<UUID, String> farbspeicher = Map.of();
    private Instant abgetastet;
    private final Map<Long, Instant> naechsteWelle = new HashMap<>();
    private final Map<Long, Instant> naechsterKlang = new HashMap<>();
    private final Set<Long> gemeldet = new HashSet<>();
    private final Map<Long, Hoerer> hoerer = new HashMap<>();
    /**
     * Welcher Auftrag unterwegs ist [C27] - hoechstens einer: seine Runde, sonst {@link #FREI}.
     * [E31] Ein Zeichen, das auch der Nebenfaden zurueckgibt (wirft der Rueckweg, kaeme
     * {@link #uebernimm} nie) - nur ueber {@link #gibFrei}, also nie das eines neueren Auftrags.
     */
    private final java.util.concurrent.atomic.AtomicLong unterwegs =
            new java.util.concurrent.atomic.AtomicLong(Long.MIN_VALUE);
    /** Kein Auftrag unterwegs [E31]. */
    private static final long FREI = Long.MIN_VALUE;
    /** Je {@link #beende} eins weiter [C27]: ein Ergebnis aus einer frueheren Runde verfaellt. */
    private long runde;

    /**
     * @param feste die offenen Feste (geplant oder laufend), oder {@code null}, solange es
     *              kein Festbuch gibt - je Abtasten EINMAL gefragt, im Nebenfaden
     * @param farbquelle die Farbnaht (siehe {@link #stadtfarben(Map, Kosmetikwerte)}) - die
     *              Auswahl je Abtasten EINMAL im Nebenfaden, nur bei {@code stadtfarben: true}
     *              und nur mit offenem Fest; die Werte im Hauptfaden
     * @param ausfuehrer wo das Abtasten laeuft [C27]
     */
    Platzfeuerwerk(Supplier<List<Festablage.Fest>> feste, Farbquelle farbquelle,
                   Supplier<Werte> werte, Supplier<Instant> uhr, Buehne buehne,
                   Ausfuehrer ausfuehrer, Logger protokoll) {
        if (feste == null || farbquelle == null || werte == null || uhr == null
                || buehne == null || ausfuehrer == null || protokoll == null) {
            throw new IllegalArgumentException("Das Platzfeuerwerk braucht Feste, Stadtfarben,"
                    + " Werte, Uhr, Buehne, Ausfuehrer und Protokoll");
        }
        this.feste = feste;
        this.farbquelle = farbquelle;
        this.werte = werte;
        this.uhr = uhr;
        this.buehne = buehne;
        this.ausfuehrer = ausfuehrer;
        this.protokoll = protokoll;
    }

    /** Ein Schritt - jede Sekunde aus dem eigenen Lauf der Bahn C. */
    void schritt() {
        Instant jetzt = uhr.get();
        Werte w = werte.get();
        Set<Long> laufend = new HashSet<>();
        if (w.an()) {
            if (abgetastet == null
                    || !jetzt.isBefore(abgetastet.plusSeconds(w.abtastenSekunden()))) {
                abgetastet = jetzt;
                taste(w);
            }
            for (Festablage.Fest f : speicher) {
                // Der Ende-Riegel: Nach dem Ende steigt keine Welle mehr, auch wenn der
                // Speicher das Fest bis zum naechsten Abtasten noch kennt.
                if (f.beginn().isAfter(jetzt) || !f.ende().isAfter(jetzt)) {
                    continue;
                }
                laufend.add(f.id());
                feiere(f, w, jetzt);
            }
        }
        naechsteWelle.keySet().retainAll(laufend);
        naechsterKlang.keySet().retainAll(laufend);
        gemeldet.retainAll(laufend);
        List<Long> vorbei = new ArrayList<>(hoerer.keySet());
        vorbei.removeAll(laufend);
        for (Long id : vorbei) {
            stille(hoerer.remove(id));
        }
    }

    /** Beim Abschalten: jeder Klang endet, nichts bleibt gemerkt. */
    void beende() {
        for (Hoerer h : hoerer.values()) {
            stille(h);
        }
        hoerer.clear();
        naechsteWelle.clear();
        naechsterKlang.clear();
        gemeldet.clear();
        speicher = List.of();
        farbspeicher = Map.of();
        abgetastet = null;
        unterwegs.set(FREI);
        runde++;
    }

    /**
     * Das Abtasten [C27]: im Hauptfaden gefasst, was der Auftrag braucht, dann BEIDE
     * Lesungen als EIN Auftrag im Nebenfaden. Ist noch einer unterwegs, faellt dieses
     * Abtasten aus.
     */
    private void taste(Werte w) {
        if (unterwegs.get() != FREI) {
            return;
        }
        long meine = runde;
        unterwegs.set(meine);
        boolean mitFarben = w.stadtfarben();
        List<Festablage.Fest> bisher = speicher;
        try {
            ausfuehrer.nebenher(() -> lies(meine, mitFarben, bisher));
        } catch (RuntimeException fehler) {
            gibFrei(meine);
            protokoll.warning("Platzfeuerwerk: das Abtasten liess sich nicht starten ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ") - es gilt der letzte Stand bis zum naechsten Abtasten.");
        }
    }

    /**
     * DER AUFTRAG IM NEBENFADEN [C27]: die Feste, dann - nur wenn danach ein Fest offen ist
     * und {@code stadtfarben: true} - die Auswahl des Stadtschmucks. Kein veraenderliches
     * Feld, kein Bukkit; der Rueckweg geht IMMER ab, sonst bliebe {@link #unterwegs} stehen.
     * [E31] Wirft der Rueckweg selbst, gibt der Fang hier das Zeichen frei - das naechste
     * Abtasten geht wieder ab.
     *
     * @param bisher der Fest-Speicher beim Abtasten - er gilt, wenn das Lesen wirft
     */
    private void lies(long meine, boolean mitFarben, List<Festablage.Fest> bisher) {
        Lesung lesung = new Lesung();
        try {
            try {
                lesung.feste = feste.get();
            } catch (RuntimeException fehler) {
                lesung.festfehler = fehler;
            }
            List<Festablage.Fest> danach = lesung.festfehler != null ? bisher
                    : lesung.feste == null ? List.of() : lesung.feste;
            if (mitFarben && !danach.isEmpty()) {
                lesung.farbenGefragt = true;
                try {
                    lesung.auswahl = farbquelle.auswahl().get();
                } catch (RuntimeException fehler) {
                    lesung.farbfehler = fehler;
                }
            }
            lesung.fertig = true;
        } finally {
            try {
                ausfuehrer.zurueck(() -> uebernimm(meine, lesung));
            } catch (RuntimeException fehler) {
                gibFrei(meine);
                protokoll.warning("Platzfeuerwerk: das Ergebnis des Abtastens kam nicht zurueck"
                        + " (" + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                        + ").");
            }
        }
    }

    /**
     * DER RUECKWEG im Hauptfaden [C27]: erst hier werden Speicher und Farben gesetzt. Nach
     * {@link #beende} (andere Runde) oder bei {@code an: false} verfaellt das Ergebnis. Wirft
     * eine Lesung, gilt dieselbe eine Zeile je Abtasten wie zuvor: die Feste behalten den
     * letzten Stand, die Farben fallen auf {@code farben} zurueck.
     */
    private void uebernimm(long meine, Lesung lesung) {
        if (meine != runde) {
            return;
        }
        gibFrei(meine);
        if (!werte.get().an()) {
            return;
        }
        if (!lesung.fertig) {
            protokoll.warning("Platzfeuerwerk: das Abtasten brach ab - es gilt der letzte Stand"
                    + " bis zum naechsten Abtasten.");
            return;
        }
        if (lesung.festfehler != null) {
            RuntimeException fehler = lesung.festfehler;
            protokoll.warning("Platzfeuerwerk: die Feste sind nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ") - es gilt der letzte Stand bis zum naechsten Abtasten.");
        } else {
            speicher = lesung.feste == null ? List.of() : List.copyOf(lesung.feste);
        }
        farbspeicher = Map.of();
        if (!lesung.farbenGefragt) {
            return;
        }
        try {
            if (lesung.farbfehler != null) {
                throw lesung.farbfehler;
            }
            farbspeicher = Map.copyOf(stadtfarben(lesung.auswahl, farbquelle.werte().get()));
        } catch (RuntimeException fehler) {
            farbspeicher = Map.of();
            protokoll.warning("Platzfeuerwerk: die Stadtfarben sind nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                    + ") - bis zum naechsten Abtasten gelten die Farben aus "
                    + PFAD_FARBEN + ".");
        }
    }

    /**
     * [E31] DIE EINE Stelle, die einen Auftrag freigibt - nur, wenn noch DIESER unterwegs ist
     * (ein spaeter Fang eines alten Auftrags gibt nie einen neueren frei).
     */
    private void gibFrei(long meine) {
        unterwegs.compareAndSet(meine, FREI);
    }

    /** Die Farben der Welle dieses Fests: die der Stadt, sonst die aus der Datei [C26]. */
    private List<String> farbenFuer(Festablage.Fest f, Werte w) {
        String eigene = w.stadtfarben() ? farbspeicher.get(f.kasse()) : null;
        return eigene == null ? w.farben() : List.of(eigene);
    }

    /**
     * Je Stadtkasse die Farbe ihrer Wellen [C26]: die angelegte kartenfarbe, sonst der Grund
     * des angelegten stadtbanners; eine Kasse ohne beides fehlt. Dieselbe Regel wie die Karte
     * (Kartenbild): ein angelegter Posten, den die Kosmetik nicht mehr kennt, zaehlt nicht.
     *
     * @param auswahl je Traeger seine angelegten {@link #STADTARTEN} - eine Abfrage fuer alle
     */
    static Map<UUID, String> stadtfarben(Map<UUID, Map<Kosmetikart, String>> auswahl,
                                         Kosmetikwerte werte) {
        Map<UUID, String> farben = new HashMap<>();
        if (auswahl == null || werte == null) {
            return farben;
        }
        auswahl.forEach((kasse, angelegt) -> {
            if (kasse == null || angelegt == null) {
                return;
            }
            Namensbild.gezeigt(Kosmetikart.KARTENFARBE, angelegt.get(Kosmetikart.KARTENFARBE),
                            werte)
                    .map(posten -> ((Kosmetikposten.Kartenfarbe) posten.merkmal()).farbe())
                    .or(() -> Namensbild.gezeigt(Kosmetikart.STADTBANNER,
                                    angelegt.get(Kosmetikart.STADTBANNER), werte)
                            .map(posten -> ((Kosmetikposten.Stadtbanner) posten.merkmal())
                                    .grund()))
                    .ifPresent(farbe -> farben.put(kasse, farbe));
        });
        return farben;
    }

    private void feiere(Festablage.Fest f, Werte w, Instant jetzt) {
        try {
            wechsleKlang(f, w);
            Instant welle = naechsteWelle.get(f.id());
            boolean welleFaellig = welle == null || !jetzt.isBefore(welle);
            Instant klang = naechsterKlang.get(f.id());
            boolean klangFaellig = !w.klang().isEmpty()
                    && (klang == null || !jetzt.isBefore(klang));
            if (!welleFaellig && !klangFaellig) {
                return;
            }
            List<UUID> nah = imUmkreis(f, w.umkreis());
            if (welleFaellig) {
                naechsteWelle.put(f.id(), jetzt.plusSeconds(w.welleSekunden()));
                if (!nah.isEmpty() && buehne.geladen(f.welt(), f.x(), f.z())) {
                    buehne.welle(f.welt(), f.x(), f.y(), f.z(), w.raketenJeWelle(),
                            farbenFuer(f, w));
                }
            }
            if (klangFaellig) {
                naechsterKlang.put(f.id(), jetzt.plusSeconds(w.wiederholenSekunden()));
                Hoerer h = hoerer.computeIfAbsent(f.id(),
                        id -> new Hoerer(w.klang(), new LinkedHashSet<>()));
                Mitte mitte = Mitte.von(f);
                float laut = lautstaerke(w.umkreis());
                for (UUID wer : nah) {
                    h.wer().add(wer);
                    buehne.klang(wer, f.welt(), mitte.x(), mitte.y(), mitte.z(), h.klang(),
                            laut);
                }
            }
        } catch (RuntimeException fehler) {
            if (gemeldet.add(f.id())) {
                protokoll.warning("Platzfeuerwerk am Festplatz von " + f.stadt() + " (Fest "
                        + f.id() + ") gestoert - " + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage() + ". Weitere Stoerungen dieses Fests stehen"
                        + " nicht mehr im Protokoll.");
            }
        }
    }

    /**
     * DER KLANGWECHSEL [C27] - die EINE Stelle: weicht {@code musik.klang} (neu geladen) vom
     * Klang ab, den die Hoerer dieses Fests bekamen, endet der alte fuer genau diese Hoerer,
     * und der Hoerer entsteht mit dem neuen Klang neu - sofort faellig. Auch {@code ""}
     * (Musik aus mitten im Fest): dann bleibt es still.
     */
    private void wechsleKlang(Festablage.Fest f, Werte w) {
        Hoerer h = hoerer.get(f.id());
        if (h == null || h.klang().equals(w.klang())) {
            return;
        }
        hoerer.remove(f.id());
        naechsterKlang.remove(f.id());
        stille(h);
    }

    /** Der Umkreis-Riegel: nur wer hoechstens {@code umkreis} Bloecke vom Festplatz steht. */
    private List<UUID> imUmkreis(Festablage.Fest f, int umkreis) {
        List<UUID> nah = new ArrayList<>();
        double grenze = (double) umkreis * umkreis;
        Mitte mitte = Mitte.von(f);
        for (Anwesend a : buehne.spielerIn(f.welt())) {
            double dx = a.x() - mitte.x();
            double dy = a.y() - mitte.y();
            double dz = a.z() - mitte.z();
            if (dx * dx + dy * dy + dz * dz <= grenze) {
                nah.add(a.kennung());
            }
        }
        return nah;
    }

    private void stille(Hoerer h) {
        for (UUID wer : h.wer()) {
            try {
                buehne.stille(wer, h.klang());
            } catch (RuntimeException fehler) {
                protokoll.warning("Platzfeuerwerk: der Klang fuer " + wer + " liess sich nicht"
                        + " beenden - " + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage() + ".");
            }
        }
    }

    // --- Die Datei ------------------------------------------------------------------------

    /** Liest {@code platzfeuerwerk:} - je falscher Wert eine Klage, es gilt die Vorgabe. */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Werte v = Werte.VORGABE;
        Werte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            int abtasten = Jagdliste.ganz(wurzel, PFAD_ABTASTEN, v.abtastenSekunden(),
                    KUERZESTES_ABTASTEN, HOECHSTE_SEKUNDEN, klagen, bericht);
            int welle = Jagdliste.ganz(wurzel, PFAD_WELLE, v.welleSekunden(), 1,
                    HOECHSTE_SEKUNDEN, klagen, bericht);
            int raketen = Jagdliste.ganz(wurzel, PFAD_RAKETEN, v.raketenJeWelle(), 1,
                    HOECHSTE_RAKETEN, klagen, bericht);
            List<String> farben = farben(wurzel, v.farben(), klagen, bericht);
            int umkreis = Jagdliste.ganz(wurzel, PFAD_UMKREIS, v.umkreis(), 1,
                    HOECHSTER_UMKREIS, klagen, bericht);
            String klang = klang(wurzel, v.klang(), klagen, bericht);
            int wiederholen = Jagdliste.ganz(wurzel, PFAD_MUSIK_WIEDERHOLEN,
                    v.wiederholenSekunden(), 1, HOECHSTE_SEKUNDEN, klagen, bericht);
            boolean stadtfarben = Jagdliste.janein(wurzel, PFAD_STADTFARBEN, v.stadtfarben(),
                    klagen, bericht);
            werte = new Werte(an, abtasten, welle, raketen, farben, umkreis, klang,
                    wiederholen, stadtfarben);
        }
        bericht.add(probe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /** Die Berichtzeile der geltenden Werte - beim Start und beim Neuladen. */
    static String probe(Werte w) {
        return "Platzfeuerwerk: " + (w.an() ? "an" : "aus") + ", je Fest alle "
                + w.welleSekunden() + " s " + w.raketenJeWelle() + " Raketen in "
                + w.farben().size() + " Farben, Umkreis " + w.umkreis() + ", Feste gelesen alle "
                + w.abtastenSekunden() + " s, Musik "
                + (w.klang().isEmpty() ? "aus" : w.klang() + " alle " + w.wiederholenSekunden()
                + " s") + ", Stadtfarben " + (w.stadtfarben() ? "an" : "aus") + ".";
    }

    /** Beim Neuladen je geaenderter Wert eine Zeile - kein Wert wechselt stumm. */
    static List<String> neuladezeilen(Werte alt, Werte neu) {
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_ABTASTEN, alt.abtastenSekunden(), neu.abtastenSekunden());
        nenne(zeilen, PFAD_WELLE, alt.welleSekunden(), neu.welleSekunden());
        nenne(zeilen, PFAD_RAKETEN, alt.raketenJeWelle(), neu.raketenJeWelle());
        nenne(zeilen, PFAD_FARBEN, alt.farben(), neu.farben());
        nenne(zeilen, PFAD_UMKREIS, alt.umkreis(), neu.umkreis());
        nenne(zeilen, PFAD_MUSIK_KLANG, "\"" + alt.klang() + "\"", "\"" + neu.klang() + "\"");
        nenne(zeilen, PFAD_MUSIK_WIEDERHOLEN, alt.wiederholenSekunden(),
                neu.wiederholenSekunden());
        nenne(zeilen, PFAD_STADTFARBEN, alt.stadtfarben(), neu.stadtfarben());
        return zeilen;
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add("Neu geladen: " + pfad + " " + alt + " -> " + neu + ".");
        }
    }

    private static List<String> farben(ConfigurationSection wurzel, List<String> vorgabe,
                                       List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_FARBEN, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_FARBEN, "die Vorgabe"));
            return vorgabe;
        }
        Object roh = wurzel.get(PFAD_FARBEN);
        if (!(roh instanceof List<?> liste)) {
            klagen.add(PFAD_FARBEN + " ist keine Liste - es gilt die Vorgabe.");
            return vorgabe;
        }
        List<String> gelesen = new ArrayList<>();
        for (Object eintrag : liste) {
            if (!(eintrag instanceof String farbe) || !farbe.matches(HEX)) {
                klagen.add(PFAD_FARBEN + ": " + Wirtschaftsliste.wieGetippt(eintrag)
                        + " ist keine Farbe wie \"#ff7a1a\" - sie faellt weg.");
            } else if (gelesen.size() >= HOECHSTE_FARBEN) {
                klagen.add(PFAD_FARBEN + ": mehr als " + HOECHSTE_FARBEN + " Farben - "
                        + farbe + " faellt weg.");
            } else {
                gelesen.add(farbe);
            }
        }
        if (gelesen.isEmpty()) {
            klagen.add(PFAD_FARBEN + " hat keine gueltige Farbe - es gilt die Vorgabe.");
            return vorgabe;
        }
        return List.copyOf(gelesen);
    }

    private static String klang(ConfigurationSection wurzel, String vorgabe,
                                List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_MUSIK_KLANG, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_MUSIK_KLANG, vorgabe));
            return vorgabe;
        }
        Object roh = wurzel.get(PFAD_MUSIK_KLANG);
        if (roh instanceof String text && (text.isEmpty() || text.matches(KLANG))) {
            return text;
        }
        klagen.add(PFAD_MUSIK_KLANG + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet"
                + " wird ein Klangschluessel wie \"minecraft:music_disc.cat\" oder \"\" (keine"
                + " Musik). Es gilt " + vorgabe + ".");
        return vorgabe;
    }

    // --- Bukkit ---------------------------------------------------------------------------

    /** Die Formen der Wellen, reihum je Rakete - was das Spiel zeichnen kann. */
    private static final FireworkEffect.Type[] FORMEN = {FireworkEffect.Type.BALL_LARGE,
        FireworkEffect.Type.BURST, FireworkEffect.Type.STAR, FireworkEffect.Type.BALL};
    /** So weit streuen die Raketen um den Festplatz, in Bloecken. */
    private static final double STREUUNG = 4.0;

    /**
     * Die Buehne ueber Bukkit.
     *
     * @param marke dieselbe Marke wie die der Feuerwerkswache - sie bricht den Schaden ab
     */
    static Buehne ueberBukkit(Server server, NamespacedKey marke) {
        if (server == null || marke == null) {
            throw new IllegalArgumentException("Ohne Server und Marke kein Platzfeuerwerk");
        }
        return new Buehne() {
            private World welt(String schluessel) {
                NamespacedKey name = NamespacedKey.fromString(schluessel);
                return name == null ? null : server.getWorld(name);
            }

            @Override
            public boolean geladen(String schluessel, int x, int z) {
                World welt = welt(schluessel);
                return welt != null && welt.isChunkLoaded(x >> 4, z >> 4);
            }

            @Override
            public List<Anwesend> spielerIn(String schluessel) {
                World welt = welt(schluessel);
                if (welt == null) {
                    return List.of();
                }
                List<Anwesend> da = new ArrayList<>();
                for (Player p : welt.getPlayers()) {
                    Location ort = p.getLocation();
                    da.add(new Anwesend(p.getUniqueId(), ort.getX(), ort.getY(), ort.getZ()));
                }
                return da;
            }

            @Override
            public void welle(String schluessel, int x, int y, int z, int raketen,
                              List<String> farben) {
                World welt = welt(schluessel);
                if (welt == null) {
                    return;
                }
                List<Color> farbtoene = new ArrayList<>();
                for (String farbe : farben) {
                    farbtoene.add(Effekthand.farbe(farbe));
                }
                ThreadLocalRandom zufall = ThreadLocalRandom.current();
                for (int i = 0; i < raketen; i++) {
                    FireworkEffect effekt = FireworkEffect.builder()
                            .with(FORMEN[i % FORMEN.length])
                            .withColor(farbtoene.get(i % farbtoene.size()))
                            .withFade(farbtoene.get((i + 1) % farbtoene.size()))
                            .flicker(i % 2 == 0)
                            .trail(true)
                            .build();
                    Location ort = new Location(welt,
                            x + 0.5 + zufall.nextDouble(-STREUUNG, STREUUNG), y + 1.0,
                            z + 0.5 + zufall.nextDouble(-STREUUNG, STREUUNG));
                    welt.spawn(ort, Firework.class, neu -> {
                        FireworkMeta meta = neu.getFireworkMeta();
                        meta.addEffect(effekt);
                        meta.setPower(1);
                        neu.setFireworkMeta(meta);
                        neu.getPersistentDataContainer().set(marke, PersistentDataType.BYTE,
                                (byte) 1);
                        neu.setPersistent(false);
                    });
                }
            }

            @Override
            public void klang(UUID wer, String schluessel, double x, double y, double z,
                              String klang, float lautstaerke) {
                Player p = server.getPlayer(wer);
                World welt = welt(schluessel);
                if (p != null && welt != null) {
                    p.playSound(new Location(welt, x, y, z), klang, SoundCategory.RECORDS,
                            lautstaerke, 1f);
                }
            }

            @Override
            public void stille(UUID wer, String klang) {
                Player p = server.getPlayer(wer);
                if (p != null) {
                    p.stopSound(klang, SoundCategory.RECORDS);
                }
            }
        };
    }
}
