package com.example.data.auth

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException

enum class PasswordStrength(val label: String) {
    EMPTY("Enter a password"),
    WEAK("Weak — use 8+ chars with letters & numbers"),
    MEDIUM("Medium — add uppercase or symbol to strengthen"),
    STRONG("Strong password")
}

object AuthValidation {

    private val EMAIL_REGEX = Regex(
        "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
    )

    fun validateFullName(fullName: String): String? {
        val trimmed = fullName.trim()
        return when {
            trimmed.isEmpty() -> "Please enter your full name."
            trimmed.length < 2 -> "Full name must be at least 2 characters."
            trimmed.length > 80 -> "Full name must be 80 characters or fewer."
            else -> null
        }
    }

    fun validateEmail(email: String): String? {
        val trimmed = email.trim()
        return when {
            trimmed.isEmpty() -> "Please enter your email address."
            !EMAIL_REGEX.matches(trimmed) -> "Please enter a valid email address."
            else -> null
        }
    }

    fun validatePassword(password: String): String? {
        return when {
            password.isEmpty() -> "Please enter a password."
            password.length < 8 -> "Password must be at least 8 characters long."
            !password.any { it.isLetter() } -> "Password must contain at least one letter."
            !password.any { it.isDigit() } -> "Password must contain at least one number."
            else -> null
        }
    }

    fun validateLoginPassword(password: String): String? {
        return if (password.isEmpty()) "Please enter your password." else null
    }

    fun validateConfirmPassword(password: String, confirmPassword: String): String? {
        return when {
            confirmPassword.isEmpty() -> "Please confirm your password."
            password != confirmPassword -> "Passwords do not match."
            else -> null
        }
    }

    fun evaluatePasswordStrength(password: String): PasswordStrength {
        if (password.isEmpty()) return PasswordStrength.EMPTY
        val hasMinLen = password.length >= 8
        val hasLetter = password.any { it.isLetter() }
        val hasUpper = password.any { it.isUpperCase() }
        val hasDigit = password.any { it.isDigit() }
        val hasSymbol = password.any { !it.isLetterOrDigit() }
        return when {
            !hasMinLen || !hasLetter || !hasDigit -> PasswordStrength.WEAK
            password.length >= 10 && hasUpper && hasSymbol -> PasswordStrength.STRONG
            hasUpper || hasSymbol -> PasswordStrength.STRONG
            else -> PasswordStrength.MEDIUM
        }
    }

    fun mapAuthErrorCode(code: String, fallbackMessage: String? = null): String {
        return when (code) {
            "ERROR_WEAK_PASSWORD" ->
                "Your password is too weak. Use at least 8 characters with letters and numbers."
            "ERROR_INVALID_EMAIL" ->
                "Please enter a valid email address."
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" ->
                "Incorrect email or password. Please check your credentials and try again."
            "ERROR_USER_DISABLED" ->
                "This account has been disabled. Please contact support."
            "ERROR_USER_NOT_FOUND" ->
                "No account found with this email address."
            "ERROR_CREDENTIAL_ALREADY_IN_USE" ->
                "This sign-in method is already linked to another existing account."
            "ERROR_EMAIL_ALREADY_IN_USE" ->
                "An account already exists with this email address. Try signing in instead."
            "ERROR_OPERATION_NOT_ALLOWED" ->
                "This sign-in method is not enabled yet in Firebase Console (Authentication → Sign-in method)."
            "ERROR_REQUIRES_RECENT_LOGIN" ->
                "For your security, please sign in again before completing this action."
            "ERROR_TOO_MANY_REQUESTS" ->
                "Too many attempts. Please wait a moment and try again."
            "ERROR_NETWORK_REQUEST_FAILED" ->
                "Network connection error. Please check your internet and try again."
            else -> fallbackMessage?.takeIf { it.isNotBlank() }
                ?: "Authentication failed. Please try again."
        }
    }

    fun mapFirebaseAuthError(throwable: Throwable, fallback: String = "Authentication failed. Please try again."): String {
        val code = (throwable as? FirebaseAuthException)?.errorCode.orEmpty()
        return when (throwable) {
            is FirebaseAuthWeakPasswordException ->
                mapAuthErrorCode("ERROR_WEAK_PASSWORD", fallback)
            is FirebaseAuthInvalidCredentialsException ->
                mapAuthErrorCode(code.ifBlank { "ERROR_INVALID_CREDENTIAL" }, fallback)
            is FirebaseAuthInvalidUserException ->
                mapAuthErrorCode(code.ifBlank { "ERROR_USER_NOT_FOUND" }, fallback)
            is FirebaseAuthUserCollisionException ->
                mapAuthErrorCode(code.ifBlank { "ERROR_EMAIL_ALREADY_IN_USE" }, fallback)
            is FirebaseTooManyRequestsException ->
                mapAuthErrorCode("ERROR_TOO_MANY_REQUESTS", fallback)
            is FirebaseNetworkException ->
                mapAuthErrorCode("ERROR_NETWORK_REQUEST_FAILED", fallback)
            is FirebaseAuthException ->
                mapAuthErrorCode(code, throwable.localizedMessage ?: fallback)
            else -> throwable.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
        }
    }
}
