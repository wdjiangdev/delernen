package com.wdjiangdev.delernen.nav

import android.net.Uri
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.ui.platform.LocalContext
import com.wdjiangdev.delernen.data.srs.SrsRepository
import com.wdjiangdev.delernen.ui.components.LocalOpenAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wdjiangdev.delernen.ui.course.CourseDetailScreen
import com.wdjiangdev.delernen.ui.memorize.MemorizeScreen
import com.wdjiangdev.delernen.ui.notes.NoteDetailScreen
import com.wdjiangdev.delernen.ui.reference.ReferenceScreen
import com.wdjiangdev.delernen.ui.star.StarMapScreen
import com.wdjiangdev.delernen.ui.star.StarVerbScreen
import com.wdjiangdev.delernen.ui.theme.DelernenColors
import com.wdjiangdev.delernen.ui.account.AccountScreen
import com.wdjiangdev.delernen.ui.vocab.VocabScreen
import com.wdjiangdev.delernen.ui.weg.WegLessonScreen
import com.wdjiangdev.delernen.ui.weg.WegScreen

private const val SCREEN_STAR = "star"
private const val SCREEN_VOCAB = "vocab"
private const val SCREEN_MEMORIZE = "memorize"
private const val SCREEN_REF = "reference"
private const val SCREEN_WEG = "weg"
private const val SCREEN_ACCOUNT = "account"

private val TOP_LEVEL =
    setOf(SCREEN_STAR, SCREEN_VOCAB, SCREEN_MEMORIZE, SCREEN_REF, SCREEN_WEG)

private data class TabItem(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    TabItem(SCREEN_STAR, "星图", Icons.Default.Star),
    TabItem(SCREEN_VOCAB, "词表", Icons.Default.FormatListBulleted),
    TabItem(SCREEN_MEMORIZE, "背单词", Icons.Default.Memory),
    TabItem(SCREEN_REF, "参考", Icons.Default.LibraryBooks),
    TabItem(SCREEN_WEG, "DW课", Icons.Default.PlayCircleFilled)
)

/** 上次停留的一级页签（下次打开 App 直接回到这里），默认星图。 */
private object LastTabStore {
    private const val FILE = "app_nav"
    private const val KEY = "last_tab"
    fun get(ctx: android.content.Context): String {
        val v = ctx.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).getString(KEY, null)
        return if (v != null && v in TOP_LEVEL) v else SCREEN_STAR
    }
    fun set(ctx: android.content.Context, v: String) {
        ctx.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit().putString(KEY, v).apply()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppRoot() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val startTab = remember { LastTabStore.get(context) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isTopLevel = currentRoute in TOP_LEVEL
    LaunchedEffect(currentRoute) {
        if (currentRoute != null && currentRoute in TOP_LEVEL) LastTabStore.set(context, currentRoute)
    }
    // 底栏「背单词」角标：今日到期待复习数（换页时重算，停留时每分钟刷新）
    val dueCount by produceState(0, currentRoute) {
        val repo = SrsRepository(context.applicationContext)
        while (true) {
            value = try {
                withContext(Dispatchers.Default) { repo.dueCountToday() }
            } catch (e: Exception) {
                value
            }
            delay(60_000L)
        }
    }
    val openAccount: () -> Unit = {
        navController.navigate(SCREEN_ACCOUNT) { launchSingleTop = true }
    }

    // 外层 Scaffold 不处理系统栏 insets（contentWindowInsets = 0）：状态栏由各页面自己的
    // TopAppBar 处理，导航栏由 NavigationBar 自己处理；innerPadding 只剩底栏高度，
    // 并通过 consumeWindowInsets 告诉内层 Scaffold 这部分已经消费，避免 insets 算两次。
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (isTopLevel) {
                NavigationBar(containerColor = DelernenColors.BgCard) {
                    val current = currentRoute.orEmpty()
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = current == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                if (tab.route == SCREEN_MEMORIZE && dueCount > 0) {
                                    BadgedBox(badge = {
                                        Badge { Text(if (dueCount > 99) "99+" else "$dueCount") }
                                    }) {
                                        Icon(tab.icon, contentDescription = "${tab.label}（今日待复习 $dueCount）")
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            },
                            label = { Text(tab.label, maxLines = 1, softWrap = false) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = DelernenColors.Accent2,
                                selectedTextColor = DelernenColors.Accent2,
                                indicatorColor = DelernenColors.AccentDeep
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        CompositionLocalProvider(LocalOpenAccount provides openAccount) {
        NavHost(
            navController = navController,
            startDestination = startTab,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            composable(SCREEN_STAR) { StarMapScreen(navController) }

            composable(
                "star/verb/{range}/{stem}",
                arguments = listOf(
                    navArgument("range") { type = NavType.StringType },
                    navArgument("stem") { type = NavType.StringType }
                )
            ) { entry ->
                StarVerbScreen(
                    range = entry.arguments?.getString("range") ?: "a1a2",
                    stem = Uri.decode(entry.arguments?.getString("stem") ?: ""),
                    onBack = { navController.popBackStack() }
                )
            }

            composable(SCREEN_VOCAB) { VocabScreen() }
            composable(SCREEN_MEMORIZE) { MemorizeScreen() }
            composable(SCREEN_REF) { ReferenceScreen(navController) }

            composable(
                "course/{num}",
                arguments = listOf(navArgument("num") { type = NavType.StringType })
            ) { entry ->
                CourseDetailScreen(
                    num = entry.arguments?.getString("num") ?: "",
                    onBack = { navController.popBackStack() }
                )
            }

            composable(SCREEN_WEG) { WegScreen(navController) }

            composable(
                "weg/{level}/{num}",
                arguments = listOf(
                    navArgument("level") { type = NavType.StringType },
                    navArgument("num") { type = NavType.IntType }
                )
            ) { entry ->
                WegLessonScreen(
                    level = entry.arguments?.getString("level") ?: "a1",
                    num = entry.arguments?.getInt("num") ?: 1,
                    onBack = { navController.popBackStack() },
                    onGoMemorize = {
                        navController.navigate(SCREEN_MEMORIZE) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }

            composable(SCREEN_ACCOUNT) { AccountScreen(onBack = { navController.popBackStack() }) }

            composable(
                "note/{index}",
                arguments = listOf(navArgument("index") { type = NavType.IntType })
            ) { entry ->
                val index = entry.arguments?.getInt("index") ?: 0
                NoteDetailScreen(index = index, onBack = { navController.popBackStack() })
            }
        }
        }
    }
}
