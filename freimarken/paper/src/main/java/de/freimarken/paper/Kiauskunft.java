package de.freimarken.paper;

import de.freimarken.kern.KiNutzlast;
import de.freimarken.kern.KiZustand;
import de.freimarken.kern.Kifrage;
import de.freimarken.kern.Kifrageablage;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Die Auskunft im Chat [19.12.2026, R56 Bahn J56, Entwurf 2.2, 5, 6 und 10] - {@code /frage}
 * und der Rueckweg {@code freimarken ki-antwort} von der Konsole.
 *
 * <p><b>Das Plugin fragt kein Modell.</b> Es legt die Frage in {@code ki_fragen} ab, der
 * Manager liest sie, fragt das Modell und schickt die Antwort als Konsolenbefehl zurueck.
 * Einen HTTP-Weg hat das Plugin nicht und bekommt keinen (Plan 12a.3).
 *
 * <p><b>Die Datenbank arbeitet im Hintergrund, gesendet wird im Hauptfaden</b> - ueber die
 * Naht {@link Faeden} (Muster {@link Shopmeldung}). Rechte, Einstellungen und Abklingzeit
 * werden im Hauptfaden gelesen, BEVOR die Arbeit in den Hintergrund geht; Merker dieser
 * Klasse fasst nur der Hauptfaden an.
 *
 * <p><b>Die Antwort geht nur an den Fragenden</b> und nur als reiner Text: Sie wird als Wert
 * {@code {text}} in {@link KiSatz#ANTWORT} eingesetzt (ein Blatt, nie als Satz gelesen) und
 * vorher von Paragrafenzeichen und Steuerzeichen befreit ({@link KiNutzlast#saeubere}).
 * Einen Link baut nur das Programm, aus {@code hilfe.wiki-adresse} und einem Wiki-Namen der
 * Form {@code [a-z0-9-]{1,64}} - nach derselben Regel wie {@link Hilfewerte}: eine Adresse
 * entsteht nur aus einem Schluessel, nie aus freiem Text.
 *
 * <p><b>Nie ein Frage- oder Antworttext im Protokoll</b> - auch nicht im Erfolgsfall. Das
 * Protokoll nennt Nummern und Zahlen.
 */
final class Kiauskunft implements BundBefehle.KiAntwortzweig, Listener {

    /** Die zwei Faeden - im Plugin der Bukkit-Planer, in der Probe sofort. */
    interface Faeden {
        void hintergrund(Runnable arbeit);

        void haupt(Runnable arbeit);
    }

    /** Wer gerade da ist - die Naht zu Bukkit. */
    interface Anwesende {
        /** Der Spieler, wenn er online ist - sonst {@code null}. */
        Player da(UUID wer);
    }

    /** Der Befehl, den der Klick auf "Verstanden" ausfuehrt. */
    static final String BEFEHL_OK = "/" + KiFrageBefehle.NAME + " ok";

    /** Die Datenschutzerklaerung des Spielservers auf der Spielerseite. */
    static final String DATENSCHUTZ_PFAD = "/datenschutz/spielserver";

    /** Wie lange eine Frage samt Antwort bleibt (Entwurf 6.4 und 9.1/8: 30 Tage). */
    static final Duration AUFBEWAHRUNG = Duration.ofDays(30);

    /** Je Loeschanweisung hoechstens so viele Zeilen, hoechstens zwanzig je Lauf. */
    static final int HAPPEN = 500;

    /** So viele zugestellte Nummern merkt sich ein Lauf gegen doppeltes Senden. */
    static final int GESENDET_HOECHSTENS = 10_000;

    private final Kifrageablage ablage;
    private final Supplier<Kiwerte> werte;
    private final Supplier<String> wikiAdresse;
    private final Sprache sprache;
    private final Anwesende anwesende;
    private final Predicate<Player> mitglied;
    private final Faeden faeden;
    private final Supplier<Instant> uhr;
    private final LongSupplier nanos;
    private final Supplier<ZoneId> zone;
    private final Logger protokoll;

    /** Wer den Hinweis bestaetigt hat - nur fuer die Anwesenden (Hauptfaden). */
    private final Set<UUID> hinweisGelesen = new HashSet<>();

    /**
     * Was dieser Lauf schon gesendet hat (Hauptfaden): Konsolenantwort und Beitritt koennen
     * dieselbe Antwort fast gleichzeitig finden - gesendet wird sie trotzdem nur einmal.
     */
    private final Set<Long> gesendet = new LinkedHashSet<>();

    private Abklingzeit abklingzeit;
    private int abklingzeitSekunden = -1;

    /**
     * Der Zweig {@code ki-antwort}, solange keine Auskunft eingehaengt ist: "nicht bereit",
     * und es ist nichts geaendert. Hier und nicht in {@link BundBefehle}, damit die Zeile
     * ueber die EINE Sendestelle dieser Klasse geht.
     */
    static final BundBefehle.KiAntwortzweig NICHT_BEREIT = new BundBefehle.KiAntwortzweig() {

        @Override
        public void antworte(Audience empfaenger, String nummer, String nutzlast) {
            hilfe(empfaenger);
        }

        @Override
        public void hilfe(Audience empfaenger) {
            sende(empfaenger, "freimarken ki-antwort ist nicht bereit - die Auskunft ist beim"
                    + " Start nicht eingerichtet. Es ist nichts geaendert.");
        }
    };

    /**
     * @param ablage      die Fragen - {@code null} ohne Datenbank; dann ist die Auskunft
     *                    zu, denn eine Frage, die der Manager nicht lesen kann, bekommt
     *                    nie eine Antwort
     * @param werte       {@code ki_assistent:} - beim Gebrauch gefragt (neuladbar)
     * @param wikiAdresse {@code hilfe.wiki-adresse} - beim Gebrauch gefragt
     * @param mitglied    ob der Spieler eine laufende Mitgliedsstufe traegt (10.6)
     * @param nanos       die Uhr der Abklingzeit ({@link System#nanoTime()})
     * @param zone        {@code zeit.zone} - der Kalendertag der Tagesgrenze
     */
    Kiauskunft(Kifrageablage ablage, Supplier<Kiwerte> werte, Supplier<String> wikiAdresse,
               Sprache sprache, Anwesende anwesende, Predicate<Player> mitglied,
               Faeden faeden, Supplier<Instant> uhr, LongSupplier nanos,
               Supplier<ZoneId> zone, Logger protokoll) {
        if (werte == null || wikiAdresse == null || sprache == null || anwesende == null
                || mitglied == null || faeden == null || uhr == null || nanos == null
                || zone == null || protokoll == null) {
            throw new IllegalArgumentException("Die Auskunft braucht alle Teile ausser der"
                    + " Ablage");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.wikiAdresse = wikiAdresse;
        this.sprache = sprache;
        this.anwesende = anwesende;
        this.mitglied = mitglied;
        this.faeden = faeden;
        this.uhr = uhr;
        this.nanos = nanos;
        this.zone = zone;
        this.protokoll = protokoll;
    }

    // --- Die Frage (/frage <text>, /frage ok) ------------------------------------------

    /** {@code /frage} ohne Text: die Benutzung (oder geschlossen). */
    void benutzung(Player wer) {
        if (!offen()) {
            sende(wer, bau(KiSatz.GESCHLOSSEN, Einsatz.keine()));
            return;
        }
        sende(wer, bau(KiSatz.BENUTZUNG, Einsatz.keine()));
    }

    /**
     * {@code /frage <text>} - Hauptfaden. Reihenfolge: Schalter, Text, "ok", Laenge,
     * Hinweis, Abklingzeit, Tagesrest. Erst der Hinweis, dann die Abklingzeit: Wer den
     * Hinweis zum ersten Mal liest und dann fragt, soll nicht warten muessen.
     */
    void stelle(Player wer, String roh) {
        Kiwerte w = werte.get();
        if (!offen()) {
            sende(wer, bau(KiSatz.GESCHLOSSEN, Einsatz.keine()));
            return;
        }
        String text = KiNutzlast.saeubere(roh);
        if (text.isEmpty()) {
            sende(wer, bau(KiSatz.BENUTZUNG, Einsatz.keine()));
            return;
        }
        if (text.equalsIgnoreCase("ok")) {
            bestaetige(wer);
            return;
        }
        if (text.codePointCount(0, text.length()) > w.laenge()) {
            sende(wer, bau(KiSatz.ZU_LANG, Einsatz.von("laenge", w.laenge())));
            return;
        }
        UUID kennung = wer.getUniqueId();
        if (hinweisGelesen.contains(kennung)) {
            pruefeUndLege(wer, text);
            return;
        }
        Kifrageablage a = ablage;
        faeden.hintergrund(() -> {
            boolean gelesen;
            try {
                gelesen = a.hatHinweis(kennung);
            } catch (RuntimeException fehler) {
                stoerung("Hinweisvermerk nicht lesbar", fehler);
                faeden.haupt(() -> sendeAn(kennung, KiSatz.FEST_STOERUNG, Einsatz.keine()));
                return;
            }
            faeden.haupt(() -> {
                Player da = anwesende.da(kennung);
                if (da == null) {
                    return;
                }
                if (gelesen) {
                    hinweisGelesen.add(kennung);
                    pruefeUndLege(da, text);
                } else {
                    zeigeHinweis(da);
                }
            });
        });
    }

    /** {@code /frage ok} - der Klick auf "Verstanden" vermerkt den Hinweis. */
    void bestaetige(Player wer) {
        if (!offen()) {
            sende(wer, bau(KiSatz.GESCHLOSSEN, Einsatz.keine()));
            return;
        }
        UUID kennung = wer.getUniqueId();
        Instant jetzt = uhr.get();
        Kifrageablage a = ablage;
        faeden.hintergrund(() -> {
            try {
                a.vermerkeHinweis(kennung, jetzt);
            } catch (RuntimeException fehler) {
                stoerung("Hinweisvermerk nicht schreibbar", fehler);
                faeden.haupt(() -> sendeAn(kennung, KiSatz.FEST_STOERUNG, Einsatz.keine()));
                return;
            }
            faeden.haupt(() -> {
                hinweisGelesen.add(kennung);
                sendeAn(kennung, KiSatz.BESTAETIGT, Einsatz.keine());
            });
        });
    }

    /** Abklingzeit, dann im Hintergrund Tagesrest und Anlegen (Hauptfaden). */
    private void pruefeUndLege(Player wer, String text) {
        Kiwerte w = werte.get();
        UUID kennung = wer.getUniqueId();
        long rest = abklingzeit(w).restNs(kennung, nanos.getAsLong());
        if (rest > 0L) {
            long sekunden = Math.max(1L, (rest + 999_999_999L) / 1_000_000_000L);
            sende(wer, sprache.bau(KiSatz.ABKLINGZEIT, sekunden,
                    Einsatz.von("sekunden", sekunden)));
            return;
        }
        int grenze = w.grenze(mitglied.test(wer));
        Instant jetzt = uhr.get();
        ZoneId z = zone.get();
        LocalDate tag = LocalDate.ofInstant(jetzt, z);
        Instant von = tag.atStartOfDay(z).toInstant();
        Instant bis = tag.plusDays(1).atStartOfDay(z).toInstant();
        Kifrageablage a = ablage;
        faeden.hintergrund(() -> {
            int schon;
            try {
                schon = a.zaehle(kennung, von, bis);
                if (schon >= grenze) {
                    faeden.haupt(() -> sendeAn(kennung, KiSatz.TAGESGRENZE,
                            Einsatz.von("grenze", grenze)));
                    return;
                }
                a.lege(kennung, text, jetzt);
            } catch (RuntimeException fehler) {
                stoerung("Frage nicht angelegt", fehler);
                faeden.haupt(() -> sendeAn(kennung, KiSatz.FEST_STOERUNG, Einsatz.keine()));
                return;
            }
            int nr = schon + 1;
            faeden.haupt(() -> sendeAn(kennung, KiSatz.UNTERWEGS,
                    Einsatz.von("nr", nr).mit("grenze", grenze)));
        });
    }

    /** Der einmalige Hinweis: KI, Uebermittlung, Datenschutz, "Verstanden" zum Anklicken. */
    private void zeigeHinweis(Player wer) {
        String adresse = datenschutzAdresse(wikiAdresse.get());
        List<Component> zeilen = new ArrayList<>(bau(KiSatz.HINWEIS, Einsatz.keine()));
        zeilen.addAll(mitKlick(bau(KiSatz.HINWEIS_DATENSCHUTZ,
                        Einsatz.von("adresse", adresse)), ClickEvent.openUrl(adresse),
                HilfeSatz.KLICK_OEFFNEN));
        zeilen.addAll(mitKlick(bau(KiSatz.HINWEIS_VERSTANDEN, Einsatz.keine()),
                ClickEvent.runCommand(BEFEHL_OK), KiSatz.KLICK_VERSTANDEN));
        sende(wer, zeilen);
    }

    // --- Der Rueckweg (freimarken ki-antwort) ------------------------------------------

    @Override
    public void antworte(Audience konsole, String nummerText, String nutzlast) {
        long nummer = nummer(nummerText);
        KiNutzlast gelesen;
        try {
            if (nummer < 1L) {
                throw new IllegalArgumentException("Die Nummer ist keine ganze Zahl ab 1");
            }
            gelesen = KiNutzlast.lies(nutzlast == null ? null : nutzlast.strip());
        } catch (IllegalArgumentException kaputt) {
            // Der Grund nennt den Inhalt nicht (KiNutzlast.lies) - die Nutzlast selbst bleibt
            // draussen, auch gekuerzt.
            protokoll.warning("Auskunft: ki-antwort " + (nummer > 0L ? "#" + nummer
                    : "ohne gueltige Nummer") + " mit kaputter Nutzlast - "
                    + kaputt.getMessage() + ". Es ist nichts geaendert.");
            sende(konsole, "ki-antwort: kaputt - nichts geaendert, der Grund steht im"
                    + " Serverprotokoll.");
            return;
        }
        Kifrageablage a = ablage;
        if (a == null) {
            sende(konsole, "ki-antwort #" + nummer + ": die Auskunft hat keine Datenbank -"
                    + " nichts geaendert.");
            return;
        }
        Instant jetzt = uhr.get();
        faeden.hintergrund(() -> {
            Optional<Kifrage> frage;
            try {
                frage = a.beantworte(nummer, gelesen, jetzt);
            } catch (RuntimeException fehler) {
                stoerung("Antwort #" + nummer + " nicht geschrieben", fehler);
                faeden.haupt(() -> sende(konsole, "ki-antwort #" + nummer + ": GESTOERT -"
                        + " nichts geaendert, der Grund steht im Serverprotokoll."));
                return;
            }
            faeden.haupt(() -> nachDerAntwort(konsole, nummer, frage));
        });
    }

    /** Hauptfaden: zustellen, wenn der Fragende da ist - sonst wartet die Antwort. */
    private void nachDerAntwort(Audience konsole, long nummer, Optional<Kifrage> frage) {
        if (frage.isEmpty()) {
            protokoll.info("Auskunft: ki-antwort #" + nummer + " ignoriert - unbekannte"
                    + " Nummer oder nicht mehr offen.");
            sende(konsole, "ki-antwort #" + nummer + ": ignoriert - unbekannte Nummer oder"
                    + " nicht mehr offen.");
            return;
        }
        Player da = anwesende.da(frage.get().spieler());
        if (da == null) {
            sende(konsole, "ki-antwort #" + nummer + ": gespeichert - zugestellt wird beim"
                    + " naechsten Betreten (" + werte.get().zustellungStunden() + " h).");
            return;
        }
        stelleZu(da, List.of(frage.get()));
        sende(konsole, "ki-antwort #" + nummer + ": zugestellt.");
    }

    @Override
    public void hilfe(Audience konsole) {
        sende(konsole, "freimarken ki-antwort <nummer> <nutzlast> - nur von der Konsole,"
                + " gesendet vom Manager. Die Nutzlast ist Base64URL ohne Auffuellung von"
                + " zustand, seite und antwort (je eine Zeile).");
    }

    /** Die Nummer aus dem Befehl - {@code -1}, wenn sie keine ganze Zahl ab 1 ist. */
    static long nummer(String text) {
        if (text == null || !text.matches("[0-9]{1,18}")) {
            return -1L;
        }
        long zahl = Long.parseLong(text);
        return zahl < 1L ? -1L : zahl;
    }

    // --- Die Zustellung ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        liefere(ereignis.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimGehen(PlayerQuitEvent ereignis) {
        hinweisGelesen.remove(ereignis.getPlayer().getUniqueId());
    }

    /**
     * Beim Betreten: die Antworten der letzten {@code zustellung-stunden} (gerechnet ab
     * ihrem Eintreffen), dazu der Hinweisvermerk in den Merker. Auch bei {@code an: false} -
     * eine gestellte Frage bekommt ihre Antwort.
     */
    void liefere(UUID wer) {
        Kifrageablage a = ablage;
        if (a == null || wer == null) {
            return;
        }
        Instant seit = uhr.get().minus(Duration.ofHours(werte.get().zustellungStunden()));
        faeden.hintergrund(() -> {
            boolean hinweis;
            List<Kifrage> liste;
            try {
                hinweis = a.hatHinweis(wer);
                liste = a.unzugestellt(wer, seit);
            } catch (RuntimeException fehler) {
                stoerung("Antworten beim Betreten nicht lesbar", fehler);
                return;
            }
            if (!hinweis && liste.isEmpty()) {
                return;
            }
            faeden.haupt(() -> {
                if (hinweis) {
                    hinweisGelesen.add(wer);
                }
                Player da = anwesende.da(wer);
                if (da != null && !liste.isEmpty()) {
                    stelleZu(da, liste);
                }
            });
        });
    }

    /** Hauptfaden: senden, dann im Hintergrund die Zustellung vermerken. */
    private void stelleZu(Player an, List<Kifrage> fragen) {
        boolean istMitglied = mitglied.test(an);
        List<Long> neu = new ArrayList<>();
        for (Kifrage frage : fragen) {
            if (!merkeGesendet(frage.nummer())) {
                continue;
            }
            sende(an, zeilen(frage, istMitglied));
            neu.add(frage.nummer());
        }
        if (neu.isEmpty()) {
            return;
        }
        Instant jetzt = uhr.get();
        Kifrageablage a = ablage;
        faeden.hintergrund(() -> {
            for (long nummer : neu) {
                try {
                    a.vermerkeZugestellt(nummer, jetzt);
                } catch (RuntimeException fehler) {
                    stoerung("Zustellung #" + nummer + " nicht vermerkt", fehler);
                }
            }
        });
    }

    /** Ob die Nummer neu ist - und dann gemerkt (begrenzt, die aelteste faellt heraus). */
    private boolean merkeGesendet(long nummer) {
        if (!gesendet.add(nummer)) {
            return false;
        }
        if (gesendet.size() > GESENDET_HOECHSTENS) {
            Iterator<Long> aelteste = gesendet.iterator();
            aelteste.next();
            aelteste.remove();
        }
        return true;
    }

    /**
     * Die Zeilen einer Antwort - paketweit fuer die Probe. Modelltext NUR als Wert; die
     * festen Zustaende als feste Saetze (Entwurf 5).
     */
    List<Component> zeilen(Kifrage frage, boolean istMitglied) {
        List<Component> zeilen = new ArrayList<>();
        boolean modelltext = false;
        switch (frage.zustand()) {
            case BEANTWORTET -> {
                String rein = KiNutzlast.saeubere(frage.antwort());
                if (rein.isEmpty()) {
                    zeilen.addAll(bau(KiSatz.FEST_STOERUNG, Einsatz.keine()));
                } else {
                    zeilen.addAll(bau(KiSatz.ANTWORT, Einsatz.von("text", rein)));
                    modelltext = true;
                }
            }
            case FREMD -> zeilen.addAll(bau(KiSatz.FEST_FREMD, Einsatz.keine()));
            case ABGELEHNT -> zeilen.addAll(bau(KiSatz.FEST_ABGELEHNT, Einsatz.keine()));
            case TAGESGRENZE -> zeilen.addAll(bau(KiSatz.TAGESGRENZE,
                    Einsatz.von("grenze", werte.get().grenze(istMitglied))));
            case ALLE_GRENZE -> zeilen.addAll(bau(KiSatz.FEST_ALLE_GRENZE, Einsatz.keine()));
            case PAUSE -> zeilen.addAll(bau(KiSatz.FEST_PAUSE, Einsatz.keine()));
            case GESCHLOSSEN -> zeilen.addAll(bau(KiSatz.GESCHLOSSEN, Einsatz.keine()));
            case ZU_LANG -> zeilen.addAll(bau(KiSatz.FEST_ZU_LANG, Einsatz.keine()));
            case STOERUNG -> zeilen.addAll(bau(KiSatz.FEST_STOERUNG, Einsatz.keine()));
            case OFFEN, VERFALLEN -> {
                return List.of();
            }
            default -> {
                return List.of();
            }
        }
        if (!frage.seite().isEmpty() && KiNutzlast.SEITE.matcher(frage.seite()).matches()) {
            String adresse = wikiSeite(wikiAdresse.get(), frage.seite());
            zeilen.addAll(mitKlick(bau(KiSatz.WIKI, Einsatz.von("seite", frage.seite())),
                    ClickEvent.openUrl(adresse), HilfeSatz.KLICK_OEFFNEN));
        }
        if (modelltext) {
            zeilen.addAll(bau(KiSatz.FUSS, Einsatz.keine()));
        }
        return List.copyOf(zeilen);
    }

    // --- Start und Aufraeumen ------------------------------------------------------------

    /**
     * Beim Start, VOR dem ersten Befehl: jede offene Frage verfaellt (10.2). Im Hauptfaden
     * mit Absicht - liefe es nebenher, koennte eine neue Frage aus den ersten Sekunden mit
     * verfallen.
     */
    void beimStart() {
        Kifrageablage a = ablage;
        if (a == null) {
            return;
        }
        try {
            int anzahl = a.verfalleOffene();
            if (anzahl > 0) {
                protokoll.info("Auskunft: " + anzahl + " offene Frage(n) aus dem letzten Lauf"
                        + " verfallen - ihre Antwort wird nicht mehr angenommen.");
            }
        } catch (RuntimeException fehler) {
            stoerung("Offene Fragen beim Start nicht verfallen", fehler);
        }
    }

    /**
     * Der Aufraeumlauf (stuendlich, aus dem Hauptfaden gerufen, gearbeitet im Hintergrund):
     * nicht zugestellte Antworten nach {@code zustellung-stunden} verfallen, Fragen nach
     * 30 Tagen werden geloescht. Auch bei {@code an: false} - abschalten heisst nicht, Altes
     * zu behalten.
     */
    void takt() {
        Kifrageablage a = ablage;
        if (a == null) {
            return;
        }
        Instant jetzt = uhr.get();
        int stunden = werte.get().zustellungStunden();
        Instant frist = jetzt.minus(Duration.ofHours(stunden));
        Instant alt = jetzt.minus(AUFBEWAHRUNG);
        faeden.hintergrund(() -> raeumeAuf(a, frist, alt, stunden));
    }

    private void raeumeAuf(Kifrageablage a, Instant frist, Instant alt, int stunden) {
        try {
            int verfallen = a.verfalleUnzugestellt(frist);
            int weg = 0;
            for (int lauf = 0; lauf < 20; lauf++) {
                int happen = a.raeumeAuf(alt, HAPPEN);
                weg += happen;
                if (happen < HAPPEN) {
                    break;
                }
            }
            if (verfallen > 0 || weg > 0) {
                protokoll.info("Auskunft: " + verfallen + " Antwort(en) nach " + stunden
                        + " h ohne Zustellung verfallen, " + weg + " Frage(n) nach 30 Tagen"
                        + " geloescht.");
            }
        } catch (RuntimeException fehler) {
            stoerung("Aufraeumlauf nicht gelaufen - der naechste versucht es wieder", fehler);
        }
    }

    // --- Adressen ------------------------------------------------------------------------

    /**
     * Die Adresse einer Wiki-Seite - nur aus einem Namen der Form {@code [a-z0-9-]{1,64}}
     * (10.3), sonst ein Wurf. Dieselbe Regel wie {@link Hilfewerte#seite}: eine Adresse
     * entsteht aus der eingestellten Wiki-Adresse und einem Schluessel, nie aus freiem Text.
     */
    static String wikiSeite(String wikiAdresse, String seite) {
        if (seite == null || !KiNutzlast.SEITE.matcher(seite).matches()) {
            throw new IllegalArgumentException("Kein Wiki-Name");
        }
        return ohneSchraegstrich(wikiAdresse) + "/" + seite;
    }

    /**
     * Die Datenschutzerklaerung des Spielservers - auf derselben Spielerseite wie das Wiki:
     * Endet die Wiki-Adresse auf {@code /wiki}, steht sie daneben, sonst unter dem Ursprung
     * der Adresse. Einen eigenen Schluessel dafuer sieht 10.5 nicht vor.
     */
    static String datenschutzAdresse(String wikiAdresse) {
        String basis = ohneSchraegstrich(wikiAdresse);
        if (basis.endsWith("/wiki")) {
            return basis.substring(0, basis.length() - "/wiki".length()) + DATENSCHUTZ_PFAD;
        }
        try {
            URI ort = URI.create(basis);
            if (ort.getScheme() != null && ort.getRawAuthority() != null) {
                return ort.getScheme() + "://" + ort.getRawAuthority() + DATENSCHUTZ_PFAD;
            }
        } catch (IllegalArgumentException unbrauchbar) {
            // Faellt unten auf die ausgelieferte Adresse zurueck.
        }
        return datenschutzAdresse(Hilfewerte.VORGABE_ADRESSE);
    }

    private static String ohneSchraegstrich(String adresse) {
        String rein = adresse == null ? Hilfewerte.VORGABE_ADRESSE : adresse.strip();
        while (rein.endsWith("/") && rein.length() > "https://".length()) {
            rein = rein.substring(0, rein.length() - 1);
        }
        return rein;
    }

    // --- Bauen und Senden ----------------------------------------------------------------

    /** Ob die Auskunft Fragen annimmt: Schalter an UND eine Datenbank da. */
    boolean offen() {
        return ablage != null && werte.get().an();
    }

    private Abklingzeit abklingzeit(Kiwerte w) {
        if (abklingzeit == null || abklingzeitSekunden != w.abklingzeitSekunden()) {
            abklingzeit = new Abklingzeit(Duration.ofSeconds(w.abklingzeitSekunden()));
            abklingzeitSekunden = w.abklingzeitSekunden();
        }
        return abklingzeit;
    }

    private List<Component> bau(Satz satz, Einsatz einsatz) {
        return sprache.bau(satz, 1L, einsatz);
    }

    /** Klick UND Hover setzt das Programm (Muster HilfeBefehle.mitKlick). */
    private List<Component> mitKlick(List<Component> zeilen, ClickEvent<?> klick, Satz hover) {
        Component hinweis = Component.join(JoinConfiguration.newlines(),
                bau(hover, Einsatz.keine()));
        List<Component> mit = new ArrayList<>();
        for (Component zeile : zeilen) {
            mit.add(zeile.clickEvent(klick).hoverEvent(HoverEvent.showText(hinweis)));
        }
        return mit;
    }

    private void sendeAn(UUID wer, Satz satz, Einsatz einsatz) {
        Player da = anwesende.da(wer);
        if (da != null) {
            sende(da, bau(satz, einsatz));
        }
    }

    /** Eine Zeile an die Konsole - Klartext ohne Farbe, wie Mitgliedskonsole. */
    private static void sende(Audience konsole, String zeile) {
        sende(konsole, List.of(Component.text(zeile)));
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Audience an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }

    private void stoerung(String was, RuntimeException fehler) {
        // Nur Klasse und Meldung der Ausnahme - eine SQL-Meldung nennt keine Werte, die hier
        // gebunden wurden (PreparedStatement), und der Text der Frage steht nie darin.
        protokoll.warning("Auskunft: " + was + " (" + fehler.getClass().getSimpleName()
                + ").");
    }
}
