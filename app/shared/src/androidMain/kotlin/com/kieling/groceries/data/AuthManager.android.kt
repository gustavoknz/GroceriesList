package com.kieling.groceries.data

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.kieling.groceries.Logger
import com.kieling.groceries.app.shared.R
import com.kieling.groceries.domain.model.AuthUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.lang.ref.WeakReference

object AndroidContextHolder {
    var applicationContext: Context? = null
}

object CurrentActivityHolder {
    private var activityRef: WeakReference<Activity>? = null

    var currentActivity: Activity?
        get() = activityRef?.get()
        set(value) {
            activityRef = if (value != null) WeakReference(value) else null
        }
}

actual class AuthManager actual constructor() {
    private val tag = "AuthManager"

    private val firebaseAuth: FirebaseAuth? by lazy {
        try {
            FirebaseAuth.getInstance()
        } catch (e: Exception) {
            Logger.w(tag, "FirebaseAuth initialization check failed: ${e.message}")
            null
        }
    }

    private val _currentUser =
        MutableStateFlow(
            try {
                firebaseAuth?.currentUser?.let { user ->
                    val name =
                        user.displayName?.takeIf { it.isNotBlank() }
                            ?: user.email?.substringBefore("@")?.replaceFirstChar { it.uppercase() }
                            ?: "Google User"
                    AuthUser(user.uid, user.email, name, user.photoUrl?.toString())
                }
            } catch (e: Exception) {
                Logger.e(tag, "Error reading initial current user", e)
                null
            },
        )
    actual val currentUser: StateFlow<AuthUser?> = _currentUser.asStateFlow()

    init {
        try {
            firebaseAuth?.addAuthStateListener { auth ->
                val user = auth.currentUser
                _currentUser.value =
                    user?.let { u ->
                        val name =
                            u.displayName?.takeIf { it.isNotBlank() }
                                ?: u.email?.substringBefore("@")?.replaceFirstChar { it.uppercase() }
                                ?: "Google User"
                        AuthUser(u.uid, u.email, name, u.photoUrl?.toString())
                    }
            }
        } catch (e: Exception) {
            Logger.e(tag, "Error adding auth state listener", e)
        }
    }

    actual suspend fun signInWithGoogle(): Result<AuthUser> {
        Logger.i(tag, "Attempting Google Sign-In...")
        return try {
            val auth =
                firebaseAuth ?: run {
                    val err = Exception("Firebase is not initialized. Please add google-services.json.")
                    Logger.e(tag, "Google Sign-In failed: Firebase not initialized", err)
                    return Result.failure(err)
                }
            val activity =
                CurrentActivityHolder.currentActivity
                    ?: run {
                        val err = Exception("Active Activity not available. Please try again.")
                        Logger.e(tag, "Google Sign-In failed: Active Activity not available", err)
                        return Result.failure(err)
                    }

            val clientId =
                try {
                    val id = activity.getString(R.string.google_client_id)
                    if (id.isNotBlank()) {
                        Logger.i(tag, "Google Client ID found: ${id.take(5)}...")
                        id
                    } else {
                        throw IllegalStateException("google_client_id resource is blank")
                    }
                } catch (e: Exception) {
                    val err = Exception("Google Client ID not configured: ${e.message}")
                    Logger.e(tag, "Google Sign-In failed: Client ID missing", err)
                    return Result.failure(err)
                }

            val credentialManager = CredentialManager.create(activity)
            Logger.i(tag, "CredentialManager created successfully")

            val credential =
                try {
                    val signInWithGoogleOption =
                        GetSignInWithGoogleOption
                            .Builder(serverClientId = clientId)
                            .build()

                    val request =
                        GetCredentialRequest
                            .Builder()
                            .addCredentialOption(signInWithGoogleOption)
                            .build()

                    credentialManager.getCredential(activity, request).credential
                } catch (e: Exception) {
                    Logger.w(tag, "GetSignInWithGoogleOption failed, trying GetGoogleIdOption fallback: ${e.message}")
                    val googleIdOption =
                        GetGoogleIdOption
                            .Builder()
                            .setServerClientId(clientId)
                            .setFilterByAuthorizedAccounts(false)
                            .build()

                    val fallbackRequest =
                        GetCredentialRequest
                            .Builder()
                            .addCredentialOption(googleIdOption)
                            .build()

                    credentialManager.getCredential(activity, fallbackRequest).credential
                }

            if ((credential is CustomCredential) && (credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val googleIdToken = googleIdTokenCredential.idToken

                val firebaseCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                val authResult = auth.signInWithCredential(firebaseCredential).await()
                val user = authResult.user
                if (user != null) {
                    val resolvedName =
                        user.displayName?.takeIf { it.isNotBlank() }
                            ?: googleIdTokenCredential.displayName?.takeIf { it.isNotBlank() }
                            ?: "${googleIdTokenCredential.givenName.orEmpty()} ${googleIdTokenCredential.familyName.orEmpty()}".trim().takeIf { it.isNotBlank() }
                            ?: user.email?.substringBefore("@")?.replaceFirstChar { it.uppercase() }
                            ?: "Google User"

                    if (user.displayName.isNullOrBlank() && resolvedName.isNotBlank()) {
                        try {
                            val profileUpdates =
                                UserProfileChangeRequest
                                    .Builder()
                                    .setDisplayName(resolvedName)
                                    .build()
                            user.updateProfile(profileUpdates).await()
                        } catch (e: Exception) {
                            Logger.w(tag, "Failed to update user profile displayName: ${e.message}")
                        }
                    }

                    val authUser = AuthUser(user.uid, user.email, resolvedName, user.photoUrl?.toString())
                    _currentUser.value = authUser
                    Logger.i(tag, "Google Sign-In successful for user: ${authUser.email} (${authUser.displayName})")
                    Result.success(authUser)
                } else {
                    val err = Exception("Firebase sign-in failed: user is null")
                    Logger.e(tag, "Google Sign-In failed", err)
                    Result.failure(err)
                }
            } else {
                val err = Exception("Invalid credential type returned from Google Sign-In")
                Logger.e(tag, "Google Sign-In failed", err)
                Result.failure(err)
            }
        } catch (e: Exception) {
            Logger.e(tag, "Google Sign-In threw exception", e)
            Result.failure(e)
        }
    }

    actual suspend fun signInWithEmail(
        email: String,
        password: String,
    ): Result<AuthUser> {
        Logger.i(tag, "Attempting Email Sign-In for email: $email")
        return try {
            val auth =
                firebaseAuth ?: run {
                    val err = Exception("Firebase is not initialized.")
                    Logger.e(tag, "Email Sign-In failed: Firebase not initialized", err)
                    return Result.failure(err)
                }
            val authResult = auth.signInWithEmailAndPassword(email, password).await()
            val user = authResult.user
            if (user != null) {
                val authUser = AuthUser(user.uid, user.email, user.displayName, user.photoUrl?.toString())
                _currentUser.value = authUser
                Logger.i(tag, "Email Sign-In successful for user: ${authUser.email} (${authUser.uid})")
                Result.success(authUser)
            } else {
                val err = Exception("Email sign-in failed")
                Logger.e(tag, "Email Sign-In failed: user is null", err)
                Result.failure(err)
            }
        } catch (e: Exception) {
            Logger.e(tag, "Email Sign-In threw exception", e)
            Result.failure(e)
        }
    }

    actual suspend fun signUpWithEmail(
        email: String,
        password: String,
    ): Result<AuthUser> {
        Logger.i(tag, "Attempting Email Sign-Up for email: $email")
        return try {
            val auth =
                firebaseAuth ?: run {
                    val err = Exception("Firebase is not initialized.")
                    Logger.e(tag, "Email Sign-Up failed: Firebase not initialized", err)
                    return Result.failure(err)
                }
            val authResult = auth.createUserWithEmailAndPassword(email, password).await()
            val user = authResult.user
            if (user != null) {
                val authUser = AuthUser(user.uid, user.email, user.displayName, user.photoUrl?.toString())
                _currentUser.value = authUser
                Logger.i(tag, "Email Sign-Up successful for user: ${authUser.email} (${authUser.uid})")
                Result.success(authUser)
            } else {
                val err = Exception("Email sign-up failed")
                Logger.e(tag, "Email Sign-Up failed: user is null", err)
                Result.failure(err)
            }
        } catch (e: Exception) {
            Logger.e(tag, "Email Sign-Up threw exception", e)
            Result.failure(e)
        }
    }

    actual suspend fun signOut() {
        Logger.i(tag, "Signing out...")
        try {
            firebaseAuth?.signOut()
            _currentUser.value = null
            Logger.i(tag, "Sign-out successful")
        } catch (e: Exception) {
            Logger.e(tag, "Sign-out failed", e)
        }
    }

    actual suspend fun getIdToken(forceRefresh: Boolean): String? =
        try {
            firebaseAuth
                ?.currentUser
                ?.getIdToken(forceRefresh)
                ?.await()
                ?.token
        } catch (e: Exception) {
            Logger.e(tag, "Failed to get Firebase ID token", e)
            null
        }
}
