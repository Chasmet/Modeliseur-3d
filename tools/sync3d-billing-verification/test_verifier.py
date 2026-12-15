import copy
import sqlite3
import tempfile
import unittest
from pathlib import Path
from verifier import classify_purchase_v2, State, ObservationLedger, valid_token

# Synthetic API-shaped contract fixtures, NOT Google transactions or receipts.
def purchase():
    return {"purchaseStateContext":{"purchaseState":"PURCHASED"},
            "productLineItem":[{"productId":"sync3d_lifetime","productOfferDetails":{
                "purchaseOptionId":"lifetime","quantity":1,"refundableQuantity":1,
                "consumptionState":"CONSUMPTION_STATE_YET_TO_BE_CONSUMED"}}],
            "acknowledgementState":"ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED"}


class ContractTests(unittest.TestCase):
    def test_exact_lifetime_acknowledged(self):
        self.assertEqual(classify_purchase_v2(purchase()),State.VERIFIED_ACKNOWLEDGED)
    def test_pending_cancelled_and_unacknowledged_distinct(self):
        p=purchase(); p["purchaseStateContext"]["purchaseState"]="PENDING"
        self.assertEqual(classify_purchase_v2(p),State.PENDING)
        p["purchaseStateContext"]["purchaseState"]="CANCELLED"
        self.assertEqual(classify_purchase_v2(p),State.REVOKED)
        p=purchase(); p["acknowledgementState"]="ACKNOWLEDGEMENT_STATE_PENDING"
        self.assertEqual(classify_purchase_v2(p),State.AWAITING_ACKNOWLEDGEMENT)
    def test_wrong_product_option_rental_preorder_never_verify(self):
        cases=[("productId","wrong"),("purchaseOptionId","monthly"),
               ("rentOfferDetails",{}),("preorderOfferDetails",{})]
        for field,value in cases:
            p=purchase()
            target=p["productLineItem"][0] if field=="productId" else p["productLineItem"][0]["productOfferDetails"]
            target[field]=value
            self.assertEqual(classify_purchase_v2(p),State.REJECTED)
    def test_refunded_or_consumed_never_verify(self):
        for field,value in [("refundableQuantity",0),("consumptionState","CONSUMPTION_STATE_CONSUMED")]:
            p=purchase(); p["productLineItem"][0]["productOfferDetails"][field]=value
            self.assertEqual(classify_purchase_v2(p),State.REVOKED)
    def test_missing_unknown_malformed_and_multiple_lineitems(self):
        for p in (None,[],{},{"productLineItem":[]},purchase() | {"acknowledgementState":"UNKNOWN"},
                  purchase() | {"productLineItem":purchase()["productLineItem"]*2}):
            self.assertEqual(classify_purchase_v2(p),State.INDETERMINATE)
        for field in ("quantity","refundableQuantity","consumptionState","purchaseOptionId"):
            p=purchase(); del p["productLineItem"][0]["productOfferDetails"][field]
            self.assertEqual(classify_purchase_v2(p),State.INDETERMINATE)
        p=purchase(); p["productLineItem"][0]["productOfferDetails"]["quantity"]=True
        self.assertEqual(classify_purchase_v2(p),State.INDETERMINATE)
    def test_test_purchase_isolation(self):
        p=purchase(); p["testPurchaseContext"]={"fopType":"TEST"}
        self.assertEqual(classify_purchase_v2(p),State.REJECTED)
        self.assertEqual(classify_purchase_v2(p,test_only=True),State.VERIFIED_ACKNOWLEDGED)
        self.assertEqual(classify_purchase_v2(purchase(),test_only=True),State.REJECTED)
    def test_opaque_token_validation(self):
        self.assertTrue(valid_token("test-only-fixture-token"))
        for token in ("",None,"with space","line\nbreak","x"*4097):
            self.assertFalse(valid_token(token))


class LedgerTests(unittest.TestCase):
    def test_deduplicates_and_preserves_newer_observation(self):
        with tempfile.TemporaryDirectory() as d:
            path=Path(d)/"ledger.sqlite"
            key=b"fixture-local-only-key-not-production"
            token="fixture-token-do-not-log"
            ledger=ObservationLedger(path,key)
            self.assertTrue(ledger.observe(token,State.VERIFIED_ACKNOWLEDGED,observed_at=10))
            self.assertFalse(ledger.observe(token,State.UNAVAILABLE,observed_at=11))
            self.assertFalse(ledger.observe(token,State.REVOKED,observed_at=9))
            self.assertEqual(ledger.last(token),(State.VERIFIED_ACKNOWLEDGED,10))
            self.assertTrue(ledger.observe(token,State.REVOKED,observed_at=12))
            self.assertFalse(ledger.observe(token,State.VERIFIED_ACKNOWLEDGED,observed_at=11))
            self.assertEqual(ledger.last(token),(State.REVOKED,12))
            self.assertNotIn(token.encode(),path.read_bytes())
            with sqlite3.connect(path) as db:
                self.assertEqual(db.execute("SELECT COUNT(*) FROM observations").fetchone()[0],1)
            test_ledger=ObservationLedger(path,key,test_only=True)
            self.assertIsNone(test_ledger.last(token))
            self.assertTrue(test_ledger.observe(token,State.VERIFIED_ACKNOWLEDGED,observed_at=13))
            self.assertEqual(ledger.last(token),(State.REVOKED,12))


if __name__=="__main__":
    unittest.main()
