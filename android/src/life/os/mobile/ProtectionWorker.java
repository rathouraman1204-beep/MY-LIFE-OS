package life.os.mobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.work.*;
import java.util.concurrent.*;

public final class ProtectionWorker extends Worker {
  static final String NAME="life.os.protection.health";
  public ProtectionWorker(Context c,WorkerParameters params) { super(c,params); }

  static void schedule(Context c,boolean enabled) {
    try {
      WorkManager wm=WorkManager.getInstance(c);
      if(enabled) {
        PeriodicWorkRequest task=new PeriodicWorkRequest.Builder(ProtectionWorker.class,15,TimeUnit.MINUTES)
            .setInitialDelay(15,TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,5,TimeUnit.MINUTES).build();
        wm.enqueueUniquePeriodicWork(NAME,ExistingPeriodicWorkPolicy.KEEP,task);
      } else wm.cancelUniqueWork(NAME);
      ServiceHealthManager.watchError(c,false);
    } catch(RuntimeException e) {
      ServiceHealthManager.watchError(c,true);
      ServiceHealthManager.event(c,"Health scheduling unavailable");
    }
  }
  @Override public Result doWork() {
    FutureTask<Void> check=new FutureTask<>(()->{
      if(!isStopped()) ServiceHealthManager.periodic(getApplicationContext());
      return null;
    });
    new Handler(Looper.getMainLooper()).post(check);
    try {
      check.get(8,TimeUnit.SECONDS);
      return Result.success();
    } catch(InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } catch(ExecutionException | TimeoutException ignored) {
      // Retry transient failures at most twice before the next regular interval.
    } finally { check.cancel(false); }
    return getRunAttemptCount()<2?Result.retry():Result.failure();
  }
}
