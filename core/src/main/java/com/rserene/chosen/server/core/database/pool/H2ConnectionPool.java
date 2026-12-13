package com.rserene.chosen.server.core.database.pool;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import org.h2.jdbcx.JdbcConnectionPool;

/**
 * H2 连接池。
 *
 * <p>H2 的 {@link JdbcConnectionPool} 在 {@code dispose()} 之后调用 {@code getConnection()}
 * 会直接抛出 {@link IllegalStateException}（未经检查的异常），调用方往往来不及处理，
 * 于是在关闭阶段出现 "Connection pool has been disposed" 的堆栈。
 * 这里做了一层状态保护：
 * <ul>
 *    <li>记录连接池是否已释放、是否已被永久关闭；</li>
 *    <li>已释放且不允许重建时，抛出带明确信息的 {@link SQLException}，由上层按“数据库不可用”处理，
 *        玩家会被正常断开，而不是抛出未捕获异常；</li>
 *    <li>允许按需重建（reopenOnDemand）时，自动重新创建连接池；</li>
 *    <li>{@link #close()} 幂等，可重复调用。</li>
 * </ul>
 */
public class H2ConnectionPool implements ISQLConnectionPool {
   public static final String defaultUrl = "jdbc:h2:{0};TRACE_LEVEL_FILE=0;TRACE_LEVEL_SYSTEM_OUT=0";
   /** 连接池不可用时的 SQL 状态（connection failure）。 */
   private static final String SQL_STATE_DISPOSED = "08006";
   private static final int VENDOR_CODE_DISPOSED = 9001;
   private final String url;
   private final String user;
   private final String password;
   private final boolean reopenOnDemand;
   private final AtomicBoolean disposed = new AtomicBoolean(false);
   private final AtomicBoolean closed = new AtomicBoolean(false);
   private volatile JdbcConnectionPool cp;

   public H2ConnectionPool(File dataFolder, String user, String password) throws ClassNotFoundException {
      this(dataFolder, user, password, "jdbc:h2:{0};TRACE_LEVEL_FILE=0;TRACE_LEVEL_SYSTEM_OUT=0");
   }

   public H2ConnectionPool(File dataFolder, String user, String password, String url) throws ClassNotFoundException {
      this(dataFolder, user, password, url, false);
   }

   /**
    * @param reopenOnDemand 连接池已被释放后再次取连接时，是否自动重建连接池。
    *                       默认 false：在插件关闭后返回明确的 SQLException。
    */
   public H2ConnectionPool(File dataFolder, String user, String password, String url, boolean reopenOnDemand) throws ClassNotFoundException {
      Class.forName("org.h2.Driver");
      this.url = url.replace("{0}", dataFolder.getAbsolutePath() + File.separator + "RSLV");
      this.user = user;
      this.password = password;
      this.reopenOnDemand = reopenOnDemand;
      this.cp = this.createPool();
   }

   private JdbcConnectionPool createPool() {
      return JdbcConnectionPool.create(this.url, this.user, this.password);
   }

   @Override
   public Connection getConnection() throws SQLException {
      JdbcConnectionPool pool = this.cp;
      if (pool == null || this.disposed.get()) {
         if (this.closed.get() && !this.reopenOnDemand) {
            throw new SQLException(
               "The H2 connection pool has been disposed and no connection is available (the plugin is shutting down or has been closed).",
               SQL_STATE_DISPOSED,
               VENDOR_CODE_DISPOSED
            );
         }

         pool = this.reopen();
      }

      try {
         return pool.getConnection();
      } catch (IllegalStateException e) {
         throw new SQLException("The H2 connection pool has been disposed: " + e.getMessage(), SQL_STATE_DISPOSED, VENDOR_CODE_DISPOSED, e);
      }
   }

   /**
    * 重新创建底层连接池。仅当连接池已被释放、或尚未创建时才真正创建。
    */
   public synchronized JdbcConnectionPool reopen() {
      if (this.cp != null && !this.disposed.get()) {
         return this.cp;
      }

      LoggerProvider.getLogger().warn("The H2 connection pool has been disposed, it is being re-created on demand.");
      this.cp = this.createPool();
      this.disposed.set(false);
      return this.cp;
   }

   /** 当前仍处于打开状态的连接数，用于关闭流程的诊断日志。 */
   public int getActiveConnections() {
      JdbcConnectionPool pool = this.cp;
      return pool == null ? 0 : pool.getActiveConnections();
   }

   @Override
   public String name() {
      return "H2";
   }

   @Override
   public boolean isDisposed() {
      return this.disposed.get();
   }

   @Override
   public boolean isClosed() {
      return this.closed.get();
   }

   @Override
   public void close() {
      this.closed.set(true);
      this.dispose0();
   }

   private synchronized void dispose0() {
      if (this.disposed.getAndSet(true)) {
         return;
      }

      JdbcConnectionPool pool = this.cp;
      if (pool != null) {
         try {
            pool.dispose();
         } catch (Exception e) {
            LoggerProvider.getLogger().warn("An exception occurred while disposing the H2 connection pool.", e);
         }
      }
   }

   @Override
   public String toString() {
      return "H2ConnectionPool(disposed=" + this.isDisposed() + ", closed=" + this.isClosed() + ")";
   }
}
