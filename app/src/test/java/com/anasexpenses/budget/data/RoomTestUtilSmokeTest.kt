package com.anasexpenses.budget.data

import com.anasexpenses.budget.data.local.entity.AccountKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Smoke test for [BaseRepoTest] + [Builders]. If this fails, every other repo test on the
 * same scaffolding will too — so it earns its keep as a sentinel.
 */
class RoomTestUtilSmokeTest : BaseRepoTest() {

    @Test
    fun inMemoryRoom_canRoundTripACycleAndACategory() = runTest {
        val cycleId = db.cycleDao().insert(Builders.cycle())
        val catId = db.categoryDao().insert(Builders.category(cycleId = cycleId, name = "Groceries"))

        val readBack = db.categoryDao().getById(catId)
        assertNotNull(readBack)
        assertEquals("Groceries", readBack!!.name)
        assertEquals(cycleId, readBack.cycleId)
    }

    @Test
    fun inMemoryRoom_canRoundTripAnAccountAndIdentifier() = runTest {
        val accId = db.accountDao().insert(
            Builders.account(name = "Arab Bank Visa", kind = AccountKind.CARD),
        )
        db.accountIdentifierDao().insertReplace(
            Builders.accountIdentifier(accountId = accId, identifier = "1234"),
        )

        val resolved = db.accountIdentifierDao().getByIdentifier("1234")
        assertNotNull(resolved)
        assertEquals(accId, resolved!!.accountId)
    }
}
