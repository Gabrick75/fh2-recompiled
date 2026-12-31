package android.widget;

public abstract class ArrayAdapter<T> implements ListAdapter {
    private final T[] items;

    public ArrayAdapter(android.content.Context context, int layout, T[] items) {
        this.items = items;
    }

    @Override
    public int getCount() { return items.length; }
}
