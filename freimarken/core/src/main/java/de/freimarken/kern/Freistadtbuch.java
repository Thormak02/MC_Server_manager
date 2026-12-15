package de.freimarken.kern;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Wer eine Freistadt gruenden darf, was sie kostet und welches Feld er bekommt.
 *
 * <p>Das Geschwister von {@link Besitzbuch}, und eine EIGENE Klasse aus einem Grund, der
 * im Besitzbuch selbst steht: Jenes haelt eine {@link Stadtgrenze} und einen
 * {@link Rasterplan} als Felder. Es sieht aus, als koenne es mehrere Welten - es kann es
 * nicht, denn {@code welt} ist nur ein Parameter, waehrend die Geometrie fest verdrahtet
 * ist. Wer das Gruenden durch das Besitzbuch fuehrte, bekaeme die Markstadt-Geometrie
 * auf die Freistaedtewelt angewendet.
 *
 * <p><b>Bezahlt wird hier und nicht im Befehl</b>, wie ueberall in diesem Projekt: Bei
 * Erfolg ist der Preis abgebucht, bei jeder Absage ist nichts passiert - auch
 * nicht an der Kasse. Ein Befehl, der selbst abbucht, haette die Gegenbuchung bei einem
 * Fehlschlag irgendwo zwischen Brigadier und der Ablage zu erledigen.
 *
 * <p><b>Nichts hiervon wirft nach aussen</b> - das ist die Lehre aus dem Besitzbuch, das
 * seine Ausnahme weiterreicht, bis sie in Brigadier landet und der Spieler eine rote
 * Zeile ohne Sinn liest. Hier faengt {@link #gruende} und antwortet mit
 * {@link Bescheid#GESTOERT}.
 */
public final class Freistadtbuch {

    /** Ausgang eines Gruendungsversuchs. */
    public enum Bescheid {
        /** Gegruendet, das Feld ist zugeteilt, der Preis ist abgebucht. */
        GEGRUENDET,
        /** Der Name ist zu kurz, zu lang oder leer. */
        NAME_ZU_LANG,
        /** Der Name traegt Zeichen, die es nicht geben darf. */
        NAME_FALSCH,
        /** Der Name gehoert einer Welt - {@code /warp kornmark} ginge dann ins Leere. */
        NAME_RESERVIERT,
        /** Diesen Stadtnamen gibt es schon. */
        NAME_VERGEBEN,
        /** Der Spieler hat so viele Staedte, wie sein Rang erlaubt. */
        GRENZE_ERREICHT,
        /** Alle Felder der Welt sind vergeben. Nicht GRENZE_ERREICHT - das zaehlt Staedte. */
        KEIN_FREIES_FELD,
        /** Das Guthaben reicht nicht. */
        ZU_WENIG_MARK,
        /** Grundsteuerschuld des Gruenders - Neukaufsperre [06.12.2026, Nutzer B1]. */
        STEUERSCHULD,
        /** Eine Stoerung. Gegruendet ist nichts, und gebucht auch nicht. */
        GESTOERT,
        /** Ob es durchging, weiss niemand - Stadt und Preis gehen aber zusammen. */
        UNGEWISS
    }

    /**
     * Antwort auf einen Versuch.
     *
     * <p>Der Preis steht AUCH bei einer Absage drin, wenn es um ihn ging - vor allem bei
     * {@link Bescheid#ZU_WENIG_MARK}: Der Spieler soll lesen, was ihm fehlt.
     *
     * @param bescheid was herausgekommen ist
     * @param kosten   was es gekostet hat oder gekostet haette
     * @param stadt    die neue Stadt, nur bei {@link Bescheid#GEGRUENDET}
     * @param fehler   was warf - nur bei GESTOERT und UNGEWISS; der Befehl protokolliert es
     */
    public record Entscheid(Bescheid bescheid, long kosten, Optional<Parzelle> stadt,
                            Optional<Throwable> fehler) {

        public Entscheid(Bescheid bescheid, long kosten, Optional<Parzelle> stadt) {
            this(bescheid, kosten, stadt, Optional.empty());
        }

        static Entscheid nein(Bescheid grund) {
            return new Entscheid(grund, 0L, Optional.empty());
        }

        static Entscheid nein(Bescheid grund, long kosten) {
            return new Entscheid(grund, kosten, Optional.empty());
        }

        static Entscheid nein(Bescheid grund, long kosten, Throwable fehler) {
            return new Entscheid(grund, kosten, Optional.empty(), Optional.of(fehler));
        }

        /** Ob gegruendet wurde - fuer den Aufrufer, der nur das wissen will. */
        public boolean erfolgreich() {
            return bescheid == Bescheid.GEGRUENDET;
        }
    }

    /**
     * Was an einer Stelle der Stadtfelderwelt gilt.
     *
     * <p>NEUN Lagen und nicht zwei, weil der Spieler den Unterschied LESEN soll. Jede
     * traegt ihren eigenen Handbalken; welchen, entscheidet {@code Sprachschluessel} und
     * nicht die Wache.
     *
     * <p><b>Jedes Urteil sagt SELBST, ob es erlaubt</b> [12.11.2026, Teil D4]. Vorher
     * fuehrte die {@code Stadtwache} eine Positivliste zweier Urteile, und die war der
     * stille Weg: Ein neues Urteil fiel dort auf VERBOTEN zurueck, ohne dass etwas
     * geklagt haette - ein Buergerrecht waere gebaut, gruen geprueft und wirkungslos
     * gewesen. Jetzt verlangt die Aufzaehlung die Antwort beim Anlegen.
     */
    public enum Bauurteil {
        /** Die Stadt gehoert ihm, oder er steht als Mitbauer darin. */
        ERLAUBT(true),
        /**
         * Zwischen den Staedten - oder auf der Barriere.
         *
         * <p>Fuer JEDEN verboten, auch fuer den Besitzer des Feldes nebenan: Ein Block
         * in der Leere ist der erste Block einer Bruecke.
         */
        LEERE(false),
        /** Jenseits der Weltgrenze - dort wird nie eine Stadt stehen. */
        AUSSERHALB(false),
        /** Das Ankunftsfeld. Gehoert niemandem und ist nicht zu gruenden. */
        ANKUNFTSFELD(false),
        /** Ein Stadtfeld, auf dem noch keine Stadt steht. */
        FREIES_FELD(false),
        /** Die Stadt eines anderen. */
        FREMDE_STADT(false),
        /**
         * Ein vergebenes Grundstueck, das ihm gehoert (oder auf dem er Mitbauer ist).
         *
         * <p>Ein eigenes Urteil neben {@link #ERLAUBT}, obwohl beide ja sagen: Der
         * Unterschied zaehlt fuer Teil C3. Wer auf seinem GEKAUFTEN Grundstueck baut,
         * steht dort anders als der Stadtbesitzer auf seinem Feld - und eine Wache, die
         * beides nicht unterscheiden kann, koennte spaeter auch nicht melden, WARUM
         * jemand darf.
         */
        ERLAUBT_GRUNDSTUECK(true),
        /**
         * Ein vergebenes Grundstueck eines ANDEREN - mitten in der eigenen Stadt.
         *
         * <p><b>Das Urteil, das Teil C2 ueberhaupt erst wirksam macht</b>: Es sticht
         * {@link #ERLAUBT}. Der Stadtbesitzer darf auf seinem Feld bauen - aber nicht
         * mehr dort, wo er ein Grundstueck vergeben hat. Ohne diesen Fall waere ein
         * verkauftes Grundstueck eine Zeile in der Datenbank ohne jede Wirkung, und der
         * Kaeufer haette fuer eine Flaeche gezahlt, auf der der Verkaeufer
         * weiterbaut.
         */
        FREMDES_GRUNDSTUECK(false),
        /**
         * Ein STADTBUERGER, und seine Stadt gibt diese Tat her [Teil D4].
         *
         * <p>Stadtbuerger ist, wem in der Stadt ein Grundstueck gehoert - nicht der
         * Stadtbesitzer und kein Mitbauer; die Regel steht in
         * {@link Stadtbuergerschaft}. Was er im GEMEINSCHAFTSGEBIET darf, stellt der
         * Stadtbesitzer je Stadt ein, und darum haengt dieses Urteil an der {@link Tat}:
         * Es kann an derselben Stelle fuer eine Tuer gelten und fuer einen Block nicht.
         *
         * <p>Ein eigenes Urteil neben {@link #ERLAUBT} und {@link #ERLAUBT_GRUNDSTUECK},
         * obwohl alle drei ja sagen - aus demselben Grund wie jene beide: Eine Wache,
         * die sie nicht unterscheiden kann, koennte spaeter nicht melden, WARUM jemand
         * darf. Und ein Buergerrecht, das wie Besitz aussieht, waere die Stelle, an der
         * jemand die Verfallsregel aus Plan 16 falsch rechnet.
         *
         * <p>Es sticht {@link #FREMDE_STADT}, aber NICHT
         * {@link #FREMDES_GRUNDSTUECK}: Auf dem vergebenen Grundstueck eines anderen
         * darf ein Buerger nichts - sonst waere Teil C2 fuer jeden Buerger der Stadt
         * aufgehoben, und der Kaeufer haette fuer eine Flaeche gezahlt, auf der seine
         * Nachbarn weiterbauen.
         */
        ERLAUBT_STADTBUERGER(true),
        /**
         * Die Stadt ist VERFALLEN - hier baut niemand mehr [Plan 16, Teil E5].
         *
         * <p><b>Es sticht ALLE DREI Ja-Urteile</b>, auch das des Besitzers und das des
         * Grundstuecksbesitzers. Das ist der Zweck: Eine verfallene Stadt soll
         * aussehen, als haette sie aufgehoert - sonst merkt niemand, dass sie es tat,
         * und die Regel aus Plan 16 waere eine Zeile in der Datenbank.
         *
         * <p><b>Der Besitzer belebt sie durch BETRETEN wieder</b>, nicht durch Bauen.
         * Darum trifft dieses Urteil auch ihn, und zwar hoechstens einen Taktschlag
         * lang: Der Besuchsstempel aus Teil E4 sieht ihn in der Stadt stehen und setzt
         * sie im naechsten Minutentakt auf aktiv. Der Satz dazu sagt es ihm.
         *
         * <p><b>Gefragt wird EINMAL und nicht in den drei Ja-Zweigen</b>: Drei Riegel
         * waeren drei Stellen, an denen der vierte vergessen wird. Die Antwort kommt
         * aus {@link Zustand#erlaubtBauen()} - der einen Stelle, die weiss, welcher
         * Zustand Bauen erlaubt.
         */
        VERFALLENE_STADT(false),
        /**
         * Ausserhalb der NUTZBAREN Flaeche dieser Stadt [07.12.2026, C1]: Die Stadt hat
         * ihre Ausbaustufe noch nicht, hier baut niemand - auch ihr Besitzer nicht. Ein
         * vorhandenes Grundstueck sticht es; Tueren und Behaelter bleiben benutzbar.
         */
        AUSSERHALB_AUSBAU(false);

        private final boolean erlaubt;

        Bauurteil(boolean erlaubt) {
            this.erlaubt = erlaubt;
        }

        /**
         * Ob die Hand durchgeht.
         *
         * <p>Die EINE Stelle, an der das steht. Wer ein Urteil hinzufuegt, muss sich hier
         * entscheiden - der Konstruktor verlangt es -, und keine Wache kann es mehr
         * uebersehen.
         */
        public boolean erlaubt() {
            return erlaubt;
        }
    }

    private final Feldgrenze grenze;
    private final Stadtfeldplan plan;
    private final BesitzLager lager;
    private final Kasse kasse;
    private final Warpverzeichnis warps;

    /**
     * Woher der Preis kommt.
     *
     * <p>Wie beim Besitzbuch darf das Feld {@code final} bleiben, weil nicht der WERT
     * eingefroren wird, sondern der Zugang zu ihm: Der Preis wird in dem Augenblick
     * geholt, in dem abgebucht wird. Ein Neuladen erreicht ihn damit.
     */
    private final Wirtschaftsstand wirtschaft;

    /**
     * Die Namen der Staedte fuer den Vorschlagsgeber - siehe {@link Stadtverzeichnis}.
     *
     * <p>Das Buch BESITZT es und bekommt es nicht herein, und das ist der Grund:
     * Hier ist die einzige Stelle, an der eine Stadt entsteht. Ein Verzeichnis, das
     * von aussen hereingereicht wird, laesst sich vergessen - und dann fehlte der
     * Vorschlag zu jeder Stadt, die nach dem Start gegruendet wurde.
     */
    private final Stadtverzeichnis verzeichnis = new Stadtverzeichnis();

    /**
     * Die Grundstuecke in den Staedten - {@code null}, solange es keine gibt.
     *
     * <p><b>Null-faehig und das mit Absicht</b>: Teil A und B haben ohne Grundstuecke
     * gelebt, und ein Server, dessen Grundstuecksablage beim Start ausfaellt, soll
     * weiter Staedte gruenden und schuetzen koennen. Ist sie {@code null}, endet
     * {@link #darfBauen} bei der Stadt - also genau beim Stand von Teil C1.
     *
     * <p>Hereingereicht und nicht selbst gebaut, anders als das
     * {@link Stadtverzeichnis} darueber: Jenes ist eine Liste von Namen, die dieses
     * Buch selbst fuellt. Die Grundstuecke sind eine ABLAGE mit eigener Tabelle und
     * eigenem Zwischenspeicher - wer die baut, entscheidet der Start.
     */
    private Grundstuecksablage grundstuecke;

    /**
     * Die Kosmetik der Staedte - Banner und Kartenfarbe gehoeren der STADT und enden mit
     * ihr [Plan 15 Zeile 18a, Entscheidung 3 vom 01.12.2026].
     *
     * <p><b>Ein Pflichtparameter und kein Setzer</b> wie {@link #gibGrundstuecke}: Ein
     * vergessener Setzer liefe stumm nie, und jede aufgegebene Stadt hinterliesse ihren
     * Schmuck. Die Ablage steht beim Bauen schon bereit - sie entsteht mit den anderen
     * Ablagen, lange bevor die Freistaedte eingerichtet werden.
     */
    private final Kosmetikablage kosmetik;

    private final Zug zug;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private Steuersperre steuersperre = Steuersperre.NIE;

    /**
     * Die echte Neukaufsperre hereingeben - einmal beim Start, nach dem Muster von
     * {@code Freistadtbuch.gibGrundstuecke}. Bis dahin ist nie gesperrt.
     */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /**
     * Was beim Ende einer Stadt ihr Stadtwappen loescht [09.12.2026, E14] - ab Werk nichts.
     * Der Haken klagt selbst (Tabelle {@code wappen}) und wirft nicht; danach ist das Bild
     * wieder eintragbar.
     */
    private java.util.function.Consumer<UUID> wappenEnde = kasse -> { };

    /** Den Wappen-Haken hereingeben - einmal beim Start (richteBahnEEin). */
    public void gibWappenEnde(java.util.function.Consumer<UUID> haken) {
        this.wappenEnde = haken == null ? kasse -> { } : haken;
    }

    /**
     * Was beim Ende einer Stadt ihre offenen Feste abraeumt [09.12.2026, E19, Gutachten 10] -
     * ab Werk nichts. Laeuft IM Zug des Endes (beendeImZug, Verfall) und darf darum keinen
     * eigenen oeffnen; wirft er, geht das Ende zurueck.
     */
    private java.util.function.Consumer<Parzelle> stadtende = stadt -> { };

    /**
     * Der Shopabbau beim Ende einer Stadt [I42 Nacharbeit] - ab Werk keiner. Laeuft VOR
     * dem Zug des Endes (eigene Zuege je Kiste), nach dessen Pruefungen; nur wenn das
     * Stadtgebiet frei von Spielershops ist, endet die Stadt.
     */
    private Shopabbau.Anschluss shopabbau = Shopabbau.Anschluss.KEINER;

    /** Den Shopabbau hereingeben - einmal beim Start. */
    public void gibShopabbau(Shopabbau.Anschluss anschluss) {
        this.shopabbau = anschluss == null ? Shopabbau.Anschluss.KEINER : anschluss;
    }

    /**
     * Das Stadtgebiet als Raum - dieselbe Rechnung wie {@link #stadtAn}, nur ohne Lager:
     * Die Stadt ist schon in der Hand.
     */
    private Shopabbau.Raum stadtgebiet(Parzelle stadt) {
        return (w, x, y, z) -> stadt.welt().equals(w)
                && plan.feldBei(x, z) == Stadtfeldplan.Feld.STADTFELD
                && plan.feldNummer(x) == stadt.x() && plan.feldNummer(z) == stadt.z();
    }

    /**
     * Die Spielershops, die auf diesem Grund noch stehen [B43 Nacharbeit] - nach einem
     * GESTOERT fuer die Meldung, WELCHE und WO. Derselbe Raum wie beim Abbau. Nur lesen;
     * leer bei einer Stoerung (dann bleibt die allgemeine Meldung).
     */
    public List<Kistenshop> stehendeShops(Parzelle stadt) {
        try {
            return stadt == null ? List.of() : shopabbau.stehend(stadtgebiet(stadt));
        } catch (RuntimeException fehler) {
            return List.of();
        }
    }

    /**
     * Die Beitrittshinweise an Stadtbesitzer [13.12.2026, N48] - ohne Ablage entsteht
     * keiner (Proben, ein Lauf ohne Freistaedte).
     */
    private volatile Stadthinweisablage stadthinweise;

    /** Woher der Zeitpunkt eines Hinweises kommt - dieses Buch hat sonst keine Uhr. */
    private java.util.function.Supplier<java.time.Instant> hinweisuhr =
            java.time.Instant::now;

    /** Wer gleich liefert, wenn der Besitzer online ist [N48] - ab Werk niemand. */
    private java.util.function.Consumer<UUID> hinweisGelegt = wer -> { };

    /** Wohin eine Klage zur verlorenen Auflage geht [N48] - ab Werk nirgends. */
    private java.util.function.Consumer<String> auflagenprotokoll = zeile -> { };

    /** Wohin die gewoehnliche Zeile "Auflage nicht mehr erfuellt" geht - ab Werk nirgends. */
    private java.util.function.Consumer<String> auflagenbericht = zeile -> { };

    /**
     * Ablage, Uhr, Sofortlieferung und Protokoll der Stadthinweise hereingeben [N48] -
     * einmal beim Start.
     *
     * @param gelegt  bekommt den Besitzer, sobald ein Hinweis liegt - der Aufrufer liefert,
     *                wenn er online ist (lesen, senden, DANACH vermerken)
     * @param bericht die gewoehnliche Zeile zur verlorenen Auflage (im Plugin info)
     * @param protokoll eine Klage - Lese- oder Schreibfehler (im Plugin warning)
     */
    public void gibStadthinweise(Stadthinweisablage ablage,
                                 java.util.function.Supplier<java.time.Instant> uhr,
                                 java.util.function.Consumer<UUID> gelegt,
                                 java.util.function.Consumer<String> bericht,
                                 java.util.function.Consumer<String> protokoll) {
        this.stadthinweise = ablage;
        this.hinweisuhr = uhr == null ? java.time.Instant::now : uhr;
        this.hinweisGelegt = gelegt == null ? wer -> { } : gelegt;
        this.auflagenbericht = bericht == null ? zeile -> { } : bericht;
        this.auflagenprotokoll = protokoll == null ? zeile -> { } : protokoll;
    }

    /** Die ungelesenen Stadthinweise eines Spielers - leer ohne Ablage. */
    public List<Stadthinweis> stadthinweise(UUID spieler) {
        Stadthinweisablage ablage = stadthinweise;
        return ablage == null ? List.of() : ablage.ungelesen(spieler);
    }

    /** Vermerkt Stadthinweise als gelesen - erst NACH dem Senden rufen. */
    public int vermerkeStadthinweise(UUID spieler, List<Long> ids) {
        Stadthinweisablage ablage = stadthinweise;
        return ablage == null || ids.isEmpty() ? 0 : ablage.vermerkeGelesen(spieler, ids);
    }

    /** Den Stadtende-Haken hereingeben - einmal beim Start (richteBahnEEin). */
    public void gibStadtende(java.util.function.Consumer<Parzelle> haken) {
        this.stadtende = haken == null ? stadt -> { } : haken;
    }

    /**
     * Was beim Ende einer Stadt ihre Buendnismitgliedschaft beendet [11.12.2026, A39] - ab
     * Werk nichts. Ein EIGENER Haken neben {@link #stadtende}: Jener gehoert den Festen, und
     * ein zweiter Setzer haette ihn ersetzt. Laeuft IM Zug des Endes; wirft er, geht das Ende
     * zurueck.
     */
    private java.util.function.Consumer<Parzelle> buendnisende = stadt -> { };

    /** Den Buendnis-Haken hereingeben - einmal beim Start. */
    public void gibBuendnisende(java.util.function.Consumer<Parzelle> haken) {
        this.buendnisende = haken == null ? stadt -> { } : haken;
    }

    /**
     * Welche geplanten Feste das Stadtende absagen wuerde [E20, Pruefer 19; E22 mit Paket und
     * Beginn] - ab Werk keine.
     */
    private java.util.function.Function<Parzelle, List<Festbuch.Endfest>> festerstattung =
            stadt -> List.of();

    /** Den Lese-Haken zur Festerstattung hereingeben - einmal beim Start (richteBahnEEin). */
    public void gibFesterstattung(
            java.util.function.Function<Parzelle, List<Festbuch.Endfest>> haken) {
        this.festerstattung = haken == null ? stadt -> List.of() : haken;
    }

    /**
     * Die Feste, die das Stadtende absagt, je mit dem Betrag, den es in die Stadtkasse
     * zurueckbucht [E20, Pruefer 19; E22] - fuer die Rueckfrage: Die Tat zahlt den Kassenstand
     * NACH dem Stadtende-Haken aus. Wirft bei einer Stoerung wie {@link #kassenstand}.
     */
    public List<Festbuch.Endfest> festerstattungBeimEnde(Parzelle stadt) {
        List<Festbuch.Endfest> feste = festerstattung.apply(stadt);
        return feste == null ? List.of() : feste;
    }

    /**
     * DIE EINE STELLE [E14]: das Stadtwappen endet mit der Stadt - mit Aufgeben, Raeumen
     * (beide ueber beende) und Verfall, jeweils VOR dem Schmuck, damit dessen frueher
     * Rueckweg es nicht ueberspringt. Wirft nie.
     */
    private void wappenWeg(UUID kasse) {
        if (kasse == null) {
            return;
        }
        try {
            wappenEnde.accept(kasse);
        } catch (RuntimeException | LinkageError fehler) {
            // Der Haken klagt selbst; ein Wurf darf das Ende der Stadt nicht aufhalten.
        }
    }

    /** Ob die Stadt Grundsteuerschuld hat - fuer die Rueckfrage vor dem Aufgeben. */
    public boolean stadtGesperrt(Parzelle stadt) {
        return steuersperre.stadtGesperrt(stadt);
    }

    /**
     * @param kosmetik die Kosmetikablage; ihre Stadtarten raeumt dieses Buch beim Ende und
     *                 beim Verfall einer Stadt - nie {@code null}
     * @param zug      worin Gruenden, Abheben und das Ende einer Stadt laufen - Geld und
     *                 Besitz wechseln dort zusammen oder gar nicht; nie {@code null}
     */
    public Freistadtbuch(Feldgrenze grenze, BesitzLager lager, Kasse kasse,
                         Stadtkasse stadtkasse, Warpverzeichnis warps,
                         Wirtschaftsstand wirtschaft, Kosmetikablage kosmetik, Zug zug) {
        if (kosmetik == null) {
            throw new IllegalArgumentException("Das Freistadtbuch braucht die"
                    + " Kosmetikablage - sonst behielte jede beendete Stadt ihren Schmuck");
        }
        if (zug == null) {
            throw new IllegalArgumentException("Das Freistadtbuch braucht einen Zug");
        }
        this.kosmetik = kosmetik;
        this.zug = zug;
        this.grenze = grenze;
        this.plan = grenze.plan();
        this.lager = lager;
        this.kasse = kasse;
        // IM KONSTRUKTOR und nicht nachgereicht wie die Grundstuecksablage: Die
        // Stadtkasse entsteht zusammen mit der Spielerkasse, lange vor dem ersten
        // Befehl. Ein Buch, das sie nachgereicht bekommt, haette einen Zustand, in dem
        // es halb arbeitet - und der Abhebezweig fiele darin lautlos aus.
        this.stadtkasse = stadtkasse;
        this.warps = warps;
        this.wirtschaft = wirtschaft;
    }

    /** Die Kasse der STAEDTE - siehe {@link Stadtkasse}. */
    private final Stadtkasse stadtkasse;

    /**
     * Was in der Kasse dieser Stadt liegt - fuer die Auskunft.
     *
     * <p>Wirft bei einer Stoerung, wie {@link #darfBauen}: Der Aufrufer faengt das und
     * sagt GESTOERT.
     */
    public long kassenstand(Parzelle stadt) {
        return stadtkasse.stand(stadt);
    }

    /** Die letzten Buchungen dieser Stadt - fuer die Auskunft. */
    public List<Buchung> kassenverlauf(Parzelle stadt, int hoechstens) {
        return stadtkasse.verlauf(stadt, hoechstens);
    }

    /** Wie weit die Welt reicht - fuer die Zuteilung und fuer die Auskunft. */
    public Feldgrenze grenze() {
        return grenze;
    }

    public Stadtfeldplan plan() {
        return plan;
    }

    /** Was eine Stadt heute kostet - fuer die Rueckfrage vor dem Gruenden. */
    public long preis() {
        return wirtschaft.werte().freistaedte().gruendungspreis();
    }

    /** Wie viele Staedte dieser Spieler in dieser Welt haelt. */
    public int staedteVon(String welt, UUID spieler) {
        int gezaehlt = 0;
        for (Parzelle stadt : lager.besitzIn(welt, Art.FREISTADT)) {
            if (stadt.gehoert(spieler)) {
                gezaehlt++;
            }
        }
        return gezaehlt;
    }

    /** Alle Staedte dieser Welt, nach Namen - fuer die Liste und fuer den Warp. */
    public List<Parzelle> staedte(String welt) {
        return lager.besitzIn(welt, Art.FREISTADT);
    }

    /**
     * Ob ein Stadtname wie ein Warpziel heisst [J7] - dieselbe Frage wie beim Gruenden,
     * damit ein neuer Name /warp nicht mehrdeutig macht.
     */
    public boolean nameReserviert(String name) {
        return warps.reserviert(name);
    }

    /**
     * Der Schreibweg fuer {@link Umbenennung} [J7] - mit Riegel auf den alten Namen.
     * Das Verzeichnis zieht der Aufrufer NACH dem Zug mit {@link #erneuereVerzeichnis}
     * nach; vorher waere ein zurueckgerollter Name schon vorgeschlagen.
     */
    public boolean umbenennen(Parzelle stadt, String alt, String neu) {
        return lager.umbenennen(stadt.id(), alt, neu);
    }

    /** Die Namen fuer den Vorschlagsgeber - siehe {@link Stadtverzeichnis}. */
    public Stadtverzeichnis verzeichnis() {
        return verzeichnis;
    }

    /**
     * Die Grundstuecke hereingeben - einmal beim Start, nach dem Fuellen.
     *
     * <p>Ein Setzer und kein Konstruktorparameter, und der Grund ist die Reihenfolge im
     * Start: Das Buch entsteht, damit {@code /freistadt} und {@code /warp} es haben;
     * die Grundstuecksablage braucht erst ihren Zwischenspeicher, und der will gefuellt
     * werden. Ein Parameter haette beides in eine Zeile gezwungen - dieselbe Lage wie
     * beim spaet gelesenen Feld der Stadtwache.
     *
     * <p>Bis dahin urteilt {@link #darfBauen} ohne Grundstuecke, also wie in Teil C1.
     * Das ist die sichere Richtung: Es schuetzt weniger fein, aber es schuetzt.
     */
    public void gibGrundstuecke(Grundstuecksablage ablage) {
        this.grundstuecke = ablage;
    }

    /** Die Ausbaustufen [07.12.2026, C1] - bis dahin ist das ganze Feld nutzbar. */
    private Stadtausbau ausbau;

    /**
     * Die Ausbaustufen hereingeben - einmal beim Start, nach dem Muster von
     * {@link #gibGrundstuecke}. Bis dahin ist das ganze Feld nutzbar, wie vor C1.
     */
    public void gibAusbau(Stadtausbau stand) {
        this.ausbau = stand;
    }

    /** Die Ausbaustufen - leer, solange keine hereingegeben sind. */
    public Optional<Stadtausbau> ausbau() {
        return Optional.ofNullable(ausbau);
    }

    /**
     * Das Verzeichnis aus der Ablage fuellen - einmal beim Start.
     *
     * <p>Gibt die Zahl zurueck, damit der Startbericht sie nennen kann. Das ist kein
     * Zierrat: Eine Methode, die nur fuellt, liesse sich vergessen zu rufen, und kein
     * Probenlauf meldete das. So haengt der Aufruf an einer Zeile, die der Betreiber
     * bei jedem Start liest.
     *
     * <p><b>Gezaehlt wird im VERZEICHNIS und nicht in der Ablage</b>, und das ist ein
     * Nachzug: Zuerst stand hier {@code vorhandene.size()}. Damit war die Startzeile
     * kein Beleg fuer irgendetwas - sie haette dieselbe Zahl genannt, wenn das Fuellen
     * ganz weggefallen waere. Jetzt nennt sie, was wirklich im Verzeichnis steht, und
     * eine Null neben "davon 7 gegruendet" waere sofort sichtbar.
     */
    public int erneuereVerzeichnis(String welt) {
        List<String> gefunden = new ArrayList<>();
        for (Parzelle stadt : lager.besitzIn(welt, Art.FREISTADT)) {
            gefunden.add(stadt.name());
        }
        verzeichnis.erneuere(gefunden);
        return verzeichnis.anzahl();
    }

    /** Eine bereinigte Stadtregel [L44]: welche Stadt, vorher, nachher ({@code null} = weg). */
    public record Regelbereinigung(long id, String name, String vorher, String nachher) {
    }

    /**
     * Bereinigt Stadtregeln aus der Zeit vor der Sichtbar-Regel [L44]: Ein gespeicherter
     * Text mit unsichtbarem Steuer-, Format- oder Umkehrzeichen verliert diese Zeichen -
     * nach derselben Zeichenregel, die neue Eingaben abweist ({@link Klartext#nurSichtbares}).
     * Bleibt nichts Sichtbares uebrig, ist die Regel weg.
     *
     * <p>Laeuft bei jedem Start und ist trotzdem einmalig: Ein bereinigter Text faellt nicht
     * mehr darunter, und neue Eingaben kommen gar nicht erst hinein. Darum kein Merker.
     *
     * @return was geaendert wurde - der Aufrufer schreibt es ins Protokoll
     */
    public List<Regelbereinigung> bereinigeAlteRegeln(String welt) {
        List<Regelbereinigung> geaendert = new ArrayList<>();
        for (Parzelle stadt : lager.besitzIn(welt, Art.FREISTADT)) {
            String vorher = stadt.regeln();
            if (vorher == null || Klartext.nurSichtbares(vorher)) {
                continue;
            }
            String rein = Klartext.ohneUnsichtbare(vorher);
            String nachher = Klartext.hatSichtbares(rein) ? rein : null;
            lager.regelnSetzen(stadt.id(), nachher);
            geaendert.add(new Regelbereinigung(stadt.id(), stadt.name(), vorher, nachher));
        }
        return List.copyOf(geaendert);
    }

    /**
     * Wer an dieser Stelle bauen darf - und wenn nicht, warum nicht.
     *
     * <p>Das Gegenstueck zu {@link Besitzbuch#darfBauen}, und es musste eines geben:
     * Bis zum 11.11.2026 griff in der Welt der Stadtfelder <b>gar keine Wache</b>. Jeder
     * konnte in jedem Feld jeder fremden Stadt bauen und abbauen - 400.000 Mark fuer ein
     * Feld, das niemandem gehoerte. Und die Zusage im Javadoc von {@link Stadtfeldplan},
     * bruecken koenne niemand, "weil ausserhalb eines Feldes das Bauen verboten ist",
     * stand auf einem Verbot, das es nicht gab: Die Barriere ist vier Bloecke hoch, wer
     * auf ihre Oberkante steigt, baut von dort aus weiter.
     *
     * <p><b>Mehr als ja und nein</b>, weil der Spieler lesen soll, WARUM: Zwischen den
     * Staedten ist etwas anderes verboten als auf einem fremden Feld, und auf einem
     * freien Feld steht ein Weg offen, den er sonst nicht findet. Dieselbe Entscheidung
     * wie bei den Parzellen, wo {@code Schutztext} vier verschiedene Handbalken kennt.
     *
     * <p><b>Wirft</b>, wenn die Ablage stumm ist - wie {@link Besitzbuch#darfBauen} und
     * aus demselben Grund: Die Wache faengt das und antwortet NEIN. Ein stilles Ja waere
     * eine Welt, die bei jeder Netzstoerung offensteht.
     *
     * @param welt    Weltschluessel der Stadtfelderwelt
     * @param spieler wer bauen will - {@code null} ergibt nie ERLAUBT
     * @param blockX  BLOCKkoordinate, nicht Feldnummer
     * @param blockZ  BLOCKkoordinate, nicht Feldnummer
     */
    public Bauurteil darfBauen(String welt, UUID spieler, Tat tat, int blockX,
                               int blockZ) {
        // Die LEERE zuerst, und zwar ohne jede Frage an die Ablage: Sie ist der
        // haeufigste Fall am Feldrand, sie kostet nichts, und sie gilt fuer JEDEN -
        // auch fuer den Besitzer des Feldes daneben. Wer in der Leere baut, baut eine
        // Bruecke, und genau die soll es nicht geben.
        if (plan.feldBei(blockX, blockZ) != Stadtfeldplan.Feld.STADTFELD) {
            return Bauurteil.LEERE;
        }
        int feldX = plan.feldNummer(blockX);
        int feldZ = plan.feldNummer(blockZ);
        if (!grenze.enthaeltFeld(feldX, feldZ)) {
            return Bauurteil.AUSSERHALB;
        }
        // Das Ankunftsfeld VOR dem Nachsehen: Es gehoert niemandem und wird nie
        // vergeben, also waere "frei - gruende hier" dort eine Luege.
        if (plan.istAnkunftsfeld(feldX, feldZ)) {
            return Bauurteil.ANKUNFTSFELD;
        }
        Optional<Parzelle> stadt = lager.finde(welt, feldX, feldZ);
        if (stadt.isEmpty()) {
            return Bauurteil.FREIES_FELD;
        }
        // DER ZUSTAND, und zwar VOR allen drei Ja-Zweigen [Teil E5]. Hier und nicht
        // dreimal weiter unten: Drei Riegel waeren drei Stellen, an denen der vierte
        // vergessen wird - und die Stadtzeile liegt nach lager.finde schon in der Hand,
        // also kostet die Frage nichts.
        //
        // Gefragt wird Zustand.erlaubtBauen() und nicht auf VERFALLEN verglichen: Jene
        // Methode ist die EINE Stelle, die weiss, welcher Zustand Bauen erlaubt, und
        // ihr Kopf sagt seit Schritt 8, warum es genau eine sein muss.
        if (!stadt.get().zustand().erlaubtBauen()) {
            return Bauurteil.VERFALLENE_STADT;
        }
        // DAS GRUNDSTUECK STICHT DIE STADT, und erst das macht Teil C2 wirksam: Wer ein
        // Grundstueck vergeben hat, darf dort selbst nicht mehr bauen. Gefragt wird es
        // NACH der Stadt, weil die Stadtfrage billiger ist (eine Punktabfrage auf den
        // eindeutigen Schluessel) und auf einem freien Feld schon alles entscheidet - und
        // weil es ohne Stadt auch kein Grundstueck geben kann.
        if (grundstuecke != null) {
            Optional<Grundstueck> darauf =
                    grundstueckDieser(stadt.get(), welt, blockX, blockZ);
            if (darauf.isPresent()) {
                return spieler != null && darauf.get().darfBauen(spieler)
                        ? Bauurteil.ERLAUBT_GRUNDSTUECK
                        : Bauurteil.FREMDES_GRUNDSTUECK;
            }
        }
        // DIE AUSBAUSTUFE [07.12.2026, C1]: NACH dem Grundstueck - ein vorhandenes
        // behaelt sein Baurecht, beim Ausbau geht nichts verloren - und VOR Besitzer und
        // Buerger. Nur fuers BAUEN: Tueren und Behaelter im Aussenring bleiben benutzbar.
        if (ausbau != null && tat != Tat.BENUTZEN && tat != Tat.BEHAELTER
                && !ausbau.nutzbarerBlock(stadt.get(), blockX, blockZ)) {
            return Bauurteil.AUSSERHALB_AUSBAU;
        }
        if (spieler != null && stadt.get().darfBauen(spieler)) {
            return Bauurteil.ERLAUBT;
        }
        // DER STADTBUERGER [Teil D4], und die Reihenfolge der drei Fragen ist die des
        // heissen Pfades: zuerst das Recht IN DER ZEILE, die hier schon in der Hand
        // liegt - gibt die Stadt diese Tat gar nicht her, faellt alles Weitere weg. Erst
        // dann die Frage an die Ablage, ob ihm hier Grund gehoert, und sie ist die
        // einzige, die etwas kostet (eine Karte, siehe besitztIn).
        //
        // Die REGEL selbst steht in Stadtbuergerschaft und nicht hier: Dass der
        // Stadtbesitzer nicht als Buerger zaehlt, ist dieselbe Entscheidung, nach der
        // auch die Liste und Teil E rechnen - und eine zweite Bedingung an dieser Stelle
        // waere der zweite Weg zu derselben Tat.
        if (tat != null && stadt.get().buergerDuerfen(tat)
                && istStadtbuerger(welt, stadt.get(), spieler)) {
            return Bauurteil.ERLAUBT_STADTBUERGER;
        }
        return Bauurteil.FREMDE_STADT;
    }

    /**
     * Das Grundstueck auf dieser Zelle, wenn es zu DIESER Stadt gehoert.
     *
     * <p>Schreibt der Server ein ungewisses Ende erst fest, nachdem die Karte neu gelesen
     * ist, haelt sie die Grundstuecke der beendeten Stadt weiter. In der naechsten Stadt auf
     * demselben Feld baute sonst deren alter Besitzer.
     */
    private Optional<Grundstueck> grundstueckDieser(Parzelle stadt, String welt, int blockX,
                                                    int blockZ) {
        return grundstuecke.anZelle(welt, plan.zelleVon(blockX), plan.zelleVon(blockZ))
                .filter(eines -> eines.stadtId() == stadt.id());
    }

    /**
     * Das Grundstueck an dieser Stelle - fuer die Begruendung.
     *
     * <p>Getrennt von {@link #darfBauen} und erst DANACH gefragt, aus demselben Grund
     * wie bei {@link #stadtAn}: Der Handbalken wird hoechstens alle paar Sekunden
     * gebaut, die Bauregel bei jedem gesetzten Block. Wer beides in einem Zug
     * beantwortete, zahlte die Suche nach dem Besitzernamen auf dem heissen Pfad mit.
     */
    public Optional<Grundstueck> grundstueckAn(String welt, int blockX, int blockZ) {
        if (grundstuecke == null) {
            return Optional.empty();
        }
        return grundstuecke.anZelle(welt, plan.zelleVon(blockX), plan.zelleVon(blockZ));
    }

    /**
     * Ob dieser Spieler Stadtbuerger DIESER Stadt ist.
     *
     * <p><b>Die EINE Stelle, an der die Frage gestellt wird</b> [Teil D4], und sie hat
     * zwei Rufer mit sehr verschiedenem Takt: {@link #darfBauen} bei jedem gesetzten
     * Block, und die {@code Stadtwache} fuer den Handbalken hoechstens alle zwei
     * Sekunden je Spieler. Zwei eigene Bedingungen waeren zwei Wege zu derselben Tat -
     * und der eine koennte jemanden sehen, den der andere nicht sieht.
     *
     * <p>Die REGEL liegt noch eine Stelle tiefer: {@link Stadtbuergerschaft#istBuerger}
     * sagt, dass der Stadtbesitzer nicht als Buerger seiner eigenen Stadt zaehlt - und
     * dieselbe Methode rechnet die Liste und (ab Teil E) die Verfallsregel.
     *
     * <p><b>Ohne Grundstuecksablage ist niemand Buerger</b>: Dann gibt es keine
     * Grundstuecke, also auch keinen, dem eines gehoert. Das ist der Stand vor Teil C2
     * und in jeder Probe, die das Buch ohne Ablage baut.
     *
     * @param stadt die Stadtzeile - der Rufer hat sie schon in der Hand, und ein
     *              zweites Nachsehen hier waere auf dem heissen Pfad ein zweiter Gang
     */
    public boolean istStadtbuerger(String welt, Parzelle stadt, UUID spieler) {
        if (stadt == null) {
            throw new IllegalArgumentException("Ohne Stadt gibt es keine"
                    + " Buergerschaft - ein freies Feld hat keine Buerger");
        }
        return spieler != null && grundstuecke != null
                && Stadtbuergerschaft.istBuerger(stadt, spieler,
                        grundstuecke.besitztIn(welt, stadt.id(), spieler));
    }

    /**
     * Die Stadt an dieser Stelle - fuer die Begruendung, die der Spieler liest.
     *
     * <p>Getrennt von {@link #darfBauen} und erst DANACH gefragt: Der Handbalken wird
     * hoechstens alle paar Sekunden gebaut, die Bauregel bei jedem gesetzten Block. Wer
     * beides in einem Zug beantwortete, zahlte die Suche nach dem Besitzernamen auf dem
     * heissen Pfad mit.
     *
     * <p><b>Und WIRKLICH eine Stadt</b> [Fund vom 17.11.2026]: Das Lager filtert
     * absichtlich nicht nach Art - {@code finde} muss jeden Belegten einer Rasterzelle
     * melden, sonst hielte eine Suche die Flaeche fuer frei, das Besitzbuch buchte den
     * Preis ab und liefe in den eindeutigen Schluessel. Markstadt und Freistaedte
     * teilen aber dasselbe Lager, und die Feldnummern der zwei Geometrien
     * ueberschneiden sich: Block 150/150 der Markstadt liegt in Stadtfeld 0/0. Ohne
     * diesen Filter gab die Methode dort eine gewoehnliche Parzelle zurueck, und jeder
     * Aufrufer lief anschliessend in {@link #auflage}, die fuer eine Nicht-Freistadt
     * wirft.
     *
     * <p>HIER und nicht beim Aufrufer, obwohl der Riegel in Teil E3b erst in
     * {@code Shopbuch} stand: Mit dem Besuchsstempel aus Teil E4 gibt es einen ZWEITEN
     * Aufrufer, der eine beliebige Welt hereingibt. Zwei Riegel fuer dieselbe Frage
     * laufen auseinander - und diese Methode heisst "stadtAn" und verspricht eine
     * STADT.
     */
    public Optional<Parzelle> stadtAn(String welt, int blockX, int blockZ) {
        if (plan.feldBei(blockX, blockZ) != Stadtfeldplan.Feld.STADTFELD) {
            return Optional.empty();
        }
        return lager.finde(welt, plan.feldNummer(blockX), plan.feldNummer(blockZ))
                .filter(Parzelle::istFreistadt);
    }

    /**
     * Stempelt den heutigen Tag als letzten Besuch dieser Stadt [Teil E4].
     *
     * <p><b>Der Tag kommt HEREIN.</b> Dieses Buch hat keine Uhr und keine Zone, und das
     * soll so bleiben: "heute" ist eine Rechnung aus Zeitpunkt UND Zone
     * ({@code Tagesgrenze.tagVon}), und wer sie hier anstellte, braeuchte beide als
     * Feld - zwei weitere Dinge, die bei jedem Neuladen aktuell sein muessen.
     *
     * <p><b>Geschrieben wird nur, wenn der Tag sich AENDERT.</b> Das ist die Wahrheit
     * hinter dem billigen Vortest des Laufs: Jener merkt sich im Arbeitsspeicher,
     * welche Stadt heute schon gestempelt ist, und ueberlebt keinen Neustart. Diese
     * Zeile ueberlebt ihn - nach einem Neustart mitten am Tag wird nicht ein zweites
     * Mal geschrieben.
     *
     * <p><b>Ein Tag in der ZUKUNFT wird ueberschrieben</b>, anders als bei der
     * Tagesserie: Dort haelt ein kuenftiger Tag die Zahlung an, weil sonst eine
     * verstellte Uhr Geld verschenkte. Hier gibt es nichts zu verschenken, und der
     * Besuch findet JETZT statt - ein Stempel von morgen ist ein kaputter Wert, und
     * dieser Zweig heilt ihn.
     *
     * @return {@code true}, wenn wirklich geschrieben wurde
     */
    public boolean stempleBesuch(Parzelle stadt, LocalDate heute) {
        if (stadt == null || !stadt.istFreistadt()) {
            throw new IllegalArgumentException("Besucht wird eine Freistadt");
        }
        if (heute == null) {
            throw new IllegalArgumentException("Ohne Tag gibt es keinen Stempel - wer"
                    + " stempelt, hat heute ueber Tagesgrenze.tagVon bestimmt");
        }
        if (heute.equals(stadt.besucht())) {
            return false;
        }
        lager.besuchSetzen(stadt.id(), heute);
        return true;
    }

    /**
     * Eine Freistadt gruenden.
     *
     * <p><b>Die Reihenfolge der Absagen ist nach KOSTEN sortiert</b>, nicht nach
     * Wichtigkeit: zuerst, was gar nichts braucht (die Form des Namens), dann der Blick
     * in die Welten, dann die Ablage, zuletzt das Geld. Wer sich vertippt, soll das nicht
     * erst erfahren, nachdem die Datenbank dreimal gefragt wurde.
     *
     * @param welt        Weltschluessel der Stadtfelderwelt
     * @param spieler     wer gruenden will
     * @param roherName   was er getippt hat, ungeprueft
     * @param hoechstzahl wie viele Staedte sein Rang erlaubt
     */
    public Entscheid gruende(String welt, UUID spieler, String roherName,
                             int hoechstzahl) {
        if (!Stadtname.brauchbareLaenge(roherName)) {
            return Entscheid.nein(Bescheid.NAME_ZU_LANG);
        }
        if (!Stadtname.brauchbareZeichen(roherName)) {
            return Entscheid.nein(Bescheid.NAME_FALSCH);
        }
        String name = Stadtname.genormt(roherName);
        // Vor der Ablage und nicht danach: Diese Frage kostet nichts, und ein Stadtname,
        // der wie eine Welt heisst, machte /warp kornmark mehrdeutig. Warpverzeichnis
        // haelt die Regel schon bereit - der Aufrufer aendert sich, die Regel nicht.
        if (warps.reserviert(name)) {
            return Entscheid.nein(Bescheid.NAME_RESERVIERT);
        }

        List<Parzelle> vorhandene;
        try {
            vorhandene = lager.besitzIn(welt, Art.FREISTADT);
        } catch (RuntimeException fehler) {
            return Entscheid.nein(Bescheid.GESTOERT, 0L, fehler);
        }
        int eigene = 0;
        for (Parzelle stadt : vorhandene) {
            if (stadt.name().equals(name)) {
                return Entscheid.nein(Bescheid.NAME_VERGEBEN);
            }
            if (stadt.gehoert(spieler)) {
                eigene++;
            }
        }
        if (eigene >= hoechstzahl) {
            return Entscheid.nein(Bescheid.GRENZE_ERREICHT);
        }

        Optional<int[]> feld = freiesFeld(vorhandene);
        if (feld.isEmpty()) {
            return Entscheid.nein(Bescheid.KEIN_FREIES_FELD);
        }
        try {
            if (steuersperre.gesperrt(spieler)) {
                return Entscheid.nein(Bescheid.STEUERSCHULD);
            }
        } catch (RuntimeException fehler) {
            return Entscheid.nein(Bescheid.GESTOERT, 0L, fehler);
        }

        long preis = preis();
        Optional<Parzelle> neu;
        try {
            neu = zug.fuehreAus(() -> {
                if (!kasse.abbuchen(spieler, preis, Buchungsgrund.FREISTADT_GEGRUENDET)) {
                    return Optional.empty();
                }
                Parzelle stadt = lager.freistadtAnlegen(welt, feld.get()[0], feld.get()[1],
                        spieler, preis, name);
                // DIE VORGABE-BUERGERRECHTE aus freistaedte.buergerrechte, ab Werk leer.
                // HIER und nicht im Lager: Das Lager kennt keine Konfiguration. Der
                // Entscheid traegt die Stadt MIT den Rechten, wie sie nachher ist.
                Set<Tat> vorgabe = wirtschaft.werte().freistaedte().buergerrechte();
                if (vorgabe.isEmpty()) {
                    return Optional.of(stadt);
                }
                lager.buergerrechteSetzen(stadt.id(), vorgabe);
                return Optional.of(stadt.mitBuergerrechten(vorgabe));
            });
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.nein(Bescheid.UNGEWISS, preis, fehler);
        } catch (RuntimeException | LinkageError fehler) {
            return Entscheid.nein(Bescheid.GESTOERT, preis, fehler);
        }
        if (neu.isEmpty()) {
            return Entscheid.nein(Bescheid.ZU_WENIG_MARK, preis);
        }
        // NACH dem Zug: Ein Name ohne Stadt endete in "Die Freistadt ... gibt es nicht".
        verzeichnis.nimmAuf(name);
        return new Entscheid(Bescheid.GEGRUENDET, preis, neu);
    }

    // --- Teil D3: die Buergerrechte --------------------------------------------

    /** Was beim Setzen eines Buergerrechts herauskam. */
    public enum Rechtebescheid {
        /** Das Recht ist dazugekommen oder weggenommen - die Zeile steht neu. */
        GEAENDERT,
        /**
         * Es war schon so eingestellt.
         *
         * <p>Ein eigener Bescheid und kein stilles GEAENDERT: Ein Stadtbesitzer, der
         * zweimal dasselbe tippt, soll lesen, dass nichts zu tun war - und nicht
         * glauben, er habe gerade etwas umgestellt.
         */
        SCHON_SO,
        /** Er steht nicht in einer Stadt - auf einem freien Feld oder in der Leere. */
        KEINE_STADT,
        /** Er steht in der Stadt eines ANDEREN. */
        FREMDE_STADT,
        /** Die Ablage war stumm. */
        GESTOERT
    }

    /**
     * Das Ergebnis eines Rechtezuges.
     *
     * @param stadt  die Stadt, um die es ging - bei KEINE_STADT leer
     * @param rechte die Rechte, wie sie NACHHER sind. Zurueckgegeben und nicht vom
     *               Aufrufer nachgebaut: derselbe Grund wie bei {@code biete} in Teil
     *               C3, wo ein nachgebauter Stand die Naht verkehrt lesen liess
     */
    public record Rechteentscheid(Rechtebescheid bescheid, Optional<Parzelle> stadt,
                                  Set<Tat> rechte) {
    }

    /**
     * Ein Buergerrecht an- oder abschalten - am STANDORT des Spielers.
     *
     * <p><b>Am Standort und nicht an seinem Besitz</b>, wie der ganze
     * Grundstueckszweig: Eine Regel, die fuer ein Gebiet gilt, stellt man im Gebiet ein.
     * Es gibt in diesem Projekt kein "meine Stadt" im Befehl, und einen zweiten Weg
     * dafuer zu bauen hiesse, zwei Wege zu derselben Tat zu haben.
     *
     * <p><b>Nur der Stadtbesitzer</b>, und nicht einmal ein Mitbauer der Stadt: Wer die
     * Rechte aendert, aendert, was FREMDE in seinem Gebiet duerfen - das ist eine
     * Entscheidung des Eigentuemers.
     *
     * @param an {@code true} gibt das Recht, {@code false} nimmt es
     */
    public Rechteentscheid setzeRecht(String welt, UUID spieler, int blockX, int blockZ,
                                      Tat recht, boolean an) {
        if (recht == null) {
            throw new IllegalArgumentException("Ohne Recht ist nichts zu setzen - ein"
                    + " unbekanntes Wort faengt der Befehl ab, bevor er hierher kommt");
        }
        Optional<Parzelle> stadt;
        try {
            stadt = stadtAn(welt, blockX, blockZ);
        } catch (RuntimeException fehler) {
            return new Rechteentscheid(Rechtebescheid.GESTOERT, Optional.empty(),
                    Set.of());
        }
        if (stadt.isEmpty()) {
            return new Rechteentscheid(Rechtebescheid.KEINE_STADT, Optional.empty(),
                    Set.of());
        }
        Parzelle hier = stadt.get();
        if (spieler == null || !hier.gehoert(spieler)) {
            // Die Stadt kommt MIT: Der Satz nennt ihren Namen und ihren Besitzer, und
            // beides steht in dieser Zeile.
            return new Rechteentscheid(Rechtebescheid.FREMDE_STADT, stadt,
                    hier.buergerrechte());
        }
        if (hier.buergerDuerfen(recht) == an) {
            return new Rechteentscheid(Rechtebescheid.SCHON_SO, stadt,
                    hier.buergerrechte());
        }
        // Die neue Menge wird GERECHNET und nicht geaendert: Die alte liegt
        // unveraenderlich in der Zeile, und ein Hinzufuegen daran wuerfe.
        Set<Tat> neue = new java.util.LinkedHashSet<>(hier.buergerrechte());
        if (an) {
            neue.add(recht);
        } else {
            neue.remove(recht);
        }
        try {
            lager.buergerrechteSetzen(hier.id(), neue);
        } catch (RuntimeException fehler) {
            return new Rechteentscheid(Rechtebescheid.GESTOERT, stadt,
                    hier.buergerrechte());
        }
        return new Rechteentscheid(Rechtebescheid.GEAENDERT,
                Optional.of(hier.mitBuergerrechten(neue)), neue);
    }

    // --- Teil E3: die Auflage -------------------------------------------------

    /** Was die Auflage HEUTE gattert [B43] - die Schalter auflage.teleporter/ladenrecht. */
    public enum Gattert {
        TELEPORTER, LADENRECHT, BEIDES
    }

    /**
     * Was die Auflage heute gattert [B43]; leer, wenn beide Schalter aus sind ODER die
     * Grundstuecksablage fehlt - dann laesst jeder Riegel alles durch (siehe
     * {@link #auflage}), und es kann nichts wegfallen.
     */
    public Optional<Gattert> gattert() {
        if (grundstuecke == null) {
            return Optional.empty();
        }
        boolean teleporter = wirtschaft.werte().freistaedte().auflageTeleporter();
        boolean laden = wirtschaft.werte().freistaedte().auflageLadenrecht();
        if (teleporter && laden) {
            return Optional.of(Gattert.BEIDES);
        }
        if (teleporter || laden) {
            return Optional.of(teleporter ? Gattert.TELEPORTER : Gattert.LADENRECHT);
        }
        return Optional.empty();
    }

    /**
     * Wirkt die Auflage dieser Freistadt heute UND ist sie erfuellt? [B43] - der Stand
     * VOR einer Tat, die ihr den letzten Stadtbuerger kosten kann (Rueckkauf, Aufloesen).
     * Danach fragt der Aufrufer {@link #auflage}: Ist sie nicht mehr erfuellt, erfaehrt es
     * der Stadtbesitzer - sonst fielen Teleporter und Ladenrecht wortlos weg.
     */
    public boolean auflageWirktUndErfuellt(Parzelle stadt) {
        return stadt != null && stadt.istFreistadt() && gattert().isPresent()
                && auflage(stadt).erfuellt();
    }

    /**
     * Die Wache fuer das {@link Grundstuecksbuch} [13.12.2026, N48]: Kauf und Aufloesen
     * fragen VOR der Tat {@link #auflageVorDerTat} und NACH der gelungenen Tat
     * {@link #auflageNachDerTat} - so erkennt DIESES Buch jeden Weg, auf dem eine Freistadt
     * ihr letztes vergebenes Grundstueck verliert, an einer Stelle.
     */
    public Grundstuecksbuch.Auflagenwache auflagenwache() {
        return new Grundstuecksbuch.Auflagenwache() {

            @Override
            public Optional<Parzelle> vorDerTat(String welt, int blockX, int blockZ) {
                return auflageVorDerTat(welt, blockX, blockZ);
            }

            @Override
            public void nachDerTat(Parzelle vorher) {
                auflageNachDerTat(vorher);
            }
        };
    }

    /**
     * Die Freistadt an dieser Stelle, wenn ihre Auflage HEUTE wirkt und erfuellt ist [B43,
     * N48] - der Stand VOR einer Tat, die ihr den letzten Stadtbuerger kosten kann. Leer bei
     * einer Stoerung: Dann fehlt nur der Hinweis, die Tat haengt nicht daran.
     */
    public Optional<Parzelle> auflageVorDerTat(String welt, int blockX, int blockZ) {
        try {
            return stadtAn(welt, blockX, blockZ).filter(this::auflageWirktUndErfuellt);
        } catch (RuntimeException fehler) {
            auflagenprotokoll.accept("Auflage vor der Tat nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ") - kein Hinweis danach.");
            return Optional.empty();
        }
    }

    /**
     * DIE EINE STELLE [B43, N48 Nutzerentscheid 13.12.2026]: War die Auflage vorher erfuellt
     * und ist sie es jetzt nicht mehr, liegt fuer den Stadtbesitzer ein Hinweis in der Ablage
     * (Art {@link Stadthinweis.Art#AUFLAGE}) - er liest ihn sofort, wenn er online ist, sonst
     * beim naechsten Beitritt. Sonst fielen Teleporter und Ladenrecht wortlos weg. Wirft nie.
     *
     * @return der Grund, warum die Auflage jetzt fehlt - leer, wenn nichts wegfiel
     */
    public Optional<Auflage> auflageNachDerTat(Parzelle vorher) {
        if (vorher == null) {
            return Optional.empty();
        }
        Auflage jetzt;
        Optional<Gattert> was;
        try {
            jetzt = auflage(vorher);
            was = gattert();
        } catch (RuntimeException fehler) {
            auflagenprotokoll.accept("Freistadt " + vorher.name() + ": Auflage nach der Tat"
                    + " nicht lesbar (" + fehler.getClass().getSimpleName() + ").");
            return Optional.empty();
        }
        if (jetzt.erfuellt() || was.isEmpty()) {
            return Optional.empty();
        }
        auflagenbericht.accept("Freistadt " + vorher.name() + ": Auflage nicht mehr"
                + " erfuellt (" + jetzt + ", gattert " + was.get() + ").");
        Stadthinweisablage ablage = stadthinweise;
        if (ablage != null) {
            try {
                ablage.lege(vorher.eigentuemer(), vorher.id(), vorher.name(),
                        Stadthinweis.Art.AUFLAGE, hinweisuhr.get());
            } catch (RuntimeException fehler) {
                auflagenprotokoll.accept("Freistadt " + vorher.name() + ": Hinweis an den"
                        + " Besitzer " + vorher.eigentuemer() + " nicht gelegt ("
                        + fehler.getClass().getSimpleName() + ") - er liest es nicht.");
                return Optional.of(jetzt);
            }
            try {
                hinweisGelegt.accept(vorher.eigentuemer());
            } catch (RuntimeException fehler) {
                auflagenprotokoll.accept("Freistadt " + vorher.name() + ": Hinweis nicht"
                        + " sofort zugestellt (" + fehler.getClass().getSimpleName()
                        + ") - er kommt beim naechsten Beitritt.");
            }
        }
        return Optional.of(jetzt);
    }

    /** Warum eine Stadt die Auflage nicht erfuellt - oder dass sie es tut. */
    public enum Auflage {

        /** Beides da: Regeln und mindestens ein Stadtbuerger. */
        ERFUELLT,

        /** Es fehlt der Regeltext. */
        OHNE_REGELN,

        /** Es fehlt ein vergebenes Grundstueck - also ein Stadtbuerger. */
        OHNE_BUERGER,

        /** Beides fehlt - der Zustand jeder frisch gegruendeten Stadt. */
        OHNE_BEIDES,

        /**
         * Substanz da, aber das STADTRECHT ist nicht gekauft.
         *
         * <p>ZULETZT geprueft, und das ist die Reihenfolge, auf die es ankommt:
         * Erst erfaehrt der Stadtbesitzer, welche Substanz fehlt (Regeltext,
         * Buerger), dann das Geld. Umgekehrt zahlte er 25.000 Mark und erfuehre
         * danach, dass er auch noch Regeln schreiben muss.
         */
        OHNE_STADTRECHT;

        /** Ob die Auflage erfuellt ist. */
        public boolean erfuellt() {
            return this == ERFUELLT;
        }
    }

    /**
     * Ob diese Stadt die Auflage aus Plan 16 erfuellt - die EINE Stelle.
     *
     * <p>Zwei Bedingungen, beide noetig: ein REGELTEXT und mindestens ein vergebenes
     * Grundstueck. Das zweite ist nach Teil D dasselbe wie "mindestens ein
     * Stadtbuerger" - ein Grundstueck, das nicht dem Stadtbesitzer gehoert, macht
     * genau einen Buerger. Darum fragt diese Methode nicht zwei verschiedene Dinge,
     * sondern dieselbe Frage einmal.
     *
     * <p><b>Warum sie den GRUND zurueckgibt und nicht nur ja oder nein:</b> Der Satz an
     * den Stadtbesitzer soll sagen, was ihm fehlt. Mit einem {@code boolean} muesste
     * der Aufrufer beide Bedingungen erneut fragen, um das herauszufinden - zwei Wege
     * zur selben Frage, und der zweite bekommt die naechste Verschaerfung nicht mit.
     *
     * <p><b>Ohne Grundstuecksablage ist die Auflage NICHT erfuellbar</b>, und das ist
     * die unangenehme, aber richtige Antwort: Ohne sie weiss niemand, ob ein Grundstueck
     * vergeben ist. Dass daraus keine Sperre wird, entscheidet der AUFRUFER - und das
     * gilt fuer JEDEN: {@link #darfReisen} laesst dann jeden hinein, {@link #darfLaden}
     * laesst dann jeden Laden entstehen, und der Startbericht sagt es. Eine
     * Wirtschaftsregel, die ausfaellt, darf nicht den Zugang kosten.
     *
     * <p><b>Wer einen dritten Riegel an diese Methode haengt, braucht denselben
     * Zweig</b> und darf {@code auflage} nicht unmittelbar fragen: Sie gibt bei
     * stummer Grundstuecksablage in JEDER Freistadt {@code OHNE_BEIDES} - also die
     * Vollsperre, die die zwei vorhandenen Riegel ausdruecklich abfangen.
     */
    public Auflage auflage(Parzelle stadt) {
        if (stadt == null || !stadt.istFreistadt()) {
            throw new IllegalArgumentException("Eine Auflage haben nur Freistaedte");
        }
        return auflageAus(stadt.hatRegeln(), hatStadtbuerger(stadt));
    }

    /**
     * Die Regel der Auflage aus ihren zwei Bedingungen [E43n] - die EINE Stelle fuer
     * {@link #auflage} und {@link #auflageJeStadt}, damit beide nie auseinanderlaufen.
     */
    private static Auflage auflageAus(boolean regeln, boolean buerger) {
        if (regeln && buerger) {
            return Auflage.ERFUELLT;
        }
        if (!regeln && !buerger) {
            return Auflage.OHNE_BEIDES;
        }
        return regeln ? Auflage.OHNE_BUERGER : Auflage.OHNE_REGELN;
    }

    /**
     * Ob diese Stadt mindestens einen Stadtbuerger hat.
     *
     * <p>Gefragt wird die ABLAGE und nicht eine Zahl an der Stadtzeile: Buergerschaft
     * ist nach Teil D abgeleitet und nie gespeichert, damit die Liste nicht veralten
     * kann. Hier zahlt sich das aus - es gibt keinen Zaehler, der falsch stehen koennte.
     *
     * <p>Ohne Ablage ist niemand Buerger, wie in {@link #istStadtbuerger} und mit
     * derselben Begruendung: Dann gibt es keine Grundstuecke, also auch keinen, dem
     * eines gehoert.
     */
    private boolean hatStadtbuerger(Parzelle stadt) {
        if (grundstuecke == null) {
            return false;
        }
        for (Grundstueck eines : grundstuecke.inStadt(stadt.id())) {
            if (Stadtbuergerschaft.istBuerger(stadt, eines.eigentuemer(), true)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Wie viele Stadtbuerger JEDE dieser Staedte hat, nach Nummer - fuer die Karte
     * [Plan 15 Zeile 18a; R3, K7-Fund 3].
     *
     * <p><b>EINE Abfrage fuer alle Staedte</b> ({@link Grundstuecksablage#alle}) und nicht
     * eine je Stadt: Der Kartenlauf fragt jede Minute im Hauptfaden, und bei sechzig
     * Freistaedten waeren das sechzig Gaenge zur Datenbank, auch ohne jede Aenderung.
     *
     * <p>Gerechnet nach DERSELBEN Regel wie die Liste von {@code /freistadt stadtbuerger}
     * ({@link Stadtbuergerschaft#aus}): Wer mehrere Grundstuecke hat, zaehlt einmal, der
     * Stadtbesitzer nicht. Ohne Grundstuecksablage ist es fuer jede Stadt 0, wie bei
     * {@link #hatStadtbuerger} und mit derselben Begruendung - dann wird nichts gefragt.
     *
     * @param welt    die Welt der Staedte, wie die Ablage sie fuehrt
     * @param staedte die Staedte, deren Zahl gebraucht wird
     */
    public Map<Long, Integer> buergerJeStadt(String welt, List<Parzelle> staedte) {
        Map<Long, Integer> zahlen = new HashMap<>();
        if (grundstuecke == null || staedte.isEmpty()) {
            for (Parzelle stadt : staedte) {
                zahlen.put(stadt.id(), 0);
            }
            return zahlen;
        }
        Map<Long, List<Grundstueck>> jeStadt = new HashMap<>();
        for (Grundstueck eines : grundstuecke.alle(welt)) {
            jeStadt.computeIfAbsent(eines.stadtId(), id -> new ArrayList<>()).add(eines);
        }
        for (Parzelle stadt : staedte) {
            zahlen.put(stadt.id(), Stadtbuergerschaft.aus(stadt,
                    jeStadt.getOrDefault(stadt.id(), List.of())).size());
        }
        return zahlen;
    }

    /**
     * Die Auflage JEDER dieser Freistaedte, nach Nummer - fuer den Verteiler [E43n,
     * Prueferbefund]. Dieselbe Antwort wie {@link #auflage} je Stadt, aber mit EINER
     * Abfrage fuer alle ({@link #buergerJeStadt}) statt einer je Stadt. Eine Nicht-Freistadt
     * fehlt in der Karte, wie {@link #auflage} sie abweist.
     *
     * @param welt    die Welt der Staedte, wie die Ablage sie fuehrt
     * @param staedte die Staedte, deren Auflage gebraucht wird
     */
    public Map<Long, Auflage> auflageJeStadt(String welt, List<Parzelle> staedte) {
        List<Parzelle> freistaedte = new ArrayList<>();
        for (Parzelle stadt : staedte) {
            if (stadt != null && stadt.istFreistadt()) {
                freistaedte.add(stadt);
            }
        }
        Map<Long, Integer> buerger = buergerJeStadt(welt, freistaedte);
        Map<Long, Auflage> stand = new HashMap<>();
        for (Parzelle stadt : freistaedte) {
            stand.put(stadt.id(), auflageAus(stadt.hatRegeln(),
                    buerger.getOrDefault(stadt.id(), 0) > 0));
        }
        return stand;
    }

    /**
     * Ob dieser Spieler in diese Stadt reisen darf.
     *
     * <p><b>Vier Wege hinein, und drei davon gelten immer:</b> Der EIGENTUEMER muss
     * immer hinein - sonst ist die Gruendung eine 400.000-Mark-Falle, denn eine frische
     * Stadt hat nie ein vergebenes Grundstueck, und er kaeme nicht hinein, um eines
     * zuzuschneiden. Ein MITBAUER wurde genau zum Bauen eingetragen. Und ein
     * STADTBUERGER hat sein Grundstueck bezahlt; ein bezahltes Grundstueck, das niemand
     * mehr betreten kann, weil ein Dritter das seine zurueckgekauft hat, waere der
     * schwerere Fehler. Fuer alle anderen gilt die Auflage.
     *
     * <p><b>Ohne Grundstuecksablage darf JEDER</b>, und der Startbericht sagt es. Die
     * sichere Richtung heisst hier nicht "weniger Schaden": Sie hiesse, dass in diesem
     * Lauf niemand in irgendeine Freistadt kommt - und der Riegel schuetzt dabei
     * nichts, denn der Bauschutz haengt nicht an ihm. Eine Auflage ist eine
     * Wirtschaftsregel und keine Schutzwache.
     *
     * @return {@link Auflage#ERFUELLT}, wenn er hinein darf; sonst der GRUND, der ihn
     *         draussen haelt - der Satz an den Spieler nennt ihn
     */
    public Auflage darfReisen(Parzelle stadt, UUID spieler) {
        if (!wirtschaft.werte().freistaedte().auflageTeleporter()) {
            return Auflage.ERFUELLT;
        }
        if (grundstuecke == null) {
            // Die Auflage ist in diesem Lauf nicht pruefbar - siehe das Javadoc. Der
            // Startbericht nennt das ausdruecklich; ohne diese Zeile waere es eine
            // Regel, die halb wirkt und nichts davon sagt.
            return Auflage.ERFUELLT;
        }
        if (spieler != null && (stadt.gehoert(spieler)
                || stadt.mitbauer().contains(spieler)
                || istStadtbuerger(stadt.welt(), stadt, spieler))) {
            return Auflage.ERFUELLT;
        }
        return auflage(stadt);
    }

    /**
     * Ob in dieser Stadt ein NEUER Kistenshop entstehen darf - der zweite Riegel.
     *
     * <p><b>Der Unterschied zu {@link #darfReisen} ist der wichtigste Satz hier: Es
     * gibt KEINE Ausnahme, auch nicht fuer den Stadtbesitzer.</b> Beim Teleporter muss
     * er hinein, sonst ist die Gruendung eine 400.000-Mark-Falle - er kaeme nicht in
     * seine eigene Stadt, um das erste Grundstueck zuzuschneiden. Hier sperrt ihn
     * nichts ein: Einen Regeltext setzt er mit einem Befehl, ein Grundstueck schneidet
     * er zu und bietet es an, und beides geht ohne einen einzigen Laden. Liesse man
     * ihn aus, duerfte er seine ganze Markthalle bauen und die Auflage nie erfuellen -
     * dann waere der Riegel ein Riegel gegen seine Buerger und nicht gegen die
     * Geisterstadt.
     *
     * <p><b>Ohne Grundstuecksablage faellt die Regel AUS und sperrt nicht</b>, genau wie
     * bei {@link #darfReisen} und aus einem schaerferen Grund: Ohne sie ist
     * {@link #auflage} nie {@code ERFUELLT}, denn Buergerschaft ist aus den
     * Grundstuecken abgeleitet. Ein Riegel, der das nicht abfaengt, verweigert bei
     * stummer Datenbank in JEDER Freistadt jeden neuen Kistenshop - eine
     * Wirtschaftsregel, die beim Ausfall zur Vollsperre wird.
     *
     * @param stadt die Stadt, in der die KISTE steht - nie {@code null}
     * @return {@link Auflage#ERFUELLT}, wenn der Shop entstehen darf; sonst der GRUND,
     *         den der Satz an den Spieler nennt
     */
    public Auflage darfLaden(Parzelle stadt) {
        if (wirtschaft.werte().freistaedte().auflageLadenrecht()) {
            if (grundstuecke == null) {
                // Siehe das Javadoc: Hier faellt die Regel aus, und der
                // Startbericht sagt es. Ohne diesen Zweig waere es die
                // Vollsperre.
                return Auflage.ERFUELLT;
            }
            Auflage substanz = auflage(stadt);
            if (!substanz.erfuellt()) {
                return substanz;
            }
        }
        // DAS STADTRECHT ZULETZT [Chat 27.11.2026]: "Stadt kauft einmal,
        // Auflage bleibt dazu". Erst die Substanz, dann das Geld - sonst zahlt
        // jemand und erfaehrt danach, dass ihm noch Regeln und ein Buerger
        // fehlen.
        return hatStadtrecht(stadt) ? Auflage.ERFUELLT : Auflage.OHNE_STADTRECHT;
    }

    // --- Teil E5: der Verfall -------------------------------------------------

    /**
     * Wie weit diese Stadt auf dem Weg zum Verfall ist.
     *
     * <p>Die EINE Frage fuer alle drei Leser - den taeglichen Lauf, den Beitritt und die
     * Liste. Dieses Buch fuegt der Rechnung in {@link Verfallsregel} genau eine Angabe
     * hinzu, die jene nicht holen kann: ob die Stadt einen Stadtbuerger hat. Dafuer
     * braucht es die Grundstuecke.
     *
     * <p><b>Ohne Grundstuecksablage gilt die Stadt als BEWOHNT</b> - und damit als
     * aktiv. Das ist die umgekehrte Richtung als bei {@link #auflage}, und es ist
     * dieselbe Lesart: Eine Wirtschaftsregel, die ausfaellt, darf nicht schaden. Dort
     * hiesse "niemand ist Buerger" eine Vollsperre, hier hiesse es, dass der taegliche
     * Lauf JEDE unbesuchte Stadt abraeumt, obwohl in der Haelfte Leute wohnen. Der
     * Startbericht sagt es.
     */
    public Verfallsregel.Stand verfallsstand(Parzelle stadt, LocalDate heute,
            ZoneId zone) {
        boolean bewohnt = grundstuecke == null || hatStadtbuerger(stadt);
        return Verfallsregel.stand(stadt, bewohnt,
                wirtschaft.werte().freistaedte().verfall(), heute, zone);
    }

    /** Wie viele Tage es noch bis zum Verfall sind - fuer den Satz an den Besitzer. */
    public long resttage(Parzelle stadt, LocalDate heute, ZoneId zone) {
        return Verfallsregel.resttage(stadt,
                wirtschaft.werte().freistaedte().verfall(), heute, zone);
    }

    /**
     * Setzt diese Stadt auf VERFALLEN - gerufen vom taeglichen Lauf.
     *
     * <p>Schreibt nur, wenn sie es noch nicht ist. Jeder Schreibvorgang leert den
     * Zwischenspeicher aller Parzellen, und ein Lauf, der taeglich denselben Zustand
     * neu setzt, leerte ihn fuer nichts.
     *
     * @return ob wirklich geschrieben wurde, und was beim Raeumen ihres Schmucks warf
     */
    public Verfall lasseVerfallen(Parzelle stadt) {
        if (stadt == null || !stadt.istFreistadt()) {
            throw new IllegalArgumentException("Verfallen koennen nur Freistaedte");
        }
        if (stadt.zustand() == Zustand.VERFALLEN) {
            return new Verfall(false, Optional.empty());
        }
        // Zustand und Stadtschuld in EINEM Zug [07.12.2026, Nutzer]: Die Schuld wird aus der
        // Stadtkasse getilgt, der Rest geht auf das Steuerkonto des Besitzers.
        zug.fuehreAus(() -> {
            lager.zustandSetzen(stadt.id(), Zustand.VERFALLEN);
            // Die Feste enden im selben Zug [E19]; die Erstattung bleibt in der Stadtkasse.
            stadtende.accept(stadt);
            buendnisende.accept(stadt);
            steuersperre.uebertrageStadtschuld(stadt);
            return null;
        });
        // DER SCHMUCK ENDET MIT DEM VERFALL [Entscheidung 3 vom 01.12.2026] - und zwar
        // NACH dem Zustand: Andersherum verloere bei einem Wurf eine Stadt, die weiterlebt,
        // ihre Ware. Wirft das Raeumen hier, behaelt die verfallene Stadt ihren Schmuck nur
        // bis zum Wecken: beleb raeumt ihn noch einmal, BEVOR sie aufwacht [37d]. Eine
        // wiederbelebte Stadt hat ihn also nie.
        wappenWeg(stadt.kasse());
        try {
            kosmetik.beendeStadt(stadt.kasse());
        } catch (RuntimeException | LinkageError fehler) {
            // Der Verfall ist geschrieben; der Schmuck bleibt stehen, die Karte zeigt nur
            // wache Staedte. Auch ein LinkageError (eine ausgetauschte Jar) endet hier:
            // Fiele er heraus, hielte der Lauf die Stadt fuer nicht verfallen, und der
            // Takt liefe in einen Fehler, den er nicht faengt. Der Lauf schreibt den
            // Fehlertyp ins Protokoll.
            return new Verfall(true, Optional.of(fehler));
        }
        return new Verfall(true, Optional.empty());
    }

    /**
     * Was aus einem Verfall wurde.
     *
     * @param geschrieben ob der Zustand wirklich gesetzt wurde - nein, wenn die Stadt
     *                    schon verfallen war
     * @param schmuck     was beim Raeumen ihres Schmucks warf; leer, wenn nichts warf.
     *                    Der Verfall steht trotzdem - der Lauf schreibt den Fehlertyp ins
     *                    Protokoll, und {@link #beleb} holt das Raeumen vor dem Wecken
     *                    nach [37d]
     */
    public record Verfall(boolean geschrieben, Optional<Throwable> schmuck) {
    }

    /**
     * Holt das Raeumen des Schmucks nach, das beim Verfall warf [43c] - gerufen vom
     * Verfallslauf mit wachsendem Abstand (Wachsabstand), bis es gelingt.
     *
     * <p><b>Nur, solange die Stadt FRISCH gelesen noch VERFALLEN ist.</b> Ist sie
     * inzwischen wach, hat {@link #beleb} den Schmuck VOR dem Wecken geraeumt, und was sie
     * seither traegt, hat ihr Besitzer neu gekauft - das darf kein Nachholen nehmen. Ist sie
     * weg, steht nichts mehr aus: Das Ende raeumt selbst, und eine Waise ist harmlos.
     *
     * @return leer, wenn nichts mehr aussteht; sonst, was beim Lesen oder Raeumen warf -
     *         dann versucht der naechste Takt es erneut
     */
    public Optional<Throwable> raeumeVerfallsschmuck(Parzelle stadt) {
        if (stadt == null || !stadt.istFreistadt()) {
            throw new IllegalArgumentException("Schmuck raeumen kann man nur einer Freistadt");
        }
        try {
            Optional<Parzelle> jetzt = lager.finde(stadt.welt(), stadt.x(), stadt.z());
            if (jetzt.isEmpty() || jetzt.get().id() != stadt.id()
                    || jetzt.get().zustand() != Zustand.VERFALLEN) {
                return Optional.empty();
            }
            kosmetik.beendeStadt(stadt.kasse());
        } catch (RuntimeException | LinkageError fehler) {
            return Optional.of(fehler);
        }
        return Optional.empty();
    }

    /**
     * Belebt eine verfallene Stadt wieder - gerufen, wenn ihr BESITZER darin steht.
     *
     * <p><b>Nur der Besitzer</b>, und das ist die Entscheidung: Ein Fremder, der durch
     * eine verfallene Stadt laeuft, belebte sie sonst fuer ihren abwesenden Besitzer
     * mit - und die Geisterstadt bliebe stehen, solange irgendjemand sie als Abkuerzung
     * benutzt. Ein Mitbauer ebenfalls nicht: Er wurde zum Bauen eingetragen, nicht zum
     * Erhalten.
     *
     * <p><b>Der Besuchsstempel faellt trotzdem fuer jeden</b> - das ist Teil E4 und
     * eine andere Frage. Eine verfallene Stadt, die jemand betritt, bekommt also ihren
     * Tag; aufwachen tut sie erst, wenn ihr Besitzer kommt. Ohne die Trennung waere der
     * Stempel eine Wiederbelebung durch Dritte auf Umwegen.
     *
     * <p><b>Erst der Schmuck, dann das Wecken</b> [37d]: Der Schmuck endet mit dem Verfall
     * (Entscheidung 3 vom 01.12.2026). Warf das Raeumen damals ({@link #lasseVerfallen}),
     * stuende er nach dem Wecken wieder auf der Karte. Darum raeumt das Wecken ihn hier
     * noch einmal - das Raeumen ist wiederholbar, ein zweites findet nichts. Wirft es auch
     * jetzt, bleibt die Stadt VERFALLEN, und der naechste Takt versucht es erneut: Eine
     * Stadt wacht nie mit Schmuck auf. Gekauft haben kann sie seit dem Verfall nichts -
     * Kauf und Anlegen von Stadtschmuck sagen in einer verfallenen Stadt ab.
     *
     * @return ob sie wirklich aufgewacht ist, und was beim Raeumen ihres Schmucks warf
     */
    public Wecken beleb(Parzelle stadt, UUID spieler) {
        if (stadt == null || !stadt.istFreistadt()) {
            throw new IllegalArgumentException("Beleben kann man nur eine Freistadt");
        }
        if (stadt.zustand() != Zustand.VERFALLEN || spieler == null
                || !stadt.gehoert(spieler)) {
            return Wecken.NEIN;
        }
        try {
            kosmetik.beendeStadt(stadt.kasse());
        } catch (RuntimeException | LinkageError fehler) {
            // Auch ein LinkageError endet hier - der Aufrufer ist der Minutentakt, und der
            // faengt nur Laufzeitfehler.
            return new Wecken(false, Optional.of(fehler));
        }
        lager.zustandSetzen(stadt.id(), Zustand.AKTIV);
        return new Wecken(true, Optional.empty());
    }

    /**
     * Was aus einem Weckversuch wurde [37d].
     *
     * @param aufgewacht ob die Stadt jetzt wieder aktiv ist
     * @param schmuck    was beim Raeumen ihres Schmucks warf - dann ist sie NICHT
     *                   aufgewacht; leer, wenn nichts warf
     */
    public record Wecken(boolean aufgewacht, Optional<Throwable> schmuck) {

        /** Nichts zu wecken: nicht verfallen, oder nicht ihr Besitzer. */
        public static final Wecken NEIN = new Wecken(false, Optional.empty());
    }

    // --- Teil E6: die Ladengebuehr --------------------------------------------

    /**
     * Was ein Laden dieser Stadt zahlt - und ob derjenige es kann.
     *
     * @param betrag     0, wenn die Gebuehr abgeschaltet ist
     * @param bezahlbar  ob sein Guthaben reicht. Bei Betrag 0 immer {@code true}
     */
    public record Ladengebuehr(long betrag, boolean bezahlbar) {

        /** Ob ueberhaupt etwas zu erheben ist. */
        public boolean faellt() {
            return betrag > 0L;
        }
    }

    /**
     * Prueft die EINMALIGE Ladengebuehr, ohne etwas zu buchen [Teil E6].
     *
     * <p><b>Getrennt vom Erheben</b>, und das ist die ganze Reihenfolge: Wer nicht
     * zahlen kann, soll keinen Shop bekommen UND kein Geld verlieren - also muss das
     * Nachsehen vor dem Schreiben kommen und das Abbuchen danach. Eine Methode, die
     * beides tut, liesse dem Aufrufer nur die Wahl zwischen "zahlt fuer einen Shop, der
     * nicht entsteht" und "bekommt einen Shop, ohne zu zahlen".
     */
    public Ladengebuehr pruefeLadengebuehr(Parzelle stadt, UUID wer) {
        long betrag = wirtschaft.werte().freistaedte().ladengebuehrAnlage();
        if (betrag <= 0L || wer == null) {
            return new Ladengebuehr(0L, true);
        }
        return new Ladengebuehr(betrag, kasse.guthaben(wer) >= betrag);
    }

    /**
     * Erhebt sie wirklich - vom Spieler in die Stadtkasse.
     *
     * <p>ZWEI Buchungen fuer eine Bewegung, wie ueberall in diesem Projekt: Ein Konto
     * traegt nur seine eigenen Zeilen. Beim Spieler eine Ausgabe, in der Stadt eine
     * Einnahme.
     *
     * <p>Beide Buchungen sind ein {@link Zug}.
     *
     * @return {@code false}, wenn das Abbuchen nicht ging - dann ist NICHTS gebucht
     */
    public boolean erhebeLadengebuehr(Parzelle stadt, UUID wer, long betrag) {
        if (betrag <= 0L) {
            return true;
        }
        return zug.fuehreAus(() -> {
            if (!kasse.abbuchen(wer, betrag, Buchungsgrund.FREISTADT_LADENGEBUEHR)) {
                return false;
            }
            stadtkasse.einzahlen(stadt, betrag, Buchungsgrund.STADTKASSE_LADENGEBUEHR);
            return true;
        });
    }

    // --- Teil E6: das Ende einer Stadt ----------------------------------------

    /** Wie ein Ende ausgegangen ist. */
    public enum Endebescheid {

        /** Die Stadt ist weg, das Geld ist ausgezahlt. */
        BEENDET,

        /** Hier steht keine Stadt (beim Aufgeben) oder den Namen gibt es nicht. */
        KEINE_STADT,

        /** Die Stadt eines anderen - nur ihr Besitzer gibt sie auf. */
        FREMDE_STADT,

        /**
         * In der Stadt gehoert noch jemand anderem ein Grundstueck.
         *
         * <p><b>Der Riegel, ohne den dieser Befehl ein Diebstahl waere</b>: Ein
         * Stadtbuerger hat sein Grundstueck BEZAHLT. Wer die Stadt darueber hinweg
         * aufloeste, naehme ihm Grund und Bauten und gaebe ihm nichts - und zwar fuer
         * eine Entscheidung, die ein anderer getroffen hat.
         *
         * <p>Es ist auch kein Verlust fuer den Besitzer: Eine Stadt mit Buergern
         * verfaellt nie, blockiert also kein Feld unnoetig, und wer sie wirklich
         * beenden will, kauft die Grundstuecke zuvor zurueck - das kann er.
         */
        NOCH_BUERGER,

        /**
         * Die Stadt hat Grundsteuerschuld - der Besitzer gibt sie erst nach
         * {@code /steuer zahlen} auf [Gutachten W1, 07.12.2026].
         *
         * <p>Aufgeben zahlt die ganze Stadtkasse aus, und das ist ein Abheben: Ohne diesen
         * Riegel umginge es die Abhebesperre, und die Schuld bliebe auf dem Konto einer
         * Stadt liegen, die es nicht mehr gibt - keine Erhebung faende sie je wieder. Nur
         * der Besitzerweg ist gesperrt; das Raeumen durch das Team bleibt offen, sonst
         * liesse sich eine verfallene Stadt mit Schuld nie mehr raeumen.
         */
        STEUERSCHULD,

        /** Eine Stoerung, und nichts ist geschehen: Die Stadt steht, kein Geld floss. */
        GESTOERT,

        /**
         * Das Festschreiben selbst scheiterte. Ob die Stadt beendet ist, weiss niemand -
         * aber Stadt, Grundstuecke und Geld gehen zusammen: Steht sie noch, ist nichts
         * geschehen; ist sie weg, ist alles ausgezahlt. Von Hand gleicht niemand etwas aus.
         */
        UNGEWISS
    }

    /**
     * Das Ergebnis eines Endes.
     *
     * @param erstattung was aus dem Gruendungspreis zurueckkam
     * @param kasse      was in der Stadtkasse lag und mit ausgezahlt wurde. Getrennt
     *                   genannt, damit der Satz beide Zahlen zeigen kann: Sonst liest
     *                   ein Besitzer eine Summe, die er nicht nachrechnen kann
     * @param schmuck    was beim Raeumen des Stadtschmucks warf; leer, wenn nichts warf.
     *                   Der Bescheid bleibt BEENDET
     * @param fehler     was warf - nur bei GESTOERT und UNGEWISS; der Befehl protokolliert es
     */
    public record Endeentscheid(Endebescheid bescheid, Optional<Parzelle> stadt,
                                long erstattung, long kasse, Optional<Throwable> schmuck,
                                Optional<Throwable> fehler) {

        /** Ein Ende, bei dem nichts warf - oder keines, weil nichts geschah. */
        public Endeentscheid(Endebescheid bescheid, Optional<Parzelle> stadt,
                             long erstattung, long kasse) {
            this(bescheid, stadt, erstattung, kasse, Optional.empty(), Optional.empty());
        }

        /** Ein Ende, das ein Wurf verhinderte - GESTOERT oder UNGEWISS. */
        public static Endeentscheid geworfen(Endebescheid bescheid, Optional<Parzelle> stadt,
                                             Throwable fehler) {
            return new Endeentscheid(bescheid, stadt, 0L, 0L, Optional.empty(),
                    Optional.of(fehler));
        }

        /** Was zusammen ausgezahlt wurde. */
        public long zusammen() {
            return erstattung + kasse;
        }
    }

    /**
     * Was diese Stadt bei ihrem Ende erstatten wuerde - fuer die Rueckfrage.
     *
     * <p>DIESELBE Rechnung, die {@code beende} anstellt, und darum eine Methode: Zeigte
     * die Rueckfrage eine andere Zahl als die Tat, waere das Bestaetigen eine
     * Unterschrift unter einen Betrag, der nicht gilt.
     *
     * <p>Vom EINGESETZTEN Preis der Zeile und nicht vom heutigen aus der Datei - die
     * Begruendung steht bei {@code Freistadtwerte.VORGABE_ERSTATTUNG}.
     */
    public long erstattungFuer(Parzelle stadt) {
        if (stadt == null || !stadt.istFreistadt()) {
            throw new IllegalArgumentException("Erstattet wird fuer eine Freistadt");
        }
        return Shopregel.gebuehrAuf(stadt.preis(),
                wirtschaft.werte().freistaedte().erstattungProzent());
    }

    /**
     * Der Besitzer gibt seine Stadt auf - am STANDORT, wie jeder Stadtbefehl.
     *
     * <p>Am Standort und nicht nach Namen: Was ein Gebiet betrifft, entscheidet man im
     * Gebiet. Und es ist der schaerfere Weg - wer vor seiner Stadt steht, verwechselt
     * sie nicht mit einer anderen gleichen Namens.
     */
    public Endeentscheid gibAuf(String welt, UUID spieler, int blockX, int blockZ) {
        Optional<Parzelle> stadt;
        try {
            stadt = stadtAn(welt, blockX, blockZ);
        } catch (RuntimeException fehler) {
            return Endeentscheid.geworfen(Endebescheid.GESTOERT, Optional.empty(), fehler);
        }
        if (stadt.isEmpty()) {
            return nichts(Endebescheid.KEINE_STADT);
        }
        if (spieler == null || !stadt.get().gehoert(spieler)) {
            return new Endeentscheid(Endebescheid.FREMDE_STADT, stadt, 0L, 0L);
        }
        // NACH der Besitzfrage, wie beim Abheben: Ein Fremder erfaehrt nichts von der
        // Schuld der Stadt.
        try {
            if (steuersperre.stadtGesperrt(stadt.get())) {
                return new Endeentscheid(Endebescheid.STEUERSCHULD, stadt, 0L, 0L);
            }
        } catch (RuntimeException fehler) {
            return Endeentscheid.geworfen(Endebescheid.GESTOERT, stadt, fehler);
        }
        return beende(stadt.get());
    }

    /**
     * Das Team raeumt eine Stadt - nach NAMEN, von irgendwo.
     *
     * <p>Nach Namen und nicht am Standort, anders als {@link #gibAuf}: Eine verfallene
     * Stadt zu betreten, um sie zu raeumen, waere der eine Weg, der sie vorher
     * aufwecken wuerde - der Besuchsstempel sieht jeden, der darin steht. Und ein
     * Teammitglied raeumt nicht dort, wo es gerade baut.
     *
     * <p><b>Die ERSTATTUNG geht an den BESITZER</b>, nicht an das Teammitglied. Das ist
     * der ganze Unterschied zum Aufgeben: Geraeumt wird fremdes Eigentum, und wer es
     * verliert, bekommt dafuer, was ihm zusteht - auch wenn er gerade nicht da ist.
     */
    public Endeentscheid raeume(String welt, String name) {
        Optional<Parzelle> stadt;
        try {
            stadt = staedte(welt).stream()
                    .filter(eine -> eine.name().equalsIgnoreCase(name))
                    .findFirst();
        } catch (RuntimeException fehler) {
            return Endeentscheid.geworfen(Endebescheid.GESTOERT, Optional.empty(), fehler);
        }
        if (stadt.isEmpty()) {
            return nichts(Endebescheid.KEINE_STADT);
        }
        return beende(stadt.get());
    }

    /**
     * Die eine Tat hinter beiden Wegen - in EINEM {@link Zug}.
     *
     * <p>Grundstuecke, Stadt, Erstattung und Kassengeld gehen zusammen oder gar nicht. Einen
     * Zustand, den ein Betreiber von Hand ausgleichen muesste, gibt es darum nicht.
     */
    private Endeentscheid beende(Parzelle stadt) {
        // DIE SHOPS GEHEN VOR DER STADT [I42 Nacharbeit, Nutzerentscheid 12.12.2026] -
        // nach der Buergerfrage (sonst gingen sie bei einer Stadt, die gar nicht endet)
        // und VOR dem Zug: Bleibt ein Shop stehen, bleibt die Stadt, und der naechste
        // Versuch baut erneut ab. Im Zug selbst wird die Buergerfrage noch einmal gestellt.
        try {
            if (fremdesGrundstueckIn(stadt)) {
                return new Endeentscheid(Endebescheid.NOCH_BUERGER, Optional.of(stadt),
                        0L, 0L);
            }
            if (!shopabbau.raeume(stadtgebiet(stadt), "Stadt " + stadt.name())) {
                return new Endeentscheid(Endebescheid.GESTOERT, Optional.of(stadt), 0L, 0L);
            }
        } catch (RuntimeException | LinkageError fehler) {
            return Endeentscheid.geworfen(Endebescheid.GESTOERT, Optional.of(stadt), fehler);
        }
        Endeentscheid ende;
        try {
            ende = zug.fuehreAus(() -> beendeImZug(stadt));
        } catch (Zug.Ungewiss fehler) {
            // UNGEWISS [09.12.2026, E15, Pruefer-14 Befund 2]: die Stadt FRISCH lesen - ist
            // sie weg, endet ihr Stadtwappen trotzdem; sonst bliebe das Bild fuer immer belegt.
            if (stadtWeg(stadt)) {
                wappenWeg(stadt.kasse());
            }
            return Endeentscheid.geworfen(Endebescheid.UNGEWISS, Optional.of(stadt), fehler);
        } catch (RuntimeException | LinkageError fehler) {
            return Endeentscheid.geworfen(Endebescheid.GESTOERT, Optional.of(stadt), fehler);
        }
        if (ende.bescheid() != Endebescheid.BEENDET) {
            return ende;
        }
        // Die Ausbaustufe geht per Fremdschluessel mit; hier nur der Zwischenspeicher.
        if (ausbau != null) {
            ausbau.vergiss(stadt.id());
        }
        // Der SCHMUCK endet mit der Stadt [Entscheidung 3 vom 01.12.2026], und erst NACH dem
        // Zug: Er soll kein Ende aufhalten. Scheitert er, bleibt eine Waise, und die ist
        // harmlos - die Kasse kehrt nie wieder, und die Karte liest nur lebende Staedte.
        wappenWeg(stadt.kasse());
        try {
            kosmetik.beendeStadt(stadt.kasse());
        } catch (RuntimeException | LinkageError fehler) {
            return new Endeentscheid(Endebescheid.BEENDET, ende.stadt(), ende.erstattung(),
                    ende.kasse(), Optional.of(fehler), Optional.empty());
        }
        return ende;
    }

    /**
     * Ob die Stadt nach einem ungewissen Ende wirklich weg ist [E15] - frisch aus dem Lager;
     * nicht lesbar heisst "vielleicht noch da", dann bleibt das Wappen (Handarbeit, Klage
     * beim Aufrufer).
     */
    private boolean stadtWeg(Parzelle stadt) {
        try {
            Optional<Parzelle> jetzt = lager.finde(stadt.welt(), stadt.x(), stadt.z());
            return jetzt.isEmpty() || jetzt.get().id() != stadt.id();
        } catch (RuntimeException | LinkageError fehler) {
            return false;
        }
    }

    private Endeentscheid beendeImZug(Parzelle stadt) {
        if (fremdesGrundstueckIn(stadt)) {
            return new Endeentscheid(Endebescheid.NOCH_BUERGER, Optional.of(stadt), 0L, 0L);
        }
        long erstattung = erstattungFuer(stadt);
        // DIE FESTE ENDEN MIT [E19]: geplante abgesagt und erstattet, laufende vorbei - VOR
        // der Schuld, so tilgt die Erstattung erst sie, der Rest geht mit der Kasse hinaus.
        stadtende.accept(stadt);
        // [A39] Die Stadt verlaesst ihr Buendnis im selben Zug - vor der Auszahlung der Kasse.
        buendnisende.accept(stadt);
        // DIE STADTSCHULD ZUERST [07.12.2026, Nutzer]: aus der Stadtkasse getilgt, der Rest
        // auf das Steuerkonto des Besitzers - im selben Zug, sonst verwaiste sie mit der
        // Stadtzeile. Erst danach wird ausgezahlt, was in der Kasse uebrig ist.
        steuersperre.uebertrageStadtschuld(stadt);
        // Das Guthaben der Stadtkasse geht MIT: Der Weg zu ihrem Konto fuehrt ueber die
        // Stadtzeile - ohne sie kaeme niemand mehr daran.
        long kassenstand = stadtkasse.stand(stadt);
        // Die Grundstuecke des BESITZERS zuerst, der Fremdschluessel verlangt es. Fremde
        // gibt es hier keine mehr.
        if (grundstuecke != null) {
            for (Grundstueck eigenes : grundstuecke.inStadt(stadt.id())) {
                grundstuecke.entfernen(eigenes.id());
            }
        }
        if (!lager.entfernen(stadt.id())) {
            // Ein ungewisser Versuch davor kann erst JETZT festgeschrieben sein: Gelesen
            // wurde die Stadt noch, geloescht hat sie jener - und jener hat schon gezahlt.
            return nichts(Endebescheid.KEINE_STADT);
        }
        if (erstattung > 0L) {
            kasse.gutschreiben(stadt.eigentuemer(), erstattung,
                    Buchungsgrund.FREISTADT_AUFGEGEBEN);
        }
        if (kassenstand > 0L) {
            zahleAus(stadt, stadt.eigentuemer(), kassenstand);
        }
        return new Endeentscheid(Endebescheid.BEENDET, Optional.of(stadt), erstattung,
                kassenstand);
    }

    /** Vom Konto der Stadt zum Spieler - nur in einem {@link Zug}. */
    private void zahleAus(Parzelle stadt, UUID spieler, long betrag) {
        if (!stadtkasse.abbuchen(stadt, betrag, Buchungsgrund.STADTKASSE_ABGEHOBEN)) {
            // Der Stand ist gerade gelesen. Sagt die Kasse trotzdem nein, nimmt der Wurf den
            // ganzen Zug zurueck - sonst haette der Spieler Geld, das die Stadt noch hat.
            throw new IllegalStateException("Die Stadtkasse gab " + betrag
                    + " Mark nicht her: Konto " + stadt.kasse());
        }
        kasse.gutschreiben(spieler, betrag, Buchungsgrund.STADTKASSE_AUSGEZAHLT);
    }

    /**
     * Ob in dieser Stadt ein Grundstueck jemand ANDEREM als dem Besitzer gehoert.
     *
     * <p>Ohne Ablage gilt: NEIN - und das ist hier die sichere Richtung nach unten.
     * Wer nicht wissen kann, ob jemand ein Grundstueck hat, soll keine Stadt
     * aufloesen... aber ohne Ablage gibt es auch keine Grundstuecke, die verloren gehen
     * koennten: Jede Zeile darueber ist unlesbar, also kann der Befehl keine zerstoeren.
     * Die Stadt selbst gehoert dem, der sie aufgibt.
     */
    private boolean fremdesGrundstueckIn(Parzelle stadt) {
        if (grundstuecke == null) {
            return false;
        }
        for (Grundstueck eines : grundstuecke.inStadt(stadt.id())) {
            if (!stadt.gehoert(eines.eigentuemer())) {
                return true;
            }
        }
        return false;
    }

    private static Endeentscheid nichts(Endebescheid bescheid) {
        return new Endeentscheid(bescheid, Optional.empty(), 0L, 0L);
    }

    // --- Teil E2: der Regeltext -----------------------------------------------

    /** Wie ein Regelzug ausgegangen ist. */
    public enum Regelbescheid {

        /** Die Regeln stehen jetzt. */
        GESETZT,

        /** Die Regeln sind weg - der Weg zurueck in den Anfangszustand. */
        GELOESCHT,

        /** Genau dieser Text stand schon da. */
        SCHON_SO,

        /** Es gab gar keine Regeln, und geloescht werden sollte. */
        WAR_SCHON_LEER,

        /** Der Text ist laenger als erlaubt. */
        ZU_LANG,

        /**
         * Der Text zeigt nichts oder traegt ein Zeichen, das dort nicht hingehoert
         * [10.12.2026, Schlusspruefer]: nur geschuetzte Leerzeichen oder Fueller, ein
         * Umkehr- oder Steuerzeichen, ein Abschnittszeichen. Die Regel dafuer steht in
         * {@link Klartext#eingabeBrauchbar}.
         */
        UNBRAUCHBAR,

        /** Hier steht keine Stadt. */
        KEINE_STADT,

        /** Die Stadt gehoert einem anderen. */
        FREMDE_STADT,

        /** Die Ablage war stumm. */
        GESTOERT
    }

    /**
     * Das Ergebnis eines Regelzuges.
     *
     * @param stadt die Stadt, um die es ging - bei KEINE_STADT leer. Sie traegt den
     *              Text, wie er NACHHER ist; ein vom Aufrufer nachgebauter Stand war in
     *              Teil C3 schon einmal der Fund
     */
    public record Regelentscheid(Regelbescheid bescheid, Optional<Parzelle> stadt) {
    }

    /**
     * Den Regeltext einer Stadt setzen oder loeschen - am STANDORT des Spielers.
     *
     * <p>Am Standort und nur fuer den Eigentuemer, wie {@link #setzeRecht}: Was in einem
     * Gebiet gilt, stellt man im Gebiet ein, und was Besucher dort lesen, entscheidet,
     * wem es gehoert. Nicht einmal ein Mitbauer - er wurde zum Bauen eingetragen.
     *
     * <p><b>Die Laenge wird HIER geprueft und nicht erst in {@link Parzelle}</b>, obwohl
     * der Riegel dort auch steht: Dieser Weg fuehrt zu einem Spieler, und ein Spieler
     * soll einen Satz lesen und keine Ausnahme ausloesen. Der Riegel in Parzelle bleibt
     * trotzdem - er faengt jeden anderen Weg, auch den, den heute noch niemand gebaut
     * hat.
     *
     * @param text der neue Text; {@code null} oder leer LOESCHT die Regeln. Das ist der
     *             Weg zurueck in den Anfangszustand - ohne ihn koennte ein
     *             Stadtbesitzer eine Regel aufstellen und nie zurueckziehen
     */
    public Regelentscheid setzeRegeln(String welt, UUID spieler, int blockX, int blockZ,
                                      String text) {
        boolean loeschen = text == null || text.isBlank();
        if (!loeschen && text.length() > Parzelle.REGELN_GROESSTENS) {
            // VOR dem Blick in die Ablage: Wer sich verschreibt, soll das nicht erst
            // erfahren, nachdem die Datenbank gefragt wurde - dieselbe Sortierung nach
            // Kosten wie bei gruende().
            return new Regelentscheid(Regelbescheid.ZU_LANG, Optional.empty());
        }
        if (!loeschen && !Klartext.eingabeBrauchbar(text, 1, Parzelle.REGELN_GROESSTENS)) {
            // DIE ZENTRALE REGEL fuer jede Eingabe, die ein anderer liest [10.12.2026,
            // Schlusspruefer]. isBlank kennt weder das geschuetzte Leerzeichen noch einen
            // Fueller: Drei davon standen sonst als Regeltext da, erfuellten die Auflage
            // und zeigten dem Besucher nichts; ein Umkehrzeichen drehte seine Zeile.
            return new Regelentscheid(Regelbescheid.UNBRAUCHBAR, Optional.empty());
        }
        Optional<Parzelle> stadt;
        try {
            stadt = stadtAn(welt, blockX, blockZ);
        } catch (RuntimeException fehler) {
            return new Regelentscheid(Regelbescheid.GESTOERT, Optional.empty());
        }
        if (stadt.isEmpty()) {
            return new Regelentscheid(Regelbescheid.KEINE_STADT, Optional.empty());
        }
        Parzelle hier = stadt.get();
        if (spieler == null || !hier.gehoert(spieler)) {
            return new Regelentscheid(Regelbescheid.FREMDE_STADT, stadt);
        }
        // Gefragt wird die gespeicherte Zeile und nicht hatRegeln [10.12.2026,
        // Schlusspruefer]: Ein frueher gespeicherter Text nur aus Fuellern zaehlt nicht
        // als Regel, soll sich aber loeschen lassen - sonst bliebe er fuer immer stehen.
        // Beide Lager machen aus Leerraum KEINE_REGELN, also heisst null hier leer.
        if (loeschen && hier.regeln() == Parzelle.KEINE_REGELN) {
            return new Regelentscheid(Regelbescheid.WAR_SCHON_LEER, stadt);
        }
        if (!loeschen && text.equals(hier.regeln())) {
            // Kein Schreibzug fuer nichts - dieselbe Entscheidung wie SCHON_SO bei den
            // Buergerrechten. Und ein Satz darueber, damit der Besitzer nicht glaubt,
            // sein Text sei angekommen und etwas anderes stehe da.
            return new Regelentscheid(Regelbescheid.SCHON_SO, stadt);
        }
        String neu = loeschen ? Parzelle.KEINE_REGELN : text;
        try {
            lager.regelnSetzen(hier.id(), neu);
        } catch (RuntimeException fehler) {
            return new Regelentscheid(Regelbescheid.GESTOERT, stadt);
        }
        return new Regelentscheid(
                loeschen ? Regelbescheid.GELOESCHT : Regelbescheid.GESETZT,
                Optional.of(hier.mitRegeln(neu)));
    }

    // --- Teil E1: die Stadtkasse ----------------------------------------------

    /** Wie ein Abhebezug ausgegangen ist. */
    public enum Kassenbescheid {

        /** Abgehoben - das Geld ist beim Spieler. */
        ABGEHOBEN,

        /** Hier steht keine Stadt. */
        KEINE_STADT,

        /** Die Stadt gehoert einem anderen. */
        FREMDE_STADT,

        /** So viel liegt nicht in der Kasse. */
        ZU_WENIG,

        /** Die Stadt hat Grundsteuerschuld - Abheben gesperrt, Einzahlen frei [06.12.2026]. */
        STEUERSCHULD,

        /** Eine Stoerung - abgehoben ist nichts. */
        GESTOERT,

        /** Ob es durchging, weiss niemand - beide Konten gehen aber zusammen. */
        UNGEWISS
    }

    /**
     * Das Ergebnis eines Abhebezuges.
     *
     * @param stadt   die Stadt, um die es ging - bei KEINE_STADT leer
     * @param betrag  was BEWEGT wurde; bei jedem Bescheid ausser ABGEHOBEN eine 0
     * @param stand   was NACHHER in der Kasse liegt - ausser bei UNGEWISS, da ist es der
     *                Stand davor. Zurueckgegeben und nicht vom
     *                Aufrufer nachgefragt: Ein zweiter Blick in die Kasse koennte
     *                etwas anderes sehen, und der Satz an den Spieler wuerde dann eine
     *                Zahl nennen, die zu seiner Buchung nicht passt
     * @param fehler  was warf - nur bei GESTOERT und UNGEWISS; der Befehl protokolliert es
     */
    public record Kassenentscheid(Kassenbescheid bescheid, Optional<Parzelle> stadt,
                                  long betrag, long stand, Optional<Throwable> fehler) {

        public Kassenentscheid(Kassenbescheid bescheid, Optional<Parzelle> stadt,
                               long betrag, long stand) {
            this(bescheid, stadt, betrag, stand, Optional.empty());
        }

        private static Kassenentscheid geworfen(Kassenbescheid bescheid,
                                                Optional<Parzelle> stadt, long stand,
                                                Throwable fehler) {
            return new Kassenentscheid(bescheid, stadt, 0L, stand, Optional.of(fehler));
        }
    }

    /**
     * Geld aus der Stadtkasse nehmen - am STANDORT des Spielers.
     *
     * <p>Am Standort und nur fuer den Eigentuemer, wie {@link #setzeRecht}: Die Kasse
     * gehoert der Stadt, und ueber ihr Geld entscheidet, wem die Stadt gehoert. Nicht
     * einmal ein Mitbauer darf das - er wurde zum Bauen eingetragen, nicht zum
     * Wirtschaften.
     *
     * <p>Abbuchen und Gutschreiben sind EIN {@link Zug}: Das Geld liegt danach auf genau
     * einem der beiden Konten.
     *
     * @param betrag was abgehoben werden soll, ohne Vorzeichen
     */
    public Kassenentscheid hebeAb(String welt, UUID spieler, int blockX, int blockZ,
                                  long betrag) {
        Kasse.pruefeBetrag(betrag);
        Optional<Parzelle> stadt;
        try {
            stadt = stadtAn(welt, blockX, blockZ);
        } catch (RuntimeException fehler) {
            return Kassenentscheid.geworfen(Kassenbescheid.GESTOERT, Optional.empty(), 0L,
                    fehler);
        }
        if (stadt.isEmpty()) {
            return new Kassenentscheid(Kassenbescheid.KEINE_STADT, Optional.empty(), 0L,
                    0L);
        }
        Parzelle hier = stadt.get();
        long stand;
        try {
            stand = stadtkasse.stand(hier);
        } catch (RuntimeException fehler) {
            return Kassenentscheid.geworfen(Kassenbescheid.GESTOERT, stadt, 0L, fehler);
        }
        // DIE BESITZFRAGE NACH dem Stand, und das ist Absicht: Der Satz an einen
        // Fremden nennt den Namen der Stadt und ihren Besitzer, nicht ihr Guthaben -
        // aber der Stand wird fuer den Zweig darunter ohnehin gebraucht, und zwei
        // Abfragen waeren zwei Antworten auf dieselbe Frage.
        if (spieler == null || !hier.gehoert(spieler)) {
            return new Kassenentscheid(Kassenbescheid.FREMDE_STADT, stadt, 0L, 0L);
        }
        // NACH der Besitzfrage: Ein Fremder erfaehrt nichts von der Schuld der Stadt.
        try {
            if (steuersperre.stadtGesperrt(hier)) {
                return new Kassenentscheid(Kassenbescheid.STEUERSCHULD, stadt, 0L, stand);
            }
        } catch (RuntimeException fehler) {
            return Kassenentscheid.geworfen(Kassenbescheid.GESTOERT, stadt, 0L, fehler);
        }
        if (betrag > stand) {
            // Die Zahl kommt MIT: Ein Spieler soll ausrechnen koennen, was fehlt -
            // dieselbe Entscheidung wie bei ZU_WENIG_MARK im Grundstueckskauf.
            return new Kassenentscheid(Kassenbescheid.ZU_WENIG, stadt, 0L, stand);
        }
        try {
            zug.fuehreAus(() -> {
                zahleAus(hier, spieler, betrag);
                return true;
            });
        } catch (Zug.Ungewiss fehler) {
            return Kassenentscheid.geworfen(Kassenbescheid.UNGEWISS, stadt, stand, fehler);
        } catch (RuntimeException | LinkageError fehler) {
            return Kassenentscheid.geworfen(Kassenbescheid.GESTOERT, stadt, stand, fehler);
        }
        return new Kassenentscheid(Kassenbescheid.ABGEHOBEN, stadt, betrag,
                stand - betrag);
    }

    /**
     * Das naechste freie Stadtfeld - oder keins mehr.
     *
     * <p>Von innen nach aussen vergeben, Ring um Ring um das Ankunftsfeld: Die ersten
     * Staedte liegen dann beieinander statt verstreut ueber 5.792 Bloecke. Das kostet
     * nichts - man kann ohnehin nicht hinuebersehen - und spart der Welt die Chunks
     * dazwischen, denn erzeugt wird nur, wo jemand ist.
     *
     * <p>Gefragt wird die {@link Feldgrenze} und nicht die Zahl aus der
     * Einstellungsdatei. Die ist ein WUNSCH: Aus 6000 werden 20 Felder je Achse. Wer das
     * ueberspringt, verkauft eine Stadt, deren Mitte vor der eigenen Weltgrenze liegt -
     * der Besitzer kaeme nie hinein.
     *
     * <p>In Java gesucht und nicht mit wiederholten Schreibversuchen: Bei dreihundert
     * vergebenen Feldern waeren das dreihundert fehlgeschlagene INSERTs, jeder mit
     * seinem eigenen Rundlauf zur Datenbank. Der eindeutige Schluessel bleibt trotzdem
     * der Riegel - diese Suche ist die Abkuerzung, nicht die Sicherung.
     */
    private Optional<int[]> freiesFeld(List<Parzelle> vorhandene) {
        // Die Ringsuche selbst steht seit dem 18.11.2026 in Feldfenster - das Wolkenbuch
        // braucht sie Zeile fuer Zeile genauso, und zwei Abschriften waeren zwei Orte,
        // an denen die Reihenfolge der Ringe auseinanderlaeuft.
        return grenze.fenster().freiesFeld(
                vorhandene.stream().map(stadt -> new int[] {stadt.x(), stadt.z()})
                        .toList(),
                Stadtfeldplan.ANKUNFTSFELD);
    }

    /**
     * Die Art einer Einheit, die ein vergebenes Grundstueck ist.
     *
     * <p>Als Konstante, weil die Grundstuecke in einer EIGENEN Tabelle zaehlen und
     * darum keine {@link Art} tragen - anders als eine {@link Parzelle}, die ihre Art
     * selbst kennt. Genau diese zwei Zaehler sind der Grund, warum eine
     * {@link Einheit} ihre Art mitfuehrt.
     */
    public static final String ART_GRUNDSTUECK = "grundstueck";

    /** Die Art des Aussenrings einer Stadt [C1] - die Nummer ist die der Stadt. */
    public static final String ART_AUSBAU_RAND = "ausbau-rand";

    /**
     * Welche Einheit diesen Block regelt - OHNE Spieler.
     *
     * <p><b>Die Frage der Weltregeln</b>, siehe {@link Zustaendigkeit}: Ein Lavastrom
     * hat keinen Spieler, muss aber wissen, ob er eine Besitzgrenze ueberschreitet.
     *
     * <p><b>Dieselbe Rangfolge wie {@link #darfBauen}, und darum steht sie hier:</b>
     * Erst die Leere, dann Grenze und Ankunftsfeld, dann die Stadt - und zuletzt
     * STICHT DAS GRUNDSTUECK DIE STADT. Eine zweite Fassung dieser Reihenfolge in
     * einer Wache liefe eines Tages auseinander, und dann waere eine von beiden
     * falsch.
     *
     * <p><b>Art UND Nummer</b>, nicht die Nummer allein: Grundstueck und Stadtfeld
     * zaehlen in verschiedenen Tabellen, beide ab 1. Die Begruendung steht an
     * {@link Einheit}.
     *
     * <p><b>Der Zustand wird NICHT gefragt</b>, anders als in {@code darfBauen}: Eine
     * verfallene Stadt ist trotzdem jemandes Bau. Dass dort niemand mehr bauen darf,
     * heisst nicht, dass Lava hineinlaufen soll - sie kann wieder vergeben werden,
     * und dann liegt ein Krater darin.
     *
     * <p>Eine Stoerung der Ablage wird NICHT gefangen - wie bei {@code darfBauen} und
     * aus demselben Grund: Der Aufrufer bricht ab. Siehe {@link Zustaendigkeit}.
     */
    public Optional<Einheit> zustaendigeEinheit(String welt, int blockX,
                                                int blockZ) {
        if (plan.feldBei(blockX, blockZ) != Stadtfeldplan.Feld.STADTFELD) {
            return Optional.empty();
        }
        int feldX = plan.feldNummer(blockX);
        int feldZ = plan.feldNummer(blockZ);
        if (!grenze.enthaeltFeld(feldX, feldZ)
                || plan.istAnkunftsfeld(feldX, feldZ)) {
            return Optional.empty();
        }
        Optional<Parzelle> stadt = lager.finde(welt, feldX, feldZ);
        if (stadt.isEmpty()) {
            return Optional.empty();
        }
        if (grundstuecke != null) {
            Optional<Grundstueck> darauf =
                    grundstueckDieser(stadt.get(), welt, blockX, blockZ);
            if (darauf.isPresent()) {
                return Optional.of(
                        new Einheit(ART_GRUNDSTUECK, darauf.get().id()));
            }
        }
        // DER AUSSENRING [C1] ist eine eigene Einheit - NACH dem Grundstueck, wie in
        // darfBauen: Sonst schoebe ein Kolben am Rand Bloecke hinaus oder liefe Lava
        // hinein, wo der Riegel AUSSERHALB_AUSBAU nur die Hand sperrt.
        if (ausbau != null && !ausbau.nutzbarerBlock(stadt.get(), blockX, blockZ)) {
            return Optional.of(new Einheit(ART_AUSBAU_RAND, stadt.get().id()));
        }
        // Die Art kommt aus der ZEILE und nicht aus einer Konstante hier: Eine
        // Parzelle kennt ihre Art selbst, und Markstadt, Freistaedte, Werder und
        // Wolken teilen dasselbe Lager - die Nummern sind damit ohnehin
        // unterscheidbar, und die Art sagt zusaetzlich, WAS da liegt.
        return Optional.of(new Einheit(stadt.get().art().schluessel(),
                stadt.get().id()));
    }

    /**
     * Hat diese Stadt das Stadtrecht gekauft?
     *
     * <p><b>Die BUCHUNG ist der Nachweis</b>, und darum steht das Stadtrecht nicht
     * als Spalte an der Parzelle: Gekauft heisst "es gibt eine Buchung des Grundes
     * {@link Buchungsgrund#STADTRECHT} auf die Stadtkasse". Eine eigene Spalte waere
     * ein zweiter Ort fuer dieselbe Tatsache - und im Buch stuende das Geld dann
     * ohne Grund.
     *
     * <p><b>Bei Preis 0 wird gar nicht gefragt</b>, und das ist kein Entgegenkommen,
     * sondern notwendig: Eine Buchung ueber 0 Mark summiert sich zu 0, und die Stadt
     * saehe fuer immer unbezahlt aus. Ein Betreiber, der 0 eintraegt, will die Regel
     * nicht - siehe {@link Freistadtwerte#VORGABE_STADTRECHT_PREIS}.
     *
     * <p>Gefragt wird {@code != 0} und nicht ein Vorzeichen: Eine Ausgabe steht
     * NEGATIV im Buch, und ein {@code > 0} faende sie nie.
     *
     * <p>Faellt die Kasse aus, wirft sie durch - wie {@code darfBauen} und aus
     * demselben Grund: Der Aufrufer entscheidet, und er entscheidet NEIN.
     */
    public boolean hatStadtrecht(Parzelle stadt) {
        if (stadt == null || !stadt.istFreistadt()) {
            throw new IllegalArgumentException("Ein Stadtrecht haben nur"
                    + " Freistaedte");
        }
        if (wirtschaft.werte().freistaedte().stadtrechtPreis() <= 0L) {
            return true;
        }
        // Gefragt wird ueber die Stadtkasse und nicht mit stadt.kasse(): Jene Methode
        // bildet das Konto an EINER Stelle (Stadtkasse.konto) - eine Stadt ohne
        // eigene Kassenkennung bekommt dort die abgeleitete.
        return stadtkasse.summeSeit(stadt, java.time.Instant.EPOCH,
                Buchungsgrund.STADTRECHT) != 0L;
    }

    // --- Das Stadtrecht kaufen [Chat 27.11.2026] ------------------------------

    /** Wie ein Kauf des Stadtrechts ausgegangen ist. */
    public enum Stadtrechtbescheid {

        /** Gekauft - ab jetzt darf in dieser Stadt gehandelt werden. */
        GEKAUFT,

        /** Hier steht keine Freistadt. */
        KEINE_STADT,

        /** Die Stadt gehoert einem anderen. */
        FREMDE_STADT,

        /** Die Stadt hat es schon - ein zweites Mal zahlt niemand. */
        SCHON_GEKAUFT,

        /**
         * Der Betreiber hat den Preis auf 0 gestellt - es ist nicht noetig.
         *
         * <p>Ein eigener Bescheid und nicht {@link #SCHON_GEKAUFT}: Jener sagt "du
         * hast bezahlt", dieser "hier zahlt niemand". Wer das zweite liest und das
         * erste erwartet, sucht eine Buchung, die es nie gab.
         */
        NICHT_NOETIG,

        /** So viel liegt nicht in der Stadtkasse. */
        ZU_WENIG,

        /** Die Stadt hat Grundsteuerschuld - Neukaufsperre [06.12.2026, Nutzer B1]. */
        STEUERSCHULD,

        /** Die Ablage oder die Kasse war stumm. */
        GESTOERT
    }

    /**
     * Das Ergebnis eines Kaufs.
     *
     * @param stadt  die Stadt, um die es ging - bei KEINE_STADT leer
     * @param preis  was das Recht kostet; auch bei ZU_WENIG gefuellt, damit der Satz
     *               die Zahl nennen kann
     * @param stand  was NACHHER in der Kasse liegt. Zurueckgegeben und nicht vom
     *               Aufrufer nachgefragt - dieselbe Begruendung wie beim
     *               {@link Kassenentscheid}: Ein zweiter Blick koennte etwas
     *               anderes sehen
     */
    public record Stadtrechtentscheid(Stadtrechtbescheid bescheid,
                                      Optional<Parzelle> stadt, long preis,
                                      long stand) {
    }

    /**
     * Das Stadtrecht fuer die Stadt an dieser Stelle kaufen.
     *
     * <p><b>Aus der STADTKASSE und nicht aus der Tasche des Besitzers:</b> Die Stadt
     * kauft das Recht, nicht er. Verkauft er sie, geht es mit - und genau dafuer
     * haengt der Nachweis an der Kasse und nicht am Spieler.
     *
     * <p>Die Reihenfolge der Riegel ist die von {@link #hebeAb}, und aus demselben
     * Grund: erst die Stadt, dann der Stand, dann der Besitz - der Satz an einen
     * Fremden nennt nie das Guthaben.
     *
     * <p><b>SCHON_GEKAUFT vor ZU_WENIG</b>, und das ist wichtig: Eine Stadt, die das
     * Recht hat und gerade kein Geld, soll nicht "zu wenig" lesen. Sonst zahlt der
     * Besitzer ein zweites Mal ein, um etwas zu kaufen, das er hat.
     */
    public Stadtrechtentscheid kaufeStadtrecht(String welt, UUID spieler,
                                               int blockX, int blockZ) {
        long preis = wirtschaft.werte().freistaedte().stadtrechtPreis();
        Optional<Parzelle> stadt;
        try {
            stadt = stadtAn(welt, blockX, blockZ);
        } catch (RuntimeException fehler) {
            return new Stadtrechtentscheid(Stadtrechtbescheid.GESTOERT,
                    Optional.empty(), preis, 0L);
        }
        if (stadt.isEmpty()) {
            return new Stadtrechtentscheid(Stadtrechtbescheid.KEINE_STADT,
                    Optional.empty(), preis, 0L);
        }
        Parzelle hier = stadt.get();
        long stand;
        boolean schon;
        try {
            stand = stadtkasse.stand(hier);
            schon = hatStadtrecht(hier);
        } catch (RuntimeException fehler) {
            return new Stadtrechtentscheid(Stadtrechtbescheid.GESTOERT, stadt,
                    preis, 0L);
        }
        if (spieler == null || !hier.gehoert(spieler)) {
            return new Stadtrechtentscheid(Stadtrechtbescheid.FREMDE_STADT, stadt,
                    preis, 0L);
        }
        if (preis <= 0L) {
            // Der Betreiber hat die Regel abgeschaltet. hatStadtrecht gibt dann
            // ohnehin true - ein Kauf waere ein Griff in die Kasse fuer nichts.
            return new Stadtrechtentscheid(Stadtrechtbescheid.NICHT_NOETIG, stadt,
                    0L, stand);
        }
        if (schon) {
            return new Stadtrechtentscheid(Stadtrechtbescheid.SCHON_GEKAUFT, stadt,
                    preis, stand);
        }
        try {
            if (steuersperre.stadtGesperrt(hier)) {
                return new Stadtrechtentscheid(Stadtrechtbescheid.STEUERSCHULD, stadt,
                        preis, stand);
            }
        } catch (RuntimeException fehler) {
            return new Stadtrechtentscheid(Stadtrechtbescheid.GESTOERT, stadt, preis, 0L);
        }
        if (preis > stand) {
            // Die Zahl kommt MIT: Der Besitzer soll ausrechnen koennen, was fehlt.
            return new Stadtrechtentscheid(Stadtrechtbescheid.ZU_WENIG, stadt, preis,
                    stand);
        }
        try {
            if (!stadtkasse.abbuchen(hier, preis, Buchungsgrund.STADTRECHT)) {
                // Zwischen Lesen und Abbuchen hat sich der Stand geaendert - eine
                // Ladengebuehr derselben Stadt kann dazwischenkommen. Die Antwort
                // ist dieselbe wie oben, mit dem NEUEN Stand.
                return new Stadtrechtentscheid(Stadtrechtbescheid.ZU_WENIG, stadt,
                        preis, stadtkasse.stand(hier));
            }
            return new Stadtrechtentscheid(Stadtrechtbescheid.GEKAUFT, stadt, preis,
                    stadtkasse.stand(hier));
        } catch (RuntimeException fehler) {
            return new Stadtrechtentscheid(Stadtrechtbescheid.GESTOERT, stadt, preis,
                    stand);
        }
    }

    // --- Die Ausbaustufen [07.12.2026, C1] ------------------------------------

    /** Wie ein Ausbau ausgegangen ist. */
    public enum Ausbaubescheid {
        /** Ausgebaut - die Stadt steht eine Stufe hoeher. */
        AUSGEBAUT,
        /** Nur angesehen - Stufe, naechste Stufe und Preis. */
        STAND,
        /** Der Ausbau ist abgeschaltet (leere Stufenliste). */
        AUS,
        /** Hier steht keine Freistadt. */
        KEINE_STADT,
        /** Die Stadt gehoert einem anderen - nur ihr Besitzer baut aus. */
        FREMDE_STADT,
        /** Die Stadt steht schon auf der hoechsten Stufe. */
        HOECHSTSTUFE,
        /**
         * Die bestaetigte Stufe ist nicht (mehr) die naechste - ein zweites, schnelles
         * Bestaetigen oder ein Ausbau dazwischen. Nichts ist gebucht.
         */
        STUFE_VERALTET,
        /** So viel liegt nicht in der Stadtkasse. */
        ZU_WENIG,
        /** Die Stadt hat Grundsteuerschuld - Neukaufsperre. */
        STEUERSCHULD,
        /** Die Ablage oder die Kasse war stumm. Nichts ist gebucht. */
        GESTOERT,
        /** Ob der Ausbau festgeschrieben ist, weiss niemand. Geld und Stufe gehen zusammen. */
        UNGEWISS
    }

    /**
     * Das Ergebnis.
     *
     * @param stufe die Stufe NACHHER (bei AUSGEBAUT die neue, sonst die jetzige)
     * @param preis was die naechste Stufe kostet - 0, wenn es keine gibt
     * @param stand was nachher in der Stadtkasse liegt
     */
    public record Ausbauentscheid(Ausbaubescheid bescheid, Optional<Parzelle> stadt,
                                  int stufe, long preis, long stand) {
    }

    /** Wie {@code /freistadt gebuehr} ausgegangen ist [Nutzer 07.12.2026]. */
    public enum Gebuehrbescheid {
        /** Nur angesehen. */
        STAND,
        /** Gesetzt. */
        GESETZT,
        /** Ausserhalb von Untergrenze bis Hoechstgebuehr - nichts gesetzt. */
        AUSSER_BEREICH,
        /** Der Ausbau ist aus - es gilt fuer jede Stadt der Grundwert. */
        AUS,
        /** Nicht die Stadt des Spielers. */
        FREMDE_STADT,
        /** Hier steht keine Stadt. */
        KEINE_STADT,
        /** Die Ablage antwortete nicht - nichts gesetzt. */
        GESTOERT
    }

    /**
     * @param wirksam     der Satz, der jetzt fuer Verkaeufe gilt
     * @param untergrenze der Grundwert {@code freistaedte.verkaufsgebuehr-prozent}
     * @param hoechst     bis wohin der Besitzer auf der jetzigen Stufe setzen kann
     * @param mehrMitAusbau ob eine hoehere Stufe mehr erlaubt - auf der Hoechststufe nicht
     */
    public record Gebuehrentscheid(Gebuehrbescheid bescheid, Optional<Parzelle> stadt,
                                   int wirksam, int untergrenze, int hoechst,
                                   boolean mehrMitAusbau) {

        /** Ohne Aussicht auf mehr - fuer jeden Bescheid ausser dem Stand. */
        public Gebuehrentscheid(Gebuehrbescheid bescheid, Optional<Parzelle> stadt,
                                int wirksam, int untergrenze, int hoechst) {
            this(bescheid, stadt, wirksam, untergrenze, hoechst, false);
        }
    }

    /**
     * Die Verkaufsgebuehr der Stadt an dieser Stelle ansehen - oder setzen, nur der
     * Besitzer [Nutzer 07.12.2026]. Sie fliesst wie bisher in die Stadtkasse.
     *
     * @param prozent der neue Satz, oder {@code null} zum Ansehen
     */
    public Gebuehrentscheid setzeGebuehr(String welt, UUID spieler, int blockX, int blockZ,
                                         Integer prozent) {
        int grundwert = wirtschaft.werte().freistaedte().verkaufsgebuehrProzent();
        Optional<Parzelle> stadt;
        try {
            stadt = stadtAn(welt, blockX, blockZ);
        } catch (RuntimeException fehler) {
            return new Gebuehrentscheid(Gebuehrbescheid.GESTOERT, Optional.empty(),
                    grundwert, grundwert, grundwert);
        }
        if (stadt.isEmpty()) {
            return new Gebuehrentscheid(Gebuehrbescheid.KEINE_STADT, stadt, grundwert,
                    grundwert, grundwert);
        }
        Parzelle hier = stadt.get();
        if (spieler == null || !hier.gehoert(spieler)) {
            return new Gebuehrentscheid(Gebuehrbescheid.FREMDE_STADT, stadt, grundwert,
                    grundwert, grundwert);
        }
        if (ausbau == null || !ausbau.werte().an()) {
            return new Gebuehrentscheid(Gebuehrbescheid.AUS, stadt, grundwert, grundwert,
                    grundwert);
        }
        int hoechst = ausbau.gebuehrObergrenze(hier, grundwert);
        if (prozent == null) {
            return new Gebuehrentscheid(Gebuehrbescheid.STAND, stadt,
                    ausbau.gebuehrProzent(hier, grundwert), grundwert, hoechst,
                    ausbau.mehrMitAusbau(hier, grundwert));
        }
        if (prozent < grundwert || prozent > hoechst) {
            return new Gebuehrentscheid(Gebuehrbescheid.AUSSER_BEREICH, stadt,
                    ausbau.gebuehrProzent(hier, grundwert), grundwert, hoechst);
        }
        try {
            ausbau.setzeGebuehr(hier.id(), prozent);
        } catch (RuntimeException fehler) {
            return new Gebuehrentscheid(Gebuehrbescheid.GESTOERT, stadt,
                    ausbau.gebuehrProzent(hier, grundwert), grundwert, hoechst);
        }
        return new Gebuehrentscheid(Gebuehrbescheid.GESETZT, stadt,
                ausbau.gebuehrProzent(hier, grundwert), grundwert, hoechst);
    }

    /**
     * Die Ausbaustufe der Stadt an dieser Stelle ansehen - oder kaufen.
     *
     * <p><b>Aus der STADTKASSE</b>, wie das Stadtrecht; die Stufe gehoert der Stadt.
     * Die Riegel in der Reihenfolge von {@link #kaufeStadtrecht}: Stadt, Besitz, Stufe,
     * Steuersperre, Stand. Abbuchung und Stufe gehen in EINEM Zug, und die Stufe hebt
     * sich nur, wenn sie noch auf der alten steht.
     *
     * @param zielstufe die Stufe, die der Besitzer BESTAETIGT; {@code 0} heisst: nur
     *                  ansehen. Gebunden, damit ein doppeltes Bestaetigen nie zwei
     *                  Stufen kauft
     */
    public Ausbauentscheid baueAus(String welt, UUID spieler, int blockX, int blockZ,
                                   int zielstufe) {
        Optional<Parzelle> stadt;
        try {
            stadt = stadtAn(welt, blockX, blockZ);
        } catch (RuntimeException fehler) {
            return new Ausbauentscheid(Ausbaubescheid.GESTOERT, Optional.empty(), 0, 0L, 0L);
        }
        if (stadt.isEmpty()) {
            return new Ausbauentscheid(Ausbaubescheid.KEINE_STADT, stadt, 0, 0L, 0L);
        }
        Parzelle hier = stadt.get();
        if (spieler == null || !hier.gehoert(spieler)) {
            return new Ausbauentscheid(Ausbaubescheid.FREMDE_STADT, stadt, 0, 0L, 0L);
        }
        if (ausbau == null || !ausbau.werte().an()) {
            return new Ausbauentscheid(Ausbaubescheid.AUS, stadt, 1, 0L, 0L);
        }
        Ausbauwerte werte = ausbau.werte();
        int bisher = ausbau.stufe(hier);
        long stand;
        try {
            stand = stadtkasse.stand(hier);
        } catch (RuntimeException fehler) {
            return new Ausbauentscheid(Ausbaubescheid.GESTOERT, stadt, bisher, 0L, 0L);
        }
        Optional<Ausbauwerte.Stufe> naechste = werte.stufe(bisher + 1);
        if (naechste.isEmpty()) {
            return new Ausbauentscheid(zielstufe == 0 ? Ausbaubescheid.STAND
                    : Ausbaubescheid.HOECHSTSTUFE, stadt, bisher, 0L, stand);
        }
        long preis = naechste.get().preis();
        if (zielstufe == 0) {
            return new Ausbauentscheid(Ausbaubescheid.STAND, stadt, bisher, preis, stand);
        }
        if (zielstufe != bisher + 1) {
            return new Ausbauentscheid(Ausbaubescheid.STUFE_VERALTET, stadt, bisher, preis,
                    stand);
        }
        try {
            // Schuld der Stadt ODER des Besitzers: Ausbau ist ein Kauf beim Bund [08.12.2026].
            if (steuersperre.stadtGesperrt(hier) || steuersperre.bundkaufGesperrt(spieler)) {
                return new Ausbauentscheid(Ausbaubescheid.STEUERSCHULD, stadt, bisher, preis,
                        stand);
            }
        } catch (RuntimeException fehler) {
            return new Ausbauentscheid(Ausbaubescheid.GESTOERT, stadt, bisher, preis, 0L);
        }
        // Die Vorpruefung ist tragend: Der Speicherzug rollt nichts zurueck.
        if (preis > stand) {
            return new Ausbauentscheid(Ausbaubescheid.ZU_WENIG, stadt, bisher, preis, stand);
        }
        Ausbaubescheid aus;
        try {
            aus = zug.fuehreAus(() -> {
                // Die GESPEICHERTE Stufe, frisch aus der Ablage: Der Zwischenspeicher
                // koennte hinter einem zweiten Server oder einem Neuladen stehen.
                int gespeichert = ausbau.ablage().stufe(hier.id());
                if (werte.wirksam(gespeichert) != bisher) {
                    return Ausbaubescheid.STUFE_VERALTET;
                }
                if (!stadtkasse.abbuchen(hier, preis, Buchungsgrund.FREISTADT_AUSBAU)) {
                    return Ausbaubescheid.ZU_WENIG;
                }
                if (!ausbau.ablage().erhoehe(hier.id(), gespeichert)) {
                    // Wirft, damit der Zug die Abbuchung zuruecknimmt.
                    throw new IllegalStateException("Ausbaustufe hat sich bewegt: "
                            + hier.id());
                }
                return Ausbaubescheid.AUSGEBAUT;
            });
        } catch (Zug.Ungewiss fehler) {
            // Bei einem ungewissen Zug antwortet die Datenbank oft auch hier nicht - das
            // Nachlesen darf den Satz UNGEWISS nicht in einen rohen Befehlsfehler kippen.
            try {
                ausbau.ladeNeu(hier.id());
            } catch (RuntimeException nochmal) {
                // Der naechste Versuch liest im Zug frisch und ergibt STUFE_VERALTET.
            }
            return new Ausbauentscheid(Ausbaubescheid.UNGEWISS, stadt, bisher, preis, stand);
        } catch (RuntimeException | LinkageError fehler) {
            try {
                ausbau.ladeNeu(hier.id());
            } catch (RuntimeException nochmal) {
                // Der Zwischenspeicher bleibt, wie er war - nichts ist gebucht.
            }
            return new Ausbauentscheid(Ausbaubescheid.GESTOERT, stadt, bisher, preis, stand);
        }
        long nachher;
        try {
            nachher = stadtkasse.stand(hier);
        } catch (RuntimeException fehler) {
            nachher = stand - (aus == Ausbaubescheid.AUSGEBAUT ? preis : 0L);
        }
        if (aus != Ausbaubescheid.AUSGEBAUT) {
            if (aus == Ausbaubescheid.STUFE_VERALTET) {
                // Die Ablage stand weiter als der Zwischenspeicher - nachziehen, sonst
                // bliebe jeder weitere Kauf bis zum Neustart veraltet.
                try {
                    ausbau.ladeNeu(hier.id());
                } catch (RuntimeException fehler) {
                    // Beim naechsten Versuch noch einmal - gebucht ist nichts.
                }
            }
            return new Ausbauentscheid(aus, stadt, bisher, preis, nachher);
        }
        ausbau.merke(hier.id(), bisher + 1);
        return new Ausbauentscheid(aus, stadt, bisher + 1, preis, nachher);
    }
}
