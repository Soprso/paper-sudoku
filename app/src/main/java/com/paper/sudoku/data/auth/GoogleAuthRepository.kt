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
import com.paper.sudoku.R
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
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private var closing: String? = null
) : AuthSession {
    private fun visible() = auth.currentUser?.takeUnless { it.uid == closing }?.toCloudAccount()
    private val _currentAccount = MutableStateFlow(visible())
    override val currentAccount: StateFlow<CloudAccount?> = _currentAccount.asStateFlow()

    private val listener = FirebaseAuth.AuthStateListener {
        _currentAccount.value = visible()
    }

    internal fun isolate(uid: String?) {
        closing = uid
        _currentAccount.value = visible()
    }

    init {
        auth.addAuthStateListener(listener)
    }

    override suspend fun ensureAuthenticated(uid: String, refresh: Boolean) {
        val result = verifiedToken(uid, refresh)
        val google = result.signInProvider == GoogleAuthProvider.PROVIDER_ID
        android.util.Log.d("PaperSync", "Token verified uidMatch=true googleProvider=$google refreshed=$refresh")
        if (!google) throw AuthenticationRequiredException()
    }

    internal suspend fun idToken(uid: String, refresh: Boolean): String =
        checkNotNull(verifiedToken(uid, refresh).token)

    suspend fun reauthenticate(context: Context, uid: String) {
        val user = verifiedStep(VerificationStage.IDENTITY) {
            checkNotNull(auth.currentUser).also { if (it.uid != uid) throw StaleSyncException(uid) }
        }
        val credential = verifiedStep(VerificationStage.GOOGLE_PICKER) {
            val request = googleIdRequest(checkNotNull(webClientId(context)), authorizedOnly = false)
            CredentialManager.create(context).getCredential(context, request).credential
        }
        val google = verifiedStep(VerificationStage.GOOGLE_TOKEN) {
            check(credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
            GoogleIdTokenCredential.createFrom(credential.data)
        }
        verifiedStep(VerificationStage.FIREBASE_REAUTH) {
            if (auth.currentUser?.uid != uid) throw StaleSyncException(uid)
            user.reauthenticate(GoogleAuthProvider.getCredential(google.idToken, null)).awaitResult()
        }
        verifiedStep(VerificationStage.FORCED_TOKEN) { ensureAuthenticated(uid, refresh = true) }
    }

    internal suspend fun signOutDeleted(context: Context, uid: String) {
        if (auth.currentUser?.uid == uid) signOut(context)
        else if (auth.currentUser == null) {
            runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
        }
    }

    private suspend fun verifiedToken(uid: String, refresh: Boolean): com.google.firebase.auth.GetTokenResult {
        val user = auth.currentUser ?: throw AuthenticationRequiredException()
        if (user.uid != uid) throw StaleSyncException(uid)
        val result = user.getIdToken(refresh).awaitResult()
        if (auth.currentUser?.uid != uid) throw StaleSyncException(uid)
        if (result.token.isNullOrBlank()) throw AuthenticationRequiredException()
        return result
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
            // Prefer an account that has already authorized the app. A new
            // production install may have no authorized account yet, so retry
            // with all device accounts before reporting that no credential is
            // available.
            val authorizedRequest = googleIdRequest(serverClientId, authorizedOnly = true)
            val result = try {
                credentialManager.getCredential(activityContext, authorizedRequest)
            } catch (_: NoCredentialException) {
                credentialManager.getCredential(
                    activityContext,
                    googleIdRequest(serverClientId, authorizedOnly = false)
                )
            }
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
            check(account.uid != closing)
            _currentAccount.value = account
            Result.success(account)
        } catch (_: GetCredentialCancellationException) {
            Result.failure(SignInCancelledException())
        } catch (_: NoCredentialException) {
            Result.failure(
                SignInUnavailableException(
                    "No Google account could be selected for Paper Sudoku. " +
                        "Please choose an account and try again."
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
        // A direct generated resource reference keeps this value reachable when
        // release resource shrinking is enabled. Dynamic getIdentifier() calls
        // are not visible to the resource shrinker.
        return runCatching { context.getString(R.string.default_web_client_id) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun googleIdRequest(
        serverClientId: String,
        authorizedOnly: Boolean
    ): GetCredentialRequest {
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(authorizedOnly)
            .setServerClientId(serverClientId)
            // Never sign in silently; the tap is the only trigger.
            .setAutoSelectEnabled(false)
            .build()
        return GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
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
