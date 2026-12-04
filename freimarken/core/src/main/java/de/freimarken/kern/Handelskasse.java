package de.freimarken.kern;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Ware gegen Mark, im direkten Handel und am Kistenshop: erst alle Zahlungen in EINEM
 * {@link Zug}, dann die Ware.
 *
 * <p>Die Ware liegt in Rucksaecken und Kisten und laesst sich nicht zusammen mit der Datenbank
 * festschreiben. Wechselt sie nicht, oder ist ungewiss, ob die Mark gebucht ist, bleibt ein
 * offener Fall. {@link #klaere} sieht nach und zahlt zurueck, sobald die Datenbank antwortet;
 * bis dahin nimmt diese Kasse keine weitere Mark an. Der {@link Merker} haelt den Fall ueber
 * einen Neustart fest.
 *
 * <p>Gemerkt wird erst, wenn das Festschreiben ungewiss ist, und nicht vor jeder Zahlung: Ein
 * Merkzettel, der nach einem GELUNGENEN Handel liegen bliebe, zahlte beim naechsten Start
 * Mark zurueck, deren Ware geliefert ist. Dafuer bleibt eine Luecke: Stirbt der Server,
 * waehrend er auf die Antwort des Festschreibens wartet, weiss niemand von dem Fall.
 *
 * <p>Nicht nebenlaeufig: Gehandelt wird im Hauptfaden.
 */
public final class Handelskasse {

    /** So viele Zeilen weit kann die Uhr den Verlauf durcheinanderbringen. */
    private static final int ZEILEN = 200;

    public enum Ergebnis {
        /** Mark und Ware haben den Besitzer gewechselt. */
        VOLLZOGEN,
        NICHT_GEDECKT,
        /** Nichts hat den Besitzer gewechselt. */
        GESTOERT,
        /** Die Ware ist geblieben. Ist Mark gebucht, kommt sie von selbst zurueck. */
        UNGEWISS
    }

    /** @param ohneDeckung wem die Mark fehlt, nur bei {@link Ergebnis#NICHT_GEDECKT} */
    public record Ausgang(Ergebnis ergebnis, Optional<UUID> ohneDeckung,
                          Optional<Throwable> fehler) { }

    /** Unter welchen Gruenden gebucht wird. */
    public enum Sorte {
        /** Zwei Spieler im Handelsfenster. */
        HANDEL(Buchungsgrund.HANDEL_GEZAHLT, Buchungsgrund.HANDEL_ERHALTEN,
                Buchungsgrund.HANDEL_GEBUEHR, Buchungsgrund.HANDEL_ERSTATTET),
        /** Ein Kistenshop zwischen zwei Spielern. */
        SHOP(Buchungsgrund.SHOP_GEKAUFT, Buchungsgrund.SHOP_VERKAUFT,
                Buchungsgrund.SHOP_GEBUEHR, Buchungsgrund.SHOP_ERSTATTET),
        /** Der Bund verkauft - das Geld bekommt niemand. */
        BUNDSHOP(Buchungsgrund.BUNDSHOP_GEKAUFT, Buchungsgrund.SHOP_VERKAUFT,
                Buchungsgrund.SHOP_GEBUEHR, Buchungsgrund.BUNDSHOP_ERSTATTET),
        /** Der Bund kauft an - das Geld zahlt niemand, und es zaehlt fuer den Tagesdeckel. */
        BUNDESMARKT(Buchungsgrund.SHOP_GEKAUFT, Buchungsgrund.BUNDESMARKT_VERKAUF,
                Buchungsgrund.SHOP_GEBUEHR, Buchungsgrund.SHOP_ERSTATTET);

        private final Buchungsgrund gezahlt;
        private final Buchungsgrund erhalten;
        private final Buchungsgrund gebuehr;
        private final Buchungsgrund erstattet;

        Sorte(Buchungsgrund gezahlt, Buchungsgrund erhalten, Buchungsgrund gebuehr,
              Buchungsgrund erstattet) {
            this.gezahlt = gezahlt;
            this.erhalten = erhalten;
            this.gebuehr = gebuehr;
            this.erstattet = erstattet;
        }
    }

    /**
     * Was einer dem anderen zahlt. Die Gebuehr geht vom Empfaenger ab.
     *
     * @param von {@code null}, wenn der Bund zahlt
     * @param an  {@code null}, wenn der Bund kassiert - eines von beiden ist ein Spieler
     */
    public record Weg(UUID von, UUID an, long betrag, long gebuehr) {
        /** Was beim Empfaenger ankommt. */
        public long netto() {
            return betrag - gebuehr;
        }

        private UUID zeuge() {
            return von == null ? an : von;
        }
    }

    /** @param vorher die neueste Buchung des ersten Zahlers, bevor gezahlt wurde */
    public record Fall(Sorte sorte, List<Weg> wege, long vorher) {
        public Fall {
            wege = List.copyOf(wege);
            if (wege.isEmpty()) {
                throw new IllegalArgumentException("Ohne Zahlung ist nichts offen");
            }
        }

        /** Alle Zahlungen stehen in EINEM Zug: Was fuer seine gilt, gilt fuer jede. */
        public UUID zeuge() {
            return wege.getFirst().zeuge();
        }

        /** Woran im Buch des Zeugen zu sehen ist, dass gezahlt wurde. */
        public Buchungsgrund zeichen() {
            return wege.getFirst().von() == null ? sorte.erhalten : sorte.gezahlt;
        }

        /** Und woran, dass es schon zurueck ist. */
        public Buchungsgrund gegenzeichen() {
            return wege.getFirst().von() == null ? Buchungsgrund.HANDEL_ZURUECK
                    : sorte.erstattet;
        }
    }

    /** Haelt EINEN offenen Fall ueber einen Neustart fest. Beides darf nicht werfen. */
    public interface Merker {

        /** @return ob der Fall jetzt einen Neustart uebersteht */
        boolean merke(Fall fall);

        /** @return ob nichts mehr gemerkt ist */
        boolean vergiss();

        /** Ohne Datenbank: Ein Neustart wirft auch das Geld weg. */
        static Merker keiner() {
            return new Merker() {
                @Override
                public boolean merke(Fall fall) {
                    return false;
                }

                @Override
                public boolean vergiss() {
                    return true;
                }
            };
        }
    }

    private final Kasse kasse;
    private final Zug zug;
    private final Merker merker;
    private final Map<UUID, Long> fehlbetraege = new HashMap<>();
    private Map<UUID, Long> fehlt = Map.of();
    private Fall offen;
    private boolean gemerkt;

    /** @param gemerkter der Fall, den der Merker aus dem vorigen Lauf kennt */
    public Handelskasse(Kasse kasse, Zug zug, Merker merker, Optional<Fall> gemerkter) {
        this.kasse = kasse;
        this.zug = zug;
        this.merker = merker;
        this.offen = gemerkter.orElse(null);
        this.gemerkt = gemerkter.isPresent();
    }

    /**
     * @param prozent   die Marktgebuehr; sie zahlt, wer die Mark bekommt
     * @param uebergabe setzt die Ware um. Wirft sie, liegt alles wie vorher
     */
    public Ausgang handle(UUID a, long vonA, UUID b, long vonB, int prozent,
                          Runnable uebergabe) {
        return handle(Sorte.HANDEL, List.of(
                new Weg(a, b, vonA, Shopregel.gebuehrAuf(vonA, prozent)),
                new Weg(b, a, vonB, Shopregel.gebuehrAuf(vonB, prozent))), uebergabe);
    }

    /** @param uebergabe setzt die Ware um. Wirft sie, liegt alles wie vorher */
    public Ausgang handle(Sorte sorte, List<Weg> alle, Runnable uebergabe) {
        List<Weg> wege = alle.stream().filter(weg -> weg.betrag() > 0L).toList();
        Fall fall = null;
        if (!wege.isEmpty()) {
            if (!klaere()) {
                return ausgang(Ergebnis.GESTOERT, new IllegalStateException(
                        "Ein frueherer Handel ist noch nicht geklaert"));
            }
            try {
                fall = new Fall(sorte, wege, neuesteNummer(wege.getFirst().zeuge()));
                Optional<UUID> ohneDeckung = zug.fuehreAus(() -> zahle(sorte, wege));
                if (ohneDeckung.isPresent()) {
                    return new Ausgang(Ergebnis.NICHT_GEDECKT, ohneDeckung, Optional.empty());
                }
            } catch (Zug.Ungewiss fehler) {
                return zurueck(fall, fehler);
            } catch (RuntimeException | LinkageError fehler) {
                return ausgang(Ergebnis.GESTOERT, fehler);
            }
        }
        try {
            uebergabe.run();
        } catch (RuntimeException | LinkageError fehler) {
            return fall == null ? ausgang(Ergebnis.GESTOERT, fehler) : zurueck(fall, fehler);
        }
        return new Ausgang(Ergebnis.VOLLZOGEN, Optional.empty(), Optional.empty());
    }

    /**
     * Sieht nach, was aus dem offenen Fall wurde, und zahlt zurueck, was gebucht ist.
     *
     * @return ob nichts mehr offen ist
     */
    public boolean klaere() {
        if (offen == null) {
            return true;
        }
        gemerkt = gemerkt || merker.merke(offen);
        try {
            if (istGezahlt(offen)) {
                Fall fall = offen;
                zug.fuehreAus(() -> {
                    fehlt = zahleZurueck(fall);
                    return null;
                });
            }
        } catch (RuntimeException | LinkageError fehler) {
            return false;
        }
        // Erst wenn auch der Merker leer ist: Sonst hielte der naechste Start einen spaeteren
        // Handel desselben Zahlers fuer diesen und zahlte ihn zurueck.
        if (!merker.vergiss()) {
            return false;
        }
        fehlt.forEach((wer, betrag) -> fehlbetraege.merge(wer, betrag, Long::sum));
        offen = null;
        return true;
    }

    public Optional<Fall> offen() {
        return Optional.ofNullable(offen);
    }

    /** Ob der offene Fall auch nach einem Neustart geklaert wird. */
    public boolean gemerkt() {
        return gemerkt;
    }

    /**
     * Wer seit der letzten Frage eine Zahlung zurueckgeben musste, die er schon ausgegeben
     * hatte, und wie viel ihm fehlte. So viel Mark ist neu entstanden.
     */
    public Map<UUID, Long> nimmFehlbetraege() {
        Map<UUID, Long> alle = Map.copyOf(fehlbetraege);
        fehlbetraege.clear();
        return alle;
    }

    private Ausgang zurueck(Fall fall, Throwable fehler) {
        offen = fall;
        gemerkt = false;
        fehlt = Map.of();
        // Zweimal: Die gemeinsame Verbindung gilt eine Sekunde lang ungeprueft als gut. Riss
        // beim Festschreiben alles ab, trifft die erste Frage eine tote.
        boolean geklaert = klaere() || klaere();
        return ausgang(geklaert ? Ergebnis.GESTOERT : Ergebnis.UNGEWISS, fehler);
    }

    /** @return wem die Mark fehlt; dann ist nichts geschrieben */
    private Optional<UUID> zahle(Sorte sorte, List<Weg> wege) {
        for (Weg weg : wege) {
            if (weg.von() != null && kasse.guthaben(weg.von()) < weg.betrag()) {
                return Optional.of(weg.von());
            }
        }
        // Alle zahlen, bevor einer bekommt: So zahlt niemand mit Mark aus diesem Handel.
        for (Weg weg : wege) {
            if (weg.von() != null) {
                bucheAb(weg.von(), weg.betrag(), sorte.gezahlt);
            }
        }
        for (Weg weg : wege) {
            if (weg.an() == null) {
                continue;
            }
            // Der volle Betrag und dann die Gebuehr: Sie steht im Verlauf, und umgekehrt
            // waere sie bei einem Empfaenger ohne Guthaben nicht gedeckt.
            kasse.gutschreiben(weg.an(), weg.betrag(), sorte.erhalten);
            if (weg.gebuehr() > 0L) {
                bucheAb(weg.an(), weg.gebuehr(), sorte.gebuehr);
            }
        }
        return Optional.empty();
    }

    /** @return wem wie viel fehlte */
    private Map<UUID, Long> zahleZurueck(Fall fall) {
        Map<UUID, Long> fehlte = new HashMap<>();
        for (Weg weg : fall.wege()) {
            if (weg.an() == null) {
                continue;
            }
            // Hat der Empfaenger sie schon ausgegeben, traegt der Staat den Rest. Sonst
            // bliebe der Fall fuer immer offen und diese Kasse zu.
            long da = Math.min(kasse.guthaben(weg.an()), weg.netto());
            if (da > 0L) {
                bucheAb(weg.an(), da, Buchungsgrund.HANDEL_ZURUECK);
            }
            if (da < weg.netto()) {
                fehlte.put(weg.an(), weg.netto() - da);
            }
        }
        for (Weg weg : fall.wege()) {
            if (weg.von() != null) {
                kasse.gutschreiben(weg.von(), weg.betrag(), fall.sorte().erstattet);
            }
        }
        return fehlte;
    }

    /** Wirft bei {@code false}: Nur ein Wurf nimmt den ganzen Zug zurueck. */
    private void bucheAb(UUID von, long betrag, Buchungsgrund grund) {
        if (!kasse.abbuchen(von, betrag, grund)) {
            throw new IllegalStateException("Nicht gedeckt trotz Pruefung: " + grund);
        }
    }

    private boolean istGezahlt(Fall fall) {
        // Das Konto gibt es schon, also aendert das nichts. Es wartet aber auf eine
        // Transaktion, die noch an dieser Zeile haengt - sonst hiesse die Antwort "nicht
        // gezahlt", und die Zahlung kaeme eine Sekunde spaeter doch an.
        kasse.eroeffne(fall.zeuge());
        for (int zeilen = ZEILEN; ; zeilen *= 2) {
            List<Buchung> verlauf = kasse.verlauf(fall.zeuge(), zeilen);
            List<Buchungsgrund> seither = verlauf.stream()
                    .filter(zeile -> zeile.id() > fall.vorher()).map(Buchung::grund).toList();
            // EINE aeltere Zeile genuegt nicht: Wurde die Uhr zurueckgestellt, stehen aeltere
            // Zeilen vor neueren.
            if (verlauf.size() < zeilen || verlauf.size() - seither.size() >= ZEILEN) {
                return seither.contains(fall.zeichen())
                        && !seither.contains(fall.gegenzeichen());
            }
        }
    }

    private long neuesteNummer(UUID spieler) {
        // Die groesste und nicht die oberste: Der Verlauf steht nach der Uhr, und die kann
        // zurueckgestellt worden sein.
        return kasse.verlauf(spieler, ZEILEN).stream().mapToLong(Buchung::id).max().orElse(0L);
    }

    private static Ausgang ausgang(Ergebnis ergebnis, Throwable fehler) {
        return new Ausgang(ergebnis, Optional.empty(), Optional.of(fehler));
    }
}
