package io.github.temenossavant.lattice.data

import io.github.temenossavant.lattice.core.model.BarcodeFormat
import io.github.temenossavant.lattice.core.model.Category

/**
 * What you were typing on the add/edit screen, kept in memory only (never written to disk) so
 * leaving the app, an auto-lock, or a trip to the NFC/camera screen doesn't throw it away.
 * Dropped after [MAX_AGE_MS] or when you save or go back.
 */
class EditDraft(
    val existingId: String?,
    val category: Category,
    val id: String,
    val values: Map<String, String>,
    val color: Long,
    val photo: String,
    val format: BarcodeFormat?,
    /** Drafts made in the decoy wallet only reopen there, and vice versa. */
    val decoy: Boolean,
    val savedAt: Long = System.currentTimeMillis(),
) {
    val route get() = if (existingId != null) "edit?id=$existingId" else "edit?cat=${category.name}"
    val fresh get() = System.currentTimeMillis() - savedAt < MAX_AGE_MS
    fun matches(existingId: String?, category: Category, decoy: Boolean) =
        fresh && this.decoy == decoy && this.existingId == existingId && this.category == category

    companion object {
        const val MAX_AGE_MS = 15 * 60_000L
    }
}
