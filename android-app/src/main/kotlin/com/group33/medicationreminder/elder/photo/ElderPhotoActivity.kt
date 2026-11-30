package com.group33.medicationreminder.elder.photo

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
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
import com.group33.medicationreminder.databinding.ActivityElderPhotoBinding
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ElderPhotoActivity : AppCompatActivity() {
    private lateinit var binding: ActivityElderPhotoBinding
    private var cameraPath: String? = null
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
        if (uri != null) model.select(uri.toString())
    }
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val path = cameraPath
        cameraPath = null
        if (success && path != null) model.select(FileProvider.getUriForFile(this, "$packageName.elderphotos", File(path)).toString())
        else if (path != null) File(path).delete()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraPath = savedInstanceState?.getString("cameraPath")
        binding = ActivityElderPhotoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        androidx.core.view.WindowInsetsControllerCompat(window, binding.root).isAppearanceLightStatusBars = true
        binding.photoBack.setOnClickListener { finish() }
        binding.photoChoose.setOnClickListener { openPicker() }
        binding.photoCamera.setOnClickListener { openCamera() }
        binding.photoReplace.setOnClickListener { openCamera() }
        binding.photoUse.setOnClickListener { model.submit() }
        binding.photoBoundary.visibility = if (dependencies == null) View.VISIBLE else View.GONE
        caregiverTarget?.let { target ->
            binding.root.setBackgroundResource(R.color.group33_background)
            binding.photoBack.visibility = View.GONE
            binding.photoCaregiverBack.visibility = View.VISIBLE
            binding.photoCaregiverBack.setOnClickListener { finish() }
            binding.photoTitle.setText(R.string.c2_photo_add_title)
            binding.photoInstruction.setText(R.string.c2_photo_capture_instruction)
            binding.photoUse.setText(R.string.c2_photo_continue)
            binding.photoBrowseShared.visibility = View.VISIBLE
            binding.photoBrowseShared.setOnClickListener {
                setResult(RESULT_OK, target.toResult().putExtra(CaregiverPhotoTarget.BROWSE_SHARED, true))
                finish()
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collectLatest { state ->
                    val target = caregiverTarget
                    if (target != null && state.stage == PhotoStage.CONFIRMED && state.submittedPhotoId != null &&
                        dependencies?.scope?.value != null) {
                        try { state.draft?.let { store.clearCompleted(it) } }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { /* The confirmed receipt is still valid. */ }
                        setResult(RESULT_OK, target.toResult().putExtra(CaregiverPhotoTarget.PHOTO_ID, state.submittedPhotoId))
                        finish()
                        return@collectLatest
                    }
                    binding.photoStatus.visibility =
                        if (target != null && state.stage == PhotoStage.EMPTY) View.GONE else View.VISIBLE
                    binding.photoStatus.setText(state.stage.message())
                    if (state.stage in setOf(PhotoStage.RESTORED_PENDING, PhotoStage.AWAITING, PhotoStage.CONFIRMED_REFRESH)) model.reconcile()
                    binding.photoUse.visibility = if (state.draft != null) View.VISIBLE else View.GONE
                    binding.photoUse.isEnabled = state.canSubmit
                    binding.photoCamera.isEnabled = !state.busy
                    binding.photoChoose.isEnabled = !state.busy
                    binding.photoReplace.visibility = if (state.draft != null) View.VISIBLE else View.GONE
                    binding.photoReplace.isEnabled = !state.busy
                    val photo = state.draft
                    binding.photoPreview.visibility = if (photo == null) View.GONE else View.VISIBLE
                    if (photo != null) {
                        val bitmap = withContext(Dispatchers.IO) { PhotoPreviewDecoder.decode(photo.previewPath) }
                        binding.photoPreview.setImageBitmap(bitmap)
                    } else binding.photoPreview.setImageDrawable(null)
                }
            }
        }
    }

    private fun openPicker() {
        try { choose.launch(arrayOf("image/jpeg", "image/png")) }
        catch (_: Exception) { Toast.makeText(this, R.string.photo_invalid, Toast.LENGTH_LONG).show() }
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
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("cameraPath", cameraPath)
        super.onSaveInstanceState(outState)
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

        fun intent(context: Context, target: CaregiverElderContext) =
            CaregiverPhotoTarget(target.elderId, target.relationshipId, target.sessionGeneration)
                .toResult().setClass(context, ElderPhotoActivity::class.java)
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
