package de.freimarken.kern;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Fundstuecke in Altfurt - die EINE Stelle, die einen Fund eintraegt und belohnt.
 *
 * <p><b>Ein Fund ist ein {@link Zug}, ganz oder gar nicht</b>, wie jeder andere Geldweg:
 * Eintrag, Mark und Kosmetik gehen zusammen durch oder gar nicht. Die Reihenfolge darin
 * ist der Riegel gegen eine doppelte Belohnung: ZUERST {@link Fundablage#merke}, und nur
 * wenn das "neu" sagt, wird gebucht. Wirft der Zug - auch mit {@link Zug.Ungewiss} -,
 * findet der naechste Klick entweder nichts eingetragen und beginnt von vorn, oder er
 * findet den Eintrag und zahlt nicht. Ein Weg, der zweimal zahlt, gibt es nicht.
 *
 * <p><b>"Alle gefunden" zahlt einmal</b>, und der Riegel dafuer ist eine eigene Zeile in
 * derselben Ablage ({@link Fundablage#ALLE_GEFUNDEN}), eingetragen im selben Zug. Eine
 * Rechnung "der Stand ist gerade auf alle gesprungen" zahlte erneut, sobald der Betreiber
 * eine Stelle hinzufuegt und der Spieler auch sie findet.
 *
 * <p><b>Die Kosmetik wird freigeschaltet, nicht angelegt.</b> Freischalten heisst: Der
 * Posten gehoert dem Spieler, als haette er ihn im Muenzhaus fuer 0 Goldmark gekauft
 * ({@link Kosmetikablage#erwirb}). Anlegen tut er ihn selbst - dafuer nennt die
 * Fundmeldung den Befehl. Besitzt er ihn schon, ist das kein Fehler: Es gibt nichts
 * freizuschalten, und die Meldung schweigt dazu.
 *
 * <p><b>Der haeufigste Fall ist der billigste:</b> Wer eine gefundene Stelle noch einmal
 * anklickt, bekommt {@link Bescheid#SCHON_GEFUNDEN} nach EINER Lesung und ohne Zug.
 */
public final class Fundbuch {

    /** Was aus einem Fund wird. */
    public enum Bescheid {

        /** Neu gefunden, eingetragen und belohnt. */
        NEU,

        /** Schon gefunden - nichts geschieht. */
        SCHON_GEFUNDEN,

        /**
         * Die Ablage, die Kasse oder die Kosmetik hat geworfen. Gebucht ist nichts - oder,
         * bei einem ungewissen Festschreiben, alles; der naechste Versuch zahlt nie doppelt.
         */
        GESTOERT
    }

    /**
     * Was ein Fund ergab.
     *
     * @param bescheid      siehe {@link Bescheid}
     * @param stelle        welche Stelle
     * @param gefunden      wie viele der heutigen Stellen der Spieler jetzt hat
     * @param alle          wie viele Stellen es gibt
     * @param mark          wie viel Mark der Fund gebracht hat
     * @param kosmetik      welcher Kosmetikposten NEU freigeschaltet ist
     * @param alleBelohnt   ob dieser Fund "alle gefunden" ausgeloest hat
     * @param markAlle      wie viel Mark "alle gefunden" gebracht hat
     * @param kosmetikAlle  welcher Kosmetikposten dafuer NEU freigeschaltet ist
     * @param nichtVergeben Kosmetik, die eingetragen ist, aber nicht vergeben werden konnte
     *                      - unbekannt oder Schmuck einer Freistadt. Fuer das Protokoll
     * @param stoerung      was geworfen hat, bei {@link Bescheid#GESTOERT}
     */
    public record Fund(Bescheid bescheid, Fundstelle stelle, int gefunden, int alle,
                       long mark, Optional<String> kosmetik, boolean alleBelohnt,
                       long markAlle, Optional<String> kosmetikAlle,
                       List<String> nichtVergeben, Optional<RuntimeException> stoerung) {

        public Fund {
            nichtVergeben = List.copyOf(nichtVergeben);
        }

        static Fund ohneBelohnung(Bescheid bescheid, Fundstelle stelle, int gefunden,
                                  int alle, Optional<RuntimeException> stoerung) {
            return new Fund(bescheid, stelle, gefunden, alle, 0L, Optional.empty(), false,
                    0L, Optional.empty(), List.of(), stoerung);
        }
    }

    /**
     * Eine Zahl im eigenen Stand: wie viele gefunden von wie vielen.
     *
     * @param gefunden wie viele
     * @param von      von wie vielen
     */
    public record Zahl(int gefunden, int von) {
    }

    /**
     * Der eigene Stand fuer {@code /funde} - nur Zahlen, kein Ort und kein Titel.
     *
     * @param gesamt    alle Stellen
     * @param jeStufe   je Stufe, jede Stufe steht darin
     * @param jeBereich je Bereich, jeder Bereich steht darin
     */
    public record Stand(Zahl gesamt, Map<Fundstelle.Stufe, Zahl> jeStufe,
                        Map<Fundstelle.Bereich, Zahl> jeBereich) {

        public Stand {
            jeStufe = Map.copyOf(jeStufe);
            jeBereich = Map.copyOf(jeBereich);
        }
    }

    private final Fundablage ablage;
    private final Fundverzeichnis verzeichnis;
    private final Fundwerte werte;
    private final Kasse kasse;
    private final Kosmetikablage kosmetik;
    private final Supplier<Kosmetikwerte> kosmetikwerte;
    private final Zug zug;
    private final Clock uhr;

    /**
     * @param werte         die Belohnungen - nur beim Start gelesen, wie die Stellen
     * @param kosmetikwerte die Posten der Kosmetik - beim GEBRAUCH gefragt, denn sie sind
     *                      neuladbar, und ein herausgenommener Posten darf nicht mehr
     *                      vergeben werden
     */
    public Fundbuch(Fundablage ablage, Fundverzeichnis verzeichnis, Fundwerte werte,
                    Kasse kasse, Kosmetikablage kosmetik,
                    Supplier<Kosmetikwerte> kosmetikwerte, Zug zug, Clock uhr) {
        if (ablage == null || verzeichnis == null || werte == null || kasse == null
                || kosmetik == null || kosmetikwerte == null || zug == null || uhr == null) {
            throw new IllegalArgumentException("Das Fundbuch braucht Ablage, Verzeichnis,"
                    + " Werte, Kasse, Kosmetik, Zug und Uhr");
        }
        this.ablage = ablage;
        this.verzeichnis = verzeichnis;
        this.werte = werte;
        this.kasse = kasse;
        this.kosmetik = kosmetik;
        this.kosmetikwerte = kosmetikwerte;
        this.zug = zug;
        this.uhr = uhr;
    }

    /** Das Verzeichnis - fuer die Wache, die die Orte braucht, und fuer die Liste. */
    public Fundverzeichnis verzeichnis() {
        return verzeichnis;
    }

    /** Die Belohnungen. */
    public Fundwerte werte() {
        return werte;
    }

    /**
     * Ein Spieler hat eine Stelle gefunden - eintragen und belohnen.
     *
     * <p>Wirft nie: Eine Stoerung ist {@link Bescheid#GESTOERT}. Gerufen wird aus einem
     * Klick und einem Schritt, und ein Wurf dort waere ein Fehler mitten im Spiel.
     *
     * @param stelle der Name, wie das Verzeichnis ihn fuehrt - ein unbekannter ist ein
     *               Fehler des Aufrufers und wirft
     */
    public Fund finde(UUID spieler, String stelle) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es keinen Fund");
        }
        Fundstelle gefundene = verzeichnis.mitNamen(stelle);
        if (gefundene == null) {
            throw new IllegalArgumentException("Das Fundstueck \"" + stelle + "\" steht"
                    + " nicht im Verzeichnis - wer hierher kommt, hat es nicht ueber"
                    + " klickAm oder betreten gefunden.");
        }
        Set<String> vorher;
        try {
            vorher = ablage.gefunden(spieler);
        } catch (RuntimeException fehler) {
            return Fund.ohneBelohnung(Bescheid.GESTOERT, gefundene, 0, verzeichnis.anzahl(),
                    Optional.of(fehler));
        }
        if (vorher.contains(gefundene.schluessel())) {
            return Fund.ohneBelohnung(Bescheid.SCHON_GEFUNDEN, gefundene,
                    verzeichnis.davonVorhanden(vorher), verzeichnis.anzahl(),
                    Optional.empty());
        }
        Instant jetzt = uhr.instant();
        try {
            return zug.fuehreAus(() -> belohne(spieler, gefundene, jetzt));
        } catch (RuntimeException fehler) {
            return Fund.ohneBelohnung(Bescheid.GESTOERT, gefundene, 0, verzeichnis.anzahl(),
                    Optional.of(fehler));
        }
    }

    /** Der Inhalt des Zuges - ERST der Eintrag, dann das Geld. */
    private Fund belohne(UUID spieler, Fundstelle stelle, Instant jetzt) {
        if (!ablage.merke(spieler, stelle.schluessel(), jetzt)) {
            // Zwischen Lesen und Zug hat ein zweiter Weg denselben Fund eingetragen. Der
            // Eintrag ist der Riegel - gebucht wird nichts.
            return Fund.ohneBelohnung(Bescheid.SCHON_GEFUNDEN, stelle,
                    verzeichnis.davonVorhanden(ablage.gefunden(spieler)),
                    verzeichnis.anzahl(), Optional.empty());
        }
        List<String> nichtVergeben = new ArrayList<>();
        Fundwerte.Belohnung belohnung = werte.fuer(stelle.stufe());
        if (belohnung.mark() > 0L) {
            kasse.gutschreiben(spieler, belohnung.mark(), Buchungsgrund.FUNDSTUECK);
        }
        Optional<String> freigeschaltet = schalteFrei(spieler, belohnung.kosmetik(), jetzt,
                nichtVergeben);
        int gefunden = verzeichnis.davonVorhanden(ablage.gefunden(spieler));
        boolean alleBelohnt = gefunden == verzeichnis.anzahl()
                && ablage.merke(spieler, Fundablage.ALLE_GEFUNDEN, jetzt);
        long markAlle = 0L;
        Optional<String> kosmetikAlle = Optional.empty();
        if (alleBelohnt) {
            markAlle = werte.alle().mark();
            if (markAlle > 0L) {
                kasse.gutschreiben(spieler, markAlle, Buchungsgrund.FUNDSTUECK);
            }
            kosmetikAlle = schalteFrei(spieler, werte.alle().kosmetik(), jetzt,
                    nichtVergeben);
        }
        return new Fund(Bescheid.NEU, stelle, gefunden, verzeichnis.anzahl(),
                belohnung.mark(), freigeschaltet, alleBelohnt, markAlle, kosmetikAlle,
                nichtVergeben, Optional.empty());
    }

    /**
     * Schaltet einen Kosmetikposten frei - leer, wenn keiner eingetragen ist, der Spieler
     * ihn schon hat oder er nicht vergeben werden kann.
     *
     * <p>Nur Spielerkosmetik: Ein Stadtbanner auf der Kennung eines Spielers waere
     * Schmuck, den keine Karte je zeigt. Der Leser klagt darueber schon beim Start; hier
     * steht dieselbe Frage noch einmal, weil die Kosmetik neuladbar ist.
     */
    private Optional<String> schalteFrei(UUID spieler, Optional<String> schluessel,
                                         Instant jetzt, List<String> nichtVergeben) {
        if (schluessel.isEmpty()) {
            return Optional.empty();
        }
        Optional<Kosmetikposten> posten = kosmetikwerte.get().posten(schluessel.get());
        if (posten.isEmpty()
                || posten.get().art().traeger() != Kosmetikart.Traeger.SPIELER) {
            nichtVergeben.add(schluessel.get());
            return Optional.empty();
        }
        Kosmetikposten ware = posten.get();
        boolean neu = kosmetik.erwirb(new Kosmetikstueck(spieler, ware.art(),
                ware.schluessel(), spieler, 0L, jetzt));
        return neu ? Optional.of(ware.schluessel()) : Optional.empty();
    }

    /** Der eigene Stand - gesamt, je Stufe und je Bereich. Wirft, wenn die Ablage wirft. */
    public Stand stand(UUID spieler) {
        Set<String> gefunden = ablage.gefunden(spieler);
        int gesamt = 0;
        Map<Fundstelle.Stufe, int[]> stufen = new EnumMap<>(Fundstelle.Stufe.class);
        Map<Fundstelle.Bereich, int[]> bereiche = new EnumMap<>(Fundstelle.Bereich.class);
        for (Fundstelle.Stufe stufe : Fundstelle.Stufe.values()) {
            stufen.put(stufe, new int[2]);
        }
        for (Fundstelle.Bereich bereich : Fundstelle.Bereich.values()) {
            bereiche.put(bereich, new int[2]);
        }
        for (Fundstelle stelle : verzeichnis.alle()) {
            boolean hat = gefunden.contains(stelle.schluessel());
            int eins = hat ? 1 : 0;
            gesamt += eins;
            stufen.get(stelle.stufe())[0] += eins;
            stufen.get(stelle.stufe())[1]++;
            bereiche.get(stelle.bereich())[0] += eins;
            bereiche.get(stelle.bereich())[1]++;
        }
        Map<Fundstelle.Stufe, Zahl> jeStufe = new EnumMap<>(Fundstelle.Stufe.class);
        stufen.forEach((stufe, zahl) -> jeStufe.put(stufe, new Zahl(zahl[0], zahl[1])));
        Map<Fundstelle.Bereich, Zahl> jeBereich = new EnumMap<>(Fundstelle.Bereich.class);
        bereiche.forEach((bereich, zahl) -> jeBereich.put(bereich,
                new Zahl(zahl[0], zahl[1])));
        return new Stand(new Zahl(gesamt, verzeichnis.anzahl()), jeStufe, jeBereich);
    }

    /** Welche Stellen dieser Spieler hat - fuer die Liste des Teams. Wirft mit der Ablage. */
    public Set<String> gefunden(UUID spieler) {
        return ablage.gefunden(spieler);
    }

    /**
     * Setzt die Funde eines Spielers zurueck - alle, auch "alle gefunden".
     *
     * <p>Danach zahlt jeder Fund erneut, und das ist die Sache des Teams, das es tut. Die
     * freigeschaltete Kosmetik bleibt: Sie ist Besitz, und ein Zuruecksetzen der Funde ist
     * keine Ruecknahme von Ware.
     *
     * @return wie viele Zeilen es waren. Wirft, wenn die Ablage wirft
     */
    public int setzeZurueck(UUID spieler) {
        return ablage.vergiss(spieler);
    }
}
