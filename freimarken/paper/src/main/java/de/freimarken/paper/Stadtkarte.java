package de.freimarken.paper;

import de.freimarken.kern.Bannerbild;
import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Kartentext;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Stadtmarke;
import de.freimarken.kern.Wappen;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Logger;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Die Freistaedte auf der Karte - als NEUTRALE DATEI [Plan 15 Zeile 18a, K7; Bahn H42].
 *
 * <p><b>Keine Abhaengigkeit zu einem Kartenprogramm</b> (Nutzerentscheid 12.12.): Das
 * Plugin schreibt den Stand der Ebene als JSON nach {@code plugins/Freimarken/karte/}
 * ({@value #DATEI}) und die Banner- und Wappenbilder daneben nach {@code bilder/}. Was
 * daraus eine Karte macht, ist Sache des Managers (app/services/bluemap_service.py): Er
 * liest die Datei im Takt, schreibt die Ebene als Markersatz in die Kartenkonfiguration
 * und laedt die Karte nur bei einer Aenderung neu. Ohne Manager und ohne Kartenprogramm
 * liegt die Datei einfach da - das Spiel laeuft unveraendert.
 *
 * <p><b>Was in der Datei steht</b>: je Stadt die Flaeche bis zur Feldkante (x1/z1/x2/z2),
 * die Farbe, die Beschriftung (roh - das Kartenprogramm maskiert sie selbst), das Detail
 * (jede Zeile fuer sich HTML-maskiert, mit {@code <br>} verbunden) und, mit Banner oder
 * Wappen, das Symbol in der Feldmitte samt Bildname und Anker. Das Wappen geht vor dem
 * Banner, unter derselben Kennung [E16].
 *
 * <p><b>Geschrieben wird nebenher</b> und nur, wenn sich der Inhalt geaendert hat; ueber
 * eine Zwischendatei, damit der Manager nie eine halbe Datei liest. Ein aelterer Stand
 * nach einem neueren gilt nicht. Scheitert das Schreiben, erfaehrt es der Lauf (er
 * versucht es im naechsten Takt erzwungen erneut), und die Klage kommt einmal je Ort
 * und Fehlertyp.
 *
 * <p><b>Angemeldet</b> (Stadtschmuck zu kaufen [R3]) ist die Karte, solange das
 * Kartenprogramm ({@value #ANZEIGER}) auf diesem Server laeuft - gefragt wird nur der
 * Pluginname, keine Klasse daraus.
 */
final class Stadtkarte implements Kartenziel {

    /** Die Kennung der Ebene (Markersatz) - der Manager schreibt sie so in die Karte. */
    static final String EBENE = "freimarken-freistaedte";

    /** Der Ordner unter dem Pluginordner. */
    static final String ORDNER = "karte";

    /** Die Datei mit dem Stand der Ebene. */
    static final String DATEI = "freistaedte.json";

    /** Der Unterordner der Bilder (Banner, Wappen). */
    static final String BILDER = "bilder";

    /** Die Form der Datei; der Manager liest nur diese. */
    static final int FASSUNG = 1;

    /** Das Kartenprogramm, nach dessen Pluginnamen {@link #angemeldet()} fragt. */
    static final String ANZEIGER = "BlueMap";

    /** Die Hoehe der Flaechen und Symbole: eins ueber dem Feldboden. */
    static final float HOEHE = Feldboden.BODEN + 1;

    /** Bildname eines Wappens: Vorsilbe, Fingerabdruck, Groesse. */
    static final String WAPPEN_VORSILBE = "freimarken-wappen-";

    private final Path ordner;
    private final String dimension;
    private final Consumer<Runnable> nebenher;
    private final BooleanSupplier anzeigerLaeuft;
    private final Logger protokoll;
    private final AtomicLong gezaehlt = new AtomicLong();
    private long geschrieben;
    private boolean beendet;
    private Set<String> beklagt = Set.of();

    Stadtkarte(Path ordner, String dimension, Consumer<Runnable> nebenher,
               BooleanSupplier anzeigerLaeuft, Logger protokoll) {
        this.ordner = ordner;
        this.dimension = dimension;
        this.nebenher = nebenher;
        this.anzeigerLaeuft = anzeigerLaeuft;
        this.protokoll = protokoll;
    }

    /** Die Karte des Plugins: Ordner im Pluginordner, Schreiben in einer Hintergrundaufgabe. */
    static Stadtkarte melde(JavaPlugin plugin, org.bukkit.World welt) {
        return new Stadtkarte(plugin.getDataFolder().toPath().resolve(ORDNER),
                welt.getKey().toString(), tat -> plugin.getServer().getScheduler()
                        .runTaskAsynchronously(plugin, tat),
                () -> plugin.getServer().getPluginManager().isPluginEnabled(ANZEIGER),
                plugin.getLogger());
    }

    @Override
    public void zeige(Kartenziel.Stand stand, Runnable gescheitert) {
        long nummer = gezaehlt.incrementAndGet();
        nebenher.accept(() -> schreibe(stand, nummer, gescheitert));
    }

    synchronized void schreibe(Kartenziel.Stand stand, long nummer, Runnable gescheitert) {
        if (beendet || nummer < geschrieben) {
            return;
        }
        geschrieben = nummer;
        Map<String, Throwable> fehler = new LinkedHashMap<>();
        try {
            Path bilder = ordner.resolve(BILDER);
            Files.createDirectories(bilder);
            int groesse = stand.werte().bannerGroesse();
            String text = inhalt(stand, dimension,
                    banner -> bild(bilder, Bannerbild.dateiname(banner, groesse),
                            () -> Bannerbild.png(banner, groesse)),
                    wappen -> bild(bilder, wappenname(wappen, groesse),
                            () -> wappen.png(groesse)),
                    (stadt, wurf) -> fehler.putIfAbsent(
                            "das Banner von " + stadt.marke().name(), wurf));
            schreibeWennAnders(ordner.resolve(DATEI), text);
        } catch (IOException | RuntimeException | LinkageError wurf) {
            fehler.put("die Ebene", wurf);
        }
        beklage(fehler);
        if (!fehler.isEmpty()) {
            gescheitert.run();
        }
    }

    private void beklage(Map<String, Throwable> fehler) {
        Set<String> jetzt = new HashSet<>();
        for (Map.Entry<String, Throwable> eintrag : fehler.entrySet()) {
            Throwable wurf = eintrag.getValue();
            String schluessel = eintrag.getKey() + "|" + wurf.getClass().getName();
            jetzt.add(schluessel);
            if (beklagt.contains(schluessel)) {
                continue;
            }
            protokoll.warning("Karte: " + eintrag.getKey() + " liess sich nicht in die"
                    + " Kartendatei schreiben - " + wurf.getClass().getSimpleName() + ": "
                    + wurf.getMessage() + ". " + (eintrag.getKey().equals("die Ebene")
                            ? "Die Datei bleibt, wie sie war"
                            : "Die Flaeche der Stadt steht ohne das Symbol")
                    + "; der naechste Takt versucht es erneut, und diese Zeile kommt erst"
                    + " wieder, wenn es dort einmal ging.");
        }
        beklagt = Set.copyOf(jetzt);
    }

    /**
     * Der Inhalt der Datei - ohne Ablage pruefbar. Ein Bildfehler kostet nur das Symbol
     * DIESER Stadt; ihre Flaeche und jede andere Stadt stehen.
     */
    static String inhalt(Kartenziel.Stand stand, String dimension,
                         Function<Kosmetikposten.Stadtbanner, String> bannerbild,
                         Function<Wappen, String> wappenbild,
                         BiConsumer<Kartenziel.Stadt, Throwable> bannerFehler) {
        int groesse = stand.werte().bannerGroesse();
        StringBuilder text = new StringBuilder();
        text.append("{\n  \"fassung\": ").append(FASSUNG)
                .append(",\n  \"dimension\": ").append(json(dimension))
                .append(",\n  \"ebene\": ").append(json(EBENE))
                .append(",\n  \"name\": ").append(json(stand.ebene()))
                .append(",\n  \"an\": ").append(stand.werte().an())
                .append(",\n  \"hoehe\": ").append(zahl(HOEHE))
                .append(",\n  \"deckkraft\": ").append(zahl(stand.werte().deckkraftProzent() / 100f))
                .append(",\n  \"linie\": ").append(zahl(stand.werte().linieProzent() / 100f))
                .append(",\n  \"staedte\": [");
        boolean erste = true;
        for (Kartenziel.Stadt stadt : stand.werte().an() ? stand.staedte()
                : List.<Kartenziel.Stadt>of()) {
            Stadtmarke marke = stadt.marke();
            text.append(erste ? "\n    {" : ",\n    {");
            erste = false;
            text.append("\"id\": ").append(json(marke.id()))
                    .append(", \"name\": ").append(json(marke.name()))
                    .append(", \"detail\": ").append(json(detail(stadt.detail())))
                    .append(", \"x1\": ").append(marke.x1())
                    .append(", \"z1\": ").append(marke.z1())
                    .append(", \"x2\": ").append(marke.x2())
                    .append(", \"z2\": ").append(marke.z2())
                    .append(", \"farbe\": ").append(json(String.format(Locale.ROOT, "#%06x",
                            marke.farbwert() & 0xFFFFFF)));
            if (stadt.wappen().isPresent() || marke.banner().isPresent()) {
                String bild = null;
                try {
                    bild = stadt.wappen().isPresent()
                            ? wappenbild.apply(stadt.wappen().get())
                            : bannerbild.apply(marke.banner().get());
                } catch (RuntimeException | LinkageError fehler) {
                    bannerFehler.accept(stadt, fehler);
                }
                if (bild != null) {
                    text.append(", \"symbol\": {\"id\": ").append(json(marke.bannerId()))
                            .append(", \"bild\": ").append(json(bild))
                            .append(", \"x\": ").append(zahl(marke.mitteX() + 0.5))
                            .append(", \"z\": ").append(zahl(marke.mitteZ() + 0.5))
                            .append(", \"anker_x\": ").append(Bannerform.BREITE * groesse / 2)
                            .append(", \"anker_y\": ").append(Bannerform.HOEHE * groesse)
                            .append("}");
                }
            }
            text.append("}");
        }
        text.append(erste ? "]\n}\n" : "\n  ]\n}\n");
        return text.toString();
    }

    /** Das Detail: jede Zeile fuer sich maskiert, verbunden mit einem Zeilenumbruch. */
    static String detail(List<String> zeilen) {
        List<String> maskiert = new ArrayList<>();
        for (String zeile : zeilen) {
            maskiert.add(Kartentext.html(zeile));
        }
        return String.join("<br>", maskiert);
    }

    /** Der Bildname eines Wappens - nach Fingerabdruck und Groesse. */
    static String wappenname(Wappen wappen, int groesse) {
        return WAPPEN_VORSILBE + wappen.fingerabdruck() + "-" + groesse + ".png";
    }

    /** Legt das Bild an, wenn es fehlt; sonst wird es nur gefunden. Gibt den Namen. */
    static String bild(Path bilder, String name, java.util.function.Supplier<byte[]> png) {
        Path datei = bilder.resolve(name);
        if (!Files.isRegularFile(datei)) {
            try {
                Path zwischen = bilder.resolve(name + ".neu");
                Files.write(zwischen, png.get());
                ersetze(zwischen, datei);
            } catch (IOException fehler) {
                throw new UncheckedIOException(fehler);
            }
        }
        return name;
    }

    /** Schreibt die Datei ueber eine Zwischendatei - und nur, wenn sich etwas aendert. */
    static boolean schreibeWennAnders(Path datei, String text) throws IOException {
        byte[] neu = text.getBytes(StandardCharsets.UTF_8);
        if (Files.isRegularFile(datei) && java.util.Arrays.equals(Files.readAllBytes(datei), neu)) {
            return false;
        }
        Path zwischen = datei.resolveSibling(datei.getFileName() + ".neu");
        Files.write(zwischen, neu);
        ersetze(zwischen, datei);
        return true;
    }

    private static void ersetze(Path zwischen, Path ziel) throws IOException {
        try {
            Files.move(zwischen, ziel, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException fehler) {
            Files.move(zwischen, ziel, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Eine JSON-Zeichenkette: Anfuehrung, Rueckstrich und Steuerzeichen maskiert. */
    static String json(String wert) {
        StringBuilder aus = new StringBuilder("\"");
        for (int i = 0; i < wert.length(); i++) {
            char zeichen = wert.charAt(i);
            if (zeichen == '"' || zeichen == (char) 92) {
                aus.append((char) 92).append(zeichen);
            } else if (zeichen < 0x20 || zeichen == 0x2028 || zeichen == 0x2029) {
                aus.append(String.format(Locale.ROOT, "%cu%04x", (char) 92, (int) zeichen));
            } else {
                aus.append(zeichen);
            }
        }
        return aus.append('"').toString();
    }

    private static String zahl(double wert) {
        return String.format(Locale.ROOT, "%.4f", wert).replaceAll("0+$", "")
                .replaceAll("[.]$", ".0");
    }

    /** Angemeldet, solange das Kartenprogramm auf diesem Server laeuft [R3]. */
    @Override
    public boolean angemeldet() {
        try {
            return anzeigerLaeuft.getAsBoolean();
        } catch (RuntimeException fehler) {
            return false;
        }
    }

    /** Nach dem Abschalten schreibt keiner mehr; ein laufendes Schreiben wird abgewartet. */
    @Override
    public synchronized void beende() {
        beendet = true;
    }
}
