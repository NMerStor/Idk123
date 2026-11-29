package com.tensei.ytxtube

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.chessassistant.capture.CaptureRequestActivity
import com.chessassistant.capture.ScreenCaptureService
import com.chessassistant.overlay.OverlayService
import com.chessassistant.util.ChessState
import com.chessassistant.util.Prefs
import kotlinx.coroutines.delay

/** "Chess" tab: permissions, settings and live status of the board assistant. */
@Composable
fun ChessScreen(contentPadding: PaddingValues) {
    val ctx = LocalContext.current

    var canOverlay by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var running by remember { mutableStateOf(ChessState.captureRunning) }
    var bubble by remember { mutableStateOf(ChessState.bubbleRunning) }
    var status by remember { mutableStateOf(ChessState.status) }
    var eval by remember { mutableStateOf(ChessState.eval) }
    var info by remember { mutableStateOf(ChessState.boardInfo) }
    var manual by remember { mutableStateOf(Prefs.manualOnly(ctx)) }
    var black by remember { mutableStateOf(Prefs.userSide(ctx) == "b") }
    var thinkMs by remember { mutableIntStateOf(Prefs.thinkMs(ctx)) }
    var multiPv by remember { mutableIntStateOf(Prefs.multiPv(ctx)) }

    // Cheap poll: the service writes to plain static fields.
    LaunchedEffect(Unit) {
        while (true) {
            canOverlay = Settings.canDrawOverlays(ctx)
            running = ChessState.captureRunning
            bubble = ChessState.bubbleRunning
            status = ChessState.status
            eval = ChessState.eval
            info = ChessState.boardInfo
            manual = Prefs.manualOnly(ctx)
            delay(700)
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        launchCapture(ctx)
    }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader(title = "Chess Assistant", brandMark = false)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.avatar), null, Modifier.size(64.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text("Trợ lý cờ vua", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Nút tròn nổi trên màn hình. Chạm để mở bảng điều khiển.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        // ---- status
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (running) "Đang quét" else "Chưa quét", fontWeight = FontWeight.Bold)
                Text(status)
                if (eval.isNotEmpty()) Text(eval, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                if (info.isNotEmpty()) Text(info, style = MaterialTheme.typography.bodySmall)
            }
        }

        // ---- permission
        if (!canOverlay) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Cần quyền \"Hiển thị trên ứng dụng khác\" để vẽ nút nổi và mũi tên gợi ý.")
                    Button(onClick = {
                        ctx.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }) { Text("Cấp quyền") }
                }
            }
        }

        // ---- main actions
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (running) {
                Button(
                    onClick = {
                        ctx.startService(Intent(ctx, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_STOP))
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Dừng quét") }
            } else {
                Button(
                    enabled = canOverlay,
                    onClick = {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else launchCapture(ctx)
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Bắt đầu quét") }
            }
            OutlinedButton(
                enabled = canOverlay,
                onClick = {
                    if (bubble) ctx.startService(Intent(ctx, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
                    else {
                        Prefs.setBubbleOn(ctx, true)
                        ContextCompat.startForegroundService(ctx, Intent(ctx, OverlayService::class.java))
                    }
                },
                modifier = Modifier.weight(1f),
            ) { Text(if (bubble) "Tắt nút nổi" else "Bật nút nổi") }
        }

        // ---- side
        SectionTitle("Bạn cầm quân")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !black, onClick = {
                black = false; ScreenCaptureService.setSide(ctx, com.chessassistant.util.Side.WHITE)
            }, label = { Text("Trắng") })
            FilterChip(selected = black, onClick = {
                black = true; ScreenCaptureService.setSide(ctx, com.chessassistant.util.Side.BLACK)
            }, label = { Text("Đen") })
        }

        // ---- engine
        SectionTitle("Engine")
        Text("Thời gian suy nghĩ: ${thinkMs} ms")
        Slider(
            value = thinkMs.toFloat(),
            onValueChange = { thinkMs = (it / 100f).toInt() * 100 },
            onValueChangeFinished = { Prefs.get(ctx).edit().putInt(Prefs.KEY_THINK_MS, thinkMs).apply() },
            valueRange = 300f..5000f,
        )
        Text("Số mũi tên gợi ý")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in 1..3) FilterChip(selected = multiPv == n, onClick = {
                multiPv = n; Prefs.get(ctx).edit().putInt(Prefs.KEY_MULTIPV, n).apply()
            }, label = { Text("$n") })
        }

        // ---- board
        SectionTitle("Bàn cờ")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (manual) "Chỉ dùng khung thủ công" else "Tự nhận diện (khung thủ công là dự phòng)")
                Text(
                    "Tự động luôn chạy trước. Chỉnh tay khi bàn cờ bị lệch.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = manual, onCheckedChange = {
                if (it && Prefs.manualRect(ctx) == null) adjustBoard(ctx)
                else { Prefs.setManualOnly(ctx, it); manual = it; ScreenCaptureService.boardSettingsChanged() }
            })
        }
        OutlinedButton(enabled = canOverlay, onClick = { adjustBoard(ctx) }, modifier = Modifier.fillMaxWidth()) {
            Text("Chỉnh bàn cờ")
        }
        OutlinedButton(onClick = { ScreenCaptureService.recalibrate() }, enabled = running, modifier = Modifier.fillMaxWidth()) {
            Text("Hiệu chuẩn lại (cần thế cờ ban đầu)")
        }
        Text(
            "Lần đầu hãy mở ván cờ ở thế ban đầu để app học hình quân cờ.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(24.dp))
    }
}

private fun launchCapture(ctx: Context) {
    ctx.startActivity(Intent(ctx, CaptureRequestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun adjustBoard(ctx: Context) {
    if (!Settings.canDrawOverlays(ctx)) return
    ContextCompat.startForegroundService(
        ctx, Intent(ctx, OverlayService::class.java).setAction(OverlayService.ACTION_ADJUST)
    )
}
