package com.group33.medicationreminder

import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.group33.medicationreminder.integration.installSharedAuthentication
import com.group33.medicationreminder.core.data.contract.LanguageChoice
import com.group33.medicationreminder.databinding.ActivitySharedLoginBinding

internal fun nextLanguageChoice(displayedLanguage: String): LanguageChoice =
    if (displayedLanguage == "zh") LanguageChoice.ENGLISH else LanguageChoice.SIMPLIFIED_CHINESE

/** Shared visual entry. Phone authentication is wired in the next #10 delivery. */
class SharedLoginActivity : AppCompatActivity() {
    private enum class LoginMode { CHOICE, SMS, PASSWORD, RESET }

    private lateinit var binding: ActivitySharedLoginBinding
    private var mode = LoginMode.CHOICE
    private var alternativesExpanded = false
    private var testAccessExpanded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivitySharedLoginBinding.inflate(layoutInflater)
        BitmapFactory.decodeResource(resources, R.drawable.c1_login_logo)?.let { bitmap ->
            val logo = RoundedBitmapDrawableFactory.create(resources, bitmap).apply {
                isCircular = true
                setFilterBitmap(true)
            }
            binding.loginLogo.setImageDrawable(logo)
        }
        setContentView(binding.root)
        binding.backToMethodsButton.layoutParams.width = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        // Keep the code field usable when accessibility text needs the full row.
        if (resources.configuration.fontScale >= 1.3f || resources.configuration.screenWidthDp < 400) {
            binding.codeRow.orientation = android.widget.LinearLayout.VERTICAL
            binding.codeField.layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2)
            binding.requestCodeButton.layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = (8 * resources.displayMetrics.density).toInt()
            }
        } else {
            binding.codeRow.orientation = android.widget.LinearLayout.HORIZONTAL
            binding.codeField.layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f)
            binding.requestCodeButton.layoutParams = android.widget.LinearLayout.LayoutParams(-2, -2).apply {
                marginStart = (12 * resources.displayMetrics.density).toInt()
            }
        }
        WindowCompat.getInsetsController(window, binding.root).isAppearanceLightStatusBars = true
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val occupied = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.updatePadding(left = occupied.left, top = occupied.top,
                right = occupied.right, bottom = occupied.bottom)
            insets
        }
        mode = savedInstanceState?.getString(MODE_KEY)?.let {
            LoginMode.entries.firstOrNull { mode -> mode.name == it }
        } ?: LoginMode.CHOICE
        alternativesExpanded = savedInstanceState?.getBoolean(ALTERNATIVES_KEY) ?: false
        testAccessExpanded = savedInstanceState?.getBoolean(TEST_ACCESS_KEY) ?: false

        bindLanguagePicker(binding.languageButton, android.view.Gravity.END)
        binding.oneTapButton.setOnClickListener {
            alternativesExpanded = true
            collapseTestAccess()
            render()
            showStatus(R.string.login_preview_only)
        }
        binding.otherMethodsButton.setOnClickListener {
            alternativesExpanded = !alternativesExpanded
            if (alternativesExpanded) collapseTestAccess()
            hideStatus()
            render()
        }
        binding.smsButton.setOnClickListener { showForm(LoginMode.SMS) }
        binding.passwordButton.setOnClickListener { showForm(LoginMode.PASSWORD) }
        binding.backToMethodsButton.setOnClickListener {
            mode = LoginMode.CHOICE
            alternativesExpanded = true
            hideStatus()
            render()
        }
        binding.forgotPasswordButton.setOnClickListener { showForm(LoginMode.RESET) }
        binding.requestCodeButton.setOnClickListener { showStatus(R.string.login_code_preview_only) }
        binding.formSubmitButton.setOnClickListener { showStatus(R.string.login_preview_only) }
        installSharedAuthentication(this, binding.authenticationContent)
        binding.testAccessButton.setOnClickListener {
            testAccessExpanded = !testAccessExpanded
            renderTestAccess()
        }
        renderTestAccess()
        com.group33.medicationreminder.integration.routeSharedSession(this)
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(MODE_KEY, mode.name)
        outState.putBoolean(ALTERNATIVES_KEY, alternativesExpanded)
        outState.putBoolean(TEST_ACCESS_KEY, testAccessExpanded)
        super.onSaveInstanceState(outState)
    }

    private fun showForm(nextMode: LoginMode) {
        mode = nextMode
        collapseTestAccess()
        hideStatus()
        render()
    }

    private fun collapseTestAccess() {
        testAccessExpanded = false
        renderTestAccess()
    }

    private fun renderTestAccess() {
        binding.authenticationContent.visibility = if (testAccessExpanded) View.VISIBLE else View.GONE
        binding.testAccessButton.setText(if (testAccessExpanded)
            R.string.c1_test_access_hide else R.string.c1_test_access)
    }

    private fun render() {
        binding.loginBrandHeader.visibility = if (mode == LoginMode.CHOICE) View.VISIBLE else View.GONE
        binding.loginChoices.visibility = if (mode == LoginMode.CHOICE) View.VISIBLE else View.GONE
        binding.loginForm.visibility = if (mode == LoginMode.CHOICE) View.GONE else View.VISIBLE
        binding.alternativeMethods.visibility =
            if (alternativesExpanded) View.VISIBLE else View.GONE
        binding.otherMethodsButton.setText(
            if (alternativesExpanded) R.string.login_hide_methods else R.string.login_other_methods,
        )
        if (mode == LoginMode.CHOICE) return

        val usesCode = mode == LoginMode.SMS || mode == LoginMode.RESET
        binding.codeRow.visibility = if (usesCode) View.VISIBLE else View.GONE
        binding.codeField.visibility = if (usesCode) View.VISIBLE else View.GONE
        binding.requestCodeButton.visibility = if (usesCode) View.VISIBLE else View.GONE
        binding.passwordField.visibility = if (mode == LoginMode.PASSWORD) View.VISIBLE else View.GONE
        binding.forgotPasswordButton.visibility =
            if (mode == LoginMode.PASSWORD) View.VISIBLE else View.GONE
        binding.newPasswordField.visibility = if (mode == LoginMode.RESET) View.VISIBLE else View.GONE
        val title = when (mode) {
            LoginMode.SMS -> R.string.login_sms
            LoginMode.PASSWORD -> R.string.login_password
            LoginMode.RESET -> R.string.login_reset_password
            LoginMode.CHOICE -> error("Choice mode has no form")
        }
        binding.formTitle.setText(title)
        binding.formSubmitButton.setText(
            if (mode == LoginMode.RESET) R.string.login_reset_password_action else title,
        )
    }

    private fun hideStatus() {
        binding.loginStatus.visibility = View.GONE
    }

    private fun showStatus(message: Int) {
        binding.loginStatus.setText(message)
        binding.loginStatus.visibility = View.VISIBLE
        binding.loginStatus.announceForAccessibility(getString(message))
        binding.loginScroll.post { binding.loginScroll.scrollTo(0, binding.loginStatus.bottom) }
    }

    private companion object {
        const val MODE_KEY = "login_mode"
        const val ALTERNATIVES_KEY = "alternatives_expanded"
        const val TEST_ACCESS_KEY = "test_access_expanded"
    }
}
