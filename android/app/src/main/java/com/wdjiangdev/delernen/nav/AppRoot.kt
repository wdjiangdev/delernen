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
import androidx.compose.runtime.getValue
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
    setOf(SCREEN_STAR, SCREEN_VOCAB, SCREEN_MEMORIZE, SCREEN_REF, SCREEN_WEG, SCREEN_ACCOUNT)

private data class TabItem(val route: String, val label: String, val icon: ImageVector)

/** 账号图标：Material person 轮廓自绘（本工程 material-icons 只有裁剪集，无 Person/AccountCircle）。 */
private val AccountIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Account",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 12f)
            curveTo(14.21f, 12f, 16f, 10.21f, 16f, 8f)
            curveTo(16f, 5.79f, 14.21f, 4f, 12f, 4f)
            curveTo(9.79f, 4f, 8f, 5.79f, 8f, 8f)
            curveTo(8f, 10.21f, 9.79f, 12f, 12f, 12f)
            close()
            moveTo(12f, 14f)
            curveTo(9.33f, 14f, 4f, 15.34f, 4f, 18f)
            verticalLineTo(20f)
            horizontalLineTo(20f)
            verticalLineTo(18f)
            curveTo(20f, 15.34f, 14.67f, 14f, 12f, 14f)
            close()
        }
    }.build()
}

private val tabs = listOf(
    TabItem(SCREEN_STAR, "星图", Icons.Default.Star),
    TabItem(SCREEN_VOCAB, "词表", Icons.Default.FormatListBulleted),
    TabItem(SCREEN_MEMORIZE, "背单词", Icons.Default.Memory),
    TabItem(SCREEN_REF, "参考", Icons.Default.LibraryBooks),
    TabItem(SCREEN_WEG, "DW课", Icons.Default.PlayCircleFilled),
    TabItem(SCREEN_ACCOUNT, "账号", AccountIcon)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppRoot() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isTopLevel = currentRoute in TOP_LEVEL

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
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label, maxLines = 1, softWrap = false, fontSize = 11.sp) },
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
        NavHost(
            navController = navController,
            startDestination = SCREEN_STAR,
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

            composable(SCREEN_ACCOUNT) { AccountScreen() }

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
