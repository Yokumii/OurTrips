package cn.yokumi.ourtrips.core.common

import android.content.Context
import androidx.annotation.StringRes

/**
 * 需要展示给用户的文字。状态层不持有 Context，无法自己解析字符串资源，
 * 可以是后端直接返回的文本，也可以是字符串资源 id，等到界面层再解析。
 */
sealed interface AppMessage {
    data class Plain(val text: String) : AppMessage

    class Resource(@param:StringRes val id: Int, vararg val args: Any) : AppMessage

    fun resolve(context: Context): String = when (this) {
        is Plain -> text
        is Resource -> if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    }
}
