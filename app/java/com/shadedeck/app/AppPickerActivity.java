package com.shadedeck.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class AppPickerActivity extends Activity {
    private static final class AppRow {
        String label;
        String pkg;
        String activity;
        Drawable icon;
    }

    private final List<AppRow> all = new ArrayList<>();
    private final List<AppRow> shown = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private DeckController controller;
    private AppAdapter adapter;
    private TextView countPill;
    private TextView empty;
    private EditText search;
    private boolean loaded;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        controller = DeckController.get(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        refreshSelected();
        setContentView(buildUi());
        loadApps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSelected();
        if (adapter != null) adapter.notifyDataSetChanged();
        updateCount();
    }

    private void refreshSelected() {
        selected.clear();
        for (DeckEntry e : controller.entries()) selected.add(e.pkg);
    }

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.addView(new DeckBackgroundView(this), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout col = Ui.vertical(this);
        FrameLayout.LayoutParams colLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(col, colLp);
        Ui.setInsetsPadding(col, Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 12));

        LinearLayout top = Ui.horizontal(this);
        ImageView back = Ui.iconButton(this, R.drawable.ic_back, Ui.FILL, 42, 10);
        back.setContentDescription("返回");
        back.setOnClickListener(v -> finish());
        top.addView(back);
        TextView title = Ui.tv(this, "选择应用", 24, Ui.TEXT, true);
        LinearLayout.LayoutParams titleLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.weight = 1f;
        titleLp.setMargins(Ui.dp(this, 12), 0, 0, 0);
        top.addView(title, titleLp);
        countPill = Ui.tv(this, "0 / 6", 12, Ui.TEXT, true);
        countPill.setGravity(Gravity.CENTER);
        countPill.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        countPill.setBackground(Ui.round(0x2EFFFFFF, Ui.dp(this, 14)));
        top.addView(countPill);
        col.addView(top, Ui.lpMatchWrap());

        TextView hint = Ui.tv(this, "点按加入幕控台，再点一次移除。应用会以独立虚拟屏运行，最多同时挂 6 个。",
                13, Ui.SUB, false);
        LinearLayout.LayoutParams hintLp = Ui.lpMatchWrap();
        hintLp.setMargins(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 14));
        col.addView(hint, hintLp);

        LinearLayout searchBox = Ui.horizontal(this);
        searchBox.setBackground(Ui.roundStroke(0x25FFFFFF, Ui.dp(this, 20), Ui.dp(this, 1), Ui.STROKE));
        searchBox.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        ImageView searchIcon = new ImageView(this);
        searchIcon.setImageResource(R.drawable.ic_search);
        searchIcon.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.SUB));
        searchBox.addView(searchIcon, Ui.lp(Ui.dp(this, 20), Ui.dp(this, 20)));
        search = new EditText(this);
        search.setHint("搜索应用名称或包名");
        search.setHintTextColor(0x80FFFFFF);
        search.setTextColor(Color.WHITE);
        search.setTextSize(16);
        search.setSingleLine(true);
        search.setBackground(null);
        search.setPadding(Ui.dp(this, 10), 0, 0, 0);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchBox.addView(search, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { filter(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        col.addView(searchBox, Ui.lpMatchWrap());
        col.addView(Ui.space(this, 1, 10));

        FrameLayout listWrap = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(this, 30));
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        list.setSelector(android.R.color.transparent);
        list.setCacheColorHint(Color.TRANSPARENT);
        listWrap.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        empty = Ui.tv(this, "正在读取已安装应用…", 14, Ui.SUB, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Ui.dp(this, 24), Ui.dp(this, 60), Ui.dp(this, 24), Ui.dp(this, 60));
        listWrap.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        list.setEmptyView(empty);
        LinearLayout.LayoutParams listLp = Ui.lpMatch();
        listLp.weight = 1f;
        col.addView(listWrap, listLp);

        TextView footer = Ui.tv(this, "已添加的应用可在首页上下调整位置；四格显示前 4 个，六格显示前 6 个。",
                12, Ui.MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        col.addView(footer, Ui.lpMatchWrap());
        return root;
    }

    private void updateCount() {
        if (countPill != null) countPill.setText(selected.size() + " / " + DeckStore.MAX_APPS);
    }

    private void loadApps() {
        final android.content.Context appCtx = getApplicationContext();
        new Thread(() -> {
            List<AppRow> rows = new ArrayList<>();
            try {
                android.content.pm.PackageManager pm = appCtx.getPackageManager();
                Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> infos = pm.queryIntentActivities(launcher, 0);
                Set<String> seen = new HashSet<>();
                for (ResolveInfo ri : infos) {
                    if (ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (pkg == null || pkg.equals(appCtx.getPackageName()) || !seen.add(pkg)) continue;
                    AppRow r = new AppRow();
                    r.pkg = pkg;
                    r.activity = ri.activityInfo.name;
                    try { r.label = String.valueOf(ri.loadLabel(pm)); } catch (Throwable t) { r.label = pkg; }
                    try { r.icon = ri.loadIcon(pm); } catch (Throwable t) { r.icon = null; }
                    rows.add(r);
                }
                final Collator collator = Collator.getInstance(Locale.CHINA);
                Collections.sort(rows, (a, b) -> collator.compare(a.label, b.label));
            } catch (Throwable ignored) {
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                all.clear();
                all.addAll(rows);
                loaded = true;
                filter();
                refreshSelected();
                updateCount();
            });
        }, "app-list-loader").start();
    }

    private void filter() {
        if (adapter == null || search == null) return;
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (AppRow r : all) {
            if (q.isEmpty() || r.label.toLowerCase(Locale.ROOT).contains(q) || r.pkg.toLowerCase(Locale.ROOT).contains(q)) {
                shown.add(r);
            }
        }
        adapter.notifyDataSetChanged();
        if (empty != null) {
            if (!loaded) empty.setText("正在读取已安装应用…");
            else if (all.isEmpty()) empty.setText("没有找到可以启动的应用");
            else empty.setText("没有匹配的应用");
        }
    }

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int position) { return shown.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            AppRow r = shown.get(position);
            LinearLayout outer = Ui.horizontal(AppPickerActivity.this);
            outer.setPadding(0, Ui.dp(AppPickerActivity.this, 3), 0, Ui.dp(AppPickerActivity.this, 3));
            LinearLayout row = Ui.horizontal(AppPickerActivity.this);
            boolean isSel = selected.contains(r.pkg);
            row.setBackground(Ui.ripple(isSel ? 0x304CB8FF : Ui.FILL_SOFT, Ui.dp(AppPickerActivity.this, 18), 0x33FFFFFF));
            row.setPadding(Ui.dp(AppPickerActivity.this, 12), Ui.dp(AppPickerActivity.this, 10),
                    Ui.dp(AppPickerActivity.this, 12), Ui.dp(AppPickerActivity.this, 10));
            outer.addView(row, Ui.lpMatchWrap());

            ImageView icon = new ImageView(AppPickerActivity.this);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            if (r.icon != null) icon.setImageDrawable(r.icon);
            row.addView(icon, Ui.lp(Ui.dp(AppPickerActivity.this, 42), Ui.dp(AppPickerActivity.this, 42)));

            LinearLayout names = Ui.vertical(AppPickerActivity.this);
            LinearLayout.LayoutParams nameLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            nameLp.weight = 1f;
            nameLp.setMargins(Ui.dp(AppPickerActivity.this, 12), 0, Ui.dp(AppPickerActivity.this, 8), 0);
            row.addView(names, nameLp);
            names.addView(Ui.tv(AppPickerActivity.this, r.label, 16, Ui.TEXT, true));
            TextView p = Ui.tv(AppPickerActivity.this, r.pkg, 11, Ui.MUTED, false);
            p.setPadding(0, Ui.dp(AppPickerActivity.this, 3), 0, 0);
            names.addView(p);

            TextView check = Ui.tv(AppPickerActivity.this, isSel ? "✓" : "", 16, 0xFF0C2246, true);
            check.setGravity(Gravity.CENTER);
            check.setBackground(isSel ? Ui.round(0xFFEAF7FF, Ui.dp(AppPickerActivity.this, 13))
                    : Ui.roundStroke(0x00FFFFFF, Ui.dp(AppPickerActivity.this, 13), Ui.dp(AppPickerActivity.this, 1.5f), 0x66FFFFFF));
            row.addView(check, Ui.lp(Ui.dp(AppPickerActivity.this, 26), Ui.dp(AppPickerActivity.this, 26)));

            outer.setOnClickListener(v -> toggle(r));
            return outer;
        }
    }

    private void toggle(AppRow r) {
        refreshSelected();
        if (selected.contains(r.pkg)) {
            for (DeckEntry e : controller.entries()) {
                if (e.pkg.equals(r.pkg)) {
                    controller.removeApp(e.id);
                    selected.remove(r.pkg);
                    break;
                }
            }
        } else {
            int result = controller.addApp(r.pkg, r.label, r.activity);
            if (result == -1) {
                Toast.makeText(this, "最多添加 6 个应用；请先移除一个再添加", Toast.LENGTH_SHORT).show();
            } else if (result == 1) {
                selected.add(r.pkg);
            }
        }
        updateCount();
        adapter.notifyDataSetChanged();
    }
}
