package com.vinayak.countdown;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Vibrator;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class MainActivity extends Activity {
    static volatile boolean foreground = false;
    private WebView web;
    private boolean pageReady = false;
    private boolean firstResume = true;
    private String pendingJs = null;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.parseColor("#0f1115"));
        getWindow().setNavigationBarColor(Color.parseColor("#0f1115"));

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#0f1115"));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportZoom(false);
        web.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                if (pendingJs != null) { web.evaluateJavascript(pendingJs, null); pendingJs = null; }
            }
        });
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");

        handleIntent(getIntent());

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        Scheduler.rescheduleAll(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String js = null;
        String id = intent.getStringExtra("id");
        String tab = intent.getStringExtra("tab");
        if (id != null) js = "window.openCountdown&&openCountdown('" + id.replaceAll("[^A-Za-z0-9]", "") + "')";
        else if (tab != null && tab.length() > 0) js = "window.openTab&&openTab('" + tab.replaceAll("[^a-z]", "") + "')";
        intent.removeExtra("id");
        intent.removeExtra("tab");
        if (js == null) return;
        if (pageReady) web.evaluateJavascript(js, null); else pendingJs = js;
    }

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        if (firstResume) { firstResume = false; return; }
        if (pageReady) web.evaluateJavascript("window.onAppResume&&onAppResume()", null);
    }

    @Override
    protected void onPause() {
        foreground = false;
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.onBack?window.onBack():false", new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (!"true".equals(value)) finish();
            }
        });
    }

    class Bridge {
        @JavascriptInterface
        public String loadData() {
            return prefs().getString("data", "{}");
        }

        @JavascriptInterface
        public void saveData(String json) {
            prefs().edit().putString("data", json).apply();
            Scheduler.rescheduleAll(MainActivity.this);
            CountdownWidget.updateAll(MainActivity.this);
        }

        @JavascriptInterface
        public void vibrate() {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(new long[]{0, 500, 250, 500, 250, 500, 250, 800}, -1);
        }

        @JavascriptInterface
        public void stopVibrate() {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.cancel();
        }

        @JavascriptInterface
        public void dismissNotification(String id) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(Scheduler.notifId(id, "zero"));
                nm.cancel(Scheduler.notifId(id, "custom"));
            }
        }

        @JavascriptInterface
        public void ongoing(String key, String title, String text, double when, boolean countDown, String tab) {
            Notif.showOngoing(MainActivity.this, key, title, text, (long) when, countDown, tab);
        }

        @JavascriptInterface
        public void clearOngoing(String key) {
            Notif.clearOngoing(MainActivity.this, key);
        }

        @JavascriptInterface
        public void keepScreenOn(final boolean on) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
            });
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(Scheduler.PREFS, MODE_PRIVATE);
    }
}
