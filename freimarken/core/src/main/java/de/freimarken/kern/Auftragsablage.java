package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Auftraege liegen [09.12.2026, A8]. Jeder Zustandswechsel ist ein Vergleich mit dem
 * BISHERIGEN Stand ({@code WHERE zustand = 'offen' AND geliefert = bisher}): Wer mit einem
 * veralteten Stand kommt, bekommt {@code false} und bucht nichts - so zahlt ein Doppelklick
 * einmal.
 */
public interface Auftragsablage {

    /** Legt den Auftrag ab und gibt ihn mit seiner Nummer zurueck. */
    Auftrag lege(Auftrag neu);

    Optional<Auftrag> hole(long id);

    /** Die offenen Auftraege, aelteste zuerst. */
    List<Auftrag> offene();

    /** Die offenen Auftraege dieses Gebers. */
    List<Auftrag> offeneVon(UUID geber);

    /**
     * Eine Lieferung eintragen - nur, wenn der Auftrag noch offen ist und genau
     * {@code bisherGeliefert} geliefert waren.
     *
     * @param erledigt ob damit alles geliefert ist
     * @return {@code false}: veraltet, nichts geschrieben
     */
    boolean liefere(long id, int bisherGeliefert, UUID lieferer, int menge, long betrag,
                    boolean erledigt, Instant am);

    /**
     * Schliesst einen offenen Auftrag (zurueckgezogen oder abgelaufen); {@code rest} wird 0.
     *
     * @return {@code false}: nicht mehr offen oder inzwischen beliefert, nichts geschrieben
     */
    boolean schliesse(long id, int bisherGeliefert, Auftrag.Zustand neu);

    /**
     * Merkt fuer den Geber "es gibt Neues" ({@code geber_ungelesen}) [A10, Lehre
     * antwort-als-zustand] - IM ZUG der Buchung (Lieferung, Ablauf), nie danach.
     *
     * @return {@code false}: keine solche Nummer dieses Gebers, nichts geschrieben
     */
    boolean merkeUngelesen(long id, UUID geber);

    /** Die Auftraege mit ungelesener Nachricht fuer diesen Geber, aelteste Nummer zuerst. */
    List<Auftrag> ungeleseneFuer(UUID geber);

    /**
     * Nimmt die Marke ab - NUR mit Nummer UND Geber (eine Nummer kommt nach einem Neustart
     * womoeglich wieder, Lehre auto-increment-nummer-kommt-wieder) - und dem Zustand, der
     * gelesen wurde ({@code WHERE id AND geber AND zustand AND geber_ungelesen}): eine neuere
     * Entscheidung nach dem Lesen bleibt ungelesen [A16, Muster nehmerGelesen].
     *
     * @return {@code false}: nichts zu vermerken (fremd, unbekannt, schon gelesen oder
     *     inzwischen weiter)
     */
    boolean gelesen(long id, UUID geber, Auftrag.Zustand zustand);

    /** Die Auftraege in diesem Zustand, aelteste zuerst - fuer den Takt [A12]. */
    List<Auftrag> mitZustand(Auftrag.Zustand zustand);

    /** Die Dienst-Zustaende, die unter "Meine Auftraege" stehen [A25]. */
    List<Auftrag.Zustand> LAUFEND = List.of(Auftrag.Zustand.ANGENOMMEN,
            Auftrag.Zustand.FERTIG, Auftrag.Zustand.STREIT);

    /**
     * Die laufenden Dienste dieses Spielers - als Geber ODER Nehmer, in einem der Zustaende
     * {@link #LAUFEND} -, kleinste Nummer zuerst [A25, "Meine Auftraege"]. Die Vorgabe liest
     * ueber {@link #mitZustand}; die Datenbank fragt in einem Zug ({@code WHERE art = 'dienst'
     * AND zustand IN (...) AND (geber = ? OR nehmer = ?)}).
     */
    default List<Auftrag> laufendeVon(UUID wer) {
        if (wer == null) {
            return List.of();
        }
        java.util.ArrayList<Auftrag> treffer = new java.util.ArrayList<>();
        for (Auftrag.Zustand z : LAUFEND) {
            for (Auftrag a : mitZustand(z)) {
                if (Auftrag.DIENST.equals(a.art())
                        && (wer.equals(a.geber()) || wer.equals(a.nehmer()))) {
                    treffer.add(a);
                }
            }
        }
        treffer.sort(java.util.Comparator.comparingLong(Auftrag::id));
        return List.copyOf(treffer);
    }

    /**
     * Dienst annehmen [A12]: nur aus {@code offen}, nur ein Dienst, nur ohne Nehmer und nie
     * vom Geber selbst ({@code WHERE id AND zustand = 'offen' AND nehmer IS NULL AND
     * geber <> nehmer}).
     *
     * @return {@code false}: schon angenommen, nicht offen oder eigener - nichts geschrieben
     */
    boolean nimmAn(long id, UUID nehmer);

    /**
     * Dienst annehmen mit Fertig-Frist [A26]: wie {@link #nimmAn(long, UUID)}, und im selben
     * Schreiben {@code frist = LEAST(frist, spaetestens)} - eine kuerzere Frist bleibt stehen.
     * Ohne eigene Umsetzung (Proben-Attrappen) nur das Annehmen.
     */
    default boolean nimmAn(long id, UUID nehmer, Instant spaetestens) {
        return nimmAn(id, nehmer);
    }

    /**
     * Der Nehmer meldet fertig: nur aus {@code angenommen} UND nur dieser Nehmer; setzt
     * {@code fertig_am}.
     */
    boolean meldeFertig(long id, UUID nehmer, Instant am);

    /**
     * Abnehmen: nur aus {@code fertig} und nur mit diesem Geber (der Zustand ist der Riegel);
     * {@code rest} wird 0. Ein zweiter Aufruf trifft nichts - so zahlt die Frist einmal.
     */
    boolean nimmAb(long id, UUID geber);

    /**
     * Ein angenommener Dienst laeuft ab (Laufzeit vorbei, nie fertig gemeldet): nur aus
     * {@code angenommen} mit diesem Nehmer; {@code rest} wird 0.
     */
    boolean laufeAb(long id, UUID nehmer);

    /**
     * Merkt fuer den Nehmer "es gibt Neues" ({@code nehmer_ungelesen}) - im Zug der
     * Auszahlung [A12, antwort-als-zustand]. Gelesen wird die Marke noch nirgends (Offen).
     *
     * @return {@code false}: keine solche Nummer dieses Nehmers
     */
    boolean merkeNehmerUngelesen(long id, UUID nehmer);

    /**
     * Streit [A13]: nur aus {@code fertig} und nur mit diesem Geber ({@code WHERE id AND
     * zustand = 'fertig' AND geber}); {@code vermerk} wird der Grund. Der Rest bleibt.
     *
     * @return {@code false}: nicht (mehr) fertig oder fremd - nichts geschrieben
     */
    boolean streite(long id, UUID geber, String grund);

    /**
     * Entscheid [A13]: nur aus {@code streit} ({@code WHERE id AND zustand = 'streit'});
     * {@code rest} wird 0, {@code entschieden_von} das Teammitglied ({@code null} = Konsole),
     * der Vermerk wird an den Grund gehaengt (die Spalte deckelt). Ein zweiter Aufruf trifft
     * nichts - so zahlt ein Doppelklick einmal.
     */
    boolean entscheide(long id, UUID team, String vermerk);

    /** Der Vermerk eines Auftrags (Streitgrund, Entscheid) - fuer die Streitliste [A13]. */
    String vermerk(long id);

    /** Die Auftraege mit ungelesener Nachricht fuer diesen Nehmer, aelteste zuerst [A15]. */
    List<Auftrag> ungeleseneFuerNehmer(UUID nehmer);

    /**
     * Nimmt die Nehmer-Marke ab - nur mit Nummer, Nehmer UND dem Zustand, der gelesen wurde
     * ({@code WHERE id AND nehmer AND zustand AND nehmer_ungelesen}): eine neuere Entscheidung
     * nach dem Lesen bleibt ungelesen [A15].
     *
     * @return {@code false}: fremd, unbekannt, schon gelesen oder inzwischen weiter
     */
    boolean nehmerGelesen(long id, UUID nehmer, Auftrag.Zustand zustand);

    /**
     * Das Team nimmt einen offenen Auftrag vom Brett [A21]: wie {@link #schliesse} nach
     * {@code zurueck} - nur aus {@code offen} mit genau {@code bisherGeliefert} ({@code WHERE id
     * AND zustand = 'offen' AND geliefert = bisher}, das ist der Riegel) -, dazu wird
     * {@code vermerk} der Grund und {@code entschieden_von} das Teammitglied ({@code null} =
     * Konsole). Ein Zurueckziehen des Gebers schreibt nie einen Vermerk; daran erkennt der
     * Beitrittshinweis das Entfernen. Seit A22 auch ein ANGENOMMENER Dienst dieses Nehmers
     * ({@code OR (zustand = 'angenommen' AND art = 'dienst' AND nehmer = ?)}) - ein
     * gleichzeitiges Fertigmelden verliert; der Nehmer bleibt am Auftrag stehen.
     *
     * @param nehmer der Nehmer, den das Buch gelesen hat ({@code null} trifft keinen
     *     angenommenen Dienst)
     * @return {@code false}: nicht (mehr) offen bzw. angenommen, inzwischen beliefert oder
     *     fremder Nehmer, nichts geschrieben
     */
    boolean entferne(long id, int bisherGeliefert, UUID nehmer, UUID team, String grund);
}
