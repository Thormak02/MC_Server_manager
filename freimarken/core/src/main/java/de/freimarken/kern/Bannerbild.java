package de.freimarken.kern;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Das Bild eines Stadtbanners - ein PNG aus reinem JDK, fuer das Symbol der Stadt auf der
 * Karte [Plan 15 Zeile 18a, K7].
 *
 * <p><b>Ein PNG und kein SVG oder HTML-Marker</b>: Das Symbol eines BlueMap-Markers traegt
 * kein HTML, ein PNG hat kein Problem mit dem Dateityp beim Ausliefern, und der Weg ueber
 * die Webapp von BlueMap ist dort zum Entfernen markiert. Gezeichnet wird mit
 * {@link BufferedImage} und {@code ImageIO}, die auch ohne Bildschirm arbeiten.
 *
 * <p><b>Gezeichnet auf dem Raster der {@link Bannerform}</b>: erst der Grund, darueber die
 * Zeichen in ihrer Reihenfolge - das spaetere liegt oben, wie es die config.yml sagt -,
 * dann je Punkt ein Quadrat von {@code groesse} mal {@code groesse}.
 */
public final class Bannerbild {

    /** Die Vorsilbe des Dateinamens auf der Karte. */
    public static final String VORSILBE = "freimarken-banner-";

    private Bannerbild() {
    }

    /**
     * Das Banner als Bild - {@code 20 * groesse} breit, {@code 40 * groesse} hoch.
     *
     * @param groesse um wie viel jeder Punkt vergroessert wird, wie unter
     *                {@code muenzhaus.kosmetik.karte.banner-groesse} - die Grenzen haelt
     *                {@link Kosmetikwerte.Kartenwerte}, und nur von dort kommt sie
     */
    public static BufferedImage bild(Kosmetikposten.Stadtbanner banner, int groesse) {
        return bild(banner.grund(), banner.zeichen(), groesse);
    }

    /**
     * Dasselbe Bild aus Grund und Zeichen - fuer das Wappen eines Spielers, das mehr Ebenen
     * tragen darf als ein Stadtbanner der Kosmetik ({@link Wappen}).
     */
    public static BufferedImage bild(String grundHex, List<Kosmetikposten.Zeichen> zeichenliste,
                                     int groesse) {
        BufferedImage bild = new BufferedImage(Bannerform.BREITE * groesse,
                Bannerform.HOEHE * groesse, BufferedImage.TYPE_INT_RGB);
        int grund = farbwert(grundHex);
        for (int y = 0; y < Bannerform.HOEHE; y++) {
            for (int x = 0; x < Bannerform.BREITE; x++) {
                int farbe = grund;
                for (Kosmetikposten.Zeichen zeichen : zeichenliste) {
                    if (zeichen.form().deckt(x, y)) {
                        farbe = farbwert(zeichen.farbe());
                    }
                }
                for (int dy = 0; dy < groesse; dy++) {
                    for (int dx = 0; dx < groesse; dx++) {
                        bild.setRGB(x * groesse + dx, y * groesse + dy, farbe);
                    }
                }
            }
        }
        return bild;
    }

    /** Das Banner als PNG-Datei im Speicher. */
    public static byte[] png(Kosmetikposten.Stadtbanner banner, int groesse) {
        return png(bild(banner, groesse));
    }

    /** Ein fertiges Bild als PNG-Datei im Speicher. */
    static byte[] png(BufferedImage bild) {
        ByteArrayOutputStream datei = new ByteArrayOutputStream();
        try {
            if (!javax.imageio.ImageIO.write(bild, "png", datei)) {
                throw new IllegalStateException("Diese Java-Laufzeit schreibt kein PNG.");
            }
        } catch (IOException fehler) {
            throw new UncheckedIOException(fehler);
        }
        return datei.toByteArray();
    }

    /**
     * Eine kurze Kennung des Entwurfs - 8 Hexzeichen aus der Zeile des Merkmals.
     *
     * <p>Stabil ueber jeden Neustart, weil sie aus dem TEXT des Entwurfs gerechnet wird
     * ({@link Kosmetikposten.Stadtbanner#text}) und nicht aus einer Speicheradresse; und sie
     * aendert sich mit jedem Grund, jeder Form, jeder Farbe und jeder Reihenfolge. Zwei
     * Staedte mit demselben Banner teilen damit eine Datei.
     */
    public static String kennung(Kosmetikposten.Stadtbanner banner) {
        try {
            byte[] summe = MessageDigest.getInstance("SHA-256")
                    .digest(banner.text().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(summe).substring(0, 8);
        } catch (NoSuchAlgorithmException fehler) {
            throw new IllegalStateException("Diese Java-Laufzeit kennt kein SHA-256", fehler);
        }
    }

    /**
     * Der Dateiname des Bildes auf der Karte: Kennung UND Groesse.
     *
     * <p>Die Groesse gehoert hinein, weil die Karte eine Datei, die schon da ist, nicht neu
     * schreibt: Nach einer geaenderten {@code banner-groesse} stuende sonst unter demselben
     * Namen weiter das alte Bild.
     */
    public static String dateiname(Kosmetikposten.Stadtbanner banner, int groesse) {
        return VORSILBE + kennung(banner) + "-" + groesse + ".png";
    }

    /** {@code #rrggbb} als Zahl {@code 0xRRGGBB}. */
    private static int farbwert(String hex) {
        return Integer.parseInt(hex.substring(1), 16);
    }
}
