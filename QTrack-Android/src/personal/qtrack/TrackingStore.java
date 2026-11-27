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
    public static final String TILAWA = "tilawa", HIFZ = "hifz", MURAJAA = "murajaa";
    public static final int TOTAL_SURAHS = 114, TOTAL_AYAHS = 6236, TOTAL_PAGES = 604, TOTAL_RUBS = 240;

    private static final String SAVE_KEY = "trackerState_v2";
    private static final String LEGACY_SAVE_KEY = "trackerState";

    // ---------- Increment units ----------

    public enum Unit {
        JUZ("juz", "Juz", 30),
        HIZB("hizb", "Hizb", 60),
        RUBAA("rubaa", "Rubʻ", 240),
        PAGE("page", "Page", 604),
        AYAH("ayah", "Ayah", 6236);

        public final String raw, displayName;
        public final int total;

        Unit(String raw, String displayName, int total) {
            this.raw = raw;
            this.displayName = displayName;
            this.total = total;
        }

        static Unit fromRaw(String raw) {
            for (Unit u : values()) if (u.raw.equals(raw)) return u;
            return null;
        }
    }

    public static final class Increment {
        public final Unit unit;
        public final int amount;

        public Increment(Unit unit, int amount) {
            this.unit = unit;
            this.amount = amount;
        }

        public String label() { return amount + " " + unit.displayName + (amount > 1 ? "s" : ""); }

        public Increment withUnit(Unit u) { return new Increment(u, amount); }

        public Increment withAmount(int a) { return new Increment(unit, a); }

        JSONObject toJson() throws Exception {
            return new JSONObject().put("unit", unit.raw).put("amount", amount);
        }

        static Increment fromJson(JSONObject o, Increment fallback) {
            if (o == null) return fallback;
            Unit u = Unit.fromRaw(o.optString("unit"));
            int a = o.optInt("amount", 0);
            return u == null || a < 1 ? fallback : new Increment(u, a);
        }
    }

    public static final Increment DEFAULT_TILAWA = new Increment(Unit.HIZB, 1);
    public static final Increment DEFAULT_HIFZ = new Increment(Unit.PAGE, 1);
    public static final Increment DEFAULT_MURAJAA = new Increment(Unit.RUBAA, 1);

    // ---------- State ----------

    public int tilawaValue = 1;   // 1-indexed in tilawaIncrement.unit, wraps around
    public int hifzValue = 1;     // 1-indexed in hifzIncrement.unit, advances only forward
    public int murajaaValue = 1;  // 1-indexed in murajaaIncrement.unit, wraps within memorized range
    public int salatSurah = 1;
    public int salatVerse = 1;
    public Increment tilawaIncrement = DEFAULT_TILAWA;
    public Increment hifzIncrement = DEFAULT_HIFZ;
    public Increment murajaaIncrement = DEFAULT_MURAJAA;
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

    // ---------- Persistence ----------

    private void load() {
        String s = prefs.getString(SAVE_KEY, null);
        try {
            if (s != null) {
                JSONObject o = new JSONObject(s);
                tilawaIncrement = Increment.fromJson(o.optJSONObject("tilawaIncrement"), DEFAULT_TILAWA);
                hifzIncrement = Increment.fromJson(o.optJSONObject("hifzIncrement"), DEFAULT_HIFZ);
                murajaaIncrement = Increment.fromJson(o.optJSONObject("murajaaIncrement"), DEFAULT_MURAJAA);
                tilawaValue = o.optInt("tilawaValue", 1);
                hifzValue = o.optInt("hifzValue", 1);
                murajaaValue = o.optInt("murajaaValue", 1);
                salatSurah = o.optInt("salatSurah", 1);
                salatVerse = o.optInt("salatVerse", 1);
                loadLog(o.optJSONObject("completionLog"));
            } else {
                // Carry over position and history saved by the hizb/page-only version of the app.
                String legacy = prefs.getString(LEGACY_SAVE_KEY, null);
                if (legacy == null) return;
                JSONObject o = new JSONObject(legacy);
                tilawaValue = o.optInt("tilawaHizb", 1);
                hifzValue = o.optInt("hifzPage", 1);
                murajaaValue = convert(o.optInt("murajaaHizb", 1), Unit.HIZB, Unit.RUBAA);
                loadLog(o.optJSONObject("completionLog"));
            }
        } catch (Exception ignored) { }
        tilawaValue = clamp(tilawaValue, 1, tilawaIncrement.unit.total);
        hifzValue = clamp(hifzValue, 1, hifzIncrement.unit.total);
        clampMurajaa();
        salatSurah = clamp(salatSurah, 1, TOTAL_SURAHS);
        salatVerse = clamp(salatVerse, 1, QuranData.SURAH_VERSES[salatSurah - 1]);
    }

    private void loadLog(JSONObject log) throws Exception {
        if (log == null) return;
        Iterator<String> keys = log.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            JSONArray a = log.getJSONArray(k);
            List<String> entries = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) entries.add(a.getString(i));
            completionLog.put(k, entries);
        }
    }

    private void save() {
        try {
            JSONObject o = new JSONObject();
            o.put("tilawaValue", tilawaValue);
            o.put("hifzValue", hifzValue);
            o.put("murajaaValue", murajaaValue);
            JSONObject log = new JSONObject();
            for (Map.Entry<String, List<String>> e : completionLog.entrySet()) log.put(e.getKey(), new JSONArray(e.getValue()));
            o.put("completionLog", log);
            o.put("salatSurah", salatSurah);
            o.put("salatVerse", salatVerse);
            o.put("tilawaIncrement", tilawaIncrement.toJson());
            o.put("hifzIncrement", hifzIncrement.toJson());
            o.put("murajaaIncrement", murajaaIncrement.toJson());
            prefs.edit().putString(SAVE_KEY, o.toString()).apply();
        } catch (Exception ignored) { }
    }

    // ---------- Position conversion ----------
    //
    // Rub has two exact coordinates: a start verse and a start page.
    // ayah ↔ rub uses verse-based binary search (exact).
    // page ↔ rub uses page-based binary search (exact).
    // ayah ↔ page uses VERSE_PAGE / PAGE_FIRST_* directly.
    // rub ↔ hizb ↔ juz is pure math.

    // SURAH_START[s - 1] = global index of the verse before surah s's first verse
    private static final int[] SURAH_START = new int[TOTAL_SURAHS];
    // VERSE_PAGE[global - 1] = page that global verse is on
    private static final int[] VERSE_PAGE = new int[TOTAL_AYAHS];

    static {
        int sum = 0;
        for (int s = 0; s < TOTAL_SURAHS; s++) {
            SURAH_START[s] = sum;
            sum += QuranData.SURAH_VERSES[s];
        }
        for (int p = 0; p < TOTAL_PAGES; p++) {
            int from = verseToGlobal(QuranData.PAGE_FIRST_SURAH[p], QuranData.PAGE_FIRST_AYAH[p]);
            int to = p + 1 < TOTAL_PAGES
                    ? verseToGlobal(QuranData.PAGE_FIRST_SURAH[p + 1], QuranData.PAGE_FIRST_AYAH[p + 1])
                    : TOTAL_AYAHS + 1;
            for (int g = from; g < to; g++) VERSE_PAGE[g - 1] = p + 1;
        }
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(v, hi)); }

    // Ayah (global 1-6236) → rub: binary search on rub start verses
    private static int ayahToRub(int gv) {
        int g = clamp(gv, 1, TOTAL_AYAHS);
        int lo = 0, hi = TOTAL_RUBS - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (verseToGlobal(QuranData.RUB_SURAH[mid], QuranData.RUB_AYAH[mid]) <= g) lo = mid; else hi = mid - 1;
        }
        return lo + 1;
    }

    // Page (1-604) → rub: binary search on rub start pages
    private static int pageToRub(int page) {
        int p = clamp(page, 1, TOTAL_PAGES);
        int lo = 0, hi = TOTAL_RUBS - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (QuranData.RUB_PAGE[mid] <= p) lo = mid; else hi = mid - 1;
        }
        return lo + 1;
    }

    /** Floor conversion between any two units. */
    public static int convert(int value, Unit from, Unit to) {
        if (from == to) return value;

        // ayah ↔ page: direct lookup, no rub involved
        if (from == Unit.AYAH && to == Unit.PAGE) return VERSE_PAGE[clamp(value, 1, TOTAL_AYAHS) - 1];
        if (from == Unit.PAGE && to == Unit.AYAH) {
            int p = clamp(value, 1, TOTAL_PAGES) - 1;
            return verseToGlobal(QuranData.PAGE_FIRST_SURAH[p], QuranData.PAGE_FIRST_AYAH[p]);
        }

        // Everything else pivots through rub, using verse- or page-based search depending on source
        int rub;
        switch (from) {
            case AYAH: rub = ayahToRub(value); break;
            case PAGE: rub = pageToRub(value); break;
            case RUBAA: rub = clamp(value, 1, 240); break;
            case HIZB: rub = (clamp(value, 1, 60) - 1) * 4 + 1; break;
            default: rub = (clamp(value, 1, 30) - 1) * 8 + 1; break;
        }

        int r = clamp(rub, 1, TOTAL_RUBS);
        switch (to) {
            case AYAH: return verseToGlobal(QuranData.RUB_SURAH[r - 1], QuranData.RUB_AYAH[r - 1]);
            case PAGE: return QuranData.RUB_PAGE[r - 1];
            case RUBAA: return r;
            case HIZB: return (r - 1) / 4 + 1;
            default: return (r - 1) / 8 + 1;
        }
    }

    // ---------- Verse / global-index helpers ----------

    public static int verseToGlobal(int surah, int ayah) { return SURAH_START[surah - 1] + ayah; }

    /** Returns {surah, ayah}. */
    public static int[] globalToVerse(int n) {
        int rem = Math.max(1, n);
        for (int s = 0; s < TOTAL_SURAHS; s++) {
            if (rem <= QuranData.SURAH_VERSES[s]) return new int[]{s + 1, rem};
            rem -= QuranData.SURAH_VERSES[s];
        }
        return new int[]{114, 6};
    }

    // ---------- Position display labels ----------

    public static String positionLabel(int value, Unit unit) {
        switch (unit) {
            case JUZ:
                return "Juz " + value;
            case HIZB: {
                int juz = (value - 1) / 2 + 1;
                String half = (value - 1) % 2 == 0 ? "1st" : "2nd";
                return "Hizb " + value + ", Juz " + juz + ", " + half + " half";
            }
            case RUBAA:
                return "Hizb " + ((value - 1) / 4 + 1) + ", Rubʻ " + ((value - 1) % 4 + 1);
            case PAGE:
                return "Page " + value;
            default: {
                int[] v = globalToVerse(value);
                return "Surah " + v[0] + ", Verse " + v[1];
            }
        }
    }

    // ---------- Murajaa range (how far the memorized portion extends in murajaa's unit) ----------

    public int murajaaMax() { return Math.max(1, convert(hifzValue, hifzIncrement.unit, murajaaIncrement.unit)); }

    // ---------- Completion log ----------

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

    // ---------- Tilawa (wraps around the full Quran) ----------

    public void completeTilawa() {
        logCompletion(TILAWA);
        int n = tilawaIncrement.unit.total;
        tilawaValue = ((tilawaValue - 1 + tilawaIncrement.amount) % n) + 1;
        changed();
    }

    public void undoTilawa() {
        if (!completions(new Date()).contains(TILAWA)) return;
        removeCompletion(TILAWA);
        int n = tilawaIncrement.unit.total;
        int a = tilawaIncrement.amount % n;
        tilawaValue = ((tilawaValue - 1 - a + n) % n) + 1;
        changed();
    }

    // ---------- Hifz (advances forward only, up to unit total) ----------

    public void completeHifz() {
        logCompletion(HIFZ);
        hifzValue = Math.min(hifzValue + hifzIncrement.amount, hifzIncrement.unit.total);
        clampMurajaa();
        changed();
    }

    public void undoHifz() {
        if (!completions(new Date()).contains(HIFZ)) return;
        removeCompletion(HIFZ);
        hifzValue = Math.max(hifzValue - hifzIncrement.amount, 1);
        clampMurajaa();
        changed();
    }

    // ---------- Muraja'a (wraps within memorized range) ----------

    public void completeMurajaa() {
        int m = murajaaMax();
        logCompletion(MURAJAA);
        murajaaValue = ((murajaaValue - 1 + murajaaIncrement.amount) % m) + 1;
        changed();
    }

    public void undoMurajaa() {
        if (!completions(new Date()).contains(MURAJAA)) return;
        removeCompletion(MURAJAA);
        int m = murajaaMax();
        int a = murajaaIncrement.amount % m;
        murajaaValue = ((murajaaValue - 1 - a + m) % m) + 1;
        changed();
    }

    // ---------- Manual position setters ----------

    public void setTilawaValue(int v) { tilawaValue = clamp(v, 1, tilawaIncrement.unit.total); changed(); }

    public void setHifzValue(int v) { hifzValue = clamp(v, 1, hifzIncrement.unit.total); clampMurajaa(); changed(); }

    public void setMurajaaValue(int v) { murajaaValue = clamp(v, 1, murajaaMax()); changed(); }

    private void clampMurajaa() { murajaaValue = clamp(murajaaValue, 1, murajaaMax()); }

    // ---------- Increment setters (floor-convert position to new unit on change) ----------

    public void setTilawaIncrement(Increment inc) {
        if (inc.unit != tilawaIncrement.unit) tilawaValue = convert(tilawaValue, tilawaIncrement.unit, inc.unit);
        tilawaIncrement = inc;
        changed();
    }

    public void setHifzIncrement(Increment inc) {
        if (inc.unit != hifzIncrement.unit) hifzValue = convert(hifzValue, hifzIncrement.unit, inc.unit);
        hifzIncrement = inc;
        clampMurajaa();
        changed();
    }

    public void setMurajaaIncrement(Increment inc) {
        if (inc.unit != murajaaIncrement.unit) murajaaValue = convert(murajaaValue, murajaaIncrement.unit, inc.unit);
        murajaaIncrement = inc;
        clampMurajaa();
        changed();
    }

    // ---------- Salat ----------

    public void setSalatPosition(int surah, int verse) {
        salatSurah = clamp(surah, 1, TOTAL_SURAHS);
        salatVerse = clamp(verse, 1, QuranData.SURAH_VERSES[salatSurah - 1]);
        changed();
    }
}
