package de.freimarken.paper;

import de.bluecolored.bluemap.api.AssetStorage;
import de.bluecolored.bluemap.api.BlueMapAPI;
import de.bluecolored.bluemap.api.BlueMapMap;
import de.bluecolored.bluemap.api.BlueMapWorld;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import de.bluecolored.bluemap.api.markers.POIMarker;
import de.bluecolored.bluemap.api.markers.ShapeMarker;
import de.bluecolored.bluemap.api.math.Color;
import de.bluecolored.bluemap.api.math.Shape;
import de.freimarken.kern.Bannerbild;
import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Kartentext;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Stadtmarke;
import de.freimarken.kern.Wappen;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Logger;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Die Freistaedte auf BlueMap - DIE EINE Klasse, die BlueMap kennt [Plan 15 Zeile 18a, K7].
 *
 * <p><b>Nur hier steht BlueMap</b>, und das ist die Bedingung dafuer, dass Freimarken ohne
 * BlueMap startet: Das Plugin baut diese Klasse nur, wenn BlueMap laeuft, und faengt beim
 * Anmelden auch einen {@link LinkageError} (eine BlueMap-Fassung mit anderer
 * Schnittstelle). Alles, was zu entscheiden ist - welche Stadt, welche Farbe, welches
 * Banner -, steht im Kern ({@code Kartenbild}); hier wird nur hingeschrieben.
 *
 * <p><b>Marker aus der Schnittstelle speichert BlueMap nicht.</b> Nach jedem Start und
 * jedem {@code bluemap reload} ruft BlueMap die Anmeldung erneut, und dann wird alles neu
 * gesetzt - erzwungen, ueber den Hauptfaden, weil der Rueckruf aus einem Faden von BlueMap
 * kommt und der Lauf die Ablage liest.
 *
 * <p><b>Geschrieben wird ausserhalb des Hauptfadens</b>: Bilder schreiben ist Dateiarbeit,
 * und der Stand ist unveraenderlich. Je Karte der Welt wird eine NEUE Ebene ganz gebaut und
 * als Ganzes eingesetzt - eine Stadt, die fehlt, ist damit weg, ohne dass jemand sie
 * einzeln loeschen muesste.
 */
final class Stadtkarte implements Kartenziel {

    /** Der Schluessel unserer Ebene auf jeder Karte. */
    static final String EBENE = "freimarken-freistaedte";

    /**
     * Die Hoehe der Flaechen: einen Block ueber dem Boden der Freistaedte. Ohne Tiefenprobe
     * gezeichnet, darum verdeckt kein Haus sie.
     */
    static final float HOEHE = Feldboden.BODEN + 1;

    private final Object welt;
    private final Consumer<Runnable> nebenher;
    private final Logger protokoll;
    private final Consumer<BlueMapAPI> beimStart;
    private final Consumer<BlueMapAPI> beimEnde;
    private final AtomicLong gezaehlt = new AtomicLong();

    /** Die Schnittstelle, solange BlueMap laeuft - sonst {@code null}. */
    private volatile BlueMapAPI api;

    /** Die Nummer des zuletzt geschriebenen Standes - ein aelterer wird verworfen. */
    private long geschrieben;

    /** Ob BlueMap die Welt schon einmal nicht kannte - die Klage kommt einmal. */
    private boolean weltFehlte;

    /**
     * Was schon beklagt ist - je Ort (die Ebene oder das Banner einer Stadt) und Fehlertyp
     * EINE Zeile, bis es dort einmal ging [R3, K7-Fund 2].
     *
     * <p>Ein gescheiterter Stand wird im naechsten Minutentakt neu geschrieben; ohne dieses
     * Gedaechtnis stuende dieselbe Klage jede Minute im Protokoll.
     */
    private Set<String> beklagt = Set.of();

    /**
     * @param welt      die Welt der Freistaedte, wie BlueMap sie sucht ({@code getWorld})
     * @param nebenher  wie ausserhalb des Hauptfadens geschrieben wird
     * @param erzwinge  was nach jedem Start von BlueMap geschieht - der erzwungene Lauf
     */
    Stadtkarte(Object welt, Consumer<Runnable> nebenher, Runnable erzwinge,
               Logger protokoll) {
        this.welt = welt;
        this.nebenher = nebenher;
        this.protokoll = protokoll;
        this.beimStart = neu -> {
            api = neu;
            erzwinge.run();
        };
        this.beimEnde = alt -> api = null;
    }

    /**
     * Meldet die Karte bei BlueMap an - nur zu rufen, wenn BlueMap laeuft.
     *
     * <p>Laeuft BlueMap schon, ruft es die Anmeldung sofort; sonst beim Start. Danach bei
     * jedem {@code bluemap reload} wieder.
     */
    static Stadtkarte melde(JavaPlugin plugin, org.bukkit.World welt, Runnable erzwinge) {
        Stadtkarte karte = new Stadtkarte(welt, tat -> plugin.getServer().getScheduler()
                .runTaskAsynchronously(plugin, tat), erzwinge, plugin.getLogger());
        BlueMapAPI.onEnable(karte.beimStart);
        BlueMapAPI.onDisable(karte.beimEnde);
        return karte;
    }

    @Override
    public void zeige(Kartenziel.Stand stand, Runnable gescheitert) {
        long nummer = gezaehlt.incrementAndGet();
        nebenher.accept(() -> schreibe(stand, nummer, gescheitert));
    }

    /**
     * Schreibt einen Stand auf jede Karte der Welt.
     *
     * <p>{@code synchronized}, und ein aelterer Stand nach einem neueren wird verworfen:
     * Zwei Laeufe kurz hintereinander duerfen nicht in der falschen Folge ankommen. Laeuft
     * BlueMap gerade nicht, geschieht nichts - der naechste Start ruft ohnehin erzwungen.
     *
     * <p><b>Ein Bannerfehler kostet nur das Banner DIESER Stadt</b> [R3, K7-Fund 2]: Die
     * Flaeche und alle anderen Staedte werden geschrieben (siehe {@link #ebene}). Bis R3
     * warf ein unschreibbares Bild die ganze Ebene hinaus, und eine aufgegebene Stadt blieb
     * auf der Karte. Scheitert etwas - ein Banner oder die Ebene -, steht es EINMAL je Ort
     * und Fehlertyp im Protokoll, und {@code gescheitert} sagt es dem Lauf: Der naechste
     * Takt schreibt neu.
     */
    synchronized void schreibe(Kartenziel.Stand stand, long nummer, Runnable gescheitert) {
        if (nummer < geschrieben) {
            return;
        }
        geschrieben = nummer;
        BlueMapAPI jetzt = api;
        if (jetzt == null) {
            return;
        }
        Map<String, Throwable> fehler = new LinkedHashMap<>();
        try {
            Optional<BlueMapWorld> blauwelt = jetzt.getWorld(welt);
            if (blauwelt.isEmpty()) {
                if (!weltFehlte) {
                    weltFehlte = true;
                    protokoll.warning("Karte: BlueMap kennt die Welt der Freistaedte nicht -"
                            + " die Ebene bleibt leer, und Stadtschmuck ist bis dahin nicht"
                            + " zu kaufen. Laeuft BlueMap auf einem anderen Server, oder hat"
                            + " die Welt dort keine Karte?");
                }
                return;
            }
            weltFehlte = false;
            for (BlueMapMap karte : blauwelt.get().getMaps()) {
                if (!stand.werte().an()) {
                    karte.getMarkerSets().remove(EBENE);
                    continue;
                }
                karte.getMarkerSets().put(EBENE, ebene(stand,
                        banner -> bildadresse(karte.getAssetStorage(), banner,
                                stand.werte().bannerGroesse()),
                        wappen -> bildadresse(karte.getAssetStorage(), wappen,
                                stand.werte().bannerGroesse()),
                        (stadt, wurf) -> fehler.putIfAbsent(
                                "das Banner von " + stadt.marke().name(), wurf)));
            }
        } catch (RuntimeException | LinkageError wurf) {
            fehler.put("die Ebene", wurf);
        }
        beklage(fehler);
        if (!fehler.isEmpty()) {
            gescheitert.run();
        }
    }

    /**
     * Schreibt je Ort und Fehlertyp EINE Klage - und vergisst, was wieder geht.
     *
     * <p>Mit dem Typ (Notiz fehlertyp-in-die-klage): Ein Programmfehler darf nicht wie ein
     * voller Datentraeger aussehen.
     */
    private void beklage(Map<String, Throwable> fehler) {
        Set<String> jetzt = new HashSet<>();
        for (Map.Entry<String, Throwable> eintrag : fehler.entrySet()) {
            Throwable wurf = eintrag.getValue();
            String schluessel = eintrag.getKey() + "|" + wurf.getClass().getName();
            jetzt.add(schluessel);
            if (beklagt.contains(schluessel)) {
                continue;
            }
            protokoll.warning("Karte: " + eintrag.getKey() + " liess sich nicht auf die"
                    + " Karte schreiben - " + wurf.getClass().getSimpleName() + ": "
                    + wurf.getMessage() + ". " + (eintrag.getKey().equals("die Ebene")
                            ? "Die Karte bleibt, wie sie war"
                            : "Die Flaeche der Stadt steht ohne das Symbol")
                    + "; der naechste Takt versucht es erneut, und diese Zeile kommt erst"
                    + " wieder, wenn es dort einmal ging.");
        }
        beklagt = Set.copyOf(jetzt);
    }

    /**
     * Die Ebene eines Standes - je Stadt eine Flaeche und, mit Banner, ein Symbol.
     *
     * <p><b>Das Detail geht durch {@link Kartentext#html}, die Beschriftung NICHT</b>
     * [gemessen an bluemap-api 2.8.2, javap]: {@code Marker.setLabel} maskiert
     * {@code & < >} selbst, das Detail nimmt BlueMap als HTML, wie es kommt. Eine
     * Beschriftung, die schon maskiert hereinkaeme, stuende doppelt maskiert auf der Karte
     * ({@code &amp;amp;}). Darum steht jedes Detail - auch das des Banners, das sonst die
     * Beschriftung zeigte - ausdruecklich da. Die Zeilen des Details werden einzeln
     * maskiert und mit einem Umbruch verbunden, den nur dieses Programm setzt. Der Name der
     * Ebene kommt aus der Sprachdatei des Betreibers und geht unveraendert ins Menue der
     * Karte.
     *
     * <p><b>Je Stadt gefangen</b> [R3, K7-Fund 2]: Wirft das Bild eines Banners (die Ablage
     * der Karte, ImageIO), fehlt nur das Symbol DIESER Stadt - ihre Flaeche steht, und
     * jede andere Stadt kommt dazu. Was warf, geht an {@code bannerFehler}.
     *
     * @param bildadresse  woher das Bild eines Banners kommt - schreibt es, wenn noetig
     * @param bannerFehler wer erfaehrt, dass das Banner einer Stadt nicht ging
     */
    static MarkerSet ebene(Kartenziel.Stand stand,
                           Function<Kosmetikposten.Stadtbanner, String> bildadresse,
                           BiConsumer<Kartenziel.Stadt, Throwable> bannerFehler) {
        return ebene(stand, bildadresse, wappen -> {
            throw new IllegalStateException("Stadtwappen ohne Bildadresse");
        }, bannerFehler);
    }

    /**
     * Die Ebene mit Stadtwappen [09.12.2026, E16]: Traegt eine Stadt ein Stadtwappen, steht
     * es VOR dem gekauften Stadtbanner - an derselben Stelle und unter derselben Kennung, also
     * nie zwei Symbole. Ohne Wappen das Banner, ohne beides nur die Flaeche.
     *
     * @param wappenadresse woher das Bild eines Stadtwappens kommt - schreibt es, wenn noetig
     */
    static MarkerSet ebene(Kartenziel.Stand stand,
                           Function<Kosmetikposten.Stadtbanner, String> bildadresse,
                           Function<Wappen, String> wappenadresse,
                           BiConsumer<Kartenziel.Stadt, Throwable> bannerFehler) {
        MarkerSet ebene = new MarkerSet(stand.ebene(), true, false);
        float flaeche = stand.werte().deckkraftProzent() / 100f;
        float linie = stand.werte().linieProzent() / 100f;
        int groesse = stand.werte().bannerGroesse();
        for (Kartenziel.Stadt stadt : stand.staedte()) {
            Stadtmarke marke = stadt.marke();
            // ROH: BlueMap maskiert die Beschriftung selbst (siehe oben).
            String name = marke.name();
            String detail = detail(stadt.detail());
            ebene.put(marke.id(), ShapeMarker.builder()
                    .label(name)
                    .detail(detail)
                    .shape(Shape.createRect(marke.x1(), marke.z1(), marke.x2(), marke.z2()),
                            HOEHE)
                    .centerPosition()
                    .depthTestEnabled(false)
                    .fillColor(new Color(marke.farbwert(), flaeche))
                    .lineColor(new Color(marke.farbwert(), linie))
                    .build());
            if (stadt.wappen().isPresent() || marke.banner().isPresent()) {
                String adresse;
                try {
                    // DER VORRANG [E16], DIE EINE STELLE: Stadtwappen vor Stadtbanner.
                    adresse = stadt.wappen().isPresent()
                            ? wappenadresse.apply(stadt.wappen().get())
                            : bildadresse.apply(marke.banner().get());
                } catch (RuntimeException | LinkageError fehler) {
                    bannerFehler.accept(stadt, fehler);
                    continue;
                }
                // Das Symbol mit dem Fusspunkt unten in der Mitte: So steht das Banner auf
                // der Feldmitte, statt mit seiner Mitte darueber zu schweben.
                ebene.put(marke.bannerId(), POIMarker.builder()
                        .label(name)
                        .detail(detail)
                        .position(marke.mitteX() + 0.5, HOEHE, marke.mitteZ() + 0.5)
                        .icon(adresse,
                                Bannerform.BREITE * groesse / 2, Bannerform.HOEHE * groesse)
                        .build());
            }
        }
        return ebene;
    }

    /** Die Zeilen des Details, je Zeile maskiert. */
    static String detail(List<String> zeilen) {
        List<String> maskiert = new ArrayList<>();
        for (String zeile : zeilen) {
            maskiert.add(Kartentext.html(zeile));
        }
        return String.join("<br>", maskiert);
    }

    /**
     * Die Adresse des Bannerbildes auf dieser Karte - geschrieben, wenn es noch fehlt.
     *
     * <p>Der Name traegt Kennung UND Groesse ({@link Bannerbild#dateiname}): Eine Datei,
     * die schon da ist, wird nicht neu geschrieben.
     */
    static String bildadresse(AssetStorage ablage, Kosmetikposten.Stadtbanner banner,
                              int groesse) {
        String name = Bannerbild.dateiname(banner, groesse);
        try {
            if (!ablage.assetExists(name)) {
                try (OutputStream datei = ablage.writeAsset(name)) {
                    datei.write(Bannerbild.png(banner, groesse));
                }
            }
        } catch (IOException fehler) {
            throw new UncheckedIOException(fehler);
        }
        return ablage.getAssetUrl(name);
    }

    /** Die Vorsilbe der Wappenbilder auf der Karte - neben {@link Bannerbild#VORSILBE}. */
    static final String WAPPEN_VORSILBE = "freimarken-wappen-";

    /**
     * Die Adresse des Bildes eines Stadtwappens [E16] - geschrieben, wenn es noch fehlt. Der
     * Name traegt den Fingerabdruck UND die Groesse: dasselbe Wappen, dieselbe Datei.
     */
    static String bildadresse(AssetStorage ablage, Wappen wappen, int groesse) {
        String name = WAPPEN_VORSILBE + wappen.fingerabdruck() + "-" + groesse + ".png";
        try {
            if (!ablage.assetExists(name)) {
                try (OutputStream datei = ablage.writeAsset(name)) {
                    datei.write(wappen.png(groesse));
                }
            }
        } catch (IOException fehler) {
            throw new UncheckedIOException(fehler);
        }
        return ablage.getAssetUrl(name);
    }

    /**
     * Ob gerade eine Karte der Freistaedte da ist - BlueMap laeuft, kennt die Welt und hat
     * fuer sie wenigstens eine Karte [R3, K7-Fund 4].
     *
     * <p>Nicht {@code synchronized}: Gefragt wird im Hauptfaden bei jedem Kauf, und ein
     * laufendes Schreiben nebenher soll ihn nicht aufhalten. Ein Fehler der Schnittstelle
     * heisst: keine Karte.
     */
    @Override
    public boolean angemeldet() {
        BlueMapAPI jetzt = api;
        if (jetzt == null) {
            return false;
        }
        try {
            return jetzt.getWorld(welt).map(blauwelt -> !blauwelt.getMaps().isEmpty())
                    .orElse(false);
        } catch (RuntimeException | LinkageError fehler) {
            return false;
        }
    }

    /**
     * Meldet beide Rueckrufe ab und nimmt die Ebene von jeder Karte - beim Abschalten.
     *
     * <p>{@code synchronized} auf DEMSELBEN Monitor wie {@link #schreibe} [R3, K7-Fund 5]:
     * Laeuft gerade ein Schreiben nebenher, wartet das Abschalten es ab; danach ist
     * {@code api} null, und kein spaeteres Schreiben setzt die Ebene wieder ein. Bis R3
     * konnte ein Stadtkauf kurz vor dem Stoppen die Ebene nach dem Wegnehmen wieder
     * einsetzen - Bukkit unterbricht laufende Aufgaben nebenher nicht.
     */
    @Override
    public synchronized void beende() {
        BlueMapAPI.unregisterListener(beimStart);
        BlueMapAPI.unregisterListener(beimEnde);
        BlueMapAPI jetzt = api;
        api = null;
        if (jetzt != null) {
            for (BlueMapMap karte : jetzt.getMaps()) {
                karte.getMarkerSets().remove(EBENE);
            }
        }
    }

    /** Fuer die Proben: die Rueckrufe, die bei BlueMap angemeldet werden. */
    Consumer<BlueMapAPI> beimStart() {
        return beimStart;
    }

    /** Siehe {@link #beimStart()}. */
    Consumer<BlueMapAPI> beimEnde() {
        return beimEnde;
    }
}
