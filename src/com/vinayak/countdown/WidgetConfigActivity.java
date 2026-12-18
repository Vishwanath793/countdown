package com.vinayak.countdown;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Opens when a widget is added (or tapped, if set to "Widget settings"): pick a countdown and style it. */
public class WidgetConfigActivity extends Activity {
    private static final int BG = 0xff0f1115, SURFACE = 0xff161a24, SURFACE2 = 0xff252b3a,
            TEXT = 0xffe8ebf1, MUTED = 0xff9aa3b5, FAINT = 0xff6b7385, ACCENT = 0xff7c9cff;

    private int widgetId;
    private CountdownWidget.Cfg cfg;
    private JSONObject data;
    private JSONArray items;
    private View dashOpts;
    private FrameLayout previewHost;
    private float dp;

    private interface Pick {
        void on(String value);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }
        boolean existing = CountdownWidget.hasCfg(this, widgetId);
        cfg = CountdownWidget.load(this, widgetId);
        data = CountdownWidget.loadData(this);
        items = CountdownWidget.items(data);
        dp = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        TextView h = text(existing ? "Widget settings" : "Customize widget", 22, TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(px(20), px(18), px(20), px(12));
        root.addView(h);

        // preview on a fake wallpaper, so background opacity is visible
        FrameLayout wall = new FrameLayout(this);
        GradientDrawable wp = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xff34497e, 0xff7b4a74, 0xffc0745a});
        wp.setCornerRadius(px(20));
        wall.setBackground(wp);
        wall.setPadding(px(28), px(22), px(28), px(22));
        previewHost = new FrameLayout(this);
        wall.addView(previewHost, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(previewH())));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wl.setMargins(px(20), 0, px(20), px(6));
        root.addView(wall, wl);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(px(20), 0, px(20), px(16));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // ---- countdown ----
        body.addView(label("Countdown"));
        body.addView(countdownList());

        // ---- layout & dashboard sections ----
        body.addView(label("Layout"));
        body.addView(seg(new String[]{"Dashboard", "Simple"}, new String[]{"dash", "simple"}, cfg.layout, new Pick() {
            public void on(String v) { cfg.layout = v; }
        }));
        LinearLayout dash = new LinearLayout(this);
        dash.setOrientation(LinearLayout.VERTICAL);
        dash.addView(hint("Dashboard fills the space under the countdown with more info. Make the widget bigger to see more rows."));
        dash.addView(label("Dashboard shows"));
        dash.addView(toggle("Today line", cfg.secToday, new Pick() {
            public void on(String v) { cfg.secToday = "1".equals(v); }
        }));
        dash.addView(chips(new String[]{"Focus", "Day %", "Year %", "Bedtime"},
                new boolean[]{cfg.chipFocus, cfg.chipDay, cfg.chipYear, cfg.chipSleep}, new Pick() {
                    public void on(String v) {
                        int i = v.charAt(0) - '0';
                        boolean on = v.charAt(1) == '1';
                        if (i == 0) cfg.chipFocus = on;
                        else if (i == 1) cfg.chipDay = on;
                        else if (i == 2) cfg.chipYear = on;
                        else cfg.chipSleep = on;
                    }
                }));
        dash.addView(toggle("Up next countdowns", cfg.secUp, new Pick() {
            public void on(String v) { cfg.secUp = "1".equals(v); }
        }));
        dash.addView(toggle("Tasks: overdue, today, My Day, starred", cfg.secTasks, new Pick() {
            public void on(String v) { cfg.secTasks = "1".equals(v); }
        }));
        dashOpts = dash;
        body.addView(dash);

        // ---- style ----
        body.addView(label("Style"));
        List<String> sl = new ArrayList<>(), sv = new ArrayList<>();
        sl.add("Days"); sv.add("days");
        sl.add("D·H·M"); sv.add("dhm");
        if (CountdownWidget.liveSupported()) { sl.add("Live"); sv.add("live"); }
        sl.add("Percent"); sv.add("pct");
        if (!sv.contains(cfg.style)) cfg.style = "days";
        body.addView(seg(sl.toArray(new String[0]), sv.toArray(new String[0]), cfg.style, new Pick() {
            public void on(String v) { cfg.style = v; }
        }));
        body.addView(hint("Days: the biggest unit left · D·H·M: days, hours & minutes"
                + (CountdownWidget.liveSupported() ? " · Live: ticking seconds" : "") + " · Percent: how far along"));

        // ---- theme ----
        body.addView(label("Background"));
        body.addView(seg(new String[]{"Dark", "Black", "Light", "Color"}, new String[]{"dark", "black", "light", "color"}, cfg.theme, new Pick() {
            public void on(String v) { cfg.theme = v; }
        }));
        body.addView(opacityRow());

        // ---- accent color ----
        body.addView(label("Color"));
        body.addView(swatches());

        // ---- shape & size ----
        body.addView(label("Corners"));
        body.addView(seg(new String[]{"Square", "Rounded", "Round"}, new String[]{"0", "1", "2"}, String.valueOf(cfg.corners), new Pick() {
            public void on(String v) { cfg.corners = Integer.parseInt(v); }
        }));
        body.addView(label("Text size"));
        body.addView(seg(new String[]{"Small", "Normal", "Large"}, new String[]{"0", "1", "2"}, String.valueOf(cfg.size), new Pick() {
            public void on(String v) { cfg.size = Integer.parseInt(v); }
        }));

        // ---- what to show ----
        body.addView(label("Countdown shows"));
        body.addView(toggle("Countdown name", cfg.showName, new Pick() {
            public void on(String v) { cfg.showName = "1".equals(v); }
        }));
        body.addView(toggle("Date & time", cfg.showDate, new Pick() {
            public void on(String v) { cfg.showDate = "1".equals(v); }
        }));
        body.addView(toggle("Progress bar", cfg.showBar, new Pick() {
            public void on(String v) { cfg.showBar = "1".equals(v); }
        }));

        // ---- tap ----
        body.addView(label("When tapped"));
        body.addView(seg(new String[]{"Open countdown", "Widget settings"}, new String[]{"open", "settings"}, cfg.tap, new Pick() {
            public void on(String v) { cfg.tap = v; }
        }));
        body.addView(hint("Pick “Widget settings” to come back here and restyle it later."));

        // ---- save ----
        TextView save = text(existing ? "Save" : "Add widget", 16, 0xff0b0d12);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setGravity(Gravity.CENTER);
        save.setBackground(round(ACCENT, 16));
        save.setPadding(0, px(15), 0, px(15));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.setMargins(px(20), px(8), px(20), px(16));
        root.addView(save, bl);
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View view) { done(); }
        });

        setContentView(root);
        refresh();
    }

    private void done() {
        CountdownWidget.save(this, widgetId, cfg);
        CountdownWidget.updateAll(this);
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
        finish();
    }

    /** Preview height in dp: a short card for Simple, a taller one for Dashboard. */
    private int previewH() {
        return "dash".equals(cfg.layout) ? 250 : 128;
    }

    /** Re-render the real widget views into the preview box. */
    private void refresh() {
        int h = previewH();
        if (previewHost.getLayoutParams() != null && previewHost.getLayoutParams().height != px(h)) {
            previewHost.getLayoutParams().height = px(h);
            previewHost.requestLayout();
        }
        if (dashOpts != null) dashOpts.setVisibility("dash".equals(cfg.layout) ? View.VISIBLE : View.GONE);
        previewHost.removeAllViews();
        try {
            int w = Math.round(getResources().getDisplayMetrics().widthPixels / dp) - 96;
            View wv = CountdownWidget.build(this, widgetId, cfg, data, System.currentTimeMillis(), w, h).views.apply(this, previewHost);
            previewHost.addView(wv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (Exception ignored) {
        }
        View shield = new View(this);   // swallow taps so the preview doesn't launch anything
        shield.setClickable(true);
        previewHost.addView(shield, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ---------- sections ----------

    private View countdownList() {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(SURFACE, 14));
        box.setPadding(px(6), px(6), px(6), px(6));

        List<String> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<String> subs = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        ids.add(""); names.add("Next upcoming"); subs.add("Switches to the next one automatically"); colors.add(MUTED);
        long now = System.currentTimeMillis();
        boolean found = false;
        for (int n = 0; n < items.length(); n++) {
            JSONObject it = items.optJSONObject(n);
            if (it == null) continue;
            String id = it.optString("id");
            long t = it.optLong("target", 0);
            ids.add(id);
            names.add(it.optString("name", "Countdown"));
            subs.add((t <= now ? "Ended · " : "") + DateUtils.formatDateTime(this, t, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_ABBREV_MONTH));
            colors.add(CountdownWidget.parseColor(it.optString("color"), ACCENT));
            if (id.equals(cfg.item)) found = true;
        }
        if (!found) cfg.item = "";

        final List<View> rows = new ArrayList<>();
        for (int n = 0; n < ids.size(); n++) {
            final String id = ids.get(n);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(px(12), px(10), px(12), px(10));
            row.setTag(id);
            View dot = new View(this);
            GradientDrawable dd = new GradientDrawable();
            dd.setShape(GradientDrawable.OVAL);
            dd.setColor(colors.get(n));
            dot.setBackground(dd);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(px(10), px(10));
            dl.rightMargin = px(12);
            row.addView(dot, dl);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView nm = text(names.get(n), 15, TEXT);
            nm.setSingleLine(true);
            col.addView(nm);
            col.addView(text(subs.get(n), 12, MUTED));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            rows.add(row);
            box.addView(row);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View view) {
                    cfg.item = id;
                    for (View r : rows) r.setBackground(id.equals(r.getTag()) ? round(SURFACE2, 10) : null);
                    refresh();
                }
            });
            if (id.equals(cfg.item)) row.setBackground(round(SURFACE2, 10));
        }
        if (items.length() == 0) {
            TextView empty = text("No countdowns yet. Add one in the app and the widget will pick it up.", 13, MUTED);
            empty.setPadding(px(12), px(4), px(12), px(10));
            box.addView(empty);
        }
        return box;
    }

    private View opacityRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(10), 0, 0);
        row.addView(text("Opacity", 14, MUTED));
        final TextView val = text(cfg.opacity + "%", 14, TEXT);
        val.setGravity(Gravity.RIGHT);
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(cfg.opacity);
        sb.setProgressTintList(ColorStateList.valueOf(ACCENT));
        sb.setThumbTintList(ColorStateList.valueOf(ACCENT));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                cfg.opacity = p;
                val.setText(p + "%");
                refresh();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        row.addView(sb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(val, new LinearLayout.LayoutParams(px(44), ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private View swatches() {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, px(2), 0, px(2));
        hs.addView(row);
        final String[] values = new String[CountdownWidget.COLORS.length + 1];
        values[0] = "";
        System.arraycopy(CountdownWidget.COLORS, 0, values, 1, CountdownWidget.COLORS.length);
        boolean known = false;
        for (String s : values) if (s.equalsIgnoreCase(cfg.color)) known = true;
        if (!known) cfg.color = "";
        for (final String c : values) {
            TextView sw = text(c.length() == 0 ? "Auto" : "", 11, TEXT);
            sw.setGravity(Gravity.CENTER);
            sw.setTag(c);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(px(c.length() == 0 ? 54 : 36), px(36));
            l.rightMargin = px(10);
            row.addView(sw, l);
            sw.setOnClickListener(new View.OnClickListener() {
                public void onClick(View view) {
                    cfg.color = c;
                    paintSwatches(row);
                    refresh();
                }
            });
        }
        paintSwatches(row);
        return hs;
    }

    private void paintSwatches(LinearLayout row) {
        for (int n = 0; n < row.getChildCount(); n++) {
            View sw = row.getChildAt(n);
            String c = (String) sw.getTag();
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(px(18));
            d.setColor(c.length() == 0 ? SURFACE2 : Color.parseColor(c));
            if (c.equalsIgnoreCase(cfg.color)) d.setStroke(px(3), TEXT);
            sw.setBackground(d);
        }
    }

    private View toggle(String title, boolean on, final Pick p) {
        Switch s = new Switch(this);
        s.setText(title);
        s.setTextColor(TEXT);
        s.setTextSize(15);
        s.setChecked(on);
        s.setPadding(px(2), px(8), px(2), px(8));
        s.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ACCENT, 0xffc4c9d4}));
        s.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ACCENT, 0xff4a5163}));
        s.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                p.on(checked ? "1" : "0");
                refresh();
            }
        });
        return s;
    }

    /** A row of buttons where exactly one is selected. */
    private View seg(String[] labels, final String[] values, String current, final Pick p) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackground(round(SURFACE, 12));
        row.setPadding(px(4), px(4), px(4), px(4));
        for (int n = 0; n < labels.length; n++) {
            final String v = values[n];
            TextView b = text(labels[n], 13, MUTED);
            b.setGravity(Gravity.CENTER);
            b.setSingleLine(true);
            b.setPadding(px(4), px(10), px(4), px(10));
            b.setTag(v);
            row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View view) {
                    p.on(v);
                    paintSeg(row, v);
                    refresh();
                }
            });
        }
        paintSeg(row, current);
        return row;
    }

    /** A row of on/off chips; p gets "<index><1|0>". */
    private View chips(String[] labels, final boolean[] on, final Pick p) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, px(2), 0, px(8));
        for (int n = 0; n < labels.length; n++) {
            final int i = n;
            final TextView c = text(labels[n], 13, MUTED);
            c.setGravity(Gravity.CENTER);
            c.setSingleLine(true);
            c.setPadding(px(4), px(8), px(4), px(8));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (n > 0) l.leftMargin = px(8);
            row.addView(c, l);
            paintChip(c, on[i]);
            c.setOnClickListener(new View.OnClickListener() {
                public void onClick(View view) {
                    on[i] = !on[i];
                    paintChip(c, on[i]);
                    p.on(i + (on[i] ? "1" : "0"));
                    refresh();
                }
            });
        }
        return row;
    }

    private void paintChip(TextView c, boolean on) {
        GradientDrawable d = round(on ? SURFACE2 : BG, 18);
        d.setStroke(px(1), on ? ACCENT : SURFACE2);
        c.setBackground(d);
        c.setTextColor(on ? ACCENT : MUTED);
        c.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private void paintSeg(LinearLayout row, String selected) {
        for (int n = 0; n < row.getChildCount(); n++) {
            TextView b = (TextView) row.getChildAt(n);
            boolean on = selected.equals(b.getTag());
            b.setBackground(on ? round(SURFACE2, 9) : null);
            b.setTextColor(on ? ACCENT : MUTED);
            b.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    // ---------- small helpers ----------

    private TextView label(String s) {
        TextView t = text(s.toUpperCase(), 12, FAINT);
        t.setLetterSpacing(0.08f);
        t.setPadding(px(2), px(22), 0, px(8));
        return t;
    }

    private TextView hint(String s) {
        TextView t = text(s, 12, FAINT);
        t.setPadding(px(2), px(6), 0, 0);
        return t;
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(px(radiusDp));
        return d;
    }

    private int px(float v) {
        return Math.round(v * dp);
    }
}
