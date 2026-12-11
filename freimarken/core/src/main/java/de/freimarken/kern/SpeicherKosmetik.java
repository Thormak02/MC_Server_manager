package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Die Kosmetik im Arbeitsspeicher - fuer den Betrieb ohne Datenbank und fuer die Proben.
 *
 * <p><b>Die Regeln der Datenbank stehen hier von Hand</b>, und zwar an genau den Stellen,
 * an denen MariaDB sie von selbst haelt: Der Schluessel des Besitzes ist Traeger, Art und
 * Posten (der Primaerschluessel von {@code kosmetik_besitz}); {@link #waehle} fragt den
 * Besitz unter derselben Art (der Fremdschluessel); {@link #nimmZurueck} und
 * {@link #beendeStadt} nehmen die Auswahl mit (das {@code ON DELETE CASCADE}).
 * {@code KosmetikVertrag} prueft beide Fassungen mit denselben Faellen - laeuft eine
 * davon auseinander, wird sie rot.
 *
 * <p><b>Vergisst beim Neustart.</b> Ohne Datenbank ist das gekaufte Kosmetik, die nach
 * dem Neustart weg ist - die Goldmark, mit der sie bezahlt wurde, aber auch, denn die
 * Kasse ist dann ebenso fluechtig. Die Startwarnung sagt es fuer alles zusammen.
 *
 * <p><b>Keine Uhr</b>: Der Zeitpunkt kommt im {@link Kosmetikstueck} herein.
 *
 * <p><b>{@code synchronized} auf jeder Methode</b>, und nicht aus Vorsicht: Der Griff
 * ist zwei Schritte (nachsehen, dann eintragen) und muss als EINER erscheinen - sonst
 * bekaemen zwei gleichzeitige Kaeufe beide {@code true}, und es wuerde zweimal
 * abgebucht.
 */
public final class SpeicherKosmetik implements Kosmetikablage {

    /** Wo ein Stueck liegt - der Primaerschluessel von {@code kosmetik_besitz}. */
    private record Stelle(UUID traeger, Kosmetikart art, String posten) {
    }

    /** Wo eine Auswahl liegt - der Primaerschluessel von {@code kosmetik_auswahl}. */
    private record Platz(UUID traeger, Kosmetikart art) {
    }

    private final Map<Stelle, Kosmetikstueck> besitz = new HashMap<>();

    /** Je Traeger und Art der angelegte Posten. */
    private final Map<Platz, String> auswahl = new HashMap<>();

    @Override
    public synchronized List<Kosmetikstueck> besitz(UUID traeger) {
        Kosmetikablage.pruefePflichten(traeger);
        List<Kosmetikstueck> seine = new ArrayList<>();
        for (Kosmetikstueck stueck : besitz.values()) {
            if (stueck.traeger().equals(traeger)) {
                seine.add(stueck);
            }
        }
        return Kosmetikablage.geordnet(seine);
    }

    @Override
    public synchronized List<Kosmetikstueck> bezahltVon(UUID zahler) {
        Kosmetikablage.pruefePflichten(zahler);
        List<Kosmetikstueck> seine = new ArrayList<>();
        for (Kosmetikstueck stueck : besitz.values()) {
            if (stueck.bezahltVon().equals(zahler)) {
                seine.add(stueck);
            }
        }
        return Kosmetikablage.geordnet(seine);
    }

    @Override
    public synchronized Map<Kosmetikart, String> auswahl(UUID traeger) {
        Kosmetikablage.pruefePflichten(traeger);
        Map<Kosmetikart, String> seine = new EnumMap<>(Kosmetikart.class);
        for (Map.Entry<Platz, String> eintrag : auswahl.entrySet()) {
            if (eintrag.getKey().traeger().equals(traeger)) {
                seine.put(eintrag.getKey().art(), eintrag.getValue());
            }
        }
        return Collections.unmodifiableMap(seine);
    }

    @Override
    public synchronized Map<UUID, Map<Kosmetikart, String>> auswahlAller(
            Set<Kosmetikart> arten) {
        Kosmetikablage.pruefePflichten(arten);
        Map<UUID, Map<Kosmetikart, String>> alle = new HashMap<>();
        for (Map.Entry<Platz, String> eintrag : auswahl.entrySet()) {
            Platz platz = eintrag.getKey();
            if (arten.contains(platz.art())) {
                alle.computeIfAbsent(platz.traeger(),
                        t -> new EnumMap<>(Kosmetikart.class))
                        .put(platz.art(), eintrag.getValue());
            }
        }
        Map<UUID, Map<Kosmetikart, String>> fertig = new HashMap<>();
        alle.forEach((traeger, seine) ->
                fertig.put(traeger, Collections.unmodifiableMap(seine)));
        return Collections.unmodifiableMap(fertig);
    }

    @Override
    public synchronized boolean erwirb(Kosmetikstueck stueck) {
        Kosmetikablage.pruefePflichten(stueck);
        Stelle stelle = new Stelle(stueck.traeger(), stueck.art(), stueck.posten());
        if (besitz.containsKey(stelle)) {
            return false;
        }
        besitz.put(stelle, stueck);
        return true;
    }

    @Override
    public synchronized boolean nimmZurueck(UUID traeger, Kosmetikart art, String posten) {
        Kosmetikablage.pruefePflichten(traeger, art, posten);
        if (besitz.remove(new Stelle(traeger, art, posten)) == null) {
            return false;
        }
        // Das CASCADE: nur die Auswahl, die GENAU dieses Stueck zeigt. Ein anderer
        // angelegter Posten derselben Art gehoert dem Traeger weiter.
        Platz platz = new Platz(traeger, art);
        if (posten.equals(auswahl.get(platz))) {
            auswahl.remove(platz);
        }
        return true;
    }

    @Override
    public synchronized boolean waehle(UUID traeger, Kosmetikart art, String posten) {
        Kosmetikablage.pruefePflichten(traeger, art, posten);
        // Der Fremdschluessel: angelegt wird nur, was unter DIESER Art besessen wird.
        if (!besitz.containsKey(new Stelle(traeger, art, posten))) {
            return false;
        }
        auswahl.put(new Platz(traeger, art), posten);
        return true;
    }

    @Override
    public synchronized boolean legeAb(UUID traeger, Kosmetikart art, String posten) {
        Kosmetikablage.pruefePflichten(traeger, art, posten);
        Platz platz = new Platz(traeger, art);
        if (!posten.equals(auswahl.get(platz))) {
            return false;
        }
        auswahl.remove(platz);
        return true;
    }

    @Override
    public synchronized int beendeStadt(UUID kasse) {
        Kosmetikablage.pruefePflichten(kasse);
        int geraeumt = 0;
        Iterator<Stelle> stellen = besitz.keySet().iterator();
        while (stellen.hasNext()) {
            Stelle stelle = stellen.next();
            if (stelle.traeger().equals(kasse)
                    && stelle.art().traeger() == Kosmetikart.Traeger.STADT) {
                stellen.remove();
                geraeumt++;
            }
        }
        // Das CASCADE: Ohne Besitz gibt es keine Auswahl dieser Arten mehr.
        auswahl.keySet().removeIf(platz -> platz.traeger().equals(kasse)
                && platz.art().traeger() == Kosmetikart.Traeger.STADT);
        return geraeumt;
    }

    @Override
    public synchronized Map<Kosmetikart, Map<String, Integer>> angelegtJePosten() {
        // Ungeordnet gezaehlt - die Ordnung macht Kosmetikablage.geordnetGezaehlt, fuer
        // beide Fassungen an einer Stelle.
        Map<Kosmetikart, Map<String, Integer>> zaehlung = new HashMap<>();
        for (Map.Entry<Platz, String> eintrag : auswahl.entrySet()) {
            zaehlung.computeIfAbsent(eintrag.getKey().art(), art -> new HashMap<>())
                    .merge(eintrag.getValue(), 1, Integer::sum);
        }
        return Kosmetikablage.geordnetGezaehlt(zaehlung);
    }
}
