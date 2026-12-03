package com.group33.medicationreminder.caregiver

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.group33.medicationreminder.R
import com.group33.medicationreminder.core.data.contract.LocalFailureCode
import com.group33.medicationreminder.core.data.contract.OnlineCommandKind
import com.group33.medicationreminder.databinding.ViewPairingRequestBinding
import com.group33.shared.contract.PairingRequestStatus
import com.group33.shared.contract.PairingRequestView
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

/** C1 pairing page. Its caller supplies the reviewed Repository and trusted command scope. */
class PairingRequestScreen(
    private val activity: AppCompatActivity,
    private val viewModel: PairingWorkflowViewModel,
) {
    private val binding = ViewPairingRequestBinding.inflate(activity.layoutInflater)
    val view: View = binding.root

    init {
        val resources = activity.resources
        val actionGap = resources.getDimensionPixelSize(R.dimen.group33_spacing_small)
        val inlineWidth = resources.getDimensionPixelSize(R.dimen.c1_pairing_inline_min_width)
        binding.pairingActions.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            val inline = right - left >= inlineWidth && resources.configuration.fontScale < 1.3f
            val orientation = if (inline) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            if (binding.pairingActions.orientation == orientation) return@addOnLayoutChangeListener

            binding.pairingActions.orientation = orientation
            binding.pairingCodeLayout.layoutParams = if (inline) {
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            } else {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            binding.pairingSubmitButton.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = if (inline) Gravity.CENTER_VERTICAL else Gravity.END
                if (inline) marginStart = actionGap else topMargin = actionGap
            }
        }
        ViewCompat.setAccessibilityHeading(binding.pairingRequestsTitle, true)
        // Keep all eight digits legible at large system font sizes without disabling scaling.
        binding.pairingCodeInput.letterSpacing = if (activity.resources.configuration.fontScale >= 1.5f) 0f else 0.08f
        binding.pairingNoticeCard.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        binding.pairingCodeInput.doAfterTextChanged { viewModel.setCode(it?.toString().orEmpty()) }
        binding.pairingSubmitButton.setOnClickListener { submit() }
        binding.pairingCodeInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else false
        }
        binding.pairingRefreshButton.setOnClickListener { viewModel.refresh() }
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect(::render)
            }
        }
    }

    private fun submit() {
        (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(binding.pairingCodeInput.windowToken, 0)
        binding.pairingCodeInput.clearFocus()
        viewModel.submitCode()
    }

    private fun render(state: PairingWorkflowState) {
        if (binding.pairingCodeInput.text?.toString() != state.code) {
            binding.pairingCodeInput.setText(state.code)
            binding.pairingCodeInput.setSelection(state.code.length)
        }
        binding.pairingCodeInput.isEnabled = state.ready && !state.busy && !state.needsRecovery
        binding.pairingSubmitButton.isEnabled = state.ready && !state.busy && !state.needsRecovery
        binding.pairingRefreshButton.isEnabled = !state.busy
        binding.pairingCodeLayout.error = if (state.notice == PairingNotice.InvalidCode) {
            activity.getString(R.string.pairing_notice_invalid_body)
        } else null

        val notice = noticeResources(if (state.needsRecovery) PairingNotice.ResultUnknown else state.notice, state.lastCommandKind)
        binding.pairingNoticeCard.visibility = if (notice == null) View.GONE else View.VISIBLE
        val noticeKind = if (state.needsRecovery) PairingNotice.ResultUnknown else state.notice
        val errorNotice = noticeKind == PairingNotice.InvalidCode || noticeKind == PairingNotice.SessionUnavailable ||
            noticeKind is PairingNotice.Rejected || noticeKind is PairingNotice.NotSubmitted
        val warningNotice = noticeKind == PairingNotice.ResultUnknown || noticeKind == PairingNotice.RefreshFailed
        binding.pairingNoticeCard.setCardBackgroundColor(activity.getColor(when {
            errorNotice -> R.color.group33_required_field_background
            warningNotice -> R.color.group33_warning_background
            else -> R.color.group33_navigation_selected
        }))
        binding.pairingNoticeTitle.setTextColor(activity.getColor(if (errorNotice)
            R.color.group33_error else R.color.group33_text_primary))
        notice?.let { (title, body) ->
            binding.pairingNoticeTitle.setText(title)
            binding.pairingNoticeBody.setText(body)
        }

        binding.pairingEmptyMessage.visibility = if (state.requests.isEmpty() || state.stale) View.VISIBLE else View.GONE
        binding.pairingEmptyMessage.setText(when {
            !state.requestsKnown -> R.string.pairing_requests_unavailable
            state.stale -> R.string.pairing_requests_stale
            else -> R.string.pairing_requests_empty
        })
        binding.pairingRequestsContainer.removeAllViews()
        state.requests.forEachIndexed { index, request -> addRequest(index + 1, request, state.busy || !state.ready || state.needsRecovery) }
    }

    private fun addRequest(number: Int, request: PairingRequestView, busy: Boolean) {
        val padding = activity.resources.getDimensionPixelSize(R.dimen.c1_settings_inset)
        val card = MaterialCardView(activity).apply {
            radius = activity.resources.getDimension(R.dimen.c1_card_radius)
            cardElevation = 0f
            strokeColor = activity.getColor(R.color.group33_outline_subtle)
            strokeWidth = activity.resources.getDimensionPixelSize(R.dimen.c1_outline_width)
            setCardBackgroundColor(activity.getColor(when (request.status) {
                PairingRequestStatus.PENDING -> R.color.group33_warning_background
                PairingRequestStatus.ACCEPTED -> R.color.group33_success_background
                PairingRequestStatus.REJECTED -> R.color.group33_required_field_background
                else -> R.color.group33_background
            }))
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        content.addView(TextView(activity).apply {
            setText(statusResource(request.status))
            setTextAppearance(R.style.TextAppearance_Group33_C1_Section)
            setTextColor(activity.getColor(when (request.status) {
                PairingRequestStatus.PENDING -> R.color.group33_warning
                PairingRequestStatus.ACCEPTED -> R.color.group33_success
                PairingRequestStatus.REJECTED -> R.color.group33_error
                else -> R.color.group33_text_primary
            }))
            ViewCompat.setAccessibilityHeading(this, true)
        })
        val status = TextView(activity).apply {
            val expiry = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
                .format(java.util.Date(request.expiresAtEpochMillis))
            text = activity.getString(R.string.c1_request_details, number, expiry)
            setTextAppearance(R.style.TextAppearance_Group33_C1_Body)
            contentDescription = text
        }
        content.addView(status)
        if (request.status == PairingRequestStatus.PENDING) {
            content.addView(MaterialButton(activity).apply {
                setText(R.string.pairing_cancel)
                CaregiverSettingsPresentation.action(this)
                isEnabled = !busy
                setOnClickListener { viewModel.cancel(request.id) }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.END })
        }
        card.addView(content)
        binding.pairingRequestsContainer.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = padding })
    }

    private fun noticeResources(notice: PairingNotice?, kind: OnlineCommandKind?): Pair<Int, Int>? = when (notice) {
        null -> null
        PairingNotice.InvalidCode -> R.string.pairing_notice_invalid_title to R.string.pairing_notice_invalid_body
        PairingNotice.SessionUnavailable -> R.string.pairing_notice_session_title to R.string.pairing_notice_session_body
        PairingNotice.CommandConfirmed -> if (kind == OnlineCommandKind.CANCEL_PAIRING_REQUEST) {
            R.string.pairing_notice_cancelled_title to R.string.pairing_notice_cancelled_body
        } else R.string.pairing_notice_pending_title to R.string.pairing_notice_pending_body
        PairingNotice.ResultUnknown -> R.string.pairing_notice_unknown_title to R.string.pairing_notice_unknown_body
        PairingNotice.RefreshFailed -> R.string.pairing_notice_refresh_failed_title to R.string.pairing_notice_refresh_failed_body
        PairingNotice.Refreshed -> R.string.pairing_notice_refresh_title to R.string.pairing_notice_refresh_body
        is PairingNotice.Rejected -> when (notice.error.code) {
            "RETRY_LATER", "TOO_MANY_REQUESTS", "RATE_LIMITED" -> R.string.pairing_notice_rate_title to R.string.pairing_notice_rate_body
            else -> R.string.pairing_notice_rejected_title to R.string.pairing_notice_rejected_body
        }
        is PairingNotice.NotSubmitted -> when (notice.code) {
            LocalFailureCode.OFFLINE -> R.string.pairing_notice_offline_title to R.string.pairing_notice_offline_body
            LocalFailureCode.SESSION_NOT_READY -> R.string.pairing_notice_session_title to R.string.pairing_notice_session_body
            else -> R.string.pairing_notice_unavailable_title to R.string.pairing_notice_unavailable_body
        }
    }

    private fun statusResource(status: PairingRequestStatus): Int = when (status) {
        PairingRequestStatus.PENDING -> R.string.pairing_status_pending
        PairingRequestStatus.ACCEPTED -> R.string.pairing_status_accepted
        PairingRequestStatus.REJECTED -> R.string.pairing_status_rejected
        PairingRequestStatus.CANCELLED -> R.string.pairing_status_cancelled
        PairingRequestStatus.EXPIRED -> R.string.pairing_status_expired
    }
}
