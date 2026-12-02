package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_profiles")
data class UserProfileEntity(
    @PrimaryKey val uid: String,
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
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
