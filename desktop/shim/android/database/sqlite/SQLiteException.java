package android.database.sqlite;

public class SQLiteException extends android.database.SQLException {
    public SQLiteException(String message, Throwable cause) {
        super(message, cause);
    }
}
