package com.rserene.chosen.server.core.database.pool;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;

/**
 * MySQL 连接池，同样做了释放状态保护：HikariDataSource 关闭后取连接会抛出
 * IllegalStateException，这里统一转换为带明确信息的 SQLException，并支持按需重建。
 */
public class MysqlConnectionPool implements ISQLConnectionPool {
   public static final String defaultUrl = "jdbc:mysql://{0}:{1}/{2}?autoReconnect=true&useUnicode=true&amp&characterEncoding=UTF-8&useSSL=false";
   private static final String SQL_STATE_DISPOSED = "08006";
   private static final int VENDOR_CODE_DISPOSED = 9001;
   private final HikariConfig hikariConfig;
   private final boolean reopenOnDemand;
   private final AtomicBoolean disposed = new AtomicBoolean(false);
   private final AtomicBoolean closed = new AtomicBoolean(false);
   private volatile HikariDataSource dataSource;

   public MysqlConnectionPool(String ip, int port, String database, String username, String password, String url) throws ClassNotFoundException {
      this(ip, port, database, username, password, url, false);
   }

   public MysqlConnectionPool(String ip, int port, String database, String username, String password) throws ClassNotFoundException {
      this(ip, port, database, username, password, "jdbc:mysql://{0}:{1}/{2}?autoReconnect=true&useUnicode=true&amp&characterEncoding=UTF-8&useSSL=false");
   }

   public MysqlConnectionPool(
      String ip, int port, String database, String username, String password, String url, boolean reopenOnDemand
   ) throws ClassNotFoundException {
      Class.forName("com.mysql.cj.jdbc.Driver");
      String realUrl = url.replace("{0}", ip).replace("{1}", String.valueOf(port)).replace("{2}", database);
      HikariConfig config = new HikariConfig();
      config.setJdbcUrl(realUrl);
      config.setUsername(username);
      config.setPassword(password);
      config.setMaximumPoolSize(20);
      this.hikariConfig = config;
      this.reopenOnDemand = reopenOnDemand;
      this.dataSource = new HikariDataSource(config);
   }

   @Override
   public Connection getConnection() throws SQLException {
      HikariDataSource source = this.dataSource;
      if (source == null || source.isClosed() || this.disposed.get()) {
         if (this.closed.get() && !this.reopenOnDemand) {
            throw new SQLException(
               "The MySQL connection pool has been closed and no connection is available (the plugin is shutting down or has been closed).",
               SQL_STATE_DISPOSED,
               VENDOR_CODE_DISPOSED
            );
         }

         source = this.reopen();
      }

      try {
         return source.getConnection();
      } catch (IllegalStateException e) {
         throw new SQLException("The MySQL connection pool has been closed: " + e.getMessage(), SQL_STATE_DISPOSED, VENDOR_CODE_DISPOSED, e);
      }
   }

   public synchronized HikariDataSource reopen() {
      if (this.dataSource != null && !this.dataSource.isClosed() && !this.disposed.get()) {
         return this.dataSource;
      }

      LoggerProvider.getLogger().warn("The MySQL connection pool has been closed, it is being re-created on demand.");
      this.dataSource = new HikariDataSource(this.hikariConfig);
      this.disposed.set(false);
      return this.dataSource;
   }

   @Override
   public String name() {
      return "MySQL";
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

      HikariDataSource source = this.dataSource;
      if (source != null) {
         try {
            source.close();
         } catch (Exception e) {
            LoggerProvider.getLogger().warn("An exception occurred while closing the MySQL connection pool.", e);
         }
      }
   }

   @Override
   public String toString() {
      return "MysqlConnectionPool(disposed=" + this.isDisposed() + ", closed=" + this.isClosed() + ")";
   }
}
