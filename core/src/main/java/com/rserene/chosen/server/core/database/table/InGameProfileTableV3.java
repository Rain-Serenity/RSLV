package com.rserene.chosen.server.core.database.table;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.util.ValueUtil;
import com.rserene.chosen.server.core.database.SQLManager;

/** 游戏内档案：UUID 与当前占用名称。 */
public class InGameProfileTableV3 {
   private static final String FIELD_IN_GAME_UUID = "in_game_uuid";
   private static final String FIELD_CURRENT_USERNAME_LOWER_CASE = "current_username_lower_case";
   private static final String FIELD_CURRENT_USERNAME_ORIGINAL = "current_username_original";
   private final SQLManager sqlManager;
   private final String tableName;
   private final String tableNameV2;

   public InGameProfileTableV3(SQLManager sqlManager, String tableName, String tableNameV2) {
      this.sqlManager = sqlManager;
      this.tableName = tableName;
      this.tableNameV2 = tableNameV2;
   }

   public void init(Connection connection) throws SQLException {
      String sql = String.format(
         "CREATE TABLE IF NOT EXISTS %s ( %s BINARY(16) NOT NULL, %s VARCHAR(64) DEFAULT NULL, %s VARCHAR(64) DEFAULT NULL, CONSTRAINT IGPT_V3_PR PRIMARY KEY ( %s ), CONSTRAINT IGPT_V3_UN UNIQUE ( %s ))",
         this.tableName,
         FIELD_IN_GAME_UUID,
         FIELD_CURRENT_USERNAME_LOWER_CASE,
         FIELD_CURRENT_USERNAME_ORIGINAL,
         FIELD_IN_GAME_UUID,
         FIELD_CURRENT_USERNAME_LOWER_CASE
      );

      try (PreparedStatement preparedStatement = connection.prepareStatement(sql)) {
         preparedStatement.executeUpdate();
      }

      if (this.count(connection, this.tableName) != 0 || this.count(connection, this.tableNameV2) == 0) {
         return;
      }

      LoggerProvider.getLogger().info("Updating in game profile data...");
      int migrated = 0;
      String select = String.format("SELECT in_game_uuid, current_username FROM %s", this.tableNameV2);
      String insert = String.format(
         "INSERT INTO %s (%s, %s) VALUES (?, ?)", this.tableName, FIELD_IN_GAME_UUID, FIELD_CURRENT_USERNAME_LOWER_CASE
      );

      try (
         PreparedStatement statement = connection.prepareStatement(select);
         ResultSet resultSet = statement.executeQuery();
      ) {
         while (resultSet.next()) {
            try (PreparedStatement insertStatement = connection.prepareStatement(insert)) {
               insertStatement.setBytes(1, resultSet.getBytes(1));
               String username = resultSet.getString(2);
               insertStatement.setString(2, username == null ? null : username.toLowerCase(Locale.ROOT));
               insertStatement.executeUpdate();
               migrated++;
            }
         }
      }

      LoggerProvider.getLogger().info("Updated in game profile data, total " + migrated + ".");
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

   public UUID getInGameUUIDIgnoreCase(String currentUsername) throws SQLException {
      String sql = String.format(
         "SELECT %s FROM %s WHERE %s = ? LIMIT 1", FIELD_IN_GAME_UUID, this.tableName, FIELD_CURRENT_USERNAME_LOWER_CASE
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setString(1, currentUsername.toLowerCase(Locale.ROOT));

         try (ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
               return null;
            }

            byte[] bytes = resultSet.getBytes(1);
            return bytes == null ? null : ValueUtil.bytesToUuid(bytes);
         }
      }
   }

   public boolean dataExists(UUID inGameUUID) throws SQLException {
      String sql = String.format("SELECT 1 FROM %s WHERE %s = ? LIMIT 1", this.tableName, FIELD_IN_GAME_UUID);

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setBytes(1, ValueUtil.uuidToBytes(inGameUUID));

         try (ResultSet resultSet = statement.executeQuery()) {
            return resultSet.next();
         }
      }
   }

   public String getUsername(UUID inGameUUID) throws SQLException {
      String sql = String.format(
         "SELECT %s FROM %s WHERE %s = ? LIMIT 1", FIELD_CURRENT_USERNAME_ORIGINAL, this.tableName, FIELD_IN_GAME_UUID
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setBytes(1, ValueUtil.uuidToBytes(inGameUUID));

         try (ResultSet resultSet = statement.executeQuery()) {
            return resultSet.next() ? resultSet.getString(1) : null;
         }
      }
   }

   public void updateUsername(UUID inGameUUID, String currentUsername) throws SQLException {
      String sql = String.format(
         "UPDATE %s SET %s = ?, %s = ? WHERE %s = ? LIMIT 1",
         this.tableName,
         FIELD_CURRENT_USERNAME_LOWER_CASE,
         FIELD_CURRENT_USERNAME_ORIGINAL,
         FIELD_IN_GAME_UUID
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setString(1, currentUsername.toLowerCase(Locale.ROOT));
         statement.setString(2, currentUsername);
         statement.setBytes(3, ValueUtil.uuidToBytes(inGameUUID));
         statement.executeUpdate();
      }
   }

   public void insertNewData(UUID inGameUUID, String currentUsername) throws SQLException {
      String sql = String.format(
         "INSERT INTO %s (%s, %s, %s) VALUES (?, ?, ?)",
         this.tableName,
         FIELD_IN_GAME_UUID,
         FIELD_CURRENT_USERNAME_LOWER_CASE,
         FIELD_CURRENT_USERNAME_ORIGINAL
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setBytes(1, ValueUtil.uuidToBytes(inGameUUID));
         statement.setString(2, currentUsername.toLowerCase(Locale.ROOT));
         statement.setString(3, currentUsername);
         statement.executeUpdate();
      }
   }

   public int eraseUsername(String currentUsername) throws SQLException {
      String sql = String.format(
         "UPDATE %s SET %s = NULL, %s = NULL WHERE %s = ? LIMIT 1",
         this.tableName,
         FIELD_CURRENT_USERNAME_LOWER_CASE,
         FIELD_CURRENT_USERNAME_ORIGINAL,
         FIELD_CURRENT_USERNAME_LOWER_CASE
      );

      try (
         Connection connection = this.sqlManager.getPool().getConnection();
         PreparedStatement statement = connection.prepareStatement(sql)
      ) {
         statement.setString(1, currentUsername.toLowerCase(Locale.ROOT));
         return statement.executeUpdate();
      }
   }
}
