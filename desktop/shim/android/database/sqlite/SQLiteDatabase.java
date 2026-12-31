package android.database.sqlite;

import android.database.Cursor;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Over sqlite-jdbc, which carries its own SQLite. */
public final class SQLiteDatabase implements AutoCloseable {
    public static final int OPEN_READWRITE = 0, OPEN_READONLY = 1, NO_LOCALIZED_COLLATORS = 16;

    public interface CursorFactory {
    }

    private final Connection connection;

    private SQLiteDatabase(Connection connection) {
        this.connection = connection;
    }

    public static SQLiteDatabase openDatabase(String path, CursorFactory factory, int flags) {
        try {
            return new SQLiteDatabase(DriverManager.getConnection("jdbc:sqlite:" + path));
        } catch (SQLException e) {
            throw new SQLiteException(path, e);
        }
    }

    public void execSQL(String sql) {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException e) {
            throw new SQLiteException(e.getMessage(), e);
        }
    }

    public void execSQL(String sql, Object[] args) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
            statement.execute();
        } catch (SQLException e) {
            throw new SQLiteException(e.getMessage(), e);
        }
    }

    public Cursor rawQuery(String sql, String[] args) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; args != null && i < args.length; i++) statement.setString(i + 1, args[i]);
            List<Object[]> rows = new ArrayList<>();
            String[] columns;
            try (ResultSet result = statement.executeQuery()) {
                columns = new String[result.getMetaData().getColumnCount()];
                for (int i = 0; i < columns.length; i++) columns[i] = result.getMetaData().getColumnName(i + 1);
                while (result.next()) {
                    Object[] row = new Object[columns.length];
                    for (int i = 0; i < row.length; i++) row[i] = result.getObject(i + 1);
                    rows.add(row);
                }
            }
            return new Cursor(columns, rows);
        } catch (SQLException e) {
            throw new SQLiteException(e.getMessage(), e);
        }
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (SQLException e) {
            throw new SQLiteException(e.getMessage(), e);
        }
    }
}
