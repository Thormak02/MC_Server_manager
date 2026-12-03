package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Der Kalender: was mit einem Termin wann geht.
 *
 * <p>Absagen und Verschieben enden mit dem Beginn. Danach gibt es Preise, und eine Absage
 * naehme Auszahlung und Gewinner aus dem Blick.
 *
 * <p>Was schreibt, wirft nicht, sondern sagt {@link Bescheid#GESTOERT}. Was nur liest, reicht
 * den Wurf der Ablage weiter.
 */
public final class Terminbuch {

    /** So lange nach dem Ende gehen noch Preise hinaus. */
    private static final Duration PREISFRIST = Duration.ofHours(24);

    /** So weit schaut {@link #demnaechst} voraus. */
    private static final Duration VORSCHAU = Duration.ofHours(24);

    public enum Bescheid {
        ANGELEGT,
        GEAENDERT,
        /** Der Termin ist abgesagt - eben gerade oder schon vorher. */
        ABGESAGT,
        ENTFERNT,
        DABEI,
        SCHON_DABEI,
        DOCH_NICHT,
        BEZAHLT,

        ANGABE_TAG,
        ANGABE_UHRZEIT,
        VERGANGEN,
        ZU_WEIT,
        OHNE_TITEL,
        TEXT_UNBRAUCHBAR,
        DAUER_UNBRAUCHBAR,
        ZU_VIELE,

        UNBEKANNT,
        /** Diese Zeile fuehrt das Plugin selbst (der Angelwettbewerb). */
        FEST,
        SCHON_BEGONNEN,
        VORBEI,

        PREIS_AUS,
        PREIS_SELBST,
        /** Noch nicht begonnen, oder zu lange vorbei. */
        PREIS_FRIST,
        PREIS_DECKEL,
        /** Niemand weiss, ob der Preis gebucht ist. Nicht noch einmal zahlen, nachsehen. */
        PREIS_UNGEWISS,

        /** Beim Preis ist sicher nichts geschehen. Alles andere darf man einfach wiederholen. */
        GESTOERT
    }

    /**
     * @param termin wie er jetzt ist; leer, wenn es keinen gibt
     * @param rest   was heute noch an Preisen hinausgehen darf, nur bei
     *               {@link Bescheid#PREIS_DECKEL}
     * @param fehler fuers Protokoll
     */
    public record Entscheid(Bescheid bescheid, Optional<Termin> termin, long rest,
                            Optional<Throwable> fehler) {

        private static Entscheid von(Bescheid bescheid, Termin termin) {
            return new Entscheid(bescheid, Optional.of(termin), 0L, Optional.empty());
        }

        private static Entscheid nur(Bescheid bescheid) {
            return new Entscheid(bescheid, Optional.empty(), 0L, Optional.empty());
        }

        private static Entscheid geworfen(Bescheid bescheid, Throwable fehler) {
            return new Entscheid(bescheid, Optional.empty(), 0L, Optional.of(fehler));
        }
    }

    /** @param minuten die Stufe aus {@link Terminwerte#ansageMinuten()}; 0 = er beginnt */
    public record Ansage(Termin termin, int minuten) { }

    public record Auskunft(Termin termin, int anmeldungen, List<Terminablage.Preis> preise) { }

    private final Terminablage ablage;
    private final Chronikablage chronik;
    private final Kasse kasse;
    private final Zug zug;
    private final Supplier<Terminwerte> werte;
    private final Supplier<ZoneId> zone;

    /** Werte und Zone als Lieferanten: So erreicht ein Neuladen auch den Kalender. */
    public Terminbuch(Terminablage ablage, Chronikablage chronik, Kasse kasse, Zug zug,
                      Supplier<Terminwerte> werte, Supplier<ZoneId> zone) {
        // Ein fehlendes Teil fiele sonst erst beim ersten Preis auf, als GESTOERT.
        if (ablage == null || chronik == null || kasse == null || zug == null || werte == null
                || zone == null) {
            throw new IllegalArgumentException("Der Kalender braucht Ablage, Chronik, Kasse,"
                    + " Zug, Werte und Zone");
        }
        this.ablage = ablage;
        this.chronik = chronik;
        this.kasse = kasse;
        this.zug = zug;
        this.werte = werte;
        this.zone = zone;
    }

    public Terminwerte werte() {
        return werte.get();
    }

    public ZoneId zone() {
        return zone.get();
    }

    /** Fuer {@code /termine}: die naechsten, auch abgesagte, so viele wie eingestellt. */
    public List<Termin> kommende(Instant jetzt) {
        return ablage.kommende(jetzt).stream().limit(werte().zeilen()).toList();
    }

    public Optional<Auskunft> zeige(long nummer) {
        return ablage.hole(nummer).map(termin ->
                new Auskunft(termin, ablage.anmeldungen(nummer), ablage.preise(nummer)));
    }

    /** Fuer den Beitritt: der eine Termin, der in den naechsten 24 Stunden beginnt. */
    public Optional<Termin> demnaechst(Instant jetzt) {
        return angekuendigte(jetzt)
                .filter(termin -> !termin.begonnen(jetzt) && termin.begonnen(jetzt.plus(VORSCHAU)))
                .findFirst();
    }

    /**
     * Was zwischen zwei Takten anzusagen ist: je Termin hoechstens EINE Stufe, die spaeteste.
     * Hat er schon begonnen, bleibt nur die Ansage zum Beginn, nach dem Ende keine.
     *
     * @param von der vorige Takt, schon erledigt
     * @param bis dieser Takt, einschliesslich
     */
    public List<Ansage> faelligeAnsagen(Instant von, Instant bis) {
        List<Ansage> faellig = new ArrayList<>();
        angekuendigte(bis).forEach(termin -> werte().ansageMinuten().stream()
                .filter(minuten -> minuten == 0 || !termin.begonnen(bis))
                .filter(minuten -> {
                    Instant wann = termin.beginn().minus(Duration.ofMinutes(minuten));
                    return wann.isAfter(von) && !wann.isAfter(bis);
                })
                .min(Comparator.naturalOrder())
                .ifPresent(minuten -> faellig.add(new Ansage(termin, minuten))));
        return List.copyOf(faellig);
    }

    /**
     * Legt einen Termin an. Steht derselbe schon da, gilt er als angelegt: Nach
     * {@link Bescheid#GESTOERT} kann er geschrieben sein.
     *
     * @param wer    {@code null} = die Konsole
     * @param angabe {@code <tag> <uhrzeit> <titel>}, siehe {@link Terminangabe}
     */
    public Entscheid neu(UUID wer, String angabe, Instant jetzt) {
        Terminangabe gelesen = Terminangabe.lies(angabe, jetzt, zone());
        Optional<Bescheid> klage = klage(gelesen);
        if (klage.isPresent()) {
            return Entscheid.nur(klage.get());
        }
        if (!brauchbar(gelesen.titel(), Termin.LAENGSTER_TITEL)) {
            return Entscheid.nur(Bescheid.TEXT_UNBRAUCHBAR);
        }
        return versuche(() -> {
            List<Termin> offene = ablage.kommende(jetzt).stream()
                    .filter(termin -> !termin.fest()).toList();
            Optional<Termin> schonDa = offene.stream().filter(termin -> !termin.abgesagt()
                    && termin.titel().equals(gelesen.titel())
                    && termin.beginn().equals(gelesen.beginn())
                    && Objects.equals(termin.angelegtVon(), wer)).findFirst();
            if (schonDa.isPresent()) {
                return Entscheid.von(Bescheid.ANGELEGT, schonDa.get());
            }
            // Abgesagte zaehlen mit: Sie stehen bis zu ihrem Ende im Kalender, und sonst
            // fuellte ihn, wer abwechselnd anlegt und absagt.
            if (offene.size() >= werte().hoechstensOffen()) {
                return Entscheid.nur(Bescheid.ZU_VIELE);
            }
            return Entscheid.von(Bescheid.ANGELEGT, ablage.lege(gelesen.titel(), "",
                    gelesen.beginn(),
                    gelesen.beginn().plus(Duration.ofMinutes(werte().dauerMinuten())),
                    wer, jetzt));
        });
    }

    public Entscheid beschreibe(long nummer, String text, Instant jetzt) {
        if (!brauchbar(text, Termin.LAENGSTE_BESCHREIBUNG)) {
            return Entscheid.nur(Bescheid.TEXT_UNBRAUCHBAR);
        }
        return anOffenem(nummer, jetzt, termin -> schreibe(termin.mitBeschreibung(text)));
    }

    /**
     * Setzt die Dauer. Laeuft der Termin schon laenger, endet er jetzt.
     *
     * @param wort wie bei {@link Strafdauer#ausWort}, aber nicht {@code dauerhaft}
     */
    public Entscheid dauer(long nummer, String wort, Instant jetzt) {
        Optional<Duration> dauer = Strafdauer.ausWort(wort).map(Strafdauer::spanne)
                .filter(spanne -> spanne.compareTo(Terminwerte.LAENGSTE_DAUER) <= 0);
        if (dauer.isEmpty()) {
            return Entscheid.nur(Bescheid.DAUER_UNBRAUCHBAR);
        }
        return anOffenem(nummer, jetzt, termin -> {
            Instant ende = termin.beginn().plus(dauer.get());
            return schreibe(termin.mitZeit(termin.beginn(), ende.isBefore(jetzt) ? jetzt : ende));
        });
    }

    /** Verschiebt auf {@code <tag> <uhrzeit>}; die Dauer bleibt. */
    public Entscheid verschiebe(long nummer, String angabe, Instant jetzt) {
        Terminangabe gelesen = Terminangabe.lies(angabe, jetzt, zone());
        Optional<Bescheid> klage = klage(gelesen)
                .filter(bescheid -> bescheid != Bescheid.OHNE_TITEL);
        if (klage.isPresent()) {
            return Entscheid.nur(klage.get());
        }
        return vorBeginn(nummer, jetzt, termin -> schreibe(termin.mitZeit(gelesen.beginn(),
                gelesen.beginn().plus(Duration.between(termin.beginn(), termin.ende())))));
    }

    public Entscheid sageAb(long nummer, Instant jetzt) {
        return vorBeginn(nummer, jetzt, termin -> {
            Termin abgesagt = termin.abgesagt(jetzt);
            ablage.aendere(abgesagt);
            return Entscheid.von(Bescheid.ABGESAGT, abgesagt);
        });
    }

    /** Nimmt einen Termin samt Texten und Gewinnern aus allem, was jemand sieht. */
    public Entscheid entferne(long nummer) {
        return versuche(() -> {
            Optional<Termin> termin = ablage.hole(nummer);
            if (termin.isPresent() && termin.get().fest()) {
                return Entscheid.von(Bescheid.FEST, termin.get());
            }
            return Entscheid.nur(zug.fuehreAus(() -> {
                // Stand er dort noch nicht, schreibt ihn auch niemand mehr hinein.
                chronik.verbirg(Chronikart.TERMIN, Long.toString(nummer));
                return ablage.verbirg(nummer);
            }) ? Bescheid.ENTFERNT : Bescheid.UNBEKANNT);
        });
    }

    public Entscheid meldeAn(long nummer, UUID spieler, Instant jetzt) {
        return anOffenem(nummer, jetzt, termin -> Entscheid.von(
                ablage.meldeAn(nummer, spieler, jetzt) ? Bescheid.DABEI : Bescheid.SCHON_DABEI,
                termin));
    }

    public Entscheid meldeAb(long nummer, UUID spieler, Instant jetzt) {
        return anOffenem(nummer, jetzt, termin -> {
            ablage.meldeAb(nummer, spieler);
            return Entscheid.von(Bescheid.DOCH_NICHT, termin);
        });
    }

    /**
     * Zahlt einen Preis. Der Tagesdeckel gilt fuer den ganzen Server - sonst legte ein Leiter
     * viele Termine an.
     *
     * @param leiter {@code null} = die Konsole
     */
    public Entscheid preis(UUID leiter, long nummer, UUID empfaenger, long mark, Instant jetzt) {
        if (mark < 1L) {
            throw new IllegalArgumentException("Ein Preis hat mindestens 1 Mark: " + mark);
        }
        long deckel = werte().preisgeldJeTag();
        if (deckel == 0L) {
            return Entscheid.nur(Bescheid.PREIS_AUS);
        }
        if (empfaenger.equals(leiter)) {
            return Entscheid.nur(Bescheid.PREIS_SELBST);
        }
        LocalDate heute = Tagesgrenze.tagVon(jetzt, zone());
        Instant tagesbeginn = Tagesgrenze.tagesbeginn(heute, zone());
        return an(nummer, termin -> {
            if (!termin.begonnen(jetzt) || jetzt.isAfter(termin.ende().plus(PREISFRIST))) {
                return Entscheid.von(Bescheid.PREIS_FRIST, termin);
            }
            long rest;
            try {
                rest = zug.fuehreAus(() -> {
                    long frei = deckel - ablage.preisSumme(tagesbeginn);
                    if (mark <= frei) {
                        ablage.merkePreis(nummer, empfaenger, mark, leiter, jetzt);
                        kasse.gutschreiben(empfaenger, mark, Buchungsgrund.TERMIN_PREIS);
                    }
                    return frei;
                });
            } catch (Zug.Ungewiss fehler) {
                return Entscheid.geworfen(Bescheid.PREIS_UNGEWISS, fehler);
            }
            return mark <= rest ? Entscheid.von(Bescheid.BEZAHLT, termin)
                    : new Entscheid(Bescheid.PREIS_DECKEL, Optional.of(termin),
                            Math.max(0L, rest), Optional.empty());
        });
    }

    /** Der von Hand angelegte, nicht abgesagte Termin - oder der Bescheid, warum nicht. */
    private Entscheid an(long nummer, Function<Termin, Entscheid> tat) {
        return versuche(() -> {
            Optional<Termin> gefunden = ablage.hole(nummer);
            if (gefunden.isEmpty()) {
                return Entscheid.nur(Bescheid.UNBEKANNT);
            }
            Termin termin = gefunden.get();
            if (termin.fest()) {
                return Entscheid.von(Bescheid.FEST, termin);
            }
            return termin.abgesagt() ? Entscheid.von(Bescheid.ABGESAGT, termin)
                    : tat.apply(termin);
        });
    }

    private Entscheid anOffenem(long nummer, Instant jetzt, Function<Termin, Entscheid> tat) {
        return an(nummer, termin -> termin.vorbei(jetzt)
                ? Entscheid.von(Bescheid.VORBEI, termin) : tat.apply(termin));
    }

    private Entscheid vorBeginn(long nummer, Instant jetzt, Function<Termin, Entscheid> tat) {
        return an(nummer, termin -> termin.begonnen(jetzt)
                ? Entscheid.von(Bescheid.SCHON_BEGONNEN, termin) : tat.apply(termin));
    }

    private Entscheid schreibe(Termin termin) {
        ablage.aendere(termin);
        return Entscheid.von(Bescheid.GEAENDERT, termin);
    }

    /** Was die Terminwache ankuendigt. Den Wettbewerb sagt die Wettbewerbswache an. */
    private Stream<Termin> angekuendigte(Instant jetzt) {
        return ablage.kommende(jetzt).stream()
                .filter(termin -> !termin.fest() && !termin.abgesagt());
    }

    /** Beim Eintippen strenger als beim Lesen: hier auch kein unsichtbares Zeichen. */
    private static boolean brauchbar(String text, int hoechstens) {
        return Klartext.brauchbar(text, 1, hoechstens) && Klartext.nurSichtbares(text);
    }

    private static Optional<Bescheid> klage(Terminangabe angabe) {
        return switch (angabe.ergebnis()) {
            case OK -> Optional.empty();
            case TAG -> Optional.of(Bescheid.ANGABE_TAG);
            case UHRZEIT -> Optional.of(Bescheid.ANGABE_UHRZEIT);
            case VERGANGEN -> Optional.of(Bescheid.VERGANGEN);
            case ZU_WEIT -> Optional.of(Bescheid.ZU_WEIT);
            case OHNE_TITEL -> Optional.of(Bescheid.OHNE_TITEL);
        };
    }

    private static Entscheid versuche(Supplier<Entscheid> tat) {
        try {
            return tat.get();
        } catch (RuntimeException | LinkageError fehler) {
            return Entscheid.geworfen(Bescheid.GESTOERT, fehler);
        }
    }
}
