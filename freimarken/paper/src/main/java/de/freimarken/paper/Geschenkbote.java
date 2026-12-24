package de.freimarken.paper;

import de.freimarken.kern.Freischaltbeleg;
import de.freimarken.kern.GeschenkNutzlast;
import de.freimarken.kern.Geschenkgruss;
import de.freimarken.kern.Geschenkgrussablage;
import de.freimarken.kern.KiNutzlast;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Die Nachricht an den Empfaenger eines Shop-Kaufs [24.12.2026]:
 * {@code freimarken geschenk <bestellung> <spieler-uuid> <nutzlast>}, gesendet vom Manager
 * nach der Freischaltung. Ist der Empfaenger online, liest er sie sofort, sonst beim
 * naechsten Beitritt.
 *
 * <p><b>Erst ablegen, dann senden, dann vermerken.</b> Der Manager prueft die Ankunft an der
 * Zeile in {@code geschenk_gruesse}; faellt danach etwas aus, bleibt sie ungelesen und kommt
 * beim naechsten Beitritt.
 *
 * <p>Datenbank im Hintergrund, gesendet im Hauptfaden (Muster {@link Kiauskunft}).
 *
 * <p><b>Die Bestellnummer steht nie beim Spieler</b> - mit ihr koennte er die Bestellung
 * widerrufen. <b>Was, Name und Gruss stehen nie im Protokoll.</b>
 */
final class Geschenkbote implements BundBefehle.Geschenkzweig, Listener {

    /** Wie lange eine GELESENE Nachricht bleibt; ungelesene warten unbegrenzt. */
    static final Duration AUFBEWAHRUNG = Duration.ofDays(90);

    private static final int HAPPEN = 500;
    private static final int GESENDET_HOECHSTENS = 10_000;

    private final Geschenkgrussablage ablage;
    private final Sprache sprache;
    private final Kiauskunft.Anwesende anwesende;
    private final Kiauskunft.Faeden faeden;
    private final Supplier<Instant> uhr;
    private final Logger protokoll;

    /**
     * Was dieser Lauf schon gesendet hat (nur Hauptfaden): Konsole und Beitritt koennen
     * dieselbe Zeile fast gleichzeitig finden.
     */
    private final Set<String> gesendet = new LinkedHashSet<>();

    /** Der Zweig {@code geschenk}, solange kein Bote eingehaengt ist. */
    static final BundBefehle.Geschenkzweig NICHT_BEREIT = new BundBefehle.Geschenkzweig() {

        @Override
        public void nimm(Audience empfaenger, String bestellung, String spieler,
                         String nutzlast) {
            hilfe(empfaenger);
        }

        @Override
        public void hilfe(Audience empfaenger) {
            sende(empfaenger, "freimarken geschenk ist nicht bereit - es ist beim Start nicht"
                    + " eingerichtet. Es ist nichts geaendert.");
        }
    };

    /**
     * @param ablage {@code null} ohne Datenbank; dann nimmt der Zweig nichts an, denn der
     *               Manager faende die Zeile nie
     */
    Geschenkbote(Geschenkgrussablage ablage, Sprache sprache, Kiauskunft.Anwesende anwesende,
                 Kiauskunft.Faeden faeden, Supplier<Instant> uhr, Logger protokoll) {
        if (sprache == null || anwesende == null || faeden == null || uhr == null
                || protokoll == null) {
            throw new IllegalArgumentException("Der Geschenkbote braucht alle Teile ausser"
                    + " der Ablage");
        }
        this.ablage = ablage;
        this.sprache = sprache;
        this.anwesende = anwesende;
        this.faeden = faeden;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    // --- Die Konsole -----------------------------------------------------------------------

    @Override
    public void nimm(Audience konsole, String bestellung, String spieler, String nutzlast) {
        boolean nummerGueltig = Freischaltbeleg.istBestellnummer(bestellung);
        Geschenkgruss gruss;
        try {
            if (!nummerGueltig) {
                throw new IllegalArgumentException("Keine Bestellnummer der Spielerseite");
            }
            UUID wer = Freischaltung.kennung(spieler);
            if (wer == null) {
                throw new IllegalArgumentException("Keine volle Spielerkennung");
            }
            gruss = new Geschenkgruss(bestellung, wer, GeschenkNutzlast.lies(
                    nutzlast == null ? null : nutzlast.strip()), uhr.get());
        } catch (IllegalArgumentException kaputt) {
            // Die Gruende nennen den Inhalt nicht (GeschenkNutzlast.lies).
            protokoll.warning("Geschenk: " + (nummerGueltig ? bestellung
                    : "Zeile ohne gueltige Bestellnummer") + " abgewiesen - "
                    + kaputt.getMessage() + ". Es ist nichts geaendert.");
            sende(konsole, "geschenk: kaputt - nichts geaendert, der Grund steht im"
                    + " Serverprotokoll.");
            return;
        }
        Geschenkgrussablage a = ablage;
        if (a == null) {
            sende(konsole, "geschenk " + bestellung + ": keine Datenbank - nichts geaendert.");
            return;
        }
        faeden.hintergrund(() -> {
            boolean neu;
            try {
                neu = a.lege(gruss);
            } catch (RuntimeException fehler) {
                stoerung(bestellung + " nicht abgelegt", fehler);
                faeden.haupt(() -> sende(konsole, "geschenk " + bestellung + ": GESTOERT -"
                        + " nichts geaendert, der Grund steht im Serverprotokoll."));
                return;
            }
            faeden.haupt(() -> nachDemAblegen(konsole, gruss, neu));
        });
    }

    /** Hauptfaden: sofort zustellen, wenn die Zeile neu und der Empfaenger da ist. */
    private void nachDemAblegen(Audience konsole, Geschenkgruss gruss, boolean neu) {
        String kopf = "geschenk " + gruss.bestellung() + ": ";
        if (!neu) {
            sende(konsole, kopf + "schon da - nichts geaendert.");
            return;
        }
        Player da = anwesende.da(gruss.spieler());
        if (da == null) {
            sende(konsole, kopf + "gespeichert - zugestellt wird beim naechsten Betreten.");
            return;
        }
        stelleZu(da, List.of(gruss));
        sende(konsole, kopf + "gespeichert, der Empfaenger ist da.");
    }

    @Override
    public void hilfe(Audience konsole) {
        sende(konsole, "freimarken geschenk <bestellung> <spieler-uuid> <nutzlast> - nur von"
                + " der Konsole, gesendet vom Manager. Die Nutzlast ist Base64URL ohne"
                + " Auffuellung von geschenk, was, von, gast und gruss (je eine Zeile).");
    }

    // --- Die Zustellung --------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        liefere(ereignis.getPlayer().getUniqueId());
    }

    /** Beim Betreten: alles Ungelesene, das Aelteste zuerst. */
    void liefere(UUID wer) {
        Geschenkgrussablage a = ablage;
        if (a == null || wer == null) {
            return;
        }
        faeden.hintergrund(() -> {
            List<Geschenkgruss> liste;
            try {
                liste = a.ungelesen(wer);
            } catch (RuntimeException fehler) {
                stoerung("Nachrichten beim Betreten nicht lesbar", fehler);
                return;
            }
            if (liste.isEmpty()) {
                return;
            }
            faeden.haupt(() -> {
                Player da = anwesende.da(wer);
                if (da != null) {
                    stelleZu(da, liste);
                }
            });
        });
    }

    /** Hauptfaden: senden, dann im Hintergrund vermerken. */
    private void stelleZu(Player an, List<Geschenkgruss> gruesse) {
        List<Geschenkgruss> gelesen = new ArrayList<>();
        for (Geschenkgruss gruss : gruesse) {
            try {
                if (!gesendet.contains(gruss.bestellung())) {
                    sende(an, zeilen(gruss.inhalt()));
                    merkeGesendet(gruss.bestellung());
                }
                // Auch was dieser Lauf schon gesendet hat: Dann war nur der Vermerk
                // gescheitert, und hier wird er nachgeholt.
                gelesen.add(gruss);
            } catch (RuntimeException fehler) {
                stoerung(gruss.bestellung() + " nicht gesendet", fehler);
            }
        }
        if (gelesen.isEmpty()) {
            return;
        }
        Instant jetzt = uhr.get();
        Geschenkgrussablage a = ablage;
        faeden.hintergrund(() -> {
            for (Geschenkgruss gruss : gelesen) {
                try {
                    a.vermerkeGelesen(gruss.bestellung(), gruss.spieler(), jetzt);
                } catch (RuntimeException fehler) {
                    stoerung(gruss.bestellung() + " nicht als gelesen vermerkt", fehler);
                }
            }
        });
    }

    /** Merkt die Bestellung - begrenzt, die aelteste faellt heraus. */
    private void merkeGesendet(String bestellung) {
        gesendet.add(bestellung);
        if (gesendet.size() > GESENDET_HOECHSTENS) {
            Iterator<String> aelteste = gesendet.iterator();
            aelteste.next();
            aelteste.remove();
        }
    }

    /**
     * Die Zeilen einer Nachricht. Jeder Wert wird vor der Anzeige gesaeubert und nur als
     * Blatt eingesetzt; bleibt vom Namen nichts uebrig, ist das Geschenk anonym.
     */
    List<Component> zeilen(GeschenkNutzlast inhalt) {
        String was = KiNutzlast.saeubere(inhalt.was());
        String von = KiNutzlast.saeubere(inhalt.von());
        String gruss = KiNutzlast.saeubere(inhalt.gruss());
        List<Component> zeilen = new ArrayList<>();
        if (!inhalt.geschenk()) {
            zeilen.addAll(bau(GeschenkSatz.KAUF, Einsatz.von("was", was)));
        } else if (von.isEmpty()) {
            zeilen.addAll(bau(GeschenkSatz.ANONYM, Einsatz.von("was", was)));
        } else {
            zeilen.addAll(bau(inhalt.gast() ? GeschenkSatz.GAST : GeschenkSatz.VON,
                    Einsatz.von("von", von).mit("was", was)));
        }
        if (!gruss.isEmpty()) {
            zeilen.addAll(bau(GeschenkSatz.GRUSS, Einsatz.von("gruss", gruss)));
        }
        return List.copyOf(zeilen);
    }

    // --- Das Aufraeumen --------------------------------------------------------------------

    /** Loescht im Hintergrund, was vor mehr als {@link #AUFBEWAHRUNG} gelesen wurde. */
    void takt() {
        Geschenkgrussablage a = ablage;
        if (a == null) {
            return;
        }
        Instant grenze = uhr.get().minus(AUFBEWAHRUNG);
        faeden.hintergrund(() -> {
            try {
                int weg = 0;
                for (int lauf = 0; lauf < 20; lauf++) {
                    int happen = a.raeumeAuf(grenze, HAPPEN);
                    weg += happen;
                    if (happen < HAPPEN) {
                        break;
                    }
                }
                if (weg > 0) {
                    protokoll.info("Geschenk: " + weg + " gelesene Nachricht(en) nach "
                            + AUFBEWAHRUNG.toDays() + " Tagen geloescht.");
                }
            } catch (RuntimeException fehler) {
                stoerung("Aufraeumlauf nicht gelaufen - der naechste versucht es wieder",
                        fehler);
            }
        });
    }

    // --- Bauen und Senden ------------------------------------------------------------------

    private List<Component> bau(Satz satz, Einsatz einsatz) {
        return sprache.bau(satz, 1L, einsatz);
    }

    /** Eine Zeile an die Konsole - Klartext ohne Farbe. */
    private static void sende(Audience konsole, String zeile) {
        sende(konsole, List.of(Component.text(zeile)));
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Audience an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }

    private void stoerung(String was, RuntimeException fehler) {
        // Nur die Klassen der Ausnahme: Eine Meldung der Datenbank kann Werte nennen.
        Throwable ursache = fehler.getCause();
        protokoll.warning("Geschenk: " + was + " (" + fehler.getClass().getSimpleName()
                + (ursache == null ? "" : ", " + ursache.getClass().getSimpleName()) + ").");
    }
}
