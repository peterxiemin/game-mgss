package com.mgss.haunteddorm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mgss.haunteddorm.game.config.MetaProgressStore
import com.mgss.haunteddorm.game.engine.SoundEffect
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.ui.design.DormTokens
import kotlin.math.roundToInt

/**
 * 可复用的音频控制面板：独立开关 + 音量滑块（背景氛围音乐 / 游戏空间音效），实时生效并持久化。
 */
@Composable
fun AudioSettingsSection(
    metaStore: MetaProgressStore,
    soundSink: SoundSink,
    onAudioChanged: () -> Unit = {}
) {
    var bgmEnabled by remember { mutableStateOf(!metaStore.isMuted && metaStore.isBgmEnabled) }
    var sfxEnabled by remember { mutableStateOf(!metaStore.isMuted && metaStore.isSfxEnabled) }
    var bgmVol by remember { mutableFloatStateOf(metaStore.bgmVolumePercent / 100f) }
    var sfxVol by remember { mutableFloatStateOf(metaStore.sfxVolumePercent / 100f) }

    fun syncMuteState(nextBgm: Boolean, nextSfx: Boolean) {
        val allOff = !nextBgm && !nextSfx
        metaStore.isMuted = allOff
        soundSink.isMuted = allOff
        onAudioChanged()
    }

    Surface(
        color = Color(0xCC120E20),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, DormTokens.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 背景音乐 & 危机心跳层
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "🎵 午夜氛围与心跳音乐",
                        color = DormTokens.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (bgmEnabled) "音量 ${(bgmVol * 100f).roundToInt()}%" else "已关闭",
                        color = DormTokens.TextSecondary,
                        fontSize = 10.5.sp
                    )
                }
                AudioToggleChip(
                    enabled = bgmEnabled,
                    onClick = {
                        bgmEnabled = !bgmEnabled
                        metaStore.isBgmEnabled = bgmEnabled
                        soundSink.isBgmEnabled = bgmEnabled
                        syncMuteState(bgmEnabled, sfxEnabled)
                        if (sfxEnabled) soundSink.play(SoundEffect.UI_CLICK)
                    }
                )
            }
            Slider(
                value = bgmVol,
                onValueChange = { v ->
                    bgmVol = v
                    val pct = (v * 100f).roundToInt().coerceIn(0, 100)
                    metaStore.bgmVolumePercent = pct
                    soundSink.bgmVolume = pct / 100f
                    if (!bgmEnabled && pct > 0) {
                        bgmEnabled = true
                        metaStore.isBgmEnabled = true
                        soundSink.isBgmEnabled = true
                        syncMuteState(bgmEnabled, sfxEnabled)
                    }
                },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = DormTokens.GhostPurple,
                    activeTrackColor = DormTokens.GhostPurple,
                    inactiveTrackColor = DormTokens.BorderSubtle
                ),
                modifier = Modifier.height(26.dp)
            )

            // 空间立体声游戏音效
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "🔊 立体声战斗与恐怖音效",
                        color = DormTokens.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (sfxEnabled) "音量 ${(sfxVol * 100f).roundToInt()}%" else "已关闭",
                        color = DormTokens.TextSecondary,
                        fontSize = 10.5.sp
                    )
                }
                AudioToggleChip(
                    enabled = sfxEnabled,
                    onClick = {
                        sfxEnabled = !sfxEnabled
                        metaStore.isSfxEnabled = sfxEnabled
                        soundSink.isSfxEnabled = sfxEnabled
                        syncMuteState(bgmEnabled, sfxEnabled)
                        if (sfxEnabled) soundSink.play(SoundEffect.UI_CLICK)
                    }
                )
            }
            Slider(
                value = sfxVol,
                onValueChange = { v ->
                    sfxVol = v
                    val pct = (v * 100f).roundToInt().coerceIn(0, 100)
                    metaStore.sfxVolumePercent = pct
                    soundSink.sfxVolume = pct / 100f
                    if (!sfxEnabled && pct > 0) {
                        sfxEnabled = true
                        metaStore.isSfxEnabled = true
                        soundSink.isSfxEnabled = true
                        syncMuteState(bgmEnabled, sfxEnabled)
                    }
                },
                onValueChangeFinished = {
                    if (sfxEnabled) soundSink.play(SoundEffect.UI_CLICK)
                },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = DormTokens.EnergyCyan,
                    activeTrackColor = DormTokens.EnergyCyan,
                    inactiveTrackColor = DormTokens.BorderSubtle
                ),
                modifier = Modifier.height(26.dp)
            )
        }
    }
}

@Composable
private fun AudioToggleChip(enabled: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        color = if (enabled) Color(0x334ADE80) else Color(0x33FF3B5C),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            if (enabled) DormTokens.SafeGreen.copy(alpha = 0.8f) else DormTokens.DangerCrimson.copy(alpha = 0.7f)
        )
    ) {
        Text(
            text = if (enabled) "开启" else "关闭",
            color = if (enabled) DormTokens.SafeGreen else DormTokens.DangerCrimson,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun AudioSettingsDialog(
    metaStore: MetaProgressStore,
    soundSink: SoundSink,
    onAudioChanged: () -> Unit = {},
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.2.dp, DormTokens.BorderAccent)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "音频与恐怖氛围设置",
                    color = DormTokens.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "戴耳机可获得更佳的走廊立体声方位与心跳沉浸感",
                    color = DormTokens.TextSecondary,
                    fontSize = 11.5.sp
                )
                Spacer(modifier = Modifier.height(14.dp))
                AudioSettingsSection(
                    metaStore = metaStore,
                    soundSink = soundSink,
                    onAudioChanged = onAudioChanged
                )
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        soundSink.play(SoundEffect.UI_CLICK)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DormTokens.GhostPurple,
                        contentColor = Color.White
                    )
                ) {
                    Text("完成", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
