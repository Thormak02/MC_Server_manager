package de.freimarken.paper;

import de.freimarken.kern.Mitgliedsablage;
import de.freimarken.kern.Mitgliedsrecht;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Die Mitgliedsrechte der ANWESENDEN [08.12.2026, Teil 8 M2] - der Zwischenspeicher
 * hinter {@link Rangwache}.
 *
 * <p><b>Gelesen wird beim Beitritt und nach jedem {@code freimarken mitglied setze}</b>;
 * WO, entscheidet der {@link Laeufer}. Das Plugin gibt {@link #SOFORT} (Hauptfaden, wie
 * Rang und Team): Die Ankunftswache prueft einen Tick nach dem Beitritt, ob er in seiner
 * Welt stehen darf - kaeme der Knoten erst nebenher, holte sie ein Mitglied aus der
 * Vogtei. Der Takt fragt die Datenbank NIE. Er filtert nur
 * den Speicher nach {@code bis > jetzt} - so laeuft eine Mitgliedschaft ohne eigenen
 * Zeitgeber ab: Der naechste Taktschlag der Rangwache vergibt neu, und der Knoten fehlt.
 *
 * <p><b>Der Wechsel</b> wird nach jedem Vergeben gefragt ({@link #nachVergabe}): Ist ein
 * Knoten weggefallen, holt die {@link Ankunftswache} heim, wer in einer Welt steht, die
 * ihm nicht mehr offensteht (sie entscheidet - nur eine Premiumwelt ohne Recht). Ist die
 * LETZTE Stufe weg, bekommt er einmal den Satz "abgelaufen - Gebautes bleibt".
 * Heimatpunkte, Warps und Parzellen ruhen von selbst: Sie lesen die Rechte live.
 */
final class Mitgliederstand {

    /** Wo gelesen und wo uebernommen wird - im Plugin der Planer, in Proben sofort. */
    interface Laeufer {
        /** Ausserhalb des Hauptfadens (Datenbank). */
        void nebenher(Runnable was);

        /** Zurueck im Hauptfaden (Speicher, Anhaengsel, Nachrichten). */
        void imHauptfaden(Runnable was);
    }

    /** {@link Ankunftswache#holeHeim} - hereingereicht, damit hier kein Weltbezug steht. */
    interface Heimholer {
        void holeHeim(Player wer);
    }

    /** Laeufer fuer Proben: alles sofort, in diesem Faden. */
    static final Laeufer SOFORT = new Laeufer() {
        @Override
        public void nebenher(Runnable was) {
            was.run();
        }

        @Override
        public void imHauptfaden(Runnable was) {
            was.run();
        }
    };

    private static final DateTimeFormatter DATUM = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final Mitgliedsablage ablage;
    private final Supplier<Instant> uhr;
    private final Laeufer laeufer;
    private final Heimholer heimholer;
    private final Supplier<List<String>> stufen;
    private final IntSupplier erinnerungTage;
    private final Sprache sprache;
    private final Logger protokoll;

    /** Je Anwesendem die Rechte aus der Ablage - geschrieben nur im Hauptfaden. */
    private final Map<UUID, List<Mitgliedsrecht>> speicher = new ConcurrentHashMap<>();
    /** Je Anwesendem die zuletzt VERGEBENEN Knoten - fuer den Wechsel. */
    private final Map<UUID, Set<String>> zuletzt = new ConcurrentHashMap<>();
    /** Wer in dieser Sitzung schon erinnert wurde. */
    private final Set<UUID> erinnert = ConcurrentHashMap.newKeySet();

    /** Wer bei einem Wechsel neu zeichnet - {@link Kosmetikstand#erneuere}. */
    interface Neuzeichner {
        void erneuere(Player wer);
    }

    /**
     * Der Neuzeichner [09.12.2026, C12] - ohne ihn zeichnet niemand neu (die Leihe ruhte nur
     * halb). Das Plugin setzt ihn in richteBahnCEin; eine Quelltextzusage haelt es.
     */
    private volatile Neuzeichner neuzeichner = wer -> { };

    /** Den Neuzeichner hereingeben - einmal beim Start [C12]. */
    void gibNeuzeichner(Neuzeichner zeichner) {
        if (zeichner == null) {
            throw new IllegalArgumentException("Ohne Neuzeichner heisst: niemand zeichnet");
        }
        this.neuzeichner = zeichner;
    }

    /** Wo der Erinnerungs-Stempel liegt [C12] - ohne: einmal je Sitzung (wie vorher). */
    private volatile de.freimarken.kern.Mitgliedseinstellungsablage stempel;

    /** Die Ablage fuer den Erinnerungs-Stempel hereingeben - einmal beim Start [C12]. */
    void gibStempel(de.freimarken.kern.Mitgliedseinstellungsablage ablage) {
        if (ablage == null) {
            throw new IllegalArgumentException("Ohne Ablage heisst: einmal je Sitzung");
        }
        this.stempel = ablage;
    }

    Mitgliederstand(Mitgliedsablage ablage, Supplier<Instant> uhr, Laeufer laeufer,
                    Heimholer heimholer, Supplier<List<String>> stufen,
                    IntSupplier erinnerungTage, Sprache sprache, Logger protokoll) {
        if (ablage == null || uhr == null || laeufer == null || heimholer == null
                || stufen == null || erinnerungTage == null || sprache == null
                || protokoll == null) {
            throw new IllegalArgumentException("Der Mitgliederstand braucht alle acht"
                    + " Teile");
        }
        this.ablage = ablage;
        this.uhr = uhr;
        this.laeufer = laeufer;
        this.heimholer = heimholer;
        this.stufen = stufen;
        this.erinnerungTage = erinnerungTage;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /**
     * Liest die Rechte dieses Spielers neu - nebenher - und ruft danach im Hauptfaden
     * {@code danach} (die Rangwache vergibt neu).
     *
     * @param beitritt ob es der Beitritt ist; nur dann kommt die Erinnerung
     */
    void lade(Player wer, boolean beitritt, Runnable danach) {
        UUID kennung = wer.getUniqueId();
        laeufer.nebenher(() -> {
            List<Mitgliedsrecht> rechte;
            try {
                rechte = ablage.alle(kennung);
            } catch (RuntimeException gestoert) {
                protokoll.warning("Die Mitgliedsrechte von " + wer.getName() + " sind"
                        + " nicht lesbar (" + gestoert.getClass().getSimpleName() + ": "
                        + gestoert.getMessage() + ") - er hat bis zum naechsten Beitritt"
                        + " keine Mitgliedsrechte. Rang und Team bleiben.");
                rechte = List.of();
            }
            List<Mitgliedsrecht> gelesen = List.copyOf(rechte);
            laeufer.imHauptfaden(() -> {
                if (!wer.isOnline()) {
                    return;
                }
                speicher.put(kennung, gelesen);
                danach.run();
                if (beitritt) {
                    erinnere(wer);
                }
            });
        });
    }

    /** Beim Verlassen: Speicher, Wechselstand und Erinnerung vergessen. */
    void vergiss(UUID kennung) {
        speicher.remove(kennung);
        zuletzt.remove(kennung);
        erinnert.remove(kennung);
    }

    /** Die GUELTIGEN Knoten (bis nach jetzt) aus dem Speicher - leer, wenn nichts da. */
    Set<String> knoten(UUID kennung) {
        List<Mitgliedsrecht> rechte = speicher.get(kennung);
        if (rechte == null || rechte.isEmpty()) {
            return Set.of();
        }
        Instant jetzt = uhr.get();
        Set<String> knoten = new LinkedHashSet<>();
        for (Mitgliedsrecht recht : rechte) {
            if (recht.bis().isAfter(jetzt)) {
                knoten.add(recht.knoten());
            }
        }
        return Collections.unmodifiableSet(knoten);
    }

    /**
     * Nach dem Vergeben: Wechsel erkennen. Ein weggefallener Knoten -> heimholen (die
     * Ankunftswache prueft, ob die Welt es verlangt); die letzte Stufe weg -> Satz.
     */
    void nachVergabe(Player wer, Set<String> jetzt) {
        Set<String> vorher = zuletzt.put(wer.getUniqueId(), Set.copyOf(jetzt));
        // DAS NEUZEICHNEN [C12]: bei JEDEM Wechsel der Knoten - Gewinn (mitglied setze) wie
        // Verlust (Ablauf im Takt) -, VOR der fruehen Rueckkehr, die nur Verluste kennt.
        // Gleicher Stand zeichnet nicht (sonst je Taktschlag ein Datenbanklesen). Der
        // erste Stand der Sitzung zaehlt gegen "nichts", damit die Leihe beim Beitritt
        // auch dann steht, wenn die Kosmetik vor den Rechten gelesen wurde.
        if (!(vorher == null ? Set.of() : vorher).equals(jetzt)) {
            neuzeichner.erneuere(wer);
        }
        if (vorher == null || jetzt.containsAll(vorher)) {
            return;
        }
        List<String> reihenfolge = stufen.get();
        Optional<String> warStufe = Mitgliedsfrage.hoechste(vorher, reihenfolge);
        if (warStufe.isPresent() && Mitgliedsfrage.hoechste(jetzt, reihenfolge).isEmpty()) {
            protokoll.info("Mitgliedschaft von " + wer.getName() + " ("
                    + warStufe.get() + ") ist abgelaufen.");
            abgelaufenZeilen(sprache, warStufe.get()).forEach(wer::sendMessage);
        }
        heimholer.holeHeim(wer);
    }

    /** Die Erinnerung beim Beitritt - einmal je Sitzung, nur wenn das Ende nah ist. */
    private void erinnere(Player wer) {
        int tage = erinnerungTage.getAsInt();
        if (tage <= 0 || erinnert.contains(wer.getUniqueId())) {
            return;
        }
        Optional<Instant> ende = endeDerStufe(wer.getUniqueId());
        Optional<String> stufe = Mitgliedsfrage.hoechste(knoten(wer.getUniqueId()),
                stufen.get());
        if (ende.isEmpty() || stufe.isEmpty()
                || ende.get().isAfter(uhr.get().plus(Duration.ofDays(tage)))) {
            return;
        }
        UUID kennung = wer.getUniqueId();
        // DER ERINNERUNGS-STEMPEL [C12]: einmal je Fenster, nicht je Sitzung. Lesen,
        // senden, DANN vermerken - scheitert das Vermerken, kommt sie beim naechsten
        // Beitritt wieder (der Fehler, der nichts verliert). Eine Verlaengerung schiebt
        // das Fenster, dann kommt sie wieder.
        de.freimarken.kern.Mitgliedseinstellungsablage ablageStempel = stempel;
        de.freimarken.kern.Mitgliedseinstellung alt =
                de.freimarken.kern.Mitgliedseinstellung.abWerk(kennung);
        if (ablageStempel != null) {
            try {
                alt = ablageStempel.lies(kennung).orElse(alt);
            } catch (RuntimeException gestoert) {
                protokoll.warning("Der Erinnerungs-Stempel von " + wer.getName() + " ist"
                        + " nicht lesbar (" + gestoert.getClass().getSimpleName() + ": "
                        + gestoert.getMessage() + ") - erinnert wird einmal je Sitzung.");
                ablageStempel = null;
            }
        }
        Instant fensterAb = ende.get().minus(Duration.ofDays(tage));
        if (ablageStempel != null && alt.erinnertAm()
                .filter(am -> !am.isBefore(fensterAb)).isPresent()) {
            erinnert.add(kennung);
            return;
        }
        erinnert.add(kennung);
        erinnerungZeilen(sprache, stufe.get(),
                DATUM.format(ende.get().atZone(ZoneId.systemDefault())))
                .forEach(wer::sendMessage);
        if (ablageStempel != null) {
            try {
                ablageStempel.setze(new de.freimarken.kern.Mitgliedseinstellung(kennung,
                        alt.abzeichen(), alt.tafel(), Optional.of(uhr.get())));
            } catch (RuntimeException gestoert) {
                protokoll.warning("Der Erinnerungs-Stempel von " + wer.getName() + " liess"
                        + " sich nicht setzen (" + gestoert.getClass().getSimpleName() + ": "
                        + gestoert.getMessage() + ") - die Erinnerung kommt beim naechsten"
                        + " Beitritt wieder.");
            }
        }
    }

    /** Das Ende der geltenden Stufe als Tag.Monat.Jahr [C12, /mitglied] - leer ohne Stufe. */
    Optional<String> endeAlsDatum(UUID kennung) {
        return endeDerStufe(kennung).map(ende -> DATUM.format(
                ende.atZone(ZoneId.systemDefault())));
    }

    /** Das spaeteste Ende unter den gueltigen STUFEN-Knoten - leer ohne Stufe. */
    private Optional<Instant> endeDerStufe(UUID kennung) {
        List<Mitgliedsrecht> rechte = speicher.getOrDefault(kennung, List.of());
        Instant jetzt = uhr.get();
        Instant ende = null;
        for (Mitgliedsrecht recht : rechte) {
            if (recht.knoten().startsWith(Mitgliedsfrage.VORSILBE)
                    && stufen.get().contains(
                            recht.knoten().substring(Mitgliedsfrage.VORSILBE.length()))
                    && recht.bis().isAfter(jetzt)
                    && (ende == null || recht.bis().isAfter(ende))) {
                ende = recht.bis();
            }
        }
        return Optional.ofNullable(ende);
    }

    /** {@link MitgliedSatz#ABGELAUFEN}. */
    static List<Component> abgelaufenZeilen(Sprache sprache, String stufe) {
        return sprache.bau(MitgliedSatz.ABGELAUFEN, 1L, Einsatz.von("stufe", stufe));
    }

    /** {@link MitgliedSatz#ERINNERUNG}. */
    static List<Component> erinnerungZeilen(Sprache sprache, String stufe, String datum) {
        return sprache.bau(MitgliedSatz.ERINNERUNG, 1L,
                Einsatz.von("stufe", stufe).mit("datum", datum));
    }
}
