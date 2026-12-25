package com.paper.sudoku.data.auth

import android.util.Log
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.data.championship.ContestError
import com.paper.sudoku.data.cloud.AuthenticationRequiredException
import com.paper.sudoku.data.cloud.StaleSyncException
import kotlinx.coroutines.CancellationException

internal enum class VerificationStage {
    IDENTITY, GOOGLE_PICKER, GOOGLE_TOKEN, FIREBASE_REAUTH, FORCED_TOKEN, CLIENT, DELETE_REQUEST, STATUS, CLEANUP
}

// Never include SDK messages, server bodies, identity values, tickets or stack traces.
internal fun verificationCode(error: Exception): String = when (error) {
    is FirebaseAuthException -> error.errorCode.takeIf { it.matches(Regex("ERROR_[A-Z_]{1,60}")) } ?: "FIREBASE_AUTH"
    is FirebaseNetworkException -> "NETWORK"
    is FirebaseTooManyRequestsException -> "RATE_LIMITED"
    is GetCredentialCancellationException -> "CANCELLED"
    is NoCredentialException -> "NO_CREDENTIAL"
    is GetCredentialException -> "CREDENTIAL_PROVIDER"
    is StaleSyncException -> "ACCOUNT_CHANGED"
    is AuthenticationRequiredException -> "AUTH"
    is ContestError -> error.code.takeIf { it.matches(Regex("[A-Z_]{1,48}")) } ?: "SERVICE_ERROR"
    is IllegalArgumentException -> "INVALID_ARGUMENT"
    is IllegalStateException -> "CHECK_FAILED"
    else -> "UNEXPECTED"
}

internal fun verificationMessage(stage: VerificationStage, code: String): String = when (code) {
    "CANCELLED" -> "Verification cancelled. Choose the same Google account to continue."
    "NO_CREDENTIAL" -> "Check that your Google account is available on this device, then retry."
    "ACCOUNT_CHANGED", "ERROR_USER_MISMATCH", "IDENTITY_MISMATCH" -> "The account changed. Return to Settings and verify the original Google account."
    "ERROR_USER_DISABLED", "ERROR_USER_NOT_FOUND", "ERROR_USER_TOKEN_EXPIRED" -> "Your session is no longer valid. Return to Settings and check your sign-in."
    "RATE_LIMITED", "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Wait a few minutes before trying again."
    "NETWORK", "OFFLINE", "TIMEOUT" -> "Check your connection and retry verification."
    "REAUTHENTICATE", "UNAUTHENTICATED" -> "A recent sign-in is required. Verify the same Google account again."
    "DELETION_IN_PROGRESS" -> "Deletion is already in progress. Check your account status before trying again."
    else -> when (stage) {
        VerificationStage.CLIENT -> "The deletion service is unavailable. Check for an app update or contact support."
        VerificationStage.FORCED_TOKEN -> "Couldn’t refresh your sign-in. Check your connection and retry verification."
        VerificationStage.DELETE_REQUEST, VerificationStage.STATUS -> "The service couldn’t confirm deletion. Check your account and retry verification."
        else -> "Google verification failed. Choose the same Google account and try again."
    }
}

internal fun recordVerification(stage: VerificationStage, error: Exception? = null) {
    if (BuildConfig.DEBUG) {
        val code = error?.let(::verificationCode) ?: "OK"
        val http = (error as? ContestError)?.status ?: 0
        Log.i("PaperVerification", "stage=$stage code=$code http=$http")
    }
}

internal class VerificationFailure(val guidance: String) : Exception()

internal suspend fun <T> verifiedStep(stage: VerificationStage, block: suspend () -> T): T = try {
    block().also { recordVerification(stage) }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    recordVerification(stage, e)
    throw VerificationFailure(verificationMessage(stage, verificationCode(e)))
}
