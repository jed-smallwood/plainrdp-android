package io.github.jed_smallwood.plainrdp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class RetriesTest {
    private fun Retries.nextElsewhere() = CompletableFuture<Boolean>().also { answer ->
        thread { answer.complete(next(first = true)) }
    }

    private fun CompletableFuture<Boolean>.soon() = get(5, TimeUnit.SECONDS)

    @Test
    fun givesUpInTheEnd() {
        val retries = Retries(listOf(0, 1, 1))
        assertEquals(listOf(true, true, true, false), List(4) { retries.next(first = it == 0) })
        assertTrue("starts afresh the next time", retries.next(first = true))
    }

    @Test
    fun waitsBetweenTries() {
        val retries = Retries(listOf(0, 50))
        retries.next(first = true)
        val start = System.nanoTime()
        assertTrue(retries.next(first = false))
        assertTrue(System.nanoTime() - start >= 50_000_000)
    }

    @Test
    fun waitsWhileOutOfSight() {
        val retries = Retries(listOf(0))
        retries.setVisible(false)
        val answer = retries.nextElsewhere()
        Thread.sleep(50)
        assertFalse(answer.isDone)
        retries.setVisible(true)
        assertTrue(answer.soon())
    }

    @Test
    fun comingBackStartsAfresh() {
        val retries = Retries(listOf(0))
        assertTrue(retries.next(first = true))
        retries.setVisible(false)
        retries.setVisible(true)
        assertTrue(retries.next(first = false))
        assertFalse(retries.next(first = false))
    }

    @Test
    fun stoppingEndsTheWait() {
        val retries = Retries(listOf(60_000))
        val answer = retries.nextElsewhere()
        retries.stop()
        assertFalse(answer.soon())
    }
}
