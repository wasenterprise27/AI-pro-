package com.example.data.auth

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.data.firebase.FirebaseManager
import com.example.data.local.AppDatabase
import com.example.data.local.UserProfileEntity
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class UserProfile(
    val uid: String,
    val name: String,
    val email: String,
    val photoUrl: String? = null,
    val authProvider: String = "Google",
    val creatorNiche: String = "Viral Content Creator",
    val planTier: String = "Pro",
    val aiCredits: Int = 100,
    val totalGenerations: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

sealed class AuthState {
    object Unauthenticated : AuthState()
    object Loading : AuthState()
    data class Authenticated(val user: UserProfile) : AuthState()
    data class Error(val message: String) : AuthState()
}

object AuthManager {
    private const val TAG = "AuthManager"
    private const val PREFS_NAME = "contentgen_auth_prefs"
    private const val KEY_USER_DATA = "key_user_data"
    private const val KEY_IS_LOGGED_IN = "key_is_logged_in"

    private var appContext: Context? = null
    private lateinit var prefs: SharedPreferences
    private var appDatabase: AppDatabase? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val firebaseAuth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private var authListenerAttached = false
    @Volatile
    private var explicitlySignedOut = false
    @Volatile
    private var interactiveSignInInProgress = false
    private var silentSignInJob: kotlinx.coroutines.Job? = null

    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val authStateListener = FirebaseAuth.AuthStateListener { auth ->
        val fbUser = auth.currentUser
        if (fbUser == null) {
            if (_currentUser.value != null || _authState.value is AuthState.Authenticated) {
                clearSessionStateOnly()
            }
        } else {
            val active = _currentUser.value
            if (active == null || active.uid != fbUser.uid) {
                scope.launch {
                    val hydrated = hydrateAndSyncUser(fbUser)
                    _currentUser.value = hydrated
                    _authState.value = AuthState.Authenticated(hydrated)
                }
            }
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        if (appDatabase == null) {
            appDatabase = AppDatabase.getDatabase(context.applicationContext)
        }
        if (!authListenerAttached) {
            try {
                firebaseAuth.addAuthStateListener(authStateListener)
                authListenerAttached = true
            } catch (e: Exception) {
                Log.w(TAG, "Unable to attach FirebaseAuth listener", e)
            }
        }
        syncWithCurrentFirebaseSession()
    }

    private fun syncWithCurrentFirebaseSession() {
        val fbUser = try {
            firebaseAuth.currentUser
        } catch (e: Exception) {
            Log.w(TAG, "FirebaseAuth unavailable during session check", e)
            null
        }

        if (fbUser == null) {
            // Mandatory Google Auth: never restore a non-Firebase or stale local session.
            clearSessionStateOnly()
            return
        }

        val cached = readCachedSessionIfMatching(fbUser.uid)
        val immediate = buildProfileFromFirebaseUser(
            fbUser = fbUser,
            existingProfile = cached
        )
        _currentUser.value = immediate
        _authState.value = AuthState.Authenticated(immediate)

        scope.launch {
            val hydrated = hydrateAndSyncUser(fbUser)
            _currentUser.value = hydrated
            _authState.value = AuthState.Authenticated(hydrated)
        }
    }

    private fun readCachedSessionIfMatching(expectedUid: String): UserProfile? {
        if (!::prefs.isInitialized) return null
        val isLoggedIn = prefs.getBoolean(KEY_IS_LOGGED_IN, false)
        val jsonStr = prefs.getString(KEY_USER_DATA, null)
        if (!isLoggedIn || jsonStr.isNullOrBlank()) return null

        return try {
            val json = JSONObject(jsonStr)
            val uid = json.optString("uid")
            if (uid != expectedUid) return null
            UserProfile(
                uid = uid,
                name = json.optString("name", "Google Creator"),
                email = json.optString("email", ""),
                photoUrl = if (json.has("photoUrl") && !json.isNull("photoUrl")) json.getString("photoUrl") else null,
                authProvider = "Google",
                creatorNiche = json.optString("creatorNiche", "Viral Content Creator"),
                planTier = json.optString("planTier", "Pro"),
                aiCredits = json.optInt("aiCredits", 100),
                totalGenerations = json.optInt("totalGenerations", 0),
                createdAt = json.optLong("createdAt", System.currentTimeMillis())
            )
        } catch (e: Exception) {
            Log.w(TAG, "Ignoring unreadable cached session", e)
            null
        }
    }

    private fun clearSessionStateOnly() {
        _currentUser.value = null
        if (_authState.value !is AuthState.Error) {
            _authState.value = AuthState.Unauthenticated
        }
        if (::prefs.isInitialized) {
            prefs.edit()
                .putBoolean(KEY_IS_LOGGED_IN, false)
                .remove(KEY_USER_DATA)
                .apply()
        }
    }

    /**
     * Optional silent sign-in on startup for returning users who already authorized this app.
     * Never runs immediately after an explicit sign-out and never throws UI errors if unavailable.
     */
    suspend fun attemptSilentGoogleSignIn(context: Context) {
        if (explicitlySignedOut || interactiveSignInInProgress) return
        val existingFbUser = try {
            firebaseAuth.currentUser
        } catch (_: Exception) {
            null
        }
        if (existingFbUser != null) return

        val clientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrNull().orEmpty()
        if (clientId.isBlank()) return

        val currentJob = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
        silentSignInJob = currentJob
        try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val credentialManager = CredentialManager.create(context)
            val result = withContext(Dispatchers.Main) {
                credentialManager.getCredential(request = request, context = context)
            }
            if (interactiveSignInInProgress || explicitlySignedOut) return

            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                if (googleCred.idToken.isNotBlank()) {
                    val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                    val authResult = firebaseAuth.signInWithCredential(firebaseCred).await()
                    val fbUser = authResult.user ?: return
                    val profile = hydrateAndSyncUser(
                        fbUser = fbUser,
                        overrideName = googleCred.displayName,
                        overrideEmail = googleCred.id,
                        overridePhotoUrl = googleCred.profilePictureUri?.toString()
                    )
                    _currentUser.value = profile
                    _authState.value = AuthState.Authenticated(profile)
                }
            }
        } catch (_: kotlinx.coroutines.CancellationException) {
            // Cancelled intentionally because interactive sign-in started.
        } catch (_: NoCredentialException) {
            // Normal state when no pre-authorized account is cached.
        } catch (_: GetCredentialCancellationException) {
            // User dismissed silent prompt.
        } catch (e: Exception) {
            Log.d(TAG, "Silent Google sign-in skipped: ${e.message}")
        } finally {
            if (silentSignInJob === currentJob) {
                silentSignInJob = null
            }
        }
    }

    /**
     * Interactive official Google Sign-In flow triggered by "Continue with Google".
     * Validates the Google ID Token with Firebase Authentication and creates/restores the user profile.
     */
    fun signInWithGoogle(
        activity: Activity,
        onSuccess: (UserProfile) -> Unit,
        onError: (String) -> Unit
    ) {
        explicitlySignedOut = false
        interactiveSignInInProgress = true
        silentSignInJob?.cancel()
        silentSignInJob = null
        _authState.value = AuthState.Loading

        scope.launch {
            try {
                val clientId = activity.getString(R.string.default_web_client_id)
                if (clientId.isBlank()) {
                    val msg = "Google Sign-In configuration is missing (default_web_client_id)."
                    _authState.value = AuthState.Error(msg)
                    withContext(Dispatchers.Main) { onError(msg) }
                    return@launch
                }

                val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInWithGoogleOption)
                    .build()

                val credentialManager = CredentialManager.create(activity)
                val result: GetCredentialResponse = withContext(Dispatchers.Main) {
                    credentialManager.getCredential(
                        request = request,
                        context = activity
                    )
                }

                val credential = result.credential
                if (credential !is CustomCredential ||
                    credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val msg = "Unsupported credential type returned by Google."
                    _authState.value = AuthState.Error(msg)
                    withContext(Dispatchers.Main) { onError(msg) }
                    return@launch
                }

                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val idToken = googleCred.idToken
                if (idToken.isBlank()) {
                    val msg = "Google authentication token was empty. Please try again."
                    _authState.value = AuthState.Error(msg)
                    withContext(Dispatchers.Main) { onError(msg) }
                    return@launch
                }

                val firebaseCred = GoogleAuthProvider.getCredential(idToken, null)
                val authResult = firebaseAuth.signInWithCredential(firebaseCred).await()
                val fbUser = authResult.user
                    ?: throw IllegalStateException("Firebase authentication completed without a valid user.")

                val profile = hydrateAndSyncUser(
                    fbUser = fbUser,
                    overrideName = googleCred.displayName,
                    overrideEmail = googleCred.id,
                    overridePhotoUrl = googleCred.profilePictureUri?.toString()
                )

                _currentUser.value = profile
                _authState.value = AuthState.Authenticated(profile)

                withContext(Dispatchers.Main) {
                    onSuccess(profile)
                }
            } catch (e: GetCredentialCancellationException) {
                val rawDetail = listOfNotNull(
                    e.errorMessage?.toString()?.trim()?.takeIf { it.isNotBlank() },
                    e.message?.trim()?.takeIf { it.isNotBlank() }
                ).distinct().joinToString(" | ")
                Log.w(TAG, "Google Sign-In flow cancelled or dismissed: type=${e.type}, detail=$rawDetail", e)
                val isConfigMismatch = rawDetail.contains("28444") ||
                    rawDetail.contains("16:") ||
                    rawDetail.contains("reauth", ignoreCase = true) ||
                    rawDetail.contains("developer", ignoreCase = true) ||
                    rawDetail.contains("sha", ignoreCase = true) ||
                    rawDetail.contains("matching credential", ignoreCase = true)
                val userMsg = if (isConfigMismatch) {
                    "Google Sign-In failed ($rawDetail). Verify your Google account on this device and ensure your Play App Signing & release SHA-1/SHA-256 certificates are registered in Firebase."
                } else {
                    "Sign-in cancelled. Tap Continue with Google when ready, or confirm your release/Play App Signing SHA-1 is registered in Firebase."
                }
                _authState.value = AuthState.Unauthenticated
                withContext(Dispatchers.Main) {
                    onError(userMsg)
                }
            } catch (e: NoCredentialException) {
                Log.w(TAG, "No Google accounts found on device", e)
                val msg = "No Google Account found on this device. Add a Google Account in Settings and try again."
                _authState.value = AuthState.Error(msg)
                withContext(Dispatchers.Main) { onError(msg) }
            } catch (e: GetCredentialException) {
                Log.e(TAG, "Credential Manager error during Google Sign-In: type=${e.type}, msg=${e.errorMessage}", e)
                val msg = "Google Sign-In failed: ${e.errorMessage ?: e.localizedMessage ?: "Please try again."}"
                _authState.value = AuthState.Error(msg)
                withContext(Dispatchers.Main) { onError(msg) }
            } catch (e: Exception) {
                Log.e(TAG, "Firebase Google authentication error", e)
                val msg = "Unable to verify Google account: ${e.localizedMessage ?: "Please check your connection and try again."}"
                _authState.value = AuthState.Error(msg)
                withContext(Dispatchers.Main) { onError(msg) }
            } finally {
                interactiveSignInInProgress = false
            }
        }
    }

    private suspend fun hydrateAndSyncUser(
        fbUser: FirebaseUser,
        overrideName: String? = null,
        overrideEmail: String? = null,
        overridePhotoUrl: String? = null
    ): UserProfile {
        val dao = appDatabase?.contentDao()
        val localEntity = runCatching { dao?.getUserProfile(fbUser.uid) }.getOrNull()
        val localProfile = localEntity?.toUserProfile()
        val cachedProfile = readCachedSessionIfMatching(fbUser.uid)
        val cloudProfile = runCatching { FirebaseManager.fetchUserProfile(fbUser.uid) }.getOrNull()

        val existing = cloudProfile ?: localProfile ?: cachedProfile
        val merged = buildProfileFromFirebaseUser(
            fbUser = fbUser,
            existingProfile = existing,
            overrideName = overrideName,
            overrideEmail = overrideEmail,
            overridePhotoUrl = overridePhotoUrl
        )

        persistProfileLocallyAndCloud(merged)
        return merged
    }

    internal fun buildProfileFromFirebaseUser(
        fbUser: FirebaseUser,
        existingProfile: UserProfile? = null,
        overrideName: String? = null,
        overrideEmail: String? = null,
        overridePhotoUrl: String? = null
    ): UserProfile {
        val resolvedName = overrideName?.takeIf { it.isNotBlank() }
            ?: fbUser.displayName?.takeIf { it.isNotBlank() }
            ?: existingProfile?.name?.takeIf { it.isNotBlank() }
            ?: fbUser.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
            ?: "AI Pro Creator"

        val resolvedEmail = fbUser.email?.takeIf { it.isNotBlank() }
            ?: overrideEmail?.takeIf { it.isNotBlank() }
            ?: existingProfile?.email
            ?: ""

        val resolvedPhoto = overridePhotoUrl?.takeIf { it.isNotBlank() }
            ?: fbUser.photoUrl?.toString()?.takeIf { it.isNotBlank() }
            ?: existingProfile?.photoUrl

        return UserProfile(
            uid = fbUser.uid,
            name = resolvedName,
            email = resolvedEmail,
            photoUrl = resolvedPhoto,
            authProvider = "Google",
            creatorNiche = existingProfile?.creatorNiche ?: "Viral Content Creator",
            planTier = existingProfile?.planTier ?: "Pro",
            aiCredits = existingProfile?.aiCredits ?: 100,
            totalGenerations = existingProfile?.totalGenerations ?: 0,
            createdAt = existingProfile?.createdAt ?: System.currentTimeMillis()
        )
    }

    private fun persistProfileLocallyAndCloud(user: UserProfile) {
        persistSessionPrefs(user)
        scope.launch {
            runCatching {
                appDatabase?.contentDao()?.upsertUserProfile(user.toEntity())
            }.onFailure {
                Log.w(TAG, "Unable to persist profile to Room", it)
            }
            FirebaseManager.syncUserProfile(user)
        }
    }

    private fun persistSessionPrefs(user: UserProfile) {
        if (!::prefs.isInitialized) return
        try {
            val json = JSONObject().apply {
                put("uid", user.uid)
                put("name", user.name)
                put("email", user.email)
                put("photoUrl", user.photoUrl)
                put("authProvider", user.authProvider)
                put("creatorNiche", user.creatorNiche)
                put("planTier", user.planTier)
                put("aiCredits", user.aiCredits)
                put("totalGenerations", user.totalGenerations)
                put("createdAt", user.createdAt)
            }
            prefs.edit()
                .putBoolean(KEY_IS_LOGGED_IN, true)
                .putString(KEY_USER_DATA, json.toString())
                .apply()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist user session", e)
        }
    }

    fun signOut(context: Context? = null, onComplete: (() -> Unit)? = null) {
        explicitlySignedOut = true
        scope.launch {
            withContext(NonCancellable) {
                try {
                    firebaseAuth.signOut()
                } catch (e: Exception) {
                    Log.w(TAG, "Firebase signOut notice", e)
                }

                val credContext = context ?: appContext
                if (credContext != null) {
                    try {
                        CredentialManager.create(credContext)
                            .clearCredentialState(ClearCredentialStateRequest())
                    } catch (e: Exception) {
                        Log.w(TAG, "CredentialManager clearCredentialState notice", e)
                    }
                }

                _currentUser.value = null
                _authState.value = AuthState.Unauthenticated
                if (::prefs.isInitialized) {
                    prefs.edit()
                        .putBoolean(KEY_IS_LOGGED_IN, false)
                        .remove(KEY_USER_DATA)
                        .apply()
                }
            }

            if (onComplete != null) {
                withContext(Dispatchers.Main) {
                    onComplete.invoke()
                }
            }
        }
    }

    fun updateProfile(name: String, niche: String, onSuccess: (UserProfile) -> Unit) {
        val current = _currentUser.value ?: return
        val updated = current.copy(
            name = name.trim().ifBlank { current.name },
            creatorNiche = niche.trim().ifBlank { current.creatorNiche }
        )
        _currentUser.value = updated
        _authState.value = AuthState.Authenticated(updated)
        persistProfileLocallyAndCloud(updated)
        scope.launch(Dispatchers.Main) {
            onSuccess(updated)
        }
    }

    fun addCredits(amount: Int) {
        val current = _currentUser.value ?: return
        val updated = current.copy(aiCredits = (current.aiCredits + amount).coerceAtLeast(0))
        _currentUser.value = updated
        _authState.value = AuthState.Authenticated(updated)
        persistProfileLocallyAndCloud(updated)
    }

    fun updatePlanTier(tier: String) {
        val current = _currentUser.value ?: return
        val updated = current.copy(planTier = tier)
        _currentUser.value = updated
        _authState.value = AuthState.Authenticated(updated)
        persistProfileLocallyAndCloud(updated)
    }

    fun recordGeneration() {
        val current = _currentUser.value ?: return
        val newCredits = (current.aiCredits - 1).coerceAtLeast(0)
        val updated = current.copy(
            aiCredits = newCredits,
            totalGenerations = current.totalGenerations + 1
        )
        _currentUser.value = updated
        _authState.value = AuthState.Authenticated(updated)
        persistProfileLocallyAndCloud(updated)
    }

    private fun UserProfile.toEntity(): UserProfileEntity = UserProfileEntity(
        uid = uid,
        name = name,
        email = email,
        photoUrl = photoUrl,
        authProvider = authProvider,
        creatorNiche = creatorNiche,
        planTier = planTier,
        aiCredits = aiCredits,
        totalGenerations = totalGenerations,
        createdAt = createdAt,
        updatedAt = System.currentTimeMillis()
    )

    private fun UserProfileEntity.toUserProfile(): UserProfile = UserProfile(
        uid = uid,
        name = name,
        email = email,
        photoUrl = photoUrl,
        authProvider = authProvider,
        creatorNiche = creatorNiche,
        planTier = planTier,
        aiCredits = aiCredits,
        totalGenerations = totalGenerations,
        createdAt = createdAt
    )
}
