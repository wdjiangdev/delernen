package com.wdjiangdev.delernen.ui.reference

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import com.wdjiangdev.delernen.ui.components.AccountActionButton
import com.wdjiangdev.delernen.ui.course.CourseListContent
import com.wdjiangdev.delernen.ui.notes.NotesListContent
import com.wdjiangdev.delernen.ui.theme.DelernenColors

private val TAB_TITLES = listOf("动词变化", "词类变化", "课程", "笔记")

private fun pageTab(page: String): Int = if (page == RulePages.WORTARTEN) 1 else 0

/**
 * 参考模块：课程（SharpLingo）、笔记（Alice）、动词变化规律、词类变化规律合为一个页签，
 * 顶部四个子页签切换；课程/笔记详情路由不变（course/{num}、note/{index}），
 * 两个变化规律页是网站同名页的原生版（[RuleNativePage]，数据由 build_android_data.py 从网页解析）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReferenceScreen(navController: NavHostController) {
    var savedTab by rememberSaveable { mutableIntStateOf(0) }
    val pagerState = rememberPagerState(initialPage = savedTab) { TAB_TITLES.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pagerState.currentPage) { savedTab = pagerState.currentPage }
    val goTo: (Int) -> Unit = { i -> scope.launch { pagerState.animateScrollToPage(i) } }

    Scaffold(topBar = { TopAppBar(title = { Text("参考") }, actions = { AccountActionButton() }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(
                selectedTabIndex = pagerState.currentPage,
                containerColor = DelernenColors.BgCard,
                contentColor = DelernenColors.Text
            ) {
                TAB_TITLES.forEachIndexed { i, title ->
                    Tab(
                        selected = pagerState.currentPage == i,
                        onClick = { goTo(i) },
                        text = { Text(title, maxLines = 1, softWrap = false) },
                        selectedContentColor = DelernenColors.Accent2,
                        unselectedContentColor = DelernenColors.Text2
                    )
                }
            }
            // 左右滑动切换子页签；四页全部常驻（beyondViewportPageCount = 3），
            // 切换不重建，展开状态、搜索词与滚动位置都保留。四页都是原生列表，Pager 统一接管横滑。
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = TAB_TITLES.size - 1,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { page ->
                when (page) {
                    0 -> RuleNativePage(RulePages.VERBEN, onOpenPage = { goTo(pageTab(it)) })
                    1 -> RuleNativePage(RulePages.WORTARTEN, onOpenPage = { goTo(pageTab(it)) })
                    2 -> CourseListContent(navController, Modifier.fillMaxSize())
                    else -> NotesListContent(navController, Modifier.fillMaxSize())
                }
            }
        }
    }
}
