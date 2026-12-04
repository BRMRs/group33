package com.group33.medicationreminder.integration

import com.group33.shared.contract.CareRelationshipStatus
import com.group33.shared.contract.CareRelationshipView
import com.group33.shared.model.User
import com.group33.shared.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Test

class TargetRelationshipRevocationTest {
    private val caregiver = User("caregiver", "Fictional caregiver", UserRole.CAREGIVER)
    private fun relationship(id: String, elderId: String) = CareRelationshipView(
        id, elderId, caregiver.id, User(elderId, "Fictional $elderId", UserRole.ELDER), caregiver,
        CareRelationshipStatus.ACTIVE, 1,
    )

    @Test fun `denied Records read revokes only that Elder context so the old name cannot remain`() {
        val denied = relationship("relationship-a", "elder-a")
        val other = relationship("relationship-b", "elder-b")

        val result = relationshipsAfterTargetDenial(
            listOf(denied, other), caregiver.id, denied.elderId, revokedAtEpochMillis = 99,
        )

        assertEquals(CareRelationshipStatus.REVOKED, result.single { it.id == denied.id }.status)
        assertEquals(99L, result.single { it.id == denied.id }.revokedAtEpochMillis)
        assertEquals(other, result.single { it.id == other.id })
    }
}
