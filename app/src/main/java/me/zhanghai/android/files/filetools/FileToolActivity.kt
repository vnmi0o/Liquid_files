/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.Menu
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java8.nio.file.FileSystemException
import java8.nio.file.Path
import kotlinx.coroutines.launch
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.home.CategoryGridMath
import me.zhanghai.android.files.ui.CoordinatorScrollingFrameLayout
import me.zhanghai.android.files.ui.DialogBackdropBlur
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.GlassScreen
import me.zhanghai.android.files.ui.LargeTitleHeader
import me.zhanghai.android.files.ui.ToolbarBubbles
import me.zhanghai.android.files.util.asFileNameOrNull
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.extraPathList
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.launchSafe
import me.zhanghai.android.files.util.showToast
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One screen for all tools: a card with the choices and the button, and what it works on below. */
class FileToolActivity : AppActivity() {
    private val viewModel: FileToolViewModel by viewModels()

    private val pickFiles = registerForActivityResult(PickFilesContract()) { paths ->
        if (paths.isNotEmpty()) {
            val types = sourceTypes
            viewModel.addSources(paths) { it.mimeType.value in types }
        }
    }

    // A second camera screen would take the camera from the first.
    private var isCameraOpen = false

    private val takePhotos = registerForActivityResult(ScanCameraActivity.Contract()) { photos ->
        isCameraOpen = false
        if (photos.isNotEmpty()) {
            viewModel.addPhotos(photos)
        }
    }

    private val editPage = registerForActivityResult(ScanPageActivity.Contract()) { result ->
        if (result != null) {
            viewModel.putPage(result.page, result.useLookForAll)
        }
    }

    private lateinit var tool: FileTool
    private lateinit var folder: Path

    private lateinit var header: LargeTitleHeader
    private lateinit var adapter: ToolItemAdapter
    private lateinit var form: View
    private lateinit var nameLayout: TextInputLayout
    private lateinit var nameEdit: EditText
    private lateinit var pageSizeRow: View
    private lateinit var pictureSizeRow: View
    private lateinit var progress: LinearProgressIndicator
    private lateinit var runButton: MaterialButton
    private lateinit var addButton: MaterialButton
    private var dialog: AlertDialog? = null

    private val dialogBlur by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) DialogBackdropBlur(this) else null
    }

    private val sourceTypes: List<String>
        get() = if (tool == FileTool.MERGE_PDFS) {
            listOf(FileTools.PDF_TYPE)
        } else {
            FileTools.IMAGE_TYPES
        }

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (viewModel.isRunning) {
                viewModel.cancel()
            } else {
                confirmDiscard()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val paths = intent.extraPathList
        tool = FileTool.entries.find { it.name == intent.getStringExtra(EXTRA_TOOL) }
            ?: FileTool.IMAGES_TO_PDF
        val folder = if (tool == FileTool.SCAN_TO_PDF) {
            intent.extraPath
        } else {
            paths.firstOrNull()?.parent
        }
        if (folder == null) {
            finish()
            return
        }
        this.folder = folder

        setContentView(R.layout.file_tool_activity)
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        setUpList(toolbar)
        setUpForm(paths)
        onBackPressedDispatcher.addCallback(this, backCallback)

        viewModel.items.observe(this) {
            adapter.submit(it)
            update()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.status.collect { onStatus(it) }
            }
        }
        viewModel.start(if (tool == FileTool.SCAN_TO_PDF) emptyList() else paths)
        if (tool == FileTool.SCAN_TO_PDF && savedInstanceState == null) {
            openCamera()
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        dialog?.dismiss()
        dialog = null
        if (isFinishing) {
            viewModel.deletePhotos()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        toolbar?.post { ToolbarBubbles.apply(toolbar, true) }
        return super.onCreateOptionsMenu(menu)
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    private fun setUpList(toolbar: Toolbar) {
        val appBar = findViewById<AppBarLayout>(R.id.appBarLayout)
        val titleBlock = findViewById<View>(R.id.titleBlock)
        header = LargeTitleHeader(
            appBar, findViewById(R.id.toolbarFrame), titleBlock, findViewById(R.id.largeTitle),
            findViewById(R.id.largeSubtitle), findViewById(R.id.breadcrumbPlaceholder)
        )
        header.setTitle(
            getString(
                when (tool) {
                    FileTool.IMAGES_TO_PDF -> R.string.file_tool_images_to_pdf
                    FileTool.SCAN_TO_PDF -> R.string.file_tool_scan_to_pdf
                    FileTool.MERGE_PDFS -> R.string.file_tool_merge_pdfs
                }
            )
        )
        val content = findViewById<CoordinatorScrollingFrameLayout>(R.id.fileToolContent)
        val list = findViewById<RecyclerView>(R.id.fileToolList)
        GlassScreen.attach(
            toolbar, appBar, content, list,
            ContextCompat.getColor(this, R.color.ios_background_grouped)
        )
        form = layoutInflater.inflate(R.layout.file_tool_form, FrameLayout(this), false)
        adapter = ToolItemAdapter(viewModel, lifecycleScope) { openEditor(it) }
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = ConcatAdapter(SingleViewAdapter(form), adapter)
        adapter.attach(list)
        list.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                // Padding cannot change in the middle of a layout pass.
                list.post {
                    val side = CategoryGridMath.sideInset(
                        list.width, resources.getDimensionPixelSize(R.dimen.category_list_max_width)
                    )
                    list.updatePadding(left = side, right = side)
                    titleBlock.updatePadding(left = side, right = side)
                }
            }
        }
        // The content hangs below the screen by the height of the title while that is showing.
        appBar.addOnOffsetChangedListener { _, offset ->
            content.updatePadding(bottom = appBar.totalScrollRange + offset)
        }
    }

    private fun setUpForm(paths: List<Path>) {
        nameLayout = form.findViewById(R.id.fileToolNameLayout)
        nameEdit = form.findViewById(R.id.fileToolName)
        pageSizeRow = form.findViewById(R.id.fileToolPageSize)
        pictureSizeRow = form.findViewById(R.id.fileToolPictureSize)
        progress = form.findViewById(R.id.fileToolProgress)
        runButton = form.findViewById(R.id.fileToolRun)
        addButton = form.findViewById(R.id.fileToolAdd)

        val name = viewModel.name ?: getDefaultName(paths).also { viewModel.name = it }
        nameEdit.setText(name)
        nameEdit.doAfterTextChanged {
            viewModel.name = it.toString()
            nameLayout.error = null
        }
        form.findViewById<TextView>(R.id.fileToolFolder).text =
            getString(R.string.file_tool_folder, folder.name)

        val hasPictures = tool != FileTool.MERGE_PDFS
        form.findViewById<View>(R.id.fileToolChoices).isVisible = hasPictures
        form.findViewById<View>(R.id.fileToolMergeNote).isVisible = !hasPictures
        setUpChoice(
            pageSizeRow, R.string.file_tool_page_size, PageSize.entries, { it.titleRes },
            { viewModel.pageSize }
        ) { viewModel.pageSize = it }
        setUpChoice(
            pictureSizeRow, R.string.file_tool_picture_size, PictureSize.entries, { it.titleRes },
            { viewModel.pictureSize }
        ) { viewModel.pictureSize = it }

        runButton.setOnClickListener {
            if (viewModel.isRunning) viewModel.cancel() else run()
        }
        addButton.setText(
            when (tool) {
                FileTool.IMAGES_TO_PDF -> R.string.file_tool_add_images
                FileTool.SCAN_TO_PDF -> R.string.file_tool_add_page
                FileTool.MERGE_PDFS -> R.string.file_tool_add_pdfs
            }
        )
        addButton.setOnClickListener {
            if (tool == FileTool.SCAN_TO_PDF) {
                openCamera()
            } else {
                pickFiles.launchSafe(sourceTypes, this)
            }
        }
    }

    private fun <T> setUpChoice(
        row: View,
        titleRes: Int,
        choices: List<T>,
        getTitle: (T) -> Int,
        get: () -> T,
        set: (T) -> Unit
    ) {
        row.findViewById<TextView>(R.id.fileToolChoiceTitle).setText(titleRes)
        val value = row.findViewById<TextView>(R.id.fileToolChoiceValue)
        value.setText(getTitle(get()))
        row.setOnClickListener {
            // Only for its menu; GlassMenu draws it.
            val menu = PopupMenu(this, value).menu
            choices.forEachIndexed { index, choice ->
                menu.add(Menu.NONE, index, index, getTitle(choice))
            }
            GlassMenu.show(value, menu) {
                val choice = choices[it.itemId]
                set(choice)
                value.setText(getTitle(choice))
            }
        }
    }

    private fun getDefaultName(paths: List<Path>): String {
        val first = paths.firstOrNull()?.name?.let { ToolNames.withoutExtension(it) }.orEmpty()
        return when {
            tool == FileTool.SCAN_TO_PDF -> getString(
                R.string.file_tool_scan_name,
                SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ROOT).format(Date())
            )
            tool == FileTool.MERGE_PDFS -> getString(R.string.file_tool_merged_name, first)
            else -> first
        }
    }

    private fun update() {
        val count = viewModel.items.value.orEmpty().size
        val isRunning = viewModel.isRunning
        header.setSubtitle(
            when {
                count == 0 -> null
                tool == FileTool.MERGE_PDFS ->
                    getQuantityString(R.plurals.file_tool_pdf_count, count, count)
                else -> getQuantityString(R.plurals.file_tool_page_count, count, count)
            }
        )
        val isScan = tool == FileTool.SCAN_TO_PDF
        form.findViewById<TextView>(R.id.fileToolOrderNote).apply {
            setText(if (isScan) R.string.file_tool_scan_note else R.string.file_tool_order_note)
            isVisible = count > if (isScan) 0 else 1
        }
        for (view in listOf(nameLayout, pageSizeRow, pictureSizeRow, addButton)) {
            view.isEnabled = !isRunning
        }
        progress.isVisible = isRunning
        runButton.isEnabled =
            isRunning || count >= if (tool == FileTool.MERGE_PDFS) 2 else 1
        runButton.setText(
            when {
                isRunning -> android.R.string.cancel
                tool == FileTool.MERGE_PDFS -> R.string.file_tool_merge
                else -> R.string.file_tool_create
            }
        )
        backCallback.isEnabled = isRunning || (tool == FileTool.SCAN_TO_PDF && count > 0)
        if (isRunning) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun run() {
        val name = nameEdit.text.toString().trim()
        nameLayout.error = when {
            name.isEmpty() -> getString(R.string.file_name_error_empty)
            name.asFileNameOrNull() == null -> getString(R.string.file_name_error_invalid)
            else -> null
        }
        if (nameLayout.error == null) {
            viewModel.run(tool, folder, ToolNames.withExtension(name, "pdf"))
        }
    }

    private fun onStatus(status: ToolStatus) {
        update()
        dialog?.dismiss()
        dialog = null
        when (status) {
            is ToolStatus.Idle -> {}
            is ToolStatus.Running -> {
                progress.max = status.total
                progress.setProgressCompat(status.done, true)
            }
            is ToolStatus.Done -> {
                viewModel.clearStatus()
                showToast(
                    getString(
                        if (status.isReduced) {
                            R.string.file_tool_done_reduced
                        } else {
                            R.string.save_as_success_format
                        },
                        status.path.name, folder.name
                    )
                )
                finish()
            }
            is ToolStatus.NeedsPassword -> askPassword(status)
            is ToolStatus.Failed -> {
                dialog = MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.file_tool_failed)
                    .setMessage(describe(status.error))
                    .setPositiveButton(android.R.string.ok) { _, _ -> viewModel.clearStatus() }
                    .setOnCancelListener { viewModel.clearStatus() }
                    .show()
            }
        }
    }

    private fun describe(error: Throwable): String {
        val reason = when (ToolFailure.of(error)) {
            ToolFailure.NO_MEMORY -> getString(
                if (tool == FileTool.MERGE_PDFS) {
                    R.string.file_tool_too_large
                } else {
                    R.string.file_tool_no_memory
                }
            )
            ToolFailure.FILE_MISSING -> getString(
                if (tool == FileTool.SCAN_TO_PDF && error is ToolPageException) {
                    R.string.file_tool_photo_missing
                } else {
                    R.string.file_tool_file_missing
                }
            )
            ToolFailure.NO_ACCESS -> getString(
                R.string.file_tool_no_access,
                generateSequence(error) { it.cause }.take(10)
                    .firstNotNullOfOrNull { (it as? FileSystemException)?.file } ?: folder.name
            )
            ToolFailure.NO_SPACE -> getString(R.string.file_tool_no_space)
            ToolFailure.OTHER -> getString(
                R.string.file_tool_failed_details,
                error.localizedMessage ?: error.javaClass.simpleName
            )
        }
        return if (error is ToolPageException) {
            getString(R.string.file_tool_failed_page, error.number, reason)
        } else {
            reason
        }
    }

    private fun askPassword(status: ToolStatus.NeedsPassword) {
        val layout = TextInputLayout(this).apply {
            hint = getString(R.string.file_tool_password)
            endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
            if (status.wasWrong) {
                error = getString(R.string.file_tool_password_wrong)
            }
        }
        val edit = TextInputEditText(layout.context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        layout.addView(edit)
        val padding = resources.getDimensionPixelSize(R.dimen.dialog_padding)
        val container = FrameLayout(this).apply {
            // The message above leaves enough room.
            setPadding(padding, 0, padding, 0)
            addView(layout)
        }
        val passwordDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.file_action_archive_password_title)
            .setMessage(getString(R.string.file_tool_password_message, status.path.name))
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                viewModel.clearStatus()
                viewModel.setPassword(status.path, edit.text.toString())
                run()
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> viewModel.clearStatus() }
            .setOnCancelListener { viewModel.clearStatus() }
            .create()
        passwordDialog.window!!.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        )
        passwordDialog.show()
        edit.requestFocus()
        dialogBlur?.blurFor(passwordDialog)
        dialog = passwordDialog
    }

    private fun confirmDiscard() {
        dialog?.dismiss()
        dialog = MaterialAlertDialogBuilder(this)
            .setMessage(R.string.file_tool_discard_message)
            .setPositiveButton(R.string.file_tool_discard) { _, _ -> finish() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openCamera() {
        if (isCameraOpen) {
            return
        }
        val directory = try {
            viewModel.photoDirectory()
        } catch (e: IOException) {
            Log.e(FILE_TOOLS_TAG, "No place for the photos", e)
            showToast(R.string.file_tool_no_space)
            return
        }
        isCameraOpen = true
        takePhotos.launch(directory)
    }

    private fun openEditor(page: ScanPage) {
        val hasOthers = viewModel.items.value.orEmpty()
            .any { it is ToolItem.Scan && it.page.file != page.file }
        editPage.launch(ScanPageActivity.Input(page, hasOthers))
    }

    private class PickFilesContract : ActivityResultContract<List<String>, List<Path>>() {
        override fun createIntent(context: Context, input: List<String>): Intent =
            Intent(context, FileListActivity::class.java)
                .setAction(Intent.ACTION_OPEN_DOCUMENT)
                .setType(MimeType.ANY.value)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_MIME_TYPES, input.toTypedArray())
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)

        override fun parseResult(resultCode: Int, intent: Intent?): List<Path> =
            if (resultCode == Activity.RESULT_OK) intent?.extraPathList.orEmpty() else emptyList()
    }

    companion object {
        private const val EXTRA_TOOL = "tool"

        /** @param folder where a scan goes; the others go beside the first of [paths]. */
        fun createIntent(
            context: Context,
            tool: FileTool,
            paths: List<Path>,
            folder: Path?
        ): Intent =
            Intent(context, FileToolActivity::class.java)
                .putExtra(EXTRA_TOOL, tool.name)
                .apply {
                    if (folder != null) {
                        extraPath = folder
                    } else {
                        extraPathList = ArrayList(paths)
                    }
                }
    }
}

private val PageSize.titleRes: Int
    get() = when (this) {
        PageSize.FIT -> R.string.file_tool_page_size_fit
        PageSize.A4 -> R.string.file_tool_page_size_a4
        PageSize.LETTER -> R.string.file_tool_page_size_letter
    }

private val PictureSize.titleRes: Int
    get() = when (this) {
        PictureSize.FULL -> R.string.file_tool_picture_size_full
        PictureSize.MEDIUM -> R.string.file_tool_picture_size_medium
        PictureSize.SMALL -> R.string.file_tool_picture_size_small
    }
