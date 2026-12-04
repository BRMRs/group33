package com.group33.medicationreminder.integration

import android.view.ViewGroup
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.*
import com.group33.medicationreminder.Group33Application
import com.group33.medicationreminder.R
import com.group33.medicationreminder.databinding.ViewTestSignInBinding
import com.group33.medicationreminder.core.data.contract.*
import com.group33.shared.model.UserRole
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

private data class LoginState(val busy: Boolean = false, val message: Int = R.string.chain_ready)
private class AnonymousLoginModel(private val auth: AuthRepository) : ViewModel() {
    private val mutable = MutableStateFlow(LoginState())
    val state = mutable.asStateFlow()
    fun login(role: UserRole, name: String) {
        if (mutable.value.busy) return
        mutable.value = LoginState(true)
        viewModelScope.launch {
            try {
                val result = auth.login(role, name)
                val error = ((result as? Outcome.Failure)?.error as? RepositoryError.Remote)?.error?.code
                mutable.value = LoginState(message = when {
                    result is Outcome.Success -> R.string.chain_signed_in
                    error == "INSTALLATION_ROLE_CONFLICT" -> R.string.chain_fixed_role
                    else -> R.string.chain_failed
                })
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) { mutable.value = LoginState(message = R.string.chain_failed) }
        }
    }
}

/** The only anonymous login controls, attached inside #59's existing shared entry in Debug. */
internal fun installSharedAuthentication(activity: AppCompatActivity, host: ViewGroup) {
    val services = checkNotNull((activity.application as Group33Application).featureServices)
    val model = ViewModelProvider(activity, object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>) = AnonymousLoginModel(services.auth) as T
    })[AnonymousLoginModel::class.java]
    val form = ViewTestSignInBinding.inflate(activity.layoutInflater, host, true)
    val status = form.testSignInStatus
    form.testSignInRole.setOnCheckedChangeListener { _, checkedId ->
        if (checkedId != View.NO_ID && status.text == activity.getString(R.string.c1_role_choice_title)) {
            status.visibility = View.GONE
        }
    }
    form.testSignInSubmit.setOnClickListener {
        val role = when (form.testSignInRole.checkedRadioButtonId) {
            R.id.test_sign_in_elder -> UserRole.ELDER
            R.id.test_sign_in_caregiver -> UserRole.CAREGIVER
            else -> {
                status.setText(R.string.c1_role_choice_title)
                status.visibility = View.VISIBLE
                return@setOnClickListener
            }
        }
        val fallback = if (role == UserRole.ELDER) R.string.chain_demo_elder else R.string.chain_demo_caregiver
        model.login(role, form.testSignInName.text.toString().ifBlank { activity.getString(fallback) })
    }
    activity.lifecycleScope.launch { activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
        launch { model.state.collect { state ->
            form.testSignInSubmit.isEnabled = !state.busy
            form.testSignInElder.isEnabled = !state.busy
            form.testSignInCaregiver.isEnabled = !state.busy
            form.testSignInName.isEnabled = !state.busy
            status.setText(when {
                state.busy -> R.string.chain_working
                state.message == R.string.chain_failed -> R.string.c1_login_failed
                else -> state.message
            })
            status.visibility = if (!state.busy && state.message == R.string.chain_ready)
                View.GONE else View.VISIBLE
        } }
    } }
}
