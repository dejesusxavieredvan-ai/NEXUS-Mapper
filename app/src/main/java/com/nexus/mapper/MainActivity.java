package com.nexus.mapper;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import rikka.shizuku.Shizuku;

import java.io.BufferedReader;
import java.io.InputStreamReader;

public class MainActivity extends Activity {
    private static final int SHIZUKU_REQUEST = 7101;
    private WebView web;

    private final Shizuku.OnRequestPermissionResultListener permissionListener =
            (requestCode, grantResult) -> runOnUiThread(() -> {
                if (web != null) web.evaluateJavascript("window.nexusShizukuChanged && window.nexusShizukuChanged()", null);
            });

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
        web.addJavascriptInterface(new NexusBridge(), "NexusAndroid");
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        Shizuku.addRequestPermissionResultListener(permissionListener);
        web.loadUrl("file:///android_asset/index.html");
    }

    private boolean hasShizukuPermission() {
        return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
    }

    private String runShell(String command) {
        if (!hasShizukuPermission()) return "ERRO: Shizuku não conectado ou sem autorização.";
        try {
            Process process = Shizuku.newProcess(new String[]{"sh", "-c", command}, null, null);
            BufferedReader out = new BufferedReader(new InputStreamReader(process.getInputStream()));
            BufferedReader err = new BufferedReader(new InputStreamReader(process.getErrorStream()));
            StringBuilder result = new StringBuilder();
            String line;
            while ((line = out.readLine()) != null) result.append(line).append("\n");
            while ((line = err.readLine()) != null) result.append(line).append("\n");
            int code = process.waitFor();
            String value = result.toString().trim();
            return (value.isEmpty() ? (code == 0 ? "Comando executado." : "Comando falhou (código " + code + ").") : value);
        } catch (Exception e) {
            return "Falha ao executar: " + e.getMessage();
        }
    }

    public class NexusBridge {
        @JavascriptInterface public String status() {
            if (!Shizuku.pingBinder()) return "Shizuku não iniciado. Abra o app Shizuku e inicie o serviço.";
            if (!hasShizukuPermission()) return "Shizuku iniciado, mas o NEXUS ainda não tem autorização.";
            return "Shizuku conectado e autorizado.";
        }
        @JavascriptInterface public void requestPermission() {
            runOnUiThread(() -> {
                if (!Shizuku.pingBinder()) return;
                if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) Shizuku.requestPermission(SHIZUKU_REQUEST);
            });
        }
        @JavascriptInterface public String displayInfo() {
            return runShell("wm size; wm density; settings get system peak_refresh_rate; settings get system min_refresh_rate");
        }
        @JavascriptInterface public String applyDpi(int dpi) {
            if (dpi < 100 || dpi > 1000) return "DPI fora do intervalo permitido (100–1000).";
            return runShell("wm density " + dpi);
        }
        @JavascriptInterface public String resetDpi() { return runShell("wm density reset"); }
        @JavascriptInterface public String applyResolution(int width, int height) {
            if (width < 320 || width > 5000 || height < 320 || height > 5000) return "Resolução inválida (320–5000 px).";
            return runShell("wm size " + width + "x" + height);
        }
        @JavascriptInterface public String resetResolution() { return runShell("wm size reset"); }
        @JavascriptInterface public String applyRefreshRate(int hz) {
            if (hz != 60 && hz != 90 && hz != 120 && hz != 144) return "Taxa não permitida. Use 60, 90, 120 ou 144 Hz.";
            return runShell("settings put system peak_refresh_rate " + hz + ".0; settings put system min_refresh_rate " + hz + ".0");
        }
        @JavascriptInterface public String resetRefreshRate() {
            return runShell("settings delete system peak_refresh_rate; settings delete system min_refresh_rate");
        }
    }

    @Override protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener);
        if (web != null) web.removeJavascriptInterface("NexusAndroid");
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
}
