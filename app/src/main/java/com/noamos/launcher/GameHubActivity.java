package com.noamos.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Game Hub = completely offline. The hub is a full web app (service worker,
 * client-side routing, web-root absolute paths), so it can't run from a
 * file:// URL. Instead we serve /sdcard/gamehub over a tiny local web server
 * on 127.0.0.1 and point the WebView at it — now it behaves exactly like
 * noamtoder.com, but with no internet. When online, it syncs the local copy
 * from the repo in the background; a failed sync never touches what's there.
 */
public class GameHubActivity extends Activity {

    private static final String REPO_SHA_URL =
            "https://api.github.com/repos/ntoder/gamehub/commits/main";
    private static final String REPO_ZIP_URL =
            "https://codeload.github.com/ntoder/gamehub/zip/refs/heads/main";
    private static final String ONLINE_FALLBACK = "https://noamtoder.com";

    private WebView web;
    private File base;          // /sdcard/gamehub
    private LocalServer server;
    private int port = -1;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        base = new File(Environment.getExternalStorageDirectory(), "gamehub");

        try {
            try { WebView.setWebContentsDebuggingEnabled(true); } catch (Throwable ignore) {}
            web = new WebView(this);
            // Old Mali GPU + Chromium 108 can fail to composite -> blank. Software layer forces a working paint path.
            try { web.setLayerType(View.LAYER_TYPE_SOFTWARE, null); } catch (Throwable ignore) {}
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setDatabaseEnabled(true);
            try { s.setMediaPlaybackRequiresUserGesture(false); } catch (Throwable ignore) {}
            s.setCacheMode(WebSettings.LOAD_DEFAULT);
            web.setWebViewClient(new WebViewClient() {
                @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                    Log.e("GAMEHUB", "loadError " + err.getErrorCode() + " " + err.getDescription()
                            + " url=" + (req != null ? req.getUrl() : "?"));
                }
                @Override public void onPageStarted(WebView v, String url, Bitmap fav) {
                    v.evaluateJavascript(
                        "window.addEventListener('error',function(e){console.error('WINERR '+e.message+' @'+e.filename+':'+e.lineno);});"
                      + "window.addEventListener('unhandledrejection',function(e){console.error('REJ '+((e.reason&&e.reason.message)||e.reason));});", null);
                }
                @Override public void onPageFinished(WebView v, String url) {
                    v.evaluateJavascript(
                        "(function(){try{var b=document.body;var cs=b?getComputedStyle(b):null;"
                      + "return JSON.stringify({u:location.href,t:document.title,hasBody:!!b,"
                      + "cc:b?b.childElementCount:-1,tl:b?b.innerText.length:-1,"
                      + "vis:cs?cs.visibility:'',op:cs?cs.opacity:'',disp:cs?cs.display:'',"
                      + "bg:cs?cs.backgroundColor:'',hl:document.documentElement.outerHTML.length});}"
                      + "catch(e){return 'EVALERR '+e;}})()",
                        val -> Log.e("GAMEHUB", "DOM " + url + " => " + val));
                }
            });
            web.setWebChromeClient(new WebChromeClient() {
                @Override public boolean onConsoleMessage(ConsoleMessage m) {
                    Log.e("GAMEHUB", "console " + m.messageLevel() + " " + m.message()
                            + " @" + m.sourceId() + ":" + m.lineNumber());
                    return true;
                }
            });
            setContentView(web);

            if (new File(base, "index.html").exists()) {
                try {
                    server = new LocalServer(base);
                    port = server.start();
                    web.loadUrl("http://127.0.0.1:" + port + "/");
                } catch (Throwable t) {
                    // server couldn't bind — fall back to online if possible
                    web.loadUrl(isOnline() ? ONLINE_FALLBACK : "about:blank");
                }
            } else if (isOnline()) {
                web.loadUrl(ONLINE_FALLBACK);
            } else {
                web.loadData("<html><body style='background:#0b0d1a;color:#fff;"
                        + "font-family:sans-serif;padding:24px'><h2>Game Hub</h2>"
                        + "<p>The offline games aren't installed yet, and there's "
                        + "no connection right now.</p></body></html>",
                        "text/html", "utf-8");
            }
        } catch (Throwable t) {
            TextView tv = new TextView(this);
            tv.setText("Game Hub couldn't open the web view.");
            tv.setTextColor(Color.WHITE);
            tv.setBackgroundColor(Color.parseColor("#0b0d1a"));
            tv.setTextSize(18);
            tv.setPadding(48, 80, 48, 48);
            setContentView(tv);
        }

        new Thread(this::syncIfOnline).start();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (server != null) server.stop();
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else finish();
    }

    // ---------------- tiny static web server ----------------

    static class LocalServer {
        private final File root;
        private ServerSocket socket;
        private volatile boolean running;

        LocalServer(File root) { this.root = root; }

        int start() throws Exception {
            int bound = -1;
            for (int p = 8723; p <= 8733 && bound < 0; p++) {
                try { socket = new ServerSocket(p, 50, InetAddress.getByName("127.0.0.1")); bound = p; }
                catch (Exception e) { /* port taken, try next */ }
            }
            if (bound < 0) {
                socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
                bound = socket.getLocalPort();
            }
            running = true;
            Thread t = new Thread(this::acceptLoop);
            t.setDaemon(true);
            t.start();
            return bound;
        }

        void stop() {
            running = false;
            try { if (socket != null) socket.close(); } catch (Exception ignore) {}
        }

        private void acceptLoop() {
            while (running) {
                final Socket c;
                try { c = socket.accept(); }
                catch (Exception e) { break; }
                Thread t = new Thread(() -> handle(c));
                t.setDaemon(true);
                t.start();
            }
        }

        private void handle(Socket c) {
            try {
                c.setSoTimeout(15000);
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(c.getInputStream()));
                String line = in.readLine();
                if (line == null) { c.close(); return; }
                // consume the rest of the request headers
                String h; while ((h = in.readLine()) != null && !h.isEmpty()) { /* ignore */ }

                String[] parts = line.split(" ");
                String method = parts.length > 0 ? parts[0] : "GET";
                String rawPath = parts.length > 1 ? parts[1] : "/";
                int q = rawPath.indexOf('?');
                if (q >= 0) rawPath = rawPath.substring(0, q);
                int frag = rawPath.indexOf('#');
                if (frag >= 0) rawPath = rawPath.substring(0, frag);
                String path;
                try { path = URLDecoder.decode(rawPath, "UTF-8"); }
                catch (Exception e) { path = rawPath; }

                File f = resolve(path);
                OutputStream out = c.getOutputStream();
                if (f == null) {
                    byte[] body = "<h1>404</h1>".getBytes("UTF-8");
                    writeHeader(out, 404, "Not Found", "text/html; charset=utf-8", body.length);
                    out.write(body);
                } else {
                    String ct = mime(f.getName());
                    writeHeader(out, 200, "OK", ct, f.length());
                    if (!"HEAD".equalsIgnoreCase(method)) {
                        FileInputStream fis = new FileInputStream(f);
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = fis.read(buf)) > 0) out.write(buf, 0, n);
                        fis.close();
                    }
                }
                out.flush();
                c.close();
            } catch (Exception e) {
                try { c.close(); } catch (Exception ignore) {}
            }
        }

        private void writeHeader(OutputStream out, int code, String msg,
                                 String contentType, long len) throws Exception {
            StringBuilder sb = new StringBuilder();
            sb.append("HTTP/1.1 ").append(code).append(' ').append(msg).append("\r\n");
            sb.append("Content-Type: ").append(contentType).append("\r\n");
            sb.append("Content-Length: ").append(len).append("\r\n");
            sb.append("Cache-Control: no-cache\r\n");
            sb.append("Connection: close\r\n\r\n");
            out.write(sb.toString().getBytes("UTF-8"));
        }

        /** GitHub-Pages-style resolution: exact file, else dir/index.html, else path+".html". */
        private File resolve(String path) {
            try {
                if (path == null || path.isEmpty()) path = "/";
                if (path.contains("..")) return null; // traversal guard
                String rootc = root.getCanonicalPath();

                if (path.endsWith("/")) {
                    File idx = new File(root, path + "index.html");
                    return safe(idx, rootc);
                }
                File f = new File(root, path);
                if (f.isDirectory()) return safe(new File(f, "index.html"), rootc);
                if (f.isFile()) return safe(f, rootc);
                // extensionless pretty URL -> path.html
                File html = new File(root, path + ".html");
                if (html.isFile()) return safe(html, rootc);
                // maybe a directory without trailing slash
                if (f.isDirectory()) return safe(new File(f, "index.html"), rootc);
                return null;
            } catch (Exception e) { return null; }
        }

        private File safe(File f, String rootCanonical) {
            try {
                if (f.exists() && f.isFile()
                        && f.getCanonicalPath().startsWith(rootCanonical)) return f;
            } catch (Exception ignore) {}
            return null;
        }

        private String mime(String name) {
            String n = name.toLowerCase();
            if (n.endsWith(".html") || n.endsWith(".htm")) return "text/html; charset=utf-8";
            if (n.endsWith(".js") || n.endsWith(".mjs")) return "application/javascript; charset=utf-8";
            if (n.endsWith(".css")) return "text/css; charset=utf-8";
            if (n.endsWith(".json")) return "application/json; charset=utf-8";
            if (n.endsWith(".webmanifest")) return "application/manifest+json; charset=utf-8";
            if (n.endsWith(".png")) return "image/png";
            if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
            if (n.endsWith(".gif")) return "image/gif";
            if (n.endsWith(".webp")) return "image/webp";
            if (n.endsWith(".svg")) return "image/svg+xml";
            if (n.endsWith(".ico")) return "image/x-icon";
            if (n.endsWith(".woff2")) return "font/woff2";
            if (n.endsWith(".woff")) return "font/woff";
            if (n.endsWith(".ttf")) return "font/ttf";
            if (n.endsWith(".otf")) return "font/otf";
            if (n.endsWith(".mp3")) return "audio/mpeg";
            if (n.endsWith(".wav")) return "audio/wav";
            if (n.endsWith(".ogg")) return "audio/ogg";
            if (n.endsWith(".m4a")) return "audio/mp4";
            if (n.endsWith(".mp4")) return "video/mp4";
            if (n.endsWith(".webmanifest")) return "application/manifest+json";
            if (n.endsWith(".txt")) return "text/plain; charset=utf-8";
            if (n.endsWith(".xml")) return "application/xml; charset=utf-8";
            return "application/octet-stream";
        }
    }

    // ---------------- online sync (unchanged behaviour) ----------------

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
            boolean needInstall = !new File(base, "index.html").exists();
            if (!needInstall && remoteSha.equals(localSha)) return;

            File zip = new File(getCacheDir(), "gh.zip");
            if (!download(REPO_ZIP_URL, zip)) return;
            File staging = new File(Environment.getExternalStorageDirectory(), "gamehub_new");
            deleteRec(staging);
            if (!staging.mkdirs()) { zip.delete(); return; }
            if (!unzipStripTop(zip, staging)) { deleteRec(staging); zip.delete(); return; }
            zip.delete();
            if (!new File(staging, "index.html").exists()) { deleteRec(staging); return; }

            File old = new File(Environment.getExternalStorageDirectory(), "gamehub_old");
            deleteRec(old);
            if (base.exists()) base.renameTo(old);
            if (!staging.renameTo(base)) { if (old.exists()) old.renameTo(base); deleteRec(staging); return; }
            deleteRec(old);
            prefs.edit().putString("sha", remoteSha).apply();
            runOnUiThread(() -> { if (web != null && port > 0) web.reload(); });
        } catch (Throwable t) { /* leave local copy intact */ }
    }

    private String fetchRemoteSha() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(REPO_SHA_URL).openConnection();
            c.setRequestProperty("Accept", "application/vnd.github.sha");
            c.setRequestProperty("User-Agent", "AaronOS");
            c.setConnectTimeout(8000); c.setReadTimeout(8000);
            if (c.getResponseCode() != 200) return null;
            InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[256]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            String sha = bo.toString("utf-8").trim();
            return sha.isEmpty() ? null : sha;
        } catch (Throwable t) { return null; }
        finally { if (c != null) c.disconnect(); }
    }

    private boolean download(String url, File dest) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "AaronOS");
            c.setConnectTimeout(10000); c.setReadTimeout(30000);
            if (c.getResponseCode() != 200) return false;
            InputStream in = c.getInputStream();
            OutputStream out = new FileOutputStream(dest);
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close(); in.close();
            return true;
        } catch (Throwable t) { return false; }
        finally { if (c != null) c.disconnect(); }
    }

    private boolean unzipStripTop(File zip, File destRoot) {
        ZipInputStream zis = null;
        try {
            zis = new ZipInputStream(new java.io.BufferedInputStream(new FileInputStream(zip)));
            ZipEntry e; byte[] buf = new byte[65536];
            String rootc = destRoot.getCanonicalPath();
            while ((e = zis.getNextEntry()) != null) {
                String name = e.getName();
                int slash = name.indexOf('/');
                if (slash < 0) { zis.closeEntry(); continue; }
                String rel = name.substring(slash + 1);
                if (rel.isEmpty()) { zis.closeEntry(); continue; }
                File outFile = new File(destRoot, rel);
                if (!outFile.getCanonicalPath().startsWith(rootc)) { zis.closeEntry(); continue; }
                if (e.isDirectory()) { outFile.mkdirs(); }
                else {
                    File parent = outFile.getParentFile();
                    if (parent != null) parent.mkdirs();
                    OutputStream out = new FileOutputStream(outFile);
                    int n; while ((n = zis.read(buf)) > 0) out.write(buf, 0, n);
                    out.close();
                }
                zis.closeEntry();
            }
            return true;
        } catch (Throwable t) { return false; }
        finally { try { if (zis != null) zis.close(); } catch (Throwable ignore) {} }
    }

    private void deleteRec(File f) {
        try {
            if (f == null || !f.exists()) return;
            if (f.isDirectory()) { File[] k = f.listFiles(); if (k != null) for (File kk : k) deleteRec(kk); }
            f.delete();
        } catch (Throwable ignore) {}
    }
}
