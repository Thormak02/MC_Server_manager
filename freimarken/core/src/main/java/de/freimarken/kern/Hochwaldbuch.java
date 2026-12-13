package de.freimarken.kern;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Die Hochwald-Sicherungen [13.12.2026, V45, Plan 8.2 "Hochwald-Sicherung 5.000 einmalig"].
 *
 * <p>Der Hochwald ist Freibau: Wo keine Sicherung liegt, baut jeder. Eine Sicherung ist
 * ein Feld eines FESTEN Rasters ({@code feldgroesse} Bloecke, nur beim Start gelesen), in
 * dem nur der Eigentuemer baut, abbaut und Behaelter oeffnet. Die Regel selbst steht in
 * der Schutzwache (Ortsregel {@code Hochwaldwache}) - dieses Buch beantwortet nur "wem
 * gehoert dieses Feld".
 *
 * <p><b>Alles im Speicher</b>: Die Wache fragt bei jedem Blockereignis. Gelesen wird die
 * Ablage beim Start ({@link #lade}), geschrieben beim Kauf und beim Aufgeben.
 *
 * <p><b>Geld genau einmal</b>: Abbuchen und Anlegen gehen in EINEM {@link Zug} - Kauf wie
 * {@code Inselbuch.nehmen}. Aufgeben erstattet nichts (Senke).
 */
public final class Hochwaldbuch {

    /** Was ein Kaufversuch ergab. */
    public enum Bescheid {
        ERTEILT,
        AUS,
        ANKUNFT,
        EIGENE,
        SCHON_VERGEBEN,
        GRENZE_ERREICHT,
        STEUERSCHULD,
        FREMDER_BAU,
        ZU_WENIG_MARK,
        UNGEWISS,
        GESTOERT
    }

    /** Das Ergebnis eines Kaufversuchs. */
    public record Entscheid(Bescheid bescheid, long kosten, Optional<Sicherung> sicherung) {

        public boolean erteilt() {
            return bescheid == Bescheid.ERTEILT;
        }

        static Entscheid nein(Bescheid grund, long kosten) {
            return new Entscheid(grund, kosten, Optional.empty());
        }
    }

    /** Was ein Aufgeben ergab. */
    public enum Aufgabe {
        AUFGEGEBEN,
        KEINE,
        FREMD,
        GESTOERT
    }

    /** Die Hoehe eines Feldes - weiter als jede Minecraft-Welt reicht. */
    static final int TIEFSTES_Y = -2048;
    static final int HOECHSTES_Y = 2047;

    private final Sicherungsablage ablage;
    private final Kasse kasse;
    private final Zug zug;
    private final Supplier<Hochwaldwerte> werte;
    private final int feldgroesse;
    private final Map<String, Sicherung> felder = new ConcurrentHashMap<>();
    private Steuersperre steuersperre = Steuersperre.NIE;
    private Fremdbau fremdbau = Fremdbau.NIE;

    /**
     * @param feldgroesse die Kante eines Feldes - beim Start einmal festgelegt
     */
    public Hochwaldbuch(Sicherungsablage ablage, Kasse kasse, Zug zug,
                        Supplier<Hochwaldwerte> werte, int feldgroesse) {
        if (ablage == null || kasse == null || zug == null || werte == null) {
            throw new IllegalArgumentException("Ablage, Kasse, Zug und Werte sind Pflicht");
        }
        if (feldgroesse < Hochwaldwerte.KLEINSTES_FELD
                || feldgroesse > Hochwaldwerte.GROESSTES_FELD) {
            throw new IllegalArgumentException("Feldgroesse " + feldgroesse);
        }
        this.ablage = ablage;
        this.kasse = kasse;
        this.zug = zug;
        this.werte = werte;
        this.feldgroesse = feldgroesse;
    }

    /** Die Neukaufsperre bei Steuerschuld - wie bei jedem Kaufweg. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /**
     * Die Kaufsperre ueber fremdem Bau [V45-Nacharbeit]: Steht im Feld noch, was ein
     * anderer gesetzt hat, wird nicht verkauft - sonst sperrte die Sicherung den Erbauer
     * aus seinem eigenen Bau aus.
     */
    public void gibFremdbau(Fremdbau pruefung) {
        this.fremdbau = pruefung == null ? Fremdbau.NIE : pruefung;
    }

    /** Das Feld an dieser Stelle als Kasten ueber die ganze Hoehe. */
    public Quader feldKasten(int weltX, int weltZ) {
        int vonX = feldAnfang(feldNummer(weltX));
        int vonZ = feldAnfang(feldNummer(weltZ));
        return new Quader(vonX, TIEFSTES_Y, vonZ, vonX + feldgroesse - 1, HOECHSTES_Y,
                vonZ + feldgroesse - 1);
    }

    /** Liest alle Sicherungen aus der Ablage in den Speicher. Wirft bei stummer Ablage. */
    public void lade() {
        List<Sicherung> alle = ablage.alle();
        felder.clear();
        for (Sicherung s : alle) {
            felder.put(schluessel(s.welt(), s.zelleX(), s.zelleZ()), s);
        }
    }

    /** Wie viele Sicherungen es gibt - fuer die Startzeile. */
    public int anzahl() {
        return felder.size();
    }

    public int feldgroesse() {
        return feldgroesse;
    }

    public long preis() {
        return werte.get().preis();
    }

    public int hoechstzahl() {
        return werte.get().hoechstzahl();
    }

    public int ankunftsabstand() {
        return werte.get().ankunftsabstand();
    }

    /** Die Feldnummer einer Blockkoordinate. */
    public int feldNummer(int block) {
        return Math.floorDiv(block, feldgroesse);
    }

    /** Die erste Blockkoordinate eines Feldes. */
    public int feldAnfang(int feld) {
        return feld * feldgroesse;
    }

    /** Die Sicherung an dieser Stelle - aus dem Speicher, wirft nicht. */
    public Optional<Sicherung> an(String welt, int weltX, int weltZ) {
        return Optional.ofNullable(felder.get(
                schluessel(welt, feldNummer(weltX), feldNummer(weltZ))));
    }

    /** Ob hier gebaut werden darf: ohne Sicherung jeder (Freibau), sonst der Eigentuemer. */
    public boolean darfBauen(String welt, UUID spieler, int weltX, int weltZ) {
        return an(welt, weltX, weltZ).map(s -> s.darfBauen(spieler)).orElse(true);
    }

    /** Die Sicherungen eines Spielers, aelteste zuerst. */
    public List<Sicherung> vonSpieler(String welt, UUID spieler) {
        return felder.values().stream()
                .filter(s -> s.welt().equals(welt) && s.eigentuemer().equals(spieler))
                .sorted(Comparator.comparingLong(Sicherung::id))
                .toList();
    }

    /**
     * Ob das Feld dieser Stelle den Ankunftsbereich beruehrt - ein Quadrat mit dem
     * Abstand als halber Kante um den Ankunftspunkt.
     */
    public boolean beruehrtAnkunft(int weltX, int weltZ, int ankunftX, int ankunftZ) {
        int abstand = werte.get().ankunftsabstand();
        if (abstand <= 0) {
            return false;
        }
        int vonX = feldAnfang(feldNummer(weltX));
        int vonZ = feldAnfang(feldNummer(weltZ));
        int bisX = vonX + feldgroesse - 1;
        int bisZ = vonZ + feldgroesse - 1;
        return bisX >= ankunftX - abstand && vonX <= ankunftX + abstand
                && bisZ >= ankunftZ - abstand && vonZ <= ankunftZ + abstand;
    }

    /**
     * Kauft die Sicherung des Feldes an dieser Stelle.
     *
     * <p>Reihenfolge: Schalter, Ankunft, schon vergeben, Hoechstzahl, Steuersperre,
     * fremder Bau, dann Geld und Anlegen in EINEM Zug.
     */
    public Entscheid sichern(String welt, UUID spieler, int weltX, int weltZ,
                             int ankunftX, int ankunftZ) {
        Hochwaldwerte w = werte.get();
        if (!w.an()) {
            return Entscheid.nein(Bescheid.AUS, 0L);
        }
        if (beruehrtAnkunft(weltX, weltZ, ankunftX, ankunftZ)) {
            return Entscheid.nein(Bescheid.ANKUNFT, 0L);
        }
        Optional<Sicherung> vorhanden = an(welt, weltX, weltZ);
        if (vorhanden.isPresent()) {
            return new Entscheid(vorhanden.get().gehoertNicht(spieler)
                    ? Bescheid.SCHON_VERGEBEN : Bescheid.EIGENE, 0L, vorhanden);
        }
        if (w.hoechstzahl() > 0 && vonSpieler(welt, spieler).size() >= w.hoechstzahl()) {
            return Entscheid.nein(Bescheid.GRENZE_ERREICHT, 0L);
        }
        if (steuersperre.gesperrt(spieler)) {
            return Entscheid.nein(Bescheid.STEUERSCHULD, 0L);
        }
        try {
            if (fremdbau.steht(welt, feldKasten(weltX, weltZ), spieler)) {
                return Entscheid.nein(Bescheid.FREMDER_BAU, 0L);
            }
        } catch (RuntimeException fehler) {
            // Nicht nachsehbar - kein Geld fuer einen Kauf, der jemanden aussperren koennte.
            return Entscheid.nein(Bescheid.GESTOERT, 0L);
        }
        long preis = w.preis();
        int feldX = feldNummer(weltX);
        int feldZ = feldNummer(weltZ);
        Entscheid ergebnis;
        try {
            ergebnis = zug.fuehreAus(() ->
                    kasse.abbuchen(spieler, preis, Buchungsgrund.HOCHWALD_SICHERUNG)
                            ? new Entscheid(Bescheid.ERTEILT, preis, Optional.of(
                                    ablage.anlegen(welt, feldX, feldZ, spieler, preis)))
                            : Entscheid.nein(Bescheid.ZU_WENIG_MARK, preis));
        } catch (Zug.Ungewiss ungewiss) {
            // Vielleicht gebucht: Geld und Feld gehen zusammen, also beantwortet EIN Blick
            // in die Ablage beides.
            try {
                lade();
            } catch (RuntimeException fehler) {
                return Entscheid.nein(Bescheid.UNGEWISS, preis);
            }
            Optional<Sicherung> nachher = an(welt, weltX, weltZ);
            return nachher.isPresent() && nachher.get().darfBauen(spieler)
                    ? new Entscheid(Bescheid.ERTEILT, preis, nachher)
                    : Entscheid.nein(Bescheid.GESTOERT, preis);
        } catch (RuntimeException fehler) {
            // Nichts geschehen - auch nicht, wenn ein anderer das Feld zugleich nahm.
            return Entscheid.nein(Bescheid.GESTOERT, preis);
        }
        ergebnis.sicherung().ifPresent(s ->
                felder.put(schluessel(s.welt(), s.zelleX(), s.zelleZ()), s));
        return ergebnis;
    }

    /** Gibt die Sicherung an dieser Stelle auf - ohne Erstattung. */
    public Aufgabe aufgeben(String welt, UUID spieler, int weltX, int weltZ) {
        Optional<Sicherung> hier = an(welt, weltX, weltZ);
        if (hier.isEmpty()) {
            return Aufgabe.KEINE;
        }
        if (hier.get().gehoertNicht(spieler)) {
            return Aufgabe.FREMD;
        }
        Sicherung s = hier.get();
        try {
            if (!ablage.entfernen(s.id(), spieler)) {
                lade();
                return an(welt, weltX, weltZ).isEmpty() ? Aufgabe.KEINE : Aufgabe.GESTOERT;
            }
        } catch (RuntimeException fehler) {
            return Aufgabe.GESTOERT;
        }
        felder.remove(schluessel(s.welt(), s.zelleX(), s.zelleZ()), s);
        return Aufgabe.AUFGEGEBEN;
    }

    private static String schluessel(String welt, int feldX, int feldZ) {
        return welt + "|" + feldX + "|" + feldZ;
    }
}
