/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Parcelable
import android.util.Log
import android.view.Menu
import android.view.View
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContract
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import java8.nio.file.Paths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.ToolbarBubbles
import me.zhanghai.android.files.util.getParcelableExtraSafe
import me.zhanghai.android.files.util.showToast

/** Puts the corners of a photographed page in place and chooses how it is cleaned up. */
class ScanPageActivity : AppActivity() {
    private lateinit var input: Input
    private lateinit var look: ScanLook

    private lateinit var cornerView: CornerView
    private lateinit var resultImage: ImageView
    private lateinit var loading: View
    private lateinit var previewButton: MaterialButton
    private lateinit var doneButton: View
    private lateinit var useForAll: CheckBox

    private var photo: Bitmap? = null
    private var isShowingResult = false
    private var previewJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val input = intent.getParcelableExtraSafe<Input>(EXTRA_INPUT)
        if (input == null) {
            finish()
            return
        }
        this.input = input
        look = savedInstanceState?.getString(STATE_LOOK)?.let { ScanLook.valueOf(it) }
            ?: input.page.look
        isShowingResult = savedInstanceState?.getBoolean(STATE_RESULT) ?: false

        setContentView(R.layout.scan_page_activity)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setTitle(R.string.scan_page_title)
        toolbar.post { ToolbarBubbles.apply(toolbar) }
        cornerView = findViewById(R.id.scanCorners)
        resultImage = findViewById(R.id.scanResult)
        loading = findViewById(R.id.scanLoading)
        previewButton = findViewById(R.id.scanPreview)
        doneButton = findViewById(R.id.scanDone)
        useForAll = findViewById(R.id.scanUseForAll)
        placeCard()

        val lookRow = findViewById<View>(R.id.scanLook)
        lookRow.findViewById<TextView>(R.id.fileToolChoiceTitle).setText(R.string.scan_page_look)
        val lookValue = lookRow.findViewById<TextView>(R.id.fileToolChoiceValue)
        lookValue.setText(look.titleRes)
        lookRow.setOnClickListener {
            val menu = PopupMenu(this, lookValue).menu
            ScanLook.entries.forEachIndexed { index, look ->
                menu.add(Menu.NONE, index, index, look.titleRes)
            }
            GlassMenu.show(lookValue, menu) {
                look = ScanLook.entries[it.itemId]
                lookValue.setText(look.titleRes)
                showResult(true)
            }
        }
        useForAll.isVisible = input.hasOthers
        findViewById<View>(R.id.scanRotate).setOnClickListener {
            if (photo != null) {
                cornerView.corners = ScanMath.turnRight(cornerView.corners)
                showResult(true)
            }
        }
        findViewById<View>(R.id.scanFind).setOnClickListener {
            showResult(false)
            findCorners()
        }
        findViewById<View>(R.id.scanWhole).setOnClickListener {
            if (photo != null) {
                cornerView.corners = ScanMath.WHOLE_PHOTO
                showResult(false)
            }
        }
        previewButton.setOnClickListener { showResult(!isShowingResult) }
        doneButton.setOnClickListener { finishWithPage() }
        load(savedInstanceState?.getFloatArray(STATE_CORNERS)?.toList())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        if (this::look.isInitialized) {
            outState.putString(STATE_LOOK, look.name)
            outState.putBoolean(STATE_RESULT, isShowingResult)
            if (photo != null) {
                outState.putFloatArray(STATE_CORNERS, cornerView.corners.toFloatArray())
            }
        }
    }

    /** Beside the photo on a wide window, so that the photo gets the height. */
    private fun placeCard() {
        if (resources.configuration.screenWidthDp < WIDE_DP) {
            return
        }
        findViewById<LinearLayout>(R.id.scanBody).orientation = LinearLayout.HORIZONTAL
        findViewById<View>(R.id.scanPhoto).updateLayoutParams<LinearLayout.LayoutParams> {
            width = 0
            height = LinearLayout.LayoutParams.MATCH_PARENT
        }
        findViewById<View>(R.id.scanCard).updateLayoutParams<LinearLayout.LayoutParams> {
            width = resources.getDimensionPixelSize(R.dimen.scan_card_width)
        }
    }

    private fun load(savedCorners: List<Float>?) {
        doneButton.isEnabled = false
        previewButton.isEnabled = false
        lifecycleScope.launch {
            val photo = try {
                withContext(Dispatchers.IO) {
                    ImageTools.load(Paths.get(input.page.file), SCREEN_SIDE)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(FILE_TOOLS_TAG, "Opening a photo failed", e)
                null
            } catch (e: OutOfMemoryError) {
                Log.e(FILE_TOOLS_TAG, "Opening a photo failed", e)
                null
            }
            if (photo == null) {
                showToast(R.string.scan_page_unreadable)
                finish()
                return@launch
            }
            cornerView.photo = photo
            val corners = savedCorners ?: input.page.corners
            if (corners.size == 8) {
                cornerView.corners = corners
            } else {
                cornerView.corners =
                    withContext(Dispatchers.Default) { ImageTools.findCorners(photo) }
            }
            // Only now, so that corners not found yet are not saved as chosen.
            this@ScanPageActivity.photo = photo
            doneButton.isEnabled = true
            previewButton.isEnabled = true
            showResult(isShowingResult)
        }
    }

    private fun findCorners() {
        val photo = photo ?: return
        lifecycleScope.launch {
            cornerView.corners =
                withContext(Dispatchers.Default) { ImageTools.findCorners(photo) }
        }
    }

    private fun currentPage(): ScanPage =
        input.page.copy(corners = cornerView.corners, look = look)

    private fun showResult(isShowing: Boolean) {
        if (photo == null) {
            return
        }
        isShowingResult = isShowing
        previewButton.setText(
            if (isShowing) R.string.scan_page_show_corners else R.string.scan_page_show_result
        )
        previewJob?.cancel()
        loading.isVisible = isShowing
        if (!isShowing) {
            resultImage.isVisible = false
            resultImage.setImageDrawable(null)
            cornerView.isInvisible = false
            return
        }
        val page = currentPage()
        previewJob = lifecycleScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { ImageTools.renderPage(page, null, PREVIEW_SIDE) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(FILE_TOOLS_TAG, "Showing the result failed", e)
                null
            } catch (e: OutOfMemoryError) {
                Log.e(FILE_TOOLS_TAG, "Showing the result failed", e)
                null
            }
            loading.isVisible = false
            if (result != null) {
                resultImage.setImageBitmap(result)
                resultImage.isVisible = true
                cornerView.isInvisible = true
            }
        }
    }

    private fun finishWithPage() {
        val result = Result(currentPage(), input.hasOthers && useForAll.isChecked)
        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT, result))
        finish()
    }

    /** @param hasOthers whether there are more pages, which could get the same look. */
    @Parcelize
    class Input(val page: ScanPage, val hasOthers: Boolean) : Parcelable

    @Parcelize
    class Result(val page: ScanPage, val useLookForAll: Boolean) : Parcelable

    class Contract : ActivityResultContract<Input, Result?>() {
        override fun createIntent(context: Context, input: Input): Intent =
            Intent(context, ScanPageActivity::class.java).putExtra(EXTRA_INPUT, input)

        override fun parseResult(resultCode: Int, intent: Intent?): Result? =
            if (resultCode == Activity.RESULT_OK) intent?.getParcelableExtraSafe(EXTRA_RESULT) else null
    }

    private companion object {
        const val EXTRA_INPUT = "input"
        const val EXTRA_RESULT = "result"
        const val STATE_CORNERS = "corners"
        const val STATE_LOOK = "look"
        const val STATE_RESULT = "result"

        const val SCREEN_SIDE = 2048
        const val PREVIEW_SIDE = 1600
        const val WIDE_DP = 600
    }
}
