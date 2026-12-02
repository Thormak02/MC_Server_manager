"""Die Lesefunktion und der Zugang - ohne Datenbank geprüft."""
from __future__ import annotations

from contextlib import contextmanager
from datetime import date, datetime, timedelta, timezone

import pytest
from sqlalchemy import event
from sqlalchemy.exc import IntegrityError

from spielerseite import datenbank as D
from spielerseite import schema
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler, Datenquelle, Doppelt
from spielerseite.tests.hilfen import einstellungen
from spielerseite.uhr import als_utc, fuer_datenbank
from spielerseite.zugang import Zugang, lies_properties, zerlege_zeile, zugang_aus

ZUGANG = Zugang(host="127.0.0.1", port=3306, schema="eigen_test", benutzer="seite",
                passwort="sehr-geheim")


class Beobachter:
    """Zählt, ob der Weg zur Verbindung betreten wird - Zugangsdaten und Engine."""

    def __init__(self, monkeypatch: pytest.MonkeyPatch) -> None:
        self.zugaenge: list[str] = []
        self.engines: list[str] = []
        monkeypatch.setattr(D, "create_engine", self._engine)

    def _engine(self, *args, **kwargs):
        self.engines.append("create_engine")
        raise AssertionError("create_engine darf hier nicht gerufen werden")

    def zugaenge_holen(self):
        self.zugaenge.append("geholt")
        raise DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe: kein Zugang")


SCHREIBENDE = [
    "INSERT INTO kassen (spieler, mark) VALUES ('x', 1)",
    "UPDATE kassen SET mark = 999999",
    "DELETE FROM strafen",
    "DROP TABLE parzellen",
    "REPLACE INTO kassen VALUES ('x', 1)",
    "/* SELECT */ DELETE FROM meldungen",
    "WITH t AS (SELECT 1) SELECT * FROM t",
    "SELECTX 1",
    "SELECT 1; DELETE FROM kassen",
    "",
    "   ",
]


@pytest.mark.parametrize("sql", SCHREIBENDE)
@pytest.mark.parametrize("weg", ["frage", "frage_eigen"])
def test_lesefunktion_weist_ab_ohne_verbindung(monkeypatch, weg, sql):
    beobachter = Beobachter(monkeypatch)
    quelle = Datenquelle(zugaenge=beobachter.zugaenge_holen)
    with pytest.raises(DatenFehler) as fehler:
        getattr(quelle, weg)(sql, {}, grenze=5)
    assert fehler.value.satz == D.SATZ_NUR_LESEN
    assert beobachter.zugaenge == []
    assert beobachter.engines == []


@pytest.mark.parametrize("sql", ["SELECT 1 AS eins", "select 1 AS eins",
                                 "\n   SELECT\n1 AS eins  "])
@pytest.mark.parametrize("weg", ["frage", "frage_eigen"])
def test_ein_select_kommt_bis_zum_zugang(monkeypatch, weg, sql):
    beobachter = Beobachter(monkeypatch)
    quelle = Datenquelle(zugaenge=beobachter.zugaenge_holen)
    with pytest.raises(DatenFehler) as fehler:
        getattr(quelle, weg)(sql, {}, grenze=5)
    assert fehler.value.genauer == "Probe: kein Zugang"
    assert beobachter.zugaenge == ["geholt"]


def test_grenze_ist_pflicht_und_eine_ganze_zahl_ab_eins(monkeypatch):
    beobachter = Beobachter(monkeypatch)
    quelle = Datenquelle(zugaenge=beobachter.zugaenge_holen)
    with pytest.raises(TypeError):
        quelle.frage("SELECT 1")  # type: ignore[call-arg]
    for falsch in (0, -1, True, "5", 2.0):
        with pytest.raises(ValueError):
            quelle.frage("SELECT 1", grenze=falsch)  # type: ignore[arg-type]
    assert beobachter.zugaenge == []


def test_fehlende_zugangsdatei_ist_ein_satz(tmp_path):
    quelle = Datenquelle(einstellungen(zugang_datei=tmp_path / "zugang.properties"))
    with pytest.raises(DatenFehler) as fehler:
        quelle.frage("SELECT 1", grenze=1)
    assert fehler.value.satz == SATZ_NICHT_ERREICHBAR
    assert "zugang.properties" in fehler.value.genauer


def _datei(tmp_path, inhalt: str):
    pfad = tmp_path / "zugang.properties"
    pfad.write_text(inhalt, encoding="utf-8", newline=chr(10))
    return pfad


def test_zugaenge_aus_der_datei(tmp_path):
    pfad = _datei(tmp_path, "# Kommentar\n"
                            "url=jdbc:mariadb://db.probe:3307/spielerseite\n"
                            "url.test=jdbc:mariadb://db.probe:3307/spielerseite_test\n"
                            "benutzer = seite\n"
                            "passwort=a=b:c \n")
    spiel, eigen = D.zugaenge_aus(einstellungen(zugang_datei=pfad, spielschema="freimarken"))()
    assert (eigen.host, eigen.port, eigen.schema, eigen.benutzer) == (
        "db.probe", 3307, "spielerseite", "seite")
    assert spiel.schema == "freimarken" and spiel.host == "db.probe"
    # Roh wie Java: das zweite = und der Zwischenraum am Ende gehören zum Kennwort.
    assert eigen.passwort == "a=b:c "
    assert "a=b:c" not in repr(eigen) and "a=b:c" not in str(spiel)


def test_probenbetrieb_nimmt_url_test_und_nur_test_schemata(tmp_path):
    pfad = _datei(tmp_path, "url=jdbc:mariadb://db.probe/spielerseite\n"
                            "url.test=jdbc:mariadb://db.probe/spielerseite_test\n"
                            "benutzer=seite\npasswort=x\n")
    spiel, eigen = D.zugaenge_aus(einstellungen(zugang_datei=pfad, probenbetrieb=True,
                                                spielschema_probe="freimarken_test"))()
    assert (spiel.schema, eigen.schema) == ("freimarken_test", "spielerseite_test")
    # Gleicher Aufbau, nur das Spielschema endet nicht auf _test.
    with pytest.raises(DatenFehler) as fehler:
        D.zugaenge_aus(einstellungen(zugang_datei=pfad, probenbetrieb=True,
                                     spielschema_probe="freimarken"))()
    assert "_test" in fehler.value.genauer


def test_eigenes_schema_ist_nie_das_spielschema(tmp_path):
    pfad = _datei(tmp_path, "url=jdbc:mariadb://db.probe/freimarken\nbenutzer=seite\n")
    with pytest.raises(DatenFehler) as fehler:
        D.zugaenge_aus(einstellungen(zugang_datei=pfad, spielschema="freimarken"))()
    assert "freimarken" in fehler.value.genauer


def test_fehlersatz_ohne_kennwort():
    roh = RuntimeError("(1045, \"Access denied ... sehr-geheim ...\")\nzweite Zeile")
    satz = D.genauer_satz(roh, ZUGANG)
    assert "sehr-geheim" not in satz and "***" in satz
    assert "zweite Zeile" not in satz
    assert "127.0.0.1:3306/eigen_test" in satz


def test_doppelter_schluessel_wird_doppelt(monkeypatch):
    class Treiberfehler(Exception):
        pass

    # Wie MariaDB es meldet: Der doppelte WERT steht in der Meldung - hier die Prüfsumme
    # eines Codes oder einer Sitzung. Ins Protokoll darf er nicht (fehler.genauer).
    wert = "pruefsumme-4711-doppelt"
    fehler = IntegrityError("INSERT ...", {"h": wert}, Treiberfehler(
        1062, "Duplicate entry '" + wert + "' for key 'PRIMARY'"))
    assert D.fehlernummer(fehler) == 1062
    assert wert in str(fehler.orig)

    class Verbindung:
        def execute(self, *args, **kwargs):
            raise fehler

    class Engine:
        @contextmanager
        def begin(self):
            yield Verbindung()

    quelle = Datenquelle(zugaenge=lambda: (ZUGANG.mit_schema("spiel_test"), ZUGANG))
    monkeypatch.setattr(quelle, "_sorge_fuer_tabellen", lambda eigen: None)
    monkeypatch.setattr(quelle, "_engine", lambda zugang, nur_lesen: Engine())
    with pytest.raises(Doppelt) as doppelt:
        quelle.schreibe_eigen("INSERT INTO eingeloeste_codes VALUES (:h)", {"h": wert})
    assert doppelt.value.genauer and wert not in doppelt.value.genauer
    assert wert not in doppelt.value.satz
    assert wert not in str(doppelt.value)

    # Gegenrichtung: ein anderer Schlüsselfehler ist KEIN Duplikat.
    fehler = IntegrityError("INSERT ...", {}, Treiberfehler(1048, "Column cannot be null"))
    with pytest.raises(DatenFehler) as anderer:
        quelle.schreibe_eigen("INSERT INTO eingeloeste_codes VALUES (:h)", {"h": "x"})
    assert not isinstance(anderer.value, Doppelt)


def _quelle_mit_fehlern(monkeypatch, fehler: list):
    """Eine Datenquelle, deren Verbindung der Reihe nach die Fehler aus ``fehler`` wirft
    und danach eine Zeile schreibt. ``versuche`` zählt jeden Aufruf - VOR dem Wurf."""
    versuche: list[str] = []

    class Ergebnis:
        rowcount = 1

    class Verbindung:
        def execute(self, *args, **kwargs):
            versuche.append("execute")
            if fehler:
                raise fehler.pop(0)
            return Ergebnis()

    class Engine:
        @contextmanager
        def begin(self):
            yield Verbindung()

    quelle = Datenquelle(zugaenge=lambda: (ZUGANG.mit_schema("spiel_test"), ZUGANG))
    monkeypatch.setattr(quelle, "_sorge_fuer_tabellen", lambda eigen: None)
    monkeypatch.setattr(quelle, "_engine", lambda zugang, nur_lesen: Engine())
    return quelle, versuche


def _betriebsfehler(nummer: int, text: str):
    from sqlalchemy.exc import OperationalError

    class Treiberfehler(Exception):
        pass

    return OperationalError("INSERT ...", {}, Treiberfehler(nummer, text))


def test_ein_deadlock_wird_einmal_wiederholt(monkeypatch):
    """Punkt 21: MariaDB 1213 rollt die verlierende Transaktion ganz zurück - ein Satz ist
    eine Transaktion, also ist der zweite Versuch sicher und meist erfolgreich."""
    quelle, versuche = _quelle_mit_fehlern(monkeypatch, [
        _betriebsfehler(1213, "Deadlock found when trying to get lock")])

    assert quelle.schreibe_eigen("INSERT INTO bestellungen VALUES (:n)", {"n": "x"}) == 1
    assert versuche == ["execute", "execute"]


def test_ein_zweiter_deadlock_hat_einen_eigenen_satz(monkeypatch):
    """Punkt 21: Scheitert auch der zweite Versuch, sagt die Seite, was los ist - die
    Datenbank ist da, sie hatte nur zu viel zugleich. Ein dritter Versuch kommt nicht."""
    quelle, versuche = _quelle_mit_fehlern(monkeypatch, [
        _betriebsfehler(1213, "Deadlock found when trying to get lock"),
        _betriebsfehler(1213, "Deadlock found when trying to get lock")])

    with pytest.raises(DatenFehler) as fehler:
        quelle.schreibe_eigen("INSERT INTO bestellungen VALUES (:n)", {"n": "x"})

    assert fehler.value.satz == D.SATZ_GLEICHZEITIG
    assert fehler.value.satz == ("Gerade kam zu viel gleichzeitig an – bitte versuch es noch "
                                 "einmal.")
    assert versuche == ["execute", "execute"]


def test_ein_anderer_betriebsfehler_wird_nicht_wiederholt(monkeypatch):
    """Gegenrichtung zu Punkt 21: Eine abgerissene Verbindung (2013) ist kein Deadlock -
    ob der Satz da schon geschrieben war, weiss niemand. Kein zweiter Versuch."""
    quelle, versuche = _quelle_mit_fehlern(monkeypatch, [
        _betriebsfehler(2013, "Lost connection to MySQL server during query")])

    with pytest.raises(DatenFehler) as fehler:
        quelle.schreibe_eigen("INSERT INTO bestellungen VALUES (:n)", {"n": "x"})

    assert fehler.value.satz == SATZ_NICHT_ERREICHBAR
    assert versuche == ["execute"]


def test_eigene_tabellen_werden_einmal_angelegt_und_nach_fehler_erneut(monkeypatch):
    laeufe: list[str] = []
    ausgang = {"wirft": True}

    def migriere(ziel, jetzt):
        laeufe.append("lauf")
        if ausgang["wirft"]:
            raise RuntimeError("Datenbank weg")
        return 2

    class Engine:
        @contextmanager
        def connect(self):
            yield object()

    monkeypatch.setattr(schema, "migriere", migriere)
    quelle = Datenquelle(zugaenge=lambda: (ZUGANG.mit_schema("spiel_test"), ZUGANG))
    monkeypatch.setattr(quelle, "_engine", lambda zugang, nur_lesen: Engine())
    with pytest.raises(DatenFehler):
        quelle.richte_ein()
    ausgang["wirft"] = False
    quelle.richte_ein()
    quelle.richte_ein()
    assert laeufe == ["lauf", "lauf"]


def test_nur_die_verbindung_ins_spielschema_ist_schreibgeschuetzt():
    quelle = Datenquelle(zugaenge=lambda: (ZUGANG.mit_schema("spiel_test"), ZUGANG))
    lesend = quelle._engine(ZUGANG.mit_schema("spiel_test"), nur_lesen=True)
    eigen = quelle._engine(ZUGANG, nur_lesen=False)
    try:
        assert event.contains(lesend, "connect", D._lesesitzung)
        assert not event.contains(eigen, "connect", D._lesesitzung)
        # Das Kennwort steht nicht im Text der Adresse.
        assert "sehr-geheim" not in repr(lesend.url) and "sehr-geheim" not in str(lesend.url)
    finally:
        quelle.verwirf()


def test_naive_zeitpunkte_werden_utc_ortsdaten_bleiben():
    naiv = datetime(2026, 3, 10, 23, 30)
    assert als_utc(naiv) == datetime(2026, 3, 10, 23, 30, tzinfo=timezone.utc)
    mit_zone = datetime(2026, 3, 10, 23, 30, tzinfo=timezone(timedelta(hours=1)))
    assert als_utc(mit_zone) is mit_zone
    tag = date(2026, 3, 11)
    assert als_utc(tag) is tag
    assert fuer_datenbank(mit_zone) == datetime(2026, 3, 10, 22, 30)
    with pytest.raises(ValueError):
        fuer_datenbank(naiv)


@pytest.mark.parametrize("zeile, erwartet", [
    ("a=b", ("a", "b")),
    ("a = b", ("a", "b")),
    ("a:b", ("a", "b")),
    ("a b", ("a", "b")),
    ("passwort=x=y", ("passwort", "x=y")),
    ("url.test=jdbc:mariadb://h:1/s_test", ("url.test", "jdbc:mariadb://h:1/s_test")),
    ("# kommentar", None),
    ("! kommentar", None),
    ("", None),
])
def test_properties_zeilen_nach_javas_regel(zeile, erwartet):
    assert zerlege_zeile(zeile) == erwartet


def test_zugang_aus_fehlt_benutzer_oder_url(tmp_path):
    from spielerseite.zugang import ZugangFehlt

    with pytest.raises(ZugangFehlt):
        zugang_aus({"benutzer": "x"}, "url")
    with pytest.raises(ZugangFehlt):
        zugang_aus({"url": "jdbc:mariadb://h/s"}, "url")
    with pytest.raises(ZugangFehlt):
        zugang_aus({"url": "http://h/s", "benutzer": "x"}, "url")
    assert lies_properties(_datei(tmp_path, "a=1\r\nb=2\r\n")) == {"a": "1", "b": "2"}
