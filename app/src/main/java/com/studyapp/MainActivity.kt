package com.studyapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.studyapp.core.Paths
import androidx.compose.ui.unit.dp
import com.studyapp.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { StudyTheme { App() } }
    }
}

@Composable
private fun App(vm: VaultViewModel = viewModel()) {
    val top = vm.stack.lastOrNull()
    BackHandler(enabled = top != null || (vm.tab == 0 && vm.notesPath.isNotEmpty()) || (vm.tab == 1 && vm.interviewPath != "Interview")) {
        if (!vm.pop()) { if (vm.tab == 0) vm.notesPath = Paths.parent(vm.notesPath) else vm.interviewPath = Paths.parent(vm.interviewPath).ifEmpty { "Interview" } }
    }
    Box(Modifier.fillMaxSize().background(C.Bg)) {
        when (top) {
            is Screen.NoteS -> NoteScreen(vm, top.id)
            is Screen.QuestionS -> QuestionScreen(vm, top.key)
            is Screen.ProblemS -> ProblemScreen(vm, top.key)
            Screen.SearchS -> SearchScreen(vm)
            Screen.ImportS -> ImportScreen(vm)
            Screen.SettingsS -> SettingsScreen(vm)
            null -> {
                if (vm.tab == 0) NotesScreen(vm) else InterviewScreen(vm)
                FloatingTabBar(
                    items = listOf(TabItem("Notes") { DocGlyph(it, 24.dp) }, TabItem("Interview") { ChatGlyph(it) }),
                    selected = vm.tab, onSelect = { vm.tab = it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}
