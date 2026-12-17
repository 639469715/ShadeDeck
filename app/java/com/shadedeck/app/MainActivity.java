package com.shadedeck.app;

import android.app.Activity;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Setup, permissions, app ordering and layout preferences. */
public final class MainActivity extends Activity implements DeckController.Listener {
    private static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";
    private static final int REQ_NOTIFICATION = 7031;

    private DeckController controller;
    private ScrollView scroll;
    private LinearLayout content;
    private String lastSignature;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        controller = DeckController.get(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        setContentView(buildRoot());
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFICATION);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        controller.addListener(this);
        // If the process was killed and restarted from the launcher while the
        // deck was enabled, restore the foreground service explicitly.
        if (controller.isEnabled()) DeckService.start(this);
        controller.bindIfPossible();
        refreshMain(false);
    }

    @Override
    protected void onStop() {
        controller.removeListener(this);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (controller != null) {
            controller.bindIfPossible();
            refreshMain(true);
        }
    }

    @Override
    public void onDeckChanged() {
        refreshMain(true);
    }

    private View buildRoot() {
        FrameLayout root = new FrameLayout(this);
        root.addView(new DeckBackgroundView(this), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Ui.setInsetsPadding(scroll, Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 14));
        content = Ui.vertical(this);
        content.setPadding(0, 0, 0, Ui.dp(this, 22));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private String signature() {
        StringBuilder b = new StringBuilder();
        b.append(controller.connectionState()).append('|').append(controller.isEnabled())
                .append('|').append(controller.layout()).append('|').append(controller.liveCount()).append('|');
        List<DeckEntry> list = controller.entries();
        for (DeckEntry e : list) b.append(e.id).append(',').append(e.pkg).append(';');
        return b.toString();
    }

    private void refreshMain(boolean keepScroll) {
        if (content == null) return;
        String sig = signature();
        if (sig.equals(lastSignature)) return;
        lastSignature = sig;
        int y = keepScroll && scroll != null ? scroll.getScrollY() : 0;
        content.removeAllViews();
        addHeader();
        addHero();
        addConnectionCard();
        addLayoutCard();
        addAppsCard();
        addInfoCard();
        if (keepScroll) scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void addHeader() {
        LinearLayout row = Ui.horizontal(this);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher_foreground);
        logo.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        logo.setBackground(Ui.roundStroke(0xFF354CCB, Ui.dp(this, 16), Ui.dp(this, 1), 0x44FFFFFF));
        logo.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        row.addView(logo, Ui.lp(Ui.dp(this, 48), Ui.dp(this, 48)));

        LinearLayout names = Ui.vertical(this);
        LinearLayout.LayoutParams nlp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.weight = 1f;
        nlp.setMargins(Ui.dp(this, 12), 0, 0, 0);
        row.addView(names, nlp);
        names.addView(Ui.tv(this, "幕控台", 26, Ui.TEXT, true));
        TextView sub = Ui.tv(this, "ShadeDeck · 交互式虚拟屏控制中心", 12, Ui.SUB, false);
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        names.addView(sub);

        TextView badge = Ui.tv(this, "无需 Root", 11, 0xFFBDEBFF, true);
        badge.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        badge.setBackground(Ui.roundStroke(0x2237C7FF, Ui.dp(this, 14), Ui.dp(this, 1), 0x6646C7FF));
        row.addView(badge);
        content.addView(row, Ui.lpMatchWrap());
        content.addView(Ui.space(this, 1, 16));
    }

    private TextView badge(String text, int color, int bg) {
        TextView b = Ui.tv(this, text, 11, color, true);
        b.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        b.setBackground(Ui.round(bg, Ui.dp(this, 14)));
        return b;
    }

    private void addHero() {
        LinearLayout card = Ui.vertical(this);
        card.setPadding(Ui.dp(this, 19), Ui.dp(this, 18), Ui.dp(this, 19), Ui.dp(this, 17));
        card.setBackground(Ui.roundStroke(0x24FFFFFF, Ui.dp(this, 27), Ui.dp(this, 1), Ui.STROKE));

        LinearLayout badges = Ui.horizontal(this);
        badges.addView(badge("真实虚拟屏", 0xFFFFE1A5, 0x30FFB74D));
        badges.addView(Ui.space(this, 7, 1));
        badges.addView(badge("触控直通", 0xFFBDEBFF, 0x303AB6FF));
        card.addView(badges);

        TextView headline = Ui.tv(this, "把常用应用，\n收进一块控制台。", 29, Ui.TEXT, true);
        LinearLayout.LayoutParams hlp = Ui.lpMatchWrap();
        hlp.setMargins(0, Ui.dp(this, 14), 0, 0);
        card.addView(headline, hlp);

        TextView desc = Ui.tv(this,
                "四个、六个或单屏铺满。每一格都是正在运行的应用，点按、滑动、输入都直接送到那块虚拟屏。",
                14, Ui.SUB, false);
        desc.setLineSpacing(Ui.dp(this, 3), 1.0f);
        LinearLayout.LayoutParams dlp = Ui.lpMatchWrap();
        dlp.setMargins(0, Ui.dp(this, 9), 0, 0);
        card.addView(desc, dlp);

        DeckController.Connection conn = controller.connectionState();
        boolean enabled = controller.isEnabled();
        LinearLayout status = Ui.horizontal(this);
        status.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        status.setBackground(Ui.round(0x1AFFFFFF, Ui.dp(this, 15)));
        int dotColor = !enabled ? (conn == DeckController.Connection.READY ? Ui.GOOD : Ui.WARN)
                : (conn == DeckController.Connection.READY ? Ui.GOOD : Ui.WARN);
        TextView dot = Ui.tv(this, "●", 10, dotColor, false);
        status.addView(dot);
        TextView statusText = Ui.tv(this, statusLine(conn, enabled), 13, Ui.TEXT, true);
        LinearLayout.LayoutParams stlp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.weight = 1f;
        stlp.setMargins(Ui.dp(this, 8), 0, Ui.dp(this, 6), 0);
        status.addView(statusText, stlp);
        TextView count = Ui.tv(this, enabled ? controller.liveCount() + " 在线" : "待机", 12, Ui.SUB, true);
        status.addView(count);
        LinearLayout.LayoutParams slp = Ui.lpMatchWrap();
        slp.setMargins(0, Ui.dp(this, 16), 0, 0);
        card.addView(status, slp);

        LinearLayout actions = Ui.horizontal(this);
        TextView open = Ui.primaryButton(this, enabled ? "打开控制中心  →" : "启动并打开控制中心  →");
        LinearLayout.LayoutParams olp = Ui.lp(0, Ui.dp(this, 50));
        olp.weight = 1f;
        actions.addView(open, olp);
        open.setOnClickListener(v -> openDeck(true));
        if (enabled) {
            ImageView stop = Ui.iconButton(this, R.drawable.ic_power, 0x24FFFFFF, 48, 12);
            stop.setContentDescription("关闭全部虚拟屏");
            LinearLayout.LayoutParams plp = Ui.lp(Ui.dp(this, 48), Ui.dp(this, 48));
            plp.setMargins(Ui.dp(this, 8), 0, 0, 0);
            actions.addView(stop, plp);
            stop.setOnClickListener(v -> {
                controller.setEnabled(false);
                Toast.makeText(this, "已关闭全部虚拟屏并停止托管的显示", Toast.LENGTH_SHORT).show();
            });
        }
        LinearLayout.LayoutParams al = Ui.lpMatchWrap();
        al.setMargins(0, Ui.dp(this, 13), 0, 0);
        card.addView(actions, al);

        LinearLayout tileRow = Ui.horizontal(this);
        TextView addTile = Ui.secondaryButton(this, "＋ 添加下拉磁贴");
        LinearLayout.LayoutParams tl = Ui.lp(0, Ui.dp(this, 44));
        tl.weight = 1f;
        tileRow.addView(addTile, tl);
        addTile.setOnClickListener(v -> requestTile());
        LinearLayout.LayoutParams tr = Ui.lpMatchWrap();
        tr.setMargins(0, Ui.dp(this, 9), 0, 0);
        card.addView(tileRow, tr);

        TextView tip = Ui.tv(this, "下拉快捷设置 → 点按「幕控台」磁贴，即可打开控制中心。收起不会结束后台应用。",
                12, Ui.MUTED, false);
        LinearLayout.LayoutParams tipLp = Ui.lpMatchWrap();
        tipLp.setMargins(Ui.dp(this, 2), Ui.dp(this, 9), Ui.dp(this, 2), 0);
        card.addView(tip, tipLp);

        content.addView(card, Ui.lpMatchWrap());
        content.addView(Ui.space(this, 1, 14));
    }

    private String statusLine(DeckController.Connection c, boolean enabled) {
        if (c == DeckController.Connection.READY) {
            return enabled ? "虚拟屏服务运行中" : "服务已就绪，等待启动";
        }
        if (c == DeckController.Connection.NEED_PERMISSION) return "等待 Shizuku 授权";
        if (c == DeckController.Connection.NO_BINDER) return "未检测到 Shizuku";
        return "正在准备虚拟屏服务…";
    }

    private void openDeck(boolean enable) {
        if (enable) {
            controller.setEnabled(true);
            if (controller.connectionState() == DeckController.Connection.NEED_PERMISSION) {
                controller.requestPermission();
            }
        }
        startActivity(new Intent(this, DeckActivity.class));
    }

    private void requestTile() {
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(this, "请在系统快捷设置编辑页手动添加「幕控台」磁贴", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            StatusBarManager sbm = getSystemService(StatusBarManager.class);
            if (sbm == null) {
                Toast.makeText(this, "请手动在快捷设置编辑页添加「幕控台」磁贴", Toast.LENGTH_LONG).show();
                return;
            }
            ComponentName tile = new ComponentName(this, DeckTileService.class);
            Icon icon = Icon.createWithResource(this, R.drawable.ic_tile);
            sbm.requestAddTileService(tile, "幕控台", icon, getMainExecutor(), result -> {
                String msg;
                if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                    msg = "磁贴已添加：下拉快捷设置，点按「幕控台」";
                } else if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                    msg = "「幕控台」磁贴已在快捷设置中";
                } else {
                    msg = "未自动添加（返回码 " + result + "）。请在快捷设置编辑页手动添加「幕控台」";
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            });
        } catch (Throwable t) {
            Toast.makeText(this, "无法自动添加，请在快捷设置编辑页手动添加「幕控台」", Toast.LENGTH_LONG).show();
        }
    }

    private void addConnectionCard() {
        DeckController.Connection conn = controller.connectionState();
        LinearLayout card = Ui.vertical(this);
        card.setPadding(Ui.dp(this, 17), Ui.dp(this, 15), Ui.dp(this, 17), Ui.dp(this, 15));
        card.setBackground(Ui.roundStroke(0x16FFFFFF, Ui.dp(this, 23), Ui.dp(this, 1), 0x28FFFFFF));

        LinearLayout head = Ui.horizontal(this);
        TextView kicker = Ui.tv(this, "连接", 12, Ui.ACCENT, true);
        kicker.setLetterSpacing(0.08f);
        head.addView(kicker);
        head.addView(Ui.flexibleSpace(this));
        int color = conn == DeckController.Connection.READY ? Ui.GOOD
                : conn == DeckController.Connection.NEED_PERMISSION ? Ui.WARN
                : conn == DeckController.Connection.NO_BINDER ? Ui.BAD : Ui.ACCENT;
        String state = conn == DeckController.Connection.READY ? "● 已连接"
                : conn == DeckController.Connection.NEED_PERMISSION ? "● 待授权"
                : conn == DeckController.Connection.NO_BINDER ? "● 未启动" : "● 连接中";
        head.addView(Ui.tv(this, state, 12, color, true));
        card.addView(head);

        TextView title = Ui.tv(this, "Shizuku 后台虚拟屏服务", 18, Ui.TEXT, true);
        LinearLayout.LayoutParams tlp = Ui.lpMatchWrap();
        tlp.setMargins(0, Ui.dp(this, 8), 0, 0);
        card.addView(title, tlp);

        String detail;
        if (conn == DeckController.Connection.READY) {
            detail = "已通过 Shizuku 连接 shell 进程。它只用于创建和管理你选择的虚拟屏，不读取主屏内容。";
        } else if (conn == DeckController.Connection.NEED_PERMISSION) {
            detail = "Shizuku 正在运行，但还没有授权幕控台。点按下方“授权 Shizuku”，在弹窗中选择允许。";
        } else if (conn == DeckController.Connection.NO_BINDER) {
            detail = "先安装并启动 Shizuku，再回到这里授权。需要开启无线调试，或用电脑 ADB 启动一次；不用 Root。";
        } else {
            detail = "正在通过 Shizuku 启动后台服务。若停在这里，可点按“重新连接”。";
        }
        TextView body = Ui.tv(this, detail, 13, Ui.SUB, false);
        body.setLineSpacing(Ui.dp(this, 3), 1.0f);
        LinearLayout.LayoutParams blp = Ui.lpMatchWrap();
        blp.setMargins(0, Ui.dp(this, 7), 0, 0);
        card.addView(body, blp);

        LinearLayout row = Ui.horizontal(this);
        if (conn == DeckController.Connection.NO_BINDER) {
            TextView openSz = Ui.button(this, "打开 Shizuku", 0x2EFFFFFF, Ui.TEXT, 15, 14, 10, 13);
            row.addView(openSz, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
            openSz.setOnClickListener(v -> openShizuku());
            row.addView(Ui.space(this, 8, 1));
            TextView web = Ui.button(this, "下载 / 启动说明", 0x16FFFFFF, Ui.SUB, 15, 12, 10, 13);
            row.addView(web, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
            web.setOnClickListener(v -> openUrl("https://shizuku.rikka.app/guide/setup/"));
        } else if (conn == DeckController.Connection.NEED_PERMISSION) {
            TextView grant = Ui.primaryButton(this, "授权 Shizuku");
            row.addView(grant, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
            grant.setOnClickListener(v -> controller.requestPermission());
            row.addView(Ui.space(this, 8, 1));
            TextView openSz = Ui.button(this, "打开 Shizuku", 0x1CFFFFFF, Ui.TEXT, 15, 12, 10, 13);
            row.addView(openSz, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
            openSz.setOnClickListener(v -> openShizuku());
        } else {
            TextView reconnect = Ui.button(this, conn == DeckController.Connection.READY ? "已连接 · 重新检测" : "重新连接",
                    0x20FFFFFF, Ui.TEXT, 15, 14, 10, 13);
            row.addView(reconnect, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
            reconnect.setOnClickListener(v -> {
                controller.bindIfPossible();
                Toast.makeText(this, "正在重新检测连接…", Toast.LENGTH_SHORT).show();
                lastSignature = null;
                refreshMain(true);
            });
        }
        LinearLayout.LayoutParams rlp = Ui.lpMatchWrap();
        rlp.setMargins(0, Ui.dp(this, 12), 0, 0);
        card.addView(row, rlp);

        if (conn != DeckController.Connection.READY) {
            TextView steps = Ui.tv(this,
                    "启动步骤\n① 安装并打开 Shizuku。\n② 按 Shizuku 向导用无线调试或 ADB 启动服务。\n③ 回到幕控台，点按授权并允许。",
                    12, Ui.MUTED, false);
            steps.setLineSpacing(Ui.dp(this, 2), 1.0f);
            LinearLayout.LayoutParams slp = Ui.lpMatchWrap();
            slp.setMargins(0, Ui.dp(this, 11), 0, 0);
            card.addView(steps, slp);
        }
        content.addView(card, Ui.lpMatchWrap());
        content.addView(Ui.space(this, 1, 14));
    }

    private void openShizuku() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(SHIZUKU_PKG);
        if (launch == null) {
            Toast.makeText(this, "尚未安装 Shizuku。正在打开官方安装与启动说明。", Toast.LENGTH_LONG).show();
            openUrl("https://shizuku.rikka.app/guide/setup/");
            return;
        }
        try {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开 Shizuku：" + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) {
            Toast.makeText(this, "没有可用的浏览器，请访问 " + url, Toast.LENGTH_LONG).show();
        }
    }

    private void addLayoutCard() {
        int current = controller.layout();
        LinearLayout card = Ui.vertical(this);
        card.setPadding(Ui.dp(this, 17), Ui.dp(this, 15), Ui.dp(this, 17), Ui.dp(this, 15));
        card.setBackground(Ui.roundStroke(0x16FFFFFF, Ui.dp(this, 23), Ui.dp(this, 1), 0x28FFFFFF));

        LinearLayout head = Ui.horizontal(this);
        TextView kicker = Ui.tv(this, "布局", 12, Ui.ACCENT, true);
        kicker.setLetterSpacing(0.08f);
        head.addView(kicker);
        head.addView(Ui.flexibleSpace(this));
        head.addView(Ui.tv(this, "当前：" + DeckStore.layoutLabel(current), 12, Ui.SUB, true));
        card.addView(head);

        TextView title = Ui.tv(this, "同一组应用，三种占位方式", 18, Ui.TEXT, true);
        LinearLayout.LayoutParams tlp = Ui.lpMatchWrap();
        tlp.setMargins(0, Ui.dp(this, 8), 0, 0);
        card.addView(title, tlp);

        LinearLayout options = Ui.horizontal(this);
        String[] labels = {"四格 · 2×2", "六格 · 3×2", "铺满 · 单屏"};
        for (int i = 0; i < 3; i++) {
            final int value = i;
            boolean sel = current == i;
            TextView b = Ui.button(this, labels[i], sel ? 0xFFF1F7FF : 0x16FFFFFF,
                    sel ? 0xFF11213F : Ui.TEXT, 15, 6, 10, 12.5f);
            if (sel) b.setBackground(Ui.ripple(0xFFF1F7FF, Ui.dp(this, 15), 0x22000000));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f);
            if (i > 0) lp.setMargins(Ui.dp(this, 6), 0, 0, 0);
            options.addView(b, lp);
            b.setOnClickListener(v -> controller.setLayout(value));
        }
        LinearLayout.LayoutParams olp = Ui.lpMatchWrap();
        olp.setMargins(0, Ui.dp(this, 12), 0, 0);
        card.addView(options, olp);

        String hint;
        if (current == DeckStore.LAYOUT_FOUR) hint = "2 列 × 2 行，显示排序最前的 4 个应用；第 5、6 个仍可留在后台。";
        else if (current == DeckStore.LAYOUT_SIX) hint = "3 列 × 2 行，显示排序最前的 6 个应用；切回四格后其余应用继续在后台。";
        else hint = "只显示一个应用并占满整个内容区；在控制中心顶部切换应用。其他已选应用继续在后台运行。";
        TextView h = Ui.tv(this, hint, 12, Ui.MUTED, false);
        h.setLineSpacing(Ui.dp(this, 2), 1.0f);
        LinearLayout.LayoutParams hlp = Ui.lpMatchWrap();
        hlp.setMargins(0, Ui.dp(this, 10), 0, 0);
        card.addView(h, hlp);

        content.addView(card, Ui.lpMatchWrap());
        content.addView(Ui.space(this, 1, 14));
    }

    private void addAppsCard() {
        LinearLayout card = Ui.vertical(this);
        card.setPadding(Ui.dp(this, 17), Ui.dp(this, 15), Ui.dp(this, 17), Ui.dp(this, 15));
        card.setBackground(Ui.roundStroke(0x16FFFFFF, Ui.dp(this, 23), Ui.dp(this, 1), 0x28FFFFFF));
        List<DeckEntry> list = controller.entries();

        LinearLayout head = Ui.horizontal(this);
        TextView kicker = Ui.tv(this, "托管的软件", 12, Ui.ACCENT, true);
        kicker.setLetterSpacing(0.08f);
        head.addView(kicker);
        head.addView(Ui.flexibleSpace(this));
        head.addView(Ui.tv(this, list.size() + " / " + DeckStore.MAX_APPS, 12, Ui.SUB, true));
        card.addView(head);

        LinearLayout titleRow = Ui.horizontal(this);
        TextView title = Ui.tv(this, "已选应用", 18, Ui.TEXT, true);
        LinearLayout.LayoutParams tlp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.weight = 1f;
        tlp.setMargins(0, Ui.dp(this, 8), 0, 0);
        titleRow.addView(title, tlp);
        TextView add = Ui.button(this, "＋ 添加应用", 0x2EFFFFFF, Ui.TEXT, 16, 13, 8, 13);
        titleRow.addView(add, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40)));
        add.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
        LinearLayout.LayoutParams trlp = Ui.lpMatchWrap();
        trlp.setMargins(0, Ui.dp(this, 4), 0, 0);
        card.addView(titleRow, trlp);

        if (list.isEmpty()) {
            LinearLayout empty = Ui.vertical(this);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(Ui.dp(this, 12), Ui.dp(this, 24), Ui.dp(this, 12), Ui.dp(this, 24));
            empty.setBackground(Ui.roundStroke(0x0DFFFFFF, Ui.dp(this, 18), Ui.dp(this, 1), 0x36FFFFFF));
            TextView plus = Ui.tv(this, "＋", 26, Ui.SUB, false);
            plus.setGravity(Gravity.CENTER);
            empty.addView(plus);
            TextView e1 = Ui.tv(this, "还没有托管应用", 15, Ui.TEXT, true);
            e1.setPadding(0, Ui.dp(this, 4), 0, 0);
            empty.addView(e1);
            TextView e2 = Ui.tv(this, "点按“添加应用”，从已安装应用中选择", 12, Ui.MUTED, false);
            e2.setPadding(0, Ui.dp(this, 5), 0, 0);
            empty.addView(e2);
            empty.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
            LinearLayout.LayoutParams elp = Ui.lpMatchWrap();
            elp.setMargins(0, Ui.dp(this, 12), 0, 0);
            card.addView(empty, elp);
        } else {
            for (int i = 0; i < list.size(); i++) {
                card.addView(appRow(list.get(i), i, list.size()), appRowParams(i == 0));
            }
            TextView hint = Ui.tv(this, "用 ‹ › 调整顺序。四格取前 4 个，六格取前 6 个，铺满时在控制中心选择焦点应用。移除会停止该应用在幕控台里的运行。",
                    12, Ui.MUTED, false);
            hint.setLineSpacing(Ui.dp(this, 2), 1.0f);
            LinearLayout.LayoutParams hpl = Ui.lpMatchWrap();
            hpl.setMargins(0, Ui.dp(this, 10), 0, 0);
            card.addView(hint, hpl);
        }

        content.addView(card, Ui.lpMatchWrap());
        content.addView(Ui.space(this, 1, 14));
    }

    private LinearLayout.LayoutParams appRowParams(boolean first) {
        LinearLayout.LayoutParams lp = Ui.lpMatchWrap();
        lp.setMargins(0, first ? Ui.dp(this, 10) : Ui.dp(this, 6), 0, 0);
        return lp;
    }

    private View appRow(DeckEntry e, int index, int count) {
        LinearLayout row = Ui.horizontal(this);
        row.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        row.setBackground(Ui.round(0x1BFFFFFF, Ui.dp(this, 17)));

        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        try {
            Drawable d = getPackageManager().getApplicationIcon(e.pkg);
            icon.setImageDrawable(d);
        } catch (Throwable t) {
            icon.setImageResource(R.drawable.ic_apps);
            icon.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.SUB));
            icon.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        }
        row.addView(icon, Ui.lp(Ui.dp(this, 40), Ui.dp(this, 40)));

        LinearLayout names = Ui.vertical(this);
        LinearLayout.LayoutParams nlp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.weight = 1f;
        nlp.setMargins(Ui.dp(this, 10), 0, Ui.dp(this, 6), 0);
        row.addView(names, nlp);
        names.addView(Ui.tv(this, e.label, 15, Ui.TEXT, true));
        TextView pkg = Ui.tv(this, (index + 1) + " · " + e.pkg, 10, Ui.MUTED, false);
        pkg.setPadding(0, Ui.dp(this, 3), 0, 0);
        pkg.setSingleLine(true);
        names.addView(pkg);

        ImageView up = Ui.iconButton(this, R.drawable.ic_back, 0x16FFFFFF, 31, 8);
        up.setRotation(90);
        up.setContentDescription("上移 " + e.label);
        up.setAlpha(index == 0 ? 0.28f : 1f);
        up.setEnabled(index != 0);
        up.setOnClickListener(v -> { if (index > 0) controller.moveApp(e.id, -1); });
        row.addView(up);
        ImageView down = Ui.iconButton(this, R.drawable.ic_back, 0x16FFFFFF, 31, 8);
        down.setRotation(-90);
        down.setContentDescription("下移 " + e.label);
        down.setAlpha(index == count - 1 ? 0.28f : 1f);
        down.setEnabled(index != count - 1);
        down.setOnClickListener(v -> { if (index < count - 1) controller.moveApp(e.id, 1); });
        LinearLayout.LayoutParams dlp = Ui.lp(Ui.dp(this, 31), Ui.dp(this, 31));
        dlp.setMargins(Ui.dp(this, 4), 0, 0, 0);
        row.addView(down, dlp);
        ImageView remove = Ui.iconButton(this, R.drawable.ic_close, 0x22FF8F91, 31, 9);
        remove.setContentDescription("移除 " + e.label);
        remove.setOnClickListener(v -> controller.removeApp(e.id));
        LinearLayout.LayoutParams rlp = Ui.lp(Ui.dp(this, 31), Ui.dp(this, 31));
        rlp.setMargins(Ui.dp(this, 4), 0, 0, 0);
        row.addView(remove, rlp);
        return row;
    }

    private void addInfoCard() {
        LinearLayout card = Ui.vertical(this);
        card.setPadding(Ui.dp(this, 17), Ui.dp(this, 15), Ui.dp(this, 17), Ui.dp(this, 15));
        card.setBackground(Ui.roundStroke(0x12FFFFFF, Ui.dp(this, 23), Ui.dp(this, 1), 0x22FFFFFF));
        card.addView(Ui.tv(this, "它是怎么工作的", 15, Ui.TEXT, true));
        TextView body = Ui.tv(this,
                "幕控台用 Shizuku 的 shell 权限为每个应用创建真实的 TRUSTED 虚拟屏，画面直接合成到卡片，触控再按坐标注入回对应虚拟屏。所以它不依赖截屏轮询，也不是系统的自由小窗或分屏。\n\n"
                        + "需要说明的边界：非 Root 应用无法把自己的控件写进系统下拉面板本身。因此入口是在下拉快捷设置里放一个「幕控台」磁贴，点按后打开这个独立控制中心；“收起”会保留后台虚拟屏，“关闭全部”才会停止它们。\n\n"
                        + "建议 Android 14–16。部分应用会检测虚拟屏、限制截屏/触控或不适配非标准宽高比；银行、DRM 视频等可能无法正常显示。",
                12.5f, Ui.SUB, false);
        body.setLineSpacing(Ui.dp(this, 3), 1.0f);
        LinearLayout.LayoutParams blp = Ui.lpMatchWrap();
        blp.setMargins(0, Ui.dp(this, 8), 0, 0);
        card.addView(body, blp);
        content.addView(card, Ui.lpMatchWrap());
        TextView foot = Ui.tv(this, "本地运行 · 无广告 · 不收集数据", 11, Ui.MUTED, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 16), 0, 0);
        content.addView(foot, Ui.lpMatchWrap());
    }
}
