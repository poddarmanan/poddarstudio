package com.poddars.studio;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Android wakes this about every 15 minutes, also after a restart of the phone. It takes a second or two. */
public class LookJob extends JobService {
    private static final int ID = 2701;
    static void plan(Context c) {
        JobScheduler s = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        for (JobInfo j : s.getAllPendingJobs()) if (j.getId() == ID) return;
        s.schedule(new JobInfo.Builder(ID, new ComponentName(c, LookJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15 * 60 * 1000L).setPersisted(true).build());
    }
    @Override
    public boolean onStartJob(JobParameters p) {
        new Thread(() -> { Look.run(getApplicationContext()); jobFinished(p, false); }).start();
        return true;
    }
    @Override
    public boolean onStopJob(JobParameters p) { return false; }
}
