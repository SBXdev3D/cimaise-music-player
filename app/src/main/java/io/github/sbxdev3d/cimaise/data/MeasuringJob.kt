package io.github.sbxdev3d.cimaise.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import io.github.sbxdev3d.cimaise.CimaiseApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val ID = 1

/** Android stops the work after ten minutes, and then waits longer each time before it goes on. */
private const val AT_ONCE_MS = 8 * 60_000L

/** Started by Android while the phone charges, to listen to the tracks: for their [Loudness], and their [SoundPrints]. */
class MeasuringJob : JobService() {

    private var work: Job? = null

    @Volatile
    private var isStopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as CimaiseApp
        isStopped = false
        work = app.scope.launch {
            var isDone = true
            try {
                isDone = withTimeoutOrNull(AT_ONCE_MS) {
                    if (app.settings.sound.value.sameVolume) app.measureLoudness()
                    app.listenToTracks()
                } != null
            } finally {
                if (!isStopped) {
                    jobFinished(params, false)
                    if (!isDone) schedule(app)
                }
            }
        }
        return true
    }

    /** Unplugged, or Android wants a pause. What was measured is kept, and the rest comes later. */
    override fun onStopJob(params: JobParameters): Boolean {
        isStopped = true
        work?.cancel()
        return true
    }

    companion object {
        fun plan(context: Context) {
            // Planning it again would stop the one that runs.
            if (context.getSystemService(JobScheduler::class.java).getPendingJob(ID) == null) schedule(context)
        }

        private fun schedule(context: Context) {
            context.getSystemService(JobScheduler::class.java).schedule(
                JobInfo.Builder(ID, ComponentName(context, MeasuringJob::class.java)).setRequiresCharging(true).build(),
            )
        }

        fun cancel(context: Context) = context.getSystemService(JobScheduler::class.java).cancel(ID)
    }
}
