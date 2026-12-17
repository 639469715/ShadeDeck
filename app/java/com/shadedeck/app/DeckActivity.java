package com.shadedeck.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** The interactive control deck: live virtual-screen cards, touch forwarding and layout switching. */
public final class DeckActivity extends Activity implements DeckController.Listener {
    static final String EXTRA_FROM_TILE = "from_tile";
    static final String EXTRA_FROM_NOTIFICATION = "from_notification";

    private static final class CardBinding {
        int id;
        View loading;
        TextView text;
        ProgressBar spinner;
    }

    private final List<CardBinding> cards = new ArrayList<>();
    private DeckController controller;
    private LinearLayout column;
    private TextView statusPill;
    private TextView statusDetail;
    private FrameLayout gridWrap;
    private DeckGrid deckGrid;
    private String lastSignature;
    private boolean askedPermission;
    private boolean organizing;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        controller = DeckController.get(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(buildFrame());
        if (!controller.isEnabled()) controller.setEnabled(true);
        else DeckService.start(this);
        controller.bindIfPossible();
        refreshAll(true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        refreshAll(true);
    }

    @Override
    protected void onStart() {
        super.onStart();
        controller.addListener(this);
        controller.bindIfPossible();
        refreshAll(false);
    }

    @Override
    protected void onStop() {
        controller.removeListener(this);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (controller != null) refreshAll(false);
    }

    @Override
    public void onDeckChanged() {
        refreshAll(false);
    }

    private View buildFrame() {
        FrameLayout frame = new FrameLayout(this);
        frame.addView(new DeckBackgroundView(this), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        column = Ui.vertical(this);
        frame.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Ui.setInsetsPadding(column, Ui.dp(this, 11), Ui.dp(this, 6), Ui.dp(this, 11), Ui.dp(this, 8));
        return frame;
    }

    private String signature() {
        StringBuilder b = new StringBuilder();
        b.append(controller.connectionState()).append('|').append(controller.layout()).append('|')
                .append(controller.isEnabled()).append('|').append(organizing).append('|');
        List<DeckEntry> entries = controller.entries();
        for (DeckEntry e : entries) b.append(e.id).append(':').append(e.pkg).append(':').append(e.label).append(';');
        if (controller.layout() == DeckStore.LAYOUT_FILL) b.append("focus=").append(controller.focusId());
        return b.toString();
    }

    private void refreshAll(boolean force) {
        if (column == null) return;
        String sig = signature();
        boolean rebuild = force || !sig.equals(lastSignature);
        if (rebuild) {
            lastSignature = sig;
            rebuild();
        }
        updateStatus();
        DeckController.Connection c = controller.connectionState();
        if (!askedPermission && c == DeckController.Connection.NEED_PERMISSION) {
            askedPermission = true;
            controller.requestPermission();
        }
    }

    private void rebuild() {
        int savedGridTop = deckGrid == null ? 0 : deckGrid.getTop();
        column.removeAllViews();
        cards.clear();
        deckGrid = null;
        gridWrap = null;
        statusPill = null;
        statusDetail = null;

        addHeader();
        addStatusDetail();
        addModeRow();
        if (controller.layout() == DeckStore.LAYOUT_FILL && controller.entries().size() > 1) addFocusChips();
        addGridArea();
        addFooter();
    }

    private void addHeader() {
        LinearLayout head = Ui.horizontal(this);
        LinearLayout brand = Ui.vertical(this);
        LinearLayout.LayoutParams blp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.weight = 1f;
        head.addView(brand, blp);
        TextView title = Ui.tv(this, "幕控台", 24, Ui.TEXT, true);
        title.setShadowLayer(Ui.dp(this, 4), 0, Ui.dp(this, 1), 0x99000000);
        brand.addView(title);
        TextView sub = Ui.tv(this, "交互式虚拟屏控制中心", 10.5f, Ui.SUB, false);
        sub.setLetterSpacing(0.055f);
        sub.setPadding(0, Ui.dp(this, 1), 0, 0);
        brand.addView(sub);

        statusPill = Ui.tv(this, "● 运行中", 12, Ui.TEXT, true);
        statusPill.setGravity(Gravity.CENTER);
        statusPill.setPadding(Ui.dp(this, 11), Ui.dp(this, 7), Ui.dp(this, 11), Ui.dp(this, 7));
        statusPill.setBackground(Ui.roundStroke(0x1FFFFFFF, Ui.dp(this, 16), Ui.dp(this, 1), 0x3AFFFFFF));
        head.addView(statusPill);

        ImageView power = Ui.iconButton(this, R.drawable.ic_power, 0x26FFFFFF, 42, 11);
        power.setContentDescription("关闭全部显示");
        LinearLayout.LayoutParams plp = Ui.lp(Ui.dp(this, 42), Ui.dp(this, 42));
        plp.setMargins(Ui.dp(this, 7), 0, 0, 0);
        head.addView(power, plp);
        power.setOnClickListener(v -> stopEverything());
        column.addView(head, Ui.lpMatchWrap());
    }

    private void stopEverything() {
        controller.setEnabled(false);
        Toast.makeText(this, "已停止全部虚拟屏，后台应用已关闭", Toast.LENGTH_SHORT).show();
        finish();
    }

    private void addStatusDetail() {
        LinearLayout row = Ui.horizontal(this);
        statusDetail = Ui.tv(this, "", 12, Ui.MUTED, false);
        statusDetail.setSingleLine(true);
        statusDetail.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams dlp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.weight = 1f;
        row.addView(statusDetail, dlp);
        TextView organize = Ui.button(this, organizing ? "完成" : "整理",
                organizing ? 0xFFF1F7FF : 0x24FFFFFF,
                organizing ? 0xFF11213F : Ui.TEXT, 12, 11, 5, 11.5f);
        organize.setMinHeight(0);
        organize.setMinimumHeight(0);
        organize.setMinWidth(0);
        organize.setMinimumWidth(0);
        organize.setContentDescription(organizing ? "完成整理卡片" : "整理卡片，显示单卡返回和移除按钮");
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.setMargins(Ui.dp(this, 8), 0, 0, 0);
        row.addView(organize, olp);
        organize.setOnClickListener(v -> {
            organizing = !organizing;
            refreshAll(true);
        });
        LinearLayout.LayoutParams lp = Ui.lpMatchWrap();
        lp.setMargins(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 0), Ui.dp(this, 3));
        column.addView(row, lp);
    }

    private void addModeRow() {
        int current = controller.layout();
        LinearLayout row = Ui.horizontal(this);
        String[] labels = {"四格 · 2×2", "六格 · 3×2", "铺满 · 单屏"};
        for (int i = 0; i < 3; i++) {
            final int value = i;
            boolean sel = current == i;
            TextView b = Ui.button(this, labels[i], sel ? 0xFFF1F7FF : 0x1AFFFFFF,
                    sel ? 0xFF11213F : Ui.TEXT, 15, 6, 8, 12.5f);
            if (sel) b.setBackground(Ui.ripple(0xFFF1F7FF, Ui.dp(this, 15), 0x22000000));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 41), 1f);
            if (i > 0) lp.setMargins(Ui.dp(this, 6), 0, 0, 0);
            row.addView(b, lp);
            b.setOnClickListener(v -> controller.setLayout(value));
        }
        column.addView(row, Ui.lpMatchWrap());
    }

    private void addFocusChips() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout chips = Ui.horizontal(this);
        chips.setPadding(0, 0, Ui.dp(this, 4), 0);
        int focus = controller.focusId();
        for (DeckEntry e : controller.entries()) {
            boolean sel = e.id == focus;
            TextView chip = Ui.tv(this, (sel ? "● " : "") + e.label, 12.5f,
                    sel ? 0xFF0D2140 : Ui.SUB, sel);
            chip.setMaxLines(1);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setMaxWidth(Ui.dp(this, 150));
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
            chip.setBackground(sel ? Ui.ripple(0xFFEAF5FF, Ui.dp(this, 16), 0x22000000)
                    : Ui.ripple(0x1FFFFFFF, Ui.dp(this, 16), 0x22FFFFFF));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (chips.getChildCount() > 0) lp.setMargins(Ui.dp(this, 6), 0, 0, 0);
            chips.addView(chip, lp);
            chip.setOnClickListener(v -> controller.setFocus(e.id));
        }
        scroll.addView(chips, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams slp = Ui.lpMatchWrap();
        slp.setMargins(0, Ui.dp(this, 7), 0, 0);
        column.addView(scroll, slp);
    }

    private static final class DeckGrid extends ViewGroup {
        final int layout;

        DeckGrid(Activity context, int layout) {
            super(context);
            this.layout = layout;
            setClipChildren(false);
            setClipToPadding(false);
        }

        private int columns() {
            if (layout == DeckStore.LAYOUT_FILL) return 1;
            if (layout == DeckStore.LAYOUT_SIX) return 3;
            return 2;
        }

        private int rows() {
            return layout == DeckStore.LAYOUT_FILL ? 1 : 2;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, heightSpec);
            int w = MeasureSpec.getSize(widthSpec);
            int h = MeasureSpec.getSize(heightSpec);
            int gap = Ui.dp(getContext(), layout == DeckStore.LAYOUT_SIX ? 7 : 9);
            int cols = columns(), rows = rows();
            int cw = Math.max(1, (w - gap * (cols - 1)) / cols);
            int ch = Math.max(1, (h - gap * (rows - 1)) / rows);
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
            }
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l, h = b - t;
            int gap = Ui.dp(getContext(), layout == DeckStore.LAYOUT_SIX ? 7 : 9);
            int cols = columns(), rows = rows();
            int cw = Math.max(1, (w - gap * (cols - 1)) / cols);
            int ch = Math.max(1, (h - gap * (rows - 1)) / rows);
            for (int i = 0; i < getChildCount(); i++) {
                int row = i / cols, col = i % cols;
                int left = l + col * (cw + gap);
                int top = t + row * (ch + gap);
                getChildAt(i).layout(left, top, left + cw, top + ch);
            }
        }
    }

    private void addGridArea() {
        gridWrap = new FrameLayout(this);
        int layout = controller.layout();
        deckGrid = new DeckGrid(this, layout);
        gridWrap.addView(deckGrid, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int capacity = DeckStore.visibleSlots(layout);
        List<DeckEntry> visible = controller.visibleEntries();
        for (int i = 0; i < capacity; i++) {
            if (i < visible.size()) deckGrid.addView(buildCard(visible.get(i), layout));
            else deckGrid.addView(buildPlaceholder(layout));
        }
        DeckController.Connection conn = controller.connectionState();
        if (conn != DeckController.Connection.READY) gridWrap.addView(buildSetupOverlay(conn));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        glp.setMargins(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        column.addView(gridWrap, glp);
    }

    private View buildPlaceholder(int layout) {
        FrameLayout frame = new FrameLayout(this);
        GradientDrawable bg = Ui.roundStroke(0x10FFFFFF, Ui.dp(this, 23), Ui.dp(this, 1), 0x54FFFFFF);
        bg.setStroke(Ui.dp(this, 1), 0x54FFFFFF, Ui.dp(this, 6), Ui.dp(this, 5));
        frame.setBackground(bg);
        frame.setClickable(true);
        frame.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
        LinearLayout center = Ui.vertical(this);
        center.setGravity(Gravity.CENTER);
        ImageView plus = new ImageView(this);
        plus.setImageResource(R.drawable.ic_plus);
        plus.setImageTintList(ColorStateList.valueOf(Ui.SUB));
        plus.setPadding(Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11));
        plus.setBackground(Ui.round(0x1FFFFFFF, Ui.dp(this, 22)));
        center.addView(plus, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)));
        TextView label = Ui.tv(this, layout == DeckStore.LAYOUT_SIX ? "添加" : "添加应用",
                layout == DeckStore.LAYOUT_SIX ? 13f : 13.5f, Ui.TEXT, true);
        label.setPadding(0, Ui.dp(this, 9), 0, 0);
        center.addView(label);
        TextView hint = Ui.tv(this, "点按选择", 11, Ui.MUTED, false);
        hint.setPadding(0, Ui.dp(this, 3), 0, 0);
        center.addView(hint);
        frame.addView(center, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return frame;
    }

    private View buildCard(DeckEntry entry, int layout) {
        FrameLayout frame = new FrameLayout(this);
        GradientDrawable bg = Ui.roundStroke(0xA6111B31, Ui.dp(this, 23), Ui.dp(this, 1), 0x3DFFFFFF);
        frame.setBackground(bg);
        frame.setClipToOutline(true);
        frame.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);

        final android.view.TextureView texture = new android.view.TextureView(this);
        texture.setOpaque(true);
        texture.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(texture);

        texture.setSurfaceTextureListener(new android.view.TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(android.graphics.SurfaceTexture surface, int width, int height) {
                int[] dims = DeckController.computeGuestDims(width, height);
                // Tell TextureView's layer which buffer geometry the virtual display
                // will use; otherwise it draws the externally-sized buffer 1:1.
                surface.setDefaultBufferSize(dims[0], dims[1]);
                controller.attachSurface(entry.id, surface, width, height);
            }

            @Override
            public void onSurfaceTextureSizeChanged(android.graphics.SurfaceTexture surface, int width, int height) {
                int[] dims = DeckController.computeGuestDims(width, height);
                surface.setDefaultBufferSize(dims[0], dims[1]);
                controller.surfaceSizeChanged(entry.id, width, height);
            }

            @Override
            public boolean onSurfaceTextureDestroyed(android.graphics.SurfaceTexture surface) {
                controller.detachSurface(entry.id);
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(android.graphics.SurfaceTexture surface) {
            }
        });

        texture.setOnTouchListener((v, ev) -> {
            int action;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: action = 0; break;
                case MotionEvent.ACTION_MOVE: action = 1; break;
                case MotionEvent.ACTION_UP: action = 2; break;
                case MotionEvent.ACTION_CANCEL: action = 3; break;
                default: return false;
            }
            DeckController.Session s = controller.getSession(entry.id);
            float gw = s == null ? 600f : s.guestW;
            float gh = s == null ? 1200f : s.guestH;
            float x = ev.getX() / Math.max(1, v.getWidth()) * gw;
            float y = ev.getY() / Math.max(1, v.getHeight()) * gh;
            if (action == 0 && ev.getPointerCount() > 1) return true;
            controller.touch(entry.id, action, x, y, ev.getDownTime());
            return true;
        });

        boolean compact = layout == DeckStore.LAYOUT_SIX;
        if (organizing) {
            int topHeight = Ui.dp(this, 70);
            View topGradient = new View(this);
            GradientDrawable gg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xFF081125, 0xFC0B172D, 0x00091226});
            float rr = Ui.dp(this, 23);
            gg.setCornerRadii(new float[]{rr, rr, rr, rr, 0, 0, 0, 0});
            topGradient.setBackground(gg);
            FrameLayout.LayoutParams tglp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, topHeight, Gravity.TOP);
            frame.addView(topGradient, tglp);

            LinearLayout topBar = Ui.horizontal(this);
            TextView name = Ui.tv(this, entry.label, compact ? 11.5f : 13f, Ui.TEXT, true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setShadowLayer(Ui.dp(this, 2), 0, Ui.dp(this, 1), 0xCC000000);
            LinearLayout.LayoutParams nlp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.weight = 1f;
            nlp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 2), 0);
            topBar.addView(name, nlp);

            int btnSize = compact ? 28 : 31;
            ImageView back = Ui.iconButton(this, R.drawable.ic_back, 0x55000000, btnSize, compact ? 6 : 7);
            back.setContentDescription("向 " + entry.label + " 发送返回键");
            back.setOnClickListener(v -> controller.sendBack(entry.id));
            topBar.addView(back);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(this, btnSize), Ui.dp(this, btnSize));
            clp.setMargins(Ui.dp(this, 4), 0, 0, 0);
            ImageView close = Ui.iconButton(this, R.drawable.ic_close, 0x55B4233A, btnSize, compact ? 7 : 8);
            close.setContentDescription("移除 " + entry.label);
            close.setOnClickListener(v -> controller.removeApp(entry.id));
            topBar.addView(close, clp);
            FrameLayout.LayoutParams tblp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
            tblp.setMargins(Ui.dp(this, compact ? 5 : 8), Ui.dp(this, compact ? 5 : 7),
                    Ui.dp(this, compact ? 5 : 8), 0);
            frame.addView(topBar, tblp);
        }

        LinearLayout loading = Ui.vertical(this);
        loading.setGravity(Gravity.CENTER);
        loading.setPadding(Ui.dp(this, 7), Ui.dp(this, 6), Ui.dp(this, 7), Ui.dp(this, 6));
        loading.setBackgroundColor(0x66081228);
        ProgressBar spinner = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(Color.WHITE));
        loading.addView(spinner, Ui.lp(Ui.dp(this, 24), Ui.dp(this, 24)));
        TextView stateText = Ui.tv(this, "正在准备虚拟屏…", compact ? 10.5f : 12, Ui.TEXT, true);
        stateText.setGravity(Gravity.CENTER);
        stateText.setMaxLines(3);
        stateText.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams stLp = Ui.lpMatchWrap();
        stLp.setMargins(0, Ui.dp(this, 6), 0, 0);
        loading.addView(stateText, stLp);
        FrameLayout.LayoutParams ldlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        ldlp.setMargins(0, Ui.dp(this, organizing ? 39 : 6), 0, 0);
        frame.addView(loading, ldlp);

        CardBinding binding = new CardBinding();
        binding.id = entry.id;
        binding.loading = loading;
        binding.text = stateText;
        binding.spinner = spinner;
        cards.add(binding);
        return frame;
    }

    private View buildSetupOverlay(DeckController.Connection conn) {
        LinearLayout box = Ui.vertical(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(this, 23), Ui.dp(this, 24), Ui.dp(this, 23), Ui.dp(this, 24));
        box.setBackground(Ui.roundStroke(0xF0121E3B, Ui.dp(this, 25), Ui.dp(this, 1), 0x3DFFFFFF));

        if (conn == DeckController.Connection.BINDING || conn == DeckController.Connection.STARTING) {
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
            pb.setIndeterminateTintList(ColorStateList.valueOf(Color.WHITE));
            box.addView(pb, Ui.lp(Ui.dp(this, 30), Ui.dp(this, 30)));
        } else {
            ImageView icon = new ImageView(this);
            icon.setImageResource(R.drawable.ic_tile);
            icon.setImageTintList(ColorStateList.valueOf(Ui.TEXT));
            icon.setPadding(Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11));
            icon.setBackground(Ui.round(0x28FFFFFF, Ui.dp(this, 23)));
            box.addView(icon, Ui.lp(Ui.dp(this, 48), Ui.dp(this, 48)));
        }

        String title, body;
        if (conn == DeckController.Connection.NO_BINDER) {
            title = "还差一步：启动 Shizuku";
            body = "幕控台需要借 Shizuku 的 shell 权限，为每个应用创建真正的虚拟屏。它不需要 Root，也不会读取你的主屏。\n\n请先安装并启动 Shizuku，然后回到这里授权。";
        } else if (conn == DeckController.Connection.NEED_PERMISSION) {
            title = "等待 Shizuku 授权";
            body = "Shizuku 已在运行。点按下方“授权 Shizuku”，在系统弹窗中选择始终允许，幕控台就能创建虚拟屏了。";
        } else {
            title = "正在连接虚拟屏服务…";
            body = "通过 Shizuku 启动 shell 侧的虚拟屏服务，通常只需要一两秒。";
        }
        TextView t = Ui.tv(this, title, 21, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = Ui.lpMatchWrap();
        tlp.setMargins(0, Ui.dp(this, 14), 0, 0);
        box.addView(t, tlp);
        TextView b = Ui.tv(this, body, 13.5f, Ui.SUB, false);
        b.setGravity(Gravity.CENTER);
        b.setLineSpacing(Ui.dp(this, 3), 1.0f);
        LinearLayout.LayoutParams blp = Ui.lpMatchWrap();
        blp.setMargins(0, Ui.dp(this, 10), 0, 0);
        box.addView(b, blp);

        LinearLayout buttons = Ui.horizontal(this);
        if (conn == DeckController.Connection.NO_BINDER) {
            TextView open = Ui.primaryButton(this, "打开 Shizuku");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
            buttons.addView(open, lp);
            open.setOnClickListener(v -> openShizuku());
            TextView retry = Ui.secondaryButton(this, "重新检测");
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
            lp2.setMargins(Ui.dp(this, 8), 0, 0, 0);
            buttons.addView(retry, lp2);
            retry.setOnClickListener(v -> {
                controller.bindIfPossible();
                askedPermission = false;
                refreshAll(true);
            });
        } else if (conn == DeckController.Connection.NEED_PERMISSION) {
            TextView grant = Ui.primaryButton(this, "授权 Shizuku");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
            buttons.addView(grant, lp);
            grant.setOnClickListener(v -> controller.requestPermission());
            TextView retry = Ui.secondaryButton(this, "重新检测");
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
            lp2.setMargins(Ui.dp(this, 8), 0, 0, 0);
            buttons.addView(retry, lp2);
            retry.setOnClickListener(v -> {
                controller.bindIfPossible();
                refreshAll(true);
            });
        } else {
            TextView retry = Ui.secondaryButton(this, "重试连接");
            buttons.addView(retry, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
            retry.setOnClickListener(v -> {
                controller.bindIfPossible();
                refreshAll(true);
            });
        }
        LinearLayout.LayoutParams btlp = Ui.lpMatchWrap();
        btlp.setMargins(0, Ui.dp(this, 17), 0, 0);
        box.addView(buttons, btlp);

        if (conn != DeckController.Connection.NEED_PERMISSION) {
            TextView steps = Ui.tv(this, "启动步骤 ↗", 12.5f, Ui.ACCENT, true);
            steps.setGravity(Gravity.CENTER);
            steps.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 4));
            steps.setOnClickListener(v -> openUrl("https://shizuku.rikka.app/guide/setup/"));
            box.addView(steps);
        }

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lp.setMargins(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        box.setLayoutParams(lp);
        return box;
    }

    private void openShizuku() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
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
            Toast.makeText(this, "请访问 " + url, Toast.LENGTH_LONG).show();
        }
    }

    private void addFooter() {
        LinearLayout footer = Ui.horizontal(this);
        TextView apps = toolButton(R.drawable.ic_apps, "应用", true);
        apps.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
        footer.addView(apps, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));

        TextView wake = toolButton(R.drawable.ic_refresh, "唤醒", false);
        wake.setOnClickListener(v -> {
            controller.wakeAll();
            Toast.makeText(this, "正在把已选应用带回虚拟屏前台", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
        wlp.setMargins(Ui.dp(this, 7), 0, 0, 0);
        footer.addView(wake, wlp);

        TextView hide = toolButton(R.drawable.ic_chevron_right, "收起", false);
        hide.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
        hlp.setMargins(Ui.dp(this, 7), 0, 0, 0);
        footer.addView(hide, hlp);
        column.addView(footer, Ui.lpMatchWrap());
    }

    private TextView toolButton(int iconRes, String label, boolean accent) {
        TextView b = Ui.button(this, label, accent ? 0x2EFFFFFF : 0x16FFFFFF, Ui.TEXT, 17, 6, 8, 13.5f);
        DrawableCompatHelper.setIconLeft(b, iconRes, Ui.dp(this, 18));
        b.setGravity(Gravity.CENTER);
        return b;
    }

    private void updateStatus() {
        if (statusPill == null) return;
        DeckController.Connection conn = controller.connectionState();
        boolean enabled = controller.isEnabled();
        int live = controller.liveCount();
        if (!enabled) {
            statusPill.setText("● 已停止");
            statusPill.setTextColor(Ui.MUTED);
            statusPill.setBackground(Ui.roundStroke(0x1AFFFFFF, Ui.dp(this, 16), Ui.dp(this, 1), 0x2EFFFFFF));
        } else if (conn == DeckController.Connection.READY) {
            statusPill.setText(live > 0 ? "● 运行中" : "● 正在启动");
            statusPill.setTextColor(Ui.TEXT);
            statusPill.setBackground(Ui.roundStroke(0x2638D99A, Ui.dp(this, 16), Ui.dp(this, 1), 0x8040E6A4));
        } else {
            statusPill.setText("● 等待连接");
            statusPill.setTextColor(Ui.TEXT);
            statusPill.setBackground(Ui.roundStroke(0x2AFFC66D, Ui.dp(this, 16), Ui.dp(this, 1), 0x70FFD17A));
        }

        List<DeckEntry> entries = controller.entries();
        int shown = controller.visibleEntries().size();
        String detail;
        if (!enabled) detail = "已停止全部虚拟屏";
        else if (conn == DeckController.Connection.NO_BINDER) detail = "需要先启动 Shizuku，才能创建虚拟屏";
        else if (conn == DeckController.Connection.NEED_PERMISSION) detail = "等待 Shizuku 授权";
        else if (conn == DeckController.Connection.BINDING || conn == DeckController.Connection.STARTING) detail = "正在连接后台虚拟屏服务…";
        else if (entries.isEmpty()) detail = "还没有托管应用，点按任意空格添加";
        else if (live >= entries.size()) {
            if (shown < entries.size()) detail = "已选 " + entries.size() + " 个 · " + shown + " 个显示中 · " + (entries.size() - shown) + " 个后台运行";
            else detail = "已选 " + entries.size() + " 个应用 · 全部在线 · 点按卡片即可操作";
        } else detail = "正在启动 " + entries.size() + " 个应用…（" + live + " / " + entries.size() + " 在线）";
        statusDetail.setText(detail);

        for (CardBinding cb : cards) updateCard(cb);
    }

    private void updateCard(CardBinding cb) {
        DeckController.Session s = controller.getSession(cb.id);
        DeckController.Connection conn = controller.connectionState();
        if (s == null) {
            cb.loading.setVisibility(View.VISIBLE);
            cb.loading.setBackgroundColor(0x66081228);
            cb.loading.setClickable(false);
            cb.spinner.setVisibility(View.VISIBLE);
            cb.text.setText(conn == DeckController.Connection.READY ? "正在准备虚拟屏…" : "等待连接 Shizuku…");
            return;
        }
        if (s.state == DeckController.State.RUNNING) {
            cb.loading.setVisibility(View.GONE);
            cb.loading.setClickable(false);
            return;
        }
        cb.loading.setVisibility(View.VISIBLE);
        cb.loading.setClickable(false);
        cb.loading.setBackgroundColor(0x66081228);
        cb.spinner.setVisibility(View.VISIBLE);
        switch (s.state) {
            case WAITING:
                cb.text.setText(conn == DeckController.Connection.NO_BINDER ? "等待启动 Shizuku"
                        : conn == DeckController.Connection.NEED_PERMISSION ? "等待 Shizuku 授权"
                        : "正在准备虚拟屏…");
                break;
            case CREATING:
                cb.text.setText("正在创建虚拟屏…");
                break;
            case LAUNCHING:
                cb.text.setText("正在启动 " + s.entry.label + "…");
                break;
            case ERROR:
                cb.loading.setBackgroundColor(0xCC1B1026);
                cb.loading.setClickable(true);
                cb.spinner.setVisibility(View.GONE);
                cb.text.setText((s.error.isEmpty() ? "启动失败" : s.error) + "\n点按重试");
                cb.loading.setOnClickListener(v -> controller.retrySession(cb.id));
                break;
            default:
                cb.text.setText("正在准备虚拟屏…");
        }
        if (s.state != DeckController.State.ERROR) cb.loading.setOnClickListener(null);
    }

    private static final class DrawableCompatHelper {
        static void setIconLeft(TextView view, int iconRes, int sizePx) {
            try {
                android.graphics.drawable.Drawable d = view.getContext().getDrawable(iconRes);
                if (d != null) {
                    d = d.mutate();
                    d.setBounds(0, 0, sizePx, sizePx);
                    d.setTint(Color.WHITE);
                    view.setCompoundDrawables(d, null, null, null);
                    view.setCompoundDrawablePadding(sizePx / 3);
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
