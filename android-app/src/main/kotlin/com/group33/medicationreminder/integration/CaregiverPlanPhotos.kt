package com.group33.medicationreminder.integration

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.group33.medicationreminder.R
import com.group33.medicationreminder.core.data.contract.CaregiverElderContext
import com.group33.medicationreminder.core.data.contract.MedicationPhotoRepository
import com.group33.medicationreminder.core.data.contract.Outcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Keeps private thumbnails in memory and only fetches photos intersecting the plan viewport. */
internal class CaregiverPlanPhotos(
    private val activity: AppCompatActivity,
    private val root: View,
    private val photos: MedicationPhotoRepository,
    private val isAuthorized: (CaregiverElderContext, String) -> Boolean,
) {
    private val cache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val targets = mutableMapOf<String, MutableList<ImageView>>()
    private val jobs = mutableMapOf<String, Job>()
    private val failed = mutableSetOf<String>()
    private val permits = Semaphore(3)
    private var bound: CaregiverElderContext? = null
    private var photoIds = emptySet<String>()
    private var preview: AlertDialog? = null
    private var previewPhotoId: String? = null
    private var previewJob: Job? = null
    private val layout = ViewTreeObserver.OnGlobalLayoutListener(::loadVisible)
    private val scroll = ViewTreeObserver.OnScrollChangedListener(::loadVisible)

    init {
        root.viewTreeObserver.addOnGlobalLayoutListener(layout)
        root.viewTreeObserver.addOnScrollChangedListener(scroll)
    }

    fun bind(context: CaregiverElderContext?, ids: Set<String>, showOverview: Boolean) {
        targets.clear()
        if (context == null || bound?.isCurrentFor(context) != true) {
            jobs.values.toList().forEach(Job::cancel)
            jobs.clear()
            failed.clear()
            cache.evictAll()
            dismissPreview()
        } else {
            (photoIds - ids).forEach { id ->
                jobs.remove(id)?.cancel()
                cache.remove(id)
                failed.remove(id)
            }
        }
        bound = context
        photoIds = if (context == null) emptySet() else ids
        if (!showOverview || previewPhotoId?.let { it !in photoIds } == true) dismissPreview()
    }

    fun attachThumbnail(view: ImageView, context: CaregiverElderContext, photoId: String): Boolean {
        if (!authorized(context, photoId)) return false
        targets.getOrPut(photoId, ::mutableListOf).add(view)
        cache.get(photoId)?.let { displayThumbnail(view, it) }
        return true
    }

    private fun loadVisible() {
        if (targets.isEmpty()) return
        val context = bound ?: return
        val bounds = Rect()
        val visible = targets.filterValues { views ->
            views.any { it.isShown && it.getGlobalVisibleRect(bounds) }
        }
        (jobs.keys - visible.keys).forEach { jobs.remove(it)?.cancel() }
        visible.keys.forEach { photoId ->
            if (photoId in jobs || photoId in failed || cache.get(photoId) != null ||
                !authorized(context, photoId)) return@forEach
            val request = activity.lifecycleScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    val image = permits.withPermit { fetch(photoId, 320) }
                    if (authorized(context, photoId)) {
                        if (image == null) failed.add(photoId)
                        else {
                            cache.put(photoId, image)
                            targets[photoId]?.forEach { displayThumbnail(it, image) }
                        }
                    }
                } finally {
                    if (jobs[photoId] === coroutineContext[Job]) jobs.remove(photoId)
                }
            }
            jobs[photoId] = request
            request.start()
        }
    }

    fun showPreview(context: CaregiverElderContext, photoId: String, name: String) {
        if (!authorized(context, photoId)) return
        dismissPreview()
        val density = activity.resources.displayMetrics.density
        val height = (activity.resources.configuration.screenHeightDp * .63).toInt().coerceIn(160, 640)
        val body = FrameLayout(activity)
        fun center(width: Int, height: Int) = FrameLayout.LayoutParams(width, height, Gravity.CENTER)
        val image = ImageView(activity).apply {
            id = R.id.c2_managed_plan_large_photo
            contentDescription = activity.getString(R.string.c2_manage_plan_open_photo, name)
            scaleType = ImageView.ScaleType.FIT_CENTER
            body.addView(this, center(-1, (height * density).toInt()))
        }
        val status = TextView(activity).apply {
            setText(R.string.browse_photo_failed)
            isVisible = false
            body.addView(this, center(-2, -2))
        }
        val progress = ProgressBar(activity).apply { body.addView(this, center(-2, -2)) }
        val thumbnail = cache.get(photoId)
        if (thumbnail != null) image.setImageBitmap(thumbnail)
        progress.isVisible = thumbnail == null
        val dialog = MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_Group33_WarmPlan)
            .setTitle(name)
            .setView(body)
            .setPositiveButton(R.string.c2_manage_plan_close_photo, null)
            .show()
        previewPhotoId = photoId
        preview = dialog
        dialog.setOnDismissListener {
            if (preview === dialog) {
                preview = null
                previewPhotoId = null
                previewJob?.cancel()
                previewJob = null
            }
        }
        previewJob = activity.lifecycleScope.launch {
            val full = fetch(photoId, 1280)
            if (preview !== dialog || !authorized(context, photoId)) {
                dialog.dismiss()
                return@launch
            }
            progress.isVisible = false
            if (full != null) {
                image.setImageBitmap(full)
                if (failed.remove(photoId)) loadVisible()
            }
            else status.isVisible = thumbnail == null
        }
    }

    private suspend fun fetch(photoId: String, maxEdge: Int): Bitmap? = try {
        (photos.loadContent(photoId) as? Outcome.Success)?.value?.let { decodePhotoContent(it, maxEdge) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun authorized(context: CaregiverElderContext, photoId: String) =
        bound?.isCurrentFor(context) == true && photoId in photoIds && isAuthorized(context, photoId)

    private fun displayThumbnail(view: ImageView, bitmap: Bitmap) {
        view.imageTintList = null
        view.scaleType = ImageView.ScaleType.CENTER_CROP
        view.setImageBitmap(bitmap)
    }

    private fun dismissPreview() {
        val dialog = preview
        preview = null
        previewPhotoId = null
        previewJob?.cancel()
        previewJob = null
        dialog?.dismiss()
    }

    fun close() {
        bind(null, emptySet(), showOverview = false)
        root.viewTreeObserver.takeIf { it.isAlive }?.apply {
            removeOnGlobalLayoutListener(layout)
            removeOnScrollChangedListener(scroll)
        }
    }
}
