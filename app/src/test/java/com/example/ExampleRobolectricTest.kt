package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.domain.ExpenseCategory
import com.example.domain.GroupMember
import com.example.domain.MemberRole
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.domain.TripGroup
import com.example.domain.WalletAccountingEngine
import com.example.domain.WalletTransaction
import com.example.export.ReportExporter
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
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Friends Wallet", appName)
    }
}
