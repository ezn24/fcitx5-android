/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.common

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.view.View
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.ImageButton
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import androidx.core.widget.addTextChangedListener
import arrow.core.identity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.compose.FcitxSettingsTheme
import org.fcitx.fcitx5.android.utils.onPositiveButtonClick
import org.fcitx.fcitx5.android.utils.str
import splitties.dimensions.dp
import splitties.views.dsl.constraintlayout.bottomOfParent
import splitties.views.dsl.constraintlayout.constraintLayout
import splitties.views.dsl.constraintlayout.lParams
import splitties.views.dsl.constraintlayout.leftOfParent
import splitties.views.dsl.constraintlayout.rightOfParent
import splitties.views.dsl.constraintlayout.topOfParent
import splitties.views.dsl.core.Ui
import splitties.views.dsl.core.add
import splitties.views.dsl.core.editText
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.wrapContent
import kotlin.math.roundToInt

/** Minimal stand-in for the old FloatingActionButton, so pages keep their `fab.show()` calls. */
class DynamicListFab {
    var visible by mutableStateOf(false)
        private set
    var onClick: (() -> Unit)? by mutableStateOf(null)
        private set

    fun show() {
        visible = true
    }

    fun hide() {
        visible = false
    }

    fun setOnClickListener(listener: ((View?) -> Unit)?) {
        onClick = listener?.let { l -> { l(null) } }
    }
}

/** Stand-in for the old RecyclerView, so pages can still scroll to a position. */
class DynamicListScroller {
    internal var request by mutableIntStateOf(-1)

    fun scrollToPosition(position: Int) {
        request = position
    }
}

private class ProxyCheckBox(context: Context) : CheckBox(context) {
    var changeListener: CompoundButton.OnCheckedChangeListener? = null

    override fun setOnCheckedChangeListener(listener: CompoundButton.OnCheckedChangeListener?) {
        super.setOnCheckedChangeListener(listener)
        changeListener = listener
    }
}

private class ProxyImageButton(context: Context) : ImageButton(context) {
    var clickListener: OnClickListener? = null

    override fun setOnClickListener(l: OnClickListener?) {
        super.setOnClickListener(l)
        clickListener = l
    }
}

abstract class BaseDynamicListUi<T>(
    override val ctx: Context,
    private val mode: Mode<T>,
    initialEntries: List<T>,
    enableOrder: Boolean = false,
    initCheckBox: (CheckBox.(T) -> Unit) = { visibility = View.GONE },
    initSettingsButton: (ImageButton.(T) -> Unit) = { visibility = View.GONE },
) : Ui,
    DynamicListAdapter<T>(
        initialEntries,
        enableAddAndDelete = mode !is Mode.Immutable,
        enableOrder,
        initCheckBox,
        initSettingsButton
    ) {

    protected var shouldShowFab = false

    protected val fab = DynamicListFab()

    protected val recyclerView = DynamicListScroller()

    sealed class Mode<T> {
        /**
         * Pick one from a list of [T]
         */
        data class ChooseOne<T>(val candidatesSource: BaseDynamicListUi<T>.() -> Array<T>) :
            Mode<T>()

        /**
         * Enter a string that can be converted into [T]
         */
        data class FreeAdd<T>(
            val hint: String,
            val converter: (String) -> T,
            val validator: (String) -> Boolean = { it.isNotBlank() }
        ) : Mode<T>()

        class Immutable<T> : Mode<T>()

        /**
         * Do nothing
         */
        class Custom<T> : Mode<T>()

        @Suppress("FunctionName")
        companion object {
            fun FreeAddString() = FreeAdd("", ::identity)
        }
    }

    /**
     * whether to show "undo" snackbar after item update
     */
    var enableUndo = true

    /**
     * suspend "undo" snackbar temporarily to prevent undo undo
     */
    private var suspendUndo = false

    private val snackbarHostState = SnackbarHostState()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        addOnItemChangedListener(object : OnItemChangedListener<T> {
            override fun onItemAdded(idx: Int, item: T) {
                updateFAB()
                showSnackbar(ctx.getString(R.string.added_x, showEntry(item))) {
                    removeItem(idx)
                }
            }

            override fun onItemRemoved(idx: Int, item: T) {
                updateFAB()
                showSnackbar(ctx.getString(R.string.removed_x, showEntry(item))) {
                    addItem(idx, item)
                }
            }

            override fun onItemUpdated(idx: Int, old: T, new: T) {
                updateFAB()
                if (mode is Mode.Immutable) return
                showSnackbar(ctx.getString(R.string.edited_x, showEntry(new))) {
                    updateItem(idx, old)
                }
            }

            override fun onItemRemovedBatch(indexed: List<Pair<Int, T>>) {
                updateFAB()
                showSnackbar(ctx.getString(R.string.removed_n_items, indexed.size)) {
                    indexed.sortedBy { it.first }.forEach {
                        addItem(it.first, it.second)
                    }
                }
            }
        })
    }

    private fun showSnackbar(text: String, action: () -> Unit) {
        if (suspendUndo) return
        snackbarHostState.currentSnackbarData?.dismiss()
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = text,
                actionLabel = if (enableUndo) ctx.getString(R.string.undo) else null,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                suspendUndo = true
                action.invoke()
                suspendUndo = false
            }
        }
    }

    open fun updateFAB() {
        when (mode) {
            is Mode.ChooseOne -> {
                val candidatesSource = mode.candidatesSource(this)
                if (candidatesSource.isEmpty()) {
                    shouldShowFab = false
                    fab.hide()
                } else {
                    shouldShowFab = true
                    fab.show()
                    fab.setOnClickListener {
                        val items = candidatesSource.map { showEntry(it) }.toTypedArray()
                        AlertDialog.Builder(ctx)
                            .setTitle(R.string.add)
                            .setItems(items) { _, which -> addItem(item = candidatesSource[which]) }
                            .show()
                    }
                }
            }
            is Mode.FreeAdd -> {
                shouldShowFab = true
                fab.show()
                fab.setOnClickListener {
                    showEditDialog(ctx.getString(R.string.add)) { addItem(item = it) }
                }
            }
            is Mode.Immutable -> {
                shouldShowFab = false
                fab.hide()
            }
            is Mode.Custom -> {
            }
        }
    }

    override fun enterMultiSelect(onBackPressedDispatcher: OnBackPressedDispatcher) {
        if (shouldShowFab) {
            fab.hide()
        }
        super.enterMultiSelect(onBackPressedDispatcher)
    }

    override fun exitMultiSelect() {
        if (shouldShowFab) {
            fab.show()
        }
        super.exitMultiSelect()
    }

    open fun showEditDialog(
        title: String,
        entry: T? = null,
        block: (T) -> Unit
    ) {
        if (mode !is Mode.FreeAdd) return
        val editText = editText {
            hint = mode.hint
            if (entry != null) {
                setText(showEntry(entry))
            }
            addTextChangedListener { error = null }
        }
        val layout = constraintLayout {
            add(editText, lParams {
                height = wrapContent
                width = matchParent
                topOfParent()
                bottomOfParent()
                leftOfParent(dp(20))
                rightOfParent(dp(20))
            })
        }
        AlertDialog.Builder(ctx)
            .setTitle(title)
            .setView(layout)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .onPositiveButtonClick {
                val str = editText.str
                if (mode.validator(str)) {
                    editText.error = null
                    block(mode.converter(str))
                    true
                } else {
                    editText.error = ctx.getString(R.string.invalid_value)
                    false
                }
            }
        editText.requestFocus()
    }

    /** enable swipe to delete and long press to reorder */
    fun addTouchCallback() {
        touchEnabled = true
    }

    private val editable get() = mode is Mode.FreeAdd

    @Composable
    private fun ItemRow(
        index: Int,
        item: T,
        shape: RoundedCornerShape,
        dragging: Boolean,
        dragOffset: Float,
        onDragStart: (Int) -> Unit,
        onDrag: (Float) -> Unit,
        onDragEnd: () -> Unit
    ) {
        // proxies let existing `initCheckBox` / `initSettingsButton` lambdas run unchanged
        val check = ProxyCheckBox(ctx).also { initCheckBox(it, item) }
        val settings = ProxyImageButton(ctx).also { initSettingsButton(it, item) }
        val canRemove = enableAddAndDelete && removable(item)
        val canSwipe = touchEnabled && canRemove && !multiselect
        val canDrag = touchEnabled && enableOrder && !multiselect && removable(item)
        var swipeX by remember(index, item) { mutableFloatStateOf(0f) }
        var widthPx by remember { mutableIntStateOf(1) }
        Box(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
                .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
        ) {
            if (swipeX < 0f) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(MaterialTheme.colorScheme.errorContainer, shape)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_baseline_delete_24),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 20.dp)
                    )
                }
            }
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                shadowElevation = if (dragging) 6.dp else 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(swipeX.roundToInt(), 0) }
                    .then(
                        if (canSwipe) Modifier.pointerInput(index, item) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (swipeX < -widthPx * 0.4f) {
                                        swipeX = 0f
                                        removeItem(index)
                                    } else swipeX = 0f
                                },
                                onDragCancel = { swipeX = 0f }
                            ) { _, amount -> swipeX = (swipeX + amount).coerceIn(-widthPx.toFloat(), 0f) }
                        } else Modifier
                    )
                    .then(
                        if (multiselect) Modifier.pointerInput(item) {
                            detectTapGestures { toggleSelected(item) }
                        } else Modifier
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .alpha(1f)
                ) {
                    if (canDrag) {
                        Icon(
                            painterResource(R.drawable.ic_baseline_drag_handle_24),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(36.dp)
                                .padding(6.dp)
                                .pointerInput(index) {
                                    detectDragGestures(
                                        onDragStart = { onDragStart(index) },
                                        onDragEnd = onDragEnd,
                                        onDragCancel = onDragEnd
                                    ) { change, amount ->
                                        change.consume()
                                        onDrag(amount.y)
                                    }
                                }
                        )
                    }
                    if (multiselect) {
                        Checkbox(
                            checked = item in selected,
                            onCheckedChange = { toggleSelected(item) },
                            enabled = canRemove
                        )
                    } else if (check.visibility == View.VISIBLE) {
                        Switch(
                            checked = check.isChecked,
                            enabled = check.isEnabled,
                            onCheckedChange = { check.isChecked = it },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    Text(
                        text = showEntry(item),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                    )
                    if (!multiselect) {
                        if (editable && canRemove) {
                            IconButton(onClick = {
                                showEditDialog(ctx.getString(R.string.edit), item) {
                                    if (it != item) updateItem(indexItem(item), it)
                                }
                            }) {
                                Icon(painterResource(R.drawable.ic_baseline_edit_24), contentDescription = null)
                            }
                        }
                        if (settings.visibility == View.VISIBLE) {
                            IconButton(onClick = { settings.performClick() }) {
                                Icon(painterResource(R.drawable.ic_baseline_settings_24), contentDescription = null)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ListContent() {
        val listState = rememberLazyListState()
        var draggingIndex by remember { mutableIntStateOf(-1) }
        var dragOffset by remember { mutableFloatStateOf(0f) }
        val items = entries
        LaunchedEffect(recyclerView.request) {
            val position = recyclerView.request
            if (position >= 0) {
                listState.scrollToItem(position.coerceAtMost((items.size - 1).coerceAtLeast(0)))
                recyclerView.request = -1
            }
        }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
            ) {
                itemsIndexed(items, key = { index, _ -> index }) { index, item ->
                    val last = items.lastIndex
                    val top = if (index == 0) 20.dp else 6.dp
                    val bottom = if (index == last) 20.dp else 6.dp
                    ItemRow(
                        index = index,
                        item = item,
                        shape = RoundedCornerShape(top, top, bottom, bottom),
                        dragging = draggingIndex == index,
                        dragOffset = dragOffset,
                        onDragStart = {
                            draggingIndex = it
                            dragOffset = 0f
                        },
                        onDrag = { dy ->
                            dragOffset += dy
                            val from = draggingIndex
                            val info = listState.layoutInfo.visibleItemsInfo
                            val current = info.firstOrNull { it.index == from } ?: return@ItemRow
                            val center = current.offset + current.size / 2f + dragOffset
                            val target = info.firstOrNull {
                                it.index != from && center >= it.offset && center <= it.offset + it.size
                            }
                            if (target != null && removable(items[target.index])) {
                                swapItem(from, target.index)
                                dragOffset -= (target.offset - current.offset)
                                draggingIndex = target.index
                            }
                        },
                        onDragEnd = {
                            draggingIndex = -1
                            dragOffset = 0f
                        }
                    )
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (fab.visible) 88.dp else 8.dp)
            )
            val fabClick = fab.onClick
            if (fab.visible && fabClick != null) {
                FloatingActionButton(
                    onClick = fabClick,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(16.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_baseline_plus_24), contentDescription = null)
                }
            }
        }
    }

    override val root: View = ComposeView(ctx).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            FcitxSettingsTheme { this@BaseDynamicListUi.ListContent() }
        }
        // the FAB state of subclasses is set in `updateFAB()`
    }

    init {
        updateFAB()
    }
}
