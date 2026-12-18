package com.paper.sudoku.data.auth

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.paper.sudoku.data.cloud.AuthSession
import com.paper.sudoku.data.cloud.CloudAccount
import com.paper.sudoku.data.cloud.awaitResult
import com.paper.sudoku.data.cloud.StaleSyncException
import com.paper.sudoku.data.cloud.AuthenticationRequiredException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The player dismissed the system account picker. Never an error state. */
class SignInCancelledException : Exception("Sign-in was cancelled.")

/** No Google account is available on this device / in Credential Manager. */
class SignInUnavailableException(message: String) : Exception(message)

/**
 * Google authentication through Firebase Auth and Credential Manager.
 *
 * The repository never starts a sign-in on its own: [signIn] is only called from
 * an explicit Profile or Fast Pencil sign-in tap. Firebase Auth keeps its own persisted session,
 * so restarting the app restores the signed-in state without a popup. No
 * anonymous or guest accounts are ever created, and Google is the only provider.
 */
class GoogleAuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : AuthSession {
    private val _currentAccount = MutableStateFlow(auth.currentUser?.toCloudAccount())
    override val currentAccount: StateFlow<CloudAccount?> = _currentAccount.asStateFlow()

    private val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        _currentAccount.value = firebaseAuth.currentUser?.toCloudAccount()
    }

    init {
        auth.addAuthStateListener(listener)
    }

    override suspend fun ensureAuthenticated(uid: String, refresh: Boolean) {
        idToken(uid, refresh)
    }

    internal suspend fun idToken(uid: String, refresh: Boolean): String {
        val user = auth.currentUser ?: throw AuthenticationRequiredException()
        if (user.uid != uid) throw StaleSyncException(uid)
        val result = user.getIdToken(refresh).awaitResult()
        if (auth.currentUser?.uid != uid) throw StaleSyncException(uid)
        return result.token?.takeIf { it.isNotBlank() } ?: throw AuthenticationRequiredException()
    }

    /**
     * Opens the system account picker and exchanges the Google ID token for a
     * Firebase session. [activityContext] must be an Activity-backed context for
     * Credential Manager to attach its UI.
     */
    override suspend fun signIn(activityContext: Context): Result<CloudAccount> {
        return try {
            val serverClientId = webClientId(activityContext)
                ?: return Result.failure(
                    SignInUnavailableException(
                        "Google sign-in is not configured for this build. " +
                            "Add the web OAuth client to google-services.json."
                    )
                )

            val credentialManager = CredentialManager.create(activityContext)
            val googleIdOption = GetGoogleIdOption.Builder()
                // Show every Google account, not just previously authorized ones.
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(serverClientId)
                // Never sign in silently; the tap is the only trigger.
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val result = credentialManager.getCredential(activityContext, request)
            val credential = result.credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                return Result.failure(
                    SignInUnavailableException("Google did not return a usable sign-in credential.")
                )
            }

            val idToken = try {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            } catch (_: GoogleIdTokenParsingException) {
                return Result.failure(
                    SignInUnavailableException("Google returned an unreadable sign-in credential.")
                )
            }

            val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
            val authResult = auth.signInWithCredential(firebaseCredential).awaitResult()
            val user = authResult.user
                ?: return Result.failure(
                    SignInUnavailableException(
                        "Google sign-in did not return an account. Please try again."
                    )
                )
            val account = user.toCloudAccount()
            _currentAccount.value = account
            Result.success(account)
        } catch (_: GetCredentialCancellationException) {
            Result.failure(SignInCancelledException())
        } catch (_: NoCredentialException) {
            Result.failure(
                SignInUnavailableException(
                    "No Google account is available on this device. " +
                        "Add one in Android settings and try again."
                )
            )
        } catch (error: GetCredentialException) {
            Result.failure(
                SignInUnavailableException(
                    "Google sign-in could not be completed. Please try again."
                )
            )
        } catch (error: Exception) {
            Result.failure(
                SignInUnavailableException(
                    error.message?.takeIf { it.isNotBlank() }
                        ?: "Sign-in failed. Check your connection and try again."
                )
            )
        }
    }

    /**
     * Ends the Firebase session and clears Credential Manager's remembered
     * credential state. Local Room and DataStore data are deliberately untouched.
     */
    override suspend fun signOut(context: Context) {
        auth.signOut()
        _currentAccount.value = null
        runCatching {
            CredentialManager.create(context.applicationContext)
                .clearCredentialState(ClearCredentialStateRequest())
        }
    }

    private fun webClientId(context: Context): String? {
        val resources = context.resources
        val id = resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        if (id == 0) return null
        return context.getString(id).takeIf { it.isNotBlank() }
    }

    companion object {
        private fun FirebaseUser.toCloudAccount(): CloudAccount = CloudAccount(
            uid = uid,
            displayName = displayName,
            email = email,
            photoUrl = photoUrl?.toString()
        )
    }
}
