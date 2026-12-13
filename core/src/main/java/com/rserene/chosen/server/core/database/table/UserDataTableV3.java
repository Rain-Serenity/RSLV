package com.rserene.chosen.server.core.database.table;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.util.ValueUtil;
import com.rserene.chosen.server.core.database.SQLManager;

/** 在线档案（online_uuid + service_id）与游戏内档案的绑定关系。 */
public class UserDataTableV3 {
   private static final String FIELD_ONLINE_UUID = "online_uuid";
   private static final String FIELD_ONLINE_NAME = "online_name";
   private static final String FIELD_SERVICE_ID = "service_id";
   private static final String FIELD_IN_GAME_PROFILE_UUID = "in_game_profile_uuid";
   private final SQLManager sqlManager;
   private final String tableName;
   private final String tableNameV2;

   public UserDataTableV3(SQLManager sqlManager, String tableName, String tableNameV2) {
      this.sqlManager = sqlManager;
      this.tableName = tableName;
      this.tableNameV2 = tableNameV2;
   }

   public void init(Connection connection) throws SQLException {
      String sql = String.format(
         "CREATE TABLE IF NOT EXISTS %s ( %s BINARY(16) NOT NULL, %s INTEGER NOT NULL, %s VARCHAR(64) DEFAULT NULL, %s BINARY(16) DEFAULT NULL, PRIMARY KEY ( %s, %s ))",
         this.tableName,
         FIELD_ONLINE_UUID,
         FIELD_SERVICE_ID,
         FIELD_ONLINE_NAME,
         FIELD_IN_GAME_PROFILE_UUID,
         FIELD_ONLINE_UUID,
         FIELD_SERVICE_ID
      );

      try (PreparedStatement preparedStatement = connection.prepareStatement(sql)) {
         preparedStatement.executeUpdate();
      }

      if (this.count(connection, this.tableName) != 0 || this.count(connection, this.tableNameV2) == 0) {
         return;
      }

      LoggerProvider.getLogger().info("Updating user data...");
      int migrated = 0;
      String select = String.format("SELECT online_uuid, yggdrasil_id, in_game_profile_uuid FROM %s", this.tableNameV2);
      String insert = String.format(
         "INSERT INTO %s (%s, %s, %s) VALUES (?, ?, ?)",
         this.tableName,
         FIELD_ONLINE_UUID,
         FIELD_SERVICE_ID,
         FIELD_IN_GAME_PROFILE_UUID
      );

      try (
         PreparedStatement statement = connection.prepareStatement(select);
         ResultSet resultSet = statement.executeQuery();
      ) {
         while (resultSet.next()) {
            try (PreparedStatement insertStatement = connection.prepareStatement(insert)) {
               insertStatement.setBytes(1, resultSet.getBytes(1));
               insertStatement.setInt(2, resultSet.getBytes(2)[0]);
               insertStatement.setBytes(3, resultSet.getBytes(3));
               insertStatement.executeUpdate();
               migrated++;
            }
         }
      }

      LoggerProvider.getLogger().info("Updated user data, total " + migrated + ".");
   }

   private int count(Connection connection, String table) {
      try (
         PreparedStatement statement = connection.prepareStatement("SELECT COUNT(0) FROM " + table);
         ResultSet resultSet = statement.executeQuery();
      ) {
         resultSet.next();
         return resultSet.getInt(1);
      } catch (SQLException e) {
         return 0;
      }
   }

   public boolean dataExists(UUID onlineUUID, int serviceId) throws SQLException {
      String sql = String.format(
         "SELECT 1 FROM %s WHERE %s = ? AND %s = ? LIMIT 1", this.tableName, FIELD_ONLINE_UUID, FIELD_SERVICE_ID
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setBytes(1, ValueUtil.uuidToBytes(onlineUUID));
         statement.setInt(2, serviceId);

         try (ResultSet resultSet = statement.executeQuery()) {
            return resultSet.next();
         }
      }
   }

   public int insertNewData(UUID onlineUUID, int serviceId, String onlineName, UUID inGameUUID) throws SQLException {
      String sql = String.format(
         "INSERT INTO %s (%s, %s, %s, %s) VALUES (?, ?, ?, ?)",
         this.tableName,
         FIELD_ONLINE_UUID,
         FIELD_SERVICE_ID,
         FIELD_ONLINE_NAME,
         FIELD_IN_GAME_PROFILE_UUID
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setBytes(1, ValueUtil.uuidToBytes(onlineUUID));
         statement.setInt(2, serviceId);
         statement.setString(3, onlineName);
         if (inGameUUID == null) {
            statement.setNull(4, -2);
         } else {
            statement.setBytes(4, ValueUtil.uuidToBytes(inGameUUID));
         }

         return statement.executeUpdate();
      }
   }

   public String getOnlineName(UUID onlineUUID, int serviceId) throws SQLException {
      String sql = String.format(
         "SELECT %s FROM %s WHERE %s = ? AND %s = ? LIMIT 1", FIELD_ONLINE_NAME, this.tableName, FIELD_ONLINE_UUID, FIELD_SERVICE_ID
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setBytes(1, ValueUtil.uuidToBytes(onlineUUID));
         statement.setInt(2, serviceId);

         try (ResultSet resultSet = statement.executeQuery()) {
            return resultSet.next() ? resultSet.getString(1) : null;
         }
      }
   }

   public void setOnlineName(UUID onlineUUID, int serviceId, String onlineName) throws SQLException {
      String sql = String.format(
         "UPDATE %s SET %s = ? WHERE %s = ? AND %s = ? LIMIT 1",
         this.tableName,
         FIELD_ONLINE_NAME,
         FIELD_ONLINE_UUID,
         FIELD_SERVICE_ID
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setString(1, onlineName);
         statement.setBytes(2, ValueUtil.uuidToBytes(onlineUUID));
         statement.setInt(3, serviceId);
         statement.executeUpdate();
      }
   }

   public UUID getInGameUUID(UUID onlineUUID, int serviceId) throws SQLException {
      String sql = String.format(
         "SELECT %s FROM %s WHERE %s = ? AND %s = ? LIMIT 1",
         FIELD_IN_GAME_PROFILE_UUID,
         this.tableName,
         FIELD_ONLINE_UUID,
         FIELD_SERVICE_ID
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setBytes(1, ValueUtil.uuidToBytes(onlineUUID));
         statement.setInt(2, serviceId);

         try (ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
               return null;
            }

            byte[] bytes = resultSet.getBytes(1);
            return bytes == null ? null : ValueUtil.bytesToUuid(bytes);
         }
      }
   }

   public int setInGameUUID(UUID onlineUUID, int serviceId, UUID newInGameUUID) throws SQLException {
      String sql = String.format(
         "UPDATE %s SET %s = ? WHERE %s = ? AND %s = ? LIMIT 1",
         this.tableName,
         FIELD_IN_GAME_PROFILE_UUID,
         FIELD_ONLINE_UUID,
         FIELD_SERVICE_ID
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setBytes(1, ValueUtil.uuidToBytes(newInGameUUID));
         statement.setBytes(2, ValueUtil.uuidToBytes(onlineUUID));
         statement.setInt(3, serviceId);
         return statement.executeUpdate();
      }
   }

   public Set<Integer> getOnlineServiceIds(UUID inGameUUID) throws SQLException {
      String sql = String.format("SELECT %s FROM %s WHERE %s = ?", FIELD_SERVICE_ID, this.tableName, FIELD_IN_GAME_PROFILE_UUID);
      Set<Integer> result = new HashSet<>();

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setBytes(1, ValueUtil.uuidToBytes(inGameUUID));

         try (ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
               result.add(resultSet.getInt(1));
            }
         }
      }

      return Collections.unmodifiableSet(result);
   }
}
