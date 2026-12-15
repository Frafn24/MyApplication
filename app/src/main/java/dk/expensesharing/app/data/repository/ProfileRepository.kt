package dk.expensesharing.app.data.repository

import dk.expensesharing.app.feature.profile.UserProfile
import kotlinx.coroutines.flow.Flow

interface ProfileRepository {
    fun observeProfile(): Flow<UserProfile?>

    /** Saves name, phone and notifications; queued while offline. The email is not changed. */
    suspend fun updateProfile(profile: UserProfile): Result<Unit>

    /** Needs a connection: Supabase emails a link that must be clicked to confirm. */
    suspend fun requestEmailChange(email: String): Result<Unit>
}
