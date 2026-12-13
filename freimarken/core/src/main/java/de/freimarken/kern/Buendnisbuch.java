package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Die Regeln der Buendnisse zwischen Freistaedten [11.12.2026, A39; Plan Anhang B].
 *
 * <p><b>Die EINE Stelle fuer jede Regel</b>: Befehl, Ratsherr-Menue und das Ende einer Stadt
 * rufen dieselben Methoden. Gehandelt wird immer FUER EINE STADT, und das Recht dazu hat ihr
 * jetziger Besitzer - ein Besitzerwechsel braucht darum nichts Eigenes.
 *
 * <p><b>Kein Waisenzustand</b>: Verlaesst die fuehrende Stadt das Buendnis (Austritt, Aufgabe,
 * Raeumung, Verfall), fuehrt die naechstaelteste; geht die letzte, ist das Buendnis aufgeloest.
 * Das Stadtende ruft {@link #stadtEndetImZug} IM Zug des Endes - ein Wurf nimmt das Ende
 * zurueck.
 *
 * <p>Einladungen stehen in der Ablage [12.12.2026, J42] und verfallen nach
 * {@code einladung-tage}; ein Neustart behaelt sie. Gelesen wird aus einem Abbild im Speicher
 * (Vorschlaege laufen im Nebenfaden), geschrieben IMMER erst in die Ablage, dann ins Abbild.
 */
public final class Buendnisbuch {

    /** Was aus einem Versuch wurde. */
    public enum Bescheid {
        GEGRUENDET, UMBENANNT, EINGELADEN, BEIGETRETEN, ABGELEHNT, AUSGETRETEN, AUFGELOEST,
        /** In die Buendniskasse eingezahlt - aus der Stadtkasse oder privat [C40]. */
        EINGEZAHLT,
        /** Aus der Buendniskasse in eine Stadtkasse gezahlt [C40]. */
        AUSGEZAHLT,
        FUEHRUNG_UEBERGEBEN,
        /** Buendnisse sind in der config.yml abgeschaltet. */
        AUS,
        /** Der Spieler steht in keiner Freistadt - oder die Zielstadt gibt es nicht. */
        KEINE_STADT,
        NICHT_BESITZER,
        SCHON_IM_BUENDNIS,
        KEIN_BUENDNIS,
        NICHT_FUEHRUNG,
        NAME_UNGUELTIG,
        NAME_VERGEBEN,
        ZU_WENIG_GELD,
        STEUERSPERRE,
        VOLL,
        KEINE_EINLADUNG,
        /** Die Zielstadt ist nicht im selben Buendnis. */
        NICHT_MITGLIED,
        /** Die Stadt ist schon die, um die es geht. */
        SELBST,
        /** Die Stadtkasse oder die Buendniskasse reicht fuer diesen Betrag nicht [C40]. */
        KASSE_REICHT_NICHT,
        /** Kein Betrag ueber 0 [C40]. */
        BETRAG_UNGUELTIG,
        GESTOERT,
        /** Das Festschreiben scheiterte - vielleicht ist es trotzdem gebucht. */
        UNGEWISS;

        /** Ob es geklappt hat. */
        public boolean erfolgreich() {
            return ordinal() <= FUEHRUNG_UEBERGEBEN.ordinal();
        }
    }

    /** Ein Buendnis, wie es jetzt steht - Mitglieder aelteste zuerst. */
    public record Buendnis(UUID kennung, String name, List<Buendnisablage.Mitglied> mitglieder) {

        public Buendnis {
            mitglieder = List.copyOf(mitglieder);
        }

        /** Die Kassenkennung der fuehrenden Stadt. */
        public UUID fuehrung() {
            return mitglieder.stream().filter(Buendnisablage.Mitglied::fuehrt).findFirst()
                    .map(Buendnisablage.Mitglied::stadt)
                    .orElse(mitglieder.isEmpty() ? null : mitglieder.get(0).stadt());
        }

        /** Ob diese Stadt dazugehoert. */
        public boolean hat(UUID stadt) {
            return mitglieder.stream().anyMatch(m -> m.stadt().equals(stadt));
        }
    }

    /** Das Ergebnis eines Versuchs. */
    public record Entscheid(Bescheid bescheid, Optional<Buendnis> buendnis, long kosten,
                            Optional<Throwable> fehler) {

        static Entscheid nur(Bescheid bescheid) {
            return new Entscheid(bescheid, Optional.empty(), 0L, Optional.empty());
        }

        static Entscheid mit(Bescheid bescheid, Buendnis buendnis, long kosten) {
            return new Entscheid(bescheid, Optional.ofNullable(buendnis), kosten,
                    Optional.empty());
        }

        static Entscheid geworfen(Bescheid bescheid, Throwable fehler) {
            return new Entscheid(bescheid, Optional.empty(), 0L, Optional.of(fehler));
        }

        public boolean erfolgreich() {
            return bescheid.erfolgreich();
        }
    }

    private final Buendnisablage ablage;
    private final Kasse kasse;
    private final Zug zug;
    private final Supplier<Buendniswerte> werte;
    private final Supplier<Instant> uhr;
    private Steuersperre steuersperre = Steuersperre.NIE;

    /**
     * Was bei einer Aufloesung mit der Buendniskasse geschieht - IM Zug, mit allen
     * Mitgliedern vor dem Austragen. Ab Werk nichts (ohne Buendniskasse gibt es nichts zu
     * verteilen).
     */
    private BiConsumer<UUID, List<Buendnisablage.Mitglied>> aufloesung = (b, m) -> { };

    /** Die gemeinsame Kasse [C40] - null, bis {@link #gibKasse} lief; dann ist sie GESTOERT. */
    private Buendniskasse buendniskasse;

    /**
     * Eine offene Einladung - mit Buendnisname und Besitzer der Zielstadt, damit die
     * Vervollstaendigung (Nebenfaden) die Ablage nicht braucht [A39, Pruefer].
     */
    private record Einladung(String name, UUID besitzer, Instant ablauf) {
    }

    /** Ein Leser hat eine abgelaufene aus dem Abbild genommen - die Ablage hat sie noch. */
    private boolean ablageHatAbgelaufene;

    /** Je eingeladener Stadt: Buendnis -> Einladung. */
    private final Map<UUID, Map<UUID, Einladung>> einladungen = new HashMap<>();

    public Buendnisbuch(Buendnisablage ablage, Kasse kasse, Zug zug,
                        Supplier<Buendniswerte> werte, Supplier<Instant> uhr) {
        if (ablage == null || kasse == null || zug == null || werte == null || uhr == null) {
            throw new IllegalArgumentException("Das Buendnisbuch braucht Ablage, Kasse, Zug,"
                    + " Werte und Uhr");
        }
        this.ablage = ablage;
        this.kasse = kasse;
        this.zug = zug;
        this.werte = werte;
        this.uhr = uhr;
    }

    /**
     * Laedt die dauerhaften Einladungen ins Abbild [J42] - einmal nach dem Bau, im
     * Hauptfaden; abgelaufene raeumt die Ablage dabei ab. Ein Wurf geht an den Aufrufer
     * (das Plugin meldet ihn und laeuft ohne die alten Einladungen weiter).
     */
    public synchronized void ladeEinladungen() {
        ablage.loescheAbgelaufene(uhr.get());
        for (Buendnisablage.Einladung e : ablage.einladungen()) {
            List<Buendnisablage.Mitglied> bund = ablage.mitglieder(e.buendnis());
            if (!bund.isEmpty()) {
                einladungen.computeIfAbsent(e.ziel(), k -> new HashMap<>()).put(e.buendnis(),
                        new Einladung(bund.get(0).name(), e.besitzer(), e.bis()));
            }
        }
    }

    /** Die Neukaufsperre der Grundsteuer - einmal beim Start. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /** Den Verteiler der Buendniskasse - einmal beim Start (Block 2). */
    public void gibAufloesung(BiConsumer<UUID, List<Buendnisablage.Mitglied>> haken) {
        this.aufloesung = haken == null ? (b, m) -> { } : haken;
    }

    /**
     * Die Buendniskasse [C40] - einmal beim Start. Setzt zugleich den Verteiler der
     * Aufloesung ({@link Buendniskasse#verteileImZug}): Wer eine Kasse hat, verteilt sie.
     */
    public void gibKasse(Buendniskasse kasse) {
        if (kasse == null) {
            throw new IllegalArgumentException("Ohne Kasse geht es nicht");
        }
        this.buendniskasse = kasse;
        this.aufloesung = kasse::verteileImZug;
    }

    /** Was in der Kasse dieses Buendnisses liegt; 0 ohne Kasse. Wirft bei einer Stoerung. */
    public long kassenstand(UUID buendnis) {
        Buendniskasse k = buendniskasse;
        return k == null || buendnis == null ? 0L : k.stand(buendnis);
    }

    public Buendniswerte werte() {
        return werte.get();
    }

    // --- Lesen ------------------------------------------------------------------------

    /** Das Buendnis dieser Stadt (Kassenkennung). Wirft bei einer Stoerung. */
    public Optional<Buendnis> vonStadt(UUID stadt) {
        if (stadt == null) {
            return Optional.empty();
        }
        return ablage.vonStadt(stadt).map(m -> buendnis(m.buendnis()));
    }

    /** Alle Buendnisse, nach Namen. Wirft bei einer Stoerung. */
    public List<Buendnis> alle() {
        Map<UUID, List<Buendnisablage.Mitglied>> je = new LinkedHashMap<>();
        for (Buendnisablage.Mitglied m : ablage.alle()) {
            je.computeIfAbsent(m.buendnis(), k -> new ArrayList<>()).add(m);
        }
        List<Buendnis> alle = new ArrayList<>();
        je.forEach((kennung, mitglieder) -> alle.add(
                new Buendnis(kennung, mitglieder.get(0).name(), mitglieder)));
        alle.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return List.copyOf(alle);
    }

    /** Das Buendnis mit diesem Namen, ohne Ruecksicht auf Gross und Klein. */
    public Optional<Buendnis> mitNamen(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return alle().stream().filter(b -> b.name().equalsIgnoreCase(name.trim())).findFirst();
    }

    /** Die offenen Einladungen an diese Stadt (Buendnisse, die noch bestehen). */
    public synchronized List<Buendnis> einladungenAn(UUID stadt) {
        raeumeAbgelaufene();
        Map<UUID, Einladung> offen = einladungen.getOrDefault(stadt, Map.of());
        List<Buendnis> liste = new ArrayList<>();
        for (UUID kennung : offen.keySet()) {
            Buendnis b = buendnis(kennung);
            if (!b.mitglieder().isEmpty()) {
                liste.add(b);
            }
        }
        liste.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return List.copyOf(liste);
    }

    private Buendnis buendnis(UUID kennung) {
        List<Buendnisablage.Mitglied> mitglieder = ablage.mitglieder(kennung);
        String name = mitglieder.isEmpty() ? "" : mitglieder.get(0).name();
        return new Buendnis(kennung, name, mitglieder);
    }

    // --- Taten ------------------------------------------------------------------------

    /** Ob dieser Name fuer ein Buendnis taugt - die Regel aus {@code Klartext}. */
    public boolean nameBrauchbar(String name) {
        Buendniswerte w = werte.get();
        return name != null && Klartext.eingabeBrauchbar(name, w.nameMin(), w.nameMax());
    }

    /** Ein neues Buendnis, gefuehrt von dieser Stadt. Die Gebuehr zahlt der Besitzer. */
    public Entscheid gruende(Parzelle stadt, UUID spieler, String name) {
        Optional<Bescheid> vorab = vorab(stadt, spieler);
        if (vorab.isPresent()) {
            return Entscheid.nur(vorab.get());
        }
        Buendniswerte w = werte.get();
        try {
            if (ablage.vonStadt(stadt.kasse()).isPresent()) {
                return Entscheid.nur(Bescheid.SCHON_IM_BUENDNIS);
            }
            if (!nameBrauchbar(name)) {
                return Entscheid.nur(Bescheid.NAME_UNGUELTIG);
            }
            String rein = name.trim();
            if (mitNamen(rein).isPresent()) {
                return Entscheid.nur(Bescheid.NAME_VERGEBEN);
            }
            if (w.gruendung() > 0L && steuersperre.bundkaufGesperrt(spieler)) {
                return Entscheid.nur(Bescheid.STEUERSPERRE);
            }
            UUID kennung = UUID.randomUUID();
            Instant jetzt = uhr.get();
            Bescheid ergebnis = zug.fuehreAus(() -> {
                if (w.gruendung() > 0L && !kasse.abbuchen(spieler, w.gruendung(),
                        Buchungsgrund.BUENDNIS_GRUENDUNG)) {
                    return Bescheid.ZU_WENIG_GELD;
                }
                ablage.trageEin(new Buendnisablage.Mitglied(stadt.kasse(), kennung, rein,
                        true, 0L, jetzt));
                ablage.loescheEinladungenAn(stadt.kasse());
                return Bescheid.GEGRUENDET;
            });
            if (ergebnis != Bescheid.GEGRUENDET) {
                // ZU_WENIG_GELD nennt den Betrag DIESER Tat [A39, Pruefer].
                return Entscheid.mit(ergebnis, null, w.gruendung());
            }
            synchronized (this) {
                einladungen.remove(stadt.kasse());
            }
            return Entscheid.mit(Bescheid.GEGRUENDET, buendnis(kennung), w.gruendung());
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.geworfen(Bescheid.UNGEWISS, fehler);
        } catch (RuntimeException fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }

    /** Ein neuer Name - nur die Fuehrung, die Gebuehr zahlt ihr Besitzer. */
    public Entscheid benenne(Parzelle stadt, UUID spieler, String name) {
        Optional<Bescheid> vorab = vorab(stadt, spieler);
        if (vorab.isPresent()) {
            return Entscheid.nur(vorab.get());
        }
        Buendniswerte w = werte.get();
        try {
            Optional<Buendnis> eigenes = vonStadt(stadt.kasse());
            if (eigenes.isEmpty()) {
                return Entscheid.nur(Bescheid.KEIN_BUENDNIS);
            }
            if (!stadt.kasse().equals(eigenes.get().fuehrung())) {
                return Entscheid.nur(Bescheid.NICHT_FUEHRUNG);
            }
            if (!nameBrauchbar(name)) {
                return Entscheid.nur(Bescheid.NAME_UNGUELTIG);
            }
            String rein = name.trim();
            Optional<Buendnis> gleich = mitNamen(rein);
            if (gleich.isPresent()) {
                return Entscheid.nur(gleich.get().kennung().equals(eigenes.get().kennung())
                        ? Bescheid.SELBST : Bescheid.NAME_VERGEBEN);
            }
            if (w.umbenennen() > 0L && steuersperre.bundkaufGesperrt(spieler)) {
                return Entscheid.nur(Bescheid.STEUERSPERRE);
            }
            UUID kennung = eigenes.get().kennung();
            Bescheid ergebnis = zug.fuehreAus(() -> {
                if (w.umbenennen() > 0L && !kasse.abbuchen(spieler, w.umbenennen(),
                        Buchungsgrund.BUENDNIS_UMBENENNUNG)) {
                    return Bescheid.ZU_WENIG_GELD;
                }
                ablage.benenne(kennung, rein);
                return Bescheid.UMBENANNT;
            });
            if (ergebnis != Bescheid.UMBENANNT) {
                return Entscheid.mit(ergebnis, null, w.umbenennen());
            }
            synchronized (this) {
                for (Map<UUID, Einladung> offen : einladungen.values()) {
                    offen.computeIfPresent(kennung, (k, e) -> new Einladung(rein,
                            e.besitzer(), e.ablauf()));
                }
            }
            return Entscheid.mit(Bescheid.UMBENANNT, buendnis(kennung), w.umbenennen());
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.geworfen(Bescheid.UNGEWISS, fehler);
        } catch (RuntimeException fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }

    /** Die Fuehrung laedt eine andere Freistadt ein. */
    public Entscheid ladeEin(Parzelle stadt, UUID spieler, Parzelle ziel) {
        Optional<Bescheid> vorab = vorab(stadt, spieler);
        if (vorab.isPresent()) {
            return Entscheid.nur(vorab.get());
        }
        if (ziel == null || !ziel.istFreistadt()) {
            return Entscheid.nur(Bescheid.KEINE_STADT);
        }
        try {
            Optional<Buendnis> eigenes = vonStadt(stadt.kasse());
            if (eigenes.isEmpty()) {
                return Entscheid.nur(Bescheid.KEIN_BUENDNIS);
            }
            if (!stadt.kasse().equals(eigenes.get().fuehrung())) {
                return Entscheid.nur(Bescheid.NICHT_FUEHRUNG);
            }
            if (ziel.kasse().equals(stadt.kasse()) || eigenes.get().hat(ziel.kasse())) {
                return Entscheid.nur(Bescheid.SELBST);
            }
            if (ablage.vonStadt(ziel.kasse()).isPresent()) {
                return Entscheid.nur(Bescheid.SCHON_IM_BUENDNIS);
            }
            if (eigenes.get().mitglieder().size() >= werte.get().hoechstens()) {
                return Entscheid.nur(Bescheid.VOLL);
            }
            Instant jetzt = uhr.get();
            Instant bis = jetzt.plus(Duration.ofDays(werte.get().einladungTage()));
            ablage.loescheAbgelaufene(jetzt);
            ablage.ladeEin(new Buendnisablage.Einladung(ziel.kasse(), eigenes.get().kennung(),
                    spieler, ziel.eigentuemer(), bis));
            synchronized (this) {
                einladungen.computeIfAbsent(ziel.kasse(), k -> new HashMap<>())
                        .put(eigenes.get().kennung(), new Einladung(eigenes.get().name(),
                                ziel.eigentuemer(), bis));
            }
            return Entscheid.mit(Bescheid.EINGELADEN, eigenes.get(), 0L);
        } catch (RuntimeException fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }

    /** Die eingeladene Stadt nimmt an. */
    public Entscheid nimmAn(Parzelle stadt, UUID spieler, String buendnisname) {
        Optional<Bescheid> vorab = vorab(stadt, spieler);
        if (vorab.isPresent()) {
            return Entscheid.nur(vorab.get());
        }
        try {
            Optional<Buendnis> gemeint = einladungFuer(stadt.kasse(), buendnisname);
            if (gemeint.isEmpty()) {
                return Entscheid.nur(Bescheid.KEINE_EINLADUNG);
            }
            if (ablage.vonStadt(stadt.kasse()).isPresent()) {
                return Entscheid.nur(Bescheid.SCHON_IM_BUENDNIS);
            }
            UUID kennung = gemeint.get().kennung();
            Buendnis jetzt = buendnis(kennung);
            if (jetzt.mitglieder().isEmpty()) {
                return Entscheid.nur(Bescheid.KEINE_EINLADUNG);
            }
            if (jetzt.mitglieder().size() >= werte.get().hoechstens()) {
                return Entscheid.nur(Bescheid.VOLL);
            }
            Instant seit = uhr.get();
            zug.fuehreAus(() -> {
                ablage.trageEin(new Buendnisablage.Mitglied(stadt.kasse(), kennung,
                        jetzt.name(), false, 0L, seit));
                ablage.loescheEinladungenAn(stadt.kasse());
                return null;
            });
            synchronized (this) {
                einladungen.remove(stadt.kasse());
            }
            return Entscheid.mit(Bescheid.BEIGETRETEN, buendnis(kennung), 0L);
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.geworfen(Bescheid.UNGEWISS, fehler);
        } catch (RuntimeException fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }

    /** Die eingeladene Stadt lehnt ab. */
    public Entscheid lehneAb(Parzelle stadt, UUID spieler, String buendnisname) {
        Optional<Bescheid> vorab = vorab(stadt, spieler);
        if (vorab.isPresent()) {
            return Entscheid.nur(vorab.get());
        }
        try {
            Optional<Buendnis> gemeint = einladungFuer(stadt.kasse(), buendnisname);
            if (gemeint.isEmpty()) {
                return Entscheid.nur(Bescheid.KEINE_EINLADUNG);
            }
            ablage.loescheEinladung(stadt.kasse(), gemeint.get().kennung());
            synchronized (this) {
                Map<UUID, Einladung> offen = einladungen.get(stadt.kasse());
                if (offen != null) {
                    offen.remove(gemeint.get().kennung());
                }
            }
            return Entscheid.mit(Bescheid.ABGELEHNT, gemeint.get(), 0L);
        } catch (RuntimeException fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }

    /** Die Stadt tritt aus; die Fuehrung geht weiter oder das Buendnis endet. */
    public Entscheid tritAus(Parzelle stadt, UUID spieler) {
        Optional<Bescheid> vorab = vorab(stadt, spieler);
        if (vorab.isPresent()) {
            return Entscheid.nur(vorab.get());
        }
        try {
            Optional<Buendnis> eigenes = vonStadt(stadt.kasse());
            if (eigenes.isEmpty()) {
                return Entscheid.nur(Bescheid.KEIN_BUENDNIS);
            }
            boolean aufgeloest = zug.fuehreAus(() -> entferneImZug(stadt.kasse()));
            return Entscheid.mit(aufgeloest ? Bescheid.AUFGELOEST : Bescheid.AUSGETRETEN,
                    eigenes.get(), 0L);
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.geworfen(Bescheid.UNGEWISS, fehler);
        } catch (RuntimeException fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }

    /** Die Fuehrung loest das Buendnis auf. */
    public Entscheid loeseAuf(Parzelle stadt, UUID spieler) {
        Optional<Bescheid> vorab = vorab(stadt, spieler);
        if (vorab.isPresent()) {
            return Entscheid.nur(vorab.get());
        }
        try {
            Optional<Buendnis> eigenes = vonStadt(stadt.kasse());
            if (eigenes.isEmpty()) {
                return Entscheid.nur(Bescheid.KEIN_BUENDNIS);
            }
            if (!stadt.kasse().equals(eigenes.get().fuehrung())) {
                return Entscheid.nur(Bescheid.NICHT_FUEHRUNG);
            }
            UUID kennung = eigenes.get().kennung();
            zug.fuehreAus(() -> {
                loeseAufImZug(kennung, ablage.mitglieder(kennung));
                return null;
            });
            return Entscheid.mit(Bescheid.AUFGELOEST, eigenes.get(), 0L);
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.geworfen(Bescheid.UNGEWISS, fehler);
        } catch (RuntimeException fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }

    /** Die Fuehrung geht an eine andere Mitgliedsstadt. */
    public Entscheid uebergib(Parzelle stadt, UUID spieler, Parzelle ziel) {
        Optional<Bescheid> vorab = vorab(stadt, spieler);
        if (vorab.isPresent()) {
            return Entscheid.nur(vorab.get());
        }
        if (ziel == null || !ziel.istFreistadt()) {
            return Entscheid.nur(Bescheid.KEINE_STADT);
        }
        try {
            Optional<Buendnis> eigenes = vonStadt(stadt.kasse());
            if (eigenes.isEmpty()) {
                return Entscheid.nur(Bescheid.KEIN_BUENDNIS);
            }
            if (!stadt.kasse().equals(eigenes.get().fuehrung())) {
                return Entscheid.nur(Bescheid.NICHT_FUEHRUNG);
            }
            if (ziel.kasse().equals(stadt.kasse())) {
                return Entscheid.nur(Bescheid.SELBST);
            }
            if (!eigenes.get().hat(ziel.kasse())) {
                return Entscheid.nur(Bescheid.NICHT_MITGLIED);
            }
            UUID kennung = eigenes.get().kennung();
            zug.fuehreAus(() -> {
                ablage.setzeFuehrung(kennung, ziel.kasse());
                return null;
            });
            return Entscheid.mit(Bescheid.FUEHRUNG_UEBERGEBEN, buendnis(kennung), 0L);
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.geworfen(Bescheid.UNGEWISS, fehler);
        } catch (RuntimeException fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }

    // --- Die Buendniskasse [11.12.2026, C40] --------------------------------------------

    /**
     * In die Buendniskasse einzahlen - fuer die Stadt, in der der Spieler STEHT; sie muss in
     * einem Buendnis sein. Beides zaehlt als Einzahlung DIESER Stadt, dem Schluessel der
     * Verteilung bei der Aufloesung.
     *
     * <p><b>Aus der Stadtkasse</b> nur ihr Besitzer, und die Steuerschuld der STADT sperrt -
     * wie beim Abheben, denn das Geld verlaesst die Stadt. <b>Privat</b> darf jeder, der
     * dort steht; seine EIGENE Steuerschuld sperrt ({@link Steuersperre#gesperrt}), sonst
     * schoebe ein Schuldner sein Guthaben am Steuerkonto vorbei in eine Kasse, aus der es
     * spaeter in eine Stadtkasse zurueckkommt.
     */
    public Entscheid zahleEin(Parzelle stadt, UUID spieler, long betrag,
                              boolean ausStadtkasse) {
        if (!werte.get().an()) {
            return Entscheid.nur(Bescheid.AUS);
        }
        if (stadt == null || !stadt.istFreistadt() || stadt.kasse() == null) {
            return Entscheid.nur(Bescheid.KEINE_STADT);
        }
        if (spieler == null || (ausStadtkasse && !stadt.gehoert(spieler))) {
            return Entscheid.nur(Bescheid.NICHT_BESITZER);
        }
        if (betrag <= 0L) {
            return Entscheid.nur(Bescheid.BETRAG_UNGUELTIG);
        }
        Buendniskasse k = buendniskasse;
        if (k == null) {
            return Entscheid.nur(Bescheid.GESTOERT);
        }
        try {
            Optional<Buendnis> eigenes = vonStadt(stadt.kasse());
            if (eigenes.isEmpty()) {
                return Entscheid.nur(Bescheid.KEIN_BUENDNIS);
            }
            if (ausStadtkasse ? steuersperre.stadtGesperrt(stadt)
                    : steuersperre.gesperrt(spieler)) {
                return Entscheid.nur(Bescheid.STEUERSPERRE);
            }
            UUID kennung = eigenes.get().kennung();
            Bescheid ergebnis = zug.fuehreAus(() -> {
                // IM Zug noch einmal: Zwischen Lesen und Zug kann die Stadt ausgetreten sein.
                Optional<Buendnisablage.Mitglied> zeile = ablage.vonStadt(stadt.kasse());
                if (zeile.isEmpty() || !zeile.get().buendnis().equals(kennung)) {
                    return Bescheid.KEIN_BUENDNIS;
                }
                // ERST abbuchen: false heisst "reicht nicht", und dann ist nichts geschrieben.
                boolean gebucht = ausStadtkasse ? k.vonStadt(stadt, kennung, betrag)
                        : k.vonSpieler(kasse, spieler, kennung, betrag);
                if (!gebucht) {
                    return ausStadtkasse ? Bescheid.KASSE_REICHT_NICHT : Bescheid.ZU_WENIG_GELD;
                }
                ablage.zahleEin(stadt.kasse(), betrag);
                return Bescheid.EINGEZAHLT;
            });
            return Entscheid.mit(ergebnis, ergebnis == Bescheid.KEIN_BUENDNIS ? null
                    : buendnis(kennung), betrag);
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.geworfen(Bescheid.UNGEWISS, fehler);
        } catch (RuntimeException fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }

    /**
     * Aus der Buendniskasse in die Stadtkasse einer Mitgliedsstadt - nur die Fuehrung (der
     * Besitzer der fuehrenden Stadt, in ihr stehend). Nie auf ein Spielerkonto.
     */
    public Entscheid zahleAus(Parzelle stadt, UUID spieler, Parzelle ziel, long betrag) {
        Optional<Bescheid> vorab = vorab(stadt, spieler);
        if (vorab.isPresent()) {
            return Entscheid.nur(vorab.get());
        }
        if (ziel == null || !ziel.istFreistadt() || ziel.kasse() == null) {
            return Entscheid.nur(Bescheid.KEINE_STADT);
        }
        if (betrag <= 0L) {
            return Entscheid.nur(Bescheid.BETRAG_UNGUELTIG);
        }
        Buendniskasse k = buendniskasse;
        if (k == null) {
            return Entscheid.nur(Bescheid.GESTOERT);
        }
        try {
            Optional<Buendnis> eigenes = vonStadt(stadt.kasse());
            if (eigenes.isEmpty()) {
                return Entscheid.nur(Bescheid.KEIN_BUENDNIS);
            }
            if (!stadt.kasse().equals(eigenes.get().fuehrung())) {
                return Entscheid.nur(Bescheid.NICHT_FUEHRUNG);
            }
            if (!eigenes.get().hat(ziel.kasse())) {
                return Entscheid.nur(Bescheid.NICHT_MITGLIED);
            }
            UUID kennung = eigenes.get().kennung();
            Bescheid ergebnis = zug.fuehreAus(() -> {
                // IM Zug noch einmal: Fuehrung und Mitgliedschaft des Ziels koennen sich
                // zwischen Lesen und Zug geaendert haben.
                Optional<Buendnisablage.Mitglied> von = ablage.vonStadt(stadt.kasse());
                if (von.isEmpty() || !von.get().buendnis().equals(kennung)
                        || !von.get().fuehrt()) {
                    return Bescheid.NICHT_FUEHRUNG;
                }
                Optional<Buendnisablage.Mitglied> an = ablage.vonStadt(ziel.kasse());
                if (an.isEmpty() || !an.get().buendnis().equals(kennung)) {
                    return Bescheid.NICHT_MITGLIED;
                }
                return k.anStadt(kennung, ziel, betrag) ? Bescheid.AUSGEZAHLT
                        : Bescheid.KASSE_REICHT_NICHT;
            });
            return Entscheid.mit(ergebnis, buendnis(kennung), betrag);
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.geworfen(Bescheid.UNGEWISS, fehler);
        } catch (RuntimeException fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }

    /**
     * DIE STELLE FUER DAS STADTENDE [A39]: Aufgabe, Raeumung und Verfall rufen sie IM Zug des
     * Endes (Freistadtbuch.gibBuendnisende). Eroeffnet keinen eigenen Zug; ein Wurf nimmt das
     * Ende zurueck.
     */
    public void stadtEndetImZug(Parzelle stadt) {
        if (stadt == null || stadt.kasse() == null) {
            return;
        }
        entferneImZug(stadt.kasse());
        ablage.loescheEinladungenAn(stadt.kasse());
        synchronized (this) {
            einladungen.remove(stadt.kasse());
        }
    }

    /**
     * Nimmt eine Stadt heraus - im Zug des Aufrufers. Die letzte loest auf (mit Verteilung),
     * die fuehrende gibt die Fuehrung an die naechstaelteste.
     *
     * @return ob das Buendnis damit aufgeloest ist
     */
    private boolean entferneImZug(UUID stadt) {
        Optional<Buendnisablage.Mitglied> zeile = ablage.vonStadt(stadt);
        if (zeile.isEmpty()) {
            return false;
        }
        UUID kennung = zeile.get().buendnis();
        List<Buendnisablage.Mitglied> alle = ablage.mitglieder(kennung);
        if (alle.size() <= 1) {
            loeseAufImZug(kennung, alle);
            return true;
        }
        ablage.trageAus(stadt);
        if (zeile.get().fuehrt()) {
            for (Buendnisablage.Mitglied naechste : alle) {
                if (!naechste.stadt().equals(stadt)) {
                    ablage.setzeFuehrung(kennung, naechste.stadt());
                    break;
                }
            }
        }
        return false;
    }

    private void loeseAufImZug(UUID kennung, List<Buendnisablage.Mitglied> mitglieder) {
        aufloesung.accept(kennung, mitglieder);
        for (Buendnisablage.Mitglied m : mitglieder) {
            ablage.trageAus(m.stadt());
        }
        ablage.loescheEinladungenVon(kennung);
        synchronized (this) {
            for (Map<UUID, Einladung> offen : einladungen.values()) {
                offen.remove(kennung);
            }
        }
    }

    // --- Hilfen -----------------------------------------------------------------------

    /** Die gemeinsamen Riegel: an, eine Freistadt, und der Spieler besitzt sie. */
    private Optional<Bescheid> vorab(Parzelle stadt, UUID spieler) {
        if (!werte.get().an()) {
            return Optional.of(Bescheid.AUS);
        }
        if (stadt == null || !stadt.istFreistadt() || stadt.kasse() == null) {
            return Optional.of(Bescheid.KEINE_STADT);
        }
        if (spieler == null || !stadt.gehoert(spieler)) {
            return Optional.of(Bescheid.NICHT_BESITZER);
        }
        return Optional.empty();
    }

    private synchronized Optional<Buendnis> einladungFuer(UUID stadt, String name) {
        raeumeAbgelaufene();
        Map<UUID, Einladung> offen = einladungen.getOrDefault(stadt, Map.of());
        for (UUID kennung : offen.keySet()) {
            Buendnis b = buendnis(kennung);
            if (!b.mitglieder().isEmpty() && (name == null || name.isBlank()
                    ? offen.size() == 1
                    : b.name().toLowerCase(Locale.ROOT).equals(
                            name.trim().toLowerCase(Locale.ROOT)))) {
                return Optional.of(b);
            }
        }
        return Optional.empty();
    }

    /**
     * Die Namen der Buendnisse, die eine Stadt DIESES Besitzers eingeladen haben - fuer die
     * Vervollstaendigung von annehmen und ablehnen. Nur der Speicher, keine Ablage: Vorschlaege
     * laufen ausserhalb des Hauptfadens [A39, Pruefer]. Die Tat prueft selbst.
     */
    public synchronized List<String> einladungsnamen(UUID besitzer) {
        raeumeAbgelaufene();
        java.util.TreeSet<String> namen = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Map<UUID, Einladung> offen : einladungen.values()) {
            for (Einladung e : offen.values()) {
                if (e.besitzer() != null && e.besitzer().equals(besitzer)) {
                    namen.add(e.name());
                }
            }
        }
        return List.copyOf(namen);
    }

    /**
     * Die Namen der Buendnisse, die eine dieser Staedte (Kassen) eingeladen haben [J42
     * Nacharbeit] - fuer den Hinweis beim Beitritt an den JETZIGEN Besitzer, auch wenn die
     * Stadt seit dem Einladen den Besitzer gewechselt hat. Nur der Speicher, keine Ablage.
     */
    public synchronized List<String> einladungsnamenAn(java.util.Collection<UUID> staedte) {
        raeumeAbgelaufene();
        java.util.TreeSet<String> namen = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (UUID ziel : staedte) {
            Map<UUID, Einladung> offen = einladungen.get(ziel);
            if (offen != null) {
                offen.values().forEach(e -> namen.add(e.name()));
            }
        }
        return List.copyOf(namen);
    }

    /**
     * Steht im Abbild ueberhaupt eine offene Einladung? [J42 Nacharbeit] - billig, ohne
     * Ablage; der Beitritt fragt die Staedte nur dann ab.
     */
    public synchronized boolean hatEinladungen() {
        raeumeAbgelaufene();
        return !einladungen.isEmpty();
    }

    private synchronized void raeumeAbgelaufene() {
        Instant jetzt = uhr.get();
        einladungen.values().forEach(offen -> {
            if (offen.values().removeIf(e -> !e.ablauf().isAfter(jetzt))) {
                ablageHatAbgelaufene = true;
            }
        });
        einladungen.values().removeIf(Map::isEmpty);
    }

    /**
     * Abgelaufene Einladungen auch in der ABLAGE abraeumen [B43] - im Takt, nicht nur beim
     * Start und beim Einladen. Geht nur dann zur Ablage, wenn im Abbild eine abgelaufen
     * ist (oder ein Leser sie schon aus dem Abbild genommen hat): Ohne Ablauf kein
     * Datenbankgang je Takt. Hauptfaden. Wirft bei einer Stoerung; der Merker bleibt
     * dann, und der naechste Takt versucht es wieder.
     *
     * @return ob die Ablage gefragt wurde
     */
    public synchronized boolean raeumeAbgelaufeneAb() {
        raeumeAbgelaufene();
        if (!ablageHatAbgelaufene) {
            return false;
        }
        ablage.loescheAbgelaufene(uhr.get());
        ablageHatAbgelaufene = false;
        return true;
    }

    /**
     * Die offenen Einladungen an diese Staedte gelten fuer ihren JETZIGEN Besitzer [B43] -
     * das Abbild zieht ihn nach, damit auch die Vervollstaendigung von annehmen und
     * ablehnen (Nebenfaden, nur Abbild) ihn kennt, wenn die Stadt seit dem Einladen den
     * Besitzer gewechselt hat. Gerufen beim Beitritt mit den Staedten, die das
     * Freistadtbuch ihm JETZT zuordnet. Nur das Abbild: Die Spalte {@code besitzer}
     * (Schritt 115) bleibt; nach einem Neustart zieht der naechste Beitritt wieder nach.
     * Annehmen und Ablehnen pruefen ohnehin den jetzigen Besitzer.
     *
     * @return wie viele Einladungen nachgezogen wurden
     */
    public synchronized int besitzerNachziehen(java.util.Collection<UUID> staedte,
                                               UUID besitzer) {
        if (staedte == null || besitzer == null) {
            return 0;
        }
        int gezogen = 0;
        for (UUID ziel : staedte) {
            Map<UUID, Einladung> offen = einladungen.get(ziel);
            if (offen == null) {
                continue;
            }
            for (Map.Entry<UUID, Einladung> e : offen.entrySet()) {
                if (!besitzer.equals(e.getValue().besitzer())) {
                    e.setValue(new Einladung(e.getValue().name(), besitzer,
                            e.getValue().ablauf()));
                    gezogen++;
                }
            }
        }
        return gezogen;
    }
}
