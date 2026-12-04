package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.VaultMediaRepository
import com.example.domain.CalcOperator
import com.example.domain.CalculatorEngine
import com.example.domain.CalculatorState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `default launcher app name is Calculator`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Calculator", appName)
    }

    @Test
    fun `calculator arithmetic and pin candidate work cleanly`() {
        var state = CalculatorState()
        state = CalculatorEngine.onDigit(state, '1')
        state = CalculatorEngine.onDigit(state, '2')
        state = CalculatorEngine.onDigit(state, '3')
        state = CalculatorEngine.onDigit(state, '4')
        assertEquals("1234", state.rawPinCandidate)

        state = CalculatorEngine.onOperator(state, CalcOperator.ADD)
        assertEquals("", state.rawPinCandidate)

        state = CalculatorEngine.onDigit(state, '6')
        state = CalculatorEngine.onEquals(state)
        assertEquals("1240", state.displayText)

        state = CalculatorEngine.onOperator(state, CalcOperator.DIVIDE)
        state = CalculatorEngine.onDigit(state, '0')
        state = CalculatorEngine.onEquals(state)
        assertTrue(state.isError)
        assertTrue(state.errorReasonDivZero)
    }

    @Test
    fun `vault folder create rename and delete persist cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = VaultMediaRepository(context)

        val created = repo.createFolder("Tax Docs").getOrThrow()
        assertEquals("Tax Docs", created.name)

        val renamed = repo.renameFolder(created.id, "Private Docs").getOrThrow()
        assertEquals("Private Docs", renamed.name)

        val snapshotAfterRename = repo.loadSnapshot(forceReload = true)
        assertTrue(snapshotAfterRename.folders.any { it.id == created.id && it.name == "Private Docs" })

        val snapshotAfterDelete = repo.deleteFolder(created.id)
        assertTrue(snapshotAfterDelete.folders.none { it.id == created.id })
    }
}
