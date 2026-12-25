package com.paper.sudoku.data.auth

import com.google.firebase.auth.FirebaseAuthException
import com.paper.sudoku.data.championship.ContestError
import com.paper.sudoku.data.championship.validateChampionshipOrigin
import org.junit.Assert.*
import org.junit.Test

class DeletionVerificationTest {
    @Test fun loopbackOnlyForExplicitLocalIntegration() {
        val local = "http://127.0.0.1:18080"
        val staging = "com.paper.sudoku.staging"
        assertTrue(runCatching { validateChampionshipOrigin("", true) }.isFailure)
        val selected = deletionOrigin(true, staging, true, local, "")
        assertEquals(local, selected)
        validateChampionshipOrigin(selected, true)
        assertEquals("", deletionOrigin(false, staging, true, local, ""))
        assertEquals("", deletionOrigin(true, "com.paper.sudoku", true, local, ""))
        assertEquals("", deletionOrigin(true, staging, false, local, ""))
        assertEquals("", deletionOrigin(true, staging, true, "https://other.invalid", ""))
        val configured = "https://service.invalid"
        assertEquals(configured, deletionOrigin(false, "com.paper.sudoku", false, local, configured))
    }

    @Test fun errorsNeverUseProviderMessagesOrRawServerBodies() {
        val mismatch = FirebaseAuthException("ERROR_USER_MISMATCH", "private value")
        assertEquals("ERROR_USER_MISMATCH", verificationCode(mismatch))
        assertEquals("SERVICE_ERROR", verificationCode(ContestError("private value", 403)))
        assertTrue(verificationMessage(VerificationStage.FIREBASE_REAUTH, verificationCode(mismatch)).contains("original"))
        assertTrue(verificationMessage(VerificationStage.DELETE_REQUEST, "REAUTHENTICATE").contains("recent"))
    }
}
