package de.freimarken.kern;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Eine Kosmetikablage, die sich beim Lesen und Schreiben beobachten laesst - und auf
 * Wunsch wirft oder nein sagt.
 *
 * <p>Die vierte dieser Art neben {@link Lagerattrappe}, {@link Kassenattrappe} und
 * {@link Grundstuecksattrappe}, und aus demselben Grund: {@link SpeicherKosmetik} ist
 * {@code final}. Darunter liegt eine echte {@link SpeicherKosmetik}; was die Attrappe
 * nicht anders beantworten soll, reicht sie dorthin durch.
 *
 * <p><b>Die Mitschrift entsteht VOR dem Aufruf.</b> Ein Aufruf, der wirft, ist auch ein
 * Aufruf - schriebe die Attrappe erst danach mit, saehe eine Probe genau den Aufruf nicht,
 * der geworfen hat. Jede Zeile beginnt mit dem Namen der Methode, gefolgt von ihren
 * Argumenten durch Leerzeichen getrennt.
 */
public class Kosmetikattrappe implements Kosmetikablage {

    /** Die Methoden, die die Ablage veraendern koennen. */
    public static final Set<String> SCHREIBEND = Set.of("erwirb", "nimmZurueck",
            "waehle", "legeAb", "beendeStadt");

    /** Die echte Ablage darunter - fuer Proben, die den Stand selbst herstellen. */
    protected final SpeicherKosmetik echte = new SpeicherKosmetik();

    private final List<String> mitschrift = new ArrayList<>();

    private final Map<Methode, Throwable> wuerfe = new EnumMap<>(Methode.class);

    private final Map<Methode, Boolean> antworten = new EnumMap<>(Methode.class);

    /** Die Methoden des Vertrags, an denen sich ein Wurf oder eine Antwort einstellen laesst. */
    public enum Methode {
        BESITZ, BEZAHLT_VON, AUSWAHL, AUSWAHL_ALLER, ERWIRB, NIMM_ZURUECK, WAEHLE, LEGE_AB,
        BEENDE_STADT, ANGELEGT_JE_POSTEN
    }

    /** Die echte Ablage darunter. */
    public SpeicherKosmetik echte() {
        return echte;
    }

    /** Alles, was gerufen wurde, in der Reihenfolge der Aufrufe. */
    public List<String> mitschrift() {
        return List.copyOf(mitschrift);
    }

    /** Nur die Aufrufe, die die Ablage veraendern koennen - auch die, die geworfen haben. */
    public List<String> schreibzugriffe() {
        List<String> nur = new ArrayList<>();
        for (String zeile : mitschrift) {
            String methode = zeile.split(" ", 2)[0];
            if (SCHREIBEND.contains(methode)) {
                nur.add(zeile);
            }
        }
        return List.copyOf(nur);
    }

    /**
     * Diese Methode wirft von jetzt an - eine {@code RuntimeException} oder ein
     * {@code Error} (etwa ein {@code LinkageError}). Die Mitschrift steht trotzdem da.
     */
    public void wirft(Methode methode, Throwable wurf) {
        if (!(wurf instanceof RuntimeException) && !(wurf instanceof Error)) {
            throw new IllegalArgumentException("Nur ungepruefte Wuerfe: " + wurf);
        }
        wuerfe.put(methode, wurf);
    }

    /** Diese Methode wirft von jetzt an nicht mehr [37d] - die Stoerung ist vorbei. */
    public void wirftNichtMehr(Methode methode) {
        wuerfe.remove(methode);
    }

    /**
     * Diese schreibende Methode antwortet von jetzt an mit diesem Wert, OHNE die echte
     * Ablage zu fragen - fuer den Fall, der sich mit einer echten Ablage nicht herstellen
     * laesst.
     */
    public void antwortet(Methode methode, boolean antwort) {
        antworten.put(methode, antwort);
    }

    @Override
    public List<Kosmetikstueck> besitz(UUID traeger) {
        mitschrift.add("besitz " + traeger);
        wirfFalls(Methode.BESITZ);
        return echte.besitz(traeger);
    }

    @Override
    public List<Kosmetikstueck> bezahltVon(UUID zahler) {
        mitschrift.add("bezahltVon " + zahler);
        wirfFalls(Methode.BEZAHLT_VON);
        return echte.bezahltVon(zahler);
    }

    @Override
    public Map<Kosmetikart, String> auswahl(UUID traeger) {
        mitschrift.add("auswahl " + traeger);
        wirfFalls(Methode.AUSWAHL);
        return echte.auswahl(traeger);
    }

    @Override
    public Map<UUID, Map<Kosmetikart, String>> auswahlAller(Set<Kosmetikart> arten) {
        mitschrift.add("auswahlAller " + arten);
        wirfFalls(Methode.AUSWAHL_ALLER);
        return echte.auswahlAller(arten);
    }

    @Override
    public boolean erwirb(Kosmetikstueck stueck) {
        mitschrift.add("erwirb " + stueck.traeger() + " " + stueck.art().schluessel() + " "
                + stueck.posten() + " " + stueck.bezahltVon() + " " + stueck.preis());
        wirfFalls(Methode.ERWIRB);
        Boolean antwort = antworten.get(Methode.ERWIRB);
        return antwort != null ? antwort : echte.erwirb(stueck);
    }

    @Override
    public boolean nimmZurueck(UUID traeger, Kosmetikart art, String posten) {
        mitschrift.add("nimmZurueck " + traeger + " " + art.schluessel() + " " + posten);
        wirfFalls(Methode.NIMM_ZURUECK);
        Boolean antwort = antworten.get(Methode.NIMM_ZURUECK);
        return antwort != null ? antwort : echte.nimmZurueck(traeger, art, posten);
    }

    @Override
    public boolean waehle(UUID traeger, Kosmetikart art, String posten) {
        mitschrift.add("waehle " + traeger + " " + art.schluessel() + " " + posten);
        wirfFalls(Methode.WAEHLE);
        Boolean antwort = antworten.get(Methode.WAEHLE);
        return antwort != null ? antwort : echte.waehle(traeger, art, posten);
    }

    @Override
    public boolean legeAb(UUID traeger, Kosmetikart art, String posten) {
        mitschrift.add("legeAb " + traeger + " " + art.schluessel() + " " + posten);
        wirfFalls(Methode.LEGE_AB);
        Boolean antwort = antworten.get(Methode.LEGE_AB);
        return antwort != null ? antwort : echte.legeAb(traeger, art, posten);
    }

    @Override
    public int beendeStadt(UUID kasse) {
        mitschrift.add("beendeStadt " + kasse);
        wirfFalls(Methode.BEENDE_STADT);
        return echte.beendeStadt(kasse);
    }

    @Override
    public Map<Kosmetikart, Map<String, Integer>> angelegtJePosten() {
        mitschrift.add("angelegtJePosten");
        wirfFalls(Methode.ANGELEGT_JE_POSTEN);
        return echte.angelegtJePosten();
    }

    private void wirfFalls(Methode methode) {
        Throwable wurf = wuerfe.get(methode);
        if (wurf instanceof RuntimeException laufzeit) {
            throw laufzeit;
        }
        if (wurf instanceof Error fehler) {
            throw fehler;
        }
    }
}
