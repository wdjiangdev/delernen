package com.wdjiangdev.delernen.ui.reference

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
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
 * 两个变化规律页是网站同名页的离线 WebView 版（[RuleWebPage]）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReferenceScreen(navController: NavHostController) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(topBar = { TopAppBar(title = { Text("参考") }, actions = { AccountActionButton() }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(
                selectedTabIndex = tab,
                containerColor = DelernenColors.BgCard,
                contentColor = DelernenColors.Text
            ) {
                TAB_TITLES.forEachIndexed { i, title ->
                    Tab(
                        selected = tab == i,
                        onClick = { tab = i },
                        text = { Text(title, maxLines = 1, softWrap = false) },
                        selectedContentColor = DelernenColors.Accent2,
                        unselectedContentColor = DelernenColors.Text2
                    )
                }
            }
            // 两个变化规律页常驻（隐藏时 INVISIBLE），切子页签不重建 WebView，不闪；
            // 课程/笔记画在上层，选中它们时盖住隐藏的 WebView。
            Box(Modifier.weight(1f).fillMaxWidth()) {
                RuleWebPage(RulePages.VERBEN, onOpenPage = { tab = pageTab(it) }, visible = tab == 0)
                RuleWebPage(RulePages.WORTARTEN, onOpenPage = { tab = pageTab(it) }, visible = tab == 1)
                when (tab) {
                    2 -> CourseListContent(navController, Modifier.fillMaxSize().background(DelernenColors.Bg))
                    3 -> NotesListContent(navController, Modifier.fillMaxSize().background(DelernenColors.Bg))
                }
            }
        }
    }
}
