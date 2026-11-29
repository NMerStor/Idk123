package com.chessassistant.capture;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.chessassistant.util.Prefs;

/** Invisible trampoline: asks for screen-capture consent, then hands the token to the service. */
public class CaptureRequestActivity extends Activity {
    private static final int REQ = 4711;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        try {
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ);
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được yêu cầu quay màn hình", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ && res == RESULT_OK && data != null) {
            Intent i = new Intent(this, ScreenCaptureService.class)
                    .putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, res)
                    .putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
                    .putExtra(ScreenCaptureService.EXTRA_USER_SIDE, Prefs.userSide(this));
            ContextCompat.startForegroundService(this, i);
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
