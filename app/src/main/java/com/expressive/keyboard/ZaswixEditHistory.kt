package com.expressive.keyboard

enum class EditOpType {
    INSERT,
    DELETE,
    REPLACE
}

data class EditOperation(
    val type: EditOpType,
    val text: String,
    val position: Int,
    val previousText: String = ""
)

/**
 * Bounded on-device undo/redo stack (100 ops) cleared on focus change or password/sensitive field.
 */
class EditHistoryManager(private val maxEntries: Int = DEFAULT_MAX_ENTRIES) {
    private val undoStack = ArrayDeque<EditOperation>(maxEntries.coerceAtMost(128))
    private val redoStack = ArrayDeque<EditOperation>(maxEntries.coerceAtMost(128))

    val undoSize: Int get() = undoStack.size
    val redoSize: Int get() = redoStack.size

    fun recordInsert(text: String, position: Int) {
        if (text.isEmpty()) return
        push(EditOperation(type = EditOpType.INSERT, text = text, position = position.coerceAtLeast(0)))
    }

    fun recordDelete(deletedText: String, position: Int) {
        if (deletedText.isEmpty()) return
        push(EditOperation(type = EditOpType.DELETE, text = deletedText, position = position.coerceAtLeast(0)))
    }

    fun recordReplace(previousText: String, newText: String, position: Int) {
        if (previousText == newText) return
        if (previousText.isEmpty()) {
            recordInsert(newText, position)
            return
        }
        if (newText.isEmpty()) {
            recordDelete(previousText, position)
            return
        }
        push(
            EditOperation(
                type = EditOpType.REPLACE,
                text = newText,
                previousText = previousText,
                position = position.coerceAtLeast(0)
            )
        )
    }

    fun popUndo(): EditOperation? {
        val op = undoStack.removeLastOrNull() ?: return null
        if (redoStack.size >= maxEntries) redoStack.removeFirst()
        redoStack.addLast(op)
        return op
    }

    fun popRedo(): EditOperation? {
        val op = redoStack.removeLastOrNull() ?: return null
        if (undoStack.size >= maxEntries) undoStack.removeFirst()
        undoStack.addLast(op)
        return op
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }

    private fun push(op: EditOperation) {
        if (undoStack.size >= maxEntries) undoStack.removeFirst()
        undoStack.addLast(op)
        redoStack.clear()
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 100
    }
}
