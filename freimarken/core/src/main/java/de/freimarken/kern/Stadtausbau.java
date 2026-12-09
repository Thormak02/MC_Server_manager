package de.freimarken.kern;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Die Ausbaustufe der Freistaedte zur LAUFZEIT [07.12.2026, C1]: Stufe, nutzbare Flaeche
 * und Gebuehr - die EINE Stelle, die Bauwache, Grundstuecksbuch und Kauf fragen.
 *
 * <p><b>Keine Datenbank auf dem heissen Pfad:</b> {@code darfBauen} laeuft bei jedem
 * Block. Die Stufen werden darum beim Bau EINMAL gelesen und danach nur beim Kauf
 * fortgeschrieben - nach dem Zug, nie darin. Eine Stadt ohne Zeile steht auf Stufe 1;
 * eine neu gegruendete hat keine, und eine beendete verliert ihre per Fremdschluessel.
 */
public final class Stadtausbau {

    private final Ausbauablage ablage;
    private final Stadtfeldplan plan;
    private final Wirtschaftsstand wirtschaft;
    private final Map<Long, Integer> stufen = new ConcurrentHashMap<>();
    private final Map<Long, Integer> gebuehren = new ConcurrentHashMap<>();

    public Stadtausbau(Ausbauablage ablage, Stadtfeldplan plan, Wirtschaftsstand wirtschaft) {
        if (ablage == null || plan == null || wirtschaft == null) {
            throw new IllegalArgumentException("Ablage, Plan und Werte sind Pflicht");
        }
        this.ablage = ablage;
        this.plan = plan;
        this.wirtschaft = wirtschaft;
        stufen.putAll(ablage.alle());
        gebuehren.putAll(ablage.gebuehren());
    }

    /** Die Ablage - fuer den Kauf im Zug. */
    Ausbauablage ablage() {
        return ablage;
    }

    /** Die Stufenliste, beim GEBRAUCH geholt - ein Neuladen erreicht sie. */
    public Ausbauwerte werte() {
        return wirtschaft.werte().freistaedte().ausbau();
    }

    /** Die GESPEICHERTE Stufe dieser Stadt, aus dem Zwischenspeicher. */
    public int gespeichert(long stadtId) {
        return stufen.getOrDefault(stadtId, 1);
    }

    /** Die WIRKSAME Stufe dieser Stadt - in die Liste gezogen. */
    public int stufe(Parzelle stadt) {
        return werte().wirksam(gespeichert(stadt.id()));
    }

    /** Ob diese Art Stadtschmuck fuer diese Stadt schon zu haben ist [C1 Vorteil b]. */
    public boolean schmuckErlaubt(Parzelle stadt, Kosmetikart art) {
        return werte().schmuckErlaubt(art, stufe(stadt));
    }

    /** Die nutzbare Kante dieser Stadt in Zellen. */
    public int kante(Parzelle stadt) {
        return werte().kante(gespeichert(stadt.id()));
    }

    /** Ob diese ZELLE (global gezaehlt) in der nutzbaren Flaeche der Stadt liegt. */
    public boolean nutzbareZelle(Parzelle stadt, int zelleX, int zelleZ) {
        Ausbauwerte werte = werte();
        if (!werte.an()) {
            return true;
        }
        int kante = werte.kante(gespeichert(stadt.id()));
        int ersteX = plan.ersteZelle(plan.feldNummer(plan.zellenAnfang(zelleX)));
        int ersteZ = plan.ersteZelle(plan.feldNummer(plan.zellenAnfang(zelleZ)));
        return Ausbauwerte.nutzbar(kante, plan.zellenJeKante(), zelleX - ersteX,
                zelleZ - ersteZ);
    }

    /** Ob dieser BLOCK in der nutzbaren Flaeche der Stadt liegt. */
    public boolean nutzbarerBlock(Parzelle stadt, int blockX, int blockZ) {
        return nutzbareZelle(stadt, plan.zelleVon(blockX), plan.zelleVon(blockZ));
    }

    /** Ob die ganze Flaeche nutzbar ist - die Flaeche ist ein Rechteck, zwei Ecken reichen. */
    public boolean nutzbar(Parzelle stadt, Zellquader flaeche) {
        return nutzbareZelle(stadt, flaeche.vonX(), flaeche.vonZ())
                && nutzbareZelle(stadt, flaeche.bisX(), flaeche.bisZ());
    }

    /**
     * Die WIRKSAME Verkaufsgebuehr in dieser Stadt - die eine Stelle, die Kauf,
     * Verkaeufermeldung, Angebot und {@code /freistadt gebuehr} fragen. Die Klemme steht in
     * {@link Ausbauwerte#gebuehrProzent(int, int, Integer)}.
     */
    public int gebuehrProzent(Parzelle stadt, int grundwert) {
        return werte().gebuehrProzent(grundwert, gespeichert(stadt.id()),
                gebuehren.get(stadt.id()));
    }

    /** Was der Besitzer gesetzt hat - {@code null}, wenn nichts. */
    public Integer gesetzteGebuehr(Parzelle stadt) {
        return gebuehren.get(stadt.id());
    }

    /** Die Obergrenze, bis zu der der Besitzer auf der jetzigen Stufe setzen kann. */
    public int gebuehrObergrenze(Parzelle stadt, int grundwert) {
        return werte().gebuehrObergrenze(grundwert, gespeichert(stadt.id()));
    }

    /**
     * Ob eine hoehere Stufe dieser Stadt eine hoehere Obergrenze erlaubt - auf der
     * Hoechststufe, und wenn alle hoeheren Stufen dieselbe Grenze haben, nicht.
     */
    public boolean mehrMitAusbau(Parzelle stadt, int grundwert) {
        int hoechst = gebuehrObergrenze(stadt, grundwert);
        for (int s = stufe(stadt) + 1; s <= werte().stufen().size(); s++) {
            if (werte().gebuehrObergrenze(grundwert, s) > hoechst) {
                return true;
            }
        }
        return false;
    }

    /** Setzt die Gebuehr - erst die Ablage, dann der Zwischenspeicher. Wirft bei Stoerung. */
    void setzeGebuehr(long stadtId, int prozent) {
        ablage.setzeGebuehr(stadtId, prozent);
        gebuehren.put(stadtId, prozent);
    }

    /** Nach einem GEGLUECKTEN Zug: die neue Stufe merken. */
    void merke(long stadtId, int stufe) {
        stufen.put(stadtId, stufe);
    }

    /** Nach einem UNGEWISSEN Zug: aus der Ablage neu lesen. */
    void ladeNeu(long stadtId) {
        stufen.put(stadtId, ablage.stufe(stadtId));
    }

    /** Eine beendete Stadt vergessen - ihre Zeile geht per Fremdschluessel mit. */
    public void vergiss(long stadtId) {
        stufen.remove(stadtId);
        gebuehren.remove(stadtId);
    }
}
