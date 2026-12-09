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
     * womoeglich wieder, Lehre auto-increment-nummer-kommt-wieder).
     *
     * @return {@code false}: nichts zu vermerken (fremd, unbekannt oder schon gelesen)
     */
    boolean gelesen(long id, UUID geber);

    /** Die Auftraege in diesem Zustand, aelteste zuerst - fuer den Takt [A12]. */
    List<Auftrag> mitZustand(Auftrag.Zustand zustand);

    /**
     * Dienst annehmen [A12]: nur aus {@code offen}, nur ein Dienst, nur ohne Nehmer und nie
     * vom Geber selbst ({@code WHERE id AND zustand = 'offen' AND nehmer IS NULL AND
     * geber <> nehmer}).
     *
     * @return {@code false}: schon angenommen, nicht offen oder eigener - nichts geschrieben
     */
    boolean nimmAn(long id, UUID nehmer);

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
}
