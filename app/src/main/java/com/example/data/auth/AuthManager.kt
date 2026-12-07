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
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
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
    val isEmailVerified: Boolean = false,
    val isGuest: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

sealed class AuthState {
    object Unauthenticated : AuthState()
    object Loading : AuthState()
    data class Authenticated(val user: UserProfile) : AuthState()
    data class Error(val message: String) : AuthState()
}

internal data class FirebaseUserSnapshot(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?,
    val isAnonymous: Boolean,
    val isEmailVerified: Boolean,
    val providerIds: List<String>
)

internal interface AuthBackend {
    fun currentUser(): FirebaseUserSnapshot?
    fun addAuthStateListener(onChanged: (FirebaseUserSnapshot?) -> Unit)
    suspend fun signUpWithEmail(fullName: String, email: String, password: String): Pair<FirebaseUserSnapshot, Boolean>
    suspend fun signInWithEmail(email: String, password: String): FirebaseUserSnapshot
    suspend fun sendPasswordResetEmail(email: String)
    suspend fun resendEmailVerification(): Boolean
    suspend fun reloadEmailVerification(): Boolean
    suspend fun signInAnonymously(): FirebaseUserSnapshot
    suspend fun linkEmailToGuest(fullName: String, email: String, password: String): Pair<FirebaseUserSnapshot, Boolean>
    suspend fun signInWithGoogleToken(idToken: String): FirebaseUserSnapshot
    suspend fun linkGoogleTokenToGuest(idToken: String): FirebaseUserSnapshot
    suspend fun signOut()
    suspend fun fetchCloudProfile(uid: String): UserProfile?
    fun syncCloudProfile(profile: UserProfile)
}

private fun FirebaseUser.toSnapshot(): FirebaseUserSnapshot = FirebaseUserSnapshot(
    uid = uid,
    displayName = displayName,
    email = email,
    photoUrl = photoUrl?.toString(),
    isAnonymous = isAnonymous,
    isEmailVerified = isEmailVerified,
    providerIds = providerData.mapNotNull { it.providerId }
)

private class FirebaseAuthBackend : AuthBackend {
    private val firebaseAuth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private var listenerAttached = false

    override fun currentUser(): FirebaseUserSnapshot? = runCatching {
        firebaseAuth.currentUser?.toSnapshot()
    }.getOrNull()

    override fun addAuthStateListener(onChanged: (FirebaseUserSnapshot?) -> Unit) {
        if (listenerAttached) return
        runCatching {
            firebaseAuth.addAuthStateListener { auth ->
                onChanged(auth.currentUser?.toSnapshot())
            }
            listenerAttached = true
        }
    }

    override suspend fun signUpWithEmail(
        fullName: String,
        email: String,
        password: String
    ): Pair<FirebaseUserSnapshot, Boolean> {
        val result = firebaseAuth.createUserWithEmailAndPassword(email, password).await()
        val fbUser = result.user
            ?: throw IllegalStateException("Firebase registration completed without a user.")
        runCatching {
            val profileUpdates = UserProfileChangeRequest.Builder()
                .setDisplayName(fullName)
                .build()
            fbUser.updateProfile(profileUpdates).await()
        }
        val verificationSent = runCatching {
            fbUser.sendEmailVerification().await()
            true
        }.getOrDefault(false)
        runCatching { fbUser.reload().await() }
        return (firebaseAuth.currentUser ?: fbUser).toSnapshot() to verificationSent
    }

    override suspend fun signInWithEmail(email: String, password: String): FirebaseUserSnapshot {
        val result = firebaseAuth.signInWithEmailAndPassword(email, password).await()
        val fbUser = result.user
            ?: throw IllegalStateException("Firebase sign-in completed without a user.")
        runCatching { fbUser.reload().await() }
        return (firebaseAuth.currentUser ?: fbUser).toSnapshot()
    }

    override suspend fun sendPasswordResetEmail(email: String) {
        firebaseAuth.sendPasswordResetEmail(email).await()
    }

    override suspend fun resendEmailVerification(): Boolean {
        val fbUser = firebaseAuth.currentUser
            ?: throw IllegalStateException("No signed-in user found.")
        fbUser.reload().await()
        if (fbUser.isEmailVerified) return false
        fbUser.sendEmailVerification().await()
        return true
    }

    override suspend fun reloadEmailVerification(): Boolean {
        val fbUser = firebaseAuth.currentUser
            ?: throw IllegalStateException("No signed-in user found.")
        fbUser.reload().await()
        return (firebaseAuth.currentUser ?: fbUser).isEmailVerified
    }

    override suspend fun signInAnonymously(): FirebaseUserSnapshot {
        val result = firebaseAuth.signInAnonymously().await()
        val fbUser = result.user
            ?: throw IllegalStateException("Guest session could not be created.")
        return fbUser.toSnapshot()
    }

    override suspend fun linkEmailToGuest(
        fullName: String,
        email: String,
        password: String
    ): Pair<FirebaseUserSnapshot, Boolean> {
        val fbUser = firebaseAuth.currentUser
            ?: throw IllegalStateException("No active guest session found.")
        val credential = EmailAuthProvider.getCredential(email, password)
        val result = fbUser.linkWithCredential(credential).await()
        val linkedUser = result.user ?: fbUser
        runCatching {
            val updates = UserProfileChangeRequest.Builder()
                .setDisplayName(fullName)
                .build()
            linkedUser.updateProfile(updates).await()
        }
        val verificationSent = runCatching {
            linkedUser.sendEmailVerification().await()
            true
        }.getOrDefault(false)
        runCatching { linkedUser.reload().await() }
        return (firebaseAuth.currentUser ?: linkedUser).toSnapshot() to verificationSent
    }

    override suspend fun signInWithGoogleToken(idToken: String): FirebaseUserSnapshot {
        val firebaseCred = GoogleAuthProvider.getCredential(idToken, null)
        val result = firebaseAuth.signInWithCredential(firebaseCred).await()
        val fbUser = result.user
            ?: throw IllegalStateException("Firebase authentication completed without a valid user.")
        return fbUser.toSnapshot()
    }

    override suspend fun linkGoogleTokenToGuest(idToken: String): FirebaseUserSnapshot {
        val fbUser = firebaseAuth.currentUser
            ?: throw IllegalStateException("No active guest session found.")
        val firebaseCred = GoogleAuthProvider.getCredential(idToken, null)
        val result = fbUser.linkWithCredential(firebaseCred).await()
        val linkedUser = result.user ?: fbUser
        runCatching { linkedUser.reload().await() }
        return (firebaseAuth.currentUser ?: linkedUser).toSnapshot()
    }

    override suspend fun signOut() {
        firebaseAuth.signOut()
    }

    override suspend fun fetchCloudProfile(uid: String): UserProfile? =
        FirebaseManager.fetchUserProfile(uid)

    override fun syncCloudProfile(profile: UserProfile) {
        FirebaseManager.syncUserProfile(profile)
    }
}

object AuthManager {
    private const val TAG = "AuthManager"
    private const val PREFS_NAME = "contentgen_auth_prefs"
    private const val KEY_USER_DATA = "key_user_data"
    private const val KEY_IS_LOGGED_IN = "key_is_logged_in"
    private const val GUEST_INITIAL_CREDITS = 10
    private const val PERMANENT_INITIAL_CREDITS = 100

    private var appContext: Context? = null
    private lateinit var prefs: SharedPreferences
    private var appDatabase: AppDatabase? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var backend: AuthBackend = FirebaseAuthBackend()

    @Volatile
    private var explicitlySignedOut = false

    @Volatile
    private var interactiveSignInInProgress = false
    private var silentSignInJob: Job? = null

    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private fun logWarn(msg: String, tr: Throwable? = null) {
        runCatching { if (tr != null) Log.w(TAG, msg, tr) else Log.w(TAG, msg) }
    }

    private fun logError(msg: String, tr: Throwable? = null) {
        runCatching { if (tr != null) Log.e(TAG, msg, tr) else Log.e(TAG, msg) }
    }

    private fun logDebug(msg: String) {
        runCatching { Log.d(TAG, msg) }
    }

    private suspend fun onUiThread(block: () -> Unit) {
        try {
            withContext(Dispatchers.Main.immediate) { block() }
        } catch (_: Throwable) {
            block()
        }
    }

    internal fun setBackendForTesting(testBackend: AuthBackend) {
        backend = testBackend
        explicitlySignedOut = false
        interactiveSignInInProgress = false
        _currentUser.value = null
        _authState.value = AuthState.Unauthenticated
        testBackend.addAuthStateListener { snapshot ->
            handleAuthStateChanged(snapshot)
        }
    }

    internal fun resetForTesting() {
        backend = FirebaseAuthBackend()
        explicitlySignedOut = false
        interactiveSignInInProgress = false
        silentSignInJob?.cancel()
        silentSignInJob = null
        _currentUser.value = null
        _authState.value = AuthState.Unauthenticated
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        if (appDatabase == null) {
            appDatabase = AppDatabase.getDatabase(context.applicationContext)
        }
        backend.addAuthStateListener { snapshot ->
            handleAuthStateChanged(snapshot)
        }
        syncWithCurrentFirebaseSession()
    }

    private fun handleAuthStateChanged(snapshot: FirebaseUserSnapshot?) {
        if (interactiveSignInInProgress) return
        if (snapshot == null) {
            if (_currentUser.value != null || _authState.value is AuthState.Authenticated) {
                clearSessionStateOnly()
            }
        } else {
            val active = _currentUser.value
            val providerChanged = active != null && (
                active.isGuest != snapshot.isAnonymous ||
                    active.isEmailVerified != snapshot.isEmailVerified
                )
            if (active == null || active.uid != snapshot.uid || providerChanged) {
                scope.launch {
                    val hydrated = hydrateAndSyncUser(snapshot)
                    if (!interactiveSignInInProgress) {
                        _currentUser.value = hydrated
                        _authState.value = AuthState.Authenticated(hydrated)
                    }
                }
            }
        }
    }

    internal fun syncWithCurrentFirebaseSession() {
        val fbUser = backend.currentUser()
        if (fbUser == null) {
            clearSessionStateOnly()
            return
        }

        val cached = readCachedSessionIfMatching(fbUser.uid)
        val immediate = buildProfileFromSnapshot(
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
            val provider = json.optString("authProvider", "Google")
            val isGuest = json.optBoolean("isGuest", provider.equals("Guest", ignoreCase = true))
            UserProfile(
                uid = uid,
                name = json.optString("name", if (isGuest) "Guest Creator" else "AI Pro Creator"),
                email = json.optString("email", ""),
                photoUrl = if (json.has("photoUrl") && !json.isNull("photoUrl")) json.getString("photoUrl") else null,
                authProvider = provider,
                creatorNiche = json.optString("creatorNiche", "Viral Content Creator"),
                planTier = json.optString("planTier", if (isGuest) "Free" else "Pro"),
                aiCredits = json.optInt("aiCredits", if (isGuest) GUEST_INITIAL_CREDITS else PERMANENT_INITIAL_CREDITS),
                totalGenerations = json.optInt("totalGenerations", 0),
                isEmailVerified = json.optBoolean("isEmailVerified", provider == "Google"),
                isGuest = isGuest,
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

    fun clearAuthError() {
        if (_authState.value is AuthState.Error) {
            _authState.value = _currentUser.value?.let { AuthState.Authenticated(it) }
                ?: AuthState.Unauthenticated
        }
    }

    // -------------------------------------------------------------------------
    // EMAIL & PASSWORD AUTHENTICATION (SIGN UP, LOGIN, RESET, VERIFICATION)
    // -------------------------------------------------------------------------

    fun signUpWithEmail(
        fullName: String,
        email: String,
        password: String,
        confirmPassword: String,
        onSuccess: (UserProfile, String) -> Unit,
        onError: (String) -> Unit
    ) {
        val nameErr = AuthValidation.validateFullName(fullName)
        val emailErr = AuthValidation.validateEmail(email)
        val passErr = AuthValidation.validatePassword(password)
        val confirmErr = AuthValidation.validateConfirmPassword(password, confirmPassword)
        val validationError = nameErr ?: emailErr ?: passErr ?: confirmErr
        if (validationError != null) {
            _authState.value = AuthState.Error(validationError)
            onError(validationError)
            return
        }

        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim()

        explicitlySignedOut = false
        interactiveSignInInProgress = true
        silentSignInJob?.cancel()
        silentSignInJob = null
        _authState.value = AuthState.Loading

        scope.launch {
            try {
                val (snapshot, verificationSent) = backend.signUpWithEmail(trimmedName, trimmedEmail, password)
                val profile = hydrateAndSyncUser(
                    fbUser = snapshot,
                    overrideName = trimmedName,
                    overrideEmail = trimmedEmail,
                    forceProvider = "Email"
                )
                _currentUser.value = profile
                _authState.value = AuthState.Authenticated(profile)

                val infoMsg = if (verificationSent) {
                    "Account created! A verification email was sent to $trimmedEmail."
                } else {
                    "Account created! Check Settings or Dashboard to resend your verification email."
                }
                onUiThread {
                    onSuccess(profile, infoMsg)
                }
            } catch (e: Exception) {
                val msg = AuthValidation.mapFirebaseAuthError(e, "Unable to create account. Please try again.")
                logWarn("Email sign-up failed: ${e.message}", e)
                _authState.value = AuthState.Error(msg)
                onUiThread { onError(msg) }
            } finally {
                interactiveSignInInProgress = false
            }
        }
    }

    fun signInWithEmail(
        email: String,
        password: String,
        onSuccess: (UserProfile) -> Unit,
        onError: (String) -> Unit
    ) {
        val emailErr = AuthValidation.validateEmail(email)
        val passErr = AuthValidation.validateLoginPassword(password)
        val validationError = emailErr ?: passErr
        if (validationError != null) {
            _authState.value = AuthState.Error(validationError)
            onError(validationError)
            return
        }

        val trimmedEmail = email.trim()

        explicitlySignedOut = false
        interactiveSignInInProgress = true
        silentSignInJob?.cancel()
        silentSignInJob = null
        _authState.value = AuthState.Loading

        scope.launch {
            try {
                val snapshot = backend.signInWithEmail(trimmedEmail, password)
                val profile = hydrateAndSyncUser(
                    fbUser = snapshot,
                    overrideEmail = trimmedEmail,
                    forceProvider = "Email"
                )
                _currentUser.value = profile
                _authState.value = AuthState.Authenticated(profile)

                onUiThread {
                    onSuccess(profile)
                }
            } catch (e: Exception) {
                val msg = AuthValidation.mapFirebaseAuthError(e, "Incorrect email or password.")
                logWarn("Email sign-in failed: ${e.message}", e)
                _authState.value = AuthState.Error(msg)
                onUiThread { onError(msg) }
            } finally {
                interactiveSignInInProgress = false
            }
        }
    }

    fun sendPasswordResetEmail(
        email: String,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val emailErr = AuthValidation.validateEmail(email)
        if (emailErr != null) {
            _authState.value = AuthState.Error(emailErr)
            onError(emailErr)
            return
        }

        val trimmedEmail = email.trim()
        _authState.value = AuthState.Loading

        scope.launch {
            try {
                backend.sendPasswordResetEmail(trimmedEmail)
                _authState.value = _currentUser.value?.let { AuthState.Authenticated(it) }
                    ?: AuthState.Unauthenticated
                onUiThread {
                    onSuccess("Password reset link sent to $trimmedEmail. Check your inbox and spam folder.")
                }
            } catch (e: Exception) {
                val msg = AuthValidation.mapFirebaseAuthError(e, "Could not send password reset email.")
                logWarn("Password reset failed: ${e.message}", e)
                _authState.value = AuthState.Error(msg)
                onUiThread { onError(msg) }
            }
        }
    }

    fun resendEmailVerification(
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        scope.launch {
            try {
                val sent = backend.resendEmailVerification()
                if (sent) {
                    onUiThread {
                        onSuccess("Verification email sent! Open the link in your inbox, then tap Refresh Status.")
                    }
                } else {
                    refreshVerifiedUserState(true)
                    onUiThread {
                        onSuccess("Your email address is already verified!")
                    }
                }
            } catch (e: Exception) {
                val msg = AuthValidation.mapFirebaseAuthError(e, "Unable to send verification email right now.")
                logWarn("Resend verification failed: ${e.message}", e)
                onUiThread { onError(msg) }
            }
        }
    }

    fun refreshEmailVerificationStatus(
        onResult: (Boolean, String) -> Unit
    ) {
        scope.launch {
            try {
                val verified = backend.reloadEmailVerification()
                refreshVerifiedUserState(verified)
                val msg = if (verified) {
                    "Email verified! Full creator features are unlocked."
                } else {
                    "Still awaiting verification. Please open the link in your email inbox."
                }
                onUiThread {
                    onResult(verified, msg)
                }
            } catch (e: Exception) {
                val msg = AuthValidation.mapFirebaseAuthError(e, "Unable to refresh verification status.")
                onUiThread {
                    onResult(false, msg)
                }
            }
        }
    }

    private fun refreshVerifiedUserState(verified: Boolean) {
        val current = _currentUser.value ?: return
        if (current.isEmailVerified != verified) {
            val updated = current.copy(isEmailVerified = verified)
            _currentUser.value = updated
            _authState.value = AuthState.Authenticated(updated)
            persistProfileLocallyAndCloud(updated)
        }
    }

    // -------------------------------------------------------------------------
    // GUEST ACCESS (FIREBASE ANONYMOUS AUTH) & UPGRADE WITHOUT DATA LOSS
    // -------------------------------------------------------------------------

    fun signInAsGuest(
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
                val snapshot = backend.signInAnonymously()
                val profile = hydrateAndSyncUser(
                    fbUser = snapshot,
                    overrideName = "Guest Creator",
                    forceProvider = "Guest"
                )
                _currentUser.value = profile
                _authState.value = AuthState.Authenticated(profile)

                onUiThread {
                    onSuccess(profile)
                }
            } catch (e: Exception) {
                val msg = AuthValidation.mapFirebaseAuthError(e, "Unable to start guest session. Please try again.")
                logWarn("Guest sign-in failed: ${e.message}", e)
                _authState.value = AuthState.Error(msg)
                onUiThread { onError(msg) }
            } finally {
                interactiveSignInInProgress = false
            }
        }
    }

    fun upgradeGuestWithEmail(
        fullName: String,
        email: String,
        password: String,
        confirmPassword: String,
        onSuccess: (UserProfile, String) -> Unit,
        onError: (String) -> Unit
    ) {
        val current = _currentUser.value
        if (current == null || !current.isGuest) {
            onError("Only active guest accounts can be upgraded here.")
            return
        }

        val nameErr = AuthValidation.validateFullName(fullName)
        val emailErr = AuthValidation.validateEmail(email)
        val passErr = AuthValidation.validatePassword(password)
        val confirmErr = AuthValidation.validateConfirmPassword(password, confirmPassword)
        val validationError = nameErr ?: emailErr ?: passErr ?: confirmErr
        if (validationError != null) {
            onError(validationError)
            return
        }

        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim()

        scope.launch {
            try {
                val (snapshot, verificationSent) = backend.linkEmailToGuest(trimmedName, trimmedEmail, password)
                val upgraded = current.copy(
                    uid = snapshot.uid,
                    name = trimmedName,
                    email = trimmedEmail,
                    authProvider = "Email",
                    planTier = if (current.planTier.equals("Free", ignoreCase = true) ||
                        current.planTier.equals("Guest", ignoreCase = true)
                    ) "Pro" else current.planTier,
                    aiCredits = maxOf(current.aiCredits, PERMANENT_INITIAL_CREDITS),
                    isEmailVerified = snapshot.isEmailVerified,
                    isGuest = false
                )
                _currentUser.value = upgraded
                _authState.value = AuthState.Authenticated(upgraded)
                persistProfileLocallyAndCloud(upgraded)
                syncExistingLocalDataToCloud(upgraded.uid)

                val infoMsg = if (verificationSent) {
                    "Guest account upgraded! Your projects & credits are preserved. Verification email sent to $trimmedEmail."
                } else {
                    "Guest account upgraded! Your projects & credits are preserved."
                }
                withContext(Dispatchers.Main.immediate) {
                    onSuccess(upgraded, infoMsg)
                }
            } catch (e: Exception) {
                val msg = AuthValidation.mapFirebaseAuthError(e, "Unable to upgrade guest account.")
                Log.w(TAG, "Guest Email upgrade failed: ${e.message}", e)
                withContext(Dispatchers.Main.immediate) { onError(msg) }
            }
        }
    }

    fun upgradeGuestWithGoogle(
        activity: Activity,
        onSuccess: (UserProfile) -> Unit,
        onError: (String) -> Unit
    ) {
        val current = _currentUser.value
        if (current == null || !current.isGuest) {
            onError("Only active guest accounts can be upgraded here.")
            return
        }

        scope.launch {
            try {
                val clientId = activity.getString(R.string.default_web_client_id)
                if (clientId.isBlank()) {
                    withContext(Dispatchers.Main.immediate) {
                        onError("Google Sign-In configuration is missing (default_web_client_id).")
                    }
                    return@launch
                }

                val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId)
                    .build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInWithGoogleOption)
                    .build()

                val credentialManager = CredentialManager.create(activity)
                val result: GetCredentialResponse = withContext(Dispatchers.Main) {
                    credentialManager.getCredential(request = request, context = activity)
                }

                val credential = result.credential
                if (credential !is CustomCredential ||
                    credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    withContext(Dispatchers.Main.immediate) {
                        onError("Unsupported credential type returned by Google.")
                    }
                    return@launch
                }

                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                if (googleCred.idToken.isBlank()) {
                    withContext(Dispatchers.Main.immediate) {
                        onError("Google authentication token was empty. Please try again.")
                    }
                    return@launch
                }

                val snapshot = backend.linkGoogleTokenToGuest(googleCred.idToken)
                val upgraded = current.copy(
                    uid = snapshot.uid,
                    name = googleCred.displayName?.takeIf { it.isNotBlank() }
                        ?: snapshot.displayName?.takeIf { it.isNotBlank() }
                        ?: current.name,
                    email = googleCred.id.takeIf { it.isNotBlank() }
                        ?: snapshot.email.orEmpty(),
                    photoUrl = googleCred.profilePictureUri?.toString()
                        ?: snapshot.photoUrl,
                    authProvider = "Google",
                    planTier = if (current.planTier.equals("Free", ignoreCase = true) ||
                        current.planTier.equals("Guest", ignoreCase = true)
                    ) "Pro" else current.planTier,
                    aiCredits = maxOf(current.aiCredits, PERMANENT_INITIAL_CREDITS),
                    isEmailVerified = true,
                    isGuest = false
                )

                _currentUser.value = upgraded
                _authState.value = AuthState.Authenticated(upgraded)
                persistProfileLocallyAndCloud(upgraded)
                syncExistingLocalDataToCloud(upgraded.uid)

                withContext(Dispatchers.Main.immediate) {
                    onSuccess(upgraded)
                }
            } catch (e: GetCredentialCancellationException) {
                withContext(Dispatchers.Main.immediate) {
                    onError("Google account linking cancelled.")
                }
            } catch (e: NoCredentialException) {
                withContext(Dispatchers.Main.immediate) {
                    onError("No Google Account found on this device. Add one in Settings or upgrade with Email & Password.")
                }
            } catch (e: Exception) {
                val msg = AuthValidation.mapFirebaseAuthError(e, "Unable to link Google account to guest session.")
                Log.w(TAG, "Guest Google upgrade failed: ${e.message}", e)
                withContext(Dispatchers.Main.immediate) { onError(msg) }
            }
        }
    }

    internal suspend fun upgradeGuestForTesting(
        fullName: String,
        email: String,
        password: String,
        confirmPassword: String
    ): Result<UserProfile> {
        val current = _currentUser.value
            ?: return Result.failure(IllegalStateException("No active guest session"))
        if (!current.isGuest) {
            return Result.failure(IllegalStateException("Current user is not a guest"))
        }
        val err = AuthValidation.validateFullName(fullName)
            ?: AuthValidation.validateEmail(email)
            ?: AuthValidation.validatePassword(password)
            ?: AuthValidation.validateConfirmPassword(password, confirmPassword)
        if (err != null) return Result.failure(IllegalArgumentException(err))

        interactiveSignInInProgress = true
        return try {
            val (snapshot, _) = backend.linkEmailToGuest(fullName.trim(), email.trim(), password)
            val upgraded = current.copy(
                uid = snapshot.uid,
                name = fullName.trim(),
                email = email.trim(),
                authProvider = "Email",
                planTier = "Pro",
                aiCredits = maxOf(current.aiCredits, PERMANENT_INITIAL_CREDITS),
                isEmailVerified = snapshot.isEmailVerified,
                isGuest = false
            )
            _currentUser.value = upgraded
            _authState.value = AuthState.Authenticated(upgraded)
            persistProfileLocallyAndCloud(upgraded)
            Result.success(upgraded)
        } finally {
            interactiveSignInInProgress = false
        }
    }

    private fun syncExistingLocalDataToCloud(uid: String) {
        val dao = appDatabase?.contentDao() ?: return
        scope.launch {
            runCatching {
                dao.getAllSavedContent().firstOrNull().orEmpty().forEach { content ->
                    FirebaseManager.syncContentToCloud(content, uid)
                }
                dao.getAllScheduledPosts().firstOrNull().orEmpty().forEach { post ->
                    FirebaseManager.syncScheduledPostToCloud(post, uid)
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // GOOGLE SIGN-IN (COMPLETELY INDEPENDENT)
    // -------------------------------------------------------------------------

    suspend fun attemptSilentGoogleSignIn(context: Context) {
        if (explicitlySignedOut || interactiveSignInInProgress) return
        if (backend.currentUser() != null) return

        val clientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrNull().orEmpty()
        if (clientId.isBlank()) return

        val currentJob = kotlin.coroutines.coroutineContext[Job]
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
                    val snapshot = backend.signInWithGoogleToken(googleCred.idToken)
                    val profile = hydrateAndSyncUser(
                        fbUser = snapshot,
                        overrideName = googleCred.displayName,
                        overrideEmail = googleCred.id,
                        overridePhotoUrl = googleCred.profilePictureUri?.toString(),
                        forceProvider = "Google"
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

                val snapshot = backend.signInWithGoogleToken(idToken)
                val profile = hydrateAndSyncUser(
                    fbUser = snapshot,
                    overrideName = googleCred.displayName,
                    overrideEmail = googleCred.id,
                    overridePhotoUrl = googleCred.profilePictureUri?.toString(),
                    forceProvider = "Google"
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
                    rawDetail.contains("[16]") ||
                    rawDetail.contains("reauth", ignoreCase = true) ||
                    rawDetail.contains("developer", ignoreCase = true) ||
                    rawDetail.contains("sha", ignoreCase = true) ||
                    rawDetail.contains("matching credential", ignoreCase = true)
                if (isConfigMismatch) {
                    runCatching {
                        CredentialManager.create(activity)
                            .clearCredentialState(ClearCredentialStateRequest())
                    }
                }
                val userMsg = if (isConfigMismatch) {
                    "Google Sign-In failed ($rawDetail). You can still use Email & Password or Guest mode while verifying Play App Signing SHA-1 in Firebase."
                } else {
                    "Google Sign-In cancelled. You can try again or continue with Email & Password or Guest."
                }
                _authState.value = AuthState.Unauthenticated
                withContext(Dispatchers.Main) {
                    onError(userMsg)
                }
            } catch (e: NoCredentialException) {
                Log.w(TAG, "No Google accounts found on device", e)
                val msg = "No Google Account found on this device. Add one in Settings, or sign in with Email & Password or Guest."
                _authState.value = AuthState.Error(msg)
                withContext(Dispatchers.Main) { onError(msg) }
            } catch (e: GetCredentialException) {
                val rawDetail = listOfNotNull(
                    e.errorMessage?.toString()?.trim()?.takeIf { it.isNotBlank() },
                    e.message?.trim()?.takeIf { it.isNotBlank() }
                ).distinct().joinToString(" | ")
                Log.e(TAG, "Credential Manager error during Google Sign-In: type=${e.type}, msg=$rawDetail", e)
                val isConfigMismatch = rawDetail.contains("28444") ||
                    rawDetail.contains("16:") ||
                    rawDetail.contains("[16]") ||
                    rawDetail.contains("reauth", ignoreCase = true) ||
                    rawDetail.contains("developer", ignoreCase = true) ||
                    rawDetail.contains("sha", ignoreCase = true) ||
                    rawDetail.contains("matching credential", ignoreCase = true)
                if (isConfigMismatch) {
                    runCatching {
                        CredentialManager.create(activity)
                            .clearCredentialState(ClearCredentialStateRequest())
                    }
                }
                val msg = if (isConfigMismatch) {
                    "Google Sign-In failed ($rawDetail). You can still sign in with Email & Password or Guest while updating Firebase SHA-1."
                } else {
                    "Google Sign-In failed: ${rawDetail.ifBlank { e.localizedMessage ?: "Please try again." }}"
                }
                _authState.value = AuthState.Error(msg)
                withContext(Dispatchers.Main) { onError(msg) }
            } catch (e: Exception) {
                Log.e(TAG, "Firebase Google authentication error", e)
                val msg = "Unable to verify Google account: ${e.localizedMessage ?: "You can continue with Email & Password or try again."}"
                _authState.value = AuthState.Error(msg)
                withContext(Dispatchers.Main) { onError(msg) }
            } finally {
                interactiveSignInInProgress = false
            }
        }
    }

    // -------------------------------------------------------------------------
    // PROFILE HYDRATION, SESSION PERSISTENCE & SIGN OUT
    // -------------------------------------------------------------------------

    private suspend fun hydrateAndSyncUser(
        fbUser: FirebaseUserSnapshot,
        overrideName: String? = null,
        overrideEmail: String? = null,
        overridePhotoUrl: String? = null,
        forceProvider: String? = null
    ): UserProfile {
        val dao = appDatabase?.contentDao()
        val localEntity = runCatching { dao?.getUserProfile(fbUser.uid) }.getOrNull()
        val localProfile = localEntity?.toUserProfile()
        val cachedProfile = readCachedSessionIfMatching(fbUser.uid)
        val inMemoryProfile = _currentUser.value?.takeIf { it.uid == fbUser.uid }
        val cloudProfile = if (fbUser.isAnonymous) null else runCatching {
            backend.fetchCloudProfile(fbUser.uid)
        }.getOrNull()

        val existing = cloudProfile ?: localProfile ?: cachedProfile ?: inMemoryProfile
        val merged = buildProfileFromSnapshot(
            fbUser = fbUser,
            existingProfile = existing,
            overrideName = overrideName,
            overrideEmail = overrideEmail,
            overridePhotoUrl = overridePhotoUrl,
            forceProvider = forceProvider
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
    ): UserProfile = buildProfileFromSnapshot(
        fbUser = fbUser.toSnapshot(),
        existingProfile = existingProfile,
        overrideName = overrideName,
        overrideEmail = overrideEmail,
        overridePhotoUrl = overridePhotoUrl
    )

    internal fun buildProfileFromSnapshot(
        fbUser: FirebaseUserSnapshot,
        existingProfile: UserProfile? = null,
        overrideName: String? = null,
        overrideEmail: String? = null,
        overridePhotoUrl: String? = null,
        forceProvider: String? = null
    ): UserProfile {
        val resolvedGuest = fbUser.isAnonymous
        val resolvedProvider = when {
            resolvedGuest -> "Guest"
            forceProvider != null -> forceProvider
            fbUser.providerIds.contains("google.com") -> "Google"
            fbUser.providerIds.contains("password") -> "Email"
            existingProfile?.authProvider?.isNotBlank() == true &&
                !existingProfile.authProvider.equals("Guest", ignoreCase = true) -> existingProfile.authProvider
            else -> "Email"
        }

        val resolvedName = overrideName?.takeIf { it.isNotBlank() }
            ?: fbUser.displayName?.takeIf { it.isNotBlank() }
            ?: existingProfile?.name?.takeIf { it.isNotBlank() }
            ?: fbUser.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
            ?: if (resolvedGuest) "Guest Creator" else "AI Pro Creator"

        val resolvedEmail = if (resolvedGuest) {
            ""
        } else {
            fbUser.email?.takeIf { it.isNotBlank() }
                ?: overrideEmail?.takeIf { it.isNotBlank() }
                ?: existingProfile?.email
                ?: ""
        }

        val resolvedPhoto = if (resolvedGuest) {
            null
        } else {
            overridePhotoUrl?.takeIf { it.isNotBlank() }
                ?: fbUser.photoUrl?.takeIf { it.isNotBlank() }
                ?: existingProfile?.photoUrl
        }

        val defaultCredits = if (resolvedGuest) GUEST_INITIAL_CREDITS else PERMANENT_INITIAL_CREDITS
        val defaultTier = if (resolvedGuest) "Free" else "Pro"

        return UserProfile(
            uid = fbUser.uid,
            name = resolvedName,
            email = resolvedEmail,
            photoUrl = resolvedPhoto,
            authProvider = resolvedProvider,
            creatorNiche = existingProfile?.creatorNiche ?: "Viral Content Creator",
            planTier = existingProfile?.planTier ?: defaultTier,
            aiCredits = existingProfile?.aiCredits ?: defaultCredits,
            totalGenerations = existingProfile?.totalGenerations ?: 0,
            isEmailVerified = when {
                resolvedGuest -> false
                resolvedProvider == "Google" -> true
                else -> fbUser.isEmailVerified
            },
            isGuest = resolvedGuest,
            createdAt = existingProfile?.createdAt ?: System.currentTimeMillis()
        )
    }

    private fun persistProfileLocallyAndCloud(user: UserProfile) {
        persistSessionPrefs(user)
        val activeBackend = backend
        if (!user.isGuest) {
            activeBackend.syncCloudProfile(user)
        }
        scope.launch {
            runCatching {
                appDatabase?.contentDao()?.upsertUserProfile(user.toEntity())
            }.onFailure {
                logWarn("Unable to persist profile to Room", it)
            }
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
                put("isEmailVerified", user.isEmailVerified)
                put("isGuest", user.isGuest)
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
        silentSignInJob?.cancel()
        silentSignInJob = null
        scope.launch {
            withContext(NonCancellable) {
                try {
                    backend.signOut()
                } catch (e: Exception) {
                    logWarn("Firebase signOut notice", e)
                }

                val credContext = context ?: appContext
                if (credContext != null) {
                    try {
                        CredentialManager.create(credContext)
                            .clearCredentialState(ClearCredentialStateRequest())
                    } catch (e: Exception) {
                        logWarn("CredentialManager clearCredentialState notice", e)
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
                onUiThread {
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
        scope.launch(Dispatchers.Main.immediate) {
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

    /**
     * Records a completed server-verified AI generation, syncing the authoritative server
     * credit balance and incrementing totalGenerations without triggering a stale client overwrite.
     */
    fun recordVerifiedGeneration(serverAvailableCredits: Int? = null, planTier: String? = null) {
        val current = _currentUser.value ?: return
        val nextCredits = (serverAvailableCredits ?: (current.aiCredits - 1)).coerceAtLeast(0)
        val nextTier = planTier?.takeIf { it.isNotBlank() } ?: current.planTier
        val updated = current.copy(
            aiCredits = nextCredits,
            planTier = nextTier,
            totalGenerations = current.totalGenerations + 1
        )
        _currentUser.value = updated
        _authState.value = AuthState.Authenticated(updated)
        persistSessionPrefs(updated)
        scope.launch {
            runCatching {
                appDatabase?.contentDao()?.upsertUserProfile(updated.toEntity())
            }.onFailure {
                logWarn("Unable to cache verified generation snapshot to Room", it)
            }
        }
    }

    /**
     * Synchronizes authoritative server-side wallet balance & subscription plan tier from
     * UME Cloud Functions into local UI/cache state without trusting client-supplied balances.
     */
    fun applyServerMonetizationSnapshot(availableCredits: Int, planTier: String? = null) {
        val current = _currentUser.value ?: return
        val normalizedCredits = availableCredits.coerceAtLeast(0)
        val nextTier = planTier?.takeIf { it.isNotBlank() } ?: current.planTier
        if (current.aiCredits == normalizedCredits && current.planTier == nextTier) return

        val updated = current.copy(
            aiCredits = normalizedCredits,
            planTier = nextTier
        )
        _currentUser.value = updated
        _authState.value = AuthState.Authenticated(updated)
        persistSessionPrefs(updated)
        scope.launch {
            runCatching {
                appDatabase?.contentDao()?.upsertUserProfile(updated.toEntity())
            }.onFailure {
                logWarn("Unable to cache synced monetization snapshot to Room", it)
            }
        }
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
        isEmailVerified = isEmailVerified,
        isGuest = isGuest,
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
        isEmailVerified = isEmailVerified,
        isGuest = isGuest,
        createdAt = createdAt
    )
}
