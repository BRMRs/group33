package com.group33.medicationreminder.caregiver

import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.group33.medicationreminder.Group33Application
import com.group33.medicationreminder.R
import com.group33.medicationreminder.bindLanguagePicker
import com.group33.medicationreminder.databinding.ActivityCaregiverHomeBinding
import com.group33.medicationreminder.elder.photo.CaregiverPhotoTarget
import com.group33.medicationreminder.integration.OnlineFeatureContent
import com.group33.medicationreminder.integration.ChainUi
import com.group33.medicationreminder.integration.SignOutStatus
import com.group33.medicationreminder.integration.featureModel
import com.group33.medicationreminder.core.data.contract.CaregiverContextState
import com.group33.medicationreminder.core.data.contract.TrustedSessionContext
import com.group33.shared.contract.CareRelationshipStatus
import com.group33.shared.contract.CareRelationshipView
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.color.MaterialColors
import com.group33.shared.model.UserRole
import kotlinx.coroutines.launch

/** C1 navigation host. C2/C3 can replace the content destinations when their screens are ready. */
class CaregiverHomeActivity : AppCompatActivity() {
    private lateinit var binding: ActivityCaregiverHomeBinding
    private val localDemo by lazy {
        (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
            intent.getBooleanExtra(EXTRA_LOCAL_NAV_DEMO, false)
    }
    private val viewModel: CaregiverNavigationViewModel by viewModels {
        CaregiverNavigationViewModel.Factory(createCaregiverNavigationContextSource(this, localDemo))
    }
    private var content: OnlineFeatureContent? = null
    private val capturePlanPhoto = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@registerForActivityResult
        val target = CaregiverPhotoTarget.from(data) ?: return@registerForActivityResult
        if (result.resultCode == RESULT_OK) content?.finishPlanPhoto(target,
            data.getStringExtra(CaregiverPhotoTarget.PHOTO_ID),
            data.getBooleanExtra(CaregiverPhotoTarget.BROWSE_SHARED, false))
    }
    private var selectorState: ChainUi? = null
    private var elderOptions: List<CareRelationshipView> = emptyList()
    private var selectorLease: TrustedSessionContext? = null
    private lateinit var settingsLayout: CaregiverSettingsLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCaregiverHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        settingsLayout = CaregiverSettingsLayout(binding, ::selectElder)
        WindowCompat.getInsetsController(window, binding.root).isAppearanceLightStatusBars = true
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.updatePadding(top = bars.top, bottom = bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        binding.demoBanner.visibility = if (localDemo) View.VISIBLE else View.GONE
        binding.bottomNavigation.itemActiveIndicatorColor = ColorStateList.valueOf(
            ContextCompat.getColor(this, R.color.group33_navigation_selected),
        )
        // The content scrolls independently; destinations remain available at the bottom.
        ViewCompat.setAccessibilityHeading(binding.pageTitle, true)
        ViewCompat.setAccessibilityHeading(binding.c3RecordsSection.c3RecordsTitle, true)
        ViewCompat.setAccessibilityHeading(binding.c3RecordsSection.c3RecordsEmptyTitle, true)
        binding.c3RecordsSection.root.adaptRecordsHeader()
        ViewCompat.setAccessibilityHeading(binding.c2PlanEmptyTitle, true)
        savedInstanceState?.getString(DESTINATION_KEY)?.let { name ->
            CaregiverDestination.entries.firstOrNull { it.name == name }?.let(viewModel::open)
        }
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            val destination = when (item.itemId) {
                R.id.nav_plans -> CaregiverDestination.PLANS
                R.id.nav_records -> CaregiverDestination.RECORDS
                R.id.nav_settings -> CaregiverDestination.SETTINGS
                else -> return@setOnItemSelectedListener false
            }
            viewModel.open(destination)
            binding.caregiverScroll.scrollTo(0, 0)
            true
        }
        if (!localDemo) content = OnlineFeatureContent.install(
            this, binding.featureContent, UserRole.CAREGIVER, newPlanAction = binding.caregiverNewPlan,
            onPendingPhotos = ::showPendingPhotoBadge,
            openSettingsDetail = settingsLayout::open,
            capturePlanPhoto = { target, source ->
                capturePlanPhoto.launch(CaregiverPhotoTarget.intent(this, target, source))
            },
        ) { target ->
            binding.bottomNavigation.selectedItemId = when (target) {
                CaregiverDestination.PLANS -> R.id.nav_plans
                CaregiverDestination.RECORDS -> R.id.nav_records
                CaregiverDestination.SETTINGS -> R.id.nav_settings
            }
        }
        bindLanguagePicker(binding.languageButton)
        val openSettings = View.OnClickListener {
            binding.bottomNavigation.selectedItemId = R.id.nav_settings
        }
        binding.c3RecordsSection.c3RecordsSwitch.setOnClickListener(openSettings)
        binding.c3RecordsSection.c3RecordsSettings.setOnClickListener(openSettings)
        binding.currentElderValue.keyListener = null
        if (!localDemo) featureModel(this)?.let { model ->
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    model.state.collect { state ->
                        selectorState = state
                        if (state.signOut != SignOutStatus.IDLE) settingsLayout.closeDetail()
                        renderElderSelector(viewModel.state.value.context)
                    }
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (settingsLayout.closeDetail()) return
                if (viewModel.state.value.destination == CaregiverDestination.PLANS) {
                    if (content?.backToPlanList() != true) finish()
                }
                else viewModel.open(CaregiverDestination.PLANS)
            }
        })
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect(::render)
            }
        }
    }

    private fun showPendingPhotoBadge(count: Int) {
        val navigation = binding.bottomNavigation
        if (count == 0) {
            navigation.removeBadge(R.id.nav_plans)
        } else {
            navigation.getOrCreateBadge(R.id.nav_plans).apply {
                number = count
                backgroundColor = MaterialColors.getColor(navigation, androidx.appcompat.R.attr.colorError)
                badgeTextColor = MaterialColors.getColor(navigation, com.google.android.material.R.attr.colorOnError)
                setContentDescriptionQuantityStringsResource(R.plurals.c2_ui_pending_photo_badge)
            }
        }
    }

    private fun render(state: CaregiverNavigationState) {
        val selectedItem = when (state.destination) {
            CaregiverDestination.PLANS -> R.id.nav_plans
            CaregiverDestination.RECORDS -> R.id.nav_records
            CaregiverDestination.SETTINGS -> R.id.nav_settings
        }
        binding.bottomNavigation.menu.findItem(selectedItem).isChecked = true
        val isPlans = state.destination == CaregiverDestination.PLANS
        val isRecords = state.destination == CaregiverDestination.RECORDS
        // The redesigned settings page owns its own profile and section rows, so the old
        // caregiver header only belongs to the Records destination.
        binding.caregiverHeader.isVisible = isRecords
        binding.currentElderCard.isVisible = isRecords
        binding.caregiverContextHeader.isVisible = isRecords || localDemo
        binding.pageTitle.isVisible = !isPlans && !isRecords
        if (isPlans || isRecords) binding.currentElderValue.dismissDropDown()
        renderRecordsPalette(isRecords)
        binding.c3RecordsSection.root.isVisible = isRecords
        val elder = state.context as? CaregiverNavigationContext.ActiveElder
        renderElderSelector(state.context)
        binding.pageTitle.setText(
            when (state.destination) {
                CaregiverDestination.PLANS -> R.string.caregiver_plans_title
                CaregiverDestination.RECORDS -> R.string.caregiver_records_title
                CaregiverDestination.SETTINGS -> R.string.caregiver_settings_title
            },
        )
        binding.pageMessage.setText(
            when (state.destination) {
                CaregiverDestination.SETTINGS -> R.string.caregiver_settings_intro
                CaregiverDestination.PLANS, CaregiverDestination.RECORDS -> when (state.context) {
                    CaregiverNavigationContext.Unavailable -> R.string.caregiver_context_unavailable
                    CaregiverNavigationContext.NoActiveElder -> if (isPlans)
                        R.string.c1_plans_elder_needed else R.string.caregiver_choose_or_pair_elder
                    is CaregiverNavigationContext.ActiveElder -> R.string.caregiver_feature_pending
                }
            },
        )
        binding.pageMessage.visibility = if (isRecords || content != null &&
            (state.destination == CaregiverDestination.SETTINGS ||
                (state.destination == CaregiverDestination.PLANS || state.destination == CaregiverDestination.RECORDS) && elder != null)) View.GONE else View.VISIBLE
        val showElderPrompt = isPlans && content != null && elder == null
        binding.pageMessage.gravity = android.view.Gravity.TOP or
            if (showElderPrompt) android.view.Gravity.CENTER_HORIZONTAL
            else android.view.Gravity.START
        val messageParams = binding.pageMessage.layoutParams as android.widget.LinearLayout.LayoutParams
        val topMargin = if (showElderPrompt) resources.getDimensionPixelSize(R.dimen.c1_plans_elder_prompt_inset) else 0
        if (messageParams.topMargin != topMargin) {
            messageParams.topMargin = topMargin
            binding.pageMessage.layoutParams = messageParams
        }
        content?.show(state.destination)
        binding.languageButton.visibility = if (state.destination == CaregiverDestination.SETTINGS) View.VISIBLE else View.GONE
        settingsLayout.show(state.destination == CaregiverDestination.SETTINGS)
    }

    private fun renderElderSelector(navigation: CaregiverNavigationContext) {
        val state = selectorState
        val services = (application as Group33Application).featureServices
        val lease = services?.trusted?.value
        val options = state?.relationships.orEmpty().filter {
            state?.signOut == SignOutStatus.IDLE && lease != null &&
                it.status == CareRelationshipStatus.ACTIVE && it.caregiverId == lease.scope.userId
        }.sortedByDescending { it.createdAtEpochMillis }
        if (options != elderOptions || lease != selectorLease) {
            binding.currentElderValue.dismissDropDown()
            elderOptions = options
            selectorLease = lease
            binding.currentElderValue.setAdapter(ArrayAdapter(this,
                R.layout.caregiver_elder_dropdown_item, options.map { it.elder.displayName }))
            binding.currentElderValue.setOnItemClickListener { _, _, position, _ -> selectElder(position) }
        }
        val active = (state?.context as? CaregiverContextState.Active)?.context
        val label = if (localDemo) (navigation as? CaregiverNavigationContext.ActiveElder)?.displayName
            else active?.elderDisplayName
        binding.currentElderValue.setText(label ?: getString(R.string.caregiver_no_current_elder), false)
        val records = binding.c3RecordsSection
        records.c3RecordsContext.isVisible = label != null
        records.c3RecordsElder.text = label.orEmpty()
        records.c3RecordsElder.contentDescription = label?.let { getString(R.string.c3_records_elder, it) }
        records.c3RecordsRefresh.isVisible = label != null && content != null
        records.c3RecordsEmptyContext.isVisible = label == null
        val (title, message) = when {
            navigation == CaregiverNavigationContext.Unavailable ->
                R.string.c3_records_context_title to R.string.c3_records_context_message
            state?.context is CaregiverContextState.SelectElder ->
                R.string.c3_records_select_title to R.string.c3_records_select_message
            else -> R.string.c3_records_connect_title to R.string.c3_records_connect_message
        }
        records.c3RecordsEmptyTitle.setText(title)
        records.c3RecordsEmptyMessage.setText(message)
        binding.currentElderInput.isEnabled = options.isNotEmpty() && state?.busy != true
        binding.currentElderHint.visibility = if (localDemo && label != null) View.GONE else View.VISIBLE
        val hint = when {
            localDemo && label != null -> R.string.caregiver_preview_relationship
            active != null -> R.string.caregiver_active_relationship
            state?.context is CaregiverContextState.SelectElder -> R.string.caregiver_choose_elder_above
            state?.context is CaregiverContextState.NoActiveElder -> R.string.caregiver_no_active_relationship
            else -> R.string.caregiver_context_unavailable
        }
        binding.currentElderHint.setText(hint)
        settingsLayout.updateElders(
            if (localDemo) listOfNotNull(label) else options.map { it.elder.displayName },
            if (localDemo && label != null) 0 else
                options.indexOfFirst { it.id == active?.relationshipId }.takeIf { it >= 0 },
            options.isNotEmpty() && state?.busy != true,
            hint,
        )
    }

    private fun selectElder(position: Int) {
        val relationship = elderOptions.getOrNull(position) ?: return
        val model = featureModel(this) ?: return
        val current = model.state.value
        val trusted = (application as Group33Application).featureServices?.trusted?.value
        if (selectorLease == null || trusted != selectorLease || current.busy ||
            current.signOut != SignOutStatus.IDLE || relationship !in current.relationships) return
        model.select(relationship.id)
        settingsLayout.closeDetail()
        Snackbar.make(binding.root, getString(R.string.chain_selected_name,
            relationship.elder.displayName), Snackbar.LENGTH_SHORT).show()
    }

    private fun renderRecordsPalette(records: Boolean) {
        binding.root.setBackgroundColor(ContextCompat.getColor(this,
            if (records) R.color.c3_records_background else R.color.group33_background))
        val navigationColor = ContextCompat.getColorStateList(this,
            if (records) R.color.c3_records_navigation else R.color.caregiver_navigation_item)
        binding.bottomNavigation.itemIconTintList = navigationColor
        binding.bottomNavigation.itemTextColor = navigationColor
        binding.bottomNavigation.itemActiveIndicatorColor = ColorStateList.valueOf(ContextCompat.getColor(this,
            if (records) R.color.c3_records_accent_surface else R.color.group33_navigation_selected))
    }

    override fun onStop() { binding.currentElderValue.dismissDropDown(); super.onStop() }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(DESTINATION_KEY, viewModel.state.value.destination.name)
        super.onSaveInstanceState(outState)
    }
    override fun onResume() {
        super.onResume()
        if (!localDemo) com.group33.medicationreminder.integration.featureModel(this)?.let {
            if (it.state.value.session.readiness == com.group33.medicationreminder.core.data.contract.AuthReadiness.READY) it.refresh(reportStatus = false)
        }
    }
    override fun onDestroy() { content?.close(); super.onDestroy() }

    private companion object {
        const val DESTINATION_KEY = "caregiver_destination"
        const val EXTRA_LOCAL_NAV_DEMO = "com.group33.medicationreminder.LOCAL_NAV_DEMO"
    }
}

