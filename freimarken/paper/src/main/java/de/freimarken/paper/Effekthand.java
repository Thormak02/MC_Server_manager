package de.freimarken.paper;

import com.destroystokyo.paper.ParticleBuilder;
import de.freimarken.kern.Effektlage;
import de.freimarken.kern.Kosmetikposten;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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
}
