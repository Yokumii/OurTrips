package cn.yokumi.ourtrips.feature.auth

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.designsystem.BrandIcon
import cn.yokumi.ourtrips.core.designsystem.BrandIconStyle
import cn.yokumi.ourtrips.core.designsystem.EditorialLabeledTextField
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.designsystem.brandBadgeShape
import cn.yokumi.ourtrips.core.state.SessionState

private val AUTH_BRAND_BADGE_SIZE = 40.dp

/** 输入框的测试标签；仅测试使用，不参与界面文案。 */
private const val EMAIL_FIELD_TAG = "auth.email"
private const val PASSWORD_FIELD_TAG = "auth.password"
private const val SUBMIT_BUTTON_TAG = "auth.submit"

/**
 * 登录页，对齐 iOS `AuthGateView` 的暖纸大气光晕与编辑风登录卡片：
 * 采用顶部小标题 + 暖纸圆角输入框 + 反色墨底主按钮。
 */
@Composable
internal fun AuthScreen(
    session: SessionState,
    isSubmitting: Boolean,
    error: AppMessage?,
    onLogin: (email: String, password: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val canSubmit = !isSubmitting && email.isNotBlank() && password.isNotEmpty()
    val context = LocalContext.current
    val colors = OurTripsThemeDefaults.colors
    val canvasBg = MaterialTheme.colorScheme.background

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(canvasBg)
            .drawBehind {
                // 呼应 iOS AuthGateView 与 Web auth-shell 的柔和大气光晕
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x143B82F6), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = size.maxDimension * 0.72f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x1410B981), Color.Transparent),
                        center = Offset(size.width, size.height),
                        radius = size.maxDimension * 0.72f,
                    ),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.widthIn(max = 420.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BrandIcon(
                        size = AUTH_BRAND_BADGE_SIZE,
                        style = BrandIconStyle.Badge,
                        animated = true,
                        modifier = Modifier.shadow(
                            elevation = 8.dp,
                            shape = brandBadgeShape(AUTH_BRAND_BADGE_SIZE),
                            ambientColor = Color.Black.copy(alpha = 0.16f),
                            spotColor = Color.Black.copy(alpha = 0.22f),
                        ),
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.4).sp,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Text(
                    text = stringResource(R.string.auth_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            if (!session.hasUsers) {
                // 后端还没有任何账号（来自 /api/auth/me）：提示首次初始化。
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.inlineFill,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.auth_first_run_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.auth_first_run_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 编辑风登录卡片（对齐 iOS `.otCard(padding: 18, cornerRadius: 22)`）
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shadowElevation = 6.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(18.dp),
                ) {
                    error?.let { message ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            tonalElevation = 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = colors.danger,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = message.resolve(context),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.danger,
                                )
                            }
                        }
                    }

                    EditorialLabeledTextField(
                        label = stringResource(R.string.auth_email_label),
                        value = email,
                        onValueChange = { email = it },
                        placeholder = stringResource(R.string.auth_email_placeholder),
                        enabled = !isSubmitting,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                        fieldModifier = Modifier.testTag(EMAIL_FIELD_TAG),
                    )

                    EditorialLabeledTextField(
                        label = stringResource(R.string.auth_password_label),
                        value = password,
                        onValueChange = { password = it },
                        placeholder = stringResource(R.string.auth_password_placeholder),
                        enabled = !isSubmitting,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { if (canSubmit) onLogin(email, password) },
                        ),
                        fieldModifier = Modifier.testTag(PASSWORD_FIELD_TAG),
                    )

                    EditorialPrimaryButton(
                        onClick = { onLogin(email, password) },
                        enabled = canSubmit,
                        shape = RoundedCornerShape(14.dp),
                        height = 46.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .testTag(SUBMIT_BUTTON_TAG),
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.auth_submitting),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = stringResource(R.string.auth_login_button),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AuthScreenLightPreview() {
    OurTripsTheme {
        AuthScreen(
            session = SessionState(isBooting = false),
            isSubmitting = false,
            error = null,
            onLogin = { _, _ -> },
        )
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AuthScreenDarkPreview() {
    OurTripsTheme {
        AuthScreen(
            session = SessionState(isBooting = false),
            isSubmitting = true,
            error = AppMessage.Resource(R.string.error_network, "timeout"),
            onLogin = { _, _ -> },
        )
    }
}
