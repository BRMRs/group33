package com.group33.medicationreminder.elder.photo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.group33.medicationreminder.Group33Application
import com.group33.medicationreminder.R
import com.group33.medicationreminder.core.data.contract.CaregiverContextResolver
import com.group33.medicationreminder.core.data.contract.CaregiverContextState
import com.group33.medicationreminder.core.data.contract.CaregiverElderContext
import com.google.android.material.button.MaterialButton
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ElderPhotoActivity : AppCompatActivity() {
    private var cameraPath: String? = null
    private var waitingForInitialSource = false
    private lateinit var photoContent: View
    private val caregiverTarget by lazy { CaregiverPhotoTarget.from(intent) }
    private val services get() = (application as? Group33Application)?.featureServices
    private val dependencies by lazy {
        val target = caregiverTarget
        if (target == null) (application as? ElderPhotoDependenciesOwner)?.elderPhotoDependencies
        else services?.let { online ->
            ElderPhotoDependencies(online.photos, online.commands, online.scope, target.elderId)
        }
    }
    private val store by lazy {
        val scope = dependencies?.scope
        val target = caregiverTarget
        PrivatePhotoDraftStore(applicationContext) {
            val namespace = scope?.value?.toString() ?: "local-preview"
            target?.let { "$namespace:caregiver:${it.relationshipId}:${it.elderId}" } ?: namespace
        }
    }
    private val model: ElderPhotoSubmitViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val target = caregiverTarget
                val online = services
                val targetScope = if (target != null && online != null) {
                    combine(online.auth.observeSession(), online.trusted, online.pairing.observeRelationships()) {
                            session, trusted, relationships ->
                        val active = CaregiverContextResolver.resolve(session, trusted, relationships, target.relationshipId)
                            as? CaregiverContextState.Active
                        active?.context?.takeIf(target::matches)?.scope
                    }
                } else null
                return ElderPhotoSubmitViewModel(store, dependencies, targetScope) as T
            }
        }
    }
    private val choose = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        receivePhoto(uri)
    }
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val path = cameraPath
        cameraPath = null
        val uri = if (success && path != null) FileProvider.getUriForFile(this, "$packageName.elderphotos", File(path))
            else null
        if (uri == null) path?.let { File(it).delete() }
        receivePhoto(uri)
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraPath = savedInstanceState?.getString("cameraPath")
        val target = caregiverTarget
        val initialSource = CaregiverPlanPhotoSource.from(intent).takeIf { target != null && savedInstanceState == null }
        waitingForInitialSource = savedInstanceState?.getBoolean(INITIAL_SOURCE_PENDING) ?: (initialSource != null)
        val layout = if (target == null) R.layout.activity_elder_photo else R.layout.activity_caregiver_photo
        val root = layoutInflater.inflate(layout, null)
        photoContent = root
        root.isVisible = !waitingForInitialSource
        setContentView(root)
        val back = findViewById<View>(if (target == null) R.id.photo_back else R.id.photo_caregiver_back)
        val status = findViewById<TextView>(R.id.photo_status)
        val preview = findViewById<ImageView>(R.id.photo_preview)
        val previewFrame = findViewById<View>(R.id.photo_preview_frame) ?: preview
        val photoCamera = findViewById<MaterialButton>(R.id.photo_camera)
        val photoChoose = findViewById<View>(R.id.photo_choose)
        val photoUse = findViewById<View>(R.id.photo_use)
        val photoReplace = findViewById<View>(R.id.photo_replace)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        WindowCompat.getInsetsController(window, root).isAppearanceLightStatusBars = true
        back.setOnClickListener { finish() }
        photoChoose.setOnClickListener { openPicker() }
        photoCamera.setOnClickListener { openCamera() }
        photoReplace?.setOnClickListener { openCamera() }
        photoUse.setOnClickListener { model.submit() }
        if (target == null) {
            findViewById<View>(R.id.photo_boundary).isVisible = dependencies == null
        } else {
            window.statusBarColor = getColor(R.color.group33_warm_background)
            findViewById<View>(R.id.photo_browse_shared).setOnClickListener {
                setResult(RESULT_OK, target.toResult().putExtra(CaregiverPhotoTarget.BROWSE_SHARED, true))
                finish()
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collectLatest { state ->
                    if (waitingForInitialSource) return@collectLatest
                    if (target != null && state.stage == PhotoStage.CONFIRMED && state.submittedPhotoId != null &&
                        dependencies?.scope?.value != null) {
                        try { state.draft?.let { store.clearCompleted(it) } }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { /* The confirmed receipt is still valid. */ }
                        setResult(RESULT_OK, target.toResult().putExtra(CaregiverPhotoTarget.PHOTO_ID, state.submittedPhotoId))
                        finish()
                        return@collectLatest
                    }
                    status.isVisible = target == null ||
                        (state.stage != PhotoStage.EMPTY && state.stage != PhotoStage.PREVIEW)
                    status.setText(state.stage.message())
                    if (state.stage in setOf(PhotoStage.RESTORED_PENDING, PhotoStage.AWAITING, PhotoStage.CONFIRMED_REFRESH)) model.reconcile()
                    val photo = state.draft
                    photoUse.isVisible = photo != null
                    photoUse.isEnabled = state.canSubmit
                    photoCamera.isEnabled = !state.busy
                    photoChoose.isEnabled = !state.busy
                    photoReplace?.isVisible = photo != null
                    photoReplace?.isEnabled = !state.busy
                    if (target != null) {
                        photoCamera.setText(if (photo == null) R.string.c2_photo_camera else R.string.c2_photo_retake)
                    }
                    previewFrame.isVisible = photo != null
                    if (photo != null) {
                        val bitmap = withContext(Dispatchers.IO) { PhotoPreviewDecoder.decode(photo.previewPath) }
                        preview.setImageBitmap(bitmap)
                    } else preview.setImageDrawable(null)
                }
            }
        }
        when (initialSource) {
            CaregiverPlanPhotoSource.CAMERA -> openCamera()
            CaregiverPlanPhotoSource.GALLERY -> openPicker()
            null -> Unit
        }
    }

    private fun receivePhoto(uri: Uri?) {
        val initialChoice = waitingForInitialSource
        waitingForInitialSource = false
        if (uri == null && initialChoice) {
            finish()
            return
        }
        if (uri != null) model.select(uri.toString())
        if (initialChoice) photoContent.isVisible = true
    }

    private fun openPicker() {
        try { choose.launch(arrayOf("image/jpeg", "image/png")) }
        catch (_: Exception) {
            Toast.makeText(this, R.string.photo_invalid, Toast.LENGTH_LONG).show()
            receivePhoto(null)
        }
    }

    private fun openCamera() {
        try {
            val directory = File(cacheDir, "elder-camera").apply { mkdirs() }
            val file = File.createTempFile("capture-", ".jpg", directory)
            cameraPath = file.path
            camera.launch(FileProvider.getUriForFile(this, "$packageName.elderphotos", file))
        } catch (_: Exception) {
            cameraPath?.let { File(it).delete() }
            cameraPath = null
            Toast.makeText(this, R.string.photo_camera_unavailable, Toast.LENGTH_LONG).show()
            receivePhoto(null)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("cameraPath", cameraPath)
        outState.putBoolean(INITIAL_SOURCE_PENDING, waitingForInitialSource)
        super.onSaveInstanceState(outState)
    }

    private companion object {
        const val INITIAL_SOURCE_PENDING = "initialPhotoSourcePending"
    }
}

internal enum class CaregiverPlanPhotoSource {
    CAMERA, GALLERY;

    fun putIn(intent: Intent) = intent.putExtra(EXTRA, name)

    companion object {
        private const val EXTRA = "planPhotoSource"

        fun from(intent: Intent) = entries.firstOrNull { it.name == intent.getStringExtra(EXTRA) }
    }
}

internal data class CaregiverPhotoTarget(val elderId: String, val relationshipId: String, val generation: Long) {
    fun matches(context: CaregiverElderContext) = elderId == context.elderId &&
        relationshipId == context.relationshipId && generation == context.sessionGeneration

    fun toResult() = Intent().putExtra(ELDER_ID, elderId).putExtra(RELATIONSHIP_ID, relationshipId)
        .putExtra(GENERATION, generation)

    companion object {
        private const val ELDER_ID = "planPhotoElder"
        private const val RELATIONSHIP_ID = "planPhotoRelationship"
        private const val GENERATION = "planPhotoGeneration"
        const val PHOTO_ID = "planPhotoId"
        const val BROWSE_SHARED = "planPhotoBrowseShared"

        fun from(intent: Intent): CaregiverPhotoTarget? {
            val elder = intent.getStringExtra(ELDER_ID) ?: return null
            val relationship = intent.getStringExtra(RELATIONSHIP_ID) ?: return null
            return CaregiverPhotoTarget(elder, relationship, intent.getLongExtra(GENERATION, -1))
        }

        fun intent(context: Context, target: CaregiverElderContext, source: CaregiverPlanPhotoSource) =
            source.putIn(CaregiverPhotoTarget(target.elderId, target.relationshipId, target.sessionGeneration)
                .toResult().setClass(context, ElderPhotoActivity::class.java))
    }
}

private fun PhotoStage.message(): Int = when (this) {
    PhotoStage.EMPTY -> R.string.photo_empty
    PhotoStage.LOADING -> R.string.photo_loading
    PhotoStage.PREVIEW -> R.string.photo_ready
    PhotoStage.SUBMITTING -> R.string.photo_submitting
    PhotoStage.CONFIRMED -> R.string.photo_confirmed
    PhotoStage.CONFIRMED_REFRESH -> R.string.photo_confirmed_refresh
    PhotoStage.NOT_SUBMITTED -> R.string.photo_not_submitted
    PhotoStage.REJECTED -> R.string.photo_rejected
    PhotoStage.AWAITING -> R.string.photo_awaiting
    PhotoStage.UNAVAILABLE -> R.string.photo_unavailable
    PhotoStage.INVALID_PHOTO -> R.string.photo_invalid
    PhotoStage.RESTORED_PENDING -> R.string.photo_restored
}
