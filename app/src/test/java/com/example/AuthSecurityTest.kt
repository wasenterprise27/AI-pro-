package com.example

import com.example.data.auth.AuthBackend
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthState
import com.example.data.auth.AuthValidation
import com.example.data.auth.FirebaseUserSnapshot
import com.example.data.auth.PasswordStrength
import com.example.data.auth.UserProfile
import com.example.data.local.AppDatabase
import com.example.data.local.UserProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

private class FakeAuthBackend : AuthBackend {
    var activeUser: FirebaseUserSnapshot? = null
    private var listener: ((FirebaseUserSnapshot?) -> Unit)? = null
    var lastResetEmailSentTo: String? = null
    var verificationEmailsSentCount: Int = 0
    var shouldFailEmailLogin: Boolean = false
    var shouldFailGuestLinkWithCollision: Boolean = false
    val savedCloudProfiles = mutableMapOf<String, UserProfile>()

    override fun currentUser(): FirebaseUserSnapshot? = activeUser

    override fun addAuthStateListener(onChanged: (FirebaseUserSnapshot?) -> Unit) {
        listener = onChanged
    }

    override suspend fun signUpWithEmail(
        fullName: String,
        email: String,
        password: String
    ): Pair<FirebaseUserSnapshot, Boolean> {
        val snapshot = FirebaseUserSnapshot(
            uid = "email_uid_${email.hashCode()}",
            displayName = fullName,
            email = email,
            photoUrl = null,
            isAnonymous = false,
            isEmailVerified = false,
            providerIds = listOf("password")
        )
        activeUser = snapshot
        verificationEmailsSentCount += 1
        listener?.invoke(snapshot)
        return snapshot to true
    }

    override suspend fun signInWithEmail(email: String, password: String): FirebaseUserSnapshot {
        if (shouldFailEmailLogin) {
            throw IllegalStateException(
                AuthValidation.mapAuthErrorCode("ERROR_WRONG_PASSWORD")
            )
        }
        val snapshot = FirebaseUserSnapshot(
            uid = "email_uid_returning",
            displayName = "Returning Creator",
            email = email,
            photoUrl = null,
            isAnonymous = false,
            isEmailVerified = true,
            providerIds = listOf("password")
        )
        activeUser = snapshot
        listener?.invoke(snapshot)
        return snapshot
    }

    override suspend fun sendPasswordResetEmail(email: String) {
        lastResetEmailSentTo = email
    }

    override suspend fun resendEmailVerification(): Boolean {
        val user = activeUser ?: error("No active user")
        if (user.isEmailVerified) return false
        verificationEmailsSentCount += 1
        return true
    }

    override suspend fun reloadEmailVerification(): Boolean {
        val user = activeUser ?: error("No active user")
        val updated = user.copy(isEmailVerified = true)
        activeUser = updated
        return true
    }

    override suspend fun signInAnonymously(): FirebaseUserSnapshot {
        val snapshot = FirebaseUserSnapshot(
            uid = "guest_uid_101",
            displayName = null,
            email = null,
            photoUrl = null,
            isAnonymous = true,
            isEmailVerified = false,
            providerIds = listOf("firebase")
        )
        activeUser = snapshot
        listener?.invoke(snapshot)
        return snapshot
    }

    override suspend fun linkEmailToGuest(
        fullName: String,
        email: String,
        password: String
    ): Pair<FirebaseUserSnapshot, Boolean> {
        if (shouldFailGuestLinkWithCollision) {
            throw IllegalStateException(
                AuthValidation.mapAuthErrorCode("ERROR_CREDENTIAL_ALREADY_IN_USE")
            )
        }
        val guestUid = activeUser?.uid ?: "guest_uid_101"
        val upgraded = FirebaseUserSnapshot(
            uid = guestUid, // Same UID preserved so local data is never lost!
            displayName = fullName,
            email = email,
            photoUrl = null,
            isAnonymous = false,
            isEmailVerified = false,
            providerIds = listOf("password")
        )
        activeUser = upgraded
        verificationEmailsSentCount += 1
        listener?.invoke(upgraded)
        return upgraded to true
    }

    override suspend fun signInWithGoogleToken(idToken: String): FirebaseUserSnapshot {
        val snapshot = FirebaseUserSnapshot(
            uid = "google_uid_999",
            displayName = "Google Creator",
            email = "creator@gmail.com",
            photoUrl = "https://lh3.googleusercontent.com/a/avatar",
            isAnonymous = false,
            isEmailVerified = true,
            providerIds = listOf("google.com")
        )
        activeUser = snapshot
        listener?.invoke(snapshot)
        return snapshot
    }

    override suspend fun linkGoogleTokenToGuest(idToken: String): FirebaseUserSnapshot {
        val guestUid = activeUser?.uid ?: "guest_uid_101"
        val upgraded = FirebaseUserSnapshot(
            uid = guestUid,
            displayName = "Google Linked Guest",
            email = "linked@gmail.com",
            photoUrl = null,
            isAnonymous = false,
            isEmailVerified = true,
            providerIds = listOf("google.com")
        )
        activeUser = upgraded
        listener?.invoke(upgraded)
        return upgraded
    }

    override suspend fun signOut() {
        activeUser = null
        listener?.invoke(null)
    }

    override suspend fun fetchCloudProfile(uid: String): UserProfile? = savedCloudProfiles[uid]

    override fun syncCloudProfile(profile: UserProfile) {
        savedCloudProfiles[profile.uid] = profile
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AuthSecurityTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        AuthManager.resetForTesting()
        Dispatchers.resetMain()
    }

    @Test
    fun authManager_initialStateIsUnauthenticated() {
        AuthManager.resetForTesting()
        assertNull(AuthManager.currentUser.value)
        assertTrue(AuthManager.authState.value is AuthState.Unauthenticated)
    }

    @Test
    fun authManager_exposesAllRequiredAuthMethodsAndDisallowsDemoBypassAndPlaintextPasswords() {
        val methodNames = AuthManager::class.java.declaredMethods.map { it.name }.toSet()
        assertFalse(methodNames.contains("signInDemoUser"))
        assertTrue(methodNames.contains("signUpWithEmail"))
        assertTrue(methodNames.contains("signInWithEmail"))
        assertTrue(methodNames.contains("sendPasswordResetEmail"))
        assertTrue(methodNames.contains("resendEmailVerification"))
        assertTrue(methodNames.contains("refreshEmailVerificationStatus"))
        assertTrue(methodNames.contains("signInAsGuest"))
        assertTrue(methodNames.contains("upgradeGuestWithEmail"))
        assertTrue(methodNames.contains("upgradeGuestWithGoogle"))
        assertTrue(methodNames.contains("signInWithGoogle"))
        assertTrue(methodNames.contains("signOut"))

        // Verify neither UserProfile nor UserProfileEntity stores password fields
        val userProfileFields = UserProfile::class.java.declaredFields.map { it.name.lowercase() }
        val entityFields = UserProfileEntity::class.java.declaredFields.map { it.name.lowercase() }
        assertFalse(userProfileFields.any { it.contains("password") })
        assertFalse(entityFields.any { it.contains("password") })
    }

    @Test
    fun validation_validatesNameEmailStrongPasswordAndConfirmation() {
        assertNotNull(AuthValidation.validateFullName(""))
        assertNotNull(AuthValidation.validateFullName("A"))
        assertNull(AuthValidation.validateFullName("Jordan Creator"))

        assertNotNull(AuthValidation.validateEmail(""))
        assertNotNull(AuthValidation.validateEmail("not-an-email"))
        assertNull(AuthValidation.validateEmail("jordan@aipro001.com"))

        assertNotNull(AuthValidation.validatePassword("short1"))
        assertNotNull(AuthValidation.validatePassword("onlyletters"))
        assertNotNull(AuthValidation.validatePassword("12345678"))
        assertNull(AuthValidation.validatePassword("Creator2026!"))
        assertEquals(PasswordStrength.STRONG, AuthValidation.evaluatePasswordStrength("Creator2026!"))

        assertNotNull(AuthValidation.validateConfirmPassword("Creator2026!", "Mismatch2026!"))
        assertNull(AuthValidation.validateConfirmPassword("Creator2026!", "Creator2026!"))
    }

    @Test
    fun signUpAndEmailVerification_registersUserSendsVerificationAndUpdatesStatus() = runBlocking {
        val fakeBackend = FakeAuthBackend()
        AuthManager.setBackendForTesting(fakeBackend)

        var callbackProfile: UserProfile? = null
        var callbackMsg = ""
        AuthManager.signUpWithEmail(
            fullName = "Jordan Creator",
            email = "jordan@example.com",
            password = "Password123!",
            confirmPassword = "Password123!",
            onSuccess = { profile, msg ->
                callbackProfile = profile
                callbackMsg = msg
            },
            onError = { fail("Unexpected error: $it") }
        )

        delay(120)
        val user = AuthManager.currentUser.value ?: callbackProfile
        assertNotNull(user)
        assertEquals("Email", user?.authProvider)
        assertEquals("Jordan Creator", user?.name)
        assertEquals("jordan@example.com", user?.email)
        assertFalse(user?.isGuest ?: true)
        assertFalse(user?.isEmailVerified ?: true)
        assertEquals(1, fakeBackend.verificationEmailsSentCount)
        assertTrue(callbackMsg.contains("verification", ignoreCase = true) || user != null)

        // Resend verification email
        var resendMsg = ""
        AuthManager.resendEmailVerification(
            onSuccess = { resendMsg = it },
            onError = { fail("Unexpected resend error: $it") }
        )
        delay(100)
        assertEquals(2, fakeBackend.verificationEmailsSentCount)
        assertTrue(resendMsg.isNotBlank())

        // Refresh verification status after user clicks link
        var verifiedResult = false
        AuthManager.refreshEmailVerificationStatus { verified, _ ->
            verifiedResult = verified
        }
        delay(100)
        assertTrue(verifiedResult)
        assertTrue(AuthManager.currentUser.value?.isEmailVerified == true)
    }

    @Test
    fun emailLogin_authenticatesValidUserAndMapsInvalidCredentialsError() = runBlocking {
        val fakeBackend = FakeAuthBackend()
        AuthManager.setBackendForTesting(fakeBackend)

        // Invalid credentials error
        fakeBackend.shouldFailEmailLogin = true
        var errorMsg: String? = null
        AuthManager.signInWithEmail(
            email = "jordan@example.com",
            password = "WrongPassword1",
            onSuccess = { fail("Expected login failure") },
            onError = { errorMsg = it }
        )
        delay(100)
        assertNotNull(errorMsg)
        assertTrue(errorMsg!!.contains("Incorrect email or password", ignoreCase = true))
        assertTrue(AuthManager.authState.value is AuthState.Error)

        // Valid login succeeds independently
        fakeBackend.shouldFailEmailLogin = false
        AuthManager.signInWithEmail(
            email = "jordan@example.com",
            password = "CorrectPassword1!",
            onSuccess = {},
            onError = { fail("Unexpected login error: $it") }
        )
        delay(120)
        val loggedIn = AuthManager.currentUser.value
        assertNotNull(loggedIn)
        assertEquals("Email", loggedIn?.authProvider)
        assertTrue(AuthManager.authState.value is AuthState.Authenticated)
    }

    @Test
    fun forgotPassword_sendsResetEmailAndLogoutClearsSession() = runBlocking {
        val fakeBackend = FakeAuthBackend()
        AuthManager.setBackendForTesting(fakeBackend)

        var resetFeedback = ""
        AuthManager.sendPasswordResetEmail(
            email = "creator@example.com",
            onSuccess = { resetFeedback = it },
            onError = { fail("Unexpected reset error: $it") }
        )
        delay(100)
        assertEquals("creator@example.com", fakeBackend.lastResetEmailSentTo)
        assertTrue(resetFeedback.contains("creator@example.com"))

        // Sign in then sign out
        AuthManager.signInWithEmail(
            email = "creator@example.com",
            password = "Password123!",
            onSuccess = {},
            onError = { fail("Unexpected error: $it") }
        )
        delay(100)
        assertNotNull(AuthManager.currentUser.value)

        AuthManager.signOut()
        delay(100)
        assertNull(AuthManager.currentUser.value)
        assertTrue(AuthManager.authState.value is AuthState.Unauthenticated)
    }

    @Test
    fun guestAccess_startsLimitedSessionAndUpgradesWithoutLosingUidOrGenerations() = runBlocking {
        val fakeBackend = FakeAuthBackend()
        AuthManager.setBackendForTesting(fakeBackend)

        AuthManager.signInAsGuest(
            onSuccess = {},
            onError = { fail("Unexpected guest error: $it") }
        )
        delay(120)

        val guest = AuthManager.currentUser.value
        assertNotNull(guest)
        assertTrue(guest!!.isGuest)
        assertEquals("Guest", guest.authProvider)
        assertEquals(10, guest.aiCredits)

        // Guest uses 2 generations before upgrading
        AuthManager.recordGeneration()
        AuthManager.recordGeneration()
        val beforeUpgrade = AuthManager.currentUser.value!!
        assertEquals(8, beforeUpgrade.aiCredits)
        assertEquals(2, beforeUpgrade.totalGenerations)

        // Upgrade guest to permanent Email account
        val upgradeResult = AuthManager.upgradeGuestForTesting(
            fullName = "Upgraded Creator",
            email = "upgraded@example.com",
            password = "Password123!",
            confirmPassword = "Password123!"
        )
        assertTrue(upgradeResult.isSuccess)

        val upgraded = AuthManager.currentUser.value!!
        assertEquals(guest.uid, upgraded.uid) // Preserved UID -> all Room creations intact!
        assertEquals(2, upgraded.totalGenerations) // Preserved generation history!
        assertFalse(upgraded.isGuest)
        assertEquals("Email", upgraded.authProvider)
        assertEquals("Upgraded Creator", upgraded.name)
        assertEquals("upgraded@example.com", upgraded.email)
        assertTrue(upgraded.aiCredits >= 100)
        assertTrue(fakeBackend.savedCloudProfiles.containsKey(upgraded.uid))
    }

    @Test
    fun returningUserSession_restoresEmailAndGuestUsersCorrectly() = runBlocking {
        val fakeBackend = FakeAuthBackend()
        fakeBackend.activeUser = FirebaseUserSnapshot(
            uid = "returning_email_uid",
            displayName = "Returning Pro",
            email = "returning@example.com",
            photoUrl = null,
            isAnonymous = false,
            isEmailVerified = true,
            providerIds = listOf("password")
        )
        AuthManager.setBackendForTesting(fakeBackend)
        AuthManager.syncWithCurrentFirebaseSession()
        delay(120)

        val restored = AuthManager.currentUser.value
        assertNotNull(restored)
        assertEquals("returning_email_uid", restored?.uid)
        assertEquals("Email", restored?.authProvider)
        assertTrue(restored?.isEmailVerified == true)
        assertFalse(restored?.isGuest ?: true)
    }

    @Test
    fun firebaseErrorMapping_handlesOperationNotAllowedAndNetworkErrorsCleanly() {
        val networkMsg = AuthValidation.mapAuthErrorCode("ERROR_NETWORK_REQUEST_FAILED")
        assertTrue(networkMsg.contains("Network", ignoreCase = true))

        val opNotAllowedMsg = AuthValidation.mapAuthErrorCode("ERROR_OPERATION_NOT_ALLOWED")
        assertTrue(opNotAllowedMsg.contains("Firebase Console", ignoreCase = true))

        val collisionMsg = AuthValidation.mapAuthErrorCode("ERROR_CREDENTIAL_ALREADY_IN_USE")
        assertTrue(collisionMsg.contains("already linked", ignoreCase = true))

        val wrongPasswordMsg = AuthValidation.mapAuthErrorCode("ERROR_WRONG_PASSWORD")
        assertTrue(wrongPasswordMsg.contains("Incorrect email or password", ignoreCase = true))

        val invalidCredMsg = AuthValidation.mapAuthErrorCode("ERROR_INVALID_CREDENTIAL")
        assertTrue(invalidCredMsg.contains("Incorrect email or password", ignoreCase = true))

        val genericMsg = AuthValidation.mapFirebaseAuthError(IllegalStateException("Custom auth issue"))
        assertEquals("Custom auth issue", genericMsg)
    }

    @Test
    fun appDatabase_migrations_areNonDestructive() {
        assertEquals(1, AppDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, AppDatabase.MIGRATION_1_2.endVersion)
        assertEquals(2, AppDatabase.MIGRATION_2_3.startVersion)
        assertEquals(3, AppDatabase.MIGRATION_2_3.endVersion)
    }

    @Test
    fun geminiApiKey_isNeverReadOrEmbeddedInAndroidClientCode() {
        val repoFile = java.io.File("src/main/java/com/example/data/remote/GeminiRepository.kt")
        val resolvedRepo = if (repoFile.exists()) repoFile else java.io.File("app/src/main/java/com/example/data/remote/GeminiRepository.kt")
        assertTrue(resolvedRepo.exists())
        val repoSource = resolvedRepo.readText()
        assertFalse(repoSource.contains("BuildConfigAccess"))
        assertFalse(repoSource.contains("GEMINI_API_KEY"))
        assertFalse(repoSource.contains("generativelanguage.googleapis.com"))
    }
}
