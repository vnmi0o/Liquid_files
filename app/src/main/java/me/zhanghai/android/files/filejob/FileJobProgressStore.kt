/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filejob

import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import me.zhanghai.android.files.R

/** What one running transfer last reported. A null [fraction] means the total isn't known yet. */
data class FileJobProgress(
    val id: Int,
    val title: CharSequence,
    val detail: CharSequence?,
    val fraction: Float?,
    val startedAtMillis: Long,
    val isCancelling: Boolean = false
)

/**
 * The in-app copy of the progress notifications of copy, move, extract and compress jobs. It only
 * listens: the jobs behave the same whether or not anything observes it.
 */
object FileJobProgressStore {
    private val jobs = LinkedHashMap<Int, FileJobProgress>()

    private val mutableLiveData = MutableLiveData<List<FileJobProgress>>(emptyList())

    /** Oldest job first. */
    val liveData: LiveData<List<FileJobProgress>> = mutableLiveData

    private val mutableFinishedJobs = MutableLiveData(0)

    /** Changes whenever a job of any kind has ended. */
    val finishedJobs: LiveData<Int> = mutableFinishedJobs

    private var finishedJobCount = 0

    /** Called on the job's thread with what it has just put in its notification. */
    @Synchronized
    fun post(
        job: FileJob,
        title: CharSequence,
        detail: CharSequence?,
        max: Int,
        progress: Int,
        indeterminate: Boolean
    ) {
        val shownTitle = when (job) {
            is CopyFileJob, is MoveFileJob, is ArchiveFileJob, is SaveFileJob -> title
            // Their notification names the private cache folder as the destination.
            is OpenFileJob -> job.getPreparingTitle(job.file.fileName.toString())
            is InstallApkJob -> job.getPreparingTitle(job.file.fileName.toString())
            else -> return
        }
        val old = jobs[job.id]
        jobs[job.id] = FileJobProgress(
            job.id, shownTitle, detail,
            if (indeterminate || max <= 0) null else (progress.toFloat() / max).coerceIn(0f, 1f),
            old?.startedAtMillis ?: SystemClock.elapsedRealtime(), old?.isCancelling == true
        )
        publish()
    }

    @Synchronized
    fun remove(id: Int) {
        if (jobs.remove(id) != null) {
            publish()
        }
        mutableFinishedJobs.postValue(++finishedJobCount)
    }

    /** The same cancellation as the notification's button. */
    @MainThread
    fun cancel(id: Int) {
        synchronized(this) {
            val job = jobs[id] ?: return
            // The job takes a moment to notice; it removes itself when it has stopped.
            jobs[id] = job.copy(isCancelling = true)
            publish()
        }
        FileJobService.cancelJob(id)
    }

    private fun publish() {
        mutableLiveData.postValue(jobs.values.toList())
    }

    private fun FileJob.getPreparingTitle(fileName: String): String =
        service.getString(R.string.lf_job_progress_preparing, fileName)
}
