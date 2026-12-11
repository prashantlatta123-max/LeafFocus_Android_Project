package com.sarotech.leaffocus.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarotech.leaffocus.render.BokehStyle
import com.sarotech.leaffocus.render.VintageFilter

private val NeonLeafGreen = Color(0xFF39FF14)
private val SnapseedDark = Color(0xFF0E0E0E)
private val SnapseedSurface = Color(0xFF1A1A1A)

private enum class ActiveTab { LOOKS, EDIT_TOOLS }
private enum class ActiveTool { LENS_BLUR, BOKEH_STYLE, TUNE_IMAGE, VINTAGE }

@Composable
fun EditorScreen(viewModel: EditorViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var activeTab by remember { mutableStateOf(ActiveTab.EDIT_TOOLS) }
    var activeTool by remember { mutableStateOf(ActiveTool.LENS_BLUR) }
    var showOriginal by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { viewModel.loadImage(it) }
    }

    Scaffold(
        containerColor = SnapseedDark,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SnapseedSurface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { picker.launch("image/*") }) {
                        Text("OPEN", color = NeonLeafGreen, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { viewModel.undo() }, enabled = state.canUndo) {
                        Icon(Icons.Default.Undo, contentDescription = "Undo", tint = if (state.canUndo) Color.White else Color.Gray)
                    }
                    IconButton(onClick = { viewModel.redo() }, enabled = state.canRedo) {
                        Icon(Icons.Default.Redo, contentDescription = "Redo", tint = if (state.canRedo) Color.White else Color.Gray)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showOriginal = !showOriginal }) {
                        Icon(Icons.Default.Compare, contentDescription = "Compare", tint = if (showOriginal) NeonLeafGreen else Color.White)
                    }
                    IconButton(onClick = { showAbout = true }) {
                        Icon(Icons.Default.Info, contentDescription = "About", tint = Color.White)
                    }
                    TextButton(
                        onClick = {
                            viewModel.exportPhoto { ok ->
                                Toast.makeText(context, if (ok) "Saved to Pictures/Leaf Focus" else "Export Failed", Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = state.renderedBitmap != null
                    ) {
                        Text("EXPORT", color = NeonLeafGreen, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Center Full-Bleed Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val displayBmp = if (showOriginal) state.originalBitmap else state.renderedBitmap
                if (displayBmp != null) {
                    Image(
                        bitmap = displayBmp.asImageBitmap(),
                        contentDescription = "Portrait Canvas",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    // Tap-to-Focus shifts focus plane smoothly
                                    val nextFocus = if (state.params.focusDepth > 0.6f) 0.35f else 0.80f
                                    viewModel.updateParams(state.params.copy(focusDepth = nextFocus))
                                }
                            }
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { picker.launch("image/*") }
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = NeonLeafGreen, modifier = Modifier.size(64.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Tap anywhere to open a photo", color = Color.LightGray, fontSize = 15.sp)
                    }
                }
                if (state.isProcessing) {
                    CircularProgressIndicator(color = NeonLeafGreen)
                }
            }

            // Tool Controls Panel
            if (state.renderedBitmap != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SnapseedSurface)
                        .padding(12.dp)
                ) {
                    if (activeTab == ActiveTab.LOOKS) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            VintageFilter.entries.forEach { filter ->
                                val selected = state.params.vintageFilter == filter
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.updateParams(state.params.copy(vintageFilter = filter)) },
                                    label = { Text(filter.label, fontSize = 12.sp) },
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            }
                        }
                    } else {
                        // Snapseed-style Tool Selector Strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            ToolButton("Lens Blur", activeTool == ActiveTool.LENS_BLUR) { activeTool = ActiveTool.LENS_BLUR }
                            ToolButton("Bokeh", activeTool == ActiveTool.BOKEH_STYLE) { activeTool = ActiveTool.BOKEH_STYLE }
                            ToolButton("Tune", activeTool == ActiveTool.TUNE_IMAGE) { activeTool = ActiveTool.TUNE_IMAGE }
                            ToolButton("Vintage", activeTool == ActiveTool.VINTAGE) { activeTool = ActiveTool.VINTAGE }
                        }
                        Spacer(Modifier.height(8.dp))

                        when (activeTool) {
                            ActiveTool.LENS_BLUR -> {
                                SliderRow("Aperture Blur", state.params.aperture, 0f..1f) {
                                    viewModel.updateParams(state.params.copy(aperture = it), false)
                                }
                                SliderRow("Bokeh Glow", state.params.highlightBoost, 0f..2f) {
                                    viewModel.updateParams(state.params.copy(highlightBoost = it), false)
                                }
                            }
                            ActiveTool.BOKEH_STYLE -> {
                                Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    BokehStyle.entries.forEach { style ->
                                        FilterChip(
                                            selected = state.params.bokehStyle == style,
                                            onClick = { viewModel.updateParams(state.params.copy(bokehStyle = style)) },
                                            label = { Text(style.label, fontSize = 12.sp) },
                                            modifier = Modifier.padding(end = 8.dp)
                                        )
                                    }
                                }
                            }
                            ActiveTool.TUNE_IMAGE -> {
                                SliderRow("Contrast", state.params.contrast, -0.5f..0.8f) {
                                    viewModel.updateParams(state.params.copy(contrast = it), false)
                                }
                                SliderRow("Optical Sharpness", state.params.sharpness, 0f..1f) {
                                    viewModel.updateParams(state.params.copy(sharpness = it), false)
                                }
                            }
                            ActiveTool.VINTAGE -> {
                                SliderRow("Film Grain", state.params.grain, 0f..1f) {
                                    viewModel.updateParams(state.params.copy(grain = it), false)
                                }
                                SliderRow("Vignette", state.params.vignette, 0f..1f) {
                                    viewModel.updateParams(state.params.copy(vignette = it), false)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    // Snapseed Bottom Navigation Bar (LOOKS | EDIT)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        TextButton(onClick = { activeTab = ActiveTab.LOOKS }) {
                            Text("LOOKS", color = if (activeTab == ActiveTab.LOOKS) NeonLeafGreen else Color.Gray, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = { activeTab = ActiveTab.EDIT_TOOLS }) {
                            Text("EDIT", color = if (activeTab == ActiveTab.EDIT_TOOLS) NeonLeafGreen else Color.Gray, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            containerColor = SnapseedSurface,
            title = { Text("Leaf Focus", color = NeonLeafGreen, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Offline DSLR Portrait & Optical Bokeh Editor\n\nDeveloper: Prashant Latta\nStudio: Saro Tech\nVersion: 1.0.0",
                    color = Color.White
                )
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) {
                    Text("OK", color = NeonLeafGreen)
                }
            }
        )
    }
}

@Composable
private fun ToolButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) NeonLeafGreen.copy(alpha = 0.2f) else Color.Transparent,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            text = label,
            color = if (selected) NeonLeafGreen else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text(label, color = Color.LightGray, fontSize = 12.sp)
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = NeonLeafGreen, activeTrackColor = NeonLeafGreen)
        )
    }
}
