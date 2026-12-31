package android.database;

/** Rows already read: the queries here give one or a few. */
public class Cursor implements AutoCloseable {
    private final String[] columns;
    private final java.util.List<Object[]> rows;
    private int at = -1;

    public Cursor(String[] columns, java.util.List<Object[]> rows) {
        this.columns = columns;
        this.rows = rows;
    }

    public boolean moveToFirst() {
        at = 0;
        return !rows.isEmpty();
    }

    public boolean moveToNext() { return ++at < rows.size(); }

    public int getColumnIndexOrThrow(String name) {
        for (int i = 0; i < columns.length; i++) if (columns[i].equalsIgnoreCase(name)) return i;
        throw new IllegalArgumentException("column " + name);
    }

    public int getInt(int column) { return ((Number) rows.get(at)[column]).intValue(); }
    public long getLong(int column) { return ((Number) rows.get(at)[column]).longValue(); }
    public String getString(int column) { return String.valueOf(rows.get(at)[column]); }
    @Override public void close() {}
}
