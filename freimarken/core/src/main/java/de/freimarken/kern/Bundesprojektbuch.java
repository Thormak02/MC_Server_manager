package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Bundesprojekte: anlegen, spenden, erreichen, bauen, schliessen [07.12.2026, B2].
 *
 * <p><b>Spenden sind nach oben offen</b> [Nutzer 07.12.2026]: kein Deckel am Ziel. Erreicht
 * der Stand das Ziel, wechselt das Projekt im selben Zug auf "erreicht" - und weil der
 * Wechsel ein Riegel aus "offen" ist, wird er genau EINMAL gemeldet. Ein erreichtes Projekt
 * nimmt weiter Spenden, bis das Team es baut oder schliesst.
 *
 * <p><b>Schliessen erstattet voll</b> [Nutzer 07.12.2026]: Im selben Zug wird erst der
 * Zustand gewechselt (Riegel - zweimal bestaetigt erstattet nie zweimal), dann jedem Spender
 * seine ganze Summe gutgeschrieben ({@link Buchungsgrund#SPENDE_ERSTATTET}) und je Spender
 * "noch nicht gemeldet" vermerkt. Gemeldet wird ueber {@link #meldeErstattungen} - beim
 * Beitritt und gleich nach dem Schliessen fuer alle, die online sind. Vergebene Titel
 * bleiben; die erstattete Summe zaehlt fuer kuenftige Titel nicht mehr.
 *
 * <p><b>Titel:</b> Massstab ist die Summe ALLER eigenen, nicht erstatteten Spenden. Nach
 * jeder Spende werden alle Stufen bis zu dieser Summe vergeben; das Freischalten ist
 * idempotent, also greift auch eine spaeter gesenkte Schwelle bei der naechsten Spende.
 */
public final class Bundesprojektbuch {

    /** Erlaubte Schluessel: klein, Ziffern, Bindestrich, 1 bis 32 Zeichen. */
    public static final Pattern SCHLUESSEL = Pattern.compile("[a-z0-9-]{1,32}");

    /** Die Woerter, die im Befehl neben dem Projekt stehen - kein Projekt darf so heissen. */
    public static final Set<String> BEFEHLSWOERTER = Set.of("bestaetigen", "liste");

    public static final int NAME_HOECHSTENS = 48;
    public static final int BESCHREIBUNG_HOECHSTENS = 200;

    public enum Neubescheid { ANGELEGT, SCHLUESSEL_UNGUELTIG, SCHLUESSEL_VERGEBEN,
        NAME_UNGUELTIG, ZIEL_AUSSERHALB, ZU_VIELE }

    public enum Spendenbescheid { GESPENDET, AUS, KEINES, MEHRERE, UNBEKANNT,
        NIMMT_NICHTS, UNTER_MINDEST, ZU_WENIG_GELD }

    /**
     * Was eine Spende bewirkt hat.
     *
     * @param projekt       das Projekt NACH der Spende (leer bei KEINES, MEHRERE, UNBEKANNT)
     * @param meilenstein   der hoechste ueberschrittene Meilenstein, 0 wenn keiner
     * @param erreicht      ob DIESE Spende das Ziel erreicht hat - genau einmal je Projekt
     * @param neueTitel     die Titel, die diese Spende neu freigeschaltet hat
     * @param nichtVergeben Titelposten, die es nicht gibt oder die keine Spielerkosmetik sind
     */
    public record Spende(Spendenbescheid bescheid, Optional<Bundesprojekt> projekt,
                         long betrag, int meilenstein, boolean erreicht, long summeProjekt,
                         long summeGesamt, List<String> neueTitel,
                         List<String> nichtVergeben) {

        static Spende nur(Spendenbescheid bescheid, Optional<Bundesprojekt> projekt,
                          long betrag) {
            return new Spende(bescheid, projekt, betrag, 0, false, 0L, 0L, List.of(),
                    List.of());
        }
    }

    public enum Abschlussbescheid { ERLEDIGT, UNBEKANNT, FALSCHER_ZUSTAND }

    /** Was Schliessen oder Bauen bewirkt hat; {@code erstattet} nur beim Schliessen. */
    public record Abschluss(Abschlussbescheid bescheid, Optional<Bundesprojekt> projekt,
                            List<Bundesprojektablage.Spender> erstattet) {
    }

    private final Bundesprojektablage ablage;
    private final Supplier<Bundesprojektwerte> werte;
    private final Kasse kasse;
    private final Kosmetikablage kosmetik;
    private final Supplier<Kosmetikwerte> kosmetikwerte;
    private final Zug zug;

    public Bundesprojektbuch(Bundesprojektablage ablage, Supplier<Bundesprojektwerte> werte,
                             Kasse kasse, Kosmetikablage kosmetik,
                             Supplier<Kosmetikwerte> kosmetikwerte, Zug zug) {
        if (ablage == null || werte == null || kasse == null || kosmetik == null
                || kosmetikwerte == null || zug == null) {
            throw new IllegalArgumentException("Das Bundesprojektbuch braucht Ablage, Werte,"
                    + " Kasse, Kosmetik und Zug");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.kasse = kasse;
        this.kosmetik = kosmetik;
        this.kosmetikwerte = kosmetikwerte;
        this.zug = zug;
    }

    public Bundesprojektwerte werte() {
        return werte.get();
    }

    public List<Bundesprojekt> alle() {
        return ablage.alle();
    }

    /** Die Projekte, die gerade Spenden nehmen - die aeltesten zuerst. */
    public List<Bundesprojekt> nehmende() {
        List<Bundesprojekt> liste = new ArrayList<>(ablage.alle().stream()
                .filter(p -> p.zustand().nimmtSpenden()).toList());
        java.util.Collections.reverse(liste);
        return List.copyOf(liste);
    }

    public Optional<Bundesprojekt> projekt(String schluessel) {
        return ablage.projekt(norm(schluessel));
    }

    public List<Bundesprojektablage.Spender> spender(long projekt, int hoechstens) {
        return ablage.spender(projekt, hoechstens);
    }

    public int spenderzahl(long projekt) {
        return ablage.spenderzahl(projekt);
    }

    public long summe(long projekt, UUID spieler) {
        return ablage.summe(projekt, spieler);
    }

    public static String norm(String text) {
        return text == null ? "" : text.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** Legt ein Projekt an - offen, Stand 0. */
    public Neubescheid neu(String roherSchluessel, long ziel, String name, Instant jetzt) {
        String schluessel = norm(roherSchluessel);
        if (!SCHLUESSEL.matcher(schluessel).matches() || BEFEHLSWOERTER.contains(schluessel)) {
            return Neubescheid.SCHLUESSEL_UNGUELTIG;
        }
        String rein = name == null ? "" : name.strip();
        if (rein.isEmpty() || rein.length() > NAME_HOECHSTENS) {
            return Neubescheid.NAME_UNGUELTIG;
        }
        Bundesprojektwerte w = werte.get();
        if (ziel < w.zielVon() || ziel > w.zielBis()) {
            return Neubescheid.ZIEL_AUSSERHALB;
        }
        if (nehmende().size() >= w.hoechstensOffen()) {
            return Neubescheid.ZU_VIELE;
        }
        return ablage.lege(schluessel, rein, "", ziel, jetzt) < 0L
                ? Neubescheid.SCHLUESSEL_VERGEBEN : Neubescheid.ANGELEGT;
    }

    /** @return {@code false}, wenn es das Projekt nicht gibt */
    public boolean beschreibe(String schluessel, String text) {
        Optional<Bundesprojekt> p = projekt(schluessel);
        String rein = text == null ? "" : text.strip();
        if (rein.length() > BESCHREIBUNG_HOECHSTENS) {
            rein = rein.substring(0, BESCHREIBUNG_HOECHSTENS);
        }
        return p.isPresent() && ablage.beschreibe(p.get().id(), rein);
    }

    /**
     * Welches Projekt gemeint ist: das genannte, oder ohne Namen das EINE, das Spenden nimmt.
     */
    public Spende waehle(String roherSchluessel) {
        if (roherSchluessel == null || roherSchluessel.isBlank()) {
            List<Bundesprojekt> nehmende = nehmende();
            if (nehmende.isEmpty()) {
                return Spende.nur(Spendenbescheid.KEINES, Optional.empty(), 0L);
            }
            if (nehmende.size() > 1) {
                return Spende.nur(Spendenbescheid.MEHRERE, Optional.empty(), 0L);
            }
            return Spende.nur(Spendenbescheid.GESPENDET, Optional.of(nehmende.get(0)), 0L);
        }
        Optional<Bundesprojekt> p = projekt(roherSchluessel);
        if (p.isEmpty()) {
            return Spende.nur(Spendenbescheid.UNBEKANNT, Optional.empty(), 0L);
        }
        if (!p.get().zustand().nimmtSpenden()) {
            return Spende.nur(Spendenbescheid.NIMMT_NICHTS, p, 0L);
        }
        return Spende.nur(Spendenbescheid.GESPENDET, p, 0L);
    }

    /**
     * Spendet - Geld, Stand, Summe, Erreichen und Titel in EINEM Zug.
     *
     * @param schluessel das Projekt; {@code null} heisst das eine, das Spenden nimmt
     */
    public Spende spende(UUID spieler, long betrag, String schluessel, Instant jetzt) {
        Bundesprojektwerte w = werte.get();
        if (!w.an()) {
            return Spende.nur(Spendenbescheid.AUS, Optional.empty(), betrag);
        }
        Spende wahl = waehle(schluessel);
        if (wahl.bescheid() != Spendenbescheid.GESPENDET) {
            return Spende.nur(wahl.bescheid(), wahl.projekt(), betrag);
        }
        Bundesprojekt vorher = wahl.projekt().get();
        if (betrag < w.mindestspende()) {
            return Spende.nur(Spendenbescheid.UNTER_MINDEST, wahl.projekt(), betrag);
        }
        // Die Vorpruefung ist die tragende Zeile: Speicherzug rollt nichts zurueck.
        if (kasse.guthaben(spieler) < betrag) {
            return Spende.nur(Spendenbescheid.ZU_WENIG_GELD, wahl.projekt(), betrag);
        }
        return zug.fuehreAus(() -> {
            Bundesprojekt frisch = ablage.projekt(vorher.schluessel()).orElse(vorher);
            if (kasse.guthaben(spieler) < betrag) {
                return Spende.nur(Spendenbescheid.ZU_WENIG_GELD, Optional.of(frisch), betrag);
            }
            if (!ablage.erhoehe(frisch.id(), betrag)) {
                return Spende.nur(Spendenbescheid.NIMMT_NICHTS, Optional.of(frisch), betrag);
            }
            if (!kasse.abbuchen(spieler, betrag, Buchungsgrund.SPENDE)) {
                // Wirft, damit der Zug den Stand zuruecknimmt.
                throw new IllegalStateException("Spende nicht gedeckt trotz Pruefung: "
                        + spieler);
            }
            ablage.bucheSpende(frisch.id(), spieler, betrag, jetzt);
            boolean erreicht = ablage.markiereErreicht(frisch.id(), jetzt);
            Bundesprojekt nachher = ablage.projekt(frisch.schluessel()).orElseThrow();
            int meilenstein = erreicht ? 0 : meilenstein(w.meilensteine(),
                    Bundesprojekt.prozent(frisch.stand(), frisch.ziel()),
                    Bundesprojekt.prozent(nachher.stand(), nachher.ziel()));
            long gesamt = ablage.summeGesamt(spieler);
            List<String> neu = new ArrayList<>();
            List<String> nichtVergeben = new ArrayList<>();
            for (Bundesprojektwerte.Titelstufe stufe : w.titelStufen()) {
                if (stufe.ab() <= gesamt) {
                    schalteFrei(spieler, stufe.kosmetik(), jetzt, nichtVergeben)
                            .ifPresent(neu::add);
                }
            }
            return new Spende(Spendenbescheid.GESPENDET, Optional.of(nachher), betrag,
                    meilenstein, erreicht, ablage.summe(nachher.id(), spieler), gesamt,
                    List.copyOf(neu), List.copyOf(nichtVergeben));
        });
    }

    /**
     * Der hoechste Meilenstein, den der Anteil von {@code vorher} auf {@code nachher}
     * ueberschritten hat; 0 wenn keiner. Ueberspringt eine Spende mehrere, zaehlt nur der
     * hoechste.
     */
    public static int meilenstein(List<Integer> meilensteine, long vorher, long nachher) {
        int hoechster = 0;
        for (int m : meilensteine) {
            if (vorher < m && nachher >= m && m > hoechster) {
                hoechster = m;
            }
        }
        return hoechster;
    }

    /** erreicht -> gebaut. */
    public Abschluss gebaut(String schluessel, Instant jetzt) {
        Optional<Bundesprojekt> p = projekt(schluessel);
        if (p.isEmpty()) {
            return new Abschluss(Abschlussbescheid.UNBEKANNT, p, List.of());
        }
        if (!ablage.markiereGebaut(p.get().id(), jetzt)) {
            return new Abschluss(Abschlussbescheid.FALSCHER_ZUSTAND, p, List.of());
        }
        return new Abschluss(Abschlussbescheid.ERLEDIGT, projekt(schluessel), List.of());
    }

    /**
     * Offen oder erreicht -> geschlossen, und JEDER Spender bekommt seine ganze Summe zurueck
     * - im selben Zug. Der Zustandswechsel steht vorn: Er ist der Riegel gegen die zweite
     * Erstattung.
     */
    public Abschluss schliesse(String schluessel, Instant jetzt) {
        Optional<Bundesprojekt> p = projekt(schluessel);
        if (p.isEmpty()) {
            return new Abschluss(Abschlussbescheid.UNBEKANNT, p, List.of());
        }
        long id = p.get().id();
        List<Bundesprojektablage.Spender> erstattet = zug.fuehreAus(() -> {
            if (!ablage.schliesse(id, jetzt)) {
                return null;
            }
            List<Bundesprojektablage.Spender> alle = ablage.spender(id, Integer.MAX_VALUE);
            for (Bundesprojektablage.Spender spender : alle) {
                if (spender.summe() > 0L) {
                    kasse.gutschreiben(spender.spieler(), spender.summe(),
                            Buchungsgrund.SPENDE_ERSTATTET);
                }
            }
            ablage.merkeErstattung(id);
            return alle;
        });
        if (erstattet == null) {
            return new Abschluss(Abschlussbescheid.FALSCHER_ZUSTAND, p, List.of());
        }
        return new Abschluss(Abschlussbescheid.ERLEDIGT, projekt(schluessel),
                List.copyOf(erstattet));
    }

    /**
     * Die erstatteten Spenden, die der Spieler noch nicht gelesen hat - und vermerkt sie als
     * gemeldet. Nur, was dieser Aufruf quittiert hat, kommt zurueck: Zwei Aufrufe melden nie
     * dieselbe Erstattung zweimal.
     */
    public List<Bundesprojektablage.Erstattung> meldeErstattungen(UUID spieler) {
        List<Bundesprojektablage.Erstattung> gemeldet = new ArrayList<>();
        for (Bundesprojektablage.Erstattung e : ablage.offeneErstattungen(spieler)) {
            if (ablage.quittiere(e.projekt(), spieler)) {
                gemeldet.add(e);
            }
        }
        return List.copyOf(gemeldet);
    }

    /** Dieselbe Regel wie im Jagdbuch: nur Spielerkosmetik, nur freischalten. */
    private Optional<String> schalteFrei(UUID spieler, String schluessel, Instant jetzt,
                                         List<String> nichtVergeben) {
        Optional<Kosmetikposten> posten = kosmetikwerte.get().posten(schluessel);
        if (posten.isEmpty()
                || posten.get().art().traeger() != Kosmetikart.Traeger.SPIELER) {
            nichtVergeben.add(schluessel);
            return Optional.empty();
        }
        Kosmetikposten ware = posten.get();
        boolean neu = kosmetik.erwirb(new Kosmetikstueck(spieler, ware.art(),
                ware.schluessel(), spieler, 0L, jetzt));
        return neu ? Optional.of(ware.schluessel()) : Optional.empty();
    }
}
