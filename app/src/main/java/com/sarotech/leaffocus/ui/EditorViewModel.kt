package com.sarotech.leaffocus.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sarotech.leaffocus.ai.OfflineAiEngine
import com.sarotech.leaffocus.ai.PortraitDepthBundle
import com.sarotech.leaffocus.render.DslrRenderEngine
import com.sarotech.leaffocus.render.EditParams
import com.sarotech.leaffocus.render.HighResExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class EditorUiState(
    val originalBitmap: Bitmap? = null,
    val renderedBitmap: Bitmap? = null,
    val params: EditParams = EditParams(),
    val isProcessing: Boolean = false,
    val statusMessage: String = "Open a photo to begin",
    val canUndo: Boolean = false,
    val canRedo: Boolean = false
)

class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val aiEngine = OfflineAiEngine(application)
    private val renderEngine = DslrRenderEngine(application)

    private var depthBundle: PortraitDepthBundle? = null
    private val undoStack = ArrayDeque<EditParams>()
    private val redoStack = ArrayDeque<EditParams>()

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState

    fun loadImage(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = _uiState.value.copy(isProcessing = true, statusMessage = "Analyzing Depth & Hair Edges...")
            val stream = getApplication<Application>().contentResolver.openInputStream(uri)
            val bitmap = BitmapFactory.decodeStream(stream)
            stream?.close()

            if (bitmap != null) {
                depthBundle = aiEngine.analyzePortrait(bitmap)
                undoStack.clear()
                redoStack.clear()
                val initialParams = EditParams()
                val rendered = renderPreview(bitmap, initialParams)
                _uiState.value = EditorUiState(
                    originalBitmap = bitmap,
                    renderedBitmap = rendered,
                    params = initialParams,
                    isProcessing = false,
                    statusMessage = "Ready"
                )
            } else {
                _uiState.value = _uiState.value.copy(isProcessing = false, statusMessage = "Failed to load photo")
            }
        }
    }

    fun updateParams(newParams: EditParams, recordHistory: Boolean = true) {
        val current = _uiState.value
        val orig = current.originalBitmap ?: return
        if (recordHistory) {
            undoStack.addLast(current.params)
            if (undoStack.size > 25) undoStack.removeFirst()
            redoStack.clear()
        }
        viewModelScope.launch(Dispatchers.Default) {
            val rendered = renderPreview(orig, newParams)
            _uiState.value = _uiState.value.copy(
                params = newParams,
                renderedBitmap = rendered,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val prev = undoStack.removeLast()
        redoStack.addLast(_uiState.value.params)
        updateParams(prev, recordHistory = false)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val next = redoStack.removeLast()
        undoStack.addLast(_uiState.value.params)
        updateParams(next, recordHistory = false)
    }

    fun exportPhoto(onResult: (Boolean) -> Unit) {
        val state = _uiState.value
        val orig = state.originalBitmap ?: return
        val bundle = depthBundle ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = state.copy(isProcessing = true, statusMessage = "Exporting Full-Res DSLR Portrait...")
            val fullRes = renderEngine.render(orig, bundle.depthBitmap, bundle.hairAlphaBitmap, state.params)
            val ok = HighResExporter.saveToGallery(getApplication(), fullRes)
            _uiState.value = _uiState.value.copy(isProcessing = false, statusMessage = if (ok) "Saved to Pictures/Leaf Focus" else "Export Failed")
            onResult(ok)
        }
    }

    private fun renderPreview(original: Bitmap, params: EditParams): Bitmap {
        val bundle = depthBundle ?: return original
        val maxDim = 1440
        val scale = (maxDim.toFloat() / maxOf(original.width, original.height)).coerceAtMost(1f)
        val previewSrc = if (scale < 1f) {
            Bitmap.createScaledBitmap(original, (original.width * scale).toInt(), (original.height * scale).toInt(), true)
        } else original
        return renderEngine.render(previewSrc, bundle.depthBitmap, bundle.hairAlphaBitmap, params)
    }

    override fun onCleared() {
        super.onCleared()
        aiEngine.close()
    }
}
