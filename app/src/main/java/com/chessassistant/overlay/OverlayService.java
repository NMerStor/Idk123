package com.chessassistant.overlay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import androidx.core.app.NotificationCompat;

import com.chessassistant.capture.CaptureRequestActivity;
import com.chessassistant.capture.ScreenCaptureService;
import com.chessassistant.util.ChessState;
import com.chessassistant.util.Prefs;
import com.chessassistant.util.Side;
import com.tensei.ytxtube.R;

import java.util.List;

/**
 * Owns every overlay window: the click-through arrow layer, the avatar bubble + panel and the
 * board adjuster. The capture service talks to it through the static helpers below.
 */
public class OverlayService extends Service implements AssistantOverlay.Listener {

    private static final String CHANNEL_ID = "chess_assistant_overlay";
    public static final String ACTION_STOP = "com.chessassistant.STOP_OVERLAY";
    public static final String ACTION_ADJUST = "com.chessassistant.ADJUST_BOARD";

    private static volatile OverlayService instance;
    private final Handler main = new Handler(Looper.getMainLooper());

    private WindowManager wm;
    private ArrowOverlayView arrows;
    private AssistantOverlay assistant;
    private BoardAdjustView adjuster;
    private int screenW, screenH;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            Prefs.setBubbleOn(this, false);
            stopSelf();
            return START_NOT_STICKY;
        }
        startAsForeground();
        if (!android.provider.Settings.canDrawOverlays(this)) {
            ChessState.status = "Thiếu quyền hiển thị trên ứng dụng khác";
            stopSelf();
            return START_NOT_STICKY;
        }
        if (assistant == null) {
            addArrowLayer();
            assistant = new AssistantOverlay(this, this);
            assistant.attach();
            ChessState.bubbleRunning = true;
        }
        if (intent != null && ACTION_ADJUST.equals(intent.getAction())) {
            main.post(this::onAdjustBoard);
        }
        return START_STICKY;
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                    getString(R.string.notif_overlay_channel), NotificationManager.IMPORTANCE_MIN));
        }
        PendingIntent stop = PendingIntent.getService(this, 2,
                new Intent(this, OverlayService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notif_overlay_text))
                .setSmallIcon(R.mipmap.ic_launcher)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .addAction(0, getString(R.string.notif_stop), stop)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(8, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(8, n);
        }
    }

    private void addArrowLayer() {
        arrows = new ArrowOverlayView(this);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try { wm.addView(arrows, lp); } catch (Exception ignored) {}
    }

    @Override public void onDestroy() {
        instance = null;
        ChessState.bubbleRunning = false;
        closeAdjuster();
        if (assistant != null) assistant.detach();
        if (arrows != null) try { wm.removeView(arrows); } catch (Exception ignored) {}
        assistant = null;
        arrows = null;
        super.onDestroy();
    }

    // ---------------------------------------------------------------- static API for the capture service

    public static boolean isRunning() { return instance != null; }

    public static void pushArrows(final List<ArrowOverlayView.Arrow> a, final Rect bounds) {
        final OverlayService s = instance;
        if (s == null) return;
        s.main.post(() -> {
            if (s.arrows == null) return;
            s.arrows.setBoardBounds(bounds);
            s.arrows.setArrows(a);
        });
    }

    public static void setBoardBounds(final Rect r) {
        final OverlayService s = instance;
        if (s == null) return;
        s.main.post(() -> { if (s.arrows != null) s.arrows.setBoardBounds(r); });
    }

    public static void setBoardFrameColor(final int c) {
        final OverlayService s = instance;
        if (s == null) return;
        s.main.post(() -> { if (s.arrows != null) s.arrows.setBoardFrameColor(c); });
    }

    public static void clearArrowsOnly() {
        final OverlayService s = instance;
        if (s == null) return;
        s.main.post(() -> { if (s.arrows != null) s.arrows.clearArrowsOnly(); });
    }

    public static void clearAll() {
        final OverlayService s = instance;
        if (s == null) return;
        s.main.post(() -> { if (s.arrows != null) s.arrows.clearAll(); });
    }

    // ------------------------------------------------------------------------ AssistantOverlay.Listener

    @Override public void onStartCapture() {
        Intent i = new Intent(this, CaptureRequestActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        startActivity(i);
    }

    @Override public void onPauseToggle() {
        ScreenCaptureService.setPaused(!ChessState.paused);
    }

    @Override public void onStopCapture() {
        startService(new Intent(this, ScreenCaptureService.class).setAction(ScreenCaptureService.ACTION_STOP));
    }

    @Override public void onRecalibrate() {
        ScreenCaptureService.recalibrate();
    }

    @Override public void onSideChange(Side side) {
        ScreenCaptureService.setSide(this, side);
    }

    @Override public void onBoardModeChange(boolean manualOnly) {
        if (manualOnly && Prefs.manualRect(this) == null) {
            onAdjustBoard();
            return;
        }
        Prefs.setManualOnly(this, manualOnly);
        ScreenCaptureService.boardSettingsChanged();
    }

    @Override public void onAdjustBoard() {
        if (adjuster != null) return;
        Rect start = Prefs.manualRect(this);
        if (start == null) start = ChessState.lastBoard;
        adjuster = new BoardAdjustView(this, start, screenW, screenH, new BoardAdjustView.Callback() {
            @Override public void onSave(Rect r) {
                Prefs.setManualRect(OverlayService.this, r);
                Prefs.setManualOnly(OverlayService.this, true);
                ScreenCaptureService.boardSettingsChanged();
                closeAdjuster();
            }
            @Override public void onAuto() {
                Prefs.setManualOnly(OverlayService.this, false);
                ScreenCaptureService.boardSettingsChanged();
                closeAdjuster();
            }
            @Override public void onCancel() { closeAdjuster(); }
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            wm.addView(adjuster, lp);
            if (assistant != null) assistant.setBubbleVisible(false);
            if (arrows != null) arrows.clearAll();
        } catch (Exception e) {
            adjuster = null;
        }
    }

    private void closeAdjuster() {
        if (adjuster != null) {
            try { wm.removeView(adjuster); } catch (Exception ignored) {}
            adjuster = null;
        }
        if (assistant != null) assistant.setBubbleVisible(true);
    }

    @Override public void onCloseAll() {
        onStopCapture();
        Prefs.setBubbleOn(this, false);
        stopSelf();
    }
}
