"""44m-n: Loeschweg fuer bezahlte Belege (3a) im Manager - und der Gleichlauf der Regel mit
der Spielerseite (eine Frist, zwei Schreiber)."""
from __future__ import annotations

from datetime import datetime, timedelta, timezone

import pytest

import shop_attrappe as sa

JETZT = datetime(2037, 3, 1, 12, 0, tzinfo=timezone.utc)
ALT = datetime(2026, 6, 1, tzinfo=timezone.utc)


def _lege(db, nummer, **anders):
    from app.models.shop_bestellung import ShopBestellung
    werte = dict(nummer=nummer, spieler=sa.KAEUFER, empfaenger=sa.BESCHENKT,
                 empfaenger_name="Bertha", artikel="gold_5", art="goldmark",
                 name="Artikel gold_5", inhalt="Inhalt", preis_cent=500, goldmark=25,
                 mail=sa.mailadresse("kaeufer"), fassung="2026-12-01", bezahlt_am=ALT,
                 freigeschaltet_am=ALT, fertigmail_am=ALT, letzter_fehler="Mail gescheitert",
                 hinweis="Vorgezogen")
    werte.update(anders)
    db.add(ShopBestellung(**werte))
    db.commit()


@pytest.fixture
def jetzt(monkeypatch):
    from app.services import shop_takt_service as T
    monkeypatch.setattr(T, "_jetzt", lambda: JETZT)
    return JETZT


def test_44m_n_regel_gleich_in_manager_und_seite():
    from app.services import shop_service
    from spielerseite import shop as S
    from spielerseite.einstellungen import Einstellungen
    for wann in (datetime(2037, 1, 1, tzinfo=timezone.utc), JETZT,
                 datetime(2036, 12, 31, 23, 59, tzinfo=timezone.utc)):
        for jahre in (1, 8, 10):
            assert shop_service.belege_grenze(wann, jahre) == S.belege_grenze(wann, jahre)
    # bezahlt 2026 -> frei ab 2037; der 31.12. (UTC) wartet ein Jahr laenger.
    grenze = shop_service.belege_grenze(datetime(2037, 1, 1, tzinfo=timezone.utc), 10)
    assert ALT < grenze
    assert not datetime(2026, 12, 31, 5, tzinfo=timezone.utc) < grenze
    # Noch 2036: frei sind nur Zahlungen bis 2025 (ohne deren 31.12.).
    assert shop_service.belege_grenze(datetime(2036, 12, 31, tzinfo=timezone.utc), 10) \
        == datetime(2025, 12, 31, tzinfo=timezone.utc)
    # Ab Werk dieselbe Zahl auf beiden Seiten.
    assert shop_service.frist_belege_jahre() == 10
    assert Einstellungen.model_fields["belege_aufbewahren_jahre"].default == 10


def test_44m_n_manager_leert_nur_alte_fertige_belege(client, jetzt):
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.models.shop_erklaerung import ShopErklaerung
    from app.services import shop_takt_service as T

    with SessionLocal() as db:
        _lege(db, "FM-ALT")
        _lege(db, "FM-JUNG", bezahlt_am=datetime(2027, 1, 2, tzinfo=timezone.utc))
        # Der Takt arbeitet noch daran (Fertigmail fehlt) - bleibt, bis er fertig ist.
        _lege(db, "FM-OFFEN", fertigmail_am=None)
        # Eine Mitgliedschaft, deren Ende noch keine 31 Tage her ist.
        _lege(db, "FM-MITGLIED", art="mitgliedschaft", mitglied_bis=JETZT - timedelta(days=10))
        _lege(db, "FM-NIE", bezahlt_am=None, freigeschaltet_am=None, fertigmail_am=None)
        db.add(ShopErklaerung(nummer="FM-ALT", art="widerruf", weise="seite", grund="Grund",
                              name="Anna", mail=sa.mailadresse("anna"),
                              eingegangen_am=ALT + timedelta(days=1)))
        db.commit()
        assert T._gibt_aufzuraeumen(db)
        assert T._leere_alte_belege(db) == 1
        # Ein zweiter Lauf trifft nichts mehr.
        assert T._leere_alte_belege(db) == 0
        assert not T._gibt_aufzuraeumen(db)

    with SessionLocal() as db:
        alt = db.get(ShopBestellung, "FM-ALT")
        assert (alt.spieler, alt.empfaenger, alt.empfaenger_name, alt.mail,
                alt.letzter_fehler, alt.hinweis) == ("", "", "", "", "", "")
        assert (alt.preis_cent, alt.artikel, alt.fassung) == (500, "gold_5", "2026-12-01")
        assert alt.bezahlt_am is not None and alt.freigeschaltet_am is not None
        for nummer in ("FM-JUNG", "FM-OFFEN", "FM-MITGLIED", "FM-NIE"):
            beleg = db.get(ShopBestellung, nummer)
            assert beleg.spieler == sa.KAEUFER and beleg.mail
        erkl = db.get(ShopErklaerung, ("FM-ALT", "widerruf"))
        assert (erkl.name, erkl.mail, erkl.grund) == ("", "", "")


def test_44m_n_null_jahre_heisst_aus(client, jetzt, monkeypatch):
    from app.db.session import SessionLocal
    from app.services import shop_service
    from app.services import shop_takt_service as T

    monkeypatch.setattr(shop_service, "frist_belege_jahre", lambda: 0)
    with SessionLocal() as db:
        _lege(db, "FM-ALT")
        assert not T._gibt_aufzuraeumen(db)
        assert T._leere_alte_belege(db) == 0


def test_44m_n_takt_aus_leert_und_liest_nicht_neu_ein(client, jetzt, monkeypatch):
    """Bei ausgeschaltetem Takt leert das Aufraeumen trotzdem, und die Zeile der Seite holt
    den Beleg nicht zurueck: Die Nummer bleibt, ``_lies_neue`` uebergeht sie."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_takt_service as T

    engine = sa.baue_seite(monkeypatch)
    sa.lege_bestellung(engine, "FM-ALT")
    with SessionLocal() as db:
        _lege(db, "FM-ALT")
    bericht = T.takt()
    assert bericht["an"] is False and bericht["fehler"] == []
    with SessionLocal() as db:
        assert db.get(ShopBestellung, "FM-ALT").spieler == ""
        # Die Seite fuehrt die Bestellung noch (ohne Bestellstand): kein neues Einlesen.
        T._lies_neue(db, {}, {"eingelesen": 0, "fehler": []})
    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, "FM-ALT")
        assert (beleg.spieler, beleg.mail) == ("", "")


def test_44m_n_mitgliedszeilen_verlieren_die_person(client, jetzt, monkeypatch, tmp_path):
    """Nacharbeit: Die Zeilen der Mitgliederliste (freimarken_mitgliedschaften) haengen ueber
    zahlung_beleg am Beleg. Nach dem Leeren verlieren sie Kennung, Name und Anleger; eine
    Zeile, die eine Kette noch laufen laesst, wartet, bis sie 31 Tage zu Ende ist."""
    from app.db.session import SessionLocal
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft as M
    from app.models.server import Server
    from app.services import freimarken_mitglied_service as fms
    from app.services import shop_takt_service as T

    with SessionLocal() as db:
        server = Server(name="stadt", slug="stadt", server_type="paper", mc_version="26.3",
                        base_path=str(tmp_path), port=25901, status="stopped",
                        start_mode="command", start_command="java -jar server.jar",
                        freimarken_enabled=True)
        db.add(server)
        db.commit()
        db.refresh(server)
        sid = server.id
        _lege(db, "FM-MALT", art="mitgliedschaft", mitglied_bis=JETZT - timedelta(days=60))
        _lege(db, "FM-MJUNG", art="mitgliedschaft", mitglied_bis=JETZT - timedelta(days=60),
              bezahlt_am=datetime(2027, 1, 2, tzinfo=timezone.utc))

        def zeile(beleg, bis):
            eintrag = M(server_id=sid, spieler_kennung=sa.BESCHENKT, spieler_name="Bertha",
                        zuschlag_name="parzellen", zuschlag_zahl=3, seit=ALT, bis=bis,
                        zahlung_herkunft=T.HERKUNFT, zahlung_beleg=beleg,
                        grund="Shop-Bestellung " + beleg)
            db.add(eintrag)
            db.commit()
            return eintrag.id

        fertig = zeile("FM-MALT", JETZT - timedelta(days=60))
        kette = zeile("FM-MALT", JETZT + timedelta(days=5))
        jung = zeile("FM-MJUNG", JETZT - timedelta(days=60))
        # Beleg FM-MALT und seine beendete Zeile.
        assert T._leere_alte_belege(db) == 2
        assert T._leere_alte_belege(db) == 0
        assert not T._gibt_aufzuraeumen(db)

    with SessionLocal() as db:
        z = db.get(M, fertig)
        assert (z.spieler_kennung, z.spieler_name, z.angelegt_von_user_id) == ("", "", None)
        assert (z.zahlung_beleg, z.zuschlag_name, z.zuschlag_zahl) == ("FM-MALT", "parzellen", 3)
        assert z.bis is not None
        for offen in (kette, jung):
            assert db.get(M, offen).spieler_kennung == sa.BESCHENKT
            assert db.get(M, offen).spieler_name == "Bertha"
        # Beenden nimmt eine geleerte Zeile nicht - ihr Ende bleibt.
        vorher = db.get(M, fertig).bis
        with pytest.raises(fms.MitgliedFehler):
            fms.beende(db, server_id=sid, eintrag_id=fertig)
        db.rollback()
        assert db.get(M, fertig).bis == vorher

    # 40 Tage spaeter ist auch die Kettenzeile 31 Tage zu Ende - auch ohne neuen Beleg.
    monkeypatch.setattr(T, "_jetzt", lambda: JETZT + timedelta(days=40))
    with SessionLocal() as db:
        assert T._gibt_aufzuraeumen(db)
        assert T._leere_alte_belege(db) == 1
        assert db.get(M, kette).spieler_kennung == ""
        assert db.get(M, jung).spieler_kennung == sa.BESCHENKT
