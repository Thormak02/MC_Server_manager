package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Kauf, Anlegen und Ablegen der Kosmetik im Muenzhaus (Plan 15 Zeile 18a) - ohne Bukkit,
 * ohne Text, ohne Protokoll.
 *
 * <p><b>Ein eigener Kaufablauf neben {@link Muenzhaus#kaufe}</b>, und die Reihenfolge ist
 * dort die umgekehrte: Gegenstaende werden erst bezahlt und dann geliefert, und wenn die
 * Lieferung scheitert, wird erstattet. Hier wird ERST GEGRIFFEN und DANN GEZAHLT. Der Griff
 * ist {@link Kosmetikablage#erwirb}, und der Primaerschluessel dahinter ist der eine Riegel
 * gegen einen Doppelkauf - auch wenn zwei Server dieselbe Datenbank benutzen. Wer zuerst
 * zahlte, braeuchte fuer einen gescheiterten Griff einen Erstattungsweg, und der koennte
 * selbst scheitern.
 *
 * <p><b>Es gibt keinen Erstattungsweg, und im Zweifel verliert der Server.</b> Scheitert
 * die Abbuchung nach dem Griff mit einem Wurf, bleibt die Ware beim Spieler
 * ({@link Bescheid#ZAHLUNG_UNGEWISS}); sagt die Kasse "zu wenig" und laesst sich der Griff
 * dann nicht zuruecknehmen, ebenso ({@link Bescheid#OHNE_ZAHLUNG}). Beides nennt der Befehl
 * mit Spieler, Posten, Preis und Fehlertyp im Protokoll - den Fehler dazu traegt der
 * {@link Entscheid}.
 *
 * <p><b>Gebaut aus dem Muenzhaus</b> und mit dessen Goldkasse und dessen Messung. Eine
 * zweite Goldkasse oder eine zweite Messung kann es dadurch nicht geben, und
 * {@code muenzhaus.an} gilt fuer den ganzen Verkauf: Ist das Muenzhaus zu, ist auch die
 * Kosmetik nicht zu kaufen. Anlegen und Ablegen gehen trotzdem - was gekauft ist, gehoert
 * dem Spieler.
 *
 * <p><b>Wer Traeger und wer Zahler ist</b>, steht an einer Stelle
 * ({@link #traegerFuer}): Spielerkosmetik traegt der Spieler, Stadtkosmetik die Kasse der
 * Freistadt, in der er steht. Gezahlt wird immer aus seiner Goldmark, und die Bedingung
 * wird an IHM gemessen. Kaufen und anlegen darf Stadtkosmetik nur der Eigentuemer der
 * Stadt; ein Mitbauer zaehlt nicht.
 *
 * <p><b>Jede Aenderung meldet sich</b> ueber {@link Kosmetikwandel} - nach jedem Weg, auf
 * dem die Ablage danach anders dasteht als vorher. Ein Wurf aus der Meldung aendert den
 * Bescheid nicht mehr.
 *
 * <p><b>Ein Name wird nie zweimal bezahlt.</b> Besitzt der Traeger den Postennamen schon,
 * ist das {@link Bescheid#SCHON_IM_BESITZ} - oder, liegt er nur unter einer FRUEHEREN Art,
 * {@link Bescheid#ALTE_ART}. Das ist der Fall, in dem der Betreiber die Art eines
 * verkauften Postens geaendert hat: Der alte Besitz liegt unter der alten Art, und der
 * Griff, der Traeger, Art UND Posten fragt, sagte zum selben Namen noch einmal ja. Anlegen
 * und Ablegen fragen dagegen weiter Art UND Posten - angelegt wird nur, was unter der
 * heutigen Art besessen wird. Darum ist es ein eigener Bescheid: Er bietet kein "anlegen"
 * an, das gleich danach "nicht gekauft" saehe. Wechselt die Art zwischen Spieler und
 * Stadt, liegt der alte Besitz bei einem ANDEREN Traeger - dann zaehlt, was der ZAHLER
 * selbst unter einer Art der anderen Seite bezahlt hat ({@link Kosmetikablage#bezahltVon}),
 * und es ist ebenfalls {@link Bescheid#ALTE_ART} [37d]. Nur die andere SEITE: Derselbe
 * Banner fuer seine zweite Stadt ist ein neuer Kauf.
 *
 * <p><b>Was wirft und was nicht:</b> Vor dem Griff wird wie im Muenzhaus nur eine
 * {@code RuntimeException} gefangen und mit {@link Bescheid#GESTOERT} beantwortet - dann ist
 * nichts gebucht. Wirft der Griff SELBST, ist ungewiss, ob er ankam: Eine Datenbank kann die
 * Zeile festgeschrieben haben, bevor die Antwort verloren ging. Im Zweifel besitzt der
 * Traeger dann ohne Zahlung, und das ist die Richtung, in der der Server verliert. NACH dem
 * Griff wird auch ein {@code LinkageError} gefangen, wie in der Gutscheinregel: Dort gehoert
 * die Ware schon dem Traeger, und ein Fehler, der aus dem Haus fiele, liesse den Spieler
 * "nichts passiert" lesen, waehrend er besitzt.
 */
public final class Kosmetikhaus {

    /** Was aus einem Versuch wird. */
    public enum Bescheid {

        /** Das Muenzhaus ist zu - es wird nichts verkauft. Gekauftes bleibt sichtbar. */
        AUS,

        /** Grundsteuerschuld - Kosmetik ist ein Kauf beim Bund [08.12.2026]. Nichts erworben. */
        STEUERSCHULD,

        /** Diesen Posten kennt die Kosmetik nicht. */
        UNBEKANNT,

        /**
         * Diesen Posten gibt es NUR ALS BELOHNUNG - etwa fuer ein Fundstueck [05.12.2026].
         * Er wird nicht verkauft, auch nicht an den, der ihn schon hat. Nichts ist
         * geschehen, nichts gebucht; anlegen geht fuer einen Besitzer wie immer.
         */
        NUR_BELOHNUNG,

        /**
         * Diesen Posten gibt es nur in bestimmten Monaten, und heute ist keiner davon
         * [08.12.2026, E9 Saisonkosmetik]. Der Monat zaehlt in der Zone des Servers
         * ({@code wirtschaft.zeit.zone}), wie beim Bankfach. Nichts ist geschehen, nichts
         * gebucht, die Kasse nicht gefragt; wer ihn besitzt, legt ihn weiter an.
         */
        AUSSER_SAISON,

        /** Stadtkosmetik, aber der Spieler steht in keiner Freistadt. */
        KEINE_STADT,

        /** Stadtkosmetik in einer Stadt, die ihm nicht gehoert - auch nicht als Mitbauer. */
        FREMDE_STADT,

        /** Stadtkosmetik in einer verfallenen Stadt - erst, wenn sie wieder wach ist. */
        STADT_VERFALLEN,

        /**
         * Stadtschmuck, den es erst ab einer hoeheren Ausbaustufe gibt [07.12.2026, C1
         * Vorteil b]. Ablegen geht immer; nichts gebucht.
         */
        STUFE_ZU_NIEDRIG,

        /**
         * Stadtkosmetik, aber gerade zeigt keine Karte die Freistaedte - sie waere
         * nirgends zu sehen [R3, K7-Fund 4, Entscheidung; R4].
         *
         * <p>Kein BlueMap, eines mit anderer Schnittstelle, BlueMap noch beim Laden oder
         * ohne Karte der Freistaedte, oder {@code muenzhaus.kosmetik.karte.an: false}:
         * Goldmark fuer Schmuck, den niemand sieht, nimmt das Haus nicht.
         * Nur KAUFEN ist gesperrt - Anlegen und Ablegen von schon Gekauftem kosten nichts
         * und gehen weiter. Nichts ist geschehen, nichts gebucht, die Kasse nicht gefragt.
         */
        OHNE_KARTE,

        /**
         * Der Traeger besitzt diesen Posten schon, unter seiner heutigen Art - er laesst
         * sich anlegen. Nichts ist geschehen, nichts gebucht.
         */
        SCHON_IM_BESITZ,

        /**
         * Der Traeger besitzt diesen NAMEN nur unter einer FRUEHEREN Art [R2, R1-G2] - oder
         * der Zahler hat ihn unter einer Art der ANDEREN Seite (Spieler/Stadt) bezahlt
         * [37d].
         *
         * <p>Der Betreiber hat die Art eines verkauften Postens geaendert. Bezahlt wird
         * der Name nicht noch einmal (im Zweifel verliert der Server), anlegen laesst er
         * sich unter der heutigen Art aber auch nicht - der Besitz liegt unter Art UND
         * Name. Ein eigener Bescheid und nicht {@link #SCHON_IM_BESITZ}: Jener bietet
         * "anlegen" an, und das fuehrte hier in {@link #NICHT_IM_BESITZ}. Nichts ist
         * geschehen, nichts gebucht; helfen kann nur das Team.
         */
        ALTE_ART,

        /** Eine Bedingung fehlt dem ZAHLER - welche, steht im Entscheid. */
        BEDINGUNG_FEHLT,

        /** Nicht genug Goldmark. Nichts ist geschehen. */
        ZU_WENIG_GOLDMARK,

        /**
         * Alles stimmt - es fehlt nur die Bestaetigung. Die Antwort von {@link #pruefe};
         * aus {@link #kaufe} kommt dieser Bescheid nie.
         */
        BEREIT,

        /** Gekauft, bezahlt und angelegt. */
        GEKAUFT,

        /** Gekauft und bezahlt - nur das Anlegen ging nicht. Es gehoert dem Traeger. */
        GEKAUFT_NICHT_ANGELEGT,

        /**
         * Gegriffen, aber die Abbuchung hat geworfen - ob sie ankam, weiss niemand.
         *
         * <p>Die Ware bleibt beim Traeger: Ein Rueckweg waere ein zweiter Schreibzug, der
         * selbst scheitern kann, und dazwischen liegt womoeglich eine Buchung, die doch
         * angekommen ist. Das Team sieht es nach.
         */
        ZAHLUNG_UNGEWISS,

        /**
         * Die Kasse sagte "zu wenig", und der Griff liess sich nicht zuruecknehmen.
         *
         * <p>Gebucht ist NICHTS, die Ware bleibt trotzdem beim Traeger - der Server
         * verliert und nicht der Spieler.
         */
        OHNE_ZAHLUNG,

        /**
         * Ablage, Kasse oder Messung haben geschwiegen - gebucht ist NICHTS.
         *
         * <p>Kam der Bescheid aus einem werfenden Griff beim Kauf, ist ungewiss, ob der
         * Posten angelegt wurde (siehe {@link Kosmetikablage#erwirb}); im Zweifel besitzt
         * ihn der Traeger ohne Zahlung. Ein Satz dazu darf darum nicht "nichts geschehen"
         * versprechen.
         */
        GESTOERT,

        /** Der Posten ist jetzt angelegt. */
        ANGELEGT,

        /** Der Posten ist abgelegt und gehoert dem Traeger weiter. */
        ABGELEGT,

        /** Der Traeger besitzt den Posten nicht - angelegt wird nur Gekauftes. */
        NICHT_IM_BESITZ,

        /**
         * Der Posten traegt {@code nur-mitglied}, und der Spieler hat gerade keine Stufe
         * [09.12.2026, C11] - nicht angelegt; der Besitz bleibt. Seit C12 auch beim Kauf:
         * nichts gegriffen, nichts gebucht.
         */
        NUR_MITGLIED,

        /** Der Posten ist gerade nicht angelegt - abgelegt wird nur, was GENAU so traegt. */
        NICHT_ANGELEGT
    }

    /**
     * Das Ergebnis eines Versuchs.
     *
     * @param bescheid was daraus wurde
     * @param posten   welcher Posten gemeint war, falls es ihn gibt
     * @param preis    was er kostet, in Goldmark
     * @param stand    der Goldmarkstand des Zahlers - nach einem Kauf der DANACH, sonst der
     *                 unveraenderte; 0, wo er nicht gelesen wurde
     * @param fehlend  welche Bedingungen dem Zahler fehlen; leer, wenn keine fehlt
     * @param stadt    die Freistadt, der der Posten gehoeren soll - nur bei Stadtkosmetik
     * @param stoerung was geworfen hat, damit der Befehl den Fehlertyp ins Protokoll
     *                 schreiben kann; leer, wenn nichts warf
     */
    public record Entscheid(Bescheid bescheid, Optional<Kosmetikposten> posten, long preis,
                            long stand, List<Rangregel.Bedingungsstand> fehlend,
                            Optional<Parzelle> stadt, Optional<Throwable> stoerung) {

        public Entscheid {
            fehlend = List.copyOf(fehlend);
        }

        /** Eine Absage ohne Posten und ohne Zahlen. */
        static Entscheid nein(Bescheid bescheid) {
            return new Entscheid(bescheid, Optional.empty(), 0L, 0L, List.of(),
                    Optional.empty(), Optional.empty());
        }
    }

    /**
     * Eine Zeile der Kosmetiktafel - der Posten und wie er aus Sicht DIESES Spielers steht.
     *
     * @param posten    der Posten selbst
     * @param besessen  ob sein Traeger diesen Namen besitzt - unter irgendeiner Art, wie
     *                  die Rueckfrage vor dem Kauf es sieht -, oder ob der Spieler ihn unter
     *                  einer Art der anderen Seite bezahlt hat [37d]. Dann wird er nicht
     *                  noch einmal verkauft
     * @param anlegbar  ob sein Traeger ihn unter der HEUTIGEN Art besitzt - nur dann laesst
     *                  er sich anlegen [R2]. Besessen, aber nicht anlegbar, ist ein Kauf aus
     *                  einem frueheren Angebot ({@link Bescheid#ALTE_ART})
     * @param angelegt  ob sein Traeger ihn gerade angelegt hat
     * @param erfuellt  ob der Spieler alle Bedingungen erfuellt
     * @param bezahlbar ob sein Goldmarkstand reicht
     * @param ortsabsage was einem Stadtposten AM STANDORT entgegensteht [K7] - keine
     *                   Stadt, eine fremde oder eine verfallene; leer bei Spielerposten
     *                   und in der eigenen, wachen Stadt. DIESELBE Frage wie vor jedem
     *                   Kauf und Anlegen, damit die Tafel nichts anbietet, was die
     *                   Rueckfrage gleich abweist
     * @param ohneKarte  ob ein Stadtposten hier nicht zu kaufen ist, weil keine Karte
     *                   angemeldet ist [R3, K7-Fund 4] - DIESELBE Frage wie vor jedem Kauf
     *                   ({@link Bescheid#OHNE_KARTE}). Bei Spielerposten immer false.
     *                   Anlegen geht trotzdem, darum zeigt die Tafel Gekauftes weiter so
     * @param wiederAb   leer, wenn der Posten HEUTE verkauft wird (das ganze Jahr oder in
     *                   seinem Monat); sonst der Monat (1 bis 12), ab dem es ihn wieder
     *                   gibt [08.12.2026, E9] - DIESELBE Frage wie vor jedem Kauf
     *                   ({@link Bescheid#AUSSER_SAISON}). Gekauftes zeigt die Tafel
     *                   trotzdem als gekauft, denn anlegen geht das ganze Jahr
     */
    public record Zeile(Kosmetikposten posten, boolean besessen, boolean anlegbar,
                        boolean angelegt, boolean erfuellt, boolean bezahlbar,
                        Optional<Bescheid> ortsabsage, boolean ohneKarte,
                        OptionalInt wiederAb) {

        public Zeile {
            if (wiederAb == null) {
                throw new IllegalArgumentException("Heute kaufbar ist OptionalInt.empty(),"
                        + " null nicht");
            }
        }

        /** Eine Zeile ohne Ortsabsage - ein Spielerposten oder die eigene, wache Stadt. */
        public Zeile(Kosmetikposten posten, boolean besessen, boolean anlegbar,
                     boolean angelegt, boolean erfuellt, boolean bezahlbar) {
            this(posten, besessen, anlegbar, angelegt, erfuellt, bezahlbar,
                    Optional.empty(), false);
        }

        /** Eine Zeile auf einem Server mit Karte - so, wie sie vor R3 gebaut wurde. */
        public Zeile(Kosmetikposten posten, boolean besessen, boolean anlegbar,
                     boolean angelegt, boolean erfuellt, boolean bezahlbar,
                     Optional<Bescheid> ortsabsage) {
            this(posten, besessen, anlegbar, angelegt, erfuellt, bezahlbar, ortsabsage,
                    false);
        }

        /** Eine Zeile fuer einen Posten, der heute verkauft wird - so, wie vor E9. */
        public Zeile(Kosmetikposten posten, boolean besessen, boolean anlegbar,
                     boolean angelegt, boolean erfuellt, boolean bezahlbar,
                     Optional<Bescheid> ortsabsage, boolean ohneKarte) {
            this(posten, besessen, anlegbar, angelegt, erfuellt, bezahlbar, ortsabsage,
                    ohneKarte, OptionalInt.empty());
        }

        /** Ob der Posten heute verkauft wird - nach seinen Monaten. */
        public boolean jetztKaufbar() {
            return wiederAb.isEmpty();
        }
    }

    /**
     * Die Kosmetiktafel - Stand und alle Posten in einem Blick.
     *
     * @param stand  der Goldmarkstand des Spielers
     * @param zeilen je Posten eine Zeile, in der Reihenfolge der Datei - ein Posten nur als
     *               Belohnung nur, wenn sein Traeger ihn besitzt
     * @param stadt  die Freistadt, deren Schmuck in den Stadtzeilen steht: die, in der er
     *               steht, und nur, wenn sie ihm gehoert. Sonst leer, und die Stadtzeilen
     *               sagen weder besessen noch angelegt
     */
    public record Kosmetiktafel(long stand, List<Zeile> zeilen, Optional<Parzelle> stadt) {

        public Kosmetiktafel {
            zeilen = List.copyOf(zeilen);
        }
    }

    private final Muenzhaus haus;
    private final Kosmetikablage ablage;
    private final Kosmetikwandel wandel;
    private final Supplier<Instant> uhr;
    private final BooleanSupplier karte;
    private final Supplier<ZoneId> zone;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start [08.12.2026, Gesamtgutachten E3]. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /**
     * @param haus   das Muenzhaus - seine Werte, seine Goldkasse, seine Messung
     * @param ablage wo der Besitz und die Auswahl liegen
     * @param wandel wer von jeder Aenderung erfaehrt; {@link Kosmetikwandel#NICHTS}, wenn
     *               niemand
     * @param uhr    woher der Zeitpunkt eines Kaufs kommt - die Ablage hat keine eigene Uhr
     * @param karte  ob gerade eine Karte die Freistaedte zeigt, auf der Stadtschmuck
     *               erscheint - beim GEBRAUCH gefragt, denn BlueMap kommt und geht mit
     *               seinem eigenen Start [R3, K7-Fund 4], und der Schalter
     *               {@code karte.an} wechselt mit dem Neuladen [R4]. Ein Pflichtparameter
     *               und kein Setzer: Ein vergessener Setzer liesse stumm weiter verkaufen
     * @param zone   in welcher Zone der MONAT eines Kaufs zaehlt [08.12.2026, E9] -
     *               dieselbe Quelle wie beim Bankfach ({@code wirtschaft.zeit.zone}), beim
     *               Gebrauch gefragt. Ein Pflichtparameter aus demselben Grund wie die Karte
     */
    public Kosmetikhaus(Muenzhaus haus, Kosmetikablage ablage, Kosmetikwandel wandel,
                        Supplier<ZoneId> zone, Supplier<Instant> uhr, BooleanSupplier karte) {
        if (haus == null || ablage == null || wandel == null || zone == null || uhr == null
                || karte == null) {
            throw new IllegalArgumentException("Das Kosmetikhaus braucht Muenzhaus, Ablage,"
                    + " Meldung, Zone, Uhr und die Frage nach der Karte");
        }
        this.haus = haus;
        this.ablage = ablage;
        this.wandel = wandel;
        this.zone = zone;
        this.uhr = uhr;
        this.karte = karte;
    }

    /**
     * Ein Kosmetikhaus, dessen Monat in UTC zaehlt - fuer Proben, die keine Saison pruefen.
     * Das Plugin baut mit der Zone (GrenzeBahnATest 31ka haelt es).
     */
    public Kosmetikhaus(Muenzhaus haus, Kosmetikablage ablage, Kosmetikwandel wandel,
                        Supplier<Instant> uhr, BooleanSupplier karte) {
        this(haus, ablage, wandel, () -> ZoneOffset.UTC, uhr, karte);
    }

    /** Ob eine Art Stadtschmuck fuer diese Stadt schon zu haben ist - die Ausbaustufe. */
    @FunctionalInterface
    public interface Stufenregel {
        boolean erlaubt(Parzelle stadt, Kosmetikart art);

        /** Ohne Ausbau: jeder Schmuck auf jeder Stufe. */
        Stufenregel IMMER = (stadt, art) -> true;
    }

    private volatile Stufenregel stufenregel = Stufenregel.IMMER;

    /** Wer gerade eine Mitgliedsstufe hat [C11] - ohne Quelle niemand (geschlossen). */
    private volatile Predicate<UUID> mitglied = wer -> false;

    /**
     * Welche TITEL-Posten ein Teamrollen-Wort tragen [K44] - nach Postenname. Ein solcher
     * Titel ist fuer Spieler UNBEKANNT: nicht in der Tafel, nicht kaufbar, nicht
     * anlegbar. Ohne Quelle ist nichts gesperrt; der Plugin-Aufbau reicht
     * {@link Titelsperre} herein.
     */
    private volatile Predicate<String> titelGesperrt = schluessel -> false;

    /** Siehe {@link #titelGesperrt}. */
    public void gibTitelsperre(Predicate<String> frage) {
        if (frage == null) {
            throw new IllegalArgumentException("Ohne Frage heisst: kein Titel gesperrt");
        }
        this.titelGesperrt = frage;
    }

    /** Ob dieser Posten ein gesperrter Titel ist [K44]. */
    private boolean gesperrt(Kosmetikposten posten) {
        return posten.art() == Kosmetikart.TITEL && titelGesperrt.test(posten.schluessel());
    }

    /** Der Posten, wie ein SPIELER ihn sieht - ein gesperrter Titel fehlt [K44]. */
    private static Optional<Kosmetikposten> ohneSperre(Optional<Kosmetikposten> gefunden,
                                                       Kosmetikhaus haus) {
        return gefunden.filter(posten -> !haus.gesperrt(posten));
    }

    /**
     * Die Mitgliedsfrage hereingeben - einmal beim Start [09.12.2026, C11]. Ohne sie legt
     * niemand einen Posten mit {@code nur-mitglied} an.
     */
    public void gibMitgliedschaft(Predicate<UUID> frage) {
        if (frage == null) {
            throw new IllegalArgumentException("Ohne Frage heisst: niemand ist Mitglied");
        }
        this.mitglied = frage;
    }

    /** Der Stadtausbau - gesetzt, sobald er gebaut ist (er entsteht nach dem Haus). */
    public void gibStufenregel(Stufenregel regel) {
        if (regel == null) {
            throw new IllegalArgumentException("Ohne Regel heisst Stufenregel.IMMER");
        }
        this.stufenregel = regel;
    }

    /**
     * Wie viele weitere Heimatpunkte dieser Spieler im Muenzhaus besitzt [12.12.2026, I44] -
     * DIE Stelle, die {@code Heimatbuch.plaetze} fragt.
     *
     * <p>Gezaehlt wird BESITZ (nicht die Auswahl) unter der Art
     * {@link Kosmetikart#HEIMATPLATZ}, und nur Posten, die heute so in der Datei stehen:
     * Ein gestrichener Posten ruht wie jede andere unbrauchbare Kosmetik. Eine stoerende
     * Ablage zaehlt null - dann ruhen die Plaetze, statt den Heimweg zu werfen.
     *
     * <p>Ein Posten mit {@code nur-mitglied} zaehlt nur, solange der Spieler eine Stufe hat
     * [I44-Behebung] - dieselbe Frage wie bei {@code trage}; ohne Stufe ruht sein Platz
     * (Entscheidung 07.12.: Plaetze ueber der Grenze ruhen nach Mitgliedsverlust). Eine
     * stoerende Mitgliedsfrage zaehlt wie "keine Stufe".
     */
    public int heimatplaetze(UUID spieler) {
        if (spieler == null) {
            return 0;
        }
        List<Kosmetikstueck> besitz;
        try {
            besitz = ablage.besitz(spieler);
        } catch (RuntimeException fehler) {
            return 0;
        }
        int zahl = 0;
        Boolean mitStufe = null;
        for (Kosmetikstueck stueck : besitz) {
            if (stueck.art() != Kosmetikart.HEIMATPLATZ) {
                continue;
            }
            Optional<Kosmetikposten> posten = haus.werte().kosmetik().posten(stueck.posten())
                    .filter(p -> p.art() == Kosmetikart.HEIMATPLATZ);
            if (posten.isEmpty()) {
                continue;
            }
            if (posten.get().nurMitglied()) {
                if (mitStufe == null) {
                    mitStufe = hatStufe(spieler);
                }
                if (!mitStufe) {
                    continue;
                }
            }
            zahl++;
        }
        return zahl;
    }

    /** Die Mitgliedsfrage fuer {@link #heimatplaetze} - eine Stoerung heisst: keine Stufe. */
    private boolean hatStufe(UUID spieler) {
        try {
            return mitglied.test(spieler);
        } catch (RuntimeException fehler) {
            return false;
        }
    }

    /**
     * Ob dieser Schluessel ein Kosmetikposten ist - die Weiche im Kaufbefehl.
     *
     * <p>Gefragt bei jedem Gebrauch, damit {@code /freimarken neuladen} die Weiche erreicht.
     */
    public boolean kennt(String posten) {
        return ohneSperre(haus.werte().kosmetik().posten(posten), this).isPresent();
    }

    /**
     * Alles pruefen, nichts tun - die erste Stufe des Kaufs.
     *
     * <p>Die Reihenfolge: Muenzhaus offen, Posten bekannt, Posten verkaeuflich (sonst
     * {@link Bescheid#NUR_BELOHNUNG}), heute verkauft (sonst
     * {@link Bescheid#AUSSER_SAISON}), bei Stadtkosmetik die Karte
     * ({@link Bescheid#OHNE_KARTE}) und die Stadt, dann der BESITZ, dann die Bedingung,
     * dann das Geld. Der Besitz steht vor der
     * Bedingung, wie beim Stadtrecht "schon gekauft" vor "zu wenig": Wer etwas schon
     * besitzt, soll keine Absage zu einer Bedingung lesen. Besitz heisst hier: der NAME,
     * unter welcher Art auch immer - unter der heutigen {@link Bescheid#SCHON_IM_BESITZ},
     * nur unter einer frueheren {@link Bescheid#ALTE_ART}.
     *
     * @param stadtHier die Freistadt, in der der Spieler steht - leer, wenn keine
     */
    public Entscheid pruefe(UUID spieler, String posten, Optional<Parzelle> stadtHier) {
        return vorab(spieler, posten, stadtHier, true);
    }

    /**
     * Einen Posten kaufen - ERST greifen, DANN zahlen, dann anlegen.
     *
     * <p>Bei {@link Bescheid#GEKAUFT} und {@link Bescheid#GEKAUFT_NICHT_ANGELEGT} ist das
     * Geld weg und der Posten da. Bei {@link Bescheid#ZAHLUNG_UNGEWISS} und
     * {@link Bescheid#OHNE_ZAHLUNG} ist der Posten da und das Geld womoeglich nicht. Bei
     * jedem anderen Bescheid ist nichts gebucht und nichts angelegt - mit einer Ausnahme:
     * {@link Bescheid#GESTOERT} aus einem werfenden Griff. Dann ist ungewiss, ob der Posten
     * angelegt wurde, und im Zweifel besitzt der Traeger ihn ohne Zahlung.
     *
     * <p><b>Den Besitz UNTER DIESER ART entscheidet allein der Griff.</b> Eine Lesung davor,
     * die auch diese Art fragte, waere ein zweiter Riegel fuer denselben Fall, und der
     * Zweig "der Griff sagt nein" liesse sich mit keiner Probe mehr erreichen. Gelesen wird
     * vorher nur, ob der NAME schon unter einer ANDEREN Art gehoert - beim Traeger, oder vom
     * Zahler unter einer Art der anderen Seite bezahlt [37d] - das sieht der Griff nicht,
     * denn der Schluessel des Besitzes traegt die Art. Nur in diesem Fall fragt die
     * Lesung auch die heutige Art, und nur fuer den Satz: Liegt der Name unter beiden, ist
     * es {@link Bescheid#SCHON_IM_BESITZ} und nicht {@link Bescheid#ALTE_ART}. Die volle
     * Lesung in {@link #pruefe} ist fuer die Rueckfrage da.
     */
    public Entscheid kaufe(UUID spieler, String schluessel, Optional<Parzelle> stadtHier) {
        Entscheid geprueft = vorab(spieler, schluessel, stadtHier, false);
        if (geprueft.bescheid() != Bescheid.BEREIT) {
            return geprueft;
        }
        Kosmetikposten posten = geprueft.posten().orElseThrow();
        Kosmetikart art = posten.art();
        UUID traeger = traegerFuer(posten, spieler, stadtHier);
        long preis = posten.preis();
        long stand = geprueft.stand();
        try {
            if (preis > 0L && steuersperre.bundkaufGesperrt(spieler)) {
                return entscheid(Bescheid.STEUERSCHULD, posten, stand, stadtHier,
                        Optional.empty());
            }
            if (!ablage.erwirb(new Kosmetikstueck(traeger, art, posten.schluessel(), spieler,
                    preis, uhr.get()))) {
                return entscheid(Bescheid.SCHON_IM_BESITZ, posten, stand, stadtHier,
                        Optional.empty());
            }
        } catch (RuntimeException fehler) {
            return entscheid(Bescheid.GESTOERT, posten, stand, stadtHier,
                    Optional.of(fehler));
        }
        // AB HIER GEHOERT DER POSTEN DEM TRAEGER. Was jetzt schiefgeht, laesst ihn dort.
        if (preis > 0L) {
            boolean bezahlt;
            try {
                bezahlt = haus.gold().abbuchen(spieler, preis, Buchungsgrund.MUENZHAUS_KAUF);
            } catch (RuntimeException | LinkageError fehler) {
                melde(traeger, art);
                return entscheid(Bescheid.ZAHLUNG_UNGEWISS, posten, stand, stadtHier,
                        Optional.of(fehler));
            }
            if (!bezahlt) {
                // Der Stand hat sich zwischen Lesen und Abbuchen geaendert. Der Griff wird
                // zurueckgenommen - das ist keine Erstattung, denn es ist kein Geld
                // geflossen.
                try {
                    ablage.nimmZurueck(traeger, art, posten.schluessel());
                } catch (RuntimeException | LinkageError fehler) {
                    melde(traeger, art);
                    return entscheid(Bescheid.OHNE_ZAHLUNG, posten, stand, stadtHier,
                            Optional.of(fehler));
                }
                // Der FRISCHE Stand [37d]: Der gelesene reichte, mit ihm stuende in der
                // Absage "dir fehlen 0".
                return entscheid(Bescheid.ZU_WENIG_GOLDMARK, posten,
                        Muenzhaus.standNachAbsage(haus.gold(), spieler, stand), stadtHier,
                        Optional.empty());
            }
        }
        long danach = stand - preis;
        boolean angelegt;
        Optional<Throwable> stoerung = Optional.empty();
        try {
            angelegt = ablage.waehle(traeger, art, posten.schluessel());
        } catch (RuntimeException | LinkageError fehler) {
            angelegt = false;
            stoerung = Optional.of(fehler);
        }
        melde(traeger, art);
        return entscheid(angelegt ? Bescheid.GEKAUFT : Bescheid.GEKAUFT_NICHT_ANGELEGT,
                posten, danach, stadtHier, stoerung);
    }

    /**
     * Einen gekauften Posten anlegen - einen anderen derselben Art ersetzt er.
     *
     * <p>Geht auch, wenn das Muenzhaus zu ist: Gekauft ist gekauft. Stadtkosmetik legt nur
     * der Eigentuemer der Stadt an, in der er steht.
     *
     * <p>Sagt die Ablage nein, wird der Besitz einmal gelesen - nur fuer den Satz: Liegt der
     * Name unter einer frueheren Art, ist "nicht gekauft" falsch, und es ist
     * {@link Bescheid#ALTE_ART} [R2].
     */
    public Entscheid trage(UUID spieler, String schluessel, Optional<Parzelle> stadtHier) {
        pruefePflichten(spieler, stadtHier);
        Optional<Kosmetikposten> gesucht =
                ohneSperre(haus.werte().kosmetik().posten(schluessel), this);
        if (gesucht.isEmpty()) {
            return Entscheid.nein(Bescheid.UNBEKANNT);
        }
        Kosmetikposten posten = gesucht.get();
        Optional<Bescheid> ort = ortsabsage(posten, spieler, stadtHier, true);
        if (ort.isPresent()) {
            return entscheid(ort.get(), posten, 0L, stadtHier, Optional.empty());
        }
        // NUR MIT STUFE [C11]: vor der Ablage - ohne Stufe wird nichts gewaehlt.
        if (posten.nurMitglied() && !mitglied.test(spieler)) {
            return entscheid(Bescheid.NUR_MITGLIED, posten, 0L, stadtHier, Optional.empty());
        }
        UUID traeger = traegerFuer(posten, spieler, stadtHier);
        try {
            if (!ablage.waehle(traeger, posten.art(), posten.schluessel())) {
                boolean frueher = Besitzlage.aus(ablage.besitz(traeger),
                        ablage.bezahltVon(spieler), posten).unterAndererArt();
                return entscheid(frueher ? Bescheid.ALTE_ART : Bescheid.NICHT_IM_BESITZ,
                        posten, 0L, stadtHier, Optional.empty());
            }
        } catch (RuntimeException fehler) {
            return entscheid(Bescheid.GESTOERT, posten, 0L, stadtHier, Optional.of(fehler));
        }
        melde(traeger, posten.art());
        return entscheid(Bescheid.ANGELEGT, posten, 0L, stadtHier, Optional.empty());
    }

    /**
     * Einen angelegten Posten ablegen - nur, wenn GENAU dieser angelegt ist.
     *
     * <p>Sonst naehme ein veralteter Befehl einen Titel ab, den der Spieler inzwischen
     * gewechselt hat. Dieselben Vorfragen wie {@link #trage}.
     */
    public Entscheid lege(UUID spieler, String schluessel, Optional<Parzelle> stadtHier) {
        pruefePflichten(spieler, stadtHier);
        Optional<Kosmetikposten> gesucht =
                ohneSperre(haus.werte().kosmetik().posten(schluessel), this);
        if (gesucht.isEmpty()) {
            return Entscheid.nein(Bescheid.UNBEKANNT);
        }
        Kosmetikposten posten = gesucht.get();
        Optional<Bescheid> ort = ortsabsage(posten, spieler, stadtHier, false);
        if (ort.isPresent()) {
            return entscheid(ort.get(), posten, 0L, stadtHier, Optional.empty());
        }
        UUID traeger = traegerFuer(posten, spieler, stadtHier);
        try {
            if (!ablage.legeAb(traeger, posten.art(), posten.schluessel())) {
                return entscheid(Bescheid.NICHT_ANGELEGT, posten, 0L, stadtHier,
                        Optional.empty());
            }
        } catch (RuntimeException fehler) {
            return entscheid(Bescheid.GESTOERT, posten, 0L, stadtHier, Optional.of(fehler));
        }
        melde(traeger, posten.art());
        return entscheid(Bescheid.ABGELEGT, posten, 0L, stadtHier, Optional.empty());
    }

    /**
     * Die Kosmetiktafel fuer diesen Spieler - leer, wenn Ablage, Kasse oder Messung
     * geschwiegen haben.
     *
     * <p>Ein leeres {@link Optional} und keine halbe Tafel, wie {@link Muenzhaus#tafel}.
     * Gelesen wird je Traeger EINMAL der Besitz und EINMAL die Auswahl: fuer den Spieler und,
     * wenn er in seiner eigenen Freistadt steht, fuer deren Kasse. Dazu EINMAL, was der
     * Spieler bezahlt hat ({@link Kosmetikablage#bezahltVon}) - fuer den Artwechsel [37d].
     *
     * <p>Jede Stadtzeile traegt die ORTSABSAGE derselben Regel, die vor jedem Kauf und
     * Anlegen fragt [K7]: Ausserhalb der eigenen Stadt und in einer verfallenen bietet die
     * Tafel nichts an, was die Rueckfrage gleich abweist. Ebenso, ob ohne Karte gekauft
     * wuerde [R3]: dieselbe Frage wie vor jedem Kauf, EINMAL je Tafel gestellt.
     */
    public Optional<Kosmetiktafel> tafel(UUID spieler, Optional<Parzelle> stadtHier) {
        pruefePflichten(spieler, stadtHier);
        try {
            boolean ohneKarte = !karte.getAsBoolean();
            Kosmetikwerte kosmetik = haus.werte().kosmetik();
            long stand = haus.gold().guthaben(spieler);
            Map<Bedingungsart, Long> gemessen = haus.messung().fuer(spieler,
                    kosmetik.gebraucht());
            Optional<Parzelle> eigene = stadtHier.filter(stadt -> stadt.gehoert(spieler));
            LocalDate heute = heute();
            List<Kosmetikstueck> spielerBesitz = ablage.besitz(spieler);
            Map<Kosmetikart, String> spielerAuswahl = ablage.auswahl(spieler);
            // Was ER bezahlt hat, unter jedem Traeger - fuer den Artwechsel [37d].
            List<Kosmetikstueck> bezahlt = ablage.bezahltVon(spieler);
            List<Kosmetikstueck> stadtBesitz = List.of();
            Map<Kosmetikart, String> stadtAuswahl = Map.of();
            if (eigene.isPresent()) {
                stadtBesitz = ablage.besitz(eigene.get().kasse());
                stadtAuswahl = ablage.auswahl(eigene.get().kasse());
            }
            List<Zeile> zeilen = new ArrayList<>();
            for (Kosmetikposten posten : kosmetik.posten()) {
                if (gesperrt(posten)) {
                    continue;
                }
                boolean stadtart = posten.art().traeger() == Kosmetikart.Traeger.STADT;
                List<Kosmetikstueck> besitz = stadtart ? stadtBesitz : spielerBesitz;
                Map<Kosmetikart, String> auswahl = stadtart ? stadtAuswahl : spielerAuswahl;
                Besitzlage lage = Besitzlage.aus(besitz, bezahlt, posten);
                if (posten.nurBelohnung() && !lage.unterDieserArt() && !lage.unterAndererArt()) {
                    // EINE BELOHNUNG ERSCHEINT ERST MIT DEM BESITZ [05.12.2026]: Sonst
                    // stuende sie in der Kaufliste, und die Tafel boete an, was der Kauf
                    // gleich abweist.
                    continue;
                }
                zeilen.add(new Zeile(posten, lage.unterDieserArt() || lage.unterAndererArt(),
                        // [C12] nur-mitglied ohne Stufe: grau - dieselbe Frage wie trage.
                        lage.unterDieserArt()
                                && (!posten.nurMitglied() || mitglied.test(spieler)),
                        posten.schluessel().equals(auswahl.get(posten.art())),
                        Rangregel.fehlend(posten.bedingungen(), gemessen).isEmpty(),
                        stand >= posten.preis(),
                        ortsabsage(posten, spieler, stadtHier, true), stadtart && ohneKarte,
                        posten.wiederAb(heute)));
            }
            return Optional.of(new Kosmetiktafel(stand, zeilen, eigene));
        } catch (RuntimeException fehler) {
            return Optional.empty();
        }
    }

    /**
     * Die Pruefung vor dem Kauf - mit dem Blick in den Besitz.
     *
     * <p>{@link #pruefe} fragt jede Art, {@link #kaufe} nur die ANDEREN Arten; siehe dort.
     *
     * @param auchDieseArt ob ein Stueck unter der heutigen Art des Postens zaehlt
     */
    private Entscheid vorab(UUID spieler, String schluessel, Optional<Parzelle> stadtHier,
                            boolean auchDieseArt) {
        pruefePflichten(spieler, stadtHier);
        Muenzwerte werte = haus.werte();
        if (!werte.an()) {
            // Nur der Schalter und nicht greift(): Ein leerer KATALOG schliesst die
            // Kosmetik nicht.
            return Entscheid.nein(Bescheid.AUS);
        }
        Optional<Kosmetikposten> gesucht =
                ohneSperre(werte.kosmetik().posten(schluessel), this);
        if (gesucht.isEmpty()) {
            return Entscheid.nein(Bescheid.UNBEKANNT);
        }
        Kosmetikposten posten = gesucht.get();
        // DER RIEGEL GEGEN DEN VERKAUF EINER BELOHNUNG [05.12.2026] - im gemeinsamen Weg
        // von Rueckfrage und Kauf, vor allem anderen: Die Ware wird nicht verkauft, also
        // ist weder der Ort noch der Besitz noch das Geld eine Frage. Anlegen und Ablegen
        // gehen nicht hier durch.
        if (posten.nurBelohnung()) {
            return entscheid(Bescheid.NUR_BELOHNUNG, posten, 0L, stadtHier, Optional.empty());
        }
        // DER RIEGEL DER SAISON [08.12.2026, E9] - im gemeinsamen Weg von Rueckfrage und
        // Kauf, gleich nach der Belohnung und vor Karte, Ort, Besitz und Geld: Auch er ist
        // eine Eigenschaft der WARE. Weil kaufe() hier noch einmal durchgeht, faengt er
        // auch die Rueckfrage vom 31. um 23:59, die am 1. bestaetigt wird. Anlegen und
        // Ablegen gehen nicht hier durch und bleiben das ganze Jahr erlaubt.
        if (!posten.ganzjaehrig()) {
            boolean kaufbar;
            try {
                kaufbar = posten.kaufbarAm(heute());
            } catch (RuntimeException fehler) {
                return entscheid(Bescheid.GESTOERT, posten, 0L, stadtHier,
                        Optional.of(fehler));
            }
            if (!kaufbar) {
                return entscheid(Bescheid.AUSSER_SAISON, posten, 0L, stadtHier,
                        Optional.empty());
            }
        }
        // DER RIEGEL GEGEN SCHMUCK OHNE KARTE [R3, K7-Fund 4] - im gemeinsamen Weg von
        // Rueckfrage und Kauf, vor dem Ort, vor dem Besitz und vor jedem Geld: Die Kasse
        // wird nicht einmal gefragt. VOR dem Ort, weil "stell dich in deine Stadt" einen
        // Kauf versprache, den es dort auch nicht gibt. Anlegen und Ablegen gehen nicht
        // hier durch und bleiben erlaubt.
        if (posten.art().traeger() == Kosmetikart.Traeger.STADT && !karte.getAsBoolean()) {
            return entscheid(Bescheid.OHNE_KARTE, posten, 0L, stadtHier, Optional.empty());
        }
        Optional<Bescheid> ort = ortsabsage(posten, spieler, stadtHier, true);
        if (ort.isPresent()) {
            return entscheid(ort.get(), posten, 0L, stadtHier, Optional.empty());
        }
        // NUR MIT STUFE BEIM KAUF [09.12.2026, C12]: dieselbe Frage wie beim Anlegen
        // (trage), im gemeinsamen Weg von Rueckfrage und Kauf - vor Besitz und Geld, also
        // wird nichts gegriffen und nichts gebucht.
        if (posten.nurMitglied() && !mitglied.test(spieler)) {
            return entscheid(Bescheid.NUR_MITGLIED, posten, 0L, stadtHier, Optional.empty());
        }
        try {
            Besitzlage lage = Besitzlage.aus(ablage.besitz(traegerFuer(posten, spieler,
                    stadtHier)), ablage.bezahltVon(spieler), posten);
            Optional<Bescheid> besessen = auchDieseArt ? lage.fuerDieRueckfrage()
                    : lage.vorDemGriff();
            if (besessen.isPresent()) {
                return entscheid(besessen.get(), posten, 0L, stadtHier, Optional.empty());
            }
            Map<Bedingungsart, Long> gemessen = haus.messung().fuer(spieler,
                    werte.kosmetik().gebraucht());
            List<Rangregel.Bedingungsstand> fehlend =
                    Rangregel.fehlend(posten.bedingungen(), gemessen);
            long stand = haus.gold().guthaben(spieler);
            if (!fehlend.isEmpty()) {
                return new Entscheid(Bescheid.BEDINGUNG_FEHLT, Optional.of(posten),
                        posten.preis(), stand, fehlend, stadtFuer(posten, stadtHier),
                        Optional.empty());
            }
            if (stand < posten.preis()) {
                return entscheid(Bescheid.ZU_WENIG_GOLDMARK, posten, stand, stadtHier,
                        Optional.empty());
            }
            return entscheid(Bescheid.BEREIT, posten, stand, stadtHier, Optional.empty());
        } catch (RuntimeException fehler) {
            return entscheid(Bescheid.GESTOERT, posten, 0L, stadtHier, Optional.of(fehler));
        }
    }

    /**
     * Was einer Stadtkosmetik am Standort entgegensteht - leer bei Spielerkosmetik und bei
     * einer eigenen, wachen Stadt.
     *
     * @param mitStufe ob die Ausbaustufe zaehlt - nicht beim Ablegen, das geht immer
     */
    private Optional<Bescheid> ortsabsage(Kosmetikposten posten, UUID spieler,
                                          Optional<Parzelle> stadtHier, boolean mitStufe) {
        if (posten.art().traeger() != Kosmetikart.Traeger.STADT) {
            return Optional.empty();
        }
        if (stadtHier.isEmpty()) {
            return Optional.of(Bescheid.KEINE_STADT);
        }
        Parzelle stadt = stadtHier.get();
        if (!stadt.gehoert(spieler)) {
            return Optional.of(Bescheid.FREMDE_STADT);
        }
        if (stadt.zustand() == Zustand.VERFALLEN) {
            return Optional.of(Bescheid.STADT_VERFALLEN);
        }
        if (mitStufe && !stufenregel.erlaubt(stadt, posten.art())) {
            return Optional.of(Bescheid.STUFE_ZU_NIEDRIG);
        }
        return Optional.empty();
    }

    /**
     * Wer den Posten traegt - die EINE Stelle dafuer.
     *
     * <p>Bei Spielerkosmetik der Spieler, bei Stadtkosmetik die Kasse der Stadt, in der er
     * steht. Gerufen erst, wenn {@link #ortsabsage} nichts einzuwenden hatte; dann steht
     * er bei Stadtkosmetik in seiner Stadt.
     */
    private static UUID traegerFuer(Kosmetikposten posten, UUID spieler,
                                    Optional<Parzelle> stadtHier) {
        if (posten.art().traeger() == Kosmetikart.Traeger.SPIELER) {
            return spieler;
        }
        return stadtHier.orElseThrow().kasse();
    }

    /** Die Stadt fuer den Entscheid - nur bei Stadtkosmetik. */
    private static Optional<Parzelle> stadtFuer(Kosmetikposten posten,
                                                Optional<Parzelle> stadtHier) {
        return posten.art().traeger() == Kosmetikart.Traeger.STADT
                ? stadtHier : Optional.empty();
    }

    /**
     * Wie ein Traeger den NAMEN eines Postens besitzt - unter der heutigen Art, unter einer
     * frueheren, beides oder gar nicht.
     *
     * <p>Nach dem NAMEN und nicht nur nach Art und Namen: Hat der Betreiber die Art eines
     * verkauften Postens geaendert, liegt der alte Besitz unter der alten Art. Fragte die
     * Rueckfrage nach Art und Namen, liesse sie denselben Namen ein zweites Mal bezahlen;
     * fragte sie nur nach dem Namen, boete sie ein Anlegen an, das nicht geht [R2].
     *
     * <p><b>Ueber die Seite hinweg</b> [37d]: Wechselt die Art zwischen Spieler und Stadt,
     * liegt der alte Besitz bei einem anderen Traeger. Dann zaehlt ein Stueck, das der
     * ZAHLER unter einer Art der ANDEREN Seite bezahlt hat, ebenfalls als "unter einer
     * anderen Art". Nur die andere Seite: Ein Stueck derselben Seite bei einem anderen
     * Traeger ist der Banner seiner zweiten Stadt und wird neu gekauft.
     *
     * @param unterDieserArt  ob ein Stueck unter der heutigen Art des Postens liegt
     * @param unterAndererArt ob ein Stueck unter einer anderen Art liegt - beim Traeger,
     *                        oder vom Zahler bezahlt unter einer Art der anderen Seite
     */
    private record Besitzlage(boolean unterDieserArt, boolean unterAndererArt) {

        /**
         * @param besitz  was der Traeger besitzt
         * @param bezahlt was der Zahler bezahlt hat, unter jedem Traeger
         */
        static Besitzlage aus(List<Kosmetikstueck> besitz, List<Kosmetikstueck> bezahlt,
                              Kosmetikposten posten) {
            boolean diese = false;
            boolean andere = false;
            for (Kosmetikstueck stueck : besitz) {
                if (stueck.posten().equals(posten.schluessel())) {
                    if (stueck.art() == posten.art()) {
                        diese = true;
                    } else {
                        andere = true;
                    }
                }
            }
            for (Kosmetikstueck stueck : bezahlt) {
                if (stueck.posten().equals(posten.schluessel())
                        && stueck.art().traeger() != posten.art().traeger()) {
                    andere = true;
                }
            }
            return new Besitzlage(diese, andere);
        }

        /** Die Antwort der Rueckfrage - leer, wenn der Name nicht gehoert. */
        Optional<Bescheid> fuerDieRueckfrage() {
            if (unterDieserArt) {
                return Optional.of(Bescheid.SCHON_IM_BESITZ);
            }
            return unterAndererArt ? Optional.of(Bescheid.ALTE_ART) : Optional.empty();
        }

        /**
         * Die Antwort des Kaufs VOR dem Griff - nur, wenn eine andere Art den Namen haelt.
         * Gehoert er nur unter der heutigen, entscheidet allein der Griff (siehe
         * {@link Kosmetikhaus#kaufe}).
         */
        Optional<Bescheid> vorDemGriff() {
            if (!unterAndererArt) {
                return Optional.empty();
            }
            return Optional.of(unterDieserArt ? Bescheid.SCHON_IM_BESITZ : Bescheid.ALTE_ART);
        }
    }

    /** Ein Entscheid mit Posten, ohne fehlende Bedingungen. */
    private static Entscheid entscheid(Bescheid bescheid, Kosmetikposten posten, long stand,
                                       Optional<Parzelle> stadtHier,
                                       Optional<Throwable> stoerung) {
        return new Entscheid(bescheid, Optional.of(posten), posten.preis(), stand, List.of(),
                stadtFuer(posten, stadtHier), stoerung);
    }

    /**
     * Die Meldung nach einer Aenderung - ein Wurf aendert den Bescheid nicht mehr.
     *
     * <p>Gemeldet wird erst, wenn die Ablage geschrieben ist. Was dann nicht zu sehen ist,
     * holt der naechste Beitritt oder Takt nach; ein Spieler, der "gekauft" liest und
     * besitzt, ist richtig informiert.
     */
    private void melde(UUID traeger, Kosmetikart art) {
        try {
            wandel.geaendert(traeger, art);
        } catch (RuntimeException | LinkageError fehler) {
            // Siehe oben - absichtlich ohne Folge.
        }
    }

    /** Der heutige Tag in der Zone des Servers - fuer den Monat der Saison. */
    private LocalDate heute() {
        return LocalDate.ofInstant(uhr.get(), zone.get());
    }

    /** Die Pflichten jedes Aufrufs: ein Spieler, und "keine Stadt" als leeres Optional. */
    private static void pruefePflichten(UUID spieler, Optional<Parzelle> stadtHier) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es keine Kosmetik");
        }
        if (stadtHier == null) {
            throw new IllegalArgumentException("Keine Stadt ist ein leeres Optional, null"
                    + " nicht");
        }
    }
}
