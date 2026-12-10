package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Das Stadtfest [09.12.2026, E17, J3, wirtschaft.md D3] - in der EIGENEN Freistadt am
 * Festplatz, bezahlt aus der STADTKASSE.
 *
 * <p>Riegel beim Buchen in der Reihenfolge von {@code Freistadtbuch.hebeAb}: Stadt, Besitz,
 * Schalter, Paket, Steuerschuld der Stadt, Angebot, Abstand (serverweit), Stand. Im
 * {@link Zug} werden Abstand und Stand FRISCH gefragt, dann Zeile und Abbuchung - ein
 * doppelter Klick trifft den Abstand und bucht einmal. {@link Zug.Ungewiss} heisst
 * "vielleicht gebucht": Die Antwort traegt das frisch gelesene Fest, wenn es da ist.
 *
 * <p>Absage nur im Zustand geplant und bis {@code absage-bis-minuten} vor Beginn; der
 * Zustand wechselt nur mit {@code AND zustand = geplant}, so erstattet eine doppelte Absage
 * einmal.
 */
public final class Festbuch {

    public enum Bescheid {
        /** Nur der Preis - fuer die Ja-Seite, nichts gebucht. */
        ANGEBOT,
        GEBUCHT,
        ABGESAGT,
        /** {@code stadtfest.an} ist aus. */
        AUS,
        KEINE_STADT,
        FREMDE_STADT,
        UNBEKANNTES_PAKET,
        /** Der Preis hat sich seit der Ja-Seite geaendert - nichts gebucht. */
        NEUES_ANGEBOT,
        STEUERSCHULD,
        /** Ein anderes Fest liegt zu nah - serverweit. */
        ABSTAND,
        ZU_WENIG,
        /** Kein offenes Fest dieser Stadt mit dieser Nummer. */
        KEIN_FEST,
        /** Die Absagefrist ist vorbei - nichts erstattet, das Fest bleibt. */
        ZU_SPAET,
        /** Ob es ankam, ist unklar - "vielleicht gebucht". */
        UNGEWISS,
        GESTOERT,
        /** Die Stadt hat schon ein offenes Fest (geplant oder laeuft) [E18, Pruefer 17]. */
        SCHON_GEPLANT,
        /** Der Beginn liegt weiter voraus als {@code vorlauf-stunden} [E18, Pruefer 17]. */
        ZU_WEIT,
        /**
         * Der Beginn liegt naeher als der Mindestvorlauf des Pakets
         * ({@code pakete.<p>.mindest-vorlauf-stunden}) [E23] - nichts gebucht.
         */
        ZU_FRUEH
    }

    /**
     * So lange darf eine Ja-Seite offen stehen, ohne dass der Mindestvorlauf scheitert [E23]:
     * Die Ja-Seite schreibt den Beginn absolut (E20), der Klick kommt spaeter - ohne Kulanz
     * waere der Knopf "in 24 Std." bei 24 Std. Mindestvorlauf nie buchbar.
     */
    public static final Duration KULANZ = Duration.ofMinutes(15);

    /**
     * @param preis      der Preis des Pakets (beim Absagen der gezahlte)
     * @param erstattung was bei einer Absage zurueckging
     * @param fest       das Fest, wenn bekannt
     * @param naechstes  beim Abstand: das Fest, das im Weg steht
     */
    public record Antwort(Bescheid bescheid, long preis, long erstattung,
                          Optional<Festablage.Fest> fest, Optional<Festablage.Fest> naechstes) {

        static Antwort nur(Bescheid b) {
            return new Antwort(b, 0L, 0L, Optional.empty(), Optional.empty());
        }

        static Antwort preis(Bescheid b, long preis) {
            return new Antwort(b, preis, 0L, Optional.empty(), Optional.empty());
        }
    }

    /** Ein Wechsel im Takt: begonnen ({@code true}) oder zu Ende. */
    public record Wechsel(Festablage.Fest fest, boolean begonnen) {
    }

    private final Festablage ablage;
    private final Supplier<Festwerte> werte;
    private final Stadtkasse stadtkasse;
    private final Zug zug;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Nach jeder sicheren Buchung (GEBUCHT) mit dem Fest [E23] - ab Werk nichts. */
    private volatile Consumer<Festablage.Fest> nachBuchung = fest -> { };

    /** Nach jeder sicheren Absage (ABGESAGT) mit dem Fest vor der Absage [E24] - ab Werk nichts. */
    private volatile Consumer<Festablage.Fest> nachAbsage = fest -> { };

    /**
     * Je GEPLANTES Fest, das {@link #beendeStadt} im Zug absagte [E26] - ab Werk nichts. Laeuft
     * IM Zug: nur merken, nie senden; das Senden kommt einen Tick spaeter (Festende).
     */
    private volatile Consumer<Festablage.Fest> beimStadtende = fest -> { };

    public Festbuch(Festablage ablage, Supplier<Festwerte> werte, Stadtkasse stadtkasse,
                    Zug zug) {
        if (ablage == null || werte == null || stadtkasse == null || zug == null) {
            throw new IllegalArgumentException("Das Festbuch braucht Ablage, Werte,"
                    + " Stadtkasse und Zug");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.stadtkasse = stadtkasse;
        this.zug = zug;
    }

    /** Die echte Sperre hereingeben - einmal beim Start. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /**
     * Was nach jeder sicheren Buchung geschieht [E23] - die Ansage an alle. Nur bei GEBUCHT,
     * nie bei UNGEWISS und nie im Takt (ein Neustart wiederholt nichts); ein Fehler darin
     * kippt die Buchung nicht.
     */
    public void gibNachBuchung(Consumer<Festablage.Fest> haken) {
        this.nachBuchung = haken == null ? fest -> { } : haken;
    }

    /**
     * Was nach jeder sicheren Absage ueber {@link #sageAb} geschieht [E24] - die Ansage an
     * alle. Nur bei ABGESAGT, nach dem Zug; nie bei UNGEWISS und nie beim Stadtende (das laeuft
     * im Zug des Endes, ein Haken kaeme vor dem Festschreiben - dafuer gibt es
     * {@link #gibBeimStadtende}). Ein Fehler darin kippt die Absage nicht.
     */
    public void gibNachAbsage(Consumer<Festablage.Fest> haken) {
        this.nachAbsage = haken == null ? fest -> { } : haken;
    }

    /**
     * Was {@link #beendeStadt} je abgesagtem GEPLANTEM Fest tut [E26, Nutzer] - IM Zug des
     * Endes, also nur merken (das Fest vor der Absage); gesendet wird erst nach dem Zug, und
     * nur, wenn das Fest dann frisch gelesen wirklich abgesagt ist. Ein Fehler darin kippt das
     * Stadtende nicht.
     */
    public void gibBeimStadtende(Consumer<Festablage.Fest> haken) {
        this.beimStadtende = haken == null ? fest -> { } : haken;
    }

    /** Ein Fest frisch aus der Ablage [E26] - fuer die Nachlese nach dem Stadtende. */
    public Optional<Festablage.Fest> lies(long id) {
        return ablage.lies(id);
    }

    public Festwerte werte() {
        return werte.get();
    }

    /**
     * Die Kontonummer der Stadt als Schluessel der Festzeile [Merge 17] - dieselbe Spalte und
     * derselbe Riegel wie in der Stadtkasse; gebucht wird nur ueber das Feld stadtkasse, das
     * die Manager-Tafel der Stadtgruende liest.
     */
    private static UUID kontoDer(Parzelle stadt) {
        if (!stadt.istFreistadt()) {
            throw new IllegalArgumentException("Nur eine Freistadt hat eine Stadtkasse: "
                    + stadt.id());
        }
        return stadt.kasse();
    }

    /** Alle offenen (geplanten oder laufenden) Feste, nach Beginn - fuer den Kalender [E24]. */
    public List<Festablage.Fest> offene() {
        return List.copyOf(ablage.offene());
    }

    /** Das naechste offene (geplante oder laufende) Fest dieser Stadt. */
    public Optional<Festablage.Fest> naechstes(Parzelle stadt) {
        if (stadt == null) {
            return Optional.empty();
        }
        UUID kasse = kontoDer(stadt);
        return ablage.offene().stream().filter(f -> f.kasse().equals(kasse)).findFirst();
    }

    /** Der Preis fuer die Ja-Seite - dieselben Riegel wie {@link #buche}, nichts gebucht. */
    public Antwort biete(Parzelle stadt, UUID spieler, String paket, Instant beginn,
                         Instant jetzt) {
        return buche(stadt, spieler, paket, null, 0, 0, 0, beginn, -1L, jetzt, false);
    }

    /**
     * Bucht ein Fest am Festplatz {@code welt/x/y/z} ab {@code beginn} (frueher als
     * {@code jetzt} heisst sofort).
     *
     * @param angebot der Preis der Ja-Seite; negativ heisst: ohne Vergleich
     */
    public Antwort buche(Parzelle stadt, UUID spieler, String paket, String welt, int x,
                         int y, int z, Instant beginn, long angebot, Instant jetzt) {
        return buche(stadt, spieler, paket, welt, x, y, z, beginn, angebot, jetzt, true);
    }

    private Antwort buche(Parzelle stadt, UUID spieler, String paket, String welt, int x,
                          int y, int z, Instant beginnWunsch, long angebot, Instant jetzt,
                          boolean wirklich) {
        if (stadt == null) {
            return Antwort.nur(Bescheid.KEINE_STADT);
        }
        if (spieler == null || !stadt.gehoert(spieler)) {
            return Antwort.nur(Bescheid.FREMDE_STADT);
        }
        Festwerte w = werte.get();
        if (!w.an()) {
            return Antwort.nur(Bescheid.AUS);
        }
        Festwerte.Paket p = paket == null ? null : w.pakete().get(paket);
        if (p == null) {
            return Antwort.nur(Bescheid.UNBEKANNTES_PAKET);
        }
        long preis = p.preis();
        // Auf Millisekunden wie die Spalte DATETIME(3) - sonst findet das Nachlesen nach einem
        // ungewissen Zug das Fest nie (Instant.now() traegt Nanosekunden).
        Instant beginn = (beginnWunsch == null || beginnWunsch.isBefore(jetzt) ? jetzt
                : beginnWunsch).truncatedTo(ChronoUnit.MILLIS);
        Instant ende = beginn.plus(Duration.ofMinutes(p.minuten()));
        // [E18, Pruefer 17] Kein Fest beliebig weit voraus - sonst sperrt eine Stadt mit
        // Absage und Nachbuchen den serverweiten Abstand dauerhaft.
        if (w.vorlaufStunden() > 0
                && beginn.isAfter(jetzt.plus(Duration.ofHours(w.vorlaufStunden())))) {
            return Antwort.preis(Bescheid.ZU_WEIT, preis);
        }
        // [E23] Mindestvorlauf je Paket: Wer gross feiert, kuendigt es an. Gegen das auf
        // Millisekunden gekuerzte jetzt, und nur bei mindest > 0 - sonst traefe es "sofort".
        Instant fruehestens = jetzt.truncatedTo(ChronoUnit.MILLIS)
                .plus(Duration.ofHours(p.mindestVorlaufStunden())).minus(KULANZ);
        if (p.mindestVorlaufStunden() > 0 && beginn.isBefore(fruehestens)) {
            return Antwort.preis(Bescheid.ZU_FRUEH, preis);
        }
        UUID kasse = kontoDer(stadt);
        try {
            // NACH der Besitzfrage, wie beim Abheben: Ein Fremder erfaehrt nichts von der
            // Schuld der Stadt.
            if (steuersperre.stadtGesperrt(stadt)) {
                return Antwort.preis(Bescheid.STEUERSCHULD, preis);
            }
            if (angebot >= 0L && angebot != preis) {
                return Antwort.preis(Bescheid.NEUES_ANGEBOT, preis);
            }
            Optional<Festablage.Fest> imWeg = imWeg(w, beginn, ende);
            if (imWeg.isPresent()) {
                return new Antwort(Bescheid.ABSTAND, preis, 0L, Optional.empty(), imWeg);
            }
            Optional<Festablage.Fest> offen = offenesDer(kasse);
            if (offen.isPresent()) {
                return new Antwort(Bescheid.SCHON_GEPLANT, preis, 0L, Optional.empty(), offen);
            }
            if (stadtkasse.stand(stadt) < preis) {
                return Antwort.preis(Bescheid.ZU_WENIG, preis);
            }
        } catch (RuntimeException fehler) {
            return Antwort.preis(Bescheid.GESTOERT, preis);
        }
        if (!wirklich) {
            return Antwort.preis(Bescheid.ANGEBOT, preis);
        }
        Antwort antwort;
        try {
            antwort = zug.fuehreAus(() -> {
                // Im Zug FRISCH: ein zweiter Klick oder ein anderes Fest dazwischen gilt.
                Optional<Festablage.Fest> frisch = imWeg(werte.get(), beginn, ende);
                if (frisch.isPresent()) {
                    return new Antwort(Bescheid.ABSTAND, preis, 0L, Optional.empty(), frisch);
                }
                Optional<Festablage.Fest> offenFrisch = offenesDer(kasse);
                if (offenFrisch.isPresent()) {
                    return new Antwort(Bescheid.SCHON_GEPLANT, preis, 0L, Optional.empty(),
                            offenFrisch);
                }
                if (stadtkasse.stand(stadt) < preis) {
                    return Antwort.preis(Bescheid.ZU_WENIG, preis);
                }
                long id = ablage.lege(kasse, stadt.name(), paket, preis, welt, x, y, z,
                        beginn, ende);
                if (preis > 0L
                        && !stadtkasse.abbuchen(stadt, preis, Buchungsgrund.STADTKASSE_FEST)) {
                    // Wirft, damit der Zug die Zeile zuruecknimmt.
                    throw new IllegalStateException("Stadtfest nicht gedeckt trotz Pruefung: "
                            + kasse);
                }
                return new Antwort(Bescheid.GEBUCHT, preis, 0L, ablage.lies(id),
                        Optional.empty());
            });
        } catch (Zug.Ungewiss ungewiss) {
            return new Antwort(Bescheid.UNGEWISS, preis, 0L, frischGebucht(kasse, beginn),
                    Optional.empty());
        } catch (RuntimeException | LinkageError fehler) {
            return Antwort.preis(Bescheid.GESTOERT, preis);
        }
        if (antwort.bescheid() == Bescheid.GEBUCHT && antwort.fest().isPresent()) {
            try {
                nachBuchung.accept(antwort.fest().get());
            } catch (RuntimeException fehler) {
                // Die Ansage darf die Buchung nie kippen - gebucht und bezahlt ist es.
            }
        }
        return antwort;
    }

    /** Ein nicht abgesagtes Fest, das naeher als der Abstand liegt - serverweit. */
    private Optional<Festablage.Fest> imWeg(Festwerte w, Instant beginn, Instant ende) {
        Duration abstand = Duration.ofMinutes(w.abstandMinuten());
        List<Festablage.Fest> nah = ablage.imFenster(beginn.minus(abstand), ende.plus(abstand));
        return nah.isEmpty() ? Optional.empty() : Optional.of(nah.get(0));
    }

    /** Das offene (geplante oder laufende) Fest dieser Kasse - hoechstens eines [E18]. */
    private Optional<Festablage.Fest> offenesDer(UUID kasse) {
        return ablage.offene().stream().filter(f -> f.kasse().equals(kasse)).findFirst();
    }

    /** Nach einem ungewissen Zug: das Fest dieser Kasse mit diesem Beginn, frisch gelesen. */
    private Optional<Festablage.Fest> frischGebucht(UUID kasse, Instant beginn) {
        try {
            return ablage.imFenster(beginn, beginn.plusMillis(1L)).stream()
                    .filter(f -> f.kasse().equals(kasse) && f.beginn().equals(beginn))
                    .findFirst();
        } catch (RuntimeException lesen) {
            return Optional.empty();
        }
    }

    /**
     * Sagt das Fest {@code id} dieser Stadt ab - nur geplant und bis
     * {@code absage-bis-minuten} vor Beginn; {@code erstattung-prozent} zurueck in die Kasse.
     */
    public Antwort sageAb(Parzelle stadt, UUID spieler, long id, Instant jetzt) {
        if (stadt == null) {
            return Antwort.nur(Bescheid.KEINE_STADT);
        }
        if (spieler == null || !stadt.gehoert(spieler)) {
            return Antwort.nur(Bescheid.FREMDE_STADT);
        }
        UUID kasse = kontoDer(stadt);
        Optional<Festablage.Fest> gelesen;
        try {
            gelesen = ablage.lies(id);
        } catch (RuntimeException fehler) {
            return Antwort.nur(Bescheid.GESTOERT);
        }
        if (gelesen.isEmpty() || !gelesen.get().kasse().equals(kasse)
                || !Festablage.GEPLANT.equals(gelesen.get().zustand())) {
            return Antwort.nur(Bescheid.KEIN_FEST);
        }
        Festablage.Fest fest = gelesen.get();
        Festwerte w = werte.get();
        Instant frist = fest.beginn().minus(Duration.ofMinutes(w.absageBisMinuten()));
        if (jetzt.isAfter(frist)) {
            return new Antwort(Bescheid.ZU_SPAET, fest.preis(), 0L, gelesen, Optional.empty());
        }
        long erstattung = w.erstattung(fest.preis());
        Antwort antwort;
        try {
            antwort = zug.fuehreAus(() -> {
                if (!sageAbImZug(stadt, fest, erstattung)) {
                    return new Antwort(Bescheid.KEIN_FEST, fest.preis(), 0L, ablage.lies(id),
                            Optional.empty());
                }
                return new Antwort(Bescheid.ABGESAGT, fest.preis(), erstattung, ablage.lies(id),
                        Optional.empty());
            });
        } catch (Zug.Ungewiss ungewiss) {
            Optional<Festablage.Fest> frisch;
            try {
                frisch = ablage.lies(id);
            } catch (RuntimeException lesen) {
                frisch = Optional.empty();
            }
            return new Antwort(Bescheid.UNGEWISS, fest.preis(), erstattung, frisch,
                    Optional.empty());
        } catch (RuntimeException | LinkageError fehler) {
            return new Antwort(Bescheid.GESTOERT, fest.preis(), 0L, gelesen, Optional.empty());
        }
        if (antwort.bescheid() == Bescheid.ABGESAGT) {
            try {
                nachAbsage.accept(fest);
            } catch (RuntimeException fehler) {
                // Die Ansage darf die Absage nie kippen - abgesagt und erstattet ist es.
            }
        }
        return antwort;
    }

    /**
     * DIE EINE Absage mit Erstattung [E19] - fuer {@link #sageAb} und {@link #beendeStadt}:
     * geplant -> abgesagt nur mit dem alten Zustand in der Bedingung, dann die Erstattung in
     * die Stadtkasse. Nur in einem laufenden {@link Zug} rufen.
     *
     * @return ob der Wechsel wirkte - nein heisst: schon abgesagt oder begonnen, nichts erstattet
     */
    private boolean sageAbImZug(Parzelle stadt, Festablage.Fest fest, long erstattung) {
        if (!ablage.setzeZustand(fest.id(), Festablage.GEPLANT, Festablage.ABGESAGT)) {
            return false;
        }
        if (erstattung > 0L) {
            stadtkasse.einzahlen(stadt, erstattung, Buchungsgrund.STADTKASSE_FEST_ZURUECK);
        }
        return true;
    }

    /**
     * Was {@link #beendeStadt} jetzt erstatten wuerde [09.12.2026, E20, Pruefer 19] - nur
     * lesend, fuer die Rueckfrage zum Aufgeben und Raeumen: dieselbe Rechnung ueber die
     * GEPLANTEN Feste der Kasse; laufende erstatten nichts.
     */
    public long erstattungBeimEnde(Parzelle stadt) {
        long summe = 0L;
        for (Endfest f : festeBeimEnde(stadt)) {
            summe += f.erstattung();
        }
        return summe;
    }

    /**
     * Ein geplantes Fest, das das Stadtende absagen wuerde [09.12.2026, E22] - fuer die
     * Rueckfrage: Paket, Beginn und was zurueck in die Stadtkasse ginge (0 heisst: nichts).
     */
    public record Endfest(String paket, Instant beginn, long erstattung) {
    }

    /**
     * Die GEPLANTEN Feste der Kasse, die {@link #beendeStadt} jetzt absagen wuerde
     * [09.12.2026, E22] - nur lesend, nach Beginn; laufende erstatten nichts und fehlen.
     * Dieselbe Rechnung wie {@link #erstattungBeimEnde}, die nur summiert.
     */
    public List<Endfest> festeBeimEnde(Parzelle stadt) {
        UUID kasse = kontoDer(stadt);
        Festwerte w = werte.get();
        List<Endfest> feste = new ArrayList<>();
        for (Festablage.Fest f : ablage.offene()) {
            if (f.kasse().equals(kasse) && Festablage.GEPLANT.equals(f.zustand())) {
                feste.add(new Endfest(f.paket(), f.beginn(), w.erstattung(f.preis())));
            }
        }
        return List.copyOf(feste);
    }

    /**
     * Die Stadt endet (Aufgeben, Raeumung, Verfall) [09.12.2026, E19, Gutachten 10]: alle
     * offenen Feste ihrer Kasse sind weg - geplante abgesagt und erstattet wie bei
     * {@link #sageAb}, aber OHNE Absagefrist; laufende vorbei, ohne Erstattung und ohne
     * Ansage im Takt. [E26] Jedes abgesagte geplante Fest geht an {@link #gibBeimStadtende}.
     *
     * <p>Laeuft IM Zug des Stadtendes (Haken in {@code Freistadtbuch}) und oeffnet darum
     * KEINEN eigenen - ein geschachtelter Zug wirft. Faengt nichts: Wirft die Ablage, geht
     * das ganze Stadtende zurueck (ein Ausgang). Jeder Wechsel nennt den alten Zustand, so
     * erstattet ein doppeltes Ende einmal.
     *
     * @return was zusammen in die Stadtkasse zurueckging
     */
    public long beendeStadt(Parzelle stadt) {
        UUID kasse = kontoDer(stadt);
        Festwerte w = werte.get();
        long erstattet = 0L;
        for (Festablage.Fest f : ablage.offene()) {
            if (!f.kasse().equals(kasse)) {
                continue;
            }
            if (Festablage.GEPLANT.equals(f.zustand())) {
                long erstattung = w.erstattung(f.preis());
                if (sageAbImZug(stadt, f, erstattung)) {
                    erstattet += erstattung;
                    // [E26] Nur merken - wirft der Merker, endet die Stadt trotzdem.
                    try {
                        beimStadtende.accept(f);
                    } catch (RuntimeException fehler) {
                        // Die Ansage darf das Stadtende nie kippen.
                    }
                }
            } else if (Festablage.LAEUFT.equals(f.zustand())) {
                ablage.setzeZustand(f.id(), Festablage.LAEUFT, Festablage.VORBEI);
            }
        }
        return erstattet;
    }

    /**
     * Ein Schritt des Spielzeittakts: geplant -> laeuft bei Beginn, laeuft -> vorbei bei
     * Ende. Jeder Wechsel nur mit dem alten Zustand in der Bedingung - so kommt jede Ansage
     * genau einmal, auch nach einem Neustart. Ein Fest, dessen Ende schon vorbei war, ehe es
     * begonnen hatte (Server aus), endet still.
     */
    public List<Wechsel> takt(Instant jetzt) {
        List<Wechsel> wechsel = new ArrayList<>();
        for (Festablage.Fest f : ablage.offene()) {
            boolean beendet = !f.ende().isAfter(jetzt);
            if (Festablage.GEPLANT.equals(f.zustand()) && !f.beginn().isAfter(jetzt)) {
                if (beendet) {
                    ablage.setzeZustand(f.id(), Festablage.GEPLANT, Festablage.VORBEI);
                } else if (ablage.setzeZustand(f.id(), Festablage.GEPLANT,
                        Festablage.LAEUFT)) {
                    wechsel.add(new Wechsel(f, true));
                }
            } else if (Festablage.LAEUFT.equals(f.zustand()) && beendet
                    && ablage.setzeZustand(f.id(), Festablage.LAEUFT, Festablage.VORBEI)) {
                wechsel.add(new Wechsel(f, false));
            }
        }
        return List.copyOf(wechsel);
    }

    /** Ob in der Stadt mit dieser Kasse gerade ein Fest laeuft (Zustand UND Uhr). */
    public boolean laeuftIn(UUID kasse, Instant jetzt) {
        if (kasse == null) {
            return false;
        }
        for (Festablage.Fest f : ablage.offene()) {
            if (f.kasse().equals(kasse) && Festablage.LAEUFT.equals(f.zustand())
                    && f.ende().isAfter(jetzt)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Die gerade laufenden Feste je Kasse (Zustand UND Uhr, wie {@link #laeuftIn}) - EIN Lesen
     * fuer alle Spieler, fuer die Festleiste im Takt [09.12.2026, E21].
     */
    public Map<UUID, Festablage.Fest> laufende(Instant jetzt) {
        Map<UUID, Festablage.Fest> laufende = new HashMap<>();
        for (Festablage.Fest f : ablage.offene()) {
            if (Festablage.LAEUFT.equals(f.zustand()) && f.ende().isAfter(jetzt)) {
                laufende.putIfAbsent(f.kasse(), f);
            }
        }
        return Map.copyOf(laufende);
    }
}
