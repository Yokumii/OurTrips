package cn.yokumi.ourtrips.core.model

/**
 * PATCH 请求的三态字段：
 * - [Unchanged]：序列化时省略该键，后端保持原值；
 * - [Clear]：序列化时显式发送 `null`，后端清空该字段；
 * - [Value]：序列化时发送具体新值。
 */
sealed interface PatchField<out T> {
    data object Unchanged : PatchField<Nothing>
    data object Clear : PatchField<Nothing>
    data class Value<T>(val value: T) : PatchField<T>
}
