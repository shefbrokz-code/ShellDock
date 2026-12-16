package com.shelldock.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.shelldock.app.ui.edit.EditHostScreen
import com.shelldock.app.ui.files.FilesScreen
import com.shelldock.app.ui.home.HomeScreen
import com.shelldock.app.ui.terminal.TerminalScreen
import com.shelldock.app.ui.theme.ShellDockTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            ShellDockTheme {
                Surface(color = MaterialTheme.colorScheme.background) { AppNav() }
            }
        }
    }
}

@Composable
private fun AppNav() {
    val nav = rememberNavController()
    NavHost(
        navController = nav,
        startDestination = "home",
        enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 10 } },
        exitTransition = { fadeOut(tween(150)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(150)) + slideOutHorizontally(tween(220)) { it / 10 } },
    ) {
        composable("home") {
            HomeScreen(
                onAdd = { nav.navigate("edit/new") },
                onEdit = { nav.navigate("edit/$it") },
                onTerminal = { nav.navigate("terminal/$it") },
                onFiles = { nav.navigate("files/$it") },
            )
        }
        composable("edit/{id}") { e ->
            EditHostScreen(id = e.arguments?.getString("id") ?: "new", onDone = { nav.popBackStack() })
        }
        composable("terminal/{id}") { e ->
            TerminalScreen(
                hostId = e.arguments?.getString("id") ?: "",
                onBack = { nav.popBackStack() },
                onFiles = { nav.navigate("files/$it") },
            )
        }
        composable("files/{id}") { e ->
            FilesScreen(
                hostId = e.arguments?.getString("id") ?: "",
                onBack = { nav.popBackStack() },
                onTerminal = { nav.navigate("terminal/$it") },
            )
        }
    }
}
