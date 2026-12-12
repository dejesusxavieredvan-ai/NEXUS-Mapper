package com.nexus.mapper;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private WebView web;

    class Bridge {
        @JavascriptInterface public String shizuku() {
            try {
                if (!Shizuku.pingBinder()) return "off";
                return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ? "ok" : "perm";
            } catch (Throwable t) { return "off"; }
        }
        @JavascriptInterface public void shizukuAsk() {
            runOnUiThread(() -> {
                try {
                    if (Shizuku.pingBinder()) {
                        Shizuku.requestPermission(100);
                    } else {
                        Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                        if (i != null) startActivity(i);
                        else Toast.makeText(MainActivity.this, "Instale e inicie o Shizuku", Toast.LENGTH_LONG).show();
                    }
                } catch (Throwable t) {
                    Toast.makeText(MainActivity.this, "Shizuku: " + t.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
        }
        @JavascriptInterface public String overlay() {
            return Settings.canDrawOverlays(MainActivity.this) ? "ok" : "off";
        }
        @JavascriptInterface public void overlayAsk() {
            runOnUiThread(() -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()))));
        }
        @JavascriptInterface public void saveMap(String j) {
            getSharedPreferences("nx", Context.MODE_PRIVATE).edit().putString("map", j).apply();
        }
        @JavascriptInterface public String getMap() {
            return getSharedPreferences("nx", Context.MODE_PRIVATE).getString("map", "");
        }
        @JavascriptInterface public boolean running() { return OverlayService.running; }
        @JavascriptInterface public String start(String pkg) {
            if (!Settings.canDrawOverlays(MainActivity.this)) return "overlay";
            if (!"ok".equals(shizuku())) return "shizuku";
            runOnUiThread(() -> {
                startForegroundService(new Intent(MainActivity.this, OverlayService.class));
                if (pkg != null && !pkg.isEmpty()) {
                    Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (i != null) startActivity(i);
                }
            });
            return "ok";
        }
        @JavascriptInterface public void stop() {
            runOnUiThread(() -> stopService(new Intent(MainActivity.this, OverlayService.class)));
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        web.setBackgroundColor(0xFF07040F);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
}
