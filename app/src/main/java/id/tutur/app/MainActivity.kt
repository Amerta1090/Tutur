package id.tutur.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import id.tutur.app.data.ReaderPreferencesRepository
import id.tutur.app.data.ReaderPrefs
import id.tutur.app.ui.library.LibraryScreen
import id.tutur.app.ui.reader.ReaderScreen
import id.tutur.app.ui.theme.TuturTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefsRepo = remember { ReaderPreferencesRepository(applicationContext) }
            val prefs by prefsRepo.prefs.collectAsState(initial = ReaderPrefs())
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

            TuturTheme(mode = prefs.themeMode) {
                NavHost(
                    navController = navController,
                    startDestination = "library",
                ) {
                    composable("library") {
                        LibraryScreen(
                            currentTheme = prefs.themeMode,
                            onThemeSelected = { mode ->
                                scope.launch { prefsRepo.setThemeMode(mode) }
                            },
                            onOpenBook = { bookId ->
                                navController.navigate("reader/$bookId")
                            },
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
}
