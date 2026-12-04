package com.mochi.ledger.ui

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.R
import com.mochi.ledger.data.AppLockStore
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AppLockOverlay(
    needsPin: Boolean,
    onUnlocked: () -> Unit,
) {
    BackHandler(enabled = needsPin) {}
    if (!needsPin) return

    val context = LocalView.current.context
    val scope = rememberCoroutineScope()
    var pinText by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var verifying by remember { mutableStateOf(false) }
    var lockoutSeconds by remember { mutableLongStateOf(0L) }
    val canBiometric = remember(context) { supportsHardwareBiometric(context) }

    LockoutTimerEffects(
        needsPin = needsPin,
        lockoutSeconds = lockoutSeconds,
        pinError = pinError,
        context = context,
        onLockoutTick = { lockoutSeconds = it },
        onClearLockoutError = { pinError = null },
    )

    val submitPin: () -> Unit = {
        if (!verifying && pinText.isNotEmpty() && lockoutSeconds <= 0L) {
            scope.launch {
                verifying = true
                val result = withContext(Dispatchers.Default) { AppLockStore.verifyWithLockout(context, pinText) }
                verifying = false
                handlePinVerificationResult(
                    result = result,
                    onUnlocked = { onUnlocked(); pinText = ""; pinError = null; lockoutSeconds = 0L },
                    onError = { pinError = it },
                    onLockedOut = { secs, msg -> lockoutSeconds = secs; pinText = ""; pinError = msg },
                )
            }
        }
    }

    AppLockSurface(
        pinText = pinText,
        pinError = pinError,
        verifying = verifying,
        lockoutSeconds = lockoutSeconds,
        canBiometric = canBiometric,
        onPinChange = { pinError = null; pinText = it },
        onSubmit = submitPin,
        onBiometric = {
            launchBiometricPrompt(
                context = context,
                onSucceeded = { onUnlocked(); pinText = ""; pinError = null },
                onError = { message -> pinError = message },
            )
        },
    )
}

@Composable
private fun LockoutTimerEffects(
    needsPin: Boolean,
    lockoutSeconds: Long,
    pinError: String?,
    context: Context,
    onLockoutTick: (Long) -> Unit,
    onClearLockoutError: () -> Unit,
) {
    LaunchedEffect(needsPin) {
        onLockoutTick(AppLockStore.lockoutRemainingSeconds(context))
    }
    LaunchedEffect(lockoutSeconds) {
        if (lockoutSeconds > 0L) {
            delay(1_000L)
            val next = AppLockStore.lockoutRemainingSeconds(context)
            onLockoutTick(next)
            if (next == 0L && pinError?.startsWith("错误次数过多") == true) {
                onClearLockoutError()
            }
        }
    }
}

private fun handlePinVerificationResult(
    result: AppLockStore.PinVerifyResult,
    onUnlocked: () -> Unit,
    onError: (String) -> Unit,
    onLockedOut: (Long, String) -> Unit,
) {
    when (result) {
        AppLockStore.PinVerifyResult.Success -> onUnlocked()
        is AppLockStore.PinVerifyResult.Invalid -> {
            val msg = if (result.remainingAttemptsBeforeLockout > 0) {
                "PIN 不正确（还可尝试 ${result.remainingAttemptsBeforeLockout} 次）"
            } else {
                "PIN 不正确"
            }
            onError(msg)
        }
        is AppLockStore.PinVerifyResult.LockedOut -> {
            onLockedOut(result.remainingSeconds, "错误次数过多，请 ${result.remainingSeconds} 秒后再试")
        }
    }
}

@Composable
private fun AppLockSurface(
    pinText: String,
    pinError: String?,
    verifying: Boolean,
    lockoutSeconds: Long,
    canBiometric: Boolean,
    onPinChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBiometric: () -> Unit,
) {
    val tones = LocalTones.current
    val inputEnabled = !verifying && lockoutSeconds <= 0L
    val activeError = if (lockoutSeconds > 0L) stringResource(R.string.lock_cooldown_format, lockoutSeconds.toInt()) else pinError
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tones.paper)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            }
            .statusBarsPadding()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.lock_title), style = MochiType.title.copy(fontSize = 24.sp), color = tones.ink)
        Text(
            stringResource(R.string.lock_subtitle),
            style = MochiType.small,
            color = tones.muted,
            modifier = Modifier.padding(top = 6.dp, bottom = 18.dp),
        )
        PinDotsIndicator(pinLength = pinText.length)
        if (activeError != null) {
            Text(activeError, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(bottom = 10.dp))
        }
        PinKeypadGrid(
            inputEnabled = inputEnabled,
            onClear = { onPinChange("") },
            onBackspace = { onPinChange(pinText.dropLast(1)) },
            onDigit = { digit -> if (pinText.length < 8) onPinChange(pinText + digit) },
        )
        Spacer(Modifier.height(14.dp))
        val buttonLabel = when {
            verifying -> "校验中…"
            lockoutSeconds > 0L -> "已锁定（${lockoutSeconds}s）"
            else -> "解锁"
        }
        MochiButton(text = buttonLabel, onClick = onSubmit, enabled = inputEnabled && pinText.isNotEmpty())
        if (canBiometric && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Spacer(Modifier.height(10.dp))
            BiometricUnlockChip(onAuthenticate = onBiometric)
        }
    }
}

@Composable
private fun PinDotsIndicator(pinLength: Int) {
    val tones = LocalTones.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(bottom = 14.dp),
    ) {
        val slotCount = maxOf(6, pinLength).coerceAtMost(8)
        repeat(slotCount) { index ->
            val filled = index < pinLength
            Box(
                Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(if (filled) tones.pine else tones.soft)
                    .border(1.dp, if (filled) tones.pine else tones.line, CircleShape),
            )
        }
    }
}

@Composable
private fun PinKeypadGrid(
    inputEnabled: Boolean,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
    onDigit: (String) -> Unit,
) {
    val tones = LocalTones.current
    val backspaceCd = stringResource(R.string.lock_backspace_cd)
    Column(modifier = Modifier.widthIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("clear", "0", "back"),
        ).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { key ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(tones.soft)
                            .clickable(enabled = inputEnabled) {
                                when (key) {
                                    "clear" -> onClear()
                                    "back" -> onBackspace()
                                    else -> onDigit(key)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (key) {
                            "clear" -> Text("清空", style = MochiType.small, color = tones.inkSoft)
                            "back" -> MochiGlyph(
                                "backspace",
                                tones.inkSoft,
                                Modifier.size(20.dp).semantics { contentDescription = backspaceCd },
                                strokeWidthDp = 1.8f,
                            )
                            else -> Text(key, style = MochiType.title.copy(fontSize = 20.sp), color = tones.ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BiometricUnlockChip(onAuthenticate: () -> Unit) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tones.pineSoft)
            .clickable(onClick = onAuthenticate)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MochiGlyph("fingerprint", tones.pine, Modifier.size(16.dp), strokeWidthDp = 1.8f)
        Text("生物识别解锁", style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = tones.pine)
    }
}

private fun supportsHardwareBiometric(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val pm = context.packageManager
        pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) || pm.hasSystemFeature("android.hardware.biometrics.face")
    } else {
        false
    }

private fun launchBiometricPrompt(
    context: Context,
    onSucceeded: () -> Unit,
    onError: (String?) -> Unit,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
    val executor = context.mainExecutor
    val cancelSignal = CancellationSignal()
    val prompt = BiometricPrompt.Builder(context)
        .setTitle("指纹或面容解锁 Mochi")
        .setSubtitle("验证身份以查看本地账本")
        .setNegativeButton("改用 PIN", executor) { _, _ -> }
        .build()
    prompt.authenticate(
        cancelSignal,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                onSucceeded()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                ) {
                    onError(errString?.toString())
                }
            }
        },
    )
}
