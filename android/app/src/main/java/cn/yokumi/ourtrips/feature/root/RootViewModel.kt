package cn.yokumi.ourtrips.feature.root

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import cn.yokumi.ourtrips.core.state.SessionManager
import cn.yokumi.ourtrips.core.state.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 根界面的状态来源：把会话与当前空间的状态原样交给界面层收集，
 * 并提供根界面需要的动作（重试空间加载、退出登录）。
 */
@HiltViewModel
class RootViewModel @Inject constructor(
    private val sessionManager: SessionManager,
    private val activeSpaceStore: ActiveSpaceStore,
    appMessages: AppMessages,
) : ViewModel() {
    val sessionState: StateFlow<SessionState> = sessionManager.state
    val spaceState: StateFlow<ActiveSpaceState> = activeSpaceStore.state
    val sessionRevision: StateFlow<Int> = activeSpaceStore.sessionRevision

    /** 全局提示流；根界面统一转成 Snackbar 展示。 */
    val messages: SharedFlow<AppMessage> = appMessages.messages

    /** 当前空间快照加载失败后手动重试。 */
    fun retrySpaceLoad() {
        viewModelScope.launch { activeSpaceStore.refresh() }
    }

    /** 切换到指定空间；会话代序递增后主界面整体重建。 */
    fun selectSpace(slug: String) {
        viewModelScope.launch { activeSpaceStore.selectSpace(slug) }
    }

    /** 退出登录并回到登录页。 */
    fun logout() {
        viewModelScope.launch { sessionManager.logout() }
    }
}
