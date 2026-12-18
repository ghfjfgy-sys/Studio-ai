package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.model.AppRevision
import com.example.model.StudioApp
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class StudioRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeApps(userId: String): Flow<List<StudioApp>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch for apps stream." }
        val path = "users/$uid/apps"
        emitAll(
            db.collection("users").document(uid).collection("apps")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        StudioApp::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<StudioApp> { it.pinned }
                            .thenByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRevisions(userId: String, appId: String): Flow<List<AppRevision>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch for revisions stream." }
        if (appId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/apps/$appId/revisions"
        emitAll(
            db.collection("users").document(uid)
                .collection("apps").document(appId)
                .collection("revisions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AppRevision::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createApp(app: StudioApp): Result<StudioApp> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/apps"
        return try {
            val uid = requireUserId()
            require(app.title.isNotBlank()) { "App title must not be blank" }
            val docRef = db.collection("users").document(uid).collection("apps").document()
            docPath = docRef.path
            val payload = app.toCreateMap(uid)
            docRef.set(payload).await()
            val savedApp = app.copy(
                id = docRef.id,
                userId = uid,
                createdAt = Timestamp.now(),
                updatedAt = Timestamp.now()
            )
            Result.success(savedApp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateApp(app: StudioApp): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/apps/${app.id}"
        return try {
            val uid = requireUserId()
            require(app.id.isNotBlank()) { "App ID must not be blank for update" }
            require(app.title.isNotBlank()) { "App title must not be blank" }
            val docRef = db.collection("users").document(uid).collection("apps").document(app.id)
            docPath = docRef.path
            docRef.update(app.toEditUpdateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun togglePin(appId: String, pinned: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/apps/$appId"
        return try {
            val uid = requireUserId()
            require(appId.isNotBlank()) { "App ID must not be blank for pin toggle" }
            val docRef = db.collection("users").document(uid).collection("apps").document(appId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addRevision(appId: String, instruction: String, summary: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/apps/$appId/revisions"
        return try {
            val uid = requireUserId()
            require(appId.isNotBlank()) { "App ID must not be blank" }
            val cleanInstruction = instruction.trim().take(1000)
            val cleanSummary = summary.trim().take(1000)
            require(cleanInstruction.isNotEmpty() && cleanSummary.isNotEmpty()) {
                "Revision instruction and summary must not be blank"
            }
            val revRef = db.collection("users").document(uid)
                .collection("apps").document(appId)
                .collection("revisions").document()
            docPath = revRef.path
            revRef.set(
                mapOf(
                    "userId" to uid,
                    "instruction" to cleanInstruction,
                    "summary" to cleanSummary,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteApp(appId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/apps/$appId"
        return try {
            val uid = requireUserId()
            require(appId.isNotBlank()) { "App ID must not be blank for delete" }
            val docRef = db.collection("users").document(uid).collection("apps").document(appId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
