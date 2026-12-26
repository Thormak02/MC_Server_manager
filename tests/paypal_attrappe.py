"""PayPal als Attrappe: Orders v2 mit Zustand, an der EINEN Stelle eingesetzt, die nach aussen
spricht (``paypal_service._senden``).

Feldnamen, Status und Fehlerantworten nach PayPals eigener Beschreibung
(github.com/paypal/paypal-rest-api-specifications, checkout_orders_v2.json) und dem dortigen
Fehlerverzeichnis - nicht nach dem, was der Dienst erwartet. Jeder Aufruf steht VOR seiner
Wirkung in ``rufe``.
"""
from __future__ import annotations

import base64
import json

BASIS = "https://api-m.paypal.com"
CLIENT = "Ab-Probe_Client0123456789"
GEHEIMNIS = "Ez-Probe_Geheimnis0123456789"


class PayPal:
    def __init__(self, monkeypatch):
        from app.services import paypal_service

        self.rufe: list[dict] = []
        self.orders: dict[str, dict] = {}
        self.schluessel: dict[str, str] = {}
        self.token = self.gezaehlt = 0
        self.gueltig = ""
        # Fehler je Aufrufart: Liste aus Ausnahme oder (Status, Rumpf); "nach" wirkt nach der Tat.
        self.vorher: dict[str, list] = {}
        self.nachher: dict[str, list] = {}
        self.einzug_status = "COMPLETED"
        self.einzug_grund = ""
        self.knapp = False
        monkeypatch.setattr(paypal_service, "_senden", self.senden)

    # --- was der Kaeufer bei PayPal tut ---
    def bestaetige(self, kennung: str | None = None) -> str:
        kennung = kennung or list(self.orders)[-1]
        self.orders[kennung]["status"] = "APPROVED"
        return kennung

    def einzuege(self) -> list[dict]:
        return [c for o in self.orders.values()
                for c in (o["purchase_units"][0].get("payments") or {}).get("captures") or []]

    def arten(self) -> list[str]:
        return [r["art"] for r in self.rufe]

    # --- HTTP ---
    @staticmethod
    def fehler(status: int, issue: str, name: str = "UNPROCESSABLE_ENTITY") -> tuple[int, bytes]:
        return status, json.dumps({"name": name, "details": [{"issue": issue, "description": "x"}],
                                   "message": "x", "debug_id": "f63fbc340a6ce"}).encode()

    def senden(self, methode, url, kopf, rumpf):
        assert url.startswith(BASIS + "/"), url
        pfad = url[len(BASIS):]
        art = ("token" if pfad == "/v1/oauth2/token" else "einzug" if pfad.endswith("/capture")
               else "anlegen" if methode == "POST" else "lesen")
        self.rufe.append({"art": art, "pfad": pfad, "kopf": dict(kopf),
                          "rumpf": None if rumpf is None else rumpf.decode()})
        self._stoerung(self.vorher, art)
        gestoert = self._antwort_statt(self.vorher, art)
        if gestoert is not None:
            return gestoert
        antwort = getattr(self, "_" + art)(pfad, kopf, rumpf)
        self._stoerung(self.nachher, art)
        return antwort

    @staticmethod
    def _stoerung(liste, art):
        if liste.get(art) and isinstance(liste[art][0], BaseException):
            raise liste[art].pop(0)

    @staticmethod
    def _antwort_statt(liste, art):
        return liste[art].pop(0) if liste.get(art) else None

    def _token(self, _pfad, kopf, rumpf):
        paar = base64.b64encode((CLIENT + ":" + GEHEIMNIS).encode()).decode()
        if kopf["Authorization"] != "Basic " + paar or rumpf != b"grant_type=client_credentials":
            return 401, b'{"error":"invalid_client","error_description":"x"}'
        self.token += 1
        self.gueltig = "zugang-" + str(self.token)
        return 200, json.dumps({"access_token": self.gueltig, "token_type": "Bearer",
                                "expires_in": 31668}).encode()

    def _darf(self, kopf):
        return kopf.get("Authorization") == "Bearer " + self.gueltig and self.gueltig

    def _anlegen(self, _pfad, kopf, rumpf):
        if not self._darf(kopf):
            return self.fehler(401, "INVALID_TOKEN", "AUTHENTICATION_FAILURE")
        schluessel = kopf.get("PayPal-Request-Id", "")
        if schluessel and schluessel in self.schluessel:
            kennung = self.schluessel[schluessel]
        else:
            anfrage = json.loads(rumpf)
            assert anfrage["intent"] == "CAPTURE" and len(anfrage["purchase_units"]) == 1
            self.gezaehlt += 1
            kennung = "5O190127TN" + str(self.gezaehlt).zfill(7)
            self.orders[kennung] = {
                "id": kennung, "intent": "CAPTURE", "anfrage": anfrage,
                "status": ("PAYER_ACTION_REQUIRED" if "payment_source" in anfrage else "CREATED"),
                "purchase_units": [{"reference_id": "default", **anfrage["purchase_units"][0]}]}
            if schluessel:
                self.schluessel[schluessel] = kennung
        rel = "payer-action" if "payment_source" in self.orders[kennung]["anfrage"] else "approve"
        return 200, json.dumps({**self._zeige(kennung), "links": [
            {"href": BASIS + "/v2/checkout/orders/" + kennung, "rel": "self", "method": "GET"},
            {"href": "https://www.paypal.com/checkoutnow?token=" + kennung, "rel": rel,
             "method": "GET"}]}).encode()

    def _zeige(self, kennung):
        order = {k: v for k, v in self.orders[kennung].items() if k != "anfrage"}
        # Daten des Zahlers liefert PayPal mit - der Manager darf sie nirgends ablegen.
        return {**order, "payer": {"name": {"given_name": "John", "surname": "Zahlerprobe"},
                                   "email_address": "zahler" + chr(64) + "beispiel.invalid",
                                   "payer_id": "QYR5Z8XDVJNXQ"}}

    def _lesen(self, pfad, kopf, _rumpf):
        if not self._darf(kopf):
            return self.fehler(401, "INVALID_TOKEN", "AUTHENTICATION_FAILURE")
        kennung = pfad.rsplit("/", 1)[1]
        if kennung not in self.orders:
            return 404, b'{"name":"RESOURCE_NOT_FOUND","debug_id":"b1d1f06c7246c","message":"x"}'
        return 200, json.dumps(self._zeige(kennung)).encode()

    def _einzug(self, pfad, kopf, _rumpf):
        if not self._darf(kopf):
            return self.fehler(401, "INVALID_TOKEN", "AUTHENTICATION_FAILURE")
        kennung = pfad.split("/")[-2]
        order = self.orders[kennung]
        if order["status"] == "COMPLETED":
            return self.fehler(422, "ORDER_ALREADY_CAPTURED")
        if order["status"] != "APPROVED":
            return self.fehler(422, "ORDER_NOT_APPROVED")
        einheit = order["purchase_units"][0]
        rechnung = einheit.get("invoice_id")
        if rechnung and any(c.get("invoice_id") == rechnung and c["status"] in (
                "COMPLETED", "PENDING") for c in self.einzuege()):
            return self.fehler(422, "DUPLICATE_INVOICE_ID")
        einzug = {"id": "3C679366HH" + str(len(self.einzuege())).zfill(7),
                  "status": self.einzug_status, "amount": dict(einheit["amount"]),
                  "final_capture": True, "invoice_id": rechnung,
                  "custom_id": einheit.get("custom_id")}
        if self.einzug_grund:
            einzug["status_details"] = {"reason": self.einzug_grund}
        einheit["payments"] = {"captures": [einzug]}
        order["status"] = "COMPLETED"
        if self.knapp:
            return 201, json.dumps({"id": kennung, "status": "COMPLETED", "purchase_units": [
                {"reference_id": "default", "payments": {"captures": [
                    {k: v for k, v in einzug.items() if k in ("id", "status", "amount")}]}}]
            }).encode()
        return 201, json.dumps(self._zeige(kennung)).encode()
