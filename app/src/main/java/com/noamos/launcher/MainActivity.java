package com.noamos.launcher;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {

    static class Tile { String label; String pkg; String builtin; String url; Drawable icon; }

    private static final Set<String> ALLOW_SYSTEM = new HashSet<>(Arrays.asList(
            "com.android.settings"));
    private static final Set<String> HIDE = new HashSet<>(Arrays.asList("com.noamos.launcher"));

    private final List<Tile> tiles = new ArrayList<>();
    private TileAdapter adapter;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0E1116"));

        TextView header = new TextView(this);
        header.setText("AaronOS");
        header.setTextColor(Color.WHITE);
        header.setTextSize(28);
        header.setPadding(40, 40, 40, 20);
        root.addView(header);

        GridView grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setPadding(24, 8, 24, 24);
        grid.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        adapter = new TileAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> open(tiles.get(pos)));
        root.addView(grid);

        setContentView(root);

        // Built-in tiles appear instantly (no waiting on the package scan)
        Tile music = new Tile(); music.label = "Music";    music.builtin = "MUSIC";                  tiles.add(music);
        Tile six   = new Tile(); six.label   = "24Six";    six.url   = "https://24six.app";           tiles.add(six);
        Tile games = new Tile(); games.label = "Game Hub"; games.url = "https://noamtoder.com";      tiles.add(games);
        Tile aud   = new Tile(); aud.label   = "Audible";  aud.url   = "https://www.audible.com";     tiles.add(aud);
        adapter.notifyDataSetChanged();

        loadAppsAsync();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); }

    @Override public void onBackPressed() { /* stay on the home screen */ }

    private void open(Tile t) {
        try {
            if ("MUSIC".equals(t.builtin)) { startActivity(new Intent(this, MusicActivity.class)); return; }
            if (t.url != null) {
                Intent i = new Intent(this, WebActivity.class);
                i.putExtra("url", t.url);
                startActivity(i);
                return;
            }
            Intent i = getPackageManager().getLaunchIntentForPackage(t.pkg);
            if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
        } catch (Exception e) { }
    }

    private boolean loaded = false;
    private void loadAppsAsync() {
        if (loaded) return;
        loaded = true;
        new Thread(() -> {
            final List<Tile> appTiles = new ArrayList<>();
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN, null);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            try {
                for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
                    String p = ri.activityInfo.packageName;
                    if (getPackageName().equals(p) || HIDE.contains(p)) continue;
                    if (!ALLOW_SYSTEM.contains(p)) {
                        boolean sys = true;
                        try {
                            ApplicationInfo ai = pm.getApplicationInfo(p, 0);
                            sys = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                        } catch (Exception e) { }
                        if (sys) continue;
                    }
                    Tile t = new Tile(); t.pkg = p;
                    try { t.label = ri.loadLabel(pm).toString(); } catch (Exception e) { t.label = p; }
                    try { t.icon = ri.loadIcon(pm); } catch (Exception e) { }
                    appTiles.add(t);
                }
            } catch (Exception e) { }
            new Handler(Looper.getMainLooper()).post(() -> {
                tiles.addAll(appTiles);
                adapter.notifyDataSetChanged();
            });
        }).start();
    }

    class TileAdapter extends BaseAdapter {
        public int getCount() { return tiles.size(); }
        public Object getItem(int p) { return tiles.get(p); }
        public long getItemId(int p) { return p; }
        public View getView(int pos, View cv, ViewGroup parent) {
            LinearLayout cell = new LinearLayout(MainActivity.this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(16, 32, 16, 32);
            Tile t = tiles.get(pos);
            ImageView iv = new ImageView(MainActivity.this);
            iv.setLayoutParams(new LinearLayout.LayoutParams(140, 140));
            if (t.icon != null) iv.setImageDrawable(t.icon);
            else iv.setBackgroundColor(Color.parseColor("#2A3340"));
            TextView tv = new TextView(MainActivity.this);
            tv.setText(t.label);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(16);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, 12, 0, 0);
            cell.addView(iv);
            cell.addView(tv);
            return cell;
        }
    }
}
