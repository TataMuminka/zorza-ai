package pl.tatamuminka.klientai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.tatamuminka.klientai.settings.AppSettings
import pl.tatamuminka.klientai.settings.SettingsRepository
import pl.tatamuminka.klientai.ui.home.HomeScreen
import pl.tatamuminka.klientai.ui.settings.SettingsScreen
import pl.tatamuminka.klientai.ui.theme.KlientAiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = SettingsRepository(applicationContext)
        setContent {
            val scope = rememberCoroutineScope()
            val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            var showSettings by rememberSaveable { mutableStateOf(false) }

            KlientAiTheme(settings) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AnimatedContent(
                        targetState = showSettings,
                        transitionSpec = {
                            if (targetState) {
                                (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                                    (slideOutHorizontally { -it / 6 } + fadeOut())
                            } else {
                                (slideInHorizontally { -it / 6 } + fadeIn()) togetherWith
                                    (slideOutHorizontally { it / 4 } + fadeOut())
                            }
                        },
                        label = "screenTransition",
                    ) { settingsOpen ->
                        if (settingsOpen) {
                            SettingsScreen(
                                settings = settings,
                                onBack = { showSettings = false },
                                onThemeMode = { value -> scope.launch { repository.setThemeMode(value) } },
                                onMaterialYou = { value -> scope.launch { repository.setMaterialYou(value) } },
                                onPalette = { value -> scope.launch { repository.setPalette(value) } },
                                onAmoled = { value -> scope.launch { repository.setAmoled(value) } },
                                onVariant = { value -> scope.launch { repository.setVariant(value) } },
                                onSpeed = { value -> scope.launch { repository.setSpeed(value) } },
                                onIntensity = { value -> scope.launch { repository.setIntensity(value) } },
                                onSoftness = { value -> scope.launch { repository.setSoftness(value) } },
                                onReduceMotion = { value -> scope.launch { repository.setReduceMotion(value) } },
                            )
                        } else {
                            HomeScreen(
                                settings = settings,
                                onOpenSettings = { showSettings = true },
                            )
                        }
                    }
                }
            }
        }
    }
}
