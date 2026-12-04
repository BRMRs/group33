package com.group33.medicationreminder.caregiver

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/** Debug-only launcher for local UI review; no server session or care relationship is created. */
class CaregiverNavigationPreviewActivity : AppCompatActivity() {
    private var recordsPreview: CaregiverRecordsPreview? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("C3_RECORDS_PREVIEW", false)) {
            recordsPreview = CaregiverRecordsPreview(this).also { it.install() }
            return
        }
        if (intent.getBooleanExtra("C2_FORM_PREVIEW", false)) {
            startActivity(Intent(this, com.group33.medicationreminder.caregiver.plan.PlanEditorDebugActivity::class.java))
            finish()
            return
        }
        startActivity(Intent(this, CaregiverHomeActivity::class.java).apply {
            if (!this@CaregiverNavigationPreviewActivity.intent.getBooleanExtra("NO_ELDER_PREVIEW", false)) {
                putExtra("com.group33.medicationreminder.LOCAL_NAV_DEMO", true)
            }
        })
        finish()
    }

    override fun onDestroy() {
        recordsPreview?.close()
        super.onDestroy()
    }
}
