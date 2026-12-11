package de.freimarken.paper;

import com.destroystokyo.paper.ParticleBuilder;
import de.freimarken.kern.Effektlage;
import de.freimarken.kern.Kosmetikposten;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.persistence.PersistentDataType;

/**
 * Die Naht zu Bukkit fuer Laufspur und Beitrittsfeuerwerk (Plan 15 Zeile 18a, K6): Was ein
 * Spieler zeigt, wird hier zu Partikeln und Raketen, und was Bukkit ueber ihn weiss, zur
 * {@link Effektlage}.
 *
 * <p><b>Eine Naht und nicht Code in den Wachen</b>, damit die Wachen ohne Server pruefbar
 * sind. Die Umsetzung ueber Bukkit ist es AUCH: Ihr Weg endet in
 * {@code World.spawnParticle} und {@code World.spawn}, und beides sind Methoden einer
 * Schnittstelle - eine Weltprobe schreibt mit, was dort ankommt.
 *
 * <p><b>Die Spur sieht nur, wer den Spieler sieht</b> ({@code source}): Bukkit laesst
 * jeden Empfaenger weg, fuer den der Traeger versteckt ist. Wer weiter weg steht als die
 * Sichtweite, bekommt sie gar nicht erst geschickt. {@code force(false)}: Ein Spieler, der
 * in seinen Einstellungen wenige Partikel will, bekommt auch von einer Spur wenige.
 *
 * <p><b>Das Feuerwerk ist markiert und zuendet sofort</b>: Kraft 0, gleich gezuendet, nicht
 * gespeichert - und es traegt im Datenbehaelter die Marke, an der die Feuerwerkswache
 * seinen Schaden erkennt und abbricht.
 */
interface Effekthand {

    /** Wie hoch ueber den Fuessen das Feuerwerk zuendet - ueber dem Kopf. */
    double HOEHE = 1.8;

    /** Wie weit eine Spur seitlich streut, in Bloecken. */
    double STREUUNG = 0.15;

    /**
     * Das Metadatum, mit dem ein Sichtbarkeits-Plugin einen Spieler als versteckt
     * kennzeichnet - die uebliche Abmachung; eine andere erkennt dieses Plugin nicht.
     */
    String VERSTECKT = "vanished";

    /** Der Wert der Marke im Datenbehaelter des Feuerwerks. */
    byte MARKIERT = 1;

    /**
     * Zeichnet eine Spur an diesem Ort.
     *
     * @param ort        wo der Spieler gerade war - die Spur liegt hinter ihm
     * @param anzahl     Partikel je Spur
     * @param sichtweite bis zu welcher Entfernung andere sie bekommen, in Bloecken
     */
    void spur(Player spieler, Location ort, Kosmetikposten.Laufspur spur, int anzahl,
              int sichtweite);

    /** Zuendet ein Feuerwerk ueber dem Kopf des Spielers - am Ort, an dem er JETZT steht. */
    void feuerwerk(Player spieler, Kosmetikposten.Feuerwerk feuerwerk);

    /**
     * Die Hand ueber Bukkit.
     *
     * @param marke die Marke, an der die Feuerwerkswache den Schaden erkennt - dieselbe
     *              muss sie bekommen
     */
    static Effekthand ueberBukkit(NamespacedKey marke) {
        if (marke == null) {
            throw new IllegalArgumentException("Ohne Marke erkennt niemand den Schaden des"
                    + " Feuerwerks");
        }
        return new Effekthand() {
            @Override
            public void spur(Player spieler, Location ort, Kosmetikposten.Laufspur spur,
                             int anzahl, int sichtweite) {
                ParticleBuilder bau = partikel(spur).builder()
                        .location(ort)
                        .count(anzahl)
                        .offset(STREUUNG, 0, STREUUNG)
                        .speed(0)
                        .force(false)
                        .source(spieler)
                        .receivers(sichtweite);
                Optional<Particle.DustOptions> staub = staub(spur);
                if (staub.isPresent()) {
                    bau.data(staub.get());
                }
                bau.spawn();
            }

            @Override
            public void feuerwerk(Player spieler, Kosmetikposten.Feuerwerk feuerwerk) {
                FireworkEffect effekt = effekt(feuerwerk);
                Location ort = spieler.getLocation().add(0, HOEHE, 0);
                Firework rakete = ort.getWorld().spawn(ort, Firework.class, neu -> {
                    FireworkMeta meta = neu.getFireworkMeta();
                    meta.addEffect(effekt);
                    meta.setPower(0);
                    neu.setFireworkMeta(meta);
                    neu.getPersistentDataContainer().set(marke, PersistentDataType.BYTE,
                            MARKIERT);
                    neu.setPersistent(false);
                });
                rakete.detonate();
            }
        };
    }

    /**
     * Konfetti ueber dem Kopf des Spielers [A33] - bunte Funken. Ob es hier fallen darf,
     * fragt der Aufrufer vorher ({@code Konfettiwurf}).
     *
     * @param nurFuerIhn {@code true}: nur der Spieler sieht es (Ende der Schnitzeljagd [A34,
     *                   Pruefer 33] - sonst verriete es Umstehenden die letzte Station);
     *                   {@code false}: alle in der Naehe (Rennziel)
     */
    static void konfetti(Player spieler, boolean nurFuerIhn) {
        Location ort = spieler.getLocation().add(0, HOEHE, 0);
        if (nurFuerIhn) {
            spieler.spawnParticle(Particle.TOTEM_OF_UNDYING, ort, 60, 0.6, 0.4, 0.6, 0.35);
        } else {
            ort.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, ort, 60, 0.6, 0.4, 0.6,
                    0.35);
        }
    }

    /**
     * Wo ein Spieler steht und ob ihn jemand sieht - aus Bukkit gelesen.
     *
     * <p>Die Welt als SCHLUESSEL ({@code key().asString()}), denn damit vergleicht die
     * Regel; die Namen der Datei werden vorher umgerechnet ({@link Weltabbild}).
     */
    static Effektlage lage(Player spieler) {
        return new Effektlage(spieler.getWorld().key().asString(),
                spieler.getGameMode() == GameMode.SPECTATOR, spieler.isInvisible(),
                versteckt(spieler));
    }

    /**
     * Ob ein Sichtbarkeits-Plugin ihn versteckt - das Metadatum {@value #VERSTECKT} mit dem
     * Wert wahr. Ohne Metadatum ist die Liste leer; eine Frage davor waere eine zweite fuer
     * denselben Fall.
     *
     * <p>Die Metadaten von Bukkit sind als veraltet markiert, ohne Ersatz fuer diese
     * Abmachung: Die verbreiteten Sichtbarkeits-Plugins melden sich nur so. Darum hier und
     * nur hier die Unterdrueckung der Warnung.
     */
    @SuppressWarnings("deprecation")
    static boolean versteckt(Player spieler) {
        for (MetadataValue wert : spieler.getMetadata(VERSTECKT)) {
            if (wert.asBoolean()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Der Partikel einer Spur. Der Leser der Datei hat den Namen schon gegen diesen Server
     * geprueft ({@code Kosmetikliste}); Bukkit kennt ihn nur gross geschrieben.
     */
    static Particle partikel(Kosmetikposten.Laufspur spur) {
        return Particle.valueOf(spur.partikel().toUpperCase(Locale.ROOT));
    }

    /** Die Farbe einer Spur aus {@code dust} - leer bei jedem Partikel ohne Farbe. */
    static Optional<Particle.DustOptions> staub(Kosmetikposten.Laufspur spur) {
        return spur.farbe().map(farbe -> new Particle.DustOptions(farbe(farbe), 1f));
    }

    /** Der Effekt eines Feuerwerks - Form, Farben, Verblassen, Funkeln, Schweif. */
    static FireworkEffect effekt(Kosmetikposten.Feuerwerk feuerwerk) {
        List<Color> farben = new ArrayList<>();
        for (String farbe : feuerwerk.farben()) {
            farben.add(farbe(farbe));
        }
        List<Color> verblassen = new ArrayList<>();
        for (String farbe : feuerwerk.verblassen()) {
            verblassen.add(farbe(farbe));
        }
        return FireworkEffect.builder()
                .with(Kosmetikliste.FEUERWERKSFORMEN.get(feuerwerk.form()))
                .withColor(farben)
                .withFade(verblassen)
                .flicker(feuerwerk.funkeln())
                .trail(feuerwerk.schweif())
                .build();
    }

    /** Eine Farbe wie {@code #ff7a1a} - die Form hat der Kern schon geprueft. */
    static Color farbe(String hex) {
        return Color.fromRGB(Integer.parseInt(hex.substring(1), 16));
    }

    /**
     * Die Farben, die eine Anzeige oben am Bildschirm kennt, mit der Farbe ihres Balkens im
     * Spiel. Kein Inhalt, sondern was das Spiel zeichnet - darum hier und nicht in einer
     * Datei. WEISS fehlt: Es hat keinen Farbton. (Eine Methode und kein Feld: In einer
     * Schnittstelle waere ein Feld oeffentlich.)
     */
    private static Map<BossBar.Color, Integer> balkenfarben() {
        Map<BossBar.Color, Integer> farben = new EnumMap<>(BossBar.Color.class);
        farben.put(BossBar.Color.PINK, 0xEC00B8);
        farben.put(BossBar.Color.BLUE, 0x00B7EC);
        farben.put(BossBar.Color.RED, 0xEC3500);
        farben.put(BossBar.Color.GREEN, 0x1DEC00);
        farben.put(BossBar.Color.YELLOW, 0xE9EC00);
        farben.put(BossBar.Color.PURPLE, 0x7B00EC);
        return farben;
    }

    /**
     * Die Anzeige, die einer Farbe wie {@code #7fd0ff} am naechsten kommt [06.12.2026] -
     * DIE Stelle dafuer. Gemessen wird der Abstand im Farbkreis (Farbton), nicht im
     * RGB-Wuerfel: Dort laege ein helles Blau naeher am Weiss als am Blau. Eine graue Farbe
     * gibt WEISS.
     */
    static BossBar.Color balkenfarbe(String hex) {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        // Unter dieser Saettigung ist eine Farbe grau.
        if (saettigung(rgb) < 0.2) {
            return BossBar.Color.WHITE;
        }
        double ton = farbton(rgb);
        BossBar.Color beste = BossBar.Color.WHITE;
        double kleinster = Double.MAX_VALUE;
        for (Map.Entry<BossBar.Color, Integer> kandidat : balkenfarben().entrySet()) {
            double abstand = Math.abs(ton - farbton(kandidat.getValue()));
            abstand = Math.min(abstand, 360 - abstand);
            if (abstand < kleinster) {
                kleinster = abstand;
                beste = kandidat.getKey();
            }
        }
        return beste;
    }

    /** Die Saettigung (HSV) - 0 grau, 1 rein. */
    private static double saettigung(int rgb) {
        int r = rgb >> 16 & 0xFF;
        int g = rgb >> 8 & 0xFF;
        int b = rgb & 0xFF;
        int hoch = Math.max(r, Math.max(g, b));
        int tief = Math.min(r, Math.min(g, b));
        return hoch == 0 ? 0 : (double) (hoch - tief) / hoch;
    }

    /** Der Farbton in Grad, 0 bis unter 360. */
    private static double farbton(int rgb) {
        int r = rgb >> 16 & 0xFF;
        int g = rgb >> 8 & 0xFF;
        int b = rgb & 0xFF;
        int hoch = Math.max(r, Math.max(g, b));
        double spanne = hoch - Math.min(r, Math.min(g, b));
        if (spanne == 0) {
            return 0;
        }
        double ton;
        if (hoch == r) {
            ton = (g - b) / spanne;
        } else if (hoch == g) {
            ton = 2 + (b - r) / spanne;
        } else {
            ton = 4 + (r - g) / spanne;
        }
        return (ton * 60 + 360) % 360;
    }
}
