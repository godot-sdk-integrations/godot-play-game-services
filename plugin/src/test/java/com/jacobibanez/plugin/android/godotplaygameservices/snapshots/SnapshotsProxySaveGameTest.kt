package com.jacobibanez.plugin.android.godotplaygameservices.snapshots

import com.google.android.gms.games.SnapshotsClient
import com.google.android.gms.games.SnapshotsClient.DataOrConflict
import com.google.android.gms.games.snapshot.Snapshot
import com.google.android.gms.games.snapshot.SnapshotMetadata
import com.google.android.gms.games.snapshot.SnapshotMetadataChange
import com.google.android.gms.tasks.OnCompleteListener
import com.google.android.gms.tasks.Task
import com.jacobibanez.plugin.android.godotplaygameservices.signals.SnapshotSignals.gameSaved
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import org.godotengine.godot.Godot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SnapshotsProxySaveGameTest {

    private val godot = mockk<Godot>(relaxed = true)
    private val client = mockk<SnapshotsClient>(relaxed = true)
    private val snapshot = mockk<Snapshot>(relaxed = true)
    private val emitted = mutableListOf<List<Any?>>()

    /** The commit: its listener runs only when [finishCommit] is called, as Play Games answers later. */
    private val commitListener = slot<OnCompleteListener<SnapshotMetadata>>()
    private val commitTask = mockk<Task<SnapshotMetadata>>()

    @Before
    fun setUp() {
        every { snapshot.snapshotContents.writeBytes(any()) } returns true
        every { client.commitAndClose(snapshot, any<SnapshotMetadataChange>()) } returns commitTask
        every { commitTask.addOnCompleteListener(capture(commitListener)) } returns commitTask
    }

    @After
    fun tearDown() = unmockkAll()

    private fun opened(dataOrConflict: DataOrConflict<Snapshot>?, error: Exception? = null) {
        val openTask = mockk<Task<DataOrConflict<Snapshot>>>()
        every { openTask.isSuccessful } returns (error == null)
        every { openTask.exception } returns error
        if (dataOrConflict != null) every { openTask.result } returns dataOrConflict
        every { openTask.addOnCompleteListener(any<OnCompleteListener<DataOrConflict<Snapshot>>>()) } answers {
            firstArg<OnCompleteListener<DataOrConflict<Snapshot>>>().onComplete(openTask)
            openTask
        }
        every { client.open("save", true, any<Int>()) } returns openTask
    }

    private fun openedSnapshot(): DataOrConflict<Snapshot> {
        val dataOrConflict = mockk<DataOrConflict<Snapshot>>()
        every { dataOrConflict.isConflict } returns false
        every { dataOrConflict.data } returns snapshot
        return dataOrConflict
    }

    private fun finishCommit(successful: Boolean) {
        every { commitTask.isSuccessful } returns successful
        every { commitTask.exception } returns if (successful) null else RuntimeException("offline")
        commitListener.captured.onComplete(commitTask)
    }

    private fun save() = SnapshotsProxy(godot, client) { signal, args -> emitted.add(listOf(signal) + args) }
        .saveGame("save", "desc", byteArrayOf(1, 2), 0L, 5L)

    private fun savedSignals() = emitted.filter { it[0] == gameSaved }

    @Test
    fun `gameSaved waits for the commit to finish`() {
        opened(openedSnapshot())
        save()
        assertTrue("nothing is reported while the commit runs", savedSignals().isEmpty())
        finishCommit(true)
        assertEquals(listOf(listOf(gameSaved, true, "save", "desc")), savedSignals())
    }

    @Test
    fun `a failed commit reports gameSaved false`() {
        opened(openedSnapshot())
        save()
        finishCommit(false)
        assertEquals(listOf(listOf(gameSaved, false, "save", "desc")), savedSignals())
    }

    @Test
    fun `a snapshot that cannot be opened reports gameSaved false`() {
        opened(null, RuntimeException("network"))
        save()
        assertEquals(listOf(listOf(gameSaved, false, "save", "desc")), savedSignals())
        verify(exactly = 0) { client.commitAndClose(any(), any()) }
    }

    @Test
    fun `data that cannot be written is discarded and reports gameSaved false`() {
        every { snapshot.snapshotContents.writeBytes(any()) } returns false
        opened(openedSnapshot())
        save()
        assertEquals(listOf(listOf(gameSaved, false, "save", "desc")), savedSignals())
        verify { client.discardAndClose(snapshot) }
        verify(exactly = 0) { client.commitAndClose(any(), any()) }
    }
}
