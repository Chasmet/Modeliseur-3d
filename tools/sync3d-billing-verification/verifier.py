"""Read-only Google Play verification candidate for the public Sync3D package.

Never acknowledges, consumes, refunds or revokes an actual purchase. Never logs
Google response bodies, authorization credentials, or purchase tokens. No server
or Android integration until the deployment and account model are validated.
"""
import enum
import hashlib
import hmac
import json
import os
import sqlite3
import stat
from contextlib import contextmanager
from pathlib import Path
from urllib.parse import quote

PACKAGE = "com.sync30.sync3d"
PRODUCT = "sync3d_lifetime"
OPTION = "lifetime"
SCOPE = "https://www.googleapis.com/auth/androidpublisher"
API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/" + PACKAGE + "/purchases/productsv2/tokens/"


class State(str, enum.Enum):
    VERIFIED_ACKNOWLEDGED = "verified_acknowledged"
    AWAITING_ACKNOWLEDGEMENT = "awaiting_acknowledgement"
    PENDING = "pending"
    REVOKED = "revoked"
    REJECTED = "rejected"
    INDETERMINATE = "indeterminate"
    UNAVAILABLE = "unavailable"


def valid_token(token):
    # Opaque Google token, never accepted in command-line arguments or logs.
    return isinstance(token,str) and 1 <= len(token) <= 4096 and all(32 < ord(c) < 127 for c in token)


def classify_purchase_v2(payload, *, test_only=False):
    """Validate the documented ProductPurchaseV2 response strictly.

    This is only a verifier result; not a new account entitlement or a receipt
    delivered to the app. Missing/unknown data is never accepted.
    """
    if not isinstance(payload,dict):
        return State.INDETERMINATE
    test_context = payload.get("testPurchaseContext")
    test = isinstance(test_context,dict) and test_context.get("fopType") == "TEST"
    if (test_only and not test) or (not test_only and "testPurchaseContext" in payload):
        return State.REJECTED
    state_context = payload.get("purchaseStateContext")
    items = payload.get("productLineItem")
    if not isinstance(state_context,dict) or not isinstance(items,list) or len(items) != 1 or not isinstance(items[0],dict):
        return State.INDETERMINATE
    item = items[0]
    offer = item.get("productOfferDetails")
    if item.get("productId") != PRODUCT:
        return State.REJECTED
    if not isinstance(offer,dict) or not isinstance(offer.get("purchaseOptionId"),str):
        return State.INDETERMINATE
    if offer["purchaseOptionId"] != OPTION or "rentOfferDetails" in offer or "preorderOfferDetails" in offer:
        return State.REJECTED
    state = state_context.get("purchaseState")
    if state == "CANCELLED":
        return State.REVOKED
    if state == "PENDING":
        return State.PENDING
    if state != "PURCHASED":
        return State.INDETERMINATE
    quantity, refundable = offer.get("quantity"), offer.get("refundableQuantity")
    if type(quantity) is not int or type(refundable) is not int or quantity != 1 or refundable not in (0,1):
        return State.INDETERMINATE
    if refundable == 0 or offer.get("consumptionState") == "CONSUMPTION_STATE_CONSUMED":
        return State.REVOKED
    if offer.get("consumptionState") != "CONSUMPTION_STATE_YET_TO_BE_CONSUMED":
        return State.INDETERMINATE
    acknowledgement = payload.get("acknowledgementState")
    if acknowledgement == "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED":
        return State.VERIFIED_ACKNOWLEDGED
    if acknowledgement == "ACKNOWLEDGEMENT_STATE_PENDING":
        return State.AWAITING_ACKNOWLEDGEMENT
    return State.INDETERMINATE


def read_google_purchase(token, *, test_only=False):
    """Actual Google GET, only with separately authorized ADC + a real test token.

    No endpoint or package can be supplied by a caller. No writes or automatic
    entitlement. Do not invoke with a production token merely to test access.
    """
    if not valid_token(token):
        return State.REJECTED
    try:
        # Imported only in the explicitly configured environment, not in unit tests.
        import google.auth
        from google.auth.transport.requests import AuthorizedSession
        credentials, _ = google.auth.default(scopes=[SCOPE])
        with AuthorizedSession(credentials) as session:
            with session.get(API + quote(token, safe=""), timeout=(5,15), allow_redirects=False,
                             headers={"Accept":"application/json","Cache-Control":"no-store"}, stream=True) as response:
                if response.status_code != 200:
                    return State.UNAVAILABLE
                parts, length = [], 0
                for chunk in response.iter_content(chunk_size=8192):
                    length += len(chunk)
                    if length > 65536:
                        return State.INDETERMINATE
                    parts.append(chunk)
                payload = json.loads(b"".join(parts))
                return classify_purchase_v2(payload, test_only=test_only)
    except Exception:
        # An exception may contain a request URL with the purchase token.
        # Do not log, rethrow, or infer revocation from network/auth errors.
        return State.UNAVAILABLE


class ObservationLedger:
    """Private, idempotent evidence of successful matching API observations.

    Stores only a keyed token digest, never raw token/receipt/order ID. This is
    not sufficient to bind a purchase to a user account across devices.
    """
    def __init__(self, path, key, *, test_only=False):
        if not isinstance(key,bytes) or len(key)<32:
            raise ValueError("A private, independent HMAC key is required")
        self.path=Path(path)
        self.key=key
        self.test_only=test_only
        fd=os.open(self.path,os.O_CREAT|os.O_RDWR|getattr(os,"O_NOFOLLOW",0),0o600)
        try:
            info=os.fstat(fd)
            if not stat.S_ISREG(info.st_mode) or (os.name=="posix" and info.st_mode & 0o077):
                raise ValueError("Ledger must be a private regular file")
        finally:
            os.close(fd)
        with self._db() as db:
            db.execute("""CREATE TABLE IF NOT EXISTS observations (
                token_key TEXT PRIMARY KEY, state TEXT NOT NULL, observed_at INTEGER NOT NULL,
                test_only INTEGER NOT NULL CHECK(test_only IN (0,1)))""")

    @contextmanager
    def _db(self):
        db=sqlite3.connect(self.path,timeout=5)
        try:
            with db:
                yield db
        finally:
            db.close()

    def _key(self, token):
        if not valid_token(token):
            raise ValueError("Invalid token")
        context = b"sync3d-test:" if self.test_only else b"sync3d-production:"
        return hmac.new(self.key,context+token.encode("ascii"),hashlib.sha256).hexdigest()

    def observe(self, token, state, *, observed_at):
        """Pass the timestamp of query initiation, not callback completion.

        Older or ambiguous observations cannot erase a newer verified result.
        No raw token stored, no grant action, no user account binding.
        """
        if not isinstance(state,State) or state not in {State.VERIFIED_ACKNOWLEDGED,State.AWAITING_ACKNOWLEDGEMENT,State.PENDING,State.REVOKED}:
            return False
        if type(observed_at) is not int or observed_at < 0:
            raise ValueError("Invalid observation time")
        with self._db() as db:
            cursor=db.execute("""INSERT INTO observations(token_key,state,observed_at,test_only)
                VALUES(?,?,?,?) ON CONFLICT(token_key) DO UPDATE SET
                state=excluded.state,observed_at=excluded.observed_at
                WHERE excluded.observed_at > observations.observed_at""",
                (self._key(token),state.value,observed_at,int(self.test_only)))
            return cursor.rowcount==1

    def last(self,token):
        with self._db() as db:
            row=db.execute("SELECT state,observed_at FROM observations WHERE token_key=?",
                           (self._key(token),)).fetchone()
        return (State(row[0]),row[1]) if row else None
