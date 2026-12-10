package de.freimarken.paper;

import com.destroystokyo.paper.ParticleBuilder;
import de.freimarken.kern.Rundgang;
import de.freimarken.kern.Rundgangsstation;
import de.freimarken.kern.Rundgangsweg;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Die Fuehrung des Rundgangs - eine Spur, die nur der Spieler sieht, und eine Anzeige mit
 * dem naechsten Ziel [05.12.2026].
 *
 * <p><b>Warum es sie gibt:</b> Der Bauherr fand das Kornmark-Portal in zehn Minuten nicht,
 * und ein Neuling, dem es so geht, ist bald wieder weg. Seitdem nimmt der Rundgang ihn an
 * die Hand: Solange er ihn geht, zeigt ein goldener Staub den Weg zur naechsten Station
 * ({@code Player#spawnParticle} - niemand sonst sieht ihn), und oben am Bildschirm steht
 * "Rundgang 3/13 - Osttor - noch 85 m".
 *
 * <p><b>Ein eigener Zeitgeber, alle paar Ticks</b> ({@code rundgang.fuehrung.takt-ticks}),
 * und kein {@code PlayerMoveEvent}: Eine Spur muss auch stehen, wenn der Spieler steht.
 * Damit er billig bleibt, fragt er nur die Spieler IN ALTFURT und von denen nur die mit
 * offenem Rundgang; die Wege sind vorgerechnet ({@link Rundgangsweg}), hier wird nur
 * gemessen.
 *
 * <p><b>Der Stand je Spieler liegt hier im Speicher</b> - einmal aus der Ablage geholt,
 * danach fortgeschrieben von der {@link Rundgangswache} ({@link #betreten}). Ein Blick in
 * die Datenbank bei jedem Takt waere eine Abfrage alle halbe Sekunde je Spieler, im
 * Hauptfaden. Beim Verlassen des Servers wird der Stand vergessen.
 *
 * <p><b>Was der Spieler einstellt, merkt sich sein Spielerprofil</b>
 * ({@code PersistentDataContainer}): {@code /rundgang aus} haelt ueber den Neustart, ohne
 * eine Zeile in der Datenbank. Ohne Eintrag ist die Fuehrung AN - so bekommt jeder Neuling
 * sie ab dem ersten Schritt in Altfurt, bis der Rundgang fertig ist.
 *
 * <p><b>{@code /rundgang neu} nimmt nichts zurueck.</b> Gesehen ist gesehen - die Ablage
 * kennt kein Loeschen, und eine Rangstufe, die den Rundgang verlangt, haengt daran. Eine
 * neue RUNDE fuehrt nur noch einmal von vorn: Die Spur beginnt bei der ersten Station, und
 * jede Station erzaehlt wieder, was man dort tut. Welche Stationen die Runde schon hat,
 * steht ebenfalls im Spielerprofil.
 *
 * <p>Alles, was Bukkit braucht (Partikel, Anzeige, Profil), geht durch die {@link Hand}; der
 * Rest laeuft in der Probe ohne Server.
 */
final class Rundgangsfuehrung implements Listener {

    /** Was nur mit einem laufenden Server geht - eine Naht fuer die Proben. */
    interface Hand {

        /** Zeichnet die Spur - fuer diesen einen Spieler. */
        void spur(Player wer, List<Rundgangsweg.Ort> orte);

        /**
         * Zeichnet die Spur in einer eigenen Farbe ({@code #rrggbb}) - fuer {@code /weg}
         * [06.12.2026]. Die Vorgabe zeichnet sie in der Farbe der Fuehrung.
         */
        default void farbspur(Player wer, List<Rundgangsweg.Ort> orte, String farbe) {
            spur(wer, orte);
        }

        /** Zeigt oder erneuert seine Anzeige. {@code anteil} zwischen 0 und 1. */
        void balken(Player wer, Component titel, float anteil);

        /**
         * Die Anzeige in der Farbe, die {@code farbe} ({@code #rrggbb}) am naechsten kommt -
         * fuer {@code /weg} [06.12.2026]. Die Vorgabe zeigt sie wie die des Rundgangs.
         */
        default void farbbalken(Player wer, Component titel, float anteil, String farbe) {
            balken(wer, titel, anteil);
        }

        /** Nimmt seine Anzeige weg - auch, wenn er keine hat. */
        void balkenWeg(Player wer);

        /** Ob er die Fuehrung ausgeschaltet hat. */
        boolean aus(Player wer);

        void merkeAus(Player wer, boolean aus);

        /** Die Stationen seiner neuen Runde - {@code null}, wenn er keine geht. */
        Set<String> runde(Player wer);

        /** Merkt die Runde - {@code null} beendet sie. */
        void merkeRunde(Player wer, Set<String> runde);

        /**
         * Ob seine Runde begann, BEVOR er den Rundgang je abgeschlossen hatte - dann kam
         * der Abschluss in dieser Runde, und ihr Ende ist kein "noch einmal".
         */
        boolean rundeVorAbschluss(Player wer);

        void merkeRundeVorAbschluss(Player wer, boolean ja);

        /**
         * Die echte Hand.
         *
         * <p>Die Spur mit {@code force}: Ein Partikel weiter als 32 Bloecke zeichnet der
         * Spieler sonst nicht, und die Vorschau reicht bei acht Punkten so weit. Weil
         * {@code receivers} nur ihn nennt, sieht ihn trotzdem niemand sonst.
         */
        static Hand ueberBukkit(Plugin plugin, Fuehrungswerte werte) {
            NamespacedKey ausSchluessel = new NamespacedKey(plugin, "rundgang-aus");
            NamespacedKey rundenSchluessel = new NamespacedKey(plugin, "rundgang-runde");
            NamespacedKey vorAbschlussSchluessel = new NamespacedKey(plugin,
                    "rundgang-runde-vor-abschluss");
            Particle partikel = Effekthand.partikel(werte.spur());
            Optional<Particle.DustOptions> staub = Effekthand.staub(werte.spur());
            Map<UUID, BossBar> balken = new HashMap<>();
            return new Hand() {
                @Override
                public void spur(Player wer, List<Rundgangsweg.Ort> orte) {
                    World welt = wer.getWorld();
                    for (Rundgangsweg.Ort ort : orte) {
                        ParticleBuilder bau = partikel.builder()
                                .location(new Location(welt, ort.x(), ort.y(), ort.z()))
                                .count(1)
                                .offset(0, 0, 0)
                                .speed(0)
                                .force(true)
                                .receivers(wer);
                        staub.ifPresent(bau::data);
                        bau.spawn();
                    }
                }

                @Override
                public void farbspur(Player wer, List<Rundgangsweg.Ort> orte, String farbe) {
                    Particle.DustOptions staubFarbe = new Particle.DustOptions(
                            Effekthand.farbe(farbe), 1f);
                    World welt = wer.getWorld();
                    for (Rundgangsweg.Ort ort : orte) {
                        Particle.DUST.builder()
                                .location(new Location(welt, ort.x(), ort.y(), ort.z()))
                                .count(1)
                                .offset(0, 0, 0)
                                .speed(0)
                                .force(true)
                                .data(staubFarbe)
                                .receivers(wer)
                                .spawn();
                    }
                }

                @Override
                public void balken(Player wer, Component titel, float anteil) {
                    zeige(wer, titel, anteil, BossBar.Color.YELLOW);
                }

                @Override
                public void farbbalken(Player wer, Component titel, float anteil,
                                       String farbe) {
                    zeige(wer, titel, anteil, Effekthand.balkenfarbe(farbe));
                }

                /**
                 * Die Farbe auch bei einer vorhandenen Anzeige: {@code /weg} zu einem
                 * anderen Ziel behaelt sie, und sie hatte die Farbe des alten.
                 */
                private void zeige(Player wer, Component titel, float anteil,
                                   BossBar.Color farbe) {
                    float wert = Math.max(0f, Math.min(1f, anteil));
                    BossBar vorhanden = balken.get(wer.getUniqueId());
                    if (vorhanden == null) {
                        BossBar neu = BossBar.bossBar(titel, wert, farbe,
                                BossBar.Overlay.PROGRESS);
                        balken.put(wer.getUniqueId(), neu);
                        wer.showBossBar(neu);
                        return;
                    }
                    vorhanden.name(titel);
                    vorhanden.progress(wert);
                    vorhanden.color(farbe);
                }

                @Override
                public void balkenWeg(Player wer) {
                    BossBar vorhanden = balken.remove(wer.getUniqueId());
                    if (vorhanden != null) {
                        wer.hideBossBar(vorhanden);
                    }
                }

                @Override
                public boolean aus(Player wer) {
                    return wer.getPersistentDataContainer().has(ausSchluessel,
                            PersistentDataType.BYTE);
                }

                @Override
                public void merkeAus(Player wer, boolean aus) {
                    PersistentDataContainer profil = wer.getPersistentDataContainer();
                    if (aus) {
                        profil.set(ausSchluessel, PersistentDataType.BYTE, (byte) 1);
                    } else {
                        profil.remove(ausSchluessel);
                    }
                }

                @Override
                public Set<String> runde(Player wer) {
                    String roh = wer.getPersistentDataContainer().get(rundenSchluessel,
                            PersistentDataType.STRING);
                    if (roh == null) {
                        return null;
                    }
                    Set<String> runde = new HashSet<>();
                    Arrays.stream(roh.split(",")).filter(name -> !name.isBlank())
                            .forEach(runde::add);
                    return runde;
                }

                @Override
                public void merkeRunde(Player wer, Set<String> runde) {
                    PersistentDataContainer profil = wer.getPersistentDataContainer();
                    if (runde == null) {
                        profil.remove(rundenSchluessel);
                    } else {
                        profil.set(rundenSchluessel, PersistentDataType.STRING,
                                String.join(",", new TreeSet<>(runde)));
                    }
                }

                @Override
                public boolean rundeVorAbschluss(Player wer) {
                    return wer.getPersistentDataContainer().has(vorAbschlussSchluessel,
                            PersistentDataType.BYTE);
                }

                @Override
                public void merkeRundeVorAbschluss(Player wer, boolean ja) {
                    PersistentDataContainer profil = wer.getPersistentDataContainer();
                    if (ja) {
                        profil.set(vorAbschlussSchluessel, PersistentDataType.BYTE, (byte) 1);
                    } else {
                        profil.remove(vorAbschlussSchluessel);
                    }
                }
            };
        }
    }

    /** Was die Fuehrung ueber einen Spieler weiss - solange er auf dem Server ist. */
    private static final class Stand {

        /** Welche Stationen fuer die Fuehrung erledigt sind - gesehen, oder in der Runde. */
        private Set<String> erledigt;

        /** Ob er gerade eine neue Runde geht ({@code /rundgang neu}). */
        private boolean runde;

        /** Ob er die Fuehrung ausgeschaltet hat. */
        private boolean aus;

        /**
         * Ob seine (letzte) Runde begann, bevor er den Rundgang abgeschlossen hatte. Bleibt
         * nach dem Ende der Runde stehen, damit die Wache ihr Ende richtig benennt.
         */
        private boolean vorAbschluss;
    }

    /**
     * Wie lange nach einem Fehlschlag beim Laden die Ablage fuer diesen Spieler nicht neu
     * gefragt wird, in Nanosekunden. Ohne diese Frist fragte bei einem Datenbankausfall
     * JEDER Takt neu - im Hauptfaden, je Versuch bis zur Zeitgrenze der Verbindung.
     */
    static final long SPERRFRIST_NANOS = 30_000_000_000L;

    private final Rundgang rundgang;
    private final Map<String, Rundgangsweg> wege;
    private final Fuehrungswerte werte;
    private final Supplier<? extends Collection<? extends Player>> anwesende;
    private final Sprache sprache;
    private final Hand hand;
    private final Logger protokoll;

    private final Map<UUID, Stand> staende = new HashMap<>();

    /**
     * Wann das Laden seines Standes zuletzt fehlschlug ({@link #uhr}) - bis die
     * {@link #SPERRFRIST_NANOS Sperrfrist} um ist, uebergeht ihn der Takt, statt die Ablage
     * erneut zu fragen. Ein Fehlschlag legt KEINEN leeren Stand ab: Sonst fuehrte die Spur
     * einen erfahrenen Spieler zur ersten Station.
     */
    private final Map<UUID, Long> fehlschlaege = new HashMap<>();

    /** Die Uhr der Sperrfrist - {@code System::nanoTime}, in der Probe von Hand gestellt. */
    private final LongSupplier uhr;

    /** Wer gerade {@code /weg} geht - fuer die Dauer ruht seine Rundgangsspur [06.12.2026]. */
    private final Set<UUID> ruhend = new HashSet<>();

    /** Wer gerade eine Anzeige hat - damit sie verschwindet, sobald er keine mehr braucht. */
    private final Map<UUID, Player> mitBalken = new HashMap<>();

    /** Ob eine Stoerung schon im Protokoll steht - sonst stuende sie zweimal je Sekunde da. */
    private boolean gestoertGemeldet;

    /**
     * @param wege      je Station ihr Weg; eine fehlende Station fuehrt in Luftlinie
     * @param anwesende die Spieler IN der Welt des Rundgangs - {@code null}, wenn die Welt
     *                  nicht geladen ist. Dann laeuft keine Fuehrung
     */
    Rundgangsfuehrung(Rundgang rundgang, Map<String, Rundgangsweg> wege,
                      Fuehrungswerte werte,
                      Supplier<? extends Collection<? extends Player>> anwesende,
                      Sprache sprache, Hand hand, Logger protokoll) {
        this(rundgang, wege, werte, anwesende, sprache, hand, protokoll, System::nanoTime);
    }

    /** Wie oben, mit eigener Uhr fuer die Sperrfrist - fuer die Probe. */
    Rundgangsfuehrung(Rundgang rundgang, Map<String, Rundgangsweg> wege,
                      Fuehrungswerte werte,
                      Supplier<? extends Collection<? extends Player>> anwesende,
                      Sprache sprache, Hand hand, Logger protokoll, LongSupplier uhr) {
        if (rundgang == null || wege == null || werte == null || sprache == null
                || hand == null || protokoll == null || uhr == null) {
            throw new IllegalArgumentException("Die Fuehrung braucht Rundgang, Wege, Werte,"
                    + " Sprache, Hand und Protokoll");
        }
        this.rundgang = rundgang;
        this.wege = Map.copyOf(wege);
        this.werte = werte;
        this.anwesende = anwesende;
        this.sprache = sprache;
        this.hand = hand;
        this.protokoll = protokoll;
        this.uhr = uhr;
    }

    /** Ob es Stationen gibt UND ihre Welt geladen ist - sonst gibt es nichts zu fuehren. */
    boolean hatStationen() {
        return rundgang.gibtEs() && anwesende != null;
    }

    /** Ob der Zeitgeber gestellt wird - nur mit Stationen und {@code an: true}. */
    boolean laeuft() {
        return hatStationen() && werte.an();
    }

    /** Alle wie viele Ticks der Zeitgeber schlaegt. */
    long taktTicks() {
        return werte.taktTicks();
    }

    /**
     * Ein Schlag des Zeitgebers: je Spieler in Altfurt mit offenem Rundgang die Spur und
     * die Anzeige; wer keine mehr braucht, verliert seine Anzeige.
     */
    void imTakt() {
        if (!laeuft()) {
            return;
        }
        Set<UUID> gezeigt = new HashSet<>();
        // ERST EIN GANZ FEHLERFREIER TAKT beendet die Stoerung - und ein Spieler, der noch
        // in seiner Sperrfrist steht, ist keiner. Setzte jeder gelungene Spieler zurueck,
        // stuende die Warnung bei einem gestoerten neben einem gesunden in jedem Takt da.
        boolean gestoert = false;
        for (Player wer : anwesende.get()) {
            try {
                if (zeige(wer)) {
                    gezeigt.add(wer.getUniqueId());
                }
                if (fehlschlaege.containsKey(wer.getUniqueId())) {
                    gestoert = true;
                }
            } catch (RuntimeException fehler) {
                // Nichts davon darf den Zeitgeber anhalten - der naechste Spieler und der
                // naechste Takt sollen weiterlaufen. Gemeldet wird EINMAL je Stoerung.
                gestoert = true;
                if (!gestoertGemeldet) {
                    protokoll.warning("Die Fuehrung des Rundgangs ist gestoert ("
                            + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                            + ") - ein neuer Versuch je Spieler in "
                            + SPERRFRIST_NANOS / 1_000_000_000L + " s.");
                    gestoertGemeldet = true;
                }
            }
        }
        if (!gestoert) {
            gestoertGemeldet = false;
        }
        Iterator<Map.Entry<UUID, Player>> balken = mitBalken.entrySet().iterator();
        while (balken.hasNext()) {
            Map.Entry<UUID, Player> eintrag = balken.next();
            if (!gezeigt.contains(eintrag.getKey())) {
                hand.balkenWeg(eintrag.getValue());
                balken.remove();
            }
        }
    }

    /**
     * {@code /weg} beginnt oder endet fuer diesen Spieler [06.12.2026]: Waehrend es laeuft,
     * ruht seine Rundgangsspur samt Anzeige, und danach kommt sie von selbst zurueck - der
     * Stand bleibt unberuehrt. Die Anzeige wird SOFORT weggenommen, nicht erst im naechsten
     * Takt: {@code /weg} zeigt seine eigene Anzeige durch dieselbe Hand, und ein spaeter
     * Takt nahme sie mit weg.
     */
    void ruhe(Player wer, boolean ruht) {
        if (!ruht) {
            ruhend.remove(wer.getUniqueId());
            return;
        }
        ruhend.add(wer.getUniqueId());
        if (mitBalken.remove(wer.getUniqueId()) != null) {
            hand.balkenWeg(wer);
        }
    }

    /** Spur und Anzeige fuer EINEN Spieler - {@code false}, wenn er keine braucht. */
    private boolean zeige(Player wer) {
        if (ruhend.contains(wer.getUniqueId())) {
            return false;
        }
        if (!staende.containsKey(wer.getUniqueId()) && gesperrt(wer.getUniqueId())) {
            // Sein Stand liess sich eben nicht laden - der Takt fragt die Ablage erst nach
            // der Sperrfrist wieder, und bis dahin bekommt er keine Spur.
            return false;
        }
        Stand stand = stand(wer);
        if (stand.aus) {
            return false;
        }
        Rundgangsstation ziel = rundgang.verzeichnis().naechste(stand.erledigt);
        if (ziel == null) {
            return false;
        }
        Location ort = wer.getLocation();
        Rundgangsweg.Spur spur = spur(ziel, ort);
        hand.spur(wer, angehoben(spur.orte()));
        hand.balken(wer, balkentext(ziel, spur.restweg()), anteil(stand));
        mitBalken.put(wer.getUniqueId(), wer);
        return true;
    }

    private Rundgangsweg.Spur spur(Rundgangsstation ziel, Location ort) {
        return wege.getOrDefault(ziel.schluessel(), Rundgangsweg.OHNE).spur(ziel.bereich(),
                ort.getX(), ort.getY(), ort.getZ(), werte.vorschauPunkte(),
                werte.abweichung());
    }

    /** Die Orte, leicht ueber der Fusshoehe - dort, wo man hinsieht. */
    private List<Rundgangsweg.Ort> angehoben(List<Rundgangsweg.Ort> orte) {
        List<Rundgangsweg.Ort> oben = new ArrayList<>(orte.size());
        for (Rundgangsweg.Ort ort : orte) {
            oben.add(new Rundgangsweg.Ort(ort.x(), ort.y() + werte.abstandHoehe(), ort.z()));
        }
        return oben;
    }

    /** Die Zeile der Anzeige - "Rundgang 3/13 - Osttor - noch 85 m". */
    Component balkentext(Rundgangsstation ziel, int restweg) {
        return sprache.eineZeile(RundgangSatz.BALKEN, Einsatz.von("nummer",
                        rundgang.verzeichnis().nummer(ziel.schluessel()))
                .mit("alle", rundgang.stationen())
                .mit("station", stationsname(ziel))
                .mit("rest", restweg));
    }

    /** Der Name einer Station aus der Sprachdatei - fehlt er, ihr Pfad. */
    String stationsname(Rundgangsstation station) {
        return sprache.wort(new Stationssatz(station.schluessel(), Stationssatz.Teil.NAME),
                Einsatz.keine());
    }

    private float anteil(Stand stand) {
        return (float) rundgang.verzeichnis().davonVorhanden(stand.erledigt)
                / rundgang.stationen();
    }

    /**
     * Der Stand eines Spielers - beim ersten Mal aus Profil und Ablage geholt.
     *
     * <p>Geht er eine Runde, zaehlt die Runde; sonst, was die Ablage kennt.
     */
    private Stand stand(Player wer) {
        Stand vorhanden = staende.get(wer.getUniqueId());
        if (vorhanden != null) {
            return vorhanden;
        }
        Stand neu = new Stand();
        try {
            neu.aus = hand.aus(wer);
            Set<String> runde = hand.runde(wer);
            if (runde != null) {
                neu.runde = true;
                neu.erledigt = new HashSet<>(runde);
                neu.vorAbschluss = hand.rundeVorAbschluss(wer);
            } else {
                neu.erledigt = new HashSet<>(rundgang.welcheGesehen(wer.getUniqueId()));
            }
        } catch (RuntimeException fehler) {
            // Gemerkt, damit der Takt nicht jedes Mal neu fragt - und weitergereicht, damit
            // der Takt es meldet und ein Befehl "nicht lesbar" antwortet.
            fehlschlaege.put(wer.getUniqueId(), uhr.getAsLong());
            throw fehler;
        }
        fehlschlaege.remove(wer.getUniqueId());
        staende.put(wer.getUniqueId(), neu);
        return neu;
    }

    /** Ob sein letzter Ladeversuch fehlschlug und die Sperrfrist noch laeuft. */
    private boolean gesperrt(UUID wer) {
        Long zuletzt = fehlschlaege.get(wer);
        return zuletzt != null && uhr.getAsLong() - zuletzt < SPERRFRIST_NANOS;
    }

    /**
     * Ein Spieler hat eine Station betreten - gerufen von der {@link Rundgangswache} bei
     * JEDEM Schritt in eine Station, nachdem die Ablage sie eingetragen hat.
     *
     * @return {@code true}, wenn er eine neue Runde geht und diese Station darin NEU ist -
     *         dann erzaehlt sie noch einmal, was man dort tut
     */
    boolean betreten(Player wer, Rundgangsstation station) {
        Stand stand = stand(wer);
        boolean neu = stand.erledigt.add(station.schluessel());
        if (!stand.runde || !neu) {
            return false;
        }
        if (rundgang.verzeichnis().naechste(stand.erledigt) == null) {
            // Die Runde ist durch - sie endet, und die Spur ruht. vorAbschluss bleibt im
            // Speicher stehen: Die Wache fragt gleich danach, wie das Ende heisst.
            stand.runde = false;
            hand.merkeRunde(wer, null);
            hand.merkeRundeVorAbschluss(wer, false);
        } else {
            hand.merkeRunde(wer, Set.copyOf(stand.erledigt));
        }
        return true;
    }

    /**
     * Ob seine (eben beendete) Runde begann, bevor er den Rundgang je abgeschlossen hatte -
     * dann fiel der Abschluss in die Runde, und ihr Ende ist kein "noch einmal geschafft".
     */
    boolean rundeVorAbschluss(Player wer) {
        return stand(wer).vorAbschluss;
    }

    /** Wohin die Fuehrung diesen Spieler als Naechstes schickt - {@code null}: nirgends. */
    Rundgangsstation naechste(Player wer) {
        return rundgang.verzeichnis().naechste(stand(wer).erledigt);
    }

    /** Wie viele Stationen fuer die Fuehrung erledigt sind - von denen, die es gibt. */
    int erledigt(Player wer) {
        return rundgang.verzeichnis().davonVorhanden(stand(wer).erledigt);
    }

    /** Ob er die Fuehrung ausgeschaltet hat. */
    boolean istAus(Player wer) {
        return stand(wer).aus;
    }

    /** {@code /rundgang an} und {@code aus} - gemerkt im Spielerprofil. */
    void schalte(Player wer, boolean an) {
        Stand stand = stand(wer);
        stand.aus = !an;
        hand.merkeAus(wer, !an);
        if (!an && mitBalken.remove(wer.getUniqueId()) != null) {
            hand.balkenWeg(wer);
        }
    }

    /**
     * {@code /rundgang neu} - eine neue Runde von vorn, und die Fuehrung ist wieder an.
     *
     * @return die erste Station des Weges
     */
    Rundgangsstation neu(Player wer) {
        Stand stand = stand(wer);
        boolean vorAbschluss = !rundgang.abgeschlossen(wer.getUniqueId());
        stand.runde = true;
        stand.erledigt = new HashSet<>();
        stand.aus = false;
        stand.vorAbschluss = vorAbschluss;
        hand.merkeRunde(wer, Set.of());
        hand.merkeRundeVorAbschluss(wer, vorAbschluss);
        hand.merkeAus(wer, false);
        return rundgang.verzeichnis().naechste(stand.erledigt);
    }

    /**
     * Wie weit es fuer ihn noch bis zur naechsten Station ist - leer, wenn er nicht in
     * Altfurt ist oder kein Ziel hat.
     */
    OptionalInt restweg(Player wer) {
        if (anwesende == null || !anwesende.get().contains(wer)) {
            return OptionalInt.empty();
        }
        Rundgangsstation ziel = naechste(wer);
        if (ziel == null) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(spur(ziel, wer.getLocation()).restweg());
    }

    /** Wer den Server verlaesst, wird vergessen - beim naechsten Mal neu geholt. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        vergiss(ereignis.getPlayer());
    }

    void vergiss(Player wer) {
        ruhend.remove(wer.getUniqueId());
        staende.remove(wer.getUniqueId());
        fehlschlaege.remove(wer.getUniqueId());
        if (mitBalken.remove(wer.getUniqueId()) != null) {
            hand.balkenWeg(wer);
        }
    }

    /** Beim Abschalten: Jede Anzeige verschwindet - sonst bliebe sie bis zum Neuverbinden. */
    void allesAus() {
        for (Player wer : mitBalken.values()) {
            hand.balkenWeg(wer);
        }
        mitBalken.clear();
        ruhend.clear();
        staende.clear();
        fehlschlaege.clear();
    }
}
