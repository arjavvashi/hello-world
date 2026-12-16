package com.eyeredness.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Keeps past measurements on the phone (app-private storage). */
public final class HistoryStore {

    public static final class Entry {
        public long time;
        public String eye;
        public int score;
        public float meanA;
        public float vesselPercent;
    }

    private static final String PREFS = "history";
    private static final String KEY = "entries";
    private final SharedPreferences prefs;

    public HistoryStore(Context ctx) {
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Newest first. */
    public List<Entry> load() {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY, "[]"));
            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject o = arr.getJSONObject(i);
                Entry e = new Entry();
                e.time = o.getLong("t");
                e.eye = o.getString("eye");
                e.score = o.getInt("score");
                e.meanA = (float) o.getDouble("a");
                e.vesselPercent = (float) o.getDouble("v");
                out.add(e);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    public void add(String eye, RednessAnalyzer.Result r) {
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY, "[]"));
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("eye", eye);
            o.put("score", r.score);
            o.put("a", r.meanA);
            o.put("v", r.vesselPercent);
            arr.put(o);
            prefs.edit().putString(KEY, arr.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    /** Latest saved entry for that eye, or null. */
    public Entry latest(String eye) {
        for (Entry e : load()) if (e.eye.equals(eye)) return e;
        return null;
    }

    public void clear() {
        prefs.edit().remove(KEY).apply();
    }
}
