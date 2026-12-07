package id.tutur.app

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import id.tutur.app.data.ReaderPreferencesRepository
import id.tutur.app.data.ReaderPrefs
import id.tutur.app.service.TtsPlaybackService
import id.tutur.app.tts.VoiceModelManager
import id.tutur.app.ui.library.LibraryScreen
import id.tutur.app.ui.reader.ReaderScreen
import id.tutur.app.ui.theme.TuturTheme
import id.tutur.app.ui.voice.VoiceManagerScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val pendingOpenBookId = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractNotificationBookId(intent)
        enableEdgeToEdge()
        setContent {
            val prefsRepo = remember { ReaderPreferencesRepository(applicationContext) }
            val prefs by prefsRepo.prefs.collectAsState(initial = ReaderPrefs())
            val openBookId by pendingOpenBookId.collectAsState()
            val scope = rememberCoroutineScope()
            val navController = rememberNavController()

            LaunchedEffect(prefs.themeMode) {
                val style = if (prefs.themeMode.isDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            LaunchedEffect(openBookId) {
                val targetId = openBookId ?: return@LaunchedEffect
                pendingOpenBookId.value = null
                navController.navigate("reader/$targetId") {
                    launchSingleTop = true
                }
            }

            TuturTheme(mode = prefs.themeMode) {
                NavHost(
                    navController = navController,
                    startDestination = "library",
                ) {
                    composable("library") {
                        var isPiperInstalled by remember { mutableStateOf(true) }
                        LaunchedEffect(prefs.voiceOnboardingDismissed) {
                            isPiperInstalled = withContext(Dispatchers.IO) {
                                VoiceModelManager.isModelInstalled(applicationContext)
                            }
                        }
                        LibraryScreen(
                            currentTheme = prefs.themeMode,
                            onThemeSelected = { mode ->
                                scope.launch { prefsRepo.setThemeMode(mode) }
                            },
                            onOpenBook = { bookId ->
                                navController.navigate("reader/$bookId")
                            },
                            onOpenVoiceManager = {
                                navController.navigate("voice")
                            },
                            showVoiceOnboarding = !isPiperInstalled && !prefs.voiceOnboardingDismissed,
                            onDismissVoiceOnboarding = {
                                scope.launch { prefsRepo.dismissVoiceOnboarding() }
                            },
                        )
                    }
                    composable("voice") {
                        VoiceManagerScreen(
                            onBack = { navController.popBackStack() },
                            isDarkTheme = prefs.themeMode.isDark,
                        )
                    }
                    composable(
                        route = "reader/{bookId}",
                        arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
                    ) { backStackEntry ->
                        val bookId = backStackEntry.arguments?.getLong("bookId") ?: return@composable
                        ReaderScreen(
                            bookId = bookId,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractNotificationBookId(intent)
    }

    private fun extractNotificationBookId(intent: Intent?) {
        val bookId = intent?.getLongExtra(TtsPlaybackService.EXTRA_BOOK_ID, -1L) ?: -1L
        if (bookId > 0L) {
            pendingOpenBookId.value = bookId
        }
    }
}
