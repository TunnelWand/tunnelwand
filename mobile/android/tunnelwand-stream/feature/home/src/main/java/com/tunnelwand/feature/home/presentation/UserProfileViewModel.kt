package com.tunnelwand.feature.home.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.domain.port.AccountAuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class UserProfileUiState(
    val isSignedIn: Boolean = false,
    val username: String = "",
    val email: String = "",
)

@HiltViewModel
class UserProfileViewModel @Inject constructor(
    private val accountAuth: AccountAuthRepository,
) : ViewModel() {

    val uiState: StateFlow<UserProfileUiState> = accountAuth.session
        .map { session ->
            if (session == null) {
                UserProfileUiState(isSignedIn = false)
            } else {
                UserProfileUiState(
                    isSignedIn = true,
                    username = session.username?.takeIf { it.isNotBlank() }
                        ?: session.email?.substringBefore('@').orEmpty(),
                    email = session.email.orEmpty(),
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserProfileUiState(),
        )

    fun signOut() {
        accountAuth.signOut()
    }
}
