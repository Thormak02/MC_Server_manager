package de.freimarken.paper;

import de.freimarken.kern.Abholablage;
import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Ladenverzeichnis;
import de.freimarken.kern.Mietablage;
import de.freimarken.kern.Mietregel;
import de.freimarken.kern.Mietvertrag;
import de.freimarken.kern.Mietwerte;
import de.freimarken.kern.Steuersperre;
import de.freimarken.kern.Tagesgrenze;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Zug;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Die Ladenmiete - die eine Stelle, die mietet, verlaengert und kuendigt.
 *
 * <p>Kein Bukkit, derselbe Schnitt wie bei {@link Tagesbonus} und {@link Spielzeitbuch}:
 * Was ohne Server pruefbar ist, soll es auch sein. Das Spiel liefert nur eine UUID und
 * einen Namen herein.
 *
 * <p><b>Das Buchungsbuch ist der Beleg dafuer, dass die Lizenz bezahlt ist.</b> Dieselbe
 * Entscheidung wie beim Tagesbonus und aus demselben Grund: Es gibt keine Spalte "hat
 * Lizenz" und keinen zweiten Ort. Gefragt wird {@link Kasse#summeSeit} mit
 * {@link Buchungsgrund#LADEN_LIZENZ} seit Anbeginn. Eine eigene Spalte waere eine zweite
 * Wahrheit, die nach dem ersten Absturz von der ersten abweicht - und dann zahlt ein
 * Spieler 50.000 Mark ein zweites Mal.
 *
 * <p>Geld und Vertrag sind beim Mieten und beim Kuendigen je ein {@link Zug}.
 *
 * <p><b>Nichts hiervon wirft nach aussen.</b> Jede Tat antwortet mit einem Bescheid, auch
 * wenn die Datenbank schweigt. Ein Wurf aus einem Befehl waere fuer den Spieler eine rote
 * Zeile ohne Sinn.
 */
final class Mietbuch {

    /**
     * Was aus einer Tat geworden ist.
     *
     * <p>EINE Aufzaehlung fuer alle drei Taten, wie bei {@code Besitzbuch.Bescheid}: Die
     * Absagen {@link #KEIN_LADEN} und {@link #GESTOERT} treffen mehrere Taten, und zwei
     * Aufzaehlungen mit demselben Wort darin liefen auseinander. Jede Tat gibt nur ihre
     * eigene Teilmenge zurueck; welche, steht an ihrer Methode.
     */
    enum Bescheid {
        /** Gemietet. */
        GEMIETET,
        /** Verlaengert. */
        VERLAENGERT,
        /** Ordentlich gekuendigt - die Kaution geht zurueck. */
        GEKUENDIGT,
        /** Diesen Stand gibt es nicht; der Name stand nicht in der {@code config.yml}. */
        KEINE_EINHEIT,
        /** Der Stand ist vermietet - an jemand anderen. */
        SCHON_VERMIETET,
        /** Der Spieler hat schon einen Laden (Plan 7.1: einer je Spieler). */
        SCHON_EIN_LADEN,
        /** Der Spieler hat keinen Laden - nichts zu verlaengern, nichts zu kuendigen. */
        KEIN_LADEN,
        /** Noch zu frueh: Es ist mehr als eine Mietdauer uebrig. */
        NOCH_ZU_FRUEH,
        /** Das Guthaben reicht nicht fuer Kaution und Lizenz. */
        ZU_WENIG_GELD,
        /** Steuerschuld sperrt Mieten [F3] und Verlaengern [F4] beim Bund (08.12.2026). */
        STEUERSCHULD,
        /** Die Datenbank hat geschwiegen. Steht im Protokoll. */
        GESTOERT
    }

    /**
     * Das Ergebnis von {@link #mieten}.
     *
     * @param vertrag  bei {@link Bescheid#GEMIETET} der neue, bei
     *                 {@link Bescheid#SCHON_EIN_LADEN} der VORHANDENE - damit die Absage
     *                 sagen kann, welcher Laden dem Spieler schon gehoert. Sonst
     *                 {@code null}
     * @param kosten   was die Tat gekostet hat; bei {@link Bescheid#ZU_WENIG_GELD}, was
     *                 sie gekostet HAETTE
     * @param lizenz   ob die Lizenz in {@code kosten} steckt, also ob dies der erste
     *                 Laden dieses Spielers ueberhaupt war
     * @param guthaben was der Spieler hatte, als gefragt wurde
     */
    record Abschluss(Bescheid bescheid, Mietvertrag vertrag, long kosten, boolean lizenz,
                     long guthaben) {
    }

    /**
     * Das Ergebnis von {@link #verlaengern}.
     *
     * @param vertrag  bei {@link Bescheid#VERLAENGERT} der verlaengerte, bei
     *                 {@link Bescheid#NOCH_ZU_FRUEH} der unveraenderte. Sonst {@code null}
     * @param restTage wie viele Tage der Vertrag in {@code vertrag} noch gilt - nach der
     *                 Verlaengerung, beziehungsweise vor der abgelehnten
     */
    record Verlaengerung(Bescheid bescheid, Mietvertrag vertrag, long restTage) {
    }

    /**
     * Das Ergebnis von {@link #kuendigen}.
     *
     * @param einheit        welcher Laden gekuendigt wurde, oder {@code null}
     * @param kautionZurueck was zurueckgegeben wurde - die HINTERLEGTE Kaution aus der
     *                       Vertragszeile und nicht die aus der {@code config.yml}
     */
    record Kuendigung(Bescheid bescheid, String einheit, long kautionZurueck,
                      String stehendeShops) {

        /** Ohne stehende Shops - jede Kuendigung ausser der an Shops gescheiterten. */
        Kuendigung(Bescheid bescheid, String einheit, long kautionZurueck) {
            this(bescheid, einheit, kautionZurueck, "");
        }
    }

    private final Wirtschaftsstand wirtschaft;
    private final Ladenverzeichnis verzeichnis;
    private final Mietablage ablage;

    /**
     * Dieselbe Naht wie beim taeglichen Lauf, denn es ist dieselbe Truhe.
     *
     * <p>Eine zweite Schnittstelle fuer "in die Ladentruhe sehen" waere ein zweiter Weg
     * zur selben Kiste, und einer von beiden wuerde eines Tages anders mit einer nicht
     * geladenen Welt umgehen.
     */
    private final Mietlauf.Truhe truhe;
    private final Kasse kasse;
    private final Clock uhr;
    private final Zug zug;
    private final Logger protokoll;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt [08.12.2026, F3]. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /**
     * @param wirtschaft  woher Zone und Mietwerte kommen - beim GEBRAUCH gefragt und nicht
     *                    in ein Feld kopiert, damit ein Neuladen sie erreicht
     * @param verzeichnis die Ladeneinheiten aus der {@code config.yml} - beim Start
     *                    gelesen und danach unveraenderlich
     */
    Mietbuch(Wirtschaftsstand wirtschaft, Ladenverzeichnis verzeichnis,
             Mietablage ablage, Kasse kasse, Mietlauf.Truhe truhe, Clock uhr,
             Logger protokoll, Zug zug) {
        this.wirtschaft = wirtschaft;
        this.verzeichnis = verzeichnis;
        this.ablage = ablage;
        this.kasse = kasse;
        this.truhe = truhe;
        this.uhr = uhr;
        this.protokoll = protokoll;
        this.zug = zug;
    }

    /**
     * Leert die Truhe der frisch vermieteten Einheit - das letzte Duplikationsfenster.
     *
     * <p><b>Was hier liegen kann, ist eine KOPIE.</b> Die Raeumung eines abgelaufenen
     * Ladens geht in dieser Reihenfolge: Truhe lesen, Inhalt ins Abholfach legen, Vertrag
     * loeschen, Truhe leeren. Stuerzt der Server zwischen den letzten zwei Schritten ab,
     * ist die Einheit frei und die Ware liegt noch in der Kiste - dieselbe Ware, die
     * schon im Abholfach des Vorgaengers liegt. Ohne diese Zeilen erbte der naechste
     * Mieter sie ein zweites Mal.
     *
     * <p><b>Gelesen wird vorher, und das ist nicht Vorsicht:</b> Eine leere Truhe ist der
     * Normalfall und bekommt keine Zeile. Eine volle bekommt eine Warnung mit Einheit und
     * Zahl - eine Kopie, die so still verschwindet, wie sie entstanden ist, waere ein
     * Vorgang, den niemand nachweisen kann.
     *
     * <p><b>NACH dem Vertrag und in einem eigenen Fang.</b> Der Mieter hat bezahlt; eine
     * Truhe, die sich nicht leeren laesst (Welt nicht geladen, keine Kiste mehr an der
     * Stelle), darf ihm den Laden nicht wieder wegnehmen. Umgekehrt waere das Leeren vor
     * dem Vertrag ein Griff in eine Kiste, die noch keinem gehoert.
     */
    private void leereAlteWare(String einheit) {
        try {
            int stapel = truhe.lese(einheit).size();
            if (stapel < 1) {
                return;
            }
            protokoll.warning("Die Truhe von \"" + einheit + "\" war beim Vermieten"
                    + " nicht leer: " + stapel + " Stapel. Das ist der Rest einer"
                    + " Raeumung, die zwischen Vertrag und Truhe abgebrochen ist - die"
                    + " Ware liegt im Abholfach des Vorgaengers, hier lag eine Kopie."
                    + " Sie ist entfernt worden.");
            truhe.leere(einheit);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Die Truhe von \"" + einheit + "\" liess sich"
                    + " beim Vermieten nicht leeren. Steht noch etwas darin, gehoert es"
                    + " dem Vorgaenger und liegt in dessen Abholfach - von Hand zu"
                    + " leeren, sonst bekommt der neue Mieter eine Kopie.", fehler);
        }
    }

    /** Die heutigen Mietwerte - fuer die Anzeige der Eckstaende in /laden. */
    Mietwerte werte() {
        return wirtschaft.werte().laeden();
    }

    /**
     * Mietet eine Ladeneinheit.
     *
     * <p>Moegliche Bescheide: {@link Bescheid#GEMIETET}, {@link Bescheid#KEINE_EINHEIT},
     * {@link Bescheid#SCHON_EIN_LADEN}, {@link Bescheid#SCHON_VERMIETET},
     * {@link Bescheid#ZU_WENIG_GELD}, {@link Bescheid#GESTOERT}.
     *
     * <p>Die Reihenfolge der Absagen ist die der Kosten: Erst der Nachschlag im
     * Verzeichnis (kein Netz), dann zwei Abfragen, dann das Buchungsbuch, dann das
     * Guthaben.
     */
    Abschluss mieten(UUID wer, String name) {
        if (wer == null || name == null || name.isBlank()) {
            return new Abschluss(Bescheid.KEINE_EINHEIT, null, 0L, false, 0L);
        }
        // NUR getrimmt und NICHT kleingeschrieben - und selbst das trim ist gemessen
        // wirkungslos. Zweimal am 08.11.2026 eingespritzt, zweimal blieb alles gruen:
        // Jede Stelle dahinter normiert selbst. Ladenverzeichnis.mitNamen ist
        // nachsichtig, Mietvertrag normiert im Pruefteil, SpeicherMiete und MariaMiete
        // bilden ihren Schluessel selbst. Ein toLowerCase hier waere eine vierte
        // Wahrheit.
        //
        // Warum das trim trotzdem dasteht: Es bestimmt, was im PROTOKOLL erscheint, wenn
        // ein Abschluss scheitert. Was der SPIELER in der Absage liest, ist ohnehin sein
        // getippter Text - den gibt Miettext aus und nicht dieser Wert.
        String einheit = name.trim();
        if (verzeichnis.mitNamen(einheit) == null) {
            return new Abschluss(Bescheid.KEINE_EINHEIT, null, 0L, false, 0L);
        }
        Mietwerte werte = wirtschaft.werte().laeden();
        try {
            Mietvertrag schon = ablage.fuerMieter(wer);
            if (schon != null) {
                // Der vorhandene Vertrag wandert mit: Die Absage soll sagen, WELCHER
                // Laden ihm schon gehoert - sonst sucht er ihn.
                return new Abschluss(Bescheid.SCHON_EIN_LADEN, schon, 0L, false,
                        kasse.guthaben(wer));
            }
            if (ablage.fuerEinheit(einheit) != null) {
                return new Abschluss(Bescheid.SCHON_VERMIETET, null, 0L, false,
                        kasse.guthaben(wer));
            }
            // Das Buchungsbuch ist der Beleg - siehe den Kopf der Klasse.
            //
            // Gefragt wird auf GLEICH NULL und nicht auf ein Vorzeichen: Eine AUSGABE
            // steht im Buch negativ (SpeicherKasse schreibt -betrag), eine EINNAHME
            // positiv. Ein "> 0" waere hier also immer falsch und ein "<= 0" immer wahr -
            // und das Zweite hat in der ersten Probenrunde genau zugeschlagen: Die Lizenz
            // wurde bei jedem zweiten Laden erneut verlangt. "Keine Zeile da" ist die
            // Frage, die gemeint ist, und sie kennt kein Vorzeichen.
            boolean lizenzFaellig = werte.kostetLizenz() && kasse.summeSeit(wer,
                    Instant.EPOCH, Buchungsgrund.LADEN_LIZENZ) == 0L;
            long kosten = werte.abschlusskosten(!lizenzFaellig);
            long guthaben = kasse.guthaben(wer);
            // Miete und Lizenz beim Mieten sind ein Kauf beim Bund [08.12.2026, F3]; die
            // Miete im Lauf (Mietlauf) und das Verlaengern fragen dieselbe Sperre an ihrer
            // eigenen Stelle [F4].
            if (kosten > 0L && steuersperre.bundkaufGesperrt(wer)) {
                return new Abschluss(Bescheid.STEUERSCHULD, null, kosten, lizenzFaellig,
                        guthaben);
            }
            if (guthaben < kosten) {
                return new Abschluss(Bescheid.ZU_WENIG_GELD, null, kosten, lizenzFaellig,
                        guthaben);
            }

            LocalDate heute = heute();
            Mietvertrag vertrag = new Mietvertrag(einheit, wer, heute,
                    Mietregel.laeuftBisAb(heute, werte.dauerTage()),
                    // Eckstand [07.12.2026]: der Satz der EINHEIT beim Abschluss - danach
                    // traegt der Vertrag ihn selbst (Bestandsschutz, auch beim Verlaengern).
                    werte.mieteFuer(einheit), werte.kaution());
            zug.fuehreAus(() -> {
                if (lizenzFaellig) {
                    zahle(wer, werte.lizenz(), Buchungsgrund.LADEN_LIZENZ);
                }
                if (werte.mitKaution()) {
                    zahle(wer, werte.kaution(), Buchungsgrund.LADEN_KAUTION);
                }
                ablage.schreibe(vertrag);
                return vertrag;
            });
            leereAlteWare(einheit);
            return new Abschluss(Bescheid.GEMIETET, vertrag, kosten, lizenzFaellig,
                    kasse.guthaben(wer));
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Mieten von \"" + einheit + "\" fuer " + wer
                    + " ist gescheitert", fehler);
            return new Abschluss(Bescheid.GESTOERT, null, 0L, false, 0L);
        }
    }

    private void zahle(UUID wer, long betrag, Buchungsgrund grund) {
        if (!kasse.abbuchen(wer, betrag, grund)) {
            throw new IllegalStateException("Nicht gedeckt trotz Pruefung: " + grund);
        }
    }

    /**
     * Verlaengert den Laden dieses Spielers.
     *
     * <p>Moegliche Bescheide: {@link Bescheid#VERLAENGERT}, {@link Bescheid#KEIN_LADEN},
     * {@link Bescheid#NOCH_ZU_FRUEH}, {@link Bescheid#STEUERSCHULD}, {@link Bescheid#GESTOERT}.
     *
     * <p>Steuerschuld sperrt auch das Verlaengern [08.12.2026, F4, Nutzer] - es haelt eine
     * laufende Miete am Leben, und die laeuft bei Steuerschuld nicht weiter.
     *
     * <p><b>Das Verlaengern kostet nichts</b>, und das ist kein Versehen: Gezahlt wird
     * TAEGLICH (Plan 7.1), vom Lauf aus Teil C. Die Laufzeit sagt nicht, wofuer bezahlt
     * ist, sondern wann der Vertrag OHNE ZUTUN endet - sie ist der Griff gegen den
     * Spieler, der aufhoert zu spielen und noch Geld auf dem Konto hat. Eine Gebuehr
     * darauf waere eine zweite Miete fuer dieselben Tage.
     *
     * <p>Die vereinbarte Miete UND die hinterlegte Kaution bleiben stehen - der
     * Bestandsschutz aus Plan 1943. Wer den neuen Satz will, kuendigt und mietet neu.
     */
    Verlaengerung verlaengern(UUID wer) {
        if (wer == null) {
            return new Verlaengerung(Bescheid.KEIN_LADEN, null, 0L);
        }
        try {
            Mietvertrag vertrag = ablage.fuerMieter(wer);
            if (vertrag == null) {
                return new Verlaengerung(Bescheid.KEIN_LADEN, null, 0L);
            }
            if (steuersperre.bundkaufGesperrt(wer)) {
                return new Verlaengerung(Bescheid.STEUERSCHULD, null, 0L);
            }
            int dauer = wirtschaft.werte().laeden().dauerTage();
            LocalDate heute = heute();
            if (!Mietregel.darfVerlaengern(vertrag.laeuftBis(), heute, dauer)) {
                return new Verlaengerung(Bescheid.NOCH_ZU_FRUEH, vertrag,
                        Mietregel.restTage(vertrag.laeuftBis(), heute));
            }
            Mietvertrag laenger = vertrag.bis(
                    Mietregel.verlaengert(vertrag.laeuftBis(), heute, dauer));
            ablage.schreibe(laenger);
            return new Verlaengerung(Bescheid.VERLAENGERT, laenger,
                    Mietregel.restTage(laenger.laeuftBis(), heute));
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Verlaengern fuer " + wer + " ist gescheitert",
                    fehler);
            return new Verlaengerung(Bescheid.GESTOERT, null, 0L);
        }
    }

    /**
     * Der Shopabbau der Einheit [Nutzerentscheid 12.12.2026] - einmal beim Start. Ohne
     * ihn bleiben Shops nach dem Mietende stehen; die Tafel ShopabbauTafelTest haelt den
     * Aufruf im Plugin.
     */
    private volatile Ladenshops ladenshops;

    /** Den Shopabbau hereingeben - einmal beim Start. */
    void gibLadenshops(Ladenshops shops) {
        this.ladenshops = shops;
    }

    /**
     * Das Abholfach fuer die Ladentruhe bei der Kuendigung [I42 Nacharbeit, Altstand
     * Teil C] - einmal beim Start. Ohne es bleibt die Truhe, wo sie ist (Stand davor).
     */
    private volatile Abholablage fach;

    /** Das Abholfach hereingeben - einmal beim Start. */
    void gibAbholfach(Abholablage fach) {
        this.fach = fach;
    }

    /**
     * Kuendigt den Laden dieses Spielers - die ORDENTLICHE Rueckgabe.
     *
     * <p>Moegliche Bescheide: {@link Bescheid#GEKUENDIGT}, {@link Bescheid#KEIN_LADEN},
     * {@link Bescheid#GESTOERT}.
     *
     * <p>Zurueck geht die Kaution aus der VERTRAGSZEILE und nicht die aus der
     * {@code config.yml}: Wer mit 5.000 gemietet hat, bekommt 5.000, auch wenn in der
     * Datei inzwischen 9.000 steht. Und beim Raeumen wegen Zahlungsausfall (Teil C) faellt
     * diese Gutschrift ausdruecklich NICHT - das ist der ganze Zweck der Kaution.
     *
     * <p>Der INHALT der Ladentruhe geht ins Abholfach des Mieters [I42 Nacharbeit], wie
     * beim Mietende im Lauf - sofern das Fach hereingegeben ist ({@link #gibAbholfach}).
     * Die Kistenshops in der Einheit werden vorher abgebaut, ihr Inhalt geht an den
     * jeweiligen Shopbesitzer ({@link Ladenshops}).
     */
    Kuendigung kuendigen(UUID wer) {
        if (wer == null) {
            return new Kuendigung(Bescheid.KEIN_LADEN, null, 0L);
        }
        Mietvertrag vertrag;
        try {
            vertrag = ablage.fuerMieter(wer);
            if (vertrag == null) {
                return new Kuendigung(Bescheid.KEIN_LADEN, null, 0L);
            }
            Mietvertrag alter = vertrag;
            // Die Kistenshops der Einheit gehen VOR dem Vertrag [12.12.2026] - siehe
            // Ladenshops.
            // Bleibt ein Shop stehen, bleibt der Vertrag [Prueferbefund I42].
            Ladenshops shops = ladenshops;
            if (shops != null && !shops.raeume(alter.einheit())) {
                // WELCHE und WO [B43]: leer, wenn die Shops nicht lesbar sind - dann
                // bleibt die allgemeine Stoerungsmeldung.
                return new Kuendigung(Bescheid.GESTOERT, alter.einheit(), 0L,
                        Ladenshops.orte(shops.stehend(alter.einheit())));
            }
            // Die LADENTRUHE geht ins Fach [I42 Nacharbeit], wie beim Mietende im Lauf:
            // nach den Shops (eine Shopkiste als Truhe ist dann schon leer), Fach und
            // Vertrag in EINEM Zug, geleert erst danach - so geht der Inhalt genau einmal.
            Abholablage insFach = fach;
            List<Abholgut> inhalt = insFach != null ? truhe.lese(alter.einheit()) : List.of();
            String herkunft = "Laden " + alter.einheit();
            zug.fuehreAus(() -> {
                if (!inhalt.isEmpty()) {
                    insFach.lege(wer, herkunft, uhr.instant(), inhalt);
                }
                ablage.loesche(alter.einheit());
                if (alter.mitKaution()) {
                    kasse.gutschreiben(wer, alter.kaution(),
                            Buchungsgrund.LADEN_KAUTION_ZURUECK);
                }
                return alter;
            });
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Kuendigen fuer " + wer + " ist gescheitert",
                    fehler);
            return new Kuendigung(Bescheid.GESTOERT, null, 0L);
        }
        if (fach != null) {
            truhe.leere(vertrag.einheit());
        }
        return new Kuendigung(Bescheid.GEKUENDIGT, vertrag.einheit(),
                vertrag.mitKaution() ? vertrag.kaution() : 0L);
    }

    /** Der Schreibweg fuer die Umbenennung [J7] - mit Riegel auf Mieter und alten Namen. */
    boolean umbenenne(String einheit, UUID mieter, String alt, String neu) {
        return ablage.umbenennen(einheit, mieter, alt, neu);
    }

    /** Der Vertrag dieses Spielers, oder {@code null} - fuer die Liste und die Auskunft. */
    Mietvertrag vertragVon(UUID wer) {
        if (wer == null) {
            return null;
        }
        try {
            return ablage.fuerMieter(wer);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Mietvertrag von " + wer + " nicht lesbar",
                    fehler);
            return null;
        }
    }

    /** Wie viele Tage dieser Vertrag noch gilt - gerechnet in der eingestellten Zone. */
    long restTage(Mietvertrag vertrag) {
        return Mietregel.restTage(vertrag.laeuftBis(), heute());
    }

    private LocalDate heute() {
        return Tagesgrenze.tagVon(uhr.instant(), wirtschaft.werte().zeit().zone());
    }
}
