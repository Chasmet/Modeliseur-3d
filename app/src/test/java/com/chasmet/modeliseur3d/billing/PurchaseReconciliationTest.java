package com.chasmet.modeliseur3d.billing;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.chasmet.modeliseur3d.billing.PurchaseReconciliation.Outcome.*;

public class PurchaseReconciliationTest {
    @Test public void failedQueryPreservesCachedEntitlementAndPendingState() {
        var result=PurchaseReconciliation.evaluate(false,false,false,false);
        assertEquals(ERROR,result);
        assertTrue(result.ownedAfter(true));
        assertFalse(result.ownedAfter(false));
        assertTrue(result.pendingAfter(true));
        assertFalse(result.mustClearReceipt());
    }
    @Test public void confirmedAcknowledgedReceiptWinsOverOtherResults() {
        var result=PurchaseReconciliation.evaluate(true,true,true,true);
        assertEquals(CONFIRMED,result);
        assertTrue(result.ownedAfter(false));
        assertFalse(result.pendingAfter(true));
        assertFalse(result.mustClearReceipt());
    }
    @Test public void pendingNeverGrantsOrKeepsAStaleReceipt() {
        var result=PurchaseReconciliation.evaluate(true,false,true,false);
        assertEquals(PENDING,result);
        assertFalse(result.ownedAfter(true));
        assertTrue(result.pendingAfter(false));
        assertTrue(result.mustClearReceipt());
    }
    @Test public void invalidReceiptNeverGrantsOrKeepsAStaleReceipt() {
        var result=PurchaseReconciliation.evaluate(true,false,false,true);
        assertEquals(INVALID,result);
        assertFalse(result.ownedAfter(true));
        assertFalse(result.pendingAfter(true));
        assertTrue(result.mustClearReceipt());
    }
    @Test public void emptySuccessfulQueryRevokesAndClearsCachedReceipt() {
        var result=PurchaseReconciliation.evaluate(true,false,false,false);
        assertEquals(ABSENT,result);
        assertFalse(result.ownedAfter(true));
        assertFalse(result.pendingAfter(true));
        assertTrue(result.mustClearReceipt());
    }
    @Test public void olderCallbacksCannotOverwriteNewerQuery() {
        var order=new PurchaseReconciliation();
        long first=order.begin(); assertTrue(order.accepts(first));
        long second=order.begin(); assertFalse(order.accepts(first)); assertTrue(order.accepts(second));
        assertFalse(order.accepts(0));
    }
}
