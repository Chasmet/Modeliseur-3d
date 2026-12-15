package com.chasmet.modeliseur3d.billing;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import com.android.billingclient.api.*;
import com.chasmet.modeliseur3d.BuildConfig;
import com.chasmet.modeliseur3d.R;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Candidate Play client. No purchase grants access before verified acknowledgement.
 * Local signed receipt cache supports offline use; successful Play queries revoke absent
 * ownership. Server-side purchase verification and refund testing remain release gates.
 */
public final class PlayLicense {
    public static final String PRODUCT = "sync3d_lifetime";
    public static final String OPTION = "lifetime";
    private static PlayLicense singleton;
    public static synchronized PlayLicense get(Context c) {
        if (singleton == null) singleton = new PlayLicense(c.getApplicationContext());
        return singleton;
    }
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences cache;
    private final BillingClient billing;
    private final Set<String> acknowledging = new HashSet<>();
    private boolean connecting;
    private final PurchaseReconciliation reconciliation = new PurchaseReconciliation();
    private boolean purchasePending;
    private boolean purchaseQueryReady;
    private volatile boolean owned;
    private ProductDetails product;
    private ProductDetails.OneTimePurchaseOfferDetails offer;
    private int status = R.string.billing_connect;
    private PlayLicense(Context c) {
        app = c;
        cache = c.getSharedPreferences("sync3d_purchase_v1", Context.MODE_PRIVATE);
        try {
            Purchase cached = new Purchase(cache.getString("receipt", ""), cache.getString("signature", ""));
            owned = valid(cached) && cached.isAcknowledged();
        } catch (Exception ignored) { owned = false; }
        billing = BillingClient.newBuilder(c)
            .setListener((r, purchases) -> main.post(() -> {
                if (r.getResponseCode() == BillingClient.BillingResponseCode.USER_CANCELED) {
                    status = R.string.billing_canceled;
                } else if (r.getResponseCode() == BillingClient.BillingResponseCode.OK ||
                           r.getResponseCode() == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
                    refresh();
                } else status = R.string.billing_unconfirmed;
            }))
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build();
    }
    public boolean owned() { return owned; }
    public String price() { return offer == null ? "" : offer.getFormattedPrice(); }
    public String status() { return app.getString(status); }
    public int statusResource() { return status; }
    public boolean canBuy() { return purchaseQueryReady && !owned && !purchasePending && product != null && offer != null && billing.isReady() && !BuildConfig.SYNC3D_BILLING_PUBLIC_KEY.isEmpty(); }
    public void connect() {
        if (billing.isReady()) { refresh(); return; }
        if (connecting) return;
        connecting = true;
        billing.startConnection(new BillingClientStateListener() {
            @Override public void onBillingSetupFinished(BillingResult r) {
                main.post(() -> {
                    connecting = false;
                    if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) refresh();
                    else status = R.string.billing_offline;
                });
            }
            @Override public void onBillingServiceDisconnected() {
                main.post(() -> { connecting = false; purchaseQueryReady = false; status = R.string.billing_disconnected; });
            }
        });
    }
    public void refresh() {
        if (!billing.isReady()) { connect(); return; }
        purchaseQueryReady = false;
        product = null; offer = null;
        final long generation = reconciliation.begin();
        billing.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
                (r, purchases) -> main.post(() -> {
                    if (reconciliation.accepts(generation)) reconcile(generation, r, purchases);
                }));
        QueryProductDetailsParams.Product item = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT).setProductType(BillingClient.ProductType.INAPP).build();
        billing.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder()
            .setProductList(Collections.singletonList(item)).build(), (r, data) -> main.post(() -> {
                if (!reconciliation.accepts(generation)) return;
                product = null; offer = null;
                if (r.getResponseCode() != BillingClient.BillingResponseCode.OK || data == null) return;
                for (ProductDetails p : data.getProductDetailsList()) {
                    if (!PRODUCT.equals(p.getProductId())) continue;
                    List<ProductDetails.OneTimePurchaseOfferDetails> offers = p.getOneTimePurchaseOfferDetailsList();
                    if (offers == null) continue;
                    for (ProductDetails.OneTimePurchaseOfferDetails o : offers) {
                        if (OPTION.equals(o.getPurchaseOptionId()) && o.getRentalDetails() == null && o.getPreorderDetails() == null) {
                            product = p; offer = o; return;
                        }
                    }
                }
            }));
    }
    private boolean valid(Purchase p) {
        if (p.getPurchaseState() != Purchase.PurchaseState.PURCHASED ||
            !app.getPackageName().equals(p.getPackageName()) ||
            !p.getProducts().contains(PRODUCT) ||
            BuildConfig.SYNC3D_BILLING_PUBLIC_KEY.isEmpty()) return false;
        try {
            Signature s = Signature.getInstance("SHA1withRSA");
            s.initVerify(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(
                Base64.decode(BuildConfig.SYNC3D_BILLING_PUBLIC_KEY, Base64.DEFAULT))));
            s.update(p.getOriginalJson().getBytes(StandardCharsets.UTF_8));
            return s.verify(Base64.decode(p.getSignature(), Base64.DEFAULT));
        } catch (Exception e) { return false; }
    }
    private void reconcile(long generation, BillingResult r, List<Purchase> purchases) {
        if (r.getResponseCode() != BillingClient.BillingResponseCode.OK || purchases == null) {
            // A transport failure is not proof of revocation; keep the verified offline cache.
            status = R.string.billing_query_error; return;
        }
        Purchase confirmed = null;
        boolean pending = false, verificationFailed = false;
        for (Purchase p : purchases) {
            if (!p.getProducts().contains(PRODUCT)) continue;
            if (p.getPurchaseState() == Purchase.PurchaseState.PENDING) { pending = true; continue; }
            if (!valid(p)) { verificationFailed = true; continue; }
            if (p.isAcknowledged()) { confirmed = p; break; }
            pending = true;
            String token = p.getPurchaseToken();
            if (acknowledging.add(token)) billing.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build(),
                result -> main.post(() -> {
                    acknowledging.remove(token);
                    if (result.getResponseCode() == BillingClient.BillingResponseCode.OK)
                        main.postDelayed(this::refresh, 1500);
                    else if (reconciliation.accepts(generation) && purchasePending && !owned)
                        status = R.string.billing_pending_ack;
                }));
        }
        PurchaseReconciliation.Outcome outcome = PurchaseReconciliation.evaluate(
                true, confirmed != null, pending, verificationFailed);
        purchaseQueryReady = outcome == PurchaseReconciliation.Outcome.ABSENT;
        owned = outcome.ownedAfter(owned);
        purchasePending = outcome.pendingAfter(purchasePending);
        if (outcome.mustClearReceipt()) cache.edit().clear().commit();
        switch (outcome) {
            case CONFIRMED:
                cache.edit().putString("receipt", confirmed.getOriginalJson())
                    .putString("signature", confirmed.getSignature()).commit();
                status = R.string.billing_confirmed;
                break;
            case PENDING:
                status = R.string.billing_pending;
                break;
            case INVALID:
                status = R.string.billing_invalid;
                break;
            case ABSENT:
                status = R.string.billing_none;
                break;
            default:
                status = R.string.billing_query_error;
        }
    }
    public void buy(Activity activity) {
        if (!canBuy()) { status = R.string.billing_offer_unavailable; return; }
        BillingFlowParams.ProductDetailsParams params = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(product).setOfferToken(offer.getOfferToken()).build();
        BillingResult result = billing.launchBillingFlow(activity, BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(Collections.singletonList(params)).build());
        if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            status = R.string.billing_flow_error;
            if (result.getResponseCode() == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) refresh();
        }
    }
}
