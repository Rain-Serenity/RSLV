package com.rserene.chosen.server.core.database.pool;

import java.sql.Connection;
import java.sql.SQLException;

public interface ISQLConnectionPool {
   /**
    * 获取一个数据库连接。
    *
    * @throws SQLException 连接池已释放且不可用时，抛出带有明确信息的 SQLException，
    *                      而不是让其抛出未经检查的 IllegalStateException。
    */
   Connection getConnection() throws SQLException;

   String name();

   void close();

   /** 底层连接池是否已被释放（此时可能仍可按需重建）。 */
   boolean isDisposed();

   /** 连接池是否已被永久关闭（插件关闭流程已执行）。 */
   boolean isClosed();
}
