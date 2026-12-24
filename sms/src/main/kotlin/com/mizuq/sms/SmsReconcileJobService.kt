package com.mizuq.sms

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Periodic reconciliation job using platform `JobScheduler` (no WorkManager dependency, no
 * `ACCESS_NETWORK_STATE`, no `RECEIVE_BOOT_COMPLETED`, and zero SMS content stored in job extras).
 */
class SmsReconcileJobService : JobService() {
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val provider = applicationContext as? SmsRuntimeProvider ?: return false
        if (!SmsPermissionHelper.hasReadSmsPermission(applicationContext)) return false
        activeJob =
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val runtime = provider.provideSmsRuntime()
                    SmsInboxImporter(applicationContext, runtime).scanInbox(fullImport = false)
                } finally {
                    jobFinished(params, false)
                }
            }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        return true
    }

    companion object {
        private const val JOB_ID = 4107
        private const val INTERVAL_MILLIS = 6L * 60L * 60L * 1000L

        fun schedulePeriodic(context: Context) {
            if (!SmsPermissionHelper.hasReadSmsPermission(context)) return
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val info =
                JobInfo
                    .Builder(JOB_ID, ComponentName(context, SmsReconcileJobService::class.java))
                    .setPeriodic(INTERVAL_MILLIS)
                    .setRequiresBatteryNotLow(true)
                    .build()
            scheduler.schedule(info)
        }
    }
}
