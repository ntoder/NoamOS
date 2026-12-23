package com.noamos.launcher;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {

    static class App { String label; String pkg; Drawable icon; }

    private static final Set<String> ALLOW_SYSTEM = new HashSet<>(Arrays.asList(
            "com.android.settings"
    ));

    private static final Set<String> HIDE = new HashSet<>(Arrays.asList(
            "com.noamos.launcher",
            "com.teslacoilsw.launcher",
            "fr.neamar.kiss",
            "com.android.quicksearchbox",
            "com.android.email"
    ));

    private final List<App> apps = new ArrayList<>();
    private AppAdapter adapter;
    private boolean loadedOnce = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        GridView grid = findViewById(R.id.grid);
        adapter = new AppAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, pos, id) -> {
            if (pos >= 0 && pos < apps.size()) launch(apps.get(pos).pkg);
        });
        loadAppsAsync();
    }

    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); }

    @Override public void onBackPressed() { /* no-op */ }

    @Override protected void onResume() {
        super.onResume();
        if (loadedOnce) { loadedOnce = false; loadAppsAsync(); }
    }

    private void loadAppsAsync() {
        if (loadedOnce) return;
        loadedOnce = true;
        new Thread(() -> {
            final List<App> result = new ArrayList<>();
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN, null);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            try {
                for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
                    String p = ri.activityInfo.packageName;
                    if (getPackageName().equals(p)) continue;
                    if (HIDE.contains(p)) continue;
                    if (!ALLOW_SYSTEM.contains(p)) {
                        boolean isSystem = true;
                        try {
                            ApplicationInfo ai = pm.getApplicationInfo(p, 0);
                            isSystem = (ai.flags & (ApplicationInfo.FLAG_SYSTEM
                                    | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                        } catch (Exception e) { isSystem = true; }
                        if (isSystem) continue;
                    }
                    App a = new App();
                    a.pkg = p;
                    try { a.label = ri.loadLabel(pm).toString(); } catch (Exception e) { a.label = p; }
                    try { a.icon = ri.loadIcon(pm); } catch (Exception e) { }
                    result.add(a);
                }
            } catch (Exception e) { }
            Collections.sort(result, new Comparator<App>() {
                public int compare(App x, App y) { return x.label.compareToIgnoreCase(y.label); }
            });
            new Handler(Looper.getMainLooper()).post(() -> {
                apps.clear();
                App browser = new App();
                browser.label = "Browser";
                browser.pkg = "__browser__";
                try { browser.icon = getPackageManager().getApplicationIcon(getPackageName()); } catch (Exception e) { }
                apps.add(browser);
                apps.addAll(result);
                if (adapter != null) adapter.notifyDataSetChanged();
            });
        }).start();
    }

    private void launch(String pkg) {
        if ("__browser__".equals(pkg)) {
            startActivity(new Intent(this, BrowserActivity.class));
            return;
        }
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
        } catch (Exception e) { }
    }

    class AppAdapter extends BaseAdapter {
        public int getCount() { return apps.size(); }
        public Object getItem(int p) { return apps.get(p); }
        public long getItemId(int p) { return p; }
        public View getView(int pos, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) v = getLayoutInflater().inflate(R.layout.item_app, parent, false);
            App a = apps.get(pos);
            ImageView icon = v.findViewById(R.id.icon);
            TextView label = v.findViewById(R.id.label);
            icon.setImageDrawable(a.icon);
            label.setText(a.label);
            return v;
        }
    }
}
