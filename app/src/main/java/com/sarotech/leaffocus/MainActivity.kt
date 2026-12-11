package com.sarotech.leaffocus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.sarotech.leaffocus.ui.EditorScreen
import com.sarotech.leaffocus.ui.EditorViewModel

class MainActivity : ComponentActivity() {
    private val editorViewModel: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            EditorScreen(viewModel = editorViewModel)
        }
    }
}
