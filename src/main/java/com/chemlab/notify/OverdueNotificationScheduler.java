package com.chemlab.notify;

import com.chemlab.dao.NotificationDao;
import com.chemlab.deploy.AppLog;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Runs overdue-notification generation periodically while the app is open. */
public final class OverdueNotificationScheduler {

    private static ScheduledExecutorService executor;

    private OverdueNotificationScheduler() {
    }

    public static synchronized void start() {
        if (executor != null) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "chemlab-overdue-notifications");
            thread.setDaemon(true);
            return thread;
        });
        Runnable task = () -> {
            try {
                NotificationDao.syncOverdueNotifications();
            } catch (Exception error) {
                AppLog.error("Overdue notification sync failed", error);
            }
        };
        // Run once on startup (catch up after a closed application) and then daily.
        executor.schedule(task, 5, TimeUnit.SECONDS);
        executor.scheduleAtFixedRate(task, 1, 1, TimeUnit.DAYS);
    }

    public static synchronized void stop() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }
}
