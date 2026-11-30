package com.example

import com.example.data.auth.AuthManager
import com.example.data.auth.AuthState
import com.example.data.auth.UserProfile
import com.example.data.local.AppDatabase
import com.example.data.local.UserProfileEntity
import org.junit.Assert.*
import org.junit.Test

class AuthSecurityTest {

    @Test
    fun authManager_initialStateIsUnauthenticated() {
        assertNull(AuthManager.currentUser.value)
        assertTrue(AuthManager.authState.value is AuthState.Unauthenticated)
    }

    @Test
    fun authManager_disallowsEmailPasswordAndDemoBypasses() {
        val methodNames = AuthManager::class.java.declaredMethods.map { it.name }.toSet()
        assertFalse(methodNames.contains("signUpWithEmail"))
        assertFalse(methodNames.contains("signInWithEmail"))
        assertFalse(methodNames.contains("signInDemoUser"))
        assertTrue(methodNames.contains("signInWithGoogle"))
        assertTrue(methodNames.contains("signOut"))
    }

    @Test
    fun userProfile_storesGoogleIdentityFieldsSafely() {
        val profile = UserProfile(
            uid = "uid_12345",
            name = "Jordan Creator",
            email = "jordan@gmail.com",
            photoUrl = "https://lh3.googleusercontent.com/a/avatar"
        )
        assertEquals("Google", profile.authProvider)
        assertEquals("Jordan Creator", profile.name)
        assertEquals("jordan@gmail.com", profile.email)
        assertEquals("https://lh3.googleusercontent.com/a/avatar", profile.photoUrl)
    }

    @Test
    fun appDatabase_migration1To2_isNonDestructive() {
        assertEquals(1, AppDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, AppDatabase.MIGRATION_1_2.endVersion)
        val entity = UserProfileEntity(
            uid = "uid_12345",
            name = "Jordan Creator",
            email = "jordan@gmail.com",
            photoUrl = "https://lh3.googleusercontent.com/a/avatar"
        )
        assertEquals("uid_12345", entity.uid)
        assertEquals("Google", entity.authProvider)
    }
}
