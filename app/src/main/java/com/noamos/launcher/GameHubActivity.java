package com.noamos.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Bundle;
import android.os.Environment;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Game Hub = completely offline. Runs from a local copy on /sdcard/gamehub.
 * When online, it quietly checks the repo and, only if it changed, downloads
 * the latest and swaps the local copy in. A failed sync never touches what's
 * already there, so offline play is always safe.
 */
public class GameHubActivity extends Activity {

    private static final String REPO_SHA_URL =
            "https://api.github.com/repos/ntoder/gamehub/commits/main";
    private static final String REPO_ZIP_URL =
            "https://codeload.github.com/ntoder/gamehub/zip/refs/heads/main";
    private static final String ONLINE_FALLBACK = "https://noamtoder.com";

    private WebView web;
    private File base;   // /sdcard/gamehub
    private File index;  // /sdcard/gamehub/index.html

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        base = new File(Environment.getExternalStorageDirectory(), "gamehub");
        index = new File(base, "index.html");

        try {
            web = new WebView(this);
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setDatabaseEnabled(true);
            s.setAllowFileAccess(true);
            s.setAllowContentAccess(true);
            try { s.setAllowFileAccessFromFileURLs(true); } catch (Throwable ignore) {}
            try { s.setAllowUniversalAccessFromFileURLs(true); } catch (Throwable ignore) {}
            try { s.setMediaPlaybackRequiresUserGesture(false); } catch (Throwable ignore) {}
            s.setCacheMode(WebSettings.LOAD_DEFAULT);
            web.setWebViewClient(new WebViewClient());
            setContentView(web);
            loadLocalOrOnline();
        } catch (Throwable t) {
            TextView tv = new TextView(this);
            tv.setText("Game Hub couldn't open the web view.");
            tv.setTextColor(Color.WHITE);
            tv.setBackgroundColor(Color.parseColor("#101418"));
            tv.setTextSize(18);
            tv.setPadding(48, 80, 48, 48);
            setContentView(tv);
        }

        // Sync in the background — never blocks the games.
        new Thread(this::syncIfOnline).start();
    }

    private void loadLocalOrOnline() {
        if (index.exists()) {
            web.loadUrl("file://" + index.getAbsolutePath());
        } else if (isOnline()) {
            web.loadUrl(ONLINE_FALLBACK);
        } else {
            web.loadData("<html><body style='background:#101418;color:#fff;"
                    + "font-family:sans-serif;padding:24px'>"
                    + "<h2>Game Hub</h2><p>The offline games aren't installed yet, "
                    + "and there's no connection right now.</p></body></html>",
                    "text/html", "utf-8");
        }
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm =
                    (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) { return false; }
    }

    private void syncIfOnline() {
        try {
            if (!isOnline()) return;

            String remoteSha = fetchRemoteSha();
            if (remoteSha == null) return;

            SharedPreferences prefs = getSharedPreferences("gamehub", MODE_PRIVATE);
            String localSha = prefs.getString("sha", "");
            boolean needInstall = !index.exists();
            if (!needInstall && remoteSha.equals(localSha)) return; // already current

            File zip = new File(getCacheDir(), "gh.zip");
            if (!download(REPO_ZIP_URL, zip)) return;

            File staging = new File(Environment.getExternalStorageDirectory(), "gamehub_new");
            deleteRec(staging);
            if (!staging.mkdirs()) { zip.delete(); return; }

            if (!unzipStripTop(zip, staging)) { deleteRec(staging); zip.delete(); return; }
            zip.delete();

            File freshIndex = new File(staging, "index.html");
            if (!freshIndex.exists()) { deleteRec(staging); return; } // bad payload, keep old

            // Swap in — all on the same /sdcard filesystem so rename is atomic-ish.
            File old = new File(Environment.getExternalStorageDirectory(), "gamehub_old");
            deleteRec(old);
            if (base.exists()) base.renameTo(old);
            if (!staging.renameTo(base)) {
                // rename failed; restore the old copy
                if (old.exists()) old.renameTo(base);
                deleteRec(staging);
                return;
            }
            deleteRec(old);

            prefs.edit().putString("sha", remoteSha).apply();
            runOnUiThread(() -> { if (web != null && index.exists())
                    web.loadUrl("file://" + index.getAbsolutePath()); });
        } catch (Throwable t) {
            // Any failure: leave the existing local copy untouched.
        }
    }

    private String fetchRemoteSha() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(REPO_SHA_URL).openConnection();
            c.setRequestProperty("Accept", "application/vnd.github.sha");
            c.setRequestProperty("User-Agent", "AaronOS");
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            if (c.getResponseCode() != 200) return null;
            InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[256]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            String sha = bo.toString("utf-8").trim();
            return sha.isEmpty() ? null : sha;
        } catch (Throwable t) {
            return null;
        } finally { if (c != null) c.disconnect(); }
    }

    private boolean download(String url, File dest) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "AaronOS");
            c.setConnectTimeout(10000);
            c.setReadTimeout(30000);
            if (c.getResponseCode() != 200) return false;
            InputStream in = c.getInputStream();
            OutputStream out = new FileOutputStream(dest);
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close(); in.close();
            return true;
        } catch (Throwable t) {
            return false;
        } finally { if (c != null) c.disconnect(); }
    }

    /** Unzip, stripping the top-level "repo-branch/" folder GitHub adds. */
    private boolean unzipStripTop(File zip, File destRoot) {
        ZipInputStream zis = null;
        try {
            zis = new ZipInputStream(new java.io.BufferedInputStream(
                    new java.io.FileInputStream(zip)));
            ZipEntry e;
            byte[] buf = new byte[65536];
            while ((e = zis.getNextEntry()) != null) {
                String name = e.getName();
                int slash = name.indexOf('/');
                if (slash < 0) { zis.closeEntry(); continue; } // top folder itself
                String rel = name.substring(slash + 1);
                if (rel.isEmpty()) { zis.closeEntry(); continue; }
                File outFile = new File(destRoot, rel);
                // zip-slip guard
                if (!outFile.getCanonicalPath().startsWith(destRoot.getCanonicalPath())) {
                    zis.closeEntry(); continue;
                }
                if (e.isDirectory()) {
                    outFile.mkdirs();
                } else {
                    File parent = outFile.getParentFile();
                    if (parent != null) parent.mkdirs();
                    OutputStream out = new FileOutputStream(outFile);
                    int n; while ((n = zis.read(buf)) > 0) out.write(buf, 0, n);
                    out.close();
                }
                zis.closeEntry();
            }
            return true;
        } catch (Throwable t) {
            return false;
        } finally { try { if (zis != null) zis.close(); } catch (Throwable ignore) {} }
    }

    private void deleteRec(File f) {
        try {
            if (f == null || !f.exists()) return;
            if (f.isDirectory()) {
                File[] kids = f.listFiles();
                if (kids != null) for (File k : kids) deleteRec(k);
            }
            f.delete();
        } catch (Throwable ignore) {}
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else finish();
    }
}
