package de.freimarken.kern;

import java.util.LinkedHashSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Die Regeln rund um Parzellenbesitz: nehmen, schuetzen, Mitbauer.
 *
 * <p>Hier steht das Spiel, nicht die Technik. Kein Bukkit, keine Datenbank - nur
 * {@link Stadtgrenze} fuer die Geometrie, {@link BesitzLager} fuer die Ablage und
 * {@link Kasse} fuer das Geld. Dadurch laesst sich jede Regel ohne Server pruefen.
 *
 * <p>Bezahlt wird bewusst hier und nicht beim Aufrufer: Es gibt genau einen Weg, auf dem
 * eine Parzelle den Besitzer wechselt, und auf genau diesem Weg wird abgebucht. Wer das
 * Pruefen des Guthabens und das Abbuchen trennt, hat zwei Wege zur selben Tat - und einer
 * von beiden vergisst irgendwann das Abbuchen.
 *
 * <p>Die Grundregel des Schutzes ist absichtlich streng: Gebaut wird nur auf einer
 * Parzelle, die einem gehoert oder auf der man Mitbauer ist. Wege und Mauern gehoeren
 * niemandem, freie Parzellen auch nicht. Wer anfangen will, nimmt sich erst eine - und
 * die erste ist gratis.
 */
public final class Besitzbuch {

    /** Ausgang eines Versuchs. */
    public enum Bescheid {
        ERTEILT,
        /** Hier ist gar keine Parzelle - Weg, Mauer, andere Welt oder vor der Stadt. */
        KEINE_PARZELLE,
        /** Bauland in der Stadt, aber noch niemandem vergeben. Nicht KEINE_PARZELLE. */
        NOCH_FREI,
        /** Die Parzelle gehoert schon jemandem. */
        SCHON_VERGEBEN,
        /** Jenseits der Stadtgrenze - nicht zu verwechseln mit GRENZE_ERREICHT. */
        AUSSERHALB,
        /** Die Rangobergrenze ist erreicht. */
        GRENZE_ERREICHT,
        /** Das Guthaben reicht nicht. */
        ZU_WENIG_MARK,
        /** Der Handelnde ist nicht Eigentuemer. */
        NICHT_EIGENTUEMER,
        /** Der Spieler steht schon auf der Liste. */
        SCHON_EINGETRAGEN,
        /** Der Spieler stand gar nicht auf der Liste. */
        NICHT_EINGETRAGEN,
        /** Die Parzelle gehoert zu einer Gruppe - einzeln geht hier nichts. */
        TEIL_EINER_GRUPPE,
        /** Nebenan ist keine Parzelle vergeben. Nicht KEINE_PARZELLE - das meint den eigenen Stand. */
        NACHBAR_FREI,
        /** Die Nachbarparzelle gehoert einem anderen Spieler. */
        NACHBAR_FREMD,
        /** Die beiden Felder stecken in ZWEI VERSCHIEDENEN Gruppen. */
        SCHON_IN_GRUPPE,
        /** Die beiden Felder sind schon dasselbe Grundstueck. Nicht SCHON_IN_GRUPPE. */
        SCHON_ZUSAMMEN,
        /** Die Gruppe waere groesser, als der Rang erlaubt. Nicht GRENZE_ERREICHT - das zaehlt Parzellen. */
        GRUPPE_ZU_GROSS,
        /** Hier ist keine Gruppe, die sich auftrennen liesse. */
        KEINE_GRUPPE,
        /** Der Spieler steht auf dem gefuellten Weg seiner Gruppe, braucht aber eine Rasterzelle. */
        AUF_DEM_WEG,
        /** Ohne dieses Feld laege das Grundstueck in zwei Teilen. */
        HAELT_ZUSAMMEN,
        /** Grundsteuerschuld - Neukaufsperre, bis sie bezahlt ist [06.12.2026, Nutzer B1]. */
        STEUERSCHULD
    }

    /**
     * Antwort auf einen Versuch.
     *
     * @param bescheid was herausgekommen ist
     * @param kosten   was es gekostet hat bzw. gekostet haette, in Mark
     * @param parzelle die betroffene Parzelle, falls es eine gibt
     */
    public record Entscheid(Bescheid bescheid, long kosten, Optional<Parzelle> parzelle) {

        public boolean erteilt() {
            return bescheid == Bescheid.ERTEILT;
        }

        static Entscheid nein(Bescheid grund) {
            return new Entscheid(grund, 0L, Optional.empty());
        }

        static Entscheid nein(Bescheid grund, long kosten) {
            return new Entscheid(grund, kosten, Optional.empty());
        }
    }

    private final Stadtgrenze grenze;
    private final Rasterplan plan;
    private final BesitzLager lager;
    private final Kasse kasse;

    /**
     * Woher die Preise kommen.
     *
     * <p>Das Feld darf {@code final} bleiben, weil nicht der WERT eingefroren wird,
     * sondern der Zugang zu ihm: Der Preis wird genau in dem Augenblick geholt, in dem
     * abgebucht wird. Damit ist der Preis einer Buchung immer der Preis, der galt.
     *
     * <p>Das Besitzbuch selbst muss stehen bleiben - ParzellenBefehle, Schutzwache und
     * Ankunftswache halten es, und die Knoten des Befehlsbaums zeigen darauf. Ein beim
     * Neuladen neu gebautes Besitzbuch waere unsichtbar wirkungslos.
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

    /** Was nicht zu haben ist - ab Werk nichts, siehe {@link Parzellensperre} [R61a]. */
    private Parzellensperre reservierung = Parzellensperre.KEINE;

    /** Die echte Reservierung hereingeben - einmal beim Start. */
    public void gibReservierung(Parzellensperre sperre) {
        this.reservierung = java.util.Objects.requireNonNull(sperre, "sperre");
    }

    /**
     * Ob hier eine Parzelle liegt, die reserviert ist und niemandem gehoert [R61a].
     *
     * <p>Die EINE Frage fuer {@code /parzelle nehmen}, {@code /parzelle info} und den
     * Handbalken der Schutzwache - sonst sagte einer davon weiter "frei".
     */
    public boolean reserviert(String welt, int weltX, int weltZ) {
        if (plan.feldBei(weltX, weltZ) != Rasterplan.Feld.PARZELLE) {
            return false;
        }
        int px = plan.parzelleX(weltX);
        int pz = plan.parzelleZ(weltZ);
        return reservierung.gesperrt(px, pz) && lager.finde(welt, px, pz).isEmpty();
    }

    public Besitzbuch(Stadtgrenze grenze, BesitzLager lager, Kasse kasse,
                      Wirtschaftsstand wirtschaft, Zug zug) {
        this.grenze = grenze;
        this.plan = grenze.plan();
        this.lager = lager;
        this.kasse = kasse;
        this.wirtschaft = wirtschaft;
        this.zug = zug;
    }

    /** Wie weit die Stadt reicht. */
    public Stadtgrenze grenze() {
        return grenze;
    }

    public Rasterplan plan() {
        return plan;
    }

    public Kasse kasse() {
        return kasse;
    }

    /**
     * Alle Parzellen dieses Spielers in dieser Welt, nach Lage sortiert.
     *
     * <p>Geht ueber das Buch und nicht am Lager vorbei: Sonst haette ein Aufrufer zwei
     * Ansprechpartner, und der Grund, warum das Lager hinter dem Buch liegt, waere hin.
     */
    public List<Parzelle> parzellenVon(String welt, UUID spieler) {
        return lager.vonSpieler(welt, spieler);
    }

    /** Wie viele Parzellen er hat - dieselbe Zahl, nach der {@link #nehmen} den Preis rechnet. */
    public int anzahlVon(String welt, UUID spieler) {
        return lager.anzahlVon(welt, spieler);
    }

    /** Was seine NAECHSTE Parzelle jetzt kostet [R61b]. */
    public long preisDerNaechsten(String welt, UUID spieler) {
        return wirtschaft.werte().preise().preisFuerNaechste(anzahlVon(welt, spieler));
    }

    /**
     * Die naechsten {@code anzahl} freien Parzellen von der Mitte nach aussen, je als
     * {@code [x, z]} [R61b] - ohne reservierte. EIN Griff in die Ablage; vergeben wird erst
     * mit {@link #nehmen}, und dort gilt jeder Riegel noch einmal.
     */
    public List<int[]> freieNahe(String welt, int anzahl) {
        Set<Long> belegt = new HashSet<>();
        for (Parzelle vorhanden : lager.besitzIn(welt, Art.PARZELLE)) {
            belegt.add(schluessel(vorhanden.x(), vorhanden.z()));
        }
        int weiteste = Math.max(Math.max(grenze.bisX(), -grenze.vonX()),
                Math.max(grenze.bisZ(), -grenze.vonZ()));
        return Feldfenster.ringweise(weiteste, anzahl, (x, z) -> grenze.enthaeltParzelle(x, z)
                && !reservierung.gesperrt(x, z) && !belegt.contains(schluessel(x, z)));
    }

    private static long schluessel(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    /** Die Parzelle an dieser WELTkoordinate, falls dort ueberhaupt Bauland ist. */
    public Optional<Parzelle> parzelleAn(String welt, int weltX, int weltZ) {
        if (plan.feldBei(weltX, weltZ) != Rasterplan.Feld.PARZELLE) {
            return Optional.empty();
        }
        return lager.finde(welt, plan.parzelleX(weltX), plan.parzelleZ(weltZ));
    }

    /**
     * Darf dieser Spieler an dieser Stelle bauen oder abbauen?
     *
     * <p>Bewusst ohne Sonderfall fuer das Team: Wer mehr darf, bekommt das ueber ein Recht
     * und nicht dadurch, dass diese Regel aufgeweicht wird. Die Regel hier beantwortet
     * genau eine Frage, und sie beantwortet sie fuer alle gleich.
     */
    public boolean darfBauen(String welt, UUID spieler, int weltX, int weltZ) {
        return zustaendigerBesitz(welt, weltX, weltZ)
                .map(parzelle -> parzelle.darfBauen(spieler))
                .orElse(false);
    }

    /**
     * Der Besitz, der an dieser Stelle das Bauen regelt - Bauland oder Gruppeninneres.
     *
     * <p>Getrennt von {@link #parzelleAn}, und das ist der ganze Punkt: Jene Methode
     * beantwortet "auf welcher Rasterzelle stehe ich", und auf dem Band zwischen zwei
     * Zellen liefert {@code floorDiv} dafuer immer die KLEINERE der beiden. Ein
     * Schreibbefehl, der daraus seine Zeile zieht, traefe unter Umstaenden das
     * Nachbargrundstueck. Hier geht es um die andere Frage: Wem gehoert dieser Block?
     *
     * <p>Zugeschlagen wird nur das INNERE einer Gruppe. Der Aussenring bleibt Weg - sonst
     * waere die Gruppe von aussen nicht mehr abgegrenzt, und zwei benachbarte Gruppen
     * haetten keine Strasse mehr zwischen sich.
     *
     * <p>Zurueckgegeben wird die Ankerzelle und nicht die Gruppenzeile: Jedes Kind traegt
     * Eigentuemer, Mitbauer und Zustand vollstaendig (Plan 6.1), also ist jedes Kind eine
     * gueltige Antwort auf "wer darf hier bauen".
     *
     * <p>Was das im Hauptfaden kostet: auf Bauland EIN Nachsehen wie bisher. Auf Weg und
     * Mauer bisher keines, jetzt eines - und nur im Inneren einer Gruppe zwei bis vier.
     * Das ist der ehrliche Preis dafuer, dass ein gefuellter Weg bebaubar ist; ohne ihn
     * zahlte der Spieler 20.000 Mark fuer einen Grasstreifen, den er nicht anfassen darf.
     * Alle diese Abfragen gehen durch den Zwischenspeicher, der auch leere Antworten
     * einlagert.
     */
    public Optional<Parzelle> zustaendigerBesitz(String welt, int weltX, int weltZ) {
        Optional<Parzelle> anker =
                lager.finde(welt, plan.parzelleX(weltX), plan.parzelleZ(weltZ));
        if (plan.feldBei(weltX, weltZ) == Rasterplan.Feld.PARZELLE) {
            return anker;
        }
        // Der Kurzschluss steht VOR dem Bau der Lambda: Steckt die Ankerzelle in keiner
        // Gruppe, ist die Antwort nach einem Nachsehen fertig und es wird nichts belegt.
        if (anker.isEmpty() || !anker.get().hatElternteil()) {
            return Optional.empty();
        }
        long gruppe = anker.get().elternId();
        return plan.imInneren(weltX, weltZ,
                (zx, zz) -> lager.finde(welt, zx, zz)
                        .filter(kind -> kind.elternId() == gruppe)
                        .isPresent())
                ? anker
                : Optional.empty();
    }

    /**
     * Eine Parzelle nehmen.
     *
     * <p>Bei Erfolg ist der Preis bereits abgebucht. Bei jedem anderen Bescheid ist
     * nichts passiert - auch nicht an der Kasse.
     *
     * @param welt            Weltschluessel
     * @param spieler         wer sie haben will
     * @param weltX           Weltkoordinate, an der er steht
     * @param weltZ           Weltkoordinate, an der er steht
     * @param hoechstzahl     wie viele Parzellen sein Rang erlaubt
     */
    public Entscheid nehmen(String welt, UUID spieler, int weltX, int weltZ,
                            int hoechstzahl) {
        if (plan.feldBei(weltX, weltZ) != Rasterplan.Feld.PARZELLE) {
            return Entscheid.nein(Bescheid.KEINE_PARZELLE);
        }
        int px = plan.parzelleX(weltX);
        int pz = plan.parzelleZ(weltZ);

        Optional<Parzelle> vorhanden = lager.finde(welt, px, pz);
        if (vorhanden.isPresent()) {
            return new Entscheid(Bescheid.SCHON_VERGEBEN, 0L, vorhanden);
        }

        if (!grenze.enthaeltParzelle(px, pz)) {
            return Entscheid.nein(Bescheid.AUSSERHALB);
        }
        // NACH dem Eigentuemer: Wer die Parzelle schon hat, liest nichts von einer
        // Reservierung. Den eigenen Satz waehlt der Aufrufer ueber reserviert() [R61a].
        if (reservierung.gesperrt(px, pz)) {
            return Entscheid.nein(Bescheid.KEINE_PARZELLE);
        }

        int bereits = lager.anzahlVon(welt, spieler);
        if (bereits >= hoechstzahl) {
            return Entscheid.nein(Bescheid.GRENZE_ERREICHT);
        }
        if (steuersperre.gesperrt(spieler)) {
            return Entscheid.nein(Bescheid.STEUERSCHULD);
        }

        long preis = wirtschaft.werte().preise().preisFuerNaechste(bereits);
        // EIN Zug: Nehmen zwei Spieler im selben Augenblick dieselbe Parzelle, laesst der
        // eindeutige Schluessel in der Datenbank den zweiten auflaufen - und bezahlt ist dann
        // auch nichts.
        return zug.fuehreAus(() ->
                kasse.abbuchen(spieler, preis, Buchungsgrund.PARZELLE_GEKAUFT)
                        ? new Entscheid(Bescheid.ERTEILT, preis,
                                Optional.of(lager.anlegen(welt, px, pz, spieler, preis)))
                        : Entscheid.nein(Bescheid.ZU_WENIG_MARK, preis));
    }

    /** Ob eine Tat auf einem Gruppenkind erlaubt ist oder dort verweigert wird. */
    private enum AufGruppe {
        /** Die Tat wirkt auf die ganze Gruppe - das Lager schreibt auf alle Kinder durch. */
        ERLAUBT,
        /** Die Tat meint ein einzelnes Feld und waere auf einer Gruppe missverstaendlich. */
        VERWEIGERN
    }

    /**
     * Die Zeile, auf die eine Aenderung geschrieben wird - bei einem Gruppenkind die Gruppe.
     *
     * <p>Das Umlenken an einer Stelle. Geprueft wird am Kind, weil es Eigentuemer und
     * Mitbauer vollstaendig traegt; geschrieben wird an der Gruppe, und von dort schreibt
     * das Lager auf alle Kinder durch.
     */
    private static long schreibZiel(Parzelle parzelle) {
        return parzelle.hatElternteil() ? parzelle.elternId() : parzelle.id();
    }

    /**
     * Was einer Aenderung an dieser Stelle entgegensteht - leer heisst: nichts.
     *
     * <p>Die eine Stelle fuer den Dreischritt, den Mitbauer-Eintragen, Mitbauer-Austragen
     * und Aufgeben vorher jeweils fuer sich erledigt haben. Sobald es Kindzeilen gibt,
     * braucht jeder dieser Wege dieselbe Pruefung - und einer von dreien wuerde sie
     * vergessen. Genau das ist hier schon einmal passiert: Zwei von sieben Befehlen hatten
     * die Weltpruefung nicht, bis sie in {@code ortInMarkstadt} zusammengezogen wurde.
     *
     * <p>Gibt nur das HINDERNIS zurueck, nie eine Erlaubnis. Ein durchgereichter Entscheid
     * mit {@code ERTEILT} meldete dem Spieler "Erledigt.", ohne dass etwas geschehen waere.
     */
    private Optional<Entscheid> hindernis(Optional<Parzelle> gefunden, UUID handelnder,
                                          AufGruppe aufGruppe, int weltX, int weltZ) {
        if (gefunden.isEmpty()) {
            // "Hier ist keine Parzelle" stimmt auf dem Weg und vor der Stadt - auf freiem
            // Bauland ist es falsch. Dort GIBT es die Parzelle, sie gehoert nur noch
            // niemandem, und /parzelle info sagt an derselben Stelle "frei". Ein Spieler,
            // der zwei verschiedene Antworten auf denselben Block bekommt, sucht den
            // Fehler bei sich.
            //
            // Die Unterscheidung steht hier und nicht bei den sieben Aufrufern: Sie
            // brauchen alle dieselbe, und sechs davon kommen ueber zustaendigerBesitz,
            // kennen das Feld unter sich also gar nicht.
            boolean aufBauland = plan.feldBei(weltX, weltZ) == Rasterplan.Feld.PARZELLE
                    && grenze.enthaeltParzelle(plan.parzelleX(weltX), plan.parzelleZ(weltZ))
                    // "Nimm sie mit /parzelle nehmen" waere hier ein Rat ins Leere [R61a].
                    && !reservierung.gesperrt(plan.parzelleX(weltX), plan.parzelleZ(weltZ));
            return Optional.of(Entscheid.nein(
                    aufBauland ? Bescheid.NOCH_FREI : Bescheid.KEINE_PARZELLE));
        }
        Parzelle parzelle = gefunden.get();
        if (!parzelle.gehoert(handelnder)) {
            return Optional.of(new Entscheid(Bescheid.NICHT_EIGENTUEMER, 0L, gefunden));
        }
        if (aufGruppe == AufGruppe.VERWEIGERN && parzelle.hatElternteil()) {
            // Eigentuemer und Mitbauer stehen am Kind zwar vollstaendig - nur so bleibt
            // darfBauen eine Abfrage ohne Umweg -, geschrieben wird aber ausschliesslich
            // ueber die Gruppe. Verweigern ist die rueckholbare Antwort: Ein halb
            // durchgeschriebener Besitzerwechsel waere es nicht.
            return Optional.of(new Entscheid(Bescheid.TEIL_EINER_GRUPPE, 0L, gefunden));
        }
        return Optional.empty();
    }

    // --- Zusammenlegen und Auftrennen ------------------------------------------

    /**
     * Was ein Zusammenlegen kosten wuerde und ob es ginge - ohne etwas zu tun.
     *
     * <p>Fuer die Warnung vor der Bestaetigung. Schreibt nichts, auch nicht an der Kasse.
     */
    public Entscheid pruefeZusammenlegen(String welt, UUID eigentuemer, int weltX, int weltZ,
                                         Richtung richtung, int hoechsteFelder) {
        return zusammenlegenWeg(welt, eigentuemer, weltX, weltZ, richtung, hoechsteFelder,
                false);
    }

    /**
     * Zwei benachbarte Felder zu einer Gruppe machen - oder ein Feld an eine Gruppe
     * anhaengen.
     *
     * <p>Bei Erfolg ist die Gebuehr abgebucht und die Ablage geaendert. Bei jedem anderen
     * Bescheid ist nichts passiert, auch nicht an der Kasse.
     *
     * <p>Die Welt wird hier NICHT angefasst. Das ist Absicht: Die Ablage fuehrt, die Welt
     * folgt. Gefuellte Bloecke ohne Recht darauf waeren das Fehlerbild, das wie ein
     * Rechtefehler aussieht und keiner ist.
     *
     * @param hoechsteFelder wie viele Felder eine Gruppe bei seinem Rang haben darf
     */
    public Entscheid zusammenlegen(String welt, UUID eigentuemer, int weltX, int weltZ,
                                   Richtung richtung, int hoechsteFelder) {
        return zusammenlegenWeg(welt, eigentuemer, weltX, weltZ, richtung, hoechsteFelder,
                true);
    }

    /**
     * Pruefen und auf Wunsch tun - damit die Warnung dieselbe Rechnung liest wie die Tat.
     *
     * <p>Zwei getrennte Methoden haetten zwei Gebuehrenformeln, und eine davon wuerde
     * irgendwann nicht mitgepflegt. Dann nennt die Warnung einen anderen Betrag als den,
     * der abgebucht wird.
     *
     * <p>Die Reihenfolge der Pruefungen ist Absicht: erst der Ort, dann die Person, dann
     * der Rang, zuletzt das Geld. Rang VOR Geld, weil "dir fehlen 30.000" ihn verdienen
     * schickt - und wenn er wiederkommt, sagt die Rangobergrenze trotzdem nein. Geld
     * zuletzt auch deshalb, weil es die einzige Pruefung ist, die bei Erfolg schreibt.
     */
    private Entscheid zusammenlegenWeg(String welt, UUID eigentuemer, int weltX, int weltZ,
                                       Richtung richtung, int hoechsteFelder,
                                       boolean wirklich) {
        // 1. Wo steht er? Auf dem gefuellten Weg seiner eigenen Gruppe braucht dieser
        // Befehl trotzdem eine bestimmte Rasterzelle - floorDiv naehme dort die kleinere
        // Nachbarzelle, und das waere womoeglich das falsche Feld.
        if (plan.feldBei(weltX, weltZ) != Rasterplan.Feld.PARZELLE) {
            return Entscheid.nein(zustaendigerBesitz(welt, weltX, weltZ).isPresent()
                    ? Bescheid.AUF_DEM_WEG
                    : Bescheid.KEINE_PARZELLE);
        }

        int px = plan.parzelleX(weltX);
        int pz = plan.parzelleZ(weltZ);
        Optional<Parzelle> hier = lager.finde(welt, px, pz);
        Optional<Entscheid> stehtEntgegen = hindernis(hier, eigentuemer, AufGruppe.ERLAUBT, weltX, weltZ);
        if (stehtEntgegen.isPresent()) {
            return stehtEntgegen.get();
        }

        int nx = px + richtung.dx();
        int nz = pz + richtung.dz();
        if (!grenze.enthaeltParzelle(nx, nz)) {
            return Entscheid.nein(Bescheid.AUSSERHALB);
        }
        Optional<Parzelle> drueben = lager.finde(welt, nx, nz);
        if (drueben.isEmpty()) {
            return Entscheid.nein(Bescheid.NACHBAR_FREI);
        }
        if (!drueben.get().gehoert(eigentuemer)) {
            return new Entscheid(Bescheid.NACHBAR_FREMD, 0L, drueben);
        }

        Parzelle a = hier.get();
        Parzelle b = drueben.get();
        if (a.hatElternteil() && b.hatElternteil()) {
            // Zwei Faelle, die sich fuer den Spieler voellig verschieden anfuehlen, und
            // deshalb zwei Bescheide. Wer zweimal in dieselbe Richtung zusammenlegt - weil
            // er nicht gesehen hat, dass es beim ersten Mal geklappt hat -, soll nicht
            // lesen, seine Felder gehoerten "zu einer Gruppe", als waere da etwas im Weg.
            // Es IST seine Gruppe.
            if (a.elternId() == b.elternId()) {
                return new Entscheid(Bescheid.SCHON_ZUSAMMEN, 0L, hier);
            }
            // Zwei Gruppen zu vereinigen wuerde aus dem Zusammenhang eine Graphensuche
            // machen. Wer das will, trennt eine davon auf und haengt die Felder einzeln an.
            return new Entscheid(Bescheid.SCHON_IN_GRUPPE, 0L, hier);
        }

        // Welches der beiden die Gruppe ist, entscheidet die Lage und nicht, wo der
        // Spieler zufaellig steht - sonst scheiterte das voellig legale "loses Feld an
        // die eigene Gruppe anhaengen" allein an seinem Standort.
        long gruppeId = a.hatElternteil() ? a.elternId()
                : b.hatElternteil() ? b.elternId()
                : Parzelle.KEIN_ELTERNTEIL;
        Parzelle beitreter = a.hatElternteil() ? b : a;

        int bisher = gruppeId == Parzelle.KEIN_ELTERNTEIL ? 1 : lager.kinderVon(gruppeId).size();
        int nachher = bisher + 1;
        long gebuehr = wirtschaft.werte().preise().zusammenlegungsGebuehr(nachher);
        if (nachher > hoechsteFelder) {
            return Entscheid.nein(Bescheid.GRUPPE_ZU_GROSS, gebuehr);
        }
        // Auch in der Warnung: Pruefen und Tun lesen dieselbe Rechnung.
        if (steuersperre.gesperrt(eigentuemer)) {
            return Entscheid.nein(Bescheid.STEUERSCHULD, gebuehr);
        }

        // Die Vereinigung der Mitbauer. Leeren waere stiller Rechteverlust, "die des
        // ersten" haenge davon ab, wo der Spieler steht.
        Set<UUID> zusammen = new LinkedHashSet<>(a.mitbauer());
        zusammen.addAll(b.mitbauer());

        if (!wirklich) {
            return new Entscheid(Bescheid.ERTEILT, gebuehr, hier);
        }
        List<Long> neueFelder = gruppeId == Parzelle.KEIN_ELTERNTEIL
                ? List.of(a.id(), b.id())
                : List.of(beitreter.id());
        long gruppe = gruppeId;
        Optional<Long> gesetzt = zug.fuehreAus(() ->
                kasse.abbuchen(eigentuemer, gebuehr, Buchungsgrund.ZUSAMMENLEGUNG)
                        ? Optional.of(lager.gruppeSetzen(gruppe, welt, eigentuemer, zusammen,
                                gebuehr, neueFelder))
                        : Optional.empty());
        if (gesetzt.isEmpty()) {
            return Entscheid.nein(Bescheid.ZU_WENIG_MARK, gebuehr);
        }
        long id = gesetzt.get();
        return new Entscheid(Bescheid.ERTEILT, gebuehr,
                lager.finde(welt, px, pz).or(() -> lager.kinderVon(id).stream().findFirst()));
    }

    /** Ob hier eine Gruppe liegt, die sich auftrennen liesse - ohne etwas zu tun. */
    public Entscheid pruefeAuftrennen(String welt, UUID eigentuemer, int weltX, int weltZ) {
        return auftrennenWeg(welt, eigentuemer, weltX, weltZ, false);
    }

    /**
     * Eine Gruppe aufloesen - die Felder werden wieder eigenstaendig.
     *
     * <p>Kostet nichts und zahlt nichts zurueck, wie das Aufgeben. Plan 6.3 verlangt den
     * Weg ausdruecklich: "sonst ist jeder Fehlgriff endgueltig."
     */
    public Entscheid auftrennen(String welt, UUID eigentuemer, int weltX, int weltZ) {
        return auftrennenWeg(welt, eigentuemer, weltX, weltZ, true);
    }

    private Entscheid auftrennenWeg(String welt, UUID eigentuemer, int weltX, int weltZ,
                                    boolean wirklich) {
        Optional<Parzelle> gefunden = zustaendigerBesitz(welt, weltX, weltZ);
        Optional<Entscheid> stehtEntgegen = hindernis(gefunden, eigentuemer, AufGruppe.ERLAUBT, weltX, weltZ);
        if (stehtEntgegen.isPresent()) {
            return stehtEntgegen.get();
        }
        Parzelle parzelle = gefunden.get();
        if (!parzelle.hatElternteil()) {
            return new Entscheid(Bescheid.KEINE_GRUPPE, 0L, gefunden);
        }
        if (wirklich) {
            lager.auftrennen(parzelle.elternId());
        }
        return new Entscheid(Bescheid.ERTEILT, 0L, gefunden);
    }

    /** Ob sich das Feld hier aus seiner Gruppe loesen liesse - ohne etwas zu tun. */
    public Entscheid pruefeHerausloesen(String welt, UUID eigentuemer, int weltX, int weltZ) {
        return herausloesenWeg(welt, eigentuemer, weltX, weltZ, false);
    }

    /**
     * Ein einzelnes Feld aus seiner Gruppe loesen - der Rest bleibt ein Grundstueck.
     *
     * <p>Gemeint ist das Feld, auf dem der Spieler steht. Der ganze Weg bleibt daneben
     * bestehen ({@link #auftrennen}): Wer vier Felder verbunden hat und eines abgeben will,
     * verlor sonst alle Wege dazwischen und musste dreimal neu zusammenlegen, Gebuehr
     * inbegriffen.
     *
     * <p>Bei einer Gruppe aus zwei Feldern loest sich nichts einzeln: Was uebrig bliebe,
     * waere ein einzelnes Feld, und eine Gruppe aus einem Feld gibt es nicht - sie
     * veraendert in der Welt nichts und waere nur eine Zeile, die niemand mehr los wird.
     * Dann wird ganz aufgetrennt, und das Ergebnis ist dasselbe.
     *
     * <p>Kostet nichts und zahlt nichts zurueck, wie das Auftrennen.
     */
    public Entscheid herausloesen(String welt, UUID eigentuemer, int weltX, int weltZ) {
        return herausloesenWeg(welt, eigentuemer, weltX, weltZ, true);
    }

    private Entscheid herausloesenWeg(String welt, UUID eigentuemer, int weltX, int weltZ,
                                      boolean wirklich) {
        // Wie beim Zusammenlegen: Auf dem gefuellten Weg ist nicht entschieden, welches
        // Feld gemeint ist - floorDiv naehme dort die kleinere Nachbarzelle.
        if (plan.feldBei(weltX, weltZ) != Rasterplan.Feld.PARZELLE) {
            return Entscheid.nein(zustaendigerBesitz(welt, weltX, weltZ).isPresent()
                    ? Bescheid.AUF_DEM_WEG
                    : Bescheid.KEINE_PARZELLE);
        }
        Optional<Parzelle> hier = lager.finde(welt, plan.parzelleX(weltX),
                plan.parzelleZ(weltZ));
        Optional<Entscheid> stehtEntgegen = hindernis(hier, eigentuemer, AufGruppe.ERLAUBT, weltX, weltZ);
        if (stehtEntgegen.isPresent()) {
            return stehtEntgegen.get();
        }
        Parzelle feld = hier.get();
        if (!feld.hatElternteil()) {
            return new Entscheid(Bescheid.KEINE_GRUPPE, 0L, hier);
        }
        List<Parzelle> gruppe = lager.kinderVon(feld.elternId());
        // Erst ab drei Feldern kann ueberhaupt etwas zerreissen, und erst ab drei bleibt
        // nach dem Loesen eine Gruppe uebrig.
        if (gruppe.size() > 2
                && !Gruppenflaeche.aus(gruppe).bleibtGanzOhne(feld.x(), feld.z())) {
            return new Entscheid(Bescheid.HAELT_ZUSAMMEN, 0L, hier);
        }
        if (wirklich) {
            if (gruppe.size() > 2) {
                lager.ausGruppeLoesen(feld.id());
            } else {
                lager.auftrennen(feld.elternId());
            }
        }
        return new Entscheid(Bescheid.ERTEILT, 0L, hier);
    }

    /** Die Felder der Gruppe an dieser Stelle - leer, wenn dort keine Gruppe liegt. */
    public List<Parzelle> gruppenFelder(String welt, int weltX, int weltZ) {
        return zustaendigerBesitz(welt, weltX, weltZ)
                .filter(Parzelle::hatElternteil)
                .map(parzelle -> lager.kinderVon(parzelle.elternId()))
                .orElseGet(List::of);
    }

    /** Einen Mitbauer eintragen. Nur der Eigentuemer darf das. */
    public Entscheid mitbauerHinzufuegen(String welt, UUID eigentuemer, int weltX, int weltZ,
                                         UUID neuerMitbauer) {
        Optional<Parzelle> gefunden = zustaendigerBesitz(welt, weltX, weltZ);
        Optional<Entscheid> stehtEntgegen = hindernis(gefunden, eigentuemer, AufGruppe.ERLAUBT, weltX, weltZ);
        if (stehtEntgegen.isPresent()) {
            return stehtEntgegen.get();
        }
        Parzelle parzelle = gefunden.get();
        if (parzelle.mitbauer().contains(neuerMitbauer) || parzelle.gehoert(neuerMitbauer)) {
            return new Entscheid(Bescheid.SCHON_EINGETRAGEN, 0L, gefunden);
        }
        Set<UUID> neu = new LinkedHashSet<>(parzelle.mitbauer());
        neu.add(neuerMitbauer);
        lager.mitbauerSetzen(schreibZiel(parzelle), neu);
        return new Entscheid(Bescheid.ERTEILT, 0L,
                lager.finde(welt, parzelle.x(), parzelle.z()));
    }

    /** Einen Mitbauer austragen. Nur der Eigentuemer darf das. */
    public Entscheid mitbauerEntfernen(String welt, UUID eigentuemer, int weltX, int weltZ,
                                       UUID bisherigerMitbauer) {
        Optional<Parzelle> gefunden = zustaendigerBesitz(welt, weltX, weltZ);
        Optional<Entscheid> stehtEntgegen = hindernis(gefunden, eigentuemer, AufGruppe.ERLAUBT, weltX, weltZ);
        if (stehtEntgegen.isPresent()) {
            return stehtEntgegen.get();
        }
        Parzelle parzelle = gefunden.get();
        if (!parzelle.mitbauer().contains(bisherigerMitbauer)) {
            return new Entscheid(Bescheid.NICHT_EINGETRAGEN, 0L, gefunden);
        }
        Set<UUID> neu = new LinkedHashSet<>(parzelle.mitbauer());
        neu.remove(bisherigerMitbauer);
        lager.mitbauerSetzen(schreibZiel(parzelle), neu);
        return new Entscheid(Bescheid.ERTEILT, 0L,
                lager.finde(welt, parzelle.x(), parzelle.z()));
    }

    /** Der Shopabbau beim Aufgeben und Freigeben [I42 Nacharbeit] - ab Werk keiner. */
    private Shopabbau.Anschluss shopabbau = Shopabbau.Anschluss.KEINER;

    /** Den Shopabbau hereingeben - einmal beim Start. */
    public void gibShopabbau(Shopabbau.Anschluss anschluss) {
        this.shopabbau = anschluss == null ? Shopabbau.Anschluss.KEINER : anschluss;
    }

    /** Der Raum einer Parzelle fuer Abbau UND Auskunft - derselbe [B43 Nacharbeit]. */
    private Shopabbau.Raum shopraum(String welt, Parzelle parzelle) {
        return (w, x, y, z) -> welt.equals(w)
                && plan.feldBei(x, z) == Rasterplan.Feld.PARZELLE
                && plan.parzelleX(x) == parzelle.x()
                && plan.parzelleZ(z) == parzelle.z();
    }

    /**
     * Die Spielershops, die auf diesem Grund noch stehen [B43 Nacharbeit] - nach einem
     * GESTOERT fuer die Meldung, WELCHE und WO. Derselbe Raum wie beim Abbau. Nur lesen;
     * leer bei einer Stoerung (dann bleibt die allgemeine Meldung).
     */
    public List<Kistenshop> stehendeShops(String welt, int weltX, int weltZ) {
        try {
            Optional<Parzelle> gefunden = zustaendigerBesitz(welt, weltX, weltZ);
            return gefunden.isEmpty() ? List.of()
                    : shopabbau.stehend(shopraum(welt, gefunden.get()));
        } catch (RuntimeException fehler) {
            return List.of();
        }
    }

    /**
     * Eine Parzelle aufgeben.
     *
     * <p>Ohne Rueckzahlung: Sonst waere Kaufen und Aufgeben ein Weg, die Preisstaffel
     * zurueckzusetzen - man kauft die teure sechste, gibt die billige zweite auf und steht
     * guenstiger da als vorher.
     */
    public Entscheid aufgeben(String welt, UUID eigentuemer, int weltX, int weltZ) {
        Optional<Parzelle> gefunden = zustaendigerBesitz(welt, weltX, weltZ);
        // VERWEIGERN, nicht ERLAUBT: "/parzelle aufgeben bestaetigen 3 7" nennt EIN Feld.
        // Durchgeschrieben loeschte es die ganze Gruppe - und genau diese Bestaetigung
        // ist die Sicherung, die so etwas verhindern soll.
        Optional<Entscheid> stehtEntgegen = hindernis(gefunden, eigentuemer, AufGruppe.VERWEIGERN, weltX, weltZ);
        if (stehtEntgegen.isPresent()) {
            return stehtEntgegen.get();
        }
        Parzelle parzelle = gefunden.get();
        // DIE SHOPS GEHEN VOR DER PARZELLE [I42 Nacharbeit]: Neue laesst Shopbuch hier
        // nicht zu, es geht um Altbestaende. Bleibt einer stehen, bleibt die Parzelle.
        if (!shopabbau.raeume(shopraum(welt, parzelle),
                "Parzelle " + parzelle.x() + "/" + parzelle.z())) {
            // Kein eigener Bescheid: derselbe Weg wie ein werfendes Lager beim Loeschen -
            // nichts ist geaendert, der Befehl meldet den Fehler.
            throw new IllegalStateException("Parzelle " + parzelle.x() + "/"
                    + parzelle.z() + ": Kistenshops nicht abgebaut - sie bleibt vergeben");
        }
        lager.entfernen(parzelle.id());
        return new Entscheid(Bescheid.ERTEILT, 0L, gefunden);
    }

    // --- Was der Betreiber darf -----------------------------------------------

    /**
     * Besitz auf einen anderen Spieler uebertragen - ohne Geld und ohne Zustimmung.
     *
     * <p><b>Der Betreiber greift nicht AN der Eigentuemerpruefung vorbei, er tritt an
     * deren Stelle:</b> Als Handelnder wird der heutige Eigentuemer eingesetzt, und
     * damit bleibt {@link #hindernis} vollstaendig in Kraft - die Unterscheidung
     * zwischen "hier ist keine Parzelle" und "hier ist noch frei" ebenso wie die
     * Verweigerung auf einem einzelnen Feld einer Gruppe. Eine eigene Kette von
     * Pruefungen waere die zweite Wahrheit darueber, was an einer Stelle geht.
     *
     * <p><b>Die Rangobergrenze wird hier NICHT geprueft</b> [22.11.2026], und das hat
     * zwei Gruende. Der eine ist technisch: Die Grenze eines Spielers steht in seinen
     * RECHTEN, und die sind im Plugin nur fuer einen anwesenden Spieler lesbar
     * ({@code Rangzahl.ausRecht} nimmt einen {@code Player}). Eine Pruefung hier liesse
     * ein Uebertragen nur an gerade Anwesende zu - und eine Korrektur betrifft meist
     * genau den, der nicht da ist. Ein Rueckfall auf die Vorgabe aus der
     * {@code config.yml} waere schlimmer als keine Pruefung: Er wiese einen
     * hochgestuften Spieler ab, als haette er seine Stufe nicht.
     *
     * <p>Der andere Grund ist der wichtigere: Die Grenze ist keine Zusicherung ueber die
     * DATEN, sondern eine Schranke beim Selbst-Nehmen. Wird ein Rang herabgesetzt, haelt
     * der Spieler weiterhin mehr Parzellen, als seine Stufe hergibt - das Plugin nimmt
     * ihm keine weg. "Niemand haelt mehr als seine Stufe" gilt also ohnehin nicht, und
     * eine Pruefung an dieser Stelle haette nichts geschuetzt, sondern nur die Korrektur
     * verhindert. Was der Betreiber bekommt, ist die neue ZAHL - urteilen soll er selbst.
     *
     * <p>Ohne Rueckzahlung und ohne Kaufpreis: Es ist eine Korrektur, kein Handel. Der
     * Kaufweg ist {@code Grundstuecksbuch.kaufe}, und er braucht ein Angebot.
     */
    public Entscheid betreiberUebertragen(String welt, int weltX, int weltZ, UUID anWen) {
        if (anWen == null) {
            throw new IllegalArgumentException("Ohne Empfaenger gibt es keine"
                    + " Uebertragung");
        }
        Optional<Parzelle> gefunden = zustaendigerBesitz(welt, weltX, weltZ);
        // ERLAUBT und nicht VERWEIGERN, und das ist ein Fund aus der Probe
        // [22.11.2026]: zustaendigerBesitz gibt bei einer Gruppe immer das KIND zurueck,
        // auch an der Ankerzelle. Mit VERWEIGERN waere ein zusammengelegtes Grundstueck
        // ueber KEINEN Weg uebertragbar - und auftrennen kann nur sein Eigentuemer, der
        // womoeglich gar nicht mehr da ist. Durchschreiben ist hier auch richtig: Ein
        // Grundstueck zu uebertragen heisst, es ganz zu uebertragen, und
        // eigentuemerSetzen trifft die Gruppe und jedes Kind in einem Zug.
        //
        // Beim FREIGEBEN bleibt es bei VERWEIGERN (siehe aufgeben): Dort wird geloescht,
        // und ein einzelnes Feld durchgeschrieben loeschte das ganze Grundstueck.
        Optional<Entscheid> stehtEntgegen = hindernis(gefunden,
                gefunden.map(Parzelle::eigentuemer).orElse(null),
                AufGruppe.ERLAUBT, weltX, weltZ);
        if (stehtEntgegen.isPresent()) {
            return stehtEntgegen.get();
        }
        Parzelle parzelle = gefunden.get();
        if (parzelle.gehoert(anWen)) {
            // SCHON_VERGEBEN und nicht ERTEILT: Ein "Erledigt." auf einen Wechsel, der
            // keiner ist, liest der Betreiber als Beweis, dass der Name stimmte - und
            // genau den hatte er womoeglich verwechselt.
            return new Entscheid(Bescheid.SCHON_VERGEBEN, 0L, gefunden);
        }
        // schreibZiel und nicht id(): Bei einem Gruppenkind ist das die Gruppe, und
        // von dort schreibt das Lager auf alle Kinder durch - dasselbe Umlenken wie bei
        // mitbauerHinzufuegen.
        lager.eigentuemerSetzen(schreibZiel(parzelle), anWen);
        // KEIN zweites Lesen aus der Ablage [Fund 22.11.2026]: Die neue Zeile ist
        // bekannt - es ist die alte mit dem neuen Besitzer, und genau das macht
        // mitNeuemBesitzer. Ein finde() NACH dem Schreiben koennte werfen (Verbindung
        // weg, Pool-Zeitueberschreitung), und dann waere der Wechsel vollzogen, die
        // Antwort aber "die Ablage antwortet nicht - es ist NICHTS geaendert". Antwort
        // und Protokoll saegen dann das Gegenteil des Geschehenen.
        return new Entscheid(Bescheid.ERTEILT, 0L,
                Optional.of(parzelle.mitNeuemBesitzer(anWen)));
    }

    /**
     * Fremden Besitz freigeben - die Stelle wird wieder Bauland.
     *
     * <p>Dieselbe Tat wie {@link #aufgeben}, nur dass nicht der Eigentuemer sie ausloest.
     * Darum ist es auch derselbe Weg: Der heutige Eigentuemer wird als Handelnder
     * eingesetzt, und jede Pruefung von {@code aufgeben} gilt - einschliesslich der
     * fehlenden Rueckzahlung, die dort begruendet ist.
     *
     * <p>Ist hier gar kein Besitz, bleibt der Eigentuemer {@code null}, und
     * {@link #hindernis} antwortet als Erstes - die Unterscheidung zwischen "keine
     * Parzelle" und "noch frei" steht damit weiter an genau einer Stelle.
     */
    public Entscheid betreiberFreigeben(String welt, int weltX, int weltZ) {
        UUID eigentuemer = zustaendigerBesitz(welt, weltX, weltZ)
                .map(Parzelle::eigentuemer).orElse(null);
        return aufgeben(welt, eigentuemer, weltX, weltZ);
    }
}
