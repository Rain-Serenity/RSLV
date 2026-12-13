package com.rserene.chosen.server.api.internal.plugin;

import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
public abstract class BaseScheduler {
   /** 优雅关闭时等待运行中任务的最长时间。 */
   public static final long DEFAULT_SHUTDOWN_TIMEOUT_MILLIS = 5000L;
   /** 优雅等待超时后，强制中断再等待的时间。 */
   public static final long FORCE_SHUTDOWN_TIMEOUT_MILLIS = 2000L;
   private final AtomicInteger asyncThreadId = new AtomicInteger(0);
   private final AtomicBoolean shutdown = new AtomicBoolean(false);
   private final AtomicBoolean rejectedLogged = new AtomicBoolean(false);
   private final ScheduledThreadPoolExecutor asyncExecutor = new ScheduledThreadPoolExecutor(
      5, r -> new Thread(r, "RSLV Async #" + this.asyncThreadId.incrementAndGet())
   );

   protected BaseScheduler() {
      // 关闭后不再执行已经排队、但尚未开始的延时任务（例如延迟 3 秒的欢迎消息）。
      this.asyncExecutor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
      // 关闭后不再继续执行周期性任务。
      this.asyncExecutor.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
      // 取消的任务立即从队列中移除，避免内存与队列堆积。
      this.asyncExecutor.setRemoveOnCancelPolicy(true);
   }

   /**
    * 提交一个异步任务。
    *
    * @return true 表示任务已被接受，false 表示调度器已经关闭、任务被拒绝（不会抛出异常）。
    */
   public boolean submitAsync(Runnable runnable) {
      if (this.shutdown.get()) {
         this.logRejected();
         return false;
      }

      try {
         this.asyncExecutor.execute(runnable);
         return true;
      } catch (RejectedExecutionException e) {
         this.logRejected();
         return false;
      }
   }

   /**
    * 提交一个延时异步任务，delay 单位为毫秒。
    *
    * @return true 表示任务已被接受，false 表示调度器已经关闭、任务被拒绝。
    */
   public boolean submitAsync(Runnable runnable, long delay) {
      if (this.shutdown.get()) {
         this.logRejected();
         return false;
      }

      try {
         this.asyncExecutor.schedule(runnable, delay, TimeUnit.MILLISECONDS);
         return true;
      } catch (RejectedExecutionException e) {
         this.logRejected();
         return false;
      }
   }

   /**
    * 提交一个周期异步任务，delay 与 period 单位为毫秒。
    *
    * @return true 表示任务已被接受，false 表示调度器已经关闭、任务被拒绝。
    */
   public boolean submitAsyncTimer(Runnable runnable, long delay, long period) {
      if (this.shutdown.get()) {
         this.logRejected();
         return false;
      }

      try {
         this.asyncExecutor.scheduleAtFixedRate(runnable, delay, period, TimeUnit.MILLISECONDS);
         return true;
      } catch (RejectedExecutionException e) {
         this.logRejected();
         return false;
      }
   }

   public void runTaskAsync(Runnable runnable) {
      this.submitAsync(runnable);
   }

   public void runTaskAsync(Runnable runnable, long delay) {
      this.submitAsync(runnable, delay);
   }

   public void runTaskAsyncTimer(Runnable run, long delay, long period) {
      this.submitAsyncTimer(run, delay, period);
   }

   public boolean isShutdown() {
      return this.shutdown.get();
   }

   public boolean isTerminated() {
      return this.asyncExecutor.isTerminated();
   }

   /** 正在执行任务的线程数。 */
   public int getActiveTaskCount() {
      return this.asyncExecutor.getActiveCount();
   }

   /** 队列中尚未执行的任务数。 */
   public int getPendingTaskCount() {
      return this.asyncExecutor.getQueue().size();
   }

   public boolean awaitTermination(long timeoutMillis) throws InterruptedException {
      return this.asyncExecutor.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS);
   }

   /**
    * 优雅关闭调度线程池：
    * <ol>
    *    <li>标记为已关闭，之后所有新提交的任务都会被拒绝（而不是抛出 RejectedExecutionException）；</li>
    *    <li>取消队列中尚未开始的任务（含延时任务）；</li>
    *    <li>等待正在运行的任务结束，最多 {@value #DEFAULT_SHUTDOWN_TIMEOUT_MILLIS} 毫秒；</li>
    *    <li>超时则中断仍在运行的任务，再等待 {@value #FORCE_SHUTDOWN_TIMEOUT_MILLIS} 毫秒。</li>
    * </ol>
    */
   public synchronized void shutdown() {
      this.shutdown(DEFAULT_SHUTDOWN_TIMEOUT_MILLIS);
   }

   public synchronized void shutdown(long timeoutMillis) {
      if (!this.shutdown.compareAndSet(false, true)) {
         // 已经关闭过，仅补一次等待，保证重复调用也能等到任务真正结束。
         this.awaitQuietly(FORCE_SHUTDOWN_TIMEOUT_MILLIS);
         return;
      }

      this.asyncExecutor.shutdown();

      try {
         if (!this.asyncExecutor.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)) {
            int active = this.asyncExecutor.getActiveCount();
            List<Runnable> dropped = this.asyncExecutor.shutdownNow();
            LoggerProvider.getLogger()
               .warn(
                  String.format(
                     "The async scheduler did not stop within %d ms, %d task(s) are still running, %d queued task(s) were cancelled. Interrupting them.",
                     timeoutMillis,
                     active,
                     dropped.size()
                  )
               );
            if (!this.asyncExecutor.awaitTermination(FORCE_SHUTDOWN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
               LoggerProvider.getLogger()
                  .warn(String.format("The async scheduler is still not terminated after %d ms, giving up waiting.", FORCE_SHUTDOWN_TIMEOUT_MILLIS));
            }
         } else {
            LoggerProvider.getLogger().debug("The async scheduler has been stopped gracefully.");
         }
      } catch (InterruptedException e) {
         this.asyncExecutor.shutdownNow();
         Thread.currentThread().interrupt();
      }
   }

   private void awaitQuietly(long timeoutMillis) {
      try {
         this.asyncExecutor.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS);
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      }
   }

   private void logRejected() {
      if (this.rejectedLogged.compareAndSet(false, true)) {
         LoggerProvider.getLogger().warn("The async scheduler has been shut down, the task was rejected.");
      } else {
         LoggerProvider.getLogger().debug("The async scheduler has been shut down, the task was rejected.");
      }
   }

   protected ScheduledThreadPoolExecutor getAsyncExecutor() {
      return this.asyncExecutor;
   }

   public abstract void runTask(Runnable var1, long var2);

   public void runTask(Runnable run) {
      this.runTask(run, 0L);
   }
}
