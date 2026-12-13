package com.rserene.chosen.server.core.database;

import java.sql.Connection;
import java.sql.SQLException;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.util.ValueUtil;
import com.rserene.chosen.server.core.configuration.SqlConfig;
import com.rserene.chosen.server.core.database.pool.H2ConnectionPool;
import com.rserene.chosen.server.core.database.pool.ISQLConnectionPool;
import com.rserene.chosen.server.core.database.pool.MysqlConnectionPool;
import com.rserene.chosen.server.core.database.table.InGameProfileTableV3;
import com.rserene.chosen.server.core.database.table.UserDataTableV3;
import com.rserene.chosen.server.core.main.RSLVCore;

public class SQLManager {
   private final RSLVCore core;
   private volatile ISQLConnectionPool pool;
   private volatile boolean closed;
   private InGameProfileTableV3 inGameProfileTable;
   private UserDataTableV3 userDataTable;

   public SQLManager(RSLVCore core) {
      this.core = core;
   }

   public void init() throws SQLException, ClassNotFoundException {
      this.closed = false;
      SqlConfig sqlConfig = this.core.getPluginConfig().getSqlConfig();
      if (sqlConfig.getBackend() == SqlConfig.SqlBackend.MYSQL) {
         this.pool = new MysqlConnectionPool(
            sqlConfig.getIp(),
            sqlConfig.getPort(),
            sqlConfig.getDatabase(),
            sqlConfig.getUsername(),
            sqlConfig.getPassword(),
            ValueUtil.isEmpty(sqlConfig.getConnectUrl())
               ? "jdbc:mysql://{0}:{1}/{2}?autoReconnect=true&useUnicode=true&amp&characterEncoding=UTF-8&useSSL=false"
               : sqlConfig.getConnectUrl()
         );
      } else if (sqlConfig.getBackend() == SqlConfig.SqlBackend.H2) {
         this.pool = new H2ConnectionPool(
            this.core.getPlugin().getDataFolder(),
            sqlConfig.getUsername(),
            sqlConfig.getPassword(),
            ValueUtil.isEmpty(sqlConfig.getConnectUrl()) ? "jdbc:h2:{0};TRACE_LEVEL_FILE=0;TRACE_LEVEL_SYSTEM_OUT=0" : sqlConfig.getConnectUrl()
         );
      } else {
         throw new UnsupportedOperationException("Database type Unknown.");
      }

      String tablePrefix = sqlConfig.getTablePrefix() + "_";
      this.userDataTable = new UserDataTableV3(this, tablePrefix + "user_data_v3", tablePrefix + "user_data_v2");
      this.inGameProfileTable = new InGameProfileTableV3(this, tablePrefix + "in_game_profile_v3", tablePrefix + "in_game_profile_v2");

      try (Connection connection = this.pool.getConnection()) {
         connection.setAutoCommit(false);
         this.userDataTable.init(connection);
         this.inGameProfileTable.init(connection);
         connection.commit();
      }
   }

   /**
    * 关闭数据库连接池。
    *
    * <p>调用方（RSLVCore.close）必须保证在此之前已经停止调度线程池并等待所有异步数据库任务结束。
    */
   public void close() {
      this.closed = true;
      ISQLConnectionPool pool = this.pool;
      if (pool != null) {
         try {
            pool.close();
            LoggerProvider.getLogger().debug(String.format("The %s connection pool has been disposed.", pool.name()));
         } catch (Exception e) {
            LoggerProvider.getLogger().error("An exception occurred while closing the database connection pool.", e);
         }
      }
   }

   public boolean isClosed() {
      return this.closed;
   }

   @Generated
   public RSLVCore getCore() {
      return this.core;
   }

   @Generated
   public ISQLConnectionPool getPool() {
      return this.pool;
   }

   @Generated
   public InGameProfileTableV3 getInGameProfileTable() {
      return this.inGameProfileTable;
   }

   @Generated
   public UserDataTableV3 getUserDataTable() {
      return this.userDataTable;
   }
}
