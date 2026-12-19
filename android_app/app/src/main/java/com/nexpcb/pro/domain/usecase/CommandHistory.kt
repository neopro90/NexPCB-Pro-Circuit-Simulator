package com.nexpcb.pro.domain.usecase

import com.nexpcb.pro.domain.model.*

/**
 * Immutable command & snapshot history for deterministic Undo/Redo across Schematic & PCB.
 */
interface CadCommand {
    val description: String
    fun apply(doc: ProjectDocument): ProjectDocument
}

class FunctionalCadCommand(
    override val description: String,
    private val transform: (ProjectDocument) -> ProjectDocument
) : CadCommand {
    override fun apply(doc: ProjectDocument): ProjectDocument = transform(doc)
}

class CommandHistory(private val maxDepth: Int = 50) {
    private val undoStack = ArrayDeque<Pair<String, ProjectDocument>>()
    private val redoStack = ArrayDeque<Pair<String, ProjectDocument>>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val lastUndoDescription: String? get() = undoStack.lastOrNull()?.first
    val lastRedoDescription: String? get() = redoStack.lastOrNull()?.first

    fun execute(current: ProjectDocument, command: CadCommand): ProjectDocument {
        val next = command.apply(current).copy(updatedAtEpochMs = System.currentTimeMillis())
        if (next == current) return current
        undoStack.addLast(command.description to current)
        while (undoStack.size > maxDepth) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        return next
    }

    fun recordBeforeMutation(description: String, before: ProjectDocument) {
        undoStack.addLast(description to before)
        while (undoStack.size > maxDepth) {
            undoStack.removeFirst()
        }
        redoStack.clear()
    }

    fun undo(current: ProjectDocument): ProjectDocument? {
        if (undoStack.isEmpty()) return null
        val (desc, previous) = undoStack.removeLast()
        redoStack.addLast(desc to current)
        return previous
    }

    fun redo(current: ProjectDocument): ProjectDocument? {
        if (redoStack.isEmpty()) return null
        val (desc, next) = redoStack.removeLast()
        undoStack.addLast(desc to current)
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
