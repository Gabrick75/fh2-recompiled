package android.widget;

public interface ListAdapter {
    int getCount();
    android.view.View getView(int index, android.view.View reuse, android.view.ViewGroup parent);
}
