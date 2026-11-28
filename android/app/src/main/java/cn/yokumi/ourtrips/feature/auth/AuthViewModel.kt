package cn.yokumi.ourtrips.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.network.ApiError
import cn.yokumi.ourtrips.core.state.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 登录页的本地界面状态，登录成功由根导航接管跳转。 */
data class AuthUiState(
    val isSubmitting: Boolean = false,
    val error: AppMessage? = null,
)

/** 处理登录表单提交；注册与邀请码预览随对应功能迁移后再加入。 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val sessionManager: SessionManager,
) : ViewModel() {
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun login(email: String, password: String) {
        if (_uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, error = null) }
            try {
                sessionManager.login(email = email.trim(), password = password)
            } catch (error: ApiError) {
                _uiState.update { it.copy(isSubmitting = false, error = error.userMessage) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isSubmitting = false, error = AppMessage.Plain(error.message.orEmpty()))
                }
            }
            // 成功时不清本地状态：根导航会离开登录页，下次进入时是全新的界面与状态。
        }
    }
}
