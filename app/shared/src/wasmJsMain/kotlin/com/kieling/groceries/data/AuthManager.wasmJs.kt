package com.kieling.groceries.data

import com.kieling.groceries.Logger
import com.kieling.groceries.domain.model.AuthUser
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalWasmJsInterop::class)
private fun isFirebaseBridgeReadyWasm(): Boolean = js("typeof window !== 'undefined' && Boolean(window.groceriesFirebaseAuth)")

@OptIn(ExperimentalWasmJsInterop::class)
private fun registerFirebaseReadyListenerWasm(onReady: () -> Unit): Unit =
    js(
        "{ if (typeof window !== 'undefined') { window.addEventListener('groceries-firebase-ready', () => onReady(), { once: true }); } }",
    )

@OptIn(ExperimentalWasmJsInterop::class)
private fun subscribeAuthStateWasm(
    onChanged: (isSignedIn: Boolean, uid: String, email: String, displayName: String, photoUrl: String) -> Unit,
): Unit =
    js(
        "window.groceriesFirebaseAuth.onAuthStateChanged((signedIn, uid, email, displayName, photoUrl) => onChanged(signedIn, uid, email, displayName, photoUrl))",
    )

@OptIn(ExperimentalWasmJsInterop::class)
private fun signInWithGoogleWasm(
    onSuccess: (uid: String, email: String, displayName: String, photoUrl: String) -> Unit,
    onError: (message: String) -> Unit,
): Unit =
    js(
        "window.groceriesFirebaseAuth.signInWithGoogle((uid, email, displayName, photoUrl) => onSuccess(uid, email, displayName, photoUrl), (msg) => onError(msg))",
    )

@OptIn(ExperimentalWasmJsInterop::class)
private fun signInWithEmailWasm(
    email: String,
    password: String,
    onSuccess: (uid: String, email: String, displayName: String, photoUrl: String) -> Unit,
    onError: (message: String) -> Unit,
): Unit =
    js(
        "window.groceriesFirebaseAuth.signInWithEmail(email, password, (uid, mail, displayName, photoUrl) => onSuccess(uid, mail, displayName, photoUrl), (msg) => onError(msg))",
    )

@OptIn(ExperimentalWasmJsInterop::class)
private fun signUpWithEmailWasm(
    email: String,
    password: String,
    onSuccess: (uid: String, email: String, displayName: String, photoUrl: String) -> Unit,
    onError: (message: String) -> Unit,
): Unit =
    js(
        "window.groceriesFirebaseAuth.signUpWithEmail(email, password, (uid, mail, displayName, photoUrl) => onSuccess(uid, mail, displayName, photoUrl), (msg) => onError(msg))",
    )

@OptIn(ExperimentalWasmJsInterop::class)
private fun signOutWasm(
    onSuccess: () -> Unit,
    onError: (message: String) -> Unit,
): Unit =
    js(
        "window.groceriesFirebaseAuth.signOut(() => onSuccess(), (msg) => onError(msg))",
    )

@OptIn(ExperimentalWasmJsInterop::class)
private fun getIdTokenWasm(
    forceRefresh: Boolean,
    onSuccess: (token: String) -> Unit,
    onError: (message: String) -> Unit,
): Unit =
    js(
        "window.groceriesFirebaseAuth.getIdToken(forceRefresh, (token) => onSuccess(token), (msg) => onError(msg))",
    )

actual class AuthManager actual constructor() {
    private val tag = "AuthManager"
    private val _currentUser = MutableStateFlow<AuthUser?>(null)
    actual val currentUser: StateFlow<AuthUser?> = _currentUser.asStateFlow()

    private var subscribed = false

    init {
        attachAuthListenerIfReady()
        if (!subscribed) {
            runCatching {
                registerFirebaseReadyListenerWasm {
                    attachAuthListenerIfReady()
                }
            }.onFailure { e ->
                Logger.w(tag, "Failed to register Firebase ready listener: ${e.message}")
            }
        }
    }

    private fun attachAuthListenerIfReady() {
        if (subscribed) return
        val ready = runCatching { isFirebaseBridgeReadyWasm() }.getOrDefault(false)
        if (!ready) return
        subscribed = true
        runCatching {
            subscribeAuthStateWasm { isSignedIn, uid, email, displayName, photoUrl ->
                _currentUser.value =
                    if (isSignedIn && uid.isNotBlank()) {
                        buildAuthUser(uid, email, displayName, photoUrl)
                    } else {
                        null
                    }
            }
        }.onFailure { e ->
            Logger.e(tag, "Failed to subscribe to Firebase auth state", e)
        }
    }

    private fun buildAuthUser(
        uid: String,
        email: String,
        displayName: String,
        photoUrl: String,
    ): AuthUser {
        val resolvedEmail = email.takeIf { it.isNotBlank() }
        val resolvedName =
            displayName.takeIf { it.isNotBlank() }
                ?: resolvedEmail?.substringBefore("@")?.replaceFirstChar { it.uppercase() }
                ?: "User"
        return AuthUser(
            uid = uid,
            email = resolvedEmail,
            displayName = resolvedName,
            photoUrl = photoUrl.takeIf { it.isNotBlank() },
        )
    }

    private suspend fun awaitBridgeReady(): Boolean {
        if (runCatching { isFirebaseBridgeReadyWasm() }.getOrDefault(false)) {
            attachAuthListenerIfReady()
            return true
        }
        repeat(50) {
            delay(100.milliseconds)
            if (runCatching { isFirebaseBridgeReadyWasm() }.getOrDefault(false)) {
                attachAuthListenerIfReady()
                return true
            }
        }
        return false
    }

    actual suspend fun signInWithGoogle(): Result<AuthUser> {
        if (!awaitBridgeReady()) {
            return Result.failure(IllegalStateException("Firebase Auth is not initialized"))
        }
        return suspendCancellableCoroutine { cont ->
            signInWithGoogleWasm(
                onSuccess = { uid, email, displayName, photoUrl ->
                    val user = buildAuthUser(uid, email, displayName, photoUrl)
                    _currentUser.value = user
                    if (cont.isActive) cont.resume(Result.success(user))
                },
                onError = { message ->
                    Logger.e(tag, "Google Sign-In failed: $message")
                    if (cont.isActive) cont.resume(Result.failure(Exception(message)))
                },
            )
        }
    }

    actual suspend fun signInWithEmail(
        email: String,
        password: String,
    ): Result<AuthUser> {
        if (!awaitBridgeReady()) {
            return Result.failure(IllegalStateException("Firebase Auth is not initialized"))
        }
        val trimmed = email.trim()
        return suspendCancellableCoroutine { cont ->
            signInWithEmailWasm(
                email = trimmed,
                password = password,
                onSuccess = { uid, mail, displayName, photoUrl ->
                    val user = buildAuthUser(uid, mail, displayName, photoUrl)
                    _currentUser.value = user
                    if (cont.isActive) cont.resume(Result.success(user))
                },
                onError = { message ->
                    Logger.e(tag, "Email Sign-In failed: $message")
                    if (cont.isActive) cont.resume(Result.failure(Exception(message)))
                },
            )
        }
    }

    actual suspend fun signUpWithEmail(
        email: String,
        password: String,
    ): Result<AuthUser> {
        if (!awaitBridgeReady()) {
            return Result.failure(IllegalStateException("Firebase Auth is not initialized"))
        }
        val trimmed = email.trim()
        return suspendCancellableCoroutine { cont ->
            signUpWithEmailWasm(
                email = trimmed,
                password = password,
                onSuccess = { uid, mail, displayName, photoUrl ->
                    val user = buildAuthUser(uid, mail, displayName, photoUrl)
                    _currentUser.value = user
                    if (cont.isActive) cont.resume(Result.success(user))
                },
                onError = { message ->
                    Logger.e(tag, "Email Sign-Up failed: $message")
                    if (cont.isActive) cont.resume(Result.failure(Exception(message)))
                },
            )
        }
    }

    actual suspend fun signOut() {
        if (!runCatching { isFirebaseBridgeReadyWasm() }.getOrDefault(false)) {
            _currentUser.value = null
            return
        }
        suspendCancellableCoroutine { cont ->
            signOutWasm(
                onSuccess = {
                    _currentUser.value = null
                    if (cont.isActive) cont.resume(Unit)
                },
                onError = { message ->
                    Logger.e(tag, "Sign-Out failed: $message")
                    _currentUser.value = null
                    if (cont.isActive) cont.resume(Unit)
                },
            )
        }
    }

    actual suspend fun getIdToken(forceRefresh: Boolean): String? {
        if (!runCatching { isFirebaseBridgeReadyWasm() }.getOrDefault(false)) {
            return null
        }
        return suspendCancellableCoroutine { cont ->
            getIdTokenWasm(
                forceRefresh = forceRefresh,
                onSuccess = { token ->
                    if (cont.isActive) cont.resume(token.takeIf { it.isNotBlank() })
                },
                onError = { message ->
                    Logger.e(tag, "Failed to get Firebase ID token: $message")
                    if (cont.isActive) cont.resume(null)
                },
            )
        }
    }
}
