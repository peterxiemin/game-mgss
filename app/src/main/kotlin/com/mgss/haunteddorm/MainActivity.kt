package com.mgss.haunteddorm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mgss.haunteddorm.game.config.MetaProgressStore
import com.mgss.haunteddorm.game.config.SharedPrefsKeyValueStore
import com.mgss.haunteddorm.game.engine.SoundManager
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.ui.GameScreen
import com.mgss.haunteddorm.ui.LobbyScreen
import com.mgss.haunteddorm.ui.design.DormTokens
import com.mgss.haunteddorm.ui.theme.HauntedDormTheme

class MainActivity : ComponentActivity() {
    private var soundManager: SoundManager? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        val metaStore = MetaProgressStore(SharedPrefsKeyValueStore(this))
        val manager = SoundManager(
            initialMuted = metaStore.isMuted,
            initialSfxEnabled = metaStore.isSfxEnabled,
            initialBgmEnabled = metaStore.isBgmEnabled,
            initialSfxVolume = metaStore.sfxVolumePercent / 100f,
            initialBgmVolume = metaStore.bgmVolumePercent / 100f,
            context = this
        )
        soundManager = manager

        setContent {
            HauntedDormTheme(darkTheme = true, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize(), color = DormTokens.NightBg) {
                    var activeMatch by remember { mutableStateOf<MatchConfig?>(null) }
                    var matchInstanceKey by remember { mutableIntStateOf(0) }

                    val currentConfig = activeMatch
                    if (currentConfig == null) {
                        LobbyScreen(
                            metaStore = metaStore,
                            soundSink = manager,
                            onStartMatch = { cfg ->
                                activeMatch = cfg
                                matchInstanceKey++
                            }
                        )
                    } else {
                        GameScreen(
                            matchKey = matchInstanceKey,
                            config = currentConfig,
                            metaStore = metaStore,
                            soundSink = manager,
                            onPlayAgain = {
                                matchInstanceKey++
                            },
                            onBackToLobby = {
                                activeMatch = null
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onPause() {
        soundManager?.onAppPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        soundManager?.onAppResume()
    }

    override fun onDestroy() {
        soundManager?.release()
        soundManager = null
        super.onDestroy()
    }
}
