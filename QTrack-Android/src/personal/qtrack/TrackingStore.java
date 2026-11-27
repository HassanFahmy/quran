package personal.qtrack;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Port of TrackingStore.swift: same state, same rules, persisted as the same JSON shape. */
public class TrackingStore {
    public static final int TOTAL_HIZBS = 60;
    public static final int TOTAL_PAGES = 604;
    public static final int PAGES_PER_HIZB = 10;
    public static final String TILAWA = "tilawa", HIFZ = "hifz", MURAJAA = "murajaa";

    public int tilawaHizb = 1;
    public int hifzPage = 1;
    public int murajaaHizb = 1;
    public int totalHizbMemorized = 0;
    private final Map<String, List<String>> completionLog = new HashMap<>();

    private final SharedPreferences prefs;
    private final List<Runnable> listeners = new ArrayList<>();

    public TrackingStore(Context context) {
        prefs = context.getSharedPreferences("qtrack", Context.MODE_PRIVATE);
        load();
    }

    public void addListener(Runnable r) { listeners.add(r); }

    private void changed() {
        save();
        for (Runnable r : new ArrayList<>(listeners)) r.run();
    }

    private void load() {
        String s = prefs.getString("trackerState", null);
        if (s == null) return;
        try {
            JSONObject o = new JSONObject(s);
            tilawaHizb = o.optInt("tilawaHizb", 1);
            hifzPage = o.optInt("hifzPage", 1);
            murajaaHizb = o.optInt("murajaaHizb", 1);
            totalHizbMemorized = o.optInt("totalHizbMemorized", 0);
            JSONObject log = o.optJSONObject("completionLog");
            if (log != null) {
                Iterator<String> keys = log.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    JSONArray a = log.getJSONArray(k);
                    List<String> entries = new ArrayList<>();
                    for (int i = 0; i < a.length(); i++) entries.add(a.getString(i));
                    completionLog.put(k, entries);
                }
            }
        } catch (Exception ignored) { }
    }

    private void save() {
        try {
            JSONObject o = new JSONObject();
            o.put("tilawaHizb", tilawaHizb);
            o.put("hifzPage", hifzPage);
            o.put("murajaaHizb", murajaaHizb);
            o.put("totalHizbMemorized", totalHizbMemorized);
            JSONObject log = new JSONObject();
            for (Map.Entry<String, List<String>> e : completionLog.entrySet()) log.put(e.getKey(), new JSONArray(e.getValue()));
            o.put("completionLog", log);
            prefs.edit().putString("trackerState", o.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static String key(Date d) { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d); }

    private String today() { return key(new Date()); }

    public Set<String> completions(Date d) {
        List<String> e = completionLog.get(key(d));
        return e == null ? new HashSet<String>() : new HashSet<>(e);
    }

    private void logCompletion(String type) {
        List<String> e = completionLog.get(today());
        if (e == null) { e = new ArrayList<>(); completionLog.put(today(), e); }
        e.add(type);
    }

    private void removeCompletion(String type) {
        List<String> e = completionLog.get(today());
        if (e != null) e.remove(type);
    }

    // Tilawa
    public void completeTilawa() { logCompletion(TILAWA); tilawaHizb = (tilawaHizb % TOTAL_HIZBS) + 1; changed(); }

    public void undoTilawa() {
        if (!completions(new Date()).contains(TILAWA)) return;
        removeCompletion(TILAWA);
        tilawaHizb = tilawaHizb == 1 ? TOTAL_HIZBS : tilawaHizb - 1;
        changed();
    }

    // Hifz
    public void completeHifz() { logCompletion(HIFZ); if (hifzPage < TOTAL_PAGES) hifzPage++; updateMurajaaRange(); changed(); }

    public void undoHifz() {
        if (!completions(new Date()).contains(HIFZ)) return;
        removeCompletion(HIFZ);
        if (hifzPage > 1) hifzPage--;
        updateMurajaaRange();
        changed();
    }

    private void updateMurajaaRange() {
        int memorizedPages = hifzPage - 1;
        totalHizbMemorized = Math.max(memorizedPages / PAGES_PER_HIZB, 1);
        if (murajaaHizb > totalHizbMemorized) murajaaHizb = 1;
    }

    // Muraja'a
    public void completeMurajaa() {
        if (totalHizbMemorized <= 0) return;
        logCompletion(MURAJAA);
        murajaaHizb = (murajaaHizb % totalHizbMemorized) + 1;
        changed();
    }

    public void undoMurajaa() {
        if (!completions(new Date()).contains(MURAJAA) || totalHizbMemorized <= 0) return;
        removeCompletion(MURAJAA);
        murajaaHizb = murajaaHizb == 1 ? totalHizbMemorized : murajaaHizb - 1;
        changed();
    }

    // Manual setters
    public void setTilawaHizb(int v) { tilawaHizb = Math.max(1, Math.min(v, TOTAL_HIZBS)); changed(); }

    public void setHifzPage(int v) { hifzPage = Math.max(1, Math.min(v, TOTAL_PAGES)); updateMurajaaRange(); changed(); }

    public void setMurajaaHizb(int v) {
        if (totalHizbMemorized <= 0) return;
        murajaaHizb = Math.max(1, Math.min(v, totalHizbMemorized));
        changed();
    }
}
