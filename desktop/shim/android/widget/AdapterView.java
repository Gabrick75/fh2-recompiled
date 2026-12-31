package android.widget;

public class AdapterView<T> {
    public interface OnItemClickListener {
        void onItemClick(AdapterView<?> parent, android.view.View item, int index, long id);
    }
}
