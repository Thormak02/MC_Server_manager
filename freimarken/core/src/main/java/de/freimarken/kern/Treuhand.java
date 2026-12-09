package de.freimarken.kern;

import java.util.List;
import java.util.UUID;

/**
 * Das Treuhandkonto des Auftragsbretts [09.12.2026, A8, E8] - hier liegt die Belohnung eines
 * Auftrags, bis geliefert, zurueckgezogen oder abgelaufen ist.
 *
 * <p>Gebaut wie die {@link Stadtkasse}: dieselbe Tabelle wie die Spielerkonten, eine feste
 * Kennung statt eines Spielers. Damit bekommt die Treuhand Stand, Buch und Verlauf ohne
 * neue Geldtabelle - und die Regel "keine Geldbewegung ohne Zeile im Buch" gilt auch hier.
 *
 * <p><b>Die Kennung ist nie ein Spieler</b>: Version 0 vergibt weder Mojang (Version 4) noch
 * ein Server im Offline-Modus (Version 3). Die untere Haelfte ist das Wort "treuhand" in
 * ASCII, damit die Zeile in der Datenbank von selbst sagt, wem sie gehoert. Sie ist auch
 * nicht die Null-Kennung, die schon an mehreren Stellen "niemand" heisst.
 *
 * <p><b>Dieselbe Falle wie bei der Stadtkasse</b>: {@code Kasse.guthaben} gibt fuer ein
 * unbekanntes Konto das Startguthaben. Mit der Spielerkasse bekaeme die Treuhand bei der
 * ersten Einzahlung 50.000 Mark geschenkt, und die Summe "Treuhand = offene Belohnungen"
 * stimmte nie. Darum derselbe Riegel im Konstruktor.
 *
 * <p>Der Wirtschaftsbericht kennt das Konto nicht: Die Gruppe {@link Wirtschaftsgruppe#TREUHAND}
 * zaehlt er nie, und die Geldmenge nimmt {@link #KONTO} aus.
 */
public final class Treuhand {

    /** Das Konto der Treuhand - "treuhand" in ASCII, Version 0. */
    public static final UUID KONTO = new UUID(0L, 0x7472657568616E64L);

    private final Kasse kasse;

    /**
     * @param kasse eine Kasse mit Startguthaben 0 - siehe die Klassenbeschreibung
     * @throws IllegalArgumentException wenn die Kasse ein Startguthaben vergibt
     */
    public Treuhand(Kasse kasse) {
        if (kasse == null) {
            throw new IllegalArgumentException("Die Treuhand braucht eine Kasse");
        }
        // Eine FRAGE beim Start und keine Zusage im Kommentar - wie in Stadtkasse.
        long aufUnbekanntem = kasse.guthaben(UUID.randomUUID());
        if (aufUnbekanntem != 0L) {
            throw new IllegalArgumentException("Die Treuhand braucht eine Kasse ohne"
                    + " Startguthaben, diese gibt " + aufUnbekanntem + " Mark. Sonst"
                    + " bekaeme das Treuhandkonto diesen Betrag geschenkt, sobald die erste"
                    + " Belohnung hinterlegt wird.");
        }
        this.kasse = kasse;
    }

    /** Was in der Treuhand liegt - die Summe aller offenen Belohnungen. */
    public long stand() {
        return kasse.guthaben(KONTO);
    }

    /** Geld kommt in die Treuhand. Nur mit einem Grund der Gruppe TREUHAND. */
    public void einzahlen(long betrag, Buchungsgrund grund) {
        kasse.gutschreiben(KONTO, betrag, pruefe(grund));
    }

    /**
     * Geld aus der Treuhand nehmen - wenn es gedeckt ist. {@code false} heisst: nichts gebucht.
     */
    public boolean abbuchen(long betrag, Buchungsgrund grund) {
        return kasse.abbuchen(KONTO, betrag, pruefe(grund));
    }

    /** Die letzten Buchungen der Treuhand, die neueste zuerst. */
    public List<Buchung> verlauf(int hoechstens) {
        return kasse.verlauf(KONTO, hoechstens);
    }

    /**
     * Nur Treuhandgruende: Ein anderer Grund auf diesem Konto stuende im Wirtschaftsbericht
     * und zaehlte die Treuhand wie einen Spieler.
     */
    private static Buchungsgrund pruefe(Buchungsgrund grund) {
        if (grund == null || grund.gruppe() != Wirtschaftsgruppe.TREUHAND) {
            throw new IllegalArgumentException("Auf dem Treuhandkonto nur Treuhandgruende,"
                    + " nicht " + grund);
        }
        return grund;
    }
}
