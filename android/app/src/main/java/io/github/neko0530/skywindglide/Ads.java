package io.github.neko0530.skywindglide;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AdMob for the game: one interstitial and one rewarded ad, kept loaded and
 * shown only when the game asks. The game sees this object as
 * {@code window.AndroidAds} and is told the outcome through
 * {@code window.SkyWindglideAds.reward()} / {@code .closed()}.
 *
 * Ad unit ids live in res/values/ads.xml (per build type).
 */
final class Ads {

    private static final long RETRY_MS = 30_000;

    private final Activity activity;
    private final WebView web;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean started = new AtomicBoolean(false);
    private ConsentInformation consent;

    private InterstitialAd interstitial;
    private RewardedAd rewarded;
    private boolean earned;
    private volatile boolean interstitialReady;
    private volatile boolean rewardedReady;
    private volatile boolean privacyOptionsRequired;

    Ads(Activity activity, WebView web) {
        this.activity = activity;
        this.web = web;
    }

    /** Ask for consent where the law requires it, then start loading ads. */
    void start() {
        consent = UserMessagingPlatform.getConsentInformation(activity);
        ConsentRequestParameters params = new ConsentRequestParameters.Builder().build();
        consent.requestConsentInfoUpdate(activity, params,
                () -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity, formError -> afterConsent()),
                requestError -> afterConsent());
        // Consent given in an earlier session is still valid: don't wait for the network.
        afterConsent();
    }

    private void afterConsent() {
        privacyOptionsRequired = consent.getPrivacyOptionsRequirementStatus()
                == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;
        if (!consent.canRequestAds() || !started.compareAndSet(false, true)) return;
        new Thread(() -> {
            MobileAds.initialize(activity, status -> { });
            main.post(() -> {
                loadInterstitial();
                loadRewarded();
            });
        }).start();
    }

    // ------------------------------------------------------------ loading

    private void loadInterstitial() {
        if (activity.isDestroyed()) return;
        InterstitialAd.load(activity, activity.getString(R.string.ad_interstitial), new AdRequest.Builder().build(),
                new InterstitialAdLoadCallback() {
                    @Override
                    public void onAdLoaded(InterstitialAd ad) {
                        interstitial = ad;
                        interstitialReady = true;
                    }

                    @Override
                    public void onAdFailedToLoad(LoadAdError error) {
                        main.postDelayed(Ads.this::loadInterstitial, RETRY_MS);
                    }
                });
    }

    private void loadRewarded() {
        if (activity.isDestroyed()) return;
        RewardedAd.load(activity, activity.getString(R.string.ad_rewarded), new AdRequest.Builder().build(),
                new RewardedAdLoadCallback() {
                    @Override
                    public void onAdLoaded(RewardedAd ad) {
                        rewarded = ad;
                        rewardedReady = true;
                    }

                    @Override
                    public void onAdFailedToLoad(LoadAdError error) {
                        main.postDelayed(Ads.this::loadRewarded, RETRY_MS);
                    }
                });
    }

    // ------------------------------------------------------------ showing

    private void showInterstitialNow() {
        InterstitialAd ad = interstitial;
        interstitial = null;
        interstitialReady = false;
        if (ad == null || activity.isFinishing()) {
            tellGame(false);
            return;
        }
        ad.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override
            public void onAdDismissedFullScreenContent() {
                tellGame(false);
                loadInterstitial();
            }

            @Override
            public void onAdFailedToShowFullScreenContent(AdError error) {
                tellGame(false);
                loadInterstitial();
            }
        });
        ad.show(activity);
    }

    private void showRewardedNow() {
        RewardedAd ad = rewarded;
        rewarded = null;
        rewardedReady = false;
        if (ad == null || activity.isFinishing()) {
            tellGame(false);
            return;
        }
        earned = false;
        ad.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override
            public void onAdDismissedFullScreenContent() {
                tellGame(earned);
                loadRewarded();
            }

            @Override
            public void onAdFailedToShowFullScreenContent(AdError error) {
                tellGame(false);
                loadRewarded();
            }
        });
        ad.show(activity, reward -> earned = true);
    }

    /** The ad is gone: tell the game, and whether the reward was earned. */
    private void tellGame(boolean rewardEarned) {
        String js = rewardEarned
                ? "window.SkyWindglideAds&&(window.SkyWindglideAds.reward(),window.SkyWindglideAds.closed())"
                : "window.SkyWindglideAds&&window.SkyWindglideAds.closed()";
        // A short delay lets the game's screen come back to the front first.
        main.postDelayed(() -> {
            if (!activity.isDestroyed()) web.evaluateJavascript(js, null);
        }, 250);
    }

    // ------------------------------------------------------------ called from the game (not on the main thread)

    @JavascriptInterface
    public boolean interstitialReady() {
        return interstitialReady;
    }

    @JavascriptInterface
    public boolean rewardedReady() {
        return rewardedReady;
    }

    @JavascriptInterface
    public void showInterstitial() {
        main.post(this::showInterstitialNow);
    }

    @JavascriptInterface
    public void showRewarded() {
        main.post(this::showRewardedNow);
    }

    /** True where players must be able to reopen the ad-consent choices (EEA, UK, Switzerland). */
    @JavascriptInterface
    public boolean privacyOptionsRequired() {
        return privacyOptionsRequired;
    }

    @JavascriptInterface
    public void showPrivacyOptions() {
        main.post(() -> UserMessagingPlatform.showPrivacyOptionsForm(activity, formError -> { }));
    }
}
