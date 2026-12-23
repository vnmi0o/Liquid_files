/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.ViewModel
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java8.nio.file.Path
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.util.dpToDimension
import me.zhanghai.android.files.util.getColorByAttr

/** The file that keys act on. It outlives the list's view, which a tab switch destroys. */
class FileCursor : ViewModel() {
    var folder: Path? = null
    var path: Path? = null
    var anchor: Path? = null
    var index = 0
    /** Whether the ring is drawn; keys only act on a cursor that can be seen. */
    var isShown = false
}

/**
 * The arrow, paging, Space and letter keys of the file list, with a cursor of its own. Android's
 * focus stays on the list itself: a row only takes focus outside of touch mode, and the first key
 * after a touch is otherwise used up on bringing focus back. Commands such as F2 are not handled
 * here, see [FileKeys].
 */
class FileListKeyboard(
    private val list: RecyclerView,
    private val layoutManager: GridLayoutManager,
    private val adapter: FileListAdapter,
    private val cursor: FileCursor,
    private val host: Host
) {
    interface Host {
        val isGrid: Boolean
        val selection: FileItemSet
        fun replaceSelection(files: FileItemSet)
        fun previewFile(file: FileItem)
        /** A key moved the cursor to [file]. */
        fun onCursorMoved(file: FileItem)
        fun onCursorReachedTop()
    }

    private val typeAhead = TypeAhead()
    private var spacePreviewFile: FileItem? = null

    /** The file under the cursor, or null while there is none to be seen. */
    val file: FileItem?
        get() {
            if (!cursor.isShown) {
                return null
            }
            val index = indexOf(cursor.path)
            return if (index != -1) adapter.getItem(index) else null
        }

    /** Must be attached before anything that may take over touches from the list. */
    fun attach() {
        list.isFocusable = true
        list.isFocusableInTouchMode = true
        list.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            list.isFocusedByDefault = true
            list.defaultFocusHighlightEnabled = false
        }
        list.setOnKeyListener { _, keyCode, event -> onKey(keyCode, event) }
        list.addOnItemTouchListener(TouchListener())
        list.addItemDecoration(RingDecoration())
        list.post { takeFocus() }
    }

    fun takeFocus(evenFromText: Boolean = false) {
        if (!evenFromText && list.rootView.findFocus()?.onCheckIsTextEditor() == true) {
            return
        }
        list.requestFocus()
    }

    /** Puts the ring where keys will start from. */
    fun show() {
        val count = adapter.itemCount
        if (count == 0) {
            return
        }
        var index = indexOf(cursor.path)
        if (index == -1) {
            index = firstVisibleIndex()
        }
        cursor.isShown = true
        setCursor(index)
        reveal(index)
    }

    /** Follows a file to its new name, or selects one that was just made. */
    fun follow(oldPath: Path?, newPath: Path) {
        if (oldPath == null || cursor.path == oldPath) {
            cursor.path = newPath
        }
    }

    /** The preview was swiped on to another file. */
    fun moveTo(path: Path) {
        val index = indexOf(path)
        if (index != -1) {
            setCursor(index)
        }
    }

    fun clearTypeAhead(now: Long): Boolean {
        val wasActive = typeAhead.isActive(now)
        typeAhead.reset()
        return wasActive
    }

    fun onFolderChanged(folder: Path) {
        val previous = cursor.folder
        if (folder == previous) {
            return
        }
        cursor.folder = folder
        cursor.anchor = null
        cursor.index = 0
        typeAhead.reset()
        // Going up, the folder just left stays under the cursor.
        var child = previous
        while (child != null && child.parent != folder) {
            child = child.parent
        }
        cursor.path = child
        list.invalidate()
    }

    /** The whole list has arrived; a file that is gone leaves the cursor at its place. */
    fun onListLoaded() {
        val count = adapter.itemCount
        if (count == 0) {
            return
        }
        val index = indexOf(cursor.path)
        if (index != -1) {
            cursor.index = index
        } else if (cursor.path != null || cursor.isShown) {
            setCursor(cursor.index.coerceIn(0, count - 1))
        }
        list.invalidate()
    }

    private fun onKey(keyCode: Int, event: KeyEvent): Boolean {
        if (GlassMenu.isOpen || event.isMetaPressed || event.isAltPressed) {
            return false
        }
        val move = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> CursorMove.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> CursorMove.RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> CursorMove.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> CursorMove.DOWN
            KeyEvent.KEYCODE_MOVE_HOME -> CursorMove.HOME
            KeyEvent.KEYCODE_MOVE_END -> CursorMove.END
            KeyEvent.KEYCODE_PAGE_UP -> CursorMove.PAGE_UP
            KeyEvent.KEYCODE_PAGE_DOWN -> CursorMove.PAGE_DOWN
            else -> null
        }
        if (move != null) {
            // Consumed at the ends too, so that focus does not wander off the list.
            if (event.action == KeyEvent.ACTION_DOWN) {
                move(move, event.isCtrlPressed, event.isShiftPressed)
            }
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_SPACE) {
            return onSpace(event)
        }
        if (event.isCtrlPressed || event.action != KeyEvent.ACTION_DOWN) {
            return false
        }
        val character = event.unicodeChar
        // Negative for a dead key.
        if (character <= 0 || Character.isISOControl(character) ||
            Character.isWhitespace(character)) {
            return false
        }
        type(String(Character.toChars(character)), event.eventTime)
        return true
    }

    private fun move(move: CursorMove, ctrl: Boolean, shift: Boolean) {
        val count = adapter.itemCount
        if (count == 0) {
            return
        }
        typeAhead.reset()
        val found = indexOf(cursor.path)
        // Nothing to move from yet: the first key only shows where the cursor is.
        val from = if (found != -1) {
            found
        } else if (cursor.isShown) {
            cursor.index.coerceIn(0, count - 1)
        } else {
            -1
        }
        val index = if (from == -1) {
            firstVisibleIndex()
        } else {
            val spanCount = layoutManager.spanCount
            ListCursor.move(
                from, count, move,
                { layoutManager.spanSizeLookup.getSpanIndex(it, spanCount) },
                host.isGrid, list.layoutDirection == View.LAYOUT_DIRECTION_RTL, pageRows()
            )
        }
        cursor.isShown = true
        when {
            shift -> selectRange(if (from != -1) from else index, index, ctrl)
            ctrl -> cursor.anchor = null
            else -> selectNothing()
        }
        moveCursorByKey(index)
    }

    private fun selectRange(from: Int, to: Int, isAdded: Boolean) {
        if (adapter.pickOptions?.allowMultiple == false) {
            return
        }
        var anchor = indexOf(cursor.anchor)
        if (anchor == -1) {
            anchor = from
            cursor.anchor = adapter.getItem(anchor).path
        }
        val files = fileItemSetOf()
        if (isAdded) {
            files.addAll(host.selection)
        }
        for (index in ListCursor.range(anchor, to)) {
            val file = adapter.getItem(index)
            if (adapter.isFileSelectable(file)) {
                files.add(file)
            }
        }
        host.replaceSelection(files)
    }

    private fun selectNothing() {
        cursor.anchor = null
        if (host.selection.isNotEmpty()) {
            host.replaceSelection(fileItemSetOf())
        }
    }

    /**
     * Space looks at a file, on release as the preview closes on the release too; while selecting,
     * on folders and with Ctrl it selects, and with Shift it selects from the anchor.
     */
    private fun onSpace(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP) {
            val file = spacePreviewFile
            spacePreviewFile = null
            if (file != null && !event.isCanceled) {
                host.previewFile(file)
            }
            return true
        }
        if (event.repeatCount != 0) {
            return true
        }
        val ctrl = event.isCtrlPressed
        val shift = event.isShiftPressed
        if (!ctrl && !shift && typeAhead.isActive(event.eventTime)) {
            type(" ", event.eventTime)
            return true
        }
        val file = file
        if (file == null) {
            show()
            return true
        }
        val index = indexOf(file.path)
        when {
            shift -> selectRange(index, index, ctrl)
            ctrl || host.selection.isNotEmpty() || adapter.pickOptions != null ||
                file.attributes.isDirectory -> {
                cursor.anchor = file.path
                adapter.selectFile(file)
            }
            else -> spacePreviewFile = file
        }
        return true
    }

    private fun type(text: String, now: Long) {
        val current = if (cursor.isShown) indexOf(cursor.path) else -1
        val index = typeAhead.type(text, now, current, adapter.itemCount) {
            adapter.getItem(it).name
        }
        if (index == -1) {
            return
        }
        cursor.isShown = true
        selectNothing()
        moveCursorByKey(index)
    }

    private fun moveCursorByKey(index: Int) {
        setCursor(index)
        reveal(index)
        host.onCursorMoved(adapter.getItem(index))
    }

    private fun setCursor(index: Int) {
        cursor.index = index
        cursor.path = adapter.getItem(index).path
        list.invalidate()
    }

    private fun indexOf(path: Path?): Int =
        if (path == null) -1 else adapter.list.indexOfFirst { it.path == path }

    private fun firstVisibleIndex(): Int {
        var index = layoutManager.findFirstCompletelyVisibleItemPosition()
        if (index == RecyclerView.NO_POSITION) {
            index = layoutManager.findFirstVisibleItemPosition()
        }
        return index.coerceIn(0, adapter.itemCount - 1)
    }

    private fun pageRows(): Int {
        val first = layoutManager.findFirstCompletelyVisibleItemPosition()
        val last = layoutManager.findLastCompletelyVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION || last == RecyclerView.NO_POSITION) {
            return 1
        }
        val spanCount = layoutManager.spanCount
        val rows = (first..last).count {
            layoutManager.spanSizeLookup.getSpanIndex(it, spanCount) == 0
        }
        // One row stays in sight.
        return (rows - 1).coerceAtLeast(1)
    }

    /** Scrolls no further than needed to have the whole row between the bars. */
    private fun reveal(index: Int) {
        if (index < layoutManager.spanCount) {
            host.onCursorReachedTop()
            layoutManager.scrollToPosition(0)
            return
        }
        if (layoutManager.findViewByPosition(index) == null) {
            layoutManager.scrollToPosition(index)
        }
        // After the layout that a scroll or a selection bar asks for.
        list.post {
            val child = layoutManager.findViewByPosition(index) ?: return@post
            val top = layoutManager.getDecoratedTop(child)
            val bottom = layoutManager.getDecoratedBottom(child)
            val minTop = list.paddingTop
            val maxBottom = list.height - list.paddingBottom
            val dy = when {
                top < minTop -> top - minTop
                bottom > maxBottom -> minOf(bottom - maxBottom, top - minTop)
                else -> 0
            }
            if (dy != 0) {
                list.scrollBy(0, dy)
            }
        }
    }

    /** A click or a tap moves the cursor too; only a mouse leaves it showing. */
    private inner class TouchListener : RecyclerView.SimpleOnItemTouchListener() {
        override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                val isMouse = e.isFromSource(InputDevice.SOURCE_MOUSE)
                takeFocus(isMouse)
                cursor.isShown = isMouse
                typeAhead.reset()
                val child = list.findChildViewUnder(e.x, e.y)
                val index = child?.let { list.getChildAdapterPosition(it) }
                if (index != null && index in 0..<adapter.itemCount) {
                    cursor.anchor = null
                    setCursor(index)
                }
                list.invalidate()
            }
            return false
        }
    }

    private inner class RingDecoration : RecyclerView.ItemDecoration() {
        private val context = list.context
        private val strokeWidth = context.dpToDimension(2)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = this@RingDecoration.strokeWidth
            color = context.getColorByAttr(androidx.appcompat.R.attr.colorPrimary)
        }

        override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
            if (!cursor.isShown) {
                return
            }
            val path = cursor.path ?: return
            for (childIndex in 0..<parent.childCount) {
                val child = parent.getChildAt(childIndex)
                val index = parent.getChildAdapterPosition(child)
                if (index !in 0..<adapter.itemCount || adapter.getItem(index).path != path) {
                    continue
                }
                // The same shapes as the marking of the previewed file.
                val inset = context.dpToDimension(if (host.isGrid) 0 else 8) + strokeWidth / 2
                val radius = context.dpToDimension(if (host.isGrid) 20 else 12)
                val x = child.translationX
                val y = child.translationY
                canvas.drawRoundRect(
                    child.left + x + inset, child.top + y + strokeWidth / 2,
                    child.right + x - inset, child.bottom + y - strokeWidth / 2,
                    radius, radius, paint
                )
                break
            }
        }
    }
}
