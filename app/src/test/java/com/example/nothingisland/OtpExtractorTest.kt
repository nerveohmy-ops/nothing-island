package com.example.nothingisland

import com.example.nothingisland.util.OtpExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtpExtractorTest {

    @Test
    fun extractsRussianAndEnglishOtpCodes() {
        assertEquals(
            "482910",
            OtpExtractor.extractOtpCode("Nothing Bank", "Код подтверждения входа: 482910. Никому не сообщайте.")
        )
        assertEquals(
            "123456",
            OtpExtractor.extractOtpCode("Auth", "Your verification code is 123-456")
        )
        assertEquals(
            "9041",
            OtpExtractor.extractOtpCode("SMS", "PIN code: 9041 to confirm")
        )
        assertEquals(
            "87654321",
            OtpExtractor.extractOtpCode("2FA", "Security code 87654321", "")
        )
        assertEquals(
            "771204",
            OtpExtractor.extractOtpCode("Telegram", "Login code", "Ваш одноразовый пароль: 771 204")
        )
    }

    @Test
    fun ignoresPricesTimesAndNonOtpMessages() {
        assertNull(OtpExtractor.extractOtpCode("Bank", "Покупка 1500 ₽ по карте *4829 выполнена"))
        assertNull(OtpExtractor.extractOtpCode("Calendar", "Напоминание: созвон в 14:30"))
        assertNull(OtpExtractor.extractOtpCode("Delivery", "Заказ № 482910 передан курьеру"))
    }
}
