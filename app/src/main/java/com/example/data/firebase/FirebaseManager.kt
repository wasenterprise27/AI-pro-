package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.data.auth.AuthManager
import com.example.data.auth.UserProfile
import com.example.data.local.SavedContentEntity
import com.example.data.local.ScheduledPostEntity
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

enum class FirebaseSyncStatus(val label: String) {
    CONNECTED("Cloud Connected • Realtime Sync"),
    SYNCING("Syncing to Cloud..."),
    OFFLINE("Offline Caching Active"),
    ERROR("Sync Standby")
}

object FirebaseManager {
    private const val TAG = "FirebaseManager"

    private val _syncStatus = MutableStateFlow(FirebaseSyncStatus.CONNECTED)
    val syncStatus: StateFlow<FirebaseSyncStatus> = _syncStatus.asStateFlow()

    private val _cloudItemsCount = MutableStateFlow(0)
    val cloudItemsCount: StateFlow<Int> = _cloudItemsCount.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.IO)
    private var isInitialized = false

    private val firestore: FirebaseFirestore by lazy {
        val db = FirebaseFirestore.getInstance()
        try {
            val settings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                .build()
            db.firestoreSettings = settings
        } catch (e: Exception) {
            Log.w(TAG, "Persistence settings notice", e)
        }
        db
    }

    private val auth: FirebaseAuth by lazy {
        FirebaseAuth.getInstance()
    }

    fun initialize(context: Context) {
        if (isInitialized) return
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            isInitialized = true
            _syncStatus.value = FirebaseSyncStatus.CONNECTED
            Log.d(TAG, "Firebase initialized successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Firebase initialization error", e)
            _syncStatus.value = FirebaseSyncStatus.OFFLINE
        }
    }

    /**
     * Backup a saved content draft to Firebase Firestore
     */
    fun syncContentToCloud(content: SavedContentEntity, userUid: String? = AuthManager.currentUser.value?.uid) {
        val current = AuthManager.currentUser.value
        if (current?.isGuest == true) return
        val uid = userUid ?: auth.currentUser?.uid ?: current?.uid
        if (uid.isNullOrBlank() || auth.currentUser?.uid != uid) return
        scope.launch {
            try {
                _syncStatus.value = FirebaseSyncStatus.SYNCING
                val docData = hashMapOf(
                    "id" to content.id,
                    "title" to content.title,
                    "targetPlatform" to content.targetPlatform,
                    "contentType" to content.contentType,
                    "topicOrUrl" to content.topicOrUrl,
                    "hookText" to content.hookText,
                    "mainBodyText" to content.mainBodyText,
                    "ctaText" to content.ctaText,
                    "hashtags" to content.hashtags,
                    "scriptJson" to content.scriptJson,
                    "isFavorite" to content.isFavorite,
                    "timestamp" to content.timestamp,
                    "updatedAtMs" to System.currentTimeMillis()
                )

                firestore.collection("users")
                    .document(uid)
                    .collection("saved_content")
                    .document(content.id.toString())
                    .set(docData, SetOptions.merge())
                    .await()

                _syncStatus.value = FirebaseSyncStatus.CONNECTED
                _cloudItemsCount.value += 1
                Log.d(TAG, "Synced content ${content.id} to Firestore")
            } catch (e: Exception) {
                Log.w(TAG, "Offline fallback during content cloud sync", e)
                _syncStatus.value = FirebaseSyncStatus.OFFLINE
            }
        }
    }

    /**
     * Backup a scheduled post to Firebase Firestore
     */
    fun syncScheduledPostToCloud(post: ScheduledPostEntity, userUid: String? = AuthManager.currentUser.value?.uid) {
        val current = AuthManager.currentUser.value
        if (current?.isGuest == true) return
        val uid = userUid ?: auth.currentUser?.uid ?: current?.uid
        if (uid.isNullOrBlank() || auth.currentUser?.uid != uid) return
        scope.launch {
            try {
                _syncStatus.value = FirebaseSyncStatus.SYNCING
                val docData = hashMapOf(
                    "id" to post.id,
                    "title" to post.title,
                    "platform" to post.platform,
                    "postBody" to post.postBody,
                    "scheduledTimeMs" to post.scheduledTimeMs,
                    "status" to post.status,
                    "mediaUriOrPrompt" to post.mediaUriOrPrompt,
                    "campaignName" to post.campaignName,
                    "updatedAtMs" to System.currentTimeMillis()
                )

                firestore.collection("users")
                    .document(uid)
                    .collection("scheduled_posts")
                    .document(post.id.toString())
                    .set(docData, SetOptions.merge())
                    .await()

                _syncStatus.value = FirebaseSyncStatus.CONNECTED
                Log.d(TAG, "Synced scheduled post ${post.id} to Firestore")
            } catch (e: Exception) {
                Log.w(TAG, "Offline fallback during scheduled post sync", e)
                _syncStatus.value = FirebaseSyncStatus.OFFLINE
            }
        }
    }

    /**
     * Fetch user profile from Firestore for returning authenticated users.
     */
    suspend fun fetchUserProfile(uid: String): UserProfile? {
        if (uid.isBlank() || auth.currentUser?.uid != uid) return null
        return try {
            val snapshot = firestore.collection("users").document(uid).get().await()
            if (!snapshot.exists()) return null
            UserProfile(
                uid = uid,
                name = snapshot.getString("name")?.takeIf { it.isNotBlank() } ?: return null,
                email = snapshot.getString("email").orEmpty(),
                photoUrl = snapshot.getString("photoUrl")?.takeIf { it.isNotBlank() },
                authProvider = snapshot.getString("authProvider") ?: "Google",
                creatorNiche = snapshot.getString("creatorNiche") ?: "Viral Content Creator",
                planTier = snapshot.getString("planTier") ?: "Pro",
                aiCredits = (snapshot.getLong("aiCredits") ?: 100L).toInt(),
                totalGenerations = (snapshot.getLong("totalGenerations") ?: 0L).toInt(),
                isEmailVerified = snapshot.getBoolean("isEmailVerified") ?: false,
                isGuest = snapshot.getBoolean("isGuest") ?: false,
                createdAt = snapshot.getLong("createdAt") ?: System.currentTimeMillis()
            )
        } catch (e: Exception) {
            Log.w(TAG, "Unable to fetch cloud profile for $uid", e)
            null
        }
    }

    /**
     * Backup user profile to Firestore
     */
    fun syncUserProfile(profile: UserProfile) {
        if (profile.isGuest) return
        if (profile.uid.isBlank() || auth.currentUser?.uid != profile.uid) return
        scope.launch {
            try {
                val profileData = hashMapOf<String, Any?>(
                    "uid" to profile.uid,
                    "name" to profile.name,
                    "email" to profile.email,
                    "photoUrl" to profile.photoUrl,
                    "authProvider" to profile.authProvider,
                    "planTier" to profile.planTier,
                    "aiCredits" to profile.aiCredits,
                    "creatorNiche" to profile.creatorNiche,
                    "totalGenerations" to profile.totalGenerations,
                    "isEmailVerified" to profile.isEmailVerified,
                    "isGuest" to profile.isGuest,
                    "createdAt" to profile.createdAt,
                    "lastSeenAt" to System.currentTimeMillis()
                )

                firestore.collection("users")
                    .document(profile.uid)
                    .set(profileData, SetOptions.merge())
                    .await()

                com.example.data.remote.CloudRunPostgresRepository.syncAuthenticatedUser(
                    displayName = profile.name,
                    authProvider = profile.authProvider,
                    appVersion = "19.0",
                    isEmailVerified = profile.isEmailVerified,
                    isGuest = profile.isGuest
                )

                Log.d(TAG, "Synced profile for ${profile.email} to Firestore & Cloud Run PostgreSQL")
            } catch (e: Exception) {
                Log.w(TAG, "Offline profile sync fallback", e)
            }
        }
    }

    /**
     * Delete user data from Firebase Firestore (User Data deletion compliance)
     */
    fun deleteCloudUserData(uid: String, onComplete: () -> Unit) {
        scope.launch {
            try {
                // Delete user profile doc
                firestore.collection("users").document(uid).delete().await()
                Log.d(TAG, "Deleted cloud document for user $uid")
            } catch (e: Exception) {
                Log.w(TAG, "Notice during cloud data deletion", e)
            } finally {
                withContext(Dispatchers.Main) {
                    onComplete()
                }
            }
        }
    }
}
