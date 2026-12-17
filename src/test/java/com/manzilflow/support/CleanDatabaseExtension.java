package com.manzilflow.support;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Test classes share one Spring context (booting the app once instead of once per class).
 * This empties every table before each class so each class still starts on a fresh database.
 */
public class CleanDatabaseExtension implements BeforeAllCallback {

    @Override
    public void beforeAll(ExtensionContext context) throws Exception {
        DataSource dataSource = SpringExtension.getApplicationContext(context).getBean(DataSource.class);
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            List<String> tables = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery(
                    "select table_name from information_schema.tables where table_schema = 'PUBLIC' and table_type = 'BASE TABLE'")) {
                while (rows.next()) tables.add(rows.getString(1));
            }
            statement.execute("SET REFERENTIAL_INTEGRITY FALSE");
            try {
                for (String table : tables) statement.execute("TRUNCATE TABLE \"" + table + "\" RESTART IDENTITY");
            } finally {
                statement.execute("SET REFERENTIAL_INTEGRITY TRUE");
            }
            for (String sequence : List.of("shipment_number_seq", "invoice_number_seq")) {
                statement.execute("ALTER SEQUENCE IF EXISTS " + sequence + " RESTART WITH 1");
            }
        }
    }
}
