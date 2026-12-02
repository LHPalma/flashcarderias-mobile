package io.github.lhpalma.flashcards

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.lhpalma.flashcards.ui.screens.DeckScreen
import io.github.lhpalma.flashcards.ui.screens.DecksScreen
import io.github.lhpalma.flashcards.ui.screens.ProgressScreen
import io.github.lhpalma.flashcards.ui.screens.SettingsScreen
import io.github.lhpalma.flashcards.ui.screens.StudyScreen
import io.github.lhpalma.flashcards.ui.theme.FlashcardsTheme
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Todos os temas têm fundo claro: ícones escuros na barra de status e na de navegação.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val app = application as FlashcardsApp
        val themeFlow = app.repo.observeSettings().map { it.theme }

        setContent {
            val theme by themeFlow.collectAsStateWithLifecycle(initialValue = app.prefs.theme)
            LaunchedEffect(theme) { app.prefs.theme = theme }
            FlashcardsTheme(theme) { AppNav() }
        }
    }
}

@androidx.compose.runtime.Composable
internal fun AppNav() {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(navController = nav, startDestination = "decks") {
        composable("decks") {
            DecksScreen(
                openDeck = { nav.navigate("deck/$it") },
                study = { nav.navigate("study/$it") },
                openProgress = { nav.navigate("progress") },
                openSettings = { nav.navigate("settings") },
            )
        }
        composable("deck/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            DeckScreen(
                deckId = entry.arguments?.getLong("id") ?: 0L,
                onBack = back,
                study = { nav.navigate("study/$it") },
            )
        }
        // "study/5", ou com estudo personalizado: "study/5?mode=cram&tag=verbos".
        composable(
            "study/{scope}?mode={mode}&tag={tag}",
            arguments = listOf(
                navArgument("scope") { type = NavType.StringType },
                navArgument("mode") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("tag") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            val args = entry.arguments
            StudyScreen(scope = args?.getString("scope") ?: "all", mode = args?.getString("mode"), tag = args?.getString("tag"), onLeave = back)
        }
        composable("progress") { ProgressScreen(onBack = back) }
        composable("settings") { SettingsScreen(onBack = back) }
    }
}
