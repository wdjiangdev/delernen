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
import com.wdjiangdev.delernen.ui.components.ThemeToggleButton
import com.wdjiangdev.delernen.ui.course.CourseListContent
import com.wdjiangdev.delernen.ui.notes.NotesListContent
import com.wdjiangdev.delernen.ui.theme.DelernenColors

/**
 * 参考模块：课程（SharpLingo）与笔记（Alice）合为一个页签，
 * 顶部「课程 / 笔记」切换，详情路由不变（course/{num}、note/{index}）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReferenceScreen(navController: NavHostController) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(topBar = { TopAppBar(title = { Text("参考") }, actions = { ThemeToggleButton() }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(
                selectedTabIndex = tab,
                containerColor = DelernenColors.BgCard,
                contentColor = DelernenColors.Text
            ) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text("课程") },
                    selectedContentColor = DelernenColors.Accent2,
                    unselectedContentColor = DelernenColors.Text2
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text("笔记") },
                    selectedContentColor = DelernenColors.Accent2,
                    unselectedContentColor = DelernenColors.Text2
                )
            }
            if (tab == 0) {
                CourseListContent(navController, Modifier.weight(1f))
            } else {
                NotesListContent(navController, Modifier.weight(1f))
            }
        }
    }
}
