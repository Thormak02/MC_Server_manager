package de.freimarken.paper;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikhaus;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Parzelle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;

/**
 * Die Zeilen der Kosmetik im Muenzhaus (Plan 15 Zeile 18a) - reine Rechnung, kein Bukkit,
 * kein Senden.
 *
 * <p>Dieselbe Naht wie {@link Muenztext} fuer den Katalog: Wer eine Zeile braucht, holt
 * sie hier und schickt sie nur hinaus. Kein Wort steht hier und keine Farbe - der Wortlaut
 * kommt aus {@code sprache-vorlage.yml} ueber {@link KosmetikSatz} und, wo beide Teile
 * dasselbe sagen, ueber {@link MarkSatz}. Was hier bleibt, ist die WAHL: welcher Satz zu
 * welchem Bescheid gehoert.
 *
 * <p>Eine eigene Klasse und nicht in der Satzaufzaehlung: GrenzeTest 30 verlangt, dass
 * jeder Satz AUSSERHALB seiner Aufzaehlung genannt wird - hier steht diese Nennung.
 */
final class Kosmetiktext {

    private Kosmetiktext() {
    }

    /**
     * Die Kosmetiktafel - Stand, je Art eine Gruppe, und darunter, wie es steht.
     *
     * <p><b>Gruppiert nach Art, und beides in der Reihenfolge der DATEI</b>: Die Gruppen
     * folgen dem ersten Posten ihrer Art, die Posten darin ihrer Zeile. Die Reihenfolge ist
     * eine Aussage des Betreibers, wie beim Katalog.
     *
     * <p>Vier Gestalten je Zeile, und die Reihenfolge der Fragen ist die des Spielers: Was
     * er TRAEGT, dann was er BESITZT - danach erst, was ihm zum Kauf fehlt: die Bedingung
     * (die kann er heute nicht aendern), dann das Geld. VOR allem steht bei Stadtschmuck
     * der ORT [K7], in derselben Folge wie die Rueckfrage: ausserhalb der eigenen Stadt und
     * in einer verfallenen nur der Preis mit dem Hinweis, wo und wann es geht.
     *
     * @param verkauft ob das Muenzhaus heute verkauft ({@code muenzhaus.an}). Ist es zu,
     *                 steht das unter dem Kopf - die Tafel bleibt trotzdem, denn
     *                 Gekauftes laesst sich weiter anlegen und ablegen
     */
    static List<Component> tafelZeilen(Sprache sprache, Kosmetikhaus.Kosmetiktafel tafel,
                                       boolean verkauft) {
        List<Component> zeilen = new ArrayList<>(sprache.bau(KosmetikSatz.KOPF, 1L,
                Einsatz.von("stand", sprache.goldmark(tafel.stand()))));
        if (!verkauft) {
            zeilen.addAll(sprache.bau(MarkSatz.MUENZHAUS_AUS, 1L, Einsatz.keine()));
        }
        if (tafel.zeilen().isEmpty()) {
            zeilen.addAll(sprache.bau(KosmetikSatz.LEER, 1L, Einsatz.keine()));
            return List.copyOf(zeilen);
        }
        Map<Kosmetikart, List<Kosmetikhaus.Zeile>> gruppen = new LinkedHashMap<>();
        for (Kosmetikhaus.Zeile zeile : tafel.zeilen()) {
            gruppen.computeIfAbsent(zeile.posten().art(), art -> new ArrayList<>()).add(zeile);
        }
        for (Map.Entry<Kosmetikart, List<Kosmetikhaus.Zeile>> gruppe : gruppen.entrySet()) {
            zeilen.addAll(sprache.bau(KosmetikSatz.GRUPPE, 1L,
                    Einsatz.von("art", artwort(sprache, gruppe.getKey()))));
            for (Kosmetikhaus.Zeile zeile : gruppe.getValue()) {
                KosmetikSatz satz = satzFuer(zeile);
                Einsatz werte = Einsatz.von("name", name(sprache, zeile.posten()))
                        .mit("preis", sprache.goldmark(zeile.posten().preis()));
                if (satz == KosmetikSatz.ZEILE_AUSSER_SAISON) {
                    // Nur hier: Die Monate brauchen die anderen Gestalten nicht.
                    werte = werte.mit("monate", monate(sprache, zeile.posten()))
                            .mit("wieder", sprache.wort(monat(
                                    zeile.wiederAb().getAsInt()), Einsatz.keine()));
                }
                zeilen.addAll(sprache.bau(satz, 1L, werte));
            }
        }
        zeilen.addAll(sprache.bau(KosmetikSatz.HILFE, 1L, Einsatz.keine()));
        return List.copyOf(zeilen);
    }

    /**
     * Die Antwort auf eine Rueckfrage, einen Kauf, ein Anlegen oder ein Ablegen - je
     * Bescheid eine eigene.
     *
     * <p><b>Ein Schalter ohne {@code default}</b>, wie bei {@link Muenztext}: Wer dem
     * {@link Kosmetikhaus.Bescheid} einen weiteren Wert hinzufuegt, wird vom Uebersetzer
     * gefragt, was der Spieler dann liest.
     *
     * <p>{@link Kosmetikhaus.Bescheid#BEREIT} ist die RUECKFRAGE. Bei Stadtschmuck traegt
     * sie die Stadt im Befehl - und nur dieser Befehl bestaetigt (siehe
     * {@code ParzellenBefehle.bestaetigungPasst}).
     *
     * @param getippt was der Spieler als Posten geschrieben hat - gebraucht nur fuer
     *                {@link Kosmetikhaus.Bescheid#UNBEKANNT}, denn dort gibt es keinen
     *                Posten
     */
    static List<Component> entscheidZeilen(Sprache sprache, String getippt,
                                           Kosmetikhaus.Entscheid entscheid) {
        return switch (entscheid.bescheid()) {
            case AUS -> sprache.bau(MarkSatz.MUENZHAUS_AUS, 1L, Einsatz.keine());
            // [R2, K4-G3] EIN eigener Satz: Hier kommt UNBEKANNT fast nur vom Anlegen und
            // Ablegen - die Weiche schickt jeden Namen, den die Kosmetik nicht kennt, zum
            // Katalog. Dessen Satz ("gibt es im Katalog nicht") waere fuer einen
            // Katalogposten falsch.
            case UNBEKANNT -> sprache.bau(KosmetikSatz.UNBEKANNT, 1L,
                    Einsatz.von("posten", getippt));
            // [05.12.2026] Eine Belohnung wird nicht verkauft - auch nicht an ihren Besitzer.
            case NUR_BELOHNUNG -> sprache.bau(KosmetikSatz.NUR_BELOHNUNG, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
            // [08.12.2026, E9] Nur in seinen Monaten verkauft - gekauft bleibt anlegbar.
            case AUSSER_SAISON -> sprache.bau(KosmetikSatz.AUSSER_SAISON, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid)))
                            .mit("monate", monate(sprache, posten(entscheid))));
            case KEINE_STADT -> sprache.bau(KosmetikSatz.KEINE_STADT, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
            case FREMDE_STADT -> sprache.bau(KosmetikSatz.FREMDE_STADT, 1L,
                    Einsatz.keine());
            case STADT_VERFALLEN -> sprache.bau(KosmetikSatz.STADT_VERFALLEN, 1L,
                    Einsatz.keine());
            case OHNE_KARTE -> sprache.bau(KosmetikSatz.OHNE_KARTE, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
            case STUFE_ZU_NIEDRIG -> sprache.bau(KosmetikSatz.STUFE_ZU_NIEDRIG, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
            case SCHON_IM_BESITZ -> sprache.bau(KosmetikSatz.SCHON_IM_BESITZ, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid)))
                            .mit("posten", posten(entscheid).schluessel()));
            case ALTE_ART -> sprache.bau(KosmetikSatz.ALTE_ART, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
            case BEDINGUNG_FEHLT -> Muenztext.bedingungZeilen(sprache,
                    name(sprache, posten(entscheid)), entscheid.fehlend());
            case STEUERSCHULD -> Steuerwache.kaufZeilen(sprache);
            case ZU_WENIG_GOLDMARK -> sprache.bau(MarkSatz.MUENZHAUS_ZU_WENIG, 1L,
                    Einsatz.von("preis", sprache.goldmark(entscheid.preis()))
                            .mit("stand", sprache.goldmark(entscheid.stand()))
                            .mit("fehlt", sprache.goldmark(
                                    Math.max(0L, entscheid.preis() - entscheid.stand()))));
            case BEREIT -> frageZeilen(sprache, entscheid);
            case GEKAUFT -> entscheid.stadt().isPresent()
                    ? sprache.bau(KosmetikSatz.GEKAUFT_STADT, 1L,
                            Einsatz.von("name", name(sprache, posten(entscheid)))
                                    .mit("stadt", entscheid.stadt().get().name())
                                    .mit("stand", sprache.goldmark(entscheid.stand())))
                    : sprache.bau(KosmetikSatz.GEKAUFT, 1L,
                            Einsatz.von("name", name(sprache, posten(entscheid)))
                                    .mit("stand", sprache.goldmark(entscheid.stand())));
            case GEKAUFT_NICHT_ANGELEGT -> sprache.bau(KosmetikSatz.NICHT_ANGELEGT_NACH_KAUF,
                    1L, Einsatz.von("name", name(sprache, posten(entscheid)))
                            .mit("posten", posten(entscheid).schluessel()));
            // ZWEI STOERUNGEN NACH DEM GRIFF, ZWEI SAETZE: Nur bei der ersten ist offen,
            // ob abgebucht wurde. Bei der zweiten ist sicher, dass NICHT.
            case ZAHLUNG_UNGEWISS -> sprache.bau(KosmetikSatz.ZAHLUNG_OFFEN, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
            case OHNE_ZAHLUNG -> sprache.bau(KosmetikSatz.OHNE_ZAHLUNG, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
            case GESTOERT -> gestoertZeilen(sprache);
            case ANGELEGT -> sprache.bau(KosmetikSatz.ANGELEGT, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
            case ABGELEGT -> sprache.bau(KosmetikSatz.ABGELEGT, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
            case NICHT_IM_BESITZ -> sprache.bau(KosmetikSatz.NICHT_IM_BESITZ, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid)))
                            .mit("posten", posten(entscheid).schluessel()));
            // [C11] nur-mitglied ohne Stufe - der Besitz bleibt.
            case NUR_MITGLIED -> sprache.bau(KosmetikSatz.NUR_MITGLIED, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
            case NICHT_ANGELEGT -> sprache.bau(KosmetikSatz.NICHT_ANGELEGT, 1L,
                    Einsatz.von("name", name(sprache, posten(entscheid))));
        };
    }

    /**
     * Das Muenzhaus hat nicht geantwortet - ohne das Versprechen, es sei nichts passiert.
     *
     * <p>Fuer jeden Weg, auf dem womoeglich geschrieben wurde: den Kauf, das Anlegen und
     * das Ablegen, und den Fang um sie im Befehl. Abgebucht ist in jedem dieser Faelle
     * nichts - die Kasse kommt erst nach dem Griff, und von dort faengt das Haus alles.
     */
    static List<Component> gestoertZeilen(Sprache sprache) {
        return sprache.bau(KosmetikSatz.GESTOERT, 1L, Einsatz.keine());
    }

    /**
     * Der Decken-Hinweis [09.12.2026, C16]: nach ANGELEGT oder GEKAUFT (gekauft heisst
     * angelegt) einer Pferdedecke, wenn das eigene Pferd keine Lederruestung traegt. Keine
     * Sperre - Kauf und Anlegen bleiben, wie sie sind. Gefragt wird der Stall NUR bei einer
     * Decke.
     *
     * @param traegtLeder die eine Frage aus dem Pferdestand ({@link Pferdekosmetik#traegtLeder})
     */
    static List<Component> deckenhinweis(Sprache sprache, Kosmetikhaus.Entscheid entscheid,
                                         java.util.function.BooleanSupplier traegtLeder) {
        Kosmetikhaus.Bescheid bescheid = entscheid.bescheid();
        if (bescheid != Kosmetikhaus.Bescheid.ANGELEGT
                && bescheid != Kosmetikhaus.Bescheid.GEKAUFT) {
            return List.of();
        }
        boolean decke = entscheid.posten().map(Kosmetikposten::art)
                .filter(art -> art == Kosmetikart.PFERDEDECKE).isPresent();
        if (!decke || traegtLeder.getAsBoolean()) {
            return List.of();
        }
        return sprache.bau(KosmetikSatz.DECKE_RUHT, 1L, Einsatz.keine());
    }

    /** Das Wort fuer eine Art - ueber {@link KosmetikSatz#artwort}. */
    static String artwort(Sprache sprache, Kosmetikart art) {
        return sprache.wort(KosmetikSatz.artwort(art), Einsatz.keine());
    }

    /**
     * Die Rueckfrage - mit der Stadt im Befehl, wenn es Stadtschmuck ist.
     *
     * <p>Welche Gestalt, entscheidet die Art des Postens und nicht, ob der Entscheid eine
     * Stadt traegt: Beides faellt heute zusammen, aber nur die Art sagt, wem es gehoert.
     */
    private static List<Component> frageZeilen(Sprache sprache,
                                               Kosmetikhaus.Entscheid entscheid) {
        Kosmetikposten posten = posten(entscheid);
        Einsatz werte = Einsatz.von("name", name(sprache, posten))
                .mit("art", artwort(sprache, posten.art()))
                .mit("posten", posten.schluessel())
                .mit("preis", sprache.goldmark(entscheid.preis()))
                .mit("danach", sprache.goldmark(entscheid.stand() - entscheid.preis()));
        if (posten.art().traeger() == Kosmetikart.Traeger.STADT) {
            Parzelle stadt = entscheid.stadt().orElseThrow(() -> new IllegalArgumentException(
                    "Die Rueckfrage zu Stadtschmuck braucht ihre Stadt"));
            return sprache.bau(KosmetikSatz.FRAGE_STADT, 1L, werte.mit("stadt", stadt.name()));
        }
        return sprache.bau(KosmetikSatz.FRAGE, 1L, werte);
    }

    /**
     * Welche der neun Gestalten eine Zeile der Tafel hat.
     *
     * <p>Gekauft heisst zweierlei [R2]: unter der heutigen Art (anlegbar) oder nur aus einem
     * frueheren Angebot. Nur das erste darf wie ein Posten aussehen, den die Hilfe darunter
     * anzulegen anbietet. Davor die zwei Gestalten des Ortes [K7] - und vor ihnen, wie in
     * der Rueckfrage, ein Stadtposten ohne Karte, den es hier nicht zu kaufen gibt [R3].
     * Den nur, solange er nicht gekauft ist: Gekauftes laesst sich anlegen.
     */
    private static KosmetikSatz satzFuer(Kosmetikhaus.Zeile zeile) {
        // [08.12.2026, E9] AUSSER DER SAISON - wie in der Rueckfrage vor Karte und Ort, und
        // wie dort nur, solange er nicht gekauft ist: Gekauftes laesst sich anlegen.
        if (!zeile.jetztKaufbar() && !zeile.besessen()) {
            return KosmetikSatz.ZEILE_AUSSER_SAISON;
        }
        if (zeile.ohneKarte() && !zeile.besessen()) {
            return KosmetikSatz.ZEILE_OHNE_KARTE;
        }
        if (zeile.ortsabsage().isPresent()) {
            // Die drei Absagen am Ort ergeben zwei Saetze: keine Stadt und eine fremde
            // sagen beide "nur in deiner eigenen" - der Spieler tut in beiden Faellen
            // dasselbe, er geht in seine Stadt.
            return switch (zeile.ortsabsage().get()) {
                case STADT_VERFALLEN -> KosmetikSatz.ZEILE_STADT_VERFALLEN;
                case STUFE_ZU_NIEDRIG -> KosmetikSatz.ZEILE_STUFE_ZU_NIEDRIG;
                default -> KosmetikSatz.ZEILE_OHNE_STADT;
            };
        }
        if (zeile.angelegt()) {
            return KosmetikSatz.ZEILE_ANGELEGT;
        }
        if (zeile.anlegbar()) {
            // Eine Belohnung ist nicht "gekauft" - sie steht als gefunden da [05.12.2026].
            return zeile.posten().nurBelohnung() ? KosmetikSatz.ZEILE_BELOHNUNG
                    : KosmetikSatz.ZEILE_BESITZ;
        }
        if (zeile.besessen()) {
            return KosmetikSatz.ZEILE_ALTE_ART;
        }
        if (!zeile.erfuellt()) {
            return KosmetikSatz.ZEILE_GESPERRT;
        }
        return zeile.bezahlbar() ? KosmetikSatz.ZEILE : KosmetikSatz.ZEILE_ZU_TEUER;
    }

    /**
     * Das Wort fuer einen Monat (1 bis 12) [08.12.2026, E9] - ein Wurf fuer jede andere Zahl,
     * denn der Kern laesst keine andere durch.
     *
     * <p>Hier und nicht in {@link KosmetikSatz}: GrenzeTest 30 verlangt die Nennung jedes
     * Satzes AUSSERHALB seiner Aufzaehlung.
     */
    static KosmetikSatz monat(int monat) {
        return switch (monat) {
            case 1 -> KosmetikSatz.MONAT_1;
            case 2 -> KosmetikSatz.MONAT_2;
            case 3 -> KosmetikSatz.MONAT_3;
            case 4 -> KosmetikSatz.MONAT_4;
            case 5 -> KosmetikSatz.MONAT_5;
            case 6 -> KosmetikSatz.MONAT_6;
            case 7 -> KosmetikSatz.MONAT_7;
            case 8 -> KosmetikSatz.MONAT_8;
            case 9 -> KosmetikSatz.MONAT_9;
            case 10 -> KosmetikSatz.MONAT_10;
            case 11 -> KosmetikSatz.MONAT_11;
            case 12 -> KosmetikSatz.MONAT_12;
            default -> throw new IllegalArgumentException("Einen Monat " + monat
                    + " gibt es nicht");
        };
    }

    /**
     * Die Monate eines Postens als Wortliste - "Dezember", "Dezember und Januar",
     * "April, Mai und Juni" - in der Reihenfolge der Datei. Die Woerter kommen aus der
     * Sprachdatei ({@link #monat}, {@link KosmetikSatz#MONAT_UND}).
     */
    static String monate(Sprache sprache, Kosmetikposten posten) {
        List<String> namen = new ArrayList<>();
        for (int monat : posten.monate()) {
            namen.add(sprache.wort(monat(monat), Einsatz.keine()));
        }
        if (namen.size() <= 1) {
            return String.join("", namen);
        }
        return String.join(", ", namen.subList(0, namen.size() - 1)) + " "
                + sprache.wort(KosmetikSatz.MONAT_UND, Einsatz.keine()) + " "
                + namen.get(namen.size() - 1);
    }

    /** Der Posten eines Entscheids, der einen haben MUSS - sonst ist es ein Bauunfall. */
    private static Kosmetikposten posten(Kosmetikhaus.Entscheid entscheid) {
        return entscheid.posten().orElseThrow(() -> new IllegalArgumentException(
                "Der Bescheid " + entscheid.bescheid() + " braucht seinen Posten"));
    }

    /**
     * Der Name eines Postens aus der Sprachdatei - oder sein Pfad.
     *
     * <p>Ueber {@link Muenzname}, also dieselbe offene Familie wie der Katalog: Katalog und
     * Kosmetik teilen den Namensraum, und beim Titel ist dieser Name der Titel selbst.
     */
    private static String name(Sprache sprache, Kosmetikposten posten) {
        return sprache.wort(new Muenzname(posten.schluessel()), Einsatz.keine());
    }
}
