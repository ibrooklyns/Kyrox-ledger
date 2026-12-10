package com.kyrox.ledger

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

/** Google sign-in through Android's Credential Manager. Optional: the app works without it. */
object GoogleAuth {
    /** Web application OAuth client ID (Google Cloud project kyrox-ledger). Not a secret. */
    const val WEB_CLIENT_ID = "403417629037-93eiu9735k8qubtk0m5hlvg2qmpg9bh9.apps.googleusercontent.com"

    class Account(val name: String, val email: String)

    sealed class Outcome {
        class Success(val account: Account) : Outcome()
        /** The user closed the Google sheet: no message needed. */
        object Cancelled : Outcome()
        class Failed(val message: String) : Outcome()
    }

    suspend fun signIn(activity: Activity): Outcome {
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(WEB_CLIENT_ID).build())
            .build()
        return try {
            val result = CredentialManager.create(activity).getCredential(activity, request)
            val cred = result.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val google = GoogleIdTokenCredential.createFrom(cred.data)
                Outcome.Success(Account(google.displayName ?: "", google.id))
            } else {
                Outcome.Failed("Couldn't sign in with Google. Try again or continue without an account.")
            }
        } catch (e: GetCredentialCancellationException) {
            Outcome.Cancelled
        } catch (e: NoCredentialException) {
            Outcome.Failed("No Google account found on this phone. Add one in your phone's settings, or continue without an account.")
        } catch (e: GetCredentialException) {
            Outcome.Failed("Couldn't sign in with Google. Try again or continue without an account.")
        } catch (e: GoogleIdTokenParsingException) {
            Outcome.Failed("Couldn't sign in with Google. Try again or continue without an account.")
        }
    }
}
