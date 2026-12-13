package com.crystalhold.td;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ConsumeParams;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Google Play Billing (library 8).
 * Non-consumable: "remove_ads" (and later hero unlocks).
 * Consumable gem packs: "gems_s", "gems_m", "gems_l", "gems_xl" - consumed right after purchase; the gems are kept
 * in SharedPreferences until the game collects them with takeGems(), so nothing is lost if the page reloads.
 * The game is told with window.__onStore(adFree, price, fresh) and window.__onGems().
 */
class BillingManager implements PurchasesUpdatedListener {
    static final String PRODUCT_ID = "remove_ads";
    static final String[] NON_CONSUMABLE = {"remove_ads", "hero_archer", "hero_ice", "hero_fire", "hero_thunder", "hero_laser", "hero_dragon", "hero_wolfm", "hero_hoop", "hero_goal", "heroes_pack"};
    static final Map<String, Integer> GEMS = new HashMap<>();
    static {
        GEMS.put("gems_s", 100);
        GEMS.put("gems_m", 300);
        GEMS.put("gems_l", 700);
        GEMS.put("gems_xl", 1600);
    }

    private final Activity activity;
    private final MainActivity.JsSink sink;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final BillingClient client;
    private volatile boolean adFree;
    private final Map<String, ProductDetails> details = new HashMap<>();
    private final Map<String, String> prices = new HashMap<>();
    /** Running Google Play discount offers by product id: {"pct":50,"was":"$4.99"}. Filled from the store only, no date in the app. */
    private final Map<String, JSONObject> sales = new HashMap<>();
    private final Map<String, String> saleTokens = new HashMap<>();
    private final Set<String> consuming = new HashSet<>();
    private final Set<String> owned = new HashSet<>();
    private boolean connecting;

    BillingManager(Activity activity, MainActivity.JsSink sink) {
        this.activity = activity;
        this.sink = sink;
        this.prefs = activity.getSharedPreferences("store", Activity.MODE_PRIVATE);
        this.adFree = prefs.getBoolean("ad_free", false);
        this.owned.addAll(prefs.getStringSet("owned", new HashSet<>()));
        this.client = BillingClient.newBuilder(activity)
                .setListener(this)
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .build();
        connect();
        handler.postDelayed(() -> notifyGame(false), 1500);
    }

    boolean isAdFree() {
        return adFree;
    }

    String price() {
        String p = prices.get(PRODUCT_ID);
        return p == null ? "" : p;
    }

    synchronized String ownedJson() {
        org.json.JSONArray a = new org.json.JSONArray();
        for (String id : owned) a.put(id);
        return a.toString();
    }

    synchronized String pricesJson() {
        return new JSONObject(prices).toString();
    }

    /** Running store discounts, e.g. {"gems_s":{"pct":50,"was":"$1.99"}}; "{}" when there are none. */
    synchronized String salesJson() {
        JSONObject out = new JSONObject();
        try {
            for (Map.Entry<String, JSONObject> e : sales.entrySet()) out.put(e.getKey(), e.getValue());
        } catch (Exception ignored) { }
        return out.toString();
    }

    /** Gems bought but not yet given to the game. Returns them once and resets the counter. */
    synchronized int takeGems() {
        int n = prefs.getInt("pending_gems", 0);
        if (n > 0) prefs.edit().putInt("pending_gems", 0).apply();
        return n;
    }

    private synchronized void addPendingGems(int n) {
        prefs.edit().putInt("pending_gems", prefs.getInt("pending_gems", 0) + n).apply();
    }

    private void connect() {
        if (connecting || client.isReady()) return;
        connecting = true;
        client.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult result) {
                connecting = false;
                if (result.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    queryProducts();
                    queryOwned();
                }
            }

            @Override
            public void onBillingServiceDisconnected() {
                connecting = false;
                handler.postDelayed(BillingManager.this::connect, 10_000);
            }
        });
    }

    void refresh() {
        if (client.isReady()) {
            queryOwned();
            queryProducts(); // a store sale can start or end while the app is in the background
        } else connect();
    }

    private void queryProducts() {
        List<QueryProductDetailsParams.Product> list = new ArrayList<>();
        for (String id : NON_CONSUMABLE) list.add(product(id));
        for (String id : GEMS.keySet()) list.add(product(id));
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(list).build(), (result, res) -> {
            if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) return;
            List<ProductDetails> got = res.getProductDetailsList();
            if (got == null) return;
            synchronized (this) {
                sales.clear();
                saleTokens.clear();
                for (ProductDetails d : got) {
                    details.put(d.getProductId(), d);
                    ProductDetails.OneTimePurchaseOfferDetails offer = d.getOneTimePurchaseOfferDetails();
                    if (offer != null) prices.put(d.getProductId(), offer.getFormattedPrice());
                    noteSale(d);
                }
            }
            notifyGame(false);
        });
    }

    /**
     * A running Google Play discount offer for this product (e.g. a holiday sale), if the store reports one: remembers its
     * percentage, the old price for the strike-through, and the offer token the purchase must carry. Nothing here looks at the
     * date - the offer's own start and end in Play Console decide, and the next product query drops it when it has ended.
     * Must be called inside synchronized (this).
     */
    private void noteSale(ProductDetails d) {
        try {
            List<ProductDetails.OneTimePurchaseOfferDetails> all = d.getOneTimePurchaseOfferDetailsList();
            if (all == null) return;
            ProductDetails.OneTimePurchaseOfferDetails sale = null, base = null;
            for (ProductDetails.OneTimePurchaseOfferDetails o : all) {
                if (o.getPreorderDetails() != null || o.getRentalDetails() != null) continue;
                Long full = o.getFullPriceMicros(); // null for offers without a discount
                long now = o.getPriceAmountMicros();
                if (full != null && now > 0 && full > now) {
                    if (sale == null || now < sale.getPriceAmountMicros()) sale = o;
                } else if (base == null) {
                    base = o;
                }
            }
            if (sale == null) return;
            long full = sale.getFullPriceMicros();
            int pct = Math.round(100f * (full - sale.getPriceAmountMicros()) / full);
            String token = sale.getOfferToken();
            if (pct < 1 || pct > 99 || token == null || token.isEmpty()) return;
            JSONObject j = new JSONObject();
            j.put("pct", pct);
            j.put("was", base != null ? base.getFormattedPrice() : formatMicros(full, sale.getPriceCurrencyCode()));
            sales.put(d.getProductId(), j);
            saleTokens.put(d.getProductId(), token);
            prices.put(d.getProductId(), sale.getFormattedPrice());
        } catch (Exception ignored) {
            // a store response we do not understand just means no sale is shown
        }
    }

    private static String formatMicros(long micros, String currencyCode) {
        try {
            java.text.NumberFormat f = java.text.NumberFormat.getCurrencyInstance();
            f.setCurrency(java.util.Currency.getInstance(currencyCode));
            return f.format(micros / 1_000_000.0);
        } catch (Exception e) {
            return (micros / 1_000_000.0) + " " + currencyCode;
        }
    }

    private static QueryProductDetailsParams.Product product(String id) {
        return QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(BillingClient.ProductType.INAPP).build();
    }

    private void queryOwned() {
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
                (result, purchases) -> {
                    if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) return;
                    boolean noAds = false;
                    Set<String> now = new HashSet<>();
                    for (Purchase p : purchases) {
                        if (p.getPurchaseState() != Purchase.PurchaseState.PURCHASED) continue;
                        for (String id : p.getProducts()) if (!GEMS.containsKey(id)) now.add(id);
                        if (p.getProducts().contains(PRODUCT_ID)) noAds = true;
                        if (!GEMS.containsKey(p.getProducts().get(0))) acknowledge(p);
                        grantGems(p); // a gem pack that was paid but never consumed (e.g. app closed)
                    }
                    setOwned(now);
                    setAdFree(noAds, false);
                });
    }

    void buyRemoveAds() {
        buy(PRODUCT_ID);
    }

    void buy(String id) {
        if (PRODUCT_ID.equals(id) && adFree) {
            notifyGame(false);
            return;
        }
        ProductDetails d;
        String token;
        synchronized (this) {
            d = details.get(id);
            token = saleTokens.get(id);
        }
        if (d == null) {
            connect();
            return;
        }
        BillingFlowParams.ProductDetailsParams.Builder pb = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d);
        if (token != null) pb.setOfferToken(token); // buying at the sale price: the purchase must name the discount offer
        BillingFlowParams params = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(pb.build()))
                .build();
        BillingResult launched = client.launchBillingFlow(activity, params);
        if (launched.getResponseCode() != BillingClient.BillingResponseCode.OK) queryProducts(); // e.g. the sale ended a moment ago
    }

    @Override
    public void onPurchasesUpdated(@NonNull BillingResult result, @Nullable List<Purchase> purchases) {
        int code = result.getResponseCode();
        if (code == BillingClient.BillingResponseCode.OK && purchases != null) {
            for (Purchase p : purchases) {
                if (p.getPurchaseState() != Purchase.PurchaseState.PURCHASED) continue;
                boolean nonCons = false;
                for (String id : p.getProducts()) if (!GEMS.containsKey(id)) nonCons = true;
                if (nonCons) {
                    acknowledge(p);
                    Set<String> now;
                    synchronized (this) {
                        now = new HashSet<>(owned);
                    }
                    now.addAll(p.getProducts());
                    setOwned(now);
                    if (p.getProducts().contains(PRODUCT_ID)) setAdFree(true, true);
                    else notifyGame(true);
                }
                grantGems(p);
            }
        } else if (code == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            queryOwned();
        }
    }

    /** Consume a gem pack, then store its gems for the game. */
    private void grantGems(Purchase p) {
        int n = 0;
        for (String id : p.getProducts()) {
            Integer g = GEMS.get(id);
            if (g != null) n += g * Math.max(1, p.getQuantity());
        }
        if (n == 0) return;
        final String token = p.getPurchaseToken();
        synchronized (this) {
            if (!consuming.add(token)) return;
        }
        final int gems = n;
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(token).build(), (r, t) -> {
            if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                addPendingGems(gems);
                sink.js("window.__onGems&&__onGems()");
            } else {
                synchronized (BillingManager.this) {
                    consuming.remove(token);
                }
            }
        });
    }

    private void acknowledge(Purchase p) {
        if (p.isAcknowledged()) return;
        client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.getPurchaseToken()).build(), r -> { });
    }

    private synchronized void setOwned(Set<String> ids) {
        owned.clear();
        owned.addAll(ids);
        prefs.edit().putStringSet("owned", new HashSet<>(ids)).apply();
    }

    private void setAdFree(boolean value, boolean fresh) {
        adFree = value;
        prefs.edit().putBoolean("ad_free", value).apply();
        notifyGame(fresh);
    }

    private void notifyGame(boolean fresh) {
        sink.js("window.__onStore&&__onStore(" + adFree + "," + MainActivity.quote(price()) + "," + fresh + ")");
    }

    void destroy() {
        handler.removeCallbacksAndMessages(null);
        if (client.isReady()) client.endConnection();
    }
}
