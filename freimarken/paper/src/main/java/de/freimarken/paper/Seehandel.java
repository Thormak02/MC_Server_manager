package de.freimarken.paper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Seehandel [J44, Entscheid 12.12.2026] - ein Verdienst-Ereignis des Reeders.
 *
 * <p><b>Der kleinste Kern:</b> Wer in einem KISTENBOOT mit mindestens
 * {@code seehandel.mindest-ladung} Gegenstaenden an Bord von einem Hafen ablegt und einen
 * ANDEREN Hafen derselben Welt erreicht, der mindestens {@code seehandel.mindest-abstand}
 * Bloecke entfernt liegt, hat eine Fahrt geliefert. Gezahlt wird ueber den Lohnweg
 * (Taetigkeit {@code ereignis}, Name {@code seehandel}) - nur wer einen Beruf mit dieser
 * Lohnzeile haelt, verdient etwas.
 *
 * <p><b>Riegel gegen Missbrauch</b>, jeder an EINER Stelle:
 * <ul>
 *   <li>Wer aussteigt, verliert die Fahrt ({@link #vergiss}) - ein Teleport nimmt kein
 *       Boot mit.</li>
 *   <li>Die Abklingzeit je Spieler ({@code abklingzeit-minuten}) - zwei Haefen nah
 *       beieinander werden nicht zur Pendelmaschine; dazu die Stundenmenge
 *       {@code verdienst.minderung.stundenmenge.ereignis}.</li>
 *   <li>Die Ladung wird beim Ablegen UND beim Anlegen gezaehlt.</li>
 * </ul>
 *
 * <p><b>AB WERK AUS [Nutzer 26.12.2026]:</b> Dann zaehlt auch die Lohnzeile
 * {@code ereignis.seehandel} nicht ({@code Verdienstliste}) - ein Beruf nennt keinen
 * Verdienst, den es nicht gibt.
 *
 * <p>Die Haefen sind eine BAUSEITE (Koordinaten gebauter Anleger): Ab Werk ist die Liste
 * leer, und dann gibt es keinen Seehandel - der Bericht beim Start sagt es.
 */
final class Seehandel {

    static final String PFAD = "seehandel";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_LADUNG = PFAD + ".mindest-ladung";
    static final String PFAD_ABSTAND = PFAD + ".mindest-abstand";
    static final String PFAD_ABKLING = PFAD + ".abklingzeit-minuten";
    static final String PFAD_HAEFEN = PFAD + ".haefen";

    /** Ein Hafen: ein Kreis um (x, z) in einer Welt (der Name wie unter {@code welten:}). */
    record Hafen(String name, String welt, int x, int z, int radius) {

        boolean enthaelt(int bx, int bz) {
            long dx = (long) bx - x;
            long dz = (long) bz - z;
            return dx * dx + dz * dz <= (long) radius * radius;
        }

        long abstandZum(Hafen anderer) {
            long dx = (long) anderer.x - x;
            long dz = (long) anderer.z - z;
            return (long) Math.sqrt((double) (dx * dx + dz * dz));
        }
    }

    /** Die Werte - neuladbar. */
    record Werte(boolean an, int mindestLadung, int mindestAbstand, int abklingMinuten,
                 List<Hafen> haefen) {

        static final Werte VORGABE = new Werte(false, 64, 300, 10, List.of());

        Werte {
            haefen = List.copyOf(haefen);
        }
    }

    /** Was in der Datei stand. */
    record Ergebnis(Werte werte, List<String> klagen, List<String> bericht) {
    }

    private final Supplier<Werte> werte;
    /** Weltname aus der Datei -> Weltschluessel (die EINE Umwandlung des Plugins). */
    private final UnaryOperator<String> weltschluessel;
    private final Map<UUID, Hafen> abfahrt = new HashMap<>();
    private final Map<UUID, Instant> zuletzt = new HashMap<>();

    Seehandel(Supplier<Werte> werte, UnaryOperator<String> weltschluessel) {
        this.werte = Objects.requireNonNull(werte, "werte");
        this.weltschluessel = Objects.requireNonNull(weltschluessel, "weltschluessel");
    }

    /**
     * Ein Blick auf einen Spieler im Kistenboot - pruefbar ohne Server.
     *
     * @param welt   der Weltschluessel, in dem er faehrt
     * @param ladung wie viele Gegenstaende das Boot traegt
     * @return der Hafen, an dem eine Lieferung GEZAHLT wird - sonst {@code null}
     */
    Hafen beobachte(UUID wer, String welt, int x, int z, int ladung, Instant jetzt) {
        Werte w = werte.get();
        if (!w.an() || wer == null || welt == null) {
            return null;
        }
        Hafen hier = null;
        for (Hafen h : w.haefen()) {
            if (welt.equals(weltschluessel.apply(h.welt())) && h.enthaelt(x, z)) {
                hier = h;
                break;
            }
        }
        if (hier == null) {
            return null;
        }
        boolean beladen = ladung >= w.mindestLadung();
        Hafen von = abfahrt.get(wer);
        if (von != null && !von.name().equals(hier.name()) && beladen
                && von.welt().equals(hier.welt())
                && von.abstandZum(hier) >= w.mindestAbstand()
                && abgeklungen(wer, jetzt, w)) {
            zuletzt.put(wer, jetzt);
            abfahrt.put(wer, hier);
            return hier;
        }
        if (beladen) {
            // Ablegen (oder ein Hafen ohne Lohn, weil zu nah oder zu frueh): Von HIER
            // zaehlt die naechste Fahrt.
            abfahrt.put(wer, hier);
        }
        return null;
    }

    private boolean abgeklungen(UUID wer, Instant jetzt, Werte w) {
        Instant vorher = zuletzt.get(wer);
        return vorher == null || !jetzt.isBefore(
                vorher.plus(Duration.ofMinutes(w.abklingMinuten())));
    }

    /** Ausgestiegen, abgemeldet: Die Fahrt ist vorbei (die Abklingzeit bleibt). */
    void vergiss(UUID wer) {
        abfahrt.remove(wer);
    }

    /** Ob dieser Spieler gerade eine Fahrt offen hat - fuer die Proben und den Takt. */
    boolean faehrt(UUID wer) {
        return abfahrt.containsKey(wer);
    }

    /** Liest den Abschnitt {@code seehandel:}. */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Werte v = Werte.VORGABE;
        Werte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            int ladung = Jagdliste.ganz(wurzel, PFAD_LADUNG, v.mindestLadung(), 1, 1_728,
                    klagen, bericht);
            int abstand = Jagdliste.ganz(wurzel, PFAD_ABSTAND, v.mindestAbstand(), 16,
                    100_000, klagen, bericht);
            int abkling = Jagdliste.ganz(wurzel, PFAD_ABKLING, v.abklingMinuten(), 0, 1_440,
                    klagen, bericht);
            werte = new Werte(an, ladung, abstand, abkling, haefen(wurzel, klagen));
        }
        bericht.add("Seehandel: " + (werte.an() ? "an" : "AUS (" + PFAD_AN + ")") + ", "
                + werte.haefen().size() + " Haefen"
                + (werte.haefen().size() < 2 ? " - unter zwei Haefen gibt es keine Fahrt" : "")
                + ", ab " + werte.mindestLadung() + " Gegenstaenden, ab "
                + werte.mindestAbstand() + " Bloecken, alle " + werte.abklingMinuten()
                + " Minuten.");
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    private static List<Hafen> haefen(ConfigurationSection wurzel, List<String> klagen) {
        List<Hafen> liste = new ArrayList<>();
        ConfigurationSection teil = wurzel.getConfigurationSection(PFAD_HAEFEN);
        if (teil == null) {
            return liste;
        }
        for (String name : teil.getKeys(false)) {
            String pfad = PFAD_HAEFEN + "." + name;
            ConfigurationSection h = teil.getConfigurationSection(name);
            if (h == null || !h.isString("welt") || !h.isInt("x") || !h.isInt("z")) {
                klagen.add(pfad + " braucht welt, x und z (ganze Zahlen) - uebersprungen.");
                continue;
            }
            int radius = h.isInt("radius") ? h.getInt("radius") : 16;
            if (radius < 1 || radius > 256) {
                klagen.add(pfad + ".radius ist " + radius + " - erlaubt 1 bis 256;"
                        + " uebersprungen.");
                continue;
            }
            liste.add(new Hafen(name.toLowerCase(Locale.ROOT),
                    h.getString("welt").trim().toLowerCase(Locale.ROOT), h.getInt("x"),
                    h.getInt("z"), radius));
        }
        return liste;
    }

    /** Ob es den Seehandel gibt - fuer die Lohnliste, ohne Klage und Bericht. */
    static boolean istAn(ConfigurationSection wurzel) {
        return ausKonfiguration(wurzel).werte().an();
    }

    /** Je geaendertem Wert eine Zeile fuer /freimarken neuladen. */
    static List<String> neuladezeilen(Werte alt, Werte neu) {
        List<String> zeilen = new ArrayList<>();
        if (alt == null || neu == null || alt.equals(neu)) {
            return zeilen;
        }
        if (alt.an() != neu.an()) {
            zeilen.add(PFAD_AN + ": " + alt.an() + " -> " + neu.an());
        }
        if (alt.mindestLadung() != neu.mindestLadung()) {
            zeilen.add(PFAD_LADUNG + ": " + alt.mindestLadung() + " -> "
                    + neu.mindestLadung());
        }
        if (alt.mindestAbstand() != neu.mindestAbstand()) {
            zeilen.add(PFAD_ABSTAND + ": " + alt.mindestAbstand() + " -> "
                    + neu.mindestAbstand());
        }
        if (alt.abklingMinuten() != neu.abklingMinuten()) {
            zeilen.add(PFAD_ABKLING + ": " + alt.abklingMinuten() + " -> "
                    + neu.abklingMinuten());
        }
        if (!alt.haefen().equals(neu.haefen())) {
            zeilen.add(PFAD_HAEFEN + ": " + alt.haefen().size() + " -> "
                    + neu.haefen().size() + " Haefen (geaendert)");
        }
        return zeilen;
    }
}
