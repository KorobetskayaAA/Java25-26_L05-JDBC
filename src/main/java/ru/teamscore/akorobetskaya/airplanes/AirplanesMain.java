package ru.teamscore.akorobetskaya.airplanes;

import java.sql.*;

public class AirplanesMain {
    // Подключение {драйвер}://{сервер}:{порт}/{база}
    final static String dbURL = "jdbc:postgresql://localhost:5432/demo";

    public static void main(String[] args) {
        // Не используйте учетку администратора postgres в реальных приложениях!
        try (Connection connection = DriverManager.getConnection(dbURL, "postgres", "postgres")){
            System.out.println("Выполнено подключение к БД");

            DatabaseMetaData metaData = connection.getMetaData();
            System.out.println("Максимальное число подключений: " + metaData.getMaxConnections());
            System.out.println("Поддержка транзакций: " + metaData.supportsTransactions());

            // Список схем в базе
            ResultSet schemas = metaData.getSchemas();
            StringBuilder schemasNames = new StringBuilder("Схемы: ");
            schemas.next();
            schemasNames.append(schemas.getString(1));
            while (schemas.next()) {
                schemasNames.append(", " + schemas.getString(1));
            }
            System.out.println(schemasNames.toString());

            // Запрашиваем все самолёты
            try (Statement statement = connection.createStatement();
                 ResultSet results = statement.executeQuery("select * from demo.bookings.airplanes")
            ) {
                while (results.next()) {
                    String model = results.getString("model");
                    Integer range = results.getInt("range");
                    System.out.printf("%d. %s - %d км\n", results.getRow(), model, range);
                }
            }
        } catch (SQLException e) {
            System.err.println("Произошла ошибка при работе к БД: " + e.getLocalizedMessage());
        }
    }
}
