package de.freimarken.kern;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wer ein Grundstueck zuschneiden darf, und wo.
 *
 * <p>Das dritte Buch neben {@link Besitzbuch} (Parzellen in der Markstadt) und
 * {@link Freistadtbuch} (Staedte auf Feldern). Es ist ein eigenes aus demselben Grund,
 * aus dem jenes eines wurde: Die GEOMETRIE ist eine andere. Hier wird in Zellen
 * gerechnet, nicht in Feldern und nicht in Rasterparzellen.
 *
 * <p><b>Nichts hiervon wirft nach aussen</b> - die Lehre aus dem Besitzbuch, das seine
 * Ausnahme weiterreicht, bis sie in Brigadier landet und der Spieler eine rote Zeile
 * ohne Sinn liest. Jeder Weg hier antwortet mit einem {@link Bescheid}.
 *
 * <p><b>Kostet in Teil C2 nichts.</b> Der Stadtbesitzer teilt sein eigenes Feld, fuer
 * das er schon 400.000 Mark gezahlt hat; ein zweites Mal zu zahlen waere eine Gebuehr
 * auf den eigenen Besitz. Geld bewegt sich erst mit Teil C3, wenn ein ANDERER kauft.
 */
public final class Grundstuecksbuch {

    /** Was bei einem Zuschnitt oder einem Aufloesen herauskommt. */
    public enum Bescheid {
        /** Erteilt. */
        ERTEILT,
        /** Die Welt traegt gar keine Stadtfelder, oder die Zellen gehen nicht auf. */
        KEINE_STADTWELT,
        /** Die beiden Ecken liegen nicht im selben Stadtfeld. */
        NICHT_EIN_FELD,
        /** Auf diesem Feld steht keine Stadt. */
        KEINE_STADT,
        /** Die Stadt gehoert einem anderen - nur ihr Besitzer schneidet zu. */
        NICHT_DEINE_STADT,
        /** Die Flaeche ueberschneidet sich mit einem vorhandenen Grundstueck. */
        UEBERSCHNEIDUNG,
        /** Mehr Zellen, als die Einstellung je Grundstueck erlaubt. */
        ZU_GROSS,
        /**
         * Die Flaeche liegt (teils) ausserhalb der nutzbaren Flaeche der Ausbaustufe
         * [07.12.2026, C1] - beim Zuschneiden und beim Anbieten durch den Stadtbesitzer.
         */
        AUSSERHALB_AUSBAU,
        /** Hier liegt kein Grundstueck - beim Aufloesen. */
        KEIN_GRUNDSTUECK,
        /** Es gehoert einem anderen - beim Aufloesen. */
        NICHT_DEIN_GRUNDSTUECK,
        /** Angeboten oder zurueckgezogen - der Preis steht (oder steht nicht mehr). */
        ANGEBOTEN,
        /** Gekauft. Das Geld ist geflossen, das Grundstueck hat einen neuen Besitzer. */
        GEKAUFT,
        /** Dieses Grundstueck steht nicht zum Verkauf. */
        KEIN_ANGEBOT,
        /**
         * Am EIGENEN Grundstueck wird nicht gekauft.
         *
         * <p>Dieselbe Sperre wie am eigenen Kistenshop ({@code Shophandel}, Bescheid
         * EIGENER_SHOP), und hier mit einem zweiten Grund: Ein Kauf bei sich selbst
         * waere eine Gebuehrzahlung ohne Gegenleistung - bei 0 Prozent folgenlos, bei
         * 5 Prozent eine Geldvernichtung, die niemand beabsichtigt.
         */
        EIGENES_GRUNDSTUECK,
        /** Das Guthaben reicht nicht fuer den Angebotspreis. */
        ZU_WENIG_MARK,
        /** Der Kaeufer hat Grundsteuerschuld - Neukaufsperre [06.12.2026, Nutzer B1]. */
        STEUERSCHULD,
        /** Die Stadt des Anbieters hat Grundsteuerschuld - ihr Besitzer bietet nichts an. */
        STADT_STEUERSCHULD,
        /** Kauf eines Angebots des Stadtbesitzers, waehrend die Stadt Steuerschuld hat. */
        STADT_GESPERRT,
        /** Ein negativer Preis ist keiner. */
        PREIS_UNGUELTIG,
        /** Die Ablage hat gestoert. Nichts ist geschehen. */
        GESTOERT,
        /** Ob der Kauf festgeschrieben ist, weiss niemand. Geld und Grundstueck gehen zusammen. */
        UNGEWISS
    }

    /**
     * Antwort auf einen Versuch.
     *
     * @param bescheid    was herausgekommen ist
     * @param grundstueck das neue oder aufgeloeste Grundstueck - nur bei
     *                    {@link Bescheid#ERTEILT}
     * @param zellen      wie viele Zellen die Flaeche umfasst. Auch bei
     *                    {@link Bescheid#ZU_GROSS} gesetzt, denn dort soll der Spieler
     *                    lesen, wie weit er darueber ist
     * @param fehler      was beim Kauf warf - nur bei {@link Bescheid#GESTOERT} und
     *                    {@link Bescheid#UNGEWISS}; der Befehl protokolliert es
     * @param prozent     der WIRKSAME Gebuehrsatz der Stadt - bei {@link Bescheid#GEKAUFT}
     *                    der angewandte, bei {@link Bescheid#ANGEBOTEN} der jetzt geltende;
     *                    sonst 0. So nennt die Meldung den Satz, mit dem gebucht wurde
     */
    public record Entscheid(Bescheid bescheid, Optional<Grundstueck> grundstueck,
                            int zellen, long preis, long gebuehr, Optional<Throwable> fehler,
                            int prozent) {

        public Entscheid(Bescheid bescheid, Optional<Grundstueck> grundstueck, int zellen,
                         long preis, long gebuehr, Optional<Throwable> fehler) {
            this(bescheid, grundstueck, zellen, preis, gebuehr, fehler, 0);
        }

        public Entscheid(Bescheid bescheid, Optional<Grundstueck> grundstueck, int zellen,
                         long preis, long gebuehr) {
            this(bescheid, grundstueck, zellen, preis, gebuehr, Optional.empty());
        }

        static Entscheid geworfen(Bescheid grund, int zellen, long preis, Throwable fehler) {
            return new Entscheid(grund, Optional.empty(), zellen, preis, 0L,
                    Optional.of(fehler));
        }

        static Entscheid nein(Bescheid grund) {
            return new Entscheid(grund, Optional.empty(), 0, 0L, 0L);
        }

        static Entscheid nein(Bescheid grund, int zellen) {
            return new Entscheid(grund, Optional.empty(), zellen, 0L, 0L);
        }

        /**
         * Eine Absage, die den PREIS nennt.
         *
         * <p>Genau fuer {@link Bescheid#ZU_WENIG_MARK}: Der Spieler soll lesen, was
         * ihm fehlt - und das rechnet sich nur gegen den Preis, den er nicht hat.
         */
        static Entscheid nein(Bescheid grund, int zellen, long preis) {
            return new Entscheid(grund, Optional.empty(), zellen, preis, 0L);
        }

        /** Der Kurzweg fuer alles, was kein Geld bewegt. */
        static Entscheid ja(Bescheid grund, Grundstueck eines, int zellen) {
            return new Entscheid(grund, Optional.of(eines), zellen, 0L, 0L);
        }

        /**
         * NUR {@link Bescheid#ERTEILT} - der Zuschnitt und das Aufloesen.
         *
         * <p><b>Ein geglueckter KAUF ist hier falsch</b>, und das ist Absicht.
         * {@link Bescheid#GEKAUFT} und {@link Bescheid#ANGEBOTEN} sind ebenfalls
         * geglueckt, haben aber jeder eine eigene Folge: Beim Kauf erfaehrt es auch
         * der VERKAEUFER, beim Angebot niemand sonst. Ein Wort fuer alle drei hiesse,
         * dass ein Zweig die falsche Folge zieht - genau der Fehler, den FreistadtBefehle
         * am 12.11.2026 trug: Er fragte hier und schickte dem Verkaeufer darum nie
         * etwas. Wer die drei zusammenfassen will, muss vorher alle drei Folgen
         * zusammenfuehren.
         */
        public boolean erfolgreich() {
            return bescheid == Bescheid.ERTEILT;
        }
    }

    private final Stadtfeldplan plan;
    private final Feldgrenze grenze;
    private final BesitzLager lager;
    private final Grundstuecksablage ablage;

    /**
     * Die Kasse - erst mit Teil C3 gebraucht.
     *
     * <p>Teil C2 bewegte kein Geld: Der Stadtbesitzer teilt sein eigenes Feld, fuer das
     * er schon gezahlt hat. Erst der KAUF braucht zwei Konten.
     */
    private final Kasse kasse;

    /**
     * Die Kasse der STAEDTE - erst mit Teil E gebraucht.
     *
     * <p>Eine zweite Kasse und nicht dieselbe: Konten von Staedten duerfen kein
     * Startguthaben bekommen. Warum das so scharf getrennt gehoert, steht in
     * {@link Stadtkasse} - zusammen mit dem Riegel, der es prueft.
     */
    private final Stadtkasse stadtkasse;

    /**
     * Woher die Hoechstzahl der Zellen kommt.
     *
     * <p>Wie beim {@link Freistadtbuch} darf das Feld {@code final} bleiben, weil nicht
     * der WERT eingefroren wird, sondern der Zugang zu ihm: Die Zahl wird in dem
     * Augenblick geholt, in dem sie gebraucht wird. Ein Neuladen erreicht sie damit.
     */
    private final Wirtschaftsstand wirtschaft;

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
     * Wer erfaehrt, dass eine Tat einer Freistadt das letzte vergebene Grundstueck kostete
     * [13.12.2026, N48, Nutzerentscheid] - das {@link Freistadtbuch} ({@link
     * Freistadtbuch#auflagenwache()}). Die zwei Taten, die einen Stadtbuerger kosten koennen,
     * stehen in DIESEM Buch ({@link #kaufe} - der Rueckkauf durch den Stadtbesitzer - und
     * {@link #loeseAuf}); darum fragen sie hier und nicht ihre Befehle, und ein neuer Weg zu
     * derselben Tat kann sie nicht vergessen. Das Ende einer ganzen Stadt braucht keinen
     * Hinweis - die Stadt ist dann weg.
     */
    public interface Auflagenwache {

        /**
         * Die Freistadt an dieser Stelle, wenn ihre Auflage HEUTE wirkt und erfuellt ist -
         * VOR der Tat gefragt. Leer, wenn nichts wegfallen kann. Wirft nie.
         */
        Optional<Parzelle> vorDerTat(String welt, int blockX, int blockZ);

        /** Nach der GELUNGENEN Tat: ist die Auflage jetzt verloren, erfaehrt es der Besitzer. */
        void nachDerTat(Parzelle vorher);

        /** Keine Wache - ab Werk und fuer Proben ohne Freistaedte. */
        Auflagenwache KEINE = new Auflagenwache() {

            @Override
            public Optional<Parzelle> vorDerTat(String welt, int blockX, int blockZ) {
                return Optional.empty();
            }

            @Override
            public void nachDerTat(Parzelle vorher) {
            }
        };
    }

    /** Die Wache ueber die Auflage [N48] - ab Werk keine. */
    private Auflagenwache auflagenwache = Auflagenwache.KEINE;

    /** Die Wache hereingeben - einmal beim Start, wie die Steuersperre. */
    public void gibAuflagenwache(Auflagenwache wache) {
        this.auflagenwache = wache == null ? Auflagenwache.KEINE : wache;
    }

    /**
     * Fragt die Wache nach der Tat - mit eigenem Fang: Die Tat ist geschehen und bezahlt,
     * und ein Fehler im Hinweis darf sie nicht in einen Fehlschlag verwandeln.
     */
    private void meldeNachDerTat(Optional<Parzelle> vorher) {
        if (vorher.isEmpty()) {
            return;
        }
        try {
            auflagenwache.nachDerTat(vorher.get());
        } catch (RuntimeException fehler) {
            // Die Wache klagt selbst; hier bleibt nur, die Tat zu schuetzen.
        }
    }

    /** Fragt die Wache vor der Tat - ein Wurf heisst "nichts kann wegfallen". */
    private Optional<Parzelle> auflageVorDerTat(String welt, int blockX, int blockZ) {
        try {
            Optional<Parzelle> vorher = auflagenwache.vorDerTat(welt, blockX, blockZ);
            return vorher == null ? Optional.empty() : vorher;
        } catch (RuntimeException fehler) {
            return Optional.empty();
        }
    }

    /** Die Ausbaustufen [07.12.2026, C1] - bis dahin ist das ganze Feld nutzbar. */
    private Stadtausbau ausbau;

    /** Die Ausbaustufen hereingeben - einmal beim Start, wie die Steuersperre. */
    public void gibAusbau(Stadtausbau stand) {
        this.ausbau = stand;
    }

    /**
     * @param grenze     die Weltgrenze der Stadtfelder - aus ihr kommt auch der Plan
     * @param lager      wo die STAEDTE liegen; daraus folgt, wem ein Feld gehoert
     * @param ablage     wo die GRUNDSTUECKE liegen
     * @throws IllegalArgumentException wenn die Zellen im Mass dieses Plans nicht
     *                                  aufgehen - dann gehoerte eine Zelle am Feldrand
     *                                  zwei Staedten, und kein Zuschnitt waere eindeutig
     */
    public Grundstuecksbuch(Feldgrenze grenze, BesitzLager lager,
                            Grundstuecksablage ablage, Kasse kasse,
                            Stadtkasse stadtkasse, Wirtschaftsstand wirtschaft, Zug zug) {
        this.grenze = grenze;
        this.plan = grenze.plan();
        // DER RIEGEL AM ENGSTEN VERBRAUCHER: Dieses Buch ist die einzige Stelle, die in
        // Zellen rechnet. Ein Plan, in dem sie nicht aufgehen, ist fuer die Welt gueltig
        // (die Barriere rechnet in Bloecken) - nur Grundstuecke kann er nicht tragen.
        // Darum steht die Pruefung hier und nicht im Konstruktor des Plans.
        if (!this.plan.zellenGehenAuf()) {
            throw new IllegalArgumentException("In diesem Mass gehen die"
                    + " Grundstueckszellen nicht auf: Feldkante " + this.plan.feldKante()
                    + ", Rasterweite " + this.plan.rasterWeite() + ", Zellkante "
                    + Stadtfeldplan.ZELLE_KANTE + ". Eine Zelle am Feldrand gehoerte"
                    + " dann zwei Staedten.");
        }
        this.lager = lager;
        this.ablage = ablage;
        this.kasse = kasse;
        this.stadtkasse = stadtkasse;
        this.wirtschaft = wirtschaft;
        this.zug = zug;
    }

    /** Die Geometrie - fuer die Befehle, die Bloecke in Zellen umrechnen. */
    public Stadtfeldplan plan() {
        return plan;
    }

    /** Wie viele Zellen ein Grundstueck hoechstens umfassen darf. */
    public int hoechstzellen() {
        return wirtschaft.werte().freistaedte().hoechstzellen();
    }

    /** Was der Staat von einem Verkauf nimmt - beim GEBRAUCH gefragt, nicht kopiert. */
    public int verkaufsgebuehrProzent() {
        return wirtschaft.werte().freistaedte().verkaufsgebuehrProzent();
    }

    /**
     * Der WIRKSAME Gebuehrsatz in dieser Stadt: der Grundwert, oder was der Besitzer bis zur
     * Hoechstgebuehr seiner Stufe gesetzt hat [Nutzer 07.12.2026].
     */
    public int gebuehrProzent(Parzelle stadt) {
        int grundwert = verkaufsgebuehrProzent();
        return ausbau == null ? grundwert : ausbau.gebuehrProzent(stadt, grundwert);
    }

    /**
     * Ein Grundstueck zuschneiden - aus zwei abgesteckten Ecken.
     *
     * <p><b>Die Reihenfolge der Absagen ist nach KOSTEN sortiert</b>, wie im
     * {@link Freistadtbuch}: zuerst, was nur Rechnen ist (liegen beide Ecken im selben
     * Feld, ist die Flaeche zu gross), dann der Blick in die Staedte, zuletzt der in die
     * Grundstuecke. Wer sich verlaufen hat, soll das nicht erst erfahren, nachdem die
     * Datenbank zweimal gefragt wurde.
     *
     * @param welt    Weltschluessel der Stadtfelderwelt
     * @param spieler wer zuschneiden will
     * @param eine    die eine abgesteckte Ecke, in BLOCKkoordinaten
     * @param andere  die andere Ecke, in BLOCKkoordinaten
     */
    public Entscheid schneideZu(String welt, UUID spieler, Blockecke eine,
                                Blockecke andere) {
        if (welt == null || welt.isBlank() || spieler == null) {
            return Entscheid.nein(Bescheid.KEINE_STADTWELT);
        }
        // Beide Ecken im SELBEN Feld: Das ist die erste Frage, weil sie alles Weitere
        // erst sinnvoll macht - ein Zuschnitt ueber zwei Felder hinweg hat keinen
        // Eigentuemer, sondern zwei, und dazwischen liegt Leere, die niemandem gehoert.
        int feldX = plan.feldNummer(eine.x());
        int feldZ = plan.feldNummer(eine.z());
        if (feldX != plan.feldNummer(andere.x()) || feldZ != plan.feldNummer(andere.z())) {
            return Entscheid.nein(Bescheid.NICHT_EIN_FELD);
        }
        if (!grenze.enthaeltFeld(feldX, feldZ)
                || plan.istAnkunftsfeld(feldX, feldZ)) {
            return Entscheid.nein(Bescheid.NICHT_EIN_FELD);
        }
        Zellquader flaeche = Zellquader.zwischen(plan.zelleVon(eine.x()),
                plan.zelleVon(eine.z()), plan.zelleVon(andere.x()),
                plan.zelleVon(andere.z()));
        // Jede Zelle muss im BAULAND liegen. Bei zwei Ecken im selben Feld folgt das
        // schon aus der Geometrie - geprueft wird es trotzdem, denn die Ecken koennen in
        // der Leere stehen, und dort nennt feldNummer das Feld DAVOR.
        if (!plan.istBauzelle(flaeche.vonX(), flaeche.vonZ())
                || !plan.istBauzelle(flaeche.bisX(), flaeche.bisZ())) {
            return Entscheid.nein(Bescheid.NICHT_EIN_FELD);
        }
        int hoechstens = hoechstzellen();
        if (hoechstens > 0 && flaeche.zellen() > hoechstens) {
            return Entscheid.nein(Bescheid.ZU_GROSS, flaeche.zellen());
        }

        Optional<Parzelle> stadt;
        List<Grundstueck> vorhandene;
        try {
            stadt = lager.finde(welt, feldX, feldZ);
            if (stadt.isEmpty()) {
                return Entscheid.nein(Bescheid.KEINE_STADT, flaeche.zellen());
            }
            if (!stadt.get().gehoert(spieler)) {
                return Entscheid.nein(Bescheid.NICHT_DEINE_STADT, flaeche.zellen());
            }
            // Erst hier ist die Stadt bekannt - und mit ihr die Ausbaustufe.
            if (ausbau != null && !ausbau.nutzbar(stadt.get(), flaeche)) {
                return Entscheid.nein(Bescheid.AUSSERHALB_AUSBAU, flaeche.zellen());
            }
            vorhandene = ablage.inStadt(stadt.get().id());
        } catch (RuntimeException fehler) {
            return Entscheid.nein(Bescheid.GESTOERT, flaeche.zellen());
        }
        for (Grundstueck eines : vorhandene) {
            if (eines.flaeche().schneidet(flaeche)) {
                return Entscheid.nein(Bescheid.UEBERSCHNEIDUNG, flaeche.zellen());
            }
        }

        try {
            // Dem STADTBESITZER, nicht niemandem: Ein Grundstueck ohne Eigentuemer waere
            // eine Flaeche, auf der niemand bauen darf - also gesperrt, bis sie verkauft
            // ist. So kann er sie bebauen, bis ein Kaeufer kommt.
            Grundstueck neu = ablage.anlegen(welt, stadt.get().id(), flaeche, spieler,
                    0L);
            return Entscheid.ja(Bescheid.ERTEILT, neu, flaeche.zellen());
        } catch (RuntimeException fehler) {
            // Nichts zurueckzunehmen: Es ist kein Geld geflossen, und geschrieben wurde
            // entweder alles oder nichts. Das ist der Vorteil daran, dass C2 nichts
            // kostet.
            return Entscheid.nein(Bescheid.GESTOERT, flaeche.zellen());
        }
    }

    /** Der Shopabbau beim Aufloesen [I42 Nacharbeit] - ab Werk keiner. */
    private Shopabbau.Anschluss shopabbau = Shopabbau.Anschluss.KEINER;

    /** Den Shopabbau hereingeben - einmal beim Start. */
    public void gibShopabbau(Shopabbau.Anschluss anschluss) {
        this.shopabbau = anschluss == null ? Shopabbau.Anschluss.KEINER : anschluss;
    }

    /** Der Raum eines Grundstuecks fuer Abbau UND Auskunft - derselbe [B43 Nacharbeit]. */
    private Shopabbau.Raum shopraum(Grundstueck eines) {
        return (w, x, y, z) -> eines.welt().equals(w)
                && eines.enthaelt(plan.zelleVon(x), plan.zelleVon(z));
    }

    /**
     * Die Spielershops, die auf diesem Grund noch stehen [B43 Nacharbeit] - nach einem
     * GESTOERT fuer die Meldung, WELCHE und WO. Derselbe Raum wie beim Abbau. Nur lesen;
     * leer bei einer Stoerung (dann bleibt die allgemeine Meldung).
     */
    public List<Kistenshop> stehendeShops(String welt, int blockX, int blockZ) {
        try {
            Optional<Grundstueck> gefunden = ablage.anZelle(welt, plan.zelleVon(blockX),
                    plan.zelleVon(blockZ));
            return gefunden.isEmpty() ? List.of()
                    : shopabbau.stehend(shopraum(gefunden.get()));
        } catch (RuntimeException fehler) {
            return List.of();
        }
    }

    /**
     * Ein Grundstueck aufloesen - die Flaeche faellt an die Stadt zurueck.
     *
     * <p>Der Besitzer des GRUNDSTUECKS loest auf, nicht der der Stadt. Sonst koennte ein
     * Stadtbesitzer ein verkauftes Grundstueck wieder einziehen, und der Kaeufer haette
     * fuer nichts gezahlt. Was mit einer Stadt geschieht, deren Grundstuecke verkauft
     * sind, entscheidet die Verfallsregel aus Plan 16 - und nicht ihr Besitzer.
     *
     * @param blockX eine Blockkoordinate auf dem Grundstueck
     */
    public Entscheid loeseAuf(String welt, UUID spieler, int blockX, int blockZ) {
        if (welt == null || welt.isBlank() || spieler == null) {
            return Entscheid.nein(Bescheid.KEINE_STADTWELT);
        }
        Optional<Grundstueck> gefunden;
        try {
            gefunden = ablage.anZelle(welt, plan.zelleVon(blockX), plan.zelleVon(blockZ));
        } catch (RuntimeException fehler) {
            return Entscheid.nein(Bescheid.GESTOERT);
        }
        if (gefunden.isEmpty()) {
            return Entscheid.nein(Bescheid.KEIN_GRUNDSTUECK);
        }
        Grundstueck eines = gefunden.get();
        if (!eines.gehoert(spieler)) {
            return Entscheid.nein(Bescheid.NICHT_DEIN_GRUNDSTUECK,
                    eines.flaeche().zellen());
        }
        // DIE SHOPS GEHEN VOR DEM GRUNDSTUECK [I42 Nacharbeit, Nutzerentscheid
        // 12.12.2026], mit seinen Feldern VOR der Tat. Bleibt einer stehen, bleibt das
        // Grundstueck - der naechste Versuch baut erneut ab.
        try {
            if (!shopabbau.raeume(shopraum(eines), "Grundstueck " + eines.id())) {
                return Entscheid.nein(Bescheid.GESTOERT, eines.flaeche().zellen());
            }
        } catch (RuntimeException fehler) {
            return Entscheid.nein(Bescheid.GESTOERT, eines.flaeche().zellen());
        }
        // [N48] Der Stand der Auflage VOR dem Entfernen - danach fragt die Wache, ob der
        // letzte Stadtbuerger mit diesem Grundstueck ging.
        Optional<Parzelle> auflageVorher = auflageVorDerTat(welt, blockX, blockZ);
        try {
            ablage.entfernen(eines.id());
        } catch (RuntimeException fehler) {
            return Entscheid.nein(Bescheid.GESTOERT, eines.flaeche().zellen());
        }
        meldeNachDerTat(auflageVorher);
        return Entscheid.ja(Bescheid.ERTEILT, eines, eines.flaeche().zellen());
    }

    /**
     * Ein Grundstueck zum Verkauf stellen - oder das Angebot zuruecknehmen.
     *
     * <p><b>Kein Preisdeckel</b>, und das ist die Entscheidung aus Plan 16 im Klartext:
     * "Der Stadtbesitzer setzt seine Preise frei; Wucher regelt sich von selbst, weil
     * daneben die Markstadt mit gratis erster Parzelle liegt." Die einzige Grenze ist
     * die des Geldes selbst.
     *
     * <p>Eine 0 ist erlaubt und heisst ZU VERSCHENKEN - ein Stadtbesitzer, der Buerger
     * anwirbt, gibt die ersten Grundstuecke gratis. Nur {@code null} heisst "nicht zu
     * haben", und das ist der Weg zum Zuruecknehmen.
     *
     * @param angebotspreis der Preis, oder {@link Grundstueck#KEIN_ANGEBOT} zum
     *                      Zuruecknehmen
     */
    public Entscheid biete(String welt, UUID spieler, int blockX, int blockZ,
                           Long angebotspreis) {
        if (welt == null || welt.isBlank() || spieler == null) {
            return Entscheid.nein(Bescheid.KEINE_STADTWELT);
        }
        if (angebotspreis != null && angebotspreis < 0L) {
            return Entscheid.nein(Bescheid.PREIS_UNGUELTIG);
        }
        Optional<Grundstueck> gefunden;
        try {
            gefunden = ablage.anZelle(welt, plan.zelleVon(blockX), plan.zelleVon(blockZ));
        } catch (RuntimeException fehler) {
            return Entscheid.nein(Bescheid.GESTOERT);
        }
        if (gefunden.isEmpty()) {
            return Entscheid.nein(Bescheid.KEIN_GRUNDSTUECK);
        }
        Grundstueck eines = gefunden.get();
        if (!eines.gehoert(spieler)) {
            return Entscheid.nein(Bescheid.NICHT_DEIN_GRUNDSTUECK,
                    eines.flaeche().zellen());
        }
        // Der Verkauf durch den STADTBESITZER ist gesperrt, solange die Stadt Steuerschuld
        // hat. Zuruecknehmen bleibt frei, ebenso der Weiterverkauf durch einen Buerger.
        if (angebotspreis != null) {
            try {
                Optional<Parzelle> stadt = lager.finde(welt, plan.feldNummer(blockX),
                        plan.feldNummer(blockZ));
                if (stadt.isPresent() && stadt.get().gehoert(spieler)
                        && steuersperre.stadtGesperrt(stadt.get())) {
                    return Entscheid.nein(Bescheid.STADT_STEUERSCHULD,
                            eines.flaeche().zellen());
                }
                // Der Stadtbesitzer verkauft nur aus der NUTZBAREN Flaeche [C1]. Ein
                // Buerger, der ein altes Grundstueck im Aussenring gekauft hat, darf es
                // weiterverkaufen - er hat dafuer bezahlt.
                if (besitzerAusserhalbAusbau(stadt, eines)) {
                    return Entscheid.nein(Bescheid.AUSSERHALB_AUSBAU,
                            eines.flaeche().zellen());
                }
            } catch (RuntimeException fehler) {
                return Entscheid.nein(Bescheid.GESTOERT, eines.flaeche().zellen());
            }
        }
        try {
            ablage.anbieten(eines.id(), angebotspreis);
        } catch (RuntimeException fehler) {
            return Entscheid.nein(Bescheid.GESTOERT, eines.flaeche().zellen());
        }
        // Der Satz fuer die Angebotszeile - Zierde, eine Stoerung kostet nur die Zeile.
        int prozent = 0;
        if (angebotspreis != null) {
            try {
                Optional<Parzelle> stadt = lager.finde(welt, plan.feldNummer(blockX),
                        plan.feldNummer(blockZ));
                prozent = stadt.map(this::gebuehrProzent).orElse(0);
            } catch (RuntimeException fehler) {
                prozent = 0;
            }
        }
        // Das Grundstueck NACH der Schreibung und nicht davor: Der Entscheid sagt
        // zu, das neue zu tragen (siehe dort), und die Naht unterscheidet an ihm,
        // ob angeboten oder zurueckgezogen wurde. Mit dem alten Stand las sie
        // beides vertauscht.
        return new Entscheid(Bescheid.ANGEBOTEN,
                Optional.of(eines.mitAngebot(angebotspreis)),
                eines.flaeche().zellen(),
                angebotspreis == null ? 0L : angebotspreis, 0L, Optional.empty(), prozent);
    }

    /**
     * Ein angebotenes Grundstueck KAUFEN - das Abnahmekriterium aus Plan 15.
     *
     * <p>Preis, Besitzerwechsel und Gebuehr sind EIN {@link Zug}: Entweder ist alles
     * geschehen oder nichts. Die Gebuehr traegt der Verkaeufer, und sie faellt der Stadt zu.
     */
    public Entscheid kaufe(String welt, UUID kaeufer, int blockX, int blockZ) {
        if (welt == null || welt.isBlank() || kaeufer == null) {
            return Entscheid.nein(Bescheid.KEINE_STADTWELT);
        }
        Optional<Parzelle> stadt;
        Optional<Grundstueck> gefunden;
        try {
            stadt = lager.finde(welt, plan.feldNummer(blockX), plan.feldNummer(blockZ));
            // Nur ein Grundstueck DIESER Stadt: Das einer beendeten kann noch im
            // Zwischenspeicher liegen.
            gefunden = ablage.anZelle(welt, plan.zelleVon(blockX), plan.zelleVon(blockZ))
                    .filter(eines -> stadt.isPresent() && eines.stadtId() == stadt.get().id());
        } catch (RuntimeException | LinkageError fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, 0, 0L, fehler);
        }
        if (gefunden.isEmpty()) {
            return Entscheid.nein(Bescheid.KEIN_GRUNDSTUECK);
        }
        Grundstueck eines = gefunden.get();
        int zellen = eines.flaeche().zellen();
        if (!eines.stehtZumVerkauf()) {
            return Entscheid.nein(Bescheid.KEIN_ANGEBOT, zellen);
        }
        if (eines.gehoert(kaeufer)) {
            return Entscheid.nein(Bescheid.EIGENES_GRUNDSTUECK, zellen);
        }
        // Derselbe Riegel wie beim Anbieten: Ein Angebot des Stadtbesitzers, das vor dem
        // Ausbau oder vor einer kleineren Kante gestellt wurde, ist nicht mehr kaufbar.
        if (besitzerAusserhalbAusbau(stadt, eines)) {
            return Entscheid.nein(Bescheid.AUSSERHALB_AUSBAU, zellen);
        }
        try {
            if (steuersperre.gesperrt(kaeufer)) {
                return Entscheid.nein(Bescheid.STEUERSCHULD, zellen);
            }
            // Die Verkaufssperre der Stadt gilt auch fuer ALTE Angebote ihres Besitzers
            // [08.12.2026, Gesamtgutachten] - sonst liefe der Verkauf an ihr vorbei.
            if (stadt.isPresent() && stadt.get().gehoert(eines.eigentuemer())
                    && steuersperre.stadtGesperrt(stadt.get())) {
                return Entscheid.nein(Bescheid.STADT_GESPERRT, zellen);
            }
        } catch (RuntimeException | LinkageError fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, zellen, 0L, fehler);
        }
        long preis = eines.angebotspreis();
        // [N48] Der Stand der Auflage VOR dem Zug und nie darin: Der Hinweis danach hat
        // seinen eigenen Fang, und ein Kauf haengt nie an ihm.
        Optional<Parzelle> auflageVorher = auflageVorDerTat(welt, blockX, blockZ);
        Entscheid gekauft;
        try {
            gekauft = zug.fuehreAus(() -> kaufeImZug(stadt.get(), eines, kaeufer));
        } catch (Zug.Ungewiss fehler) {
            return Entscheid.geworfen(Bescheid.UNGEWISS, zellen, preis, fehler);
        } catch (RuntimeException | LinkageError fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, zellen, preis, fehler);
        }
        // NACH dem Zug und ausserhalb seines Fangs: Der Kauf ist geschehen.
        if (gekauft.bescheid() == Bescheid.GEKAUFT) {
            meldeNachDerTat(auflageVorher);
        }
        return gekauft;
    }

    private Entscheid kaufeImZug(Parzelle stadt, Grundstueck eines, UUID kaeufer) {
        int zellen = eines.flaeche().zellen();
        long preis = eines.angebotspreis();
        UUID verkaeufer = eines.eigentuemer();
        if (!kasse.abbuchen(kaeufer, preis, Buchungsgrund.GRUNDSTUECK_GEKAUFT)) {
            return Entscheid.nein(Bescheid.ZU_WENIG_MARK, zellen, preis);
        }
        // Hier liegt der Riegel gegen den Doppelkauf: Ohne das Angebot wirft die Ablage.
        Grundstueck neu = ablage.eigentuemerSetzen(eines.id(), kaeufer, preis);
        kasse.eroeffne(verkaeufer);
        kasse.gutschreiben(verkaeufer, preis, Buchungsgrund.GRUNDSTUECK_VERKAUFT);
        // Gefragt wird die GERECHNETE Gebuehr: Bei 0 Prozent oder 0 Mark ist sie 0, und eine
        // Zeile ueber 0 Mark waere eine ohne Geldbewegung.
        // Der Satz der Stadt - vom Besitzer gesetzt, in Grundwert bis Hoechstgebuehr.
        int prozent = gebuehrProzent(stadt);
        long gebuehr = Shopregel.gebuehrAuf(preis, prozent);
        if (gebuehr > 0L) {
            if (!kasse.abbuchen(verkaeufer, gebuehr, Buchungsgrund.GRUNDSTUECK_GEBUEHR)) {
                throw new IllegalStateException("Die Gebuehr ist nicht gedeckt, obwohl der"
                        + " Erloes schon gutgeschrieben ist");
            }
            stadtkasse.einzahlen(stadt, gebuehr, Buchungsgrund.STADTKASSE_GEBUEHR);
        }
        return new Entscheid(Bescheid.GEKAUFT, Optional.of(neu), zellen, preis, gebuehr,
                Optional.empty(), prozent);
    }

    /**
     * Die EINE Regel [C1] fuer Anbieten und Kaufen: Verkauft der STADTBESITZER ein
     * Grundstueck, das nicht ganz in der nutzbaren Flaeche liegt? Ein Buerger, der ein
     * altes Grundstueck im Aussenring gekauft hat, darf es weiterverkaufen - er hat dafuer
     * bezahlt.
     */
    private boolean besitzerAusserhalbAusbau(Optional<Parzelle> stadt, Grundstueck eines) {
        return ausbau != null && stadt.isPresent()
                && stadt.get().gehoert(eines.eigentuemer())
                && !ausbau.nutzbar(stadt.get(), eines.flaeche());
    }

    /** Die Grundstuecke dieser Welt, die zum Verkauf stehen. */
    public List<Grundstueck> angebote(String welt) {
        return ablage.angebote(welt);
    }

    /**
     * Das Grundstueck an dieser BLOCKstelle - fuer die Wache und fuer die Auskunft.
     *
     * <p>Wirft bei einer Stoerung, wie {@link Freistadtbuch#darfBauen} und aus demselben
     * Grund: Die Wache faengt das und antwortet NEIN.
     */
    public Optional<Grundstueck> anStelle(String welt, int blockX, int blockZ) {
        return ablage.anZelle(welt, plan.zelleVon(blockX), plan.zelleVon(blockZ));
    }

    /** Die Grundstuecke einer Stadt - fuer die Liste ihres Besitzers. */
    public List<Grundstueck> inStadt(long stadtId) {
        return ablage.inStadt(stadtId);
    }
}
