package personal.qtrack;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.icu.text.DateFormat;
import android.icu.util.Calendar;
import android.icu.util.IslamicCalendar;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.function.IntConsumer;

/** Android port of QTrack (SwiftUI): Today / Calendar / Settings tabs over TrackingStore. */
public class MainActivity extends Activity {
    static final int BLUE = 0xFF007AFF, GREEN = 0xFF34C759, ORANGE = 0xFFFF9500;
    static final int BG = 0xFFF2F2F7, CARD = 0xFFFFFFFF, TEXT = 0xFF1C1C1E;
    static final int SECONDARY = 0xFF8E8E93, GRAY = 0xFFC7C7CC, DIVIDER = 0xFFE5E5EA;
    static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    static final String NL = String.valueOf((char) 10);

    private TrackingStore store;
    private FrameLayout content;
    private final TextView[] tabs = new TextView[3];
    private int currentTab = 0;
    private int hYear, hMonth;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new TrackingStore(this);
        store.addListener(this::render);
        IslamicCalendar now = hijri();
        now.setTime(new Date());
        hYear = now.get(Calendar.YEAR);
        hMonth = now.get(Calendar.MONTH);
        if (saved != null) {
            currentTab = saved.getInt("tab", 0);
            hYear = saved.getInt("hYear", hYear);
            hMonth = saved.getInt("hMonth", hMonth);
        }
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(CARD);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        LinearLayout root = vertical();
        root.setBackgroundColor(BG);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        View div = new View(this);
        div.setBackgroundColor(DIVIDER);
        root.addView(div, new LinearLayout.LayoutParams(MATCH, 1));
        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(CARD);
        nav.setPadding(0, dp(6), 0, dp(6));
        String[] names = {"✓" + NL + "Today", "▦" + NL + "Calendar", "☰" + NL + "Settings"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(names[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(12);
            t.setPadding(0, dp(4), 0, dp(4));
            t.setOnClickListener(v -> { currentTab = idx; render(); });
            tabs[i] = t;
            nav.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
        root.addView(nav, new LinearLayout.LayoutParams(MATCH, WRAP));
        setContentView(root);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", currentTab);
        out.putInt("hYear", hYear);
        out.putInt("hMonth", hMonth);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        if (content == null) return;
        for (int i = 0; i < 3; i++) {
            tabs[i].setTextColor(i == currentTab ? BLUE : SECONDARY);
            tabs[i].setTypeface(i == currentTab ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        int scrollY = 0;
        if (content.getChildCount() > 0 && Integer.valueOf(currentTab).equals(content.getTag())) {
            scrollY = content.getChildAt(0).getScrollY();
        }
        content.removeAllViews();
        final View v = currentTab == 0 ? buildToday() : currentTab == 1 ? buildCalendar() : buildSettings();
        content.addView(v, new FrameLayout.LayoutParams(MATCH, MATCH));
        content.setTag(currentTab);
        final int y = scrollY;
        if (y > 0) v.post(() -> v.scrollTo(0, y));
    }

    // ---------- Today ----------

    private View buildToday() {
        LinearLayout col = column("QTrack");
        Set<String> done = store.completions(new Date());
        section(col, "Tilawa (Reading)", "1 hizb per day, cycling through the entire Quran",
                trackerRow("Read Hizb " + store.tilawaHizb + " of 60", tilawaJuzInfo(), done.contains(TrackingStore.TILAWA), BLUE, store::completeTilawa, store::undoTilawa));
        section(col, "Hifz (Memorization)", "1 page per day",
                trackerRow("Memorize Page " + store.hifzPage + " of 604", "Juz " + (((store.hifzPage - 1) / 20) + 1), done.contains(TrackingStore.HIFZ), GREEN, store::completeHifz, store::undoHifz));
        View murajaa = store.totalHizbMemorized > 0
                ? trackerRow("Review Hizb " + store.murajaaHizb + " of " + store.totalHizbMemorized, "Looping over memorized portion", done.contains(TrackingStore.MURAJAA), ORANGE, store::completeMurajaa, store::undoMurajaa)
                : textRow("Start memorizing to unlock review tracking", SECONDARY);
        section(col, "Muraja'a (Review)", "1 hizb per day, cycling over what you've memorized", murajaa);
        section(col, "Progress", null,
                progressRow("Tilawa cycle", store.tilawaHizb - 1, TrackingStore.TOTAL_HIZBS),
                progressRow("Pages memorized", store.hifzPage - 1, TrackingStore.TOTAL_PAGES));
        return scroll(col);
    }

    private String tilawaJuzInfo() {
        int juz = ((store.tilawaHizb - 1) / 2) + 1;
        String half = (store.tilawaHizb - 1) % 2 == 0 ? "1st" : "2nd";
        return "Juz " + juz + ", " + half + " half";
    }

    private View trackerRow(String title, String subtitle, boolean done, int tint, Runnable action, Runnable undo) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(12), dp(12));
        row.setMinimumHeight(dp(64));
        if (done) row.setBackgroundColor(withAlpha(tint, 0.12f));
        LinearLayout texts = vertical();
        texts.addView(text(title, 17, TEXT, false));
        TextView st = text(subtitle, 13, SECONDARY, false);
        st.setPadding(0, dp(2), 0, 0);
        texts.addView(st);
        row.addView(texts, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView icon = new TextView(this);
        icon.setGravity(Gravity.CENTER);
        icon.setTextSize(16);
        icon.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        if (done) {
            g.setColor(tint);
            icon.setText("✓");
            icon.setTextColor(Color.WHITE);
        } else {
            g.setColor(Color.TRANSPARENT);
            g.setStroke(dp(2), GRAY);
        }
        icon.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(32), dp(32));
        lp.setMargins(dp(8), 0, dp(4), 0);
        row.addView(icon, lp);
        row.setOnClickListener(v -> flashThen(row, icon, action));
        icon.setOnClickListener(v -> { if (done) undo.run(); else flashThen(row, icon, action); });
        return row;
    }

    private void flashThen(View row, TextView icon, Runnable action) {
        row.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        row.setEnabled(false);
        icon.setEnabled(false);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(GREEN);
        icon.setBackground(g);
        icon.setText("✓");
        icon.setTextColor(Color.WHITE);
        icon.animate().scaleX(1.25f).scaleY(1.25f).setDuration(150).withEndAction(() ->
                icon.animate().scaleX(1f).scaleY(1f).setDuration(150).withEndAction(action).start()).start();
    }

    private View progressRow(String label, int value, int total) {
        LinearLayout col = vertical();
        col.setPadding(dp(16), dp(12), dp(16), dp(14));
        LinearLayout top = new LinearLayout(this);
        top.addView(text(label, 17, TEXT, false), new LinearLayout.LayoutParams(0, WRAP, 1f));
        top.addView(text(value + "/" + total, 17, SECONDARY, false));
        col.addView(top);
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(total);
        pb.setProgress(value);
        pb.setProgressTintList(ColorStateList.valueOf(BLUE));
        pb.setProgressBackgroundTintList(ColorStateList.valueOf(DIVIDER));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.setMargins(0, dp(8), 0, 0);
        col.addView(pb, lp);
        return col;
    }

    // ---------- Calendar ----------

    private IslamicCalendar hijri() {
        IslamicCalendar c = new IslamicCalendar();
        c.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_CIVIL);
        return c;
    }

    private IslamicCalendar firstOfDisplayedMonth() {
        IslamicCalendar c = hijri();
        c.clear();
        c.set(Calendar.YEAR, hYear);
        c.set(Calendar.MONTH, hMonth);
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 12);
        return c;
    }

    private void shiftMonth(int offset) {
        IslamicCalendar c = firstOfDisplayedMonth();
        c.add(Calendar.MONTH, offset);
        hYear = c.get(Calendar.YEAR);
        hMonth = c.get(Calendar.MONTH);
        render();
    }

    private View buildCalendar() {
        LinearLayout col = column("Progress");
        LinearLayout panel = vertical();
        panel.setBackground(rounded(CARD, 12));
        panel.setPadding(dp(12), dp(8), dp(12), dp(16));

        IslamicCalendar c = firstOfDisplayedMonth();
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(chevron("‹", -1), new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView title = text(DateFormat.getPatternInstance(c, "yMMMM", Locale.getDefault()).format(c.getTime()), 17, TEXT, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1f));
        header.addView(chevron("›", 1), new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(header);

        LinearLayout week = new LinearLayout(this);
        String[] symbols = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
        for (String s : symbols) {
            TextView t = text(s, 11, SECONDARY, false);
            t.setGravity(Gravity.CENTER);
            week.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        wlp.setMargins(0, dp(8), 0, dp(4));
        panel.addView(week, wlp);

        int lead = c.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY;
        int days = c.getActualMaximum(Calendar.DAY_OF_MONTH);
        String todayKey = TrackingStore.key(new Date());
        int cells = ((lead + days + 6) / 7) * 7;
        LinearLayout row = null;
        for (int i = 0; i < cells; i++) {
            if (i % 7 == 0) {
                row = new LinearLayout(this);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
                rlp.setMargins(0, dp(8), 0, 0);
                panel.addView(row, rlp);
            }
            int day = i - lead + 1;
            View cell;
            if (day >= 1 && day <= days) {
                c.set(Calendar.DAY_OF_MONTH, day);
                cell = dayCell(day, c.getTime(), todayKey);
            } else {
                cell = new View(this);
            }
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(42), 1f);
            clp.setMargins(dp(2), 0, dp(2), 0);
            row.addView(cell, clp);
        }
        col.addView(panel, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout legend = new LinearLayout(this);
        legend.setGravity(Gravity.CENTER);
        legend.setPadding(0, dp(16), 0, 0);
        legend.addView(legendItem(BLUE, "Tilawa"));
        legend.addView(legendItem(GREEN, "Hifz"));
        legend.addView(legendItem(ORANGE, "Muraja'a"));
        col.addView(legend, new LinearLayout.LayoutParams(MATCH, WRAP));
        return scroll(col);
    }

    private TextView chevron(String s, int offset) {
        TextView t = text(s, 30, BLUE, false);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(v -> shiftMonth(offset));
        return t;
    }

    private View dayCell(int day, Date date, String todayKey) {
        boolean isToday = TrackingStore.key(date).equals(todayKey);
        Set<String> done = store.completions(date);
        LinearLayout cell = vertical();
        cell.setGravity(Gravity.CENTER);
        if (isToday) cell.setBackground(rounded(withAlpha(BLUE, 0.1f), 6));
        TextView t = text(String.valueOf(day), 13, isToday ? TEXT : SECONDARY, isToday);
        t.setGravity(Gravity.CENTER);
        cell.addView(t);
        LinearLayout dots = new LinearLayout(this);
        dots.setGravity(Gravity.CENTER);
        dots.addView(dot(done.contains(TrackingStore.TILAWA) ? BLUE : 0, 6));
        dots.addView(dot(done.contains(TrackingStore.HIFZ) ? GREEN : 0, 6));
        dots.addView(dot(done.contains(TrackingStore.MURAJAA) ? ORANGE : 0, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
        lp.setMargins(0, dp(2), 0, 0);
        cell.addView(dots, lp);
        return cell;
    }

    private View legendItem(int color, String label) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(dp(8), 0, dp(8), 0);
        l.addView(dot(color, 8));
        TextView t = text(label, 12, TEXT, false);
        t.setPadding(dp(4), 0, 0, 0);
        l.addView(t);
        return l;
    }

    // ---------- Settings ----------

    private View buildSettings() {
        LinearLayout col = column("Settings");
        section(col, "Tilawa (Reading)", null,
                textRow("Current: Hizb " + store.tilawaHizb + " of 60", TEXT),
                inputRow("Hizb (1-60)", store::setTilawaHizb));
        section(col, "Hifz (Memorization)", "This also updates the muraja'a range (" + store.totalHizbMemorized + " hizb memorized)",
                textRow("Current: Page " + store.hifzPage + " of 604", TEXT),
                inputRow("Page (1-604)", store::setHifzPage));
        if (store.totalHizbMemorized > 0) {
            section(col, "Muraja'a (Review)", null,
                    textRow("Current: Hizb " + store.murajaaHizb + " of " + store.totalHizbMemorized, TEXT),
                    inputRow("Hizb (1-" + store.totalHizbMemorized + ")", store::setMurajaaHizb));
        } else {
            section(col, "Muraja'a (Review)", null, textRow("No memorized portion yet", SECONDARY));
        }
        return scroll(col);
    }

    private View inputRow(String hint, IntConsumer setter) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(6), dp(12), dp(6));
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setSingleLine(true);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setTextSize(17);
        e.setBackground(null);
        row.addView(e, new LinearLayout.LayoutParams(0, WRAP, 1f));
        Button b = new Button(this);
        b.setText("Set");
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        b.setBackground(rounded(BLUE, 8));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(18), dp(8), dp(18), dp(8));
        b.setStateListAnimator(null);
        Runnable submit = () -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(e.getWindowToken(), 0);
            String s = e.getText().toString().trim();
            if (s.isEmpty()) return;
            try { setter.accept(Integer.parseInt(s)); } catch (NumberFormatException ignored) { }
        };
        b.setOnClickListener(v -> submit.run());
        e.setOnEditorActionListener((v, id, ev) -> { submit.run(); return true; });
        row.addView(b, new LinearLayout.LayoutParams(WRAP, WRAP));
        return row;
    }

    // ---------- helpers ----------

    private void section(LinearLayout parent, String header, String footer, View... rows) {
        TextView h = text(header.toUpperCase(Locale.ROOT), 13, SECONDARY, false);
        h.setPadding(dp(16), dp(18), dp(16), dp(6));
        parent.addView(h);
        LinearLayout card = vertical();
        card.setBackground(rounded(CARD, 12));
        card.setClipToOutline(true);
        for (int i = 0; i < rows.length; i++) {
            if (i > 0) {
                View d = new View(this);
                d.setBackgroundColor(DIVIDER);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, 1);
                lp.setMargins(dp(16), 0, 0, 0);
                card.addView(d, lp);
            }
            card.addView(rows[i], new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        parent.addView(card, new LinearLayout.LayoutParams(MATCH, WRAP));
        if (footer != null) {
            TextView f = text(footer, 13, SECONDARY, false);
            f.setPadding(dp(16), dp(6), dp(16), 0);
            parent.addView(f);
        }
    }

    private TextView textRow(String s, int color) {
        TextView t = text(s, 17, color, false);
        t.setPadding(dp(16), dp(14), dp(16), dp(14));
        return t;
    }

    private LinearLayout column(String title) {
        LinearLayout col = vertical();
        col.setPadding(dp(16), dp(8), dp(16), dp(24));
        TextView t = text(title, 32, TEXT, true);
        t.setPadding(dp(4), dp(12), 0, dp(4));
        col.addView(t);
        return col;
    }

    private ScrollView scroll(View v) {
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.addView(v);
        return s;
    }

    private View dot(int color, int sizeDp) {
        View v = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        v.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        lp.setMargins(dp(1), 0, dp(1), 0);
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private static int withAlpha(int color, float a) { return (Math.round(a * 255) << 24) | (color & 0x00FFFFFF); }
}
