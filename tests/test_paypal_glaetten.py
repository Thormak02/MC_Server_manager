"""PayPal-Link: haeufige Schreibweisen derselben Adresse werden beim Speichern zur
erlaubten Form [22.12.2026] - fremde Rechner und Pfade bleiben abgewiesen."""
from __future__ import annotations

import pytest

from app.services import shop_service

GRUND = {"kaffee_min": "1", "kaffee_max": "100", "max_offene": "3"}


@pytest.mark.parametrize("getippt", [
    "https://www.paypal.me/ProbeKasse",
    "http://paypal.me/ProbeKasse",
    "www.paypal.me/ProbeKasse",
    "paypal.me/ProbeKasse/",
    "HTTPS://WWW.PAYPAL.ME/ProbeKasse",
])
def test_schreibweisen_werden_zur_erlaubten_form(getippt):
    werte = shop_service.pruefe_shop_einstellungen(dict(GRUND, paypal_link=getippt))
    assert "https://paypal.me/ProbeKasse" in werte.values()


@pytest.mark.parametrize("getippt", [
    "https://paypal.me.boese.probe/ProbeKasse",
    "https://paypal.me/ProbeKasse/5EUR",
    "https://paypal.me/Probe-Kasse",
    "https://boese.probe/paypal.me/ProbeKasse",
])
def test_fremdes_bleibt_abgewiesen(getippt):
    with pytest.raises(shop_service.ShopFehler, match="PayPal-Link"):
        shop_service.pruefe_shop_einstellungen(dict(GRUND, paypal_link=getippt))


def test_erlaubte_formen_bleiben_wie_sie_sind():
    for link in ("https://paypal.me/ProbeKasse", "https://www.paypal.com/paypalme/ProbeKasse"):
        assert shop_service._paypal_glaetten(link) == link
