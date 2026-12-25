package com.noamos.launcher;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    static class Tile { String label; String pkg; String builtin; String url; }

    private final List<Tile> tiles = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);

        // Fixed tile set — no app scanning, no icon loading (that was the memory thrash)
        add("Music",    "MUSIC",   null, null);
        add("24Six",    null,      null, "https://24six.app");
        add("Game Hub", "GAMEHUB", null, null);
        add("Audible",  null,      null, "https://www.audible.com");
        add("Settings", null,      "com.android.settings", null);

        GridView grid = findViewById(R.id.grid);
        grid.setAdapter(new TileAdapter());
        grid.setOnItemClickListener((parent, v, pos, id) -> open(tiles.get(pos)));
    }

    private void add(String label, String builtin, String pkg, String url) {
        Tile t = new Tile(); t.label = label; t.builtin = builtin; t.pkg = pkg; t.url = url;
        tiles.add(t);
    }

    @Override public void onBackPressed() { /* stay home */ }

    private void open(Tile t) {
        try {
            if ("MUSIC".equals(t.builtin)) { startActivity(new Intent(this, MusicActivity.class)); return; }
            if ("GAMEHUB".equals(t.builtin)) { startActivity(new Intent(this, GameHubActivity.class)); return; }
            if (t.url != null) {
                Intent i = new Intent(this, WebActivity.class);
                i.putExtra("url", t.url);
                startActivity(i);
                return;
            }
            if (t.pkg != null) {
                Intent i = getPackageManager().getLaunchIntentForPackage(t.pkg);
                if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
            }
        } catch (Exception e) { }
    }

    class TileAdapter extends BaseAdapter {
        public int getCount() { return tiles.size(); }
        public Object getItem(int p) { return tiles.get(p); }
        public long getItemId(int p) { return p; }
        public View getView(int pos, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) v = getLayoutInflater().inflate(R.layout.tile, parent, false);
            ((TextView) v.findViewById(R.id.label)).setText(tiles.get(pos).label);
            return v;
        }
    }
}
