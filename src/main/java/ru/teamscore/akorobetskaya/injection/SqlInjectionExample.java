package ru.teamscore.akorobetskaya.injection;

import java.sql.*;

/**
 * Пример демонстрирует, как в необработанный запрос может
 * быть выполнена SQL-инъекция с:
 * - доступом к ограниченным данным
 * - удалением важных данных
 */
public class SqlInjectionExample {
    static String dbURL = "jdbc:postgresql://localhost:5432/users?user=postgres&password=postgres";

    public static void main(String[] args) {
        try (Connection connection = DriverManager.getConnection(dbURL)) {
            // создаем таблицу заново, т.к. дальше она будет удалена
            Statement createTableStatement = connection.createStatement();
            createTableStatement.executeUpdate("""
                    create table users (
                        id bigserial primary key,
                        name varchar(255) not null,
                        some_secret_info text null
                    )
                    """);
            System.out.println("Table user created");
            // заполняем данными
            Statement insertStatement = connection.createStatement();
            int insertedRowsCount = insertStatement.executeUpdate("""
                    insert into users (name, some_secret_info) values 
                    ('Irene87', 'id card'),
                    ('Alex', 'phone number'),
                    ('Bob', null)
                    """);
            System.out.println(insertedRowsCount + " rows inserted");

            // извлекаем сведения обо всех пользователях
            System.out.println("\nGetting secret info user by name...");
            String searchWithInjection = "'abc' or 1 = 1";
            searchUserByName(connection, searchWithInjection);

            // удаляем всех пользователей через редактирование
            System.out.println("\nSetting secret info user by name...");
            String userNameWithInjection = "'abc'; drop table users;";
            String newSecret = "''";
            updateUserSecret(connection, newSecret, userNameWithInjection);

            DatabaseMetaData dbMetaData = connection.getMetaData();
            var tables = dbMetaData.getTables(null, "public", "users", new String[] {"TABLE"});
            if (tables.next()) {
                System.out.println("Table users exists");
            }
            else {
                System.out.println("Table users not found!");
            }

        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    private static int updateUserSecret(Connection connection, String secret, String userName) throws SQLException {
        try(Statement statement = connection.createStatement()) {
            var result = statement.executeUpdate("update users set some_secret_info = " +
                    secret +
                    " where name = " +
                    userName);
            System.out.println(result + " rows affected");
            return result;
        }
    }

    private static void searchUserByName(Connection connection, String searchText) throws SQLException {
        try (
                Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("select * from users where name = " +
                        searchText);
        ) {
            while (result.next()) {
                ResultSetMetaData metaData = result.getMetaData();
                for (int i = 1; i <= metaData.getColumnCount(); i++) {
                    if (metaData.getColumnType(i) == Types.NVARCHAR ||
                            metaData.getColumnType(i) == Types.VARCHAR ||
                            metaData.getColumnType(i) == Types.CHAR) {
                        String value = result.getString(i);
                        if (!result.wasNull()) {
                            System.out.print(value);
                        }
                        System.out.print("\t");
                    }
                }
                System.out.println();
            }
        }
    }
}
