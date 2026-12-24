package com.postpole.spoonfile.ui.share

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TellAFriendTest {
    private val id = "com.postpole.spoonfile"

    @Test fun text_isSentenceThenPlayLink() {
        val text = TellAFriend.text("Have a look:", id)
        assertEquals("Have a look:\n" + ShareFooter.link(id, ShareSource.TELL_A_FRIEND), text)
        assertTrue(text.contains("https://play.google.com/store/apps/details?id=$id"))
        assertTrue(text.contains("utm_campaign%3Dtell_a_friend"))
    }

    @Test fun intent_isPlainTextSend_withOnlyTheText() {
        val text = TellAFriend.text("Have a look:", id)
        val intent = TellAFriend.intent(text)
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("text/plain", intent.type)
        assertEquals(text, intent.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals(setOf(Intent.EXTRA_TEXT), intent.extras!!.keySet())
        assertNull(intent.data)
    }
}
