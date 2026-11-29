package com.chessassistant.overlay;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.chessassistant.util.ChessState;
import com.chessassistant.util.Prefs;
import com.chessassistant.util.Side;
import com.tensei.ytxtube.OverlayMedia;
import com.tensei.ytxtube.R;

/**
 * The only on-screen UI of Chess Assistant: a small round avatar bubble.
 * Tap it and a compact panel pops up (chess options + YTXTube media controls) with an X to close it
 * again. Everything is plain framework views: no inflation, no appcompat, cheap on weak phones.
 */
public class AssistantOverlay {

    public interface Listener {
        void onStartCapture();
        void onPauseToggle();
        void onStopCapture();
        void onRecalibrate();
        void onSideChange(Side side);
        void onAdjustBoard();
        void onBoardModeChange(boolean manualOnly);
        /** Remove the bubble completely (and stop the overlay service). */
        void onCloseAll();
    }

    // palette (matches the app's cyan theme)
    private static final int BG = 0xF2071317;
    private static final int CARD = 0xFF152A31;
    private static final int CARD_ON = 0xFF0E4A54;
    private static final int CYAN = 0xFF26D0E6;
    private static final int TEXT = 0xFFE3F4F7;
    private static final int MUTED = 0xFF9FBCC3;
    private static final int RED = 0xFFFF6B6B;

    private final Context ctx;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final float density;
    private final int screenW, screenH;

    private FrameLayout bubble;
    private WindowManager.LayoutParams bubbleLp;
    private LinearLayout panel;
    private WindowManager.LayoutParams panelLp;
    private boolean panelShown = false;
    private boolean attached = false;

    // chess page widgets
    private TextView statusTv, evalTv, pauseBtn, startBtn, sourceBtn, whiteChip, blackChip, boardInfoTv;
    private LinearLayout chessPage, mediaPage;
    private TextView tabChess, tabMedia;
    // media page widgets
    private TextView titleTv, channelTv, playBtn, audioBtn;
    private boolean showMedia = false;

    public AssistantOverlay(Context ctx, Listener l) {
        this.ctx = ctx;
        this.listener = l;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        this.density = dm.density;
        this.screenW = dm.widthPixels;
        this.screenH = dm.heightPixels;
    }

    // ------------------------------------------------------------------------------------ lifecycle

    public void attach() {
        if (attached) return;
        attached = true;
        buildBubble();
        buildPanel();
        try { wm.addView(bubble, bubbleLp); } catch (Exception ignored) {}
        ui.post(ticker);
    }

    public void detach() {
        attached = false;
        ui.removeCallbacksAndMessages(null);
        try { wm.removeView(bubble); } catch (Exception ignored) {}
        if (panelShown) try { wm.removeView(panel); } catch (Exception ignored) {}
        panelShown = false;
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!attached) return;
            if (panelShown) refresh();
            ui.postDelayed(this, panelShown ? 600 : 2000);
        }
    };

    // ---------------------------------------------------------------------------------------- bubble

    private int dp(float v) { return Math.round(v * density); }

    private int windowType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private static final int BASE_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;

    @SuppressLint("ClickableViewAccessibility")
    private void buildBubble() {
        int size = dp(52);
        bubble = new FrameLayout(ctx);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(0xFF071317);
        ring.setStroke(dp(2), CYAN);
        bubble.setBackground(ring);
        bubble.setPadding(dp(3), dp(3), dp(3), dp(3));
        bubble.setElevation(dp(6));

        ImageView avatar = new ImageView(ctx);
        avatar.setImageResource(R.drawable.avatar);
        avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bubble.addView(avatar, new FrameLayout.LayoutParams(size - dp(6), size - dp(6)));

        bubbleLp = new WindowManager.LayoutParams(size, size, windowType(), BASE_FLAGS, PixelFormat.TRANSLUCENT);
        bubbleLp.gravity = Gravity.TOP | Gravity.START;
        bubbleLp.x = Prefs.get(ctx).getInt(Prefs.KEY_BUBBLE_X, screenW - size - dp(8));
        bubbleLp.y = Prefs.get(ctx).getInt(Prefs.KEY_BUBBLE_Y, screenH / 3);

        final int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY; int startX, startY; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX(); downY = e.getRawY();
                        startX = bubbleLp.x; startY = bubbleLp.y; moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (!moved && Math.hypot(dx, dy) > slop) moved = true;
                        if (moved) {
                            bubbleLp.x = clamp(Math.round(startX + dx), 0, screenW - bubbleLp.width);
                            bubbleLp.y = clamp(Math.round(startY + dy), 0, screenH - bubbleLp.height);
                            try { wm.updateViewLayout(bubble, bubbleLp); } catch (Exception ignored) {}
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (moved) {
                            // snap to the nearest vertical edge so it never covers the board centre
                            bubbleLp.x = bubbleLp.x + bubbleLp.width / 2 < screenW / 2 ? dp(4) : screenW - bubbleLp.width - dp(4);
                            try { wm.updateViewLayout(bubble, bubbleLp); } catch (Exception ignored) {}
                            Prefs.get(ctx).edit().putInt(Prefs.KEY_BUBBLE_X, bubbleLp.x)
                                    .putInt(Prefs.KEY_BUBBLE_Y, bubbleLp.y).apply();
                        } else {
                            showPanel();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    // ----------------------------------------------------------------------------------------- panel

    private GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView button(String label, View.OnClickListener click) {
        TextView t = text(label, 13, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(9), dp(10), dp(9));
        t.setBackground(round(CARD, 12));
        t.setOnClickListener(click);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private LinearLayout.LayoutParams weight(int marginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(dp(marginDp), 0, dp(marginDp), 0);
        return p;
    }

    private void buildPanel() {
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(round(BG, 20));
        panel.setPadding(dp(12), dp(10), dp(12), dp(12));
        panel.setElevation(dp(10));

        // header: avatar, title, X
        LinearLayout header = row();
        ImageView av = new ImageView(ctx);
        av.setImageResource(R.drawable.avatar);
        header.addView(av, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView title = text("Chess Assistant", 15, TEXT, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = dp(8);
        header.addView(title, tp);
        TextView close = text("✕", 16, TEXT, true);
        close.setGravity(Gravity.CENTER);
        close.setBackground(round(CARD, 16));
        close.setOnClickListener(v -> hidePanel());
        header.addView(close, new LinearLayout.LayoutParams(dp(32), dp(32)));
        panel.addView(header);

        // tabs
        LinearLayout tabs = row();
        tabChess = button("♞ Cờ", v -> selectPage(false));
        tabMedia = button("♪ Nhạc / Video", v -> selectPage(true));
        tabs.addView(tabChess, weight(2));
        tabs.addView(tabMedia, weight(2));
        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(-1, -2);
        tabsLp.topMargin = dp(10);
        panel.addView(tabs, tabsLp);

        // ---- chess page
        chessPage = new LinearLayout(ctx);
        chessPage.setOrientation(LinearLayout.VERTICAL);

        statusTv = text("", 13, TEXT, false);
        statusTv.setMaxLines(2);
        evalTv = text("", 15, CYAN, true);
        boardInfoTv = text("", 11, MUTED, false);
        chessPage.addView(statusTv, mtop(10));
        chessPage.addView(evalTv, mtop(2));
        chessPage.addView(boardInfoTv, mtop(2));

        LinearLayout sideRow = row();
        whiteChip = button("⬜ Trắng", v -> { listener.onSideChange(Side.WHITE); refresh(); });
        blackChip = button("⬛ Đen", v -> { listener.onSideChange(Side.BLACK); refresh(); });
        sideRow.addView(whiteChip, weight(2));
        sideRow.addView(blackChip, weight(2));
        chessPage.addView(sideRow, mtop(10));

        LinearLayout r1 = row();
        startBtn = button("▶ Bắt đầu quét", v -> {
            if (ChessState.captureRunning) listener.onStopCapture(); else listener.onStartCapture();
        });
        pauseBtn = button("❚❚ Tạm dừng", v -> listener.onPauseToggle());
        r1.addView(startBtn, weight(2));
        r1.addView(pauseBtn, weight(2));
        chessPage.addView(r1, mtop(8));

        LinearLayout r2 = row();
        r2.addView(button("⟳ Hiệu chuẩn lại", v -> listener.onRecalibrate()), weight(2));
        r2.addView(button("▣ Chỉnh bàn cờ", v -> { hidePanel(); listener.onAdjustBoard(); }), weight(2));
        chessPage.addView(r2, mtop(8));

        sourceBtn = button("", v -> listener.onBoardModeChange(!Prefs.manualOnly(ctx)));
        chessPage.addView(sourceBtn, mtop(8));
        panel.addView(chessPage);

        // ---- media page
        mediaPage = new LinearLayout(ctx);
        mediaPage.setOrientation(LinearLayout.VERTICAL);
        titleTv = text("", 14, TEXT, true);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        titleTv.setMarqueeRepeatLimit(-1);
        titleTv.setSelected(true);
        channelTv = text("", 12, MUTED, false);
        channelTv.setSingleLine(true);
        channelTv.setEllipsize(TextUtils.TruncateAt.END);
        mediaPage.addView(titleTv, mtop(12));
        mediaPage.addView(channelTv, mtop(2));

        LinearLayout transport = row();
        transport.addView(button("⏮", v -> { OverlayMedia.previous(); refresh(); }), weight(2));
        playBtn = button("▶", v -> { OverlayMedia.togglePlay(); ui.postDelayed(this::refresh, 250); });
        transport.addView(playBtn, weight(2));
        transport.addView(button("⏭ Tiếp theo", v -> { OverlayMedia.next(); ui.postDelayed(this::refresh, 400); }), weight(2));
        mediaPage.addView(transport, mtop(10));

        LinearLayout m2 = row();
        audioBtn = button("", v -> { OverlayMedia.toggleAudioOnly(); refresh(); });
        m2.addView(audioBtn, weight(2));
        m2.addView(button("♪ Tab Nhạc", v -> { hidePanel(); OverlayMedia.openApp(ctx, "Music"); }), weight(2));
        mediaPage.addView(m2, mtop(8));

        LinearLayout m3 = row();
        m3.addView(button("▶ Video (Home)", v -> { hidePanel(); OverlayMedia.openApp(ctx, "Home"); }), weight(2));
        m3.addView(button("⌂ Mở app", v -> { hidePanel(); OverlayMedia.openApp(ctx, "Chess"); }), weight(2));
        mediaPage.addView(m3, mtop(8));
        panel.addView(mediaPage);

        // footer: turn the whole assistant off
        TextView off = button("⏻ Tắt Chess Assistant", v -> listener.onCloseAll());
        off.setTextColor(RED);
        panel.addView(off, mtop(12));

        int w = Math.min(dp(300), screenW - dp(16));
        panelLp = new WindowManager.LayoutParams(w, WindowManager.LayoutParams.WRAP_CONTENT,
                windowType(), BASE_FLAGS, PixelFormat.TRANSLUCENT);
        panelLp.gravity = Gravity.TOP | Gravity.START;
        selectPage(false);
    }

    private LinearLayout.LayoutParams mtop(int dpTop) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(dpTop);
        return p;
    }

    private void selectPage(boolean media) {
        showMedia = media;
        chessPage.setVisibility(media ? View.GONE : View.VISIBLE);
        mediaPage.setVisibility(media ? View.VISIBLE : View.GONE);
        tabChess.setBackground(round(media ? CARD : CARD_ON, 12));
        tabMedia.setBackground(round(media ? CARD_ON : CARD, 12));
        tabChess.setTextColor(media ? MUTED : CYAN);
        tabMedia.setTextColor(media ? CYAN : MUTED);
        refresh();
    }

    // ------------------------------------------------------------------------------------- show/hide

    public void showPanel() {
        if (panelShown || !attached) return;
        refresh();
        int w = panelLp.width;
        panelLp.x = clamp(bubbleLp.x + bubbleLp.width / 2 - w / 2, dp(8), screenW - w - dp(8));
        panelLp.y = clamp(bubbleLp.y, dp(24), Math.max(dp(24), screenH - dp(420)));
        try {
            wm.addView(panel, panelLp);
            panelShown = true;
            bubble.setVisibility(View.GONE);
            panel.setAlpha(0f);
            panel.setScaleX(0.92f);
            panel.setScaleY(0.92f);
            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(120).start();
        } catch (Exception ignored) {}
    }

    public void hidePanel() {
        if (!panelShown) return;
        panelShown = false;
        try { wm.removeView(panel); } catch (Exception ignored) {}
        bubble.setVisibility(View.VISIBLE);
    }

    /** Hide everything temporarily (used while the board adjuster is on screen). */
    public void setBubbleVisible(boolean visible) {
        if (bubble != null && !panelShown) bubble.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    // --------------------------------------------------------------------------------------- refresh

    private void refresh() {
        if (!panelShown && !attached) return;
        boolean running = ChessState.captureRunning;
        if (statusTv != null) {
            statusTv.setText(ChessState.status);
            evalTv.setText(ChessState.eval);
            evalTv.setVisibility(TextUtils.isEmpty(ChessState.eval) ? View.GONE : View.VISIBLE);
            boardInfoTv.setText(ChessState.boardInfo);
            boardInfoTv.setVisibility(TextUtils.isEmpty(ChessState.boardInfo) ? View.GONE : View.VISIBLE);
            boolean black = "b".equals(Prefs.userSide(ctx));
            whiteChip.setBackground(round(black ? CARD : CARD_ON, 12));
            blackChip.setBackground(round(black ? CARD_ON : CARD, 12));
            whiteChip.setTextColor(black ? MUTED : CYAN);
            blackChip.setTextColor(black ? CYAN : MUTED);
            startBtn.setText(running ? "■ Dừng quét" : "▶ Bắt đầu quét");
            startBtn.setTextColor(running ? RED : TEXT);
            pauseBtn.setText(ChessState.paused ? "▶ Tiếp tục" : "❚❚ Tạm dừng");
            pauseBtn.setAlpha(running ? 1f : 0.45f);
            boolean manual = Prefs.manualOnly(ctx);
            sourceBtn.setText(manual ? "Bàn cờ: THỦ CÔNG (chạm để về tự động)"
                    : "Bàn cờ: TỰ ĐỘNG (chạm để dùng khung thủ công)");
            sourceBtn.setTextColor(manual ? CYAN : TEXT);
        }
        if (showMedia && titleTv != null) {
            boolean has = OverlayMedia.hasMedia();
            titleTv.setText(has ? OverlayMedia.title()
                    : OverlayMedia.available() ? "Chưa phát gì · mở tab Nhạc để chọn" : "Mở app để bắt đầu phát");
            channelTv.setText(has ? OverlayMedia.channel() : "");
            playBtn.setText(OverlayMedia.isPlaying() ? "❚❚" : "▶");
            audioBtn.setText(OverlayMedia.audioOnly() ? "♫ Chỉ âm thanh: BẬT" : "♫ Chỉ âm thanh: TẮT");
            audioBtn.setTextColor(OverlayMedia.audioOnly() ? CYAN : TEXT);
        }
    }
}
