package com.wdjiangdev.delernen.ui.reference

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

private val TAB_TITLES = listOf("课程", "笔记", "动词变化", "词类变化")

private fun pageTab(page: String): Int = if (page == RulePages.WORTARTEN) 3 else 2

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
            when (tab) {
                0 -> CourseListContent(navController, Modifier.weight(1f))
                1 -> NotesListContent(navController, Modifier.weight(1f))
                2 -> RuleWebPage(RulePages.VERBEN, onOpenPage = { tab = pageTab(it) }, modifier = Modifier.weight(1f))
                else -> RuleWebPage(RulePages.WORTARTEN, onOpenPage = { tab = pageTab(it) }, modifier = Modifier.weight(1f))
            }
        }
    }
}
