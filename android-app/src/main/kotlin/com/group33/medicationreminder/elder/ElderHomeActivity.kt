package com.group33.medicationreminder.elder

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.group33.medicationreminder.R
import com.group33.medicationreminder.databinding.ActivityElderHomeBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.ZoneId
import kotlinx.coroutines.launch

class ElderHomeActivity : AppCompatActivity() {
    private var content: com.group33.medicationreminder.integration.OnlineFeatureContent? = null
    private val elderDoses get() = (application as com.group33.medicationreminder.Group33Application).elderDoses
    private lateinit var binding: ActivityElderHomeBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityElderHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (resources.configuration.fontScale > 1.2f && resources.configuration.screenWidthDp <= 400) {
            // Preserve system text scaling: give the heading its own row on narrow displays.
            val headerLayout = binding.elderTitle.parent as androidx.constraintlayout.widget.ConstraintLayout
            androidx.constraintlayout.widget.ConstraintSet().apply {
                clone(headerLayout)
                clear(R.id.elder_title, androidx.constraintlayout.widget.ConstraintSet.END)
                connect(R.id.elder_title, androidx.constraintlayout.widget.ConstraintSet.END,
                    androidx.constraintlayout.widget.ConstraintSet.PARENT_ID, androidx.constraintlayout.widget.ConstraintSet.END)
                clear(R.id.elder_settings_button, androidx.constraintlayout.widget.ConstraintSet.BASELINE)
                connect(R.id.elder_settings_button, androidx.constraintlayout.widget.ConstraintSet.TOP,
                    R.id.elder_title, androidx.constraintlayout.widget.ConstraintSet.BOTTOM,
                    resources.getDimensionPixelSize(R.dimen.group33_spacing_small))
                connect(R.id.today_schedule_count, androidx.constraintlayout.widget.ConstraintSet.TOP,
                    R.id.elder_settings_button, androidx.constraintlayout.widget.ConstraintSet.BOTTOM,
                    resources.getDimensionPixelSize(R.dimen.group33_screen_padding))
                applyTo(headerLayout)
            }
        }
        // Keep tablet actions and C1 identity/pairing content at a readable width.
        val contentColumn = binding.root.getChildAt(0)
        binding.root.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            val width = minOf(right - left, resources.getDimensionPixelSize(R.dimen.c1_settings_max_width))
            if (width > 0 && contentColumn.layoutParams.width != width) {
                contentColumn.layoutParams = android.widget.FrameLayout.LayoutParams(width,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER_HORIZONTAL)
            }
        }
        androidx.core.view.WindowCompat.getInsetsController(window, binding.root).isAppearanceLightStatusBars = true
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        binding.elderPhotoButton.setOnClickListener {
            startActivity(Intent(this, com.group33.medicationreminder.elder.photo.ElderPhotoActivity::class.java))
        }
        binding.elderSettingsButton.setOnClickListener { showSettings() }
        content = com.group33.medicationreminder.integration.OnlineFeatureContent.install(this,
            binding.featureContent, com.group33.shared.model.UserRole.ELDER)
        if (content != null) {
            elderDoses?.let { ElderDosePanel(this, binding.elderDosePanel, it) }
            binding.todayScheduleCount.visibility = android.view.View.GONE
            binding.elderHomeHint.visibility = android.view.View.GONE
            return
        }

        // A missing authenticated provider is unavailable, never a fake empty medication list.
        binding.todayScheduleCount.setText(R.string.chain_signed_out)
        binding.elderHomeHint.visibility = android.view.View.GONE
        binding.elderPhotoButton.isEnabled = false
    }

    private fun showSettings() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.caregiver_settings_title)
            .setMessage(getString(R.string.elder_settings_current_time_zone, ZoneId.systemDefault().id))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.elder_settings_select_time_zone) { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_DATE_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, R.string.elder_settings_time_zone_unavailable, Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { elderDoses?.refresh() }
        com.group33.medicationreminder.integration.featureModel(this)?.let {
            if (it.state.value.session.readiness == com.group33.medicationreminder.core.data.contract.AuthReadiness.READY) it.refresh(reportStatus = false)
        }
    }
    override fun onDestroy() { content?.close(); super.onDestroy() }
}

