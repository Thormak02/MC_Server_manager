package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein Termin im Kalender.
 *
 * @param schluessel   wofuer das Plugin diese Zeile selbst fuehrt; {@code null} = von Hand
 * @param beschreibung darf leer sein
 * @param ende         gehoert nicht mehr dazu
 * @param abgesagtAm   {@code null} = er findet statt
 * @param angelegtVon  {@code null} = die Konsole
 */
public record Termin(long nummer, String schluessel, String titel, String beschreibung,
                     Instant beginn, Instant ende, Instant abgesagtAm, UUID angelegtVon,
                     Instant angelegtAm) {

    /** Beide Laengen sind die der Spalten. */
    public static final int LAENGSTER_TITEL = 48;
    public static final int LAENGSTE_BESCHREIBUNG = 256;

    public Termin {
        if (nummer < 1L) {
            throw new IllegalArgumentException("Ein Termin ohne Nummer: " + nummer);
        }
        titel = Klartext.geprueft(titel, LAENGSTER_TITEL, "Titel");
        if (titel.isEmpty()) {
            throw new IllegalArgumentException("Termin " + nummer + " hat keinen Titel");
        }
        beschreibung = Klartext.geprueft(beschreibung, LAENGSTE_BESCHREIBUNG, "Text");
        if (beginn == null || ende == null || angelegtAm == null) {
            throw new IllegalArgumentException("Termin " + nummer + " braucht Beginn, Ende"
                    + " und den Zeitpunkt, zu dem er angelegt wurde");
        }
        if (ende.isBefore(beginn)) {
            throw new IllegalArgumentException("Termin " + nummer + " endet (" + ende
                    + "), bevor er beginnt (" + beginn + ")");
        }
    }

    /** Ob das Plugin diese Zeile selbst fuehrt - dann aendert sie kein Befehl. */
    public boolean fest() {
        return schluessel != null;
    }

    public boolean abgesagt() {
        return abgesagtAm != null;
    }

    public boolean begonnen(Instant jetzt) {
        return !beginn.isAfter(jetzt);
    }

    public boolean vorbei(Instant jetzt) {
        return !ende.isAfter(jetzt);
    }

    Termin mitBeschreibung(String neu) {
        return new Termin(nummer, schluessel, titel, neu, beginn, ende, abgesagtAm,
                angelegtVon, angelegtAm);
    }

    Termin mitZeit(Instant neuerBeginn, Instant neuesEnde) {
        return new Termin(nummer, schluessel, titel, beschreibung, neuerBeginn, neuesEnde,
                abgesagtAm, angelegtVon, angelegtAm);
    }

    Termin abgesagt(Instant jetzt) {
        return new Termin(nummer, schluessel, titel, beschreibung, beginn, ende, jetzt,
                angelegtVon, angelegtAm);
    }
}
