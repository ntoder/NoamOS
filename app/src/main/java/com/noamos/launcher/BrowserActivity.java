package com.noamos.launcher;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.LinearLayout;

public class BrowserActivity extends Activity {

    private WebView web;
    private EditText bar;
    private static final String HOME = "https://www.google.com";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B0B0F);

        bar = new EditText(this);
        bar.setSingleLine(true);
        bar.setHint("Search or type a web address");
        bar.setTextColor(0xFFFFFFFF);
        bar.setHintTextColor(0xFF888888);
        bar.setImeOptions(EditorInfo.IME_ACTION_GO);
        bar.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.getSettings().setUseWideViewPort(true);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        root.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        bar.setOnEditorActionListener((v, actionId, event) -> { go(); return true; });
        bar.setText(HOME);
        web.loadUrl(HOME);
    }

    private void go() {
        String t = bar.getText().toString().trim();
        if (t.isEmpty()) return;
        if (t.contains(" ") || !t.contains(".")) {
            web.loadUrl("https://www.google.com/search?q=" + Uri.encode(t));
        } else {
            if (!t.startsWith("http://") && !t.startsWith("https://")) t = "https://" + t;
            web.loadUrl(t);
        }
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
