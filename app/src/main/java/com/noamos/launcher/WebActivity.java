package com.noamos.launcher;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

public class WebActivity extends Activity {
    private WebView web;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String url = getIntent().getStringExtra("url");
        if (url == null) url = "https://noamtoder.com";
        try {
            web = new WebView(this);
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setCacheMode(WebSettings.LOAD_DEFAULT);
            web.setWebViewClient(new WebViewClient());
            setContentView(web);
            web.loadUrl(url);
        } catch (Throwable t) {
            TextView tv = new TextView(this);
            tv.setText("Web view isn't installed on this tablet yet.\n\n" + url
                    + "\n\nWe'll add a web engine so this opens.");
            tv.setTextColor(Color.WHITE);
            tv.setBackgroundColor(Color.parseColor("#101418"));
            tv.setTextSize(18);
            tv.setPadding(48, 80, 48, 48);
            setContentView(tv);
        }
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else finish();
    }
}
