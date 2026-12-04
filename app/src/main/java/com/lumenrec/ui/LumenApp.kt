package com.lumenrec.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lumenrec.R
import com.lumenrec.data.SettingsStore
import com.lumenrec.recorder.FloatingButtonService
import com.lumenrec.recorder.RecorderState

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Início", Icons.Filled.Home),
    Tab("library", "Biblioteca", Icons.Filled.VideoLibrary),
    Tab("settings", "Ajustes", Icons.Filled.Settings),
    Tab("mascot", "Mascote", Icons.Filled.Face),
)

@Composable
fun LumenApp(onStart: () -> Unit, onPause: () -> Unit, onResume: () -> Unit, onStop: () -> Unit) {
    val s by SettingsStore.flow.collectAsStateWithLifecycle()
    val ui by RecorderState.ui.collectAsStateWithLifecycle()
    val accent = Accents[s.accent.coerceIn(0, Accents.lastIndex)].first
    val ctx = LocalContext.current
    LaunchedEffect(s.floatingButton, s.floatSizeDp, s.accent) { FloatingButtonService.sync(ctx) }

    LumenTheme(accent) {
        val nav = rememberNavController()
        val route by nav.currentBackStackEntryAsState()
        val current = route?.destination?.route
        Box(Modifier.fillMaxSize().background(Color(0xFF0A0612))) {
            // floresta roxa (imagem de referência) desvanecendo no topo
            Image(
                painterResource(R.drawable.bg_forest), null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(260.dp),
                alpha = 0.55f,
            )
            Box(
                Modifier.fillMaxWidth().height(260.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF0A0612))))
            )
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    if (current != null && !current.startsWith("player")) NavigationBar(containerColor = Color(0xEE140C22)) {
                        tabs.forEach { t ->
                            NavigationBarItem(
                                selected = current == t.route,
                                onClick = { nav.navigate(t.route) { launchSingleTop = true; popUpTo("home") } },
                                icon = { Icon(t.icon, t.label) }, label = { Text(t.label) },
                                colors = NavigationBarItemDefaults.colors(indicatorColor = accent.copy(alpha = 0.25f)),
                            )
                        }
                    }
                },
            ) { pad ->
                NavHost(nav, "home", Modifier.padding(pad)) {
                    composable("home") { HomeScreen(ui, s, accent, onStart, onPause, onResume, onStop) }
                    composable("library") { LibraryScreen(ui.savedTick) { id -> nav.navigate("player/$id") } }
                    composable("settings") { SettingsScreen(s) }
                    composable("mascot") { CustomizeScreen(s) }
                    composable("player/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                        PlayerScreen(it.arguments!!.getLong("id"))
                    }
                }
            }
        }
    }
}
