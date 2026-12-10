"""Das öffentliche Auftragsbrett und die Profilteile Haus, Gestiftetes, Stiftertafel (Teil 5/6 P2).

Gegen die Probenbank: Welche Aufträge "offen" sind, steht im SQL (Zustand und Frist), und was
NIE auf der Seite stehen darf (Geber, Nehmer, Vermerk), steht in der Leseliste. Jede Zusage hat
ihre Gegenprobe: Eine Zeile, die nicht erscheinen darf, liegt jeweils mit in der Bank.
"""
from __future__ import annotations

import base64
import gzip
import html as htmllib
import re
import struct
from datetime import timedelta

import pytest

from spielerseite import auftragsbrett as A
from spielerseite import lesrechte
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.tests.hilfen import START, SPIELER_A, SPIELER_B, baue, hinweise, naiv, verknuepfe
from spielerseite.tests.probenbank import Probenbank
from spielerseite.tests.test_seiten import _zwei_spieler

GEBER = "33333333-cccc-4ccc-8ccc-333333333333"
NEHMER = "44444444-dddd-4ddd-8ddd-444444444444"
UUID = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")


# --- ein Muster wie Ladenware.alsText: Base64 über gzip über NBT ------------------------------

def _text(wert: str) -> bytes:
    roh = wert.encode("utf-8")
    return struct.pack(">H", len(roh)) + roh


def _gegenstand(kennung: str, *, besonders: bool = False, mit_namen: bool = True) -> bytes:
    """Ein Verbund wie Paper ihn schreibt: DataVersion, id, count (und components)."""
    rumpf = b"\x03" + _text("DataVersion") + struct.pack(">i", 4189)
    if besonders:
        # components mit einer Liste darin - der Leser muss sie überspringen können.
        rumpf += (b"\x0a" + _text("components") + b"\x09" + _text("minecraft:lore")
                  + b"\x08" + struct.pack(">i", 2) + _text("eins") + _text("zwei") + b"\x00")
    rumpf += b"\x08" + _text("id") + _text(kennung)
    rumpf += b"\x03" + _text("count") + struct.pack(">i", 1)
    rumpf += b"\x00"
    return b"\x0a" + (_text("") if mit_namen else b"") + rumpf


def muster(kennung: str, **art) -> str:
    return base64.b64encode(gzip.compress(_gegenstand(kennung, **art))).decode("ascii")


def test_muster_wird_gelesen_und_gegenprobe_kaputt_ist_ware():
    assert A.ware_aus_muster(muster("minecraft:oak_log")) == ("oak_log", False)
    assert A.ware_aus_muster(muster("minecraft:diamond_sword", besonders=True)) == (
        "diamond_sword", True)
    assert A.ware_aus_muster(muster("minecraft:stone", mit_namen=False)) == ("stone", False)
    # Gegenproben: kein Base64, kein gzip, abgeschnitten, eine Kennung mit Fremdzeichen,
    # zu lang, eine Packbombe - jedes Mal None und nie eine Ausnahme.
    assert A.ware_aus_muster("%%%") is None
    assert A.ware_aus_muster(base64.b64encode(b"kein gzip").decode()) is None
    halb = base64.b64encode(gzip.compress(_gegenstand("minecraft:stone"))[:20]).decode()
    assert A.ware_aus_muster(halb) is None
    assert A.ware_aus_muster(muster("minecraft:<script>")) is None
    assert A.ware_aus_muster("A" * (A.MUSTER_HOECHST + 4)) is None
    bombe = base64.b64encode(gzip.compress(b"\x0a" + b"\x00" * 1_000_000)).decode()
    assert len(bombe) <= A.MUSTER_HOECHST
    assert A.ware_aus_muster(bombe) is None
    assert A.ware_aus_muster(None) is None
    assert A.warenname("oak_log") == "Oak Log"


def test_grenze_des_musters_im_satz_ist_die_konstante():
    assert "LENGTH(muster) <= " + str(A.MUSTER_HOECHST) + " " in A.SQL_AUFTRAEGE


# --- die Seite ------------------------------------------------------------------------------

def _auftrag(nummer: int, **anders) -> dict:
    zeile = {"id": nummer, "art": "ware", "muster": muster("minecraft:oak_log"), "menge": 64,
             "geliefert": 10, "text": "", "belohnung": 640, "zustand": "offen",
             "eingestellt": naiv(START - timedelta(days=10 - nummer)),
             "frist": naiv(START + timedelta(days=3))}
    zeile.update(anders)
    return zeile


def _zeilen(seite: str) -> list[list[str]]:
    rumpf = "".join(re.findall(r"<tbody>(.*?)</tbody>", seite, re.S))
    return [[" ".join(htmllib.unescape(re.sub(r"<[^>]+>", " ", z)).split())
             for z in re.findall(r"<td[^>]*>(.*?)</td>", zeile, re.S)]
            for zeile in re.findall(r"<tr>(.*?)</tr>", rumpf, re.S)]


def _brett(*zeilen: dict, **einstellungen) -> str:
    bank = Probenbank()
    bank.lege("auftraege", *zeilen)
    antwort = baue(quelle=bank, **einstellungen).client.get("/auftragsbrett")
    assert antwort.status_code == 200
    return antwort.text


def test_nur_offene_vor_der_frist_aelteste_zuerst():
    seite = _brett(
        _auftrag(5, art="dienst", muster=None, menge=0, geliefert=0,
                 text="Baue mir eine Scheune", belohnung=2000),
        _auftrag(2),
        _auftrag(3, zustand="angenommen", text="Angenommen"),
        _auftrag(4, zustand="erledigt"),
        _auftrag(6, frist=naiv(START - timedelta(minutes=1)), text="Abgelaufen"),
        _auftrag(7, muster=muster("minecraft:iron_sword", besonders=True), menge=1,
                 geliefert=0, belohnung=50),
        _auftrag(8, muster="kaputt", menge=3, geliefert=0, belohnung=30))
    assert _zeilen(seite) == [
        ["2", "64 × Oak Log", "10 von 64 geliefert", "640 Mark", "13.03.2026, 15:30 Uhr"],
        ["5", "Dienst: Baue mir eine Scheune", "–", "2.000 Mark", "13.03.2026, 15:30 Uhr"],
        ["7", "1 × Iron Sword (besondere Ausführung)", "0 von 1 geliefert", "50 Mark",
         "13.03.2026, 15:30 Uhr"],
        ["8", "3 × Ware", "0 von 3 geliefert", "30 Mark", "13.03.2026, 15:30 Uhr"],
    ]
    assert "Angenommen" not in seite and "Abgelaufen" not in seite


def test_kein_geber_kein_nehmer_keine_kennung_auf_der_seite():
    bank = Probenbank()
    bank.lege("spielernamen", {"spieler": GEBER, "name": "Geberich"},
              {"spieler": NEHMER, "name": "Nehmerich"})
    bank.lege("auftraege", _auftrag(1), _auftrag(2, art="dienst", muster=None, menge=0,
                                                 geliefert=0, text="Hilfe beim Bau"))
    seite = baue(quelle=bank).client.get("/auftragsbrett").text
    assert "Hilfe beim Bau" in seite                       # die Seite zeigt wirklich etwas
    assert not UUID.search(seite)
    assert "Geberich" not in seite and "Nehmerich" not in seite
    # Die Leseliste kennt die Spalten gar nicht - auch nicht vermerk (Teamnotiz).
    spalten = set(lesrechte.lade()["auftraege"])
    assert not spalten & {"geber", "nehmer", "entschieden_von", "vermerk", "gebuehr", "rest"}
    assert not set(lesrechte.lade()["gedenken"]) & {"grund", "entschieden_von"}


def test_spielertext_wird_maskiert():
    seite = _brett(_auftrag(1, art="dienst", muster=None, menge=0, geliefert=0,
                            text="<script>alert(1)</script><b>fett"))
    assert "<script>alert" not in seite and "<b>fett" not in seite
    assert "&lt;script&gt;alert(1)&lt;/script&gt;" in seite


def test_leer_und_gekuerzt():
    assert "Gerade hängt kein offener Auftrag am Brett." in _brett()
    seite = _brett(_auftrag(1), _auftrag(2), _auftrag(3), listen_hoechstens=2)
    assert [z[0] for z in _zeilen(seite)] == ["1", "2"]
    assert "Gezeigt sind die ersten 2 Aufträge." in seite
    # Gegenprobe: genau so viele wie erlaubt ist nicht gekürzt.
    assert "Gezeigt sind" not in _brett(_auftrag(1), _auftrag(2), listen_hoechstens=2)


def test_grenze_im_limit_und_jetzt_ohne_zone():
    a = baue(listen_hoechstens=7)
    a.client.get("/auftragsbrett")
    [aufruf] = a.quelle.gefragt(A.SQL_AUFTRAEGE)
    assert aufruf[2]["grenze"] == aufruf[3] == 8
    assert aufruf[2]["jetzt"].tzinfo is None


def test_ohne_datenbank_ein_satz_statt_eines_fehlers():
    a = baue()
    a.quelle.spiel[A.SQL_AUFTRAEGE] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = a.client.get("/auftragsbrett")
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


def test_navigation_nennt_die_seite_und_sie_braucht_keine_sitzung():
    antwort = baue().client.get("/auftragsbrett")
    assert antwort.status_code == 200
    assert '<a href="/auftragsbrett" aria-current="page">Aufträge</a>' in antwort.text


# --- Profil: Haus, Gestiftetes, Stiftertafel -------------------------------------------------

def _profil(*, mitglied: bool, tafel: bool | None, stufe: str = "stifter",
            gestoert: tuple[str, ...] = (), **einstellungen) -> str:
    bank = _zwei_spieler()
    if tafel is None:
        bank._db.execute("DELETE FROM mitglied_einstellung WHERE spieler = ?", (SPIELER_A,))
    else:
        bank._db.execute("UPDATE mitglied_einstellung SET tafel = ? WHERE spieler = ?",
                        (tafel, SPIELER_A))
    if mitglied:
        bank.eigen.lege("mitglieder_spiegel", {"spieler": SPIELER_A, "stufe": stufe,
                                               "bis": naiv(START + timedelta(days=30))})
    if gestoert:
        # Ein fehlendes Leserecht oder eine fehlende Tabelle: Datenquelle meldet DatenFehler.
        echt = bank.frage

        def frage(sql, werte=None, *, grenze):
            if sql in gestoert:
                raise DatenFehler(SATZ_NICHT_ERREICHBAR, "SELECT command denied (Probe)")
            return echt(sql, werte, grenze=grenze)
        bank.frage = frage
    a = baue(quelle=bank, **einstellungen)
    verknuepfe(a, SPIELER_A)
    return a.client.get("/profil").text


def test_stiftertafel_nur_neben_einer_mitgliedschaft_und_nach_der_zustimmung():
    an = _profil(mitglied=True, tafel=True)
    assert "Stiftertafel in der Spendenhalle: dein Name steht darauf" in an
    aus = _profil(mitglied=True, tafel=False)
    assert "dein Name steht nicht darauf" in aus and "/mitglied tafel an" in aus
    # Keine Zeile heißt: nicht zugestimmt (ab Werk aus).
    assert "dein Name steht nicht darauf" in _profil(mitglied=True, tafel=None)
    # Gegenprobe: ohne Mitgliedschaft keine Zeile, auch wenn die Zustimmung da ist.
    assert "Stiftertafel" not in _profil(mitglied=False, tafel=True)


def test_stiftertafel_nur_mit_gelisteter_stufe_wie_im_spiel():
    """Pruefer 27: Auf die Tafel kommt nur, wer zugestimmt hat UND eine Stufe aus
    mitgliedschaft.stiftertafel-stufen traegt (Vorgabe [stifter]). Ein Foerderer liest den
    Satz aus dem Spiel (stiftertafel.ohne-stufe), nie "steht darauf" - und ohne Zustimmung
    raet ihm die Seite nicht zu /mitglied tafel an."""
    an = _profil(mitglied=True, tafel=True, stufe="foerderer")
    assert "steht darauf" not in an and "steht nicht darauf" not in an
    assert ("Stiftertafel in der Spendenhalle: deine Zustimmung ist gespeichert – auf der "
            "Tafel stehen aber nur: Stifter (zurücknehmen mit") in " ".join(an.split())
    assert "/mitglied tafel aus" in an and "/mitglied tafel an" not in an
    for aus in (_profil(mitglied=True, tafel=False, stufe="foerderer"),
                _profil(mitglied=True, tafel=None, stufe="foerderer")):
        assert "Stiftertafel in der Spendenhalle: auf der Tafel stehen nur: Stifter." in aus
        assert "steht darauf" not in aus and "/mitglied tafel an" not in aus
        assert "Zustimmung ist gespeichert" not in aus
    # Gegenprobe: Fuehrt die Einstellung die Foerderer, steht er darauf.
    mit = _profil(mitglied=True, tafel=True, stufe="foerderer",
                  stiftertafel_stufen=("foerderer", "stifter"))
    assert "Stiftertafel in der Spendenhalle: dein Name steht darauf" in mit
    # Leere Liste = niemand, auch kein Stifter.
    leer = _profil(mitglied=True, tafel=True, stiftertafel_stufen=())
    assert "steht darauf" not in leer
    assert "deine Zustimmung ist gespeichert – auf der Tafel steht gerade niemand" in leer


def test_tafelstufen_kommen_als_komma_liste_aus_der_umgebung(monkeypatch):
    from pydantic import ValidationError
    from spielerseite.einstellungen import Einstellungen
    monkeypatch.delenv("FMS_STIFTERTAFEL_STUFEN", raising=False)
    assert Einstellungen(_env_file=None).stiftertafel_stufen == ("stifter",)
    monkeypatch.setenv("FMS_STIFTERTAFEL_STUFEN", " foerderer ,,stifter,foerderer")
    assert Einstellungen(_env_file=None).stiftertafel_stufen == ("foerderer", "stifter")
    monkeypatch.setenv("FMS_STIFTERTAFEL_STUFEN", "")
    assert Einstellungen(_env_file=None).stiftertafel_stufen == ()
    monkeypatch.setenv("FMS_STIFTERTAFEL_STUFEN", "Stifter")
    with pytest.raises(ValidationError, match="FMS_STIFTERTAFEL_STUFEN"):
        Einstellungen(_env_file=None)


def test_neue_abschnitte_einzeln_abgefangen():
    """Pruefer 27: Fehlt das Leserecht fuer hausmiete, gedenken oder mitglied_einstellung,
    steht im Abschnitt "gerade nicht lesbar" - nie der Leer-Satz - und das uebrige Profil
    bleibt."""
    from spielerseite import profil as P
    leer_satz = {P.SQL_HAUS: "Kein gemietetes Haus",
                 P.SQL_GEDENKEN: "Noch keine Gedenktafel und keine Statue gestiftet"}
    hinweis = {P.SQL_HAUS: "Dein Haus ist gerade nicht lesbar",
               P.SQL_GEDENKEN: "Was du gestiftet hast, ist gerade nicht lesbar",
               P.SQL_STIFTERTAFEL: "Stiftertafel in der Spendenhalle: gerade nicht lesbar"}
    for sql in hinweis:
        seite = _profil(mitglied=True, tafel=True, gestoert=(sql,))
        assert SATZ_NICHT_ERREICHBAR not in seite, sql
        assert "<h2>Inseln</h2>" in seite and "<h2>Haus</h2>" in seite, sql
        assert hinweis[sql] in seite, sql
        for anderes, satz in hinweis.items():
            if anderes != sql:
                assert satz not in seite, (sql, anderes)
        if sql in leer_satz:
            assert leer_satz[sql] not in seite, sql
        if sql == P.SQL_STIFTERTAFEL:
            assert "steht darauf" not in seite and "steht nicht darauf" not in seite
        else:
            assert "Stiftertafel in der Spendenhalle: dein Name steht darauf" in seite, sql
    # Alle drei auf einmal: das Profil steht trotzdem.
    alle = _profil(mitglied=True, tafel=True, gestoert=tuple(hinweis))
    assert all(satz in alle for satz in hinweis.values())
    assert "<h2>Inseln</h2>" in alle and SATZ_NICHT_ERREICHBAR not in alle


def test_hausname_aus_den_einstellungen():
    seite = _profil(mitglied=False, tafel=None, hausnamen={"gerberhaus": "Haus am Gerbergraben"})
    assert "Haus am Gerbergraben" in seite and "Gerberhaus" not in seite
    assert "Gerberhaus" in _profil(mitglied=False, tafel=None)
