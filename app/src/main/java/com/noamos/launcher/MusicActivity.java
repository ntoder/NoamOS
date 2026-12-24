package com.noamos.launcher;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class MusicActivity extends Activity {

    static class Song { String title; String path; Song(String t, String p){ title=t; path=p; } public String toString(){ return title; } }

    private final List<Song> songs = new ArrayList<>();
    private ArrayAdapter<Song> adapter;
    private MediaPlayer mp;
    private int current = -1;
    private TextView status;
    private Button playPause;
    private boolean scanning = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#101418"));

        TextView header = new TextView(this);
        header.setText("Music"); header.setTextColor(Color.WHITE); header.setTextSize(26);
        header.setPadding(32, 32, 32, 8); root.addView(header);

        status = new TextView(this);
        status.setText("Loading\u2026"); status.setTextColor(Color.parseColor("#7FD4FF"));
        status.setTextSize(16); status.setPadding(32, 0, 32, 12); root.addView(status);

        ListView list = new ListView(this);
        adapter = new ArrayAdapter<Song>(this, android.R.layout.simple_list_item_1, songs) {
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                TextView tv = (TextView) super.getView(pos, cv, parent);
                tv.setTextColor(Color.WHITE); tv.setTextSize(20); tv.setPadding(32, 24, 32, 24); return tv;
            }
        };
        list.setAdapter(adapter);
        list.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        list.setOnItemClickListener((p, v, pos, id) -> playAt(pos));
        root.addView(list);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL); controls.setPadding(16, 16, 16, 32);
        Button prev = btn("Prev"); prev.setOnClickListener(v -> playAt(current - 1));
        playPause = btn("Play"); playPause.setOnClickListener(v -> togglePlay());
        Button next = btn("Next"); next.setOnClickListener(v -> playAt(current + 1));
        Button ref = btn("Refresh"); ref.setOnClickListener(v -> startScan());
        controls.addView(prev); controls.addView(playPause); controls.addView(next); controls.addView(ref);
        root.addView(controls);

        setContentView(root);
        try {
            if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{ android.Manifest.permission.READ_EXTERNAL_STORAGE }, 1);
        } catch (Exception e) { }
        startScan();
    }

    private Button btn(String t) {
        Button b = new Button(this); b.setText(t); b.setTextSize(16);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(8, 0, 8, 0); b.setLayoutParams(lp); return b;
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) { startScan(); }

    private void startScan() {
        if (scanning) return; scanning = true; status.setText("Scanning\u2026");
        new Thread(() -> {
            final Set<String> paths = new LinkedHashSet<>();
            for (String d : new String[]{
                    "/storage/emulated/0/Music", "/storage/emulated/0/Download", "/storage/emulated/0",
                    "/sdcard/Music", "/sdcard/Download", "/sdcard" }) scan(new File(d), paths);
            try {
                ContentResolver cr = getContentResolver();
                Cursor c = cr.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        new String[]{ MediaStore.Audio.Media.DATA }, null, null, null);
                if (c != null) { while (c.moveToNext()) { String pth = c.getString(0); if (pth != null && pth.toLowerCase().endsWith(".mp3")) paths.add(pth); } c.close(); }
            } catch (Exception e) { }
            final List<Song> found = new ArrayList<>();
            for (String pth : paths) found.add(new Song(new File(pth).getName(), pth));
            new Handler(Looper.getMainLooper()).post(() -> {
                songs.clear(); songs.addAll(found); adapter.notifyDataSetChanged();
                status.setText(songs.isEmpty()
                        ? "No MP3s yet. Copy songs to the tablet, then tap Refresh."
                        : songs.size() + " songs \u2014 tap one to play.");
                scanning = false;
            });
        }).start();
    }

    private void scan(File d, Set<String> out) {
        try {
            if (d == null || !d.isDirectory()) return;
            File[] fs = d.listFiles(); if (fs == null) return;
            for (File f : fs) {
                if (f.isDirectory()) { if (!f.getName().startsWith("Android")) scan(f, out); }
                else if (f.getName().toLowerCase().endsWith(".mp3")) out.add(f.getAbsolutePath());
            }
        } catch (Exception e) { }
    }

    private void playAt(int idx) {
        if (songs.isEmpty()) return;
        if (idx < 0) idx = songs.size() - 1;
        if (idx >= songs.size()) idx = 0;
        current = idx; Song s = songs.get(idx);
        try {
            if (mp != null) mp.reset(); else mp = new MediaPlayer();
            mp.setDataSource(s.path); mp.prepare(); mp.start();
            mp.setOnCompletionListener(m -> playAt(current + 1));
            status.setText("Playing: " + s.title); playPause.setText("Pause");
        } catch (Exception e) { status.setText("Can't play: " + s.title); }
    }

    private void togglePlay() {
        if (mp == null) { if (!songs.isEmpty()) playAt(current < 0 ? 0 : current); return; }
        if (mp.isPlaying()) { mp.pause(); playPause.setText("Play"); }
        else { mp.start(); playPause.setText("Pause"); }
    }

    @Override protected void onDestroy() { super.onDestroy(); if (mp != null) { mp.release(); mp = null; } }
}
