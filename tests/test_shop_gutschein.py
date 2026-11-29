"""Der Gutscheincode: Ableitung, Normalform, Hash - und das gemeinsame Probenbeispiel.

DAS BEISPIEL STEHT WOERTLICH IM VERTRAG (Abschnitt 10) und ebenso in den Proben des
Plugins. Rechnen beide Seiten denselben Hash, passt der Code aus der Mail zu dem, was
/gutschein sucht. Die Erwartung steht hier als Zahl und kommt nicht aus dem Dienst.
"""
from __future__ import annotations

import pytest

BEISPIEL_HASH = "7cf629bb82226bfb6356859edb341b8f36a74d8997c4fe385dbef6dc85c5c4bb"
ZWEITES_HASH = "126082509f913e5891bce20838ad9d6d63f254ed236684f2a8df02e8a932eb5f"


@pytest.mark.parametrize("eingabe", ["ABCD-EFGH-JKLM-NPQR", "abcd efgh jklm npqr",
                                     "ABCDEFGHJKLMNPQR", " abcd-efgh jklm-npqr "])
def test_das_gemeinsame_beispiel(eingabe):
    from app.services import shop_service as s

    assert s.normalisiere_code(eingabe) == "ABCDEFGHJKLMNPQR"
    assert s.code_hash(eingabe) == BEISPIEL_HASH


def test_das_zweite_beispiel():
    from app.services import shop_service as s

    assert s.code_hash("23456789WXYZ2345") == ZWEITES_HASH


def test_die_anzeigeform_sind_vier_vierergruppen():
    from app.services import shop_service as s

    assert s.anzeigeform("abcdefghjklmnpqr") == "ABCD-EFGH-JKLM-NPQR"


@pytest.mark.parametrize("falsch", ["ABCDEFGHJKLMNPQ", "ABCDEFGHJKLMNPQRS",
                                    "ABCDEFGHJKLMNPQ0", "ABCDEFGHJKLMNPQI"])
def test_ein_falscher_code_hat_keinen_hash(falsch):
    from app.services import shop_service as s

    with pytest.raises(s.ShopFehler):
        s.code_hash(falsch)


def test_die_ableitung_ist_fest_und_haengt_an_nummer_und_geheimnis():
    from app.services import shop_service as s

    geheimnis = bytes(range(32))
    code = s.leite_code_ab(geheimnis, "FM-ABCDEFGH")

    assert code == s.leite_code_ab(geheimnis, "FM-ABCDEFGH"), "jederzeit neu ableitbar"
    assert len(code) == 16 and all(z in s.ALPHABET for z in code)
    assert s.leite_code_ab(geheimnis, "FM-ABCDEFGJ") != code
    assert s.leite_code_ab(bytes(32), "FM-ABCDEFGH") != code, "ohne Geheimnis kein Code"


def test_die_ableitung_nutzt_das_ganze_alphabet():
    """5 Bit je Zeichen: Ueber viele Nummern kommt jedes der 32 Zeichen vor."""
    from app.services import shop_service as s

    gesehen: set[str] = set()
    for i in range(200):
        nummer = "FM-" + "".join(s.ALPHABET[(i >> k) % 32] for k in (0, 1, 2, 3, 4, 5, 6, 7))
        gesehen.update(s.leite_code_ab(b"probe" * 7, nummer))
    assert gesehen == set(s.ALPHABET)


def test_keine_bestellnummer_kein_code():
    from app.services import shop_service as s

    with pytest.raises(s.ShopFehler):
        s.leite_code_ab(b"x" * 32, "FM-ABC")


def test_das_geheimnis_liegt_per_dpapi_und_bleibt_dasselbe(client):
    from app.db.session import SessionLocal
    from app.models.app_setting import AppSetting
    from app.services import shop_service as s

    with SessionLocal() as db:
        erstes = s.gutschein_geheimnis(db)
        zweites = s.gutschein_geheimnis(db)
        roh = db.query(AppSetting).filter_by(key=s.EINSTELLUNG_GEHEIMNIS).one().value

    assert erstes == zweites and len(erstes) == 32
    assert roh.startswith("dpapi:v1:") and erstes.hex() not in roh


def test_ein_unlesbares_geheimnis_wird_nicht_still_ersetzt(client):
    """Ein neues Geheimnis ergaebe Codes, deren Hash beim Plugin nicht steht."""
    from app.db.session import SessionLocal
    from app.models.app_setting import AppSetting
    from app.services import shop_service as s

    with SessionLocal() as db:
        db.add(AppSetting(key=s.EINSTELLUNG_GEHEIMNIS, value="dpapi:v1:AAAA"))
        db.commit()
        with pytest.raises(s.ShopFehler):
            s.gutschein_geheimnis(db)
        assert db.query(AppSetting).filter_by(
            key=s.EINSTELLUNG_GEHEIMNIS).one().value == "dpapi:v1:AAAA"
