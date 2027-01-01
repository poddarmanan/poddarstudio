package com.poddars.studio;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** The safety net: about every 15 minutes it makes sure that the live connection (LiveService) is there, and looks itself if it is not. */
public class LookJob extends JobService {
    private static final int ID = 2701;
    static void plan(Context c) {
        JobScheduler s = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        for (JobInfo j : s.getAllPendingJobs()) if (j.getId() == ID) return;
        s.schedule(new JobInfo.Builder(ID, new ComponentName(c, LookJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15 * 60 * 1000L).setPersisted(true).build());
    }
    @Override
    public boolean onStartJob(JobParameters p) {
        new Thread(() -> { Context c = getApplicationContext(); if (System.currentTimeMillis() - Look.heard > 4 * 60000L) { LiveService.start(c); LiveService.kick(); Look.run(c, 0); } jobFinished(p, false); }).start();
        return true;
    }
    @Override
    public boolean onStopJob(JobParameters p) { return false; }
}
