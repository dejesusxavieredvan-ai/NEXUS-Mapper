package com.nexus.mapper;

import android.app.Activity;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.content.ServiceConnection;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import rikka.shizuku.Shizuku;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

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

    /*
     * Shizuku API 13 makes Shizuku.newProcess private. Commands are therefore
     * executed by a Shizuku UserService (ShellService) instead.
     */
    private String runShell(String command) {
        if (!hasShizukuPermission()) return "ERRO: Shizuku não conectado ou sem autorização.";

        Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
                new ComponentName(this, ShellService.class))
                .daemon(false)
                .processNameSuffix("nexus-shell")
                .tag("nexus-mapper-shell")
                .version(1);

        CountDownLatch connected = new CountDownLatch(1);
        final IBinder[] remote = new IBinder[1];

        ServiceConnection connection = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder service) {
                remote[0] = service;
                connected.countDown();
            }
            @Override public void onServiceDisconnected(ComponentName name) {
                remote[0] = null;
            }
        };

        try {
            Shizuku.bindUserService(args, connection);
            if (!connected.await(12, TimeUnit.SECONDS) || remote[0] == null) {
                return "ERRO: tempo esgotado ao iniciar o serviço Shizuku.";
            }

            Parcel data = Parcel.obtain();
            Parcel reply = Parcel.obtain();
            try {
                data.writeInterfaceToken(ShellService.DESCRIPTOR);
                data.writeString(command);
                remote[0].transact(ShellService.TRANSACTION_EXEC, data, reply, 0);
                reply.readException();
                String output = reply.readString();
                int exitCode = reply.readInt();
                if (output == null || output.trim().isEmpty()) {
                    return exitCode == 0 ? "Comando executado." : "Comando falhou (código " + exitCode + ").";
                }
                return output.trim();
            } finally {
                data.recycle();
                reply.recycle();
            }
        } catch (Exception e) {
            return "Falha ao executar via Shizuku: " + e.getMessage();
        } finally {
            try { Shizuku.unbindUserService(args, connection, true); } catch (Exception ignored) {}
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
