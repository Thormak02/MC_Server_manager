package de.freimarken.kern;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Ein Lager im Arbeitsspeicher - fuer Tests und fuer den ersten Start ohne Datenbank.
 *
 * <p>Ausdruecklich NICHT fuer den Betrieb: Was hier liegt, ist nach einem Neustart weg.
 * Es existiert, damit die Regeln in {@link Besitzbuch} ohne Datenbank pruefbar sind - und
 * damit beim Umstieg auf die Datenbank derselbe Testsatz beide Umsetzungen prueft.
 */
public final class SpeicherLager implements BesitzLager {

    private final Map<String, Parzelle> nachOrt = new LinkedHashMap<>();
    private final Map<Long, String> orteNachId = new LinkedHashMap<>();
    /** Gruppen liegen getrennt: Sie haben keine Rasterzelle, also keinen Ortsschluessel. */
    private final Map<Long, Gruppe> gruppen = new LinkedHashMap<>();
    private final AtomicLong naechsteId = new AtomicLong(1L);
    private final Clock uhr;

    public SpeicherLager() {
        this(Clock.systemUTC());
    }

    /** Mit eigener Uhr - damit Tests ueber Zeitpunkte nicht vom Wanduhrstand abhaengen. */
    public SpeicherLager(Clock uhr) {
        this.uhr = uhr;
    }

    private static String ort(String welt, int x, int z) {
        return welt + "/" + x + "/" + z;
    }

    @Override
    public synchronized Optional<Parzelle> finde(String welt, int x, int z) {
        return Optional.ofNullable(nachOrt.get(ort(welt, x, z)));
    }

    @Override
    public synchronized List<Parzelle> vonSpieler(String welt, UUID spieler) {
        List<Parzelle> treffer = new ArrayList<>();
        for (Parzelle parzelle : nachOrt.values()) {
            if (parzelle.welt().equals(welt) && parzelle.gehoert(spieler)) {
                treffer.add(parzelle);
            }
        }
        treffer.sort(Comparator.comparingInt(Parzelle::x).thenComparingInt(Parzelle::z));
        return List.copyOf(treffer);
    }

    @Override
    public synchronized int anzahlVon(String welt, UUID spieler) {
        return vonSpieler(welt, spieler).size();
    }

    @Override
    public synchronized Parzelle anlegen(String welt, int x, int z, UUID eigentuemer,
                                         long preis) {
        String schluessel = ort(welt, x, z);
        if (nachOrt.containsKey(schluessel)) {
            throw new IllegalStateException("Parzelle ist bereits vergeben: " + schluessel);
        }
        // Art, Elternteil und Zustand sind hier fest: Dieses Lager hat genau einen
        // Schreibweg, und der legt eine eigenstaendige, laufende Rasterparzelle an.
        Parzelle neu = new Parzelle(naechsteId.getAndIncrement(), welt, x, z, eigentuemer,
                Set.of(), preis, uhr.instant(),
                Art.PARZELLE, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV);
        nachOrt.put(schluessel, neu);
        orteNachId.put(neu.id(), schluessel);
        return neu;
    }

    @Override
    public synchronized Parzelle freistadtAnlegen(String welt, int feldX, int feldZ,
                                                  UUID eigentuemer, long preis,
                                                  String name) {
        String schluessel = ort(welt, feldX, feldZ);
        if (nachOrt.containsKey(schluessel)) {
            throw new IllegalStateException("Das Stadtfeld ist bereits vergeben: "
                    + schluessel);
        }
        // Die Namenspruefung steht im SELBEN synchronized wie das Einhaengen. Zwei
        // getrennte Bloecke waeren genau das Fenster, das der eindeutige Schluessel in
        // der Datenbank nicht hat - und dann pruefte diese Fassung etwas anderes als
        // jene, obwohl beide denselben Vertrag erfuellen sollen.
        for (Parzelle stadt : besitzIn(welt, Art.FREISTADT)) {
            if (stadt.name().equals(name)) {
                throw new IllegalStateException("Der Stadtname ist vergeben: " + name);
            }
        }
        // KEINE Buergerrechte beim Gruenden, und das ist die sichere Richtung: Eine
        // frische Stadt gibt nichts her, bis ihr Besitzer es einstellt. Welche Rechte er
        // ab Werk bekommt, entscheidet freistaedte.buergerrechte in der config.yml - und
        // zwar im Freistadtbuch, das die Einstellung lesen kann. Ein Vorgabewert HIER
        // waere eine zweite Quelle fuer dieselbe Frage.
        //
        // DIE KONTONUMMER DAGEGEN VERGIBT DAS LAGER [Teil E1], und zwar aus demselben
        // Grund, aus dem es die id vergibt: Sie ist eine Kennung und keine Regel. Wer
        // sie im Buch vergeben liesse, haette sie in jeder Umsetzung neu zu vergeben -
        // und die dritte waere die, die es vergisst.
        //
        // Zufaellig und nicht aus der id gerechnet: Die id kommt aus AUTO_INCREMENT und
        // wird wieder vergeben; eine abgeleitete Nummer gaebe das Konto samt Verlauf an
        // die naechste Stadt mit derselben Nummer weiter.
        Parzelle neu = new Parzelle(naechsteId.getAndIncrement(), welt, feldX, feldZ,
                eigentuemer, Set.of(), preis, uhr.instant(),
                Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV, name,
                Parzelle.KEINE_RECHTE, UUID.randomUUID(),
                // KEINE Regeln beim Gruenden - das ist der Anfangszustand, an dem die
                // Auflage aus Plan 16 haengt [Teil E2].
                Parzelle.KEINE_REGELN,
                // UND NOCH NIE BESUCHT [Teil E4]. Die Frist der Verfallsregel laeuft
                // damit ab der GRUENDUNG und nicht ab 1970 - siehe Parzelle.NIE_BESUCHT.
                Parzelle.NIE_BESUCHT);
        nachOrt.put(schluessel, neu);
        orteNachId.put(neu.id(), schluessel);
        return neu;
    }

    @Override
    public synchronized Parzelle werderAnlegen(String welt, int feldX, int feldZ,
                                               UUID eigentuemer, long preis) {
        String schluessel = ort(welt, feldX, feldZ);
        if (nachOrt.containsKey(schluessel)) {
            throw new IllegalStateException("Das Inselfeld ist bereits vergeben: "
                    + schluessel);
        }
        // KEINE Namenspruefung, anders als beim Gruenden einer Stadt: Eine Insel hat
        // keinen Namen. Damit bleibt vom ganzen Weg genau das uebrig, was anlegen()
        // auch tut - mit der Art als einzigem Unterschied, und der KURZE Konstruktor
        // sorgt dafuer, dass die vier Stadtspalten gar nicht erst zu fuellen sind.
        Parzelle neu = new Parzelle(naechsteId.getAndIncrement(), welt, feldX, feldZ,
                eigentuemer, Set.of(), preis, uhr.instant(),
                Art.WERDER, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV);
        nachOrt.put(schluessel, neu);
        orteNachId.put(neu.id(), schluessel);
        return neu;
    }

    @Override
    public synchronized Parzelle wolkeAnlegen(String welt, int feldX, int feldZ,
                                              UUID eigentuemer, long preis) {
        String schluessel = ort(welt, feldX, feldZ);
        if (nachOrt.containsKey(schluessel)) {
            throw new IllegalStateException("Das Wolkenfeld ist bereits vergeben: "
                    + schluessel);
        }
        // Wort fuer Wort wie werderAnlegen, mit der Art als einzigem Unterschied - und
        // der KURZE Konstruktor sorgt dafuer, dass die vier Stadtspalten gar nicht erst
        // zu fuellen sind.
        Parzelle neu = new Parzelle(naechsteId.getAndIncrement(), welt, feldX, feldZ,
                eigentuemer, Set.of(), preis, uhr.instant(),
                Art.WOLKE, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV);
        nachOrt.put(schluessel, neu);
        orteNachId.put(neu.id(), schluessel);
        return neu;
    }

    @Override
    public synchronized List<Parzelle> besitzIn(String welt, Art art) {
        List<Parzelle> treffer = new ArrayList<>();
        for (Parzelle vorhanden : nachOrt.values()) {
            if (vorhanden.welt().equals(welt) && vorhanden.art() == art) {
                treffer.add(vorhanden);
            }
        }
        // Erst der Name, dann die Nummer - und NULLS LAST, denn eine namenlose Art hat
        // keinen: Ein blosses comparing(Parzelle::name) wirft bei der ersten Wolkeninsel
        // eine NullPointerException, und zwar mitten in der Zuteilung.
        treffer.sort(Comparator.comparing(Parzelle::name,
                        Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparingLong(Parzelle::id));
        return List.copyOf(treffer);
    }

    @Override
    public synchronized void mitbauerSetzen(long id, Set<UUID> mitbauer) {
        Gruppe gruppe = gruppen.get(id);
        if (gruppe != null) {
            // Durchschreiben: Die Gruppe und jedes ihrer Kinder bekommen dieselbe Liste.
            // Nur so bleibt darfBauen am Kind eine Abfrage ohne Umweg.
            gruppen.put(id, new Gruppe(gruppe.id(), gruppe.welt(), gruppe.eigentuemer(),
                    Set.copyOf(mitbauer), gruppe.preis(), gruppe.erworbenAm()));
            for (Parzelle kind : kinderVon(id)) {
                schreibeMitbauer(kind.id(), mitbauer);
            }
            return;
        }
        schreibeMitbauer(id, mitbauer);
    }

    @Override
    public synchronized void eigentuemerSetzen(long id, UUID neuerEigentuemer) {
        if (neuerEigentuemer == null) {
            throw new IllegalArgumentException("Ohne neuen Eigentuemer gibt es keinen"
                    + " Besitzwechsel");
        }
        Gruppe gruppe = gruppen.get(id);
        if (gruppe != null) {
            // Durchschreiben wie bei den Mitbauern: Die Gruppe und jedes ihrer Kinder
            // bekommen denselben Eigentuemer, und alle verlieren ihre Mitbauer.
            gruppen.put(id, new Gruppe(gruppe.id(), gruppe.welt(), neuerEigentuemer,
                    Set.of(), gruppe.preis(), gruppe.erworbenAm()));
            for (Parzelle kind : kinderVon(id)) {
                schreibeBesitzer(kind.id(), neuerEigentuemer);
            }
            return;
        }
        schreibeBesitzer(id, neuerEigentuemer);
    }

    private void schreibeBesitzer(long id, UUID neuerEigentuemer) {
        String schluessel = orteNachId.get(id);
        if (schluessel == null) {
            throw new IllegalStateException("Keine Parzelle mit der Nummer " + id);
        }
        Parzelle alt = nachOrt.get(schluessel);
        // Der WANDLER und kein Nachbau - derselbe Grund wie bei schreibeMitbauer: Hier
        // stand einmal ein neues Parzelle(...) von Hand, und es hat zweimal ein Feld
        // verloren. mitNeuemBesitzer traegt jedes andere Feld durch.
        nachOrt.put(schluessel, alt.mitNeuemBesitzer(neuerEigentuemer));
    }

    private void schreibeMitbauer(long id, Set<UUID> mitbauer) {
        String schluessel = orteNachId.get(id);
        if (schluessel == null) {
            throw new IllegalStateException("Keine Parzelle mit der Nummer " + id);
        }
        Parzelle alt = nachOrt.get(schluessel);
        // DER WANDLER UND KEIN NACHBAU [12.11.2026]. Hier stand ein neues
        // Parzelle(...) mit allen Feldern von Hand, und es hat sich zweimal als die
        // falsche Bauart erwiesen: Teil B legte den NAMEN an und uebersah diese Stelle -
        // eine Freistadt ohne Namen wirft, und ein Stadtbesitzer konnte keinen einzigen
        // Mitbauer eintragen. Teil D legt die BUERGERRECHTE an, und dieselbe Stelle
        // haette sie verloren, diesmal LAUTLOS: Geworfen haette nichts, nur waere nach
        // jedem Mitbauer-Setzen jedes Recht der Stadt weg.
        //
        // mitMitbauern traegt jedes andere Feld durch, weil es an der Zeile selbst
        // steht. Ein vierzehntes Feld kann hier nicht mehr verloren gehen.
        nachOrt.put(schluessel, alt.mitMitbauern(mitbauer));
    }

    @Override
    public synchronized void buergerrechteSetzen(long id, Set<Tat> rechte) {
        String schluessel = orteNachId.get(id);
        if (schluessel == null) {
            throw new IllegalStateException("Keine Parzelle mit der Nummer " + id);
        }
        Parzelle alt = nachOrt.get(schluessel);
        if (!alt.istFreistadt()) {
            throw new IllegalStateException("Nummer " + id + " ist keine Freistadt,"
                    + " sondern " + alt.art().schluessel() + " - Buergerrechte gelten"
                    + " nur fuer eine Stadt");
        }
        // Der Wandler und kein Nachbau - die Begruendung steht an mitMitbauern.
        nachOrt.put(schluessel, alt.mitBuergerrechten(rechte));
    }

    @Override
    public synchronized void regelnSetzen(long id, String regeln) {
        String schluessel = orteNachId.get(id);
        if (schluessel == null) {
            throw new IllegalStateException("Keine Parzelle mit der Nummer " + id);
        }
        Parzelle alt = nachOrt.get(schluessel);
        if (!alt.istFreistadt()) {
            throw new IllegalStateException("Nummer " + id + " ist keine Freistadt,"
                    + " sondern " + alt.art().schluessel() + " - Regeln gelten nur"
                    + " fuer eine Stadt");
        }
        // Leerraum wird zu KEINE_REGELN, und das an EINER Stelle: Sonst traegt die
        // Speicherfassung einen leeren Text, die Datenbank ein NULL, und
        // Parzelle.hatRegeln bekaeme zwei verschiedene Antworten auf dieselbe Frage.
        nachOrt.put(schluessel, alt.mitRegeln(
                regeln == null || regeln.isBlank() ? Parzelle.KEINE_REGELN : regeln));
    }

    @Override
    public synchronized boolean umbenennen(long id, String alt, String neu) {
        String schluessel = orteNachId.get(id);
        if (schluessel == null) {
            return false;
        }
        Parzelle vorher = nachOrt.get(schluessel);
        if ((vorher.art() != Art.FREISTADT && vorher.art() != Art.WERDER)
                || !java.util.Objects.equals(vorher.name(), alt)) {
            return false;
        }
        // Der eindeutige Schluessel (welt, name) - wie die Datenbank ihn fuehrt.
        for (Parzelle andere : nachOrt.values()) {
            if (andere.id() != id && andere.welt().equals(vorher.welt())
                    && neu.equals(andere.name())) {
                throw new Namenskonflikt(neu, null);
            }
        }
        nachOrt.put(schluessel, vorher.mitName(neu));
        return true;
    }

    @Override
    public synchronized void besuchSetzen(long id, java.time.LocalDate tag) {
        String schluessel = orteNachId.get(id);
        if (schluessel == null) {
            throw new IllegalStateException("Keine Parzelle mit der Nummer " + id);
        }
        Parzelle alt = nachOrt.get(schluessel);
        if (!alt.istFreistadt()) {
            throw new IllegalStateException("Nummer " + id + " ist keine Freistadt,"
                    + " sondern " + alt.art().schluessel() + " - besucht wird eine"
                    + " Stadt");
        }
        nachOrt.put(schluessel, alt.mitBesuch(tag));
    }

    @Override
    public synchronized void zustandSetzen(long id, Zustand zustand) {
        if (zustand == null) {
            throw new IllegalArgumentException("Ohne Zustand gibt es nichts zu setzen");
        }
        String schluessel = orteNachId.get(id);
        if (schluessel == null) {
            throw new IllegalStateException("Keine Parzelle mit der Nummer " + id);
        }
        Parzelle alt = nachOrt.get(schluessel);
        if (!alt.istFreistadt()) {
            throw new IllegalStateException("Nummer " + id + " ist keine Freistadt,"
                    + " sondern " + alt.art().schluessel() + " - deren Zustand setzt"
                    + " der Mietlauf");
        }
        nachOrt.put(schluessel, alt.mitZustand(zustand));
    }

    @Override
    public synchronized boolean entfernen(long id) {
        if (gruppen.containsKey(id)) {
            throw new IllegalStateException(
                    "Nummer " + id + " ist eine Gruppe - erst auftrennen");
        }
        String schluessel = orteNachId.remove(id);
        if (schluessel == null) {
            return false;
        }
        nachOrt.remove(schluessel);
        return true;
    }

    @Override
    public synchronized List<Parzelle> kinderVon(long gruppeId) {
        List<Parzelle> treffer = new ArrayList<>();
        for (Parzelle parzelle : nachOrt.values()) {
            if (parzelle.elternId() == gruppeId) {
                treffer.add(parzelle);
            }
        }
        treffer.sort(Comparator.comparingInt(Parzelle::x).thenComparingInt(Parzelle::z));
        return List.copyOf(treffer);
    }

    @Override
    public synchronized long gruppeSetzen(long gruppeId, String welt, UUID eigentuemer,
                                          Set<UUID> mitbauer, long gebuehr,
                                          List<Long> felder) {
        if (felder.isEmpty()) {
            throw new IllegalStateException("Kein Feld zum Anhaengen angegeben");
        }
        // ERST alles pruefen, DANN alles schreiben. Ohne die Vorpruefung haette ein Fehler
        // beim dritten Feld die ersten beiden schon angehaengt - und "alles oder nichts"
        // waere eine Zusage, die diese Umsetzung nur meistens einhaelt.
        for (long feldId : felder) {
            String schluessel = orteNachId.get(feldId);
            Parzelle feld = schluessel == null ? null : nachOrt.get(schluessel);
            if (feld == null) {
                throw new IllegalStateException("Keine Parzelle mit der Nummer " + feldId);
            }
            if (!feld.welt().equals(welt) || !feld.gehoert(eigentuemer)) {
                throw new IllegalStateException(
                        "Feld " + feldId + " gehoert nicht zu dieser Gruppe");
            }
            if (feld.hatElternteil()) {
                throw new IllegalStateException(
                        "Feld " + feldId + " gehoert schon zu einer Gruppe");
            }
        }

        long id = gruppeId;
        if (id == Parzelle.KEIN_ELTERNTEIL) {
            id = naechsteId.getAndIncrement();
            gruppen.put(id, new Gruppe(id, welt, eigentuemer, Set.copyOf(mitbauer),
                    gebuehr, uhr.instant()));
        } else {
            Gruppe alt = gruppen.get(id);
            if (alt == null) {
                throw new IllegalStateException("Keine Gruppe mit der Nummer " + id);
            }
            // erworbenAm bleibt: Die Gruppe entsteht einmal. Eine Gruppe, die bei jedem
            // Wachsen juenger wird als ihre Kinder, setzt jede kuenftige Verfallsrechnung
            // still zurueck.
            gruppen.put(id, new Gruppe(id, alt.welt(), alt.eigentuemer(),
                    Set.copyOf(mitbauer), alt.preis() + gebuehr, alt.erworbenAm()));
        }

        for (long feldId : felder) {
            String schluessel = orteNachId.get(feldId);
            Parzelle alt = nachOrt.get(schluessel);
            nachOrt.put(schluessel, new Parzelle(alt.id(), alt.welt(), alt.x(), alt.z(),
                    alt.eigentuemer(), mitbauer, alt.preis(), alt.erworbenAm(),
                    alt.art(), id, alt.zustand()));
        }
        // Auch die schon vorhandenen Kinder bekommen die neue Liste - beim Erweitern ist
        // sie die Vereinigung und kann gewachsen sein.
        for (Parzelle kind : kinderVon(id)) {
            schreibeMitbauer(kind.id(), mitbauer);
        }
        return id;
    }

    @Override
    public synchronized void ausGruppeLoesen(long feldId) {
        String schluessel = orteNachId.get(feldId);
        Parzelle feld = schluessel == null ? null : nachOrt.get(schluessel);
        if (feld == null || !feld.hatElternteil()) {
            throw new IllegalStateException("Nummer " + feldId + " steckt in keiner Gruppe");
        }
        nachOrt.put(schluessel, new Parzelle(feld.id(), feld.welt(), feld.x(), feld.z(),
                feld.eigentuemer(), feld.mitbauer(), feld.preis(), feld.erworbenAm(),
                feld.art(), Parzelle.KEIN_ELTERNTEIL, feld.zustand()));
    }

    @Override
    public synchronized void auftrennen(long gruppeId) {
        if (gruppen.remove(gruppeId) == null) {
            throw new IllegalStateException("Keine Gruppe mit der Nummer " + gruppeId);
        }
        for (Parzelle kind : kinderVon(gruppeId)) {
            String schluessel = orteNachId.get(kind.id());
            nachOrt.put(schluessel, new Parzelle(kind.id(), kind.welt(), kind.x(), kind.z(),
                    kind.eigentuemer(), kind.mitbauer(), kind.preis(), kind.erworbenAm(),
                    kind.art(), Parzelle.KEIN_ELTERNTEIL, kind.zustand()));
        }
    }

    /**
     * Eine Gruppe im Arbeitsspeicher.
     *
     * <p>Bewusst privat und bewusst kein {@link Parzelle}: Eine Gruppe hat keine
     * Rasterzelle, und ein Parzelle-Objekt ohne x und z gibt es nicht.
     */
    private record Gruppe(long id, String welt, UUID eigentuemer, Set<UUID> mitbauer,
                          long preis, java.time.Instant erworbenAm) {
    }

    /** Wie viele Parzellen insgesamt vergeben sind - fuer Tests und Anzeige. */
    public synchronized int anzahl() {
        return nachOrt.size();
    }
}
